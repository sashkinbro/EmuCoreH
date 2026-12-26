// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.ui.emulation

/** How far the game is from its full speed, for the color of the monitoring overlay. */
enum class EmulationSpeedLevel { Low, Reduced, Full, Fast, Turbo }

private const val DEFAULT_TARGET_RATE = 60f
private const val REDUCED_FROM_LOST_FRAMES = 3f
private const val LOW_FROM_LOST_FRAMES = 5f
private const val FAST_FROM_EXTRA_FRAMES = 3f
private const val TURBO_FROM_PERCENT = 110f

// The rate always wavers by a frame or so. Leaving a level takes this many frames more than entering it.
private const val LEVEL_MARGIN_FRAMES = 1f

private val targetRate = Regex("Target:\\s*([0-9]+(?:\\.[0-9]+)?)")

/**
 * The level by the frames per second lost against the rate of the game (50 or 60), not by a percentage: one lost
 * frame is no problem worth a warning color.
 */
internal fun emulationSpeedLevel(
    speedPercent: Float,
    overlayText: String,
    previous: EmulationSpeedLevel
): EmulationSpeedLevel {
    if (speedPercent <= 0f) return previous
    val fullRate = targetRate.find(overlayText)?.groupValues?.get(1)?.toFloatOrNull()?.takeIf { it > 0f }
        ?: DEFAULT_TARGET_RATE
    val lost = (100f - speedPercent) * fullRate / 100f

    fun from(limit: Float, held: Boolean) = if (held) limit - LEVEL_MARGIN_FRAMES else limit
    return when {
        lost >= from(LOW_FROM_LOST_FRAMES, previous == EmulationSpeedLevel.Low) -> EmulationSpeedLevel.Low
        lost >= from(REDUCED_FROM_LOST_FRAMES, previous <= EmulationSpeedLevel.Reduced) -> EmulationSpeedLevel.Reduced
        speedPercent > TURBO_FROM_PERCENT -> EmulationSpeedLevel.Turbo
        -lost >= from(FAST_FROM_EXTRA_FRAMES, previous >= EmulationSpeedLevel.Fast) -> EmulationSpeedLevel.Fast
        else -> EmulationSpeedLevel.Full
    }
}
