package com.sbro.emucoreh.ui.common.helppreview

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.AMBER
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.BLUE
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.CORAL
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.GREEN
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.INK
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.TEAL
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.alpha
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.fill
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.stroke
import kotlin.math.max
import kotlin.math.min

/**
 * Drawing kit for the PSP emulation previews: the PSP handheld, a UMD, a Memory Stick, network gear (router,
 * server, cloud), a pixel-art texture with its upscaled versions, and lines of pseudo text. Built on [EmuKit]'s
 * paints; shapes and bitmaps are cached, so a frame allocates nothing.
 */
internal object SharedKit {
    const val BODY = 0xFF232A35.toInt()
    const val BODY_HI = 0xFF39445A.toInt()
    const val SCREEN = 0xFF070B11.toInt()

    /** The screen rectangle of the last [psp] drawn. */
    val screen = RectF()
    private val shell = Path()
    private val radii = FloatArray(8)
    private val r2 = RectF()

    /**
     * A PSP seen from the front, centred on (cx, cy); [s] is half its height. [slim] draws the thinner later
     * model. The 16:9 screen is left in [screen]; [lit] lights it (0 = off).
     */
    fun psp(c: Canvas, cx: Float, cy: Float, s: Float, a: Float = 1f, slim: Boolean = true, lit: Float = 1f, u: Float) {
        val hw = s * (if (slim) 2.5f else 2.6f)
        val hh = s * (if (slim) 0.92f else 1f)
        r2.set(cx - hw, cy - hh + s * 0.06f, cx + hw, cy + hh + s * 0.06f)
        fill.style = Paint.Style.FILL
        fill.color = alpha(0xFF000000.toInt(), 0.35f * a)
        c.drawRoundRect(r2, hh * 0.95f, hh * 0.95f, fill)
        r2.set(cx - hw, cy - hh, cx + hw, cy + hh)
        fill.color = alpha(BODY, a)
        c.drawRoundRect(r2, hh * 0.95f, hh * 0.95f, fill)
        stroke.color = alpha(BODY_HI, a)
        stroke.strokeWidth = max(u * 0.45f, s * 0.035f)
        c.drawRoundRect(r2, hh * 0.95f, hh * 0.95f, stroke)
        // Shoulder buttons along the top edge.
        stroke.color = alpha(0xFF56627A.toInt(), a)
        stroke.strokeWidth = s * 0.07f
        r2.set(cx - hw + s * 0.25f, cy - hh - s * 0.05f, cx - hw + s * 1.25f, cy - hh + s * 0.6f)
        c.drawArc(r2, 200f, 60f, false, stroke)
        r2.set(cx + hw - s * 1.25f, cy - hh - s * 0.05f, cx + hw - s * 0.25f, cy - hh + s * 0.6f)
        c.drawArc(r2, 280f, 60f, false, stroke)
        // Screen.
        val sw = s * 1.2f
        val sh = sw * 9f / 16f
        screen.set(cx - sw, cy - sh - s * 0.06f, cx + sw, cy + sh - s * 0.06f)
        fill.color = alpha(SCREEN, a)
        r2.set(screen.left - s * 0.06f, screen.top - s * 0.06f, screen.right + s * 0.06f, screen.bottom + s * 0.06f)
        c.drawRoundRect(r2, s * 0.06f, s * 0.06f, fill)
        if (lit > 0f) {
            fill.color = alpha(0xFF12202E.toInt(), a * lit)
            c.drawRect(screen, fill)
        }
        // D-pad and analog nub on the left, face buttons on the right.
        val lx = cx - hw + s * 0.62f
        Ck.dpad(c, lx, cy - s * 0.2f, s * 0.24f, a)
        fill.color = alpha(0xFF151A22.toInt(), a)
        c.drawCircle(lx, cy + s * 0.5f, s * 0.15f, fill)
        fill.color = alpha(0xFF4A5468.toInt(), a)
        c.drawCircle(lx, cy + s * 0.5f, s * 0.1f, fill)
        val rx = cx + hw - s * 0.62f
        val g = s * 0.2f
        for (k in 0 until 4) Ck.faceButton(c, Ck.faceX(k, rx, g), Ck.faceY(k, cy - s * 0.2f, g), s * 0.09f, k, a)
        // Bottom row: home, volume, select, start.
        fill.color = alpha(0xFF56627A.toInt(), a)
        val by = cy + hh - s * 0.13f
        for (i in 0 until 4) {
            val bx = cx - s * 0.75f + i * s * 0.5f
            r2.set(bx - s * 0.13f, by - s * 0.04f, bx + s * 0.13f, by + s * 0.04f)
            c.drawRoundRect(r2, s * 0.04f, s * 0.04f, fill)
        }
    }

    /** A UMD: the disc in its shell with the rounded top, spinning by [spin] turns behind the window. */
    fun umd(c: Canvas, cx: Float, cy: Float, r: Float, spin: Float, u: Float, accent: Int = TEAL) {
        val top = r * 0.75f
        val bottom = r * 0.16f
        radii[0] = top; radii[1] = top; radii[2] = top; radii[3] = top
        radii[4] = bottom; radii[5] = bottom; radii[6] = bottom; radii[7] = bottom
        shell.reset()
        r2.set(cx - r * 1.16f, cy - r * 1.18f, cx + r * 1.16f, cy + r * 1.3f)
        shell.addRoundRect(r2, radii, Path.Direction.CW)
        EmuKit.glow(c, cx, cy, r, alpha(accent, 0.12f), 1f)
        fill.style = Paint.Style.FILL
        fill.color = 0xFF1C2431.toInt()
        c.drawPath(shell, fill)
        stroke.color = 0x66FFFFFF
        stroke.strokeWidth = u * 0.5f
        c.drawPath(shell, stroke)
        // The disc behind the clear window.
        fill.color = 0xFF2A3443.toInt()
        c.drawCircle(cx, cy, r, fill)
        r2.set(cx - r * 0.78f, cy - r * 0.78f, cx + r * 0.78f, cy + r * 0.78f)
        stroke.strokeWidth = r * 0.24f
        stroke.color = alpha(accent, 0.6f)
        c.drawArc(r2, spin * 360f, 70f, false, stroke)
        stroke.color = alpha(BLUE, 0.55f)
        c.drawArc(r2, spin * 360f + 120f, 70f, false, stroke)
        stroke.color = alpha(AMBER, 0.55f)
        c.drawArc(r2, spin * 360f + 240f, 70f, false, stroke)
        fill.color = 0xFF0B121B.toInt()
        c.drawCircle(cx, cy, r * 0.24f, fill)
        stroke.color = 0x88FFFFFF.toInt()
        stroke.strokeWidth = u * 0.5f
        c.drawCircle(cx, cy, r * 0.34f, stroke)
        // The shell's label strip at the bottom.
        fill.color = 0x33FFFFFF
        r2.set(cx - r * 0.7f, cy + r * 1.08f, cx + r * 0.7f, cy + r * 1.2f)
        c.drawRoundRect(r2, r * 0.05f, r * 0.05f, fill)
    }

    /** A Memory Stick Duo standing upright, centred on (cx, cy); [s] is half its height. */
    fun memoryStick(c: Canvas, cx: Float, cy: Float, s: Float, color: Int, u: Float, a: Float = 1f) {
        val hw = s * 0.62f
        shell.reset()
        shell.moveTo(cx - hw, cy - s + s * 0.18f)
        shell.lineTo(cx - hw + s * 0.18f, cy - s)
        shell.lineTo(cx + hw, cy - s)
        shell.lineTo(cx + hw, cy + s)
        shell.lineTo(cx - hw, cy + s)
        shell.close()
        fill.style = Paint.Style.FILL
        fill.color = alpha(0xFF1E2633.toInt(), a)
        c.drawPath(shell, fill)
        stroke.color = alpha(color, 0.85f * a)
        stroke.strokeWidth = max(u * 0.5f, s * 0.05f)
        c.drawPath(shell, stroke)
        // Gold contacts along the top.
        fill.color = alpha(0xFFFFD36B.toInt(), 0.8f * a)
        for (i in 0 until 5) {
            val x = cx - hw * 0.55f + i * hw * 0.3f
            c.drawRect(x - s * 0.035f, cy - s * 0.9f, x + s * 0.035f, cy - s * 0.62f, fill)
        }
        // Label band.
        fill.color = alpha(color, 0.35f * a)
        r2.set(cx - hw * 0.7f, cy - s * 0.2f, cx + hw * 0.7f, cy + s * 0.55f)
        c.drawRoundRect(r2, s * 0.06f, s * 0.06f, fill)
    }

    /** A home router with two antennas; [ports] lights its port lamps (0..1). */
    fun router(c: Canvas, cx: Float, cy: Float, s: Float, u: Float, ports: Float = 0.5f, accent: Int = TEAL) {
        stroke.color = 0xFF56627A.toInt()
        stroke.strokeWidth = s * 0.1f
        c.drawLine(cx - s * 0.7f, cy - s * 0.3f, cx - s * 0.95f, cy - s * 1.15f, stroke)
        c.drawLine(cx + s * 0.7f, cy - s * 0.3f, cx + s * 0.95f, cy - s * 1.15f, stroke)
        r2.set(cx - s * 1.2f, cy - s * 0.4f, cx + s * 1.2f, cy + s * 0.4f)
        fill.style = Paint.Style.FILL
        fill.color = 0xFF222B38.toInt()
        c.drawRoundRect(r2, s * 0.22f, s * 0.22f, fill)
        stroke.color = 0x66FFFFFF
        stroke.strokeWidth = u * 0.45f
        c.drawRoundRect(r2, s * 0.22f, s * 0.22f, stroke)
        for (i in 0 until 4) {
            val on = ports * 4f > i
            fill.color = if (on) accent else 0x33FFFFFF
            c.drawCircle(cx - s * 0.6f + i * s * 0.4f, cy, s * 0.08f, fill)
        }
    }

    /** A server tower with blinking lamps. */
    fun server(c: Canvas, cx: Float, cy: Float, s: Float, u: Float, t: Float, accent: Int = TEAL, a: Float = 1f) {
        r2.set(cx - s * 0.62f, cy - s, cx + s * 0.62f, cy + s)
        fill.style = Paint.Style.FILL
        fill.color = alpha(0xFF1E2633.toInt(), a)
        c.drawRoundRect(r2, s * 0.14f, s * 0.14f, fill)
        stroke.color = alpha(accent, 0.7f * a)
        stroke.strokeWidth = u * 0.5f
        c.drawRoundRect(r2, s * 0.14f, s * 0.14f, stroke)
        for (i in 0 until 3) {
            val y = cy - s * 0.6f + i * s * 0.55f
            stroke.color = alpha(0x44FFFFFF, a)
            c.drawLine(cx - s * 0.4f, y, cx + s * 0.15f, y, stroke)
            val blink = EmuKit.frac(t * 1.7f + i * 0.37f) < 0.6f
            fill.color = alpha(if (blink) accent else 0x33FFFFFF, a)
            c.drawCircle(cx + s * 0.38f, y, s * 0.07f, fill)
        }
    }

    /** A cloud: the internet. */
    fun cloud(c: Canvas, cx: Float, cy: Float, s: Float, color: Int, a: Float = 1f) {
        fill.style = Paint.Style.FILL
        fill.color = alpha(color, a)
        c.drawCircle(cx - s * 0.55f, cy + s * 0.1f, s * 0.45f, fill)
        c.drawCircle(cx, cy - s * 0.15f, s * 0.6f, fill)
        c.drawCircle(cx + s * 0.6f, cy + s * 0.12f, s * 0.42f, fill)
        r2.set(cx - s * 0.95f, cy + s * 0.05f, cx + s * 0.95f, cy + s * 0.55f)
        c.drawRoundRect(r2, s * 0.25f, s * 0.25f, fill)
    }

    /** A dot travelling from (x0, y0) to (x1, y1) at [p] (0..1), with a short fading trail. */
    fun packet(c: Canvas, x0: Float, y0: Float, x1: Float, y1: Float, p: Float, r: Float, color: Int, a: Float = 1f) {
        if (p !in 0f..1f || a <= 0.01f) return
        for (k in 3 downTo 0) {
            val q = (p - k * 0.04f).coerceAtLeast(0f)
            fill.color = alpha(color, a * (1f - k * 0.25f) * (if (k == 0) 1f else 0.5f))
            c.drawCircle(x0 + (x1 - x0) * q, y0 + (y1 - y0) * q, r * (1f - k * 0.15f), fill)
        }
    }

    private var dashEffect: android.graphics.DashPathEffect? = null
    private var dashU = 0f

    /** A dash pattern sized to the picture, cached. */
    fun dash(u: Float): android.graphics.DashPathEffect {
        if (dashEffect == null || dashU != u) {
            dashEffect = android.graphics.DashPathEffect(floatArrayOf(u * 2.2f, u * 1.6f), 0f)
            dashU = u
        }
        return dashEffect!!
    }

    /** A thin connection line, dashed when [dashed]. */
    fun link(c: Canvas, x0: Float, y0: Float, x1: Float, y1: Float, color: Int, u: Float, dashed: Boolean = false) {
        stroke.color = color
        stroke.strokeWidth = u * 0.6f
        if (dashed) stroke.pathEffect = dash(u)
        c.drawLine(x0, y0, x1, y1, stroke)
        stroke.pathEffect = null
    }

    /**
     * Lines of pseudo text in a script-like style: [cjk] draws square character blocks, otherwise rounded word
     * bars of varied width. Used where a picture needs "text" but must not contain words.
     */
    fun pseudoText(c: Canvas, l: Float, t: Float, width: Float, lineH: Float, lines: Int, cjk: Boolean, color: Int, seed: Int) {
        fill.style = Paint.Style.FILL
        fill.color = color
        for (line in 0 until lines) {
            val y = t + line * lineH * 1.6f
            var x = l
            var i = 0
            val end = l + width * (if (line == lines - 1) 0.6f else 1f)
            while (x < end) {
                if (cjk) {
                    glyph(c, x, y, lineH * 1.15f, (EmuKit.hash(seed * 31 + line * 17 + i) * 6f).toInt(), color)
                    x += lineH * 1.5f
                } else {
                    val wl = lineH * (1.6f + 3.2f * EmuKit.hash(seed * 31 + line * 17 + i))
                    val r = min(wl, end - x)
                    if (r > lineH * 0.6f) {
                        r2.set(x, y + lineH * 0.2f, x + r, y + lineH * 0.8f)
                        c.drawRoundRect(r2, lineH * 0.3f, lineH * 0.3f, fill)
                    }
                    x += wl + lineH * 0.7f
                }
                i++
            }
        }
    }

    /** One square character-like glyph of [kind] 0..5 (shapes only, not real characters), [s] wide. */
    private fun glyph(c: Canvas, x: Float, y: Float, s: Float, kind: Int, color: Int) {
        stroke.color = color
        stroke.strokeWidth = s * 0.11f
        val l = x + s * 0.12f
        val r = x + s * 0.88f
        val t = y + s * 0.1f
        val b = y + s * 0.9f
        val mx = x + s * 0.5f
        val my = y + s * 0.5f
        when (kind) {
            0 -> { // a box with a bar through it
                r2.set(l, t, r, b); c.drawRect(r2, stroke); c.drawLine(l, my, r, my, stroke)
            }
            1 -> { // two bars over a post with a base
                c.drawLine(l, t + s * 0.12f, r, t + s * 0.12f, stroke); c.drawLine(mx, t, mx, b, stroke)
                c.drawLine(l + s * 0.1f, my, r - s * 0.1f, my, stroke); c.drawLine(l, b, r, b, stroke)
            }
            2 -> { // a hooked curve, like a kana
                c.drawLine(l, t + s * 0.2f, r - s * 0.1f, t + s * 0.2f, stroke)
                r2.set(l + s * 0.05f, t + s * 0.2f, r, b); c.drawArc(r2, 300f, 200f, false, stroke)
            }
            3 -> { // two legs from a top stroke
                c.drawLine(mx, t, l, b, stroke); c.drawLine(mx + s * 0.05f, my - s * 0.1f, r, b, stroke)
                c.drawLine(l + s * 0.1f, t + s * 0.15f, r - s * 0.1f, t + s * 0.15f, stroke)
            }
            4 -> { // a frame open at the bottom with a dot
                c.drawLine(l, b, l, t, stroke); c.drawLine(l, t, r, t, stroke); c.drawLine(r, t, r, b, stroke)
                c.drawLine(mx, my - s * 0.1f, mx, my + s * 0.15f, stroke)
            }
            else -> { // a cross with a slanted stroke
                c.drawLine(l, my - s * 0.1f, r, my - s * 0.1f, stroke); c.drawLine(mx, t, mx, b, stroke)
                c.drawLine(mx, my, l + s * 0.05f, b - s * 0.05f, stroke)
            }
        }
    }

    // ---------------------------------------------------------------------------------------------
    // A small pixel-art texture (a shield with a star), and its versions upscaled by a pixel-art scaler.
    // ---------------------------------------------------------------------------------------------

    private val SPRITE = arrayOf(
        "................",
        "...##########...",
        "..#aaaaaaaaaa#..",
        "..#abbbbbbbba#..",
        "..#abbbccbbba#..",
        "..#abbbccbbba#..",
        "..#abccccccba#..",
        "..#abbccccbba#..",
        "..#abbcbbcbba#..",
        "..#abcbbbbcba#..",
        "...#abbbbbba#...",
        "...#abbbbbba#...",
        "....#abbbba#....",
        ".....#abba#.....",
        "......#aa#......",
        ".......##......."
    )
    private const val SKY = 0xFF3C5A72.toInt()
    private fun spriteColor(ch: Char): Int = when (ch) {
        '#' -> 0xFF0E1622.toInt()
        'a' -> 0xFFE8C25A.toInt()
        'b' -> 0xFF2F7FD0.toInt()
        'c' -> 0xFFF4F1E6.toInt()
        else -> SKY
    }

    private var native: Bitmap? = null
    private var x2: Bitmap? = null
    private var x4: Bitmap? = null
    private var banded: Bitmap? = null
    private var smoothGrad: Bitmap? = null

    /** The texture at its native 16×16 size. */
    fun spriteNative(): Bitmap = native ?: run {
        val px = IntArray(256) { spriteColor(SPRITE[it / 16][it % 16]) }
        Bitmap.createBitmap(px, 16, 16, Bitmap.Config.ARGB_8888).also { native = it }
    }

    /** The texture scaled ×2 and ×4 with an edge-aware pixel-art scaler (EPX), the way xBRZ-style scalers look. */
    fun spriteScaled(times4: Boolean): Bitmap {
        val b2 = x2 ?: epx(spriteNative()).also { x2 = it }
        return if (!times4) b2 else x4 ?: epx(b2).also { x4 = it }
    }

    private fun epx(src: Bitmap): Bitmap {
        val w = src.width
        val h = src.height
        val p = IntArray(w * h)
        src.getPixels(p, 0, w, 0, 0, w, h)
        val out = IntArray(w * h * 4)
        fun at(x: Int, y: Int) = p[y.coerceIn(0, h - 1) * w + x.coerceIn(0, w - 1)]
        for (y in 0 until h) for (x in 0 until w) {
            val pc = at(x, y)
            val a = at(x, y - 1)
            val b = at(x + 1, y)
            val cc = at(x - 1, y)
            val dd = at(x, y + 1)
            var e1 = pc; var e2 = pc; var e3 = pc; var e4 = pc
            if (cc == a && cc != dd && a != b) e1 = a
            if (a == b && a != cc && b != dd) e2 = b
            if (dd == cc && dd != b && cc != a) e3 = cc
            if (b == dd && b != a && dd != cc) e4 = dd
            val o = (y * 2) * (w * 2) + x * 2
            out[o] = e1; out[o + 1] = e2; out[o + w * 2] = e3; out[o + w * 2 + 1] = e4
        }
        return Bitmap.createBitmap(out, w * 2, h * 2, Bitmap.Config.ARGB_8888)
    }

    /**
     * A sunset gradient as an upscaled texture shows it: in hard steps ([bands] true, the posterized look) or
     * as a smooth ramp.
     */
    fun gradient(bands: Boolean): Bitmap {
        val cached = if (bands) banded else smoothGrad
        if (cached != null) return cached
        val w = 64
        val h = 36
        val px = IntArray(w * h)
        for (y in 0 until h) {
            var k = y / (h - 1f)
            if (bands) k = (k * 6f).toInt().coerceAtMost(5) / 5f
            val top = EmuKit.mix(0xFF16263F.toInt(), 0xFFE07A4C.toInt(), k)
            for (x in 0 until w) px[y * w + x] = top
        }
        return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888).also { if (bands) banded = it else smoothGrad = it }
    }

    // ---------------------------------------------------------------------------------------------
    // A wooden crate: the game's own 8×8 texture and an HD replacement drawn in detail.
    // ---------------------------------------------------------------------------------------------

    private var crate: Bitmap? = null

    /** The crate as a tiny 8×8 game texture. */
    fun crateLow(): Bitmap = crate ?: run {
        val rows = arrayOf(
            "DDDDDDDD",
            "DbaabaaD",
            "DabDaabD",
            "DaaDbaaD",
            "DaabDaaD",
            "DaaaaDbD",
            "DbaabaaD",
            "DDDDDDDD"
        )
        val px = IntArray(64) {
            when (rows[it / 8][it % 8]) {
                'D' -> 0xFF5A3A1E.toInt()
                'a' -> 0xFFB07A3E.toInt()
                else -> 0xFF94622F.toInt()
            }
        }
        Bitmap.createBitmap(px, 8, 8, Bitmap.Config.ARGB_8888).also { crate = it }
    }

    /** The same crate as a detailed HD texture: framed planks with grain lines, a diagonal brace and bolts. */
    fun crateHd(c: Canvas, r: RectF, u: Float) {
        val s = r.width()
        fill.style = Paint.Style.FILL
        // Planks.
        val planks = 5
        for (i in 0 until planks) {
            val y0 = r.top + s * i / planks
            fill.color = if (i % 2 == 0) 0xFFB98345.toInt() else 0xFFA9743B.toInt()
            c.drawRect(r.left, y0, r.right, y0 + s / planks, fill)
            stroke.color = 0x55402410
            stroke.strokeWidth = max(1f, s * 0.006f)
            for (g in 0 until 3) {
                val gy = y0 + s / planks * (0.25f + g * 0.25f) + s * 0.01f * EmuKit.hash(i * 7 + g)
                c.drawLine(r.left + s * 0.1f * EmuKit.hash(i + g * 3), gy, r.right - s * 0.1f * EmuKit.hash(i * 5 + g), gy + s * 0.008f, stroke)
            }
            stroke.color = 0x88402410.toInt()
            stroke.strokeWidth = max(1f, s * 0.01f)
            c.drawLine(r.left, y0, r.right, y0, stroke)
        }
        // Frame and brace.
        val fw = s * 0.12f
        fill.color = 0xFF6E4520.toInt()
        c.drawRect(r.left, r.top, r.right, r.top + fw, fill)
        c.drawRect(r.left, r.bottom - fw, r.right, r.bottom, fill)
        c.drawRect(r.left, r.top, r.left + fw, r.bottom, fill)
        c.drawRect(r.right - fw, r.top, r.right, r.bottom, fill)
        stroke.color = 0xFF6E4520.toInt()
        stroke.strokeWidth = fw * 0.9f
        stroke.strokeCap = Paint.Cap.BUTT
        c.drawLine(r.left + fw, r.bottom - fw, r.right - fw, r.top + fw, stroke)
        stroke.strokeCap = Paint.Cap.ROUND
        // Highlights along the frame's top edges.
        stroke.color = 0x55FFE2B0
        stroke.strokeWidth = max(1f, s * 0.008f)
        c.drawLine(r.left, r.top + s * 0.004f, r.right, r.top + s * 0.004f, stroke)
        c.drawLine(r.left + fw, r.bottom - fw - s * 0.004f, r.right - fw, r.bottom - fw - s * 0.004f, stroke)
        // Bolts in the corners.
        for (k in 0 until 4) {
            val bx = if (k % 2 == 0) r.left + fw / 2f else r.right - fw / 2f
            val by = if (k < 2) r.top + fw / 2f else r.bottom - fw / 2f
            fill.color = 0xFF3A3F47.toInt()
            c.drawCircle(bx, by, fw * 0.28f, fill)
            fill.color = 0xFF9AA3AE.toInt()
            c.drawCircle(bx - fw * 0.06f, by - fw * 0.06f, fw * 0.12f, fill)
        }
    }

    /** Draws [b] filling [dst] with or without bitmap filtering. */
    fun blit(c: Canvas, b: Bitmap, dst: RectF, filtered: Boolean) {
        GfxKit.src.set(0, 0, b.width, b.height)
        c.drawBitmap(b, GfxKit.src, dst, if (filtered) GfxKit.smooth else GfxKit.nearest)
    }

    /** A rounded frame around a closeup, like a loupe on the texture. */
    fun frame(c: Canvas, r: RectF, u: Float, color: Int = 0x55FFFFFF) {
        stroke.color = color
        stroke.strokeWidth = u * 0.6f
        c.drawRoundRect(r, u * 2f, u * 2f, stroke)
    }

    /** A small status dot: green (ok), amber (busy) or coral (failed). */
    fun status(c: Canvas, cx: Float, cy: Float, r: Float, state: Int) {
        val col = when (state) { 0 -> GREEN; 1 -> AMBER; else -> CORAL }
        EmuKit.glow(c, cx, cy, r, alpha(col, 0.9f), 0.8f)
    }
}
