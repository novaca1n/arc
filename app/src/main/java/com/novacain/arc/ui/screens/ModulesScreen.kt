package com.novacain.arc.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.novacain.arc.R
import com.novacain.arc.runtime.pkg.TrustLevel
import com.novacain.arc.ui.components.ArcSegmentedRow
import com.novacain.arc.ui.components.HostRestartBanner
import com.novacain.arc.ui.state.InstalledModuleItem
import com.novacain.arc.ui.state.ModulesUiState

@Composable
fun InstalledPluginsTab(
    state: ModulesUiState,
    onOpenPluginSettings: (InstalledModuleItem) -> Unit,
    onTogglePlugin: (String, Boolean) -> Unit,
    onUninstallPlugin: (String, Boolean) -> Unit,
    onResetGuard: (InstalledModuleItem) -> Unit,
    onRestartHosts: () -> Unit,
    onDismissRestartBanner: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    var uninstallTarget by remember { mutableStateOf<InstalledModuleItem?>(null) }
    var clearData by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (state.modules.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "No plugins installed yet",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                itemsIndexed(
                    items = state.modules,
                    key = { _, item -> item.pluginId },
                ) { index, item ->
                    val trustTag = when (item.trustLevel) {
                        TrustLevel.OFFICIAL -> "Official"
                        TrustLevel.TOFU -> "TOFU"
                        TrustLevel.UNVERIFIED_DEV -> "Dev"
                    }
                    val subtitle = buildString {
                        append("v${item.version} · $trustTag · ${item.targets.joinToString { it.substringAfterLast('.') }}")
                        if (item.guardTripped) {
                            append("\nGuard tripped${item.guardSummary?.let { ": $it" } ?: ""}")
                        }
                    }
                    ArcSegmentedRow(
                        title = item.name,
                        description = item.description.takeIf { it.isNotBlank() },
                        subtitle = subtitle,
                        subtitleMaxLines = if (item.guardTripped) 3 else 1,
                        index = index,
                        count = state.modules.size,
                        enabled = !state.busy,
                        isOfficialVerified = item.trustLevel == TrustLevel.OFFICIAL,
                        badgeText = if (item.guardTripped) "Guard" else null,
                        badgeIsWarning = item.guardTripped,
                        trailing = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (item.guardTripped) {
                                    TextButton(onClick = { onResetGuard(item) }, enabled = !state.busy) {
                                        Text("Reset")
                                    }
                                }
                                IconButton(
                                    onClick = {
                                        clearData = false
                                        uninstallTarget = item
                                    },
                                    enabled = !state.busy,
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_delete),
                                        contentDescription = "Uninstall",
                                        tint = colors.error,
                                        modifier = Modifier.size(19.dp),
                                    )
                                }
                                Switch(
                                    checked = item.enabled,
                                    onCheckedChange = { onTogglePlugin(item.pluginId, it) },
                                    enabled = !state.busy,
                                )
                            }
                        },
                        onClick = if (item.hasUiSchema || item.primaryActivityClass != null) {
                            { onOpenPluginSettings(item) }
                        } else null,
                    )
                }
            }
        }

        state.pendingRestartPlan?.let { plan ->
            HostRestartBanner(
                restartPlan = plan,
                busy = state.busy,
                onRestartHosts = onRestartHosts,
                onDismiss = onDismissRestartBanner,
            )
        }
    }

    uninstallTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { uninstallTarget = null },
            title = { Text("Uninstall ${target.name}?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Removes ${target.pluginId} and clears its TOFU key pin.")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = clearData, onCheckedChange = { clearData = it })
                        Text("Also delete plugin settings and blobs", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { uninstallTarget = null }) { Text("Cancel") }
            },
            confirmButton = {
                TextButton(onClick = {
                    val id = target.pluginId
                    uninstallTarget = null
                    onUninstallPlugin(id, clearData)
                }) { Text("Uninstall", color = colors.error) }
            },
        )
    }
}
