package com.novacain.arc.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.novacain.arc.R
import com.novacain.arc.core.store.BatchUpdateResult
import com.novacain.arc.core.store.CatalogItem
import com.novacain.arc.core.store.PackageUpdateResult
import com.novacain.arc.core.store.PluginCategory
import com.novacain.arc.runtime.pkg.ArcPackageReader
import com.novacain.arc.ui.state.InstalledModuleItem
import com.novacain.arc.ui.state.ModulesUiState
import com.novacain.arc.ui.state.StoreUiState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class PluginsTab {
    INSTALLED,
    CATALOG,
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PluginsScreen(
    activeTab: PluginsTab,
    onSelectTab: (PluginsTab) -> Unit,
    modulesState: ModulesUiState,
    storeState: StoreUiState,
    onBack: () -> Unit,
    onOpenPluginSettings: (InstalledModuleItem) -> Unit,
    onTogglePlugin: (String, Boolean) -> Unit,
    onUninstallPlugin: (String, Boolean) -> Unit,
    onResetGuard: (InstalledModuleItem) -> Unit,
    onRestartModuleHosts: () -> Unit,
    onDismissModuleRestartBanner: () -> Unit,
    onRefreshCatalog: () -> Unit,
    onSelectCategory: (PluginCategory?) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onInspectRepoItem: (CatalogItem) -> Unit,
    onImportLocalArchive: (ByteArray, String) -> Unit,
    onUpdateAll: () -> Unit,
    onDismissUpdateReport: () -> Unit,
    onConfirmInstall: () -> Unit,
    onDismissInstall: () -> Unit,
    onShowReposSheet: (Boolean) -> Unit,
    onToggleRepo: (String, Boolean) -> Unit,
    onAddRepo: (String, String) -> String?,
    onRemoveRepo: (String) -> Unit,
    onToggleDevMode: (Boolean) -> Unit,
    onRestartStoreHosts: () -> Unit,
    onDismissStoreRestartBanner: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()

    val importArcLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        val bytes = stream.readNBytes(ArcPackageReader.MAX_ARCHIVE_BYTES + 1)
                        require(bytes.size <= ArcPackageReader.MAX_ARCHIVE_BYTES) { "Archive exceeds 32 MiB" }
                        bytes
                    } ?: error("Cannot open selected file")
                }
            }
            result.onSuccess { bytes ->
                onSelectTab(PluginsTab.CATALOG)
                onImportLocalArchive(bytes, uri.lastPathSegment ?: "local.arc")
            }.onFailure { err ->
                onShowMessage(err.message ?: "Failed to read .arc file")
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        painter = painterResource(R.drawable.ic_arrow_back),
                        contentDescription = "Back",
                        tint = colors.onSurface,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Text(
                    text = "Plugins",
                    style = MaterialTheme.typography.headlineSmall,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { importArcLauncher.launch(arrayOf("*/*")) }) {
                    Icon(
                        painter = painterResource(R.drawable.ic_import),
                        contentDescription = "Import .arc",
                        tint = colors.onSurface,
                        modifier = Modifier.size(21.dp),
                    )
                }
                IconButton(onClick = { onShowReposSheet(true) }) {
                    Icon(
                        painter = painterResource(R.drawable.ic_repo),
                        contentDescription = "Repositories",
                        tint = colors.onSurface,
                        modifier = Modifier.size(21.dp),
                    )
                }
                IconButton(onClick = onRefreshCatalog, enabled = !storeState.isRefreshing) {
                    if (storeState.isRefreshing) {
                        LoadingIndicator(modifier = Modifier.size(20.dp))
                    } else {
                        Icon(
                            painter = painterResource(R.drawable.ic_refresh),
                            contentDescription = "Refresh",
                            tint = colors.onSurface,
                            modifier = Modifier.size(21.dp),
                        )
                    }
                }
            }
        }

        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            val installedCount = modulesState.modules.size
            val installedLabel = if (installedCount > 0) "Installed ($installedCount)" else "Installed"
            SegmentedButton(
                selected = activeTab == PluginsTab.INSTALLED,
                onClick = { onSelectTab(PluginsTab.INSTALLED) },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                label = { Text(installedLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            )
            SegmentedButton(
                selected = activeTab == PluginsTab.CATALOG,
                onClick = { onSelectTab(PluginsTab.CATALOG) },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                label = { Text("Catalog", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            )
        }

        when (activeTab) {
            PluginsTab.INSTALLED -> InstalledPluginsTab(
                state = modulesState,
                onOpenPluginSettings = onOpenPluginSettings,
                onTogglePlugin = onTogglePlugin,
                onUninstallPlugin = onUninstallPlugin,
                onResetGuard = onResetGuard,
                onRestartHosts = onRestartModuleHosts,
                onDismissRestartBanner = onDismissModuleRestartBanner,
                modifier = Modifier.weight(1f),
            )
            PluginsTab.CATALOG -> CatalogPluginsTab(
                state = storeState,
                onRetry = onRefreshCatalog,
                onSelectCategory = onSelectCategory,
                onSearchQueryChange = onSearchQueryChange,
                onInspectRepoItem = onInspectRepoItem,
                onUpdateAll = onUpdateAll,
                onRestartHosts = onRestartStoreHosts,
                onDismissRestartBanner = onDismissStoreRestartBanner,
                modifier = Modifier.weight(1f),
            )
        }
    }

    storeState.pendingInstall?.let { pending ->
        InstallConfirmSheet(
            pending = pending,
            busy = storeState.installingPluginId != null,
            onConfirm = onConfirmInstall,
            onDismiss = onDismissInstall,
        )
    }

    storeState.updateReport?.let { report ->
        PluginUpdateReportDialog(report, onDismissUpdateReport)
    }

    if (storeState.showReposSheet) {
        RepositoriesSheet(
            sources = storeState.sources,
            devMode = storeState.devMode,
            onToggleDevMode = onToggleDevMode,
            onToggleRepo = onToggleRepo,
            onAddRepo = onAddRepo,
            onRemoveRepo = onRemoveRepo,
            onDismiss = { onShowReposSheet(false) },
        )
    }
}


@Composable
private fun PluginUpdateReportDialog(report: BatchUpdateResult, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Updated ${report.updatedCount} of ${report.packages.size}") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                for (result in report.packages) {
                    Column {
                        Text(
                            "${result.update.entry.name} · v${result.update.availableVersion}",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        when (result) {
                            is PackageUpdateResult.Updated -> Text("Updated")
                            is PackageUpdateResult.Failed -> Text(result.error, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Done") } },
    )
}
