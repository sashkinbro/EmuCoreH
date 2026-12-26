// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.core

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sign

/**
 * Gamepad stick shaping, in order:
 *  1. Negative deadzone: expands the raw input before the inner deadzone so the stick leaves it
 *     sooner (for pads or games that swallow small deflections). True centre still reads 0.
 *  2. Inner deadzone: ignores centre noise.
 *  3. Response curve: exponent on the magnitude; 1 is linear, above 1 gives finer control near
 *     the centre, below 1 reacts faster.
 *  4. Sensitivity: linear output scale.
 *  5. Anti-deadzone: lifts any non-zero output to a minimum, so a game with its own large
 *     deadzone responds the instant the stick moves. Centre (0) stays 0.
 */
internal fun shapeGamepadStickAxis(
    value: Float,
    deadzone: Float,
    sensitivity: Float,
    negativeDeadzone: Float = 0f,
    antiDeadzone: Float = 0f,
    curve: Float = 1f
): Float {
    val raw = value.coerceIn(-1f, 1f)
    val negative = negativeDeadzone.coerceIn(0f, 0.3f)
    val expanded = if (negative > 0f) (raw / (1f - negative)).coerceIn(-1f, 1f) else raw
    val safeDeadzone = deadzone.coerceIn(0f, 0.35f)
    val magnitude = abs(expanded)
    if (magnitude <= safeDeadzone) return 0f
    val normalized = ((magnitude - safeDeadzone) / (1f - safeDeadzone)).coerceIn(0f, 1f)
    val exponent = curve.coerceIn(0.5f, 2f)
    val curved = if (exponent != 1f) normalized.pow(exponent) else normalized
    val scaled = (curved * sign(expanded) * sensitivity.coerceIn(0.5f, 2f)).coerceIn(-1f, 1f)
    val anti = antiDeadzone.coerceIn(0f, 0.5f)
    if (anti <= 0f || scaled == 0f) return scaled
    return (sign(scaled) * (anti + abs(scaled) * (1f - anti))).coerceIn(-1f, 1f)
}

internal fun selectLightGunStick(
    activePorts: Set<Int>, padIndex: Int, aimSource: Int,
    left: Pair<Float, Float>, right: Pair<Float, Float>
): Pair<Float, Float>? {
    if (padIndex !in activePorts) return null
    return when (aimSource) {
        1 -> left
        2 -> right
        else -> null
    }
}

/**
 * Aim vector for the D-pad light gun source. Diagonals are normalized so
 * pressing two directions does not move the crosshair faster than a single
 * direction. Returns null while no direction is held.
 */
internal fun dpadAimVector(
    up: Boolean, down: Boolean, left: Boolean, right: Boolean
): Pair<Float, Float>? {
    val x = (if (right) 1f else 0f) - (if (left) 1f else 0f)
    val y = (if (down) 1f else 0f) - (if (up) 1f else 0f)
    if (x == 0f && y == 0f) return null
    if (x == 0f) return 0f to y
    if (y == 0f) return x to 0f
    val diagonal = 0.70710678f
    return x * diagonal to y * diagonal
}

internal class GyroLightGunAim {
    private var x = 0.5f
    private var y = 0.5f
    private var lastTimestampNs: Long? = null

    fun update(x: Float, y: Float, timestampNs: Long): Pair<Float, Float> {
        val dt = lastTimestampNs?.let { ((timestampNs - it) / 1_000_000_000f).coerceIn(0f, 0.05f) } ?: 0f
        lastTimestampNs = timestampNs
        this.x = (this.x + x.coerceIn(-1f, 1f) * dt * 1.05f).coerceIn(0f, 1f)
        this.y = (this.y + y.coerceIn(-1f, 1f) * dt * 1.05f).coerceIn(0f, 1f)
        return this.x to this.y
    }

    fun recenter() {
        x = 0.5f
        y = 0.5f
        lastTimestampNs = null
    }
}
