package com.sbro.emucoreh.ui.common.helppreview

import android.graphics.Canvas
import android.graphics.Paint
import com.sbro.emucoreh.R
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.AMBER
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.BLUE
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.CORAL
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.GREEN
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.INK
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.MUTED
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.TEAL
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.alpha
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.ease
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.fill
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.frac
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.hash
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.path
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.rect
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.stroke
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/*
 * Previews for the Flycast options and the app settings that had help text but no picture yet: translucency
 * layers and buffer, framebuffer and render-to-texture copies, depth and edge fixes, frame swapping, texture
 * dumps, VMU sound and per-game VMUs, the arcade service/freeplay/coin options, plus the app-wide GPU driver,
 * arcade device, gyro stick, light-gun aim, BIOS folder and per-control haptics.
 */

private val OFF_ON = R.string.help_preview_off to R.string.help_preview_on
private val SIDE = PreviewLayout.SideBySide
private val PLAIN = SceneOptions()
private val INK_DARK = 0xFF0B121B.toInt()

private fun fcScene(d: PreviewDrawer, labels: Pair<Int, Int>? = OFF_ON, text: PreviewLabelText? = null) =
    CustomPreview(d, usesScene = true, labels = labels, labelText = text)

private fun fcDiagram(d: PreviewDrawer, labels: Pair<Int, Int>? = OFF_ON, text: PreviewLabelText? = null) =
    CustomPreview(d, layout = SIDE, labels = labels, labelText = text)

private fun roundRect(c: Canvas, l: Float, t: Float, r: Float, b: Float, rad: Float, color: Int) {
    rect.set(l, t, r, b)
    fill.style = Paint.Style.FILL
    fill.color = color
    c.drawRoundRect(rect, rad, rad, fill)
}

/** A VMU: dark body with its green-grey LCD showing a moving pixel pattern; [s] is its half width. */
private fun vmuIcon(c: Canvas, cx: Float, cy: Float, s: Float, t: Float, accent: Int, u: Float, lit: Boolean = true) {
    roundRect(c, cx - s, cy - s * 0.85f, cx + s, cy + s * 0.85f, s * 0.2f, 0xFF2C3646.toInt())
    stroke.color = alpha(accent, 0.7f)
    stroke.strokeWidth = u * 0.5f
    rect.set(cx - s, cy - s * 0.85f, cx + s, cy + s * 0.85f)
    c.drawRoundRect(rect, s * 0.2f, s * 0.2f, stroke)
    val l = cx - s * 0.78f
    val tp = cy - s * 0.66f
    val bw = s * 1.56f
    val bh = s * 0.8f
    roundRect(c, l, tp, l + bw, tp + bh, s * 0.08f, if (lit) 0xFF8FBF9A.toInt() else 0xFF4B5A55.toInt())
    if (lit) {
        fill.color = 0xFF1D2A22.toInt()
        val cols = 10
        val rows = 5
        val cw = bw * 0.92f / cols
        val ch = bh * 0.9f / rows
        val frame = floor(t * 4f).toInt()
        for (iy in 0 until rows) for (ix in 0 until cols) {
            if (hash(ix * 7 + iy * 13 + frame * 3) > 0.6f) {
                val x = l + bw * 0.04f + ix * cw
                val y = tp + bh * 0.05f + iy * ch
                c.drawRect(x, y, x + cw * 0.85f, y + ch * 0.85f, fill)
            }
        }
    }
    fill.color = 0xFF56627A.toInt()
    c.drawCircle(cx - s * 0.4f, cy + s * 0.5f, s * 0.12f, fill)
    c.drawCircle(cx + s * 0.4f, cy + s * 0.5f, s * 0.12f, fill)
}

/** Translucency layers: with too few, the nearest layers of a complex scene are lost and the colour is wrong. */
internal val fcOitLayersDrawer = PreviewDrawer { c, w, h, t, many, _, _ ->
    val u = h / 100f
    EmuKit.backdrop(c, w, h)
    val total = 6
    val shown = if (many) total else 3
    val pw = min(w * 0.4f, h * 0.7f)
    val ph = pw * 0.42f
    val cx = w * 0.42f
    val cy = h * 0.5f
    val colors = intArrayOf(TEAL, BLUE, AMBER, CORAL, GREEN, 0xFFB98CFF.toInt())
    val bob = sin(t * 1.4f) * u * 1.2f
    for (i in 0 until total) {
        val ox = (i - (total - 1) / 2f) * pw * 0.09f
        val oy = ((total - 1) / 2f - i) * ph * 0.28f + bob * (if (i % 2 == 0) 1f else -1f)
        val drawn = i < shown
        path.reset()
        path.moveTo(cx + ox - pw * 0.5f, cy + oy)
        path.lineTo(cx + ox - pw * 0.28f, cy + oy - ph * 0.5f)
        path.lineTo(cx + ox + pw * 0.5f, cy + oy - ph * 0.5f)
        path.lineTo(cx + ox + pw * 0.28f, cy + oy)
        path.close()
        if (drawn) {
            fill.style = Paint.Style.FILL
            fill.color = alpha(colors[i], 0.45f)
            c.drawPath(path, fill)
            stroke.color = alpha(colors[i], 0.9f)
            stroke.pathEffect = null
        } else {
            stroke.color = alpha(CORAL, 0.6f)
            stroke.pathEffect = SharedKit.dash(u)
        }
        stroke.strokeWidth = u * 0.6f
        c.drawPath(path, stroke)
        stroke.pathEffect = null
    }
    // The blended result of the layers that were kept.
    var r = 0f
    var g = 0f
    var b = 0f
    for (i in 0 until shown) {
        r += ((colors[i] shr 16) and 0xFF) / 255f
        g += ((colors[i] shr 8) and 0xFF) / 255f
        b += (colors[i] and 0xFF) / 255f
    }
    val sx = w * 0.84f
    val sy = h * 0.5f
    val sr = h * 0.15f
    fill.style = Paint.Style.FILL
    fill.color = 0xFF000000.toInt() or ((min(255, (r / shown * 255f).toInt())) shl 16) or
        ((min(255, (g / shown * 255f).toInt())) shl 8) or min(255, (b / shown * 255f).toInt())
    c.drawCircle(sx, sy, sr, fill)
    EmuKit.badge(c, sx + sr * 0.9f, sy - sr * 0.9f, sr * 0.38f, ok = many, u = u)
    EmuKit.label(c, "$shown/$total", sx, sy + sr * 1.7f, u * 6f, if (many) GREEN else AMBER)
}

/** Translucency buffer size: a small buffer runs out at a high resolution and tiles of the picture drop out. */
internal val fcOitBufferDrawer = PreviewDrawer { c, w, h, t, big, scene, _ ->
    val u = h / 100f
    scene.draw(c, w, h, t, PLAIN)
    val cols = 16
    val rows = 9
    val frame = floor(t * 8f).toInt()
    if (!big) {
        fill.style = Paint.Style.FILL
        for (j in rows / 2 until rows) for (i in 0 until cols) {
            if (hash(i * 31 + j * 17 + frame * 5) > 0.58f) {
                fill.color = if (hash(i + j * 3 + frame) > 0.5f) 0xFF0A0E14.toInt() else alpha(0xFFFF4D4D.toInt(), 0.55f)
                c.drawRect(w * i / cols, h * j / rows, w * (i + 1) / cols, h * (j + 1) / rows, fill)
            }
        }
    }
    // The buffer in memory: nearly full when small, with room to spare when big.
    val bl = w * 0.08f
    val bw = w * 0.3f
    val by = h * 0.9f
    roundRect(c, bl, by - u * 1.6f, bl + bw, by + u * 1.6f, u * 1.6f, 0xCC0B121B.toInt())
    val used = if (big) 0.35f else 0.98f
    roundRect(c, bl, by - u * 1.6f, bl + bw * used, by + u * 1.6f, u * 1.6f, if (big) GREEN else CORAL)
}

/** Framebuffer emulation: an effect the game draws straight into video memory only shows up when it is emulated. */
internal val fcFramebufferDrawer = PreviewDrawer { c, w, h, t, on, scene, _ ->
    val u = h / 100f
    scene.draw(c, w, h, t, PLAIN)
    val cols = 12
    val rows = 6
    val l = w * 0.2f
    val tp = h * 0.18f
    val cw = w * 0.6f / cols
    val ch = h * 0.34f / rows
    val sweep = frac(t * 0.35f) * (cols + 4f)
    if (on) {
        for (j in 0 until rows) for (i in 0 until cols) {
            val a = (1f - abs(i + j * 0.6f - sweep) / 3f).coerceIn(0.15f, 1f)
            fill.style = Paint.Style.FILL
            fill.color = alpha(if ((i + j) % 2 == 0) TEAL else BLUE, a * 0.8f)
            c.drawRect(l + i * cw, tp + j * ch, l + (i + 1) * cw - u * 0.3f, tp + (j + 1) * ch - u * 0.3f, fill)
        }
    } else {
        stroke.color = alpha(MUTED, 0.8f)
        stroke.strokeWidth = u * 0.6f
        stroke.pathEffect = SharedKit.dash(u)
        rect.set(l, tp, l + cols * cw, tp + rows * ch)
        c.drawRect(rect, stroke)
        stroke.pathEffect = null
    }
    EmuKit.chip(c, w - u * 12f, h - u * 12f, u * 11f, if (on) TEAL else MUTED, "VRAM", u, if (on) 1f else 0.2f)
    if (on) EmuKit.readout(c, w * 0.5f, h * 0.78f, "640x480", null, AMBER, u, 7f)
}

/** Render-to-texture copy: the picture the GPU draws into a texture is copied back to video memory for the game. */
internal val fcRttDrawer = PreviewDrawer { c, w, h, t, on, _, _ ->
    val u = h / 100f
    EmuKit.backdrop(c, w, h)
    val s = min(w * 0.17f, h * 0.2f)
    val gx = w * 0.22f
    val vx = w * 0.78f
    val y = h * 0.32f
    EmuKit.chip(c, gx, y, s, TEAL, "GPU", u)
    EmuKit.chip(c, vx, y, s, if (on) GREEN else MUTED, "VRAM", u, if (on) 1f else 0.3f)
    SharedKit.link(c, gx + s * 0.8f, y, vx - s * 0.8f, y, if (on) alpha(TEAL, 0.7f) else 0x33FFFFFF, u, dashed = !on)
    if (on) {
        for (i in 0 until 3) SharedKit.packet(c, gx + s * 0.8f, y, vx - s * 0.8f, y, frac(t * 0.6f + i / 3f), u * 1.2f, TEAL)
    }
    // The game's monitor: it shows the copied texture, or nothing while the copy is missing.
    val mw = s * 1.9f
    val mh = mw * 0.62f
    val my = h * 0.74f
    roundRect(c, w * 0.5f - mw / 2f, my - mh / 2f, w * 0.5f + mw / 2f, my + mh / 2f, u * 1.2f, 0xFF2C3646.toInt())
    val inL = w * 0.5f - mw / 2f + u
    val inT = my - mh / 2f + u
    val inW = mw - u * 2f
    val inH = mh - u * 2f
    if (on) {
        val bars = intArrayOf(AMBER, TEAL, BLUE, CORAL)
        for (i in bars.indices) {
            val k = 0.5f + 0.5f * sin(t * 2f + i)
            roundRect(c, inL + inW * i / 4f + u * 0.4f, inT + inH * (1f - k), inL + inW * (i + 1) / 4f - u * 0.4f, inT + inH, u * 0.5f, bars[i])
        }
    } else {
        roundRect(c, inL, inT, inL + inW, inT + inH, u * 0.6f, 0xFF0B121B.toInt())
        EmuKit.label(c, "?", w * 0.5f, my, u * 9f, alpha(MUTED, 0.8f))
    }
    SharedKit.link(c, vx, y + s * 0.9f, w * 0.5f + mw * 0.5f, my, if (on) alpha(GREEN, 0.6f) else 0x22FFFFFF, u, dashed = !on)
}

/** Depth interpolation: surfaces lying on each other flicker between the two layers; with the fix the decal stays put. */
internal val fcDepthDrawer = PreviewDrawer { c, w, h, t, on, scene, _ ->
    val u = h / 100f
    scene.draw(c, w, h, t, PLAIN)
    val horizon = GfxKit.horizon(scene, h)
    val top = horizon + (h - horizon) * 0.25f
    val bottom = h * 0.95f
    val l = w * 0.28f
    val r = w * 0.72f
    fill.style = Paint.Style.FILL
    if (on) {
        fill.color = alpha(AMBER, 0.85f)
        rect.set(l, top, r, bottom)
        c.drawRoundRect(rect, u * 1.2f, u * 1.2f, fill)
    } else {
        val frame = floor(t * 12f).toInt()
        val rows = 14
        val rh = (bottom - top) / rows
        for (j in 0 until rows) {
            val decal = hash(j * 19 + frame * 7 + (j % 3) * 5) > 0.5f
            fill.color = if (decal) alpha(AMBER, 0.85f) else 0x44000000
            c.drawRect(l, top + j * rh, r, top + (j + 1) * rh, fill)
        }
    }
}

/** Upscale bleeding: a sprite cut from a sheet drags a thin line of its neighbour's colour along its edge. */
internal val fcBleedDrawer = PreviewDrawer { c, w, h, t, fixed, _, _ ->
    val u = h / 100f
    EmuKit.backdrop(c, w, h)
    val s = min(w * 0.34f, h * 0.5f)
    val cx = w * 0.5f
    val cy = h * 0.5f
    val l = cx - s / 2f
    val tp = cy - s / 2f
    // The neighbouring cell of the sprite sheet.
    roundRect(c, l + s + u, tp, l + s * 1.6f, tp + s, 0f, alpha(CORAL, 0.45f))
    roundRect(c, l - u * 0.2f, tp - u * 0.2f, l + s + u * 0.2f, tp + s + u * 0.2f, u, 0xFF2C3646.toInt())
    roundRect(c, l, tp, l + s, tp + s, u * 0.8f, alpha(TEAL, 0.9f))
    // Eyes and a mouth: the sprite's own drawing.
    fill.color = INK_DARK
    c.drawCircle(l + s * 0.32f, tp + s * 0.38f, s * 0.07f, fill)
    c.drawCircle(l + s * 0.68f, tp + s * 0.38f, s * 0.07f, fill)
    stroke.color = INK_DARK
    stroke.strokeWidth = u * 0.9f
    rect.set(l + s * 0.3f, tp + s * 0.5f, l + s * 0.7f, tp + s * 0.78f)
    c.drawArc(rect, 20f, 140f, false, stroke)
    if (!fixed) {
        val k = 0.7f + 0.3f * sin(t * 6f)
        fill.color = alpha(CORAL, k)
        c.drawRect(l + s - u * 1.1f, tp, l + s, tp + s, fill)
        c.drawRect(l, tp + s - u * 1.1f, l + s, tp + s, fill)
    }
}

/** Delay frame swapping: without it half-finished frames flash on screen between the good ones. */
internal val fcDelaySwapDrawer = PreviewDrawer { c, w, h, t, on, scene, _ ->
    val u = h / 100f
    scene.draw(c, w, h, t, PLAIN)
    if (!on) {
        val frame = floor(t * 18f).toInt()
        if (hash(frame / 2 * 11 + 3) > 0.72f) {
            fill.style = Paint.Style.FILL
            fill.color = alpha(0xFF05080C.toInt(), 0.88f)
            c.drawRect(0f, 0f, w, h, fill)
            fill.color = alpha(0xFFFFFFFF.toInt(), 0.35f)
            val tear = h * (0.2f + 0.6f * hash(frame))
            c.drawRect(0f, tear, w, tear + u * 1.4f, fill)
        }
    } else {
        EmuKit.readout(c, w * 0.5f, u * 12f, "+1", "frame", GREEN, u, 7f)
    }
}

/** Texture dumping: each new texture the game uses is saved as a PNG file in a folder; replaced ones too when asked. */
private fun dumpDrawer(replaced: Boolean) = PreviewDrawer { c, w, h, t, on, _, _ ->
    val u = h / 100f
    EmuKit.backdrop(c, w, h)
    val gx = w * 0.2f
    val fx = w * 0.8f
    val y = h * 0.46f
    EmuKit.chip(c, gx, y, min(w * 0.16f, h * 0.2f), TEAL, "GAME", u)
    AudioAppKit.folder(c, fx, y + h * 0.04f, h * 0.34f, if (on || replaced) AMBER else alpha(MUTED, 0.8f))
    EmuKit.label(c, "PNG", fx, y + h * 0.12f, h * 0.075f, INK_DARK)
    val x0 = gx + h * 0.16f
    val x1 = fx - h * 0.2f
    val flows = if (replaced) true else on
    SharedKit.link(c, x0, y, x1, y, if (flows) alpha(AMBER, 0.6f) else 0x33FFFFFF, u, dashed = !flows)
    if (flows) {
        val n = 4
        for (i in 0 until n) {
            val p = frac(t * 0.5f + i / n.toFloat())
            val hd = replaced && i % 2 == 1
            // Replaced textures reach the folder only when the option is on.
            if (hd && !on) continue
            val x = x0 + (x1 - x0) * p
            val sz = h * 0.07f
            roundRect(c, x - sz, y - sz, x + sz, y + sz, sz * 0.2f, if (hd) alpha(TEAL, 0.95f) else alpha(AMBER, 0.95f))
            fill.color = alpha(INK_DARK, 0.45f)
            c.drawRect(x - sz, y - sz, x, y, fill)
            c.drawRect(x, y, x + sz, y + sz, fill)
        }
    }
}

internal val fcDumpTexturesDrawer = dumpDrawer(replaced = false)
internal val fcDumpReplacedDrawer = dumpDrawer(replaced = true)

/** VMU sound: the VMU's speaker beeps with sound waves coming off it; off, it stays silent. */
internal val fcVmuSoundDrawer = PreviewDrawer { c, w, h, t, on, _, _ ->
    val u = h / 100f
    EmuKit.backdrop(c, w, h)
    val cx = w * 0.42f
    val cy = h * 0.5f
    val s = min(w * 0.2f, h * 0.3f)
    val beep = on && frac(t / 1.2f) < 0.5f
    vmuIcon(c, cx, cy, s, t, if (beep) AMBER else TEAL, u)
    val sx = cx + s * 1.25f
    if (beep) {
        stroke.strokeWidth = u * 0.9f
        for (i in 0 until 3) {
            val k = frac(t * 1.6f + i / 3f)
            stroke.color = alpha(AMBER, (1f - k) * 0.9f)
            val r = s * (0.25f + k * 0.65f)
            rect.set(sx - r, cy - r, sx + r, cy + r)
            c.drawArc(rect, -45f, 90f, false, stroke)
        }
    } else if (!on) {
        EmuKit.badge(c, sx + s * 0.4f, cy, s * 0.3f, ok = false, u = u)
    }
}

/** Per-game VMUs: one shared set of memory cards for every game, or its own VMU for each game that is launched. */
internal val fcPerContentVmusDrawer = PreviewDrawer { c, w, h, t, own, _, _ ->
    val u = h / 100f
    EmuKit.backdrop(c, w, h)
    val s = min(w * 0.11f, h * 0.17f)
    val gx = w * 0.2f
    val y1 = h * 0.3f
    val y2 = h * 0.7f
    cartridge(c, gx, y1, s * 1.1f, AMBER, "A", u)
    cartridge(c, gx, y2, s * 1.1f, BLUE, "B", u)
    val vx = w * 0.78f
    if (own) {
        vmuIcon(c, vx, y1, s * 0.9f, t, AMBER, u)
        vmuIcon(c, vx, y2, s * 0.9f, t + 1f, BLUE, u)
        SharedKit.link(c, gx + s * 1.1f, y1, vx - s * 1.1f, y1, alpha(AMBER, 0.7f), u)
        SharedKit.link(c, gx + s * 1.1f, y2, vx - s * 1.1f, y2, alpha(BLUE, 0.7f), u)
    } else {
        val my = h * 0.5f
        vmuIcon(c, vx, my, s * 0.9f, t, TEAL, u)
        SharedKit.link(c, gx + s * 1.1f, y1, vx - s * 1.1f, my - s * 0.2f, alpha(AMBER, 0.7f), u)
        SharedKit.link(c, gx + s * 1.1f, y2, vx - s * 1.1f, my + s * 0.2f, alpha(BLUE, 0.7f), u)
    }
}

/** The cabinet's screen with its rounded bezel, in the rectangle returned through [rect]. */
private fun arcadeScreen(c: Canvas, w: Float, h: Float, u: Float): FloatArray {
    val l = w * 0.14f
    val r = w * 0.86f
    val tp = h * 0.1f
    val b = h * 0.72f
    roundRect(c, l - u * 1.5f, tp - u * 1.5f, r + u * 1.5f, b + u * 1.5f, u * 3f, 0xFF2C3646.toInt())
    roundRect(c, l, tp, r, b, u * 1.4f, 0xFF0B121B.toInt())
    return floatArrayOf(l, tp, r, b)
}

/** Service button: with it on, a SERVICE button is added that opens the cabinet's own settings menu. */
internal val fcServiceButtonsDrawer = PreviewDrawer { c, w, h, t, on, _, _ ->
    val u = h / 100f
    EmuKit.backdrop(c, w, h)
    val s = arcadeScreen(c, w, h, u)
    val lt = frac(t / 4f)
    val pressed = on && lt in 0.3f..0.4f
    val menu = on && lt > 0.35f && lt < 0.9f
    if (menu) {
        SharedKit.pseudoText(c, s[0] + u * 4f, s[1] + u * 5f, (s[2] - s[0]) * 0.6f, u * 5.5f, 5, false, alpha(GREEN, 0.85f), 7)
        EmuKit.label(c, "TEST MODE", (s[0] + s[2]) / 2f, s[1] + u * 2.5f, u * 4f, AMBER)
    } else {
        // The running game: moving bars.
        for (i in 0 until 5) {
            val k = 0.5f + 0.5f * sin(t * 2f + i * 1.3f)
            roundRect(c, s[0] + (s[2] - s[0]) * (0.1f + i * 0.17f), s[3] - (s[3] - s[1]) * (0.2f + 0.5f * k),
                s[0] + (s[2] - s[0]) * (0.1f + i * 0.17f + 0.12f), s[3] - u * 2f, u * 0.8f, alpha(if (i % 2 == 0) TEAL else BLUE, 0.8f))
        }
    }
    val bw = w * 0.34f
    val by = h * 0.86f
    if (on) {
        roundRect(c, w * 0.5f - bw / 2f, by - u * 4.5f, w * 0.5f + bw / 2f, by + u * 4.5f, u * 4.5f, if (pressed) AMBER else alpha(AMBER, 0.55f))
        EmuKit.label(c, "SERVICE", w * 0.5f, by, u * 5f, INK_DARK)
    } else {
        stroke.color = alpha(MUTED, 0.7f)
        stroke.strokeWidth = u * 0.6f
        stroke.pathEffect = SharedKit.dash(u)
        rect.set(w * 0.5f - bw / 2f, by - u * 4.5f, w * 0.5f + bw / 2f, by + u * 4.5f)
        c.drawRoundRect(rect, u * 4.5f, u * 4.5f, stroke)
        stroke.pathEffect = null
        EmuKit.label(c, "SERVICE", w * 0.5f, by, u * 5f, alpha(MUTED, 0.7f))
    }
}

/** Freeplay: the attract screen asks for coins; with freeplay forced it says FREE PLAY and starts without them. */
internal val fcFreeplayDrawer = PreviewDrawer { c, w, h, t, free, _, _ ->
    val u = h / 100f
    EmuKit.backdrop(c, w, h)
    val s = arcadeScreen(c, w, h, u)
    val cx = (s[0] + s[2]) / 2f
    val blink = frac(t / 1.1f) < 0.65f
    if (free) {
        EmuKit.label(c, "FREE PLAY", cx, s[1] + (s[3] - s[1]) * 0.4f, u * 9f, GREEN)
        if (blink) EmuKit.label(c, "PRESS START", cx, s[1] + (s[3] - s[1]) * 0.72f, u * 5f, INK)
    } else {
        if (blink) EmuKit.label(c, "INSERT COIN", cx, s[1] + (s[3] - s[1]) * 0.4f, u * 9f, AMBER)
        EmuKit.label(c, "CREDIT 0", cx, s[1] + (s[3] - s[1]) * 0.72f, u * 5f, alpha(INK, 0.85f))
    }
    EmuKit.badge(c, w * 0.5f, h * 0.88f, u * 6f, ok = free, u = u)
}

/** Coin limit: coins keep adding credits, or stop being accepted after the limit and bounce back out. */
internal val fcCoinLimitDrawer = PreviewDrawer { c, w, h, t, limited, _, _ ->
    val u = h / 100f
    EmuKit.backdrop(c, w, h)
    val limit = 3
    val lt = t % 6.5f
    val sx = w * 0.5f
    val slotY = h * 0.52f
    val r = u * 5f
    var arrived = 0
    for (i in 0 until 5) {
        val start = 0.4f + i * 1.2f
        val p = ((lt - start) / 0.45f)
        if (p >= 1f) arrived++
        if (p in 0f..1f) {
            val y = h * 0.1f + (slotY - h * 0.1f) * ease(p)
            val over = limited && i >= limit
            fill.style = Paint.Style.FILL
            fill.color = if (over) alpha(CORAL, 0.95f) else alpha(AMBER, 0.95f)
            c.drawCircle(sx, y, r, fill)
        } else if (p > 1f && limited && i >= limit && p < 1.9f) {
            // The refused coin hops back out.
            val k = (p - 1f) / 0.9f
            val x = sx + k * w * 0.2f
            val y = slotY - sin(k * 3.14159f) * h * 0.2f + k * h * 0.2f
            fill.color = alpha(CORAL, (1f - k))
            c.drawCircle(x, y, r, fill)
        }
    }
    roundRect(c, sx - r * 1.6f, slotY, sx + r * 1.6f, slotY + u * 2.4f, u, 0xFF2C3646.toInt())
    val credits = if (limited) min(arrived, limit) else arrived
    EmuKit.readout(c, sx, h * 0.8f, credits.toString(), if (limited && arrived > limit) "MAX" else "credits",
        if (limited && arrived > limit) CORAL else GREEN, u, 9f)
}

/** SH4 clock: the console's main CPU runs slower or faster, and the game's own motion speeds up or slows down with it. */
internal val fcClockDrawer = PreviewDrawer { c, w, h, t, fast, scene, _ ->
    val u = h / 100f
    scene.draw(c, w, h, if (fast) t * 1.5f else t * 0.8f, PLAIN)
    EmuKit.readout(c, EmuKit.sideX(w, fast), u * 12f, if (fast) "+" else "-", "speed", if (fast) GREEN else AMBER, u, 8f)
}

/** The arcade controller for a player: a gamepad or a light gun aimed at the screen. */
internal val appArcadeDeviceDrawer = PreviewDrawer { c, w, h, t, gun, _, density ->
    Ck.begin(c, w, h, density, panel = true)
    val cx = w * 0.5f
    val cy = h * 0.5f
    if (!gun) {
        val press = frac(t / 1.6f)
        Ck.padFace = ((t / 1.6f).toInt() % 4)
        Ck.padFacePress = if (press < 0.3f) 1f else 0f
        Ck.gamepad(c, cx, cy, min(w * 0.3f, h * 0.55f))
    } else {
        // A target and the aiming cross that follows the gun.
        val tx = w * (0.5f + 0.25f * sin(t * 0.9f))
        val ty = h * (0.42f + 0.12f * sin(t * 1.3f + 0.6f))
        val tr = h * 0.14f
        fill.style = Paint.Style.FILL
        fill.color = alpha(CORAL, 0.35f)
        c.drawCircle(tx, ty, tr, fill)
        fill.color = alpha(0xFFFFFFFF.toInt(), 0.5f)
        c.drawCircle(tx, ty, tr * 0.55f, fill)
        fill.color = alpha(CORAL, 0.9f)
        c.drawCircle(tx, ty, tr * 0.2f, fill)
        Ck.reticle(c, tx, ty, h * 0.075f, Ck.RED, 1f)
        // The gun itself, pointing up at the screen from the bottom.
        val gx = w * 0.5f
        val gy = h * 0.93f
        roundRect(c, gx - h * 0.2f, gy - h * 0.13f, gx + h * 0.2f, gy - h * 0.03f, h * 0.03f, 0xFF56627A.toInt())
        roundRect(c, gx - h * 0.2f, gy - h * 0.04f, gx - h * 0.1f, gy + h * 0.12f, h * 0.02f, 0xFF3A4458.toInt())
        val shot = frac(t / 1.4f)
        if (shot < 0.25f) {
            stroke.color = alpha(Ck.GOLD, 1f - shot / 0.25f)
            stroke.strokeWidth = h * 0.02f
            c.drawCircle(tx, ty, h * (0.05f + shot * 0.4f), stroke)
        }
    }
}

/** High-level BIOS: the real BIOS image is read from a file; the high-level one is built in and needs no file. */
internal val fcHleBiosDrawer = PreviewDrawer { c, w, h, t, hle, _, _ ->
    val u = h / 100f
    EmuKit.backdrop(c, w, h)
    val s = min(w * 0.2f, h * 0.22f)
    val cx = w * 0.62f
    val cy = h * 0.5f
    console(c, cx, cy, s, if (hle) GREEN else TEAL, u)
    val lt = frac(t / 3.5f)
    if (!hle) {
        // The BIOS file slides into the console.
        AudioAppKit.folder(c, w * 0.2f, cy, h * 0.3f, AMBER)
        val x = w * 0.2f + (cx - w * 0.2f) * ease((lt / 0.6f).coerceIn(0f, 1f))
        EmuKit.chip(c, x, cy - h * 0.2f, h * 0.14f, TEAL, "BIOS", u)
    } else {
        EmuKit.chip(c, cx, cy - h * 0.26f, h * 0.16f, GREEN, "HLE", u, 0.6f + 0.4f * sin(t * 3f))
        EmuKit.label(c, "-", w * 0.2f, cy, h * 0.2f, alpha(MUTED, 0.8f))
    }
}

/** BIOS language: the same menu screen in two languages. */
internal val fcLanguageDrawer = PreviewDrawer { c, w, h, t, second, _, _ ->
    val u = h / 100f
    EmuKit.backdrop(c, w, h)
    val s = arcadeScreen(c, w, h, u)
    SharedKit.pseudoText(c, s[0] + u * 5f, s[1] + u * 6f, (s[2] - s[0]) * 0.7f, u * 6f, 5, cjk = !second, color = alpha(INK, 0.85f), seed = 3)
    EmuKit.label(c, if (second) "EN" else "JA", (s[0] + s[2]) / 2f, h * 0.88f, u * 7f, if (second) GREEN else AMBER)
}

/** VMU storage on a connected DreamPotato: the save lives on the other emulator instead of a local file. */
internal val fcLinkedVmuDrawer = PreviewDrawer { c, w, h, t, linked, _, _ ->
    val u = h / 100f
    EmuKit.backdrop(c, w, h)
    val s = min(w * 0.11f, h * 0.17f)
    val gx = w * 0.2f
    val y = h * 0.5f
    EmuKit.chip(c, gx, y, s * 1.5f, TEAL, "GAME", u)
    val tx = w * 0.8f
    if (linked) {
        EmuKit.chip(c, tx, y, s * 1.5f, BLUE, "DP", u)
        vmuIcon(c, tx, y + s * 2.2f, s * 0.7f, t, BLUE, u)
    } else {
        AudioAppKit.folder(c, tx, y, s * 2.2f, AMBER)
        EmuKit.label(c, "VMU", tx, y + s * 0.5f, s * 0.7f, INK_DARK)
    }
    SharedKit.link(c, gx + s * 1.3f, y, tx - s * 1.4f, y, if (linked) alpha(BLUE, 0.7f) else alpha(AMBER, 0.7f), u)
    for (i in 0 until 3) SharedKit.packet(c, gx + s * 1.3f, y, tx - s * 1.4f, y, frac(t * 0.5f + i / 3f), u * 1.1f, if (linked) BLUE else AMBER)
}

/** Menu rows: with the option on, extra settings rows appear in the core menu; off, they stay hidden. */
private fun menuRowsDrawer(extra: Int) = PreviewDrawer { c, w, h, t, on, _, _ ->
    val u = h / 100f
    EmuKit.backdrop(c, w, h)
    val rows = 2 + (if (on) extra else 0)
    val rh = h * 0.13f
    val l = w * 0.14f
    val r = w * 0.86f
    var y = h * 0.5f - rows * rh * 0.55f
    val pulse = frac(t / 2.5f)
    for (i in 0 until rows) {
        val isExtra = i >= 2
        val k = if (isExtra) ease(((pulse * 3f) - (i - 2) * 0.3f).coerceIn(0f, 1f).let { if (pulse > 0.8f) 1f else it }) else 1f
        roundRect(c, l, y, r, y + rh * 0.82f, u * 1.4f, alpha(if (isExtra) TEAL else MUTED, 0.22f + 0.2f * k))
        roundRect(c, l + u * 3f, y + rh * 0.3f, l + (r - l) * (0.35f + 0.1f * (i % 3)), y + rh * 0.5f, u * 0.8f, alpha(INK, 0.55f * (if (isExtra) k else 1f)))
        roundRect(c, r - u * 9f, y + rh * 0.24f, r - u * 3f, y + rh * 0.58f, u * 1.4f, alpha(if (isExtra) TEAL else MUTED, 0.7f * (if (isExtra) k else 1f)))
        y += rh
    }
}

internal val fcLightgunSettingsRowsDrawer = menuRowsDrawer(3)
internal val fcVmuSettingsRowsDrawer = menuRowsDrawer(4)

private val GPU_SYSTEM_CUSTOM = PreviewLabelText { it.getString(R.string.settings_gpu_driver_system) to "Turnip" }

/** Previews for the options listed in the file header, registered by their help text. */
internal val flycastExtraPreviews: List<Pair<Int, CustomPreview>> by lazy {
    val fc = ::flycastChoices
    listOf(
        // Flycast: video.
        R.string.flycast_opt_oit_layers_info to fcDiagram(fcOitLayersDrawer, null, fc("reicast_oit_layers", "8", "128")),
        R.string.flycast_opt_oit_abuffer_size_info to fcScene(fcOitBufferDrawer, null, fc("reicast_oit_abuffer_size", "512MB", "4GB")),
        R.string.flycast_opt_emulate_framebuffer_info to fcScene(fcFramebufferDrawer),
        R.string.flycast_opt_enable_rttb_info to fcDiagram(fcRttDrawer),
        R.string.flycast_opt_native_depth_interpolation_info to fcScene(fcDepthDrawer),
        R.string.flycast_opt_fix_upscale_bleeding_edge_info to fcDiagram(fcBleedDrawer),
        R.string.flycast_opt_delay_frame_swapping_info to fcScene(fcDelaySwapDrawer),
        R.string.flycast_opt_dump_textures_info to fcDiagram(fcDumpTexturesDrawer),
        R.string.flycast_opt_dump_replaced_textures_info to fcDiagram(fcDumpReplacedDrawer),
        R.string.flycast_opt_texupscale_max_filtered_texture_size_info to CustomPreview(
            sharedTextureScaleLevelDrawer, layout = SIDE,
            labelText = fc("reicast_texupscale_max_filtered_texture_size", "256", "1024")
        ),
        R.string.flycast_opt_sh4clock_info to fcScene(fcClockDrawer, null, fc("reicast_sh4clock", "100", "170")),
        R.string.flycast_opt_enable_dsp_info to fcDiagram(sgFmDrawer),
        // Flycast: VMUs and light guns.
        R.string.flycast_opt_vmu_sound_info to fcDiagram(fcVmuSoundDrawer),
        R.string.flycast_opt_per_content_vmus_info to
            fcDiagram(fcPerContentVmusDrawer, null, fc("reicast_per_content_vmus", "disabled", "All VMUs")),
        R.string.flycast_opt_lightgun3_crosshair_info to
            fcScene(fcCrosshairDrawer, null, fc("reicast_lightgun3_crosshair", "White", "Red")),
        R.string.flycast_opt_hle_bios_info to fcDiagram(fcHleBiosDrawer),
        R.string.flycast_opt_language_info to fcDiagram(fcLanguageDrawer, null, fc("reicast_language", "Japanese", "English")),
        R.string.flycast_opt_linked_vmu_storage_info to fcDiagram(fcLinkedVmuDrawer),
        R.string.flycast_opt_show_lightgun_settings_info to fcDiagram(fcLightgunSettingsRowsDrawer),
        R.string.flycast_opt_show_vmu_screen_settings_info to fcDiagram(fcVmuSettingsRowsDrawer),
        // Flycast: arcade.
        R.string.flycast_opt_allow_service_buttons_info to fcDiagram(fcServiceButtonsDrawer),
        R.string.flycast_opt_force_freeplay_info to fcDiagram(fcFreeplayDrawer),
        R.string.flycast_opt_coin_limit_info to fcDiagram(fcCoinLimitDrawer, null, fc("reicast_coin_limit", "0", "3")),
        // App settings.
        R.string.settings_help_gpu_driver to fcDiagram(gfxGpuDriverAdreno, null, GPU_SYSTEM_CUSTOM),
        R.string.settings_help_arcade_device to
            fcDiagram(appArcadeDeviceDrawer, R.string.settings_arcade_device_gamepad to R.string.settings_arcade_device_light_gun),
        R.string.settings_help_gyro_stick to
            fcDiagram(gyroStickDrawer, R.string.settings_gyro_stick_right to R.string.settings_gyro_stick_left),
        R.string.settings_help_light_gun_aim to CustomPreview(
            lightGunAimDrawer, usesScene = true, layout = SIDE,
            labels = R.string.settings_light_gun_aim_gyro to R.string.settings_gyro_stick_right
        ),
        R.string.onboarding_bios_desc to CustomPreview(aaBiosPath, layout = SIDE),
        R.string.touch_control_creator_haptics_desc to CustomPreview(PhoneTapDrawer(ampBefore = 0f, ampAfter = 1f), layout = SIDE, labels = OFF_ON)
    )
}
