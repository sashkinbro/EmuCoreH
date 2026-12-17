package com.sbro.emucoreh.ui.common.helppreview

import android.graphics.Canvas
import android.graphics.Paint
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.AMBER
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.CORAL
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.GREEN
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.INK
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.TEAL
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.alpha
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.ease
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.fill
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.frac
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.rect
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.sideX
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.stroke
import kotlin.math.floor
import kotlin.math.sin

// Video options of the PSP core: frame pacing, render shortcuts and the texture tools.

private val PLAIN = SceneOptions()

/** A small FPS / speed card on this side of the picture. */
private fun fpsCard(c: Canvas, w: Float, d: Float, after: Boolean, value: String, unit: String?, color: Int, u: Float) {
    val cx = sideX(w, after)
    EmuKit.readout(c, cx, overlayY(d, u, 6f), value, unit, color, u, 8f)
}

/**
 * The centre y of an overlay card [half] units tall, placed under the side-label chips that the split
 * preview draws in its top corners.
 */

/**
 * Crop to 16:9: the PSP draws 272 lines, two more than an exact 16:9 picture. Off, the extra top and bottom
 * line show as a flickering seam (drawn thick here so it can be seen); on, they are cut away.
 */
internal val sharedCrop169Drawer = PreviewDrawer { c, w, h, t, after, scene, d ->
    val u = h / 100f
    scene.draw(c, w, h, t, PLAIN)
    if (!after) {
        val line = u * 2.2f
        rect.set(0f, 0f, w, line)
        GfxGlitch.garbage(c, rect, t, 60, 1, 5)
        rect.set(0f, h - line, w, h)
        GfxGlitch.garbage(c, rect, t, 60, 1, 9)
    }
    fpsCard(c, w, d, after, if (after) "480×270" else "480×272", null, if (after) GREEN else AMBER, u)
}

/**
 * Auto frameskip: the game cannot keep up. Off, every frame is drawn and the whole game slows down (the
 * speed reads 70%); on, frames are skipped to hold full speed, so motion is a little choppier.
 */
internal val sharedAutoFrameskipDrawer = PreviewDrawer { c, w, h, t, after, scene, d ->
    val u = h / 100f
    val st = if (after) floor(t * 14f) / 14f else t * 0.7f
    scene.draw(c, w, h, st, PLAIN.copy(carSpeed = 2.2f))
    fpsCard(c, w, d, after, if (after) "100" else "70", "%", if (after) GREEN else AMBER, u)
}

/**
 * Duplicate frames to 60 Hz: a game running at 30 FPS on a 60 Hz screen. A strip of refresh slots shows how
 * long each game frame stays on screen: off, unevenly (one, then three slots: judder); on, exactly two each.
 */
private val UNEVEN = intArrayOf(1, 3, 2, 1, 3, 2)

internal val sharedFrameDuplicationDrawer = PreviewDrawer { c, w, h, t, after, scene, d ->
    val u = h / 100f
    // Which game frame is on screen at refresh slot n.
    val slot = floor(t * 12f).toInt()
    fun frameAt(n: Int): Int {
        if (after) return n / 2
        var k = 0
        var acc = 0
        val cycle = n % 12
        while (acc + UNEVEN[k % UNEVEN.size] <= cycle) { acc += UNEVEN[k % UNEVEN.size]; k++ }
        return (n / 12) * 6 + k
    }
    scene.draw(c, w, h, frameAt(slot) / 6f, PLAIN.copy(carSpeed = 2.2f))
    // The pacing strip.
    val cx = sideX(w, after)
    val n = 12
    val sw = u * 4.4f
    val left = cx - sw * n / 2f
    val y = overlayY(d, u, 4.5f)
    EmuKit.card(c, left - u * 2f, y - u * 4.5f, left + sw * n + u * 2f, y + u * 4.5f, u)
    val base = slot - slot % 12
    for (i in 0 until n) {
        val f = frameAt(base + i)
        val x = left + i * sw
        rect.set(x + u * 0.4f, y - u * 2.6f, x + sw - u * 0.4f, y + u * 2.6f)
        fill.color = alpha(if (f % 2 == 0) TEAL else (if (after) GREEN else AMBER), if (base + i == slot) 1f else 0.45f)
        c.drawRoundRect(rect, u * 0.6f, u * 0.6f, fill)
    }
}

/**
 * Detect frame rate changes: the game drops from 60 to 30 FPS for a cutscene. Off, the screen keeps asking for
 * 60 Hz and the 30 FPS frames land unevenly (the frame-time line zigzags); on, the change is reported and
 * every frame lasts the same time.
 */
internal val sharedDetectSwapDrawer = PreviewDrawer { c, w, h, t, after, scene, d ->
    val u = h / 100f
    val step = floor(t * 30f).toInt()
    val uneven = !after && (step % 5 == 0)
    val shown = if (uneven) (step - 1) / 30f else floor(t * 30f) / 30f
    scene.draw(c, w, h, shown, PLAIN)
    // Frame-time graph.
    val cx = sideX(w, after)
    val gl = cx - u * 24f
    val gr = cx + u * 24f
    val gy = overlayY(d, u, 10f)
    EmuKit.card(c, gl - u * 3f, gy - u * 10f, gr + u * 3f, gy + u * 6f, u)
    stroke.color = 0x33FFFFFF
    stroke.strokeWidth = u * 0.4f
    c.drawLine(gl, gy - u * 4f, gr, gy - u * 4f, stroke)
    stroke.color = if (after) GREEN else AMBER
    stroke.strokeWidth = u * 0.8f
    val n = 16
    var px = gl
    var py = gy - u * 4f
    for (i in 1..n) {
        val x = gl + (gr - gl) * i / n
        val k = (i + floor(t * 6f).toInt()) % 3
        val yy = if (after) gy - u * 4f else gy - u * 4f + (if (k == 0) -u * 4.5f else if (k == 1) u * 3f else 0f)
        c.drawLine(px, py, x, yy, stroke)
        px = x; py = yy
    }
    EmuKit.label(c, if (after) "30 Hz" else "60 Hz", cx, gy + u * 2.6f, u * 4.2f, alpha(INK, 0.8f))
}

/**
 * Skip buffer effects: the game draws a glow pass into a separate buffer. Off, the glow is there at a lower
 * frame rate; on, the pass is skipped: faster, but the glow (and in some games more) is gone.
 */
internal val sharedSkipBufferEffectsDrawer = PreviewDrawer { c, w, h, t, after, scene, d ->
    val u = h / 100f
    scene.draw(c, w, h, if (after) t else floor(t * 40f) / 40f, PLAIN)
    if (!after) GfxPost.bloom(c, scene, w, h, t, 0.6f)
    fpsCard(c, w, d, after, if (after) "60" else "40", "FPS", if (after) GREEN else AMBER, u)
}

/**
 * Lower resolution for effects: glow and blur passes rendered at a high resolution break into shifted tiles
 * and seams; drawn at a lower resolution they line up again.
 */
internal val sharedLowerResEffectsDrawer = PreviewDrawer { c, w, h, t, after, scene, d ->
    scene.draw(c, w, h, t, PLAIN)
    if (after) {
        GfxPost.bloom(c, scene, w, h, t, 0.5f)
    } else {
        GfxPost.bloom(c, scene, w, h, t, 0.6f, dx = w * 0.025f, dy = h * 0.03f)
        GfxGlitch.seams(c, w, h, t, d, 10, 6, 0.5f)
    }
}

/**
 * Hardware transform: the 3D model's vertices are worked out on the CPU (off: busy CPU, lower frame rate) or
 * on the GPU (on). The vertex dots stream into the chip doing the work; meters show each chip's load.
 */
internal val sharedHardwareTransformDrawer = PreviewDrawer { c, w, h, t, after, scene, d ->
    scene.draw(c, w, h, if (after) t else floor(t * 36f) / 36f, PLAIN)
    val hw = 46f * d
    val hh = 22f * d
    val cx = GfxKit.badgeX(after, w, hw, d)
    val cy = GfxKit.badgeTop(d) + hh
    GfxIcons.plate(c, cx, cy, hw, hh, d)
    val cpuX = cx - hw * 0.5f
    val gpuX = cx + hw * 0.5f
    val chipY = cy - 5f * d
    GfxIcons.chip(c, cpuX, chipY, 10f * d, AMBER, gpu = false)
    GfxIcons.chip(c, gpuX, chipY, 10f * d, TEAL, gpu = true, spin = t * 4f)
    // Vertices flowing into whichever chip transforms them.
    val tx = if (after) gpuX else cpuX
    for (k in 0 until 4) {
        val f = frac(t * 1.1f + k / 4f)
        fill.color = alpha(INK, 1f - f)
        c.drawCircle(cx + (tx - cx) * f, cy - 18f * d + (chipY - cy + 18f * d) * f, 1.6f * d, fill)
    }
    val cpuLoad = (if (after) 0.32f else 0.88f) + 0.04f * sin(t * 3.3f)
    val gpuLoad = (if (after) 0.6f else 0.3f) + 0.04f * sin(t * 2.7f)
    GfxIcons.meter(c, cpuX - 14f * d, cy + 11f * d, 28f * d, 4f * d, cpuLoad, if (cpuLoad > 0.7f) CORAL else GREEN)
    GfxIcons.meter(c, gpuX - 14f * d, cy + 11f * d, 28f * d, 4f * d, gpuLoad, GREEN)
}

// ---------------------------------------------------------------------------------------------------
// Texture closeups: a small pixel-art shield texture in a loupe, as each texture option renders it.
// ---------------------------------------------------------------------------------------------------

/** The loupe area for texture closeups: a square in the middle of the panel, gently breathing. */
private fun loupe(w: Float, h: Float, t: Float): Float {
    val s = h * (0.74f + 0.03f * sin(t * 0.8f))
    rect.set(w / 2f - s / 2f, h / 2f - s / 2f + h * 0.02f, w / 2f + s / 2f, h / 2f + s / 2f + h * 0.02f)
    return s
}

/** Soft dark backing for a loupe. */
private fun loupeBack(c: Canvas, w: Float, h: Float) {
    EmuKit.backdrop(c, w, h)
}

/** A small chip badge with a load meter under the loupe: who does the scaling and what it costs. */
private fun costTag(c: Canvas, cx: Float, y: Float, tag: String, color: Int, load: Float, u: Float) {
    EmuKit.chip(c, cx - u * 10f, y, u * 12f, color, tag, u)
    rect.set(cx - u * 1f, y - u * 1.8f, cx + u * 17f, y + u * 1.8f)
    fill.color = 0x33FFFFFF
    c.drawRoundRect(rect, u * 1.8f, u * 1.8f, fill)
    rect.right = rect.left + u * 18f * load.coerceIn(0.05f, 1f)
    fill.color = if (load > 0.7f) CORAL else GREEN
    c.drawRoundRect(rect, u * 1.8f, u * 1.8f, fill)
}

/**
 * Texture upscale type: the same 16×16 texture scaled by a smooth filter (Bicubic: soft, blurry edges) or by
 * an edge-aware pixel-art scaler (xBRZ: smooth, sharp outlines).
 */
internal val sharedTextureScaleTypeDrawer = PreviewDrawer { c, w, h, t, after, _, _ ->
    val u = h / 100f
    loupeBack(c, w, h)
    loupe(w, h, t)
    if (after) SharedKit.blit(c, SharedKit.spriteScaled(true), rect, filtered = false)
    else SharedKit.blit(c, SharedKit.spriteNative(), rect, filtered = true)
    SharedKit.frame(c, rect, u)
}

/**
 * Texture upscaling level: off, the native texture is stretched and blurry; at 4x it is redrawn sharp by the
 * CPU (its meter rises), shortly after it first appears: scaling can lag a moment to avoid stutter.
 */
internal val sharedTextureScaleLevelDrawer = PreviewDrawer { c, w, h, t, after, _, _ ->
    val u = h / 100f
    loupeBack(c, w, h)
    loupe(w, h, t)
    val lt = t % 4f
    val ready = after && lt > 0.6f
    if (ready) {
        val k = ease((lt - 0.6f) / 0.25f)
        SharedKit.blit(c, SharedKit.spriteNative(), rect, filtered = true)
        GfxKit.fx.alpha = (k * 255).toInt()
        GfxKit.src.set(0, 0, SharedKit.spriteScaled(true).width, SharedKit.spriteScaled(true).height)
        c.drawBitmap(SharedKit.spriteScaled(true), GfxKit.src, rect, GfxKit.fx.also { it.isFilterBitmap = false })
        GfxKit.fxDone()
    } else {
        SharedKit.blit(c, SharedKit.spriteNative(), rect, filtered = true)
    }
    SharedKit.frame(c, rect, u)
    val tagX = rect.right + (w - rect.right) / 2f
    if (tagX - u * 17f > rect.right) {
        costTag(c, tagX, h * 0.5f, "CPU", AMBER, if (after) (if (lt < 0.9f) 0.95f else 0.45f) else 0.12f, u)
    }
}

/** Texture deposterize: an upscaled gradient shows hard colour bands; deposterize smooths them out. */
internal val sharedDeposterizeDrawer = PreviewDrawer { c, w, h, t, after, _, _ ->
    SharedKit.blit(c, SharedKit.gradient(bands = !after), rect.apply { set(0f, 0f, w, h) }, filtered = after)
    // A setting sun and a horizon so the gradient reads as a sky.
    val sunX = w * (0.62f + 0.03f * sin(t * 0.4f))
    EmuKit.glow(c, sunX, h * 0.7f, h * 0.12f, 0xFFFFC37A.toInt(), 0.9f)
    fill.color = 0xFFFFD9A0.toInt()
    c.drawCircle(sunX, h * 0.7f, h * 0.08f, fill)
    fill.color = 0xFF121A26.toInt()
    c.drawRect(0f, h * 0.78f, w, h, fill)
}

/**
 * Texture shader: off, the original low-resolution texture with hard pixels; with a scaling shader the GPU
 * redraws it with clean, sharp outlines at almost no cost.
 */
internal val sharedTextureShaderDrawer = PreviewDrawer { c, w, h, t, after, _, _ ->
    val u = h / 100f
    loupeBack(c, w, h)
    loupe(w, h, t)
    if (after) SharedKit.blit(c, SharedKit.spriteScaled(true), rect, filtered = true)
    else SharedKit.blit(c, SharedKit.spriteNative(), rect, filtered = false)
    SharedKit.frame(c, rect, u)
    val tagX = rect.right + (w - rect.right) / 2f
    if (after && tagX - u * 17f > rect.right) costTag(c, tagX, h * 0.5f, "GPU", TEAL, 0.25f, u)
}

/**
 * Smart 2D texture filtering: a 2D background built from tiles. Smooth filtering blurs the pixel art and
 * leaves dark seams between tiles; smart filtering switches these to nearest: crisp art, no seams.
 */
internal val sharedSmart2dDrawer = PreviewDrawer { c, w, h, t, after, _, _ ->
    val u = h / 100f
    EmuKit.backdrop(c, w, h)
    val tile = h * 0.5f
    val pan = (t * u * 6f) % tile
    val bmp = SharedKit.spriteNative()
    var y = h * 0.5f - tile
    var row = 0
    while (y < h) {
        var x = -pan - tile
        while (x < w) {
            rect.set(x, y, x + tile, y + tile)
            if (!after) {
                // Filtering samples across the tile edge: the art blurs and a seam shows.
                SharedKit.blit(c, bmp, rect, filtered = true)
                stroke.color = 0xAA000000.toInt()
                stroke.strokeWidth = u * 0.9f
                c.drawRect(rect, stroke)
            } else {
                SharedKit.blit(c, bmp, rect, filtered = false)
            }
            x += tile
        }
        y += tile
        row++
        if (row > 3) break
    }
}

/**
 * Texture replacement: off, the game's own small crate texture; on, the matching HD texture from an
 * installed pack (planks, grain and bolts drawn in detail).
 */
internal val sharedTextureReplacementDrawer = PreviewDrawer { c, w, h, t, after, _, _ ->
    val u = h / 100f
    EmuKit.backdrop(c, w, h)
    val s = h * 0.66f
    val cx = w * 0.5f + sin(t * 0.6f) * u * 2f
    val cy = h * 0.52f
    rect.set(cx - s / 2f, cy - s / 2f, cx + s / 2f, cy + s / 2f)
    if (after) SharedKit.crateHd(c, rect, u) else SharedKit.blit(c, SharedKit.crateLow(), rect, filtered = false)
    SharedKit.frame(c, rect, u)
    if (after) {
        val tx = rect.right + u * 9f
        if (tx + u * 11f < w) {
            EmuKit.chip(c, tx + u * 3f, rect.top + u * 9f, u * 14f, GREEN, "HD", u)
        }
    }
}
