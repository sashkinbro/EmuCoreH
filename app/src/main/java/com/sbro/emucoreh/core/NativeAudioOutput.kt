// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: LicenseRef-EmuCoreH-Proprietary
package com.sbro.emucoreh.core

import android.util.Log
import com.sbro.emucoreh.BuildConfig
import kotlin.concurrent.thread

/**
 * Owns the native AAudio stream. Sample data never crosses JNI: the output
 * callback pulls from the native ring, whose level the native side keeps.
 */
internal class NativeAudioOutput {
    private val bridge = NativeCoreBridge()

    // Zero while a lost stream is being opened again: the game goes on without sound.
    private var handle = createHandle()
    private var playing = false
    private var released = false
    private var reopener: Thread? = null
    private var reopenAfterNanos = 0L

    private fun createHandle(): Long = bridge.createAudioOutput().also {
        check(it != 0L) { "Could not open native AAudio output" }
    }

    /**
     * Replaces a stream that was disconnected (headphones, Bluetooth) or refused a command.
     * Closing and opening one takes up to several hundred milliseconds, so the frame thread
     * never does it. A device that is still switching over is tried again later.
     */
    private fun reopen() {
        if (released || reopener != null || System.nanoTime() < reopenAfterNanos) return
        val old = handle
        handle = 0L
        reopener = thread(name = "EmuCoreH-AudioReopen", isDaemon = true) {
            if (old != 0L) bridge.destroyAudioOutput(old)
            val replacement = bridge.createAudioOutput()
            val start = synchronized(this) { playing }
            // Sound from before the loss is stale, and the game would wait for it to play.
            bridge.resetAudioQueue()
            val opened = replacement != 0L && (!start || bridge.startAudioOutput(replacement) == 0)
            synchronized(this) {
                reopener = null
                val usable = opened && !released
                if (usable) {
                    handle = replacement
                    // Paused or resumed while the stream was being opened.
                    if (playing != start) if (playing) play() else pause()
                } else {
                    if (replacement != 0L) bridge.destroyAudioOutput(replacement)
                    reopenAfterNanos = System.nanoTime() + REOPEN_RETRY_NANOS
                }
                if (BuildConfig.DEBUG) Log.i("NativeAudioOutput", "Audio output reopened: $usable")
            }
        }
    }

    @Synchronized fun play() {
        check(!released) { "AAudio output is closed" }
        playing = true
        if (handle == 0L || bridge.startAudioOutput(handle) != 0) reopen()
    }

    @Synchronized fun pause() {
        check(!released) { "AAudio output is closed" }
        playing = false
        if (handle != 0L && bridge.pauseAudioOutput(handle) != 0) reopen()
    }

    @Synchronized fun flush() {
        check(!released) { "AAudio output is closed" }
        if (handle == 0L) bridge.resetAudioQueue() else if (bridge.flushAudioOutput(handle) != 0) reopen()
    }

    fun release() {
        val pending = synchronized(this) {
            released = true
            playing = false
            if (handle != 0L) bridge.destroyAudioOutput(handle)
            handle = 0L
            reopener
        }
        // A stream closed late would switch off the pacing of the next session's stream.
        pending?.join()
    }

    /** The native counters go on without a stream; only its own fields are zero then. */
    @Synchronized fun stats(): LongArray? = bridge.audioOutputStats(handle)

    @Synchronized fun setSystemMuted(muted: Boolean) = bridge.setSystemAudioMuted(muted)

    @Synchronized fun bufferedFrames(): Int {
        val frames = if (handle == 0L) -1 else bridge.audioOutputBufferedFrames(handle)
        // A paused stream is not lost, and play() restores one that is.
        if (frames < 0 && playing) reopen()
        return frames.coerceAtLeast(0)
    }

    @Synchronized fun pacingHighWaterFrames(): Int =
        if (handle == 0L) 0 else bridge.audioOutputPacingHighWaterFrames(handle)

    private companion object {
        const val REOPEN_RETRY_NANOS = 1_000_000_000L
    }
}
