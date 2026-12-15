package com.novacain.arc.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.novacain.arc.backup.AndroidBackupGateway
import com.novacain.arc.ui.screens.AppUpdateSheet
import com.novacain.arc.ui.screens.BackupRestoreSheet
import com.novacain.arc.ui.screens.HomeScreen
import com.novacain.arc.ui.screens.PluginSettingsScreen
import com.novacain.arc.ui.screens.PluginsScreen
import com.novacain.arc.ui.screens.PluginsTab
import com.novacain.arc.ui.screens.SettingsScreen
import com.novacain.arc.ui.state.AndroidAppUpdateGateway
import com.novacain.arc.ui.state.AndroidArcServices
import com.novacain.arc.ui.state.AndroidHomeGateway
import com.novacain.arc.ui.state.AndroidModulesGateway
import com.novacain.arc.ui.state.AndroidPluginUpdateGateway
import com.novacain.arc.ui.state.AndroidStoreGateway
import com.novacain.arc.ui.state.AppUpdateViewModel
import com.novacain.arc.ui.state.BackupViewModel
import com.novacain.arc.ui.state.HomeViewModel
import com.novacain.arc.ui.state.ModulesViewModel
import com.novacain.arc.ui.state.PluginUpdateViewModel
import com.novacain.arc.ui.state.StoreViewModel
import com.novacain.arc.ui.theme.ArcAtmosphericBackdrop
import com.novacain.arc.ui.theme.ArcTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface ArcRoute {
    data object Home : ArcRoute
    data object Settings : ArcRoute
    data class Plugins(val initialTab: PluginsTab = PluginsTab.INSTALLED) : ArcRoute
    data class PluginSettings(val pluginId: String) : ArcRoute
}

@Composable
fun ArcApp(
    services: AndroidArcServices,
    incomingArchive: Pair<ByteArray, String>? = null,
    onConsumeIncomingArchive: () -> Unit = {},
) {
    ArcTheme {
        val appScope = rememberCoroutineScope()
        val context = LocalContext.current
        val snackbarHostState = remember { SnackbarHostState() }
        val homeVm = remember(services) { HomeViewModel(AndroidHomeGateway(services), appScope) }
        val storeVm = remember(services) { StoreViewModel(AndroidStoreGateway(services), appScope) }
        val modulesVm = remember(services) { ModulesViewModel(AndroidModulesGateway(services), appScope) }
        val updateVm = remember(services) { AppUpdateViewModel(AndroidAppUpdateGateway(services), appScope) }
        val backupVm = remember(services) { BackupViewModel(AndroidBackupGateway(services), scope = appScope) }
        val pluginUpdateVm = remember(services) { PluginUpdateViewModel(AndroidPluginUpdateGateway(services), scope = appScope) }

        val homeState by homeVm.state.collectAsState()
        val storeState by storeVm.state.collectAsState()
        val modulesState by modulesVm.state.collectAsState()
        val updateState by updateVm.state.collectAsState()
        val backupState by backupVm.state.collectAsState()
        val pluginUpdateState by pluginUpdateVm.state.collectAsState()

        val exportLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.CreateDocument("application/json"),
        ) { uri ->
            if (uri != null) {
                backupVm.exportTo { context.contentResolver.openOutputStream(uri) }
            }
        }

        val importLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.OpenDocument(),
        ) { uri ->
            if (uri != null) {
                backupVm.importFrom { context.contentResolver.openInputStream(uri) }
            }
        }

        val backstack = remember { mutableStateListOf<ArcRoute>(ArcRoute.Home) }
        var activePluginsTab by remember { mutableStateOf(PluginsTab.INSTALLED) }
        val currentRoute = backstack.lastOrNull() ?: ArcRoute.Home

        BackHandler(enabled = backstack.size > 1) {
            backstack.removeAt(backstack.lastIndex)
        }

        LifecycleResumeEffect(Unit) {
            homeVm.refresh()
            modulesVm.refresh()
            storeVm.loadInitial(refreshRemote = false)
            updateVm.onResume()
            onPauseOrDispose {}
        }

        LaunchedEffect(Unit) {
            updateVm.onAppStart()
            pluginUpdateVm.checkOnStartupIfDue()
            storeVm.refreshCatalog()
            runCatching { withContext(Dispatchers.IO) { services.lockscreenClocks.reconcile() } }
                .onFailure { snackbarHostState.showSnackbar(it.message ?: "Could not restore the lock screen clock") }
        }

        LaunchedEffect(incomingArchive) {
            val (bytes, label) = incomingArchive ?: return@LaunchedEffect
            activePluginsTab = PluginsTab.CATALOG
            if (currentRoute !is ArcRoute.Plugins) {
                backstack.add(ArcRoute.Plugins(PluginsTab.CATALOG))
            }
            storeVm.inspectLocalArchive(bytes, label)
            onConsumeIncomingArchive()
        }

        LaunchedEffect(homeState.snackbarMessage) {
            val msg = homeState.snackbarMessage ?: return@LaunchedEffect
            snackbarHostState.showSnackbar(msg)
            homeVm.clearSnackbar()
        }
        LaunchedEffect(storeState.statusMessage) {
            val msg = storeState.statusMessage ?: return@LaunchedEffect
            snackbarHostState.showSnackbar(msg)
            storeVm.clearStatusMessage()
        }
        LaunchedEffect(modulesState.statusMessage) {
            val msg = modulesState.statusMessage ?: return@LaunchedEffect
            snackbarHostState.showSnackbar(msg)
            modulesVm.clearStatusMessage()
        }
        LaunchedEffect(updateState.statusMessage) {
            val msg = updateState.statusMessage ?: return@LaunchedEffect
            snackbarHostState.showSnackbar(msg)
            updateVm.clearStatusMessage()
        }
        LaunchedEffect(backupState.statusMessage) {
            val msg = backupState.statusMessage ?: return@LaunchedEffect
            snackbarHostState.showSnackbar(msg)
            backupVm.clearStatusMessage()
        }

        Box(modifier = Modifier.fillMaxSize()) {
            ArcAtmosphericBackdrop(modifier = Modifier.fillMaxSize())
            Scaffold(
                containerColor = Color.Transparent,
                snackbarHost = { SnackbarHost(snackbarHostState) },
            ) { innerPadding ->
                AnimatedContent(
                    targetState = currentRoute,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    label = "arcRoute",
                ) { route ->
                    when (route) {
                        ArcRoute.Home -> HomeScreen(
                            state = homeState,
                            onOpenPlugins = {
                                storeVm.reloadLocalCatalog()
                                modulesVm.refresh()
                                val initialTab = if (homeState.installedCount > 0) {
                                    PluginsTab.INSTALLED
                                } else {
                                    PluginsTab.CATALOG
                                }
                                activePluginsTab = initialTab
                                backstack.add(ArcRoute.Plugins(initialTab))
                            },
                            onPatch = homeVm::patch,
                            onUnpatch = homeVm::unpatch,
                            onRestartSystemUi = homeVm::restartSystemUi,
                            onClearSafeMode = homeVm::clearSafeMode,
                            onClearKillSwitch = homeVm::clearSystemServerKillSwitch,
                            onInstallWindowBlur = homeVm::installOrMigrateWindowBlur,
                            onDismissPatchDialog = homeVm::dismissPatchDialog,
                            onBuildDiagnostics = homeVm::buildDiagnosticsReport,
                            onShowMessage = { msg -> appScope.launch { snackbarHostState.showSnackbar(msg) } },
                            updateBanner = updateState.bannerRelease,
                            onOpenUpdate = updateVm::openSheet,
                            onDismissUpdate = updateVm::dismissBanner,
                            onOpenSettings = { backstack.add(ArcRoute.Settings) },
                            pluginUpdateCount = pluginUpdateState.availableUpdates.size,
                        )

                        ArcRoute.Settings -> SettingsScreen(
                            state = updateState,
                            isBackupBusy = backupState.isBusy || backupState.isApplying,
                            onBack = { if (backstack.size > 1) backstack.removeAt(backstack.lastIndex) },
                            onToggleAutoCheck = updateVm::setAutoCheck,
                            onCheckNow = {
                                updateVm.checkNow()
                                pluginUpdateVm.checkNow()
                            },
                            onExportSettings = {
                                exportLauncher.launch(backupVm.defaultBackupFilename())
                            },
                            onImportSettings = {
                                importLauncher.launch(arrayOf("application/json", "text/plain"))
                            },
                            pluginUpdateState = pluginUpdateState,
                            onOpenPluginUpdates = {
                                storeVm.reloadLocalCatalog()
                                modulesVm.refresh()
                                activePluginsTab = PluginsTab.CATALOG
                                backstack.add(ArcRoute.Plugins(PluginsTab.CATALOG))
                            },
                        )

                        is ArcRoute.Plugins -> PluginsScreen(
                            activeTab = activePluginsTab,
                            onSelectTab = { activePluginsTab = it },
                            modulesState = modulesState,
                            storeState = storeState,
                            onBack = { if (backstack.size > 1) backstack.removeAt(backstack.lastIndex) },
                            onOpenPluginSettings = { mod ->
                                backstack.add(ArcRoute.PluginSettings(mod.pluginId))
                            },
                            onTogglePlugin = { id, enabled ->
                                modulesVm.setEnabled(id, enabled) {
                                    storeVm.reloadLocalCatalog()
                                    homeVm.refresh()
                                }
                            },
                            onUninstallPlugin = { id, clearData ->
                                modulesVm.uninstall(id, clearData) {
                                    storeVm.reloadLocalCatalog()
                                    homeVm.refresh()
                                    pluginUpdateVm.reconcileInstalled()
                                }
                            },
                            onResetGuard = modulesVm::resetGuard,
                            onRestartModuleHosts = modulesVm::restartPendingHosts,
                            onDismissModuleRestartBanner = modulesVm::dismissRestartBanner,
                            onRefreshCatalog = storeVm::refreshCatalog,
                            onSelectCategory = storeVm::selectCategory,
                            onSearchQueryChange = storeVm::setSearchQuery,
                            onInspectRepoItem = storeVm::inspectRepoItem,
                            onImportLocalArchive = storeVm::inspectLocalArchive,
                            onUpdateAll = {
                                storeVm.updateAll {
                                    modulesVm.refresh()
                                    homeVm.refresh()
                                    pluginUpdateVm.reconcileInstalled()
                                }
                            },
                            onDismissUpdateReport = storeVm::dismissUpdateReport,
                            onConfirmInstall = {
                                storeVm.confirmInstall {
                                    modulesVm.refresh()
                                    homeVm.refresh()
                                    pluginUpdateVm.reconcileInstalled()
                                }
                            },
                            onDismissInstall = storeVm::dismissInstallSheet,
                            onShowReposSheet = storeVm::setShowReposSheet,
                            onToggleRepo = storeVm::toggleRepository,
                            onAddRepo = storeVm::addRepository,
                            onRemoveRepo = storeVm::removeRepository,
                            onToggleDevMode = storeVm::setDevMode,
                            onRestartStoreHosts = storeVm::restartPendingHosts,
                            onDismissStoreRestartBanner = storeVm::dismissRestartBanner,
                            onShowMessage = { msg -> appScope.launch { snackbarHostState.showSnackbar(msg) } },
                        )

                        is ArcRoute.PluginSettings -> PluginSettingsScreen(
                            pluginId = route.pluginId,
                            pluginStore = services.pluginStore,
                            clocks = services.lockscreenClocks,
                            onBack = { if (backstack.size > 1) backstack.removeAt(backstack.lastIndex) },
                            onShowMessage = { msg -> appScope.launch { snackbarHostState.showSnackbar(msg) } },
                        )
                    }
                }
            }

            val availableRelease = updateState.available
            if (updateState.sheetVisible && availableRelease != null) {
                AppUpdateSheet(
                    state = updateState,
                    release = availableRelease,
                    onDownload = updateVm::startDownload,
                    onCancel = updateVm::cancelDownload,
                    onInstall = updateVm::installDownloaded,
                    onOpenPermission = updateVm::openInstallPermissionSettings,
                    onDismiss = updateVm::closeSheet,
                )
            }

            val backupPreview = backupState.preview
            if (backupPreview != null) {
                BackupRestoreSheet(
                    preview = backupPreview,
                    isApplying = backupState.isApplying,
                    onConfirm = {
                        backupVm.confirmRestore { _, autoCheckEnabled ->
                            modulesVm.refresh()
                            homeVm.refresh()
                            storeVm.reloadLocalCatalog()
                            updateVm.setAutoCheck(autoCheckEnabled)
                            pluginUpdateVm.reconcileInstalled()
                        }
                    },
                    onDismiss = backupVm::dismissPreview,
                )
            }

            val activeScopeConsent = storeState.pendingScopeConsent ?: modulesState.pendingScopeConsent
            val isStoreConsent = storeState.pendingScopeConsent != null
            if (activeScopeConsent != null) {
                val targetLines = activeScopeConsent.targets.joinToString("\n") { target ->
                    "• ${target.appLabel} (${target.packageName})"
                }
                AlertDialog(
                    onDismissRequest = {
                        if (isStoreConsent) storeVm.dismissScopeConsent() else modulesVm.dismissScopeConsent()
                    },
                    title = { Text("Enable hook scope") },
                    text = {
                        Text("Enable hook scope in Vector for:\n$targetLines")
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                if (isStoreConsent) storeVm.confirmScopeConsent() else modulesVm.confirmScopeConsent()
                            },
                        ) {
                            Text("Enable & restart")
                        }
                    },
                    dismissButton = {
                        TextButton(
                            onClick = {
                                if (isStoreConsent) storeVm.dismissScopeConsent() else modulesVm.dismissScopeConsent()
                            },
                        ) {
                            Text("Not now")
                        }
                    },
                )
            }
        }
    }
}
