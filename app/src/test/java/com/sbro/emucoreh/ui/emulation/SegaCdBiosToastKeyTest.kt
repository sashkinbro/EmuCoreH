package com.sbro.emucoreh.ui.emulation

import org.junit.Assert.assertEquals
import org.junit.Test

class SegaCdBiosToastKeyTest {
    @Test fun mapsRegionSpecificSegaCdBootErrorsWhenNoBiosInstalled() {
        assertEquals(
            "sega_bios_missing:US",
            segaCdMissingBiosToastKey(
                "Sega CD BIOS not found (128 KiB, US). Put bios_CD_U.bin / bios_CD_E.bin / bios_CD_J.bin in /sys",
                hasOtherRegionBios = false
            )
        )
        assertEquals(
            "sega_bios_missing:EU",
            segaCdMissingBiosToastKey(
                "Sega CD BIOS not found (128 KiB, EU). Put bios_CD_U.bin / bios_CD_E.bin / bios_CD_J.bin in /sys",
                hasOtherRegionBios = false
            )
        )
        assertEquals(
            "sega_bios_missing:JP",
            segaCdMissingBiosToastKey(
                "Sega CD BIOS not found (128 KiB, JP). Put bios_CD_U.bin / bios_CD_E.bin / bios_CD_J.bin in /sys",
                hasOtherRegionBios = false
            )
        )
    }

    @Test fun mapsWrongRegionKeyWhenOtherBiosInstalled() {
        assertEquals(
            "sega_bios_wrong_region:US",
            segaCdMissingBiosToastKey(
                "Sega CD BIOS not found (128 KiB, US). Put bios_CD_U.bin / bios_CD_E.bin / bios_CD_J.bin in /sys",
                hasOtherRegionBios = true
            )
        )
        assertEquals(
            "sega_bios_wrong_region:EU",
            segaCdMissingBiosToastKey(
                "Sega CD BIOS not found (128 KiB, EU). Put bios_CD_U.bin / bios_CD_E.bin / bios_CD_J.bin in /sys",
                hasOtherRegionBios = true
            )
        )
        assertEquals(
            "sega_bios_wrong_region:JP",
            segaCdMissingBiosToastKey(
                "Sega CD BIOS not found (128 KiB, JP). Put bios_CD_U.bin / bios_CD_E.bin / bios_CD_J.bin in /sys",
                hasOtherRegionBios = true
            )
        )
    }

    @Test fun fallsBackToGenericKeyWhenRegionIsAbsent() {
        assertEquals("sega_bios_missing", segaCdMissingBiosToastKey(null, hasOtherRegionBios = false))
        assertEquals("sega_bios_missing", segaCdMissingBiosToastKey("Sega CD BIOS missing", hasOtherRegionBios = true))
    }
}
