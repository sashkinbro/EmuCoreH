// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.data

/** What of RetroAchievements is shown and heard during play. */
data class AchievementOverlaySettings(
    val popups: Boolean = true,
    val leaderboardPopups: Boolean = true,
    val indicators: Boolean = true,
    val trackers: Boolean = true,
    val soundEffects: Boolean = true
)

enum class AchievementOverlayOption { POPUPS, LEADERBOARD_POPUPS, INDICATORS, TRACKERS, SOUND_EFFECTS }

fun AchievementOverlaySettings.with(option: AchievementOverlayOption, on: Boolean) = when (option) {
    AchievementOverlayOption.POPUPS -> copy(popups = on)
    AchievementOverlayOption.LEADERBOARD_POPUPS -> copy(leaderboardPopups = on)
    AchievementOverlayOption.INDICATORS -> copy(indicators = on)
    AchievementOverlayOption.TRACKERS -> copy(trackers = on)
    AchievementOverlayOption.SOUND_EFFECTS -> copy(soundEffects = on)
}

/** [wire] is what the native side calls it. */
enum class AchievementIndicatorKind(val wire: String) { CHALLENGE("challenge"), PROGRESS("progress"), TRACKER("tracker") }

data class AchievementIndicator(
    val kind: AchievementIndicatorKind,
    val id: Int,
    val title: String,
    val text: String,
    val badgeUrl: String
)

data class AchievementPopup(val serial: Long, val event: RetroAchievementsEvent)

enum class AchievementSound { UNLOCK, MESSAGE, LEADERBOARD }

private val achievementPopupTypes = setOf("game_loaded", "achievement_triggered", "game_completed")
private val leaderboardPopupTypes =
    setOf("leaderboard_started", "leaderboard_failed", "leaderboard_submitted", "leaderboard_scoreboard")

private const val MAX_POPUPS = 10

/**
 * What stands on screen now: the indicators that are active and the popups that wait for their turn, the first of
 * which is the one shown.
 */
data class AchievementOverlay(
    val indicators: List<AchievementIndicator> = emptyList(),
    val popups: List<AchievementPopup> = emptyList(),
    private val nextSerial: Long = 1
) {
    fun reduce(events: List<RetroAchievementsEvent>, settings: AchievementOverlaySettings): AchievementOverlay {
        var shown = indicators
        var waiting = popups
        var serial = nextSerial
        for (event in events) {
            when (event.type) {
                "indicators_clear" -> shown = emptyList()
                "indicator" -> shown = shown.with(event)
                else -> {
                    val wanted = (event.type in achievementPopupTypes && settings.popups) ||
                        (event.type in leaderboardPopupTypes && settings.leaderboardPopups)
                    // The same thing told twice is shown once, and a full queue keeps what came first.
                    if (wanted && waiting.size < MAX_POPUPS && waiting.none { it.event == event }) {
                        waiting = waiting + AchievementPopup(serial++, event)
                    }
                }
            }
        }
        return AchievementOverlay(shown, waiting, serial).keeping(settings)
    }

    /** Without what has been switched off. */
    fun keeping(settings: AchievementOverlaySettings): AchievementOverlay = copy(
        indicators = indicators.filter {
            if (it.kind == AchievementIndicatorKind.TRACKER) settings.trackers else settings.indicators
        },
        popups = popups.filter {
            if (it.event.type in leaderboardPopupTypes) settings.leaderboardPopups else settings.popups
        }
    )

    fun withoutPopup(serial: Long): AchievementOverlay = copy(popups = popups.filterNot { it.serial == serial })

    /** Another game, or nobody signed in: nothing of the old one stays. */
    fun cleared(): AchievementOverlay = AchievementOverlay(nextSerial = nextSerial)
}

private fun List<AchievementIndicator>.with(event: RetroAchievementsEvent): List<AchievementIndicator> {
    val kind = AchievementIndicatorKind.entries.firstOrNull { it.wire == event.indicatorKind } ?: return this
    // The progress indicator is one slot, whichever achievement it shows.
    val id = if (kind == AchievementIndicatorKind.PROGRESS) 0 else event.id
    val index = indexOfFirst { it.kind == kind && it.id == id }
    if (!event.active) return if (index < 0) this else filterIndexed { at, _ -> at != index }
    val item = AchievementIndicator(kind, id, event.title, event.text, event.badgeUrl)
    // A new value keeps its place, so that two trackers do not change places all the time.
    return if (index < 0) this + item else mapIndexed { at, old -> if (at == index) item else old }
}

/** The sound of an event; popups that are switched off do not silence it. */
fun achievementSoundFor(event: RetroAchievementsEvent, settings: AchievementOverlaySettings): AchievementSound? {
    if (!settings.soundEffects) return null
    return when (event.type) {
        "achievement_triggered" -> AchievementSound.UNLOCK
        "game_loaded" -> AchievementSound.MESSAGE
        "leaderboard_submitted" -> AchievementSound.LEADERBOARD
        else -> null
    }
}

/** How long a popup stays. */
fun achievementPopupMillis(type: String): Long = when (type) {
    "game_completed" -> 6_500L
    "leaderboard_started", "leaderboard_failed" -> 4_000L
    else -> 5_000L
}

/** How often the events are asked for: a tracker or a badge on screen has to keep up with the game. */
fun achievementPollMillis(indicatorsOnScreen: Boolean, paused: Boolean): Long = when {
    paused -> 3_000L
    indicatorsOnScreen -> 120L
    else -> 800L
}
