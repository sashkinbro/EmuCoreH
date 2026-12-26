// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: LicenseRef-EmuCoreH-Proprietary
package com.sbro.emucoreh.core

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject

/**
 * Persisted overrides for the ECH-DC libretro core options.
 *
 * The keys and accepted values are defined by [EchDcCoreOptions] and the
 * vendored core itself; this store only remembers what the user picked so the
 * options can be pushed again before every launch. The settings UI reads the
 * same values synchronously.
 */
object CoreOptionStore {
    private const val PREFS_NAME = "ech_dc_core_options"
    private var prefs: SharedPreferences? = null
    private val cache = HashMap<String, String>()

    fun value(key: String): String? = cache[key]

    /** All persisted core option overrides (curated + full catalogue). */
    fun persistedEntries(): Map<String, String> = HashMap(cache)

    fun set(key: String, value: String) {
        cache[key] = value
        prefs?.edit()?.putString(key, value)?.apply()
    }

    /** Global ECH-DC overrides for backups (local file, Google Drive, cloud profiles). */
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
        json.keys().forEach { stored ->
            val value = json.opt(stored) as? String ?: return@forEach
            val key = FormerCoreNames.optionKey(stored)
            if (EchDcCoreOptions.option(key) != null && value.length <= MAX_IMPORTED_VALUE_LENGTH) put(key, value)
        }
    }

    @Synchronized
    fun initialize(context: Context) {
        prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        cache.clear()
        prefs?.all?.forEach { (key, value) -> (value as? String)?.let { cache[key] = it } }
    }
}
