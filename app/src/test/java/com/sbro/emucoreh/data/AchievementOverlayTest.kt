// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AchievementOverlayTest {
    private val all = AchievementOverlaySettings()

    private fun indicator(kind: String, id: Int, text: String = "", active: Boolean = true) =
        event("indicator", id = id, indicatorKind = kind, active = active, text = text)

    private fun event(
        type: String,
        title: String = "",
        id: Int = 0,
        indicatorKind: String = "",
        active: Boolean = false,
        text: String = "",
        score: String = ""
    ) = RetroAchievementsEvent(
        type = type,
        title = title,
        description = "",
        points = 0,
        badgeUrl = "",
        message = "",
        id = id,
        indicatorKind = indicatorKind,
        active = active,
        text = text,
        score = score
    )

    private fun AchievementOverlay.texts() = indicators.map { "${it.kind.wire}:${it.id}:${it.text}" }

    @Test
    fun indicatorsAreShownUpdatedInPlaceAndHidden() {
        var overlay = AchievementOverlay().reduce(
            listOf(indicator("tracker", 1, "0:01"), indicator("tracker", 2, "50"), indicator("challenge", 1)),
            all
        )
        assertEquals(listOf("tracker:1:0:01", "tracker:2:50", "challenge:1:"), overlay.texts())

        overlay = overlay.reduce(listOf(indicator("tracker", 1, "0:02")), all)
        assertEquals(listOf("tracker:1:0:02", "tracker:2:50", "challenge:1:"), overlay.texts())

        // A hidden tracker leaves the challenge with the same number alone.
        overlay = overlay.reduce(listOf(indicator("tracker", 1, active = false)), all)
        assertEquals(listOf("tracker:2:50", "challenge:1:"), overlay.texts())

        overlay = overlay.reduce(listOf(indicator("tracker", 9, active = false)), all)
        assertEquals(listOf("tracker:2:50", "challenge:1:"), overlay.texts())
    }

    @Test
    fun progressIsOneSlot() {
        val overlay = AchievementOverlay().reduce(
            listOf(indicator("progress", 5, "1/10"), indicator("progress", 8, "3/4")),
            all
        )
        assertEquals(listOf("progress:0:3/4"), overlay.texts())
        assertEquals(emptyList<String>(), overlay.reduce(listOf(indicator("progress", 0, active = false)), all).texts())
    }

    @Test
    fun clearingDropsIndicatorsAndKeepsWhatComesAfter() {
        val overlay = AchievementOverlay().reduce(listOf(indicator("challenge", 1), event("game_loaded", "Game")), all)
        val after = overlay.reduce(listOf(event("indicators_clear"), indicator("challenge", 2)), all)
        assertEquals(listOf("challenge:2:"), after.texts())
        assertEquals(1, after.popups.size)
    }

    @Test
    fun switchedOffThingsAreNotShownAndLeaveTheScreen() {
        val full = AchievementOverlay().reduce(
            listOf(
                indicator("challenge", 1),
                indicator("progress", 2, "1/2"),
                indicator("tracker", 3, "7"),
                event("achievement_triggered", "A"),
                event("leaderboard_started", "B")
            ),
            all
        )
        assertEquals(listOf("tracker:3:7"), full.keeping(all.copy(indicators = false)).texts())
        assertEquals(listOf("challenge:1:", "progress:0:1/2"), full.keeping(all.copy(trackers = false)).texts())
        assertEquals(listOf("B"), full.keeping(all.copy(popups = false)).popups.map { it.event.title })
        assertEquals(listOf("A"), full.keeping(all.copy(leaderboardPopups = false)).popups.map { it.event.title })

        val off = AchievementOverlaySettings(false, false, false, false, false)
        val none = AchievementOverlay().reduce(
            listOf(indicator("tracker", 3, "7"), event("achievement_triggered", "A"), event("leaderboard_failed", "B")),
            off
        )
        assertTrue(none.indicators.isEmpty())
        assertTrue(none.popups.isEmpty())
    }

    @Test
    fun popupsWaitInTurnWithoutRepeats() {
        var overlay = AchievementOverlay().reduce(
            listOf(
                event("achievement_triggered", "A"),
                event("achievement_triggered", "A"),
                event("leaderboard_submitted", "B", score = "1:00"),
                event("login_success")
            ),
            all
        )
        assertEquals(listOf("A", "B"), overlay.popups.map { it.event.title })

        overlay = overlay.withoutPopup(overlay.popups.first().serial)
        assertEquals(listOf("B"), overlay.popups.map { it.event.title })

        overlay = overlay.reduce(List(20) { event("achievement_triggered", "N$it") }, all)
        assertEquals(10, overlay.popups.size)
        assertEquals("B", overlay.popups.first().event.title)
        assertEquals(10, overlay.popups.map { it.serial }.toSet().size)

        assertTrue(overlay.cleared().popups.isEmpty())
    }

    @Test
    fun soundsFollowTheirOwnSwitch() {
        val silentPopups = all.copy(popups = false, leaderboardPopups = false)
        assertEquals(AchievementSound.UNLOCK, achievementSoundFor(event("achievement_triggered"), silentPopups))
        assertEquals(AchievementSound.MESSAGE, achievementSoundFor(event("game_loaded"), all))
        assertEquals(AchievementSound.LEADERBOARD, achievementSoundFor(event("leaderboard_submitted"), all))
        assertNull(achievementSoundFor(event("leaderboard_scoreboard"), all))
        assertNull(achievementSoundFor(event("achievement_triggered"), all.copy(soundEffects = false)))
    }

    @Test
    fun askedOftenOnlyWhileSomethingLiveIsOnScreen() {
        assertEquals(120L, achievementPollMillis(indicatorsOnScreen = true, paused = false))
        assertEquals(800L, achievementPollMillis(indicatorsOnScreen = false, paused = false))
        assertEquals(3_000L, achievementPollMillis(indicatorsOnScreen = true, paused = true))
    }
}
