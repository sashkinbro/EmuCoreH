// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.ui.achievements

import com.sbro.emucoreh.tv.tvBackToTop
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.automirrored.rounded.Login
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Person
import com.sbro.emucoreh.ui.common.tvDialogContent
import androidx.compose.material.icons.rounded.SportsEsports
import com.sbro.emucoreh.ui.theme.style.Button
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import com.sbro.emucoreh.ui.theme.style.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import com.sbro.emucoreh.ui.theme.style.Surface
import androidx.compose.material3.Text
import com.sbro.emucoreh.ui.theme.style.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.sbro.emucoreh.R
import com.sbro.emucoreh.data.AchievementItem
import com.sbro.emucoreh.data.RetroAchievementsGameData
import com.sbro.emucoreh.data.RetroAchievementsLibraryGame
import com.sbro.emucoreh.ui.dcshell.platformLabelRes
import com.sbro.emucoreh.data.RetroAchievementsState
import com.sbro.emucoreh.ui.common.GameCoverArt
import com.sbro.emucoreh.ui.common.gameCoverContentScale
import com.sbro.emucoreh.ui.common.gameCoverShape
import com.sbro.emucoreh.ui.common.ScreenTopBar
import com.sbro.emucoreh.ui.common.appScreenTopPadding
import com.sbro.emucoreh.ui.common.navigationBarsHorizontalPaddingValues
import com.sbro.emucoreh.ui.settings.SettingsSection
import com.sbro.emucoreh.ui.settings.ToggleItem
import com.sbro.emucoreh.ui.theme.ScreenHorizontalPadding
import com.sbro.emucoreh.ui.theme.neon.neonShape
import java.io.File
import com.sbro.emucoreh.ui.common.FadingLazyColumn
import androidx.annotation.StringRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import com.sbro.emucoreh.core.LocalTvUiEnvironment
import com.sbro.emucoreh.ui.common.fadingVerticalScroll
import com.sbro.emucoreh.ui.common.premiumFilterChipColors
import com.sbro.emucoreh.ui.theme.neon.neonChipShape
import com.sbro.emucoreh.ui.theme.style.FilterChip

@Composable
fun AchievementsScreen(
    onBackClick: () -> Unit,
    viewModel: AchievementsViewModel = viewModel()
) {
    val state by viewModel.state.collectAsState()
    val ready by viewModel.ready.collectAsState()
    val libraryGames by viewModel.libraryGames.collectAsState()
    val libraryError by viewModel.libraryError.collectAsState()
    val libraryLoading by viewModel.libraryLoading.collectAsState()
    val selectedGame by viewModel.selectedGame.collectAsState()
    val gameData by viewModel.gameData.collectAsState()
    val gameDataLoading by viewModel.gameDataLoading.collectAsState()
    val topInset = appScreenTopPadding()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val horizontalSystemBarPadding = navigationBarsHorizontalPaddingValues()
    // Kept outside the detail branch so returning from a game restores the
    // exact scroll position of the hub list.
    val hubListState = rememberLazyListState()
    val tv = LocalTvUiEnvironment.current.enabled
    // The list of a TV keeps its wider sides.
    val tvSide = if (tv) ScreenHorizontalPadding else 0.dp

    // Rebuild the library list on every visit so covers and progress that
    // changed while a game was running are picked up without an app restart.
    LaunchedEffect(Unit) {
        if (ready && state.enabled && state.loggedIn) {
            viewModel.refreshLibrary()
        }
    }

    selectedGame?.let { game ->
        // The system gesture must close the game details, not the whole screen.
        BackHandler { viewModel.closeGame() }
        GameAchievementsDetail(
            game = game,
            data = gameData,
            loading = gameDataLoading,
            topInset = topInset,
            bottomInset = bottomInset,
            horizontalSystemBarPadding = horizontalSystemBarPadding,
            onBackClick = viewModel::closeGame
        )
        return
    }

    val topBar: @Composable () -> Unit = {
        ScreenTopBar(
            title = stringResource(R.string.achievements_title),
            onBackClick = onBackClick,
            modifier = Modifier.padding(
                start = ScreenHorizontalPadding - tvSide,
                end = ScreenHorizontalPadding - tvSide,
                top = topInset,
                bottom = if (tv) 4.dp else 12.dp
            )
        )
    }
    val accountCard: @Composable () -> Unit = {
        AccountSection(
            state = state,
            earned = libraryGames.sumOf { it.earned },
            total = libraryGames.sumOf { it.total },
            onLogin = viewModel::login,
            onLogout = viewModel::logout
        )
    }
    val optionsCard: @Composable () -> Unit = {
        OptionsSection(state = state, viewModel = viewModel)
    }
    // What is wrong with the image of the game says more than the error of the service that follows from it.
    val errorText = state.lastError
        ?.takeUnless { state.unsupportedImage }
        ?.let { stringResource(R.string.achievements_error, it) }
    val notices = buildList {
        if (state.unsupportedImage) add(stringResource(R.string.achievements_unsupported_image) to false)
        errorText?.let { add(it to true) }
    }
    val retryLibrary = { viewModel.refreshLibrary(force = true) }
    val contentPadding = PaddingValues(start = tvSide, end = tvSide, bottom = 24.dp + bottomInset)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontalSystemBarPadding)
    ) {
        // On a TV the bar stays a part of the list, as before.
        if (!tv) topBar()
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            if (maxWidth >= HUB_TWO_COLUMNS_WIDTH && !tv && ready && state.available) {
                // The account and the switches on one side, the games on the other: both are in sight at once.
                Row(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier
                            .weight(0.45f)
                            .fadingVerticalScroll(rememberScrollState())
                            .padding(contentPadding),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        accountCard()
                        optionsCard()
                        notices.forEach { (text, isError) -> NoticeCard(text = text, isError = isError) }
                    }
                    FadingLazyColumn(
                        state = hubListState,
                        modifier = Modifier.weight(0.55f).fillMaxSize(),
                        contentPadding = contentPadding,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        achievementGames(state, libraryGames, libraryLoading, libraryError, retryLibrary, viewModel::openGame)
                    }
                }
            } else {
                FadingLazyColumn(
                    state = hubListState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = contentPadding,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (tv) item(key = "bar") { topBar() }
                    when {
                        !ready -> item(key = "loading") { AchievementsSkeleton() }
                        !state.available -> item(key = "unavailable") {
                            NoticeCard(text = stringResource(R.string.achievements_unavailable))
                        }
                        else -> {
                            item(key = "account") { accountCard() }
                            item(key = "options") { optionsCard() }
                            items(notices, key = { it.first }) { (text, isError) ->
                                NoticeCard(text = text, isError = isError)
                            }
                            achievementGames(state, libraryGames, libraryLoading, libraryError, retryLibrary, viewModel::openGame)
                        }
                    }
                }
            }
        }
    }
}

private val HUB_TWO_COLUMNS_WIDTH = 720.dp

private fun LazyListScope.achievementGames(
    state: RetroAchievementsState,
    games: List<RetroAchievementsLibraryGame>,
    loading: Boolean,
    failed: Boolean,
    onRetry: () -> Unit,
    onOpen: (RetroAchievementsLibraryGame) -> Unit
) {
    item(key = "games-title") {
        val title = stringResource(R.string.achievements_library_header)
        val listed = state.enabled && state.loggedIn && games.isNotEmpty()
        SectionHeader(text = if (listed) "$title · ${games.size}" else title)
    }
    if (failed && state.enabled && state.loggedIn) {
        item(key = "games-failed") {
            NoticeCard(text = stringResource(R.string.achievements_library_error), isError = true)
            TextButton(onClick = onRetry) {
                Text(stringResource(R.string.hub_retry))
            }
        }
    }
    when {
        !state.enabled -> item(key = "disabled") {
            NoticeCard(text = stringResource(R.string.achievements_disabled))
        }
        !state.loggedIn -> item(key = "signed-out") {
            NoticeCard(text = stringResource(R.string.achievements_not_signed_in))
        }
        games.isEmpty() && failed -> Unit
        games.isEmpty() && loading -> item(key = "games-loading") { LibrarySkeleton() }
        games.isEmpty() -> item(key = "none") {
            NoticeCard(text = stringResource(R.string.achievements_library_empty))
        }
        else -> items(games, key = { it.path.ifBlank { "id:${it.gameId}" } }) { game ->
            LibraryGameCard(game = game, onClick = { onOpen(game) })
        }
    }
}

@Composable
private fun OptionsSection(state: RetroAchievementsState, viewModel: AchievementsViewModel) {
    SettingsSection(title = stringResource(R.string.achievements_options)) {
        ToggleItem(
            icon = Icons.Rounded.EmojiEvents,
            title = stringResource(R.string.achievements_enable),
            helpText = stringResource(R.string.help_app_ra_enabled),
            subtitle = stringResource(R.string.achievements_enable_desc),
            checked = state.enabled,
            onCheckedChange = viewModel::setEnabled
        )
        ToggleItem(
            icon = Icons.Rounded.SportsEsports,
            title = stringResource(R.string.achievements_hardcore),
            helpText = stringResource(R.string.help_app_ra_hardcore),
            subtitle = stringResource(R.string.achievements_hardcore_desc),
            checked = state.hardcore,
            onCheckedChange = viewModel::setHardcore,
            enabled = state.enabled
        )
        ToggleItem(
            icon = Icons.Rounded.EmojiEvents,
            title = stringResource(R.string.achievements_unofficial),
            helpText = stringResource(R.string.help_app_ra_unofficial),
            subtitle = stringResource(R.string.achievements_unofficial_desc),
            checked = state.unofficial,
            onCheckedChange = viewModel::setUnofficial,
            enabled = state.enabled
        )
        ToggleItem(
            icon = Icons.Rounded.EmojiEvents,
            title = stringResource(R.string.achievements_encore),
            helpText = stringResource(R.string.help_app_ra_encore),
            subtitle = stringResource(R.string.achievements_encore_desc),
            checked = state.encore,
            onCheckedChange = viewModel::setEncore,
            enabled = state.enabled
        )
        AchievementDisplayOptions(viewModel = viewModel, enabled = state.enabled)
    }
}

private enum class AchievementFilter(@param:StringRes val label: Int, val takes: (AchievementItem) -> Boolean) {
    ALL(R.string.achievement_filter_all, { true }),
    UNLOCKED(R.string.achievements_unlocked_header, { it.unlocked }),
    LOCKED(R.string.achievements_locked_header, { !it.unlocked })
}

@Composable
private fun GameAchievementsDetail(
    game: RetroAchievementsLibraryGame,
    data: RetroAchievementsGameData?,
    loading: Boolean,
    topInset: androidx.compose.ui.unit.Dp,
    bottomInset: androidx.compose.ui.unit.Dp,
    horizontalSystemBarPadding: PaddingValues,
    onBackClick: () -> Unit
) {
    val tv = LocalTvUiEnvironment.current.enabled
    val tvSide = if (tv) ScreenHorizontalPadding else 0.dp
    var filter by rememberSaveable(game.gameId) { mutableStateOf(AchievementFilter.ALL) }
    val achievements = remember(data) {
        // The unlocked ones stand first, the rest keep the order of the set.
        data?.achievements.orEmpty().filterNot { it.isWarning }.sortedByDescending { it.unlocked }
    }
    val shown = remember(achievements, filter) { achievements.filter(filter.takes) }
    val topBar: @Composable () -> Unit = {
        ScreenTopBar(
            title = game.title,
            subtitle = game.serial?.takeIf { it.isNotBlank() },
            onBackClick = onBackClick,
            modifier = Modifier.padding(
                start = ScreenHorizontalPadding - tvSide,
                end = ScreenHorizontalPadding - tvSide,
                top = topInset,
                bottom = if (tv) 4.dp else 12.dp
            )
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontalSystemBarPadding)
    ) {
        if (!tv) topBar()
        FadingLazyColumn(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(start = tvSide, end = tvSide, bottom = 24.dp + bottomInset)
        ) {
            if (tv) item(key = "bar") { topBar() }
            when {
                loading && data == null -> item(key = "loading") { GameDetailSkeleton() }
                data == null -> item(key = "failed") {
                    NoticeCard(text = stringResource(R.string.achievements_game_unavailable), isError = true)
                }
                else -> {
                    item(key = "header") { GameHeader(game = game, data = data) }
                    if (achievements.isEmpty()) {
                        item(key = "none") { NoticeCard(text = stringResource(R.string.achievements_none)) }
                    } else {
                        item(key = "filter") {
                            AchievementFilterRow(
                                selected = filter,
                                counts = AchievementFilter.entries.associateWith { achievements.count(it.takes) },
                                onSelect = { filter = it }
                            )
                        }
                        items(shown, key = { it.id }) { item -> AchievementCard(item = item) }
                    }
                }
            }
        }
    }
}

@Composable
private fun AchievementFilterRow(
    selected: AchievementFilter,
    counts: Map<AchievementFilter, Int>,
    onSelect: (AchievementFilter) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = ScreenHorizontalPadding),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        AchievementFilter.entries.forEach { filter ->
            FilterChip(
                shape = neonChipShape(),
                selected = selected == filter,
                onClick = { onSelect(filter) },
                label = { Text("${stringResource(filter.label)} · ${counts[filter] ?: 0}", maxLines = 1) },
                colors = premiumFilterChipColors()
            )
        }
    }
}

/** The picture of the game and how far it is done, over the list; its name stands in the bar above. */
@Composable
private fun GameHeader(game: RetroAchievementsLibraryGame, data: RetroAchievementsGameData) {
    val picture = data.imageUrl.takeIf { it.isNotBlank() } ?: game.imageUrl.takeIf { it.isNotBlank() }
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = ScreenHorizontalPadding),
        shape = neonShape(23.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.18f))
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(neonShape(18.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.EmojiEvents,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(36.dp)
                )
                if (picture != null) {
                    AsyncImage(
                        model = picture,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.size(72.dp).clip(neonShape(18.dp))
                    )
                }
            }
            EarnedProgress(
                label = if (data.totalPoints > 0) {
                    "${stringResource(R.string.achievements_points_label)}: ${data.earnedPoints}/${data.totalPoints}"
                } else {
                    stringResource(R.string.achievements_earned_progress)
                },
                earned = data.earnedCount,
                total = data.totalCount
            )
        }
    }
}

/** How much of it is done: the words and the numbers over one line. */
@Composable
private fun EarnedProgress(label: String, earned: Int, total: Int, modifier: Modifier = Modifier) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "$earned/$total",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        LinearProgressIndicator(
            progress = { if (total > 0) (earned.toFloat() / total).coerceIn(0f, 1f) else 0f },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun AccountSection(
    state: RetroAchievementsState,
    earned: Int,
    total: Int,
    onLogin: (String, String) -> Unit,
    onLogout: () -> Unit
) {
    SettingsSection(title = stringResource(R.string.achievements_account)) {
        if (state.loggedIn) {
            val user = state.user
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = ScreenHorizontalPadding),
                shape = neonShape(21.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        if (!user?.avatarUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = user.avatarUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(52.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.Person, contentDescription = null)
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = user?.displayName?.takeIf { it.isNotBlank() }
                                    ?: user?.username.orEmpty(),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = stringResource(
                                    R.string.achievements_score,
                                    if (state.hardcore) {
                                        user?.score ?: 0
                                    } else {
                                        user?.softcoreScore ?: 0
                                    }
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(onClick = onLogout) {
                            Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.achievements_sign_out))
                        }
                    }
                    if (total > 0) {
                        EarnedProgress(label = stringResource(R.string.achievements_unlocked_header), earned = earned, total = total)
                    }
                }
            }
        } else {
            var username by rememberSaveable { mutableStateOf("") }
            var password by rememberSaveable { mutableStateOf("") }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = ScreenHorizontalPadding),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = username,
                    onValueChange = { username = it },
                    label = { Text(stringResource(R.string.achievements_username)) },
                    leadingIcon = { Icon(Icons.Rounded.Person, contentDescription = null) },
                    singleLine = true,
                    shape = neonShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.achievements_password)) },
                    leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
                    singleLine = true,
                    shape = neonShape(18.dp),
                    // Deprecated mask kept: SecureTextField is not a verified drop-in for this field's state handling.
                    visualTransformation = @Suppress("DEPRECATION") PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = { onLogin(username.trim(), password) },
                    enabled = username.isNotBlank() && password.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Login, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.achievements_sign_in))
                }
            }
        }
    }
}

@Composable
private fun LibraryGameCard(game: RetroAchievementsLibraryGame, onClick: () -> Unit) {
    val coverPath = game.coverArtPath
        ?.takeIf {
            it.isNotBlank() && (it.startsWith("content://") ||
                it.startsWith("http://") ||
                it.startsWith("https://") ||
                File(it).isFile)
        }
        ?: game.imageUrl.takeIf { it.isNotBlank() }

    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ScreenHorizontalPadding),
        shape = neonShape(23.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.18f))
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GameCoverArt(
                coverPath = coverPath,
                fallbackTitle = game.title,
                contentScale = gameCoverContentScale(coverPath, ContentScale.Crop),
                modifier = Modifier
                    .size(84.dp)
                    .clip(gameCoverShape(coverPath, neonShape(10.dp)))
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = game.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val platform = game.platform?.let { stringResource(platformLabelRes(it)) }
                listOfNotNull(platform, game.serial?.takeIf { it.isNotBlank() }).joinToString(" · ").takeIf { it.isNotEmpty() }?.let { origin ->
                    Text(
                        text = origin,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                EarnedProgress(
                    label = stringResource(R.string.achievements_earned_progress),
                    earned = game.earned,
                    total = game.total
                )
            }
            if (game.total > 0 && game.earned >= game.total) {
                Icon(
                    imageVector = Icons.Rounded.EmojiEvents,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

@Composable
private fun AchievementCard(item: AchievementItem) {
    val borderColor = if (item.unlocked) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
    } else {
        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ScreenHorizontalPadding),
        shape = neonShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val badge = if (item.unlocked) {
                item.badgeUrl.takeIf { it.isNotBlank() } ?: item.badgeLockedUrl
            } else {
                item.badgeLockedUrl.takeIf { it.isNotBlank() } ?: item.badgeUrl
            }
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(neonShape(18.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center
            ) {
                if (badge.isNotBlank()) {
                    AsyncImage(
                        model = badge,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(64.dp)
                            .clip(neonShape(18.dp))
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.EmojiEvents,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = if (item.unlocked) 1f else 0.4f)
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (item.unlocked) MaterialTheme.colorScheme.onSurface
                    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (item.description.isNotBlank()) {
                    Text(
                        text = item.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (item.unlocked) 1f else 0.7f),
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!item.unlocked && item.progressText.isNotBlank()) {
                    Text(
                        text = item.progressText,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    LinearProgressIndicator(
                        progress = { (item.progressPercent / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Row(
                    modifier = Modifier.padding(top = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MiniBadge(
                        text = stringResource(R.string.achievements_points_badge, item.points),
                        highlighted = item.unlocked
                    )
                    MiniBadge(
                        text = stringResource(
                            if (item.unlocked) R.string.achievements_unlocked_header
                            else R.string.achievements_locked_header
                        ),
                        highlighted = item.unlocked
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniBadge(text: String, highlighted: Boolean) {
    Surface(
        shape = neonShape(8.dp),
        color = if (highlighted) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
        } else {
            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
        }
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = if (highlighted) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
            }
        )
    }
}

@Composable
private fun SectionHeader(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.padding(
            start = ScreenHorizontalPadding,
            end = ScreenHorizontalPadding,
            top = 4.dp
        )
    )
}

@Composable
private fun NoticeCard(text: String, isError: Boolean = false) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ScreenHorizontalPadding),
        shape = neonShape(19.dp),
        color = if (isError) {
            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        },
        border = BorderStroke(
            1.dp,
            if (isError) MaterialTheme.colorScheme.error.copy(alpha = 0.2f)
            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
        )
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = if (isError) MaterialTheme.colorScheme.onErrorContainer
            else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun skeletonAlpha(): Float {
    val transition = rememberInfiniteTransition(label = "achievements_skeleton")
    val alpha by transition.animateFloat(
        initialValue = 0.09f,
        targetValue = 0.22f,
        animationSpec = infiniteRepeatable(tween(com.sbro.emucoreh.core.AppMotion.loopMillis(900)), RepeatMode.Reverse),
        label = "achievements_skeleton_alpha"
    )
    return alpha
}

@Composable
private fun SkeletonBox(modifier: Modifier, alpha: Float, shape: androidx.compose.ui.graphics.Shape = neonShape(7.dp)) {
    Box(
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha))
    )
}

@Composable
private fun SkeletonCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(
        modifier = modifier,
        shape = neonShape(21.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        content()
    }
}

private fun Modifier.skeletonCardInsets(): Modifier =
    this.fillMaxWidth().padding(horizontal = ScreenHorizontalPadding)

@Composable
private fun AchievementsSkeleton() {
    val alpha = skeletonAlpha()
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SkeletonCard(Modifier.skeletonCardInsets()) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha))
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SkeletonBox(Modifier.fillMaxWidth(0.55f).height(16.dp), alpha)
                    SkeletonBox(Modifier.fillMaxWidth(0.32f).height(11.dp), alpha)
                }
                SkeletonBox(Modifier.width(72.dp).height(30.dp), alpha, neonShape(10.dp))
            }
        }
        SkeletonCard(Modifier.skeletonCardInsets()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                SkeletonBox(Modifier.fillMaxWidth(0.45f).height(18.dp), alpha)
                repeat(3) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        SkeletonBox(Modifier.size(40.dp), alpha, neonShape(12.dp))
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            SkeletonBox(Modifier.fillMaxWidth(0.5f).height(14.dp), alpha)
                            SkeletonBox(Modifier.fillMaxWidth(0.78f).height(11.dp), alpha)
                        }
                        SkeletonBox(Modifier.width(44.dp).height(24.dp), alpha, neonShape(8.dp))
                    }
                }
            }
        }
        Box(
            modifier = Modifier
                .padding(horizontal = ScreenHorizontalPadding)
                .width(150.dp)
                .height(17.dp)
        ) {
            SkeletonBox(Modifier.fillMaxSize(), alpha)
        }
        repeat(3) {
            LibraryGameSkeletonCard(alpha)
        }
    }
}

@Composable
private fun LibraryGameSkeletonCard(alpha: Float) {
    SkeletonCard(Modifier.skeletonCardInsets()) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SkeletonBox(Modifier.size(84.dp), alpha, neonShape(10.dp))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SkeletonBox(Modifier.fillMaxWidth(0.6f).height(15.dp), alpha)
                SkeletonBox(Modifier.fillMaxWidth(0.28f).height(11.dp), alpha)
                SkeletonBox(Modifier.fillMaxWidth().height(10.dp), alpha, neonShape(5.dp))
            }
        }
    }
}

@Composable
private fun LibrarySkeleton() {
    val alpha = skeletonAlpha()
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        repeat(3) {
            LibraryGameSkeletonCard(alpha)
        }
    }
}

@Composable
private fun GameDetailSkeleton() {
    val alpha = skeletonAlpha()
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SkeletonCard(Modifier.skeletonCardInsets()) {
            Row(
                modifier = Modifier.padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SkeletonBox(Modifier.size(72.dp), alpha, neonShape(18.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SkeletonBox(Modifier.fillMaxWidth(0.5f).height(14.dp), alpha)
                    SkeletonBox(Modifier.fillMaxWidth().height(6.dp), alpha)
                }
            }
        }
        repeat(4) {
            SkeletonCard(Modifier.skeletonCardInsets()) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SkeletonBox(Modifier.size(64.dp), alpha, neonShape(18.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SkeletonBox(Modifier.fillMaxWidth(0.55f).height(15.dp), alpha)
                        SkeletonBox(Modifier.fillMaxWidth(0.9f).height(11.dp), alpha)
                        SkeletonBox(Modifier.fillMaxWidth(0.4f).height(11.dp), alpha)
                    }
                }
            }
        }
    }
}
