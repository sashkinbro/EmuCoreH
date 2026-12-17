package com.sbro.emucoreh.ui.common.helppreview

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import com.sbro.emucoreh.R
import com.sbro.emucoreh.core.FlycastCoreOptions
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.AMBER
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.BLUE
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.CORAL
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.GREEN
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.INK
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.MUTED
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.SURFACE_HI
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.TEAL
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.alpha
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.ease
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.fill
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.frac
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.hash
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.path
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.rect
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.sideX
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.stroke
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/*
 * Previews for the Sega-only options: the Sega console cores (region, video timing, sprite limit, audio, border),
 * Saturn and Dreamcast (Flycast) core options, with the choices named by the option's own labels. Options that
 * match a shared effect (texture filtering, frame skip, deadzones...) reuse the shared drawers.
 */

private val OFF_ON = R.string.help_preview_off to R.string.help_preview_on
private val LESS_MORE = R.string.help_preview_less to R.string.help_preview_more
private val PLAIN = SceneOptions()

/** The localized labels of two choices of a Flycast core option, by their stored values. */
internal fun flycastChoices(key: String, before: String, after: String) = PreviewLabelText { context ->
    val option = FlycastCoreOptions.option(key)
    fun label(value: String) = option?.choices?.firstOrNull { it.value == value }?.let { context.getString(it.labelRes) } ?: value
    label(before) to label(after)
}

private fun scene(d: PreviewDrawer, labels: Pair<Int, Int>? = OFF_ON, text: PreviewLabelText? = null) =
    CustomPreview(d, usesScene = true, labels = labels, labelText = text)

private fun diagram(d: PreviewDrawer, labels: Pair<Int, Int>? = OFF_ON, text: PreviewLabelText? = null) =
    CustomPreview(d, layout = PreviewLayout.SideBySide, labels = labels, labelText = text)

/** A small console body with a front slot, centred on (cx, cy). */
internal fun console(c: Canvas, cx: Float, cy: Float, s: Float, accent: Int, u: Float) {
    rect.set(cx - s * 1.3f, cy - s * 0.45f, cx + s * 1.3f, cy + s * 0.45f)
    fill.style = Paint.Style.FILL
    fill.color = 0xFF222B38.toInt()
    c.drawRoundRect(rect, s * 0.2f, s * 0.2f, fill)
    stroke.color = alpha(accent, 0.7f)
    stroke.strokeWidth = u * 0.5f
    c.drawRoundRect(rect, s * 0.2f, s * 0.2f, stroke)
    rect.set(cx - s * 0.8f, cy - s * 0.12f, cx + s * 0.8f, cy + s * 0.04f)
    fill.color = 0xFF0B121B.toInt()
    c.drawRoundRect(rect, s * 0.05f, s * 0.05f, fill)
}

/** A cartridge, [tag] drawn on its label. */
internal fun cartridge(c: Canvas, cx: Float, cy: Float, s: Float, color: Int, tag: String, u: Float) {
    rect.set(cx - s * 0.7f, cy - s * 0.55f, cx + s * 0.7f, cy + s * 0.55f)
    fill.style = Paint.Style.FILL
    fill.color = 0xFF2C3646.toInt()
    c.drawRoundRect(rect, s * 0.12f, s * 0.12f, fill)
    rect.set(cx - s * 0.5f, cy - s * 0.4f, cx + s * 0.5f, cy + s * 0.1f)
    fill.color = alpha(color, 0.85f)
    c.drawRoundRect(rect, s * 0.08f, s * 0.08f, fill)
    EmuKit.label(c, tag, cx, cy - s * 0.15f, s * 0.36f, 0xFF0B121B.toInt())
    rect.set(cx - s * 0.45f, cy + s * 0.32f, cx + s * 0.45f, cy + s * 0.5f)
    fill.color = 0xFFB58A3B.toInt()
    c.drawRect(rect, fill)
}

/**
 * Region: a console set to one region takes a cartridge from the same region and turns away one from
 * another; the picture shows both outcomes.
 */
internal val sgRegionDrawer = PreviewDrawer { c, w, h, t, after, _, d ->
    val u = h / 100f
    EmuKit.backdrop(c, w, h)
    val cx = w / 2f
    val s = min(w * 0.2f, h * 0.2f)
    val lt = (t % 3.2f) / 3.2f
    val approach = ease(lt / 0.5f)
    val cy = h * 0.5f
    console(c, cx, cy + s * 0.9f, s, if (after) GREEN else CORAL, u)
    EmuKit.label(c, if (after) "EU" else "JP", cx, cy + s * 1.55f, s * 0.38f, alpha(INK, 0.85f))
    val y = cy - s * 1.2f + approach * s * 1.2f
    cartridge(c, cx, y - s * 0.4f, s, AMBER, "EU", u)
    if (lt > 0.5f) EmuKit.badge(c, cx + s * 1.25f, cy - s * 0.35f, s * 0.38f, ok = after, u = u)
}

/** Video timing: the same moment at 60 Hz (NTSC) and 50 Hz (PAL): PAL runs a sixth slower. */
internal val sgTimingDrawer = PreviewDrawer { c, w, h, t, pal, scene, d ->
    val u = h / 100f
    scene.draw(c, w, h, if (pal) t * 0.83f else t, PLAIN)
    EmuKit.readout(c, sideX(w, pal), overlayY(d, u, 6f), if (pal) "50" else "60", "Hz", if (pal) AMBER else GREEN, u, 8f)
}

/** Sprite limit: a row of sprites; over the per-line limit some blink out each frame, without the limit all stay. */
internal val sgSpriteLimitDrawer = PreviewDrawer { c, w, h, t, removed, scene, d ->
    val u = h / 100f
    scene.draw(c, w, h, t, PLAIN)
    val n = 10
    val frame = floor(t * 20f).toInt()
    val y = h * 0.8f
    val s = min(w / (n + 2f), u * 9f)
    for (i in 0 until n) {
        val x = w * 0.5f + (i - (n - 1) / 2f) * s * 1.2f
        val hidden = !removed && i >= 6 && hash(i * 17 + frame * 5) > 0.42f
        if (hidden) continue
        fill.style = Paint.Style.FILL
        fill.color = if (i % 2 == 0) AMBER else TEAL
        rect.set(x - s * 0.45f, y - s * 0.45f, x + s * 0.45f, y + s * 0.45f)
        c.drawRoundRect(rect, s * 0.18f, s * 0.18f, fill)
    }
    EmuKit.readout(c, sideX(w, removed), overlayY(d, u, 6f), if (removed) "10/10" else "6/10", null, if (removed) GREEN else AMBER, u, 7f)
}

/** Draws an audio waveform across the picture: [smooth] rounds the corners and drops the harsh high end. */
private fun wave(c: Canvas, w: Float, h: Float, t: Float, u: Float, smooth: Boolean, rich: Boolean, color: Int) {
    val l = w * 0.1f
    val r = w * 0.9f
    val cy = h * 0.5f
    val amp = h * 0.26f
    path.reset()
    val n = 120
    for (i in 0..n) {
        val x = l + (r - l) * i / n
        val ph = (i / n.toFloat()) * 5f + t * 0.6f
        val sq = if (frac(ph) < 0.5f) 1f else -1f
        var v = if (smooth) {
            sin(ph * 2f * PI.toFloat()) * 0.9f + sin(ph * 6f * PI.toFloat()) * 0.12f
        } else sq
        if (rich) v = v * 0.65f + sin(ph * 4f * PI.toFloat()) * 0.35f + sin(ph * 7f * PI.toFloat() + t) * 0.15f
        val y = cy - v * amp
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    stroke.color = color
    stroke.strokeWidth = u * 1.1f
    c.drawPath(path, stroke)
}

/** Low-pass filter: off, the sound is the raw harsh square wave; on, the corners are rounded off. */
internal val sgLowPassDrawer = PreviewDrawer { c, w, h, t, after, _, d ->
    val u = h / 100f
    EmuKit.backdrop(c, w, h)
    stroke.color = 0x22FFFFFF
    stroke.strokeWidth = u * 0.4f
    c.drawLine(w * 0.08f, h * 0.5f, w * 0.92f, h * 0.5f, stroke)
    wave(c, w, h, t, u, smooth = after, rich = false, color = if (after) GREEN else AMBER)
}

/** FM audio: off, only the plain square voices play; on, the layered FM instruments fill the sound. */
internal val sgFmDrawer = PreviewDrawer { c, w, h, t, after, _, d ->
    val u = h / 100f
    EmuKit.backdrop(c, w, h)
    stroke.color = 0x22FFFFFF
    stroke.strokeWidth = u * 0.4f
    c.drawLine(w * 0.08f, h * 0.5f, w * 0.92f, h * 0.5f, stroke)
    wave(c, w, h, t, u, smooth = false, rich = after, color = if (after) TEAL else AMBER)
}

/** Crop vertical border: off, the picture has a blank band top and bottom; on, the band is cut and the picture fills. */
internal val sgCropBorderDrawer = PreviewDrawer { c, w, h, t, after, scene, d ->
    val u = h / 100f
    scene.draw(c, w, h, t, PLAIN)
    if (!after) {
        val band = h * 0.1f
        fill.style = Paint.Style.FILL
        fill.color = 0xFF0A0E14.toInt()
        c.drawRect(0f, 0f, w, band, fill)
        c.drawRect(0f, h - band, w, h, fill)
        stroke.color = alpha(AMBER, 0.8f)
        stroke.strokeWidth = u * 0.6f
        c.drawLine(0f, band, w, band, stroke)
        c.drawLine(0f, h - band, w, h - band, stroke)
    }
}

/** Game Gear resolution: off, the small 160x144 window; on, the full 256x192 picture the cartridge draws. */
internal val sgGgResolutionDrawer = PreviewDrawer { c, w, h, t, full, scene, d ->
    val u = h / 100f
    scene.draw(c, w, h, t, PLAIN)
    fill.style = Paint.Style.FILL
    fill.color = 0xFF0A0E14.toInt()
    if (!full) {
        val ix = w * 0.18f
        val iy = h * 0.14f
        c.drawRect(0f, 0f, w, iy, fill)
        c.drawRect(0f, h - iy, w, h, fill)
        c.drawRect(0f, iy, ix, h - iy, fill)
        c.drawRect(w - ix, iy, w, h - iy, fill)
        stroke.color = alpha(AMBER, 0.8f)
        stroke.strokeWidth = u * 0.6f
        rect.set(ix, iy, w - ix, h - iy)
        c.drawRect(rect, stroke)
    }
    EmuKit.readout(c, sideX(w, full), overlayY(d, u, 6f), if (full) "256" else "160", "px", if (full) GREEN else AMBER, u, 7f)
}

/** Saturn cartridge: the add-on slot takes an extended RAM or backup cartridge; with none the slot is empty. */
internal val sgSaturnCartDrawer = PreviewDrawer { c, w, h, t, inserted, _, d ->
    val u = h / 100f
    EmuKit.backdrop(c, w, h)
    val cx = w / 2f
    val s = min(w * 0.2f, h * 0.2f)
    val cy = h * 0.6f
    console(c, cx, cy, s, TEAL, u)
    val lt = (t % 3f) / 3f
    if (inserted) {
        val y = cy - s * 1.6f + ease(lt / 0.6f) * s * 1.35f
        cartridge(c, cx, y, s * 0.9f, TEAL, "RAM", u)
    } else {
        EmuKit.label(c, "-", cx, cy - s * 1.1f, s * 0.8f, alpha(MUTED, 0.8f))
    }
}

/** CD image cache: off, the game keeps reading the disc; on, the whole disc is copied into RAM first. */
internal val sgCdCacheDrawer = PreviewDrawer { c, w, h, t, cached, _, d ->
    val u = h / 100f
    EmuKit.backdrop(c, w, h)
    val loop = 6f
    val lt = t % loop
    val loadEnd = if (cached) 1.8f else 0.6f
    val stX = w * 0.18f
    val ramX = w * 0.82f
    val y = h * 0.34f
    GfxIcons.disc(c, stX, y, h * 0.12f, TEAL)
    EmuKit.chip(c, ramX, y, h * 0.2f, if (cached) TEAL else MUTED, "RAM", u)
    if (cached) {
        rect.set(ramX - h * 0.1f, y + h * 0.13f, ramX + h * 0.1f, y + h * 0.15f)
        fill.style = Paint.Style.FILL
        fill.color = 0x33FFFFFF
        c.drawRect(rect, fill)
        rect.right = rect.left + h * 0.2f * (lt / loadEnd).coerceIn(0f, 1f)
        fill.color = TEAL
        c.drawRect(rect, fill)
    }
    SharedKit.link(c, stX + h * 0.14f, y, ramX - h * 0.13f, y, 0x33FFFFFF, u)
    for (i in 0 until 10) {
        val p = frac(lt * 1.4f + i / 10f)
        val on = if (cached) lt < loadEnd else lt > loadEnd && (i % 3 == 0)
        if (on) SharedKit.packet(c, stX + h * 0.14f, y, ramX - h * 0.13f, y, p, u, if (cached) TEAL else AMBER)
    }
    // The frame-time line while playing: flat when cached, spiking on every disc read when not.
    val gl = w * 0.08f
    val gr = w * 0.92f
    val gy = h * 0.8f
    val gh = h * 0.18f
    stroke.color = 0x22FFFFFF
    stroke.strokeWidth = u * 0.4f
    c.drawLine(gl, gy, gr, gy, stroke)
    if (lt > loadEnd) {
        val n = 40
        val shown = ((lt - loadEnd) / (loop - loadEnd) * n).toInt().coerceIn(1, n)
        stroke.color = if (cached) GREEN else AMBER
        stroke.strokeWidth = u * 0.8f
        var px = gl
        var py = gy
        for (i in 1..shown) {
            val x = gl + (gr - gl) * i / n
            val yy = gy - (if (!cached && i % 9 == 4) gh else gh * 0.12f)
            c.drawLine(px, py, x, yy, stroke)
            px = x; py = yy
        }
    }
}

/** Mid-frame input sampling: input is read once per frame (late response) or in the middle (earlier response). */
internal val sgMidSyncDrawer = PreviewDrawer { c, w, h, t, after, _, d ->
    val u = h / 100f
    EmuKit.backdrop(c, w, h)
    val l = w * 0.1f
    val r = w * 0.9f
    val y = h * 0.4f
    val frameW = (r - l) / 3f
    for (i in 0 until 3) {
        rect.set(l + i * frameW + u * 0.4f, y - h * 0.12f, l + (i + 1) * frameW - u * 0.4f, y + h * 0.12f)
        fill.style = Paint.Style.FILL
        fill.color = 0x22FFFFFF
        c.drawRoundRect(rect, u, u, fill)
        val mark = l + i * frameW + frameW * (if (after) 0.5f else 0.96f)
        stroke.color = if (after) GREEN else AMBER
        stroke.strokeWidth = u * 0.9f
        c.drawLine(mark, y - h * 0.16f, mark, y + h * 0.16f, stroke)
    }
    val lat = if (after) 8 else 17
    EmuKit.readout(c, w / 2f, h * 0.75f, lat.toString(), "ms", if (after) GREEN else AMBER, u, 10f)
}

/** Cable type: a VGA picture is sharp; composite video smears the colour and shows scanlines. */
internal val fcCableDrawer = PreviewDrawer { c, w, h, t, tv, scene, _ ->
    scene.draw(c, w, h, t, PLAIN)
    if (tv) {
        GfxPost.scanlines(c, w, h, max(2f, h / 60f), 0.35f)
        GfxPost.vignette(c, w, h, 0.4f)
        fill.style = Paint.Style.FILL
        fill.color = 0x16FF4040
        c.drawRect(w * 0.012f, 0f, w, h, fill)
        fill.color = 0x164040FF
        c.drawRect(0f, 0f, w - w * 0.012f, h, fill)
    }
}

/** Screen rotation: horizontal fills the wide frame; vertical turns the game into a tall column. */
internal val fcRotationDrawer = PreviewDrawer { c, w, h, t, vertical, scene, d ->
    val u = h / 100f
    EmuKit.backdrop(c, w, h)
    if (!vertical) {
        c.save()
        c.clipRect(w * 0.04f, h * 0.06f, w * 0.96f, h * 0.94f)
        scene.draw(c, w, h, t, PLAIN)
        c.restore()
    } else {
        val bw = h * 0.88f * 0.75f
        val x0 = w / 2f - bw / 2f
        c.save()
        c.clipRect(x0, h * 0.06f, x0 + bw, h * 0.94f)
        c.translate(x0, h * 0.06f)
        c.scale(bw / w * 1.4f, 0.88f * 1.0f)
        scene.draw(c, w, h, t, PLAIN)
        c.restore()
        stroke.color = alpha(TEAL, 0.7f)
        stroke.strokeWidth = u * 0.6f
        rect.set(x0, h * 0.06f, x0 + bw, h * 0.94f)
        c.drawRect(rect, stroke)
    }
}

/** Fog: with fog off the distance stays crisp and flat; on, it fades into a haze. */
internal val fcFogDrawer = PreviewDrawer { c, w, h, t, fog, scene, _ ->
    scene.draw(c, w, h, t, PLAIN)
    if (fog) {
        val horizon = GfxKit.horizon(scene, h)
        fill.style = Paint.Style.FILL
        for (i in 0 until 8) {
            val a = 0.28f * (1f - i / 8f)
            fill.color = alpha(0xFFC9D3E0.toInt(), a)
            c.drawRect(0f, horizon - h * 0.12f + i * h * 0.03f, w, horizon + h * 0.03f * (i + 1), fill)
        }
    }
}

/** Shadow volumes: modifier volumes are the shadows and lighting cut out under objects; off, the ground stays flat. */
internal val fcShadowDrawer = PreviewDrawer { c, w, h, t, on, scene, _ ->
    scene.draw(c, w, h, t, PLAIN)
    if (on) {
        fill.style = Paint.Style.FILL
        fill.color = 0x66000000
        val cx = w * (0.5f + 0.06f * sin(t * 0.9f))
        rect.set(cx - w * 0.14f, h * 0.76f, cx + w * 0.14f, h * 0.84f)
        c.drawOval(rect, fill)
    }
}

/** Light gun crosshair: the crosshair shown over the game in the chosen colour and scale. */
internal val fcCrosshairDrawer = PreviewDrawer { c, w, h, t, after, scene, d ->
    val u = h / 100f
    scene.draw(c, w, h, t, PLAIN)
    val cx = sideX(w, after) + sin(t * 1.3f) * w * 0.05f
    val cy = h * 0.5f + sin(t * 0.9f + 1f) * h * 0.1f
    val r = u * (if (after) 11f else 7f)
    stroke.color = if (after) CORAL else INK
    stroke.strokeWidth = u * 1.1f
    c.drawCircle(cx, cy, r, stroke)
    c.drawLine(cx - r * 1.5f, cy, cx - r * 0.5f, cy, stroke)
    c.drawLine(cx + r * 0.5f, cy, cx + r * 1.5f, cy, stroke)
    c.drawLine(cx, cy - r * 1.5f, cx, cy - r * 0.5f, stroke)
    c.drawLine(cx, cy + r * 0.5f, cx, cy + r * 1.5f, stroke)
}

/** Light gun cursor: with it on, the app draws the aiming cross; off, the game shows only its own reticle (or none). */
internal val fcCursorDrawer = PreviewDrawer { c, w, h, t, on, scene, d ->
    val u = h / 100f
    scene.draw(c, w, h, t, PLAIN)
    if (!on) return@PreviewDrawer
    val cx = sideX(w, true) + sin(t * 1.3f) * w * 0.05f
    val cy = h * 0.5f + sin(t * 0.9f + 1f) * h * 0.1f
    val r = u * 8f
    stroke.color = CORAL
    stroke.strokeWidth = u * 1.1f
    c.drawCircle(cx, cy, r, stroke)
    c.drawLine(cx - r * 1.5f, cy, cx - r * 0.5f, cy, stroke)
    c.drawLine(cx + r * 0.5f, cy, cx + r * 1.5f, cy, stroke)
    c.drawLine(cx, cy - r * 1.5f, cx, cy - r * 0.5f, stroke)
    c.drawLine(cx, cy + r * 0.5f, cx, cy + r * 1.5f, stroke)
}

/** Network: the console talks to the internet through a router; off, the link is dashed and idle. */
internal val fcNetworkDrawer = PreviewDrawer { c, w, h, t, on, _, d ->
    val u = h / 100f
    EmuKit.backdrop(c, w, h)
    val y = h * 0.46f
    val x0 = w * 0.18f
    val x1 = w * 0.5f
    val x2 = w * 0.82f
    val s = min(w * 0.1f, h * 0.12f)
    console(c, x0, y, s * 0.8f, if (on) TEAL else MUTED, u)
    SharedKit.router(c, x1, y + s * 0.2f, s * 0.8f, u, if (on) 0.75f else 0f)
    SharedKit.cloud(c, x2, y, s * 0.9f, if (on) alpha(BLUE, 0.85f) else alpha(MUTED, 0.5f))
    SharedKit.link(c, x0 + s * 1.3f, y, x1 - s, y, if (on) alpha(TEAL, 0.7f) else 0x33FFFFFF, u, dashed = !on)
    SharedKit.link(c, x1 + s, y, x2 - s * 1.1f, y, if (on) alpha(TEAL, 0.7f) else 0x33FFFFFF, u, dashed = !on)
    if (on) {
        for (i in 0 until 3) {
            val p = frac(t * 0.7f + i / 3f)
            SharedKit.packet(c, x0 + s * 1.3f, y, x2 - s * 1.1f, y, p, u * 1.1f, TEAL)
        }
    }
}

/** Expansion slots: a controller with a memory card, or a vibration pack, plugged into its slot. */
internal val fcExpansionDrawer = PreviewDrawer { c, w, h, t, pack, _, d ->
    val u = h / 100f
    EmuKit.backdrop(c, w, h)
    val cx = w / 2f
    val s = min(w * 0.17f, h * 0.2f)
    rect.set(cx - s * 1.5f, h * 0.2f, cx + s * 1.5f, h * 0.2f + s * 1.4f)
    fill.style = Paint.Style.FILL
    fill.color = 0xFF2C3646.toInt()
    c.drawRoundRect(rect, s * 0.5f, s * 0.5f, fill)
    stroke.color = 0x66FFFFFF
    stroke.strokeWidth = u * 0.5f
    c.drawRoundRect(rect, s * 0.5f, s * 0.5f, stroke)
    val slotY = rect.bottom
    val lt = (t % 3f) / 3f
    val y = slotY + s * 0.2f + (1f - ease(lt / 0.5f)) * s * 0.9f
    val shake = if (pack && lt > 0.55f) sin(t * 60f) * u * 0.6f else 0f
    rect.set(cx - s * 0.6f + shake, y, cx + s * 0.6f + shake, y + s * 1.1f)
    fill.color = if (pack) alpha(AMBER, 0.9f) else alpha(TEAL, 0.9f)
    c.drawRoundRect(rect, s * 0.15f, s * 0.15f, fill)
    EmuKit.label(c, if (pack) "~" else "VMU", cx + shake, y + s * 0.55f, s * (if (pack) 0.7f else 0.34f), 0xFF0B121B.toInt())
}

/** A VMU screen drawn over the game: [mode] 0 toggles it, 1 moves it, 2 resizes it, 3 fades it. */
private fun vmuDrawer(mode: Int) = PreviewDrawer { c, w, h, t, after, scene, d ->
    val u = h / 100f
    scene.draw(c, w, h, t, PLAIN)
    val show = mode != 0 || true
    val bw = when (mode) { 2 -> if (after) w * 0.26f else w * 0.1f; else -> w * 0.16f }
    val bh = bw * 0.7f
    val opacity = if (mode == 3) (if (after) 1f else 0.3f) else 1f
    if (mode == 0 && !after) return@PreviewDrawer
    val margin = u * 3f
    val left = if (mode == 1 && !after) margin else if (mode == 1) w - bw - margin else margin
    val top = if (mode == 1 && !after) margin else if (mode == 1) h - bh - margin else margin
    rect.set(left, top, left + bw, top + bh)
    fill.style = Paint.Style.FILL
    fill.color = alpha(0xFF8FBF9A.toInt(), opacity)
    c.drawRoundRect(rect, u, u, fill)
    // The lit pixels of the VMU's tiny display: a moving pattern.
    fill.color = alpha(0xFF1D2A22.toInt(), opacity)
    val cols = 12
    val rows = 8
    val cw = bw * 0.9f / cols
    val ch = bh * 0.9f / rows
    val frame = floor(t * 4f).toInt()
    for (iy in 0 until rows) for (ix in 0 until cols) {
        if (hash(ix * 7 + iy * 13 + frame * 3) > 0.62f) {
            val x = left + bw * 0.05f + ix * cw
            val y = top + bh * 0.05f + iy * ch
            c.drawRect(x, y, x + cw * 0.85f, y + ch * 0.85f, fill)
        }
    }
}

/** VMU pixel colours: the lit pixels in the default green-grey versus a bright chosen colour. */
internal val fcVmuColorDrawer = PreviewDrawer { c, w, h, t, after, scene, d ->
    val u = h / 100f
    scene.draw(c, w, h, t, PLAIN)
    val bw = w * 0.22f
    val bh = bw * 0.7f
    rect.set(u * 3f, u * 3f, u * 3f + bw, u * 3f + bh)
    fill.style = Paint.Style.FILL
    fill.color = if (after) 0xFF0B2A44.toInt() else 0xFF8FBF9A.toInt()
    c.drawRoundRect(rect, u, u, fill)
    fill.color = if (after) 0xFF5FD6FF.toInt() else 0xFF1D2A22.toInt()
    val cols = 12
    val rows = 8
    val cw = bw * 0.9f / cols
    val ch = bh * 0.9f / rows
    val frame = floor(t * 4f).toInt()
    for (iy in 0 until rows) for (ix in 0 until cols) {
        if (hash(ix * 7 + iy * 13 + frame * 3) > 0.62f) {
            val x = u * 3f + bw * 0.05f + ix * cw
            val y = u * 3f + bh * 0.05f + iy * ch
            c.drawRect(x, y, x + cw * 0.85f, y + ch * 0.85f, fill)
        }
    }
}

/** 32 MB RAM mod: the RAM bar is 16 MB, or doubled to 32 MB for the games that need more. */
internal val fcRamModDrawer = PreviewDrawer { c, w, h, t, after, _, d ->
    val u = h / 100f
    EmuKit.backdrop(c, w, h)
    val cx = w / 2f
    val bars = if (after) 4 else 2
    val bw = w * 0.14f
    val gap = bw * 0.25f
    val total = 4 * bw + 3 * gap
    for (i in 0 until 4) {
        val x = cx - total / 2f + i * (bw + gap)
        rect.set(x, h * 0.3f, x + bw, h * 0.62f)
        fill.style = Paint.Style.FILL
        fill.color = if (i < bars) alpha(TEAL, 0.9f) else 0x22FFFFFF
        c.drawRoundRect(rect, u * 1.2f, u * 1.2f, fill)
    }
    EmuKit.readout(c, cx, h * 0.8f, if (after) "32" else "16", "MB", if (after) GREEN else AMBER, u, 10f)
}

/** Pad vibration: the controller shakes while the game rumbles it; off, it stays still. */
internal val sgVibrationDrawer = PreviewDrawer { c, w, h, t, on, _, d ->
    val u = h / 100f
    EmuKit.backdrop(c, w, h)
    val cx = w / 2f
    val cy = h * 0.5f
    val s = min(w * 0.24f, h * 0.3f)
    val shake = if (on) sin(t * 55f) * u * 0.9f else 0f
    rect.set(cx - s + shake, cy - s * 0.5f, cx + s + shake, cy + s * 0.5f)
    fill.style = Paint.Style.FILL
    fill.color = 0xFF2C3646.toInt()
    c.drawRoundRect(rect, s * 0.4f, s * 0.4f, fill)
    stroke.color = if (on) alpha(AMBER, 0.9f) else 0x66FFFFFF
    stroke.strokeWidth = u * 0.6f
    c.drawRoundRect(rect, s * 0.4f, s * 0.4f, stroke)
    fill.color = 0xFF56627A.toInt()
    c.drawCircle(cx - s * 0.5f + shake, cy, s * 0.17f, fill)
    c.drawCircle(cx + s * 0.5f + shake, cy, s * 0.17f, fill)
    if (on) {
        stroke.color = alpha(AMBER, 0.6f)
        stroke.strokeWidth = u * 0.7f
        for (k in 0..1) {
            val dx = (k + 1) * s * 0.18f
            c.drawLine(cx - s - dx, cy - s * 0.2f, cx - s - dx, cy + s * 0.2f, stroke)
            c.drawLine(cx + s + dx, cy - s * 0.2f, cx + s + dx, cy + s * 0.2f, stroke)
        }
    }
}

/** Region of the Dreamcast: the same region lock, shown as the Flycast region choice. */
internal val fcRegionLabelText = flycastChoices("reicast_region", "Japan", "Europe")

internal val segaPreviews: List<Pair<Int, CustomPreview>> by lazy {
    val side = PreviewLayout.SideBySide
    val fc = FlycastCoreOptions
    listOf(
        // Sega console cores (Genesis family, Master System, Game Gear).
        R.string.sega_region_help to diagram(sgRegionDrawer, R.string.flycast_opt_region_choice_japan to R.string.flycast_opt_region_choice_europe),
        R.string.sega_timing_help to scene(sgTimingDrawer, R.string.sega_ntsc to R.string.sega_pal),
        R.string.sega_sprite_limit_help to scene(sgSpriteLimitDrawer),
        R.string.sega_low_pass_help to diagram(sgLowPassDrawer),
        R.string.sega_fm_audio_help to diagram(sgFmDrawer),
        R.string.sega_crop_border_help to scene(sgCropBorderDrawer),
        R.string.sega_gg_resolution_help to scene(sgGgResolutionDrawer),
        // Saturn.
        R.string.saturn_cart_help to diagram(sgSaturnCartDrawer, R.string.touch_control_creator_none to R.string.saturn_cart_4m),
        R.string.saturn_cd_image_cache_desc to diagram(sgCdCacheDrawer),
        R.string.saturn_midsync_desc to diagram(sgMidSyncDrawer),
        // Dreamcast (Flycast): video.
        R.string.flycast_opt_region_info to diagram(sgRegionDrawer, text = flycastChoices("reicast_region", "Japan", "Europe")),
        R.string.flycast_opt_cable_type_info to scene(fcCableDrawer, text = flycastChoices("reicast_cable_type", "VGA", "TV (Composite)")),
        R.string.flycast_opt_broadcast_info to scene(sgTimingDrawer, text = flycastChoices("reicast_broadcast", "NTSC", "PAL")),
        R.string.flycast_opt_screen_rotation_info to scene(fcRotationDrawer, text = flycastChoices("reicast_screen_rotation", "horizontal", "vertical")),
        R.string.flycast_opt_alpha_sorting_info to scene(
            gfxRov, text = flycastChoices("reicast_alpha_sorting", "per-strip (fast, least accurate)", "per-pixel (accurate)")
        ),
        R.string.flycast_opt_mipmapping_info to scene(gfxMipmapping),
        R.string.flycast_opt_fog_info to scene(fcFogDrawer),
        R.string.flycast_opt_volume_modifier_enable_info to scene(fcShadowDrawer),
        R.string.flycast_opt_auto_skip_frame_info to scene(sharedAutoFrameskipDrawer, text = flycastChoices("reicast_auto_skip_frame", "disabled", "more")),
        R.string.flycast_opt_detect_vsync_swap_interval_info to scene(sharedDetectSwapDrawer),
        R.string.flycast_opt_texupscale_info to CustomPreview(
            sharedTextureScaleLevelDrawer, layout = side, labelText = flycastChoices("reicast_texupscale", "1", "4")
        ),
        R.string.flycast_opt_custom_textures_info to CustomPreview(sharedTextureReplacementDrawer, layout = side, labels = OFF_ON),
        R.string.flycast_opt_preload_custom_textures_info to scene(gfxTexturePreloading),
        R.string.flycast_opt_gdrom_fast_loading_info to fastCdvd(centered = true).labeled(labels = OFF_ON),
        R.string.flycast_opt_dc_32mb_mod_info to diagram(fcRamModDrawer),
        // Dreamcast: input and expansions.
        R.string.flycast_opt_analog_stick_deadzone_info to CustomPreview(
            DeadzoneDrawer(physical = true, dzBefore = 0f, dzAfter = 0.25f, tagBefore = "0%", tagAfter = "25%"),
            layout = side, labels = LESS_MORE
        ),
        R.string.flycast_opt_trigger_deadzone_info to CustomPreview(triggerDeadzoneDrawer, layout = side, labels = LESS_MORE),
        R.string.flycast_opt_digital_triggers_info to CustomPreview(digitalTriggerDrawer, layout = side, labels = OFF_ON),
        R.string.flycast_opt_lightgun_crosshair_size_scaling_info to scene(fcCrosshairDrawer, LESS_MORE),
        R.string.flycast_opt_lightgun1_crosshair_info to scene(fcCrosshairDrawer, text = flycastChoices("reicast_lightgun1_crosshair", "White", "Red")),
        R.string.flycast_opt_lightgun2_crosshair_info to scene(fcCrosshairDrawer, text = flycastChoices("reicast_lightgun2_crosshair", "White", "Red")),
        R.string.flycast_opt_lightgun4_crosshair_info to scene(fcCrosshairDrawer, text = flycastChoices("reicast_lightgun4_crosshair", "White", "Red")),
        R.string.flycast_opt_emulate_bba_info to diagram(fcNetworkDrawer),
        R.string.flycast_opt_dcnet_info to diagram(fcNetworkDrawer),
        R.string.flycast_opt_upnp_info to diagram(fcNetworkDrawer),
        R.string.flycast_opt_network_output_info to diagram(fcNetworkDrawer),
        R.string.flycast_opt_device_port1_slot1_info to diagram(fcExpansionDrawer, text = flycastChoices("reicast_device_port1_slot1", "VMU", "Purupuru")),
        R.string.flycast_opt_device_port1_slot2_info to diagram(fcExpansionDrawer, text = flycastChoices("reicast_device_port1_slot2", "VMU", "Purupuru")),
        R.string.flycast_opt_device_port2_slot1_info to diagram(fcExpansionDrawer, text = flycastChoices("reicast_device_port2_slot1", "VMU", "Purupuru")),
        R.string.flycast_opt_device_port2_slot2_info to diagram(fcExpansionDrawer, text = flycastChoices("reicast_device_port2_slot2", "VMU", "Purupuru")),
        R.string.flycast_opt_device_port3_slot1_info to diagram(fcExpansionDrawer, text = flycastChoices("reicast_device_port3_slot1", "VMU", "Purupuru")),
        R.string.flycast_opt_device_port3_slot2_info to diagram(fcExpansionDrawer, text = flycastChoices("reicast_device_port3_slot2", "VMU", "Purupuru")),
        R.string.flycast_opt_device_port4_slot1_info to diagram(fcExpansionDrawer, text = flycastChoices("reicast_device_port4_slot1", "VMU", "Purupuru")),
        R.string.flycast_opt_device_port4_slot2_info to diagram(fcExpansionDrawer, text = flycastChoices("reicast_device_port4_slot2", "VMU", "Purupuru")),
        // App settings shared by the Sega systems.
        R.string.settings_help_pad_vibration to diagram(sgVibrationDrawer),
        R.string.settings_help_pad_vibration_fallback to diagram(sgVibrationDrawer),
        R.string.settings_help_pad_vibration_test to diagram(sgVibrationDrawer),
        R.string.settings_help_light_gun_cursor to scene(fcCursorDrawer),
        R.string.settings_light_gun_cursor_desc to scene(fcCursorDrawer),
        R.string.settings_help_pad_vibration_strength to diagram(sgVibrationDrawer, LESS_MORE),
        R.string.settings_target_fps_desc to CustomPreview(sharedTargetFpsDrawer, usesScene = true, labelText = PreviewLabelText {
            "30" to it.getString(R.string.settings_aspect_ratio_auto)
        }),
        R.string.settings_help_gyro_invert_x to CustomPreview(GyroInvertDrawer(vertical = false), layout = side, labels = OFF_ON),
        R.string.settings_help_gyro_invert_y to CustomPreview(GyroInvertDrawer(vertical = true), layout = side, labels = OFF_ON),
        R.string.settings_display_crop_desc to scene(gfxDisplayCrop),
        R.string.flycast_opt_vmu1_screen_display_info to scene(vmuDrawer(0)),
        R.string.flycast_opt_vmu1_screen_position_info to scene(vmuDrawer(1),
            text = flycastChoices("reicast_vmu1_screen_position", "Upper Left", "Lower Right")),
        R.string.flycast_opt_vmu1_screen_size_mult_info to scene(vmuDrawer(2),
            text = flycastChoices("reicast_vmu1_screen_size_mult", "1x", "4x")),
        R.string.flycast_opt_vmu1_screen_opacity_info to scene(vmuDrawer(3), LESS_MORE),
        R.string.flycast_opt_vmu1_pixel_on_color_info to scene(fcVmuColorDrawer,
            text = flycastChoices("reicast_vmu1_pixel_on_color", "DEFAULT_ON 00", "LIGHT_BLUE 04")),
        R.string.flycast_opt_vmu1_pixel_off_color_info to scene(fcVmuColorDrawer,
            text = flycastChoices("reicast_vmu1_pixel_off_color", "DEFAULT_OFF 01", "BLUE 03")),
        R.string.flycast_opt_vmu2_screen_display_info to scene(vmuDrawer(0)),
        R.string.flycast_opt_vmu2_screen_position_info to scene(vmuDrawer(1),
            text = flycastChoices("reicast_vmu2_screen_position", "Upper Left", "Lower Right")),
        R.string.flycast_opt_vmu2_screen_size_mult_info to scene(vmuDrawer(2),
            text = flycastChoices("reicast_vmu2_screen_size_mult", "1x", "4x")),
        R.string.flycast_opt_vmu2_screen_opacity_info to scene(vmuDrawer(3), LESS_MORE),
        R.string.flycast_opt_vmu2_pixel_on_color_info to scene(fcVmuColorDrawer,
            text = flycastChoices("reicast_vmu2_pixel_on_color", "DEFAULT_ON 00", "LIGHT_BLUE 04")),
        R.string.flycast_opt_vmu2_pixel_off_color_info to scene(fcVmuColorDrawer,
            text = flycastChoices("reicast_vmu2_pixel_off_color", "DEFAULT_OFF 01", "BLUE 03")),
        R.string.flycast_opt_vmu3_screen_display_info to scene(vmuDrawer(0)),
        R.string.flycast_opt_vmu3_screen_position_info to scene(vmuDrawer(1),
            text = flycastChoices("reicast_vmu3_screen_position", "Upper Left", "Lower Right")),
        R.string.flycast_opt_vmu3_screen_size_mult_info to scene(vmuDrawer(2),
            text = flycastChoices("reicast_vmu3_screen_size_mult", "1x", "4x")),
        R.string.flycast_opt_vmu3_screen_opacity_info to scene(vmuDrawer(3), LESS_MORE),
        R.string.flycast_opt_vmu3_pixel_on_color_info to scene(fcVmuColorDrawer,
            text = flycastChoices("reicast_vmu3_pixel_on_color", "DEFAULT_ON 00", "LIGHT_BLUE 04")),
        R.string.flycast_opt_vmu3_pixel_off_color_info to scene(fcVmuColorDrawer,
            text = flycastChoices("reicast_vmu3_pixel_off_color", "DEFAULT_OFF 01", "BLUE 03")),
        R.string.flycast_opt_vmu4_screen_display_info to scene(vmuDrawer(0)),
        R.string.flycast_opt_vmu4_screen_position_info to scene(vmuDrawer(1),
            text = flycastChoices("reicast_vmu4_screen_position", "Upper Left", "Lower Right")),
        R.string.flycast_opt_vmu4_screen_size_mult_info to scene(vmuDrawer(2),
            text = flycastChoices("reicast_vmu4_screen_size_mult", "1x", "4x")),
        R.string.flycast_opt_vmu4_screen_opacity_info to scene(vmuDrawer(3), LESS_MORE),
        R.string.flycast_opt_vmu4_pixel_on_color_info to scene(fcVmuColorDrawer,
            text = flycastChoices("reicast_vmu4_pixel_on_color", "DEFAULT_ON 00", "LIGHT_BLUE 04")),
        R.string.flycast_opt_vmu4_pixel_off_color_info to scene(fcVmuColorDrawer,
            text = flycastChoices("reicast_vmu4_pixel_off_color", "DEFAULT_OFF 01", "BLUE 03"))
    )
}
