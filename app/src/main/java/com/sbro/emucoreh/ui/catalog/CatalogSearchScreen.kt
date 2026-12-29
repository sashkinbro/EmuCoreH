// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.ui.catalog

import com.sbro.emucoreh.tv.tvBackToTop
import com.sbro.emucoreh.ui.common.fadingHorizontalScroll
import android.annotation.SuppressLint
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Search
import com.sbro.emucoreh.ui.common.premiumFilterChipColors
import com.sbro.emucoreh.ui.theme.style.FilterChip
import com.sbro.emucoreh.ui.common.AppMenu
import com.sbro.emucoreh.ui.common.AppMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import com.sbro.emucoreh.ui.theme.style.Surface
import androidx.compose.material3.Text
import com.sbro.emucoreh.ui.theme.style.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.ui.graphics.Color
import com.sbro.emucoreh.R
import com.sbro.emucoreh.core.GamepadManager
import com.sbro.emucoreh.core.LocalTvUiEnvironment
import com.sbro.emucoreh.data.igdb.IgdbCatalogSummary
import com.sbro.emucoreh.ui.common.GameCoverArt
import com.sbro.emucoreh.ui.common.GameCoverAspectRatio
import com.sbro.emucoreh.ui.common.isGenerated3dCover
import com.sbro.emucoreh.ui.common.EmuCoreHLoadingAnimation
import com.sbro.emucoreh.ui.common.RequestFocusOnResume
import com.sbro.emucoreh.ui.common.ScreenTopBar
import com.sbro.emucoreh.ui.common.appScreenTopPadding
import com.sbro.emucoreh.ui.common.gamepadFocusableCard
import com.sbro.emucoreh.ui.common.navigationBarsHorizontalPaddingValues
import com.sbro.emucoreh.ui.common.rememberDebouncedClick
import com.sbro.emucoreh.ui.common.skipGamepadTextFieldFocus
import com.sbro.emucoreh.ui.common.tvFocusGroup
import com.sbro.emucoreh.ui.common.tvGamepadFocusableCard
import com.sbro.emucoreh.ui.theme.ScreenHorizontalPadding
import com.sbro.emucoreh.ui.theme.neon.neonShape
import kotlinx.coroutines.launch
import java.util.Locale
import com.sbro.emucoreh.ui.common.FadingLazyVerticalGrid

@OptIn(ExperimentalLayoutApi::class)
@SuppressLint("ConfigurationScreenWidthHeight", "FrequentlyChangingValue")
@Composable
fun CatalogSearchScreen(
    onGameClick: (Long) -> Unit,
    onBackClick: () -> Unit,
    viewModel: CatalogSearchViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val configuration = LocalConfiguration.current
    val isLandscape = configuration.screenWidthDp > configuration.screenHeightDp
    val topInset = appScreenTopPadding()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val horizontalSystemBarPadding = navigationBarsHorizontalPaddingValues()
    val gridState = rememberSaveable(saver = LazyGridState.Saver) {
        LazyGridState()
    }
    val scope = rememberCoroutineScope()
    val showScrollToTop = gridState.firstVisibleItemIndex > 2 || gridState.firstVisibleItemScrollOffset > 900
    var showGenreMenu by remember { mutableStateOf(false) }
    var showYearMenu by remember { mutableStateOf(false) }
    var showRatingMenu by remember { mutableStateOf(false) }
    val guardedBackClick = rememberDebouncedClick(onClick = onBackClick)
    val hasActiveFilters = uiState.selectedPlatform != null || uiState.selectedGenre != null || uiState.selectedYear != null || uiState.minRating != null
    val backFocusRequester = remember { FocusRequester() }
    val firstResultFocusRequester = remember { FocusRequester() }
    val tvUiEnabled = LocalTvUiEnvironment.current.enabled
    val shouldRequestGamepadFocus = tvUiEnabled || remember { GamepadManager.isGamepadConnected() }

    DisposableEffect(viewModel) {
        viewModel.onScreenStart()
        onDispose {
            viewModel.onScreenStop()
        }
    }

    LaunchedEffect(uiState.isLoading, uiState.results.size, shouldRequestGamepadFocus) {
        if (!uiState.isLoading && shouldRequestGamepadFocus && !tvUiEnabled) {
            if (uiState.results.isNotEmpty()) {
                firstResultFocusRequester.requestFocus()
            } else {
                backFocusRequester.requestFocus()
            }
        }
    }
    RequestFocusOnResume(
        focusRequester = if (uiState.results.isNotEmpty()) firstResultFocusRequester else backFocusRequester,
        enabled = shouldRequestGamepadFocus && !uiState.isLoading
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontalSystemBarPadding)
    ) {
        when {
            uiState.isLoading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmuCoreHLoadingAnimation(size = 56.dp)
                }
            }

            !uiState.hasCatalog -> {
                CatalogMessageCard(
                    title = R.string.catalog_missing_title,
                    body = R.string.catalog_missing_body,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp)
                        .align(Alignment.TopCenter)
                )
            }

            else -> {
                FadingLazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = if (isLandscape) 128.dp else 160.dp),
                    state = gridState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = ScreenHorizontalPadding,
                        end = ScreenHorizontalPadding,
                        top = topInset,
                        bottom = 110.dp + bottomInset
                    ),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        ScreenTopBar(
                            title = stringResource(R.string.catalog_search_title),
                            onBackClick = guardedBackClick,
                            backButtonModifier = Modifier.focusRequester(backFocusRequester)
                        )
                    }

                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Row(Modifier.fillMaxWidth().fadingHorizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                colors = premiumFilterChipColors(),selected = uiState.selectedPlatform == null, onClick = { viewModel.updatePlatform(null) },
                                label = { Text(stringResource(R.string.achievement_filter_all)) })
                            uiState.availablePlatforms.forEach { platform ->
                                FilterChip(
                                    colors = premiumFilterChipColors(),selected = uiState.selectedPlatform == platform, onClick = { viewModel.updatePlatform(platform) },
                                    label = { Text(catalogPlatformLabel(platform)) })
                            }
                        }
                    }
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        OutlinedTextField(
                            value = uiState.query,
                            onValueChange = viewModel::updateQuery,
                            modifier = Modifier
                                .fillMaxWidth()
                                .skipGamepadTextFieldFocus(),
                            placeholder = { Text(text = stringResource(R.string.home_search)) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = null
                                )
                            },
                            trailingIcon = {
                                if (uiState.query.isNotBlank()) {
                                    val interactionSource = remember { MutableInteractionSource() }
                                    val shape = neonShape(999.dp)
                                    Surface(
                                        modifier = Modifier.tvGamepadFocusableCard(
                                            shape = shape,
                                            interactionSource = interactionSource,
                                            addFocusTarget = false
                                        ),
                                        shape = shape,
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                        interactionSource = interactionSource,
                                        onClick = { viewModel.updateQuery("") }
                                    ) {
                                        Box(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = stringResource(R.string.home_search_clear),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            },
                            singleLine = true,
                            shape = neonShape(20.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                                unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f),
                                focusedContainerColor = MaterialTheme.colorScheme.surface,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surface
                            )
                        )
                    }

                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.catalog_filters_title),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            FlowRow(
                                modifier = Modifier.tvFocusGroup(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilterMenuChip(
                                    label = stringResource(R.string.catalog_filter_genre),
                                    value = uiState.selectedGenre ?: stringResource(R.string.catalog_filter_all_genres),
                                    expanded = showGenreMenu,
                                    onExpandedChange = { showGenreMenu = it }
                                ) {
                                    AppMenuItem(
                                        text = stringResource(R.string.catalog_filter_all_genres),
                                        selected = uiState.selectedGenre == null,
                                        onClick = {
                                            showGenreMenu = false
                                            viewModel.updateGenre(null)
                                        }
                                    )
                                    uiState.availableGenres.forEach { genre ->
                                        AppMenuItem(
                                            text = genre,
                                            selected = uiState.selectedGenre == genre,
                                            onClick = {
                                                showGenreMenu = false
                                                viewModel.updateGenre(genre)
                                            }
                                        )
                                    }
                                }

                                FilterMenuChip(
                                    label = stringResource(R.string.catalog_filter_year),
                                    value = uiState.selectedYear?.toString()
                                        ?: stringResource(R.string.catalog_filter_all_years),
                                    expanded = showYearMenu,
                                    onExpandedChange = { showYearMenu = it }
                                ) {
                                    AppMenuItem(
                                        text = stringResource(R.string.catalog_filter_all_years),
                                        selected = uiState.selectedYear == null,
                                        onClick = {
                                            showYearMenu = false
                                            viewModel.updateYear(null)
                                        }
                                    )
                                    uiState.availableYears.forEach { year ->
                                        AppMenuItem(
                                            text = year.toString(),
                                            selected = uiState.selectedYear == year,
                                            onClick = {
                                                showYearMenu = false
                                                viewModel.updateYear(year)
                                            }
                                        )
                                    }
                                }

                                FilterMenuChip(
                                    label = stringResource(R.string.catalog_filter_rating),
                                    value = uiState.minRating?.let(::formatRatingFilter)
                                        ?: stringResource(R.string.catalog_filter_any_rating),
                                    expanded = showRatingMenu,
                                    onExpandedChange = { showRatingMenu = it }
                                ) {
                                    AppMenuItem(
                                        text = stringResource(R.string.catalog_filter_any_rating),
                                        selected = uiState.minRating == null,
                                        onClick = {
                                            showRatingMenu = false
                                            viewModel.updateMinRating(null)
                                        }
                                    )
                                    listOf(70.0, 80.0, 90.0).forEach { rating ->
                                        AppMenuItem(
                                            text = formatRatingFilter(rating),
                                            selected = uiState.minRating == rating,
                                            onClick = {
                                                showRatingMenu = false
                                                viewModel.updateMinRating(rating)
                                            }
                                        )
                                    }
                                }

                                if (hasActiveFilters) {
                                    TextButton(
                                        modifier = Modifier.focusable(),
                                        onClick = { viewModel.clearFilters() }
                                    ) {
                                        Text(text = stringResource(R.string.catalog_filters_clear))
                                    }
                                }
                            }
                        }
                    }

                    if (uiState.results.isEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            CatalogMessageCard(
                                title = R.string.catalog_empty_title,
                                body = R.string.catalog_empty_body,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    } else {
                        items(uiState.results.size, key = { index -> uiState.results[index].igdbId }) { index ->
                            val game = uiState.results[index]
                            LaunchedEffect(index, uiState.results.size, uiState.hasMore, uiState.isLoadingMore) {
                                viewModel.loadMoreIfNeeded(index)
                            }
                            CatalogGameCard(
                                modifier = if (index == 0) Modifier.focusRequester(firstResultFocusRequester) else Modifier,
                                game = game,
                                onClick = { onGameClick(game.igdbId) },
                                compact = isLandscape
                            )
                        }
                        if (uiState.isLoadingMore) {
                            item(span = { GridItemSpan(maxLineSpan) }) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 16.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    EmuCoreHLoadingAnimation(size = 32.dp)
                                }
                            }
                        }
                    }
                }

                ScrollToTopButton(
                    visible = showScrollToTop,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 16.dp, bottom = 16.dp + bottomInset),
                    onClick = {
                        scope.launch {
                            gridState.animateScrollToItem(0)
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun ScrollToTopButton(
    visible: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    if (tvBackToTop(visible, onClick)) return
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(180)) + scaleIn(tween(180)),
        exit = fadeOut(tween(140)) + scaleOut(tween(140)),
        modifier = modifier
    ) {
        val shape = neonShape(18.dp)
        val interactionSource = remember { MutableInteractionSource() }

        Box(
            modifier = Modifier
                .gamepadFocusableCard(
                    shape = shape,
                    interactionSource = interactionSource,
                    addFocusTarget = false
                )
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.78f), shape)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onClick
                )
                .padding(horizontal = 14.dp, vertical = 14.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowUp,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun FilterMenuChip(
    modifier: Modifier = Modifier,
    label: String,
    value: String,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    content: @Composable () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val shape = neonShape(999.dp)
    Box {
        Surface(
            modifier = modifier.tvGamepadFocusableCard(
                shape = shape,
                interactionSource = interactionSource,
                addFocusTarget = false
            ),
            shape = shape,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
            interactionSource = interactionSource,
            onClick = { onExpandedChange(true) }
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "$label: $value",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
        AppMenu(
            expanded = expanded,
            onDismissRequest = { onExpandedChange(false) },
            minWidth = 180.dp
        ) {
            content()
        }
    }
}

private fun formatRatingFilter(value: Double): String {
    return String.format(Locale.US, "%.1f+", value / 10.0)
}

@Composable
private fun CatalogGameCard(
    modifier: Modifier = Modifier,
    game: IgdbCatalogSummary,
    onClick: () -> Unit,
    compact: Boolean
) {
    val interactionSource = remember { MutableInteractionSource() }
    val shape = neonShape(18.dp)
    Surface(
        modifier = modifier.gamepadFocusableCard(
            shape = shape,
            interactionSource = interactionSource,
            addFocusTarget = false
        ),
        shape = shape,
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        interactionSource = interactionSource,
        onClick = onClick
    ) {
        val is3dCover = isGenerated3dCover(game.coverUrl)
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(GameCoverAspectRatio)
                    .background(if (is3dCover) Color.Transparent else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
            ) {
                GameCoverArt(
                    coverPath = game.coverUrl,
                    fallbackTitle = game.name,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = if (compact) 76.dp else 84.dp)
                    .padding(
                        horizontal = if (compact) 10.dp else 12.dp,
                        vertical = if (compact) 8.dp else 10.dp
                    ),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = game.name,
                    style = if (compact) {
                        MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)
                    } else {
                        MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Medium)
                    },
                    minLines = 2,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (game.platforms.isNotEmpty()) Text(
                    text = game.platforms.map { catalogPlatformLabel(it) }.joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val meta = buildString {
                    game.year?.let { append(it) }
                    game.rating?.let {
                        if (isNotBlank()) append(" • ")
                        append(String.format(Locale.US, "%.1f", it / 10.0))
                    }
                }
                Text(
                    text = meta.ifBlank { " " },
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun CatalogMessageCard(
    title: Int,
    body: Int,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = neonShape(22.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(title),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
internal fun catalogPlatformLabel(platform: String): String = when (platform) {
    "Sega Model 3", "MODEL_3" -> stringResource(R.string.home_platform_model_3)
    "Saturn", "SATURN", "Sega Saturn" -> stringResource(R.string.home_platform_saturn)
    "Genesis" -> stringResource(R.string.home_platform_genesis)
    "Sega CD" -> stringResource(R.string.home_platform_sega_cd)
    "32X" -> stringResource(R.string.home_platform_sega_32x)
    "Master System" -> stringResource(R.string.home_platform_master_system)
    "Game Gear" -> stringResource(R.string.home_platform_game_gear)
    "SG-1000" -> stringResource(R.string.home_platform_sg_1000)
    "Arcade" -> stringResource(R.string.home_platform_arcade)
    "Sega Naomi", "Naomi" -> stringResource(R.string.home_platform_naomi)
    "Naomi 2" -> stringResource(R.string.home_platform_naomi_2)
    "Sammy Atomiswave", "Atomiswave" -> stringResource(R.string.home_platform_atomiswave)
    else -> platform
}
