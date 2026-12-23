package com.sbro.emucoreh.ui.common

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Rect
import android.view.MotionEvent
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.ScaleFactor
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sbro.emucoreh.R
import com.sbro.emucoreh.data.AppPreferences
import com.sbro.emucoreh.data.TouchControlPressEffect
import com.sbro.emucoreh.data.TouchControlVisualStyle
import com.sbro.emucoreh.data.store.StoreControlSkins
import kotlin.math.hypot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt
import com.sbro.emucoreh.ui.theme.neon.neonShape

private val OverlaySelectedStroke = Color(0xFF7CC8FF).copy(alpha = 0.88f)
private val OverlayPreviewStroke = Color.White.copy(alpha = 0.18f)

@Composable
private fun animatedPressScale(
    pressed: Boolean,
    effect: TouchControlPressEffect,
    growScale: Float,
    label: String
): State<Float> {
    val target = if (!pressed) {
        1f
    } else {
        when (effect) {
            TouchControlPressEffect.GROW -> growScale.coerceAtLeast(1f)
            TouchControlPressEffect.SHRINK -> 0.88f
            TouchControlPressEffect.SPRING -> 1.16f
            TouchControlPressEffect.GLOW -> 1.06f
        }
    }
    return animateFloatAsState(
        targetValue = target,
        animationSpec = if (effect == TouchControlPressEffect.SPRING) {
            spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMedium
            )
        } else {
            tween(durationMillis = if (effect == TouchControlPressEffect.SHRINK) 70 else 90)
        },
        label = label
    )
}

enum class OverlayDpadDirection {
    Up,
    Down,
    Left,
    Right
}

// Shared between the runtime renderer and the layout editor so arrow hit visuals and
// drag clamping always agree on the same in-cluster arrow footprint.
internal const val OverlayDpadClusterArrowScale = 0.36f

@DrawableRes
fun overlayDrawableForControl(controlId: String): Int? = when (controlId) {
    // Dreamcast face buttons. The PlayStation names are kept for layouts saved
    // by older versions of the app.
    "a" -> R.drawable.ic_controller_a_button
    "b" -> R.drawable.ic_controller_b_button
    "x" -> R.drawable.ic_controller_x_button
    "y" -> R.drawable.ic_controller_y_button
    "triangle" -> R.drawable.ic_controller_triangle_button
    "cross" -> R.drawable.ic_controller_cross_button
    "square" -> R.drawable.ic_controller_square_button
    "circle" -> R.drawable.ic_controller_circle_button
    "dpad_up" -> R.drawable.ic_controller_up_button
    "dpad_down" -> R.drawable.ic_controller_down_button
    "dpad_left" -> R.drawable.ic_controller_left_button
    "dpad_right" -> R.drawable.ic_controller_right_button
    "l1" -> R.drawable.ic_controller_l1_button
    "l2" -> R.drawable.ic_controller_l2_button
    "r1" -> R.drawable.ic_controller_r1_button
    "r2" -> R.drawable.ic_controller_r2_button
    "select" -> R.drawable.ic_controller_select_button
    "start" -> R.drawable.ic_controller_start_button
    "l3" -> R.drawable.ic_controller_l3_button
    "r3" -> R.drawable.ic_controller_r3_button
    // Arcade service switches. They stay hidden until the user enables them in
    // the controls editor.
    "coin" -> R.drawable.ic_controller_select_button
    "test" -> R.drawable.ic_controller_l3_button
    "service" -> R.drawable.ic_controller_r3_button
    "gun_trigger" -> R.drawable.ic_controller_gun_trigger_button
    "gun_pedal" -> R.drawable.ic_controller_gun_pedal_button
    "gun_reload" -> R.drawable.ic_controller_gun_reload_button
    "gun_recalibrate" -> R.drawable.ic_controller_gun_recalibrate_button
    "left_input_toggle" -> R.drawable.ic_controller_analog_button
    "pressure" -> R.drawable.ic_controller_pressure_modifier
    else -> null
}

/**
 * Decoded Store skin art for the overlay. Built once off the main thread; drawing only reads it.
 */
@Immutable
class ControlSkinBitmaps(
    val images: Map<String, ImageBitmap>,
    val pressed: Map<String, ImageBitmap>,
    val opacity: Float,
    val tintFilter: ColorFilter?,
    val pressEffect: TouchControlPressEffect?,
    /** Label ink per blank part ("cross", "l1", ...), from the skin's own symbol colours. */
    val labelColors: Map<String, Color> = emptyMap()
)

/** The applied skin, or that it is not known yet: until [loaded] nothing should be drawn, not the built-in art. */
@Immutable
class AppliedControlSkin(val loaded: Boolean, val bitmaps: ControlSkinBitmaps?)

private val ControlSkinLoading = AppliedControlSkin(loaded = false, bitmaps = null)

/** Applied skin for the emulation overlay; null (default) keeps the built-in style art. */
val LocalControlSkin = staticCompositionLocalOf<ControlSkinBitmaps?> { null }

private val SkinControlIds = listOf(
    "dpad_up", "dpad_down", "dpad_left", "dpad_right", "select", "start", "left_input_toggle"
)

private const val SkinBlankPrefix = "blank_"

/** Store skin art shared across consoles, plus Select/Start when no console label is needed. */
private val drawableControlIds: Map<Int, String> by lazy {
    SkinControlIds.mapNotNull { id -> overlayDrawableForControl(id)?.let { it to id } }.toMap()
}

/** How far the thumb at full tilt reaches past the touch area, as a part of the stick's size, with some to spare. */
private const val STICK_LAYER_ROOM = 0.3f
/** The same for a floating stick, whose centre can be at the very edge of the touch area. */
private const val STICK_FLOATING_LAYER_ROOM = 0.8f

/** How far a pressed arrow of the D-pad can grow past the cluster's edge, as a part of the arrow's size, with some to spare. */
private const val DPAD_LAYER_ROOM = 0.25f

/** Lets what follows be larger by [room] on every side without taking more space in the layout. */
private fun Modifier.outset(room: Dp): Modifier = layout { measurable, constraints ->
    val extra = room.roundToPx()
    val width = constraints.maxWidth
    val height = constraints.maxHeight
    val placeable = measurable.measure(Constraints.fixed(width + extra * 2, height + extra * 2))
    layout(width, height) { placeable.place(-extra, -extra) }
}

/**
 * Store skins are drawn for a PlayStation pad. Every other button uses the skin's label-free art of the
 * PlayStation button at the same spot (A at the bottom = cross, B on the right = circle, X on the left = square,
 * Y on top = triangle) and this app draws the Sega label on it (1/2, B/C, Mode, Coin, Service...).
 */
private val blankSkinParts: Map<Int, Pair<String, String>> = mapOf(
    R.drawable.ic_controller_a_button to ("cross" to "A"),
    R.drawable.ic_controller_b_button to ("circle" to "B"),
    R.drawable.ic_controller_x_button to ("square" to "X"),
    R.drawable.ic_controller_y_button to ("triangle" to "Y"),
    R.drawable.ic_controller_cross_button to ("cross" to "A"),
    R.drawable.ic_controller_circle_button to ("circle" to "B"),
    R.drawable.ic_controller_square_button to ("square" to "X"),
    R.drawable.ic_controller_triangle_button to ("triangle" to "Y"),
    R.drawable.ic_controller_l1_button to ("l1" to "L"),
    R.drawable.ic_controller_l2_button to ("l2" to "L2"),
    R.drawable.ic_controller_r1_button to ("r1" to "R"),
    R.drawable.ic_controller_r2_button to ("r2" to "R2"),
    R.drawable.ic_controller_l3_button to ("l3" to "L3"),
    R.drawable.ic_controller_r3_button to ("r3" to "R3"),
    R.drawable.ic_controller_select_button to ("select" to "SELECT"),
    R.drawable.ic_controller_start_button to ("start" to "START")
)

/** A shoulder button placed in a square slot takes round face art instead of a squashed pill. */
private val roundPartForShoulder = mapOf("l1" to "square", "r1" to "circle", "l2" to "triangle", "r2" to "cross")

/** Which skin image a button shows and, on blank art, the label drawn over it. */
private class SkinArt(val id: String, val label: String?, val labelColor: Color)

private fun ControlSkinBitmaps.artFor(
    @DrawableRes drawableRes: Int,
    labelOverride: String?,
    wide: Boolean
): SkinArt? {
    val direct = drawableControlIds[drawableRes]
    if (direct != null && images[direct] != null &&
        (labelOverride == null || direct.startsWith("dpad_"))
    ) {
        return SkinArt(direct, null, Color.Unspecified)
    }
    val (naturalPart, label) = blankSkinParts[drawableRes] ?: return null
    val part = if (wide) naturalPart else roundPartForShoulder[naturalPart] ?: naturalPart
    val id = SkinBlankPrefix + part
    if (images[id] == null) return null
    return SkinArt(id, labelOverride ?: label, labelColors[part] ?: Color.White)
}

private fun decodeSkinBitmap(file: java.io.File, targetPx: Int): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    val minSide = minOf(bounds.outWidth, bounds.outHeight)
    if (minSide <= 0) return@runCatching null
    var sample = 1
    while (minSide / (sample * 2) >= targetPx) sample *= 2
    BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.ARGB_8888
    })
}.getOrNull()

private fun skinArtworkBounds(bitmap: Bitmap): Rect {
    val bounds = Rect()
    val faintBounds = Rect()
    val row = IntArray(bitmap.width)
    for (y in 0 until bitmap.height) {
        bitmap.getPixels(row, 0, row.size, 0, y, row.size, 1)
        for (x in row.indices) {
            val alpha = row[x] ushr 24
            // A barely visible shadow or resampling fringe must not size the button.
            if (alpha >= 16) {
                bounds.union(x, y, x + 1, y + 1)
            } else if (alpha != 0) {
                faintBounds.union(x, y, x + 1, y + 1)
            }
        }
    }
    return if (bounds.isEmpty) faintBounds else bounds
}

internal fun fitSkinToReference(
    source: Size,
    destination: Size,
    reference: Size,
    visibleFraction: ScaleFactor,
    referenceScale: ContentScale
): ScaleFactor {
    val scale = referenceScale.computeScaleFactor(reference, destination)
    val viewport = Size(
        minOf(destination.width, reference.width * scale.scaleX),
        minOf(destination.height, reference.height * scale.scaleY)
    )
    // A round skin button can replace a narrow arrow. Match the larger visible dimension
    // without distorting the shape or exceeding the standard button's viewport.
    val extent = maxOf(viewport.width * visibleFraction.scaleX, viewport.height * visibleFraction.scaleY)
    val fit = ContentScale.Fit.computeScaleFactor(source, viewport).scaleX
    val artworkScale = minOf(fit, extent / maxOf(source.width, source.height))
    return ScaleFactor(artworkScale, artworkScale)
}

private fun referenceArtworkScale(
    context: Context,
    @DrawableRes drawableRes: Int,
    referenceScale: ContentScale
): ContentScale {
    val drawable = context.getDrawable(drawableRes) ?: return ContentScale.Fit
    val width = drawable.intrinsicWidth
    val height = drawable.intrinsicHeight
    if (width <= 0 || height <= 0) return ContentScale.Fit
    val reference = Size(width.toFloat(), height.toFloat())
    val rasterScale = 128f / maxOf(width, height)
    val rasterWidth = (width * rasterScale).roundToInt().coerceAtLeast(1)
    val rasterHeight = (height * rasterScale).roundToInt().coerceAtLeast(1)
    val bitmap = Bitmap.createBitmap(rasterWidth, rasterHeight, Bitmap.Config.ARGB_8888)
    drawable.setBounds(0, 0, rasterWidth, rasterHeight)
    drawable.draw(AndroidCanvas(bitmap))
    val bounds = skinArtworkBounds(bitmap)
    bitmap.recycle()
    if (bounds.isEmpty) return ContentScale.Fit
    val visibleFraction = ScaleFactor(bounds.width() / rasterWidth.toFloat(), bounds.height() / rasterHeight.toFloat())
    return object : ContentScale {
        override fun computeScaleFactor(srcSize: Size, dstSize: Size): ScaleFactor =
            fitSkinToReference(srcSize, dstSize, reference, visibleFraction, referenceScale)
    }
}

@Composable
private fun rememberSkinArtworkScale(
    @DrawableRes drawableRes: Int,
    referenceScale: ContentScale = ContentScale.Fit
): ContentScale {
    val context = LocalContext.current
    return remember(context, drawableRes, referenceScale) {
        referenceArtworkScale(context, drawableRes, referenceScale)
    }
}

/** Trim transparent margins and keep the same framing for the two press states. */
internal fun fitSkinArtwork(normal: Bitmap, pressed: Bitmap?): Pair<Bitmap, Bitmap?> {
    fun crop(bitmap: Bitmap, bounds: Rect): Bitmap =
        if (bounds.isEmpty) bitmap
        else Bitmap.createBitmap(bitmap, bounds.left, bounds.top, bounds.width(), bounds.height())

    val normalBounds = skinArtworkBounds(normal)
    val pressedArtwork = pressed?.let { bitmap ->
        val bounds = skinArtworkBounds(bitmap)
        if (normal.width == bitmap.width && normal.height == bitmap.height) {
            normalBounds.union(bounds)
            crop(bitmap, normalBounds)
        } else {
            crop(bitmap, bounds)
        }
    }
    return crop(normal, normalBounds) to pressedArtwork
}

/**
 * Loads the applied Store controls skin once per pack id (and density) off the main thread. Call it
 * where it stays in composition: whoever leaves and comes back loads the skin again.
 */
@Composable
fun rememberAppliedControlSkin(): AppliedControlSkin {
    val context = LocalContext.current.applicationContext
    val density = LocalDensity.current.density
    val skin by produceState(ControlSkinLoading, context, density) {
        AppPreferences(context).touchControlSkinPack.collectLatest { id ->
            value = AppliedControlSkin(loaded = true, bitmaps = id?.let { loadControlSkin(context, it, density) })
        }
    }
    return skin
}

private suspend fun loadControlSkin(context: Context, packId: String, density: Float): ControlSkinBitmaps? =
    withContext(Dispatchers.IO) {
        val pack = StoreControlSkins.load(context, packId) ?: return@withContext null
        val controlPx = (200f * density).roundToInt().coerceIn(64, 512)
        val analogPx = (320f * density).roundToInt().coerceIn(64, 512)
        // Each control on its own thread: one after another the pictures take about half a second.
        val controls = (pack.images.keys + pack.pressed.keys).mapNotNull { controlId ->
            val isAnalog = controlId == "analog_base" || controlId == "analog_stick"
            if (!isAnalog && controlId !in SkinControlIds && !controlId.startsWith(SkinBlankPrefix)) return@mapNotNull null
            val targetPx = if (isAnalog) analogPx else controlPx
            async(Dispatchers.Default) {
                val normal = pack.images[controlId]?.let { decodeSkinBitmap(it, targetPx) }
                val pressed = pack.pressed[controlId]?.let { decodeSkinBitmap(it, targetPx) }
                val art: Pair<Bitmap?, Bitmap?> = when {
                    normal != null -> fitSkinArtwork(normal, pressed)
                    pressed != null -> null to fitSkinArtwork(pressed, null).first
                    else -> null to null
                }
                Triple(controlId, art.first?.asImageBitmap(), art.second?.asImageBitmap())
            }
        }.awaitAll()
        val images = HashMap<String, ImageBitmap>()
        val pressedImages = HashMap<String, ImageBitmap>()
        for ((controlId, normal, pressed) in controls) {
            if (normal != null) images[controlId] = normal
            if (pressed != null) pressedImages[controlId] = pressed
        }
        if (images.isEmpty()) return@withContext null
        ControlSkinBitmaps(
            images = images,
            pressed = pressedImages,
            opacity = pack.opacity,
            tintFilter = pack.tint?.let { ColorFilter.tint(Color(it), BlendMode.Modulate) },
            pressEffect = pack.pressEffect,
            labelColors = pack.labelColors.mapValues { (_, argb) -> Color(argb) }
        )
    }

@Composable
fun VectorOverlayButton(
    @DrawableRes drawableRes: Int,
    width: Dp,
    height: Dp,
    modifier: Modifier = Modifier,
    shape: Shape = neonShape(10.dp),
    contentScale: ContentScale = ContentScale.Fit,
    alpha: Float = 1f,
    selected: Boolean = false,
    pressed: Boolean = false,
    interactive: Boolean = true,
    pressedScale: Float = 1.3f,
    visualStyle: TouchControlVisualStyle = TouchControlVisualStyle.CLASSIC,
    pressEffect: TouchControlPressEffect = TouchControlPressEffect.GROW,
    onClick: (() -> Unit)? = null,
    onPressChange: ((Boolean) -> Unit)? = null,
    labelOverride: String? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val isActivelyPressed = pressed || (interactive && isPressed)
    val skin = LocalControlSkin.current
    val skinArt = skin?.artFor(drawableRes, labelOverride, wide = width > height * 1.2f)
    val skinControlId = skinArt?.id
    val skinImage = skinControlId?.let { skin.images.get(it) }
    val skinPressedImage = skinControlId?.let { skin.pressed.get(it) }
    val skinShown = if (isActivelyPressed && skinPressedImage != null) skinPressedImage else skinImage
    val effectivePressEffect = if (skinImage != null) skin.pressEffect ?: pressEffect else pressEffect
    val scale = animatedPressScale(
        pressed = isActivelyPressed && !(skinImage != null && skinPressedImage != null),
        effect = effectivePressEffect,
        growScale = pressedScale,
        label = "vector_overlay_button_scale"
    )
    val glowProgress by animateFloatAsState(
        targetValue = if (isActivelyPressed && effectivePressEffect == TouchControlPressEffect.GLOW &&
            !(skinImage != null && skinPressedImage != null)
        ) 1f else 0f,
        animationSpec = tween(durationMillis = 110),
        label = "vector_overlay_button_glow"
    )

    LaunchedEffect(isPressed, onPressChange) {
        onPressChange?.invoke(interactive && isPressed)
    }

    val clickableModifier = if (interactive && (onPressChange != null || onClick != null)) {
        Modifier.clickable(
            interactionSource = interactionSource,
            indication = null
        ) {
            onClick?.invoke()
        }
    } else if (onClick != null) {
        Modifier.clickable(onClick = onClick)
    } else {
        Modifier
    }

    val isFaceButton = drawableRes == R.drawable.ic_controller_triangle_button ||
        drawableRes == R.drawable.ic_controller_cross_button ||
        drawableRes == R.drawable.ic_controller_square_button ||
        drawableRes == R.drawable.ic_controller_circle_button ||
        drawableRes == R.drawable.ic_controller_a_button ||
        drawableRes == R.drawable.ic_controller_b_button ||
        drawableRes == R.drawable.ic_controller_x_button ||
        drawableRes == R.drawable.ic_controller_y_button
    val isShoulderButton = drawableRes == R.drawable.ic_controller_l1_button ||
        drawableRes == R.drawable.ic_controller_l2_button ||
        drawableRes == R.drawable.ic_controller_r1_button ||
        drawableRes == R.drawable.ic_controller_r2_button
    val isDirectionalButton = drawableRes == R.drawable.ic_controller_up_button ||
        drawableRes == R.drawable.ic_controller_down_button ||
        drawableRes == R.drawable.ic_controller_left_button ||
        drawableRes == R.drawable.ic_controller_right_button
    val isGunButton = drawableRes == R.drawable.ic_controller_gun_trigger_button ||
        drawableRes == R.drawable.ic_controller_gun_pedal_button ||
        drawableRes == R.drawable.ic_controller_gun_reload_button ||
        drawableRes == R.drawable.ic_controller_gun_recalibrate_button
    val styleShape = if (skinImage != null) RectangleShape else when (visualStyle) {
        TouchControlVisualStyle.CLASSIC -> shape
        TouchControlVisualStyle.LEGACY -> if (isFaceButton) CircleShape else RoundedCornerShape(if (isShoulderButton) 16.dp else 12.dp)
        TouchControlVisualStyle.MODERN -> if (isFaceButton) RoundedCornerShape(32) else RoundedCornerShape(if (isShoulderButton) 10.dp else 8.dp)
        TouchControlVisualStyle.ARCADE -> if (isFaceButton || isDirectionalButton) CircleShape else RoundedCornerShape(if (isShoulderButton) 18.dp else 12.dp)
        TouchControlVisualStyle.MINIMAL -> if (isFaceButton || isDirectionalButton) CircleShape else RoundedCornerShape(if (isShoulderButton) 8.dp else 6.dp)
    }
    val styleBrush = if (skinImage != null) null else when (visualStyle) {
        TouchControlVisualStyle.CLASSIC -> null
        TouchControlVisualStyle.LEGACY -> Brush.verticalGradient(
            listOf(
                Color(0xFF626A77).copy(alpha = if (isActivelyPressed) 0.78f else 0.88f),
                Color(0xFF171A21).copy(alpha = 0.94f)
            )
        )
        TouchControlVisualStyle.MODERN -> Brush.linearGradient(
            listOf(
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (isActivelyPressed) 0.92f else 0.76f),
                Color(0xFF090D16).copy(alpha = 0.92f)
            )
        )
        TouchControlVisualStyle.ARCADE -> Brush.radialGradient(
            listOf(
                Color(0xFFFFD166).copy(alpha = if (isActivelyPressed) 0.96f else 0.84f),
                Color(0xFFD94C78).copy(alpha = 0.92f),
                Color(0xFF281126).copy(alpha = 0.98f)
            )
        )
        TouchControlVisualStyle.MINIMAL -> Brush.verticalGradient(
            listOf(
                MaterialTheme.colorScheme.surface.copy(alpha = if (isActivelyPressed) 0.5f else 0.28f),
                MaterialTheme.colorScheme.surface.copy(alpha = 0.12f)
            )
        )
    }
    val styleBorder = if (skinImage != null) null else when (visualStyle) {
        TouchControlVisualStyle.CLASSIC -> null
        TouchControlVisualStyle.LEGACY -> Color.White.copy(alpha = if (isActivelyPressed) 0.48f else 0.34f)
        TouchControlVisualStyle.MODERN -> MaterialTheme.colorScheme.primary.copy(alpha = if (isActivelyPressed) 0.96f else 0.72f)
        TouchControlVisualStyle.ARCADE -> Color(0xFFFFE29A).copy(alpha = if (isActivelyPressed) 1f else 0.9f)
        TouchControlVisualStyle.MINIMAL -> MaterialTheme.colorScheme.onSurface.copy(alpha = if (isActivelyPressed) 0.88f else 0.52f)
    }

    Box(
        modifier = modifier
            .size(width = width, height = height)
            .graphicsLayer {
                scaleX = scale.value
                scaleY = scale.value
                this.alpha = if (skinImage != null) alpha * skin.opacity else alpha
            }
            .clip(styleShape)
            .then(styleBrush?.let { Modifier.background(it, styleShape) } ?: Modifier)
            .then(
                styleBorder?.let {
                    Modifier.border(
                        when (visualStyle) {
                            TouchControlVisualStyle.ARCADE -> 2.dp
                            TouchControlVisualStyle.MODERN -> 1.5.dp
                            else -> 1.dp
                        },
                        it,
                        styleShape
                    )
                } ?: Modifier
            )
            .then(
                if (glowProgress > 0.01f) {
                    Modifier.border(
                        width = (1.5f + glowProgress).dp,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f + (glowProgress * 0.6f)),
                        shape = styleShape
                    )
                } else {
                    Modifier
                }
            )
            .then(
                if (selected) {
                    Modifier.border(1.5.dp, OverlaySelectedStroke, styleShape)
                } else if (alpha < 0.65f) {
                    Modifier.border(1.dp, OverlayPreviewStroke.copy(alpha = 0.35f), styleShape)
                } else {
                    Modifier
                }
            )
            .then(clickableModifier),
        contentAlignment = Alignment.Center
    ) {
        when (if (skinImage != null) null else visualStyle) {
            TouchControlVisualStyle.LEGACY -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(3.dp)
                    .border(0.75.dp, Color.White.copy(alpha = 0.13f), styleShape)
            )
            TouchControlVisualStyle.MODERN -> {
                val accent = MaterialTheme.colorScheme.primary.copy(alpha = if (isActivelyPressed) 0.95f else 0.55f)
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val inset = size.minDimension * 0.14f
                    val segment = size.minDimension * 0.18f
                    val stroke = size.minDimension * 0.025f
                    drawLine(accent, Offset(inset, inset), Offset(inset + segment, inset), stroke)
                    drawLine(accent, Offset(inset, inset), Offset(inset, inset + segment), stroke)
                    drawLine(accent, Offset(size.width - inset, size.height - inset), Offset(size.width - inset - segment, size.height - inset), stroke)
                    drawLine(accent, Offset(size.width - inset, size.height - inset), Offset(size.width - inset, size.height - inset - segment), stroke)
                }
            }
            TouchControlVisualStyle.ARCADE -> Canvas(modifier = Modifier.fillMaxSize()) {
                val inset = size.minDimension * 0.12f
                drawArc(
                    color = Color.White.copy(alpha = if (isActivelyPressed) 0.42f else 0.28f),
                    startAngle = 205f,
                    sweepAngle = 130f,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = androidx.compose.ui.geometry.Size(size.width - inset * 2f, size.height - inset * 2f),
                    style = Stroke(width = size.minDimension * 0.045f, cap = StrokeCap.Round)
                )
            }
            else -> Unit
        }
        if (skinShown != null) {
            val artworkPadding = if (labelOverride != null) minOf(width, height) * 0.025f else 0.dp
            Image(
                bitmap = skinShown,
                contentDescription = null,
                modifier = Modifier.fillMaxSize().padding(artworkPadding),
                contentScale = if (labelOverride != null) ContentScale.Fit else rememberSkinArtworkScale(drawableRes, contentScale),
                colorFilter = skin?.tintFilter,
                filterQuality = FilterQuality.Medium
            )
            val skinLabel = skinArt?.label
            if (skinLabel != null) {
                SkinButtonLabel(text = skinLabel, color = skinArt.labelColor, width = width, height = height)
            }
        } else if (labelOverride != null) {
            if (visualStyle == TouchControlVisualStyle.CLASSIC) {
                Box(Modifier.fillMaxSize().padding(minOf(width, height) * 0.025f)
                    .border(minOf(width.value, height.value).dp * 0.02f, Color(0xFFEEEEEE), styleShape))
            }
            Text(
                text = labelOverride,
                color = when (visualStyle) {
                    TouchControlVisualStyle.CLASSIC -> Color(0xFFEEEEEE)
                    // Their bodies are dark in every theme, so the letters cannot follow a light one.
                    TouchControlVisualStyle.LEGACY, TouchControlVisualStyle.ARCADE -> Color.White.copy(alpha = 0.94f)
                    else -> MaterialTheme.colorScheme.onSurface
                },
                fontWeight = FontWeight.Bold,
                fontSize = (height.value * if (labelOverride.length <= 2) 0.43f else 0.29f).sp,
                textAlign = TextAlign.Center,
                maxLines = 1
            )
        } else if (visualStyle == TouchControlVisualStyle.CLASSIC || isGunButton) {
            Image(
                painter = painterResource(drawableRes),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = contentScale
            )
        } else {
            AlternativeControlGlyph(
                drawableRes = drawableRes,
                visualStyle = visualStyle,
                modifier = Modifier.fillMaxSize(if (isShoulderButton) 0.7f else 0.54f)
            )
        }
    }
}

/** This app's button label drawn on a Store skin's label-free art, in the skin's own label colour. */
@Composable
private fun SkinButtonLabel(text: String, color: Color, width: Dp, height: Dp) {
    val wide = width > height * 1.2f
    // Sized to the button art, not the user's font scale: the art does not grow with it either.
    val base = if (wide) height * 0.36f else minOf(width, height) * 0.4f
    val lengthFactor = 1f + (text.length - 1).coerceAtLeast(0) * if (wide) 0.18f else 0.38f
    val fontSize = with(LocalDensity.current) { (base / lengthFactor).toSp() }
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = text,
            // The button's layer already carries the skin opacity.
            color = color,
            fontSize = fontSize,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
            style = androidx.compose.ui.text.TextStyle(
                shadow = androidx.compose.ui.graphics.Shadow(
                    color = Color.Black.copy(alpha = 0.35f),
                    offset = Offset(0f, 1.5f),
                    blurRadius = 3f
                )
            )
        )
    }
}

@Composable
private fun AlternativeControlGlyph(
    @DrawableRes drawableRes: Int,
    visualStyle: TouchControlVisualStyle,
    modifier: Modifier = Modifier
) {
    val baseColor = when (visualStyle) {
        TouchControlVisualStyle.LEGACY -> Color.White.copy(alpha = 0.92f)
        TouchControlVisualStyle.ARCADE -> Color.White.copy(alpha = 0.98f)
        TouchControlVisualStyle.MINIMAL -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f)
        else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.94f)
    }
    val text = when (drawableRes) {
        R.drawable.ic_controller_a_button -> "A"
        R.drawable.ic_controller_b_button -> "B"
        R.drawable.ic_controller_x_button -> "X"
        R.drawable.ic_controller_y_button -> "Y"
        R.drawable.ic_controller_l1_button -> "L"
        R.drawable.ic_controller_l2_button -> "L2"
        R.drawable.ic_controller_r1_button -> "R"
        R.drawable.ic_controller_r2_button -> "R2"
        R.drawable.ic_controller_l3_button -> "L3"
        R.drawable.ic_controller_r3_button -> "R3"
        R.drawable.ic_controller_select_button -> "SELECT"
        R.drawable.ic_controller_start_button -> "START"
        R.drawable.ic_controller_analog_button -> "ANALOG"
        R.drawable.ic_controller_pressure_modifier -> "P"
        else -> null
    }
    if (text != null) {
        Box(modifier = modifier, contentAlignment = Alignment.Center) {
            Text(
                text = text,
                color = baseColor,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = if (text.length <= 2) 11.sp else 7.sp,
                    lineHeight = if (text.length <= 2) 13.sp else 9.sp,
                    letterSpacing = if (text.length <= 2) 0.2.sp else 0.sp,
                    fontWeight = FontWeight.Bold
                ),
                textAlign = TextAlign.Center,
                maxLines = 1
            )
        }
        return
    }

    Canvas(modifier = modifier) {
        val strokeWidth = size.minDimension * when (visualStyle) {
            TouchControlVisualStyle.LEGACY -> 0.095f
            TouchControlVisualStyle.ARCADE -> 0.09f
            TouchControlVisualStyle.MINIMAL -> 0.055f
            else -> 0.075f
        }
        val inset = size.minDimension * 0.17f
        val center = Offset(size.width / 2f, size.height / 2f)
        val faceColor = when (drawableRes) {
            R.drawable.ic_controller_triangle_button -> Color(0xFF63D59A)
            R.drawable.ic_controller_circle_button -> Color(0xFFFF6C82)
            R.drawable.ic_controller_cross_button -> Color(0xFF78A6FF)
            R.drawable.ic_controller_square_button -> Color(0xFFE58BEF)
            else -> baseColor
        }
        when (drawableRes) {
            R.drawable.ic_controller_triangle_button -> {
                val path = Path().apply {
                    moveTo(center.x, inset)
                    lineTo(size.width - inset, size.height - inset)
                    lineTo(inset, size.height - inset)
                    close()
                }
                drawPath(path, faceColor, style = Stroke(strokeWidth, cap = StrokeCap.Round))
            }
            R.drawable.ic_controller_circle_button -> {
                drawCircle(faceColor, size.minDimension * 0.31f, center, style = Stroke(strokeWidth))
            }
            R.drawable.ic_controller_cross_button -> {
                drawLine(faceColor, Offset(inset, inset), Offset(size.width - inset, size.height - inset), strokeWidth, StrokeCap.Round)
                drawLine(faceColor, Offset(size.width - inset, inset), Offset(inset, size.height - inset), strokeWidth, StrokeCap.Round)
            }
            R.drawable.ic_controller_square_button -> {
                drawRect(
                    faceColor,
                    topLeft = Offset(inset, inset),
                    size = androidx.compose.ui.geometry.Size(size.width - inset * 2f, size.height - inset * 2f),
                    style = Stroke(strokeWidth)
                )
            }
            R.drawable.ic_controller_up_button,
            R.drawable.ic_controller_down_button,
            R.drawable.ic_controller_left_button,
            R.drawable.ic_controller_right_button -> {
                val arrow = Path()
                when (drawableRes) {
                    R.drawable.ic_controller_up_button -> {
                        arrow.moveTo(center.x, inset)
                        arrow.lineTo(size.width - inset, size.height - inset)
                        arrow.lineTo(inset, size.height - inset)
                    }
                    R.drawable.ic_controller_down_button -> {
                        arrow.moveTo(inset, inset)
                        arrow.lineTo(size.width - inset, inset)
                        arrow.lineTo(center.x, size.height - inset)
                    }
                    R.drawable.ic_controller_left_button -> {
                        arrow.moveTo(inset, center.y)
                        arrow.lineTo(size.width - inset, inset)
                        arrow.lineTo(size.width - inset, size.height - inset)
                    }
                    else -> {
                        arrow.moveTo(inset, inset)
                        arrow.lineTo(size.width - inset, center.y)
                        arrow.lineTo(inset, size.height - inset)
                    }
                }
                arrow.close()
                drawPath(arrow, baseColor.copy(alpha = 0.88f))
            }
        }
    }
}

/** A finger other than [gone] that is down inside the control and not taken by a button above it. */
private fun PointerEvent.nextPressedInside(gone: PointerInputChange?, width: Float, height: Float): PointerInputChange? =
    changes.firstOrNull { change ->
        change.id != gone?.id && change.pressed && !change.isConsumed &&
            change.position.x in 0f..width && change.position.y in 0f..height
    }

/**
 * Takes the dead zone out of a stick position in [-1, 1]. By default each axis is cut off on its own
 * and starts at the edge of the zone; [smooth] makes the zone round and lets the tilt grow from zero.
 */
internal fun applyStickDeadZone(x: Float, y: Float, deadZone: Float, smooth: Boolean): Offset {
    val nx = x.coerceIn(-1f, 1f)
    val ny = y.coerceIn(-1f, 1f)
    if (!smooth) return Offset(if (abs(nx) < deadZone) 0f else nx, if (abs(ny) < deadZone) 0f else ny)
    val tilt = hypot(nx, ny)
    if (tilt <= deadZone) return Offset.Zero
    val scale = (tilt.coerceAtMost(1f) - deadZone) / (1f - deadZone) / tilt
    return Offset(nx * scale, ny * scale)
}

@Composable
fun VectorDpadCluster(
    size: Dp,
    modifier: Modifier = Modifier,
    alpha: Float = 1f,
    selected: Boolean = false,
    interactive: Boolean = true,
    visualStyle: TouchControlVisualStyle = TouchControlVisualStyle.CLASSIC,
    pressEffect: TouchControlPressEffect = TouchControlPressEffect.GROW,
    directionOffsets: Map<OverlayDpadDirection, DpOffset> = emptyMap(),
    surface: OverlayDpadClusterSurface = overlayDpadClusterSurface(size, directionOffsets),
    showDirections: Boolean = true,
    previewOutline: Boolean = false,
    onDirectionsChange: ((Set<OverlayDpadDirection>) -> Unit)? = null
) {
    var bounds by remember { mutableStateOf(androidx.compose.ui.geometry.Size.Zero) }
    var activePointerId by remember { mutableStateOf<Long?>(null) }
    var activeDirections by remember { mutableStateOf(emptySet<OverlayDpadDirection>()) }
    val currentDirections by rememberUpdatedState(activeDirections)
    val currentOnDirectionsChange by rememberUpdatedState(onDirectionsChange)

    val density = LocalDensity.current
    val arrowSize = size * OverlayDpadClusterArrowScale
    val arrowSizePx = with(density) { arrowSize.toPx() }
    val surfaceOffsetXPx = with(density) { surface.offset.x.toPx() }
    val surfaceOffsetYPx = with(density) { surface.offset.y.toPx() }
    // Direction zones follow the real arrow anchors so arrows moved by the layout
    // editor still trigger their own direction. Default slots keep the old centre.
    val anchors = OverlayDpadDirection.entries.map { direction ->
        overlayDpadArrowDefault(direction, size) +
            (directionOffsets[direction] ?: DpOffset.Zero)
    }
    val centerXPx = anchors.map { with(density) { (it.x + arrowSize / 2f).toPx() } }
        .average().toFloat() - surfaceOffsetXPx
    val centerYPx = anchors.map { with(density) { (it.y + arrowSize / 2f).toPx() } }
        .average().toFloat() - surfaceOffsetYPx
    val deadZonePx = with(density) { (size * 0.16f).toPx() }
    val currentCenterXPx by rememberUpdatedState(centerXPx)
    val currentCenterYPx by rememberUpdatedState(centerYPx)
    val currentDeadZonePx by rememberUpdatedState(deadZonePx)

    fun setDirections(directions: Set<OverlayDpadDirection>) {
        if (directions == activeDirections) return
        activeDirections = directions
        currentOnDirectionsChange?.invoke(directions)
    }

    fun directionsFromPosition(x: Float, y: Float): Set<OverlayDpadDirection> {
        if (bounds.width <= 0f || bounds.height <= 0f) return emptySet()
        val dx = x - currentCenterXPx
        val dy = y - currentCenterYPx
        return buildSet {
            if (dx < -currentDeadZonePx) add(OverlayDpadDirection.Left)
            if (dx > currentDeadZonePx) add(OverlayDpadDirection.Right)
            if (dy < -currentDeadZonePx) add(OverlayDpadDirection.Up)
            if (dy > currentDeadZonePx) add(OverlayDpadDirection.Down)
        }
    }

    fun resetDirections() {
        activePointerId = null
        setDirections(emptySet())
    }

    val pointerModifier = if (interactive && onDirectionsChange != null) {
        Modifier.pointerInput(Unit) {
            try {
                awaitPointerEventScope {
                    while (true) {
                        while (activePointerId == null) {
                            val event = awaitPointerEvent()
                            val down = event.changes.firstOrNull { change ->
                                change.pressed &&
                                    !change.previousPressed &&
                                    !change.isConsumed &&
                                    change.position.x in 0f..bounds.width &&
                                    change.position.y in 0f..bounds.height
                            }
                            if (down != null) {
                                activePointerId = down.id.value
                                setDirections(directionsFromPosition(down.position.x, down.position.y))
                                down.consume()
                            }
                        }

                        while (activePointerId != null) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id.value == activePointerId }
                            if (change == null || !change.pressed) {
                                // Another finger that already rests on the D-pad takes it over.
                                val next = event.nextPressedInside(change, bounds.width, bounds.height)
                                if (next == null) {
                                    resetDirections()
                                } else {
                                    activePointerId = next.id.value
                                    setDirections(directionsFromPosition(next.position.x, next.position.y))
                                    next.consume()
                                }
                                continue
                            }
                            setDirections(directionsFromPosition(change.position.x, change.position.y))
                            change.consume()
                        }
                    }
                }
            } finally {
                resetDirections()
            }
        }
    } else {
        Modifier
    }

    DisposableEffect(Unit) {
        onDispose {
            if (currentDirections.isNotEmpty()) {
                currentOnDirectionsChange?.invoke(emptySet())
            }
        }
    }

    val shape = when (visualStyle) {
        TouchControlVisualStyle.CLASSIC -> neonShape(22.dp)
        TouchControlVisualStyle.LEGACY -> neonShape(28.dp)
        TouchControlVisualStyle.MODERN -> neonShape(16.dp)
        TouchControlVisualStyle.ARCADE -> CircleShape
        TouchControlVisualStyle.MINIMAL -> neonShape(24.dp)
    }
    val upOffset = directionOffsets[OverlayDpadDirection.Up] ?: DpOffset.Zero
    val downOffset = directionOffsets[OverlayDpadDirection.Down] ?: DpOffset.Zero
    val leftOffset = directionOffsets[OverlayDpadDirection.Left] ?: DpOffset.Zero
    val rightOffset = directionOffsets[OverlayDpadDirection.Right] ?: DpOffset.Zero
    val layerRoom = arrowSize * DPAD_LAYER_ROOM
    Box(
        modifier = modifier
            .size(surface.width, surface.height)
            // Room for a pressed arrow, which grows past the edge, see VectorAnalogStick.
            .outset(layerRoom)
            .graphicsLayer(alpha = alpha)
            .padding(layerRoom)
            .then(
                when {
                    selected -> Modifier.border(1.5.dp, OverlaySelectedStroke, shape)
                    previewOutline -> Modifier.border(1.dp, OverlayPreviewStroke, shape)
                    else -> Modifier
                }
            )
            .onSizeChanged { bounds = androidx.compose.ui.geometry.Size(it.width.toFloat(), it.height.toFloat()) }
            .then(pointerModifier)
    ) {
        if (showDirections) {
            Box(
                modifier = Modifier
                    .offset(x = -surface.offset.x, y = -surface.offset.y)
                    .size(size)
            ) {
                VectorOverlayButton(
                    drawableRes = R.drawable.ic_controller_up_button,
                    width = arrowSize,
                    height = arrowSize,
                    shape = neonShape(8.dp),
                    pressed = activeDirections.contains(OverlayDpadDirection.Up),
                    interactive = false,
                    visualStyle = visualStyle,
                    pressEffect = pressEffect,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .offset(x = upOffset.x, y = upOffset.y)
                )
                VectorOverlayButton(
                    drawableRes = R.drawable.ic_controller_down_button,
                    width = arrowSize,
                    height = arrowSize,
                    shape = neonShape(8.dp),
                    pressed = activeDirections.contains(OverlayDpadDirection.Down),
                    interactive = false,
                    visualStyle = visualStyle,
                    pressEffect = pressEffect,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .offset(x = downOffset.x, y = downOffset.y)
                )
                VectorOverlayButton(
                    drawableRes = R.drawable.ic_controller_left_button,
                    width = arrowSize,
                    height = arrowSize,
                    shape = neonShape(8.dp),
                    pressed = activeDirections.contains(OverlayDpadDirection.Left),
                    interactive = false,
                    visualStyle = visualStyle,
                    pressEffect = pressEffect,
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .offset(x = leftOffset.x, y = leftOffset.y)
                )
                VectorOverlayButton(
                    drawableRes = R.drawable.ic_controller_right_button,
                    width = arrowSize,
                    height = arrowSize,
                    shape = neonShape(8.dp),
                    pressed = activeDirections.contains(OverlayDpadDirection.Right),
                    interactive = false,
                    visualStyle = visualStyle,
                    pressEffect = pressEffect,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .offset(x = rightOffset.x, y = rightOffset.y)
                )
            }
        }
    }
}

/** How large the analog ring is drawn inside the stick's touch area. */
internal const val STICK_VISUAL_SCALE = 0.86f
/** The thumb keeps its size while the ring tightens around it (about a 0.6 thumb-to-ring ratio). */
internal const val STICK_THUMB_SCALE = 1f

@Composable
fun VectorAnalogStick(
    analogSize: Dp,
    modifier: Modifier = Modifier,
    analogWidth: Dp = analogSize,
    analogHeight: Dp = analogSize,
    alpha: Float = 1f,
    selected: Boolean = false,
    surfaceOnly: Boolean = false,
    visualX: Float = 0f,
    visualY: () -> Float = { 0f },
    interactive: Boolean = true,
    visualStyle: TouchControlVisualStyle = TouchControlVisualStyle.CLASSIC,
    pressEffect: TouchControlPressEffect = TouchControlPressEffect.GROW,
    pressed: Boolean = false,
    onClick: (() -> Unit)? = null,
    onTouchStart: (() -> Unit)? = null,
    /** Dead zone as a fraction of full tilt; per axis, or round with [smoothDeadZone], see [applyStickDeadZone]. */
    deadZone: Float = 0.12f,
    smoothDeadZone: Boolean = false,
    /** The stick centres itself where the finger lands inside its panel instead of at the panel centre. */
    floating: Boolean = false,
    onValueChange: ((Float, Float) -> Unit)? = null
) {
    var size by remember { mutableStateOf(androidx.compose.ui.geometry.Size.Zero) }
    var thumbOffset by remember { mutableStateOf(Offset.Zero) }
    /** Floating mode: where the current touch started, or null while idle (stick drawn at its home). */
    var floatingCenter by remember { mutableStateOf<Offset?>(null) }
    val currentDeadZone by rememberUpdatedState(deadZone.coerceIn(0f, 0.5f))
    val currentSmoothDeadZone by rememberUpdatedState(smoothDeadZone)
    val currentFloating by rememberUpdatedState(floating)
    val currentOnTouchStart by rememberUpdatedState(onTouchStart)
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    var lastSentX by remember { mutableIntStateOf(0) }
    var lastSentY by remember { mutableIntStateOf(0) }
    var activePointerId by remember { mutableStateOf<Long?>(null) }
    /**
     * The ring is drawn a little inside the touch area: the whole panel still takes the touch, but
     * full tilt needs a shorter thumb movement. Touchpad-style panels keep full size.
     */
    val stickVisualScale by rememberUpdatedState(if (surfaceOnly) 1f else STICK_VISUAL_SCALE)
    /** The thumb keeps its size; it already inherits stickVisualScale from the drawing. */
    val thumbScale = if (surfaceOnly) 1f else STICK_THUMB_SCALE / STICK_VISUAL_SCALE

    val skin = LocalControlSkin.current
    val analogSkinBase = skin?.images?.get("analog_base")
    val analogSkinStick = skin?.images?.get("analog_stick")

    fun dispatchStickValue(x: Float, y: Float) {
        val quantizedX = (x * 255f).roundToInt()
        val quantizedY = (y * 255f).roundToInt()
        if (quantizedX == lastSentX && quantizedY == lastSentY) return
        lastSentX = quantizedX
        lastSentY = quantizedY
        currentOnValueChange?.invoke(quantizedX / 255f, quantizedY / 255f)
    }

    fun updateStickFromPosition(position: Offset) {
        if (size.width == 0f || size.height == 0f) return
        val center = floatingCenter ?: Offset(size.width / 2f, size.height / 2f)
        val maxDistance = minOf(size.width, size.height) * 0.5f * stickVisualScale
        if (maxDistance <= 0f) return

        val raw = position - center
        val distance = raw.getDistance()
        val clamped = if (distance > maxDistance) {
            raw * (maxDistance / distance)
        } else {
            raw
        }
        thumbOffset = clamped
        val value = applyStickDeadZone(clamped.x / maxDistance, clamped.y / maxDistance, currentDeadZone, currentSmoothDeadZone)
        dispatchStickValue(value.x, value.y)
    }

    fun resetStick() {
        thumbOffset = Offset.Zero
        floatingCenter = null
        dispatchStickValue(0f, 0f)
    }

    val pointerModifier = if (interactive && onValueChange != null) {
        Modifier.pointerInput(Unit) {
            try {
                awaitPointerEventScope {
                    while (true) {
                        var pointerId: Long? = null

                        while (pointerId == null) {
                            val event = awaitPointerEvent()
                            val down = event.changes.firstOrNull { change ->
                                change.pressed &&
                                    !change.previousPressed &&
                                    !change.isConsumed &&
                                    change.position.x in 0f..size.width &&
                                    change.position.y in 0f..size.height
                            }
                            if (down != null) {
                                pointerId = down.id.value
                                activePointerId = pointerId
                                currentOnTouchStart?.invoke()
                                if (currentFloating) floatingCenter = down.position
                                updateStickFromPosition(down.position)
                                down.consume()
                            }
                        }

                        while (pointerId != null) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id.value == pointerId }
                                ?: continue
                            if (!change.pressed) {
                                // Another finger that already rests on the stick takes it over.
                                val next = event.nextPressedInside(change, size.width, size.height)
                                pointerId = next?.id?.value
                                activePointerId = pointerId
                                if (next == null) {
                                    resetStick()
                                } else {
                                    floatingCenter = if (currentFloating) next.position else null
                                    updateStickFromPosition(next.position)
                                    next.consume()
                                }
                                continue
                            }

                            updateStickFromPosition(change.position)
                            change.consume()
                        }
                    }
                }
            } finally {
                activePointerId = null
                resetStick()
            }
        }
    } else {
        Modifier
    }

    DisposableEffect(Unit) {
        onDispose {
            resetStick()
        }
    }

    val visualMaxDistance = minOf(size.width, size.height) * 0.5f * stickVisualScale
    val visualThumbOffset = if (visualMaxDistance > 0f) {
        Offset(
            x = visualX.coerceIn(-1f, 1f) * visualMaxDistance,
            y = visualY().coerceIn(-1f, 1f) * visualMaxDistance
        )
    } else {
        Offset.Zero
    }
    val animatedVisualThumbX by animateFloatAsState(
        targetValue = visualThumbOffset.x,
        animationSpec = tween(durationMillis = 90),
        label = "vector_analog_stick_visual_x"
    )
    val animatedVisualThumbY by animateFloatAsState(
        targetValue = visualThumbOffset.y,
        animationSpec = tween(durationMillis = 90),
        label = "vector_analog_stick_visual_y"
    )
    // The drawing below is scaled by stickVisualScale, so divide the offset back out: the thumb
    // then sits exactly under the finger while the ring is drawn tighter.
    // Called only while placing the thumb, so a moving finger does not compose the stick again.
    val displayedThumbOffset = {
        val offset = if (activePointerId != null) thumbOffset else Offset(animatedVisualThumbX, animatedVisualThumbY)
        IntOffset((offset.x / stickVisualScale).roundToInt(), (offset.y / stickVisualScale).roundToInt())
    }
    val selectionShape = if (!surfaceOnly) {
        CircleShape
    } else {
        when (visualStyle) {
            TouchControlVisualStyle.CLASSIC -> neonShape(22.dp)
            TouchControlVisualStyle.LEGACY -> neonShape(30.dp)
            TouchControlVisualStyle.MODERN -> neonShape(14.dp)
            TouchControlVisualStyle.ARCADE -> neonShape(32.dp)
            TouchControlVisualStyle.MINIMAL -> neonShape(20.dp)
        }
    }
    val isActivelyPressed = pressed || activePointerId != null
    val glowProgress by animateFloatAsState(
        targetValue = if (isActivelyPressed && pressEffect == TouchControlPressEffect.GLOW) 1f else 0f,
        animationSpec = tween(durationMillis = 110),
        label = "vector_analog_stick_glow"
    )

    val layerRoom = analogSize * if (floating && !surfaceOnly) STICK_FLOATING_LAYER_ROOM else STICK_LAYER_ROOM
    Box(
        modifier = modifier
            .size(width = analogWidth, height = analogHeight)
            // A see-through layer is drawn into a picture of its own size, which cut off the thumb
            // outside the ring. The layer gets room around it; the touch area stays as it was.
            .outset(layerRoom)
            .graphicsLayer(alpha = alpha)
            .padding(layerRoom)
            .then(
                if (glowProgress > 0.01f) {
                    Modifier.border(
                        width = (1.5f + glowProgress).dp,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f + (glowProgress * 0.6f)),
                        shape = selectionShape
                    )
                } else {
                    Modifier
                }
            )
            .then(
                if (selected) {
                    Modifier.border(
                        width = 1.5.dp,
                        color = OverlaySelectedStroke,
                        shape = selectionShape
                    )
                } else if (alpha < 0.65f) {
                    Modifier.border(
                        width = 1.dp,
                        color = OverlayPreviewStroke.copy(alpha = 0.35f),
                        shape = selectionShape
                    )
                } else {
                    Modifier
                }
            )
            .then(
                if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
            )
            .onSizeChanged { size = androidx.compose.ui.geometry.Size(it.width.toFloat(), it.height.toFloat()) }
            .then(pointerModifier)
            // Floating stick: draw base and thumb where the touch started. The layer comes after the
            // pointer modifier, so it moves only the drawing, never the touch coordinates.
            .graphicsLayer {
                val origin = floatingCenter
                if (origin != null && !surfaceOnly) {
                    translationX = origin.x - size.width / 2f
                    translationY = origin.y - size.height / 2f
                } else {
                    translationX = 0f
                    translationY = 0f
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = stickVisualScale
                    scaleY = stickVisualScale
                },
            contentAlignment = Alignment.Center
        ) {
            if (surfaceOnly) {
                val panelShape = when (visualStyle) {
                    TouchControlVisualStyle.CLASSIC -> neonShape(22.dp)
                    TouchControlVisualStyle.LEGACY -> neonShape(30.dp)
                    TouchControlVisualStyle.MODERN -> neonShape(14.dp)
                    TouchControlVisualStyle.ARCADE -> neonShape(32.dp)
                    TouchControlVisualStyle.MINIMAL -> neonShape(20.dp)
                }
                val guideSize = minOf(analogWidth, analogHeight)
                val guideColor = when (visualStyle) {
                    TouchControlVisualStyle.CLASSIC -> Color(0xFF7CC8FF).copy(alpha = 0.28f)
                    TouchControlVisualStyle.LEGACY -> Color.White.copy(alpha = 0.22f)
                    TouchControlVisualStyle.MODERN -> MaterialTheme.colorScheme.primary.copy(alpha = 0.44f)
                    TouchControlVisualStyle.ARCADE -> Color(0xFFFFD166).copy(alpha = 0.72f)
                    TouchControlVisualStyle.MINIMAL -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                }
                val panelBrush = when (visualStyle) {
                    TouchControlVisualStyle.CLASSIC -> Brush.verticalGradient(
                        listOf(Color(0xFF14213A).copy(alpha = 0.58f), Color(0xFF14213A).copy(alpha = 0.58f))
                    )
                    TouchControlVisualStyle.LEGACY -> Brush.verticalGradient(
                        listOf(Color(0xFF565E6A).copy(alpha = 0.72f), Color(0xFF12151B).copy(alpha = 0.9f))
                    )
                    TouchControlVisualStyle.MODERN -> Brush.linearGradient(
                        listOf(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.78f)
                        )
                    )
                    TouchControlVisualStyle.ARCADE -> Brush.radialGradient(
                        listOf(Color(0xFF8D2F62).copy(alpha = 0.72f), Color(0xFF1D1021).copy(alpha = 0.94f))
                    )
                    TouchControlVisualStyle.MINIMAL -> Brush.verticalGradient(
                        listOf(
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.18f),
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.06f)
                        )
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(panelShape)
                        .background(panelBrush)
                        .border(
                            when (visualStyle) {
                                TouchControlVisualStyle.ARCADE -> 2.dp
                                TouchControlVisualStyle.MODERN -> 1.5.dp
                                else -> 1.dp
                            },
                            when (visualStyle) {
                                TouchControlVisualStyle.CLASSIC -> Color.White.copy(alpha = 0.16f)
                                TouchControlVisualStyle.LEGACY -> Color.White.copy(alpha = 0.3f)
                                TouchControlVisualStyle.MODERN -> MaterialTheme.colorScheme.primary.copy(alpha = 0.58f)
                                TouchControlVisualStyle.ARCADE -> Color(0xFFFFD166).copy(alpha = 0.84f)
                                TouchControlVisualStyle.MINIMAL -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)
                            },
                            panelShape
                        )
                )
                Box(
                    modifier = Modifier
                        .size(width = analogWidth * 0.58f, height = 1.5.dp)
                        .background(guideColor)
                )
                Box(
                    modifier = Modifier
                        .size(width = 1.5.dp, height = analogHeight * 0.54f)
                        .background(guideColor)
                )
                Box(
                    modifier = Modifier
                        .size(guideSize * 0.14f)
                        .offset { displayedThumbOffset() }
                        .clip(
                            when (visualStyle) {
                                TouchControlVisualStyle.MODERN -> neonShape(5.dp)
                                else -> CircleShape
                            }
                        )
                        .background(guideColor.copy(alpha = 0.78f))
                )
            } else if (analogSkinBase != null || analogSkinStick != null) {
                val skinStickShown = if (isActivelyPressed) {
                    skin.pressed.get("analog_stick") ?: analogSkinStick
                } else {
                    analogSkinStick
                }
                val skinAlpha = skin.opacity
                if (analogSkinBase != null) {
                    Image(
                        bitmap = analogSkinBase,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = rememberSkinArtworkScale(R.drawable.ic_controller_analog_base),
                        alpha = skinAlpha,
                        colorFilter = skin.tintFilter,
                        filterQuality = FilterQuality.Medium
                    )
                } else {
                    Image(
                        painter = painterResource(R.drawable.ic_controller_analog_base),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit,
                        alpha = skinAlpha
                    )
                }
                if (skinStickShown != null) {
                    Image(
                        bitmap = skinStickShown,
                        contentDescription = null,
                        modifier = Modifier
                            .size(analogSize * 0.52f)
                            .offset { displayedThumbOffset() }
                            .graphicsLayer { scaleX = thumbScale; scaleY = thumbScale },
                        contentScale = rememberSkinArtworkScale(R.drawable.ic_controller_analog_stick),
                        alpha = skinAlpha,
                        colorFilter = skin.tintFilter,
                        filterQuality = FilterQuality.Medium
                    )
                } else {
                    Image(
                        painter = painterResource(R.drawable.ic_controller_analog_stick),
                        contentDescription = null,
                        modifier = Modifier
                            .size(analogSize * 0.52f)
                            .offset { displayedThumbOffset() }
                            .graphicsLayer { scaleX = thumbScale; scaleY = thumbScale },
                        contentScale = ContentScale.Fit,
                        alpha = skinAlpha
                    )
                }
            } else {
                when (visualStyle) {
                    TouchControlVisualStyle.CLASSIC -> {
                        Image(
                            painter = painterResource(R.drawable.ic_controller_analog_base),
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit
                        )
                        Image(
                            painter = painterResource(R.drawable.ic_controller_analog_stick),
                            contentDescription = null,
                            modifier = Modifier
                                .size(analogSize * 0.52f)
                                .offset { displayedThumbOffset() }
                                .graphicsLayer { scaleX = thumbScale; scaleY = thumbScale },
                            contentScale = ContentScale.Fit
                        )
                    }

                    TouchControlVisualStyle.LEGACY -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize(0.96f)
                                .shadow(7.dp, CircleShape, clip = false)
                                .clip(CircleShape)
                                .background(
                                    Brush.radialGradient(
                                        listOf(Color(0xFF626A76), Color(0xFF171A20), Color(0xFF080A0E))
                                    )
                                )
                                .border(1.5.dp, Color.White.copy(alpha = 0.34f), CircleShape)
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize(0.72f)
                                .clip(CircleShape)
                                .border(1.dp, Color.Black.copy(alpha = 0.72f), CircleShape)
                        )
                        Box(
                            modifier = Modifier
                                .size(analogSize * 0.52f)
                                .offset { displayedThumbOffset() }
                                .graphicsLayer { scaleX = thumbScale; scaleY = thumbScale }
                                .shadow(5.dp, CircleShape, clip = false)
                                .clip(CircleShape)
                                .background(Brush.verticalGradient(listOf(Color(0xFF707885), Color(0xFF242831))))
                                .border(1.25.dp, Color.White.copy(alpha = 0.38f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize(0.62f)) {
                                val dotRadius = size.minDimension * 0.055f
                                val color = Color.Black.copy(alpha = 0.42f)
                                listOf(0.28f, 0.5f, 0.72f).forEach { x ->
                                    listOf(0.28f, 0.5f, 0.72f).forEach { y ->
                                        drawCircle(color, dotRadius, Offset(size.width * x, size.height * y))
                                    }
                                }
                            }
                        }
                    }

                    TouchControlVisualStyle.MODERN -> {
                        val accent = MaterialTheme.colorScheme.primary
                        Box(
                            modifier = Modifier
                                .fillMaxSize(0.94f)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(
                                        listOf(
                                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.9f),
                                            Color(0xFF070B12).copy(alpha = 0.96f)
                                        )
                                    )
                                )
                                .border(2.dp, accent.copy(alpha = 0.68f), CircleShape)
                                .padding(4.dp)
                                .border(1.dp, accent.copy(alpha = 0.22f), CircleShape)
                        )
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val center = Offset(size.width / 2f, size.height / 2f)
                            val radius = size.minDimension / 2f
                            val outerTickRadius = radius * 0.90f
                            val innerTickRadius = radius * 0.70f
                            val stroke = size.minDimension * 0.018f
                            val color = accent.copy(alpha = 0.82f)
                            listOf(
                                Offset(0f, -1f),
                                Offset(1f, 0f),
                                Offset(0f, 1f),
                                Offset(-1f, 0f)
                            ).forEach { direction ->
                                drawLine(
                                    color = color,
                                    start = center + direction * outerTickRadius,
                                    end = center + direction * innerTickRadius,
                                    strokeWidth = stroke,
                                    cap = StrokeCap.Round
                                )
                            }
                        }
                        val thumbShape = RoundedCornerShape(34)
                        Box(
                            modifier = Modifier
                                .size(analogSize * 0.48f)
                                .offset { displayedThumbOffset() }
                                .graphicsLayer { scaleX = thumbScale; scaleY = thumbScale }
                                .shadow(6.dp, thumbShape, clip = false)
                                .clip(thumbShape)
                                .background(
                                    Brush.linearGradient(
                                        listOf(accent.copy(alpha = 0.72f), MaterialTheme.colorScheme.surface.copy(alpha = 0.96f))
                                    )
                                )
                                .border(1.5.dp, accent.copy(alpha = 0.94f), thumbShape)
                                .padding(3.dp)
                                .border(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.26f), thumbShape)
                        )
                    }

                    TouchControlVisualStyle.ARCADE -> {
                        val gold = Color(0xFFFFD166)
                        Box(
                            modifier = Modifier
                                .fillMaxSize(0.96f)
                                .shadow(8.dp, CircleShape, clip = false)
                                .clip(CircleShape)
                                .background(
                                    Brush.radialGradient(
                                        listOf(Color(0xFFB63D70), Color(0xFF4A193A), Color(0xFF170B18))
                                    )
                                )
                                .border(2.5.dp, gold.copy(alpha = 0.92f), CircleShape)
                                .padding(5.dp)
                                .border(1.dp, Color.White.copy(alpha = 0.2f), CircleShape)
                        )
                        Canvas(modifier = Modifier.fillMaxSize(0.76f)) {
                            drawCircle(
                                color = gold.copy(alpha = 0.28f),
                                radius = size.minDimension * 0.47f,
                                style = Stroke(width = size.minDimension * 0.035f)
                            )
                            drawCircle(
                                color = Color.Black.copy(alpha = 0.42f),
                                radius = size.minDimension * 0.33f,
                                style = Stroke(width = size.minDimension * 0.025f)
                            )
                        }
                        Box(
                            modifier = Modifier
                                .size(analogSize * 0.5f)
                                .offset { displayedThumbOffset() }
                                .graphicsLayer { scaleX = thumbScale; scaleY = thumbScale }
                                .shadow(7.dp, CircleShape, clip = false)
                                .clip(CircleShape)
                                .background(
                                    Brush.radialGradient(
                                        listOf(Color(0xFFFFE6A8), gold, Color(0xFFD94C78))
                                    )
                                )
                                .border(2.dp, Color.White.copy(alpha = 0.66f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize(0.68f)
                                    .clip(CircleShape)
                                    .border(1.dp, Color(0xFF7A254E).copy(alpha = 0.78f), CircleShape)
                            )
                        }
                    }

                    TouchControlVisualStyle.MINIMAL -> {
                        val lineColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.54f)
                        Box(
                            modifier = Modifier
                                .fillMaxSize(0.9f)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.08f))
                                .border(1.5.dp, lineColor, CircleShape)
                                .padding(6.dp)
                                .border(1.dp, lineColor.copy(alpha = 0.28f), CircleShape)
                        )
                        Box(
                            modifier = Modifier
                                .size(analogSize * 0.38f)
                                .offset { displayedThumbOffset() }
                                .graphicsLayer { scaleX = thumbScale; scaleY = thumbScale }
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.52f))
                                .border(1.5.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f), CircleShape)
                                .padding(4.dp)
                                .border(1.dp, lineColor.copy(alpha = 0.24f), CircleShape)
                        )
                    }
                }
            }
        }
    }
}
