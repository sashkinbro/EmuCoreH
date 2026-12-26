// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: LicenseRef-EmuCoreH-Proprietary
package com.sbro.emucoreh.core

/**
 * Heuristics that keep BIOS dumps out of the game library.
 *
 * Dreamcast boot/flash ROMs and arcade BIOS blobs are not games, so the
 * library scanners filter them out instead of listing them as content.
 */
object BiosValidator {

    private val biosImageExtensions = setOf("bin", "rom")
    private val fileNameHints = listOf("dc_boot", "dc_bios", "bios", "flash")

    // BIOS sets are often kept zipped (Sega CD and 32X dumps). Only the explicit "bios" hints
    // count for archives: "flash" also appears in real game names.
    private val biosArchiveExtensions = setOf("zip", "7z")
    private val archiveNameHints = listOf("dc_boot", "dc_bios", "bios")

    fun isLikelyBiosLibraryEntry(
        fileName: String,
        title: String?,
        serial: String?
    ): Boolean {
        val lowerTitle = title.orEmpty().lowercase()
        val lowerSerial = serial.orEmpty().lowercase()
        // Sega CD / Mega-CD BIOS headers read "BOOT ROM", "MEGA-CD BOOT ROM" or "SEGA-CD BOOT ROM".
        val titleLooksLikeBios = lowerTitle == "bios" ||
            lowerTitle.contains("dreamcast bios") ||
            lowerTitle.contains("bios dump") ||
            lowerTitle.endsWith("boot rom")
        val serialLooksLikeBios = lowerSerial.contains("bios")
        return titleLooksLikeBios || serialLooksLikeBios || isLikelyBiosName(fileName)
    }

    fun isLikelyBiosName(name: String?): Boolean {
        val fileName = name?.lowercase() ?: return false
        return when (fileName.substringAfterLast('.', "")) {
            in biosImageExtensions -> fileNameHints.any(fileName::contains)
            in biosArchiveExtensions -> archiveNameHints.any(fileName::contains)
            else -> false
        }
    }
}
