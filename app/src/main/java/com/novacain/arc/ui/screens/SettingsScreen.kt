package com.novacain.arc.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.novacain.arc.R
import com.novacain.arc.ui.components.ArcSegmentedGroup
import com.novacain.arc.ui.components.ArcSegmentedRow
import com.novacain.arc.ui.state.AppUpdateUiState
import com.novacain.arc.ui.state.PluginUpdateUiState
import com.novacain.arc.ui.state.UpdateCheckStatus

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsScreen(
    state: AppUpdateUiState,
    isBackupBusy: Boolean,
    onBack: () -> Unit,
    onToggleAutoCheck: (Boolean) -> Unit,
    onCheckNow: () -> Unit,
    onExportSettings: () -> Unit,
    onImportSettings: () -> Unit,
    pluginUpdateState: PluginUpdateUiState = PluginUpdateUiState(),
    onOpenPluginUpdates: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val isChecking = state.checkStatus == UpdateCheckStatus.Checking || pluginUpdateState.isChecking

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        painter = painterResource(R.drawable.ic_arrow_back),
                        contentDescription = "Back",
                        tint = colors.onSurface,
                    )
                }
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.headlineSmall,
                    color = colors.onSurface,
                )
            }

            Text(
                text = "Updates",
                style = MaterialTheme.typography.labelLarge,
                color = colors.primary,
                modifier = Modifier.padding(horizontal = 8.dp),
            )

            val pluginUpdatesCount = pluginUpdateState.availableUpdates.size
            val pluginUpdatesLabel = "$pluginUpdatesCount plugin update" +
                if (pluginUpdatesCount == 1) "" else "s"
            val checkSubtitle = when {
                isChecking -> "Checking…"
                state.available != null -> "arc ${state.available.tag} available"
                state.checkStatus is UpdateCheckStatus.Failed -> state.checkStatus.message
                pluginUpdateState.lastError != null && state.checkStatus == UpdateCheckStatus.UpToDate ->
                    "App up to date · ${pluginUpdateState.lastError}"
                state.checkStatus == UpdateCheckStatus.UpToDate && pluginUpdatesCount > 0 ->
                    "App up to date · $pluginUpdatesLabel available"
                state.checkStatus == UpdateCheckStatus.UpToDate -> "Everything is up to date"
                pluginUpdatesCount > 0 ->
                    "$pluginUpdatesLabel available · Current v${state.currentVersion}"
                else -> "Current version v${state.currentVersion}"
            }

            ArcSegmentedGroup {
                ArcSegmentedRow(
                    title = "Auto-check for updates",
                    description = "Look for new arc releases on GitHub in the background",
                    index = 0,
                    count = 2,
                    trailing = {
                        Switch(
                            checked = state.autoCheckEnabled,
                            onCheckedChange = onToggleAutoCheck,
                        )
                    },
                    onClick = { onToggleAutoCheck(!state.autoCheckEnabled) },
                )
                ArcSegmentedRow(
                    title = "Check for updates",
                    subtitle = checkSubtitle,
                    index = 1,
                    count = 2,
                    enabled = !isChecking,
                    trailing = {
                        when {
                            isChecking -> {
                                LoadingIndicator(modifier = Modifier.size(18.dp))
                            }
                            state.available == null && pluginUpdatesCount > 0 -> {
                                TextButton(onClick = onOpenPluginUpdates) {
                                    Text("View")
                                }
                            }
                            else -> {
                                Icon(
                                    painter = painterResource(R.drawable.ic_refresh),
                                    contentDescription = null,
                                    tint = colors.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    },
                    onClick = onCheckNow,
                )
            }

            Text(
                text = "Backup & restore",
                style = MaterialTheme.typography.labelLarge,
                color = colors.primary,
                modifier = Modifier.padding(horizontal = 8.dp),
            )

            ArcSegmentedGroup {
                ArcSegmentedRow(
                    title = "Export settings",
                    subtitle = "Save app and plugin settings to a JSON file",
                    index = 0,
                    count = 2,
                    enabled = !isBackupBusy,
                    trailing = {
                        Icon(
                            painter = painterResource(R.drawable.ic_backup_export),
                            contentDescription = null,
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                    onClick = onExportSettings,
                )
                ArcSegmentedRow(
                    title = "Import settings",
                    subtitle = "Restore settings from a JSON backup",
                    index = 1,
                    count = 2,
                    enabled = !isBackupBusy,
                    trailing = {
                        Icon(
                            painter = painterResource(R.drawable.ic_backup_import),
                            contentDescription = null,
                            tint = colors.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                    onClick = onImportSettings,
                )
            }
        }
    }
}
