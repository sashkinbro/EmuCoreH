// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: LicenseRef-EmuCoreH-Proprietary
package com.sbro.emucoreh.core

import android.content.Context
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Choreographer
import android.view.Display
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * The moments at which the display shows a new picture: [anchorNanos] plus any number of periods.
 * A picture must be finished [leadNanos] before, because Android composes the screen from it first.
 */
internal data class VsyncGrid(val anchorNanos: Long, val periodNanos: Double, val leadNanos: Long = 0L)

/** Works out the period from two moments and the rate the system names. */
internal object VsyncMath {
    fun next(previous: VsyncGrid?, vsyncNanos: Long, refreshRate: Float, leadNanos: Long = 0L): VsyncGrid? {
        if (!refreshRate.isFinite() || refreshRate < 20f || refreshRate > 500f) return null
        val nominal = 1_000_000_000.0 / refreshRate
        val lead = leadNanos.coerceIn(0L, (nominal * 3).toLong())
        val elapsed = vsyncNanos - (previous?.anchorNanos ?: return VsyncGrid(vsyncNanos, nominal, lead))
        val count = (elapsed / nominal).roundToLong()
        if (count !in 1..MAX_COUNT) return VsyncGrid(vsyncNanos, nominal, lead)
        val measured = elapsed / count.toDouble()
        // Anything else is a change of the display mode in between.
        return VsyncGrid(vsyncNanos, if (abs(measured - nominal) < nominal * 0.002) measured else nominal, lead)
    }

    private const val MAX_COUNT = 1_000L
}

/** Asks the display about once a second where its refreshes are. */
internal class VsyncClock(context: Context) {
    @Volatile var grid: VsyncGrid? = null
        private set
    @Volatile private var running = true
    private val handler = Handler(Looper.getMainLooper())
    private val display = (context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager)
        ?.getDisplay(Display.DEFAULT_DISPLAY)
    private val question = Runnable { ask() }

    fun start() {
        handler.post(question)
    }

    fun stop() {
        running = false
        grid = null
        handler.removeCallbacks(question)
    }

    private fun ask() {
        if (!running) return
        val choreographer = Choreographer.getInstance()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            choreographer.postVsyncCallback { data ->
                val frame = data.preferredFrameTimeline
                answer(frame.expectedPresentationTimeNanos, frame.expectedPresentationTimeNanos - frame.deadlineNanos)
            }
        } else {
            choreographer.postFrameCallback { time -> 
                answer(time - (display?.appVsyncOffsetNanos ?: 0L), display?.presentationDeadlineNanos ?: 0L)
            }
        }
    }

    private fun answer(vsyncNanos: Long, leadNanos: Long) {
        if (!running) return
        grid = VsyncMath.next(grid, vsyncNanos, display?.refreshRate ?: 0f, leadNanos)
        handler.postDelayed(question, 1_000L)
    }
}
