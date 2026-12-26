// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.ui.common.helppreview

import android.graphics.Canvas
import com.sbro.emucoreh.R
import com.sbro.emucoreh.ui.common.helppreview.AudioAppKit.AMBER
import com.sbro.emucoreh.ui.common.helppreview.AudioAppKit.BLUE
import com.sbro.emucoreh.ui.common.helppreview.AudioAppKit.FAINT
import com.sbro.emucoreh.ui.common.helppreview.AudioAppKit.INK
import com.sbro.emucoreh.ui.common.helppreview.AudioAppKit.MUTED
import com.sbro.emucoreh.ui.common.helppreview.AudioAppKit.ORANGE
import com.sbro.emucoreh.ui.common.helppreview.AudioAppKit.PANEL_HI
import com.sbro.emucoreh.ui.common.helppreview.AudioAppKit.RED
import com.sbro.emucoreh.ui.common.helppreview.AudioAppKit.TEAL
import com.sbro.emucoreh.ui.common.helppreview.AudioAppKit.alpha
import com.sbro.emucoreh.ui.common.helppreview.AudioAppKit.chip
import com.sbro.emucoreh.ui.common.helppreview.AudioAppKit.dot
import com.sbro.emucoreh.ui.common.helppreview.AudioAppKit.frac
import com.sbro.emucoreh.ui.common.helppreview.AudioAppKit.glow
import com.sbro.emucoreh.ui.common.helppreview.AudioAppKit.line
import com.sbro.emucoreh.ui.common.helppreview.AudioAppKit.mix
import com.sbro.emucoreh.ui.common.helppreview.AudioAppKit.path
import com.sbro.emucoreh.ui.common.helppreview.AudioAppKit.rr
import com.sbro.emucoreh.ui.common.helppreview.AudioAppKit.smooth
import com.sbro.emucoreh.ui.common.helppreview.AudioAppKit.stroke
import kotlin.math.abs
import kotlin.math.sin

// ---- Shared audio pieces ------------------------------------------------------------------------

/** A rich music-like aaSignal at time [x] (seconds), normalised to about -1..1. [detail] 0..1 adds overtones. */
private fun aaSignal(x: Float, detail: Float): Float {
    val env = 0.55f + 0.45f * sin(x * 1.7f) * sin(x * 0.63f + 1f)
    return env * (sin(x * 9f) * 0.62f + sin(x * 23f + 1.3f) * 0.25f * detail + sin(x * 41f + 0.4f) * 0.13f * detail)
}

/**
 * A scrolling waveform between [x0] and [x1] centred on [cy]. Each column shows the aaSignal at
 * `t - distance`, so it streams from left to right like a aaScope. [ampAt] can carve gaps or spikes.
 */
private inline fun aaScope(
    c: Canvas, x0: Float, x1: Float, cy: Float, amp: Float, t: Float, detail: Float, color: Int, width: Float,
    speed: Float = 1f, span: Float = 0.9f, ampAt: (Float) -> Float = { 1f }
) {
    path.reset()
    val steps = 150
    for (i in 0..steps) {
        val f = i / steps.toFloat()
        val tx = (t - (1f - f) * span) * speed
        val taper = smooth(0f, 0.06f, f) * smooth(1f, 0.94f, f)
        val y = cy - amp * taper * ampAt(f) * aaSignal(tx * 3f, detail)
        val x = x0 + (x1 - x0) * f
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    stroke.color = color
    stroke.strokeWidth = width
    c.drawPath(path, stroke)
}

/** A speaker with sound arcs whose strength follows [level]. */
private fun aaLoudSpeaker(c: Canvas, x: Float, y: Float, s: Float, t: Float, level: Float, color: Int = INK) {
    glow(c, x, y, s * 1.1f, TEAL, 0.35f + level * 0.6f)
    AudioAppKit.speaker(c, x, y, s, color)
    if (level > 0.02f) AudioAppKit.soundArcs(c, x + s * 0.12f, y, s, TEAL, 3, frac(t * 1.1f), level.coerceIn(0f, 1f))
}

/** A horizontal aaSlider with a filled part, a knob and a value chip. */
private fun aaSlider(c: Canvas, x0: Float, x1: Float, y: Float, value: Float, color: Int, valueText: String, h: Float, dim: Float = 0f) {
    val th = h * 0.022f
    rr(c, x0, y - th, x1, y + th, th, FAINT)
    val kx = x0 + (x1 - x0) * value
    rr(c, x0, y - th, kx, y + th, th, alpha(color, 1f - dim * 0.6f))
    glow(c, kx, y, h * 0.06f, color, 1f - dim)
    dot(c, kx, y, h * 0.038f, mix(INK, MUTED, dim))
    chip(c, valueText, x1 + h * 0.21f, y, h * 0.06f, INK, PANEL_HI)
}

/** A small level aaMeter: [n] bars that bounce with the music, scaled by [level]. */
private fun aaMeter(c: Canvas, right: Float, bottom: Float, h: Float, t: Float, level: Float, n: Int = 6) {
    val bw = h * 0.03f
    val x = right - n * bw * 1.6f
    for (i in 0 until n) {
        val v = level * (0.35f + 0.65f * abs(sin(t * (2.3f + i * 1.37f) + i * 2.1f)))
        val bh = h * 0.28f * v
        val col = if (v > 0.82f) ORANGE else if (v > 0.6f) AMBER else TEAL
        rr(c, x + i * bw * 1.6f, bottom - bh, x + i * bw * 1.6f + bw, bottom, bw * 0.4f, col)
    }
}

/**
 * The delay from a button press to the sound: a pad button lights up, a pulse runs along a ruler, the
 * speaker answers. [latency] is the delay as a share of the 2-second loop; [crackle] adds dropouts.
 */
private fun aaPressToSound(c: Canvas, w: Float, h: Float, t: Float, latency: Float, ms: String, crackle: Boolean) {
    val p = frac(t / 2f)
    val press = 0.08f
    val arrive = press + latency
    val bx = w * 0.13f
    val sx = w * 0.86f
    val y = h * 0.42f
    // The button being pressed.
    val pressed = AudioAppKit.window(p, press - 0.01f, press, press + 0.08f, press + 0.16f)
    glow(c, bx, y, h * 0.2f, BLUE, 0.4f + pressed)
    dot(c, bx, y + h * 0.015f, h * 0.1f, 0xFF0A0F16.toInt())
    dot(c, bx, y + h * 0.01f * pressed, h * 0.1f, mix(0xFF2A3646.toInt(), 0xFF35507A.toInt(), pressed))
    AudioAppKit.faceGlyph(c, 1, bx, y + h * 0.01f * pressed, h * 0.13f, mix(0xFFFF6B6B.toInt(), INK, pressed * 0.5f), h * 0.016f)
    // The ruler with the travelling pulse.
    val rx0 = bx + h * 0.16f
    val rx1 = sx - h * 0.16f
    line(c, rx0, y, rx1, y, FAINT, h * 0.012f)
    for (i in 0..10) {
        val x = rx0 + (rx1 - rx0) * i / 10f
        line(c, x, y - h * 0.025f, x, y + h * 0.025f, FAINT, h * 0.008f)
    }
    if (p in press..arrive) {
        val k = (p - press) / (arrive - press)
        val x = rx0 + (rx1 - rx0) * k
        line(c, rx0, y, x, y, alpha(AMBER, 0.8f), h * 0.014f)
        glow(c, x, y, h * 0.07f, AMBER, 1.2f)
        dot(c, x, y, h * 0.02f, 0xFFFFF1C9.toInt())
    } else if (p > arrive) {
        line(c, rx0, y, rx1, y, alpha(AMBER, 0.5f * (1f - smooth(arrive, arrive + 0.25f, p))), h * 0.014f)
    }
    val sounding = AudioAppKit.window(p, arrive, arrive + 0.02f, arrive + 0.3f, arrive + 0.45f)
    aaLoudSpeaker(c, sx, y, h * 0.2f, t, sounding)
    chip(c, ms, (rx0 + rx1) / 2f, y - h * 0.13f, h * 0.06f, INK, alpha(AMBER, 0.28f))
    // The sound itself, below: clean, or with dropouts when the device buffer is too small.
    val wy = h * 0.76f
    aaScope(c, w * 0.08f, w * 0.92f, wy, h * 0.11f, t, 0.8f, alpha(TEAL, 0.9f), h * 0.011f) { f ->
        if (!crackle) 1f else {
            val g = frac(f * 3.2f - t * 0.7f)
            if (g < 0.07f) 0f else 1f
        }
    }
    if (crackle) {
        for (i in 0 until 3) {
            val f = frac((i + t * 0.7f) / 3.2f)
            val x = w * 0.08f + w * 0.84f * f
            if (f > 0.05f && f < 0.95f) {
                line(c, x, wy - h * 0.12f, x + h * 0.02f, wy + h * 0.1f, RED, h * 0.01f)
                glow(c, x, wy, h * 0.05f, RED, 0.8f)
            }
        }
    }
}

// ---- Drawers ------------------------------------------------------------------------------------

/** Volume and fast-forward volume: the same music at a low and at a high level. */
private fun aaVolumeDrawer(fastForward: Boolean) = PreviewDrawer { c, w, h, t, after, _, d ->
    AudioAppKit.backdrop(c, w, h, d)
    val level = if (after) 1f else 0.3f
    val y = h * 0.4f
    aaLoudSpeaker(c, w * 0.13f, y, h * 0.22f, t, level)
    if (fastForward) {
        dot(c, w * 0.13f + h * 0.12f, y - h * 0.16f, h * 0.07f, AMBER)
        AudioAppKit.fastForward(c, w * 0.13f + h * 0.12f, y - h * 0.16f, h * 0.09f, 0xFF231A08.toInt())
    }
    val speed = if (fastForward) 2.6f else 1f
    aaScope(c, w * 0.28f, w * 0.78f, y, h * 0.24f * level, t, 0.8f, TEAL, h * 0.013f, speed)
    aaMeter(c, w * 0.95f, y + h * 0.16f, h, t * speed, level)
    aaSlider(c, w * 0.1f, w * 0.78f, h * 0.8f, if (after) 1f else 0.3f, TEAL, if (after) "100%" else "30%", h)
}

/** Mute: the sound stops, but the volume aaSlider keeps its saved level. */
private val aaAudioMute = PreviewDrawer { c, w, h, t, after, _, d ->
    AudioAppKit.backdrop(c, w, h, d)
    val y = h * 0.4f
    if (after) {
        AudioAppKit.speaker(c, w * 0.13f, y, h * 0.22f, MUTED)
        AudioAppKit.cross(c, w * 0.13f + h * 0.13f, y, h * 0.12f, RED, h * 0.022f)
        line(c, w * 0.28f, y, w * 0.78f, y, alpha(MUTED, 0.6f), h * 0.01f)
    } else {
        aaLoudSpeaker(c, w * 0.13f, y, h * 0.22f, t, 0.85f)
        aaScope(c, w * 0.28f, w * 0.78f, y, h * 0.2f, t, 0.8f, TEAL, h * 0.013f)
    }
    aaMeter(c, w * 0.95f, y + h * 0.16f, h, t, if (after) 0.02f else 0.85f)
    aaSlider(c, w * 0.1f, w * 0.78f, h * 0.8f, 0.8f, TEAL, "80%", h, dim = if (after) 1f else 0f)
}

/** A ruler from the left edge whose length is the added delay, with its value. */
private fun aaDelayBar(c: Canvas, w: Float, h: Float, ly: Float, length: Float, ms: String) {
    val lx0 = w * 0.1f
    val lx1 = lx0 + length * w
    line(c, lx0, ly, lx1, ly, alpha(AMBER, 0.8f), h * 0.014f)
    line(c, lx0, ly - h * 0.05f, lx0, ly + h * 0.05f, AMBER, h * 0.012f)
    line(c, lx1, ly - h * 0.05f, lx1, ly + h * 0.05f, AMBER, h * 0.012f)
    chip(c, ms, lx1 + h * 0.3f, ly, h * 0.07f, INK, PANEL_HI)
}

/** Minimal output latency: off = latency set by hand on a aaSlider; on = Android picks a tiny burst-sized buffer. */
private val aaAudioMinimalLatency = PreviewDrawer { c, w, h, t, after, _, d ->
    AudioAppKit.backdrop(c, w, h, d)
    val y = h * 0.3f
    if (after) {
        // A aaSparkle: picked automatically. Small blocks snap onto the device's burst grid.
        aaSparkle(c, w * 0.12f, y, h * 0.16f, TEAL, t)
        val x0 = w * 0.24f
        val cell = w * 0.045f
        for (i in 0 until 12) {
            val x = x0 + i * cell
            line(c, x, y - h * 0.08f, x, y + h * 0.08f, 0x22FFFFFF, d)
        }
        val p = frac(t * 1.2f)
        for (i in 0 until 2) {
            val l = x0 + (i + p) * cell
            rr(c, l + d, y - h * 0.05f, l + cell - d, y + h * 0.05f, h * 0.02f, TEAL)
        }
    } else {
        val drag = 0.5f + 0.06f * sin(t * 1.4f)
        aaSlider(c, w * 0.12f, w * 0.72f, y, drag, AMBER, "60 ms", h)
        AudioAppKit.finger(c, w * 0.12f + w * 0.6f * drag, y, h * 0.055f, 0f)
    }
    aaDelayBar(c, w, h, h * 0.72f, if (after) 0.1f else 0.5f, if (after) "8 ms" else "60 ms")
}

/** A four-point aaSparkle: "chosen automatically". */
private fun aaSparkle(c: Canvas, x: Float, y: Float, s: Float, color: Int, t: Float) {
    glow(c, x, y, s * 0.8f, color, 0.8f + 0.3f * sin(t * 3f))
    path.reset()
    path.moveTo(x, y - s * 0.5f)
    path.quadTo(x, y, x + s * 0.5f, y)
    path.quadTo(x, y, x, y + s * 0.5f)
    path.quadTo(x, y, x - s * 0.5f, y)
    path.quadTo(x, y, x, y - s * 0.5f)
    AudioAppKit.fill.color = color
    c.drawPath(path, AudioAppKit.fill)
    val k = 0.5f + 0.5f * sin(t * 4f)
    AudioAppKit.fill.color = alpha(color, 0.6f + 0.4f * k)
    c.drawCircle(x + s * 0.42f, y - s * 0.4f, s * 0.08f * (0.6f + k * 0.4f), AudioAppKit.fill)
}

/** Output latency: the press-to-sound delay is short (but may crackle) or long and clean. */
private val aaAudioOutputLatency = PreviewDrawer { c, w, h, t, after, _, d ->
    AudioAppKit.backdrop(c, w, h, d)
    aaPressToSound(c, w, h, t, if (after) 0.42f else 0.08f, if (after) "120 ms" else "20 ms", crackle = !after)
}

// ---- Registry part ------------------------------------------------------------------------------

internal val audioAppAudioEntries: List<Pair<Int, CustomPreview>> by lazy {
    listOf(
        R.string.settings_help_audio_volume to CustomPreview(
            aaVolumeDrawer(false), labels = R.string.help_preview_less to R.string.help_preview_more
        ),
        R.string.settings_help_audio_mute to CustomPreview(
            aaAudioMute, labels = R.string.help_preview_off to R.string.help_preview_on
        ),
        R.string.settings_help_audio_minimal_latency to CustomPreview(
            aaAudioMinimalLatency, labels = R.string.help_preview_off to R.string.help_preview_on
        ),
        R.string.settings_help_audio_output_latency to CustomPreview(
            aaAudioOutputLatency, labels = R.string.help_preview_less to R.string.help_preview_more
        )
    )
}
