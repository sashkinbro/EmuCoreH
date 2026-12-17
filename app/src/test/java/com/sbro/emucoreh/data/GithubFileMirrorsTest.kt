package com.sbro.emucoreh.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.fail
import org.junit.Test
import java.io.IOException

class GithubFileMirrorsTest {
    @Test
    fun rawRepositoryFileGetsGithubAndJsDelivrMirrors() {
        assertEquals(
            listOf(
                "https://raw.githubusercontent.com/sashkinbro/EmuCoreH-Cheat/main/files/dreamcast/T-8101N.cht",
                "https://github.com/sashkinbro/EmuCoreH-Cheat/raw/main/files/dreamcast/T-8101N.cht",
                "https://cdn.jsdelivr.net/gh/sashkinbro/EmuCoreH-Cheat@main/files/dreamcast/T-8101N.cht"
            ),
            githubFileMirrors("https://raw.githubusercontent.com/sashkinbro/EmuCoreH-Cheat/main/files/dreamcast/T-8101N.cht")
        )
    }

    @Test
    fun releaseAssetsAndOtherHostsStayAsTheyAre() {
        val asset = "https://github.com/sashkinbro/EmuCoreH-Textures/releases/download/t/pack.zip"
        assertEquals(listOf(asset), githubFileMirrors(asset))
        val short = "https://raw.githubusercontent.com/sashkinbro/repo"
        assertEquals(listOf(short), githubFileMirrors(short))
        val emptySegment = "https://raw.githubusercontent.com/sashkinbro//main/file.zip"
        assertEquals(listOf(emptySegment), githubFileMirrors(emptySegment))
    }

    @Test
    fun downloadFallsBackToTheNextMirrorWhenAHostFails() {
        val tried = mutableListOf<String>()
        val result = downloadFromMirrors("https://raw.githubusercontent.com/o/r/main/a.zip") { url ->
            tried += url
            if (!url.startsWith("https://cdn.jsdelivr.net/")) throw IOException("blocked")
            "ok"
        }
        assertEquals("ok", result)
        assertEquals(3, tried.size)
    }

    @Test
    fun firstWorkingSourceIsUsedWithoutTryingMirrors() {
        val tried = mutableListOf<String>()
        downloadFromMirrors("https://raw.githubusercontent.com/o/r/main/a.zip") { url -> tried += url }
        assertEquals(listOf("https://raw.githubusercontent.com/o/r/main/a.zip"), tried)
    }

    @Test
    fun lastFailureIsRethrownWhenEverySourceFails() {
        val last = IllegalArgumentException("not a cheat file")
        try {
            downloadFromMirrors<Unit>("https://raw.githubusercontent.com/o/r/main/a.cht") { url ->
                if (url.startsWith("https://cdn.jsdelivr.net/")) throw last
                throw IOException("blocked")
            }
            fail("expected failure")
        } catch (error: IllegalArgumentException) {
            assertSame(last, error)
        }
    }
}
