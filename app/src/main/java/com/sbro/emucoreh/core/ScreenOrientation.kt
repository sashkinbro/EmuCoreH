// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.core

import android.app.Activity
import java.util.EnumMap
import java.util.WeakHashMap

/**
 * The one place that turns the activity. Screens overlap while one replaces another, so a screen
 * that restored "the orientation from before" could turn the next one the wrong way.
 */
object ScreenOrientation {
    /** The later one wins. */
    enum class Owner { SHELL, GAME, CONTROLS_EDITOR }

    private class State(var base: Int) {
        val requests = EnumMap<Owner, Int>(Owner::class.java)
    }

    private val states = WeakHashMap<Activity, State>()

    /** The orientation the user chose for the app as a whole. */
    fun setBase(activity: Activity, orientation: Int) {
        stateOf(activity).base = orientation
        apply(activity)
    }

    fun request(activity: Activity?, owner: Owner, orientation: Int) {
        if (activity == null) return
        stateOf(activity).requests[owner] = orientation
        apply(activity)
    }

    fun release(activity: Activity?, owner: Owner) {
        if (activity == null || stateOf(activity).requests.remove(owner) == null) return
        // The next instance of the activity takes the orientation over and asks for its own.
        if (activity.isChangingConfigurations) return
        apply(activity)
    }

    private fun stateOf(activity: Activity): State =
        states.getOrPut(activity) { State(activity.requestedOrientation) }

    private fun apply(activity: Activity) {
        val state = stateOf(activity)
        val wanted = state.requests.values.lastOrNull() ?: state.base
        if (activity.requestedOrientation != wanted) activity.requestedOrientation = wanted
    }
}
