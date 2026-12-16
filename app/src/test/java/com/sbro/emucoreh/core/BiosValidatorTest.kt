package com.sbro.emucoreh.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BiosValidatorTest {
    @Test
    fun zippedSegaCdAnd32xBiosAreKeptOutOfTheLibrary() {
        listOf(
            "Mega-CD Model 1 BIOS V1.01 (J).zip",
            "Sega-CD Model 2 BIOS V2.00 (U) [!].zip",
            "Sega 32X BIOS (1994)(Sega)(Master SH2).zip",
            "dc_boot.7z"
        ).forEach { name ->
            assertTrue(name, BiosValidator.isLikelyBiosLibraryEntry(name, title = null, serial = null))
        }
    }

    @Test
    fun segaCdBootRomHeaderTitlesAreBios() {
        listOf("BOOT ROM", "MEGA-CD BOOT ROM", "SEGA-CD BOOT ROM").forEach { title ->
            assertTrue(title, BiosValidator.isLikelyBiosLibraryEntry("disc.zip", title, serial = null))
        }
    }

    @Test
    fun existingImageRulesStillApply() {
        assertTrue(BiosValidator.isLikelyBiosLibraryEntry("dc_flash.bin", null, null))
        assertTrue(BiosValidator.isLikelyBiosLibraryEntry("32X_G_BIOS.bin", null, null))
        assertTrue(BiosValidator.isLikelyBiosLibraryEntry("game.bin", "Bios", null))
    }

    @Test
    fun gamesAreNotMistakenForBios() {
        listOf(
            "Sonic The Hedgehog (USA, Europe).md" to "SONIC THE HEDGEHOG",
            "flashgal.zip" to "Flash Gal",
            "Streets of Rage (World).zip" to "STREETS OF RAGE",
            "Daytona USA (USA) (Track 01).bin" to "Daytona USA",
            "Flashback (Europe).md" to "FLASHBACK"
        ).forEach { (name, title) ->
            assertFalse(name, BiosValidator.isLikelyBiosLibraryEntry(name, title, serial = null))
        }
    }
}
