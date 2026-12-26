// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.data.igdb

import java.util.Locale

/** Database spelling is stable across runtime enums, filters and scoped cover indexes. */
fun catalogPlatformName(platform: String?): String = when (platform?.trim()?.uppercase(Locale.ROOT)) {
    null, "DREAMCAST" -> "Dreamcast"
    "GENESIS", "MEGA DRIVE", "SEGA MEGA DRIVE/GENESIS" -> "Genesis"
    "SATURN", "SEGA SATURN" -> "Saturn"
    "SEGA_CD", "SEGA CD" -> "Sega CD"
    "SEGA_32X", "SEGA 32X", "32X" -> "32X"
    "MASTER_SYSTEM", "MASTER SYSTEM" -> "Master System"
    "GAME_GEAR", "GAME GEAR" -> "Game Gear"
    "SG_1000", "SG-1000" -> "SG-1000"
    "NAOMI", "SEGA NAOMI" -> "Sega Naomi"
    "NAOMI_2", "SEGA NAOMI 2" -> "Sega Naomi 2"
    "ATOMISWAVE", "SAMMY ATOMISWAVE" -> "Sammy Atomiswave"
    "MODEL_3", "MODEL3", "MODEL 3", "SEGA MODEL 3" -> "Sega Model 3"
    else -> platform.trim()
}

/** Catalogue platform of an arcade romset, from its BIOS set; null when the hardware is unknown. */
internal fun arcadeBiosPlatform(bios: String?): String? = when (bios?.lowercase(Locale.ROOT)) {
    "naomi", "airlbios", "f355bios", "f355dlx", "hod2bios", "naomi-jp-d", "naomi-ko-h" -> "Sega Naomi"
    "naomi2" -> "Sega Naomi 2"
    "awbios" -> "Sammy Atomiswave"
    "segasp" -> "Sega System SP"
    else -> null
}
