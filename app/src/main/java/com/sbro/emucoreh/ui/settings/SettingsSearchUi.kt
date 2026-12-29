// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.ui.settings

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.shape.CircleShape
import com.sbro.emucoreh.ui.common.premiumFilterChipColors
import com.sbro.emucoreh.ui.theme.style.FilterChip
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.sbro.emucoreh.R
import androidx.compose.ui.graphics.RectangleShape
import androidx.core.view.WindowInsetsCompat
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.vector.ImageVector
import com.sbro.emucoreh.ui.common.AppMenu
import com.sbro.emucoreh.ui.common.AppMenuDivider
import com.sbro.emucoreh.ui.common.AppMenuItem
import com.sbro.emucoreh.ui.common.FadingLazyColumn
import com.sbro.emucoreh.ui.common.KeepBarsHidden
import com.sbro.emucoreh.ui.common.SheetBackHandler
import com.sbro.emucoreh.ui.common.rememberHiddenBars
import com.sbro.emucoreh.ui.theme.ScreenHorizontalPadding
import com.sbro.emucoreh.ui.theme.style.TextButton
import kotlinx.coroutines.launch
import com.sbro.emucoreh.ui.theme.style.themePattern
import com.sbro.emucoreh.ui.common.cardOutline
import com.sbro.emucoreh.ui.common.rememberDebouncedClick
import com.sbro.emucoreh.ui.theme.neon.neonShape
import com.sbro.emucoreh.ui.theme.style.Surface
import com.sbro.emucoreh.ui.theme.style.IconButton
import kotlin.random.Random

/** What the menu of the settings leads to; what a screen cannot open here is null. */
internal class SettingsMenuActions(
    val themes: (() -> Unit)?,
    val language: (() -> Unit)?,
    val backup: () -> Unit,
    val restore: () -> Unit,
    val drive: () -> Unit,
    val updates: () -> Unit,
    val about: () -> Unit,
    val resetAll: () -> Unit
)

/** What concerns the settings as a whole, wherever in them one is. */
@Composable
internal fun SettingsMenu(expanded: Boolean, onDismiss: () -> Unit, actions: SettingsMenuActions) {
    AppMenu(expanded = expanded, onDismissRequest = onDismiss) {
        @Composable
        fun line(text: Int, icon: ImageVector, action: () -> Unit, danger: Boolean = false) = AppMenuItem(
            text = stringResource(text),
            icon = icon,
            danger = danger,
            onClick = {
                onDismiss()
                action()
            }
        )
        actions.themes?.let { line(R.string.settings_theme_manager, Icons.Rounded.Palette, it) }
        actions.language?.let { line(R.string.settings_language, Icons.Rounded.Language, it) }
        if (actions.themes != null || actions.language != null) AppMenuDivider()
        line(R.string.settings_backup_export_title, Icons.Rounded.Save, actions.backup)
        line(R.string.settings_backup_restore_title, Icons.Rounded.SettingsBackupRestore, actions.restore)
        line(R.string.drive_title, Icons.Rounded.CloudSync, actions.drive)
        AppMenuDivider()
        line(R.string.settings_updates_tab, Icons.Rounded.SystemUpdateAlt, actions.updates)
        line(R.string.settings_about, Icons.Rounded.Info, actions.about)
        AppMenuDivider()
        line(R.string.settings_reset_all_action, Icons.Rounded.RestartAlt, actions.resetAll, danger = true)
    }
}

/** The search of the settings: comes up from the bottom, with what was found the last times until one types. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsSearchSheet(
    query: String,
    onQueryChange: (String) -> Unit,
    hits: List<SettingsSearchEntry>,
    recent: List<SettingsSearchEntry>,
    /** The names of everything that can be found; some of them, others every time, are offered to start with. */
    names: List<String>,
    onForgetRecent: () -> Unit,
    onOpen: (SettingsSearchEntry) -> Unit,
    onDismiss: () -> Unit
) {
    // Deprecated factory kept: the replacement is not a verified drop-in for skipPartiallyExpanded = true.
    val sheet = @Suppress("DEPRECATION") rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val hiddenBars = rememberHiddenBars()
    val list = rememberLazyListState()
    LaunchedEffect(query) { list.requestScrollToItem(0) }
    val hints = remember(names.isEmpty()) { pickSearchHints(names) }
    // The option is opened under the sheet, and the sheet goes down over it.
    val open: (SettingsSearchEntry) -> Unit = { entry ->
        keyboard?.hide()
        onOpen(entry)
        scope.launch { sheet.hide() }.invokeOnCompletion { onDismiss() }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = Modifier.themePattern(RectangleShape),
        sheetState = sheet,
        // Over the whole screen: cut words of the settings beside it would only be in the way.
        sheetMaxWidth = Dp.Unspecified,
        shape = RectangleShape,
        containerColor = MaterialTheme.colorScheme.background
    ) {
        KeepBarsHidden(hiddenBars or WindowInsetsCompat.Type.statusBars())
        SheetBackHandler { scope.launch { sheet.hide() }.invokeOnCompletion { onDismiss() } }
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .align(Alignment.CenterHorizontally)
                .widthIn(max = 840.dp)
                .fillMaxWidth()
        ) {
            SettingsSearchField(
                query = query,
                onQueryChange = onQueryChange,
                modifier = Modifier.padding(horizontal = ScreenHorizontalPadding)
            )
            FadingLazyColumn(
                state = list,
                modifier = Modifier.fillMaxWidth().weight(1f).imePadding(),
                contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when {
                    query.isNotBlank() && hits.isEmpty() -> item(key = "empty") { SettingsSearchCard { SettingsSearchEmpty() } }
                    query.isNotBlank() -> items(hits, key = { it.ref }) { SettingsSearchResult(it, open) }
                    recent.isEmpty() -> item(key = "hint") { SettingsSearchHint(hints, onTry = onQueryChange) }
                    else -> {
                        item(key = "recent") {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(R.string.settings_search_recent),
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onBackground,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = onForgetRecent) { Text(stringResource(R.string.settings_search_recent_clear)) }
                            }
                        }
                        items(recent, key = { it.ref }) { entry -> SettingsSearchResult(entry, open) }
                    }
                }
            }
        }
    }
}

/** A few names to try, short enough for a chip. */
internal fun pickSearchHints(names: List<String>, random: Random = Random.Default): List<String> =
    names.filter { it.length in 4..32 }.distinct().shuffled(random).take(4)

/** Before anything is typed: what can be looked for, with a few names to start from. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsSearchHint(names: List<String>, onTry: (String) -> Unit) {
    SettingsSearchCard {
        SettingsSearchMessage(
            icon = Icons.Rounded.Search,
            title = stringResource(R.string.settings_search_start_title),
            text = stringResource(R.string.settings_search_start_hint)
        )
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
        ) {
            for (text in names) {
                FilterChip(
                    selected = false,
                    onClick = { onTry(text) },
                    label = { Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    colors = premiumFilterChipColors()
                )
            }
        }
    }
}

@Composable
private fun SettingsSearchCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = ScreenHorizontalPadding),
        shape = neonShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        border = cardOutline()
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, content = content)
    }
}

/** The search box: ready to type in as soon as it opens. */
@Composable
private fun SettingsSearchField(query: String, onQueryChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    LaunchedEffect(Unit) {
        focus.requestFocus()
        keyboard?.show()
    }
    val colors = MaterialTheme.colorScheme
    // A query put in from outside has the cursor after it, ready for more letters.
    var field by remember { mutableStateOf(TextFieldValue(query, TextRange(query.length))) }
    if (field.text != query) field = TextFieldValue(query, TextRange(query.length))
    OutlinedTextField(
        value = field,
        onValueChange = {
            field = it
            if (it.text != query) onQueryChange(it.text)
        },
        modifier = modifier
            .fillMaxWidth()
            .focusRequester(focus)
            .onPreviewKeyEvent { event ->
                // One line of text has no use for Down; without this a remote could not leave it.
                event.key == Key.DirectionDown && event.type == KeyEventType.KeyDown && focusManager.moveFocus(FocusDirection.Down)
            },
        singleLine = true,
        shape = neonShape(18.dp),
        placeholder = {
            Text(
                text = stringResource(R.string.settings_search_placeholder),
                color = colors.onSurfaceVariant.copy(alpha = 0.7f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = colors.primary) },
        trailingIcon = if (query.isEmpty()) null else {
            {
                IconButton(onClick = { onQueryChange(""); focus.requestFocus() }) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.home_search_clear),
                        tint = colors.onSurfaceVariant
                    )
                }
            }
        },
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = colors.primary.copy(alpha = 0.6f),
            unfocusedBorderColor = colors.outlineVariant.copy(alpha = 0.5f),
            focusedContainerColor = colors.surfaceVariant.copy(alpha = 0.25f),
            unfocusedContainerColor = colors.surfaceVariant.copy(alpha = 0.25f)
        )
    )
}

/** One found option: its name and where it is. */
@Composable
private fun SettingsSearchResult(entry: SettingsSearchEntry, onOpen: (SettingsSearchEntry) -> Unit) {
    val shape = neonShape(18.dp)
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        shape = shape,
        border = cardOutline(),
        color = colors.surfaceVariant.copy(alpha = 0.3f),
        onClick = rememberDebouncedClick { onOpen(entry) }
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(neonShape(12.dp))
                    .background(colors.primary.copy(alpha = 0.1f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(entry.tab.icon(), contentDescription = null, tint = colors.primary, modifier = Modifier.size(20.dp))
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(text = entry.title, style = MaterialTheme.typography.bodyLarge, color = colors.onSurface)
                Text(
                    text = entry.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun SettingsSearchEmpty() {
    SettingsSearchMessage(
        icon = Icons.Rounded.SearchOff,
        title = stringResource(R.string.settings_search_no_results),
        text = stringResource(R.string.settings_search_no_results_hint)
    )
}

@Composable
private fun SettingsSearchMessage(icon: ImageVector, title: String, text: String) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .padding(bottom = 8.dp)
                .size(88.dp)
                .background(colors.primary.copy(alpha = 0.07f), CircleShape)
                .padding(12.dp)
                .background(colors.primary.copy(alpha = 0.13f), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = colors.primary, modifier = Modifier.size(32.dp))
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = colors.onSurface,
            textAlign = TextAlign.Center
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}
