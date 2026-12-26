// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: LicenseRef-EmuCoreH-Proprietary
package com.sbro.emucoreh.core

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.roundToLong

/**
 * Decides when each frame is to appear. Shown as soon as it is ready, a frame that took a little
 * longer misses a refresh and the next one comes early, although the game runs evenly. A fixed time
 * after the start of the frame, long enough for nearly all of them, gives equal steps.
 *
 * That time can still fall right between two refreshes and go to one or the other in turn. Where the
 * display shows every picture for a whole number of refreshes, the frame is given a refresh of its own,
 * and the count only changes when the game and the display have moved apart by most of one.
 */
internal class PresentSchedule {
    private val spans = LongArray(WINDOW)
    private var count = 0
    private var periodNanos = 0L
    private var delayNanos = 0L
    private var lastRefreshNanos = 0L

    /** When the frame that was due to start at [dueNanos] should appear; 0 for at once. */
    fun presentTime(dueNanos: Long, period: Long, grid: VsyncGrid? = null): Long {
        if (dueNanos <= 0L || period <= 0L) {
            reset()
            return 0L
        }
        if (abs(period - periodNanos) > periodNanos / 20) {
            reset()
            periodNanos = period
        }
        if (delayNanos == 0L) {
            lastRefreshNanos = 0L
            return 0L
        }
        return refreshTime(dueNanos + delayNanos + (grid?.leadNanos ?: 0L), grid)
    }

    private fun refreshTime(wanted: Long, grid: VsyncGrid?): Long {
        val step = grid?.periodNanos ?: 0.0
        val refreshes = if (step > 0.0) (periodNanos / step).roundToLong() else 0L
        if (grid == null || refreshes < 1L || abs(periodNanos - refreshes * step) > step * 0.02 ||
            abs(wanted - grid.anchorNanos) > MAX_AGE_NANOS) {
            lastRefreshNanos = 0L
            return wanted
        }
        fun at(index: Long) = grid.anchorNanos + (index * step).roundToLong()
        var refresh = at(((lastRefreshNanos + refreshes * step - grid.anchorNanos) / step).roundToLong())
        val late = refresh - wanted
        if (lastRefreshNanos == 0L || late < -minOf(step / 4, EARLY_NANOS) || late > step * 1.25) {
            refresh = at(ceil((wanted - grid.anchorNanos) / step).toLong())
        }
        lastRefreshNanos = refresh
        // The middle of the time before it, so that no rounding moves the frame to its neighbour.
        return refresh - (step / 2).roundToLong()
    }

    /** A frame was finished, by the GPU too, [spanNanos] after it was due to start. */
    fun frameTook(spanNanos: Long) {
        if (periodNanos == 0L) return
        spans[count % WINDOW] = spanNanos
        count++
        if (count % REVIEW != 0) return
        val known = minOf(count, WINDOW)
        val sorted = spans.copyOf(known).apply { sort() }
        val wanted = sorted[known * 95 / 100] + MARGIN_NANOS
        // The GPU may still draw one frame while the next one runs, but a game that cannot keep up at all
        // has no time to give away. One that draws a new picture every third frame can: only that frame is
        // long, and the two after it make up for it.
        val keepsUp = sorted[known / 2] + MARGIN_NANOS <= periodNanos
        val limit = if (keepsUp) periodNanos * 7 / 4 else periodNanos * 5 / 4
        val next = if (wanted >= limit) 0L else wanted
        // Every change is an uneven step itself.
        if (next == 0L || next > delayNanos || delayNanos - next > KEEP_NANOS) delayNanos = next
    }

    fun reset() {
        count = 0
        periodNanos = 0L
        delayNanos = 0L
        lastRefreshNanos = 0L
    }

    private companion object {
        const val WINDOW = 240
        const val REVIEW = 60
        const val MARGIN_NANOS = 2_500_000L
        const val KEEP_NANOS = 2_000_000L
        const val EARLY_NANOS = 2_000_000.0
        const val MAX_AGE_NANOS = 5_000_000_000L
    }
}
