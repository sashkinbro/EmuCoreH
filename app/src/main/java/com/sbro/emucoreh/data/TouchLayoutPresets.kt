// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.data

import android.content.Context
import com.sbro.emucoreh.core.EmulationPlatform
import com.sbro.emucoreh.core.EmulatorStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * A touch layout as a portable document: the standard overlay plus the custom button library.
 *
 * The JSON is the `controls.json` shape of a layout-only Store `.ecxcontrols` package
 * (`{formatVersion, id, version, name, layout: {overlay, custom}}`), so a layout exported here can be
 * shipped in the Hub unchanged and a Store package's controls.json can be imported as a file.
 *
 * [platform] names the console whose own touch layout this is (Mega Drive family, 8-bit consoles,
 * Saturn, Model 3); null is the shared Dreamcast/arcade overlay. A layout only applies to its own
 * console, because each console has its own buttons.
 */
data class TouchLayoutDocument(
    val name: String,
    val controlLayouts: Map<String, OverlayControlLayout>,
    val customControls: CustomTouchControlLibrary,
    val platform: String? = null
) {
    /** True when this layout belongs to the editor of [target] (null = the Dreamcast/arcade overlay). */
    fun matches(target: EmulationPlatform?): Boolean = platform == layoutPlatformKey(target)

    /** Keeps only the controls [target]'s layout has, and tags the document with it. */
    fun forPlatform(target: EmulationPlatform?): TouchLayoutDocument {
        val key = layoutPlatformKey(target)
        val layoutPlatform = target?.takeIf { it.usesPlatformTouchLayouts }
            ?: return copy(platform = null, customControls = customControls.sanitized())
        val allowed = SegaTouchLayouts.defaultProfile(layoutPlatform).controlLayouts.keys
        return copy(
            platform = key,
            controlLayouts = controlLayouts.filterKeys { SegaTouchLayouts.canonicalId(it) in allowed || it in allowed },
            customControls = SegaTouchLayouts.sanitizeCustomControls(layoutPlatform, customControls)
        )
    }

    fun encode(): String = JSONObject().apply {
        put("formatVersion", FORMAT_VERSION)
        put("id", "user-layout")
        put("version", 1)
        put("name", name.take(MAX_NAME_LENGTH))
        platform?.let { put("platform", it) }
        put("layout", JSONObject().apply {
            AppPreferences.encodeControlLayouts(controlLayouts)?.let { put("overlay", JSONObject(it)) }
            val custom = customControls.sanitized()
            if (custom.controls.isNotEmpty()) put("custom", JSONObject(custom.encode()))
        })
    }.toString(2)

    companion object {
        const val FORMAT_VERSION = 1
        const val MAX_NAME_LENGTH = 40
        /** The [TouchLayoutDocument.platform] value of [platform]'s layout editor. */
        fun layoutPlatformKey(platform: EmulationPlatform?): String? =
            platform?.takeIf { it.usesPlatformTouchLayouts }?.name

        /** Files above this are not layouts; refuse them before parsing. */
        const val MAX_DOCUMENT_BYTES = 512 * 1024

        /** Null when [raw] holds neither an overlay layout nor custom buttons. */
        fun decodeOrNull(raw: String?, fallbackName: String = ""): TouchLayoutDocument? {
            if (raw.isNullOrBlank() || raw.length > MAX_DOCUMENT_BYTES) return null
            return runCatching {
                val json = JSONObject(raw)
                val layout = json.optJSONObject("layout") ?: return null
                val overlay = layout.optJSONObject("overlay")
                    ?.let { AppPreferences.decodeControlLayouts(it.toString()) }
                    .orEmpty()
                val custom = layout.optJSONObject("custom")
                    ?.let { CustomTouchControlLibrary.decodeOrNull(it.toString()) }
                    ?.sanitized()
                    ?: CustomTouchControlLibrary.Empty
                if (overlay.isEmpty() && custom.controls.isEmpty()) return null
                TouchLayoutDocument(
                    name = json.optString("name").trim().ifEmpty { fallbackName }.take(MAX_NAME_LENGTH),
                    controlLayouts = overlay,
                    customControls = custom,
                    platform = json.optString("platform").takeIf { name ->
                        EmulationPlatform.fromName(name)?.usesPlatformTouchLayouts == true
                    }?.let { EmulationPlatform.fromName(it)?.name }
                )
            }.getOrNull()
        }
    }
}

data class TouchLayoutPreset(
    val id: String,
    val createdAtMillis: Long,
    val document: TouchLayoutDocument
)

/** The user's saved touch layouts ("slots") of every console, kept in one small JSON file next to the per-game settings. */
class TouchLayoutPresetRepository(context: Context) {
    private val file = File(EmulatorStorage.appStateDir(context), "touch-layout-presets.json")

    suspend fun list(): List<TouchLayoutPreset> = lock.withLock { withContext(Dispatchers.IO) { read() } }

    suspend fun add(document: TouchLayoutDocument): List<TouchLayoutPreset> = lock.withLock {
        withContext(Dispatchers.IO) {
            val preset = TouchLayoutPreset(UUID.randomUUID().toString(), System.currentTimeMillis(), document)
            val updated = limited(listOf(preset) + read())
            write(updated)
            updated
        }
    }

    /** The limit is per console: a full Saturn list never pushes out Dreamcast layouts. */
    private fun limited(presets: List<TouchLayoutPreset>): List<TouchLayoutPreset> {
        val counts = HashMap<String?, Int>()
        return presets.filter { item ->
            val seen = counts.merge(item.document.platform, 1, Int::plus) ?: 1
            seen <= MAX_PRESETS
        }
    }

    suspend fun remove(id: String): List<TouchLayoutPreset> = lock.withLock {
        withContext(Dispatchers.IO) {
            val updated = read().filterNot { it.id == id }
            write(updated)
            updated
        }
    }

    suspend fun exportJson(): JSONArray = encode(list())

    /** Puts back saved layouts from a copy. Those saved since then stay, after them. */
    suspend fun importJson(array: JSONArray) = lock.withLock {
        withContext(Dispatchers.IO) {
            val incoming = decode(array)
            val ids = incoming.mapTo(HashSet()) { it.id }
            write(limited(incoming + read().filterNot { it.id in ids }))
        }
    }

    private fun read(): List<TouchLayoutPreset> {
        if (!file.isFile) return emptyList()
        return runCatching { decode(JSONArray(file.readText())) }.getOrDefault(emptyList())
    }

    private fun decode(array: JSONArray): List<TouchLayoutPreset> =
        (0 until array.length()).mapNotNull { index ->
            val item = array.optJSONObject(index) ?: return@mapNotNull null
            val document = TouchLayoutDocument.decodeOrNull(item.optJSONObject("document")?.toString())
                ?: return@mapNotNull null
            TouchLayoutPreset(
                id = item.optString("id").ifBlank { UUID.randomUUID().toString() },
                createdAtMillis = item.optLong("createdAt"),
                document = document
            )
        }

    private fun encode(presets: List<TouchLayoutPreset>): JSONArray = JSONArray().also { array ->
        presets.forEach { preset ->
            array.put(JSONObject().apply {
                put("id", preset.id)
                put("createdAt", preset.createdAtMillis)
                put("document", JSONObject(preset.document.encode()))
            })
        }
    }

    private fun write(presets: List<TouchLayoutPreset>) {
        val array = encode(presets)
        file.replaceAtomically { it.write(array.toString().toByteArray(Charsets.UTF_8)) }
    }

    companion object {
        /** Saved layouts per console. */
        const val MAX_PRESETS = 20
        private val lock = Mutex()
    }
}
