// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.ui.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.sbro.emucoreh.data.PerGameSettings

/** The settings of one game while the user edits them. Each save gives the screen a new draft. */
internal class GameSettingsDraft(stored: PerGameSettings) {
    var value by mutableStateOf(stored)
        private set
    private var changed = false

    fun change(next: PerGameSettings) {
        value = next
        changed = true
    }

    /** Null if the user has changed nothing, or has gone on editing while [write] was at work. */
    suspend fun <T : Any> save(write: suspend (PerGameSettings) -> T): T? {
        if (!changed) return null
        val saving = value
        return write(saving).takeIf { value == saving }
    }
}
