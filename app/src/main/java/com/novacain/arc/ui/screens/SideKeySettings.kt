package com.novacain.arc.ui.screens

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.novacain.arc.core.ipc.ArcUris
import com.novacain.arc.core.ipc.InstalledPluginRecord
import com.novacain.arc.sdk.UiSchemaItem
import kotlinx.coroutines.delay
import org.json.JSONObject

@Composable
internal fun SideKeySettings(
    installed: InstalledPluginRecord,
    rawJson: String,
    onReadPrefs: () -> Unit,
    onEditPrefs: ((JSONObject) -> Unit) -> Unit,
) {
    val context = LocalContext.current
    val readPrefs by rememberUpdatedState(onReadPrefs)
    DisposableEffect(context, installed.pluginId) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) = readPrefs()
        }
        val resolver = context.contentResolver
        resolver.registerContentObserver(ArcUris.prefsUri(installed.pluginId), true, observer)
        readPrefs()
        onDispose { resolver.unregisterContentObserver(observer) }
    }

    val prefs = remember(rawJson) { JSONObject(rawJson) }
    val legacy = remember(rawJson) { runCatching { JSONObject(prefs.optString("config_json")) }.getOrNull() }
    val boot = remember(context) { Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1) }
    val deadline = prefs.optLong("learn_until")
    val requestBoot = prefs.optInt("learn_boot", -1)
    val binding = prefs.optString("learned_binding").split(':')
    val hasResult = binding.size == 4 && binding[2].toIntOrNull()?.let { it >= 0 } == true && binding[3] == "250"
    val requestFulfilled = hasResult && binding[0].toIntOrNull() == requestBoot && binding[1].toLongOrNull() == deadline
    val scanCode = if (hasResult) 250 else prefs.optInt("scan_code", legacy?.optInt("scanCode") ?: 0)
    val keyCode = if (hasResult) binding[2].toInt() else prefs.optInt("key_code", legacy?.optInt("keyCode", -1) ?: -1)
    val learned = keyCode >= 0 && scanCode > 0
    var now by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    LaunchedEffect(deadline, requestBoot, requestFulfilled) {
        now = SystemClock.elapsedRealtime()
        if (boot >= 0 && boot == requestBoot && !requestFulfilled && deadline - now in 1..15_000L) {
            delay(deadline - now)
            now = SystemClock.elapsedRealtime()
        }
    }

    val enabled = installed.enabled && prefs.optBoolean("enabled", legacy?.optBoolean("enabled") ?: false)
    val supportsLearning = installed.arcPackage.manifest.versionCode >= 3
    val policyReady = supportsLearning && boot >= 0 && prefs.optInt("policy_boot", -1) == boot
    val listening = enabled && policyReady && !requestFulfilled && requestBoot == boot && deadline - now in 1..15_000L
    val status = when {
        !installed.enabled -> "Enable the plugin in Installed."
        !enabled -> "Turn on SideKey to learn the button."
        !supportsLearning -> "Update SideKey to use button learning."
        !policyReady -> "Open Patch to check the System Framework scope. A scope change takes effect after a reboot."
        listening -> "Press Essential Key now."
        requestFulfilled -> "Essential Key learned."
        boot == requestBoot && deadline > 0 && now >= deadline -> "No press detected. Try again."
        learned -> "Button learned."
        else -> "Learn the button before remapping it."
    }

    val schema = installed.arcPackage.manifest.uiSchema
    val switches = schema.filterIsInstance<UiSchemaItem.Toggle>()
    val actions = schema.filterIsInstance<UiSchemaItem.Select>()
    val masterKeys = setOf("enabled", "remap")
    val primaryKeys = setOf("action_single", "action_double", "action_hold")
    val feedback = switches.filterNot { it.key in masterKeys } + schema.filterIsInstance<UiSchemaItem.Slider>()
    val update: (String) -> Unit = { next ->
        val changed = JSONObject(next)
        onEditPrefs { latest ->
            for (key in changed.keys()) {
                if (prefs.opt(key) != changed.opt(key)) latest.put(key, changed.get(key))
            }
        }
    }

    UiSchemaRenderer(switches.filter { it.key in masterKeys }, rawJson, update, onTriggerAction = {})
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(22.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Essential Key", style = MaterialTheme.typography.titleMedium)
                Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Button(
                enabled = enabled && policyReady && !listening,
                onClick = {
                    val requestTime = SystemClock.elapsedRealtime()
                    now = requestTime
                    onEditPrefs {
                        it.put("learn_boot", boot)
                        it.put("learn_until", requestTime + 12_000L)
                    }
                },
            ) {
                Text(if (listening) "Listening…" else if (learned) "Learn again" else "Learn")
            }
        }
    }

    SideKeySection("Press actions", actions.filter { it.key in primaryKeys }, rawJson, update)
    SideKeySection("Extra gestures", actions.filterNot { it.key in primaryKeys }, rawJson, update)
    SideKeySection("Feedback", feedback, rawJson, update)
}

@Composable
private fun SideKeySection(
    title: String,
    items: List<UiSchemaItem>,
    rawJson: String,
    onUpdate: (String) -> Unit,
) {
    if (items.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 8.dp))
        UiSchemaRenderer(items, rawJson, onUpdate, onTriggerAction = {})
    }
}
