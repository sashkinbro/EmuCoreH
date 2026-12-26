// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.data

/**
 * The per-game key of the player profile (`games` map and activity `gameKeys`): the normalized disc
 * serial, or a hash of the launch path for discs without one, with the console prefix the profile
 * gives cartridge and Saturn games ([playerGameKey]). The local play-time log uses the same key so its
 * sessions line up with the profile totals of the same game. [platform] is an EmulationPlatform name,
 * or null for Dreamcast and arcade games.
 */
internal fun profilePlayTimeGameKey(serial: String?, gamePath: String, platform: String? = null): String =
    playerGameKey(serial, gamePath, platform)
