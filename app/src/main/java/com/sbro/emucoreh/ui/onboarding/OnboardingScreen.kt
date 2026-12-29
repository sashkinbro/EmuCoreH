// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.ui.onboarding

import androidx.compose.runtime.saveable.rememberSaveable
import com.sbro.emucoreh.ui.common.safeLaunch
import com.sbro.emucoreh.ui.common.showNoDocumentPickerMessage
import android.annotation.SuppressLint
import android.app.Activity
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Star
import com.sbro.emucoreh.ui.theme.style.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import com.sbro.emucoreh.ui.theme.style.IconButton
import androidx.compose.material3.MaterialTheme
import com.sbro.emucoreh.ui.theme.style.OutlinedButton
import com.sbro.emucoreh.ui.theme.style.Surface
import androidx.compose.material3.Text
import com.sbro.emucoreh.ui.theme.style.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sbro.emucoreh.R
import com.sbro.emucoreh.core.DocumentPathResolver
import com.sbro.emucoreh.core.EmulatorStorage
import com.sbro.emucoreh.core.LocalTvUiEnvironment
import com.sbro.emucoreh.core.TvUiMetrics

import com.sbro.emucoreh.ui.common.EmulatorDataLocationDialog
import com.sbro.emucoreh.ui.common.GamepadFocusHighlightMode
import com.sbro.emucoreh.ui.common.TvStoragePickerHost
import com.sbro.emucoreh.ui.common.TvStorageRequest
import com.sbro.emucoreh.ui.common.gamepadFocusableCard
import com.sbro.emucoreh.ui.common.ProSupportOptionsDialog
import com.sbro.emucoreh.core.availableProSupportOffers
import com.sbro.emucoreh.ui.common.navigationBarsHorizontalPaddingValues
import com.sbro.emucoreh.ui.common.appScreenTopPadding
import com.sbro.emucoreh.ui.common.rememberDebouncedClick
import com.sbro.emucoreh.ui.common.fadingVerticalScroll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds
import com.sbro.emucoreh.ui.theme.neon.neonButtonShape
import com.sbro.emucoreh.ui.theme.neon.neonShape
import com.sbro.emucoreh.core.motionPageFling
import com.sbro.emucoreh.core.AppMotion
import com.sbro.emucoreh.ui.theme.style.CircularProgressIndicator

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@SuppressLint("ConfigurationScreenWidthHeight")
@Composable
fun OnboardingScreen(
    onComplete: () -> Unit,
    viewModel: OnboardingViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val tvUiEnabled = LocalTvUiEnvironment.current.enabled
    // Phones get the compact Pro page so the buy button is on screen without scrolling; tablets keep the full one.
    val tabletLayout = LocalConfiguration.current.smallestScreenWidthDp >= 600

    val isLandscape = configuration.screenWidthDp > configuration.screenHeightDp && configuration.screenWidthDp >= 600
    var isCompleting by remember { mutableStateOf(false) }
    var showEmulatorDataLocationDialog by remember { mutableStateOf(false) }
    var showProSupportOptions by remember { mutableStateOf(false) }
    val supportOffers = if (uiState.isProUnlocked && !uiState.isProPurchaseStatusVerified) {
        emptyList()
    } else {
        availableProSupportOffers(
            offers = uiState.proProducts,
            ownedProductIds = uiState.ownedProProductIds
        )
    }
    LaunchedEffect(showProSupportOptions, supportOffers) {
        if (showProSupportOptions && supportOffers.isEmpty()) {
            showProSupportOptions = false
        }
    }
    val scope = rememberCoroutineScope()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val horizontalSystemBarPadding = navigationBarsHorizontalPaddingValues()
    val density = LocalDensity.current
    var navigationHeightPx by remember(isLandscape) { mutableStateOf(0) }
    val navigationReservedHeight = if (navigationHeightPx > 0) {
        with(density) { navigationHeightPx.toDp() }
    } else (if (isLandscape) 106.dp else 160.dp) + bottomInset
    val tvSafeHorizontal = if (tvUiEnabled) {
        TvUiMetrics.safeHorizontalDp(configuration.screenWidthDp).dp
    } else {
        0.dp
    }
    val tvSafeVertical = if (tvUiEnabled) {
        TvUiMetrics.safeVerticalDp(configuration.screenHeightDp).dp
    } else {
        0.dp
    }
    val landscapeSetupScrollState = rememberScrollState()
    val landscapeContentScrollState = rememberScrollState()
    val landscapeSetupScrollProgress by remember(landscapeSetupScrollState) {
        derivedStateOf {
            if (landscapeSetupScrollState.maxValue > 0) {
                landscapeSetupScrollState.value.toFloat() / landscapeSetupScrollState.maxValue.toFloat()
            } else {
                0f
            }
        }
    }

    val pagerState = rememberPagerState(pageCount = { uiState.totalPages })
    val pageContentFocusRequesters = remember(uiState.totalPages) {
        List(uiState.totalPages) { FocusRequester() }
    }

    LaunchedEffect(pagerState.currentPage) {
        if (pagerState.currentPage != uiState.currentPage) {
            viewModel.setCurrentPage(pagerState.currentPage)
        }
        if (!isLandscape) return@LaunchedEffect
        landscapeContentScrollState.scrollTo(0)
    }

    LaunchedEffect(uiState.currentPage) {
        if (pagerState.currentPage != uiState.currentPage) {
            pagerState.animateScrollToPage(uiState.currentPage)
        }
    }

    val gamePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        uri?.let(viewModel::setGamePath)
    }
    var tvStorageRequest by remember { mutableStateOf<TvStorageRequest?>(null) }
    TvStoragePickerHost(
        request = tvStorageRequest,
        onDismiss = { tvStorageRequest = null },
        onBiosSelected = viewModel::setBiosPath,
        onGameFolderSelected = viewModel::setGamePath
    )
    val launchGamePicker = rememberDebouncedClick(
        onClick = {
            if (tvUiEnabled) tvStorageRequest = TvStorageRequest.GAME_FOLDER
            else gamePicker.safeLaunch(null) { context.showNoDocumentPickerMessage() }
        }
    )
    val biosPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        uri?.let(viewModel::setBiosPath)
    }
    val launchBiosPicker = rememberDebouncedClick(
        onClick = {
            if (tvUiEnabled) tvStorageRequest = TvStorageRequest.BIOS_FOLDER
            else biosPicker.safeLaunch(null) { context.showNoDocumentPickerMessage() }
        }
    )
    val openEmulatorDataLocationDialog = rememberDebouncedClick(
        onClick = {
            viewModel.refreshEmulatorDataLocations()
            showEmulatorDataLocationDialog = true
        }
    )

    if (showEmulatorDataLocationDialog) {
        EmulatorDataLocationDialog(
            selectedLocation = EmulatorStorage.selectedStandardLocation(
                uiState.emulatorDataPath,
                uiState.sdCardDataPath
            ),
            sdCardAvailable = uiState.sdCardDataPath != null,
            onSelect = { location ->
                showEmulatorDataLocationDialog = false
                viewModel.setEmulatorDataLocation(location)
            },
            onDismiss = { showEmulatorDataLocationDialog = false }
        )
    }


    val proPurchaseMessage = uiState.proPurchaseMessageResId?.let { stringResource(it) }
    LaunchedEffect(proPurchaseMessage) {
        val message = proPurchaseMessage ?: return@LaunchedEffect
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        viewModel.clearProPurchaseMessage()
    }
    if (showProSupportOptions && supportOffers.isNotEmpty()) {
        ProSupportOptionsDialog(
            offers = supportOffers,
            purchaseInProgress = uiState.isProPurchaseInProgress,
            onPurchase = { tier ->
                showProSupportOptions = false
                (context as? Activity)?.let { activity ->
                    viewModel.purchasePro(activity, tier, "onboarding")
                }
            },
            onDismiss = { showProSupportOptions = false }
        )
    }


    val continueClick = rememberDebouncedClick(
        onClick = {
            if (isCompleting || !uiState.canContinue) return@rememberDebouncedClick
            isCompleting = true
            scope.launch {
                delay(280.milliseconds * AppMotion.scaleFactor.toDouble())
                viewModel.completeOnboarding(onComplete)
            }
        }
    )

    val goToPage: (Int) -> Unit = { page ->
        val targetPage = page.coerceIn(0, uiState.totalPages - 1)
        scope.launch {
            pagerState.animateScrollToPage(targetPage)
            viewModel.setCurrentPage(targetPage)
        }
    }

    val nextClick = {
        goToPage(pagerState.currentPage + 1)
    }

    val previousClick = {
        goToPage(pagerState.currentPage - 1)
    }

    val contentAlpha by animateFloatAsState(
        targetValue = if (isCompleting) 0.34f else 1f,
        animationSpec = tween(durationMillis = 280),
        label = "onboarding-content-alpha"
    )
    val contentOffset by animateFloatAsState(
        targetValue = if (isCompleting) -32f else 0f,
        animationSpec = tween(durationMillis = 320),
        label = "onboarding-content-offset"
    )
    val backgroundMotion = rememberInfiniteTransition(label = "onboarding-background-motion")
    val orbOneOffsetX by backgroundMotion.animateFloat(
        initialValue = -18f,
        targetValue = 42f,
        animationSpec = infiniteRepeatable(
            animation = tween(AppMotion.loopMillis(5200)),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orb-one-offset-x"
    )
    val orbOneOffsetY by backgroundMotion.animateFloat(
        initialValue = -12f,
        targetValue = 34f,
        animationSpec = infiniteRepeatable(
            animation = tween(AppMotion.loopMillis(6100)),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orb-one-offset-y"
    )
    val orbTwoOffsetX by backgroundMotion.animateFloat(
        initialValue = 20f,
        targetValue = -56f,
        animationSpec = infiniteRepeatable(
            animation = tween(AppMotion.loopMillis(6800)),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orb-two-offset-x"
    )
    val orbTwoOffsetY by backgroundMotion.animateFloat(
        initialValue = 0f,
        targetValue = 58f,
        animationSpec = infiniteRepeatable(
            animation = tween(AppMotion.loopMillis(5600)),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orb-two-offset-y"
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                        MaterialTheme.colorScheme.background,
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                    )
                )
            )
    ) {
        Box(
            modifier = Modifier
                .padding(start = 28.dp, top = appScreenTopPadding())
                .size(180.dp)
                .graphicsLayer {
                    translationX = orbOneOffsetX
                    translationY = orbOneOffsetY
                }
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
        )
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 96.dp + appScreenTopPadding(), end = 20.dp)
                .size(140.dp)
                .graphicsLayer {
                    translationX = orbTwoOffsetX
                    translationY = orbTwoOffsetY
                }
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.1f))
        )

        if (tvUiEnabled) {
            TvOnboarding(
                uiState = uiState,
                actions = TvOnboardingActions(
                    onPage = viewModel::setCurrentPage,
                    onFinish = continueClick,
                    onBuyPro = { (context as? Activity)?.let { viewModel.purchasePro(it) } },
                    onSupport = { showProSupportOptions = true }.takeIf { supportOffers.isNotEmpty() },
                    onBios = launchBiosPicker,
                    onRemoveBios = viewModel::removeBiosPath,
                    onGames = launchGamePicker,
                    onRemoveGames = viewModel::removeGamePath,
                    onDataLocation = openEmulatorDataLocationDialog
                ),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = tvSafeHorizontal, vertical = tvSafeVertical)
                    .graphicsLayer {
                        alpha = contentAlpha
                        translationY = contentOffset
                    }
            )
        } else if (isLandscape) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontalSystemBarPadding)
                    .padding(horizontal = tvSafeHorizontal, vertical = tvSafeVertical)
                    .graphicsLayer {
                        alpha = contentAlpha
                        translationY = contentOffset
                    }
            ) {
                HorizontalPager(
                    state = pagerState,
                    flingBehavior = motionPageFling(pagerState),
                    modifier = Modifier.fillMaxSize()
                ) { page ->
                    Row(
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(24.dp)
                    ) {
                        val landscapeScene = when (page) {
                            0 -> OnboardingScene.Screens
                            1 -> OnboardingScene.Lanes
                            2 -> OnboardingScene.Shelf
                            3 -> OnboardingScene.Pro
                            else -> null
                        }
                        if (landscapeScene != null) {
                            // Every animated page shows its picture at the same size and spot: centred on the screen.
                            // Pages whose right column holds cards put their title in the band under the picture.
                            OnboardingLandscapePicture(
                                scene = landscapeScene,
                                title = if (page == 3) stringResource(R.string.onboarding_pro_title) else null,
                                modifier = Modifier
                                    .weight(1.25f)
                                    .fillMaxSize()
                                    .displayCutoutPadding()
                                    .padding(start = 24.dp)
                            )
                        } else {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize()
                                .fadingVerticalScroll(rememberScrollState())
                                .statusBarsPadding()
                                .displayCutoutPadding()
                                // Same bottom reserve as the right column, so the hero and the text beside it share a centre line.
                                .padding(start = 24.dp, bottom = navigationReservedHeight),
                            contentAlignment = Alignment.Center
                        ) {
                            OnboardingHeroSetup(
                                showSubtitle = false,
                                modifier = Modifier.padding(bottom = 8.dp)
                            )
                        }
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize()
                                .padding(bottom = navigationReservedHeight),
                            contentAlignment = Alignment.Center
                        ) {
                            if (page < 3) {
                                val subtitleRes = when (page) {
                                    0 -> R.string.onboarding_page_1_subtitle
                                    1 -> R.string.onboarding_page_2_subtitle
                                    2 -> R.string.onboarding_page_3_subtitle
                                    else -> R.string.onboarding_page_4_subtitle
                                }
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .fadingVerticalScroll(landscapeContentScrollState, edgeAlpha = 0f)
                                        .statusBarsPadding(),
                                    verticalArrangement = Arrangement.Center,
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    OnboardingLandscapeText(
                                        title = stringResource(when (page) { 0 -> R.string.onboarding_page_1_title; 1 -> R.string.onboarding_page_2_title; else -> R.string.onboarding_page_3_title }),
                                        text = stringResource(subtitleRes)
                                    )
                                }
                            } else if (page == 3) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .fadingVerticalScroll(landscapeContentScrollState, edgeAlpha = 0f)
                                        .statusBarsPadding(),
                                    verticalArrangement = Arrangement.Center,
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    OnboardingProContent(
                                        compact = !tabletLayout,
                                        isProUnlocked = uiState.isProUnlocked,
                                        proPrice = uiState.proPrice,
                                        isProductLoading = uiState.isProProductLoading,
                                        isPurchaseInProgress = uiState.isProPurchaseInProgress,
                                        onPurchase = { (context as? Activity)?.let { viewModel.purchasePro(it, source = "onboarding") } },
                                        onShowSupportOptions = if (supportOffers.isNotEmpty()) {
                                            { showProSupportOptions = true }
                                        } else {
                                            null
                                        },
                                        requestInitialFocus = tvUiEnabled && pagerState.currentPage == page,
                                        contentFocusRequester = pageContentFocusRequesters[page],
                                        modifier = Modifier
                                            .padding(horizontal = 24.dp)
                                            .padding(vertical = 24.dp)
                                    )
                                }
                            } else if (page == 4) {
                                Box(modifier = Modifier.fillMaxSize()) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .fadingVerticalScroll(landscapeSetupScrollState, edgeAlpha = 0f)
                                            .testTag("onboarding_setup_scroll"),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Top
                                    ) {
                                        Spacer(modifier = Modifier.statusBarsPadding().height(24.dp))

                                        OnboardingSetupContent(
                                            gamePath = uiState.gamePath,
                                            gamePaths = uiState.gamePaths,
                                            emulatorDataPath = uiState.emulatorDataPath,
                                            sdCardDataPath = uiState.sdCardDataPath,
                                            gameFolderReady = uiState.gameFolderReady,
                                            gamesFound = uiState.gamesFound,
                                            biosPath = uiState.biosPath,
                                            biosPaths = uiState.biosPaths,
                                            biosValid = uiState.biosValid,
                                            launchGamePicker = launchGamePicker,
                                            launchBiosPicker = launchBiosPicker,
                                            onRemoveGamePath = viewModel::removeGamePath,
                                            onRemoveBiosPath = viewModel::removeBiosPath,
                                            openEmulatorDataLocationDialog = openEmulatorDataLocationDialog,
                                            endInset = 0.dp,
                                            bottomInset = 0.dp,
                                            reserveScrollHintSpace = true,
                                            requestInitialFocus = tvUiEnabled && pagerState.currentPage == page,
                                            contentFocusRequester = pageContentFocusRequesters[page],
                                            modifier = if (tvUiEnabled) {
                                                Modifier.padding(start = 8.dp, end = 20.dp)
                                            } else {
                                                Modifier.padding(horizontal = 32.dp)
                                            }
                                        )

                                        Spacer(modifier = Modifier.height(24.dp))
                                    }

                                    OnboardingSetupScrollHint(
                                        visible = landscapeSetupScrollState.canScrollForward,
                                        scrollProgress = landscapeSetupScrollProgress,
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .statusBarsPadding()
                                            .padding(start = 32.dp, top = 80.dp)
                                            .width(36.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .onSizeChanged { navigationHeightPx = it.height }
                        .testTag("onboarding_navigation")
                        .displayCutoutPadding()
                        .padding(bottom = 16.dp + bottomInset),
                    horizontalArrangement = Arrangement.spacedBy(32.dp)
                ) {
                    Spacer(modifier = Modifier.weight(1f))
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) {
                        OnboardingPageIndicator(
                            currentPage = pagerState.currentPage,
                            totalPages = uiState.totalPages,
                            modifier = Modifier.padding(bottom = 20.dp)
                        )
                        OnboardingNavigation(
                            currentPage = pagerState.currentPage,
                            totalPages = uiState.totalPages,
                            canContinue = uiState.canContinue,
                            onNext = nextClick,
                            onPrevious = previousClick,
                            onContinue = continueClick,
                            contentFocusRequester = pageContentFocusRequesters
                                .getOrNull(pagerState.currentPage)
                                ?.takeIf { pagerState.currentPage >= 3 },
                            modifier = Modifier
                                .widthIn(max = 420.dp)
                                .padding(horizontal = 32.dp)
                        )
                    }
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontalSystemBarPadding)
                    .padding(horizontal = tvSafeHorizontal, vertical = tvSafeVertical)
                    .imePadding()
                    .graphicsLayer {
                        alpha = contentAlpha
                        translationY = contentOffset
                    }
            ) {
                // Pages take the space above the navigation, so long pages (setup) scroll and fade out
                // above the buttons instead of sliding underneath them.
                Column(modifier = Modifier.fillMaxSize()) {
                    HorizontalPager(
                        state = pagerState,
                        flingBehavior = motionPageFling(pagerState),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    ) { page ->
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                // The Pro page does not scroll: its picture gives way instead, so the buy button is
                                // always on screen. Everyone else scrolls when it is longer than the screen.
                                .then(if (page == 3 && !tabletLayout) Modifier else Modifier.fadingVerticalScroll(rememberScrollState(), edgeAlpha = 0f))
                                .testTag(if (page == 4) "onboarding_setup_scroll" else "onboarding_page_scroll")
                                .statusBarsPadding()
                                .padding(
                                    start = 24.dp,
                                    end = 24.dp,
                                    top = 48.dp,
                                    bottom = 16.dp
                                ),
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            when (page) {
                                0, 1, 2 -> OnboardingHero(page = page)
                                3 -> {
                                    if (tabletLayout) {
                                        // Tablets have room for everything: their page stays as it always was.
                                        OnboardingHeroPro()
                                        Spacer(modifier = Modifier.height(32.dp))
                                    } else {
                                        // Not filling: the picture takes only the height it needs, so the whole page stays centred.
                                        OnboardingProPicture(modifier = Modifier.weight(1f, fill = false))
                                        Spacer(modifier = Modifier.height(16.dp))
                                        Text(
                                            text = stringResource(R.string.onboarding_pro_title),
                                            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.onBackground,
                                            textAlign = TextAlign.Center
                                        )
                                        Spacer(modifier = Modifier.height(16.dp))
                                    }
                                    OnboardingProContent(
                                        compact = !tabletLayout,
                                        isProUnlocked = uiState.isProUnlocked,
                                        proPrice = uiState.proPrice,
                                        isProductLoading = uiState.isProProductLoading,
                                        isPurchaseInProgress = uiState.isProPurchaseInProgress,
                                        onPurchase = { (context as? Activity)?.let { viewModel.purchasePro(it, source = "onboarding") } },
                                        onShowSupportOptions = if (supportOffers.isNotEmpty()) {
                                            { showProSupportOptions = true }
                                        } else {
                                            null
                                        },
                                        requestInitialFocus = tvUiEnabled && pagerState.currentPage == page,
                                        contentFocusRequester = pageContentFocusRequesters[page]
                                    )
                                }
                                4 -> {
                                    OnboardingHeroSetup()
                                    Spacer(modifier = Modifier.height(32.dp))
                                    OnboardingSetupContent(
                                        gamePath = uiState.gamePath,
                                        gamePaths = uiState.gamePaths,
                                        emulatorDataPath = uiState.emulatorDataPath,
                                        sdCardDataPath = uiState.sdCardDataPath,
                                        gameFolderReady = uiState.gameFolderReady,
                                        gamesFound = uiState.gamesFound,
                                        biosPath = uiState.biosPath,
                                        biosPaths = uiState.biosPaths,
                                        biosValid = uiState.biosValid,
                                        launchGamePicker = launchGamePicker,
                                        launchBiosPicker = launchBiosPicker,
                                        onRemoveGamePath = viewModel::removeGamePath,
                                        onRemoveBiosPath = viewModel::removeBiosPath,
                                        openEmulatorDataLocationDialog = openEmulatorDataLocationDialog,
                                        endInset = 0.dp,
                                        bottomInset = 0.dp,
                                        requestInitialFocus = tvUiEnabled && pagerState.currentPage == page,
                                        contentFocusRequester = pageContentFocusRequesters[page]
                                    )
                                }
                            }
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("onboarding_navigation")
                            .padding(bottom = 24.dp + bottomInset)
                            .padding(horizontal = 24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        OnboardingPageIndicator(
                            currentPage = pagerState.currentPage,
                            totalPages = uiState.totalPages,
                            modifier = Modifier.padding(bottom = 24.dp)
                        )
                        OnboardingNavigation(
                            currentPage = pagerState.currentPage,
                            totalPages = uiState.totalPages,
                            canContinue = uiState.canContinue,
                            onNext = nextClick,
                            onPrevious = previousClick,
                            onContinue = continueClick,
                            contentFocusRequester = pageContentFocusRequesters
                                .getOrNull(pagerState.currentPage)
                                ?.takeIf { pagerState.currentPage >= 3 }
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = isCompleting,
            modifier = Modifier.align(Alignment.Center),
            enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.96f, animationSpec = tween(220)),
            exit = fadeOut(tween(120)) + scaleOut(targetScale = 1.02f, animationSpec = tween(120))
        ) {
            Surface(
                shape = neonShape(28.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                tonalElevation = 12.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 18.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.5.dp
                    )
                    Text(
                        text = stringResource(R.string.onboarding_finishing),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun OnboardingHero(
    page: Int,
    modifier: Modifier = Modifier,
    showSubtitle: Boolean = true,
    showTitle: Boolean = true
) {
    val (titleRes, subtitleRes, scene) = when (page) {
        0 -> Triple(R.string.onboarding_page_1_title, R.string.onboarding_page_1_subtitle, OnboardingScene.Screens)
        1 -> Triple(R.string.onboarding_page_2_title, R.string.onboarding_page_2_subtitle, OnboardingScene.Lanes)
        else -> Triple(R.string.onboarding_page_3_title, R.string.onboarding_page_3_subtitle, OnboardingScene.Shelf)
    }
    
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.widthIn(max = onboardingContentMaxWidth())
    ) {
        OnboardingSceneCard(scene = scene, modifier = Modifier.fillMaxWidth())
        if (showTitle) {
        Spacer(modifier = Modifier.height(28.dp))
        Text(
            text = stringResource(titleRes),
            style = MaterialTheme.typography.displaySmall.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.5).sp
            ),
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )
        }
        if (showSubtitle) {
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = stringResource(subtitleRes),
                style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 24.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }
    }
}

/**
 * The left column of a landscape onboarding page: the animated picture centred on the screen, as large as the
 * height allows while leaving a band above and below it, with an optional title centred in the lower band. The
 * band is kept on every page, so the picture has the same size and spot whether or not a title is shown.
 */
@Composable
private fun OnboardingLandscapePicture(scene: OnboardingScene, title: String?, modifier: Modifier = Modifier) {
    androidx.compose.foundation.layout.BoxWithConstraints(modifier = modifier, contentAlignment = Alignment.Center) {
        val band = 88.dp
        val pictureHeight = minOf(maxWidth / 1.6f, maxHeight - band * 2).coerceAtLeast(120.dp)
        OnboardingSceneCard(scene = scene, exactWidth = pictureHeight * 1.6f)
        if (title != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height((maxHeight - pictureHeight) / 2)
                    // The picture stays centred on the whole screen, the title keeps clear of the navigation buttons.
                    .padding(bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
            }
        }
    }
}

/** Title and text in the right column of a landscape page, beside its animated picture. */
@Composable
private fun OnboardingLandscapeText(title: String, text: String) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 40.dp)
            .padding(top = 24.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.3).sp
            ),
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 26.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

/** The offer's text as tablets show it: name, both lines of why, then the price. */
@Composable
private fun OnboardingProDetails(isProUnlocked: Boolean, proPrice: String?, isProductLoading: Boolean) {
    Text(
        text = stringResource(R.string.pro_theme_name),
        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
        color = MaterialTheme.colorScheme.onSurface
    )
    Text(
        text = stringResource(R.string.pro_feature_theme),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Text(
        text = stringResource(R.string.pro_feature_support),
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
}

/** The Pro page's hero on tablets: the picture, title and subtitle, unchanged from before the phone layout. */
@Composable
private fun OnboardingHeroPro(
    modifier: Modifier = Modifier,
    showSubtitle: Boolean = true
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.widthIn(max = onboardingContentMaxWidth())
    ) {
        OnboardingSceneCard(scene = OnboardingScene.Pro, modifier = Modifier.fillMaxWidth())
        Spacer(modifier = Modifier.height(28.dp))
        Text(
            text = stringResource(R.string.onboarding_pro_title),
            style = MaterialTheme.typography.displaySmall.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.sp),
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )
        if (showSubtitle) {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.onboarding_pro_subtitle),
                style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 24.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }
    }
}

/**
 * The Pro page's picture in portrait: it takes the height the title and the offer leave over, so the buy
 * button stays on screen on any phone, without scrolling.
 */
@Composable
private fun OnboardingProPicture(modifier: Modifier = Modifier) {
    androidx.compose.foundation.layout.BoxWithConstraints(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        val width = minOf(maxWidth, maxHeight * 1.6f, onboardingContentMaxWidth())
        if (width >= 120.dp) {
            OnboardingSceneCard(scene = OnboardingScene.Pro, exactWidth = width)
        }
    }
}

@Composable
private fun OnboardingProContent(
    /** Phones: name and price on one line and one line of why, so the button fits without scrolling. */
    compact: Boolean,
    isProUnlocked: Boolean,
    proPrice: String?,
    isProductLoading: Boolean,
    isPurchaseInProgress: Boolean,
    onPurchase: () -> Unit,
    onShowSupportOptions: (() -> Unit)?,
    requestInitialFocus: Boolean = false,
    contentFocusRequester: FocusRequester? = null,
    modifier: Modifier = Modifier
) {
    val tvUiEnabled = LocalTvUiEnvironment.current.enabled
    val fallbackFocusRequester = remember { FocusRequester() }
    val purchaseFocusRequester = contentFocusRequester ?: fallbackFocusRequester
    val purchaseInteractionSource = remember { MutableInteractionSource() }
    LaunchedEffect(requestInitialFocus, isProUnlocked, isPurchaseInProgress, isProductLoading) {
        if (requestInitialFocus && !isProUnlocked && !isPurchaseInProgress && !isProductLoading) {
            delay(100.milliseconds)
            val _ = runCatching { purchaseFocusRequester.requestFocus() }
        }
    }
    Surface(
        modifier = modifier
            .widthIn(max = onboardingContentMaxWidth())
            .fillMaxWidth(),
        shape = neonShape(24.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        tonalElevation = 4.dp
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (!compact) {
                OnboardingProDetails(isProUnlocked, proPrice, isProductLoading)
            } else {
            // Kept short on purpose: name and price on one line, one line of why, then the button, so the button
            // fits on a phone screen in every orientation without scrolling.
            // A long line in the place of the price goes under the name instead of squeezing it.
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = stringResource(R.string.pro_theme_name),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.align(Alignment.CenterVertically)
                )
                Text(
                    text = when {
                        isProUnlocked -> stringResource(R.string.pro_status_active)
                        proPrice != null -> proPrice
                        isProductLoading -> stringResource(R.string.pro_price_loading)
                        else -> stringResource(R.string.pro_price_unavailable)
                    },
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.align(Alignment.CenterVertically)
                )
            }
            Text(
                text = stringResource(R.string.pro_feature_support),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            }
            if (!isProUnlocked) {
                Button(
                    shape = neonButtonShape(),
                    onClick = onPurchase,
                    enabled = !isPurchaseInProgress && !isProductLoading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(purchaseFocusRequester)
                        .gamepadFocusableCard(
                            enabled = tvUiEnabled && !isPurchaseInProgress && !isProductLoading,
                            shape = neonShape(16.dp),
                            interactionSource = purchaseInteractionSource,
                            addFocusTarget = false,
                            focusHighlightMode = GamepadFocusHighlightMode.Always
                        ),
                    interactionSource = purchaseInteractionSource
                ) {
                    Text(
                        text = if (isPurchaseInProgress) {
                            stringResource(R.string.pro_purchase_busy)
                        } else {
                            stringResource(R.string.settings_pro_buy)
                        }
                    )
                }
            }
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
    }
}

@Composable
private fun OnboardingHeroSetup(
    modifier: Modifier = Modifier,
    showSubtitle: Boolean = true
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.widthIn(max = 480.dp)
    ) {
        Text(
            text = stringResource(R.string.onboarding_title),
            style = MaterialTheme.typography.displaySmall.copy(
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.5).sp
            ),
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )
        if (showSubtitle) {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = stringResource(R.string.onboarding_subtitle),
                style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 24.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
        }
    }
}

@Composable
private fun OnboardingPageIndicator(
    currentPage: Int,
    totalPages: Int,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        for (page in 0 until totalPages) {
            val isSelected = page == currentPage
            val width by animateFloatAsState(
                targetValue = if (isSelected) 22f else 8f,
                animationSpec = tween(300),
                label = "indicator-width"
            )

            Box(
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .height(8.dp)
                    .width(width.dp)
                    .clip(CircleShape)
                    .background(
                        if (isSelected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f)
                        }
                    )
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OnboardingNavigation(
    currentPage: Int,
    totalPages: Int,
    canContinue: Boolean,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onContinue: () -> Unit,
    contentFocusRequester: FocusRequester? = null,
    modifier: Modifier = Modifier
) {
    val tvUiEnabled = LocalTvUiEnvironment.current.enabled
    val largeFont = LocalDensity.current.fontScale >= 1.3f
    val actionShape = neonShape(12.dp)
    val backActionFocusRequester = remember { FocusRequester() }
    val primaryActionFocusRequester = remember { FocusRequester() }
    val backActionInteractionSource = remember { MutableInteractionSource() }
    val primaryActionInteractionSource = remember { MutableInteractionSource() }
    LaunchedEffect(tvUiEnabled, currentPage, totalPages, canContinue) {
        val primaryActionEnabled = currentPage < totalPages - 1 || canContinue
        val introductionPage = currentPage < 3
        if (tvUiEnabled && introductionPage && primaryActionEnabled) {
            delay(80.milliseconds)
            val _ = runCatching { primaryActionFocusRequester.requestFocus() }
        }
    }
    FlowRow(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .then(if (tvUiEnabled) Modifier.focusGroup() else Modifier)
            .onPreviewKeyEvent { event ->
                if (!tvUiEnabled || event.type != KeyEventType.KeyDown) {
                    return@onPreviewKeyEvent false
                }
                when (event.key) {
                    Key.DirectionLeft -> {
                        if (currentPage > 0) {
                            val _ = runCatching { backActionFocusRequester.requestFocus() }
                            true
                        } else {
                            false
                        }
                    }
                    Key.DirectionRight -> {
                        val primaryActionEnabled = currentPage < totalPages - 1 || canContinue
                        if (primaryActionEnabled) {
                            val _ = runCatching { primaryActionFocusRequester.requestFocus() }
                            true
                        } else {
                            false
                        }
                    }
                    Key.DirectionUp -> {
                        if (contentFocusRequester != null) {
                            runCatching { contentFocusRequester.requestFocus() }
                                .getOrDefault(false)
                        } else {
                            false
                        }
                    }
                    else -> false
                }
            },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        maxItemsInEachRow = if (largeFont) 1 else 2
    ) {
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (currentPage > 0) {
                OutlinedButton(
                    onClick = onPrevious,
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .testTag("onboarding_back")
                        .focusRequester(backActionFocusRequester)
                        .gamepadFocusableCard(
                            enabled = tvUiEnabled,
                            shape = actionShape,
                            interactionSource = backActionInteractionSource,
                            addFocusTarget = false,
                            focusHighlightMode = GamepadFocusHighlightMode.Always
                        ),
                    shape = actionShape,
                    interactionSource = backActionInteractionSource,
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
                    ),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.onboarding_back),
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 0.sp
                        )
                    )
                }
            }
        }

        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
            if (currentPage < totalPages - 1) {
                Button(
                    onClick = onNext,
                    modifier = Modifier.testTag("onboarding_next")
                        .heightIn(min = 52.dp)
                        .focusRequester(primaryActionFocusRequester)
                        .gamepadFocusableCard(
                            enabled = tvUiEnabled,
                            shape = actionShape,
                            interactionSource = primaryActionInteractionSource,
                            addFocusTarget = false,
                            focusHighlightMode = GamepadFocusHighlightMode.Always
                        ),
                    shape = actionShape,
                    interactionSource = primaryActionInteractionSource,
                    elevation = androidx.compose.material3.ButtonDefaults.buttonElevation(
                        defaultElevation = 0.dp
                    ),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Text(
                        text = stringResource(R.string.onboarding_next),
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.Medium,
                            letterSpacing = 0.sp
                        )
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                }
            } else {
                Button(
                    onClick = onContinue,
                    enabled = canContinue,
                    modifier = Modifier.testTag("onboarding_finish")
                        .heightIn(min = 52.dp)
                        .focusRequester(primaryActionFocusRequester)
                        .gamepadFocusableCard(
                            enabled = tvUiEnabled && canContinue,
                            shape = actionShape,
                            interactionSource = primaryActionInteractionSource,
                            addFocusTarget = false,
                            focusHighlightMode = GamepadFocusHighlightMode.Always
                        ),
                    shape = actionShape,
                    interactionSource = primaryActionInteractionSource,
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp, vertical = 12.dp)
                ) {
                    Text(
                        text = stringResource(R.string.onboarding_get_started),
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.sp
                        )
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun OnboardingSetupContent(
    gamePath: String?,
    gamePaths: List<String>,
    emulatorDataPath: String?,
    sdCardDataPath: String?,
    gameFolderReady: Boolean,
    gamesFound: Boolean?,
    biosPath: String?,
    biosPaths: List<String>,
    biosValid: Boolean,
    launchGamePicker: () -> Unit,
    launchBiosPicker: () -> Unit,
    onRemoveGamePath: (String) -> Unit,
    onRemoveBiosPath: (String) -> Unit,
    openEmulatorDataLocationDialog: () -> Unit,
    endInset: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
    bottomInset: androidx.compose.ui.unit.Dp = 0.dp,
    reserveScrollHintSpace: Boolean = false,
    requestInitialFocus: Boolean = false,
    contentFocusRequester: FocusRequester? = null,
) {
    val fallbackFocusRequester = remember { FocusRequester() }
    val firstSetupFocusRequester = contentFocusRequester ?: fallbackFocusRequester
    LaunchedEffect(requestInitialFocus) {
        if (requestInitialFocus) {
            delay(100.milliseconds)
            val _ = runCatching { firstSetupFocusRequester.requestFocus() }
        }
    }
    val completionProgress = (if (gameFolderReady) 1 else 0) + (if (biosValid) 1 else 0)
    Row(
        modifier = modifier.padding(end = endInset),
        verticalAlignment = Alignment.Top
    ) {
        if (reserveScrollHintSpace) {
            Spacer(modifier = Modifier.width(36.dp))
        }

        Column(
            modifier = if (reserveScrollHintSpace) Modifier.weight(1f) else Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            SetupCard(
                icon = Icons.Rounded.Memory,
                title = stringResource(R.string.settings_bios_path),
                description = when {
                    !biosPath.isNullOrBlank() -> DocumentPathResolver.getFallbackDisplayName(biosPath)
                    else -> stringResource(R.string.onboarding_bios_desc)
                },
                details = stringResource(R.string.bios_supported_files),
                status = when {
                    biosValid -> stringResource(R.string.onboarding_status_ready)
                    !biosPath.isNullOrBlank() -> stringResource(R.string.onboarding_status_invalid_bios)
                    else -> stringResource(R.string.onboarding_bios_required)
                },
                statusColor = when {
                    biosValid -> Color(0xFF1B8A5A)
                    !biosPath.isNullOrBlank() -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.primary
                },
                onClick = launchBiosPicker
            )

            biosPaths.forEach { path ->
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 3.dp),
                    shape = neonShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
                ) {
                    Row(
                        modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = DocumentPathResolver.getFallbackDisplayName(path),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        IconButton(onClick = { onRemoveBiosPath(path) }) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = stringResource(R.string.game_folders_remove),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            SetupCard(
                icon = Icons.Rounded.FolderOpen,
                title = stringResource(R.string.onboarding_games_title),
                description = when {
                    gamePaths.isEmpty() -> stringResource(R.string.onboarding_games_desc)
                    gameFolderReady && gamesFound == false -> stringResource(R.string.onboarding_games_empty_desc)
                    else -> stringResource(R.string.onboarding_games_selected_count, gamePaths.size)
                },
                status = when {
                    gamePath == null -> stringResource(R.string.onboarding_status_required)
                    !gameFolderReady -> stringResource(R.string.onboarding_status_invalid_folder)
                    gamesFound == null -> stringResource(R.string.loading)
                    gamesFound -> stringResource(R.string.onboarding_status_ready)
                    else -> stringResource(R.string.home_empty_title)
                },
                statusColor = when {
                    gamePath != null && !gameFolderReady -> MaterialTheme.colorScheme.error
                    gamesFound == true -> Color(0xFF1B8A5A)
                    // A folder without games is a hint, not an error: it does not stop the setup.
                    else -> Color(0xFFD98200)
                },
                onClick = launchGamePicker,
                modifier = Modifier.focusRequester(firstSetupFocusRequester)
            )

            Spacer(modifier = Modifier.height(8.dp))
            com.sbro.emucoreh.ui.common.SupportedSystemsCard()

            gamePaths.forEach { path ->
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 3.dp),
                    shape = neonShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
                ) {
                    Row(
                        modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = DocumentPathResolver.getFallbackDisplayName(path),
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        IconButton(onClick = { onRemoveGamePath(path) }) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = stringResource(R.string.game_folders_remove),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            SetupCard(
                icon = Icons.Rounded.FolderOpen,
                title = stringResource(R.string.emulator_data_location_title),
                description = when {
                    emulatorDataPath.isNullOrBlank() -> stringResource(
                        R.string.emulator_data_location_internal_description
                    )
                    sdCardDataPath != null && emulatorDataPath == sdCardDataPath -> stringResource(
                        R.string.emulator_data_location_sd_card_description
                    )
                    else -> DocumentPathResolver.getFallbackDisplayName(emulatorDataPath)
                },
                status = when {
                    emulatorDataPath.isNullOrBlank() -> stringResource(R.string.emulator_data_location_internal)
                    sdCardDataPath != null && emulatorDataPath == sdCardDataPath -> stringResource(
                        R.string.emulator_data_location_sd_card
                    )
                    else -> stringResource(R.string.onboarding_status_custom_folder)
                },
                statusColor = Color(0xFF1B8A5A),
                onClick = openEmulatorDataLocationDialog
            )

            Spacer(modifier = Modifier.height(10.dp))

            Surface(
                shape = neonShape(24.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                tonalElevation = 4.dp
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.onboarding_hint_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.onboarding_hint_body, completionProgress, 2),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Spacer(modifier = Modifier.height(bottomInset))
        }
    }
}

@Composable
private fun OnboardingSetupScrollHint(
    visible: Boolean,
    scrollProgress: Float,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val scrollTravelPx = with(density) { 112.dp.toPx() }
    val clampedScrollProgress = scrollProgress.coerceIn(0f, 1f)
    val bottomFade = (1f - ((clampedScrollProgress - 0.7f) / 0.3f).coerceIn(0f, 1f))
    val hintMotion = rememberInfiniteTransition(label = "onboarding-setup-scroll-hint")
    val arrowOffsetY by hintMotion.animateFloat(
        initialValue = 0f,
        targetValue = 10f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 680),
            repeatMode = RepeatMode.Reverse
        ),
        label = "onboarding-setup-scroll-hint-offset"
    )
    val arrowAlpha by hintMotion.animateFloat(
        initialValue = 0.54f,
        targetValue = 0.92f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 680),
            repeatMode = RepeatMode.Reverse
        ),
        label = "onboarding-setup-scroll-hint-alpha"
    )

    Box(
        modifier = modifier,
        contentAlignment = Alignment.TopCenter
    ) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.9f, animationSpec = tween(180)),
            exit = fadeOut(tween(120)) + scaleOut(targetScale = 0.9f, animationSpec = tween(120))
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.graphicsLayer {
                    translationY = clampedScrollProgress * scrollTravelPx + arrowOffsetY
                    alpha = arrowAlpha * bottomFade
                }
            ) {
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(58.dp)
                        .clip(neonShape(2.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
                )
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowDown,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(30.dp)
                )
            }
        }
    }
}

@Composable
private fun SetupCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    description: String,
    status: String,
    statusColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    details: String? = null
) {
    val interactionSource = remember { MutableInteractionSource() }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .gamepadFocusableCard(
                shape = neonShape(32.dp),
                interactionSource = interactionSource,
                addFocusTarget = false,
                focusHighlightMode = GamepadFocusHighlightMode.Always
            ),
        shape = neonShape(32.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
        tonalElevation = 2.dp,
        onClick = onClick,
        interactionSource = interactionSource,
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
        )
    ) {
        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 20.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(52.dp)
                        .clip(neonShape(18.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = description,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Surface(
                shape = CircleShape,
                color = statusColor.copy(alpha = 0.12f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(statusColor)
                    )
                    Text(
                        text = status,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = statusColor
                    )
                }
            }
            if (!details.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(12.dp))
                BiosFilesFold(details)
            }
        }
    }
}

/** The files of every console, behind a button: the list is long and wanted once. */
@Composable
private fun BiosFilesFold(files: String) {
    var open by rememberSaveable { mutableStateOf(false) }
    val turn by animateFloatAsState(if (open) 180f else 0f, label = "files-fold")
    OutlinedButton(
        onClick = { open = !open },
        shape = neonShape(18.dp),
        colors = ButtonDefaults.outlinedButtonColors(
            contentColor = MaterialTheme.colorScheme.primary,
            containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
        ),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f))
    ) {
        Text(stringResource(R.string.onboarding_bios_files), modifier = Modifier.weight(1f, fill = false))
        Icon(
            imageVector = Icons.Rounded.KeyboardArrowDown,
            contentDescription = null,
            modifier = Modifier.graphicsLayer { rotationZ = turn }
        )
    }
    AnimatedVisibility(visible = open) {
        Text(
            text = files,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp)
        )
    }
}
