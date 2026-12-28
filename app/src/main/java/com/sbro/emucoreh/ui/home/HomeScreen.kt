// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.ui.home

import com.sbro.emucoreh.tv.LocalTvFilePicker
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableIntStateOf
import com.sbro.emucoreh.ui.common.StickyTabHeader
import com.sbro.emucoreh.ui.common.keptBelow
import com.sbro.emucoreh.ui.common.pinnedHeight
import com.sbro.emucoreh.ui.common.pinnedTabsBacking
import com.sbro.emucoreh.ui.common.rememberStickyTabHeaderPinned
import com.sbro.emucoreh.ui.common.stickyTabTopInset
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.withFrameNanos
import com.sbro.emucoreh.tv.tvBackToTop
import com.sbro.emucoreh.ui.common.fadingHorizontalScroll
import com.sbro.emucoreh.ui.common.safeLaunch
import com.sbro.emucoreh.ui.common.showNoDocumentPickerMessage
import com.sbro.emucoreh.ui.common.FadingLazyRow
import com.sbro.emucoreh.ui.theme.style.HeaderSurface
import com.sbro.emucoreh.ui.theme.LiveThemeBackground
import com.sbro.emucoreh.ui.theme.LocalThemeExtras
import android.annotation.SuppressLint
import android.app.Activity
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.EaseIn
import androidx.compose.animation.core.EaseOut
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SortByAlpha
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material.icons.rounded.ViewModule
import com.sbro.emucoreh.ui.common.AppAlertDialog as AlertDialog
import com.sbro.emucoreh.ui.theme.style.FilterChip
import com.sbro.emucoreh.ui.theme.style.Button
import androidx.compose.material3.CircularProgressIndicator
import com.sbro.emucoreh.ui.theme.style.DropdownMenu
import com.sbro.emucoreh.ui.theme.style.DropdownMenuItem
import com.sbro.emucoreh.ui.theme.style.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import com.sbro.emucoreh.ui.theme.style.IconButton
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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sbro.emucoreh.R
import com.sbro.emucoreh.core.GamepadManager
import com.sbro.emucoreh.core.LocalTvUiEnvironment
import com.sbro.emucoreh.core.ScreenOrientation
import com.sbro.emucoreh.core.TvUiMetrics
import com.sbro.emucoreh.core.availableProSupportOffers
import com.sbro.emucoreh.data.CustomGameCoverRepository
import com.sbro.emucoreh.data.GameItem
import com.sbro.emucoreh.data.LibraryPlatform
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.sbro.emucoreh.data.HomeBackgroundRepository
import com.sbro.emucoreh.data.HomeBackgroundType
import com.sbro.emucoreh.ui.common.premiumFilterChipColors
import com.sbro.emucoreh.ui.common.isGenerated3dCover
import com.sbro.emucoreh.ui.common.GameDiscCountBadge
import com.sbro.emucoreh.ui.common.GameCoverAspectRatio
import com.sbro.emucoreh.ui.common.ProSupportOptionsDialog
import com.sbro.emucoreh.ui.common.ProPromoCard
import com.sbro.emucoreh.ui.common.ProPromoVariant
import com.sbro.emucoreh.ui.common.EmuCoreHLoadingAnimation
import com.sbro.emucoreh.ui.common.TvStoragePickerHost
import com.sbro.emucoreh.ui.common.TvStorageRequest
import com.sbro.emucoreh.ui.common.gamepadFocusableCard
import com.sbro.emucoreh.ui.common.navigationBarsHorizontalPaddingValues
import com.sbro.emucoreh.ui.common.rememberDebouncedClick
import com.sbro.emucoreh.ui.common.skipGamepadTextFieldFocus
import com.sbro.emucoreh.ui.common.appScreenTopPadding
import com.sbro.emucoreh.ui.customization.HomeBackgroundMedia
import com.sbro.emucoreh.ui.dcshell.DreamcastShellScreen
import com.sbro.emucoreh.ui.theme.ScreenHorizontalPadding
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.milliseconds
import androidx.compose.foundation.lazy.itemsIndexed as rowItemsIndexed
import com.sbro.emucoreh.ui.theme.neon.LocalNeonTheme
import com.sbro.emucoreh.ui.theme.neon.neonButtonShape
import com.sbro.emucoreh.ui.theme.neon.neonShape
import com.sbro.emucoreh.ui.common.FadingLazyVerticalGrid
import com.sbro.emucoreh.ui.common.fadingVerticalScroll

/** The key of the row of platforms in the library. */
private const val PLATFORM_TABS = "platform_tabs"

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@SuppressLint("ConfigurationScreenWidthHeight", "FrequentlyChangingValue")
@Composable
fun HomeScreen(
    onGameClick: (GameItem) -> Unit,
    onGamePathClick: (String) -> Unit,
    onSaveSelected: (String, Int) -> Unit,
    onContinueGame: (GameItem) -> Unit,
    onLoadSaveClick: (GameItem) -> Unit,
    onManageGameClick: (GameItem) -> Unit,
    onCreateShortcutClick: (GameItem) -> Unit,
    onOpenPlayTimeClick: ((GameItem) -> Unit)? = null,
    onMenuClick: (() -> Unit)? = null,
    isShelfFullscreenReady: Boolean = true,
    onShelfModeChanged: (Boolean) -> Unit = {},
    onOpenProSettings: () -> Unit = {},
    viewModel: HomeViewModel = viewModel()
) {
    // Games sent to the TV from its menu show up without asking for a refresh.
    val filesManaged = LocalTvFilePicker.current?.managed ?: 0
    var filesShown by rememberSaveable { mutableIntStateOf(filesManaged) }
    LaunchedEffect(filesManaged) {
        if (filesShown != filesManaged) viewModel.refreshGames()
        filesShown = filesManaged
    }
    val uiState by viewModel.uiState.collectAsState()
    val configuration = LocalConfiguration.current
    LaunchedEffect(configuration.uiMode) {
        viewModel.onCoverUiModeChanged(configuration.uiMode)
    }
    val density = LocalDensity.current
    val windowSize = LocalWindowInfo.current.containerSize
    val windowMetrics = resolveHomeWindowMetrics(
        configurationWidthDp = configuration.screenWidthDp,
        configurationHeightDp = configuration.screenHeightDp,
        measuredWidthDp = with(density) { windowSize.width.toDp().value.roundToInt() },
        measuredHeightDp = with(density) { windowSize.height.toDp().value.roundToInt() }
    )
    val context = LocalContext.current
    val tvUiEnabled = LocalTvUiEnvironment.current.enabled
    val lifecycleOwner = LocalLifecycleOwner.current
    val customCoverRepository = remember(context) { CustomGameCoverRepository(context) }
    val homeBackgroundRepository = remember(context) { HomeBackgroundRepository(context) }
    // Real size of the library area; window/configuration values can be transiently stale during rotation.
    var libraryAreaSizePx by remember { mutableStateOf(IntSize.Zero) }
    val libraryAreaWidthDp = with(density) { libraryAreaSizePx.width.toDp().value.roundToInt() }
    val libraryAreaHeightDp = with(density) { libraryAreaSizePx.height.toDp().value.roundToInt() }
    val hasMeasuredLibraryArea = libraryAreaWidthDp > 0 && libraryAreaHeightDp > 0
    val isLandscape = if (hasMeasuredLibraryArea) {
        libraryAreaWidthDp > libraryAreaHeightDp
    } else {
        windowMetrics.widthDp > windowMetrics.heightDp
    }
    val isTabletClass = configuration.smallestScreenWidthDp >= 600
    val isWide = isTabletClass && windowMetrics.widthDp >= 900
    val isShelfView = uiState.libraryViewMode == HomeLibraryViewMode.SHELF
    val topInset = if (isShelfView) 0.dp else appScreenTopPadding()
    val bottomInset = if (isShelfView) 0.dp else WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val horizontalSystemBarPadding = if (isShelfView) PaddingValues(0.dp) else navigationBarsHorizontalPaddingValues()
    val horizontalInset = ScreenHorizontalPadding
    val sectionTopSpacing = 2.dp
    val sectionInnerSpacing = 4.dp
    val baseCellSize = if (isLandscape) 94.dp else 102.dp
    val minCellSize = baseCellSize * uiState.homeGridScale
    val tvReservedContentWidthDp = if (tvUiEnabled) {
        TvUiMetrics.contentReservedWidthDp(windowMetrics.widthDp)
    } else {
        null
    }
    val columnsCount = if (hasMeasuredLibraryArea) {
        // The measured area already excludes any reserved side panel, so add it back for the shared formula.
        val reservedWidthDp = tvReservedContentWidthDp ?: if (isWide) 332 else 0
        calculateHomeGridColumnCount(
            screenWidthDp = libraryAreaWidthDp + reservedWidthDp,
            screenHeightDp = libraryAreaHeightDp,
            smallestScreenWidthDp = configuration.smallestScreenWidthDp,
            gridScale = uiState.homeGridScale,
            contentReservedWidthDp = reservedWidthDp
        )
    } else {
        calculateHomeGridColumnCount(
            screenWidthDp = windowMetrics.widthDp,
            screenHeightDp = windowMetrics.heightDp,
            smallestScreenWidthDp = configuration.smallestScreenWidthDp,
            gridScale = uiState.homeGridScale,
            contentReservedWidthDp = tvReservedContentWidthDp
        )
    }
    val isListView = uiState.libraryViewMode == HomeLibraryViewMode.LIST
    val standardViewMode = if (isShelfView) uiState.lastStandardLibraryViewMode else uiState.libraryViewMode
    // Deprecated overload kept: moving the cache window to the grid composable is not a verified drop-in here.
    @Suppress("DEPRECATION")
    val gridState = rememberLazyGridState(cacheWindow = homeLibraryCacheWindow)
    val scope = rememberCoroutineScope()
    val showScrollToTop by remember {
        derivedStateOf { gridState.firstVisibleItemIndex > 2 || gridState.firstVisibleItemScrollOffset > 900 }
    }
    // The platforms stay at the top while the games scroll, as the tabs of the settings do.
    val platformsInset = minOf(stickyTabTopInset(), topInset)
    val platformsPinned = rememberStickyTabHeaderPinned(gridState, PLATFORM_TABS)
    val shownPlatforms = remember { arrayOf(uiState.platformFilters) }
    LaunchedEffect(uiState.platformFilters) {
        if (shownPlatforms[0] == uiState.platformFilters) return@LaunchedEffect
        shownPlatforms[0] = uiState.platformFilters
        // Another choice is read from its first game, not from the middle.
        val tabs = gridState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == PLATFORM_TABS }
        if (platformsPinned && tabs != null) gridState.scrollToItem(tabs.index)
    }
    val libraryFocusRegistry = remember { HomeLibraryFocusRegistry() }
    val shouldRequestGamepadFocus = tvUiEnabled || remember { GamepadManager.isGamepadConnected() }
    var showWelcomeSupportOptions by remember { mutableStateOf(false) }
    val supportOffers = if (uiState.isProUnlocked && !uiState.isProPurchaseStatusVerified) {
        emptyList()
    } else {
        availableProSupportOffers(
            offers = uiState.proProducts,
            ownedProductIds = uiState.ownedProProductIds
        )
    }
    LaunchedEffect(showWelcomeSupportOptions, supportOffers) {
        if (showWelcomeSupportOptions && supportOffers.isEmpty()) {
            showWelcomeSupportOptions = false
        }
    }

    fun applyShelfSystemBarsHidden() {
        val activity = context as? Activity ?: return
        val window = activity.window
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }

    fun applyStandardSystemBars() {
        val activity = context as? Activity ?: return
        val window = activity.window
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.statusBars())
        controller.show(WindowInsetsCompat.Type.navigationBars())
        controller.hide(WindowInsetsCompat.Type.statusBars())
        window.decorView.post {
            WindowCompat.getInsetsController(window, window.decorView)
                .hide(WindowInsetsCompat.Type.statusBars())
        }
    }

    DisposableEffect(context, isShelfView) {
        if (isShelfView) {
            applyShelfSystemBarsHidden()
        } else {
            applyStandardSystemBars()
        }

        onDispose {
        }
    }
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.rescanEmptyLibrary()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    DisposableEffect(lifecycleOwner, isShelfView) {
        if (!isShelfView) return@DisposableEffect onDispose {}

        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START || event == Lifecycle.Event.ON_RESUME) {
                applyShelfSystemBarsHidden()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }
    LaunchedEffect(isShelfView, context) {
        if (isShelfView) {
            applyShelfSystemBarsHidden()
        } else {
            applyStandardSystemBars()
        }
        delay(150.milliseconds)
        if (isShelfView) {
            applyShelfSystemBarsHidden()
        } else {
            applyStandardSystemBars()
        }
    }
    LaunchedEffect(isShelfView) {
        // The console shell keeps the display on its side while its games run.
        if (!isShelfView) ScreenOrientation.release(context as? Activity, ScreenOrientation.Owner.SHELL)
        onShelfModeChanged(isShelfView)
    }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        uri?.let { viewModel.onFolderSelected(it) }
    }
    var tvStorageRequest by remember { mutableStateOf<TvStorageRequest?>(null) }
    TvStoragePickerHost(
        request = tvStorageRequest,
        onDismiss = { tvStorageRequest = null },
        onBiosSelected = viewModel::onBiosFolderSelected,
        onGameFolderSelected = viewModel::onFolderSelected
    )
    val pickGameFolder: () -> Unit = {
        if (tvUiEnabled) tvStorageRequest = TvStorageRequest.GAME_FOLDER
        else folderPicker.safeLaunch(null) { context.showNoDocumentPickerMessage() }
    }
    var pendingCustomCoverGame by remember { mutableStateOf<GameItem?>(null) }
    var gameAwaitingPickerLaunch by remember { mutableStateOf<GameItem?>(null) }
    val customCoverAppliedMessage = stringResource(R.string.home_game_menu_custom_cover_applied)
    val customCoverFailedMessage = stringResource(R.string.home_game_menu_custom_cover_failed)
    val defaultCoverRestoredMessage = stringResource(R.string.home_game_menu_restore_cover_success)
    val defaultCoverFailedMessage = stringResource(R.string.home_game_menu_restore_cover_failed)
    val restoreCustomCover: (GameItem) -> Unit = { game ->
        scope.launch {
            val success = viewModel.resetCustomCover(game)
            Toast.makeText(context, if (success) defaultCoverRestoredMessage else defaultCoverFailedMessage,
                Toast.LENGTH_SHORT).show()
        }
    }
    val customCoverPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        val targetGame = pendingCustomCoverGame
        pendingCustomCoverGame = null
        if (uri != null && targetGame != null) {
            scope.launch {
                val success = viewModel.setCustomCover(targetGame, uri)
                Toast.makeText(
                    context,
                    if (success) customCoverAppliedMessage else customCoverFailedMessage,
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }
    LaunchedEffect(gameAwaitingPickerLaunch) {
        val game = gameAwaitingPickerLaunch ?: return@LaunchedEffect
        pendingCustomCoverGame = game
        gameAwaitingPickerLaunch = null
        customCoverPicker.safeLaunch("image/*") { context.showNoDocumentPickerMessage() }
    }

    HomeLibraryFocusOnEntryAndResume(
        registry = libraryFocusRegistry,
        gridState = gridState,
        enabled = shouldRequestGamepadFocus && !isShelfView && !uiState.isLoading && uiState.games.isNotEmpty(),
        loading = uiState.isLoading,
        entryKey = standardViewMode
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontalSystemBarPadding)
    ) {
        // A theme package may ship a background; it shows only when the user picked none.
        val themeExtras = LocalThemeExtras.current
        val themeBackground = themeExtras.backgroundFile?.takeIf {
            uiState.homeBackgroundType == HomeBackgroundType.NONE
        }
        AnimatedVisibility(
            visible = !isShelfView &&
                (uiState.homeBackgroundType != HomeBackgroundType.NONE || themeBackground != null),
            enter = fadeIn(animationSpec = tween(380, easing = EaseOut)),
            exit = fadeOut(animationSpec = tween(280, easing = EaseIn))
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                HomeBackgroundMedia(
                    type = if (themeBackground != null) HomeBackgroundType.IMAGE else uiState.homeBackgroundType,
                    file = themeBackground ?: homeBackgroundRepository.existingFile(uiState.homeBackgroundType),
                    preset = uiState.homeBackgroundPreset,
                    revision = uiState.homeBackgroundRevision,
                    modifier = Modifier.fillMaxSize(),
                    stretch = themeBackground != null && themeExtras.backgroundStretch
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            MaterialTheme.colorScheme.background.copy(
                                alpha = if (themeBackground != null) {
                                    themeExtras.backgroundDim
                                } else {
                                    uiState.homeBackgroundDim / 100f
                                }
                            )
                        )
                )
            }
        }
        // A theme's animated background, when the user has not picked a background of their own.
        val liveBackground = themeExtras.liveBackground?.takeIf {
            uiState.homeBackgroundType == HomeBackgroundType.NONE && !isShelfView
        }
        val liveBackgroundsOn by remember(context) { com.sbro.emucoreh.data.AppPreferences(context).liveThemeBackgrounds }.collectAsState(initial = true)
        // A theme's AGSL background (Android 13+) replaces its code-drawn motion; a shader that fails
        // falls back to the motion. With live backgrounds off it shows a still frame.
        val liveShader = themeExtras.liveShader?.takeIf {
            uiState.homeBackgroundType == HomeBackgroundType.NONE && !isShelfView &&
                com.sbro.emucoreh.ui.theme.themeShadersSupported()
        }
        var liveShaderFailed by remember(liveShader) { mutableStateOf(false) }
        if (liveShader != null && !liveShaderFailed &&
            android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU
        ) {
            com.sbro.emucoreh.ui.theme.ShaderThemeBackground(
                shader = liveShader,
                image = themeBackground,
                stretchImage = themeExtras.backgroundStretch,
                primary = MaterialTheme.colorScheme.primary,
                secondary = MaterialTheme.colorScheme.secondary,
                tertiary = MaterialTheme.colorScheme.tertiary,
                ink = MaterialTheme.colorScheme.onBackground,
                background = MaterialTheme.colorScheme.background,
                animate = liveBackgroundsOn,
                onFailure = { liveShaderFailed = true },
                dim = themeExtras.backgroundDim,
                modifier = Modifier.fillMaxSize()
            )
        } else if (liveBackground != null && liveBackgroundsOn) {
            LiveThemeBackground(
                background = liveBackground,
                primary = MaterialTheme.colorScheme.primary,
                secondary = MaterialTheme.colorScheme.secondary,
                tertiary = MaterialTheme.colorScheme.tertiary,
                ink = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.fillMaxSize()
            )
        }
        if (uiState.isBootstrapping || uiState.isLoading) {
            LoadingState()
        } else if (!uiState.gameFolderSet) {
            EmptyState(
                gamesReady = uiState.gameFolderSet,
                onFolderClick = pickGameFolder,
                topInset = topInset
            )
        } else if (isShelfView) {
            if (isShelfFullscreenReady) {
                DreamcastShellScreen(
                    games = uiState.games,
                    recentGames = uiState.recentGames,
                    isLoadingGames = uiState.isLoading || uiState.isBootstrapping,
                    isCoverArtDisabled = uiState.isCoverArtDisabled,
                    onGamePathSelected = onGamePathClick,
                    onSaveSelected = onSaveSelected,
                    onManageGame = onManageGameClick,
                    onExitShell = {
                        onShelfModeChanged(false)
                        viewModel.toggleShelfMode()
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black)
                )
            }
        } else {
            val columns = if (isListView) GridCells.Fixed(1) else GridCells.Adaptive(minSize = minCellSize)

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { libraryAreaSizePx = it }
                    .pinnedTabsBacking(gridState, PLATFORM_TABS, platformsPinned, platformsInset)
            ) {
                FadingLazyVerticalGrid(
                    columns = columns,
                    state = gridState,
                    modifier = Modifier.fillMaxSize().padding(top = platformsInset),
                    contentPadding = PaddingValues(
                        bottom = 76.dp + bottomInset
                    ),
                    horizontalArrangement = Arrangement.spacedBy(if (isListView) 12.dp else 8.dp),
                    verticalArrangement = Arrangement.spacedBy(if (isListView) 10.dp else 8.dp)
                ) {
                    item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                        Box(Modifier.padding(top = topInset - platformsInset), propagateMinConstraints = true) {
                            HomeHeader(
                                gamesCount = uiState.games.size,
                                isWide = isWide,
                                isLandscape = isLandscape,
                                horizontalInset = horizontalInset,
                                sectionTopSpacing = sectionTopSpacing,
                                isRefreshing = uiState.isRefreshing,
                                refreshEnabled = !uiState.isRefreshing,
                                isShelfView = false,
                                standardViewMode = standardViewMode,
                                sortOption = uiState.sortOption,
                                onSortSelected = viewModel::updateSortOption,
                                onRefresh = viewModel::refreshGames,
                                onToggleShelfMode = {
                                    onShelfModeChanged(true)
                                    viewModel.toggleShelfMode()
                                },
                                onToggleLibraryViewMode = viewModel::toggleLibraryViewMode,
                                onMenuClick = onMenuClick
                            )
                        }
                            }

                            stickyHeader(key = PLATFORM_TABS, contentType = PLATFORM_TABS) {
                                StickyTabHeader(showDivider = platformsPinned, seeThrough = true) {
                                    Row(Modifier.fillMaxWidth().fadingHorizontalScroll(rememberScrollState()).padding(horizontal = horizontalInset),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        FilterChip(selected = uiState.platformFilters.isEmpty(), onClick = { viewModel.updatePlatformFilter(null) },
                                            colors = premiumFilterChipColors(),
                                            label = { Text(stringResource(R.string.achievement_filter_all)) })
                                        uiState.availablePlatforms.forEach { platform ->
                                            FilterChip(selected = platform in uiState.platformFilters, onClick = { viewModel.updatePlatformFilter(platform) },
                                                colors = premiumFilterChipColors(),
                                                label = { Text(stringResource(libraryPlatformLabelRes(platform))) })
                                        }
                                    }
                                }
                            }
                            item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                                ProPromoCard(
                                    variant = ProPromoVariant.LIBRARY,
                                    modifier = Modifier.padding(horizontal = horizontalInset),
                                    onLearnMore = onOpenProSettings
                                )
                            }

                            if (uiState.showHomeSearch) {
                                item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                                    HomeSearchField(
                                        searchQuery = uiState.searchQuery,
                                        horizontalInset = horizontalInset,
                                        sectionBottomSpacing = sectionTopSpacing,
                                        onSearchQueryChange = viewModel::updateSearchQuery
                                    )
                                }
                            }

                            if (uiState.games.isEmpty()) {
                                item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                                    NoGamesState(
                                        libraryEmpty = uiState.availablePlatforms.isEmpty(),
                                        onFolderClick = pickGameFolder
                                    )
                                }
                            } else {
                                if (uiState.recentGames.isNotEmpty()) {
                                    item(key = "recent", contentType = "recent", span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                                        val recentFocusRequester = libraryFocusRegistry.rememberRowRequester("recent")
                                        // Deprecated overload kept: moving the cache window to the list composable is not a verified drop-in here.
                                        @Suppress("DEPRECATION")
                                        val recentRowState = rememberLazyListState(cacheWindow = homeLibraryCacheWindow)
                                        val recentFocusIndex by remember(recentRowState) {
                                            derivedStateOf { recentRowState.firstVisibleItemIndex }
                                        }
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .keptBelow { gridState.pinnedHeight(PLATFORM_TABS) }
                                                .padding(top = sectionTopSpacing)
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = horizontalInset)
                                                    .padding(vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                                            ) {
                                                Text(
                                                    text = stringResource(R.string.home_recent_title),
                                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                HomeSectionDivider(modifier = Modifier.weight(1f))
                                            }
                                            Spacer(modifier = Modifier.height(sectionInnerSpacing))
                                            FadingLazyRow(
                                                state = recentRowState,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(vertical = 4.dp),
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                rowItemsIndexed(
                                                    items = uiState.recentGames,
                                                    key = { _, game -> "recent_${game.path}" }
                                                ) { index, game ->
                                                    val showCoverPlaceholder = uiState.isCoverArtDisabled &&
                                                        !customCoverRepository.isCustomCoverPath(game.coverArtPath)
                                                    RecentGameCard(
                                                        modifier = Modifier
                                                            .padding(
                                                                start = if (index == 0) horizontalInset else 0.dp,
                                                                end = if (index == uiState.recentGames.lastIndex) horizontalInset else 0.dp
                                                            ),
                                                        focusModifier = if (index == recentFocusIndex) Modifier.focusRequester(recentFocusRequester) else Modifier,
                                                        game = game,
                                                        showCenteredTitlePlaceholder = showCoverPlaceholder,
                                                        onClick = { onGameClick(game) },
                                                        onLongClickStart = { onGameClick(game) },
                                                        onLongClickContinue = { onContinueGame(game) },
                                                        onLongClickLoadSave = { onLoadSaveClick(game) },
                                                        onLongClickManage = { onManageGameClick(game) },
                                                        onLongClickPlayTime = onOpenPlayTimeClick?.let { action -> { action(game) } },
                                                        onLongClickCreateShortcut = { onCreateShortcutClick(game) },
                                                        onLongClickCustomCover = {
                                                            gameAwaitingPickerLaunch = game
                                                        },
                                                        onLongClickRestoreCover = { restoreCustomCover(game) },
                                                        compact = isLandscape,
                                                        coverScale = uiState.homeGridScale
                                                    )
                                                }
                                            }
                                            HomeSectionDivider(
                                                modifier = Modifier
                                                    .padding(horizontal = horizontalInset)
                                                    .padding(top = 10.dp, bottom = 2.dp)
                                            )
                                        }
                                    }
                                }

                                homeLibraryItems(
                                    sections = uiState.librarySections,
                                    columns = columnsCount,
                                    listView = isListView,
                                    header = { section ->
                                        Box(Modifier.fillMaxWidth().padding(horizontal = horizontalInset)) {
                                            HomePlatformHeader(requireNotNull(section.platform), section.games.size)
                                        }
                                    },
                                    row = { rowGames, sectionColumns ->
                                        val rowFocusRequester = libraryFocusRegistry.rememberRowRequester(homeLibraryRowKey(rowGames.first()))
                                        Row(
                                            modifier = Modifier.fillMaxWidth().keptBelow { gridState.pinnedHeight(PLATFORM_TABS) }.padding(horizontal = horizontalInset),
                                            horizontalArrangement = Arrangement.spacedBy(if (isListView) 12.dp else 8.dp)
                                        ) {
                                            rowGames.forEach { game ->
                                                val showCoverPlaceholder = uiState.isCoverArtDisabled &&
                                                    !customCoverRepository.isCustomCoverPath(game.coverArtPath)
                                                Box(modifier = Modifier.weight(1f)) {
                                                    if (isListView) {
                                                        GameListCard(
                                                            focusModifier = if (game == rowGames.first()) Modifier.focusRequester(rowFocusRequester) else Modifier,
                                                            game = game,
                                                            showCoverArt = !showCoverPlaceholder,
                                                            onClick = { onGameClick(game) },
                                                            onLongClickStart = { onGameClick(game) },
                                                            onLongClickContinue = { onContinueGame(game) },
                                                            onLongClickLoadSave = { onLoadSaveClick(game) },
                                                            onLongClickManage = { onManageGameClick(game) },
                                                            onLongClickPlayTime = onOpenPlayTimeClick?.let { action -> { action(game) } },
                                                            onLongClickCreateShortcut = { onCreateShortcutClick(game) },
                                                            onLongClickCustomCover = {
                                                                gameAwaitingPickerLaunch = game
                                                            },
                                                            onLongClickRestoreCover = { restoreCustomCover(game) }
                                                        )
                                                    } else {
                                                        GameCard(
                                                            focusModifier = if (game == rowGames.first()) Modifier.focusRequester(rowFocusRequester) else Modifier,
                                                            game = game,
                                                            showCenteredTitlePlaceholder = showCoverPlaceholder,
                                                            onClick = { onGameClick(game) },
                                                            onLongClickStart = { onGameClick(game) },
                                                            onLongClickContinue = { onContinueGame(game) },
                                                            onLongClickLoadSave = { onLoadSaveClick(game) },
                                                            onLongClickManage = { onManageGameClick(game) },
                                                            onLongClickPlayTime = onOpenPlayTimeClick?.let { action -> { action(game) } },
                                                            onLongClickCreateShortcut = { onCreateShortcutClick(game) },
                                                            onLongClickCustomCover = {
                                                                gameAwaitingPickerLaunch = game
                                                            },
                                                            onLongClickRestoreCover = { restoreCustomCover(game) }
                                                        )
                                                    }
                                                }
                                            }
                                            repeat(sectionColumns - rowGames.size) {
                                                Spacer(modifier = Modifier.weight(1f))
                                            }
                                        }
                                    }
                                )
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
    // Only after a purchase was asked for here: the store also reports at every start.
    var proPurchaseAsked by remember { mutableStateOf(false) }
    val proPurchaseMessage = uiState.proPurchaseMessageResId?.let { stringResource(it) }
    LaunchedEffect(proPurchaseAsked, proPurchaseMessage) {
        val message = proPurchaseMessage?.takeIf { proPurchaseAsked } ?: return@LaunchedEffect
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        viewModel.clearProPurchaseMessage()
    }
    val canShowWelcomeDialog = !uiState.isBootstrapping &&
        !uiState.isLoading &&
        !uiState.isRefreshing
    if (showWelcomeSupportOptions && supportOffers.isNotEmpty()) {
        ProSupportOptionsDialog(
            offers = supportOffers,
            purchaseInProgress = uiState.isProPurchaseInProgress,
            onPurchase = { tier ->
                showWelcomeSupportOptions = false
                viewModel.dismissWelcomeDialog()
                (context as? Activity)?.let { activity ->
                    proPurchaseAsked = true
                    viewModel.purchasePro(activity, tier, "welcome")
                }
            },
            onDismiss = { showWelcomeSupportOptions = false }
        )
    }
    if (
        uiState.showWelcomeDialog &&
        canShowWelcomeDialog &&
        !isShelfView &&
        !showWelcomeSupportOptions
    ) {
        WelcomeProDialog(
            isProUnlocked = uiState.isProUnlocked,
            proPrice = uiState.proPrice,
            isProductLoading = uiState.isProProductLoading,
            isPurchaseInProgress = uiState.isProPurchaseInProgress,
            onDismiss = viewModel::dismissWelcomeDialog,
            onPurchase = {
                viewModel.dismissWelcomeDialog()
                (context as? Activity)?.let {
                    proPurchaseAsked = true
                    viewModel.purchasePro(it, source = "welcome")
                }
            },
            onShowSupportOptions = if (supportOffers.isNotEmpty()) {
                { showWelcomeSupportOptions = true }
            } else {
                null
            }
        )
    }
}

@Composable
private fun WelcomeProDialog(
    isProUnlocked: Boolean,
    proPrice: String?,
    isProductLoading: Boolean,
    isPurchaseInProgress: Boolean,
    onDismiss: () -> Unit,
    onPurchase: () -> Unit,
    onShowSupportOptions: (() -> Unit)?
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        showEyebrow = false,
        showIconContainer = false,
        icon = {
            Image(
                painter = painterResource(
                    if (isProUnlocked) R.drawable.ic_drawer_app_pro else R.drawable.ic_drawer_app
                ),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit
            )
        },
        title = { Text(text = stringResource(R.string.welcome_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = stringResource(R.string.welcome_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = when {
                        isProUnlocked -> stringResource(R.string.pro_status_active)
                        proPrice != null -> proPrice
                        isProductLoading -> stringResource(R.string.pro_price_loading)
                        else -> stringResource(R.string.pro_price_unavailable)
                    },
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                if (onShowSupportOptions != null) {
                    TextButton(
                        onClick = onShowSupportOptions,
                        enabled = !isPurchaseInProgress && !isProductLoading,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Star,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(text = stringResource(R.string.settings_pro_support_more))
                    }
                }
            }
        },
        confirmButton = {
            if (isProUnlocked) {
                Button(
                    shape = neonButtonShape(), onClick = onDismiss
                ) {
                    Text(text = stringResource(R.string.welcome_secondary))
                }
            } else {
                Button(
                    shape = neonButtonShape(), onClick = onPurchase,
                    enabled = !isPurchaseInProgress && !isProductLoading
                ) {
                    Text(
                        text = if (isPurchaseInProgress) {
                            stringResource(R.string.pro_purchase_busy)
                        } else {
                            stringResource(R.string.welcome_primary)
                        }
                    )
                }
            }
        },
        dismissButton = {
            if (!isProUnlocked) {
                TextButton(onClick = onDismiss) {
                    Text(text = stringResource(R.string.welcome_secondary))
                }
            }
        }
    )
}

@Composable
private fun HomeSectionDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier,
        thickness = 1.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f)
    )

}

@Composable
private fun HomePlatformHeader(platform: LibraryPlatform, count: Int) {
    val label = libraryPlatformLabelRes(platform)

    Column(
        modifier = Modifier.fillMaxWidth()
            .padding(top = 16.dp, bottom = 8.dp)
            .semantics(mergeDescendants = true) { heading() },
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(label),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = java.text.NumberFormat.getIntegerInstance().format(count),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        HomeSectionDivider()
    }
}

@Composable
private fun HomeHeader(
    gamesCount: Int,
    isWide: Boolean,
    isLandscape: Boolean,
    horizontalInset: androidx.compose.ui.unit.Dp,
    sectionTopSpacing: androidx.compose.ui.unit.Dp,
    isRefreshing: Boolean,
    refreshEnabled: Boolean,
    isShelfView: Boolean,
    standardViewMode: HomeLibraryViewMode,
    sortOption: HomeSortOption,
    onSortSelected: (HomeSortOption) -> Unit,
    onRefresh: () -> Unit,
    onToggleShelfMode: () -> Unit,
    onToggleLibraryViewMode: () -> Unit,
    onMenuClick: (() -> Unit)? = null
) {
    var showLibraryOptions by remember { mutableStateOf(false) }
    val screenDensity = LocalDensity.current
    val libraryMenuMaxHeight = with(screenDensity) {
        (LocalWindowInfo.current.containerSize.height.toDp() - 24.dp).coerceAtLeast(240.dp)
    }
    val libraryOptionsDescription = stringResource(R.string.home_library_options)
    val standardToggleIcon = when {
        isShelfView && standardViewMode == HomeLibraryViewMode.LIST -> Icons.Rounded.ViewAgenda
        isShelfView && standardViewMode == HomeLibraryViewMode.GRID -> Icons.Rounded.ViewModule
        standardViewMode == HomeLibraryViewMode.LIST -> Icons.Rounded.ViewModule
        else -> Icons.Rounded.ViewAgenda
    }
    val standardToggleDescription = when {
        isShelfView && standardViewMode == HomeLibraryViewMode.LIST -> stringResource(R.string.home_view_list)
        isShelfView && standardViewMode == HomeLibraryViewMode.GRID -> stringResource(R.string.home_view_grid)
        standardViewMode == HomeLibraryViewMode.LIST -> stringResource(R.string.home_view_grid)
        else -> stringResource(R.string.home_view_list)
    }

    HeaderSurface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = horizontalInset,
                end = horizontalInset,
                top = if (isLandscape) sectionTopSpacing else 2.dp,
                bottom = sectionTopSpacing
            ),
        shape = neonShape(24.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.62f)
        ),
        tonalElevation = 1.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = 10.dp + if (LocalNeonTheme.current) 8.dp else 0.dp,
                    end = 10.dp,
                    top = 8.dp,
                    bottom = 8.dp
                ),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!isWide && onMenuClick != null) {
                    val drawerInteractionSource = remember { MutableInteractionSource() }
                    Surface(
                        modifier = Modifier
                            .size(44.dp)
                            .clickable(
                                interactionSource = drawerInteractionSource,
                                indication = null,
                                onClick = rememberDebouncedClick(onClick = onMenuClick)
                            )
                            .gamepadFocusableCard(
                                shape = neonShape(14.dp),
                                interactionSource = drawerInteractionSource,
                                addFocusTarget = false
                            ),
                        shape = neonShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.54f),
                        border = BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.50f)
                        )
                    ) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Menu,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.shell_library),
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val count = stringResource(R.string.home_game_count, gamesCount)
                    val menuHint = stringResource(R.string.tv_hold_ok_options)
                    Text(
                        text = if (LocalTvUiEnvironment.current.enabled && gamesCount > 0) "$count  ·  $menuHint" else count,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Surface(
                shape = neonShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.38f),
                border = BorderStroke(
                    1.dp,
                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.50f)
                )
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box {
                        IconButton(
                            modifier = Modifier
                                .size(42.dp)
                                .semantics { contentDescription = libraryOptionsDescription },
                            onClick = { showLibraryOptions = true }
                        ) {
                            if (isRefreshing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(19.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Tune,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        DropdownMenu(
                            expanded = showLibraryOptions,
                            onDismissRequest = { showLibraryOptions = false },
                            modifier = Modifier
                                .widthIn(min = 248.dp, max = 310.dp)
                                .heightIn(max = libraryMenuMaxHeight)
                                .compensateDropdownMenuPadding(),
                            shape = neonShape(20.dp),
                            containerColor = MaterialTheme.colorScheme.surface,
                            tonalElevation = 0.dp,
                            shadowElevation = 12.dp,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                        ) {
                            Spacer(modifier = Modifier.height(8.dp))
                            GameContextMenuItem(
                                text = stringResource(R.string.home_refresh),
                                icon = Icons.Rounded.Refresh,
                                emphasized = true,
                                enabled = refreshEnabled,
                                onClick = { showLibraryOptions = false; onRefresh() }
                            )
                            GameContextMenuDivider()
                            HomeSortOption.entries.forEach { option ->
                                val label = when (option) {
                                    HomeSortOption.TITLE_ASC -> R.string.home_sort_title_asc
                                    HomeSortOption.TITLE_DESC -> R.string.home_sort_title_desc
                                    HomeSortOption.RECENT_DESC -> R.string.home_sort_recent_desc
                                    HomeSortOption.RECENT_ASC -> R.string.home_sort_recent_asc
                                    HomeSortOption.SIZE_DESC -> R.string.home_sort_size_desc
                                    HomeSortOption.SIZE_ASC -> R.string.home_sort_size_asc
                                    HomeSortOption.PLATFORM -> R.string.home_sort_platform
                                }
                                GameContextMenuItem(
                                    text = stringResource(label),
                                    icon = when (option) {
                                        HomeSortOption.TITLE_ASC,
                                        HomeSortOption.TITLE_DESC -> Icons.Rounded.SortByAlpha
                                        HomeSortOption.RECENT_DESC,
                                        HomeSortOption.RECENT_ASC -> Icons.Rounded.History
                                        HomeSortOption.SIZE_DESC,
                                        HomeSortOption.SIZE_ASC -> Icons.Rounded.Storage
                                        HomeSortOption.PLATFORM -> Icons.Rounded.Devices
                                    },
                                    selected = sortOption == option,
                                    onClick = { onSortSelected(option); showLibraryOptions = false }
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                        }
                    }
                    HomeHeaderActionDivider()
                    IconButton(
                        modifier = Modifier.size(42.dp),
                        onClick = onToggleShelfMode
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ViewCarousel,
                            contentDescription = if (isShelfView) {
                                stringResource(R.string.home_exit_shelf)
                            } else {
                                stringResource(R.string.home_view_shelf)
                            },
                            tint = if (isShelfView) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    HomeHeaderActionDivider()
                    IconButton(
                        modifier = Modifier.size(42.dp),
                        onClick = onToggleLibraryViewMode
                    ) {
                        Icon(
                            imageVector = standardToggleIcon,
                            contentDescription = standardToggleDescription,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

private val DropdownMenuVerticalPaddingCompensation = 8.dp

/**
 * Material's DropdownMenu applies its 8dp vertical padding outside the scroll viewport,
 * which leaves fixed empty strips at the top and bottom and clips the content early.
 * Expanding the measured height by that padding lets the internal scroll use the full
 * menu surface, so every item scrolls through completely without visible bands.
 */
private fun Modifier.compensateDropdownMenuPadding(): Modifier = layout { measurable, constraints ->
    val padding = DropdownMenuVerticalPaddingCompensation.roundToPx()
    val childMaxHeight = if (constraints.hasBoundedHeight) {
        constraints.maxHeight + padding * 2
    } else {
        Constraints.Infinity
    }
    val placeable = measurable.measure(
        constraints.copy(minHeight = 0, maxHeight = childMaxHeight)
    )
    val height = (placeable.height - padding * 2).coerceAtLeast(0)
    layout(placeable.width, height) {
        placeable.place(0, -padding)
    }
}

@Composable
private fun HomeHeaderActionDivider() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(20.dp)
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
    )
}

@Composable
private fun HomeSearchField(
    searchQuery: String,
    horizontalInset: androidx.compose.ui.unit.Dp,
    sectionBottomSpacing: androidx.compose.ui.unit.Dp,
    onSearchQueryChange: (String) -> Unit
) {
    OutlinedTextField(
        value = searchQuery,
        onValueChange = onSearchQueryChange,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalInset)
            .padding(top = 0.dp, bottom = sectionBottomSpacing)
            .skipGamepadTextFieldFocus(),
        placeholder = {
            Text(
                stringResource(R.string.home_search),
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
            )
        },
        leadingIcon = {
            Icon(
                imageVector = Icons.Rounded.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
            )
        },
        trailingIcon = {
            if (searchQuery.isNotBlank()) {
                IconButton(onClick = { onSearchQueryChange("") }) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.home_search_clear),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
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
                .clip(shape)
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.78f))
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
                contentDescription = stringResource(R.string.back),
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun LoadingState() {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            EmuCoreHLoadingAnimation(size = 80.dp)

        }
    }
}

@Composable
private fun EmptyState(
    gamesReady: Boolean,
    onFolderClick: () -> Unit,
    topInset: androidx.compose.ui.unit.Dp
) {
    val scrollState = rememberScrollState()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .fadingVerticalScroll(scrollState)
            .padding(
                top = topInset,
                start = ScreenHorizontalPadding,
                end = ScreenHorizontalPadding,
                bottom = 24.dp
            ),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(100.dp)
                    .clip(neonShape(28.dp))
                    // The theme's own accent, not a fixed blue-to-violet blend.
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.SportsEsports,
                    contentDescription = null,
                    modifier = Modifier.size(48.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = stringResource(R.string.home_empty_title),
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.home_empty_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Tonal buttons follow the theme's main accent; its secondary colour is often unrelated.
                val setupButtonColors = androidx.compose.material3.ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
                FilledTonalButton(
                    shape = neonButtonShape(),
                    colors = setupButtonColors,
                    onClick = onFolderClick,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.settings_game_path))
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            StatusCard(
                icon = Icons.Rounded.FolderOpen,
                title = stringResource(R.string.settings_game_path),
                isReady = gamesReady,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun StatusCard(
    icon: ImageVector,
    title: String,
    isReady: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = neonShape(18.dp),
        color = if (isReady) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f)
        } else {
            MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f)
        },
        tonalElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(neonShape(10.dp))
                    .background(
                        if (isReady) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                        else MaterialTheme.colorScheme.error.copy(alpha = 0.15f)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (isReady) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = if (isReady) stringResource(R.string.home_status_ready)
                    else stringResource(R.string.home_status_missing),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isReady) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

/** [libraryEmpty]: the folders have no games at all, as opposed to a search or filter without a match. */
@Composable
private fun NoGamesState(libraryEmpty: Boolean, onFolderClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(400.dp)
            .padding(ScreenHorizontalPadding),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(
                imageVector = if (libraryEmpty) Icons.Rounded.SportsEsports else Icons.Rounded.Search,
                contentDescription = null,
                modifier = Modifier.size(56.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f)
            )
            Text(
                text = stringResource(if (libraryEmpty) R.string.home_empty_title else R.string.home_empty_search_title),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(
                    if (libraryEmpty) R.string.home_no_games_body else R.string.home_empty_search_subtitle
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            if (libraryEmpty) {
                FilledTonalButton(
                    shape = neonButtonShape(),
                    colors = androidx.compose.material3.ButtonDefaults.filledTonalButtonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    ),
                    onClick = onFolderClick
                ) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(stringResource(R.string.home_no_games_choose))
                }
            }
        }
    }
}

@Composable
private fun RecentGameCard(
    modifier: Modifier = Modifier,
    focusModifier: Modifier = Modifier,
    game: GameItem,
    showCenteredTitlePlaceholder: Boolean,
    onClick: () -> Unit,
    onLongClickStart: () -> Unit,
    onLongClickContinue: () -> Unit,
    onLongClickLoadSave: () -> Unit,
    onLongClickManage: () -> Unit,
    onLongClickPlayTime: (() -> Unit)? = null,
    onLongClickCreateShortcut: () -> Unit,
    onLongClickCustomCover: () -> Unit,
    onLongClickRestoreCover: () -> Unit,
    compact: Boolean,
    coverScale: Float
) {
    val debouncedClick = rememberDebouncedClick(onClick = onClick)
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(if (isPressed) 0.95f else 1f, tween(100))
    var showMenu by remember { mutableStateOf(false) }
    val is3dCover = isGenerated3dCover(game.coverArtPath)
    val coverShape = if (is3dCover || !showCenteredTitlePlaceholder) {
        RectangleShape
    } else {
        neonShape(16.dp)
    }
    val resolvedCoverAspectRatio = libraryCoverAspectRatio(game.platform, GameCoverAspectRatio)

    Box(
        modifier = modifier
            .width((if (compact) 98.dp else 108.dp) * coverScale * resolvedCoverAspectRatio)
    ) {
        Surface(
            modifier = focusModifier
                .fillMaxWidth()
                .graphicsLayer(scaleX = scale, scaleY = scale)
                .combinedClickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = debouncedClick,
                    onLongClick = { showMenu = true }
                )
                .gamepadFocusableCard(
                    showIdleBorder = !is3dCover,
                    shape = coverShape,
                    interactionSource = interactionSource,
                    addFocusTarget = false
                ),
            shape = coverShape,
            color = if (is3dCover) Color.Transparent else MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp
        ) {
            Box(
                modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(resolvedCoverAspectRatio)
                        .background(if (is3dCover) Color.Transparent else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                ) {
                    if (showCenteredTitlePlaceholder) {
                        GridCoverPlaceholder(
                            modifier = Modifier.fillMaxSize(),
                            title = game.title,
                            titleMaxLines = if (compact) 3 else 4,
                            contentScale = ContentScale.Fit
                        )
                    } else {
                        LibraryCoverArt(
                            coverPath = game.coverArtPath,
                            fallbackTitle = game.title,
                            platform = game.platform,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    GameDiscCountBadge(
                        game = game,
                        modifier = Modifier.align(Alignment.BottomStart).padding(6.dp)
                    )
                }
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 8.dp, bottom = 8.dp)
        ) {
            GameCardContextMenu(
                game = game,
                expanded = showMenu,
                offset = DpOffset(x = 0.dp, y = 10.dp),
                onDismiss = { showMenu = false },
                onStart = {
                    showMenu = false
                    onLongClickStart()
                },
                onContinue = {
                    showMenu = false
                    onLongClickContinue()
                },
                onLoadSave = {
                    showMenu = false
                    onLongClickLoadSave()
                },
                onManage = {
                    showMenu = false
                    onLongClickManage()
                },
                onOpenPlayTime = onLongClickPlayTime?.let { action ->
                    { showMenu = false; action() }
                },
                onCreateShortcut = {
                    showMenu = false
                    onLongClickCreateShortcut()
                },
                onCustomCover = {
                    showMenu = false
                    onLongClickCustomCover()
                },
                onRestoreCover = {
                    showMenu = false
                    onLongClickRestoreCover()
                }
            )
        }
    }
}

@Composable
private fun GameCard(
    modifier: Modifier = Modifier,
    focusModifier: Modifier = Modifier,
    game: GameItem,
    showCenteredTitlePlaceholder: Boolean,
    onClick: () -> Unit,
    onLongClickStart: () -> Unit,
    onLongClickContinue: () -> Unit,
    onLongClickLoadSave: () -> Unit,
    onLongClickManage: () -> Unit,
    onLongClickPlayTime: (() -> Unit)? = null,
    onLongClickCreateShortcut: () -> Unit,
    onLongClickCustomCover: () -> Unit,
    onLongClickRestoreCover: () -> Unit
) {
    val debouncedClick = rememberDebouncedClick(onClick = onClick)
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(if (isPressed) 0.96f else 1f, tween(100))
    var showMenu by remember { mutableStateOf(false) }
    val is3dCover = isGenerated3dCover(game.coverArtPath)
    val coverShape = if (is3dCover || !showCenteredTitlePlaceholder) {
        RectangleShape
    } else {
        neonShape(16.dp)
    }
    val resolvedCoverAspectRatio = libraryCoverAspectRatio(game.platform, GameCoverAspectRatio)
    val isLightTheme = MaterialTheme.colorScheme.background.luminance() > 0.5f
    val gridCardBorder = if (isLightTheme) {
        BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.34f))
    } else {
        null
    }

    Box(modifier = modifier.fillMaxWidth()) {
        Surface(
        modifier = focusModifier
            .fillMaxWidth()
            .graphicsLayer(scaleX = scale, scaleY = scale)
            .animateContentSize()
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = debouncedClick,
                onLongClick = { showMenu = true }
            )
            .gamepadFocusableCard(
                showIdleBorder = !is3dCover,
                shape = coverShape,
                interactionSource = interactionSource,
                addFocusTarget = false
            ),
        shape = coverShape,
        color = if (is3dCover) Color.Transparent else MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp,
        border = if (is3dCover) null else gridCardBorder
    ) {
        Box(
            modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(resolvedCoverAspectRatio)
                    .background(if (is3dCover) Color.Transparent else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
            ) {
                if (showCenteredTitlePlaceholder) {
                    GridCoverPlaceholder(
                        modifier = Modifier.fillMaxSize(),
                        title = game.title,
                        titleMaxLines = 4,
                        contentScale = ContentScale.Fit
                    )
                } else {
                    LibraryCoverArt(
                        coverPath = game.coverArtPath,
                        fallbackTitle = game.title,
                            platform = game.platform,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                GameDiscCountBadge(
                    game = game,
                    modifier = Modifier.align(Alignment.BottomStart).padding(6.dp)
                )
            }
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 8.dp, bottom = 8.dp)
        ) {
            GameCardContextMenu(
                game = game,
                expanded = showMenu,
                offset = DpOffset(x = 0.dp, y = 10.dp),
                onDismiss = { showMenu = false },
                onStart = {
                    showMenu = false
                    onLongClickStart()
                },
                onContinue = {
                    showMenu = false
                    onLongClickContinue()
                },
                onLoadSave = {
                    showMenu = false
                    onLongClickLoadSave()
                },
                onManage = {
                    showMenu = false
                    onLongClickManage()
                },
                onOpenPlayTime = onLongClickPlayTime?.let { action ->
                    { showMenu = false; action() }
                },
                onCreateShortcut = {
                    showMenu = false
                    onLongClickCreateShortcut()
                },
                onCustomCover = {
                    showMenu = false
                    onLongClickCustomCover()
                },
                onRestoreCover = {
                    showMenu = false
                    onLongClickRestoreCover()
                }
            )
        }
    }
}

@Composable
private fun GameListCard(
    modifier: Modifier = Modifier,
    focusModifier: Modifier = Modifier,
    game: GameItem,
    showCoverArt: Boolean,
    onClick: () -> Unit,
    onLongClickStart: () -> Unit,
    onLongClickContinue: () -> Unit,
    onLongClickLoadSave: () -> Unit,
    onLongClickManage: () -> Unit,
    onLongClickPlayTime: (() -> Unit)? = null,
    onLongClickCreateShortcut: () -> Unit,
    onLongClickCustomCover: () -> Unit,
    onLongClickRestoreCover: () -> Unit
) {
    val debouncedClick = rememberDebouncedClick(onClick = onClick)
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(if (isPressed) 0.985f else 1f, tween(100))
    var showMenu by remember { mutableStateOf(false) }
    val is3dCover = isGenerated3dCover(game.coverArtPath)

    Box(modifier = modifier.fillMaxWidth()) {
        Surface(
        modifier = focusModifier
            .fillMaxWidth()
            .graphicsLayer(scaleX = scale, scaleY = scale)
            .animateContentSize()
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = debouncedClick,
                onLongClick = { showMenu = true }
            )
            .gamepadFocusableCard(
                shape = neonShape(16.dp),
                interactionSource = interactionSource,
                addFocusTarget = false
            ),
        shape = neonShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        shadowElevation = 0.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            if (showCoverArt) {
                val listCoverShape = if (is3dCover || !game.coverArtPath.isNullOrBlank()) {
                    RectangleShape
                } else {
                    neonShape(10.dp)
                }
                Box(
                    modifier = Modifier
                        .width(80.dp)
                        .aspectRatio(GameCoverAspectRatio)
                        .clip(listCoverShape)
                        .background(if (is3dCover) Color.Transparent else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                ) {
                    LibraryCoverArt(
                        coverPath = game.coverArtPath,
                        fallbackTitle = game.title,
                            platform = game.platform,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 78.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = game.title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.fillMaxWidth(),
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 2
                )
                SerialLabel(game = game)
                Text(
                    text = game.fileName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.weight(1f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GameDiscCountBadge(game = game)
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = formatCompactFileSize(game.discSize ?: game.fileSize),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 8.dp, bottom = 8.dp)
        ) {
            GameCardContextMenu(
                game = game,
                expanded = showMenu,
                offset = DpOffset.Zero,
                onDismiss = { showMenu = false },
                onStart = {
                    showMenu = false
                    onLongClickStart()
                },
                onContinue = {
                    showMenu = false
                    onLongClickContinue()
                },
                onLoadSave = {
                    showMenu = false
                    onLongClickLoadSave()
                },
                onManage = {
                    showMenu = false
                    onLongClickManage()
                },
                onOpenPlayTime = onLongClickPlayTime?.let { action ->
                    { showMenu = false; action() }
                },
                onCreateShortcut = {
                    showMenu = false
                    onLongClickCreateShortcut()
                },
                onCustomCover = {
                    showMenu = false
                    onLongClickCustomCover()
                },
                onRestoreCover = {
                    showMenu = false
                    onLongClickRestoreCover()
                }
            )
        }
    }
}

@Composable
internal fun GridCoverPlaceholder(
    modifier: Modifier = Modifier,
    title: String? = null,
    titleMaxLines: Int = 3,
    contentScale: ContentScale = ContentScale.Crop
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        CoverPlaceholderArt(
            modifier = Modifier.fillMaxSize(),
            contentScale = contentScale
        )

        if (!title.isNullOrBlank()) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = titleMaxLines,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
            )
        }
    }
}

@Composable
internal fun CoverPlaceholderArt(
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop
) {
    Image(
        painter = painterResource(R.drawable.game_cover_placeholder_bg),
        contentDescription = null,
        modifier = modifier,
        contentScale = contentScale,
        alpha = 0.98f
    )
}

@Composable
internal fun GameCardContextMenu(
    game: GameItem,
    expanded: Boolean,
    offset: DpOffset,
    onDismiss: () -> Unit,
    onStart: () -> Unit,
    onContinue: () -> Unit,
    onLoadSave: () -> Unit,
    onManage: () -> Unit,
    onCreateShortcut: () -> Unit,
    onCustomCover: () -> Unit,
    onRestoreCover: () -> Unit,
    onOpenPlayTime: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val customCovers = remember(context) { CustomGameCoverRepository(context) }
    val hasCustomCover = remember(game.coverArtPath, customCovers) {
        customCovers.isCustomCoverPath(game.coverArtPath)
    }
    val screenDensity = LocalDensity.current
    val contextMenuMaxHeight = with(screenDensity) {
        (LocalWindowInfo.current.containerSize.height.toDp() - 24.dp).coerceAtLeast(240.dp)
    }
    DropdownMenu(
        expanded = expanded,
        offset = offset,
        onDismissRequest = onDismiss,
        modifier = Modifier
            .widthIn(min = 248.dp, max = 310.dp)
            .heightIn(max = contextMenuMaxHeight)
            .compensateDropdownMenuPadding(),
        shape = neonShape(20.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        shadowElevation = 12.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
    ) {
        Spacer(modifier = Modifier.height(8.dp))
        GameContextMenuItem(
            text = stringResource(R.string.home_game_menu_start),
            icon = Icons.Rounded.PlayArrow,
            emphasized = true,
            onClick = onStart
        )
        GameContextMenuItem(
            text = stringResource(R.string.home_game_menu_continue),
            icon = Icons.Rounded.Restore,
            onClick = onContinue
        )
        GameContextMenuItem(
            text = stringResource(R.string.home_game_menu_load_save),
            icon = Icons.Rounded.Save,
            onClick = onLoadSave
        )
        GameContextMenuDivider()
        GameContextMenuItem(
            text = stringResource(R.string.home_game_menu_manager),
            icon = Icons.Rounded.Tune,
            onClick = onManage
        )
        if (onOpenPlayTime != null) GameContextMenuItem(
            text = stringResource(R.string.play_time_open_for_game),
            icon = Icons.Rounded.Timer,
            onClick = onOpenPlayTime
        )
        GameContextMenuDivider()
        // The home screen of a TV may have no place for shortcuts.
        val shortcuts = !LocalTvUiEnvironment.current.enabled ||
            remember(context) { ShortcutManagerCompat.isRequestPinShortcutSupported(context) }
        if (shortcuts) GameContextMenuItem(
            text = stringResource(R.string.home_game_menu_shortcut),
            icon = Icons.Rounded.Link,
            onClick = onCreateShortcut
        )
        GameContextMenuItem(
            text = stringResource(R.string.home_game_menu_custom_cover),
            icon = Icons.Rounded.Image,
            onClick = onCustomCover
        )
        if (hasCustomCover) GameContextMenuItem(
            text = stringResource(R.string.home_game_menu_restore_cover),
            icon = Icons.Rounded.Restore,
            onClick = onRestoreCover
        )
        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun GameContextMenuItem(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
    emphasized: Boolean = false,
    enabled: Boolean = true,
    selected: Boolean = false
) {
    val contentAlpha = if (enabled) 1f else 0.38f
    DropdownMenuItem(
        text = {
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = if (emphasized) FontWeight.SemiBold else FontWeight.Medium
                ),
                color = (
                    if (emphasized) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                ).copy(alpha = contentAlpha),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        onClick = onClick,
        enabled = enabled,
        leadingIcon = {
            val iconBoxColor = if (emphasized) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.68f)
            }
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(neonShape(11.dp))
                    .background(iconBoxColor.copy(alpha = iconBoxColor.alpha * contentAlpha)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(19.dp),
                    tint = (
                        if (emphasized) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    ).copy(alpha = contentAlpha)
                )
            }
        },
        trailingIcon = if (selected) {
            {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
        } else {
            null
        },
        contentPadding = PaddingValues(horizontal = 12.dp)
    )
}

@Composable
private fun GameContextMenuDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp),
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.62f)
    )
}

@Composable
private fun SerialLabel(
    game: GameItem,
    modifier: Modifier = Modifier
) {
    val serial = game.serial?.takeIf { it.isNotBlank() } ?: return
    Text(
        modifier = modifier,
        text = serial,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}
internal fun formatCompactFileSize(bytes: Long): String {
    return when {
        bytes >= 1_073_741_824L -> String.format(Locale.US, "%.2f GB", bytes / 1_073_741_824.0)
        bytes >= 1_048_576L -> String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)
        bytes >= 1024L -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
        else -> "$bytes B"
    }
}

private fun libraryPlatformLabelRes(platform: LibraryPlatform): Int = when (platform) {
        LibraryPlatform.DREAMCAST -> R.string.home_platform_dreamcast
        LibraryPlatform.NAOMI -> R.string.home_platform_naomi
        LibraryPlatform.NAOMI_2 -> R.string.home_platform_naomi_2
        LibraryPlatform.ATOMISWAVE -> R.string.home_platform_atomiswave
        LibraryPlatform.MODEL_3 -> R.string.home_platform_model_3
        LibraryPlatform.SYSTEM_SP -> R.string.home_platform_system_sp
        LibraryPlatform.GENESIS -> R.string.home_platform_genesis
        LibraryPlatform.SATURN -> R.string.home_platform_saturn
        LibraryPlatform.SEGA_CD -> R.string.home_platform_sega_cd
        LibraryPlatform.SEGA_32X -> R.string.home_platform_sega_32x
        LibraryPlatform.MASTER_SYSTEM -> R.string.home_platform_master_system
        LibraryPlatform.GAME_GEAR -> R.string.home_platform_game_gear
        LibraryPlatform.SG_1000 -> R.string.home_platform_sg_1000
        LibraryPlatform.ARCADE -> R.string.home_platform_arcade
    }
