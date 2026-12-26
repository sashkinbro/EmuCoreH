// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.data

import android.content.Context
import com.sbro.emucoreh.data.catalog.ArcadeCatalogRepository
import com.sbro.emucoreh.data.igdb.IgdbCatalogRepository
import com.sbro.emucoreh.data.igdb.arcadeBiosPlatform
import com.sbro.emucoreh.data.igdb.catalogPlatformName
import java.util.Locale

/** What a game is called in the community counters; equal on every device that plays it. */
data class GameStatIdentity(
    val key: String,
    val serial: String?,
    val title: String,
    val platform: String
)

internal data class CatalogIdentity(val igdbId: Long, val title: String)

/**
 * Profile keys of games without a product code are hashes of a device path, so they cannot be shared.
 * Such games are counted under their romset or catalogue id instead. A game that neither the disc
 * header nor the bundled catalogues recognise is left out, which also keeps private file names local.
 */
class GameStatIdentityResolver(context: Context) {
    private val appContext = context.applicationContext
    private val arcadeCatalog = ArcadeCatalogRepository(appContext)
    private val catalog = IgdbCatalogRepository(appContext)

    fun resolve(
        serial: String?,
        title: String,
        platform: String?,
        arcade: Boolean,
        gamePath: String? = null
    ): GameStatIdentity? = resolveGameStatIdentity(
        serial = serial,
        title = title,
        platform = platform,
        arcade = arcade,
        findArcade = {
            arcadeCatalog.find(serial)
                ?: arcadeCatalog.find(gamePath?.takeUnless { it.startsWith("content://") })
                ?: arcadeCatalog.find(title)
                ?: arcadeCatalog.find(arcadeCatalog.findRomsetByTitle(title))
        },
        findCatalog = { scope ->
            val id = catalog.findBestMatchId(serial = null, title = title, platform = scope)
                ?: catalog.findFirstExactTitleId(title, scope)
            id?.let { CatalogIdentity(it, catalog.getDetails(it)?.name ?: title) }
        }
    )
}

internal fun resolveGameStatIdentity(
    serial: String?,
    title: String,
    platform: String?,
    arcade: Boolean,
    findArcade: () -> ArcadeCatalogRepository.ArcadeGame?,
    findCatalog: (String) -> CatalogIdentity?
): GameStatIdentity? {
    // ECH-DC records carry no platform: they are Dreamcast discs or arcade sets.
    if (platform.isNullOrBlank() && arcade) {
        val game = findArcade() ?: return null
        val key = "A_" + (game.parent ?: game.romset).uppercase(Locale.ROOT).replace(Regex("[^A-Z0-9_-]"), "_")
        return GameStatIdentity(key, null, game.title, arcadeBiosPlatform(game.bios) ?: ARCADE_PLATFORM)
            .takeIf { isValidGameStatKey(key) }
    }
    val scope = catalogPlatformName(platform)
    val productCode = serial?.trim()?.takeIf(::isUsableProductCode)
    if (productCode != null) {
        val key = playerGameKey(productCode, "", platform)
        if (isValidGameStatKey(key)) return GameStatIdentity(key, productCode, title, scope)
    }
    if (title.isBlank()) return null
    val match = findCatalog(scope) ?: return null
    val slug = scope.uppercase(Locale.ROOT).replace(Regex("[^A-Z0-9]"), "_")
    return GameStatIdentity("G_${slug}_${match.igdbId}", null, match.title, scope)
}

/** Unlicensed cartridges share blank or all-zero codes ("GM 00000000-00"), which identify nothing. */
internal fun isUsableProductCode(serial: String): Boolean = serial.any { it in '1'..'9' }

private val CATALOG_STAT_KEY = Regex("^G_[A-Z0-9_]+_([0-9]+)$")

/** Catalogue id carried by a counter key, for games counted without a product code. */
internal fun catalogIdFromStatKey(key: String): Long? =
    CATALOG_STAT_KEY.matchEntire(key)?.groupValues?.get(1)?.toLongOrNull()

private const val ARCADE_PLATFORM = "Arcade"
