package com.novacain.arc.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.novacain.arc.R
import com.novacain.arc.runtime.pkg.TrustLevel
import com.novacain.arc.ui.components.ReleaseNotesText
import com.novacain.arc.ui.components.TrustBadge
import com.novacain.arc.ui.components.VerifiedRepositoryIcon
import com.novacain.arc.core.store.OfficialRepository
import com.novacain.arc.ui.state.PendingInstall

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun InstallConfirmSheet(
    pending: PendingInstall,
    busy: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val inspection = pending.inspection
    val colors = MaterialTheme.colorScheme
    val blockedByKeyMismatch = inspection.keyMismatch != null

    ModalBottomSheet(
        onDismissRequest = { if (!busy) onDismiss() },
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = inspection.name,
                        style = MaterialTheme.typography.headlineSmall,
                        color = colors.onSurface,
                    )
                    Text(
                        text = "${inspection.pluginId} · v${inspection.version} (${inspection.versionCode})",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
                TrustBadge(trustLevel = inspection.trustLevel)
            }

            if (inspection.description.isNotBlank()) {
                Text(
                    text = inspection.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
            }

            if (pending.isOfficialVerified) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(OfficialRepository.NAME, style = MaterialTheme.typography.bodyMedium)
                    VerifiedRepositoryIcon()
                }
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = colors.surfaceContainerHigh,
                shape = RoundedCornerShape(18.dp),
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = "Targets: ${inspection.targets.joinToString()}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurface,
                    )
                    val keyFp = inspection.keyFingerprint
                    if (inspection.trustLevel == TrustLevel.TOFU && !keyFp.isNullOrBlank() && !blockedByKeyMismatch) {
                        val short = if (keyFp.length > 16) "${keyFp.take(16)}…" else keyFp
                        Text(
                            text = "TOFU key: $short",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                        )
                    }
                    if (inspection.trustLevel == TrustLevel.UNVERIFIED_DEV) {
                        Text(
                            text = "Unsigned package allowed via Dev Mode.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.tertiary,
                        )
                    }
                    if (inspection.isUpdate) {
                        Text(
                            text = "Updates installed versionCode ${inspection.installedVersionCode} → ${inspection.versionCode}",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.primary,
                        )
                    }
                }
            }

            if (inspection.isUpdate && !pending.changelog.isNullOrBlank()) {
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
                        ReleaseNotesText(body = pending.changelog)
                    }
                }
            }

            if (inspection.requiresSystemServer) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = colors.errorContainer,
                    shape = RoundedCornerShape(18.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_warning),
                            contentDescription = null,
                            tint = colors.onErrorContainer,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = "Targets system_server (android). A crash may trigger the kill-switch and require a reboot.",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = colors.onErrorContainer,
                        )
                    }
                }
            }

            if (inspection.isDowngrade) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = colors.tertiaryContainer,
                    shape = RoundedCornerShape(18.dp),
                ) {
                    Text(
                        text = "Warning: downgrading from versionCode ${inspection.installedVersionCode} to ${inspection.versionCode}.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onTertiaryContainer,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }

            inspection.keyMismatch?.let { mismatch ->
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    color = colors.errorContainer,
                    shape = RoundedCornerShape(18.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "TOFU KeyMismatch — installation blocked",
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.onErrorContainer,
                        )
                        val expShort = if (mismatch.expectedFingerprint.length > 12) {
                            "${mismatch.expectedFingerprint.take(12)}…"
                        } else {
                            mismatch.expectedFingerprint
                        }
                        val actShort = if (mismatch.actualFingerprint.length > 12) {
                            "${mismatch.actualFingerprint.take(12)}…"
                        } else {
                            mismatch.actualFingerprint
                        }
                        Text(
                            text = "Pinned key ($expShort) differs from package key ($actShort). Uninstall the existing plugin first.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onErrorContainer,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onDismiss, enabled = !busy) {
                    Text("Cancel")
                }
                Button(
                    onClick = onConfirm,
                    enabled = !busy && !blockedByKeyMismatch,
                    colors = if (inspection.requiresSystemServer) {
                        ButtonDefaults.buttonColors(
                            containerColor = colors.error,
                            contentColor = colors.onError,
                        )
                    } else {
                        ButtonDefaults.buttonColors()
                    },
                ) {
                    if (busy) {
                        LoadingIndicator(modifier = Modifier.size(18.dp))
                    } else {
                        Text(if (inspection.isUpdate) "Update" else "Install")
                    }
                }
            }
        }
    }
}
