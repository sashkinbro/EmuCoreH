package com.sbro.emucoreh.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** A see-through control is drawn into a layer; what reaches past its touch area must not be cut off there. */
@RunWith(AndroidJUnit4::class)
class TouchControlLayerInstrumentedTest {
    @get:Rule val compose = createComposeRule()

    private var opacity by mutableStateOf(1f)

    /** Pixels lit outside the control, which is [part] of the picture wide and stands in its middle. */
    private fun litOutside(part: Float): Int {
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        val picture = compose.onNodeWithTag("room").captureToImage().asAndroidBitmap()
        val from = (picture.width * (1 - part) / 2).toInt() - 1
        val to = (picture.width * (1 + part) / 2).toInt() + 1
        var lit = 0
        for (y in 0 until picture.height step 2) for (x in 0 until picture.width step 2) {
            if ((x < from || x > to || y < from || y > to) && (picture.getPixel(x, y) and 0xFF) > 24) lit++
        }
        return lit
    }

    @Test fun aSeeThroughStickKeepsItsThumbAtFullTilt() {
        var tilt by mutableStateOf(0f to 0f)
        compose.setContent {
            MaterialTheme {
                Box(Modifier.size(300.dp).background(Color.Black).testTag("room"), contentAlignment = Alignment.Center) {
                    VectorAnalogStick(
                        analogSize = 140.dp, alpha = opacity, visualX = tilt.first, visualY = { tilt.second }, interactive = false
                    )
                }
            }
        }
        for (to in listOf(1f to 0f, -1f to 0f, 0f to 1f, 0f to -1f)) {
            tilt = to
            opacity = 1f
            val solid = litOutside(140f / 300f)
            opacity = 0.8f
            val seeThrough = litOutside(140f / 300f)
            assertTrue("$to: the solid thumb reaches out ($solid)", solid > 100)
            assertTrue("$to: $seeThrough of $solid outside", seeThrough > solid * 0.8)
        }
    }

    @Test fun aSeeThroughDpadKeepsItsPressedArrowAndItsTouchArea() {
        var pressed = emptySet<OverlayDpadDirection>()
        compose.setContent {
            MaterialTheme {
                Box(Modifier.size(300.dp).background(Color.Black).testTag("room"), contentAlignment = Alignment.Center) {
                    VectorDpadCluster(size = 150.dp, alpha = opacity, modifier = Modifier.testTag("dpad"), onDirectionsChange = { pressed = it })
                }
            }
        }
        val room = compose.onNodeWithTag("room")
        fun hold(x: Float, y: Float) = room.performTouchInput { down(Offset(width * x, height * y)) }
        fun release() = room.performTouchInput { up() }

        hold(0.5f, 0.29f)
        assertEquals(setOf(OverlayDpadDirection.Up), pressed)
        opacity = 1f
        val solid = litOutside(0.5f)
        opacity = 0.8f
        val seeThrough = litOutside(0.5f)
        release()
        assertTrue("$seeThrough of $solid outside", seeThrough >= solid * 0.8)

        // The room around the drawing takes no touches.
        hold(0.5f, 0.22f)
        assertEquals(emptySet<OverlayDpadDirection>(), pressed)
        release()
    }

    @Test fun aFingerThatRestsOnTheStickTakesItOver() {
        var value = 0f to 0f
        compose.setContent {
            MaterialTheme { VectorAnalogStick(analogSize = 140.dp, modifier = Modifier.testTag("stick"), onValueChange = { x, y -> value = x to y }) }
        }
        val stick = compose.onNodeWithTag("stick")
        stick.performTouchInput { down(0, Offset(width * 0.95f, height * 0.5f)) }
        assertTrue("$value", value.first > 0.9f)
        stick.performTouchInput { down(1, Offset(width * 0.05f, height * 0.5f)) }
        assertTrue("the first finger keeps it: $value", value.first > 0.9f)
        stick.performTouchInput { up(0) }
        assertTrue("$value", value.first < -0.9f)
        stick.performTouchInput { moveTo(1, Offset(width * 0.5f, height * 0.05f)) }
        assertTrue("$value", value.second < -0.9f)
        stick.performTouchInput { up(1) }
        assertEquals(0f to 0f, value)
    }

    @Test fun aFingerThatRestsOnTheDpadTakesItOver() {
        var pressed = emptySet<OverlayDpadDirection>()
        compose.setContent {
            MaterialTheme { VectorDpadCluster(size = 150.dp, modifier = Modifier.testTag("dpad"), onDirectionsChange = { pressed = it }) }
        }
        val dpad = compose.onNodeWithTag("dpad")
        dpad.performTouchInput { down(0, Offset(width * 0.1f, height * 0.5f)); down(1, Offset(width * 0.9f, height * 0.5f)) }
        assertEquals(setOf(OverlayDpadDirection.Left), pressed)
        dpad.performTouchInput { up(0) }
        assertEquals(setOf(OverlayDpadDirection.Right), pressed)
        // A new finger is taken at once, even if the old one stays down outside.
        dpad.performTouchInput { up(1) }
        assertEquals(emptySet<OverlayDpadDirection>(), pressed)
    }
}
