// SPDX-FileCopyrightText: 2026 EmuCore Team
// SPDX-License-Identifier: GPL-2.0-or-later

package com.sbro.emucoreh.ui.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.viewmodel.compose.viewModel
import com.sbro.emucoreh.R
import com.sbro.emucoreh.core.LocalTvUiEnvironment
import com.sbro.emucoreh.ui.common.focusFrame
import com.sbro.emucoreh.ui.common.tvReadable
import com.sbro.emucoreh.ui.theme.ScreenHorizontalPadding
import com.sbro.emucoreh.ui.theme.neon.neonShape
import com.sbro.emucoreh.ui.theme.style.Surface

internal fun LazyListScope.updatesTab(uiState: SettingsUiState, viewModel: SettingsViewModel) {
    settingsPart("updates") {
        AppUpdateTab(
            state = uiState.appUpdate,
            onLoadReleaseHistory = { force -> viewModel.loadAppReleaseHistory(showErrors = true, force = force) }
        )
    }
}

internal fun LazyListScope.aboutTab(uiState: SettingsUiState) {
    settingsPart("about") { AboutSection(uiState) }
}

@Composable
private fun AboutSection(uiState: SettingsUiState) {
    SettingsSection(title = stringResource(R.string.settings_about)) {
        SettingsItem(
            icon = Icons.Rounded.Info,
            label = stringResource(R.string.settings_version),
            value = uiState.appVersion,
            onClick = { }
        )
        SettingsItem(
            icon = Icons.Rounded.Memory,
            label = stringResource(R.string.settings_emulator_core),
            value = "ECH",
            onClick = { }
        )
        AboutNote(
            title = stringResource(R.string.settings_about_app),
            body = stringResource(R.string.settings_about_app_desc)
        )
        AboutNote(
            title = stringResource(R.string.settings_about_studio),
            body = stringResource(R.string.settings_about_studio_desc)
        )
        AboutNote(
            title = stringResource(R.string.settings_about_website),
            body = stringResource(R.string.settings_about_website_desc),
            linkLabel = stringResource(R.string.settings_about_website_link),
            linkUrl = stringResource(R.string.settings_about_website_url)
        )
        AboutNote(
            title = stringResource(R.string.settings_about_app_source),
            body = stringResource(R.string.settings_about_app_source_desc),
            linkLabel = stringResource(R.string.settings_about_app_source_link),
            linkUrl = stringResource(R.string.settings_about_app_source_url)
        )
        AboutNote(
            title = stringResource(R.string.settings_about_support_project),
            body = stringResource(R.string.settings_about_support_project_desc),
            linkLabel = stringResource(R.string.settings_about_support_project_link),
            linkUrl = stringResource(R.string.settings_about_support_project_url)
        )
        AboutNote(
            title = stringResource(R.string.settings_about_more_apps),
            body = stringResource(R.string.settings_about_more_apps_desc),
            linkLabel = stringResource(R.string.settings_about_more_apps_link),
            linkUrl = stringResource(R.string.settings_about_more_apps_url)
        )
    }
}

@Composable
private fun AboutNote(
    title: String,
    body: String,
    linkLabel: String? = null,
    linkUrl: String? = null
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    // With a remote the whole card is the link.
    val tv = LocalTvUiEnvironment.current.enabled
    val shape = neonShape(18.dp)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = ScreenHorizontalPadding, vertical = 4.dp)
            .then(
                if (tv && linkUrl != null) {
                    Modifier.focusFrame(shape).clickable(interactionSource = null, indication = null) { uriHandler.openUri(linkUrl) }
                } else {
                    Modifier.tvReadable(shape)
                }
            ),
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.24f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.62f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!linkLabel.isNullOrBlank() && !linkUrl.isNullOrBlank()) {
                Text(
                    text = linkLabel,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                    color = MaterialTheme.colorScheme.primary,
                    textDecoration = TextDecoration.Underline,
                    modifier = if (tv) Modifier else Modifier.clickable { openUriInChrome(context, linkUrl) }
                )
            }
        }
    }
}

private fun openUriInChrome(context: android.content.Context, url: String) {
    val uri = url.toUri()
    val chromeIntent = Intent(Intent.ACTION_VIEW, uri).apply {
        setPackage("com.android.chrome")
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    val fallbackIntent = Intent(Intent.ACTION_VIEW, uri).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        context.startActivity(chromeIntent)
    } catch (_: ActivityNotFoundException) {
        context.startActivity(fallbackIntent)
    }
}
