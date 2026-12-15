package com.novacain.arc.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.novacain.arc.core.patch.InjectorMode
import com.novacain.arc.R
import com.novacain.arc.ui.components.ArcSegmentedGroup
import com.novacain.arc.ui.components.ArcSegmentedRow
import com.novacain.arc.ui.state.HomeUiState
import com.novacain.arc.update.AppRelease

private enum class HomeConfirmAction {
    RESTART_SYSTEMUI,
    UNPATCH,
    WINDOW_BLUR,
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun HomeScreen(
    state: HomeUiState,
    onOpenPlugins: () -> Unit,
    onPatch: () -> Unit,
    onUnpatch: () -> Unit,
    onRestartSystemUi: () -> Unit,
    onClearSafeMode: () -> Unit,
    onClearKillSwitch: () -> Unit,
    onInstallWindowBlur: () -> Unit,
    onDismissPatchDialog: () -> Unit,
    onBuildDiagnostics: () -> String,
    onShowMessage: (String) -> Unit,
    updateBanner: AppRelease? = null,
    onOpenUpdate: () -> Unit = {},
    onDismissUpdate: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    pluginUpdateCount: Int = 0,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    var confirmAction by remember { mutableStateOf<HomeConfirmAction?>(null) }

    val saveDiagnosticsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            val report = onBuildDiagnostics()
            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(report.toByteArray(Charsets.UTF_8))
            }
        }.onSuccess {
            onShowMessage("Diagnostics saved")
        }.onFailure {
            onShowMessage("Failed to save diagnostics")
        }
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        val topSpace = (maxHeight * 0.08f).coerceIn(24.dp, 84.dp)
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(top = topSpace, bottom = 28.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "arc",
                        color = colors.onSurface,
                        style = MaterialTheme.typography.displayLarge.copy(
                            fontSize = 58.sp,
                            lineHeight = 62.sp,
                        ),
                    )
                    Icon(
                        painter = painterResource(R.drawable.ic_arc_logo),
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(32.dp),
                    )
                }
                val (statusLabel, statusBg, statusFg) = when {
                    state.hooksAlive && (state.patchEnabled == true || state.injectorMode == InjectorMode.LSPOSED) ->
                        Triple("Active", colors.primaryContainer, colors.onPrimaryContainer)
                    state.patchEnabled == true ->
                        Triple("Patched", colors.secondaryContainer, colors.onSecondaryContainer)
                    !state.rootGranted ->
                        Triple("Root needed", colors.surfaceContainerHigh, colors.onSurfaceVariant)
                    state.injectorMode == InjectorMode.LSPOSED ->
                        Triple("LSPosed", colors.secondaryContainer, colors.onSecondaryContainer)
                    state.patchEnabled == null && state.injectorMode == InjectorMode.VECTOR ->
                        Triple("Status unknown", colors.surfaceContainerHigh, colors.onSurfaceVariant)
                    else ->
                        Triple("Ready", colors.surfaceContainerHigh, colors.onSurfaceVariant)
                }
                Surface(color = statusBg, shape = RoundedCornerShape(14.dp)) {
                    Text(
                        text = statusLabel,
                        color = statusFg,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            if (state.deviceLine.isNotBlank()) {
                Text(
                    text = state.deviceLine,
                    color = colors.onSurface,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            if (state.versionLine.isNotBlank()) {
                Text(
                    text = state.versionLine,
                    color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (!state.compatibilityWarning.isNullOrBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Untested: ${state.compatibilityWarning}",
                    color = colors.tertiary,
                    style = MaterialTheme.typography.bodySmall,
                )
            }

            AnimatedVisibility(visible = updateBanner != null) {
                if (updateBanner != null) {
                    Column {
                        Spacer(Modifier.height(16.dp))
                        AppUpdateBanner(
                            release = updateBanner,
                            onOpen = onOpenUpdate,
                            onDismiss = onDismissUpdate,
                        )
                    }
                }
            }

            if (state.safeModeEvents.isNotEmpty() || state.systemServerKillSwitch?.active == true) {
                Spacer(Modifier.height(20.dp))
                RecoveryCard(
                    state = state,
                    busy = state.busy,
                    onClearSafeMode = onClearSafeMode,
                    onClearKillSwitch = onClearKillSwitch,
                )
            }

            Spacer(Modifier.height(22.dp))

            PatchPillButton(
                patchEnabled = state.patchEnabled,
                manualSetup = state.injectorMode == InjectorMode.LSPOSED,
                hooksAlive = state.hooksAlive,
                busy = state.busy,
                onClick = onPatch,
            )

            Spacer(Modifier.height(20.dp))

            val effectiveUpdates = maxOf(state.availableUpdatesCount, pluginUpdateCount)
            val updatesLabel = "$effectiveUpdates update" +
                if (effectiveUpdates == 1) "" else "s"
            val pluginsSubtitle = when {
                state.installedCount > 0 && effectiveUpdates > 0 ->
                    "${state.installedCount} installed · $updatesLabel"
                state.installedCount > 0 -> "${state.installedCount} installed"
                effectiveUpdates > 0 -> updatesLabel
                else -> null
            }

            val blurStatus = state.windowBlurStatus
            val blurBadge = when {
                blurStatus == null -> "No root"
                blurStatus.arcModuleInstalled && !blurStatus.arcSystemPropValid -> "Broken"
                blurStatus.legacyModuleIds.isNotEmpty() -> "Legacy"
                blurStatus.needsReboot -> "Reboot"
                blurStatus.arcModuleInstalled && blurStatus.blurPropEnabled -> "Active"
                else -> "Not installed"
            }

            val showUnpatch = state.patchEnabled == true
            val rowCount = if (showUnpatch) 6 else 5
            var idx = 0

            ArcSegmentedGroup {
                ArcSegmentedRow(
                    title = "Plugins",
                    subtitle = pluginsSubtitle,
                    index = idx++,
                    count = rowCount,
                    enabled = !state.busy,
                    badgeText = when {
                        state.safeModeEvents.isNotEmpty() -> "Guard"
                        effectiveUpdates > 0 -> updatesLabel
                        else -> null
                    },
                    badgeIsWarning = state.safeModeEvents.isNotEmpty(),
                    leading = { HomeRowIcon(R.drawable.ic_plugins) },
                    trailing = { HomeRowIcon(R.drawable.ic_chevron_right, sizeDp = 20) },
                    onClick = onOpenPlugins,
                )
                ArcSegmentedRow(
                    title = "Window Blur",
                    index = idx++,
                    count = rowCount,
                    enabled = !state.busy,
                    badgeText = blurBadge,
                    badgeIsWarning = blurStatus != null && (
                        (blurStatus.arcModuleInstalled && !blurStatus.arcSystemPropValid) ||
                            blurStatus.legacyModuleIds.isNotEmpty()
                        ),
                    leading = { HomeRowIcon(R.drawable.ic_blur) },
                    onClick = { confirmAction = HomeConfirmAction.WINDOW_BLUR },
                )
                ArcSegmentedRow(
                    title = "Restart SystemUI",
                    index = idx++,
                    count = rowCount,
                    enabled = !state.busy,
                    leading = { HomeRowIcon(R.drawable.ic_restart) },
                    onClick = { confirmAction = HomeConfirmAction.RESTART_SYSTEMUI },
                )
                if (showUnpatch) {
                    ArcSegmentedRow(
                        title = "Unpatch",
                        index = idx++,
                        count = rowCount,
                        enabled = !state.busy,
                        leading = { HomeRowIcon(R.drawable.ic_unpatch) },
                        onClick = { confirmAction = HomeConfirmAction.UNPATCH },
                    )
                }
                ArcSegmentedRow(
                    title = "Save diagnostics",
                    index = idx++,
                    count = rowCount,
                    enabled = !state.busy,
                    leading = { HomeRowIcon(R.drawable.ic_diagnostics) },
                    onClick = { saveDiagnosticsLauncher.launch("arc-diagnostics.txt") },
                )
                ArcSegmentedRow(
                    title = "Settings",
                    index = idx,
                    count = rowCount,
                    enabled = !state.busy,
                    leading = { HomeRowIcon(R.drawable.ic_tune) },
                    trailing = { HomeRowIcon(R.drawable.ic_chevron_right, sizeDp = 20) },
                    onClick = onOpenSettings,
                )
            }
        }
    }

    if (state.patchDialogTitle != null) {
        PatchProgressDialog(
            title = state.patchDialogTitle,
            lines = state.patchLog,
            done = state.patchDialogDone,
            onDismiss = onDismissPatchDialog,
        )
    }

    confirmAction?.let { action ->
        val (title, body, confirmLabel) = when (action) {
            HomeConfirmAction.RESTART_SYSTEMUI -> Triple(
                "Restart SystemUI",
                "SystemUI will briefly restart to reload active hooks.",
                "Restart",
            )
            HomeConfirmAction.UNPATCH -> Triple(
                "Unpatch",
                "Disable arc in Vector and restart host processes?",
                "Unpatch",
            )
            HomeConfirmAction.WINDOW_BLUR -> Triple(
                "arc: Window Blur",
                if (state.windowBlurStatus?.legacyModuleIds?.isNotEmpty() == true) {
                    "Install arc: Window Blur and remove legacy modules (${state.windowBlurStatus.legacyModuleIds.joinToString()})?"
                } else {
                    "Install arc: Window Blur Magisk/KernelSU/APatch module? A reboot is required afterwards."
                },
                "Install",
            )
        }
        AlertDialog(
            onDismissRequest = { confirmAction = null },
            title = { Text(title) },
            text = { Text(body) },
            dismissButton = { TextButton(onClick = { confirmAction = null }) { Text("Cancel") } },
            confirmButton = {
                TextButton(onClick = {
                    confirmAction = null
                    when (action) {
                        HomeConfirmAction.RESTART_SYSTEMUI -> onRestartSystemUi()
                        HomeConfirmAction.UNPATCH -> onUnpatch()
                        HomeConfirmAction.WINDOW_BLUR -> onInstallWindowBlur()
                    }
                }) { Text(confirmLabel) }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PatchPillButton(
    patchEnabled: Boolean?,
    manualSetup: Boolean,
    hooksAlive: Boolean,
    busy: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.97f else 1f,
        animationSpec = spring(stiffness = 520f),
        label = "patchScale",
    )
    val isFullyActive = (patchEnabled == true || manualSetup) && hooksAlive
    val container = if (isFullyActive) colors.secondaryContainer else colors.primaryContainer
    val contentColor = if (isFullyActive) colors.onSecondaryContainer else colors.onPrimaryContainer
    val label = when {
        busy -> "Working…"
        manualSetup -> "Manage in LSPosed"
        isFullyActive -> "Patch active"
        patchEnabled == true -> "Re-apply patch"
        else -> "Patch"
    }

    Button(
        onClick = onClick,
        enabled = !busy,
        interactionSource = interaction,
        shapes = ButtonDefaults.shapes(
            shape = RoundedCornerShape(28.dp),
            pressedShape = RoundedCornerShape(16.dp),
        ),
        colors = ButtonDefaults.buttonColors(
            containerColor = container,
            contentColor = contentColor,
            disabledContainerColor = colors.surfaceContainerHigh,
            disabledContentColor = colors.onSurfaceVariant,
        ),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .scale(scale),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (busy) {
                LoadingIndicator(modifier = Modifier.size(22.dp), color = colors.onSurface)
            } else {
                Icon(
                    painter = painterResource(if (isFullyActive) R.drawable.ic_lock else R.drawable.ic_shield),
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(20.dp),
                )
            }
            AnimatedContent(
                targetState = label,
                transitionSpec = { (fadeIn() togetherWith fadeOut()) using SizeTransform(clip = false) },
                contentAlignment = Alignment.Center,
                label = "patchLabel",
            ) { text ->
                Text(
                    text = text,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

@Composable
private fun HomeRowIcon(resId: Int, sizeDp: Int = 21) {
    Icon(
        painter = painterResource(resId),
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(sizeDp.dp),
    )
}
