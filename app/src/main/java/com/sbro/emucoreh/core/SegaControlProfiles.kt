// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.core

import android.content.Context
import android.view.KeyEvent
import org.json.JSONObject

object SegaControlProfiles {
    private val MODEL_3_ACTIONS = setOf("cross", "circle", "square", "triangle", "l1", "r1", "l2", "r2", "l3", "r3", "select", "start", "dpad_up", "dpad_down", "dpad_left", "dpad_right", "quick_save", "quick_load", "fast_forward",
        "left_stick_up", "left_stick_down", "left_stick_left", "left_stick_right",
        "right_stick_up", "right_stick_down", "right_stick_left", "right_stick_right", "walk")
    private val SATURN_ACTIONS = setOf("cross", "circle", "square", "triangle", "l1", "r1", "l2", "r2", "start", "dpad_up", "dpad_down", "dpad_left", "dpad_right", "quick_save", "quick_load", "fast_forward")
    private val EVERY_SEGA_PAD = setOf("cross", "circle", "dpad_up", "dpad_down", "dpad_left", "dpad_right", "quick_save", "quick_load", "fast_forward")
    private val SIX_BUTTON_PAD = setOf("square", "triangle", "l1", "r1", "select")

    fun supports(platform: EmulationPlatform, action: String): Boolean = when {
        platform.isModel3 -> action in MODEL_3_ACTIONS
        platform.isSaturn -> action in SATURN_ACTIONS
        !platform.usesPlatformTouchLayouts || action in EVERY_SEGA_PAD -> true
        action == "start" -> platform != EmulationPlatform.SG_1000
        else -> action in SIX_BUTTON_PAD &&
            (platform == EmulationPlatform.GENESIS || platform == EmulationPlatform.SEGA_CD || platform == EmulationPlatform.SEGA_32X)
    }

    private fun preferences(context: Context) = context.applicationContext.getSharedPreferences("sega_gamepad_profiles", Context.MODE_PRIVATE)

    /**
     * Only what the player has changed. A binding holds the code one pad sends, a default the button it
     * is printed on, so the defaults stay with [GamepadManager.mappableButtonActions].
     */
    fun load(context: Context, platform: EmulationPlatform): Map<Int, Map<String, Int>> = runCatching {
        val json = JSONObject(preferences(context).getString(platform.name, "{}") ?: "{}")
        json.keys().asSequence().mapNotNull { index ->
            val pad = index.toIntOrNull()?.takeIf { it in 0..3 } ?: return@mapNotNull null
            val values = json.getJSONObject(index)
            pad to values.keys().asSequence().filter { supports(platform, it) }.associateWith { values.getInt(it) }
        }.toMap()
    }.getOrDefault(emptyMap())

    fun resetAll(context: Context) {
        check(preferences(context).edit().clear().commit())
        if (CoreRuntime.platform.usesPlatformTouchLayouts) GamepadManager.refreshSegaProfile(CoreRuntime.platform)
    }

    fun save(context: Context, platform: EmulationPlatform, overrides: Map<Int, Map<String, Int>>) {
        if (!platform.usesPlatformTouchLayouts) return
        val json = JSONObject()
        overrides.forEach { (pad, bindings) -> json.put(pad.toString(), JSONObject(bindings.filterKeys { supports(platform, it) })) }
        preferences(context).edit().putString(platform.name, json.toString()).apply()
        GamepadManager.refreshSegaProfile(platform)
    }
}


/** True if the vector points in the direction of [key], one of the d-pad's key codes. */
internal fun pointsTo(key: Int, x: Float, y: Float): Boolean = when (key) {
    KeyEvent.KEYCODE_DPAD_LEFT -> x < -0.5f
    KeyEvent.KEYCODE_DPAD_RIGHT -> x > 0.5f
    KeyEvent.KEYCODE_DPAD_UP -> y < -0.5f
    KeyEvent.KEYCODE_DPAD_DOWN -> y > 0.5f
    else -> false
}
