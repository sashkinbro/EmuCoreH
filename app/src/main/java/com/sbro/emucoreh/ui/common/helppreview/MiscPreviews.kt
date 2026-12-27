// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.ui.common.helppreview

import android.graphics.Canvas
import android.graphics.Path
import android.graphics.RectF
import com.sbro.emucoreh.R
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Help previews for auto-save on exit / auto-load on start and the emulator data location. Everything is
 * drawn with the controls kit ([Ck]) plus the small glyphs in [MiscKit].
 */
internal val miscPreviews: List<Pair<Int, CustomPreview>> by lazy {
    val offOn = R.string.help_preview_off to R.string.help_preview_on
    val side = PreviewLayout.SideBySide
    listOf(
        R.string.emulation_auto_save_on_exit_desc to CustomPreview(autoSaveOnExitDrawer, layout = side, labels = offOn),
        R.string.emulation_auto_load_on_start_desc to CustomPreview(autoLoadOnStartDrawer, layout = side, labels = offOn),
        R.string.emulator_data_location_description to CustomPreview(
            dataLocationDrawer, layout = side,
            labels = R.string.emulator_data_location_internal to R.string.emulator_data_location_sd_card
        ),
        R.string.files_help to CustomPreview(
            fileManagerDrawer, layout = side,
            labels = R.string.files_other to R.string.files_title
        ))
}

private const val PIF = 3.1415927f

/** Small shared glyphs and helpers for the misc previews; drawn with the [Ck] paints, so nothing allocates. */
internal object MiscKit {
    val box = RectF()
    val box2 = RectF()
    private val clip = Path()

    fun rr(c: Canvas, l: Float, t: Float, r: Float, b: Float, rad: Float, color: Int) {
        box.set(l, t, r, b)
        Ck.fill.color = color
        c.drawRoundRect(box, rad, rad, Ck.fill)
    }

    fun rrStroke(c: Canvas, l: Float, t: Float, r: Float, b: Float, rad: Float, color: Int, width: Float) {
        box.set(l, t, r, b)
        Ck.stroke.color = color
        Ck.stroke.strokeWidth = width
        c.drawRoundRect(box, rad, rad, Ck.stroke)
    }

    fun line(c: Canvas, x0: Float, y0: Float, x1: Float, y1: Float, color: Int, width: Float) {
        Ck.stroke.color = color
        Ck.stroke.strokeWidth = width
        c.drawLine(x0, y0, x1, y1, Ck.stroke)
    }

    fun dot(c: Canvas, x: Float, y: Float, r: Float, color: Int) {
        Ck.fill.color = color
        c.drawCircle(x, y, r, Ck.fill)
    }

    fun ring(c: Canvas, x: Float, y: Float, r: Float, color: Int, width: Float) {
        Ck.stroke.color = color
        Ck.stroke.strokeWidth = width
        c.drawCircle(x, y, r, Ck.stroke)
    }

    /** Eased 0 → 1 while [p] goes from [a] to [b]. */
    fun span(p: Float, a: Float, b: Float) = Ck.ease((p - a) / (b - a))

    /** The miniature game picture in [r] (rounded), with a hopping hero; [t] < 0 freezes it. */
    fun game(c: Canvas, r: RectF, t: Float, a: Float, rad: Float = 0f) {
        if (a <= 0.01f) return
        c.save()
        clip.reset()
        clip.addRoundRect(r, rad, rad, Path.Direction.CW)
        c.clipPath(clip)
        Ck.miniGame(c, r, a)
        val tt = if (t < 0f) 1.3f else t
        val ground = r.top + r.height() * 0.62f
        val hr = r.height() * 0.07f
        val hx = r.left + r.width() * (0.12f + 0.76f * Ck.frac(tt * 0.22f))
        val hy = ground - hr - abs(sin(tt * 4.5f)) * r.height() * 0.16f
        dot(c, hx, hy, hr, Ck.alpha(Ck.WHITE, a))
        dot(c, hx + hr * 0.35f, hy - hr * 0.2f, hr * 0.28f, Ck.alpha(0xFF0B1118.toInt(), a))
        c.restore()
    }

    /** A clock face: the auto in auto-save. */
    fun clock(c: Canvas, cx: Float, cy: Float, r: Float, color: Int, t: Float, a: Float = 1f) {
        ring(c, cx, cy, r, Ck.alpha(color, a), max(1.2f * Ck.d, r * 0.16f))
        val ang = t * 1.6f
        line(c, cx, cy, cx + cos(ang) * r * 0.62f, cy + sin(ang) * r * 0.62f, Ck.alpha(color, a), max(1.2f * Ck.d, r * 0.14f))
        line(c, cx, cy, cx, cy - r * 0.45f, Ck.alpha(color, a), max(1.2f * Ck.d, r * 0.14f))
    }

    /** A folder; [s] is about its width. */
    fun folder(c: Canvas, cx: Float, cy: Float, s: Float, color: Int, a: Float = 1f) {
        val hw = s / 2f
        val hh = s * 0.36f
        rr(c, cx - hw, cy - hh - s * 0.1f, cx - hw + s * 0.42f, cy - hh + s * 0.1f, s * 0.06f, Ck.alpha(Ck.mixColor(color, Ck.BLACK, 0.3f), a))
        rr(c, cx - hw, cy - hh, cx + hw, cy + hh, s * 0.08f, Ck.alpha(color, a))
        rr(c, cx - hw, cy - hh + s * 0.14f, cx + hw, cy + hh, s * 0.08f, Ck.alpha(Ck.mixColor(color, Ck.WHITE, 0.15f), a))
    }

    /** A memory card. */
    fun memoryCard(c: Canvas, cx: Float, cy: Float, s: Float, color: Int, a: Float = 1f) {
        val hw = s * 0.34f
        val hh = s * 0.48f
        rr(c, cx - hw, cy - hh, cx + hw, cy + hh, s * 0.07f, Ck.alpha(0xFF2E3644.toInt(), a))
        rrStroke(c, cx - hw, cy - hh, cx + hw, cy + hh, s * 0.07f, Ck.alpha(color, a), max(1f, s * 0.05f))
        rr(c, cx - hw * 0.7f, cy - hh * 0.35f, cx + hw * 0.7f, cy + hh * 0.25f, s * 0.04f, Ck.alpha(color, 0.75f * a))
        for (i in 0 until 4) {
            val x = cx - hw * 0.6f + i * hw * 0.4f
            line(c, x, cy + hh * 0.55f, x, cy + hh * 0.85f, Ck.alpha(Ck.GOLD, a), max(1f, s * 0.05f))
        }
    }

    /** An arrow head of a dashed hint arrow; draws the whole arrow dimmed or lit. */
    fun hint(c: Canvas, x0: Float, y0: Float, x1: Float, y1: Float, lit: Float) {
        Ck.arrow(c, x0, y0, x1, y1, Ck.alpha(Ck.mixColor(Ck.WHITE, Ck.TEAL, lit), 0.3f + 0.6f * lit), (1.8f + 0.8f * lit) * Ck.d)
    }

    /** Draws the dashed outline of an empty slot. */
    fun empty(c: Canvas, l: Float, t: Float, r: Float, b: Float, rad: Float, color: Int) {
        Ck.stroke.pathEffect = Ck.dashed()
        rrStroke(c, l, t, r, b, rad, color, 1.5f * Ck.d)
        Ck.stroke.pathEffect = null
    }
}

// ---- Auto-save on exit / auto-load on start ------------------------------------------------------------

/** The auto-save slot: a save (or load) icon with a clock above a thumbnail; [filled] shows the saved picture. */
private fun autoSlot(c: Canvas, l: Float, t: Float, r: Float, b: Float, u: Float, time: Float, filled: Float, load: Boolean, lit: Float, dim: Float = 0f) {
    val a = 1f - 0.55f * dim
    if (lit > 0f) Ck.glow(c, (l + r) / 2f, (t + b) / 2f, (r - l) * 0.45f, Ck.TEAL, lit * 0.5f)
    Ck.card(c, l, t, r, b, u * 4f, a)
    if (lit > 0f) MiscKit.rrStroke(c, l, t, r, b, u * 4f, Ck.alpha(Ck.TEAL, lit), 1.6f * Ck.d)
    Ck.icon(c, if (load) Ck.ICON_LOAD else Ck.ICON_SAVE, l + u * 7.5f, t + u * 7.5f, u * 4.4f, Ck.INK, 0.9f * a)
    MiscKit.clock(c, l + u * 18.5f, t + u * 7.5f, u * 4.2f, Ck.AMBER, time, a)
    val tl = l + u * 4f
    val tt = t + u * 15f
    val tr = r - u * 4f
    val tb = b - u * 4f
    if (filled < 1f) MiscKit.empty(c, tl, tt, tr, tb, u * 2f, Ck.alpha(Ck.MUTED, 0.7f * a * (1f - filled)))
    if (filled > 0f) {
        MiscKit.box2.set(tl, tt, tr, tb)
        MiscKit.game(c, MiscKit.box2, -1f, filled * a, u * 2f)
    }
}

/** Leaving the game writes the auto-save slot (on) or leaves it untouched (off). */
private val autoSaveOnExitDrawer = PreviewDrawer { c, w, h, t, after, _, d ->
    Ck.begin(c, w, h, d, panel = true)
    val u = h / 100f
    val p = Ck.frac(t / 4.4f)
    val reset = 1f - MiscKit.span(p, 0.9f, 0.98f)
    val press = MiscKit.span(p, 0.28f, 0.34f)
    val closed = MiscKit.span(p, 0.36f, 0.48f) * reset
    val pcx = w * 0.31f
    val pcy = h * 0.5f
    val save = Ck.phoneBegin(c, pcx, pcy, u * 90f, u * 46f, 0f)
    val s = Ck.screen
    val sl = s.left
    val st = s.top
    val sr = s.right
    val sb = s.bottom
    MiscKit.game(c, s, t, 1f - closed, u * 2f)
    // The close button the finger taps, top-right of the game.
    val bx = sr - u * 6f
    val by = st + u * 6f
    val ba = 1f - closed
    MiscKit.rr(c, bx - u * 3.6f, by - u * 3.6f, bx + u * 3.6f, by + u * 3.6f, u * 1.4f, Ck.alpha(0xFF0E151F.toInt(), 0.85f * ba))
    MiscKit.line(c, bx - u * 1.6f, by - u * 1.6f, bx + u * 1.6f, by + u * 1.6f, Ck.alpha(Ck.INK, ba), u * 0.9f)
    MiscKit.line(c, bx - u * 1.6f, by + u * 1.6f, bx + u * 1.6f, by - u * 1.6f, Ck.alpha(Ck.INK, ba), u * 0.9f)
    // Closed: the emulator is gone, only a power glyph remains.
    if (closed > 0f) {
        val cx = (sl + sr) / 2f
        val cy = (st + sb) / 2f
        Ck.stroke.color = Ck.alpha(Ck.MUTED, closed)
        Ck.stroke.strokeWidth = u * 1.2f
        MiscKit.box.set(cx - u * 6f, cy - u * 6f, cx + u * 6f, cy + u * 6f)
        c.drawArc(MiscKit.box, -60f, 300f, false, Ck.stroke)
        c.drawLine(cx, cy - u * 7.5f, cx, cy - u * 1.5f, Ck.stroke)
    }
    c.restoreToCount(save)
    val tap = Ck.window(p, 0.2f, 0.44f, 0.05f)
    if (tap > 0f) Ck.finger(c, bx + u * 1.5f, by + u * 2.5f, u * 5.5f, press * tap)

    val l = w * 0.67f
    val tp = h * 0.25f
    val r = w * 0.95f
    val b = h * 0.75f
    val fly = MiscKit.span(p, 0.34f, 0.56f)
    MiscKit.hint(c, pcx + u * 48f, pcy, l - u * 3f, pcy, if (after) Ck.window(p, 0.3f, 0.62f, 0.05f) else 0f)
    if (after) {
        val filled = MiscKit.span(p, 0.54f, 0.6f) * reset
        autoSlot(c, l, tp, r, b, u, t, filled, load = false, lit = Ck.window(p, 0.5f, 0.86f, 0.06f))
        if (fly > 0f && fly < 1f) {
            // A snapshot of the screen flies along an arc into the slot.
            val k = fly
            val x0 = Ck.lerp(sl, l + u * 4f, k)
            val y0 = Ck.lerp(st, tp + u * 15f, k) - sin(k * PIF) * u * 14f
            val x1 = Ck.lerp(sr, r - u * 4f, k)
            val y1 = Ck.lerp(sb, b - u * 4f, k) - sin(k * PIF) * u * 14f
            MiscKit.box2.set(x0, y0, x1, y1)
            Ck.glow(c, MiscKit.box2.centerX(), MiscKit.box2.centerY(), MiscKit.box2.height() * 0.6f, Ck.TEAL, 0.7f)
            MiscKit.game(c, MiscKit.box2, -1f, 1f, u * 2f)
            MiscKit.rrStroke(c, x0, y0, x1, y1, u * 2f, Ck.TEAL, 1.6f * Ck.d)
        }
        if (filled > 0f) Ck.check(c, r - u * 2f, tp + u * 2f, u * 5f, Ck.GREEN, filled)
    } else {
        autoSlot(c, l, tp, r, b, u, t, 0f, load = false, lit = 0f)
        val ban = MiscKit.span(p, 0.46f, 0.52f) * reset
        if (ban > 0f) Ck.ban(c, (l + r) / 2f, (tp + u * 15f + b - u * 4f) / 2f, u * 8f, Ck.RED, ban)
    }
}

/** Starting the game resumes from the auto-save (on) or boots from the very start (off). */
private val autoLoadOnStartDrawer = PreviewDrawer { c, w, h, t, after, _, d ->
    Ck.begin(c, w, h, d, panel = true)
    val u = h / 100f
    val p = Ck.frac(t / 4.6f)
    val reset = 1f - MiscKit.span(p, 0.9f, 0.98f)
    val press = MiscKit.span(p, 0.08f, 0.13f)
    val l = w * 0.04f
    val tp = h * 0.2f
    val r = w * 0.32f
    val b = h * 0.68f
    val pcx = w * 0.67f
    val pcy = h * 0.42f
    val gameIn = if (after) MiscKit.span(p, 0.34f, 0.42f) * reset else MiscKit.span(p, 0.42f, 0.5f) * reset
    val boot = if (after) 0f else Ck.window(p, 0.15f, 0.46f, 0.04f)
    val load = if (after) MiscKit.span(p, 0.15f, 0.36f) else 0f
    autoSlot(
        c, l, tp, r, b, u, t, 1f, load = true,
        lit = if (after) Ck.window(p, 0.1f, 0.42f, 0.05f) else 0f,
        dim = if (after) 0f else MiscKit.span(p, 0.15f, 0.25f) * reset
    )
    if (!after) {
        val ban = MiscKit.span(p, 0.18f, 0.24f) * reset
        if (ban > 0f) Ck.ban(c, (l + r) / 2f, (tp + u * 15f + b - u * 4f) / 2f, u * 8f, Ck.RED, ban)
    }
    MiscKit.hint(c, r + u * 3f, (tp + b) / 2f, pcx - u * 49f, (tp + b) / 2f, if (after) Ck.window(p, 0.12f, 0.42f, 0.05f) else 0f)

    val save = Ck.phoneBegin(c, pcx, pcy, u * 92f, u * 46f, 0f)
    val s = Ck.screen
    val scx = s.centerX()
    val scy = s.centerY()
    // Before the start: the game's cover with a play button.
    val lib = 1f - max(gameIn, max(boot, if (after) MiscKit.span(p, 0.16f, 0.24f) else 0f))
    if (lib > 0f) {
        MiscKit.rr(c, scx - u * 9f, scy - u * 12f, scx + u * 9f, scy + u * 12f, u * 2f, Ck.alpha(0xFF2F6E86.toInt(), lib))
        MiscKit.rr(c, scx - u * 9f, scy + u * 4f, scx + u * 9f, scy + u * 12f, u * 2f, Ck.alpha(0xFF1E4A5C.toInt(), lib))
        MiscKit.dot(c, scx, scy - u * 3f, u * 5f, Ck.alpha(0xCC0E151F.toInt(), lib))
        Ck.arrowHead(c, scx + u * 0.8f, scy - u * 3f, u * 3f, 0f, Ck.alpha(Ck.WHITE, lib))
    }
    // Off: the console boots first (the rising towers of the PS2 start-up).
    if (boot > 0f) {
        for (i in 0 until 7) {
            val x = s.left + s.width() * (0.2f + i * 0.1f)
            val hgt = s.height() * (0.18f + 0.5f * Ck.ease((p - 0.15f - i * 0.02f) / 0.2f)) * (0.55f + 0.45f * abs(sin(i * 1.7f)))
            MiscKit.rr(c, x - u * 1.6f, s.bottom - u * 4f - hgt, x + u * 1.6f, s.bottom - u * 4f, u * 0.8f, Ck.alpha(Ck.mixColor(Ck.BLUE, Ck.TEAL, i / 7f), 0.8f * boot))
        }
        Ck.glow(c, scx, s.bottom - u * 12f, u * 14f, Ck.BLUE, boot * 0.7f)
    }
    MiscKit.game(c, s, t, gameIn, u * 2f)
    c.restoreToCount(save)
    if (Ck.window(p, 0.02f, 0.18f, 0.03f) > 0f) Ck.finger(c, scx + u * 1.5f, scy - u * 1f, u * 5.5f, press * Ck.window(p, 0.02f, 0.18f, 0.03f))
    // On: the saved picture travels from the slot into the game.
    if (after && load > 0f && load < 1f) {
        val k = load
        val x0 = Ck.lerp(l + u * 4f, s.left, k)
        val y0 = Ck.lerp(tp + u * 15f, s.top, k) - sin(k * PIF) * u * 12f
        val x1 = Ck.lerp(r - u * 4f, s.right, k)
        val y1 = Ck.lerp(b - u * 4f, s.bottom, k) - sin(k * PIF) * u * 12f
        MiscKit.box2.set(x0, y0, x1, y1)
        Ck.glow(c, MiscKit.box2.centerX(), MiscKit.box2.centerY(), MiscKit.box2.height() * 0.6f, Ck.TEAL, 0.7f)
        MiscKit.game(c, MiscKit.box2, -1f, 1f - Ck.ease((k - 0.85f) / 0.15f), u * 2f)
    }
    // Where the game starts: a stage map under the phone. Auto-load resumes at stage 4, a cold boot at stage 1.
    val y = h * 0.87f
    val x0 = pcx - u * 36f
    val x1 = pcx + u * 36f
    val target = if (after) 3 else 0
    MiscKit.line(c, x0, y, x1, y, Ck.alpha(Ck.WHITE, 0.18f), u * 1.2f)
    if (gameIn > 0f) MiscKit.line(c, x0, y, Ck.lerp(x0, x1, target / 4f), y, Ck.alpha(Ck.TEAL, gameIn), u * 1.2f)
    for (i in 0..4) {
        val x = Ck.lerp(x0, x1, i / 4f)
        val done = i <= target && gameIn > 0f
        MiscKit.dot(c, x, y, u * 2.6f, if (done) Ck.alpha(Ck.TEAL, 0.4f + 0.6f * gameIn) else 0xFF2A3341.toInt())
        if (i == target && gameIn > 0f) {
            Ck.glow(c, x, y, u * 4f, Ck.TEAL, gameIn)
            MiscKit.ring(c, x, y, u * 4.4f, Ck.alpha(Ck.WHITE, gameIn), 1.6f * Ck.d)
        }
    }
}

// ---- Emulator data location -----------------------------------------------------------------------------

/**
 * Data goes into the app's own private folder, on the phone's storage or on the SD card. The other folders
 * (photos, downloads, music) stay locked: no broad storage permission is needed.
 */
private val dataLocationDrawer = PreviewDrawer { c, w, h, t, after, _, d ->
    Ck.begin(c, w, h, d, panel = true)
    val u = h / 100f
    // The source: the game's memory card and save state.
    val sx = w * 0.15f
    val sy = h * 0.5f
    Ck.glow(c, sx, sy, u * 12f, Ck.TEAL, 0.35f)
    MiscKit.memoryCard(c, sx - u * 6f, sy, u * 18f, Ck.TEAL)
    Ck.icon(c, Ck.ICON_SAVE, sx + u * 9f, sy + u * 2f, u * 6f, Ck.INK)
    // The storage: a phone or an SD card, with three folders.
    val l = w * 0.45f
    val r = w * 0.93f
    val tp = h * 0.1f
    val b = h * 0.9f
    if (after) {
        Ck.path.reset()
        Ck.path.moveTo(l, tp + u * 14f)
        Ck.path.lineTo(l + u * 14f, tp)
        Ck.path.lineTo(r - u * 4f, tp)
        Ck.path.quadTo(r, tp, r, tp + u * 4f)
        Ck.path.lineTo(r, b - u * 4f)
        Ck.path.quadTo(r, b, r - u * 4f, b)
        Ck.path.lineTo(l + u * 4f, b)
        Ck.path.quadTo(l, b, l, b - u * 4f)
        Ck.path.close()
        Ck.fill.color = 0xFF1B2433.toInt()
        c.drawPath(Ck.path, Ck.fill)
        Ck.stroke.color = Ck.BLUE
        Ck.stroke.strokeWidth = 1.6f * d
        c.drawPath(Ck.path, Ck.stroke)
        for (i in 0 until 5) {
            val x = l + u * 22f + i * u * 7f
            MiscKit.rr(c, x, tp + u * 3f, x + u * 4f, tp + u * 10f, u * 0.8f, 0xFFD9B45A.toInt())
        }
    } else {
        MiscKit.rr(c, l, tp, r, b, u * 8f, Ck.BODY)
        MiscKit.rrStroke(c, l, tp, r, b, u * 8f, Ck.BODY_RIM, 1.4f * d)
        MiscKit.rr(c, (l + r) / 2f - u * 8f, tp + u * 4f, (l + r) / 2f + u * 8f, tp + u * 7f, u * 1.5f, 0xFF151C26.toInt())
    }
    val rowL = l + u * 6f
    val rowR = r - u * 6f
    val rowH = u * 17f
    val firstY = tp + u * 24f
    val p = Ck.frac(t / 2.4f)
    for (i in 0 until 3) {
        val y = firstY + i * (rowH + u * 4f)
        val mine = i == 2
        val lit = if (mine) 0.5f + 0.5f * Ck.window(p, 0.55f, 0.95f, 0.08f) else 0f
        if (mine) Ck.glow(c, (rowL + rowR) / 2f, y + rowH / 2f, rowH, Ck.TEAL, lit * 0.5f)
        Ck.card(c, rowL, y, rowR, y + rowH, u * 3f, rim = if (mine) Ck.TEAL else Ck.WHITE)
        val ix = rowL + u * 9f
        val iy = y + rowH / 2f
        when (i) {
            0 -> {
                // Photos: a picture frame with a mountain.
                MiscKit.rrStroke(c, ix - u * 5f, iy - u * 4f, ix + u * 5f, iy + u * 4f, u * 1f, Ck.MUTED, u * 0.9f)
                Ck.path.reset()
                Ck.path.moveTo(ix - u * 4f, iy + u * 3f)
                Ck.path.lineTo(ix - u * 1f, iy - u * 1f)
                Ck.path.lineTo(ix + u * 1.5f, iy + u * 1.5f)
                Ck.path.lineTo(ix + u * 2.8f, iy)
                Ck.path.lineTo(ix + u * 4f, iy + u * 3f)
                Ck.path.close()
                Ck.fill.color = Ck.MUTED
                c.drawPath(Ck.path, Ck.fill)
            }
            1 -> {
                // Downloads.
                MiscKit.line(c, ix, iy - u * 4.5f, ix, iy + u * 1.5f, Ck.MUTED, u * 1f)
                Ck.arrowHead(c, ix, iy + u * 1.8f, u * 2.6f, 90f, Ck.MUTED)
                MiscKit.line(c, ix - u * 4.5f, iy + u * 4.5f, ix + u * 4.5f, iy + u * 4.5f, Ck.MUTED, u * 1f)
            }
            else -> MiscKit.folder(c, ix, iy, u * 11f, Ck.TEAL)
        }
        MiscKit.line(c, ix + u * 9f, iy, ix + u * 30f, iy, Ck.alpha(Ck.WHITE, if (mine) 0.4f else 0.15f), u * 1.6f)
        if (mine) {
            // The app's own private folder: fills up with the game's data.
            Ck.icon(c, Ck.ICON_SAVE, rowR - u * 8f, iy, u * 3.6f, Ck.alpha(Ck.TEAL, lit))
        } else {
            lock(c, rowR - u * 8f, iy, u * 7f, Ck.MUTED)
        }
    }
    // Data packets fly from the game into the private folder.
    val ty = firstY + 2f * (rowH + u * 4f) + rowH / 2f
    for (k in 0 until 2) {
        val q = Ck.frac(t / 2.4f + k * 0.5f)
        val f = MiscKit.span(q, 0.05f, 0.6f)
        val a = Ck.window(q, 0.05f, 0.65f, 0.08f)
        val x = Ck.lerp(sx + u * 14f, rowR - u * 16f, f)
        val y = Ck.lerp(sy, ty, f) - sin(f * PIF) * u * 10f
        if (a > 0f) {
            Ck.glow(c, x, y, u * 4f, Ck.TEAL, a)
            if (k == 0) MiscKit.memoryCard(c, x, y, u * 9f, Ck.alpha(Ck.TEAL, a), a) else Ck.icon(c, Ck.ICON_SAVE, x, y, u * 3.6f, Ck.INK, a)
        }
    }
}

// ---- File manager ---------------------------------------------------------------------------------------

/**
 * Files on their way from the phone into the app's folder. Another file manager finds it locked and they bounce
 * off; the app's own one opens it and they settle inside as rows.
 */
private val fileManagerDrawer = PreviewDrawer { c, w, h, t, after, _, d ->
    Ck.begin(c, w, h, d, panel = true)
    val u = h / 100f
    val sx = w * 0.17f
    val fx = w * 0.68f
    val fy = h * 0.5f
    val p = Ck.frac(t / 3.6f)
    // The phone's own storage, where the files come from.
    MiscKit.folder(c, sx, fy, u * 26f, Ck.BLUE)
    if (after) {
        // The open folder: what has arrived stays as a row until the round starts again.
        val l = w * 0.44f
        val r = w * 0.93f
        val top = h * 0.12f
        val fade = 1f - MiscKit.span(p, 0.92f, 1f)
        Ck.glow(c, fx, fy, u * 34f, Ck.TEAL, 0.25f)
        MiscKit.rr(c, l, top, r, h * 0.88f, u * 6f, Ck.BODY)
        MiscKit.rrStroke(c, l, top, r, h * 0.88f, u * 6f, Ck.TEAL, 1.4f * d)
        MiscKit.folder(c, l + u * 10f, top + u * 10f, u * 11f, Ck.TEAL)
        MiscKit.line(c, l + u * 20f, top + u * 10f, r - u * 8f, top + u * 10f, Ck.alpha(Ck.WHITE, 0.4f), u * 2f)
        for (i in 0 until 3) {
            val y = top + u * (28f + i * 18f)
            val start = 0.06f + i * 0.2f
            val fly = MiscKit.span(p, start, start + 0.24f)
            val x = Ck.lerp(sx, l + u * 10f, fly)
            val at = Ck.lerp(fy, y, fly) - sin(fly * PIF) * u * 12f
            val shown = Ck.window(p, start, 1f, 0.05f) * fade
            val row = MiscKit.span(p, start + 0.2f, start + 0.28f) * fade
            if (row > 0f) {
                Ck.card(c, l + u * 3f, y - u * 7f, r - u * 3f, y + u * 7f, u * 3f, a = row)
                MiscKit.line(c, l + u * 20f, y, r - u * (10f + i * 6f), y, Ck.alpha(Ck.WHITE, 0.45f * row), u * 1.8f)
            }
            if (shown > 0f) carriedFile(c, i, x, at, u, shown)
        }
    } else {
        // The folder is there but will not open.
        val hit = Ck.window(p, 0.3f, 0.5f, 0.06f)
        val shake = sin(p * 90f) * u * 1.6f * hit
        MiscKit.folder(c, fx + shake, fy, u * 46f, Ck.MUTED)
        if (hit > 0f) Ck.glow(c, fx, fy, u * 26f, Ck.RED, hit * 0.6f)
        lock(c, fx + shake, fy + u * 2f, u * 20f, Ck.mixColor(Ck.INK, Ck.RED, hit))
        val there = MiscKit.span(p, 0.06f, 0.34f)
        val back = MiscKit.span(p, 0.4f, 0.75f)
        val x = Ck.lerp(sx, fx - u * 28f, there * (1f - back))
        val shown = Ck.window(p, 0.04f, 0.8f, 0.05f)
        if (shown > 0f) carriedFile(c, 0, x, fy - sin(there * (1f - back) * PIF) * u * 12f, u, shown)
    }
}

private fun carriedFile(c: Canvas, kind: Int, x: Float, y: Float, u: Float, a: Float) = when (kind) {
    0 -> MiscKit.memoryCard(c, x, y, u * 13f, Ck.TEAL, a)
    1 -> Ck.icon(c, Ck.ICON_SAVE, x, y, u * 5f, Ck.INK, a)
    else -> MiscKit.folder(c, x, y, u * 12f, Ck.AMBER, a)
}

/** A padlock. */
private fun lock(c: Canvas, cx: Float, cy: Float, s: Float, color: Int) {
    Ck.stroke.color = color
    Ck.stroke.strokeWidth = s * 0.13f
    MiscKit.box.set(cx - s * 0.28f, cy - s * 0.62f, cx + s * 0.28f, cy - s * 0.05f)
    c.drawArc(MiscKit.box, 180f, 180f, false, Ck.stroke)
    c.drawLine(cx - s * 0.28f, cy - s * 0.34f, cx - s * 0.28f, cy - s * 0.1f, Ck.stroke)
    c.drawLine(cx + s * 0.28f, cy - s * 0.34f, cx + s * 0.28f, cy - s * 0.1f, Ck.stroke)
    MiscKit.rr(c, cx - s * 0.42f, cy - s * 0.12f, cx + s * 0.42f, cy + s * 0.45f, s * 0.08f, color)
    MiscKit.dot(c, cx, cy + s * 0.14f, s * 0.08f, 0xFF0E151F.toInt())
}
