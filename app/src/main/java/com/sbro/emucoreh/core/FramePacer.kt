// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.core

import kotlin.math.ceil

/** Keeps frame deadlines steady across scheduler jitter and drops long-stall debt. */
internal class FramePacer {
    private var lastStartNanos: Long? = null
    private var deadlineNanos: Long? = null
    private var periodNanos = 0L

    /** When the last frame was due to start, 0 before the first one. */
    var dueNanos = 0L
        private set

    fun remainingNanos(nowNanos: Long, framesPerSecond: Double): Long {
        if (!framesPerSecond.isFinite() || framesPerSecond <= 0.0) return 0L
        val period = ceil(1_000_000_000.0 / framesPerSecond).toLong()
        if (period != periodNanos) {
            // Audio batches alternate by a sample due to rounding. Preserve
            // deadline debt for small changes so scheduler jitter cannot drift.
            deadlineNanos = if (periodNanos > 0L &&
                kotlin.math.abs(period - periodNanos) < periodNanos / 20) {
                deadlineNanos?.plus(period - periodNanos)
            } else {
                lastStartNanos?.plus(period)
            }
            periodNanos = period
        }
        val earliest = lastStartNanos?.plus(periodNanos / 2) ?: nowNanos
        return (maxOf(deadlineNanos ?: nowNanos, earliest) - nowNanos).coerceAtLeast(0L)
    }

    fun frameStarted(nowNanos: Long) {
        lastStartNanos = nowNanos
        val deadline = deadlineNanos
        deadlineNanos = if (deadline == null || nowNanos - deadline >= periodNanos * 4) {
            dueNanos = nowNanos
            nowNanos + periodNanos
        } else {
            dueNanos = deadline
            deadline + periodNanos
        }
    }

    fun reset() {
        lastStartNanos = null
        deadlineNanos = null
        dueNanos = 0L
        periodNanos = 0L
    }
}
