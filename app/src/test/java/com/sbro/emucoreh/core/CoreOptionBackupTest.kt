package com.sbro.emucoreh.core

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class CoreOptionBackupTest {
    @Test fun onlyKnownFlycastOptionsAreRestored() {
        val incoming = JSONObject()
            .put("reicast_region", "Japan")
            .put("not_a_core_option", "x")
            .put("reicast_enable_dsp", "y".repeat(5000))
            .put("reicast_language", 3)
        assertEquals(mapOf("reicast_region" to "Japan"), CoreOptionStore.importableEntries(incoming))
    }
}
