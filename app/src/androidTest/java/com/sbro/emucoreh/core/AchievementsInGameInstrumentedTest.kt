// SPDX-FileCopyrightText: 2026 SBRO
// SPDX-License-Identifier: LicenseRef-EmuCoreH-Proprietary
package com.sbro.emucoreh.core

import android.app.Instrumentation
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.view.KeyEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry
import com.sbro.emucoreh.MainActivity
import com.sbro.emucoreh.R
import com.sbro.emucoreh.data.AppPreferences
import com.sbro.emucoreh.data.RetroAchievementsRepository
import java.io.File
import java.util.concurrent.ConcurrentLinkedQueue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * What the player sees in the app itself: the popups, the refusals of hardcore, and the achievements after another
 * renderer. The server is a stand-in. Arguments: `raDir`, `raFiles` (names separated by `;`). Does nothing where
 * somebody is signed in to RetroAchievements.
 */
class AchievementsInGameInstrumentedTest {
    private val instrumentation: Instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val pictures = File(context.getExternalFilesDir(null), "achievements-qa")
    private val sessions = ConcurrentLinkedQueue<String>()

    private fun set(): String {
        val icon = "https://example.invalid/icon.png"
        val achievement = JSONObject().put("ID", 5000).put("Title", "Two seconds").put("Description", "Play for a while")
            .put("Flags", 3).put("Points", 5).put("Author", "qa").put("BadgeName", "00000").put("Created", 1_700_000_000)
            .put("Modified", 1_700_000_000).put("Type", JSONObject.NULL).put("Rarity", 10.0).put("RarityHardcore", 5.0)
            .put("MemAddr", "1=1.120.")
        return JSONObject().put("Success", true).put("GameId", 4321).put("Title", "QA game").put("ConsoleId", 1)
            .put("ImageIconUrl", icon).put("RichPresenceGameId", 4321).put("RichPresencePatch", "")
            .put("Sets", JSONArray().put(JSONObject().put("AchievementSetId", 1).put("GameId", 4321).put("Title", "QA game")
                .put("Type", "core").put("ImageIconUrl", icon).put("Leaderboards", JSONArray())
                .put("Achievements", JSONArray().put(achievement)))).toString()
    }

    private fun nodes(node: AccessibilityNodeInfo? = instrumentation.uiAutomation.rootInActiveWindow): List<AccessibilityNodeInfo> =
        if (node == null) emptyList() else listOf(node) + (0 until node.childCount).flatMap { nodes(node.getChild(it)) }

    private fun find(text: String): AccessibilityNodeInfo? {
        // Setting it again forgets the old contents of the screen, which would be told for a new popup.
        instrumentation.uiAutomation.run { serviceInfo = serviceInfo }
        return nodes().firstOrNull {
            it.text?.toString()?.contains(text) == true || it.contentDescription?.toString() == text
        }
    }

    private fun await(text: String, seconds: Int = 20, action: () -> Unit = {}) {
        val deadline = System.nanoTime() + seconds * 1_000_000_000L
        while (System.nanoTime() < deadline) {
            if (find(text) != null) return
            action()
            Thread.sleep(150)
        }
        picture("missing")
        fail("Not on the screen: $text; there is ${nodes().mapNotNull { it.text ?: it.contentDescription }}; " +
            NativeApp.achievementsStateJson() + NativeApp.achievementsAchievementsJson())
    }

    private fun click(text: String) {
        val deadline = System.nanoTime() + 20_000_000_000L
        while (System.nanoTime() < deadline) {
            instrumentation.uiAutomation.run { serviceInfo = serviceInfo }
            // The menu may still be moving, and a button may be told by its child. The last one: the automatic save comes before the slot.
            val clicked = nodes().filter { it.text?.toString() == text || it.contentDescription?.toString() == text }.asReversed().any { found ->
                generateSequence(found) { it.parent }.firstOrNull { it.isClickable }
                    ?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
            }
            if (!clicked) nodes().filter { it.isScrollable }.forEach { it.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) }
            Thread.sleep(600)
            if (clicked) return
        }
        picture("missing")
        fail("Cannot click $text; there is ${nodes().map { "${it.text}/${it.contentDescription}/${it.isClickable}" }}")
    }

    private fun picture(name: String) = File(pictures, "$name.png").outputStream().use {
        instrumentation.uiAutomation.takeScreenshot().compress(Bitmap.CompressFormat.PNG, 100, it)
    }

    @Test fun popupsAndHardcoreInTheGame() {
        val arguments = InstrumentationRegistry.getArguments()
        val folder = File(arguments.getString("raDir").orEmpty())
        val names = arguments.getString("raFiles").orEmpty().split(';').filter(String::isNotBlank)
        assumeTrue("Supply raDir and raFiles", folder.isDirectory && names.isNotEmpty())
        val preferences = AppPreferences(context)
        assumeTrue("Somebody is signed in", runBlocking { preferences.retroAchievementsToken.first() } == null)
        val enabled = runBlocking { preferences.retroAchievementsEnabled.first() }
        val hardcore = runBlocking { preferences.retroAchievementsHardcore.first() }
        val renderer = runBlocking { preferences.renderer.first() }
        pictures.apply { deleteRecursively(); mkdirs() }
        // This folder is kept out of the play time.
        val games = File(context.cacheDir, "autotest-elf/achievements-qa").apply { deleteRecursively(); mkdirs() }
        AchievementsHttp.testServer = { _, form ->
            val kind = Regex("(?:^|&)r=([a-z0-9]+)").find(form.orEmpty())?.groupValues?.get(1).orEmpty()
            if (kind == "startsession") sessions += form.orEmpty()
            AchievementsHttpResponse(200, when (kind) {
                "login2" -> """{"Success":true,"User":"qa","DisplayName":"qa","Token":"qa","Score":0,"SoftcoreScore":0,"Messages":0}"""
                "achievementsets" -> set()
                "startsession" -> """{"Success":true,"Unlocks":[],"HardcoreUnlocks":[],"ServerNow":1700000000}"""
                "awardachievement" -> """{"Success":true,"Score":5,"SoftcoreScore":5,"AchievementID":5000,"AchievementsRemaining":0}"""
                else -> """{"Success":true}"""
            }.toByteArray())
        }
        val repository = RetroAchievementsRepository.get(context)
        try {
            runBlocking {
                preferences.setRetroAchievementsUsername("qa")
                preferences.setRetroAchievementsToken("qa")
                preferences.setRetroAchievementsHardcore(true)
                preferences.setRetroAchievementsEnabled(true)
            }
            for ((index, name) in names.withIndex()) {
                val game = File(folder, name).copyTo(File(games, name))
                sessions.clear()
                instrumentation.startActivitySync(Intent(context, MainActivity::class.java).apply {
                    action = Intent.ACTION_VIEW
                    putExtra("ROM", game.absolutePath)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                })
                val loaded = context.getString(R.string.achievements_game_loaded, "QA game")
                await(loaded, 40)
                picture("$index-loaded")
                await("Two seconds")
                picture("$index-unlocked")
                assertTrue(NativeApp.achievementsHardcoreGame())

                instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
                click(context.getString(R.string.emulation_quick_save_desc))
                Thread.sleep(3000)
                if (find(context.getString(R.string.settings_graphics_tab)) == null && find(context.getString(R.string.emulation_quick_load_desc)) == null) {
                    instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
                }
                click(context.getString(R.string.emulation_quick_load_desc))
                val refused = context.getString(R.string.achievements_hardcore_blocked)
                // The app may ask first.
                await(refused, 6) { find(context.getString(R.string.emulation_quick_load_confirm_title))?.let {
                    nodes().last { it.text?.toString() == context.getString(R.string.emulation_quick_load) }.let { button ->
                        generateSequence(button) { it.parent }.firstOrNull { it.isClickable }?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                    }
                } }
                picture("$index-refused")

                if (!CoreRuntime.platform.isSaturn) {
                    Thread.sleep(2500)
                    if (find(context.getString(R.string.settings_graphics_tab)) == null) instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)
                    click(context.getString(R.string.settings_graphics_tab))
                    val restarts = CoreRuntime.rendererRestarts
                    click(context.getString(if (CoreRuntime.runningRenderer() == RendererDefaults.VULKAN) R.string.settings_renderer_opengl else R.string.settings_renderer_vulkan))
                    await(loaded, 30)
                    picture("$index-renderer")
                    assertEquals(restarts + 1, CoreRuntime.rendererRestarts)
                    assertTrue("Hardcore after the new renderer", NativeApp.achievementsHardcoreGame())
                    assertEquals("$sessions", 2, sessions.size)
                    assertTrue("$sessions", sessions.all { "h=1" in it })
                }
                instrumentation.sendStatus(0, Bundle().apply { putString("stream", "RAUI $name ok\n") })
            }
        } finally {
            repository.logout()
            runBlocking {
                preferences.setRetroAchievementsUsername(null)
                preferences.setRetroAchievementsToken(null)
                preferences.setRetroAchievementsEnabled(enabled)
                preferences.setRetroAchievementsHardcore(hardcore)
                preferences.setRenderer(renderer)
            }
            games.deleteRecursively()
            Thread.sleep(500)
            AchievementsHttp.testServer = null
        }
    }
}
