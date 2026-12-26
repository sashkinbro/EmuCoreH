// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.data.boxart

internal object BoxartRetryPolicy {
    fun nextSyncDelay(retryAtMillis: Long, nowMillis: Long): Long? =
        if (retryAtMillis <= 0L) null else (retryAtMillis - nowMillis).coerceAtLeast(60_000L)
}
