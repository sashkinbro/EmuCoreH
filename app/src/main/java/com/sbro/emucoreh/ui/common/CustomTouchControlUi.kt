// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.ui.common

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import com.sbro.emucoreh.ui.theme.style.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.sbro.emucoreh.ui.theme.style.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import com.sbro.emucoreh.R
import com.sbro.emucoreh.data.CustomTouchControl
import com.sbro.emucoreh.data.CustomTouchControlContent
import com.sbro.emucoreh.data.CustomTouchControlShape
import com.sbro.emucoreh.core.EmulationPlatform
import com.sbro.emucoreh.data.SegaTouchLayouts
import com.sbro.emucoreh.ui.theme.neon.neonShape

val OverlayCustomControlSelectionColor = Color(0xFF7CC8FF).copy(alpha = 0.9f)

fun CustomTouchControl.composeShape(): Shape = when (shape) {
    CustomTouchControlShape.CIRCLE -> CircleShape
    CustomTouchControlShape.ROUNDED -> RoundedCornerShape(cornerDp.dp)
    CustomTouchControlShape.SQUARE -> RoundedCornerShape(0.dp)
    CustomTouchControlShape.PILL -> RoundedCornerShape(50)
}

@Composable
fun actionLabel(actionId: String): String = stringResource(when (actionId) {
    "up" -> R.string.settings_gamepad_action_dpad_up
    "down" -> R.string.settings_gamepad_action_dpad_down
    "left" -> R.string.settings_gamepad_action_dpad_left
    "right" -> R.string.settings_gamepad_action_dpad_right
    "a" -> R.string.settings_gamepad_action_dc_a
    "b" -> R.string.settings_gamepad_action_dc_b
    "x" -> R.string.settings_gamepad_action_dc_x
    "y" -> R.string.settings_gamepad_action_dc_y
    "triangle" -> R.string.settings_gamepad_action_triangle
    "cross" -> R.string.settings_gamepad_action_cross
    "square" -> R.string.settings_gamepad_action_square
    "circle" -> R.string.settings_gamepad_action_circle
    "l1" -> R.string.settings_gamepad_action_l1
    "l2" -> R.string.settings_gamepad_action_l2
    "r1" -> R.string.settings_gamepad_action_r1
    "r2" -> R.string.settings_gamepad_action_r2
    "l3" -> R.string.settings_gamepad_action_l3
    "r3" -> R.string.settings_gamepad_action_r3
    "select" -> R.string.settings_gamepad_action_select
    "coin" -> R.string.settings_gamepad_action_coin
    "test" -> R.string.settings_gamepad_action_test
    "service" -> R.string.settings_gamepad_action_service
    "gun_trigger" -> R.string.settings_gamepad_action_gun_trigger
    "gun_pedal" -> R.string.settings_gamepad_action_gun_pedal
    "gun_reload" -> R.string.settings_gamepad_action_gun_reload
    "gun_recalibrate" -> R.string.settings_gamepad_action_gun_recalibrate
    "start" -> R.string.settings_gamepad_action_start
    "fast_forward" -> R.string.emulation_fast_forward
    "walk" -> R.string.controls_action_walk
    "open_guide" -> R.string.guide_open
    else -> R.string.settings_gamepad_section
})

@DrawableRes
fun actionDrawableRes(actionId: String): Int? = when (actionId) {
    "up" -> R.drawable.ic_controller_up_button
    "down" -> R.drawable.ic_controller_down_button
    "left" -> R.drawable.ic_controller_left_button
    "right" -> R.drawable.ic_controller_right_button
    else -> overlayDrawableForControl(actionId)
}

@Composable
fun CustomControlVisual(
    control: CustomTouchControl,
    pressed: Boolean,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    labelOverride: String? = null
) {
    val shape = control.composeShape()
    val opacity = control.opacity / 100f
    val transformModifier = Modifier
        .fillMaxSize()
        .scale(if (pressed) control.pressedScalePercent / 100f else 1f)
        .rotate(control.rotationDegrees.toFloat())
    Box(modifier = modifier) {
        Surface(
            modifier = transformModifier,
            shape = shape,
            color = Color(control.fillColor).copy(alpha = Color(control.fillColor).alpha * opacity),
            contentColor = Color(control.contentColor).copy(alpha = opacity),
            shadowElevation = control.shadowElevationDp.dp,
            border = control.borderWidthDp.takeIf { it > 0f }?.let {
                BorderStroke(
                    it.dp,
                    Color(control.borderColor).copy(alpha = Color(control.borderColor).alpha * opacity)
                )
            }
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (control.content != CustomTouchControlContent.NONE) {
                    Text(
                        text = if (control.content == CustomTouchControlContent.SYMBOL) {
                            labelOverride ?: CustomTouchControl.defaultLabelFor(control.actionId)
                        } else {
                            control.label
                        },
                        modifier = Modifier.scale(control.contentScalePercent / 100f),
                        color = Color(control.contentColor).copy(alpha = opacity),
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
        if (selected) {
            Box(
                modifier = transformModifier.border(
                    width = 2.dp,
                    color = OverlayCustomControlSelectionColor,
                    shape = shape
                )
            )
        }
    }
}

@Composable
fun ActionSelector(
    selectedActionId: String?,
    excludedActionId: String? = null,
    allowNone: Boolean = false,
    testTagPrefix: String? = null,
    horizontalContentPadding: Dp = 0.dp,
    platform: EmulationPlatform = EmulationPlatform.DREAMCAST,
    onSelect: (String?) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth()
            .fullBleedScrollViewport(horizontalContentPadding)
            .fadingHorizontalScroll(rememberScrollState())
            .padding(horizontal = horizontalContentPadding)
            .tvFocusGroup(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (allowNone) {
            FilterChip(
                selected = selectedActionId == null,
                onClick = { onSelect(null) },
                label = { Text(stringResource(R.string.touch_control_creator_none), maxLines = 1, softWrap = false) },
                leadingIcon = if (selectedActionId == null) {
                    { Icon(Icons.Rounded.Check, contentDescription = null) }
                } else {
                    null
                },
                shape = neonShape(14.dp),
                colors = premiumFilterChipColors(),
                modifier = Modifier.actionChipTestTag(testTagPrefix, "none")
            )
        }
        CustomTouchControl.ALLOWED_ACTION_IDS
            .filterNot { (!platform.isModel3 && !platform.isSaturn && it in setOf("l2", "r2")) || (!platform.isModel3 && it in setOf("l3", "r3")) }
            .filter { !platform.usesPlatformTouchLayouts || SegaTouchLayouts.keyCode(platform, it) != null }
            .filterNot { it == excludedActionId || (platform.usesPlatformTouchLayouts && excludedActionId != null &&
                SegaTouchLayouts.canonicalId(it) == SegaTouchLayouts.canonicalId(excludedActionId)) }
            .distinctBy { if (platform.usesPlatformTouchLayouts) SegaTouchLayouts.canonicalId(it) else it }
            .forEach { action ->
                FilterChip(
                    selected = selectedActionId == action || (platform.usesPlatformTouchLayouts && selectedActionId != null &&
                        SegaTouchLayouts.canonicalId(selectedActionId) == SegaTouchLayouts.canonicalId(action)),
                    onClick = { onSelect(action) },
                    label = { Text(
                        SegaTouchLayouts.label(platform, action) ?: actionLabel(action),
                        maxLines = 1, softWrap = false
                    ) },
                    leadingIcon = if (selectedActionId == action) {
                        { Icon(Icons.Rounded.Check, contentDescription = null) }
                    } else {
                        null
                    },
                    shape = neonShape(14.dp),
                    colors = premiumFilterChipColors(),
                    modifier = Modifier.actionChipTestTag(testTagPrefix, action)
                )
            }
    }
}

private fun Modifier.actionChipTestTag(prefix: String?, action: String): Modifier =
    if (prefix == null) this else testTag("${prefix}_$action")
