package com.novacain.arc.ui.screens

import android.os.SystemClock
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

// Ordered for UI ergonomics: Essential Key first, then Power, Volume up, Volume down.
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
    palette: SideKeyPalette,
    onEdit: ((JSONObject) -> Unit) -> Unit,
) {
    val positions = sideKeyPositions(prefs, legacy)
    var selected by remember { mutableIntStateOf(3) } // Default: Essential Key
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
        SideKeyHeading("Positions", palette)
        SideKeyCard(palette = palette, radius = 24.dp) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    MinimalBezelPreview(
                        positions = positions,
                        selected = selected,
                        liveY = position,
                        palette = palette,
                        onSelect = { selected = it },
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        for ((index, label) in buttonOrder) {
                            val active = index == selected
                            MonochromeChip(
                                text = label,
                                selected = active,
                                palette = palette,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { selected = index },
                            )
                        }
                    }
                }

                // Side selector (Left / Right edge)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    MonochromeChip(
                        text = "Left edge",
                        selected = !current.right,
                        palette = palette,
                        modifier = Modifier.weight(1f),
                        onClick = { commitPosition(false, position) },
                    )
                    MonochromeChip(
                        text = "Right edge",
                        selected = current.right,
                        palette = palette,
                        modifier = Modifier.weight(1f),
                        onClick = { commitPosition(true, position) },
                    )
                }

                // Vertical Y-position monochrome slider with live edge pill trigger
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    MonochromeSliderHeader("Vertical position", position, palette)
                    MonochromeSlider(
                        value = position,
                        valueRange = .04f.. .96f,
                        palette = palette,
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

                // Live test triggers
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SideKeyPrimaryPillButton(
                        text = "Test",
                        palette = palette,
                        enabled = installed,
                        onClick = { onEdit { triggerPreview(it, "stock") } },
                    )
                    SideKeySecondaryPillButton(
                        text = "Mini Player",
                        palette = palette,
                        enabled = installed,
                        onClick = { onEdit { triggerPreview(it, "player") } },
                    )
                    SideKeySecondaryPillButton(
                        text = "Battery",
                        palette = palette,
                        enabled = installed,
                        onClick = { onEdit { triggerPreview(it, "battery") } },
                    )
                }
            }
        }

        SideKeyHeading("Feedback & Overlays", palette)
        SideKeyCard(palette = palette, radius = 22.dp) {
            val toggles = listOf(
                Triple("feedback", "feedback", "Side Pill"),
                Triple("mini_player", "miniPlayer", "Mini Player"),
                Triple("battery_pill", "batteryPill", "Battery Pill"),
                Triple("battery_activity", "batteryActivity", "Battery on power change"),
                Triple("launcher_return", "launcherReturn", "Launcher Return"),
                Triple("haptics", "haptics", "Haptic feedback"),
            )
            toggles.forEachIndexed { idx, (key, oldKey, title) ->
                if (idx > 0) SideKeyDivider(palette)
                val checked = prefs.optBoolean(key, legacy?.optBoolean(oldKey, true) ?: true)
                SideKeySwitchRow(title, checked, palette) { next ->
                    onEdit { it.put(key, next) }
                }
            }
            SideKeyDivider(palette)
            Column(
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 10.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                MonochromeSliderHeader("Spring elasticity", springiness, palette)
                MonochromeSlider(
                    value = springiness,
                    valueRange = 0f..1f,
                    palette = palette,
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
private fun MonochromeChip(
    text: String,
    selected: Boolean,
    palette: SideKeyPalette,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(14.dp)
    Surface(
        modifier = modifier
            .clip(shape)
            .clickable(onClick = onClick),
        shape = shape,
        color = if (selected) palette.buttonBg else palette.cardElevated,
        contentColor = if (selected) palette.buttonFg else palette.textSecondary,
        border = if (selected) null else BorderStroke(1.dp, palette.border),
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = 13.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                ),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun MonochromeSliderHeader(title: String, fraction: Float, palette: SideKeyPalette) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            color = palette.textPrimary,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium),
        )
        Text(
            text = "${(fraction * 100f).roundToInt()}%",
            color = palette.textPrimary,
            style = MaterialTheme.typography.labelLarge.copy(
                fontSize = 13.sp,
                fontFeatureSettings = "tnum",
            ),
        )
    }
}

@Composable
private fun MonochromeSlider(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    palette: SideKeyPalette,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
) {
    Slider(
        value = value,
        onValueChange = onValueChange,
        valueRange = valueRange,
        onValueChangeFinished = onValueChangeFinished,
        colors = SliderDefaults.colors(
            thumbColor = palette.sliderTrackActive,
            activeTrackColor = palette.sliderTrackActive,
            inactiveTrackColor = palette.sliderTrackInactive,
            activeTickColor = Color.Transparent,
            inactiveTickColor = Color.Transparent,
        ),
    )
}

@Composable
private fun MinimalBezelPreview(
    positions: List<SideKeyPosition>,
    selected: Int,
    liveY: Float,
    palette: SideKeyPalette,
    onSelect: (Int) -> Unit,
) {
    val bodyFill = if (palette.dark) Color(0xFF070709) else Color(0xFFF3F3F6)
    val bezelStroke = palette.borderStrong
    val activeDot = palette.textPrimary
    val mutedDot = palette.textSecondary.copy(alpha = 0.45f)
    val pillFill = Color(0xFF000000)
    val pillStroke = Color(0xFF3A3A40)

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
                    // Crisp floating vertical black capsule with gap from bezel
                    val gap = 4.5.dp.toPx()
                    val pillW = 13.dp.toPx()
                    val pillH = 20.dp.toPx()
                    val pillLeft = if (p.right) edgeX - gap - pillW else edgeX + gap
                    val pillTop = (y - pillH / 2f).coerceIn(insetY + 6.dp.toPx(), insetY + frameH - pillH - 6.dp.toPx())
                    val pillCorner = CornerRadius(pillW / 2f)
                    drawRoundRect(pillFill, Offset(pillLeft, pillTop), Size(pillW, pillH), pillCorner)
                    drawRoundRect(pillStroke, Offset(pillLeft, pillTop), Size(pillW, pillH), pillCorner, style = Stroke(1.dp.toPx()))
                    drawCircle(Color.White, 1.8.dp.toPx(), Offset(pillLeft + pillW / 2f, pillTop + pillH / 2f))

                    // Crisp white bezel position bar
                    val markH = 14.dp.toPx()
                    val markW = 2.5.dp.toPx()
                    val markLeft = if (p.right) edgeX - markW / 2f else edgeX - markW / 2f
                    drawRoundRect(
                        activeDot,
                        Offset(markLeft, y - markH / 2f),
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
