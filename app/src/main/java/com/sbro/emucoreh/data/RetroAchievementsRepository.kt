// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.data

import android.content.Context
import com.sbro.emucoreh.core.AchievementSounds
import com.sbro.emucoreh.core.DocumentPathResolver
import com.sbro.emucoreh.core.NativeApp
import com.sbro.emucoreh.data.RetroAchievementsCatalog.parseAccountProgress
import com.sbro.emucoreh.data.RetroAchievementsCatalog.parseGameTitles
import com.sbro.emucoreh.data.RetroAchievementsCatalog.titleKey
import com.sbro.emucoreh.data.RetroAchievementsCatalog.titleKeys
import com.sbro.emucoreh.data.catalog.ArcadeCatalogRepository
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject

data class RetroAchievementsUser(
    val username: String,
    val displayName: String,
    val token: String,
    val score: Int,
    val softcoreScore: Int = 0,
    val avatarUrl: String
)

data class RetroAchievementsGame(
    val id: Int,
    val title: String,
    val badgeUrl: String,
    val consoleId: Int = 0
)

data class RetroAchievementsSummary(
    val total: Int,
    val unlocked: Int,
    val points: Int,
    val pointsUnlocked: Int,
    val completed: Boolean
) {
    val progressFraction: Float
        get() = if (total <= 0) 0f else unlocked.toFloat() / total.toFloat()
}

data class RetroAchievementsState(
    val available: Boolean = false,
    val enabled: Boolean = false,
    val hardcore: Boolean = false,
    val unofficial: Boolean = false,
    val encore: Boolean = false,
    val loggedIn: Boolean = false,
    val gameLoaded: Boolean = false,
    val loading: Boolean = false,
    val unsupportedImage: Boolean = false,
    val richPresence: String = "",
    val lastError: String? = null,
    val user: RetroAchievementsUser? = null,
    val game: RetroAchievementsGame? = null,
    val summary: RetroAchievementsSummary = RetroAchievementsSummary(0, 0, 0, 0, false)
)

data class AchievementItem(
    val id: Int,
    val title: String,
    val description: String,
    val points: Int,
    val unlocked: Boolean,
    val unlockTime: Long,
    val progressText: String,
    val progressPercent: Float,
    val rarity: Float,
    val badgeUrl: String,
    val badgeLockedUrl: String,
    val type: Int
) {
    val isWarning: Boolean
        get() = id == 101000001 || title.equals("Warning: Unknown Emulator", ignoreCase = true)
}

data class RetroAchievementsEvent(
    val type: String,
    val title: String = "",
    val description: String = "",
    val points: Int = 0,
    val badgeUrl: String = "",
    val message: String = "",
    val id: Int = 0,
    val indicatorKind: String = "",
    val active: Boolean = false,
    val text: String = "",
    val score: String = "",
    val rank: Int = 0,
    val entries: Int = 0,
    val hardcore: Boolean = false,
    /** The game was loaded without hardcore, though it is chosen: a state or a cheat is in use. */
    val hardcoreEnded: Boolean = false
) {
    val isAchievementUnlock: Boolean get() = type == "achievement_triggered"
}

data class RetroAchievementsGameData(
    val gameId: Int,
    val title: String,
    val imageUrl: String,
    val achievements: List<AchievementItem>,
    val earnedCount: Int,
    val totalCount: Int,
    val earnedPoints: Int,
    val totalPoints: Int
) {
    val progressFraction: Float
        get() = if (totalCount <= 0) 0f else earnedCount.toFloat() / totalCount.toFloat()
}

data class RetroAchievementsLibraryGame(
    val title: String,
    val path: String,
    val coverArtPath: String?,
    val serial: String?,
    val platform: LibraryPlatform?,
    val gameId: Int,
    val raTitle: String,
    val imageUrl: String,
    val earned: Int,
    val total: Int
) {
    val progressFraction: Float
        get() = if (total <= 0) 0f else earned.toFloat() / total.toFloat()
}

internal data class AccountProgressEntry(
    val gameId: Int,
    val earned: Int,
    val hardcore: Int,
    val total: Int
)

/**
 * Account/state facade over the native rcheevos client. Native owns the
 * runtime; this repository persists the token, keeps the toggles in sync and
 * parses the JSON snapshots that the UI polls.
 */
class RetroAchievementsRepository private constructor(context: Context) {
    private val appContext = context.applicationContext
    private val preferences = AppPreferences(appContext)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var initialized = false

    @Volatile
    private var loadedGamePath: String? = null

    @Volatile
    private var pendingGamePath: String? = null

    // RetroAchievements is opt-in; until the user enables it the native client
    // is neither fed a game nor allowed to process frames.
    @Volatile
    private var enabled = false

    // The last game snapshot survives the emulation session so the standalone
    // screen can still show progress after the game has been closed.
    @Volatile
    private var cachedGameState: RetroAchievementsState? = null

    @Volatile
    private var cachedAchievements: List<AchievementItem> = emptyList()

    @Volatile
    private var nativeGameLoaded = false

    // Account credentials are mirrored in memory so HTTP helpers and the UI can
    // read them synchronously.
    @Volatile
    private var storedUsername: String? = null

    @Volatile
    private var storedToken: String? = null
    private var gameLoadWatch: Job? = null
    /** The core was told to look for the achievements of this game. */
    @Volatile
    private var requestedGamePath: String? = null

    private val gameDataCache = java.util.concurrent.ConcurrentHashMap<Int, RetroAchievementsGameData>()

    private val gameTitleCache = java.util.concurrent.ConcurrentHashMap<Int, Pair<String, String>>()

    @Volatile
    private var cachedActiveGameData: RetroAchievementsGameData? = null

    private class AccountProgress(val games: Map<Int, AccountProgressEntry>, val loadedAt: Long)

    /** By the console. */
    private val accountProgressCache = java.util.concurrent.ConcurrentHashMap<Int, AccountProgress>()

    private val arcadeCatalog by lazy { ArcadeCatalogRepository(appContext) }

    @Volatile
    private var cachedLibraryGames: List<RetroAchievementsLibraryGame> = emptyList()

    fun hasStoredCredentials(): Boolean =
        !storedUsername.isNullOrBlank() && !storedToken.isNullOrBlank()

    // What is shown and heard during play. Whoever asks for the events, they end up here.
    @Volatile
    private var overlaySettings = AchievementOverlaySettings()
    private val overlayState = MutableStateFlow(AchievementOverlay())
    val overlay: StateFlow<AchievementOverlay> = overlayState.asStateFlow()
    val overlayOptions: Flow<AchievementOverlaySettings> = preferences.retroAchievementsOverlay
    private val sounds = AchievementSounds(appContext)
    private val eventLock = Any()

    private fun applyOverlaySettings(settings: AchievementOverlaySettings) {
        overlaySettings = settings
        NativeApp.achievementsSetOverlayOptions(settings)
        overlayState.update { it.keeping(settings) }
    }

    fun setOverlayOption(option: AchievementOverlayOption, enabled: Boolean) =
        scope.launch { preferences.setRetroAchievementsOverlayOption(option, enabled) }

    fun dismissPopup(serial: Long) = overlayState.update { it.withoutPopup(serial) }

    fun ensureInitialized() {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            initialized = true
        }

        scope.launch {
            val enabledNow = preferences.retroAchievementsEnabled.first()
            applyOverlaySettings(preferences.retroAchievementsOverlay.first())
            NativeApp.achievementsSetEnabled(enabledNow)
            NativeApp.achievementsSetHardcore(preferences.retroAchievementsHardcore.first())
            NativeApp.achievementsSetUnofficial(preferences.retroAchievementsUnofficial.first())
            NativeApp.achievementsSetEncore(preferences.retroAchievementsEncore.first())

            val username = preferences.retroAchievementsUsername.first()
            val token = preferences.retroAchievementsToken.first()
            storedUsername = username
            storedToken = token
            if (!username.isNullOrBlank() && !token.isNullOrBlank()) {
                NativeApp.achievementsLoginWithToken(username, token)
            }
            // A game may have been started before the settings were known.
            enabled = enabledNow
            loadPendingGame()

            scope.launch {
                preferences.retroAchievementsEnabled.collect { value ->
                    val wasEnabled = enabled
                    enabled = value
                    NativeApp.achievementsSetEnabled(value)
                    if (value && !wasEnabled) {
                        loadPendingGame()
                    } else if (!value && loadedGamePath != null) {
                        loadedGamePath = null
                        clearCachedGame()
                        NativeApp.achievementsUnloadGame()
                    }
                }
            }
            scope.launch {
                preferences.retroAchievementsOverlay.collect(::applyOverlaySettings)
            }
            scope.launch {
                preferences.retroAchievementsHardcore.collect { NativeApp.achievementsSetHardcore(it) }
            }
            scope.launch {
                preferences.retroAchievementsUnofficial.collect { NativeApp.achievementsSetUnofficial(it) }
            }
            scope.launch {
                preferences.retroAchievementsEncore.collect { NativeApp.achievementsSetEncore(it) }
            }
        }
    }

    fun state(): RetroAchievementsState {
        ensureInitialized()
        val raw = NativeApp.achievementsStateJson()
        if (raw.isBlank()) return RetroAchievementsState(available = false)
        return runCatching {
            val json = JSONObject(raw)
            val user = json.optJSONObject("user")?.let {
                RetroAchievementsUser(
                    username = it.optString("username"),
                    displayName = it.optString("displayName"),
                    token = it.optString("token"),
                    score = it.optInt("score"),
                    softcoreScore = it.optInt("scoreSoftcore"),
                    avatarUrl = it.optString("avatarUrl")
                )
            }
            val game = json.optJSONObject("game")?.takeIf { it.optInt("id") > 0 }?.let {
                RetroAchievementsGame(
                    id = it.optInt("id"),
                    title = it.optString("title"),
                    badgeUrl = it.optString("badgeUrl"),
                    consoleId = it.optInt("consoleId")
                )
            }
            val summaryJson = json.optJSONObject("summary") ?: JSONObject()
            val summary = RetroAchievementsSummary(
                total = summaryJson.optInt("total"),
                unlocked = summaryJson.optInt("unlocked"),
                points = summaryJson.optInt("points"),
                pointsUnlocked = summaryJson.optInt("pointsUnlocked"),
                completed = summaryJson.optLong("completedTime") > 0L ||
                    (summaryJson.optInt("total") > 0 && summaryJson.optInt("total") == summaryJson.optInt("unlocked"))
            )
            val parsed = RetroAchievementsState(
                available = json.optBoolean("available"),
                enabled = json.optBoolean("enabled", false),
                hardcore = json.optBoolean("hardcore"),
                unofficial = json.optBoolean("unofficial"),
                encore = json.optBoolean("encore"),
                loggedIn = json.optBoolean("loggedIn"),
                gameLoaded = json.optBoolean("gameLoaded") && game != null,
                unsupportedImage = json.optBoolean("unsupportedImage"),
                loading = json.optInt("loadState") in 1..4,
                richPresence = json.optString("richPresence"),
                lastError = json.optString("lastError").takeIf { it.isNotBlank() },
                user = user,
                game = game,
                summary = summary
            )
            nativeGameLoaded = parsed.gameLoaded
            if (parsed.gameLoaded) {
                if (game != null && game.id != cachedGameState?.game?.id) {
                    cachedAchievements = emptyList()
                }
                cachedGameState = parsed
                parsed
            } else {
                val cached = cachedGameState
                if (parsed.enabled && parsed.loggedIn && !parsed.loading && parsed.lastError == null &&
                    !parsed.unsupportedImage && loadedGamePath == null && cached?.game != null
                ) {
                    // No active session: keep showing the last played game.
                    parsed.copy(game = cached.game, summary = cached.summary, gameLoaded = true)
                } else {
                    parsed
                }
            }
        }.getOrDefault(RetroAchievementsState(available = false))
    }

    fun achievements(): List<AchievementItem> {
        ensureInitialized()
        val raw = NativeApp.achievementsAchievementsJson()
        if (raw.isBlank()) return emptyList()
        val parsed = runCatching {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    if (item.optInt("id") == 101000001 ||
                        item.optString("title").equals("Warning: Unknown Emulator", ignoreCase = true)
                    ) {
                        continue
                    }
                    add(
                        AchievementItem(
                            id = item.optInt("id"),
                            title = item.optString("title"),
                            description = item.optString("description"),
                            points = item.optInt("points"),
                            unlocked = item.optBoolean("unlocked"),
                            unlockTime = item.optLong("unlockTime"),
                            progressText = item.optString("measuredProgress"),
                            progressPercent = item.optDouble("measuredPercent", 0.0).toFloat(),
                            rarity = item.optDouble("rarity", 0.0).toFloat(),
                            badgeUrl = item.optString("badgeUrl"),
                            badgeLockedUrl = item.optString("badgeLockedUrl"),
                            type = item.optInt("type")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())

        if (parsed.isNotEmpty()) {
            cachedAchievements = parsed
            return parsed
        }
        // No active session: fall back to the last game's cached list.
        return if (!nativeGameLoaded && cachedGameState != null) cachedAchievements else parsed
    }

    private fun clearCachedGame() {
        cachedGameState = null
        cachedAchievements = emptyList()
    }

    /** Lets the client do its timed work (retries, pings) while no frame runs. */
    fun pump() {
        ensureInitialized()
        val _ = NativeApp.achievementsPump()
        // The event about the login waits for the next game, which may be after a restart of the app.
        if (storedToken == null) synchronized(eventLock) { saveLogin() }
    }

    private fun saveLogin() {
        val user = state().user ?: return
        if (user.token.isBlank()) return
        storedUsername = user.username
        storedToken = user.token
        val signedIn = passwordLogin
        passwordLogin = false
        scope.launch {
            preferences.setRetroAchievementsUsername(user.username)
            preferences.setRetroAchievementsToken(user.token)
            if (signedIn) preferences.setRetroAchievementsEnabled(true)
        }
    }

    fun pollEvents(): List<RetroAchievementsEvent> = synchronized(eventLock) {
        val events = takeEvents()
        val settings = overlaySettings
        overlayState.update { it.reduce(events, settings) }
        events.mapNotNull { achievementSoundFor(it, settings) }.distinct().forEach(sounds::play)
        events
    }

    private fun takeEvents(): List<RetroAchievementsEvent> {
        ensureInitialized()
        val raw = NativeApp.achievementsPollEventsJson()
        if (raw.isBlank()) return emptyList()
        val events = runCatching {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    val item = array.optJSONObject(index) ?: continue
                    add(
                        RetroAchievementsEvent(
                            type = item.optString("type"),
                            title = item.optString("title"),
                            description = item.optString("description"),
                            points = item.optInt("points"),
                            badgeUrl = item.optString("badgeUrl"),
                            message = item.optString("message"),
                            id = item.optInt("id"),
                            indicatorKind = item.optString("kind"),
                            active = item.optBoolean("active"),
                            text = item.optString("text"),
                            score = item.optString("score"),
                            rank = item.optInt("rank"),
                            entries = item.optInt("entries"),
                            hardcore = item.optBoolean("hardcore"),
                            hardcoreEnded = item.optBoolean("hardcoreEnded")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())

        if (events.any { it.type == "login_success" }) {
            saveLogin()
        }
        return events
    }

    // ---------------------------------------------------------------------
    // Library browsing: games with achievements and per-game details
    // ---------------------------------------------------------------------

    suspend fun loadLibraryAchievementGames(force: Boolean = false): List<RetroAchievementsLibraryGame> =
        withContext(Dispatchers.IO) {
            ensureInitialized()
            refreshCredentials()
            if (!enabled || !hasStoredCredentials()) return@withContext emptyList()

            val libraryGames = scanLibraryGames()
            val platforms = libraryGames.associateWith { LibraryPlatformResolver.resolve(it, arcadeCatalog::find) }
            val gamesByConsole = libraryGames.groupBy { RetroAchievementsCatalog.consoleId(platforms.getValue(it)) }
            val result = LinkedHashMap<String, RetroAchievementsLibraryGame>()
            // A console that did not answer must not hide the games of the others.
            var failure: Exception? = null
            val progressByConsole = coroutineScope {
                gamesByConsole.keys.filterNotNull().map { id ->
                    async {
                        try {
                            id to loadAccountProgress(id, force)
                        } catch (error: Exception) {
                            if (error is CancellationException) throw error
                            failure = error
                            null
                        }
                    }
                }.awaitAll().filterNotNull()
            }
            var consolesLoaded = 0

            for ((console, progress) in progressByConsole) {
                val titleMap = try {
                    loadGameTitles(progress.keys)
                } catch (error: Exception) {
                    if (error is CancellationException) throw error
                    failure = error
                    continue
                }
                consolesLoaded++
                val byFullTitle = titleMap.entries.groupBy { titleKey(it.value.first) }
                val remoteByTitle = titleMap.entries.flatMap { entry ->
                    titleKeys(entry.value.first).map { it to entry }
                }.groupBy({ it.first }, { it.second })
                gamesByConsole.getValue(console).forEach { match ->
                    // Names only select a set to browse. Runtime support is always determined by hash.
                    val keys = titleKeys(match.title) + titleKeys(match.fileName)
                    val exact = keys.flatMap { byFullTitle[it].orEmpty() }.distinctBy { it.key }
                    val candidates = exact.ifEmpty { keys.flatMap { remoteByTitle[it].orEmpty() }.distinctBy { it.key } }
                    val info = candidates.singleOrNull() ?: return@forEach
                    val entry = progress[info.key] ?: return@forEach
                    result[match.path] = RetroAchievementsLibraryGame(
                        title = match.title,
                        path = match.path,
                        coverArtPath = match.coverArtPath,
                        serial = match.serial,
                        platform = platforms[match],
                        gameId = entry.gameId,
                        raTitle = info.value.first,
                        imageUrl = info.value.second,
                        earned = entry.earned,
                        total = entry.total
                    )
                }
            }

            failure?.takeIf { consolesLoaded == 0 }?.let { throw it }

            val activeState = state()
            val activeGame = activeState.game
            if (activeState.gameLoaded && activeGame != null && activeGame.id > 0) {
                val activeItems = achievements()
                val activeData = RetroAchievementsGameData(
                    gameId = activeGame.id,
                    title = activeGame.title,
                    imageUrl = activeGame.badgeUrl,
                    achievements = activeItems,
                    earnedCount = activeState.summary.unlocked,
                    totalCount = activeState.summary.total,
                    earnedPoints = activeState.summary.pointsUnlocked,
                    totalPoints = activeState.summary.points
                )
                if (activeGame.id > 0) {
                    cachedActiveGameData = activeData
                    gameDataCache[activeGame.id] = activeData
                }
                val match = result.values.firstOrNull { it.gameId == activeGame.id }
                    ?.let { known -> libraryGames.firstOrNull { it.path == known.path } }
                    ?: libraryGames.firstOrNull {
                        titleKey(it.title) == titleKey(activeGame.title) &&
                            RetroAchievementsCatalog.consoleId(platforms.getValue(it)) == activeGame.consoleId
                    }
                val key = match?.path?.takeIf { it.isNotBlank() } ?: "id:${activeGame.id}"
                result[key] = RetroAchievementsLibraryGame(
                    title = match?.title ?: activeGame.title,
                    path = match?.path.orEmpty(),
                    coverArtPath = match?.coverArtPath,
                    serial = match?.serial,
                    platform = match?.let(platforms::get),
                    gameId = activeGame.id,
                    raTitle = activeGame.title,
                    imageUrl = activeGame.badgeUrl,
                    earned = activeState.summary.unlocked,
                    total = activeState.summary.total
                )
            }

            val sorted = result.values.sortedBy { it.title.lowercase() }
            cachedLibraryGames = sorted
            cachedLibraryGames
        }

    fun currentLibraryGames(): List<RetroAchievementsLibraryGame> = cachedLibraryGames

    suspend fun loadGameAchievements(game: RetroAchievementsLibraryGame): RetroAchievementsGameData? =
        withContext(Dispatchers.IO) {
            ensureInitialized()
            refreshCredentials()
            gameDataCache[game.gameId]
                ?.takeIf { it.achievements.isNotEmpty() || it.totalCount > 0 }
                ?.let { return@withContext it }
            cachedActiveGameData
                ?.takeIf { it.gameId == game.gameId && it.totalCount > 0 }
                ?.let { return@withContext it }
            if (!hasStoredCredentials()) return@withContext null

            val username = storedUsername.orEmpty()
            val token = storedToken.orEmpty()
            val gameIdText = game.gameId.toString()
            val patch = postRequest(
                "r" to "patch", "u" to username, "t" to token, "g" to gameIdText
            ) ?: return@withContext null
            val softcore = postRequest(
                "r" to "unlocks", "u" to username, "t" to token, "g" to gameIdText, "h" to "0"
            )?.parseUnlockIds() ?: return@withContext null
            val hardcore = postRequest(
                "r" to "unlocks", "u" to username, "t" to token, "g" to gameIdText, "h" to "1"
            )?.parseUnlockIds() ?: return@withContext null
            val data = patch.parsePatchGameData(game, softcore, hardcore) ?: return@withContext null
            gameDataCache[game.gameId] = data
            updateCachedLibraryGame(game.gameId, data.earnedCount, data.totalCount)
            data
        }

    private fun updateCachedLibraryGame(gameId: Int, earned: Int, total: Int) {
        val current = cachedLibraryGames
        val index = current.indexOfFirst { it.gameId == gameId }
        if (index < 0) return
        cachedLibraryGames = current.toMutableList().also { list ->
            list[index] = list[index].copy(
                earned = earned,
                total = if (total > 0) total else list[index].total
            )
        }
    }

    suspend fun refreshCredentials() {
        if (hasStoredCredentials()) return
        storedUsername = preferences.retroAchievementsUsername.first()
        storedToken = preferences.retroAchievementsToken.first()
    }

    private suspend fun scanLibraryGames(): List<GameItem> {
        val roots = preferences.gamePaths.first()
        if (roots.isEmpty()) return emptyList()
        val cacheRepository = GameLibraryCacheRepository(appContext)
        return cacheRepository.loadLibrary(roots)
            .distinctBy { it.path }
            .sortedBy { it.title.lowercase() }
    }

    private fun loadAccountProgress(consoleId: Int, force: Boolean): Map<Int, AccountProgressEntry> {
        val now = System.currentTimeMillis()
        accountProgressCache[consoleId]
            ?.takeIf { !force && it.games.isNotEmpty() && now - it.loadedAt < ACCOUNT_PROGRESS_TTL_MS }
            ?.let { return it.games }
        val json = postRequest(
            "r" to "allprogress",
            "u" to storedUsername.orEmpty(),
            "t" to storedToken.orEmpty(),
            "c" to consoleId.toString()
        ) ?: error("Could not load the achievement catalog of console $consoleId")
        val parsed = json.parseAccountProgress()
        accountProgressCache[consoleId] = AccountProgress(parsed, now)
        return parsed
    }

    /** There are more than a thousand names for some consoles, so they are kept on the device. */
    private suspend fun loadGameTitles(ids: Set<Int>): Map<Int, Pair<String, String>> {
        val stored = File(appContext.cacheDir, "retroachievements-titles.json")
        if (gameTitleCache.isEmpty() && System.currentTimeMillis() - stored.lastModified() < STORED_TITLES_TTL_MS) {
            val _ = runCatching { gameTitleCache.putAll(RetroAchievementsCatalog.readTitles(stored.readText())) }
        }
        val missing = ids.filterNot { gameTitleCache.containsKey(it) }
        missing.chunked(100).chunked(TITLE_REQUESTS_AT_ONCE).forEach { requests ->
            coroutineScope {
                requests.map { chunk ->
                    async {
                        val json = postRequest(
                            "r" to "gameinfolist",
                            "u" to storedUsername.orEmpty(),
                            "t" to storedToken.orEmpty(),
                            "g" to chunk.joinToString(",")
                        ) ?: error("Could not load achievement game titles")
                        gameTitleCache.putAll(json.parseGameTitles())
                    }
                }.awaitAll()
            }
        }
        if (missing.isNotEmpty()) {
            val _ = runCatching { stored.writeText(RetroAchievementsCatalog.writeTitles(gameTitleCache)) }
        }
        return ids.mapNotNull { id -> gameTitleCache[id]?.let { id to it } }.toMap()
    }

    private fun postRequest(vararg params: Pair<String, String>): String? {
        var connection: HttpURLConnection? = null
        return runCatching {
            val body = params.joinToString("&") { (key, value) ->
                "${URLEncoder.encode(key, "UTF-8")}=${URLEncoder.encode(value, "UTF-8")}"
            }
            connection = (URL("https://retroachievements.org/dorequest.php").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 6_000
                readTimeout = 8_000
                doOutput = true
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                setRequestProperty("User-Agent", "EmuCoreH/1.0")
            }
            connection.outputStream.use { output -> output.write(body.toByteArray(Charsets.UTF_8)) }
            val responseCode = connection.responseCode
            val stream = if (responseCode in 200..299) connection.inputStream else connection.errorStream
            stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                ?.takeIf { responseCode in 200..299 && it.isNotBlank() }
        }.getOrNull().also { connection?.disconnect() }
    }

    private fun String.parseUnlockIds(): Set<Int> {
        val root = JSONObject(this)
        check(root.optBoolean("Success")) { "Could not load achievement progress" }
        val ids = root.getJSONArray("UserUnlocks")
        return buildSet {
            for (index in 0 until ids.length()) {
                val id = ids.optInt(index)
                if (id > 0 && id != 101000001) add(id)
            }
        }
    }

    private fun String.parsePatchGameData(
        game: RetroAchievementsLibraryGame,
        softcoreUnlocks: Set<Int>,
        hardcoreUnlocks: Set<Int>
    ): RetroAchievementsGameData? = runCatching {
        val root = JSONObject(this)
        if (!root.optBoolean("Success")) return@runCatching null
        val patch = root.optJSONObject("PatchData") ?: return@runCatching null
        val array = patch.optJSONArray("Achievements") ?: return@runCatching null
        val items = buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index) ?: continue
                if (item.optInt("Flags", 3) != 3) continue
                val title = item.optString("Title")
                val description = item.optString("Description")
                if (title.equals("Warning: Unknown Emulator", ignoreCase = true) ||
                    description.contains("Hardcore unlocks cannot be earned", ignoreCase = true)
                ) {
                    continue
                }
                val id = item.optInt("ID")
                val badgeName = item.optString("BadgeName")
                val badge = normalizeImageUrl(item.optString("BadgeURL"))
                    .ifBlank { badgeName.takeIf { it.isNotBlank() }?.let { "https://media.retroachievements.org/Badge/$it.png" }.orEmpty() }
                val badgeLocked = normalizeImageUrl(item.optString("BadgeLockedURL"))
                    .ifBlank { badgeName.takeIf { it.isNotBlank() }?.let { "https://media.retroachievements.org/Badge/${it}_lock.png" }.orEmpty() }
                add(
                    AchievementItem(
                        id = id,
                        title = title,
                        description = description,
                        points = item.optInt("Points"),
                        unlocked = id in softcoreUnlocks || id in hardcoreUnlocks,
                        unlockTime = 0L,
                        progressText = "",
                        progressPercent = 0f,
                        rarity = item.optDouble("Rarity", 0.0).toFloat(),
                        badgeUrl = badge,
                        badgeLockedUrl = badgeLocked,
                        type = 0
                    )
                )
            }
        }
        RetroAchievementsGameData(
            gameId = patch.optInt("ID", game.gameId),
            title = patch.optString("Title").takeIf { it.isNotBlank() } ?: game.raTitle,
            imageUrl = normalizeImageUrl(patch.optString("ImageIconURL")),
            achievements = items,
            earnedCount = items.count { it.unlocked },
            totalCount = items.size,
            earnedPoints = items.filter { it.unlocked }.sumOf { it.points },
            totalPoints = items.sumOf { it.points }
        )
    }.getOrNull()

    private fun normalizeImageUrl(value: String?): String {
        val clean = value?.trim().orEmpty()
        return when {
            clean.startsWith("http://", ignoreCase = true) ||
                clean.startsWith("https://", ignoreCase = true) -> clean

            clean.startsWith("/Images/", ignoreCase = true) ||
                clean.startsWith("/Badge/", ignoreCase = true) -> "https://media.retroachievements.org$clean"

            clean.startsWith("Images/", ignoreCase = true) ||
                clean.startsWith("Badge/", ignoreCase = true) -> "https://media.retroachievements.org/$clean"

            else -> clean
        }
    }

    fun onGameStarted(path: String) {
        ensureInitialized()
        overlayState.update { it.cleared() }
        sounds.load()
        val hashablePath = runCatching { resolveHashablePath(path) }.getOrNull() ?: path
        pendingGamePath = hashablePath
        loadPendingGame()
    }

    /** The same game runs in a new session, which knows nothing about the achievements yet. */
    @Synchronized
    fun onSessionRestarted() {
        if (pendingGamePath == null) return
        requestedGamePath = null
        loadedGamePath = null
        loadPendingGame()
    }

    @Synchronized
    private fun loadPendingGame() {
        val path = pendingGamePath ?: return
        if (!enabled || loadedGamePath == path) return
        clearCachedGame()
        loadedGamePath = path
        loginAndLoadGame(path)
        gameLoadWatch?.cancel()
        gameLoadWatch = scope.launch { loadGameWhenConnected(path) }
    }

    /** The player has chosen hardcore, whatever the game is. */
    private suspend fun playsHardcore(): Boolean = preferences.retroAchievementsEnabled.first() &&
        preferences.retroAchievementsHardcore.first() && !preferences.retroAchievementsToken.first().isNullOrBlank()

    /** Waits until it is known whether the game that starts now is played in hardcore, but not for long. */
    suspend fun startsHardcoreGame(): Boolean {
        if (!playsHardcore()) return false
        return withTimeoutOrNull(HARDCORE_ANSWER_MS) {
            while (!NativeApp.achievementsHardcoreGame()) {
                if (requestedGamePath != null) {
                    val state = runCatching { JSONObject(NativeApp.achievementsStateJson()) }.getOrNull()
                    if (state?.optBoolean("loading") != true) return@withTimeoutOrNull NativeApp.achievementsHardcoreGame()
                }
                delay(100)
            }
            true
        } ?: false
    }

    private fun loginAndLoadGame(path: String) {
        // Does nothing for somebody who is logged in already.
        val username = storedUsername
        val token = storedToken
        if (!username.isNullOrBlank() && !token.isNullOrBlank()) NativeApp.achievementsLoginWithToken(username, token)
        NativeApp.achievementsLoadGame(path)
        requestedGamePath = path
    }

    /** A game started without a connection gets its achievements later. Not with hardcore, which counts from the start of a game. */
    private suspend fun loadGameWhenConnected(path: String) {
        var wait = GAME_LOAD_RETRY_MS
        while (true) {
            delay(wait)
            wait = (wait * 2).coerceAtMost(GAME_LOAD_RETRY_MAX_MS)
            if (loadedGamePath != path) return
            val state = runCatching { JSONObject(NativeApp.achievementsStateJson()) }.getOrNull() ?: return
            if (state.optBoolean("hardcoreActive") || state.optBoolean("gameLoaded")) return
            if (state.optBoolean("loadCanBeRetried")) loginAndLoadGame(path) else if (state.optInt("loadState") !in 1..4) return
        }
    }

    /** Hash the original game through the same seekable SAF VFS used by the core. */
    private fun resolveHashablePath(path: String): String? {
        val prepared = DocumentPathResolver.prepareGameLaunchPath(appContext, path) ?: return null
        return com.sbro.emucoreh.core.SafStorageBridge.prepare(appContext, prepared)
    }

    fun onGameStopped() {
        overlayState.update { it.cleared() }
        sounds.release()
        pendingGamePath = null
        requestedGamePath = null
        if (loadedGamePath == null) return
        loadedGamePath = null
        NativeApp.achievementsUnloadGame()
    }

    /** The player is signing in, which also turns the achievements on. */
    @Volatile
    private var passwordLogin = false

    fun login(username: String, password: String) {
        ensureInitialized()
        passwordLogin = true
        NativeApp.achievementsLoginWithPassword(username, password)
    }

    fun logout() {
        ensureInitialized()
        overlayState.update { it.cleared() }
        loadedGamePath = null
        pendingGamePath = null
        clearCachedGame()
        synchronized(eventLock) {
            NativeApp.achievementsLogout()
            storedUsername = null
            storedToken = null
        }
        accountProgressCache.clear()
        cachedLibraryGames = emptyList()
        gameDataCache.clear()
        gameTitleCache.clear()
        cachedActiveGameData = null
        NativeApp.achievementsUnloadGame()
        scope.launch {
            preferences.setRetroAchievementsUsername(null)
            preferences.setRetroAchievementsToken(null)
        }
    }

    fun setEnabled(enabled: Boolean) = scope.launch { preferences.setRetroAchievementsEnabled(enabled) }

    fun setHardcore(enabled: Boolean) = scope.launch { preferences.setRetroAchievementsHardcore(enabled) }

    fun setUnofficial(enabled: Boolean) = scope.launch { preferences.setRetroAchievementsUnofficial(enabled) }

    fun setEncore(enabled: Boolean) = scope.launch { preferences.setRetroAchievementsEncore(enabled) }

    companion object {
        private const val TITLE_REQUESTS_AT_ONCE = 4
        private const val HARDCORE_ANSWER_MS = 10_000L
        private const val STORED_TITLES_TTL_MS = 30L * 24L * 60L * 60L * 1000L
        private const val GAME_LOAD_RETRY_MS = 30_000L
        private const val GAME_LOAD_RETRY_MAX_MS = 5L * 60L * 1000L
        private const val ACCOUNT_PROGRESS_TTL_MS = 15L * 60L * 1000L

        @Volatile
        private var instance: RetroAchievementsRepository? = null

        fun get(context: Context): RetroAchievementsRepository {
            return instance ?: synchronized(this) {
                instance ?: RetroAchievementsRepository(context.applicationContext).also { instance = it }
            }
        }
    }
}
