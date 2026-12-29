// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.ui.memorycards

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** The Dreamcast's memory card: the plug on top, a small screen, a cross and two buttons under it. */
internal val VmuIcon: ImageVector by lazy {
    ImageVector.Builder("Vmu", 24.dp, 24.dp, 24f, 24f).path(fill = SolidColor(Color.Black), pathFillType = PathFillType.EvenOdd) {
        // The body with the plug on top.
        moveTo(8f, 2f)
        lineTo(16f, 2f)
        lineTo(16f, 4.6f)
        lineTo(17f, 4.6f)
        curveTo(18.1f, 4.6f, 19f, 5.5f, 19f, 6.6f)
        lineTo(19f, 20f)
        curveTo(19f, 21.1f, 18.1f, 22f, 17f, 22f)
        lineTo(7f, 22f)
        curveTo(5.9f, 22f, 5f, 21.1f, 5f, 20f)
        lineTo(5f, 6.6f)
        curveTo(5f, 5.5f, 5.9f, 4.6f, 7f, 4.6f)
        lineTo(8f, 4.6f)
        close()
        // The contacts of the plug.
        for (x in listOf(9.4f, 13.4f)) {
            moveTo(x, 2.9f)
            lineTo(x + 1.2f, 2.9f)
            lineTo(x + 1.2f, 4.2f)
            lineTo(x, 4.2f)
            close()
        }
        // The screen.
        moveTo(8f, 6.6f)
        lineTo(16f, 6.6f)
        curveTo(16.5f, 6.6f, 16.9f, 7f, 16.9f, 7.5f)
        lineTo(16.9f, 12.7f)
        curveTo(16.9f, 13.2f, 16.5f, 13.6f, 16f, 13.6f)
        lineTo(8f, 13.6f)
        curveTo(7.5f, 13.6f, 7.1f, 13.2f, 7.1f, 12.7f)
        lineTo(7.1f, 7.5f)
        curveTo(7.1f, 7f, 7.5f, 6.6f, 8f, 6.6f)
        close()
        // The cross.
        moveTo(8.9f, 15.6f)
        lineTo(10.5f, 15.6f)
        lineTo(10.5f, 17f)
        lineTo(11.9f, 17f)
        lineTo(11.9f, 18.6f)
        lineTo(10.5f, 18.6f)
        lineTo(10.5f, 20f)
        lineTo(8.9f, 20f)
        lineTo(8.9f, 18.6f)
        lineTo(7.5f, 18.6f)
        lineTo(7.5f, 17f)
        lineTo(8.9f, 17f)
        close()
        // The two buttons.
        dot(13.9f, 19f)
        dot(15.9f, 16.6f)
    }.build()
}

private fun PathBuilder.dot(x: Float, y: Float, radius: Float = 1.1f) {
    moveTo(x - radius, y)
    arcTo(radius, radius, 0f, false, true, x + radius, y)
    arcTo(radius, radius, 0f, false, true, x - radius, y)
    close()
}
