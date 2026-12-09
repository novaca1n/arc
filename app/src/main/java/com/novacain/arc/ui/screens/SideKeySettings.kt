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
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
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
    val colors = MaterialTheme.colorScheme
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
        !installed.enabled -> "Enable plugin in Installed"
        !enabled -> "Enable SideKey to learn"
        !supportsLearning -> "Update SideKey to learn"
        !policyReady -> "Check System Framework scope in Patch"
        listening -> "Press Essential Key now"
        requestFulfilled || learned -> "Learned"
        boot == requestBoot && deadline > 0 && now >= deadline -> "No press detected"
        else -> "Not learned"
    }

    val schema = installed.arcPackage.manifest.uiSchema
    val actions = schema.filterIsInstance<UiSchemaItem.Select>()
    var activeSlot by remember { mutableStateOf<UiSchemaItem.Select?>(null) }
    val masterKeys = setOf("enabled", "remap")
    val masterSwitches = schema.filterIsInstance<UiSchemaItem.Toggle>().filter { it.key in masterKeys }

    fun selectedFor(slot: UiSchemaItem.Select): String {
        val slotIndex = listOf("action_single", "action_double", "action_hold", "action_triple", "action_tap_hold")
            .indexOf(slot.key)
        val old = legacy?.optJSONArray("bindings")?.optJSONObject(slotIndex)?.optString("action", slot.defaultValue)
        return prefs.optString(slot.key, old ?: slot.defaultValue)
    }

    SideKeyCard {
        masterSwitches.forEachIndexed { idx, toggle ->
            if (idx > 0) SideKeyDivider()
            val checked = prefs.optBoolean(
                toggle.key,
                legacy?.optBoolean(toggle.key, toggle.defaultValue) ?: toggle.defaultValue,
            )
            SideKeySwitchRow(toggle.title, checked) { next ->
                onEditPrefs { it.put(toggle.key, next) }
            }
        }
    }

    SideKeyCard {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "Essential Key",
                    color = colors.onSurface,
                    style = MaterialTheme.typography.titleMedium,
                )
                Text(
                    text = status,
                    color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            val learnLabel = when {
                listening -> "Listening…"
                learned -> "Learn again"
                else -> "Learn"
            }
            val startLearning = {
                val requestTime = SystemClock.elapsedRealtime()
                now = requestTime
                onEditPrefs {
                    it.put("learn_boot", boot)
                    it.put("learn_until", requestTime + 12_000L)
                }
            }
            if (learned && !listening) {
                OutlinedButton(
                    enabled = enabled && policyReady,
                    onClick = startLearning,
                ) {
                    Text(learnLabel)
                }
            } else {
                Button(
                    enabled = enabled && policyReady && !listening,
                    onClick = startLearning,
                ) {
                    Text(learnLabel)
                }
            }
        }
    }

    val pressActions = actions.filter { it.key in setOf("action_single", "action_double", "action_hold") }
    val extraGestures = actions.filter { it.key in setOf("action_triple", "action_tap_hold") }

    if (pressActions.isNotEmpty()) {
        Column {
            SideKeyHeading("Press actions")
            SideKeyCard {
                pressActions.forEachIndexed { idx, slot ->
                    if (idx > 0) SideKeyDivider()
                    SideKeyActionRow(slot.title, sideKeyAction(selectedFor(slot))) {
                        activeSlot = slot
                    }
                }
            }
        }
    }

    if (extraGestures.isNotEmpty()) {
        Column {
            SideKeyHeading("Extra gestures")
            SideKeyCard {
                extraGestures.forEachIndexed { idx, slot ->
                    if (idx > 0) SideKeyDivider()
                    SideKeyActionRow(slot.title, sideKeyAction(selectedFor(slot))) {
                        activeSlot = slot
                    }
                }
            }
        }
    }

    SideKeyCalibration(
        prefs = prefs,
        legacy = legacy,
        installed = installed.enabled,
        onEdit = onEditPrefs,
    )

    activeSlot?.let { slot ->
        SideKeyActionPicker(
            title = slot.title,
            options = slot.options.map { sideKeyAction(it.value) },
            selected = selectedFor(slot),
            onSelect = { key ->
                onEditPrefs { it.put(slot.key, key) }
                activeSlot = null
            },
            onDismiss = { activeSlot = null },
        )
    }
}
