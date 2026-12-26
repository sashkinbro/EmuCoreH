// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.core

/** Serializes host visibility with starting audio, without taking the core lifecycle lock. */
internal class HostPlaybackGate {
    @Volatile var isForeground: Boolean = true
        private set

    /** Called on the main thread only; an unchanged state does not wait for audio that is starting. */
    fun setForeground(foreground: Boolean, pauseOutput: () -> Unit) {
        if (isForeground != foreground) change(foreground, pauseOutput)
    }

    @Synchronized private fun change(foreground: Boolean, pauseOutput: () -> Unit) {
        isForeground = foreground
        if (!foreground) pauseOutput()
    }

    @Synchronized fun runIfForeground(playOutput: () -> Unit): Boolean {
        if (!isForeground) return false
        playOutput()
        return true
    }
}
