// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.combine

/** Configuration can change while the retained Home owner keeps the same preference snapshot. */
internal fun <T> coverSettingsOnConfiguration(
    snapshots: Flow<T>,
    uiModes: Flow<Int>,
    resolve: (T) -> CoverDisplaySettings
): Flow<CoverDisplaySettings> = combine(snapshots, uiModes.distinctUntilChanged()) { snapshot, _ ->
    resolve(snapshot)
}.distinctUntilChanged()
