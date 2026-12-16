// SPDX-FileCopyrightText: 2026 SBRO
// SPDX-License-Identifier: LicenseRef-EmuCoreH-Proprietary
package com.sbro.emucoreh.core

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject

/**
 * Persisted overrides for the Flycast libretro core options.
 *
 * The keys and accepted values are defined by [FlycastCoreOptions] and the
 * vendored core itself; this store only remembers what the user picked so the
 * options can be pushed again before every launch. The settings UI reads the
 * same values synchronously.
 */
object CoreOptionStore {
    private const val PREFS_NAME = "flycast_core_options"
    private var prefs: SharedPreferences? = null
    private val cache = HashMap<String, String>()

    fun value(key: String): String? = cache[key]

    /** All persisted core option overrides (curated + full catalogue). */
    fun persistedEntries(): Map<String, String> = HashMap(cache)

    fun set(key: String, value: String) {
        cache[key] = value
        prefs?.edit()?.putString(key, value)?.apply()
    }

    fun remove(key: String) {
        cache.remove(key)
        prefs?.edit()?.remove(key)?.apply()
    }

    /** Global Flycast overrides for backups (local file, Google Drive, cloud profiles). */
    @Synchronized
    fun exportJson(context: Context): JSONObject {
        if (prefs == null) initialize(context)
        return JSONObject().apply { cache.toSortedMap().forEach { (key, value) -> put(key, value) } }
    }

    /** Replaces the global overrides with a backup's; options this core does not know are ignored. */
    @Synchronized
    fun importJson(context: Context, json: JSONObject) {
        if (prefs == null) initialize(context)
        val incoming = importableEntries(json)
        val stale = cache.keys.filter { it !in incoming }
        stale.forEach(cache::remove)
        cache.putAll(incoming)
        prefs?.edit()?.apply {
            stale.forEach(::remove)
            incoming.forEach { (key, value) -> putString(key, value) }
        }?.commit()
    }

    private const val MAX_IMPORTED_VALUE_LENGTH = 1024

    /** The options of a backup this build knows, with oversized values dropped. */
    internal fun importableEntries(json: JSONObject): Map<String, String> = buildMap {
        json.keys().forEach { key ->
            val value = json.opt(key) as? String ?: return@forEach
            if (FlycastCoreOptions.option(key) != null && value.length <= MAX_IMPORTED_VALUE_LENGTH) put(key, value)
        }
    }

    @Synchronized
    fun initialize(context: Context) {
        prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        cache.clear()
        prefs?.all?.forEach { (key, value) -> (value as? String)?.let { cache[key] = it } }
    }
}
