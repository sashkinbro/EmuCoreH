package com.sbro.emucoreh.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertArrayEquals
import org.junit.Test

class SegaCdBiosTest {
    private fun firmware(
        region: String = "U",
        title: String = "CD2 BOOT ROM"
    ) = ByteArray(SegaCdBios.SIZE).apply {
        "SEGA MEGA DRIVE ".toByteArray().copyInto(this, 0x100)
        title.toByteArray(Charsets.US_ASCII).copyInto(this, 0x120)
        region.toByteArray(Charsets.US_ASCII).copyInto(this, 0x1f0)
    }

    @Test fun detectsRegionalFirmwareFromHeaderRegardlessOfName() {
        assertEquals(SegaCdBios.Region.US, SegaCdBios.detectRegion(firmware("U")))
        assertEquals(SegaCdBios.Region.EU, SegaCdBios.detectRegion(firmware("E")))
        assertEquals(SegaCdBios.Region.JP, SegaCdBios.detectRegion(firmware("J")))
    }

    @Test fun detectsAllSegaCdHardwareAndMultiRegionHeaders() {
        assertEquals(setOf(SegaCdBios.Region.EU), SegaCdBios.detectRegions(firmware("E", "MEGA-CD BOOT ROM")))
        assertEquals(setOf(SegaCdBios.Region.US), SegaCdBios.detectRegions(firmware("U", "SEGACD BOOT ROM")))
        assertEquals(setOf(SegaCdBios.Region.US), SegaCdBios.detectRegions(firmware("U", "CDX BOOT ROM")))
        assertEquals(setOf(SegaCdBios.Region.JP), SegaCdBios.detectRegions(firmware("J", "WONDER-MEGA BOOTROM")))

        val shiftJisJp = firmware("J", "MEGA-CD BOOT ROM").apply {
            this[0x150] = 0x83.toByte()
            this[0x151] = 0x5A.toByte()
        }
        assertEquals(setOf(SegaCdBios.Region.JP), SegaCdBios.detectRegions(shiftJisJp))

        val regionFree = firmware("JUE", "CD2 BOOT ROM")
        assertEquals(
            setOf(SegaCdBios.Region.JP, SegaCdBios.Region.US, SegaCdBios.Region.EU),
            SegaCdBios.detectRegions(regionFree)
        )
        assertEquals(
            setOf(SegaCdBios.Region.JP, SegaCdBios.Region.US, SegaCdBios.Region.EU),
            SegaCdBios.detectRegions(firmware("F", "CD2 BOOT ROM"))
        )
    }

    @Test fun rejectsFlashRomCartridgeAndAmbiguousRegions() {
        assertNull(SegaCdBios.detectRegion(ByteArray(SegaCdBios.SIZE)))
        assertNull(SegaCdBios.detectRegion(firmware("U").apply { fill(0, 0x120, 0x150) }))
        assertNull(SegaCdBios.detectRegion(firmware("U").apply { this[0x1f1] = 'E'.code.toByte() }))
        assertNull(SegaCdBios.detectRegion(firmware("U").copyOf(SegaCdBios.SIZE - 1)))
        assertEquals(emptySet<SegaCdBios.Region>(), SegaCdBios.detectRegions(firmware("U", "SONIC THE HEDGEHOG")))
    }

    @Test fun normalizesWordSwappedDumpsBeforeInstallation() {
        val original = firmware("E", "MEGA-CD BOOT ROM")
        val swapped = original.copyOf().apply {
            for (i in indices step 2) { val first = this[i]; this[i] = this[i + 1]; this[i + 1] = first }
        }
        assertArrayEquals(original, SegaCdBios.normalizeDetected(swapped))
        assertNull(SegaCdBios.normalizeDetected(ByteArray(SegaCdBios.SIZE)))
    }

    @Test fun recognizesCanonicalNamesAndKnownAliases() {
        assertEquals(SegaCdBios.Region.US, SegaCdBios.regionForFileName("bios_CD_U.bin"))
        assertEquals(SegaCdBios.Region.US, SegaCdBios.regionForFileName("BIOS_CD_US.BIN"))
        assertEquals(SegaCdBios.Region.US, SegaCdBios.regionForFileName("scd_us.bin"))
        assertEquals(SegaCdBios.Region.EU, SegaCdBios.regionForFileName("bios_cd_eu.bin"))
        assertEquals(SegaCdBios.Region.JP, SegaCdBios.regionForFileName("bios_CD_J.bin"))
        assertEquals(SegaCdBios.Region.JP, SegaCdBios.regionForFileName("bios_jp.bin"))
    }

    @Test fun ignoresUnrelatedNames() {
        assertNull(SegaCdBios.regionForFileName("dc_flash.bin"))
        assertNull(SegaCdBios.regionForFileName("32X_G_BIOS.bin"))
        assertNull(SegaCdBios.regionForFileName(null))
    }
}
