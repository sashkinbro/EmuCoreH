package com.sbro.emucoreh.core

import org.junit.Assert.*
import org.junit.Test

class SaturnCoreOptionsTest {
    @Test fun coreDefaultsAndOnlyActuallyLiveOptionsAreExposed() {
        val options = SaturnCoreOptions.options().associateBy { it.key }
        assertEquals("Auto Detect", options.getValue("ech_ss_cart").defaultValue)
        assertEquals("Auto Detect", options.getValue("ech_ss_region").defaultValue)
        assertEquals("english", options.getValue("ech_ss_autortc_lang").defaultValue)
        assertEquals("disabled", options.getValue("ech_ss_cdimagecache").defaultValue)
        assertEquals("disabled", options.getValue("ech_ss_midsync").defaultValue)
        assertEquals(listOf("ech_ss_midsync"), SaturnCoreOptions.options(liveOnly = true).map { it.key })
        assertTrue(SaturnCoreOptions.requiresRestart("ech_ss_cart"))
        assertTrue(SaturnCoreOptions.requiresRestart("ech_ss_region"))
        assertTrue(SaturnCoreOptions.requiresRestart("ech_ss_autortc_lang"))
        assertTrue(SaturnCoreOptions.requiresRestart("ech_ss_cdimagecache"))
        assertFalse(SaturnCoreOptions.requiresRestart("ech_ss_midsync"))
        assertTrue(SaturnCoreOptions.options(EmulationPlatform.GENESIS).isEmpty())
        assertFalse(options.containsKey("yabasanshiro_force_hle_bios"))
        assertFalse(options.containsKey("yabasanshiro_frameskip"))
        for (option in options.values) assertTrue(option.choices.any { it.value == option.defaultValue })
    }
}
