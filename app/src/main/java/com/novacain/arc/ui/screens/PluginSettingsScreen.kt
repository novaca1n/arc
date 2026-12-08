package com.novacain.arc.ui.screens

import android.app.WallpaperManager
import android.content.Intent
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.novacain.arc.R
import com.novacain.arc.core.ipc.PluginStore
import com.novacain.arc.core.ipc.PrefsAccess
import com.novacain.arc.faces.ClockPrefs
import com.novacain.arc.proxy.PluginActivityProxy
import com.novacain.arc.proxy.PluginProxyRegistry
import com.novacain.arc.ui.state.ANITIME_CLOCK_ID
import com.novacain.arc.ui.state.CLOCKS_PLUGIN_ID
import com.novacain.arc.ui.state.ClockSelection
import com.novacain.arc.ui.state.LockscreenClockState
import com.novacain.arc.ui.state.UiSchemaState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

private const val DEPTH_PLUGIN_ID = "dev.novacain.arc.depth"
private const val DEPTH_CUTOUT_KEY = "depth_cutout"
private const val SIDEKEY_PLUGIN_ID = "dev.novacain.arc.sidekey"

@Composable
internal fun PluginSettingsScreen(
    pluginId: String,
    pluginStore: PluginStore,
    clocks: LockscreenClockState,
    onBack: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val record = remember(pluginId) { pluginStore.getInstalled(pluginId) }
    var rawJson by remember(pluginId) { mutableStateOf(pluginStore.getPrefsJson(pluginId)) }
    var hasDepthCutout by remember(pluginId) {
        mutableStateOf(
            pluginId == DEPTH_PLUGIN_ID &&
                pluginStore.blobFile(DEPTH_PLUGIN_ID, DEPTH_CUTOUT_KEY).isFile,
        )
    }

    val isClockPlugin = ClockSelection.isClockPlugin(pluginId)
    var clockBusy by remember(pluginId) { mutableStateOf(false) }

    fun changeClock(action: suspend () -> Unit) {
        if (clockBusy) return
        clockBusy = true
        scope.launch {
            try {
                withContext(Dispatchers.IO) { action() }
            } catch (e: IllegalStateException) {
                onShowMessage(e.message ?: "Failed to update clock")
            } finally {
                rawJson = pluginStore.getPrefsJson(pluginId)
                clockBusy = false
            }
        }
    }

    fun updateJson(next: String) {
        if (isClockPlugin && !JSONObject(next).optBoolean("enabled", true) &&
            JSONObject(rawJson).optBoolean("enabled", true)
        ) {
            changeClock { clocks.updatePrefs(pluginId, next) }
            return
        }
        pluginStore.savePrefsJson(pluginId, next)
        rawJson = next
    }

    val depthPngLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { stream ->
                        val data = stream.readNBytes(PrefsAccess.MAX_BLOB_BYTES + 1)
                        require(data.size <= PrefsAccess.MAX_BLOB_BYTES) { "PNG mask exceeds 4 MiB limit" }
                        data
                    } ?: error("Cannot open selected image")
                    pluginStore.saveBlob(DEPTH_PLUGIN_ID, DEPTH_CUTOUT_KEY, bytes)
                    val wm = WallpaperManager.getInstance(context)
                    val lockId = wm.getWallpaperId(WallpaperManager.FLAG_LOCK).takeIf { it >= 0 }
                        ?: wm.getWallpaperId(WallpaperManager.FLAG_SYSTEM).coerceAtLeast(0)
                    "$lockId:${System.currentTimeMillis()}"
                }
            }
            result.onSuccess { cutRequest ->
                hasDepthCutout = true
                updateJson(UiSchemaState.writeStringPref(rawJson, "cut_request", cutRequest))
                onShowMessage("Depth PNG mask saved and applied")
            }.onFailure { err ->
                onShowMessage(err.message ?: "Failed to save depth mask")
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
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
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = record?.arcPackage?.manifest?.name ?: pluginId,
                    style = MaterialTheme.typography.headlineSmall,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = pluginId,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (record == null) {
            Text("Plugin not installed.", color = colors.error)
            return@Column
        }

        val manifest = record.arcPackage.manifest
        if (manifest.description.isNotBlank()) {
            Text(
                text = manifest.description,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
        }

        if (isClockPlugin) {
            val clockPrefsObj = remember(rawJson) {
                runCatching { if (rawJson.isBlank()) JSONObject() else JSONObject(rawJson) }
                    .getOrElse { JSONObject() }
            }
            var selectedStyle by remember { mutableStateOf(clocks.activeId()) }
            DisposableEffect(clocks) {
                val resolver = context.contentResolver
                val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                    override fun onChange(selfChange: Boolean) {
                        selectedStyle = clocks.activeId()
                    }
                }
                resolver.registerContentObserver(Settings.Secure.getUriFor(ClockSelection.KEY), false, observer)
                selectedStyle = clocks.activeId()
                onDispose { resolver.unregisterContentObserver(observer) }
            }
            val canSelect = record.enabled && clockPrefsObj.optBoolean("enabled", true) && !clockBusy
            val colorMode = clockPrefsObj.optInt("colorMode", ClockPrefs.COLOR_THEME)
            val customColor = clockPrefsObj.optInt("customColor", 0xFFF0471E.toInt())

            if (pluginId == CLOCKS_PLUGIN_ID) {
                ClockGalleryBlock(
                    selectedStyle = selectedStyle,
                    rawPrefsJson = rawJson,
                    enabled = canSelect,
                    onSelectStyle = { styleId -> changeClock { clocks.select(pluginId, styleId) } },
                )
            } else {
                val active = selectedStyle == ANITIME_CLOCK_ID
                Button(
                    onClick = { changeClock { clocks.select(pluginId, ANITIME_CLOCK_ID) } },
                    enabled = canSelect && !active,
                ) {
                    Text(if (active) "AniTime is active" else "Apply AniTime")
                }
            }

            if (!record.enabled) {
                Text("Enable the plugin in Installed to choose a clock.", color = colors.onSurfaceVariant)
            }

            if (colorMode == ClockPrefs.COLOR_CUSTOM) {
                ClockCustomColorCard(
                    colorArgb = customColor,
                    onColorSelected = { argb ->
                        updateJson(UiSchemaState.writeIntPref(rawJson, "customColor", argb))
                    },
                )
            }
        }

        if (pluginId == DEPTH_PLUGIN_ID) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = colors.surfaceContainerHigh,
                shape = RoundedCornerShape(22.dp),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("Custom Depth PNG Mask", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = if (hasDepthCutout) {
                            "Custom cutout blob ($DEPTH_CUTOUT_KEY) is active."
                        } else {
                            "No custom cutout blob saved yet."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = { depthPngLauncher.launch(arrayOf("image/png")) }) {
                            Text("Choose PNG mask")
                        }
                        if (hasDepthCutout) {
                            OutlinedButton(onClick = {
                                pluginStore.deleteBlob(DEPTH_PLUGIN_ID, DEPTH_CUTOUT_KEY)
                                hasDepthCutout = false
                                updateJson(
                                    UiSchemaState.writeStringPref(
                                        rawJson,
                                        "cut_request",
                                        "clear:${System.currentTimeMillis()}",
                                    ),
                                )
                                onShowMessage("Depth mask cleared")
                            }) {
                                Text("Clear")
                            }
                        }
                    }
                }
            }
        }

        if (pluginId == SIDEKEY_PLUGIN_ID) {
            val sidekeyObj = remember(rawJson) {
                runCatching { if (rawJson.isBlank()) JSONObject() else JSONObject(rawJson) }
                    .getOrElse { JSONObject() }
            }
            val keyCode = sidekeyObj.optInt("key_code", -1)
            val scanCode = sidekeyObj.optInt("scan_code", 0)
            val learned = keyCode >= 0 && scanCode > 0
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = colors.surfaceContainerHigh,
                shape = RoundedCornerShape(22.dp),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("Essential Key binding", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = if (learned) {
                            "Bound to hardware key (keyCode=$keyCode, scanCode=$scanCode)."
                        } else {
                            "Not bound yet. Enable SideKey, tap Learn, then press the Essential Key."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                    Button(onClick = {
                        val bootCount = runCatching {
                            Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)
                        }.getOrDefault(0)
                        val until = SystemClock.elapsedRealtime() + 12_000L
                        val nextObj = runCatching {
                            if (rawJson.isBlank()) JSONObject() else JSONObject(rawJson)
                        }.getOrElse { JSONObject() }
                        nextObj.put("learn_until", until)
                        nextObj.put("learn_boot", bootCount)
                        updateJson(nextObj.toString())
                        onShowMessage("Press the Essential Key within 12 seconds")
                    }) {
                        Text(if (learned) "Re-learn Essential Key" else "Learn Essential Key")
                    }
                }
            }
        }

        UiSchemaRenderer(
            schema = manifest.uiSchema,
            rawPrefsJson = rawJson,
            onUpdateJson = ::updateJson,
            onTriggerAction = { action ->
                val activityClass = manifest.components.activities.firstOrNull()
                if (activityClass != null) {
                    val intent = Intent(context, PluginActivityProxy::class.java)
                        .putExtra(PluginProxyRegistry.EXTRA_PLUGIN_ID, pluginId)
                        .putExtra(PluginProxyRegistry.EXTRA_COMPONENT_CLASS, activityClass)
                    context.startActivity(intent)
                } else {
                    onShowMessage("Action '${action.actionId}' triggered")
                }
            },
        )
    }
}
