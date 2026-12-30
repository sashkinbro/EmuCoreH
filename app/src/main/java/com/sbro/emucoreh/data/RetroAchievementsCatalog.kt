// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.data

import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/** Whoever signs in wants the achievements, unless the switch says no. */
internal fun achievementsEnabled(chosen: Boolean?, token: String?): Boolean = chosen ?: !token.isNullOrBlank()

internal object RetroAchievementsCatalog {
    private val disney = Regex("^(disney[ /-]*pixar|disney(?:’s|'s)?)[ :/-]+", RegexOption.IGNORE_CASE)
    private val extension = Regex("\\.(gdi|cue|chd|cdi|iso|dat|m3u|lst|elf|bin|zip|7z|md|gen|smd|32x|sms|gg|sg)$")
    private val tags = Regex("(\\s*\\([^)]*\\)|\\s*\\[[^]]*\\])+$")
    private val movedArticle = Regex(", (the|a|an)(?=$| -|:)")
    private val article = Regex("^(the|a|an) ")
    private val notLetters = Regex("[^a-z0-9]+")

    /** The console on RetroAchievements, or null for the arcade boards, which it does not have. */
    fun consoleId(platform: LibraryPlatform): Int? = when (platform) {
        LibraryPlatform.GENESIS -> 1
        LibraryPlatform.SEGA_CD -> 9
        LibraryPlatform.SEGA_32X -> 10
        LibraryPlatform.MASTER_SYSTEM -> 11
        LibraryPlatform.GAME_GEAR -> 15
        LibraryPlatform.SG_1000 -> 33
        LibraryPlatform.SATURN -> 39
        LibraryPlatform.DREAMCAST -> 40
        LibraryPlatform.NAOMI, LibraryPlatform.NAOMI_2, LibraryPlatform.ATOMISWAVE,
        LibraryPlatform.SYSTEM_SP, LibraryPlatform.MODEL_3, LibraryPlatform.ARCADE -> null
    }

    /** A set may name a game twice, for two regions: "Contra: Hard Corps | Probotector". */
    fun titleKeys(value: String): Set<String> =
        value.split('|').filter(String::isNotBlank).flatMapTo(linkedSetOf(), ::singleTitleKeys)

    private fun singleTitleKeys(value: String): Set<String> {
        val name = value.replace(disney, "")
        if (name.contains("[Subset", ignoreCase = true)) return setOf(titleKey(name))
        return setOf(titleKey(name), titleKey(name.substringBefore(":")))
    }

    fun titleKey(value: String): String {
        var name = value.trim().lowercase(Locale.ROOT)
        if (extension.containsMatchIn(name)) {
            name = name.replace(extension, "")
                .replace(tags, "")
        }
        // "Lost World, The" is "The Lost World".
        name = name.replace(movedArticle, "").replace(article, "")
        return name.replace(notLetters, "")
    }

    fun String.parseAccountProgress(): Map<Int, AccountProgressEntry> {
        val root = JSONObject(this)
        check(root.optBoolean("Success")) { "RetroAchievements request failed" }
        val response = root.optJSONObject("Response") ?: run {
            check(root.optJSONArray("Response")?.length() == 0) { "Invalid achievement catalog" }
            return emptyMap()
        }
        return buildMap {
            response.keys().forEach { key ->
                val gameId = key.toIntOrNull() ?: return@forEach
                val item = response.optJSONObject(key) ?: return@forEach
                val total = item.optInt("Achievements").coerceAtLeast(0)
                if (total <= 0) return@forEach
                put(
                    gameId,
                    AccountProgressEntry(
                        gameId = gameId,
                        earned = item.optInt("Unlocked").coerceIn(0, total),
                        hardcore = item.optInt("UnlockedHardcore").coerceAtLeast(0),
                        total = total
                    )
                )
            }
        }
    }

    fun String.parseGameTitles(): Map<Int, Pair<String, String>> {
        val root = JSONObject(this)
        check(root.optBoolean("Success")) { "RetroAchievements request failed" }
        return buildMap {
            root.optJSONArray("Response")?.let { response ->
                for (index in 0 until response.length()) {
                    val item = response.optJSONObject(index) ?: continue
                    putRemoteGameTitle(item.optInt("ID"), item)
                }
            } ?: root.optJSONObject("Response")?.let { response ->
                response.keys().forEach { key ->
                    val item = response.optJSONObject(key) ?: return@forEach
                    putRemoteGameTitle(key.toIntOrNull() ?: item.optInt("ID"), item)
                }
            }
        }
    }

    fun writeTitles(titles: Map<Int, Pair<String, String>>): String = JSONObject().apply {
        titles.forEach { (id, info) -> put(id.toString(), JSONArray(listOf(info.first, info.second))) }
    }.toString()

    fun readTitles(json: String): Map<Int, Pair<String, String>> {
        val root = JSONObject(json)
        return buildMap {
            root.keys().forEach { key ->
                val item = root.getJSONArray(key)
                put(key.toInt(), item.getString(0) to item.getString(1))
            }
        }
    }

    private fun MutableMap<Int, Pair<String, String>>.putRemoteGameTitle(id: Int, item: JSONObject) {
        if (id <= 0 || containsKey(id)) return
        val image = item.optString("ImageIconURL").takeIf { it.isNotBlank() }
            ?: item.optString("ImageIcon").takeIf { it.isNotBlank() }
            ?: item.optString("ImageUrl").takeIf { it.isNotBlank() }
        put(id, item.optString("Title") to when {
            image.isNullOrBlank() -> ""
            image.startsWith("http") -> image
            image.startsWith("/media/") -> "https://retroachievements.org$image"
            else -> "https://media.retroachievements.org/${image.trimStart('/')}"
        })
    }

}
