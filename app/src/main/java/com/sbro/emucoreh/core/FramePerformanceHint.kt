// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.core

import android.content.Context
import android.os.Build
import android.os.PerformanceHintManager
import androidx.annotation.RequiresApi
import java.io.File
import kotlin.math.abs

/*
 * Android performance hint (ADPF) session for the emulated frame pipeline,
 * modelled on EmuCoreX's runtime/android_adpf.cpp and EmuCoreA's port of it.
 *
 * Without touch input some governors (MediaTek in particular) lower CPU clocks
 * until the emulator misses its frame budget. A hint session names the threads
 * that produce a frame and reports how long each frame took against its target,
 * so clocks follow the workload instead of touch boost.
 *
 * Session threads: the frame thread that calls runFrame plus the cores' own
 * worker threads, found by name under /proc/self/task:
 * - ECH-DC runs the SH4/AICA side on its lockstep "ECH-DC-emu" thread while
 *   the frame thread renders and presents.
 * - Threads a core starts without a name (ECH-SS's VDP2 line renderer
 *   and CD reader) inherit the creator's name; the native bridge runs the core
 *   entry points that may start threads under [FRAME_HINT_CORE_THREAD_NAME].
 * - ECH-M3 runs the sound board on "ECH-M3-sound" while the frame thread draws.
 * - ECH-MD does its per-frame work on the frame thread itself.
 * Each completed frame reports its wall time (pacing wait included, as in X)
 * against the paced frame period, normalised to the session target.
 */

/** Name the native bridge gives core-created worker threads; keep in sync with native_bridge.cpp. */
internal const val FRAME_HINT_CORE_THREAD_NAME = "EmuCoreH-Core"

/** ECH-DC's lockstep emulation thread (core/dreamcast/core/emulator.cpp, Emulator::start). */
internal const val ECH_DC_EMU_THREAD_NAME = "ECH-DC-emu"

/** ECH-M3's sound board thread (core/model3/Src/Model3/Model3.cpp, CModel3::RunFrame). */
internal const val ECH_M3_SOUND_THREAD_NAME = "ECH-M3-sound"

internal val FRAME_HINT_WORKER_THREAD_NAMES =
    setOf(ECH_DC_EMU_THREAD_NAME, ECH_M3_SOUND_THREAD_NAME, FRAME_HINT_CORE_THREAD_NAME)

/** One platform hint session. */
internal interface FrameHintSink {
    fun updateTarget(nanos: Long)
    fun report(nanos: Long)
    /** Moves the session to [tids]; false when the platform cannot (before Android 14). */
    fun setThreads(tids: IntArray): Boolean
    fun close()
}

internal fun interface FrameHintSessionFactory {
    /** Null when the platform refuses a session. */
    fun create(tids: IntArray, targetNanos: Long): FrameHintSink?
}

/** Threads of this process, by kernel id and kernel name (comm). */
internal interface ThreadDirectory {
    fun threadIds(): IntArray
    fun threadName(tid: Int): String?
}

internal object ProcSelfTaskDirectory : ThreadDirectory {
    private val taskDirectory = File("/proc/self/task")

    override fun threadIds(): IntArray =
        try {
            taskDirectory.list()?.mapNotNull { it.toIntOrNull() }?.toIntArray() ?: IntArray(0)
        } catch (_: Exception) {
            IntArray(0)
        }

    override fun threadName(tid: Int): String? =
        try {
            File(taskDirectory, "$tid/comm").readText().trim()
        } catch (_: Exception) {
            null
        }
}

internal object FrameHintMath {
    const val MIN_TARGET_NANOS = 4_000_000L      // 250 Hz
    const val MAX_TARGET_NANOS = 50_000_000L     // 20 Hz
    const val MIN_ACTUAL_NANOS = 1_000_000L
    const val MAX_ACTUAL_NANOS = 100_000_000L
    /** A gap this long is a pause, a stall or a state load, not a frame. */
    const val MAX_FRAME_GAP_NANOS = 1_000_000_000L

    /**
     * Wall time one paced frame should take at [pacedFramesPerSecond] (fast
     * forward included). 0 when nothing paces the loop, or the pace is too slow
     * for a frame budget to mean anything; no session runs then.
     */
    fun targetNanos(pacedFramesPerSecond: Double): Long {
        if (!pacedFramesPerSecond.isFinite() || pacedFramesPerSecond <= 0.0) return 0L
        val nanos = 1_000_000_000.0 / pacedFramesPerSecond
        if (nanos > MAX_TARGET_NANOS) return 0L
        return nanos.toLong().coerceAtLeast(MIN_TARGET_NANOS)
    }

    /**
     * Wall time between two completed frames scaled from this frame's target
     * to the session target, so a frame that keeps pace reports exactly the
     * session target even while small target changes skip the update IPC. A
     * late frame reports more and the scheduler raises clocks. 0 for a gap
     * that is not a frame.
     */
    fun normalizedActualNanos(wallNanos: Long, sessionTargetNanos: Long, frameTargetNanos: Long): Long {
        if (wallNanos <= 0L || wallNanos > MAX_FRAME_GAP_NANOS) return 0L
        if (sessionTargetNanos <= 0L || frameTargetNanos <= 0L) return 0L
        val scaled = wallNanos.toDouble() * sessionTargetNanos.toDouble() / frameTargetNanos.toDouble()
        return scaled.toLong().coerceIn(MIN_ACTUAL_NANOS, MAX_ACTUAL_NANOS)
    }

    /** Fractional audio batches move the target by a sample; don't send an IPC for each one. */
    fun targetChanged(sessionTargetNanos: Long, newTargetNanos: Long): Boolean =
        abs(newTargetNanos - sessionTargetNanos) > sessionTargetNanos / 20
}

/**
 * Frame thread first, then the threads named in [names] (sorted, unique, at
 * most [maxThreads] in total).
 */
internal fun selectFrameHintThreads(
    frameTid: Int,
    threads: List<Pair<Int, String?>>,
    names: Set<String> = FRAME_HINT_WORKER_THREAD_NAMES,
    maxThreads: Int = FrameHintThreads.MAX_THREADS,
): IntArray {
    val workers = threads.asSequence()
        .filter { (tid, name) -> tid > 0 && tid != frameTid && name != null && name in names }
        .map { it.first }
        .distinct()
        .sorted()
        .take((maxThreads - 1).coerceAtLeast(0))
        .toList()
    return (listOf(frameTid) + workers).toIntArray()
}

/**
 * Resolves the session threads without stalling the frame loop: a full
 * /proc/self/task scan only after [invalidate], when a known worker is gone or
 * renamed, and otherwise on a backoff (2 s, doubling to 16 s while nothing
 * changes). Known workers are revalidated with one comm read each every 2 s.
 */
internal class FrameHintThreads(
    private val directory: ThreadDirectory,
    private val names: Set<String> = FRAME_HINT_WORKER_THREAD_NAMES,
    private val revalidateIntervalNanos: Long = REVALIDATE_INTERVAL_NANOS,
    private val maxRescanIntervalNanos: Long = MAX_RESCAN_INTERVAL_NANOS,
) {
    private var frameTid = 0
    private var result = IntArray(0)
    private var workerNames = emptyMap<Int, String>()
    private var scanned = false
    private var lastCheckNanos = 0L
    private var nextFullScanNanos = 0L
    private var rescanIntervalNanos = revalidateIntervalNanos

    /** Forces a full scan on the next [resolve] (resume, surface or session change). */
    fun invalidate() {
        scanned = false
    }

    fun resolve(frameTid: Int, nowNanos: Long): IntArray {
        if (!scanned || frameTid != this.frameTid) {
            this.frameTid = frameTid
            rescanIntervalNanos = revalidateIntervalNanos
            fullScan(nowNanos)
            return result
        }
        if (nowNanos - lastCheckNanos < revalidateIntervalNanos) return result
        lastCheckNanos = nowNanos
        val workersAlive = workerNames.all { (tid, name) -> directory.threadName(tid) == name }
        if (!workersAlive) {
            rescanIntervalNanos = revalidateIntervalNanos
            fullScan(nowNanos)
        } else if (nowNanos - nextFullScanNanos >= 0L) {
            val previous = result
            fullScan(nowNanos)
            rescanIntervalNanos = if (previous.contentEquals(result)) {
                (rescanIntervalNanos * 2).coerceAtMost(maxRescanIntervalNanos)
            } else {
                revalidateIntervalNanos
            }
            nextFullScanNanos = nowNanos + rescanIntervalNanos
        }
        return result
    }

    private fun fullScan(nowNanos: Long) {
        val entries = directory.threadIds().map { it to directory.threadName(it) }
        result = selectFrameHintThreads(frameTid, entries, names, MAX_THREADS)
        val selected = result.toHashSet()
        val workers = HashMap<Int, String>()
        for ((tid, name) in entries) {
            if (tid != frameTid && tid in selected && name != null) workers[tid] = name
        }
        workerNames = workers
        scanned = true
        lastCheckNanos = nowNanos
        nextFullScanNanos = nowNanos + rescanIntervalNanos
    }

    companion object {
        const val MAX_THREADS = 8
        const val REVALIDATE_INTERVAL_NANOS = 2_000_000_000L
        const val MAX_RESCAN_INTERVAL_NANOS = 16_000_000_000L
    }
}

/**
 * Session lifecycle for one frame thread. [onFrameCompleted] creates the session
 * on the first completed frame, keeps its threads and target current and reports
 * every back-to-back frame; [close] ends it (pause, no surface, unpaced loop,
 * shutdown) and the next completed frame recreates it. Every call is a no-op
 * without platform support and never throws.
 */
internal class FramePerformanceHint(
    private val factory: FrameHintSessionFactory?,
    private val threads: FrameHintThreads,
    private val frameTid: Int,
) {
    private var sink: FrameHintSink? = null
    private var sessionTargetNanos = 0L
    /** Thread set last asked for; a refused set is not retried until it changes or [close]. */
    private var requestedTids: IntArray? = null
    private var lastFrameNanos = 0L
    private var chained = false

    val hasSession: Boolean get() = sink != null

    /** [frameTargetNanos] from [FrameHintMath.targetNanos]; 0 closes the session. */
    fun onFrameCompleted(nowNanos: Long, frameTargetNanos: Long) {
        if (factory == null) return
        if (frameTargetNanos <= 0L) {
            close()
            return
        }
        val previousFrameNanos = lastFrameNanos
        val measurable = chained
        lastFrameNanos = nowNanos
        chained = true
        try {
            ensureSession(threads.resolve(frameTid, nowNanos), frameTargetNanos)
            val session = sink ?: return
            if (!measurable) return
            val actual = FrameHintMath.normalizedActualNanos(
                nowNanos - previousFrameNanos, sessionTargetNanos, frameTargetNanos)
            if (actual > 0L) session.report(actual)
        } catch (_: Exception) {
            // A broken session stays closed until the thread set changes or the loop pauses.
            closeSink()
        }
    }

    /** The next completed frame is not back-to-back with the previous one. */
    fun breakChain() {
        chained = false
    }

    fun close() {
        closeSink()
        requestedTids = null
        chained = false
        threads.invalidate()
    }

    private fun ensureSession(tids: IntArray, targetNanos: Long) {
        val current = sink
        if (tids.contentEquals(requestedTids)) {
            if (current != null) updateTarget(current, targetNanos)
            return
        }
        requestedTids = tids
        if (current != null) {
            if (runCatching { current.setThreads(tids) }.getOrDefault(false)) {
                updateTarget(current, targetNanos)
                return
            }
            closeSink()
        }
        // A worker may exit between the scan and the binder call; fall back to
        // the frame thread alone rather than running without a session.
        val created = createSink(tids, targetNanos)
            ?: if (tids.size > 1) createSink(intArrayOf(frameTid), targetNanos) else null
        sink = created
        sessionTargetNanos = if (created != null) targetNanos else 0L
    }

    private fun updateTarget(session: FrameHintSink, targetNanos: Long) {
        if (!FrameHintMath.targetChanged(sessionTargetNanos, targetNanos)) return
        session.updateTarget(targetNanos)
        sessionTargetNanos = targetNanos
    }

    private fun createSink(tids: IntArray, targetNanos: Long): FrameHintSink? =
        runCatching { factory?.create(tids, targetNanos) }.getOrNull()

    private fun closeSink() {
        val current = sink ?: return
        sink = null
        sessionTargetNanos = 0L
        val _ = runCatching { current.close() }
    }
}

/** Never null; without platform support the returned hint does nothing. */
internal fun createFramePerformanceHint(
    context: Context?,
    frameTid: Int,
    directory: ThreadDirectory = ProcSelfTaskDirectory,
): FramePerformanceHint =
    FramePerformanceHint(context?.let { createFrameHintSessionFactory(it) }, FrameHintThreads(directory), frameTid)

/** Null before Android 12 or without a performance hint service. */
internal fun createFrameHintSessionFactory(context: Context): FrameHintSessionFactory? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
    return runCatching { createFrameHintSessionFactoryApi31(context) }.getOrNull()
}

@RequiresApi(Build.VERSION_CODES.S)
private fun createFrameHintSessionFactoryApi31(context: Context): FrameHintSessionFactory? {
    val manager = context.getSystemService(PerformanceHintManager::class.java) ?: return null
    return FrameHintSessionFactory { tids, targetNanos ->
        manager.createHintSession(tids, targetNanos)?.let { PlatformFrameHintSink(it) }
    }
}

@RequiresApi(Build.VERSION_CODES.S)
private class PlatformFrameHintSink(private val session: PerformanceHintManager.Session) : FrameHintSink {
    override fun updateTarget(nanos: Long) = session.updateTargetWorkDuration(nanos)
    override fun report(nanos: Long) = session.reportActualWorkDuration(nanos)
    override fun setThreads(tids: IntArray): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return false
        session.setThreads(tids)
        return true
    }
    override fun close() = session.close()
}
