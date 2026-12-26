// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.ui.common

import java.util.Locale

private val GAME_SERIAL_IN_TITLE = Regex("(?i)\\b[A-Z]{4}[-_ .]?\\d{5}\\b")
private val GAME_REGION_IN_TITLE = Regex(
    "(?i)\\b(?:NTSC(?:[-_ ]?[UJ])?|PAL(?:[-_ ]?[A-Z])?|USA|EUR(?:OPE)?|JAPAN)\\b"
)
private val GAME_DISC_IN_TITLE = Regex("(?i)\\b(?:disc|disk)\\s*\\d+(?:\\s*of\\s*\\d+)?\\b")

private val TITLE_KEY_SEPARATORS = Regex("[^\\p{L}\\p{N}]+")

internal fun String.contentCatalogTitleKey(): String =
    lowercase(Locale.US)
        .replace(TITLE_KEY_SEPARATORS, " ")
        .trim()

internal fun String.cheatCatalogGameTitleKey(): String =
    replace(GAME_SERIAL_IN_TITLE, " ")
        .replace(GAME_REGION_IN_TITLE, " ")
        .replace(GAME_DISC_IN_TITLE, " ")
        .contentCatalogTitleKey()
