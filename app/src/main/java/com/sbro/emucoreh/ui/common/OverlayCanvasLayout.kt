// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.ui.common

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.sbro.emucoreh.data.AppPreferences
import com.sbro.emucoreh.data.OverlayControlLayout
import com.sbro.emucoreh.core.EmulationPlatform

data class OverlayCanvasButtonSpec(
    val id: String,
    val drawableRes: Int,
    val width: Dp,
    val height: Dp,
    val baseX: Dp,
    val baseY: Dp,
    val x: Dp,
    val y: Dp,
    val shape: Shape,
    val opacity: Int,
    val visible: Boolean,
    val labelOverride: String? = null,
    /** Unscaled slot centre before safe-area clamping, for reversible Sega group resizing. */
    val resizeCenter: DpOffset? = null
)

data class OverlayCanvasStickSpec(
    val id: String,
    val size: Dp,
    val widthScale: Int,
    val baseX: Dp,
    val baseY: Dp,
    val x: Dp,
    val y: Dp,
    val opacity: Int,
    val visible: Boolean
)

data class OverlayCanvasDpadClusterSpec(
    val id: String,
    val size: Dp,
    val baseX: Dp,
    val baseY: Dp,
    val x: Dp,
    val y: Dp,
    val opacity: Int,
    val visible: Boolean,
    val directionOffsets: Map<OverlayDpadDirection, DpOffset> = emptyMap(),
    val surface: OverlayDpadClusterSurface = OverlayDpadClusterSurface(DpOffset.Zero, size, size),
    // Set for the stick-toggle D-pad: it replaces this stick while active.
    val replacesStickId: String? = null
)

data class OverlayCanvasLayout(
    val leftShoulders: List<OverlayCanvasButtonSpec>,
    val rightShoulders: List<OverlayCanvasButtonSpec>,
    val dpadButtons: List<OverlayCanvasButtonSpec>,
    val dpadCluster: OverlayCanvasDpadClusterSpec?,
    val actionButtons: List<OverlayCanvasButtonSpec>,
    val centerButtons: List<OverlayCanvasButtonSpec>,
    val leftStick: OverlayCanvasStickSpec?,
    val rightStick: OverlayCanvasStickSpec?,
    val toggleDpad: OverlayCanvasDpadClusterSpec? = null
) {
    val allButtons: List<OverlayCanvasButtonSpec> = buildList {
        addAll(leftShoulders)
        addAll(rightShoulders)
        addAll(dpadButtons)
        addAll(actionButtons)
        addAll(centerButtons)
    }

    fun button(id: String): OverlayCanvasButtonSpec? = allButtons.firstOrNull { it.id == id }

    fun stick(id: String): OverlayCanvasStickSpec? = when (id) {
        leftStick?.id -> leftStick
        rightStick?.id -> rightStick
        else -> null
    }

}

fun buildOverlayCanvasLayout(
    canvasWidth: Dp,
    canvasHeight: Dp,
    density: Density,
    scaleFactor: Float,
    stickScaleFactor: Float,
    dpadOffset: Pair<Float, Float>,
    lstickOffset: Pair<Float, Float>,
    rstickOffset: Pair<Float, Float>,
    actionOffset: Pair<Float, Float>,
    lbtnOffset: Pair<Float, Float>,
    rbtnOffset: Pair<Float, Float>,
    centerOffset: Pair<Float, Float>,
    controlLayouts: Map<String, OverlayControlLayout>,
    safeLeftInset: Dp,
    safeRightInset: Dp,
    safeTopInset: Dp,
    safeBottomInset: Dp,
    previewMode: Boolean = false,
    platform: EmulationPlatform = EmulationPlatform.DREAMCAST
): OverlayCanvasLayout {
    val referenceCenterY = if (platform.usesPlatformTouchLayouts) {
        val reference = buildOverlayCanvasLayout(
            canvasWidth, canvasHeight, density, scaleFactor, stickScaleFactor,
            AppPreferences.DEFAULT_DPAD_OFFSET_X to AppPreferences.DEFAULT_DPAD_OFFSET_Y,
            AppPreferences.DEFAULT_LSTICK_OFFSET_X to AppPreferences.DEFAULT_LSTICK_OFFSET_Y,
            AppPreferences.DEFAULT_RSTICK_OFFSET_X to AppPreferences.DEFAULT_RSTICK_OFFSET_Y,
            AppPreferences.DEFAULT_ACTION_OFFSET_X to AppPreferences.DEFAULT_ACTION_OFFSET_Y,
            AppPreferences.DEFAULT_LBTN_OFFSET_X to AppPreferences.DEFAULT_LBTN_OFFSET_Y,
            AppPreferences.DEFAULT_RBTN_OFFSET_X to AppPreferences.DEFAULT_RBTN_OFFSET_Y,
            AppPreferences.DEFAULT_CENTER_OFFSET_X to AppPreferences.DEFAULT_CENTER_OFFSET_Y,
            AppPreferences.defaultOverlayControlLayouts((stickScaleFactor * 100f).toInt()),
            safeLeftInset, safeRightInset, safeTopInset, safeBottomInset, true, EmulationPlatform.DREAMCAST
        )
        (reference.actionButtons.minOf { it.y } + reference.actionButtons.maxOf { it.y + it.height }) / 2f
    } else 0.dp
    if (platform.isModel3) return buildModel3OverlayCanvasLayout(
        canvasWidth, canvasHeight, density, scaleFactor, stickScaleFactor, controlLayouts,
        safeLeftInset, safeRightInset, safeTopInset, safeBottomInset,
        dpadOffset, lstickOffset, rstickOffset, actionOffset, centerOffset, previewMode, referenceCenterY
    )
    if (platform.usesPlatformTouchLayouts) return buildSegaOverlayCanvasLayout(
        platform, canvasWidth, canvasHeight, density, scaleFactor, controlLayouts,
        safeLeftInset, safeRightInset, safeTopInset, safeBottomInset,
        dpadOffset, actionOffset, centerOffset, previewMode, referenceCenterY
    )
    fun pxToDp(value: Float): Dp = with(density) { value.toDp() }

    val isLandscape = canvasWidth >= canvasHeight

    fun layoutFor(id: String, defaultScale: Int = 100): OverlayControlLayout {
        return controlLayouts[id]
            ?: AppPreferences.defaultOverlayControlLayouts(defaultScale)[id]
            ?: OverlayControlLayout(scale = defaultScale)
    }

    val leftStickLayout = layoutFor("left_stick", (stickScaleFactor * 100f).toInt())
    val rightStickLayout = layoutFor("right_stick", (stickScaleFactor * 100f).toInt())
    val extraDpadLayout = layoutFor("dpad_cluster")
    val responsiveScale = calculateOverlayResponsiveScale(
        canvasWidth = canvasWidth,
        canvasHeight = canvasHeight,
        safeLeftInset = safeLeftInset,
        safeRightInset = safeRightInset,
        safeTopInset = safeTopInset,
        safeBottomInset = safeBottomInset,
        requestedScale = scaleFactor,
        stickScale = stickScaleFactor,
        extraDpadVisible = extraDpadLayout.visible,
        leftStickVisible = leftStickLayout.visible,
        leftStickFootprintScale = if (leftStickLayout.surfaceOnly) {
            (leftStickLayout.widthScale / 100f).coerceAtLeast(1f)
        } else {
            1f
        },
        rightStickVisible = rightStickLayout.visible,
        rightStickFootprintScale = if (rightStickLayout.surfaceOnly) {
            (rightStickLayout.widthScale / 100f).coerceAtLeast(1f)
        } else {
            1f
        },
        isLandscape = isLandscape
    )
    val dpadSize = ((if (isLandscape) 130 else 150) * responsiveScale).dp
    val actionSize = ((if (isLandscape) 130 else 150) * responsiveScale).dp
    val analogSize = ((if (isLandscape) 120 else 140) * responsiveScale * stickScaleFactor).dp
    val shoulderW = ((if (isLandscape) 65 else 72) * responsiveScale).dp
    val shoulderH = ((if (isLandscape) 32 else 36) * responsiveScale).dp
    val centerW = ((if (isLandscape) 60 else 68) * responsiveScale).dp
    val centerH = ((if (isLandscape) 26 else 30) * responsiveScale).dp
    val wideCenterW = centerW * 1.2f
    val centerInlineGap = (if (isLandscape) OverlayCenterInlineGapLandscape else OverlayCenterInlineGapPortrait) * responsiveScale
    val actionGap = (if (isLandscape) OverlayActionGapLandscape else OverlayActionGapPortrait) * responsiveScale
    val dpadGeometry = overlayDpadCrossGeometry(dpadSize.value, isLandscape)
    val dpadButtonSize = dpadGeometry.tile.dp
    val actionButtonSize = actionSize / 3.1f
    val dpadStep = dpadGeometry.step.dp
    val actionStep = overlayClusterStep(actionButtonSize, actionGap)
    val dpadClusterExtent = dpadGeometry.extent.dp
    val actionClusterExtent = actionStep + actionButtonSize
    val extraDpadSize = dpadClusterExtent * (extraDpadLayout.scale / 100f)
    val dpadCenterOffset = dpadGeometry.centerOffset.dp
    val actionCenterOffset = (actionClusterExtent - actionButtonSize) / 2f
    val edgePadding = (if (isLandscape) 16.dp else 10.dp) * responsiveScale
    // Shoulder buttons used to hug the cutout/system-bar edge, which made the whole
    // controller look top-heavy and uncomfortable to reach on tall phones. Keep a
    // deliberate, scale-aware breathing zone.
    val verticalPadding = (if (isLandscape) 22.dp else 16.dp) * responsiveScale
    // Each side honors only its own inset: a camera cutout on one edge shifts the
    // controls next to it without dragging the opposite side inward.
    val edgePadStart = safeLeftInset + edgePadding
    val edgePadEnd = safeRightInset + edgePadding
    val edgePadTop = safeTopInset + verticalPadding
    val contentBottom = canvasHeight - safeBottomInset - verticalPadding
    val sectionGap = 12.dp * responsiveScale

    fun customOffset(
        offset: Pair<Float, Float>,
        defaultX: Float,
        defaultY: Float
    ): Pair<Dp, Dp> =
        pxToDp(offset.first - defaultX) to pxToDp(offset.second - defaultY)

    val dpadAdjustment = customOffset(
        dpadOffset,
        AppPreferences.DEFAULT_DPAD_OFFSET_X,
        AppPreferences.DEFAULT_DPAD_OFFSET_Y
    )
    val leftStickAdjustment = customOffset(
        lstickOffset,
        AppPreferences.DEFAULT_LSTICK_OFFSET_X,
        AppPreferences.DEFAULT_LSTICK_OFFSET_Y
    )
    val rightStickAdjustment = customOffset(
        rstickOffset,
        AppPreferences.DEFAULT_RSTICK_OFFSET_X,
        AppPreferences.DEFAULT_RSTICK_OFFSET_Y
    )
    val actionAdjustment = customOffset(
        actionOffset,
        AppPreferences.DEFAULT_ACTION_OFFSET_X,
        AppPreferences.DEFAULT_ACTION_OFFSET_Y
    )
    val leftShoulderAdjustment = customOffset(
        lbtnOffset,
        AppPreferences.DEFAULT_LBTN_OFFSET_X,
        AppPreferences.DEFAULT_LBTN_OFFSET_Y
    )
    val rightShoulderAdjustment = customOffset(
        rbtnOffset,
        AppPreferences.DEFAULT_RBTN_OFFSET_X,
        AppPreferences.DEFAULT_RBTN_OFFSET_Y
    )
    val centerAdjustment = customOffset(
        centerOffset,
        AppPreferences.DEFAULT_CENTER_OFFSET_X,
        AppPreferences.DEFAULT_CENTER_OFFSET_Y
    )

    val leftStickSize = analogSize * (leftStickLayout.scale / (stickScaleFactor * 100f).coerceAtLeast(1f))
    val leftStickPanelWidth = if (leftStickLayout.surfaceOnly) {
        leftStickSize * (leftStickLayout.widthScale / 100f).coerceAtLeast(1f)
    } else {
        leftStickSize
    }
    // Use the base analog size for the row height so scaling one control never pushes
    // its neighbours around the canvas. Each control still grows around its own slot.
    val primaryExtent = maxOf(dpadClusterExtent, actionClusterExtent, analogSize)
    val centerBaseY = contentBottom - centerH + centerAdjustment.second
    val primaryTop = centerBaseY - sectionGap - primaryExtent

    fun buttonSpec(
        id: String,
        width: Dp,
        height: Dp,
        baseX: Dp,
        baseY: Dp,
        shape: Shape,
        visible: Boolean
    ): OverlayCanvasButtonSpec {
        val layout = layoutFor(id)
        val actualWidth = width * (layout.scale / 100f)
        val actualHeight = height * (layout.scale / 100f)
        val currentBaseX = when {
            id == "r1" || id == "r2" -> baseX - (actualWidth - width)
            else -> baseX
        }
        return OverlayCanvasButtonSpec(
            id = id,
            drawableRes = requireNotNull(overlayDrawableForControl(id)),
            width = actualWidth,
            height = actualHeight,
            baseX = currentBaseX,
            baseY = baseY,
            x = currentBaseX + pxToDp(layout.offset.first),
            y = baseY + pxToDp(layout.offset.second),
            shape = shape,
            opacity = layout.opacity,
            visible = visible && layout.visible
        )
    }

    val shoulderStackHeight = shoulderH
    val shoulderRowBaseY = if (isLandscape) {
        maxOf(edgePadTop, primaryTop - sectionGap - shoulderStackHeight)
    } else {
        edgePadTop
    }
    val leftShoulderBaseX = edgePadStart + leftShoulderAdjustment.first
    val leftShoulderBaseY = shoulderRowBaseY + leftShoulderAdjustment.second
    val leftShoulders = listOf(
        buttonSpec(
            id = "l1",
            width = shoulderW,
            height = shoulderH,
            baseX = leftShoulderBaseX,
            baseY = leftShoulderBaseY,
            shape = RoundedCornerShape(10.dp),
            visible = true
        )
    )

    val rightShoulderColumnBaseX = canvasWidth - edgePadEnd + rightShoulderAdjustment.first - shoulderW
    val rightShoulderBaseY = shoulderRowBaseY + rightShoulderAdjustment.second
    val rightShoulders = listOf(
        buttonSpec(
            id = "r1",
            width = shoulderW,
            height = shoulderH,
            baseX = rightShoulderColumnBaseX,
            baseY = rightShoulderBaseY,
            shape = RoundedCornerShape(10.dp),
            visible = true
        )
    )

    val leftStickBase = (primaryExtent - leftStickSize) / 2f
    val primaryControlGap = (if (isLandscape) {
        OverlayPrimaryControlGapLandscape
    } else {
        OverlayPrimaryControlGapPortrait
    }) * responsiveScale
    // The left stick keeps its slot next to the D-pad position even when the D-pad is
    // hidden, so toggling one control's visibility never makes another jump across
    // the canvas (and the editor preview stays stable while arranging controls).
    // The slot is based on the unscaled D-pad footprint: scaling the extra D-pad must
    // not push the left stick sideways.
    val leftStickRowStart = edgePadStart + dpadClusterExtent + primaryControlGap
    val leftStickBaseY = primaryTop + leftStickBase
    val leftStick = OverlayCanvasStickSpec(
        id = "left_stick",
        size = leftStickSize,
        widthScale = leftStickLayout.widthScale,
        baseX = leftStickRowStart + (leftStickPanelWidth - leftStickSize) / 2f + leftStickAdjustment.first,
        baseY = leftStickBaseY + leftStickAdjustment.second,
        x = leftStickRowStart + (leftStickPanelWidth - leftStickSize) / 2f + leftStickAdjustment.first + pxToDp(leftStickLayout.offset.first),
        y = leftStickBaseY + leftStickAdjustment.second + pxToDp(leftStickLayout.offset.second),
        opacity = leftStickLayout.opacity,
        visible = leftStickLayout.visible
    )

    val toggleDpadLayout = layoutFor("dpad_toggle")
    // The automatic D-pad only appears when no other left-side input is active. The
    // stick-toggle D-pad already provides directional input, so showing both made the
    // controls overlap into a jumble.
    val showDpad = !leftStickLayout.visible && !extraDpadLayout.visible && !toggleDpadLayout.visible
    val dpadClusterLeft = edgePadStart + dpadAdjustment.first
    val dpadClusterTop = primaryTop + (primaryExtent - dpadClusterExtent) / 2f + dpadAdjustment.second
    val dpadButtons = listOf(
        buttonSpec(
            id = "dpad_up",
            width = dpadButtonSize,
            height = dpadButtonSize,
            baseX = dpadClusterLeft + dpadCenterOffset,
            baseY = dpadClusterTop,
            shape = RoundedCornerShape(8.dp),
            visible = showDpad
        ),
        buttonSpec(
            id = "dpad_down",
            width = dpadButtonSize,
            height = dpadButtonSize,
            baseX = dpadClusterLeft + dpadCenterOffset,
            baseY = dpadClusterTop + dpadStep,
            shape = RoundedCornerShape(8.dp),
            visible = showDpad
        ),
        buttonSpec(
            id = "dpad_left",
            width = dpadButtonSize,
            height = dpadButtonSize,
            baseX = dpadClusterLeft,
            baseY = dpadClusterTop + dpadCenterOffset,
            shape = RoundedCornerShape(8.dp),
            visible = showDpad
        ),
        buttonSpec(
            id = "dpad_right",
            width = dpadButtonSize,
            height = dpadButtonSize,
            baseX = dpadClusterLeft + dpadStep,
            baseY = dpadClusterTop + dpadCenterOffset,
            shape = RoundedCornerShape(8.dp),
            visible = showDpad
        )
    )

    // Arrows inside the extra D-pad can be moved anywhere on the canvas by the layout
    // editor. Offsets stay raw; the block surface grows around them so moved arrows
    // remain fully touchable at runtime.
    fun dpadClusterDirectionOffsets(): Map<OverlayDpadDirection, DpOffset> =
        OverlayDpadDirection.entries.associateWith { direction ->
            val controlId = when (direction) {
                OverlayDpadDirection.Up -> "dpad_up"
                OverlayDpadDirection.Down -> "dpad_down"
                OverlayDpadDirection.Left -> "dpad_left"
                OverlayDpadDirection.Right -> "dpad_right"
            }
            val controlLayout = layoutFor(controlId)
            DpOffset(
                x = pxToDp(controlLayout.offset.first),
                y = pxToDp(controlLayout.offset.second)
            )
        }

    val extraDpadBaseY = primaryTop + (primaryExtent - extraDpadSize) / 2f
    val dpadClusterOffsets = dpadClusterDirectionOffsets()
    val dpadCluster = OverlayCanvasDpadClusterSpec(
        id = "dpad_cluster",
        size = extraDpadSize,
        baseX = dpadClusterLeft,
        baseY = extraDpadBaseY,
        x = dpadClusterLeft + pxToDp(extraDpadLayout.offset.first),
        y = extraDpadBaseY + pxToDp(extraDpadLayout.offset.second),
        opacity = extraDpadLayout.opacity,
        visible = extraDpadLayout.visible,
        directionOffsets = dpadClusterOffsets,
        surface = overlayDpadClusterSurface(extraDpadSize, dpadClusterOffsets)
    )

    val actionClusterLeft = canvasWidth - edgePadEnd - actionClusterExtent + actionAdjustment.first
    val actionClusterTop = primaryTop + (primaryExtent - actionClusterExtent) / 2f + actionAdjustment.second
    // Dreamcast face button diamond, matching the real controller: Y at the
    // top, X on the left, B on the right and A at the bottom.
    val actionButtons = listOf(
        buttonSpec(
            id = "y",
            width = actionButtonSize,
            height = actionButtonSize,
            baseX = actionClusterLeft + actionCenterOffset,
            baseY = actionClusterTop,
            shape = CircleShape,
            visible = true
        ),
        buttonSpec(
            id = "a",
            width = actionButtonSize,
            height = actionButtonSize,
            baseX = actionClusterLeft + actionCenterOffset,
            baseY = actionClusterTop + actionStep,
            shape = CircleShape,
            visible = true
        ),
        buttonSpec(
            id = "x",
            width = actionButtonSize,
            height = actionButtonSize,
            baseX = actionClusterLeft,
            baseY = actionClusterTop + actionCenterOffset,
            shape = CircleShape,
            visible = true
        ),
        buttonSpec(
            id = "b",
            width = actionButtonSize,
            height = actionButtonSize,
            baseX = actionClusterLeft + actionStep,
            baseY = actionClusterTop + actionCenterOffset,
            shape = CircleShape,
            visible = true
        )
    )

    val centerAnchorX = canvasWidth / 2f + centerAdjustment.first
    val gunControlIds = listOf("gun_trigger", "gun_pedal", "gun_reload", "gun_recalibrate")

    val selectLayout = layoutFor("select")
    val toggleLayout = layoutFor("left_input_toggle")
    val startLayout = layoutFor("start")
    val selectBaseWidth = wideCenterW
    val toggleBaseSize = centerH
    val startBaseWidth = wideCenterW
    val selectWidth = selectBaseWidth * (selectLayout.scale / 100f)
    val toggleSize = toggleBaseSize * (toggleLayout.scale / 100f)
    val startWidth = startBaseWidth * (startLayout.scale / 100f)
    // Slots keep their base width so scaling one centre button never drags its
    // neighbours along the row; each button expands around its own slot instead.
    val coreCenterItems = buildList {
        if (selectLayout.visible) add("select" to selectBaseWidth)
        if (startLayout.visible) add("start" to startBaseWidth)
        if (toggleLayout.visible) add("left_input_toggle" to toggleBaseSize)
    }
    val coreCenterWidths = coreCenterItems.map { it.second }

    fun centerBaseWidthFor(id: String): Dp = when (id) {
        "select", "start", "coin", "test", "service",
        "gun_trigger", "gun_pedal", "gun_reload", "gun_recalibrate" -> wideCenterW
        "left_input_toggle" -> toggleBaseSize
        else -> 0.dp
    }

    fun centerSlotShift(id: String, width: Dp): Dp = (centerBaseWidthFor(id) - width) / 2f

    fun centerNudgeX(id: String): Dp = when (id) {
        "select" -> OverlayCenterSelectOpticalNudgeX
        "start" -> OverlayCenterStartOpticalNudgeX
        else -> 0.dp
    }

    fun centerNudgeY(id: String): Dp = when (id) {
        "left_input_toggle" -> OverlayCenterToggleOpticalNudgeY
        // Arcade service switches sit on a row directly above Start.
        "coin", "test", "service" -> -(centerH + centerInlineGap)
        // Gun controls have their own row above the cabinet service switches.
        in gunControlIds -> -(centerH + centerInlineGap) * 2f
        else -> 0.dp
    }

    fun coreCenterBaseX(id: String): Dp? {
        val index = coreCenterItems.indexOfFirst { it.first == id }
        return if (index >= 0) {
            centerAnchorX + overlayInlineGroupOffset(coreCenterWidths, centerInlineGap, index) + centerNudgeX(id)
        } else {
            null
        }
    }

    val fallbackCoreWidths = listOf(selectBaseWidth, startBaseWidth, toggleBaseSize)

    fun fallbackCenterX(id: String): Dp {
        return when (id) {
            "select" -> centerAnchorX + overlayInlineGroupOffset(fallbackCoreWidths, centerInlineGap, 0) + OverlayCenterSelectOpticalNudgeX
            "start" -> centerAnchorX + overlayInlineGroupOffset(fallbackCoreWidths, centerInlineGap, 1) + OverlayCenterStartOpticalNudgeX
            "left_input_toggle" -> centerAnchorX + overlayInlineGroupOffset(fallbackCoreWidths, centerInlineGap, 2)
            "coin" -> centerAnchorX - (centerInlineGap + wideCenterW)
            "test" -> centerAnchorX
            "service" -> centerAnchorX + (centerInlineGap + wideCenterW)
            in gunControlIds -> centerAnchorX + overlayInlineGroupOffset(
                widths = List(gunControlIds.size) { wideCenterW },
                gap = centerInlineGap,
                index = gunControlIds.indexOf(id)
            )
            else -> centerAnchorX
        }
    }

    fun centerButtonSpec(
        id: String,
        width: Dp,
        height: Dp,
        visible: Boolean,
        shape: Shape
    ): OverlayCanvasButtonSpec {
        val layout = layoutFor(id)
        val baseX = (coreCenterBaseX(id) ?: fallbackCenterX(id)) + centerSlotShift(id, width)
        val baseY = centerBaseY + centerNudgeY(id) + (centerH - height) / 2f
        return OverlayCanvasButtonSpec(
            id = id,
            drawableRes = requireNotNull(overlayDrawableForControl(id)),
            width = width,
            height = height,
            baseX = baseX,
            baseY = baseY,
            x = baseX + pxToDp(layout.offset.first),
            y = baseY + pxToDp(layout.offset.second),
            shape = shape,
            opacity = layout.opacity,
            visible = visible && layout.visible
        )
    }

    val centerButtons = listOf(
        centerButtonSpec(
            id = "select",
            width = selectWidth,
            height = centerH * (selectLayout.scale / 100f),
            visible = previewMode || selectLayout.visible,
            shape = RoundedCornerShape(8.dp)
        ),
        centerButtonSpec(
            id = "coin",
            width = wideCenterW * (layoutFor("coin").scale / 100f),
            height = centerH * (layoutFor("coin").scale / 100f),
            visible = previewMode || layoutFor("coin").visible,
            shape = RoundedCornerShape(8.dp)
        ),
        centerButtonSpec(
            id = "test",
            width = wideCenterW * (layoutFor("test").scale / 100f),
            height = centerH * (layoutFor("test").scale / 100f),
            visible = previewMode || layoutFor("test").visible,
            shape = RoundedCornerShape(8.dp)
        ),
        centerButtonSpec(
            id = "service",
            width = wideCenterW * (layoutFor("service").scale / 100f),
            height = centerH * (layoutFor("service").scale / 100f),
            visible = previewMode || layoutFor("service").visible,
            shape = RoundedCornerShape(8.dp)
        ),
        centerButtonSpec(
            id = "left_input_toggle",
            width = toggleSize,
            height = toggleSize,
            visible = previewMode || toggleLayout.visible,
            shape = CircleShape
        ),
        centerButtonSpec(
            id = "start",
            width = startWidth,
            height = centerH * (startLayout.scale / 100f),
            visible = previewMode || startLayout.visible,
            shape = RoundedCornerShape(8.dp)
        ),
    ) + gunControlIds.map { id ->
        val control = layoutFor(id)
        centerButtonSpec(
            id = id,
            width = wideCenterW * (control.scale / 100f),
            height = centerH * (control.scale / 100f),
            visible = previewMode || control.visible,
            shape = RoundedCornerShape(8.dp)
        )
    }

    val rightStickSize = analogSize * (rightStickLayout.scale / (stickScaleFactor * 100f).coerceAtLeast(1f))
    val rightStickPanelWidth = if (rightStickLayout.surfaceOnly) {
        rightStickSize * (rightStickLayout.widthScale / 100f).coerceAtLeast(1f)
    } else {
        rightStickSize
    }
    val rightStickGap = primaryControlGap
    val horizontalRightStick = isLandscape
    val defaultRightStickPanelX = if (horizontalRightStick) {
        actionClusterLeft - rightStickGap - rightStickPanelWidth
    } else {
        actionClusterLeft + (actionClusterExtent - rightStickPanelWidth) / 2f
    }
    val defaultRightStickBaseX = defaultRightStickPanelX + (rightStickPanelWidth - rightStickSize) / 2f
    val defaultRightStickBaseY = if (horizontalRightStick) {
        primaryTop + primaryExtent - rightStickSize
    } else {
        primaryTop - rightStickGap - rightStickSize
    }
    val rightStickBaseX = defaultRightStickBaseX + rightStickAdjustment.first
    val rightStickBaseY = defaultRightStickBaseY + rightStickAdjustment.second
    val rightStick = OverlayCanvasStickSpec(
        id = "right_stick",
        size = rightStickSize,
        widthScale = rightStickLayout.widthScale,
        baseX = rightStickBaseX,
        baseY = rightStickBaseY,
        x = rightStickBaseX + pxToDp(rightStickLayout.offset.first),
        y = rightStickBaseY + pxToDp(rightStickLayout.offset.second),
        opacity = rightStickLayout.opacity,
        visible = rightStickLayout.visible
    )

    // Dedicated toggle D-pad: it replaces the left stick. It shares the stick's
    // position and size, so switching between the stick and the D-pad in-game never
    // teleports the control to its default slot. Moving the stick in the layout
    // editor therefore moves both, and users only maintain one position.
    val toggleDpad = OverlayCanvasDpadClusterSpec(
        id = "dpad_toggle",
        size = leftStick.size,
        baseX = leftStick.x,
        baseY = leftStick.y,
        x = leftStick.x,
        y = leftStick.y,
        opacity = toggleDpadLayout.opacity,
        visible = toggleDpadLayout.visible,
        replacesStickId = leftStick.id
    )

    return OverlayCanvasLayout(
        leftShoulders = leftShoulders,
        rightShoulders = rightShoulders,
        dpadButtons = dpadButtons.filter { previewMode || it.visible },
        dpadCluster = dpadCluster.takeIf { previewMode || it.visible },
        actionButtons = actionButtons,
        centerButtons = centerButtons.filter { previewMode || it.visible },
        leftStick = leftStick.takeIf { previewMode || it.visible },
        rightStick = rightStick.takeIf { previewMode || it.visible },
        toggleDpad = toggleDpad.takeIf { it.visible }
    )
}
