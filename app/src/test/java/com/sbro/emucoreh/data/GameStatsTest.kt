package com.sbro.emucoreh.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

class GameStatsPeriodsTest {

    @Test
    fun `iso week keys match the cloud function`() {
        assertEquals("W_2026-W01", GameStatsPeriods.weekKey(utc(2025, 12, 29, 12)))
        assertEquals("W_2026-W01", GameStatsPeriods.weekKey(utc(2026, 1, 1, 0)))
        assertEquals("W_2026-W01", GameStatsPeriods.weekKey(utc(2026, 1, 4, 23)))
        assertEquals("W_2026-W02", GameStatsPeriods.weekKey(utc(2026, 1, 5, 0)))
        assertEquals("W_2026-W40", GameStatsPeriods.weekKey(utc(2026, 10, 3, 0)))
        assertEquals("W_2026-W53", GameStatsPeriods.weekKey(utc(2026, 12, 31, 0)))
        assertEquals("W_2026-W53", GameStatsPeriods.weekKey(utc(2027, 1, 1, 0)))
    }

    @Test
    fun `month keys are zero padded`() {
        assertEquals("M_2026-01", GameStatsPeriods.monthKey(utc(2026, 1, 31, 23)))
        assertEquals("M_2026-10", GameStatsPeriods.monthKey(utc(2026, 10, 3, 0)))
        assertEquals("M_2026-12", GameStatsPeriods.monthKey(utc(2026, 12, 1, 0)))
    }

    @Test
    fun `expire timestamps are after the period end`() {
        val weekExpire = GameStatsPeriods.weekExpireAtMs(utc(2026, 10, 3, 0))
        assertTrue(weekExpire > utc(2026, 10, 5, 0))
        val monthExpire = GameStatsPeriods.monthExpireAtMs(utc(2026, 10, 3, 0))
        assertTrue(monthExpire > utc(2026, 11, 1, 0))
    }

    @Test
    fun `period document id uses the counter key`() {
        assertEquals(
            "SLUS-20946_W_2026-W40",
            GameStatsPeriods.periodStatDocId("SLUS-20946", "W_2026-W40")
        )
    }

    private fun utc(year: Int, month: Int, day: Int, hour: Int): Long {
        return LocalDate.of(year, month, day)
            .atTime(LocalTime.of(hour, 0))
            .toInstant(ZoneOffset.UTC)
            .toEpochMilli()
    }
}

class GameStatsKeyTest {

    @Test
    fun `accepts normalized serial keys`() {
        assertTrue(isValidGameStatKey("SLUS-20946"))
        assertTrue(isValidGameStatKey("SCUS_97399"))
        assertTrue(isValidGameStatKey("SLES-52541"))
    }

    @Test
    fun `rejects malformed keys`() {
        assertFalse(isValidGameStatKey(null))
        assertFalse(isValidGameStatKey(""))
        assertFalse(isValidGameStatKey("slus-20946"))
        assertFalse(isValidGameStatKey("SLUS 20946"))
        assertFalse(isValidGameStatKey("SLUS.20946"))
        assertFalse(isValidGameStatKey("A".repeat(49)))
    }
}

class GameTopGroupingTest {

    @Test
    fun `merges regional serials of the same game`() {
        val us = TopGameStat(
            key = "SLUS-20946",
            serial = "SLUS-20946",
            title = "Grand Theft Auto: San Andreas",
            platform = "Dreamcast",
            totalPlayTimeMs = 1_000L,
            sessions = 2,
            players = 1,
            lastPlayedAtMs = 100L,
            igdbId = 42L
        )
        val eu = us.copy(
            key = "SLES-52541",
            serial = "SLES-52541",
            totalPlayTimeMs = 500L,
            sessions = 1,
            players = 1,
            lastPlayedAtMs = 200L
        )

        val grouped = groupTopGames(listOf(us, eu))

        assertEquals(1, grouped.size)
        assertEquals("SLUS-20946", grouped.first().key)
        assertEquals(1_500L, grouped.first().totalPlayTimeMs)
        assertEquals(3, grouped.first().sessions)
        assertEquals(2, grouped.first().players)
        assertEquals(200L, grouped.first().lastPlayedAtMs)
    }

    @Test
    fun `keeps unresolved games separate and sorts by time`() {
        val unresolved = TopGameStat(
            key = "SLPM-65788",
            serial = "SLPM-65788",
            title = "Unknown",
            platform = "Dreamcast",
            totalPlayTimeMs = 900L,
            sessions = 1,
            players = 1,
            lastPlayedAtMs = null,
            igdbId = null
        )
        val resolved = TopGameStat(
            key = "SLUS-20946",
            serial = "SLUS-20946",
            title = "GTA SA",
            platform = "Dreamcast",
            totalPlayTimeMs = 1_000L,
            sessions = 1,
            players = 1,
            lastPlayedAtMs = 1L,
            igdbId = 42L
        )

        val grouped = groupTopGames(listOf(unresolved, resolved))

        assertEquals(2, grouped.size)
        assertEquals("SLUS-20946", grouped[0].key)
        assertEquals("SLPM-65788", grouped[1].key)
    }
}

class GameStatIdentityTest {
    private val noArcade: () -> com.sbro.emucoreh.data.catalog.ArcadeCatalogRepository.ArcadeGame? = { null }
    private val noCatalog: (String) -> CatalogIdentity? = { null }

    @Test
    fun `serial games keep their profile key and platform`() {
        val dreamcast = resolveGameStatIdentity("MK-51035", "Sonic Adventure", null, false, noArcade, noCatalog)
        assertEquals(GameStatIdentity("MK-51035", "MK-51035", "Sonic Adventure", "Dreamcast"), dreamcast)
        val genesis = resolveGameStatIdentity("GM 00001009-00", "Sonic", "GENESIS", false, noArcade, noCatalog)
        assertEquals("S_GENESIS_GM_00001009-00", genesis?.key)
        assertEquals("Genesis", genesis?.platform)
        val saturn = resolveGameStatIdentity("MK-51035", "Other", "SATURN", false, noArcade, noCatalog)
        assertTrue(saturn!!.key != dreamcast!!.key)
    }

    @Test
    fun `games without a usable serial are counted under the catalogue id`() {
        val catalog: (String) -> CatalogIdentity? = { CatalogIdentity(77L, "Alex Kidd in Miracle World") }
        val sms = resolveGameStatIdentity(null, "alex kidd", "MASTER_SYSTEM", false, noArcade, catalog)
        assertEquals("G_MASTER_SYSTEM_77", sms?.key)
        assertEquals("Alex Kidd in Miracle World", sms?.title)
        assertEquals(77L, catalogIdFromStatKey(sms!!.key))
        val zeroSerial = resolveGameStatIdentity("GM 00000000-00", "x", "GENESIS", false, noArcade, catalog)
        assertEquals("G_GENESIS_77", zeroSerial?.key)
        assertEquals(null, catalogIdFromStatKey("S_GENESIS_GM_00001009-00"))
    }

    @Test
    fun `unknown files are never published`() {
        assertEquals(null, resolveGameStatIdentity(null, "my private file", "GENESIS", false, noArcade, noCatalog))
        assertEquals(null, resolveGameStatIdentity(null, "unknown", null, true, noArcade, noCatalog))
    }

    @Test
    fun `arcade clones share their parent romset`() {
        val clone = com.sbro.emucoreh.data.catalog.ArcadeCatalogRepository.ArcadeGame(
            romset = "vf4evoa", title = "Virtua Fighter 4 Evolution", parent = "vf4evo", bios = "naomi2"
        )
        val identity = resolveGameStatIdentity(null, "vf4evoa", null, true, { clone }, noCatalog)
        assertEquals("A_VF4EVO", identity?.key)
        assertEquals("Sega Naomi 2", identity?.platform)
    }
}

class GameTopPlatformGroupingTest {
    @Test
    fun `the same title on two consoles stays separate`() {
        val genesis = TopGameStat("A1", null, "Sonic", "Genesis", 10L, 1, 1, null, igdbId = 5L)
        val gameGear = genesis.copy(key = "B1", platform = "Game Gear")
        assertEquals(2, groupTopGames(listOf(genesis, gameGear)).size)
    }

    @Test
    fun `pending deltas merge per game and period`() {
        val day = 1_800_000_000_000L
        fun delta(key: String, ms: Long, at: Long, first: Boolean = false) =
            GameStatsDelta(key, key, "A", "Dreamcast", ms, 1L, at, first)
        val merged = mergePendingGameStats(listOf(delta("K", 1_000, day, true)), listOf(delta("K", 2_000, day + 1_000)))
        assertEquals(1, merged.size)
        assertEquals(3_000L, merged[0].durationMs)
        assertTrue(merged[0].firstPlay)
        assertEquals(2, mergePendingGameStats(merged, listOf(delta("K", 500, day + 40L * 86_400_000L))).size)
        assertEquals(50, mergePendingGameStats(emptyList(), (0 until 80).map { delta("K$it", 1, day) }).size)
    }
}
