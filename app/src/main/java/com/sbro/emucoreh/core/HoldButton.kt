// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.core

/**
 * True if a Start event goes to the hold detection (hold = fast forward) and not to the game as a
 * plain button. A release follows its own press, so changing the setting with Start held leaves
 * nothing pressed. [heldSources] is the bit mask of the inputs that hold Start there already.
 */
internal fun startUsesHold(pressed: Boolean, holdEnabled: Boolean, heldSources: Int, source: Int): Boolean =
    if (pressed) holdEnabled else heldSources and (1 shl source) != 0

/** One press cycle; generation tokens invalidate delayed callbacks after release or reset. */
internal class HoldButton {
    var pressed = false
        private set
    var active = false
        private set
    var generation = 0
        private set

    fun press(): Int? {
        if (pressed) return null
        pressed = true
        return ++generation
    }

    fun activate(token: Int): Boolean {
        if (!pressed || generation != token) return false
        active = true
        return true
    }

    fun release(): Boolean {
        val tap = pressed && !active
        pressed = false
        active = false
        ++generation
        return tap
    }

    fun reset() { release() }
}
