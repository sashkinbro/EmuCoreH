// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.data

internal object BundledCoreMetadata {
    /** Historical backup compatibility token, independent of informational core build labels. */
    const val BACKUP_COMPATIBILITY_VERSION = "1.0.0"
    // The public/cloud metadata field is limited to 40 characters; source revisions are in About.
    const val DISPLAY_VERSION = "ECH-DC/ECH-MD/ECH-M3/ECH-SS"
}
