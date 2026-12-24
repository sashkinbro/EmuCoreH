package com.sbro.emucoreh.core

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FrameThreadPlacementTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun leavesOutTheSmallestCores() {
        assertEquals(0xF0L, FrameThreadPlacement.coreMask(listOf(336L, 336L, 336L, 336L, 869L, 869L, 869L, 1024L)))
        assertEquals(0xFCL, FrameThreadPlacement.coreMask(listOf(379L, 379L, 867L, 867L, 867L, 867L, 867L, 1024L)))
    }

    @Test fun leavesAlikeCoresToTheScheduler() {
        assertEquals(0L, FrameThreadPlacement.coreMask(List(8) { 1024L }))
        // 6 + 2 cores of nearly the same speed.
        assertEquals(0L, FrameThreadPlacement.coreMask(List(6) { 792L } + List(2) { 1024L }))
    }

    @Test fun leavesTwoBigCoresToTheScheduler() {
        assertEquals(0L, FrameThreadPlacement.coreMask(List(6) { 400L } + List(2) { 1024L }))
    }

    @Test fun leavesUnknownCoresToTheScheduler() {
        assertEquals(0L, FrameThreadPlacement.coreMask(emptyList()))
        assertEquals(0L, FrameThreadPlacement.coreMask(listOf(336L, null, 869L, 869L, 1024L)))
        assertEquals(0L, FrameThreadPlacement.coreMask(listOf(0L, 869L, 869L, 1024L)))
    }

    @Test fun readsTheCapacityOfEveryCore() {
        listOf(336, 869, 1024).forEachIndexed { cpu, value -> write("cpu$cpu/cpu_capacity", "$value\n") }
        assertEquals(listOf(336L, 869L, 1024L), FrameThreadPlacement.readCapacities(folder.root))
    }

    @Test fun readsTheHighestClockWithoutCapacities() {
        listOf(2_000_000, 2_800_000).forEachIndexed { cpu, value -> write("cpu$cpu/cpufreq/cpuinfo_max_freq", "$value\n") }
        assertEquals(listOf(2_000_000L, 2_800_000L), FrameThreadPlacement.readCapacities(folder.root))
    }

    private fun write(path: String, text: String) = File(folder.root, path).run {
        parentFile!!.mkdirs()
        writeText(text)
    }
}
