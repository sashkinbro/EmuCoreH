// SPDX-FileCopyrightText: 2026 SBRO
// SPDX-License-Identifier: LicenseRef-EmuCoreH-Proprietary
package com.sbro.emucoreh.data

import com.sbro.emucoreh.ui.settings.resolveAgainst
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PerGameSettingsEditTest {
    private val dir: File = Files.createTempDirectory("per-game-edit").toFile()
    private val file = File(dir, "per-game-settings.json")
    private val failures = AtomicInteger()
    private fun repository() = PerGameSettingsRepository(file) { _, _ -> val _ = failures.incrementAndGet() }

    @After fun tearDown() { dir.deleteRecursively() }

    private fun new(key: String) = PerGameSettings(gameKey = key, gameTitle = key, gameSerial = null, providedKeys = setOf("coreOptions"))

    @Test fun editsFromSeveralWritersKeepEveryChange() {
        val start = CountDownLatch(1)
        val writers = (0 until 4).map { writer ->
            thread {
                val repository = repository()
                start.await()
                repeat(10) { step ->
                    repository.edit("game") { existing ->
                        (existing ?: new("game")).let { it.copy(coreOptions = it.coreOptions + ("$writer-$step" to "on")) }
                    }
                }
            }
        }
        start.countDown()
        writers.forEach { it.join() }
        assertEquals(40, repository().get("game")!!.coreOptions.size)
        assertEquals(0, failures.get())
    }

    @Test fun gamepadButtonsAndOwnTouchControlsSurviveReopeningTheManager() {
        val defaults = PerGameSettings(gameKey = "game", gameTitle = "Game", gameSerial = null)
        val bindings = mapOf(0 to mapOf("l2" to 104, "r2" to 105))
        val controls = CustomTouchControlLibrary.Empty
        val layout = TouchControlsLayoutProfile()
        val repository = repository()
        repository.save(defaults.copy(gamepadBindingsByPad = bindings, customTouchControls = controls, touchControlsLayout = layout))
        val reopened = repository().get("game")!!.resolveAgainst(defaults)
        assertEquals(bindings, reopened.gamepadBindingsByPad)
        repository.save(reopened.copy(renderer = defaults.renderer + 1))
        val again = repository().get("game")!!.resolveAgainst(defaults)
        assertEquals(bindings, again.gamepadBindingsByPad)
        assertEquals(controls, again.customTouchControls)
        assertEquals(layout, again.touchControlsLayout)
    }

    /** A field left out where the profile is read, or where the manager opens it, is lost at the next change. */
    @Test fun everyNumberAndSwitchSurvivesTheFileAndTheManager() {
        val defaults = PerGameSettings(gameKey = "game", gameTitle = "Game", gameSerial = null)
        val lost = PerGameSettings::class.java.declaredFields
            .filter { !java.lang.reflect.Modifier.isStatic(it.modifiers) && it.type in setOf(Int::class.java, Boolean::class.java, Float::class.java) }
            .onEach { it.isAccessible = true }
            .filterNot { field ->
                val candidates: List<Any> = when (val value = field.get(defaults)) {
                    is Boolean -> listOf(!value)
                    is Int -> listOf(value + 1, value - 1, value + 5, value + 10, value - 10, 12, 14, 60)
                    is Float -> listOf(value + 1f, value - 1f, value + 0.5f)
                    else -> error(field.name)
                }
                candidates.any { candidate ->
                    val changed = defaults.copy().also { field.set(it, candidate) }
                    field.get(changed.toJson().toPerGameSettings().resolveAgainst(defaults)) == candidate
                }
            }
        assertEquals(emptyList<String>(), lost.map { it.name })
    }

    @Test fun nullLeavesTheFileUntouchedAndOtherGamesStay() {
        val repository = repository()
        repository.edit("missing") { null }
        assertEquals(false, file.exists())
        repository.save(new("a"))
        repository.edit("b") { existing -> assertNull(existing); new("b") }
        val before = file.readBytes()
        repository.edit("a") { null }
        assertEquals(before.toList(), file.readBytes().toList())
        assertEquals(setOf("a", "b"), repository.getAll().map { it.gameKey }.toSet())
    }
}
