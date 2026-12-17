package com.sbro.emucoreh.ui.common.helppreview

import android.graphics.Canvas
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.AMBER
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.GREEN
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.INK
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.MUTED
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.TEAL
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.alpha
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.frac
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.sideX
import com.sbro.emucoreh.ui.common.helppreview.EmuKit.stroke
import kotlin.math.sin

// Target frame rate preview shared by the per-game and global settings.

private val PLAIN = SceneOptions()

/** Target frame rate: Auto runs the game at its own 60 FPS; a 30 FPS target runs the whole game at half speed. */
internal val sharedTargetFpsDrawer = PreviewDrawer { c, w, h, t, auto, scene, d ->
    val u = h / 100f
    scene.draw(c, w, h, if (auto) t else t * 0.5f, PLAIN)
    EmuKit.readout(c, sideX(w, auto), overlayY(d, u, 6f), if (auto) "60" else "30", "FPS", if (auto) GREEN else AMBER, u, 8f)
}
