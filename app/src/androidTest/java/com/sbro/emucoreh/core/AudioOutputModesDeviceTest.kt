package com.sbro.emucoreh.core

import android.graphics.PixelFormat
import android.media.ImageReader
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.Locale
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** The paced runtime with every kind of audio output. Needs a device that is not muted, but no ROM. */
class AudioOutputModesDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test fun everyLatencyPlaysWithoutGapsAndSurvivesFastForwardAndALostStream() {
        val context = instrumentation.targetContext
        val audio = context.getSystemService(android.media.AudioManager::class.java)
        assumeTrue("Turn the media volume up", audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) > 0)
        val root = File(context.cacheDir, "audio-modes-qa").apply { mkdirs() }
        val rom = File(root, "counter.sms").apply {
            writeBytes(ByteArray(32768).apply {
                byteArrayOf(0xf3.toByte(), 0x21, 0, 0xc0.toByte(), 0x34, 0x18, 0xfd.toByte()).copyInto(this)
            })
        }
        val previousSettings = CoreRuntime.settings.toMap()
        val previousOptions = CoreRuntime.launchCoreOptions
        val previousIdentity = CoreRuntime.launchIdentityPath
        val consumer = HandlerThread("AudioModesQaFrames").apply { start() }
        CoreRuntime.shutdown()
        CoreRuntime.initialize(context)
        CoreRuntime.launchCoreOptions = emptyMap()
        CoreRuntime.launchIdentityPath = rom.absolutePath
        CoreRuntime.setHostForeground(true)
        try {
            ImageReader.newInstance(320, 240, PixelFormat.RGBA_8888, 3).use { reader ->
                reader.setOnImageAvailableListener({ it.acquireLatestImage()?.close() }, Handler(consumer.looper))
                instrumentation.runOnMainSync { CoreRuntime.attachSurface(reader.surface, 320, 240) }
                try {
                    val gaps = ArrayList<String>()
                    for (lowLatency in listOf(false, true)) for (latency in listOf(1, AudioDefaults.OUTPUT_LATENCY_MS_DEFAULT, 250)) {
                        CoreRuntime.bridge.setAudioLowLatency(lowLatency)
                        CoreRuntime.bridge.setAudioOutputLatencyMs(latency)
                        assertTrue(CoreRuntime.start(rom.absolutePath, false))
                        CoreRuntime.resume()
                        Thread.sleep(1500)
                        val normal = measure("lowLatency=$lowLatency latency=$latency", 3000)
                        // 1 ms asks for the least this device can do, which it finds out by a few gaps.
                        if (normal.silencePercent > if (latency == 1) 3.0 else 0.0) gaps += normal.name
                        assertEquals("Speed of ${normal.name}", 60.0, normal.fps, 1.5)
                        if (latency == AudioDefaults.OUTPUT_LATENCY_MS_DEFAULT) {
                            CoreRuntime.setTimeControl(1)
                            val fast = measure("  fast forward", 1500)
                            CoreRuntime.setTimeControl(0)
                            assertTrue("Fast forward runs at ${fast.fps}", fast.fps > 150)
                            assertTrue("Fast forward queue ${fast.maxQueue}", fast.maxQueue < 8000)
                            Thread.sleep(300)
                            loseStream()
                            val lost = measure("  lost stream", 1500)
                            assertEquals("The game goes on without a stream", 60.0, lost.fps, 3.0)
                            assertEquals("Sound is back", 1L, output().stats()!![0])
                            val again = measure("  after it", 1500)
                            assertTrue("No gaps after it: ${again.silencePercent}", again.silencePercent < 0.5)
                        }
                        CoreRuntime.shutdown()
                    }
                    assertEquals("Outputs with gaps", emptyList<String>(), gaps)
                } finally {
                    CoreRuntime.shutdown()
                    instrumentation.runOnMainSync { CoreRuntime.detachSurface() }
                }
            }
        } finally {
            CoreRuntime.launchCoreOptions = previousOptions
            CoreRuntime.launchIdentityPath = previousIdentity
            CoreRuntime.bridge.setAudioLowLatency(AudioDefaults.MINIMAL_OUTPUT_LATENCY_DEFAULT)
            CoreRuntime.bridge.setAudioOutputLatencyMs(AudioDefaults.OUTPUT_LATENCY_MS_DEFAULT)
            CoreRuntime.bridge.nativeSelectCore(0)
            CoreRuntime.initialize(context)
            CoreRuntime.settings.clear()
            CoreRuntime.settings.putAll(previousSettings)
            consumer.quitSafely()
            consumer.join()
            root.deleteRecursively()
        }
    }

    private class Result(val name: String, val fps: Double, val silencePercent: Double, val maxQueue: Long)

    private fun measure(name: String, millis: Long): Result {
        val output = output()
        val before = output.stats()!!
        val started = System.nanoTime()
        var lowest = Long.MAX_VALUE
        var highest = 0L
        var slowest = 0L
        while (System.nanoTime() - started < millis * 1_000_000) {
            val call = System.nanoTime()
            val queued = output.stats()!![4]
            slowest = maxOf(slowest, System.nanoTime() - call)
            lowest = minOf(lowest, queued)
            highest = maxOf(highest, queued)
            Thread.sleep(2)
        }
        val after = output.stats()!!
        val seconds = (System.nanoTime() - started) / 1e9
        // The counters start again with a new stream.
        val sameStream = after[6] >= before[6]
        val callbacks = after[6] - if (sameStream) before[6] else 0L
        val silence = after[7] - if (sameStream) before[7] else 0L
        val result = Result(name, (after[9] - before[9]) / seconds, silence * 100.0 / callbacks.coerceAtLeast(1), highest)
        val line = String.format(Locale.US, "%s: fps=%.1f rate=%d burst=%d queue=%d..%d silence=%d of %d, slowest stats call %.1f ms\n",
            name, result.fps, after[2], after[3], lowest, highest, silence, callbacks, slowest / 1e6)
        instrumentation.sendStatus(0, Bundle().apply { putString("stream", line) })
        return result
    }

    private fun output(): NativeAudioOutput {
        val field = CoreRuntime::class.java.getDeclaredField("audioOutput").apply { isAccessible = true }
        return field.get(CoreRuntime) as NativeAudioOutput
    }

    /** What a disconnected device leads to, on the caller's thread. */
    private fun loseStream() {
        val output = output()
        val reopen = NativeAudioOutput::class.java.getDeclaredMethod("reopen").apply { isAccessible = true }
        synchronized(output) { reopen.invoke(output) }
    }
}
