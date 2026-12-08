package com.novacain.arc.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.novacain.arc.BuildConfig
import com.novacain.arc.R
import com.novacain.arc.core.store.RepoSource
import com.novacain.arc.ui.components.ArcSegmentedGroup
import com.novacain.arc.ui.components.ArcSegmentedRow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RepositoriesSheet(
    sources: List<RepoSource>,
    devMode: Boolean,
    onToggleDevMode: (Boolean) -> Unit,
    onToggleRepo: (String, Boolean) -> Unit,
    onAddRepo: (String, String) -> String?,
    onRemoveRepo: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var inputError by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        dragHandle = { BottomSheetDefaults.DragHandle() },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .imePadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Repositories & Trust", style = MaterialTheme.typography.headlineSmall)

            if (BuildConfig.DEBUG) ArcSegmentedGroup {
                ArcSegmentedRow(
                    title = "Dev Mode",
                    subtitle = "Allow unsigned .arc packages (not recommended for daily use)",
                    index = 0,
                    count = 1,
                    trailing = {
                        Switch(checked = devMode, onCheckedChange = onToggleDevMode)
                    },
                )
            }

            if (sources.isNotEmpty()) {
                ArcSegmentedGroup {
                    sources.forEachIndexed { index, source ->
                        ArcSegmentedRow(
                            title = source.name,
                            subtitle = source.indexUrl,
                            subtitleMaxLines = 1,
                            isOfficialVerified = source.isOfficialVerified,
                            index = index,
                            count = sources.size,
                            trailing = {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (!source.builtIn) {
                                        IconButton(onClick = { onRemoveRepo(source.id) }) {
                                            Icon(
                                                painter = painterResource(R.drawable.ic_delete),
                                                contentDescription = "Remove repository",
                                                tint = colors.error,
                                                modifier = Modifier.size(19.dp),
                                            )
                                        }
                                    }
                                    Switch(
                                        checked = source.enabled,
                                        onCheckedChange = { onToggleRepo(source.id, it) },
                                    )
                                }
                            },
                        )
                    }
                }
            }

            HorizontalDivider()

            Text("Add HTTPS repository", style = MaterialTheme.typography.titleMedium)
            OutlinedTextField(
                value = name,
                onValueChange = {
                    name = it
                    inputError = null
                },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                label = { Text("Name (optional)") },
            )
            OutlinedTextField(
                value = url,
                onValueChange = {
                    url = it
                    inputError = null
                },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                label = { Text("owner/repo or HTTPS index URL") },
                isError = inputError != null,
                supportingText = inputError?.let { message -> { Text(message) } },
            )
            Button(
                onClick = {
                    inputError = onAddRepo(name.trim(), url.trim())
                    if (inputError == null) {
                        name = ""
                        url = ""
                    }
                },
                enabled = url.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Add repository")
            }
        }
    }
}
