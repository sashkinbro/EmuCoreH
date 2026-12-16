package com.sbro.emucoreh.core

import android.content.Context
import org.json.JSONObject

/** Optional nested settings preserve compatibility with existing backup formats. */
object SegaSettingsBackup {
    fun export(context: Context): JSONObject = JSONObject().apply {
        // Button remapping (per console and per game) and the global Flycast core options.
        put("inputRemap", com.sbro.emucoreh.data.InputRemapRepository(context).exportJson())
        put("flycastCoreOptions", CoreOptionStore.exportJson(context))
        put("coreOptions", JSONObject().apply {
            EmulationPlatform.entries.filter { it.isSega || it.isSaturn }.forEach { platform ->
                put(platform.name, JSONObject(if (platform.isSaturn) SaturnCoreOptions.persistedEntries(context, platform) else SegaCoreOptions.persistedEntries(context, platform)))
            }
        })
        put("touchLayouts", com.sbro.emucoreh.data.SegaTouchLayoutPreferences(context).exportJson())
        put("gamepadProfiles", JSONObject().apply {
            EmulationPlatform.entries.filter { it.usesPlatformTouchLayouts }.forEach { platform ->
                put(platform.name, JSONObject().apply {
                    SegaControlProfiles.load(context, platform).forEach { (pad, bindings) ->
                        put(pad.toString(), JSONObject(bindings))
                    }
                })
            }
        })
    }

    fun resetAll(context: Context) {
        SegaCoreOptions.resetAll(context)
        SaturnCoreOptions.resetAll(context)
        SegaControlProfiles.resetAll(context)
        com.sbro.emucoreh.data.SegaTouchLayoutPreferences(context).restoreJson(JSONObject())
    }

    suspend fun restore(context: Context, json: JSONObject?) {
        if (json == null) return
        // Backups made before these existed have no such key and leave the local data unchanged.
        json.optJSONObject("inputRemap")?.let { com.sbro.emucoreh.data.InputRemapRepository(context).importJson(it) }
        json.optJSONObject("flycastCoreOptions")?.let { CoreOptionStore.importJson(context, it) }
        com.sbro.emucoreh.data.SegaTouchLayoutPreferences(context).restoreJson(json.optJSONObject("touchLayouts"))
        json.optJSONObject("coreOptions")?.let { options ->
            EmulationPlatform.entries.filter { it.isSega || it.isSaturn }.forEach { platform ->
                options.optJSONObject(platform.name)?.let { values ->
                    values.keys().forEach { key -> if (platform.isSaturn) SaturnCoreOptions.set(context, key, values.optString(key), platform)
                        else SegaCoreOptions.set(context, key, values.optString(key), platform) }
                }
            }
        }
        json.optJSONObject("gamepadProfiles")?.let { profiles ->
            EmulationPlatform.entries.filter { it.usesPlatformTouchLayouts }.forEach { platform ->
                profiles.optJSONObject(platform.name)?.let { profile ->
                    val bindings = profile.keys().asSequence().mapNotNull { padKey ->
                        val pad = padKey.toIntOrNull()?.takeIf { it in 0..3 } ?: return@mapNotNull null
                        val values = profile.optJSONObject(padKey) ?: return@mapNotNull null
                        pad to values.keys().asSequence().associateWith { values.optInt(it) }
                    }.toMap()
                    SegaControlProfiles.save(context, platform, bindings)
                }
            }
        }
    }
}
