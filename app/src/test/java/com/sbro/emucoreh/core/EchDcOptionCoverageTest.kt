package com.sbro.emucoreh.core

import org.junit.Assert.*
import org.junit.Test

class EchDcOptionCoverageTest {
    @Test fun legacyHlePreferencesCannotRestoreBioslessBoot() {
        val key = EchDcCoreOptions.HLE_BIOS_KEY
        assertFalse(EchDcCoreOptions.systemOptions().any { it.key == key })
        assertFalse(EchDcCoreOptions.gameMenuEmulationOptions().any { it.key == key })
        assertFalse(EchDcCoreOptions.supportsGameOverride(key))
        assertTrue(EchDcCoreOptions.isManagedKey(key))
        assertFalse(EchDcCoreOptions.startupOptions(mapOf(key to "enabled"),
            mapOf(key to "enabled")).containsKey(key))
    }
    @Test fun consecutiveGameLaunchesRestoreUnconfiguredOptionsWithoutShadowingManagedSettings() {
        val native = mutableMapOf<String, String>()
        native.putAll(EchDcCoreOptions.startupOptions(emptyMap(), mapOf(
            "ech_dc_frame_skipping" to "3", "ech_dc_region" to "Japan")))
        assertEquals("3", native["ech_dc_frame_skipping"])
        native.putAll(EchDcCoreOptions.startupOptions(emptyMap(), emptyMap()))
        assertEquals(EchDcCoreOptions.option("ech_dc_frame_skipping")!!.defaultValue,
            native["ech_dc_frame_skipping"])
        assertEquals(EchDcCoreOptions.option("ech_dc_region")!!.defaultValue, native["ech_dc_region"])
        for (key in listOf(EchDcCoreOptions.INTERNAL_RESOLUTION_KEY, EchDcCoreOptions.HLE_BIOS_KEY,
            "ech_dc_custom_textures", "ech_dc_preload_custom_textures")) {
            assertFalse("Managed $key must keep its separate runtime path", native.containsKey(key))
        }
    }

    @Test fun gameMenusIncludeTheSameCoreOptionsAsSettingsWithoutDuplicateResolution() {
        val emulation = EchDcCoreOptions.gameMenuEmulationOptions().map { it.key }.toSet()
        val expected = EchDcCoreOptions.systemOptions() + EchDcCoreOptions.performanceOptions() +
            EchDcCoreOptions.hacksOptions() + EchDcCoreOptions.vmuOptions() + EchDcCoreOptions.networkOptions()
        assertEquals(expected.map { it.key }.toSet(), emulation)
        val controls = EchDcCoreOptions.gameMenuControlsOptions().map { it.key }.toSet()
        assertEquals((EchDcCoreOptions.inputOptions() + EchDcCoreOptions.expansionsOptions()).map { it.key }.toSet(), controls)
        assertFalse(EchDcCoreOptions.gameMenuGraphicsOptions().any { it.key == EchDcCoreOptions.INTERNAL_RESOLUTION_KEY })
    }

    @Test fun gameOverridesWinBeforeCoreBootAndInvalidValuesAreIgnored() {
        val result = EchDcCoreOptions.startupOptions(
            mapOf("ech_dc_region" to "USA", "ech_dc_language" to "English"),
            mapOf("ech_dc_region" to "Japan", "ech_dc_language" to "not-a-language", "unknown_key" to "x")
        )
        assertEquals("Japan", result["ech_dc_region"])
        assertEquals("English", result["ech_dc_language"])
        assertFalse(result.containsKey("unknown_key"))
        assertTrue(EchDcCoreOptions.supportsGameOverride("ech_dc_custom_textures"))
        assertFalse(EchDcCoreOptions.supportsGameOverride(EchDcCoreOptions.INTERNAL_RESOLUTION_KEY))
    }
}
