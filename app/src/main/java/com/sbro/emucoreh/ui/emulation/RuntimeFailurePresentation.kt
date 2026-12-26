// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later


package com.sbro.emucoreh.ui.emulation

import com.sbro.emucoreh.core.RuntimeFailure

internal fun EmulationUiState.shouldAutoSaveOnExit(gamePath: String?, failure: RuntimeFailure?): Boolean =
    autoSaveOnExit && gamePath != null && failure == null

internal fun EmulationUiState.withRuntimeFailure(failure: RuntimeFailure?): EmulationUiState =
    if (failure == null) this else copy(
        runtimeFailure = failure,
        isRunning = false,
        isStarting = false,
        isPaused = false,
        showMenu = false,
        isActionInProgress = false,
        actionLabel = null,
        statusMessage = null,
        toastMessage = null
    )

/** What the core reports about its speed, a few times a second. */
data class EmulationPerformance(
    val fps: String = "0",
    val overlayText: String = "",
    val speedPercent: Float = 100f,
    val speedLevel: EmulationSpeedLevel = EmulationSpeedLevel.Full
)

internal fun EmulationPerformance.withRuntimeFailure(failure: RuntimeFailure?): EmulationPerformance =
    if (failure == null) this else copy(fps = "0", overlayText = "")
