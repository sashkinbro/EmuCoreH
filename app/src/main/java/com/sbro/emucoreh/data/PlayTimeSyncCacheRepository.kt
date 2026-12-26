// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.data

import com.sbro.emucoreh.core.FormerCoreNames
import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class PlayTimeSyncCacheRepository(context: Context) {

    private val preferences = context.applicationContext.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)
    private val mutex = Mutex()

    suspend fun add(entry: PlayerPlayTimeDelta) {
        if (entry.gamePath.isNullOrBlank() || entry.durationMs <= 0L || isAutotestPlayTimeEntry(entry)) return
        mutex.withLock {
            withContext(Dispatchers.IO) {
                val entries = readEntriesLocked().toMutableMap()
                val key = buildCacheKey(entry)
                val existing = entries[key]
                entries[key] = existing?.copy(
                    title = entry.title.ifBlank { existing.title },
                    serial = entry.serial ?: existing.serial,
                    coverArtPath = entry.coverArtPath ?: existing.coverArtPath,
                    durationMs = existing.durationMs + entry.durationMs,
                    sessionCount = existing.sessionCount + entry.sessionCount,
                    lastPlayedAtMs = maxOf(existing.lastPlayedAtMs, entry.lastPlayedAtMs),
                    arcade = entry.arcade || existing.arcade,
                    platform = entry.platform ?: existing.platform
                ) ?: entry
                writeEntriesLocked(entries.values.toList())
            }
        }
    }

    /**
     * Read-only view of the play time the cloud has not received yet (the pending entries). Nothing
     * is drained or rewritten.
     */
    suspend fun snapshotUnflushed(): List<PlayerPlayTimeDelta> {
        return mutex.withLock {
            withContext(Dispatchers.IO) { readEntriesLocked().values.toList() }
        }
    }

    suspend fun drain(): List<PlayerPlayTimeDelta> {
        return mutex.withLock {
            withContext(Dispatchers.IO) {
                val entries = readEntriesLocked().values.toList()
                if (entries.isNotEmpty()) {
                    preferences.edit { remove(KEY_PENDING_ENTRIES) }
                }
                entries
            }
        }
    }

    suspend fun restore(entries: List<PlayerPlayTimeDelta>) {
        val validEntries = entries.filterNot(::isAutotestPlayTimeEntry)
        if (validEntries.isEmpty()) return
        mutex.withLock {
            withContext(Dispatchers.IO) {
                val current = readEntriesLocked().toMutableMap()
                validEntries.forEach { entry ->
                    val key = buildCacheKey(entry)
                    val existing = current[key]
                    current[key] = existing?.copy(
                        title = entry.title.ifBlank { existing.title },
                        serial = entry.serial ?: existing.serial,
                        coverArtPath = entry.coverArtPath ?: existing.coverArtPath,
                        durationMs = existing.durationMs + entry.durationMs,
                        sessionCount = existing.sessionCount + entry.sessionCount,
                        lastPlayedAtMs = maxOf(existing.lastPlayedAtMs, entry.lastPlayedAtMs),
                        arcade = entry.arcade || existing.arcade,
                    platform = entry.platform ?: existing.platform
                    ) ?: entry
                }
                writeEntriesLocked(current.values.toList())
            }
        }
    }

    suspend fun getLastCloudSyncAtMs(): Long {
        return mutex.withLock {
            withContext(Dispatchers.IO) {
                preferences.getLong(KEY_LAST_CLOUD_SYNC_AT_MS, 0L)
            }
        }
    }

    suspend fun setLastCloudSyncAtMs(timestampMs: Long) {
        mutex.withLock {
            withContext(Dispatchers.IO) {
                preferences.edit { putLong(KEY_LAST_CLOUD_SYNC_AT_MS, timestampMs) }
            }
        }
    }

    private fun readEntriesLocked(): Map<String, PlayerPlayTimeDelta> {
        val raw = preferences.getString(KEY_PENDING_ENTRIES, null).orEmpty()
        if (raw.isBlank()) return emptyMap()
        return runCatching {
            val array = JSONArray(raw)
            buildMap {
                repeat(array.length()) { index ->
                    val json = array.optJSONObject(index) ?: return@repeat
                    val entry = PlayerPlayTimeDelta(
                        gamePath = json.optString("path").takeIf { it.isNotBlank() },
                        title = json.optString("title"),
                        serial = json.optString("serial").takeIf { it.isNotBlank() },
                        coverArtPath = json.optString("cover").let(FormerCoreNames::coverPath).takeIf { it.isNotBlank() },
                        durationMs = json.optLong("durationMs"),
                        sessionCount = json.optLong("sessions"),
                        lastPlayedAtMs = json.optLong("lastPlayedAtMs"),
                        arcade = json.optBoolean("arcade", false),
                        platform = json.optString("platform").takeIf { it.isNotBlank() }
                    )
                    if (!entry.gamePath.isNullOrBlank() && entry.durationMs > 0L && !isAutotestPlayTimeEntry(entry)) {
                        put(buildCacheKey(entry), entry)
                    }
                }
            }
        }.getOrDefault(emptyMap())
    }

    private fun writeEntriesLocked(entries: List<PlayerPlayTimeDelta>) {
        val array = JSONArray()
        entries.filterNot(::isAutotestPlayTimeEntry).forEach { entry ->
            array.put(
                JSONObject()
                    .put("path", entry.gamePath.orEmpty())
                    .put("title", entry.title)
                    .put("serial", entry.serial.orEmpty())
                    .put("cover", entry.coverArtPath.orEmpty())
                    .put("durationMs", entry.durationMs)
                    .put("sessions", entry.sessionCount)
                    .put("lastPlayedAtMs", entry.lastPlayedAtMs)
                    .put("arcade", entry.arcade)
                    .put("platform", entry.platform.orEmpty())
            )
        }
        preferences.edit { putString(KEY_PENDING_ENTRIES, array.toString()) }
    }

    private fun buildCacheKey(entry: PlayerPlayTimeDelta): String {
        return playerGameKey(entry.serial, entry.gamePath.orEmpty(), entry.platform)
    }

    private companion object {
        const val PREFERENCES_NAME = "play_time_sync_cache"
        const val KEY_PENDING_ENTRIES = "pending_entries"
        const val KEY_LAST_CLOUD_SYNC_AT_MS = "last_cloud_sync_at_ms"
    }
}
