// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: LicenseRef-EmuCoreH-Proprietary
package com.sbro.emucoreh.core

import android.app.Activity
import android.os.Build
import android.view.Display
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Puts the panel on a multiple of the game's frame rate. The announced frame rate is only a wish: a
 * 144 Hz tablet stayed at 144 with a 60 FPS game and showed its frames for two and three refreshes
 * in turn. A mode the window asks for is followed.
 *
 * Only modes that Android can change to without a visible interruption: a TV would go dark.
 */
internal object DisplayModeMatch {
    data class Mode(val id: Int, val rate: Float)

    /** The fastest mode that shows every frame equally long, or 0 to leave the choice to Android. */
    fun pick(contentRate: Float, modes: List<Mode>): Int {
        if (!contentRate.isFinite() || contentRate <= 1f || modes.size < 2) return 0
        return modes.filter { isMultiple(it.rate, contentRate) }.maxByOrNull { it.rate }?.id ?: 0
    }

    private fun isMultiple(rate: Float, contentRate: Float): Boolean {
        val times = (rate / contentRate).roundToInt()
        return times >= 1 && abs(rate - times * contentRate) <= 0.01f * rate
    }

    /** 0 takes the request back. */
    fun apply(activity: Activity, contentRate: Float) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val display = activity.display ?: return
        val wanted = pick(contentRate, seamlessModes(display))
        val attributes = activity.window.attributes
        if (attributes.preferredDisplayModeId == wanted) return
        attributes.preferredDisplayModeId = wanted
        activity.window.attributes = attributes
    }

    private fun seamlessModes(display: Display): List<Mode> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return emptyList()
        val current = display.mode
        val rates = current.alternativeRefreshRates
        return display.supportedModes.filter { mode ->
            mode.physicalWidth == current.physicalWidth && mode.physicalHeight == current.physicalHeight &&
                (mode.modeId == current.modeId || rates.any { abs(it - mode.refreshRate) < 0.01f })
        }.map { Mode(it.modeId, it.refreshRate) }
    }
}
