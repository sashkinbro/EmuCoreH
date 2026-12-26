// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.ui.common.helppreview

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

/**
 * Draws one [HelpPreviewKind] as "before" and "after" on the [MiniScene]. Everything is code-drawn;
 * small offscreen bitmaps stand in for low render resolutions, and are reused between frames.
 */
internal class HelpPreviewRenderer(private val kind: HelpPreviewKind?, private val custom: CustomPreview?) {
    private val scene = MiniScene()
    private val bitmaps = HashMap<String, Bitmap>()
    private val smooth = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val nearest = Paint().apply { isFilterBitmap = false; isAntiAlias = false }
    private val divider = Paint(Paint.ANTI_ALIAS_FLAG)
    private val src = Rect()
    private val dst = RectF()

    fun setStyle(style: SceneStyle) {
        scene.style = style
    }

    private var density = 1f

    fun sideLabels(): Pair<String, String>? = when (kind) {
        HelpPreviewKind.AspectRatio -> "4:3" to "16:9"
        else -> null
    }

    fun drawSplit(c: Canvas, w: Float, h: Float, t: Float, split: Float, density: Float) {
        this.density = density
        val x = w * split
        c.save()
        c.clipRect(0f, 0f, x, h)
        drawVariant(c, w, h, t, after = false)
        c.restore()
        c.save()
        c.clipRect(x, 0f, w, h)
        drawVariant(c, w, h, t, after = true)
        c.restore()

        divider.color = 0x66000000
        divider.strokeWidth = 4f * density
        c.drawLine(x, 0f, x, h, divider)
        // On the light stage a white line would vanish, so it turns slate there; the grip stays white.
        val light = PreviewTone.light
        divider.color = if (light) 0xFF64748B.toInt() else 0xFFFFFFFF.toInt()
        divider.strokeWidth = 2f * density
        c.drawLine(x, 0f, x, h, divider)
        // Grip in the middle of the divider.
        divider.style = Paint.Style.FILL
        divider.color = 0xFFFFFFFF.toInt()
        c.drawCircle(x, h / 2f, 11f * density, divider)
        if (light) {
            divider.style = Paint.Style.STROKE
            divider.strokeWidth = 1.5f * density
            divider.color = 0xFF64748B.toInt()
            c.drawCircle(x, h / 2f, 11f * density, divider)
            divider.style = Paint.Style.FILL
        }
        divider.color = 0xFF1B2330.toInt()
        val a = 4f * density
        val gy = h / 2f
        c.drawLine(x - a, gy - a * 0.8f, x - a, gy + a * 0.8f, divider.apply { strokeWidth = 1.6f * density })
        c.drawLine(x + a, gy - a * 0.8f, x + a, gy + a * 0.8f, divider)
        divider.style = Paint.Style.STROKE
    }

    fun drawSide(c: Canvas, w: Float, h: Float, t: Float, second: Boolean, density: Float) {
        this.density = density
        c.drawColor(0xFF000000.toInt())
        if (custom != null) {
            custom.drawer.draw(c, w, h, t, second, scene, density)
            return
        }
        when (kind) {
            HelpPreviewKind.AspectRatio -> {
                val bw = h * 4f / 3f
                val bmp = render("ar", bw, h, t, SceneOptions())
                src.set(0, 0, bmp.width, bmp.height)
                if (second) dst.set(0f, 0f, w, h) else dst.set((w - bw) / 2f, 0f, (w + bw) / 2f, h)
                c.drawBitmap(bmp, src, dst, smooth)
            }
            HelpPreviewKind.Widescreen -> if (second) {
                scene.draw(c, w, h, t, SceneOptions())
            } else {
                // A 4:3 picture stretched to the wide screen: everything is wider than it should be.
                val bmp = render("ws", h * 4f / 3f, h, t, SceneOptions())
                src.set(0, 0, bmp.width, bmp.height)
                dst.set(0f, 0f, w, h)
                c.drawBitmap(bmp, src, dst, smooth)
            }
            else -> drawVariant(c, w, h, t, second)
        }
    }

    private fun drawVariant(c: Canvas, w: Float, h: Float, t: Float, after: Boolean) {
        if (custom != null) {
            custom.drawer.draw(c, w, h, t, after, scene, density)
            return
        }
        val o = SceneOptions()
        when (kind!!) {
            HelpPreviewKind.Upscale ->
                if (after) scene.draw(c, w, h, t, o) else drawLow(c, "up", w, h, t, 0.25f, smoothScale = true, o)
            HelpPreviewKind.TextureFiltering -> scene.drawTextureCloseup(c, w, h, t, filtered = after)
            HelpPreviewKind.Anisotropic ->
                scene.draw(c, w, h, t, o.copy(floor = if (after) FloorBlur.None else FloorBlur.Anisotropic))
            HelpPreviewKind.FrameSkip -> {
                // Skipping frames: the picture only updates every few frames, so motion stutters.
                val shown = if (after) floor(t * 12f) / 12f else t
                scene.draw(c, w, h, shown, o.copy(carSpeed = 2.4f))
            }
            HelpPreviewKind.AspectRatio, HelpPreviewKind.Widescreen -> scene.draw(c, w, h, t, o)
        }
    }

    /** Renders the scene at [factor] of the panel size and scales it up, like a lower internal resolution. */
    private fun drawLow(c: Canvas, key: String, w: Float, h: Float, t: Float, factor: Float, smoothScale: Boolean, o: SceneOptions) {
        val bmp = render(key, w * factor, h * factor, t, o)
        src.set(0, 0, bmp.width, bmp.height)
        dst.set(0f, 0f, w, h)
        c.drawBitmap(bmp, src, dst, if (smoothScale) smooth else nearest)
    }

    private fun render(key: String, w: Float, h: Float, t: Float, o: SceneOptions): Bitmap {
        val bw = max(8, ceil(w).toInt())
        val bh = max(8, ceil(h).toInt())
        val bmp = bitmaps[key]?.takeIf { it.width == bw && it.height == bh }
            ?: Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888).also { bitmaps[key] = it }
        val bc = Canvas(bmp)
        bc.drawColor(0xFF000000.toInt())
        scene.draw(bc, bw.toFloat(), bh.toFloat(), t, o)
        return bmp
    }
}
