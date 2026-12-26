// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.ui.common.helppreview

import android.graphics.Canvas
import android.graphics.Paint
import com.sbro.emucoreh.R
import com.sbro.emucoreh.ui.common.helppreview.AudioAppKit.GREEN
import com.sbro.emucoreh.ui.common.helppreview.AudioAppKit.INK
import com.sbro.emucoreh.ui.common.helppreview.AudioAppKit.MUTED
import com.sbro.emucoreh.ui.common.helppreview.AudioAppKit.RED
import com.sbro.emucoreh.ui.common.helppreview.AudioAppKit.TEAL
import com.sbro.emucoreh.ui.common.helppreview.AudioAppKit.alpha
import com.sbro.emucoreh.ui.common.helppreview.AudioAppKit.dot
import com.sbro.emucoreh.ui.common.helppreview.AudioAppKit.fill
import com.sbro.emucoreh.ui.common.helppreview.AudioAppKit.frac
import com.sbro.emucoreh.ui.common.helppreview.AudioAppKit.glow
import com.sbro.emucoreh.ui.common.helppreview.AudioAppKit.label
import com.sbro.emucoreh.ui.common.helppreview.AudioAppKit.lerp
import com.sbro.emucoreh.ui.common.helppreview.AudioAppKit.line
import com.sbro.emucoreh.ui.common.helppreview.AudioAppKit.path
import com.sbro.emucoreh.ui.common.helppreview.AudioAppKit.rr
import com.sbro.emucoreh.ui.common.helppreview.AudioAppKit.smooth
import kotlin.math.min

private fun xmBegin(c: Canvas, w: Float, h: Float, d: Float) {
    Ck.begin(c, w, h, d, panel = true)
    AudioAppKit.dp = d
}

// ---- Show controls -----------------------------------------------------------------------------------

private val xmLook = OverlayLook()
private val xmOpts = SceneOptions()

/** Show controls: the game with the touch controls over it, or the clean picture without them. */
private val xmShowControls = PreviewDrawer { c, w, h, t, after, scene, d ->
    Ck.begin(c, w, h, d, panel = false)
    scene.draw(c, w, h, t, xmOpts)
    if (after) {
        xmLook.reset()
        idlePlay(xmLook, t)
        drawOverlay(c, w, h, xmLook)
    }
}

// ---- Auto save ---------------------------------------------------------------------------------------

/**
 * Auto save on a 20-minute play timeline: saves land every [every] minutes (0 = auto save off), then the game
 * crashes at 17:12 and everything since the last save is lost, shown in red with the lost time.
 */
private fun xmAutoSave(every: Int, d: Float, c: Canvas, w: Float, h: Float, t: Float) {
    xmBegin(c, w, h, d)
    val cycle = 6.4f
    val p = frac(t / cycle) * cycle
    val l = w * 0.07f
    val r = w * 0.93f
    val y = h * 0.56f
    val span = 20f
    fun xAt(min: Float) = l + (r - l) * min / span
    val crashMin = 17.2f
    val run = smooth(0.2f, 4f, p) * crashMin
    val crashed = p > 4f
    val fade = 1f - smooth(6f, 6.4f, p)
    // Track and minute ticks.
    rr(c, l, y - h * 0.02f, r, y + h * 0.02f, h * 0.02f, 0xFF242E3D.toInt())
    for (m in 0..20 step 5) line(c, xAt(m.toFloat()), y + h * 0.05f, xAt(m.toFloat()), y + h * 0.08f, 0xFF3A4656.toInt(), d)
    rr(c, l, y - h * 0.02f, xAt(run), y + h * 0.02f, h * 0.02f, alpha(TEAL, fade))
    // Saves.
    var lastSave = 0f
    if (every > 0) {
        var m = every.toFloat()
        while (m < span) {
            val x = xAt(m)
            val reached = run >= m
            if (reached) lastSave = m
            val pop = if (reached) smooth(m, m + 0.6f, run) else 0f
            val s = h * 0.075f * (0.7f + 0.3f * pop) * (if (every < 4) 0.8f else 1f)
            if (pop > 0f && pop < 1f) glow(c, x, y - h * 0.15f, s * 2f, GREEN, (1f - pop) * fade)
            Ck.icon(c, Ck.ICON_SAVE, x, y - h * 0.15f, s, if (reached) GREEN else 0xFF3A4656.toInt(), if (reached) fade else 1f)
            line(c, x, y - h * 0.07f, x, y - h * 0.02f, alpha(if (reached) GREEN else 0xFF3A4656.toInt(), if (reached) fade else 1f), d)
            m += every
        }
    }
    // The playhead, then the crash.
    val hx = xAt(run)
    if (!crashed) {
        dot(c, hx, y, h * 0.035f, alpha(INK, fade))
    } else {
        val k = smooth(4f, 4.4f, p) * fade
        rr(c, xAt(lastSave), y - h * 0.028f, hx, y + h * 0.028f, h * 0.028f, alpha(RED, 0.85f * k))
        xmBolt(c, hx, y - h * 0.34f, h * 0.13f, alpha(RED, k))
        XaKit.burst(c, hx, y - h * 0.34f, h * 0.07f, smooth(4f, 4.8f, p), RED)
        // Back to the last save: an arrow and the lost time.
        val back = smooth(4.5f, 5.2f, p) * fade
        if (back > 0.01f) {
            val lost = crashMin - lastSave
            val mm = lost.toInt()
            val ss = ((lost - mm) * 60f + 0.5f).toInt()
            val txt = "−" + mm + ":" + (if (ss < 10) "0" else "") + ss
            val tx = (xAt(lastSave) + hx) / 2f
            Ck.tag(c, txt, tx.coerceIn(l + h * 0.16f, r - h * 0.16f), y + h * 0.28f, h * 0.065f, RED)
            if (lastSave > 0f) {
                Ck.arrow(c, hx, y + h * 0.12f, lerp(hx, xAt(lastSave), back), y + h * 0.12f, alpha(TEAL, back), d * 1.8f)
            }
        }
    }
    // A clock in the corner: play time.
    AudioAppKit.clock(c, l + h * 0.05f, h * 0.14f, h * 0.1f, MUTED, run)
    val mm = run.toInt()
    val ss = ((run - mm) * 60f).toInt()
    label(c, "" + mm + ":" + (if (ss < 10) "0" else "") + ss, l + h * 0.12f, h * 0.14f, h * 0.06f, INK, Paint.Align.LEFT)
}

/** A lightning bolt: the crash. */
private fun xmBolt(c: Canvas, x: Float, y: Float, s: Float, color: Int) {
    path.reset()
    path.moveTo(x + s * 0.1f, y - s * 0.5f)
    path.lineTo(x - s * 0.28f, y + s * 0.06f)
    path.lineTo(x - s * 0.02f, y + s * 0.06f)
    path.lineTo(x - s * 0.12f, y + s * 0.5f)
    path.lineTo(x + s * 0.3f, y - s * 0.1f)
    path.lineTo(x + s * 0.04f, y - s * 0.1f)
    path.close()
    fill.color = color
    c.drawPath(path, fill)
}

private val xmAutoSaveToggle = PreviewDrawer { c, w, h, t, on, _, d -> xmAutoSave(if (on) 4 else 0, d, c, w, h, t) }
private val xmAutoSaveInterval = PreviewDrawer { c, w, h, t, longer, _, d -> xmAutoSave(if (longer) 10 else 2, d, c, w, h, t) }

internal val extraAppMiscEntries: List<Pair<Int, CustomPreview>> by lazy {
    val offOn = R.string.help_preview_off to R.string.help_preview_on
    listOf(
        R.string.help_app_show_controls to CustomPreview(xmShowControls, usesScene = true, labels = offOn),
        R.string.emulation_help_auto_save to CustomPreview(xmAutoSaveToggle, layout = PreviewLayout.SideBySide, labels = offOn),
        // Every 2 min vs every 10 min, named like the interval field (minutes).
        R.string.emulation_help_auto_save_interval to CustomPreview(
            xmAutoSaveInterval, layout = PreviewLayout.SideBySide,
            labelText = PreviewLabelText {
                val unit = it.getString(R.string.emulation_auto_save_interval_suffix)
                "2 $unit" to "10 $unit"
            }
        ))
}
