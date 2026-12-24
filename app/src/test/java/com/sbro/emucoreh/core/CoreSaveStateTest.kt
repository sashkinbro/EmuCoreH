package com.sbro.emucoreh.core

import org.junit.Assert.*
import org.junit.Test

class CoreSaveStateTest {
    @Test fun rawSaturnStatesCannotEnterEchDcAndWrappedStatesKeepCoreIdentity() {
        val saturn = "YSS".toByteArray() + byteArrayOf(1, 2, 0, 0, 0, 42)
        assertNull(CoreSaveState.unwrap(saturn, 0))
        val encoded = CoreSaveState.wrap(saturn, 3)
        assertArrayEquals(saturn, CoreSaveState.unwrap(encoded, 3))
        for (core in 0..2) assertNull(CoreSaveState.unwrap(encoded, core))
        val ech_ss = ByteArray(64).also { "MDFNSVST".toByteArray().copyInto(it) }
        assertNull(CoreSaveState.unwrap(ech_ss, 0))
        assertArrayEquals(ech_ss, CoreSaveState.unwrap(CoreSaveState.wrap(ech_ss, 3), 3))
    }
    private val payload = byteArrayOf(1, 7, 3, 9)

    @Test fun legacyEchDcStatesRemainCompatible() {
        val encoded = CoreSaveState.wrap(payload, 0)
        assertEquals(1, encoded[4].toInt())
        assertArrayEquals(payload, CoreSaveState.unwrap(encoded, 0))
        assertArrayEquals(payload, CoreSaveState.unwrap(payload, 0))
        assertNull(CoreSaveState.unwrap(encoded, 1))
        assertNull(CoreSaveState.unwrap(payload, 1))
    }

    @Test fun segaStatesCannotBeLoadedByEchDc() {
        val encoded = CoreSaveState.wrap(payload, 1)
        assertEquals(2, encoded[4].toInt())
        assertArrayEquals(payload, CoreSaveState.unwrap(encoded, 1))
        assertNull(CoreSaveState.unwrap(encoded, 0))
    }

    @Test fun headerAndOffsetDescribeTheSameFile() {
        for (core in intArrayOf(0, 1, 3)) {
            val file = CoreSaveState.header(core) + payload
            assertArrayEquals(CoreSaveState.wrap(payload, core), file)
            assertEquals(CoreSaveState.header(core).size, CoreSaveState.payloadOffset(file, core))
        }
        // A state of ECH-DC itself has no header of ours and is given to the core as a whole.
        assertEquals(0, CoreSaveState.payloadOffset(payload, 0))
        assertNull(CoreSaveState.payloadOffset(payload, 3))
        assertNull(CoreSaveState.payloadOffset(CoreSaveState.header(1), 1))
    }

    @Test fun rejectsTruncatedAndUnknownContainers() {
        val encoded = CoreSaveState.wrap(payload, 1)
        assertNull(CoreSaveState.unwrap(encoded.copyOf(9), 1))
        encoded[4] = 99
        assertNull(CoreSaveState.unwrap(encoded, 1))
    }
}
