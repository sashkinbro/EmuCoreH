// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.ui.profile

import com.sbro.emucoreh.data.igdb.arcadeBiosPlatform
import com.sbro.emucoreh.data.igdb.catalogPlatformName

/** Legacy arcade records need a verified cabinet identity, never a Dreamcast title guess. */
internal fun profileCatalogScope(
    platform: String?,
    arcade: Boolean,
    serial: String?,
    findArcadeBios: (String) -> String?
): String? {
    if (!platform.isNullOrBlank()) return catalogPlatformName(platform)
    if (!arcade) return catalogPlatformName(null)
    val key = serial?.trim()?.takeIf(String::isNotBlank) ?: return null
    return arcadeBiosPlatform(findArcadeBios(key))
}
