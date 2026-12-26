// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.core

import java.io.File

/*
 * Keeps the frame thread off the smallest CPU cores.
 *
 * The scheduler sees a thread that is busy for a third of the time and may put
 * it on a small core, where one heavy frame then takes longer than its budget.
 * Le Mans 24 on a Snapdragon tablet: 95 % of the frames within 10.2 ms where
 * the scheduler likes, within 5.5 ms without the small cores; 99 % within
 * 16 ms against 7 ms. Threads the frame thread starts inherit the choice.
 */
internal object FrameThreadPlacement {
    /** With fewer cores left than this the threads would only get in each other's way. */
    const val MIN_REMAINING_CORES = 3

    /**
     * Bit i set: CPU i may run the frame thread. 0: leave it to the scheduler,
     * because the cores are alike, too few would remain or something is unknown.
     */
    fun coreMask(capacities: List<Long?>): Long {
        if (capacities.isEmpty() || capacities.size > Long.SIZE_BITS) return 0L
        val known = capacities.map { if (it == null || it <= 0L) return 0L else it }
        val smallest = known.min()
        if (known.max() * 2 < smallest * 3) return 0L
        val remaining = known.indices.filter { known[it] > smallest }
        if (remaining.size < MIN_REMAINING_CORES) return 0L
        return remaining.fold(0L) { mask, cpu -> mask or (1L shl cpu) }
    }

    /** Relative speed of every CPU: the kernel's capacity, or the highest clock where it has none. */
    fun readCapacities(root: File = File("/sys/devices/system/cpu")): List<Long?> {
        val cpus = generateSequence(0) { it + 1 }.map { File(root, "cpu$it") }
            .takeWhile { it.isDirectory }.toList()
        val capacities = cpus.map { readNumber(File(it, "cpu_capacity")) }
        if (capacities.all { it != null }) return capacities
        return cpus.map { readNumber(File(it, "cpufreq/cpuinfo_max_freq")) }
    }

    private fun readNumber(file: File): Long? = runCatching { file.readText().trim().toLong() }.getOrNull()

    /** For the thread that calls it. */
    fun applyToCurrentThread(bridge: NativeCoreBridge) {
        val mask = coreMask(readCapacities())
        if (mask != 0L) bridge.setCurrentThreadCores(mask)
    }
}
