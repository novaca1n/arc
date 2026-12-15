package com.novacain.arc.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.novacain.arc.R
import com.novacain.arc.core.store.CatalogItem
import com.novacain.arc.core.store.PluginCategory
import com.novacain.arc.ui.components.ArcSegmentedRow
import com.novacain.arc.ui.components.HostRestartBanner
import com.novacain.arc.ui.state.StoreUiState

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun CatalogPluginsTab(
    state: StoreUiState,
    onRetry: () -> Unit,
    onSelectCategory: (PluginCategory?) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onInspectRepoItem: (CatalogItem) -> Unit,
    onUpdateAll: () -> Unit,
    onRestartHosts: () -> Unit,
    onDismissRestartBanner: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme

    Column(
        modifier = modifier
            .fillMaxWidth()
            .imePadding(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        OutlinedTextField(
            value = state.searchQuery,
            onValueChange = onSearchQueryChange,
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(20.dp),
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.ic_search),
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(19.dp),
                )
            },
            placeholder = { Text("Search plugins, authors, IDs") },
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FilterChip(
                selected = state.selectedCategory == null,
                onClick = { onSelectCategory(null) },
                label = { Text("All") },
            )
            PluginCategory.entries.forEach { cat ->
                FilterChip(
                    selected = state.selectedCategory == cat,
                    onClick = { onSelectCategory(cat) },
                    label = { Text(categoryLabel(cat)) },
                )
            }
        }

        if (state.updates.size >= 2 || state.isUpdatingAll) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = colors.primaryContainer,
                shape = RoundedCornerShape(20.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (state.isUpdatingAll) {
                        Column(modifier = Modifier.weight(1f)) {
                            val progressLabel = buildString {
                                append("Updating ${state.updateAllCurrent} of ${state.updateAllTotal}")
                                state.updateAllCurrentName?.let { append(" · $it") }
                            }
                            Text(
                                text = progressLabel,
                                color = colors.onPrimaryContainer,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "Downloading and verifying packages…",
                                color = colors.onPrimaryContainer,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        LoadingIndicator(
                            modifier = Modifier.size(28.dp),
                            color = colors.onPrimaryContainer,
                        )
                    } else {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${state.updates.size} updates available",
                                color = colors.onPrimaryContainer,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = state.updates.joinToString { it.pluginId.substringAfterLast('.') },
                                color = colors.onPrimaryContainer,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Button(
                            onClick = onUpdateAll,
                            enabled = !state.isRefreshing && state.installingPluginId == null,
                        ) {
                            Text("Update all (${state.updates.size})")
                        }
                    }
                }
            }
        }

        state.pendingRestartPlan?.let { plan ->
            HostRestartBanner(
                restartPlan = plan,
                busy = state.isRefreshing,
                onRestartHosts = onRestartHosts,
                onDismiss = onDismissRestartBanner,
            )
        }

        if (state.catalogRefreshFailed && state.catalogItems.isNotEmpty() && !state.isRefreshing) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = colors.errorContainer,
                shape = RoundedCornerShape(18.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = state.catalogError ?: "Could not refresh catalog",
                        color = colors.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onRetry) {
                        Text("Retry", color = colors.onErrorContainer)
                    }
                }
            }
        }

        if (state.filteredItems.isEmpty()) {
            Box(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.padding(horizontal = 24.dp),
                ) {
                    if (state.isRefreshing) {
                        LoadingIndicator()
                    } else {
                        val hasEnabledSources = state.sources.any { it.enabled }
                        Text(
                            text = when {
                                state.catalogItems.isNotEmpty() -> "No plugins match the current filter"
                                !hasEnabledSources -> "All repositories are disabled"
                                state.catalogRefreshFailed -> "Could not load the catalog"
                                else -> "No plugins available"
                            },
                            color = colors.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                        )
                        if (state.catalogItems.isEmpty() && state.catalogRefreshFailed && !state.catalogError.isNullOrBlank()) {
                            Text(
                                text = state.catalogError,
                                color = colors.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                                textAlign = TextAlign.Center,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (state.catalogItems.isEmpty() && hasEnabledSources) {
                            Button(onClick = onRetry) { Text("Retry") }
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                itemsIndexed(
                    items = state.filteredItems,
                    key = { _, item -> "${item.repoId}:${item.entry.id}" },
                ) { index, item ->
                    val badge = when {
                        item.hasUpdate -> "Update"
                        item.installedVersionCode != null -> "Installed"
                        item.entry.allowSystemServer -> "system_server"
                        else -> null
                    }
                    val official = state.sources.any { it.id == item.repoId && it.isOfficialVerified }
                    val attribution = if (official) "Official" else item.entry.author
                    val scope = item.entry.targets.joinToString { it.substringAfterLast('.') }.ifBlank { "App only" }
                    ArcSegmentedRow(
                        title = item.entry.name,
                        titleMaxLines = 1,
                        subtitle = "v${item.entry.version} · $attribution · $scope",
                        subtitleMaxLines = 1,
                        index = index,
                        count = state.filteredItems.size,
                        enabled = state.installingPluginId == null && !state.isUpdatingAll,
                        badgeText = badge,
                        isOfficialVerified = official,
                        badgeIsWarning = item.entry.allowSystemServer && item.installedVersionCode == null,
                        trailing = {
                            if (state.installingPluginId == item.entry.id) {
                                LoadingIndicator(modifier = Modifier.size(18.dp))
                            } else {
                                Icon(
                                    painter = painterResource(R.drawable.ic_chevron_right),
                                    contentDescription = null,
                                    tint = colors.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        },
                        onClick = { onInspectRepoItem(item) },
                    )
                }
            }
        }
    }
}

private fun categoryLabel(category: PluginCategory): String = when (category) {
    PluginCategory.MOTION -> "Motion"
    PluginCategory.VISUAL -> "Visual"
    PluginCategory.CLOCKS -> "Clocks"
    PluginCategory.SYSTEM -> "System"
    PluginCategory.TOOLS -> "Tools"
    PluginCategory.THEMES -> "Themes"
}
