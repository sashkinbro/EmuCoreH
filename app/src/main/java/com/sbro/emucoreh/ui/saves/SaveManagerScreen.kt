// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.ui.saves

import com.sbro.emucoreh.core.LocalTvUiEnvironment
import com.sbro.emucoreh.ui.common.EmptyStateCard
import com.sbro.emucoreh.ui.common.AppMenuItem
import com.sbro.emucoreh.ui.common.AppMenu
import com.sbro.emucoreh.ui.theme.style.IconButton
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.ui.platform.testTag
import com.sbro.emucoreh.ui.common.GameCoverAspectRatio
import androidx.compose.material.icons.rounded.SportsEsports
import com.sbro.emucoreh.ui.common.safeLaunch
import com.sbro.emucoreh.ui.common.showNoDocumentPickerMessage
import android.annotation.SuppressLint
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Save
import com.sbro.emucoreh.ui.common.AppAlertDialog as AlertDialog
import androidx.compose.material3.ButtonDefaults
import com.sbro.emucoreh.ui.theme.style.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.sbro.emucoreh.ui.theme.style.OutlinedButton
import com.sbro.emucoreh.ui.theme.style.Surface
import androidx.compose.material3.Text
import com.sbro.emucoreh.ui.theme.style.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.ContentScale
import com.sbro.emucoreh.R
import com.sbro.emucoreh.data.SaveStateEntryInfo
import com.sbro.emucoreh.data.SaveStateImportFormat
import com.sbro.emucoreh.data.SaveStateImportPreview
import com.sbro.emucoreh.data.SaveStateRepository
import com.sbro.emucoreh.ui.common.GameCoverArt
import com.sbro.emucoreh.ui.common.ScreenTopBar
import com.sbro.emucoreh.ui.common.appScreenTopPadding
import com.sbro.emucoreh.ui.common.navigationBarsHorizontalPaddingValues
import com.sbro.emucoreh.ui.common.shimmer
import com.sbro.emucoreh.ui.theme.ScreenHorizontalPadding
import com.sbro.emucoreh.ui.theme.neon.LocalNeonTheme
import com.sbro.emucoreh.ui.theme.neon.NeonSystemBanner
import com.sbro.emucoreh.ui.theme.neon.neonButtonShape
import com.sbro.emucoreh.ui.theme.neon.neonShape
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import com.sbro.emucoreh.ui.common.FadingLazyColumn
import com.sbro.emucoreh.ui.theme.style.CircularProgressIndicator

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SaveManagerScreen(
    gamePath: String? = null,
    gameTitle: String? = null,
    gameSerial: String? = null,
    onLoadClick: (String, Int) -> Unit,
    onBackClick: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val repository = remember(context) { SaveStateRepository(context) }
    val scope = rememberCoroutineScope()
    val topInset = appScreenTopPadding()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val horizontalSystemBarPadding = navigationBarsHorizontalPaddingValues()
    val backupSuccessMessage = stringResource(R.string.save_manager_backup_success)
    val backupFailureMessage = stringResource(R.string.save_manager_backup_failed)
    val restoreFailureMessage = stringResource(R.string.save_manager_restore_failed)
    val importSuccessTemplate = stringResource(R.string.save_manager_import_success)
    val importPartialTemplate = stringResource(R.string.save_manager_import_partial)
    val deleteSuccessMessage = stringResource(R.string.save_manager_delete_success)
    val deleteFailureMessage = stringResource(R.string.save_manager_delete_failed)

    var entries by remember(gamePath, gameTitle, gameSerial) { mutableStateOf<List<SaveStateEntryInfo>>(emptyList()) }
    var previewPaths by remember(gamePath, gameTitle, gameSerial) { mutableStateOf<Map<String, String>>(emptyMap()) }
    var isWorking by remember { mutableStateOf(false) }
    var isPreparingEntries by remember(gamePath, gameTitle, gameSerial) { mutableStateOf(true) }
    val pendingDelete = remember { mutableStateOf<SaveStateEntryInfo?>(null) }
    var importPreview by remember { mutableStateOf<SaveStateImportPreview?>(null) }
    var refreshGeneration by remember(gamePath, gameTitle, gameSerial) { mutableIntStateOf(0) }

    // The newest comes first, so the games go in the order they were last saved in.
    val games = remember(entries) {
        entries.groupBy { "${it.serial}|${it.gameTitle}" }.map { (key, saves) -> SavedGame(key, saves) }
    }

    val isFiltered = !gamePath.isNullOrBlank()
    val screenSubtitle = remember(isFiltered, gameTitle, entries) {
        when {
            isFiltered && entries.isNotEmpty() -> entries.first().gameTitle
            isFiltered && gameTitle.isUsableDisplayTitle() -> gameTitle
            isFiltered -> ""
            else -> null
        }
    }

    fun refresh() {
        val generation = refreshGeneration + 1
        refreshGeneration = generation
        scope.launch {
            isWorking = true
            isPreparingEntries = true
            entries = emptyList()
            previewPaths = emptyMap()
            // Resolve names, game paths and thumbnails before publishing the
            // first list snapshot. Showing the raw save identity (and a blank
            // thumbnail) for a second and then replacing it looked like a
            // stale/corrupt list even though the final data was correct.
            val resolved = runCatchingNonCancellation {
                withContext(Dispatchers.IO) {
                    val initialEntries = runCatchingNonCancellation {
                        repository.listEntries(
                            filterGamePath = gamePath,
                            filterGameTitle = gameTitle,
                            filterGameSerial = gameSerial
                        )
                    }.getOrElse { emptyList() }
                    val enrichedEntries = if (gamePath.isNullOrBlank() && initialEntries.isNotEmpty()) {
                        runCatchingNonCancellation { repository.enrichGlobalEntries(initialEntries) }
                            .getOrDefault(initialEntries)
                    } else {
                        initialEntries
                    }
                    val previews = runCatchingNonCancellation {
                        enrichedEntries.mapNotNull { entry ->
                            repository.getPreviewImagePath(entry)?.let { entry.absolutePath to it }
                        }.toMap()
                    }.getOrElse { emptyMap() }
                    enrichedEntries to previews
                }
            }.getOrNull()
            if (refreshGeneration != generation) return@launch
            entries = resolved?.first ?: emptyList()
            previewPaths = resolved?.second ?: emptyMap()
            isPreparingEntries = false
            isWorking = false
        }
    }

    LaunchedEffect(gamePath, gameTitle, gameSerial) {
        refresh()
    }

    val backupLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            isWorking = true
            val success = withContext(Dispatchers.IO) {
                repository.backupEntries(entries, uri)
            }
            isWorking = false
            Toast.makeText(
                context,
                if (success) backupSuccessMessage else backupFailureMessage,
                Toast.LENGTH_SHORT
            ).show()
            refresh()
        }
    }

    val restoreLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            isWorking = true
            val preview = runCatching {
                withContext(Dispatchers.IO) {
                    repository.analyzeImport(
                        source = uri,
                        gamePath = gamePath,
                        gameSerial = gameSerial
                    )
                }
            }.getOrNull()
            isWorking = false
            if (preview == null) {
                Toast.makeText(context, restoreFailureMessage, Toast.LENGTH_SHORT).show()
            } else {
                importPreview = preview
            }
        }
    }

    importPreview?.let { preview ->
        SaveImportPreviewDialog(
            preview = preview,
            isFiltered = isFiltered,
            onDismiss = {
                repository.discardImport(preview)
                importPreview = null
            },
            onConfirm = {
                importPreview = null
                scope.launch {
                    isWorking = true
                    val result = withContext(Dispatchers.IO) { repository.importStates(preview) }
                    isWorking = false
                    val message = when {
                        result.importedCount == 0 -> restoreFailureMessage
                        result.failedCount > 0 -> String.format(
                            Locale.getDefault(),
                            importPartialTemplate,
                            result.importedCount,
                            result.failedCount
                        )
                        else -> String.format(Locale.getDefault(), importSuccessTemplate, result.importedCount)
                    }
                    Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                    refresh()
                }
            }
        )
    }

    pendingDelete.value?.let { entry ->
        AlertDialog(
            onDismissRequest = { pendingDelete.value = null },
            title = { Text(stringResource(R.string.save_manager_delete_confirm_title)) },
            text = {
                Text(
                    if (entry.isAutoSave) {
                        stringResource(
                            R.string.save_manager_delete_confirm_body_named,
                            entry.gameTitle,
                            stringResource(R.string.save_manager_auto_save_label)
                        )
                    } else {
                        stringResource(
                            R.string.save_manager_delete_confirm_body,
                            entry.gameTitle,
                            entry.slot
                        )
                    }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            isWorking = true
                            val success = withContext(Dispatchers.IO) {
                                repository.deleteEntry(entry)
                            }
                            isWorking = false
                            pendingDelete.value = null
                            Toast.makeText(
                                context,
                                if (success) deleteSuccessMessage else deleteFailureMessage,
                                Toast.LENGTH_SHORT
                            ).show()
                            refresh()
                        }
                    }
                ) {
                    Text(stringResource(R.string.save_manager_delete_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete.value = null }) {
                    Text(stringResource(android.R.string.cancel))
                }
            }
        )
    }

    val television = LocalTvUiEnvironment.current.enabled
    val backUp = {
        val fileName = if (isFiltered) "${(screenSubtitle ?: "game").replace(' ', '_')}_saves.zip" else "EmuCoreH_saves.zip"
        backupLauncher.safeLaunch(fileName) { context.showNoDocumentPickerMessage() }
    }
    val restore = {
        restoreLauncher.safeLaunch(arrayOf("application/zip", "application/octet-stream", "*/*")) { context.showNoDocumentPickerMessage() }
    }
    val neonThemeActive = LocalNeonTheme.current
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontalSystemBarPadding)
    ) {
        FadingLazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = ScreenHorizontalPadding,
                end = ScreenHorizontalPadding,
                top = 0.dp,
                bottom = 24.dp + bottomInset
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (isPreparingEntries) {
                item {
                    SaveManagerHeaderSkeleton(topInset = topInset)
                }
                item {
                    SaveManagerActionsSkeleton()
                }
                items(3) {
                    SaveEntrySkeletonCard()
                }
            } else {
                item {
                    SaveManagerHeader(
                        topInset = topInset,
                        subtitle = screenSubtitle,
                        isWorking = isWorking,
                        onBackClick = onBackClick,
                        menu = {
                            if (!television) SaveManagerMenu(
                                canBackUp = entries.isNotEmpty() && !isWorking,
                                canRestore = !isWorking,
                                onBackUp = { backUp() },
                                onRestore = { restore() }
                            )
                        }
                    )
                }

                if (neonThemeActive) {
                    item {
                        NeonSystemBanner()
                    }
                }

                // On a phone both are in the menu of the bar.
                if (television) item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FilledTonalButton(
                            onClick = { backUp() },
                            enabled = entries.isNotEmpty() && !isWorking,
                            modifier = Modifier.weight(1.12f),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f),
                                contentColor = MaterialTheme.colorScheme.primary
                            )
                        ) {
                            Icon(Icons.Rounded.Save, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.save_manager_backup_action),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            onClick = { restore() },
                            enabled = !isWorking,
                            modifier = Modifier.weight(0.88f),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.onSurface
                            )
                        ) {
                            Icon(Icons.Rounded.CloudDownload, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.save_manager_restore_action),
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (entries.isEmpty()) {
                    item {
                        EmptyStateCard(
                            icon = Icons.Rounded.Save,
                            title = stringResource(R.string.save_manager_empty_title),
                            text = stringResource(if (isFiltered) R.string.save_manager_empty_body_game else R.string.save_manager_empty_body_all)
                        )
                    }
                } else {
                    items(games, key = { it.key }) { game ->
                        SaveGameCard(
                            game = game,
                            previews = previewPaths,
                            onLoadClick = { entry -> entry.gamePath?.let { onLoadClick(it, entry.slot) } },
                            onDeleteClick = { pendingDelete.value = it }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SaveImportPreviewDialog(
    preview: SaveStateImportPreview,
    isFiltered: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val sourceName = stringResource(R.string.save_manager_import_emucorea)
    val formats = preview.candidates.map { candidate ->
        when (candidate.format) {
            SaveStateImportFormat.CURRENT -> stringResource(R.string.save_manager_import_format_current)
            SaveStateImportFormat.UNKNOWN -> stringResource(R.string.save_manager_import_format_unknown)
        }
    }.distinct().joinToString()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.save_manager_import_preview_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = neonShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.72f))
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = preview.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(R.string.save_manager_import_detected_source, sourceName),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (formats.isNotBlank()) {
                            Text(
                                text = stringResource(R.string.save_manager_import_detected_format, formats),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Text(
                    text = stringResource(
                        if (isFiltered) R.string.save_manager_import_target_game else R.string.save_manager_import_target_library
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = stringResource(R.string.save_manager_import_ready_count, preview.importableCount),
                    style = MaterialTheme.typography.titleMedium,
                    color = if (preview.importableCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.SemiBold
                )
                if (preview.skippedCount > 0) {
                    Text(
                        text = stringResource(R.string.save_manager_import_skipped_count, preview.skippedCount),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (preview.incompatibleCount > 0) {
                    Text(
                        text = stringResource(R.string.save_manager_import_incompatible_count, preview.incompatibleCount),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Text(
                    text = stringResource(R.string.save_manager_import_no_overwrite_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = preview.importableCount > 0) {
                Text(stringResource(R.string.save_manager_import_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(android.R.string.cancel))
            }
        }
    )
}

@Composable
private fun SaveManagerHeader(
    topInset: androidx.compose.ui.unit.Dp,
    subtitle: String?,
    isWorking: Boolean,
    onBackClick: () -> Unit,
    menu: @Composable () -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = topInset, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ScreenTopBar(
                title = stringResource(R.string.save_manager_title),
                subtitle = subtitle,
                onBackClick = onBackClick,
                modifier = Modifier.weight(1f)
            ) {
                if (isWorking) CircularProgressIndicator(Modifier.padding(end = 8.dp).size(20.dp), strokeWidth = 2.dp)
                menu()
            }
        }
    }
}

@Composable
private fun SaveManagerHeaderSkeleton(topInset: androidx.compose.ui.unit.Dp) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = topInset, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SkeletonBlock(
                modifier = Modifier
                    .size(48.dp)
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 8.dp, end = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SkeletonBlock(
                    modifier = Modifier
                        .fillMaxWidth(0.56f)
                        .height(32.dp)
                )
                SkeletonBlock(
                    modifier = Modifier
                        .fillMaxWidth(0.72f)
                        .height(18.dp)
                )
            }
            SkeletonBlock(
                modifier = Modifier
                    .size(22.dp)
            )
        }

        Surface(
            shape = neonShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.26f)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SkeletonBlock(
                    modifier = Modifier.size(18.dp)
                )
                Column(
                    modifier = Modifier.padding(start = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SkeletonBlock(
                        modifier = Modifier
                            .width(180.dp)
                            .height(22.dp)
                    )
                    SkeletonBlock(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SaveManagerActionsSkeleton() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        SkeletonBlock(
            modifier = Modifier
                .weight(0.86f)
                .height(52.dp)
        )
        SkeletonBlock(
            modifier = Modifier
                .weight(1.14f)
                .height(52.dp)
        )
    }
}

@Composable
private fun SaveManagerMenu(canBackUp: Boolean, canRestore: Boolean, onBackUp: () -> Unit, onRestore: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(
                Icons.Rounded.MoreVert,
                contentDescription = stringResource(R.string.settings_more_options),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        AppMenu(expanded = open, onDismissRequest = { open = false }) {
            AppMenuItem(
                text = stringResource(R.string.save_manager_backup_action), icon = Icons.Rounded.Save, enabled = canBackUp,
                onClick = { open = false; onBackUp() }
            )
            AppMenuItem(
                text = stringResource(R.string.save_manager_restore_action), icon = Icons.Rounded.CloudDownload, enabled = canRestore,
                onClick = { open = false; onRestore() }
            )
        }
    }
}

private class SavedGame(val key: String, val saves: List<SaveStateEntryInfo>) {
    val title: String get() = saves.first().gameTitle
    val serial: String get() = saves.first().serial
    val cover: String? get() = saves.firstNotNullOfOrNull { it.coverArtPath }
    val canLoad: Boolean get() = saves.any { it.canLoad }
    val bytes: Long = saves.sumOf { it.sizeBytes }
}

@Composable
private fun SaveGameCard(
    game: SavedGame,
    previews: Map<String, String>,
    onLoadClick: (SaveStateEntryInfo) -> Unit,
    onDeleteClick: (SaveStateEntryInfo) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = neonShape(20.dp),
        tonalElevation = 1.dp,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val coverModifier = Modifier
                    .width(46.dp)
                    .aspectRatio(GameCoverAspectRatio)
                    .clip(neonShape(8.dp))
                if (game.cover.isNullOrBlank()) {
                    // The title does not fit here and stands beside it anyway.
                    Box(coverModifier.background(MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.SportsEsports, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
                    }
                } else {
                    GameCoverArt(
                        coverPath = game.cover,
                        fallbackTitle = game.title,
                        modifier = coverModifier,
                        contentScale = ContentScale.Fit
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = game.title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    // The serial, how many saves and their size.
                    Text(
                        text = listOfNotNull(
                            game.serial,
                            stringResource(R.string.card_saves_count, game.saves.size),
                            formatBytes(game.bytes)
                        ).filter(String::isNotBlank).joinToString(" • "),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!game.canLoad) {
                        Text(
                            text = stringResource(R.string.save_manager_load_unavailable),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
            game.saves.forEach { entry ->
                SaveSlotRow(
                    entry = entry,
                    previewPath = previews[entry.absolutePath],
                    onLoadClick = { onLoadClick(entry) },
                    onDeleteClick = { onDeleteClick(entry) }
                )
            }
        }
    }
}

/** One save: what was on the screen, where and when it was made, and the two things to do with it. */
@Composable
private fun SaveSlotRow(
    entry: SaveStateEntryInfo,
    previewPath: String?,
    onLoadClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val slotName = if (entry.isAutoSave) {
        stringResource(R.string.save_manager_auto_save_label)
    } else {
        stringResource(R.string.companion_slot_label, entry.slot)
    }
    Surface(
        modifier = Modifier.fillMaxWidth().testTag("save-entry-${entry.absolutePath}"),
        shape = neonShape(14.dp),
        color = scheme.surfaceVariant.copy(alpha = 0.32f)
    ) {
        Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                // The core writes the console frame into a wider canvas with black bars on the sides, so crop
                // them away.
                Box(
                    Modifier
                        .width(112.dp)
                        .aspectRatio(4f / 3f)
                        .clip(neonShape(4.dp))
                        .background(scheme.surfaceVariant.copy(alpha = 0.42f)),
                    contentAlignment = Alignment.Center
                ) {
                    GameCoverArt(
                        coverPath = previewPath,
                        fallbackTitle = entry.gameTitle,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                        // A slot preview is overwritten in place. The save timestamp is the cache-busting token.
                        reloadToken = entry.lastModified
                    )
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = slotName,
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = scheme.onSurface
                    )
                    Text(
                        text = formatSaveEntryDate(entry.lastModified),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(formatBytes(entry.sizeBytes), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(
                    onClick = onLoadClick,
                    enabled = entry.canLoad,
                    shape = neonButtonShape(),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.save_manager_load_action), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(onClick = onDeleteClick, shape = neonButtonShape(), modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.save_manager_delete_action), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
private fun SaveEntrySkeletonCard() {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = neonShape(20.dp),
        tonalElevation = 1.dp,
        shadowElevation = 3.dp,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                SkeletonBlock(
                    modifier = Modifier
                        .width(132.dp)
                        .height(96.dp)
                        .clip(neonShape(18.dp))
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SkeletonBlock(
                        modifier = Modifier
                            .fillMaxWidth(0.88f)
                            .height(28.dp)
                    )
                    SkeletonBlock(
                        modifier = Modifier
                            .fillMaxWidth(0.62f)
                            .height(28.dp)
                    )
                    SkeletonBlock(
                        modifier = Modifier
                            .fillMaxWidth(0.56f)
                            .height(20.dp)
                    )
                    SkeletonBlock(
                        modifier = Modifier
                            .fillMaxWidth(0.72f)
                            .height(20.dp)
                    )
                    SkeletonBlock(
                        modifier = Modifier
                            .fillMaxWidth(0.42f)
                            .height(20.dp)
                    )
                    SkeletonBlock(
                        modifier = Modifier
                            .fillMaxWidth(0.68f)
                            .height(18.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SkeletonBlock(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                )
                SkeletonBlock(
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                )
            }
        }
    }
}

@Composable
private fun SkeletonBlock(modifier: Modifier = Modifier) {
    val shape = neonShape(18.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                shape = shape
            )
            .shimmer()
    )
}

@SuppressLint("DefaultLocale")
private fun formatBytes(bytes: Long): String {
    return when {
        bytes >= 1_073_741_824L -> String.format("%.2f GB", bytes / 1_073_741_824.0)
        bytes >= 1_048_576L -> String.format("%.1f MB", bytes / 1_048_576.0)
        bytes >= 1024L -> String.format("%.0f KB", bytes / 1024.0)
        else -> "$bytes B"
    }
}

private fun formatSaveEntryDate(timestamp: Long): String {
    return DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
        .format(Date(timestamp))
}

private fun String?.isUsableDisplayTitle(): Boolean {
    if (this.isNullOrBlank()) return false
    val value = this.trim()
    return !value.startsWith("content://") &&
        !value.startsWith("primary%3A", ignoreCase = true) &&
        !value.contains("%2F", ignoreCase = true) &&
        !value.contains("%3A", ignoreCase = true)
}

/** [runCatching] that still propagates coroutine cancellation. */
private inline fun <T> runCatchingNonCancellation(block: () -> T): Result<T> =
    try {
        Result.success(block())
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (error: Exception) {
        Result.failure(error)
    }
