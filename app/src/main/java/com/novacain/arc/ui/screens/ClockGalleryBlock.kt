package com.novacain.arc.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.novacain.arc.faces.ClockFace
import com.novacain.arc.faces.ClockPrefs
import com.novacain.arc.faces.Clocks
import java.util.Locale
import kotlin.math.roundToInt

private val PreviewWellBackground = Color(0xFF141518)

private val CustomColorSwatches = listOf(
    Color(0xFFF0471E), // CMF Orange
    Color(0xFFFFFFFF), // Pure White
    Color(0xFFFFB300), // Amber
    Color(0xFFFF5252), // Coral
    Color(0xFF4ADE80), // Mint
    Color(0xFF38BDF8), // Sky
    Color(0xFFC084FC), // Lavender
    Color(0xFFFB7185), // Rose
    Color(0xFFE2E8F0), // Cool Gray
)

@Composable
fun ClockGalleryBlock(
    selectedStyle: String?,
    enabled: Boolean,
    rawPrefsJson: String,
    onSelectStyle: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val crdClockIds = remember { Clocks.IDS.toList() }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = "Clock faces (${crdClockIds.size})",
            style = MaterialTheme.typography.titleMedium,
            color = colors.onSurface,
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(items = crdClockIds, key = { it }) { clockId ->
                val selected = clockId == selectedStyle
                val previewPrefs = remember(rawPrefsJson, clockId) {
                    buildPreviewPrefs(rawPrefsJson, clockId)
                }
                val previewKey = remember(previewPrefs) { previewPrefs.toJson() }

                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = if (selected) colors.primaryContainer else colors.surfaceContainerHigh,
                    border = if (selected) BorderStroke(1.5.dp, colors.primary) else null,
                    modifier = Modifier
                        .width(152.dp)
                        .selectable(selected = selected, enabled = enabled, role = Role.RadioButton) {
                            onSelectStyle(clockId)
                        },
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(92.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(PreviewWellBackground),
                            contentAlignment = Alignment.Center,
                        ) {
                            AndroidView(
                                factory = { ctx ->
                                    val face = Clocks.create(ctx, clockId, ClockFace.FACE_SNAPSHOT)
                                    face.setRegionDark(true)
                                    face.setPrefs(previewPrefs.copy())
                                    face.asView().apply { tag = previewKey }
                                },
                                update = { view ->
                                    if (view.tag == previewKey) return@AndroidView
                                    val face = view as? ClockFace ?: return@AndroidView
                                    face.setRegionDark(true)
                                    face.setPrefs(previewPrefs.copy())
                                    view.tag = previewKey
                                },
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        Text(
                            text = Clocks.title(clockId),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) colors.onPrimaryContainer else colors.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ClockCustomColorCard(
    colorArgb: Int,
    onColorSelected: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val opaqueArgb = colorArgb or (0xFF shl 24)
    var red by remember(opaqueArgb) { mutableFloatStateOf(((opaqueArgb shr 16) and 0xFF).toFloat()) }
    var green by remember(opaqueArgb) { mutableFloatStateOf(((opaqueArgb shr 8) and 0xFF).toFloat()) }
    var blue by remember(opaqueArgb) { mutableFloatStateOf((opaqueArgb and 0xFF).toFloat()) }

    fun currentArgb(): Int =
        (0xFF shl 24) or
            (red.roundToInt().coerceIn(0, 255) shl 16) or
            (green.roundToInt().coerceIn(0, 255) shl 8) or
            blue.roundToInt().coerceIn(0, 255)

    val liveArgb = currentArgb()
    val hexLabel = String.format(Locale.US, "#%06X", liveArgb and 0x00FFFFFF)

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = colors.surfaceContainerHigh,
        shape = RoundedCornerShape(22.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Custom clock color",
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onSurface,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(Color(liveArgb))
                            .border(1.dp, colors.outlineVariant, CircleShape),
                    )
                    Text(
                        text = hexLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.primary,
                    )
                }
            }

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                CustomColorSwatches.forEach { swatch ->
                    val swatchArgb = swatch.toArgb()
                    val selected = swatchArgb == liveArgb
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(swatch)
                            .border(
                                width = if (selected) 2.5.dp else 1.dp,
                                color = if (selected) colors.primary else colors.outlineVariant,
                                shape = CircleShape,
                            )
                            .clickable { onColorSelected(swatchArgb) },
                    )
                }
            }

            RgbChannelSlider("Red", red, { red = it }, { onColorSelected(currentArgb()) })
            RgbChannelSlider("Green", green, { green = it }, { onColorSelected(currentArgb()) })
            RgbChannelSlider("Blue", blue, { blue = it }, { onColorSelected(currentArgb()) })
        }
    }
}

@Composable
private fun RgbChannelSlider(
    label: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            Text(
                text = value.roundToInt().toString(),
                style = MaterialTheme.typography.labelMedium,
                color = colors.primary,
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            valueRange = 0f..255f,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun buildPreviewPrefs(rawPrefsJson: String, clockId: String): ClockPrefs =
    ClockPrefs.fromJson(rawPrefsJson, Clocks.defaults(clockId)).apply {
        size = 1f
        offsetX = 0f
        offsetY = 0f
        seconds = false
        align = ClockPrefs.ALIGN_CENTER
    }
