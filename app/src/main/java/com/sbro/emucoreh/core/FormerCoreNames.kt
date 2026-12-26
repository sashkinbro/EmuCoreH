// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: LicenseRef-EmuCoreH-Proprietary
package com.sbro.emucoreh.core

import android.content.Context
import android.content.SharedPreferences
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Up to 0.1.9 the folders, settings and option keys of the cores carried other names. An update keeps the
 * saves, firmware and settings of the player: folders are renamed in place, stored option keys are rewritten.
 *
 * Every step looks at what is on the disk, so an interrupted run, a restored Android backup or a data folder
 * from another device is completed on the next start.
 */
internal object FormerCoreNames {
    private val optionPrefixes = listOf(
        "reicast_" to "ech_dc_",
        "jgenesis_" to "ech_md_",
        "supermodel_" to "ech_m3_",
        "beetle_saturn_" to "ech_ss_"
    )
    private val folders = listOf("flycast" to "ech_dc", "jgenesis" to "ech_md", "supermodel" to "ech_m3")
    private val migratedRoots = ConcurrentHashMap.newKeySet<String>()

    /** The key of today for an option key from an older version, a backup or another device. */
    fun optionKey(key: String): String {
        // The Sega core stores its keys per console, as `GENESIS:jgenesis_region`.
        val scope = key.substringBefore(':', "")
        val name = if (scope.isEmpty()) key else key.substring(scope.length + 1)
        val (old, new) = optionPrefixes.firstOrNull { name.startsWith(it.first) } ?: return key
        val renamed = new + name.removePrefix(old)
        return if (scope.isEmpty()) renamed else "$scope:$renamed"
    }

    /** Where a cached cover remembered by an older version is now. */
    fun coverPath(path: String): String =
        if ("/game-covers/flycast/" in path) path.replace("/game-covers/flycast/", "/game-covers/ech_dc/") else path

    /** App-private folders and settings; before anything else reads them. */
    fun migrateApp(context: Context) {
        folders.forEach { (old, new) -> rename(File(context.filesDir, old), File(context.filesDir, new)) }
        rename(File(context.filesDir, "ech_dc/save/reicast"), File(context.filesDir, "ech_dc/save/ech_dc"))
        rename(File(context.filesDir, "ech_m3/system/supermodel"), File(context.filesDir, "ech_m3/system/ech_m3"))
        migrateCovers(File(context.filesDir, "game-covers"))
        context.getExternalFilesDir(null)?.let(::migrateDataRoot)
        rename(File(context.cacheDir, "jgenesis-content"), File(context.cacheDir, "ech-md-content"))
        migratePreferences(context, "flycast_core_options", "ech_dc_core_options")
        migratePreferences(context, "jgenesis_core_options", "ech_md_core_options")
        migratePreferences(context, "saturn_core_options", "saturn_core_options")
        migratePreferences(context, "model3_core_options", "model3_core_options")
    }

    /** Battery saves and cabinet memory in a data folder, which can be on an SD card. */
    fun migrateDataRoot(root: File) {
        if (!migratedRoots.add(root.absolutePath)) return
        val saves = File(root, "saves")
        if (!saves.isDirectory) return
        folders.forEach { (old, new) -> rename(File(saves, old), File(saves, new)) }
    }

    /** Box art downloaded by an older version. */
    fun migrateCovers(coverRoot: File) = rename(File(coverRoot, "flycast"), File(coverRoot, "ech_dc"))

    private fun migratePreferences(context: Context, oldName: String, newName: String) {
        val file = File(context.applicationInfo.dataDir, "shared_prefs/$oldName.xml")
        if (!file.isFile) return
        val old = context.getSharedPreferences(oldName, Context.MODE_PRIVATE)
        val values = old.all.filterValues { it is String }.mapValues { it.value as String }
        val renamed = renamedOptions(values)
        val new = context.getSharedPreferences(newName, Context.MODE_PRIVATE)
        if (oldName == newName) {
            if (renamed == values) return
            write(new, renamed, clear = true)
        } else if (write(new, renamed.filterKeys { !new.contains(it) }, clear = false)) {
            context.deleteSharedPreferences(oldName)
        }
    }

    /** A value already stored under the name of today wins over the older one. */
    internal fun renamedOptions(values: Map<String, String>): Map<String, String> = buildMap {
        values.forEach { (key, value) -> if (optionKey(key) != key) put(optionKey(key), value) }
        values.forEach { (key, value) -> if (optionKey(key) == key) put(key, value) }
    }

    private fun write(preferences: SharedPreferences, values: Map<String, String>, clear: Boolean): Boolean =
        preferences.edit().apply {
            if (clear) clear()
            values.forEach { (key, value) -> putString(key, value) }
        }.commit()

    /** Moves [old] to [new]. Files that already exist under the new name are newer and stay; nothing is deleted. */
    internal fun rename(old: File, new: File) {
        if (!old.exists()) return
        if (!new.exists()) {
            new.parentFile?.mkdirs()
            if (old.renameTo(new)) return
        }
        if (!old.isDirectory || !new.isDirectory && !new.mkdirs()) return
        old.listFiles().orEmpty().forEach { rename(it, File(new, it.name)) }
        // Only succeeds when nothing was left behind.
        val _ = old.delete()
    }
}
