package com.sbro.emucoreh.core

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class CoreOptionBackupTest {
    @Test fun onlyKnownEchDcOptionsAreRestored() {
        val incoming = JSONObject()
            .put("ech_dc_region", "Japan")
            .put("not_a_core_option", "x")
            .put("ech_dc_enable_dsp", "y".repeat(5000))
            .put("ech_dc_language", 3)
        assertEquals(mapOf("ech_dc_region" to "Japan"), CoreOptionStore.importableEntries(incoming))
    }
}
