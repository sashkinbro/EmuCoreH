package com.sbro.emucoreh.core

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FramePerformanceHintTest {
    private class FakeDirectory(vararg entries: Pair<Int, String>) : ThreadDirectory {
        val threads = linkedMapOf(*entries)
        var idScans = 0
        var nameReads = 0
        override fun threadIds(): IntArray {
            idScans++
            return threads.keys.toIntArray()
        }
        override fun threadName(tid: Int): String? {
            nameReads++
            return threads[tid]
        }
    }

    private class FakeSink(private val supportsSetThreads: Boolean) : FrameHintSink {
        val targets = mutableListOf<Long>()
        val reports = mutableListOf<Long>()
        val threadUpdates = mutableListOf<IntArray>()
        var closes = 0
        var failReports = false
        override fun updateTarget(nanos: Long) { targets += nanos }
        override fun report(nanos: Long) {
            if (failReports) error("session disconnected")
            reports += nanos
        }
        override fun setThreads(tids: IntArray): Boolean {
            if (!supportsSetThreads) return false
            threadUpdates += tids
            return true
        }
        override fun close() { closes++ }
    }

    private class FakeFactory(private val supportsSetThreads: Boolean = true) : FrameHintSessionFactory {
        val created = mutableListOf<Pair<IntArray, Long>>()
        val sinks = mutableListOf<FakeSink>()
        var refuse: (IntArray) -> Boolean = { false }
        override fun create(tids: IntArray, targetNanos: Long): FrameHintSink? {
            created += tids to targetNanos
            if (refuse(tids)) return null
            return FakeSink(supportsSetThreads).also { sinks += it }
        }
    }

    private companion object {
        const val FRAME = 100
        const val MS = 1_000_000L
        const val S = 1_000_000_000L
        const val TARGET = 16_683_350L  // 59.94 Hz
    }

    // ---- frame math -------------------------------------------------------

    @Test fun targetFollowsThePacedRateAndClosesWhenUnpaced() {
        assertEquals(TARGET, FrameHintMath.targetNanos(59.94))
        assertEquals(20_000_000L, FrameHintMath.targetNanos(50.0))
        // Fast forward keeps a session at the faster pace, clamped at 250 Hz.
        assertEquals(5_561_116L, FrameHintMath.targetNanos(59.94 * 3.0))
        assertEquals(FrameHintMath.MIN_TARGET_NANOS, FrameHintMath.targetNanos(1000.0))
        // Slower than 20 Hz (the 2 fps time mode) or no pace at all: no session.
        assertEquals(0L, FrameHintMath.targetNanos(2.0))
        assertEquals(0L, FrameHintMath.targetNanos(0.0))
        assertEquals(0L, FrameHintMath.targetNanos(-60.0))
        assertEquals(0L, FrameHintMath.targetNanos(Double.NaN))
        assertEquals(0L, FrameHintMath.targetNanos(Double.POSITIVE_INFINITY))
    }

    @Test fun actualIsWallTimeNormalisedToTheSessionTarget() {
        // A frame that keeps pace reports exactly the session target.
        assertEquals(TARGET, FrameHintMath.normalizedActualNanos(TARGET, TARGET, TARGET))
        // Paced 2% slower than the session target (no update IPC): still on target.
        val slower = TARGET * 102 / 100
        assertEquals(TARGET.toDouble(), FrameHintMath.normalizedActualNanos(slower, TARGET, slower).toDouble(), 1.0)
        // A late frame reports its overrun.
        assertEquals(25 * MS, FrameHintMath.normalizedActualNanos(25 * MS, 20 * MS, 20 * MS))
        // Clamped to the range the platform accepts.
        assertEquals(FrameHintMath.MIN_ACTUAL_NANOS, FrameHintMath.normalizedActualNanos(1000L, TARGET, TARGET))
        assertEquals(FrameHintMath.MAX_ACTUAL_NANOS, FrameHintMath.normalizedActualNanos(900 * MS, TARGET, TARGET))
        // Gaps and invalid samples are not frames.
        assertEquals(0L, FrameHintMath.normalizedActualNanos(S + 1, TARGET, TARGET))
        assertEquals(0L, FrameHintMath.normalizedActualNanos(0L, TARGET, TARGET))
        assertEquals(0L, FrameHintMath.normalizedActualNanos(-5L, TARGET, TARGET))
        assertEquals(0L, FrameHintMath.normalizedActualNanos(TARGET, 0L, TARGET))
        assertEquals(0L, FrameHintMath.normalizedActualNanos(TARGET, TARGET, 0L))
    }

    @Test fun targetUpdatesOnlyOnSignificantChanges() {
        assertFalse(FrameHintMath.targetChanged(TARGET, TARGET + 1))
        assertFalse(FrameHintMath.targetChanged(TARGET, TARGET * 104 / 100))
        assertTrue(FrameHintMath.targetChanged(TARGET, 20 * MS))
        assertTrue(FrameHintMath.targetChanged(TARGET, TARGET / 3))
    }

    // ---- thread selection -------------------------------------------------

    @Test fun selectsTheFrameThreadAndNamedCoreWorkers() {
        val threads: List<Pair<Int, String?>> = listOf(
            100 to "EmuCoreH-Frame",
            7 to "main",
            300 to FLYCAST_EMU_THREAD_NAME,
            205 to FRAME_HINT_CORE_THREAD_NAME,
            204 to FRAME_HINT_CORE_THREAD_NAME,
            206 to "jgenesis-save-w",
            207 to "DefaultDispatch",
            208 to null,
            300 to FLYCAST_EMU_THREAD_NAME,
        )
        assertArrayEquals(intArrayOf(100, 204, 205, 300), selectFrameHintThreads(FRAME, threads))
    }

    @Test fun frameThreadIsNeverDuplicatedAndTheSetIsCapped() {
        // The frame thread itself carries the tag while it runs a core entry point.
        val tagged: List<Pair<Int, String?>> = listOf(FRAME to FRAME_HINT_CORE_THREAD_NAME, 5 to FRAME_HINT_CORE_THREAD_NAME)
        assertArrayEquals(intArrayOf(FRAME, 5), selectFrameHintThreads(FRAME, tagged))
        val many: List<Pair<Int, String?>> = (1..20).map { it to FRAME_HINT_CORE_THREAD_NAME }
        assertArrayEquals(intArrayOf(FRAME, 1, 2, 3), selectFrameHintThreads(FRAME, many, maxThreads = 4))
        assertArrayEquals(intArrayOf(FRAME), selectFrameHintThreads(FRAME, emptyList()))
        assertArrayEquals(intArrayOf(FRAME), selectFrameHintThreads(FRAME, listOf(0 to FLYCAST_EMU_THREAD_NAME)))
    }

    @Test fun resolverScansOnceThenOnlyRevalidatesKnownWorkers() {
        val directory = FakeDirectory(FRAME to "EmuCoreH-Frame", 300 to FLYCAST_EMU_THREAD_NAME, 9 to "RenderThread")
        val threads = FrameHintThreads(directory)
        assertArrayEquals(intArrayOf(FRAME, 300), threads.resolve(FRAME, 0L))
        assertEquals(1, directory.idScans)
        val readsAfterScan = directory.nameReads

        // Within 2 s nothing touches /proc.
        threads.resolve(FRAME, S)
        assertEquals(1, directory.idScans)
        assertEquals(readsAfterScan, directory.nameReads)

        // At 2 s the first speculative rescan finds nothing new; the interval doubles.
        threads.resolve(FRAME, 2 * S)
        assertEquals(2, directory.idScans)
        // At 4 s only the known worker is revalidated (one comm read).
        val reads = directory.nameReads
        threads.resolve(FRAME, 4 * S)
        assertEquals(2, directory.idScans)
        assertEquals(reads + 1, directory.nameReads)
    }

    @Test fun resolverFindsARestartedWorker() {
        // Flycast restarts its emu thread on a state load: same name, new tid.
        val directory = FakeDirectory(FRAME to "EmuCoreH-Frame", 300 to FLYCAST_EMU_THREAD_NAME)
        val threads = FrameHintThreads(directory)
        assertArrayEquals(intArrayOf(FRAME, 300), threads.resolve(FRAME, 0L))
        directory.threads.remove(300)
        directory.threads[301] = FLYCAST_EMU_THREAD_NAME
        assertArrayEquals(intArrayOf(FRAME, 300), threads.resolve(FRAME, S))
        assertArrayEquals(intArrayOf(FRAME, 301), threads.resolve(FRAME, 2 * S))
        // A recycled tid with another name is no longer a worker.
        directory.threads[301] = "OkHttp Dispatch"
        assertArrayEquals(intArrayOf(FRAME), threads.resolve(FRAME, 4 * S))
    }

    @Test fun resolverBacksOffWhileNothingChangesAndPicksUpLateWorkers() {
        // jgenesis: no worker threads. Full scans back off 2, 4, 8, 16, 16 s.
        val directory = FakeDirectory(FRAME to "EmuCoreH-Frame")
        val threads = FrameHintThreads(directory)
        threads.resolve(FRAME, 0L)
        var now = 0L
        val scanTimes = mutableListOf<Long>()
        while (now <= 50 * S) {
            val before = directory.idScans
            threads.resolve(FRAME, now)
            if (directory.idScans != before) scanTimes += now / S
            now += S / 2
        }
        assertEquals(listOf(2L, 6L, 14L, 30L, 46L), scanTimes)

        // A worker that appears later (Flycast-emu after the first run) is found by the next scan.
        directory.threads[300] = FLYCAST_EMU_THREAD_NAME
        assertArrayEquals(intArrayOf(FRAME), threads.resolve(FRAME, 61 * S))
        assertArrayEquals(intArrayOf(FRAME, 300), threads.resolve(FRAME, 63 * S))
    }

    @Test fun invalidateForcesAFullScan() {
        val directory = FakeDirectory(FRAME to "EmuCoreH-Frame")
        val threads = FrameHintThreads(directory)
        threads.resolve(FRAME, 0L)
        directory.threads[205] = FRAME_HINT_CORE_THREAD_NAME
        assertArrayEquals(intArrayOf(FRAME), threads.resolve(FRAME, S))
        threads.invalidate()
        assertArrayEquals(intArrayOf(FRAME, 205), threads.resolve(FRAME, S + 1))
        assertEquals(2, directory.idScans)
    }

    // ---- session lifecycle ------------------------------------------------

    private fun hint(factory: FakeFactory?, directory: FakeDirectory) =
        FramePerformanceHint(factory, FrameHintThreads(directory), FRAME)

    @Test fun firstFrameCreatesTheSessionAndLaterFramesReport() {
        val factory = FakeFactory()
        val directory = FakeDirectory(FRAME to "EmuCoreH-Frame", 300 to FLYCAST_EMU_THREAD_NAME)
        val hint = hint(factory, directory)
        hint.onFrameCompleted(10 * MS, TARGET)
        assertTrue(hint.hasSession)
        assertEquals(1, factory.created.size)
        assertArrayEquals(intArrayOf(FRAME, 300), factory.created[0].first)
        assertEquals(TARGET, factory.created[0].second)
        val sink = factory.sinks.single()
        assertTrue("No interval before the second frame", sink.reports.isEmpty())

        hint.onFrameCompleted(10 * MS + TARGET, TARGET)
        hint.onFrameCompleted(10 * MS + TARGET + 30 * MS, TARGET)
        assertEquals(listOf(TARGET, 30 * MS), sink.reports)
        assertEquals(1, factory.created.size)
    }

    @Test fun smallTargetChangesAreNormalisedLargeOnesUpdateTheSession() {
        val factory = FakeFactory()
        val hint = hint(factory, FakeDirectory(FRAME to "EmuCoreH-Frame"))
        hint.onFrameCompleted(0L, TARGET)
        val sink = factory.sinks.single()
        val slightlySlower = TARGET * 102 / 100
        hint.onFrameCompleted(slightlySlower, slightlySlower)
        assertTrue(sink.targets.isEmpty())
        assertEquals(TARGET.toDouble(), sink.reports.last().toDouble(), 1.0)

        // Fast forward: three times the pace.
        val fast = FrameHintMath.targetNanos(59.94 * 3)
        hint.onFrameCompleted(slightlySlower + fast, fast)
        assertEquals(listOf(fast), sink.targets)
        assertEquals(fast, sink.reports.last())
    }

    @Test fun zeroTargetClosesAndTheNextPacedFrameRecreates() {
        val factory = FakeFactory()
        val hint = hint(factory, FakeDirectory(FRAME to "EmuCoreH-Frame"))
        hint.onFrameCompleted(0L, TARGET)
        hint.onFrameCompleted(TARGET, 0L)
        assertFalse(hint.hasSession)
        assertEquals(1, factory.sinks[0].closes)
        hint.onFrameCompleted(2 * TARGET, TARGET)
        assertTrue(hint.hasSession)
        assertEquals(2, factory.created.size)
        assertTrue("The chain restarts after a close", factory.sinks[1].reports.isEmpty())
    }

    @Test fun pauseClosesOnceAndResumeRescansThreads() {
        val factory = FakeFactory()
        val directory = FakeDirectory(FRAME to "EmuCoreH-Frame")
        val hint = hint(factory, directory)
        hint.onFrameCompleted(0L, TARGET)
        hint.close()
        hint.close()
        assertEquals(1, factory.sinks[0].closes)
        assertFalse(hint.hasSession)

        // A Saturn game started its tagged VDP2 and CD threads meanwhile.
        directory.threads[205] = FRAME_HINT_CORE_THREAD_NAME
        directory.threads[206] = FRAME_HINT_CORE_THREAD_NAME
        hint.onFrameCompleted(S, TARGET)
        assertArrayEquals(intArrayOf(FRAME, 205, 206), factory.created[1].first)
        hint.onFrameCompleted(S + TARGET, TARGET)
        assertEquals(listOf(TARGET), factory.sinks[1].reports)
    }

    @Test fun threadChangesMoveTheSessionOrRecreateIt() {
        for (supportsSetThreads in listOf(true, false)) {
            val factory = FakeFactory(supportsSetThreads)
            val directory = FakeDirectory(FRAME to "EmuCoreH-Frame", 300 to FLYCAST_EMU_THREAD_NAME)
            val hint = hint(factory, directory)
            hint.onFrameCompleted(0L, TARGET)
            directory.threads.remove(300)
            directory.threads[301] = FLYCAST_EMU_THREAD_NAME
            var now = 0L
            while (now < 2 * S) {
                now += TARGET
                hint.onFrameCompleted(now, TARGET)
            }
            if (supportsSetThreads) {
                assertEquals(1, factory.created.size)
                assertArrayEquals(intArrayOf(FRAME, 301), factory.sinks[0].threadUpdates.single())
                assertEquals(0, factory.sinks[0].closes)
            } else {
                assertEquals(2, factory.created.size)
                assertArrayEquals(intArrayOf(FRAME, 301), factory.created[1].first)
                assertEquals(1, factory.sinks[0].closes)
            }
            assertTrue(hint.hasSession)
        }
    }

    @Test fun refusedSessionIsNotRetriedEveryFrame() {
        val factory = FakeFactory().apply { refuse = { true } }
        val hint = hint(factory, FakeDirectory(FRAME to "EmuCoreH-Frame"))
        var now = 0L
        repeat(100) {
            now += TARGET
            hint.onFrameCompleted(now, TARGET)
        }
        assertFalse(hint.hasSession)
        assertEquals(1, factory.created.size)
        // Retried after a pause.
        hint.close()
        hint.onFrameCompleted(now + S, TARGET)
        assertEquals(2, factory.created.size)
    }

    @Test fun refusedWorkerSetFallsBackToTheFrameThread() {
        val factory = FakeFactory().apply { refuse = { it.size > 1 } }
        val hint = hint(factory, FakeDirectory(FRAME to "EmuCoreH-Frame", 205 to FRAME_HINT_CORE_THREAD_NAME))
        var now = 0L
        repeat(10) {
            now += TARGET
            hint.onFrameCompleted(now, TARGET)
        }
        assertTrue(hint.hasSession)
        assertEquals(2, factory.created.size)
        assertArrayEquals(intArrayOf(FRAME), factory.created[1].first)
        assertEquals(9, factory.sinks.single().reports.size)
    }

    @Test fun brokenSessionClosesAndStopsReporting() {
        val factory = FakeFactory()
        val hint = hint(factory, FakeDirectory(FRAME to "EmuCoreH-Frame"))
        hint.onFrameCompleted(0L, TARGET)
        val sink = factory.sinks.single()
        sink.failReports = true
        hint.onFrameCompleted(TARGET, TARGET)
        hint.onFrameCompleted(2 * TARGET, TARGET)
        assertFalse(hint.hasSession)
        assertEquals(1, sink.closes)
        assertEquals(1, factory.created.size)
        hint.close()
        assertEquals(1, sink.closes)
    }

    @Test fun brokenChainAndLongGapsAreNotReported() {
        val factory = FakeFactory()
        val hint = hint(factory, FakeDirectory(FRAME to "EmuCoreH-Frame"))
        hint.onFrameCompleted(0L, TARGET)
        hint.breakChain()
        hint.onFrameCompleted(50 * MS, TARGET)
        hint.onFrameCompleted(50 * MS + 2 * S, TARGET)
        hint.onFrameCompleted(50 * MS + 2 * S + TARGET, TARGET)
        assertEquals(listOf(TARGET), factory.sinks.single().reports)
    }

    @Test fun withoutPlatformSupportNothingIsScannedOrCreated() {
        val directory = FakeDirectory(FRAME to "EmuCoreH-Frame")
        val hint = hint(null, directory)
        hint.onFrameCompleted(0L, TARGET)
        hint.onFrameCompleted(TARGET, TARGET)
        hint.close()
        assertFalse(hint.hasSession)
        assertEquals(0, directory.idScans)
        assertEquals(0, directory.nameReads)
    }
}
