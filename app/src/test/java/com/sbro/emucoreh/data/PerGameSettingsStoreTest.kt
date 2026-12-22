package com.sbro.emucoreh.data

import org.json.JSONException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException
import java.util.concurrent.CyclicBarrier
import kotlin.concurrent.thread

class PerGameSettingsStoreTest {
    @get:Rule val folder = TemporaryFolder()

    private val file by lazy { File(folder.root, "per-game-settings.json") }

    private val failures = java.util.Collections.synchronizedList(mutableListOf<Exception>())

    private fun repository() = PerGameSettingsRepository(file) { _, error -> val _ = failures.add(error) }

    private fun profile(key: String) = PerGameSettings(gameKey = key, gameTitle = "Game $key")

    @Test fun savesFromSeveralRepositoriesKeepEveryProfile() {
        val writers = 4
        val perWriter = 20
        val start = CyclicBarrier(writers)
        (0 until writers).map { writer ->
            thread {
                val repository = repository()
                val _ = start.await()
                repeat(perWriter) { repository.save(profile("$writer-$it")) }
            }
        }.forEach { it.join() }

        assertEquals(writers * perWriter, repository().getAll().size)
        assertEquals(listOf(file.name), folder.root.list()!!.toList())
    }

    @Test fun readersNeverSeeAPartialFile() {
        val repository = repository()
        repeat(30) { repository.save(profile("seed-$it")) }
        val sizes = mutableSetOf<Int>()
        val writer = thread { repeat(60) { repository.save(profile("seed-0")) } }
        while (writer.isAlive) {
            // Windows refuses to open a file that is being replaced; Android does not.
            var refused = false
            val reader = PerGameSettingsRepository(file) { _, error ->
                if (error is IOException) refused = true else throw error
            }
            val size = reader.getAll().size
            if (!refused) { val _ = sizes.add(size) }
        }
        writer.join()
        assertEquals(setOf(30), sizes)
    }

    @Test fun damagedFileIsSetAsideBeforeTheNextSave() {
        val damaged = "{\"profiles\": [{\"gameKey\": \"old"
        file.writeText(damaged)
        val repository = repository()

        assertTrue(repository.getAll().isEmpty())
        assertEquals("Reading must not touch the file", damaged, file.readText())
        repository.save(profile("new"))

        assertEquals(damaged, File(folder.root, "per-game-settings.json.corrupt").readText())
        assertEquals(listOf("new"), repository.getAll().map { it.gameKey })
    }

    @Test fun damagedFileFailsABackupButNotARollbackImage() {
        file.writeText("{")
        val repository = repository()
        val _ = assertThrows(JSONException::class.java) { repository.exportJson() }
        assertEquals(0, repository.exportReadableJson().getJSONArray("profiles").length())
    }

    @Test fun unreadableStoreIsLeftAlone() {
        // A directory in place of the file fails every read and write with an IOException.
        assertTrue(file.mkdir())
        assertTrue(File(file, "keep").createNewFile())
        val repository = repository()
        repository.save(profile("new"))
        repository.delete("new")
        assertEquals(2, failures.size)
        assertTrue(File(file, "keep").exists())
        assertFalse(File(folder.root, "per-game-settings.json.corrupt").exists())
    }

    @Test fun deleteAndImportRoundTrip() {
        val repository = repository()
        assertTrue(repository.getAll().isEmpty())
        repository.save(profile("b"))
        repository.save(profile("a"))
        val exported = repository.exportJson()
        repository.delete("a")
        assertEquals(listOf("b"), repository.getAll().map { it.gameKey })
        repository.importJson(exported)
        assertEquals(listOf("a", "b"), repository.getAll().map { it.gameKey })
        repository.deleteAll()
        assertTrue(repository.getAll().isEmpty())
    }
}
