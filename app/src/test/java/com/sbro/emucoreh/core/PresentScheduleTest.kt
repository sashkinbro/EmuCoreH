package com.sbro.emucoreh.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PresentScheduleTest {
    private val period = 16_666_667L

    /** Runs frames that each take [span] and returns the times given for them, from the start of the frame. */
    private fun PresentSchedule.run(frames: IntRange, span: (Int) -> Long): List<Long> = frames.map { frame ->
        val due = 1_000_000_000L + frame * period
        val time = presentTime(due, period)
        frameTook(span(frame))
        if (time == 0L) 0L else time - due
    }

    @Test fun everyFrameGetsTheSameDelay() {
        val delays = PresentSchedule().run(0..600) { 4_000_000L + it % 7 * 300_000L }
        assertTrue(delays.take(60).all { it == 0L })
        assertEquals(1, delays.drop(60).distinct().size)
        assertEquals(8_300_000L, delays.last())
    }

    @Test fun oneLongFrameChangesNothing() {
        val delays = PresentSchedule().run(0..600) { if (it == 300) 40_000_000L else 5_000_000L }
        assertEquals(1, delays.drop(60).distinct().size)
    }

    @Test fun aHeavierSceneGetsMoreTime() {
        val delays = PresentSchedule().run(0..900) { if (it < 300) 3_000_000L else 9_000_000L }
        assertEquals(5_500_000L, delays[299])
        assertEquals(11_500_000L, delays.last())
        assertTrue(delays.drop(60).zipWithNext().count { it.first != it.second } <= 2)
    }

    @Test fun aGameWithoutSpareTimeIsShownAtOnce() {
        assertEquals(0L, PresentSchedule().run(0..300) { 19_500_000L }.last())
    }

    @Test fun aGameWithEveryThirdFrameLongKeepsItsSteps() {
        // Daytona USA on the Saturn: 20 new pictures in a second, the frame that draws one is long
        val delays = PresentSchedule().run(0..600) { if (it % 3 == 0) 20_500_000L else 6_000_000L }
        assertEquals(1, delays.drop(60).distinct().size)
        assertEquals(23_000_000L, delays.last())
        assertEquals(0L, PresentSchedule().run(0..600) { if (it % 3 == 0) 32_000_000L else 6_000_000L }.last())
    }

    @Test fun aNewSpeedStartsAgain() {
        val schedule = PresentSchedule()
        schedule.run(0..200) { 4_000_000L }
        assertEquals(0L, schedule.presentTime(9_000_000_000L, period / 3))
        assertEquals(0L, schedule.presentTime(9_000_000_000L, 0L))
    }

    private fun PresentSchedule.steps(periodNanos: Long, grid: VsyncGrid, frames: Int): List<Long> {
        val refreshes = (0 until frames).mapNotNull { frame ->
            val due = 1_000_000_000L + frame * periodNanos
            val time = presentTime(due, periodNanos, grid)
            frameTook(4_000_000L)
            // The first refresh that is not earlier.
            if (time == 0L) null else kotlin.math.ceil((time - grid.anchorNanos) / grid.periodNanos).toLong()
        }
        return refreshes.zipWithNext { a, b -> b - a }
    }

    @Test fun framesNextToARefreshDoNotJumpBetweenTwo() {
        val step = 8_333_333.0
        // From one side of a refresh to the other, by a tenth of a refresh in ten seconds.
        for (offset in 0L..8L) {
            val grid = VsyncGrid(1_000_000_000L + 6_500_000L + offset * 1_000_000L, step)
            val steps = PresentSchedule().steps(16_668_000L, grid, 800)
            assertTrue("$offset: ${steps.groupingBy { it }.eachCount()}", steps.count { it != 2L } <= 1)
        }
    }

    @Test fun theDisplayGetsTheFrameEarlyEnough() {
        val grid = VsyncGrid(1_000_000_000L, 8_333_333.0, 10_400_000L)
        val schedule = PresentSchedule()
        repeat(200) { frame ->
            val due = 1_000_000_000L + frame * period
            val time = schedule.presentTime(due, period, grid)
            schedule.frameTook(6_000_000L)
            if (time != 0L) {
                val shown = time + 4_166_667L
                assertTrue("${shown - due}", shown - grid.leadNanos >= due + 6_000_000L)
                assertTrue("${shown - due}", shown - grid.leadNanos < due + 6_000_000L + 11_000_000L)
            }
        }
    }

    @Test fun aSlightlySlowerGameRepeatsOneFrameAtATime() {
        val steps = PresentSchedule().steps(1_000_000_000L / 59, VsyncGrid(1_000_000_000L, 1_000_000_000.0 / 59.9), 200)
        assertTrue(steps.all { it in 1L..2L })
        assertTrue(steps.count { it == 2L } in 1..4)
    }

    @Test fun aRateThatDoesNotFitKeepsItsOwnTime() {
        val schedule = PresentSchedule()
        val grid = VsyncGrid(1_000_000_000L, 16_666_667.0)
        val steps = schedule.steps(20_000_000L, grid, 300)
        assertEquals(setOf(1L, 2L), steps.toSet())
    }

    @Test fun thePeriodIsMeasured() {
        val first = VsyncMath.next(null, 5_000_000L, 60f)
        val second = VsyncMath.next(first, 5_000_000L + 60 * 16_680_000L, 60f)
        assertEquals(16_680_000.0, second!!.periodNanos, 1.0)
        // The display went from 60 to 120 Hz in between.
        val third = VsyncMath.next(second, second.anchorNanos + 1_004_000_000L, 120f)
        assertEquals(8_333_333.0, third!!.periodNanos, 5_000.0)
        assertEquals(null, VsyncMath.next(third, 1L, 0f))
    }
}
