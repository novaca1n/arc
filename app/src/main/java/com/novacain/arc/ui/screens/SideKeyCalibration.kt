package com.novacain.arc.ui.screens

import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.roundToInt

internal data class SideKeyPosition(val right: Boolean, val y: Float)
private val defaults = listOf(
    SideKeyPosition(false, .32f), SideKeyPosition(false, .40f),
    SideKeyPosition(true, .40f), SideKeyPosition(true, .60f),
)
private val labels = listOf("Volume up", "Volume down", "Power", "Essential")

internal fun sideKeyPositions(prefs: JSONObject, legacy: JSONObject?): List<SideKeyPosition> {
    val outer = runCatching { JSONArray(prefs.optString("positions")) }.getOrNull()
    val old = legacy?.optJSONArray("positions")
    return defaults.mapIndexed { index, fallback ->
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

@Composable
internal fun SideKeyCalibration(
    prefs: JSONObject,
    legacy: JSONObject?,
    installed: Boolean,
    onEdit: ((JSONObject) -> Unit) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val positions = sideKeyPositions(prefs, legacy)
    var selected by remember { mutableIntStateOf(3) }
    val current = positions[selected]
    var position by remember(selected, current.y) { mutableFloatStateOf(current.y) }
    val edgeSize = prefs.optDouble("edge_size", legacy?.optDouble("edgeSize", 1.0) ?: 1.0).toFloat().coerceIn(.65f, 1.5f)
    val intensity = prefs.optDouble("edge_intensity", legacy?.optDouble("edgeIntensity", .85) ?: .85).toFloat().coerceIn(.35f, 1f)
    var scale by remember(edgeSize) { mutableFloatStateOf(edgeSize) }
    var strength by remember(intensity) { mutableFloatStateOf(intensity) }
    val e = prefs.optDouble("elasticity", legacy?.optDouble("elasticity", .65) ?: .65).toFloat()
    val elasticity = (if (e > 1f) e / 100f else e).coerceIn(0f, 1f)
    var springiness by remember(elasticity) { mutableFloatStateOf(elasticity) }
    val previewSize by animateFloatAsState(scale, spring(dampingRatio = .71f, stiffness = 240f), label = "edge size")

    fun preview(latest: JSONObject, action: String = "stock") {
        if (!installed) return
        val now = SystemClock.elapsedRealtime()
        latest.put("preview", maxOf(now, latest.optLong("preview") + 1))
        latest.put("preview_kind", selected)
        latest.put("preview_action", action)
    }

    fun moveButton(right: Boolean, y: Float) = onEdit { latest ->
        val stored = sideKeyPositions(latest, legacy)
        latest.put("positions", JSONArray().apply {
            stored.forEachIndexed { index, point ->
                val value = if (index == selected) SideKeyPosition(right, y) else point
                put(JSONObject().put("right", value.right).put("y", value.y.toDouble()))
            }
        }.toString())
        preview(latest)
    }

    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        SideKeyHeading("Edge & Calibration")
        Surface(
            color = colors.surfaceContainerHigh, contentColor = colors.onSurface,
            shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxWidth(),
        ) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(15.dp)) {
                    DeviceEdge(positions, selected, position, previewSize, strength) { selected = it }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text("Button position", style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
                        for (i in labels.indices) {
                            FilterChip(i == selected, onClick = { selected = i }, label = { Text(labels[i]) })
                        }
                    }
                }
                SliderLabel("Vertical position", position)
                Slider(position, { position = it }, valueRange = .04f.. .96f,
                    onValueChangeFinished = { moveButton(current.right, position) })
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FilterChip(!current.right, { moveButton(false, position) }, label = { Text("Left edge") })
                    FilterChip(current.right, { moveButton(true, position) }, label = { Text("Right edge") })
                }
                SliderLabel("Arc size", scale)
                Slider(scale, { scale = it }, valueRange = .65f..1.5f,
                    onValueChangeFinished = { onEdit { it.put("edge_size", scale.toDouble()); preview(it) } })
                SliderLabel("Intensity", strength)
                Slider(strength, { strength = it }, valueRange = .35f..1f,
                    onValueChangeFinished = { onEdit { it.put("edge_intensity", strength.toDouble()); preview(it) } })
                SliderLabel("Spring", springiness)
                Slider(springiness, { springiness = it },
                    onValueChangeFinished = {
                        onEdit { it.put("elasticity", (springiness * 100).roundToInt()); preview(it) }
                    })
                Button(onClick = { onEdit { preview(it) } }, enabled = installed) { Text("Test edge") }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { onEdit { preview(it, "player") } }, enabled = installed) { Text("Test player") }
                    TextButton(onClick = { onEdit { preview(it, "battery") } }, enabled = installed) { Text("Test battery") }
                }
            }
        }
        val toggles = listOf(
            Triple("feedback", "feedback", "Arc Edge Bulge"),
            Triple("mini_player", "miniPlayer", "Mini Player"),
            Triple("battery_pill", "batteryPill", "Battery Pill"),
            Triple("battery_activity", "batteryActivity", "Show battery on power change"),
            Triple("launcher_return", "launcherReturn", "Launcher Return"),
            Triple("haptics", "haptics", "Haptic feedback"),
        )
        for ((key, oldKey, title) in toggles) {
            SideKeySwitch(title, prefs.optBoolean(key, legacy?.optBoolean(oldKey, true) ?: true)) { checked ->
                onEdit { it.put(key, checked) }
            }
        }
    }
}

@Composable
private fun SliderLabel(title: String, fraction: Float) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(title, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.titleSmall)
        Text("${(fraction * 100f).roundToInt()}%", color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun DeviceEdge(
    positions: List<SideKeyPosition>,
    selected: Int,
    position: Float,
    scale: Float,
    strength: Float,
    onSelect: (Int) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.width(108.dp).height(174.dp), contentAlignment = Alignment.Center) {
        Canvas(
            Modifier.width(102.dp).height(170.dp).pointerInput(positions, selected, position) {
                detectTapGestures { point ->
                    val right = point.x >= size.width / 2f
                    val normalized = ((point.y - 7.dp.toPx()) / (size.height - 14.dp.toPx())).coerceIn(0f, 1f)
                    positions.indices.filter { positions[it].right == right }
                        .minByOrNull { abs(positions[it].y - normalized) }?.let(onSelect)
                }
            },
        ) {
            val left = 10.dp.toPx()
            val top = 7.dp.toPx()
            val width = size.width - 2 * left
            val h = size.height - 2 * top
            val r = CornerRadius(14.dp.toPx())
            drawRoundRect(Brush.verticalGradient(listOf(colors.surfaceContainerLowest, colors.surfaceContainerHighest)),
                Offset(left, top), Size(width, h), r)
            drawRoundRect(colors.outlineVariant, Offset(left, top), Size(width, h), r, style = Stroke(1.dp.toPx()))
            for (i in positions.indices) {
                val point = positions[i]
                val x = if (point.right) left + width else left
                val y = top + h * if (i == selected) position else point.y
                val tint = if (i == selected) colors.primary else colors.outline
                val radius = if (i == selected) 4.dp.toPx() else 2.5.dp.toPx()
                if (i == selected) {
                    val depth = 14.dp.toPx() * scale * if (point.right) -1 else 1
                    val span = 17.dp.toPx() * scale
                    val drop = Path().apply {
                        moveTo(x, y - span)
                        cubicTo(x, y - span * .55f, x + depth, y - span * .48f, x + depth, y)
                        cubicTo(x + depth, y + span * .48f, x, y + span * .55f, x, y + span)
                        close()
                    }
                    drawPath(drop, tint.copy(alpha = .46f * strength))
                    drawPath(drop, tint.copy(alpha = strength), style = Stroke(1.dp.toPx()))
                }
                drawCircle(tint, radius, Offset(x, y))
            }
        }
    }
}
