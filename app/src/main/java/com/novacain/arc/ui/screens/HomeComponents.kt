package com.novacain.arc.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.novacain.arc.R
import com.novacain.arc.ui.state.HomeUiState

@Composable
internal fun RecoveryCard(
    state: HomeUiState,
    busy: Boolean,
    onClearSafeMode: () -> Unit,
    onClearKillSwitch: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = colors.errorContainer,
        shape = RoundedCornerShape(22.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_warning),
                    contentDescription = null,
                    tint = colors.onErrorContainer,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = "Protection triggered",
                    color = colors.onErrorContainer,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                )
            }
            if (state.safeModeEvents.isNotEmpty()) {
                Text(
                    text = "SafeMode active in: ${state.safeModeEvents.joinToString { it.pkg }}",
                    color = colors.onErrorContainer,
                    style = MaterialTheme.typography.bodySmall,
                )
                TextButton(onClick = onClearSafeMode, enabled = !busy) {
                    Text("Reset host Guard & restart", color = colors.onErrorContainer)
                }
            }
            if (state.systemServerKillSwitch?.active == true) {
                Text(
                    text = "system_server kill-switch active: ${state.systemServerKillSwitch.reason ?: "crash detected"}",
                    color = colors.onErrorContainer,
                    style = MaterialTheme.typography.bodySmall,
                )
                TextButton(onClick = onClearKillSwitch, enabled = !busy) {
                    Text("Clear system_server kill-switch", color = colors.onErrorContainer)
                }
            }
        }
    }
}

@Composable
internal fun PatchProgressDialog(
    title: String,
    lines: List<String>,
    done: Boolean,
    onDismiss: () -> Unit,
) {
    val scroll = rememberScrollState()
    LaunchedEffect(lines.size) { scroll.scrollTo(scroll.maxValue) }
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(dismissOnBackPress = done, dismissOnClickOutside = done),
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!done) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Column(
                    modifier = Modifier
                        .heightIn(max = 260.dp)
                        .verticalScroll(scroll),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    lines.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
            }
        },
        confirmButton = { if (done) TextButton(onClick = onDismiss) { Text("Done") } },
    )
}
