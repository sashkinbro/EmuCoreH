// SPDX-FileCopyrightText: 2026 SBRO
// SPDX-License-Identifier: LicenseRef-EmuCoreH-Proprietary
package com.sbro.emucoreh.core

import android.graphics.PixelFormat
import android.media.ImageReader
import android.os.Bundle
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.concurrent.ConcurrentLinkedQueue
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * A large achievement set arrives while a Dreamcast game runs. The server is a stand-in: no account and
 * no network. Arguments: `raGame` (a disc on the device) and optionally `raBios` (dc_boot.bin).
 */
class AchievementsLoadInstrumentedTest {
    /** Devices whose GLES window configuration has no alpha channel need `raSurface` = rgbx. */
    private val surfaceFormat get() =
        if (InstrumentationRegistry.getArguments().getString("raSurface") == "rgbx") PixelFormat.RGBX_8888 else PixelFormat.RGBA_8888
    private val achievements = 1000

    private fun definitions(): String {
        val conditions = (0 until 24).joinToString("_") { "0xX${"%06x".format(0x10000 + it * 64)}=${it + 7}" }
        val list = JSONArray()
        for (index in 0 until achievements) list.put(JSONObject()
            .put("ID", 5000 + index).put("Title", "Achievement $index").put("Description", "Do the thing number $index")
            .put("Flags", 3).put("Points", 5).put("Author", "qa").put("BadgeName", "00000")
            .put("Created", 1_700_000_000).put("Modified", 1_700_000_000).put("Type", JSONObject.NULL)
            .put("Rarity", 10.0).put("RarityHardcore", 5.0)
            // The first one is earned after 60 frames, the others never: 4-byte values nobody writes.
            .put("MemAddr", if (index == 0) "1=1.60." else "0xX${"%06x".format(0x20000 + index * 4)}=${987654321 + index}_$conditions"))
        val icon = "https://example.invalid/icon.png"
        return JSONObject().put("Success", true).put("GameId", 4321).put("Title", "QA disc").put("ConsoleId", 40)
            .put("ImageIconUrl", icon).put("RichPresenceGameId", 4321).put("RichPresencePatch", "")
            .put("Sets", JSONArray().put(JSONObject().put("AchievementSetId", 1).put("GameId", 4321)
                .put("Title", "QA disc").put("Type", "core").put("ImageIconUrl", icon)
                .put("Achievements", list).put("Leaderboards", JSONArray()))).toString()
    }

    @Test fun aLargeSetArrivesWithoutHoldingAFrameAndIsEvaluatedAfterwards() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val arguments = InstrumentationRegistry.getArguments()
        val game = File(arguments.getString("raGame").orEmpty())
        assumeTrue("Supply raGame", game.isFile && game.canRead())
        val context = instrumentation.targetContext
        val work = File(context.cacheDir, "achievements-qa").apply { deleteRecursively(); mkdirs() }
        val system = File(work, "system/dc").apply { mkdirs() }.parentFile!!
        arguments.getString("raBios")?.let { File(it).copyTo(File(system, "dc/dc_boot.bin")) }
        val requests = ConcurrentLinkedQueue<String>()
        val definitions = definitions()
        AchievementsHttp.testServer = { _, form ->
            val kind = Regex("(?:^|&)r=([a-z0-9]+)").find(form.orEmpty())?.groupValues?.get(1).orEmpty()
            requests += if (kind == "achievementsets") "$kind " + Regex("[a-f0-9]{32}").find(form.orEmpty())?.value else kind
            Thread.sleep(300)
            AchievementsHttpResponse(200, when (kind) {
                "login2" -> """{"Success":true,"User":"qa","DisplayName":"qa","Token":"qa","Score":0,"SoftcoreScore":0,"Messages":0}"""
                "achievementsets" -> definitions
                "startsession" -> """{"Success":true,"Unlocks":[],"HardcoreUnlocks":[],"ServerNow":1700000000}"""
                "awardachievement" -> """{"Success":true,"Score":5,"SoftcoreScore":5,"AchievementID":5000,"AchievementsRemaining":999}"""
                else -> """{"Success":true}"""
            }.toByteArray())
        }
        CoreRuntime.shutdown()
        val bridge = CoreRuntime.bridge
        try {
            assertTrue(bridge.nativeSelectCore(0))
            bridge.nativeInit(system.absolutePath, File(work, "save").apply { mkdirs() }.absolutePath,
                File(work, "assets").apply { mkdirs() }.absolutePath)
            bridge.nativeSetOption("ech_dc_per_content_vmus", "All VMUs")
            if (arguments.getString("raBios") == null) bridge.nativeSetOption("ech_dc_hle_bios", "enabled")
            bridge.resetAudioQueue()
            val format = if (arguments.getString("raSurface") == "rgbx") PixelFormat.RGBX_8888 else PixelFormat.RGBA_8888
            ImageReader.newInstance(640, 480, format, 3).use { reader ->
                reader.setOnImageAvailableListener({ it.acquireLatestImage()?.close() }, android.os.Handler(android.os.Looper.getMainLooper()))
                val handle = bridge.createSession()
                try {
                    assertEquals(0, bridge.setSurface(handle, reader.surface, RendererDefaults.CORE_OPENGL))
                    assertEquals(bridge.nativeLastBootError(), 0, bridge.loadDisc(handle, game.absolutePath))
                    assertTrue(bridge.ensureHardwareContext())
                    repeat(900) { bridge.runFrame(handle); if (it % 64 == 0) bridge.resetAudioQueue() }
                    bridge.achievementsSetEnabled(true)
                    bridge.achievementsSetHardcore(false)
                    bridge.achievementsLoginWithToken("qa", "qa")
                    bridge.achievementsLoadGame(game.absolutePath)
                    // Paced like play, so that the answers arrive between and during frames.
                    val times = LongArray(600)
                    var loadedAt = -1
                    var awardedAt = -1
                    val events = mutableListOf<String>()
                    for (frame in times.indices) {
                        val start = System.nanoTime()
                        bridge.runFrame(handle)
                        times[frame] = System.nanoTime() - start
                        if (frame % 64 == 0) bridge.resetAudioQueue()
                        // Asking for the state would wait for the client, so ask only between frames that are measured.
                        if (loadedAt < 0 && "startsession" in requests && frame % 10 == 0 &&
                            JSONObject(bridge.achievementsStateJson()).getBoolean("gameLoaded")) loadedAt = frame
                        if (awardedAt < 0 && "awardachievement" in requests) awardedAt = frame
                        Thread.sleep(maxOf(0L, 16 - (System.nanoTime() - start) / 1_000_000))
                    }
                    val polled = JSONArray(bridge.achievementsPollEventsJson())
                    for (index in 0 until polled.length()) events += polled.getJSONObject(index).getString("type")
                    val sorted = times.sorted()
                    val line = "RAQA frames ms: median %.1f, p99 %.1f, longest %s | loaded at %d, awarded at %d, %s".format(
                        sorted[300] / 1e6, sorted[594] / 1e6,
                        times.withIndex().sortedByDescending { it.value }.take(4).joinToString { "%.1f@%d".format(it.value / 1e6, it.index) },
                        loadedAt, awardedAt, requests.joinToString(","))
                    Log.i("RAQA", line)
                    instrumentation.sendStatus(0, Bundle().apply { putString("stream", "$line\n") })
                    val state = JSONObject(bridge.achievementsStateJson())
                    assertEquals("", state.getString("lastError"))
                    assertEquals(achievements, state.getJSONObject("summary").getInt("total"))
                    assertEquals(1, state.getJSONObject("summary").getInt("unlocked"))
                    assertTrue("$events", "game_loaded" in events && "achievement_triggered" in events)
                    assertTrue("Sixty frames were counted after the load", loadedAt in 0..awardedAt)

                    // Leaving while a set is on its way: nothing of it may arrive in the next game.
                    bridge.achievementsUnloadGame()
                    bridge.achievementsLoadGame(game.absolutePath)
                    repeat(5) { bridge.runFrame(handle) }
                    bridge.achievementsUnloadGame()
                    repeat(120) { bridge.runFrame(handle); Thread.sleep(8) }
                    val after = JSONObject(bridge.achievementsStateJson())
                    assertFalse(after.getBoolean("gameLoaded"))
                    assertEquals("", after.getString("lastError"))
                } finally {
                    bridge.destroySession(handle)
                }
            }
        } finally {
            bridge.achievementsLogout()
            bridge.achievementsSetEnabled(false)
            AchievementsHttp.testServer = null
            assertTrue(bridge.nativeSelectCore(0))
            work.deleteRecursively()
            CoreRuntime.initialize(context)
        }
    }
}
