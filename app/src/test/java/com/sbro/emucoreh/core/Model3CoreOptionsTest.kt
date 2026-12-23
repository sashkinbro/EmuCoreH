package com.sbro.emucoreh.core

import org.junit.Assert.*
import org.junit.Test

class Model3CoreOptionsTest {
    private val key = Model3CoreOptions.CPU_RECOMPILER_KEY

    @Test fun recompilerIsOffUnlessAskedFor() {
        val options = Model3CoreOptions.options()
        assertEquals("disabled", options.single { it.key == key }.defaultValue)
        assertEquals("disabled", ConsoleCoreOptions.launchValues(options, emptyMap(), emptyMap())[key])
        assertTrue(Model3CoreOptions.options(liveOnly = true).isEmpty())
        assertTrue(ConsoleCoreOptions.needsRestartNote(key))
    }

    @Test fun gameValueWinsOverTheGlobalOneInBothDirections() {
        val options = Model3CoreOptions.options()
        assertEquals("enabled", ConsoleCoreOptions.launchValues(options, mapOf(key to "enabled"), emptyMap())[key])
        assertEquals("disabled", ConsoleCoreOptions.launchValues(options, mapOf(key to "enabled"), mapOf(key to "disabled"))[key])
        assertEquals("enabled", ConsoleCoreOptions.launchValues(options, mapOf(key to "disabled"), mapOf(key to "enabled"))[key])
        assertEquals("disabled", ConsoleCoreOptions.launchValues(options, emptyMap(), mapOf(key to "nonsense"))[key])
    }

    @Test fun keysBelongToTheirCore() {
        assertEquals(EmulationPlatform.MODEL_3, ConsoleCoreOptions.ownerOf(key, EmulationPlatform.GENESIS))
        assertEquals(EmulationPlatform.SATURN, ConsoleCoreOptions.ownerOf("beetle_saturn_cart", EmulationPlatform.GENESIS))
        assertEquals(EmulationPlatform.SEGA_32X, ConsoleCoreOptions.ownerOf("jgenesis_region", EmulationPlatform.SEGA_32X))
        assertNull(ConsoleCoreOptions.ownerOf("reicast_region", EmulationPlatform.GENESIS))
        for (platform in EmulationPlatform.entries.filter { it.coreId != 0 })
            for (option in ConsoleCoreOptions.options(platform))
                assertEquals(platform, ConsoleCoreOptions.ownerOf(option.key, platform))
        assertTrue(ConsoleCoreOptions.options(EmulationPlatform.DREAMCAST).isEmpty())
    }
}
