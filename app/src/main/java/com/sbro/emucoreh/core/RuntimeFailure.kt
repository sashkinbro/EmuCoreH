// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later


package com.sbro.emucoreh.core

/** Host diagnostic, retained until explicit shutdown or the next session. */
data class RuntimeFailure(val detail: String)
