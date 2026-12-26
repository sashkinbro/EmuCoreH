// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: LicenseRef-EmuCoreH-Proprietary
package com.sbro.emucoreh.core

import kotlin.math.abs

/**
 * Decides which frame rate to announce to the display. A panel at 90 or 144 Hz shows a 59.94 FPS
 * game in uneven steps, and so does a 60 Hz one with a 50 Hz game.
 */
internal class DisplayRateHint {
    private var announced = 0.0
    private var candidate = 0.0
    private var candidateSinceNanos = 0L

    /** The rate to announce now, or null when nothing changes. */
    fun update(refreshRate: Double, runRate: Double, speed: Double, nowNanos: Long): Double? {
        val rate = contentRate(refreshRate, runRate) * speed
        if (!rate.isFinite() || rate <= 1.0) return null
        if (!near(rate, candidate)) {
            candidate = rate
            candidateSinceNanos = nowNanos
        }
        // Switching the panel is visible, so a passing change must not do it.
        if (near(candidate, announced) || nowNanos - candidateSinceNanos < STABLE_NANOS) return null
        announced = candidate
        return announced
    }

    companion object {
        private const val STABLE_NANOS = 1_000_000_000L

        /**
         * A scene at 30 or 20 FPS still runs on the console's refresh rate, and that is the one to
         * keep. Where the reported rate is wrong (some arcade boards), the measured one counts.
         */
        fun contentRate(refreshRate: Double, runRate: Double): Double =
            if ((1..4).any { near(runRate * it, refreshRate) }) refreshRate else runRate

        private fun near(a: Double, b: Double) = abs(a - b) <= 0.005 * b
    }
}
