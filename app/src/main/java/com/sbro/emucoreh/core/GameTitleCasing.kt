// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.core

import java.util.Locale

/**
 * Cartridge headers store titles in capitals ("STREETS OF RAGE"). When the file name spells the
 * same title, its casing ("Streets of Rage") reads better in the library and menus.
 */
internal fun preferFileTitleCasing(headerTitle: String, fileTitle: String): String {
    if (fileTitle.isBlank() || headerTitle == fileTitle) return headerTitle
    fun key(value: String) = value.lowercase(Locale.ROOT).filter(Char::isLetterOrDigit)
    val headerKey = key(headerTitle)
    return if (headerKey.isNotEmpty() && headerKey == key(fileTitle)) fileTitle else headerTitle
}
