package com.sbro.emucoreh.ui.onboarding

import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** The animated picture at the top of an onboarding page. */
internal enum class OnboardingScene { Screens, Lanes, Shelf, Pro }

/**
 * How wide an onboarding page's content may grow: a phone column on phones, most of the screen on tablets, so
 * the picture and texts scale with the screen instead of staying phone-sized in the middle of a tablet.
 */
@Composable
internal fun onboardingContentMaxWidth(): Dp {
    val width = LocalConfiguration.current.screenWidthDp
    return if (width >= 600) min(width * 0.8f, 720f).dp else 480.dp
}

/**
 * A small looping animation that shows what an onboarding page is about, drawn in code like the setting
 * help previews. [compact] is for pages that have cards under the picture, so it takes less height there.
 */
@Composable
internal fun OnboardingSceneCard(
    scene: OnboardingScene,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    /** A size worked out by the caller (the landscape column); skips the screen-share cap. */
    exactWidth: Dp? = null
) {
    var time by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(scene) {
        val start = withFrameNanos { it }
        while (true) {
            withFrameNanos { now -> time = (now - start) / 1_000_000_000f }
        }
    }
    val primary = MaterialTheme.colorScheme.primary.toArgb()
    val tertiary = MaterialTheme.colorScheme.tertiary.toArgb()
    val renderer = remember(scene) { OnboardingSceneRenderer(scene) }
    val configuration = LocalConfiguration.current
    val aspect = if (compact) 2f else 16f / 10f
    // Keep the picture inside a share of the screen height, so a short landscape window never loses the title.
    // In landscape the full-size picture has the left column to itself (the title sits on the right), while
    // a compact one shares it with the title.
    val landscape = configuration.screenWidthDp > configuration.screenHeightDp
    val share = when {
        landscape && compact -> 0.52f
        landscape -> 0.62f
        compact -> 0.2f
        else -> 0.3f
    }
    // No fixed size: the picture follows the screen, so a tablet gets a big picture, not a phone-sized one.
    val cap = if (landscape) configuration.screenWidthDp * 0.45f else configuration.screenWidthDp - 48f
    val maxWidth: Dp = min(cap, configuration.screenHeightDp * share * aspect).dp
    val shape = RoundedCornerShape(24.dp)
    // Light themes get a light stage (backdrops, routes, sparkles); devices and screens stay dark, like real ones.
    val light = MaterialTheme.colorScheme.background.luminance() > 0.5f
    Surface(
        // The cap goes first: a fillMaxWidth from the caller would otherwise pin the width and the cap would do nothing.
        modifier = (if (exactWidth != null) Modifier.width(exactWidth) else Modifier.widthIn(max = maxWidth)).then(modifier),
        shape = shape,
        color = if (light) MaterialTheme.colorScheme.surface else Color.Black,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = if (light) 0.25f else 0.35f))
    ) {
        ComposeCanvas(
            Modifier
                .fillMaxWidth()
                .aspectRatio(aspect)
                .clip(shape)
        ) {
            val t = time
            drawIntoCanvas { canvas ->
                renderer.draw(canvas.nativeCanvas, size.width, size.height, t, density, primary, tertiary, light)
            }
        }
    }
}

private class OnboardingSceneRenderer(private val scene: OnboardingScene) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD); textAlign = Paint.Align.CENTER }
    private val path = Path()
    private val path2 = Path()
    private val rect = RectF()
    private var d = 1f
    private var light = false

    fun draw(c: Canvas, w: Float, h: Float, t: Float, density: Float, primary: Int, tertiary: Int, light: Boolean = false) {
        d = density
        this.light = light
        when (scene) {
            OnboardingScene.Screens -> screens(c, w, h, t, primary)
            OnboardingScene.Lanes -> lanes(c, w, h, t, primary, tertiary)
            OnboardingScene.Shelf -> shelf(c, w, h, t, primary)
            OnboardingScene.Pro -> pro(c, w, h, t, primary)
        }
    }

    // ---- shared bits ----

    /** Marks drawn straight on the stage: white on the dark stage, deep slate on the light one. */
    private fun ink(alpha: Float): Int = withAlpha(if (light) 0xFF334155.toInt() else 0xFFFFFFFF.toInt(), alpha)

    private fun backdrop(c: Canvas, w: Float, h: Float, accent: Int) {
        fill.color = 0xFF000000.toInt()
        fill.shader = if (light) {
            LinearGradient(0f, 0f, 0f, h, mix(0xFFF8FAFD.toInt(), accent, 0.10f), 0xFFE6ECF4.toInt(), Shader.TileMode.CLAMP)
        } else {
            LinearGradient(0f, 0f, 0f, h, mix(0xFF0B0E16.toInt(), accent, 0.22f), 0xFF06070B.toInt(), Shader.TileMode.CLAMP)
        }
        c.drawRect(0f, 0f, w, h, fill)
        fill.color = 0xFF000000.toInt()
        fill.shader = RadialGradient(w * 0.5f, h * 0.35f, max(w, h) * 0.6f, withAlpha(accent, if (light) 0.16f else 0.28f), 0, Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, w, h, fill)
        fill.shader = null
    }

    private fun star(p: Path, cx: Float, cy: Float, outer: Float, inner: Float, points: Int, rot: Float) {
        p.reset()
        for (i in 0 until points * 2) {
            val r = if (i % 2 == 0) outer else inner
            val a = rot - PI.toFloat() / 2 + i * PI.toFloat() / points
            val x = cx + cos(a) * r
            val y = cy + sin(a) * r
            if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
        }
        p.close()
    }

    private fun sparkle(c: Canvas, cx: Float, cy: Float, r: Float, color: Int) {
        star(path2, cx, cy, r, r * 0.28f, 4, 0f)
        // A white sparkle would vanish on the light stage; it becomes a slate one with the same alpha.
        fill.color = if (light && (color and 0xFFFFFF) == 0xFFFFFF) ink(((color ushr 24) and 0xFF) / 255f) else color
        c.drawPath(path2, fill)
    }

    // ---- Screens: one game scene lights up on a phone, then a tablet, then a TV ----

    /** A sliding blue-sky and green-hills game scene filling [l],[t],[r],[b]. Everything is placed by fractions of the rect, so it looks the same at any size. */
    private fun skyScene(c: Canvas, l: Float, t: Float, r: Float, b: Float, tm: Float) {
        val sw = r - l
        val sh = b - t
        fill.color = 0xFF000000.toInt()
        fill.shader = LinearGradient(0f, t, 0f, b, intArrayOf(0xFF2F6FE0.toInt(), 0xFF6FB6F5.toInt(), 0xFFCDEBFF.toInt()), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(l, t, r, b, fill)
        fill.shader = null
        glowAt(c, l + sw * 0.8f, t + sh * 0.2f, sh * 0.5f, 0xFFFFF3B0.toInt(), 0.7f)
        fill.color = 0xFFFFF7CC.toInt()
        c.drawCircle(l + sw * 0.8f, t + sh * 0.2f, sh * 0.07f, fill)
        // Clouds drifting left.
        for (k in 0 until 3) {
            val cxp = l + (((k * 0.37f + 0.1f - tm * 0.04f) % 1.2f + 1.2f) % 1.2f - 0.1f) * sw
            val cyp = t + sh * (0.15f + 0.12f * k)
            fill.color = 0xCCFFFFFF.toInt()
            c.drawCircle(cxp, cyp, sh * 0.05f, fill)
            c.drawCircle(cxp + sh * 0.06f, cyp - sh * 0.02f, sh * 0.065f, fill)
            c.drawCircle(cxp + sh * 0.13f, cyp, sh * 0.05f, fill)
        }
        // Three layers of hills at different speeds.
        val layers = floatArrayOf(0.5f, 0.64f, 0.78f)
        val speeds = floatArrayOf(0.5f, 1.1f, 2f)
        val amps = floatArrayOf(0.07f, 0.06f, 0.04f)
        val colors = intArrayOf(0xFF4CAF86.toInt(), 0xFF2E9E5B.toInt(), 0xFF1E7A3C.toInt())
        for (k in 0 until 3) {
            path.reset()
            path.moveTo(l, b)
            for (i in 0..24) {
                val xf = i / 24f
                val y = t + sh * (layers[k] + sin(xf * (3.2f + k) * 2f + tm * speeds[k]) * amps[k])
                path.lineTo(l + sw * xf, y)
            }
            path.lineTo(r, b)
            path.close()
            fill.color = colors[k]
            c.drawPath(path, fill)
        }
        // Ground strip with tiles rushing past.
        fill.color = 0xFF7BD66B.toInt()
        c.drawRect(l, t + sh * 0.9f, r, t + sh * 0.93f, fill)
        fill.color = 0xFF165C2E.toInt()
        c.drawRect(l, t + sh * 0.93f, r, b, fill)
        fill.color = 0xFF1E7A3C.toInt()
        for (k in 0 until 8) {
            val x = l + ((k * 0.14f - tm * 0.3f) % 1.12f + 1.12f) % 1.12f * sw
            c.drawRect(x, t + sh * 0.93f, x + sw * 0.07f, b, fill)
        }
        // Coins on an arc, and a hopping ball.
        for (k in 0 until 5) {
            val xf = (((k * 0.12f + 0.35f - tm * 0.2f) % 0.75f) + 0.75f) % 0.75f + 0.12f
            val yf = 0.5f - sin((xf - 0.12f) / 0.75f * PI.toFloat()) * 0.12f
            fill.color = 0xFFFFC94A.toInt()
            c.drawCircle(l + sw * xf, t + sh * yf, sh * 0.035f, fill)
            fill.color = 0xFFFFF3C4.toInt()
            c.drawCircle(l + sw * xf - sh * 0.01f, t + sh * yf - sh * 0.01f, sh * 0.012f, fill)
        }
        val hop = abs(sin(tm * 3.2f))
        val bx = l + sw * 0.28f
        val by = t + sh * 0.82f - hop * sh * 0.22f
        fill.color = 0x40000000
        c.drawOval(bx - sh * 0.06f, t + sh * 0.9f, bx + sh * 0.06f, t + sh * 0.92f, fill)
        fill.color = 0xFF2563EB.toInt()
        c.drawCircle(bx, by, sh * 0.065f, fill)
        fill.color = 0xFFFFFFFF.toInt()
        c.drawCircle(bx + sh * 0.025f, by - sh * 0.015f, sh * 0.02f, fill)
        fill.color = 0xFF0B1220.toInt()
        c.drawCircle(bx + sh * 0.03f, by - sh * 0.015f, sh * 0.009f, fill)
    }

    private fun screens(c: Canvas, w: Float, h: Float, t: Float, accent: Int) {
        backdrop(c, w, h, accent)
        val u = h
        val period = 8f
        val p = (t % period) / period
        val off = 1f - ease(clamp01((p - 0.88f) / 0.1f))
        val starts = floatArrayOf(0.08f, 0.3f, 0.52f)
        val lit = FloatArray(3) { k -> ease(clamp01((p - starts[k]) / 0.1f)) * off }
        val x0 = (w - 1.46f * u) / 2
        val base = 0.6f * u
        // Devices: phone, tablet, TV. Each is (left, top, width, height).
        val dl = floatArrayOf(x0, x0 + 0.36f * u, x0 + 0.86f * u)
        val dw = floatArrayOf(0.3f * u, 0.44f * u, 0.6f * u)
        val dh = floatArrayOf(0.17f * u, 0.33f * u, 0.34f * u)
        val rad = floatArrayOf(7 * d, 9 * d, 6 * d)
        val bez = floatArrayOf(3 * d, 4 * d, 3 * d)
        // The cast line under the devices, with a pulse running to each next device.
        val ly = 0.83f * u
        val nx = FloatArray(3) { k -> dl[k] + dw[k] / 2 }
        stroke.shader = null
        stroke.color = withAlpha(accent, 0.25f)
        stroke.strokeWidth = 1.5f * d
        c.drawLine(nx[0], ly, nx[2], ly, stroke)
        for (k in 0 until 3) {
            stroke.color = withAlpha(accent, 0.15f + 0.5f * lit[k])
            c.drawLine(nx[k], base + 0.01f * u + (if (k == 2) 0.08f * u else 0f), nx[k], ly, stroke)
            glowAt(c, nx[k], ly, 0.05f * u, accent, 0.6f * lit[k])
            fill.shader = null
            fill.color = if (light) mix(0xFFB6C2D2.toInt(), 0xFF334155.toInt(), lit[k]) else mix(0xFF2A3342.toInt(), 0xFFFFFFFF.toInt(), lit[k])
            c.drawCircle(nx[k], ly, 3.5f * d, fill)
        }
        for (k in 0 until 2) {
            val f = clamp01((p - starts[k + 1] + 0.1f) / 0.1f)
            if (f > 0f && f < 1f) {
                val px = lerp(nx[k], nx[k + 1], ease(f))
                glowAt(c, px, ly, 0.05f * u, accent, 0.8f)
                fill.color = ink(1f)
                c.drawCircle(px, ly, 2.4f * d, fill)
            }
        }
        for (k in 0 until 3) {
            val l = dl[k]
            val b = base
            val tp = b - dh[k]
            glowAt(c, l + dw[k] / 2, tp + dh[k] / 2, dw[k] * 0.7f, accent, 0.28f * lit[k])
            if (k == 2) {
                // TV stand.
                rrect(c, l + dw[k] / 2 - 0.03f * u, b, l + dw[k] / 2 + 0.03f * u, b + 0.06f * u, 2 * d, 0xFF1B2230.toInt())
                rrect(c, l + dw[k] / 2 - 0.1f * u, b + 0.055f * u, l + dw[k] / 2 + 0.1f * u, b + 0.075f * u, 3 * d, 0xFF2A3342.toInt())
            }
            rrect(c, l, tp, l + dw[k], b, rad[k], 0xFF0B0D12.toInt())
            outline(c, l, tp, l + dw[k], b, rad[k], withAlpha(mix(0xFF6B7280.toInt(), accent, lit[k]), 0.8f), 1.5f * d)
            val sl = l + bez[k]
            val st = tp + bez[k]
            val sr = l + dw[k] - bez[k]
            val sb = b - bez[k]
            c.save()
            path2.reset()
            rect.set(sl, st, sr, sb)
            path2.addRoundRect(rect, rad[k] * 0.6f, rad[k] * 0.6f, Path.Direction.CW)
            c.clipPath(path2)
            skyScene(c, sl, st, sr, sb, t)
            fill.shader = null
            fill.color = withAlpha(0xFF05070C.toInt(), 0.9f * (1f - lit[k]))
            c.drawRect(sl, st, sr, sb, fill)
            c.restore()
            if (k == 0) {
                // Camera dot on the phone.
                fill.color = 0xFF2A3342.toInt()
                c.drawCircle(l + dw[k] - 1.6f * d, tp + dh[k] / 2, 0.9f * d, fill)
            }
        }
    }

    // ---- Lanes: a cartridge, a disc and an arcade board each feed a core block and their own little game ----

    private fun clipScreen(c: Canvas, l: Float, t: Float, r: Float, b: Float, rad: Float, body: () -> Unit) {
        c.save()
        path2.reset()
        rect.set(l, t, r, b)
        path2.addRoundRect(rect, rad, rad, Path.Direction.CW)
        c.clipPath(path2)
        body()
        c.restore()
    }

    /** A 16-bit side scroller: stepped mountains, hills and ground at three speeds, with a jumping hero. */
    private fun parallaxScene(c: Canvas, l: Float, t: Float, r: Float, b: Float, tm: Float) {
        val sw = r - l
        val sh = b - t
        fill.color = 0xFF000000.toInt()
        fill.shader = LinearGradient(0f, t, 0f, b, 0xFF1E3A8A.toInt(), 0xFFFDBA74.toInt(), Shader.TileMode.CLAMP)
        c.drawRect(l, t, r, b, fill)
        fill.shader = null
        val step = sw / 40f
        val layers = floatArrayOf(0.55f, 0.68f, 0.82f)
        val speeds = floatArrayOf(0.05f, 0.12f, 0.3f)
        val colors = intArrayOf(0xFF1D4E89.toInt(), 0xFF0F766E.toInt(), 0xFF15803D.toInt())
        for (k in 0 until 3) {
            fill.color = colors[k]
            var x = 0f
            while (x < sw) {
                val xf = (x / sw + tm * speeds[k]) * (3f + k * 2f) * 2f
                val hh = sh * (1f - layers[k] + (sin(xf) * 0.5f + sin(xf * 2.3f) * 0.25f) * (0.1f - 0.02f * k))
                c.drawRect(l + x, t + sh * layers[k] - (hh - sh * (1f - layers[k])), l + x + step + 0.5f, b, fill)
                x += step
            }
        }
        fill.color = 0xFF86EFAC.toInt()
        c.drawRect(l, t + sh * 0.9f, r, t + sh * 0.93f, fill)
        val hop = abs(sin(tm * 3f))
        val hx = l + sw * 0.3f
        val hy = t + sh * 0.84f - hop * sh * 0.25f
        fill.color = 0xFFF97316.toInt()
        c.drawRect(hx - sh * 0.05f, hy - sh * 0.1f, hx + sh * 0.05f, hy, fill)
        fill.color = 0xFFFFE4B5.toInt()
        c.drawRect(hx - sh * 0.015f, hy - sh * 0.08f, hx + sh * 0.04f, hy - sh * 0.04f, fill)
    }

    /** A tunnel of turning squares rushing towards the viewer. */
    private fun swirlScene(c: Canvas, l: Float, t: Float, r: Float, b: Float, tm: Float) {
        val sw = r - l
        val sh = b - t
        val cx = (l + r) / 2
        val cy = (t + b) / 2
        fill.color = 0xFF04141C.toInt()
        c.drawRect(l, t, r, b, fill)
        glowAt(c, cx, cy, sh * 0.6f, 0xFF22D3EE.toInt(), 0.35f)
        val n = 14
        val shift = (tm * 1.1f) % 1f
        stroke.shader = null
        for (k in 0 until n) {
            val f = (k + shift) / n
            val half = f * f * max(sw, sh) * 0.75f
            c.save()
            c.rotate(tm * 35f + f * 120f, cx, cy)
            stroke.color = withAlpha(mix(0xFF22D3EE.toInt(), 0xFFF59E0B.toInt(), f), 0.15f + 0.85f * f)
            stroke.strokeWidth = (0.5f + 2.5f * f) * d
            c.drawRect(cx - half, cy - half, cx + half, cy + half, stroke)
            c.restore()
        }
    }

    /** A road in perspective with a little car, and a waving chequered flag. */
    private fun raceScene(c: Canvas, l: Float, t: Float, r: Float, b: Float, tm: Float) {
        val sw = r - l
        val sh = b - t
        val hz = t + sh * 0.42f
        fill.color = 0xFF000000.toInt()
        fill.shader = LinearGradient(0f, t, 0f, hz, 0xFF1D4ED8.toInt(), 0xFFFDBA74.toInt(), Shader.TileMode.CLAMP)
        c.drawRect(l, t, r, hz, fill)
        fill.shader = null
        val cx = (l + r) / 2
        // Grass in moving bands.
        val shift = (tm * 1.6f) % 1f
        for (k in 0 until 10) {
            val z0 = (k + shift) / 10f
            val z1 = (k + 1 + shift) / 10f
            val y0 = hz + (b - hz) * z0 * z0
            val y1 = hz + (b - hz) * z1 * z1
            fill.color = if (k % 2 == 0) 0xFF2E9E5B.toInt() else 0xFF23844A.toInt()
            c.drawRect(l, y0, r, min(y1, b), fill)
        }
        // Road.
        val sway = sin(tm * 0.9f) * sw * 0.05f
        path.reset()
        path.moveTo(cx + sway - sw * 0.03f, hz)
        path.lineTo(cx + sway + sw * 0.03f, hz)
        path.lineTo(cx + sw * 0.4f, b)
        path.lineTo(cx - sw * 0.4f, b)
        path.close()
        fill.color = 0xFF3F4552.toInt()
        c.drawPath(path, fill)
        for (k in 0 until 10) {
            if (k % 2 != 0) continue
            val z0 = (k + shift) / 10f
            val z1 = (k + 1 + shift) / 10f
            val y0 = hz + (b - hz) * z0 * z0
            val y1 = min(hz + (b - hz) * z1 * z1, b)
            val x0 = cx + sway * (1f - z0)
            val x1 = cx + sway * (1f - z1)
            fill.color = 0xFFFDE68A.toInt()
            path2.reset()
            path2.moveTo(x0 - sw * 0.006f - sw * 0.01f * z0, y0)
            path2.lineTo(x0 + sw * 0.006f + sw * 0.01f * z0, y0)
            path2.lineTo(x1 + sw * 0.006f + sw * 0.01f * z1, y1)
            path2.lineTo(x1 - sw * 0.006f - sw * 0.01f * z1, y1)
            path2.close()
            c.drawPath(path2, fill)
        }
        // Car.
        val carX = cx + sin(tm * 0.9f + 0.6f) * sw * 0.08f
        val carY = t + sh * 0.86f
        rrect(c, carX - sw * 0.07f, carY - sh * 0.1f, carX + sw * 0.07f, carY, 3 * d, 0xFFEF4444.toInt())
        rrect(c, carX - sw * 0.045f, carY - sh * 0.17f, carX + sw * 0.045f, carY - sh * 0.08f, 3 * d, 0xFFB91C1C.toInt())
        rrect(c, carX - sw * 0.035f, carY - sh * 0.15f, carX + sw * 0.035f, carY - sh * 0.1f, 2 * d, 0xFF9CD8F5.toInt())
        fill.color = 0xFF0B0D12.toInt()
        c.drawRect(carX - sw * 0.08f, carY - sh * 0.04f, carX - sw * 0.06f, carY + sh * 0.01f, fill)
        c.drawRect(carX + sw * 0.06f, carY - sh * 0.04f, carX + sw * 0.08f, carY + sh * 0.01f, fill)
        fill.color = 0xFFFFE08A.toInt()
        c.drawCircle(carX - sw * 0.045f, carY - sh * 0.03f, sh * 0.012f, fill)
        c.drawCircle(carX + sw * 0.045f, carY - sh * 0.03f, sh * 0.012f, fill)
        // Chequered flag.
        val fx = l + sw * 0.76f
        val fy = t + sh * 0.08f
        stroke.shader = null
        stroke.color = 0xFFE5E7EB.toInt()
        stroke.strokeWidth = 1.5f * d
        c.drawLine(fx, fy - sh * 0.02f, fx, fy + sh * 0.3f, stroke)
        val cell = sh * 0.05f
        for (i in 0 until 5) {
            for (j in 0 until 3) {
                val wave = sin(tm * 6f + i * 0.9f) * sh * 0.015f
                fill.color = if ((i + j) % 2 == 0) 0xFFF8FAFC.toInt() else 0xFF111827.toInt()
                c.drawRect(fx + i * cell, fy + j * cell + wave, fx + (i + 1) * cell, fy + (j + 1) * cell + wave, fill)
            }
        }
    }

    /** A cartridge, a disc or an arcade board, centred at [x],[y]; [s] is its half height. */
    private fun laneMedium(c: Canvas, kind: Int, x: Float, y: Float, s: Float, glow: Float, t: Float) {
        glowAt(c, x, y, s * 2.2f, 0xFFFFFFFF.toInt(), 0.12f * glow)
        when (kind) {
            0 -> { // wide cartridge
                rrect(c, x - s * 1.35f, y - s * 0.85f, x + s * 1.35f, y + s * 0.85f, s * 0.15f, 0xFF3B4254.toInt())
                rrect(c, x - s * 1.35f, y - s * 0.85f, x + s * 1.35f, y - s * 0.5f, s * 0.12f, 0xFF272C3A.toInt())
                rrect(c, x - s * 0.95f, y - s * 0.35f, x + s * 0.95f, y + s * 0.3f, s * 0.1f, mix(0xFF1D4E89.toInt(), 0xFF38BDF8.toInt(), glow))
                fill.color = withAlpha(0xFFFFFFFF.toInt(), 0.8f)
                c.drawCircle(x - s * 0.55f, y - s * 0.02f, s * 0.15f, fill)
                rrect(c, x - s * 0.25f, y - s * 0.12f, x + s * 0.7f, y - s * 0.02f, s * 0.04f, 0xCCFFFFFF.toInt())
                rrect(c, x - s * 0.25f, y + s * 0.08f, x + s * 0.5f, y + s * 0.17f, s * 0.04f, 0x88FFFFFF.toInt())
                rrect(c, x - s * 0.8f, y + s * 0.55f, x + s * 0.8f, y + s * 0.8f, s * 0.04f, 0xFFD4A94A.toInt())
            }
            1 -> { // disc
                fill.shader = null
                fill.color = 0xFFCBD5E1.toInt()
                c.drawCircle(x, y, s, fill)
                if (light) {
                    stroke.shader = null
                    stroke.color = 0xFF64748B.toInt()
                    stroke.strokeWidth = 1.2f * d
                    c.drawCircle(x, y, s, stroke)
                }
                rect.set(x - s * 0.82f, y - s * 0.82f, x + s * 0.82f, y + s * 0.82f)
                fill.color = withAlpha(0xFFF59E0B.toInt(), 0.55f)
                c.drawArc(rect, t * 120f, 60f, true, fill)
                c.drawArc(rect, t * 120f + 180f, 60f, true, fill)
                stroke.shader = null
                stroke.color = 0x80FFFFFF.toInt()
                stroke.strokeWidth = 1f * d
                c.drawCircle(x, y, s * 0.6f, stroke)
                fill.color = 0xFF0B1220.toInt()
                c.drawCircle(x, y, s * 0.2f, fill)
            }
            else -> { // arcade board with chips
                rrect(c, x - s * 1.25f, y - s * 0.9f, x + s * 1.25f, y + s * 0.9f, s * 0.1f, 0xFF1F7A4D.toInt())
                outline(c, x - s * 1.25f, y - s * 0.9f, x + s * 1.25f, y + s * 0.9f, s * 0.1f, 0xFF4ADE80.toInt(), 1f * d)
                rrect(c, x - s * 0.95f, y - s * 0.6f, x - s * 0.15f, y + s * 0.05f, s * 0.05f, 0xFF111827.toInt())
                rrect(c, x + s * 0.15f, y - s * 0.65f, x + s * 0.65f, y - s * 0.2f, s * 0.04f, 0xFF111827.toInt())
                rrect(c, x + s * 0.2f, y + s * 0.05f, x + s * 0.9f, y + s * 0.4f, s * 0.04f, 0xFF111827.toInt())
                fill.color = withAlpha(0xFFFACC15.toInt(), 0.5f + 0.5f * glow)
                c.drawCircle(x - s * 0.55f, y - s * 0.28f, s * 0.08f, fill)
                fill.color = 0xFFE5E7EB.toInt()
                for (k in 0 until 4) c.drawRect(x - s * 0.9f + k * s * 0.12f, y + s * 0.3f, x - s * 0.84f + k * s * 0.12f, y + s * 0.5f, fill)
                rrect(c, x - s * 0.9f, y + s * 0.7f, x + s * 0.9f, y + s * 0.85f, s * 0.03f, 0xFFD4A94A.toInt())
            }
        }
    }

    private fun lanes(c: Canvas, w: Float, h: Float, t: Float, accent: Int, second: Int) {
        backdrop(c, w, h, accent)
        val u = h
        val period = 9f
        val p = (t % period) / period
        val seg = p * 3f
        val lane = min(2, floor(seg).toInt())
        val f = seg - lane
        val act = FloatArray(3) { i -> if (i == lane) ease(clamp01(f / 0.2f)) else if (i < lane) 0.3f else 0f }
        val laneY = floatArrayOf(0.22f * u, 0.5f * u, 0.78f * u)
        val mediaX = 0.2f * u
        val coreL = 0.57f * u
        val coreR = 0.79f * u
        val scrL = 1.08f * u
        val scrW = 0.42f * u
        val scrH = 0.22f * u
        // Wires with bits.
        for (i in 0 until 3) {
            val y = laneY[i]
            for (side in 0..1) {
                val x0 = if (side == 0) mediaX + 0.17f * u else coreR + 0.02f * u
                val x1 = if (side == 0) coreL - 0.02f * u else scrL - 0.01f * u
                stroke.shader = null
                stroke.color = withAlpha(accent, 0.15f + 0.35f * act[i])
                stroke.strokeWidth = 1.6f * d
                c.drawLine(x0, y, x1, y, stroke)
                if (act[i] > 0.05f) {
                    for (b in 0 until 3) {
                        val q = (t * 0.8f + b / 3f + side * 0.33f) % 1f
                        fill.shader = null
                        fill.color = ink(act[i])
                        c.drawCircle(lerp(x0, x1, q), y, 2.2f * d, fill)
                    }
                }
            }
        }
        // Core block.
        val load = max(act[0], max(act[1], act[2]))
        glowAt(c, (coreL + coreR) / 2, 0.5f * u, 0.5f * u, accent, 0.15f + 0.3f * load)
        fill.shader = null
        fill.color = if (light) 0xFF8A96A6.toInt() else 0xFFB8C2CC.toInt()
        for (i in 0 until 3) {
            c.drawRect(coreL - 0.02f * u, laneY[i] - 1.4f * d, coreL, laneY[i] + 1.4f * d, fill)
            c.drawRect(coreR, laneY[i] - 1.4f * d, coreR + 0.02f * u, laneY[i] + 1.4f * d, fill)
        }
        rrectGrad(c, coreL, 0.08f * u, coreR, 0.92f * u, 8 * d, 0xFF2A2F3A.toInt(), 0xFF14171E.toInt())
        outline(c, coreL, 0.08f * u, coreR, 0.92f * u, 8 * d, withAlpha(accent, 0.35f + 0.5f * load), 1.4f * d)
        for (i in 0 until 3) {
            val die = 0.07f * u
            val cxd = (coreL + coreR) / 2
            rrect(c, cxd - die, laneY[i] - die, cxd + die, laneY[i] + die, 3 * d, mix(0xFF1C2330.toInt(), accent, 0.2f + 0.7f * act[i]))
            stroke.shader = null
            stroke.color = withAlpha(0xFFFFFFFF.toInt(), 0.25f)
            stroke.strokeWidth = 0.8f * d
            c.drawLine(cxd - die * 0.5f, laneY[i], cxd + die * 0.5f, laneY[i], stroke)
            c.drawLine(cxd, laneY[i] - die * 0.5f, cxd, laneY[i] + die * 0.5f, stroke)
        }
        // Media and screens.
        for (i in 0 until 3) {
            laneMedium(c, i, mediaX, laneY[i], 0.085f * u, act[i], t)
            val sl = scrL
            val st = laneY[i] - scrH / 2
            glowAt(c, sl + scrW / 2, laneY[i], scrW * 0.8f, accent, 0.3f * act[i])
            rrect(c, sl - 3 * d, st - 3 * d, sl + scrW + 3 * d, st + scrH + 3 * d, 7 * d, 0xFF0B0D12.toInt())
            clipScreen(c, sl, st, sl + scrW, st + scrH, 5 * d) {
                when (i) {
                    0 -> parallaxScene(c, sl, st, sl + scrW, st + scrH, t)
                    1 -> swirlScene(c, sl, st, sl + scrW, st + scrH, t)
                    else -> raceScene(c, sl, st, sl + scrW, st + scrH, t)
                }
                fill.shader = null
                fill.color = withAlpha(0xFF05070C.toInt(), 0.75f * (1f - act[i]))
                c.drawRect(sl, st, sl + scrW, st + scrH, fill)
            }
            outline(c, sl - 3 * d, st - 3 * d, sl + scrW + 3 * d, st + scrH + 3 * d, 7 * d, withAlpha(mix(0xFF6B7280.toInt(), accent, act[i]), 0.9f), 1.4f * d)
        }
    }

    // ---- Shelf: cases with coloured spines slide onto a shelf, flip to their covers, a favourite gets a heart ----

    private fun spine(c: Canvas, l: Float, tp: Float, r: Float, b: Float, col: Int, idx: Int) {
        val w = r - l
        rrect(c, l, tp, r, b, w * 0.18f, 0xFF161B27.toInt())
        rrect(c, l, tp, r, tp + (b - tp) * 0.14f, w * 0.18f, col)
        for (k in 0 until 5) {
            val yy = tp + (b - tp) * (0.26f + 0.12f * k)
            val len = w * (0.4f + 0.45f * rnd(idx * 7 + k))
            rrect(c, l + (w - len) / 2, yy, l + (w + len) / 2, yy + (b - tp) * 0.04f, w * 0.05f, withAlpha(col, 0.75f))
        }
        rrect(c, l + w * 0.2f, b - (b - tp) * 0.1f, r - w * 0.2f, b - (b - tp) * 0.05f, w * 0.05f, 0xFFD4A94A.toInt())
    }

    private fun cover(c: Canvas, l: Float, tp: Float, r: Float, b: Float, col: Int, idx: Int) {
        val w = r - l
        val hh = b - tp
        rrect(c, l, tp, r, b, w * 0.06f, 0xFF10151F.toInt())
        rrectGrad(c, l + w * 0.05f, tp + w * 0.05f, r - w * 0.05f, b - w * 0.05f, w * 0.04f, col, mix(col, 0xFF0A0F18.toInt(), 0.7f))
        val cx = (l + r) / 2
        when (idx % 3) {
            0 -> { // sun over hills
                fill.color = withAlpha(0xFFFFFFFF.toInt(), 0.85f)
                c.drawCircle(cx, tp + hh * 0.38f, w * 0.2f, fill)
                path.reset()
                path.moveTo(l + w * 0.05f, b - w * 0.05f)
                path.lineTo(l + w * 0.35f, tp + hh * 0.62f)
                path.lineTo(l + w * 0.6f, b - w * 0.05f)
                path.close()
                fill.color = 0x66000000
                c.drawPath(path, fill)
            }
            1 -> { // star
                star(path, cx, tp + hh * 0.42f, w * 0.27f, w * 0.12f, 5, 0f)
                fill.color = withAlpha(0xFFFFFFFF.toInt(), 0.9f)
                c.drawPath(path, fill)
            }
            else -> { // diagonal stripes
                stroke.shader = null
                stroke.color = withAlpha(0xFFFFFFFF.toInt(), 0.6f)
                stroke.strokeWidth = w * 0.07f
                for (k in 0 until 3) c.drawLine(l + w * 0.2f, tp + hh * (0.3f + 0.13f * k), r - w * 0.2f, tp + hh * (0.2f + 0.13f * k), stroke)
            }
        }
        rrect(c, l + w * 0.15f, b - hh * 0.2f, r - w * 0.15f, b - hh * 0.14f, w * 0.03f, withAlpha(0xFFFFFFFF.toInt(), 0.75f))
        rrect(c, l + w * 0.25f, b - hh * 0.11f, r - w * 0.25f, b - hh * 0.07f, w * 0.03f, withAlpha(0xFFFFFFFF.toInt(), 0.4f))
    }

    private fun shelf(c: Canvas, w: Float, h: Float, t: Float, accent: Int) {
        backdrop(c, w, h, accent)
        val u = h
        val period = 8f
        val p = (t % period) / period
        val cols = 7
        val rows = 2
        val cellW = 0.21f * u
        val cellH = 0.4f * u
        val gx = (w - cols * cellW) / 2
        val gy = 0.1f * u
        val caseH = 0.33f * u
        val coverW = 0.18f * u
        val spineW = 0.065f * u
        val leave = ease(clamp01((p - 0.95f) / 0.05f))
        val favIdx = 10
        for (r in 0 until rows) {
            val yb = gy + (r + 1) * cellH
            rrect(c, gx - 0.02f * u, yb, gx + cols * cellW + 0.02f * u, yb + 0.03f * u, 0.01f * u, 0xFF1B2230.toInt())
            rrect(c, gx - 0.02f * u, yb, gx + cols * cellW + 0.02f * u, yb + 0.007f * u, 0.005f * u, withAlpha(accent, 0.4f))
        }
        for (idx in 0 until cols * rows) {
            val r = idx / cols
            val cc = idx % cols
            val start = 0.03f + idx * 0.025f
            val arrive = ease(clamp01((p - start) / 0.12f))
            val flipStart = 0.42f + cc * 0.025f + r * 0.08f
            val flip = ease(clamp01((p - flipStart) / 0.12f)) * (1f - ease(clamp01((p - 0.86f - cc * 0.01f) / 0.08f)))
            val vis = arrive * (1f - leave)
            if (vis <= 0.01f) continue
            val xc = gx + cc * cellW + cellW / 2 + (1f - arrive) * 1.1f * u
            val yb = gy + (r + 1) * cellH
            val isFav = idx == favIdx
            val lf = if (isFav) ease(clamp01((p - 0.62f) / 0.08f)) * (1f - ease(clamp01((p - 0.82f) / 0.06f))) else 0f
            val wd = (lerp(spineW, coverW, flip) * (0.6f + 0.4f * abs(2f * flip - 1f))) * (1f + 0.12f * lf)
            val top = yb - caseH * (1f + 0.12f * lf) - lf * 0.04f * u
            val bot = yb - lf * 0.04f * u
            val col = coverColors[(idx * 3 + 2) % 8]
            if (isFav) glowAt(c, xc, (top + bot) / 2, 0.22f * u, accent, 0.5f * lf)
            c.save()
            c.translate(0f, 0f)
            if (flip < 0.5f) spine(c, xc - wd / 2, top, xc + wd / 2, bot, col, idx) else cover(c, xc - wd / 2, top, xc + wd / 2, bot, col, idx)
            c.restore()
            if (isFav && lf > 0f) {
                val pop = clamp01((p - 0.66f) / 0.1f)
                val hs = 0.03f * u * ease(pop) * (1f + 0.25f * sin(pop * PI.toFloat())) * (1f - leave)
                heart(c, xc + coverW * 0.45f, top + 0.01f * u, hs, 0xFFF43F5E.toInt())
            }
        }
    }

    // ---- small drawing helpers ----

    private fun rrect(c: Canvas, l: Float, t: Float, r: Float, b: Float, rad: Float, color: Int) {
        rect.set(l, t, r, b)
        fill.shader = null
        fill.color = color
        c.drawRoundRect(rect, rad, rad, fill)
    }

    private fun rrectGrad(c: Canvas, l: Float, t: Float, r: Float, b: Float, rad: Float, top: Int, bottom: Int) {
        rect.set(l, t, r, b)
        fill.color = 0xFF000000.toInt()
        fill.shader = LinearGradient(0f, t, 0f, b, top, bottom, Shader.TileMode.CLAMP)
        c.drawRoundRect(rect, rad, rad, fill)
        fill.shader = null
    }

    private fun outline(c: Canvas, l: Float, t: Float, r: Float, b: Float, rad: Float, color: Int, width: Float) {
        rect.set(l, t, r, b)
        stroke.shader = null
        stroke.color = color
        stroke.strokeWidth = width
        c.drawRoundRect(rect, rad, rad, stroke)
    }

    private fun glowAt(c: Canvas, x: Float, y: Float, r: Float, color: Int, alpha: Float) {
        if (r <= 0f || alpha <= 0f) return
        fill.color = 0xFF000000.toInt()
        fill.shader = RadialGradient(x, y, r, withAlpha(color, alpha), 0, Shader.TileMode.CLAMP)
        c.drawCircle(x, y, r, fill)
        fill.shader = null
    }

    private fun rnd(i: Int): Float {
        val x = sin(i * 12.9898f + 4.1f) * 43758.547f
        return x - floor(x)
    }

    private fun lerp(a: Float, b: Float, f: Float) = a + (b - a) * f

    private fun clamp01(x: Float) = x.coerceIn(0f, 1f)

    /** A point at [q] (0..1) along a polyline given as x,y pairs, measured by length. */
    private fun pointOn(tr: FloatArray, q: Float): FloatArray {
        var total = 0f
        var j = 2
        while (j < tr.size) { total += kotlin.math.hypot(tr[j] - tr[j - 2], tr[j + 1] - tr[j - 1]); j += 2 }
        var left = q.coerceIn(0f, 1f) * total
        j = 2
        while (j < tr.size) {
            val seg = kotlin.math.hypot(tr[j] - tr[j - 2], tr[j + 1] - tr[j - 1])
            if (left <= seg || j == tr.size - 2) {
                val f = if (seg > 0f) (left / seg).coerceIn(0f, 1f) else 0f
                return floatArrayOf(tr[j - 2] + (tr[j] - tr[j - 2]) * f, tr[j - 1] + (tr[j + 1] - tr[j - 1]) * f)
            }
            left -= seg
            j += 2
        }
        return floatArrayOf(tr[tr.size - 2], tr[tr.size - 1])
    }

    private fun heart(c: Canvas, x: Float, y: Float, s: Float, color: Int) {
        path.reset()
        path.moveTo(x, y + s * 0.9f)
        path.cubicTo(x - s * 1.4f, y - s * 0.1f, x - s * 0.6f, y - s * 1.1f, x, y - s * 0.35f)
        path.cubicTo(x + s * 0.6f, y - s * 1.1f, x + s * 1.4f, y - s * 0.1f, x, y + s * 0.9f)
        path.close()
        fill.shader = null
        fill.color = color
        c.drawPath(path, fill)
        stroke.shader = null
        stroke.color = 0xFFFFFFFF.toInt()
        stroke.strokeWidth = 1.4f * d
        c.drawPath(path, stroke)
    }

    private val coverColors = intArrayOf(
        0xFFF97316.toInt(), 0xFF22D3EE.toInt(), 0xFFA3E635.toInt(), 0xFFF43F5E.toInt(),
        0xFFFACC15.toInt(), 0xFF38BDF8.toInt(), 0xFF2DD4BF.toInt(), 0xFFEF4444.toInt()
    )
    // ---- Pro: a golden star with turning rays, a shine sweeping over it and sparkles in orbit ----

    private fun pro(c: Canvas, w: Float, h: Float, t: Float, accent: Int) {
        backdrop(c, w, h, accent)
        val cx = w / 2
        val cy = h / 2
        val gold = 0xFFFFC94A.toInt()
        // Rays.
        c.save()
        c.rotate(t * 12f, cx, cy)
        fill.color = if (light) withAlpha(0xFFF59E0B.toInt(), 0.14f) else withAlpha(gold, 0.08f)
        val rayLen = max(w, h)
        for (k in 0 until 12) {
            val a = k * (PI.toFloat() / 6)
            path.reset()
            path.moveTo(cx, cy)
            path.lineTo(cx + cos(a - 0.11f) * rayLen, cy + sin(a - 0.11f) * rayLen)
            path.lineTo(cx + cos(a + 0.11f) * rayLen, cy + sin(a + 0.11f) * rayLen)
            path.close()
            c.drawPath(path, fill)
        }
        c.restore()
        fill.color = 0xFF000000.toInt()
        fill.shader = RadialGradient(cx, cy, h * 0.5f, withAlpha(gold, 0.35f), 0, Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, h * 0.5f, fill)
        fill.shader = null
        // Star.
        val pulse = 1f + 0.04f * sin(t * 2.4f)
        val r = h * 0.3f * pulse
        star(path, cx, cy, r, r * 0.46f, 5, 0f)
        fill.color = 0xFF000000.toInt()
        fill.shader = LinearGradient(cx, cy - r, cx, cy + r, 0xFFFFE08A.toInt(), 0xFFF59E0B.toInt(), Shader.TileMode.CLAMP)
        c.drawPath(path, fill)
        fill.shader = null
        stroke.color = if (light) 0xFFD97706.toInt() else 0xFFFFF3C4.toInt()
        stroke.strokeWidth = 2f * d
        c.drawPath(path, stroke)
        // Shine.
        c.save()
        c.clipPath(path)
        val sweep = ((t * 0.45f) % 1.6f) - 0.3f
        val bx = cx - r * 1.4f + sweep * r * 2.8f
        fill.color = 0xFF000000.toInt()
        fill.shader = LinearGradient(bx - r * 0.3f, 0f, bx + r * 0.3f, 0f, intArrayOf(0, 0xB3FFFFFF.toInt(), 0), null, Shader.TileMode.CLAMP)
        c.save()
        c.skew(-0.35f, 0f)
        c.drawRect(bx - r * 0.3f + cy * 0.35f, cy - r, bx + r * 0.3f + cy * 0.35f, cy + r, fill)
        c.restore()
        fill.shader = null
        c.restore()
        // Orbiting sparkles.
        for (k in 0 until 7) {
            val a = t * 0.7f + k * (2 * PI.toFloat() / 7)
            val ox = cx + cos(a) * w * 0.36f
            val oy = cy + sin(a) * h * 0.36f
            val tw = 0.5f + 0.5f * sin(t * 3f + k * 1.3f)
            sparkle(c, ox, oy, (2.5f + 3.5f * tw) * d, withAlpha(if (k % 2 == 0) gold else 0xFFFFFFFF.toInt(), 0.5f + 0.5f * tw))
        }
    }

    private fun ease(x: Float) = x * x * (3f - 2f * x)

    private fun withAlpha(color: Int, alpha: Float): Int =
        (((color ushr 24) * alpha.coerceIn(0f, 1f)).toInt() shl 24) or (color and 0xFFFFFF)

    private fun mix(a: Int, b: Int, f: Float): Int {
        fun ch(s: Int) = (((a shr s) and 0xFF) * (1f - f) + ((b shr s) and 0xFF) * f).toInt() shl s
        return (0xFF shl 24) or ch(16) or ch(8) or ch(0)
    }
}
