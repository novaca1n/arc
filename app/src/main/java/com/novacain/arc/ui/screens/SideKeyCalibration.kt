package com.novacain.arc.ui.screens

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.roundToInt

internal data class SideKeyPosition(val right: Boolean, val y: Float)

private val defaultPositions = listOf(
    SideKeyPosition(false, .32f),
    SideKeyPosition(false, .40f),
    SideKeyPosition(true, .40f),
    SideKeyPosition(true, .60f),
)

private val buttonOrder = listOf(
    3 to "Essential",
    2 to "Power",
    0 to "Volume up",
    1 to "Volume down",
)

internal fun sideKeyPositions(prefs: JSONObject, legacy: JSONObject?): List<SideKeyPosition> {
    val outer = runCatching { JSONArray(prefs.optString("positions")) }.getOrNull()
    val old = legacy?.optJSONArray("positions")
    return defaultPositions.mapIndexed { index, fallback ->
        val original = old?.optJSONObject(index)
        val current = outer?.optJSONObject(index)
        val previousY = original?.optDouble("y", fallback.y.toDouble()) ?: fallback.y.toDouble()
        val y = current?.optDouble("y", previousY) ?: previousY
        SideKeyPosition(
            current?.optBoolean("right", original?.optBoolean("right", fallback.right) ?: fallback.right)
                ?: original?.optBoolean("right", fallback.right) ?: fallback.right,
            (y.takeIf(Double::isFinite) ?: fallback.y.toDouble()).toFloat().coerceIn(.04f, .96f),
        )
    }
}

internal fun writeSideKeyPosition(
    target: JSONObject,
    legacy: JSONObject?,
    index: Int,
    right: Boolean,
    y: Float,
) {
    val stored = sideKeyPositions(target, legacy)
    val clampedY = y.coerceIn(.04f, .96f)
    target.put(
        "positions",
        JSONArray().apply {
            stored.forEachIndexed { i, point ->
                val value = if (i == index) SideKeyPosition(right, clampedY) else point
                put(JSONObject().put("right", value.right).put("y", value.y.toDouble()))
            }
        }.toString(),
    )
}

@Composable
internal fun SideKeyCalibration(
    prefs: JSONObject,
    legacy: JSONObject?,
    installed: Boolean,
    onEdit: ((JSONObject) -> Unit) -> Unit,
) {
    val positions = sideKeyPositions(prefs, legacy)
    var selected by remember { mutableIntStateOf(3) }
    val current = positions[selected]
    var position by remember(selected, current.y) { mutableFloatStateOf(current.y) }
    var lastLivePreviewMs by remember { mutableLongStateOf(0L) }

    val rawElastic = prefs.optDouble("elasticity", legacy?.optDouble("elasticity", .65) ?: .65).toFloat()
    val elasticity = (if (rawElastic > 1f) rawElastic / 100f else rawElastic).coerceIn(0f, 1f)
    var springiness by remember(elasticity) { mutableFloatStateOf(elasticity) }

    fun triggerPreview(latest: JSONObject, action: String = "stock") {
        if (!installed) return
        val now = SystemClock.elapsedRealtime()
        latest.put("preview", maxOf(now, latest.optLong("preview") + 1))
        latest.put("preview_kind", selected)
        latest.put("preview_action", action)
    }

    fun commitPosition(right: Boolean, y: Float, firePreview: Boolean = true) = onEdit { latest ->
        writeSideKeyPosition(latest, legacy, selected, right, y)
        if (firePreview) triggerPreview(latest)
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        SideKeyHeading("Positions")
        SideKeyCard(radius = 24.dp) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    DeviceBezelPreview(
                        positions = positions,
                        selected = selected,
                        liveY = position,
                        onSelect = { selected = it },
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        for ((index, label) in buttonOrder) {
                            FilterChip(
                                selected = index == selected,
                                onClick = { selected = index },
                                label = { Text(label, maxLines = 1) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = !current.right,
                        onClick = { commitPosition(false, position) },
                        label = { Text("Left edge") },
                        modifier = Modifier.weight(1f),
                    )
                    FilterChip(
                        selected = current.right,
                        onClick = { commitPosition(true, position) },
                        label = { Text("Right edge") },
                        modifier = Modifier.weight(1f),
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    SliderHeader("Vertical position", position)
                    Slider(
                        value = position,
                        valueRange = .04f.. .96f,
                        onValueChange = { next ->
                            position = next
                            val now = SystemClock.uptimeMillis()
                            if (installed && now - lastLivePreviewMs >= 160L) {
                                lastLivePreviewMs = now
                                commitPosition(current.right, next, firePreview = true)
                            }
                        },
                        onValueChangeFinished = {
                            lastLivePreviewMs = SystemClock.uptimeMillis()
                            commitPosition(current.right, position, firePreview = true)
                        },
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Button(
                        onClick = { onEdit { triggerPreview(it, "stock") } },
                        enabled = installed,
                    ) {
                        Text("Test")
                    }
                    OutlinedButton(
                        onClick = { onEdit { triggerPreview(it, "player") } },
                        enabled = installed,
                    ) {
                        Text("Mini Player")
                    }
                    OutlinedButton(
                        onClick = { onEdit { triggerPreview(it, "battery") } },
                        enabled = installed,
                    ) {
                        Text("Battery")
                    }
                }
            }
        }

        SideKeyHeading("Feedback & Overlays")
        SideKeyCard(radius = 22.dp) {
            val toggles = listOf(
                Triple("feedback", "feedback", "Side Pill"),
                Triple("mini_player", "miniPlayer", "Mini Player"),
                Triple("battery_pill", "batteryPill", "Battery Pill"),
                Triple("battery_activity", "batteryActivity", "Battery on power change"),
                Triple("launcher_return", "launcherReturn", "Launcher Return"),
                Triple("haptics", "haptics", "Haptic feedback"),
            )
            toggles.forEachIndexed { idx, (key, oldKey, title) ->
                if (idx > 0) SideKeyDivider()
                val checked = prefs.optBoolean(key, legacy?.optBoolean(oldKey, true) ?: true)
                SideKeySwitchRow(title, checked) { next ->
                    onEdit { it.put(key, next) }
                }
            }
            SideKeyDivider()
            Column(
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                SliderHeader("Spring elasticity", springiness)
                Slider(
                    value = springiness,
                    valueRange = 0f..1f,
                    onValueChange = { springiness = it },
                    onValueChangeFinished = {
                        onEdit {
                            it.put("elasticity", (springiness * 100f).roundToInt())
                            triggerPreview(it, "stock")
                        }
                    },
                )
            }
        }
    }
}

@Composable
private fun SliderHeader(title: String, fraction: Float) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            color = colors.onSurface,
            style = MaterialTheme.typography.titleSmall,
        )
        Text(
            text = "${(fraction * 100f).roundToInt()}%",
            color = colors.primary,
            style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
        )
    }
}

@Composable
private fun DeviceBezelPreview(
    positions: List<SideKeyPosition>,
    selected: Int,
    liveY: Float,
    onSelect: (Int) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val bodyFill = colors.surfaceContainerLowest
    val bezelStroke = colors.outlineVariant
    val activeDot = colors.primary
    val mutedDot = colors.outline
    val pillFill = Color(0xFF000000)
    val pillStroke = Color(0xFF2E2E34)

    Box(
        modifier = Modifier.width(104.dp).height(176.dp),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            modifier = Modifier
                .width(100.dp)
                .height(172.dp)
                .pointerInput(positions, selected, liveY) {
                    detectTapGestures { point ->
                        val right = point.x >= size.width / 2f
                        val normalized = ((point.y - 6.dp.toPx()) / (size.height - 12.dp.toPx())).coerceIn(0f, 1f)
                        positions.indices
                            .filter { positions[it].right == right }
                            .minByOrNull { abs(positions[it].y - normalized) }
                            ?.let(onSelect)
                    }
                },
        ) {
            val insetX = 10.dp.toPx()
            val insetY = 6.dp.toPx()
            val frameW = size.width - 2f * insetX
            val frameH = size.height - 2f * insetY
            val corner = CornerRadius(15.dp.toPx())

            drawRoundRect(bodyFill, Offset(insetX, insetY), Size(frameW, frameH), corner)
            drawRoundRect(bezelStroke, Offset(insetX, insetY), Size(frameW, frameH), corner, style = Stroke(1.dp.toPx()))

            for (i in positions.indices) {
                val p = positions[i]
                val edgeX = if (p.right) insetX + frameW else insetX
                val y = insetY + frameH * (if (i == selected) liveY else p.y)
                if (i == selected) {
                    val gap = 4.5.dp.toPx()
                    val pillW = 13.dp.toPx()
                    val pillH = 20.dp.toPx()
                    val pillLeft = if (p.right) edgeX - gap - pillW else edgeX + gap
                    val pillTop = (y - pillH / 2f).coerceIn(insetY + 6.dp.toPx(), insetY + frameH - pillH - 6.dp.toPx())
                    val pillCorner = CornerRadius(pillW / 2f)
                    drawRoundRect(pillFill, Offset(pillLeft, pillTop), Size(pillW, pillH), pillCorner)
                    drawRoundRect(pillStroke, Offset(pillLeft, pillTop), Size(pillW, pillH), pillCorner, style = Stroke(1.dp.toPx()))
                    drawCircle(Color.White, 1.8.dp.toPx(), Offset(pillLeft + pillW / 2f, pillTop + pillH / 2f))

                    val markH = 14.dp.toPx()
                    val markW = 2.5.dp.toPx()
                    drawRoundRect(
                        activeDot,
                        Offset(edgeX - markW / 2f, y - markH / 2f),
                        Size(markW, markH),
                        CornerRadius(markW / 2f),
                    )
                } else {
                    drawCircle(mutedDot, 2.2.dp.toPx(), Offset(edgeX, y))
                }
            }
        }
    }
}
