// SPDX-FileCopyrightText: 2026 SBRO
// SPDX-License-Identifier: LicenseRef-EmuCoreH-Proprietary
package com.sbro.emucoreh.core

import android.graphics.PixelFormat
import android.media.ImageReader
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Every console identifies its game, gives its memory to the achievements and keeps the hardcore rules.
 * The server is a stand-in: no account and no network.
 *
 * `raDir`: a folder on the device with the games and the firmware. `raGames`: `console@name;...`, where the
 * console is the number of RetroAchievements.
 */
class AchievementsConsolesInstrumentedTest {
    /** Devices whose GLES window configuration has no alpha channel need `raSurface` = rgbx. */
    private val surfaceFormat get() =
        if (InstrumentationRegistry.getArguments().getString("raSurface") == "rgbx") PixelFormat.RGBX_8888 else PixelFormat.RGBA_8888
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val bridge get() = CoreRuntime.bridge

    private fun coreOf(console: Int) = when (console) { 40 -> 0; 39 -> 3; else -> 1 }

    /** Values of the first and of the console's other memory, shown by the rich presence. */
    private fun watched(console: Int): List<Int> = when (console) {
        1 -> listOf(0x0, 0xfffc)
        9 -> listOf(0x0, 0x10000, 0x10004, 0x90000)
        10 -> listOf(0x0, 0x10000, 0x10004)
        39 -> listOf(0x0, 0x100000, 0x100004)
        40 -> listOf(0x0, 0x10000)
        else -> listOf(0x0, 0x10)
    }

    private fun set(console: Int, large: Boolean): String {
        val icon = "https://example.invalid/icon.png"
        fun achievement(id: Int, memory: String) = JSONObject()
            .put("ID", id).put("Title", "Achievement $id").put("Description", "Do it").put("Flags", 3).put("Points", 5)
            .put("Author", "qa").put("BadgeName", "00000").put("Created", 1_700_000_000).put("Modified", 1_700_000_000)
            .put("Type", JSONObject.NULL).put("Rarity", 10.0).put("RarityHardcore", 5.0).put("MemAddr", memory)
        val display = watched(console).joinToString("|") { "@V(0xX%06x)".format(it) }
        return JSONObject().put("Success", true).put("GameId", 4321).put("Title", "QA").put("ConsoleId", console)
            .put("ImageIconUrl", icon).put("RichPresenceGameId", 4321)
            .put("RichPresencePatch", "Format:V\r\nFormatType=VALUE\r\n\r\nDisplay:\r\nRAM $display\r\n")
            .put("Sets", JSONArray().put(JSONObject().put("AchievementSetId", 1).put("GameId", 4321).put("Title", "QA")
                .put("Type", "core").put("ImageIconUrl", icon).put("Leaderboards", JSONArray())
                .put("Achievements", JSONArray().put(achievement(5000, "1=1.60.")).put(achievement(5001, "0=1.1.")).apply {
                    // As the largest sets: every achievement looks at its own places in the memory and never comes.
                    if (large) repeat(400) { index ->
                        val at = List(10) { "0xH%06x".format((index * 10 + it) * 13 % 0x1c00) }
                        put(achievement(6000 + index, at.joinToString("_") { "$it=d$it" } + "_0=1"))
                    }
                }))).toString()
    }

    private fun md5(bytes: ByteArray) = MessageDigest.getInstance("MD5").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun report(line: String) {
        Log.i("RACON", line)
        InstrumentationRegistry.getInstrumentation().sendStatus(0, Bundle().apply { putString("stream", "RACON $line\n") })
    }

    @Test fun everyConsoleRunsItsAchievements() {
        val arguments = InstrumentationRegistry.getArguments()
        val folder = File(arguments.getString("raDir").orEmpty())
        val games = arguments.getString("raGames").orEmpty().split(';').filter { '@' in it }
        assumeTrue("Supply raDir and raGames", folder.isDirectory && games.isNotEmpty())
        val work = File(context.cacheDir, "achievements-consoles").apply { deleteRecursively(); mkdirs() }
        CoreRuntime.shutdown()
        try {
            for (entry in games) {
                val console = entry.substringBefore('@').toInt()
                val game = File(folder, entry.substringAfter('@'))
                assertTrue("$game", game.canRead())
                val cartridge = game.extension.lowercase() !in setOf("chd", "cue")
                play(console, game, game.takeIf { cartridge }?.let { md5(it.readBytes()) }, folder, work)
                // The same ROM in an archive is the same game.
                if (console == 1 && cartridge) {
                    val archive = File(work, "archive.zip")
                    ZipOutputStream(archive.outputStream()).use { zip ->
                        zip.putNextEntry(ZipEntry(game.name))
                        game.inputStream().use { it.copyTo(zip) }
                    }
                    play(console, archive, md5(game.readBytes()), folder, work)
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

    private fun play(console: Int, game: File, expectedHash: String?, folder: File, work: File) {
        var large = false
        val core = coreOf(console)
        val system = File(work, "system-$console").apply { deleteRecursively(); mkdirs() }
        folder.listFiles().orEmpty().filter { it.name.startsWith("bios_CD") || it.name.startsWith("32X_") }.forEach { it.copyTo(File(system, it.name)) }
        folder.listFiles().orEmpty().firstOrNull { it.name.startsWith("Sega Saturn BIOS (E)") }?.copyTo(File(system, "saturn_bios.bin"))
        val save = File(work, "save-$console").apply { deleteRecursively(); mkdirs() }
        // A console clock that is set: otherwise the Saturn stops at the language screen.
        if (core == 3) File(save, "${game.nameWithoutExtension}.smpc").writeBytes(
            byteArrayOf(1, 0x19, 0x93.toByte(), 0x5C, 0x31, 0x23, 0x59, 0x59, 0, 0, 0, 0))
        val requests = ConcurrentHashMap<String, String>()
        AchievementsHttp.testServer = { _, form ->
            val kind = Regex("(?:^|&)r=([a-z0-9]+)").find(form.orEmpty())?.groupValues?.get(1).orEmpty()
            requests[kind] = form.orEmpty()
            AchievementsHttpResponse(200, when (kind) {
                "login2" -> """{"Success":true,"User":"qa","DisplayName":"qa","Token":"qa","Score":0,"SoftcoreScore":0,"Messages":0}"""
                "achievementsets" -> set(console, large)
                "startsession" -> """{"Success":true,"Unlocks":[],"HardcoreUnlocks":[],"ServerNow":1700000000}"""
                "awardachievement" -> """{"Success":true,"Score":5,"SoftcoreScore":5,"AchievementID":5000,"AchievementsRemaining":1}"""
                else -> """{"Success":true}"""
            }.toByteArray())
        }
        assertTrue(bridge.nativeSelectCore(core))
        bridge.nativeInit(system.absolutePath, save.absolutePath, File(work, "assets").apply { mkdirs() }.absolutePath)
        if (core == 0) bridge.nativeSetOption("ech_dc_hle_bios", "enabled")
        bridge.resetAudioQueue()
        ImageReader.newInstance(640, 480, surfaceFormat, 3).use { reader ->
            reader.setOnImageAvailableListener({ it.acquireLatestImage()?.close() }, Handler(Looper.getMainLooper()))
            val handle = bridge.createSession()
            fun run(frames: Int) = repeat(frames) { bridge.runFrame(handle); if (it % 32 == 0) bridge.resetAudioQueue() }
            fun state() = JSONObject(bridge.achievementsStateJson())
            fun load(hardcore: Boolean) {
                requests.clear()
                bridge.achievementsUnloadGame()
                bridge.achievementsSetEnabled(true)
                bridge.achievementsSetHardcore(hardcore)
                bridge.achievementsLoginWithToken("qa", "qa")
                bridge.achievementsLoadGame(game.absolutePath)
                val deadline = System.nanoTime() + 20_000_000_000
                while (!state().getBoolean("gameLoaded") && System.nanoTime() < deadline) { run(1); Thread.sleep(8) }
                assertTrue("$game: ${state()}", state().getBoolean("gameLoaded"))
            }
            try {
                assertEquals(0, bridge.setSurface(handle, reader.surface, RendererDefaults.CORE_OPENGL))
                assertEquals(bridge.nativeLastBootError(), 0, bridge.loadDisc(handle, game.absolutePath))
                assertTrue(bridge.ensureHardwareContext())
                run(30)
                load(hardcore = true)
                val hash = Regex("(?:^|&)m=([a-f0-9]{32})").find(requests["achievementsets"].orEmpty())?.groupValues?.get(1)
                if (expectedHash != null) assertEquals(game.name, expectedHash, hash)
                assertNotNull(hash)
                assertTrue("Hardcore session: ${requests["startsession"]}", "h=1" in requests["startsession"].orEmpty())
                val seen = linkedSetOf<String>()
                for (step in 0 until 40) { run(30); seen += state().getString("richPresence") }
                assertEquals("${state()}", 1, state().getJSONObject("summary").getInt("unlocked"))
                assertTrue("Unlocked in hardcore: ${requests["awardachievement"]}", "h=1" in requests["awardachievement"].orEmpty())

                // Hardcore: no states.
                assertTrue(bridge.achievementsHardcoreGame())
                val file = File(work, "state-$console")
                assertEquals(0, bridge.saveState(handle, file.absolutePath))
                assertEquals(-6, bridge.loadState(handle, file.absolutePath))
                // But a changed renderer carries the game over, and hardcore stays.
                bridge.achievementsSetSessionRestarts(true)
                assertEquals(0, bridge.loadState(handle, file.absolutePath))
                bridge.achievementsSetSessionRestarts(false)
                assertTrue(bridge.achievementsHardcoreGame())
                // Without hardcore a state loads, and the achievements go on.
                bridge.achievementsSetHardcore(false)
                assertFalse(bridge.achievementsHardcoreGame())
                assertEquals(0, bridge.loadState(handle, file.absolutePath))
                run(60)
                // After a state this session does not count as hardcore, whatever is chosen now.
                bridge.achievementsSetHardcore(true)
                load(hardcore = true)
                assertFalse(bridge.achievementsHardcoreGame())
                assertTrue("${requests["startsession"]}", "h=0" in requests["startsession"].orEmpty())
                assertFalse("${state()}", state().getBoolean("hardcoreActive"))
                assertEquals(console, state().getJSONObject("game").getInt("consoleId"))
                assertTrue("The player is told", "\"hardcoreEnded\":true" in bridge.achievementsPollEventsJson())
                run(60)
                val last = state().getString("richPresence")
                // The cost of a very large set, for the eye and not a check.
                fun frameMillis(): Double {
                    val times = LongArray(300) { index ->
                        val start = System.nanoTime()
                        bridge.runFrame(handle)
                        if (index % 32 == 0) bridge.resetAudioQueue()
                        System.nanoTime() - start
                    }
                    return times.sorted()[150] / 1e6
                }
                val small = frameMillis()
                large = true
                load(hardcore = false)
                report("console $console frame %.2f ms, with 400 achievements %.2f ms, again %.2f ms".format(small, frameMillis(), frameMillis()))
                report("console $console ${game.name} hash $hash | ${seen.size} different, e.g. ${seen.toList().takeLast(2)}, after the state $last")
            } finally {
                bridge.destroySession(handle)
                bridge.achievementsUnloadGame()
            }
        }
    }
}
