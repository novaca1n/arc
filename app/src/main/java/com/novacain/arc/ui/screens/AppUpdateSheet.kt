package com.novacain.arc.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.novacain.arc.ui.components.ReleaseNotesText
import com.novacain.arc.ui.components.formatBytes
import com.novacain.arc.ui.state.AppUpdateUiState
import com.novacain.arc.ui.state.UpdateDownloadState
import com.novacain.arc.update.AppRelease

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun AppUpdateSheet(
    state: AppUpdateUiState,
    release: AppRelease,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onInstall: () -> Unit,
    onOpenPermission: () -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val subtitle = buildList {
        if (release.prerelease) add("Pre-release")
        if (release.apkSizeBytes > 0L) add(formatBytes(release.apkSizeBytes))
        if (state.currentVersion.isNotBlank()) add("current v${state.currentVersion}")
    }.joinToString(" · ")

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        dragHandle = { BottomSheetDefaults.DragHandle() },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "arc ${release.tag}",
                    style = MaterialTheme.typography.headlineSmall,
                    color = colors.onSurface,
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = colors.surfaceContainerHigh,
                shape = RoundedCornerShape(18.dp),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "What's new",
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.onSurface,
                    )
                    if (release.body.isBlank()) {
                        Text(
                            text = "No release notes.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 320.dp)
                                .verticalScroll(rememberScrollState()),
                        ) {
                            ReleaseNotesText(body = release.body)
                        }
                    }
                }
            }

            when (val download = state.download) {
                UpdateDownloadState.Idle -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(onClick = onDismiss) {
                            Text("Later")
                        }
                        Button(onClick = onDownload) {
                            Text("Download and install")
                        }
                    }
                }

                is UpdateDownloadState.Downloading -> {
                    val total = download.total
                    val hasTotal = total > 0L
                    val fraction = if (hasTotal) {
                        (download.downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (hasTotal) {
                            LinearWavyProgressIndicator(
                                progress = { fraction },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            LinearWavyProgressIndicator(
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val progressText = if (hasTotal) {
                                val pct = ((download.downloaded * 100L) / total).toInt().coerceIn(0, 100)
                                "${formatBytes(download.downloaded)} of ${formatBytes(total)} · $pct%"
                            } else {
                                "Downloading ${formatBytes(download.downloaded)}…"
                            }
                            Text(
                                text = progressText,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                            TextButton(onClick = onCancel) {
                                Text("Cancel")
                            }
                        }
                    }
                }

                is UpdateDownloadState.Ready -> {
                    if (state.awaitingInstallPermission) {
                        Text(
                            text = "Allow arc to install unknown apps, then return here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(onClick = onDismiss) {
                            Text("Later")
                        }
                        if (state.awaitingInstallPermission) {
                            Button(onClick = onOpenPermission) {
                                Text("Open settings")
                            }
                        } else {
                            Button(onClick = onInstall) {
                                Text("Install")
                            }
                        }
                    }
                }

                is UpdateDownloadState.Failed -> {
                    Text(
                        text = download.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.error,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(onClick = onDismiss) {
                            Text("Later")
                        }
                        Button(onClick = onDownload) {
                            Text("Retry")
                        }
                    }
                }
            }
        }
    }
}
