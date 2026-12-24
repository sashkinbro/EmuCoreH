package com.sbro.emucoreh.core

import org.junit.Assert.*
import org.junit.Test

class SegaOptionNamespaceTest {
    @Test fun commonOptionsAreIndependentAcrossSelectedSystems() {
        assertNotEquals(segaOptionStorageKey(EmulationPlatform.GENESIS, "ech_md_region"),
            segaOptionStorageKey(EmulationPlatform.GAME_GEAR, "ech_md_region"))
        val saved = mapOf(segaOptionStorageKey(EmulationPlatform.GENESIS, "ech_md_region") to "japan")
        assertNull(saved[segaOptionStorageKey(EmulationPlatform.SEGA_CD, "ech_md_region")])
    }
}
