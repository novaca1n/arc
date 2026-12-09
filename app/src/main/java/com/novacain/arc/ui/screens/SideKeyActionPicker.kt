package com.novacain.arc.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.novacain.arc.R

internal data class SideKeyAction(val id: String, val label: String)

private val actions = listOf(
    SideKeyAction("stock", "Stock"),
    SideKeyAction("none", "None"),
    SideKeyAction("torch", "Flashlight"),
    SideKeyAction("screenshot", "Screenshot"),
    SideKeyAction("camera", "Camera"),
    SideKeyAction("media", "Play / Pause"),
    SideKeyAction("player", "Mini Player"),
    SideKeyAction("battery", "Battery"),
    SideKeyAction("ringer", "Ringer Mode"),
    SideKeyAction("screen_clips", "Screen Clips"),
    SideKeyAction("app", "Open app"),
).associateBy { it.id }

internal fun sideKeyAction(id: String): SideKeyAction = actions[id] ?: actions.getValue("none")

@Composable
internal fun SideKeyHeading(title: String) {
    Text(
        text = title,
        modifier = Modifier.padding(start = 6.dp, top = 8.dp, bottom = 6.dp),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.titleSmall,
    )
}

@Composable
internal fun SideKeyCard(
    radius: Dp = 22.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(radius),
        color = colors.surfaceContainerHigh,
        contentColor = colors.onSurface,
    ) {
        Column(content = content)
    }
}

@Composable
internal fun SideKeyDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        thickness = 1.dp,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
    )
}

@Composable
internal fun SideKeySwitchRow(
    title: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .heightIn(min = 38.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            modifier = Modifier.weight(1f),
            color = colors.onSurface,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
internal fun SideKeyActionRow(
    title: String,
    action: SideKeyAction,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .heightIn(min = 28.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = title,
            modifier = Modifier.weight(1f),
            color = colors.onSurface,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = action.label,
            color = colors.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Icon(
            painter = painterResource(R.drawable.ic_chevron_right),
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = colors.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SideKeyActionPicker(
    title: String,
    options: List<SideKeyAction>,
    selected: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surfaceContainerLow,
        contentColor = colors.onSurface,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 18.dp, bottom = 22.dp),
        ) {
            Text(
                text = title,
                modifier = Modifier.padding(start = 6.dp, bottom = 14.dp),
                color = colors.onSurface,
                style = MaterialTheme.typography.headlineSmall,
            )
            LazyColumn(
                modifier = Modifier.heightIn(max = 520.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(options, key = { it.id }) { action ->
                    val active = action.id == selected
                    val rowShape = RoundedCornerShape(16.dp)
                    val iconTint = if (active) colors.onSecondaryContainer else colors.onSurfaceVariant
                    val textTint = if (active) colors.onSecondaryContainer else colors.onSurface
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(rowShape)
                            .background(if (active) colors.secondaryContainer else Color.Transparent)
                            .clickable { onSelect(action.id) }
                            .padding(horizontal = 14.dp, vertical = 13.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SideKeyActionIcon(id = action.id, tint = iconTint)
                        Text(
                            text = action.label,
                            modifier = Modifier.weight(1f),
                            color = textTint,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (active) {
                            Icon(
                                painter = painterResource(R.drawable.ic_check),
                                contentDescription = "Selected",
                                modifier = Modifier.size(18.dp),
                                tint = colors.onSecondaryContainer,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SideKeyActionIcon(id: String, tint: Color) {
    Canvas(Modifier.size(20.dp)) {
        val u = size.width / 24f
        val style = Stroke(1.75f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun line(vararg xy: Float) = drawPath(
            Path().apply {
                moveTo(xy[0] * u, xy[1] * u)
                for (i in 2 until xy.size step 2) lineTo(xy[i] * u, xy[i + 1] * u)
            },
            tint,
            style = style,
        )
        fun box(x: Float, y: Float, w: Float, h: Float, r: Float = 2.5f) =
            drawRoundRect(tint, Offset(x * u, y * u), Size(w * u, h * u), CornerRadius(r * u), style = style)

        when (id) {
            "none" -> {
                drawCircle(tint, 8.2f * u, style = style)
                line(6.5f, 17.5f, 17.5f, 6.5f)
            }
            "torch" -> {
                line(7f, 4f, 17f, 4f, 14.5f, 9f, 14f, 11f, 14f, 20f, 10f, 20f, 10f, 11f, 9.5f, 9f, 7f, 4f)
                line(9.5f, 9f, 14.5f, 9f)
            }
            "camera" -> {
                box(3f, 6.5f, 18f, 12.5f, 2.5f)
                line(8f, 6.5f, 9.8f, 3.8f, 14.2f, 3.8f, 16f, 6.5f)
                drawCircle(tint, 3.1f * u, Offset(12f * u, 12.8f * u), style = style)
            }
            "screenshot", "screen_clips" -> {
                line(4f, 9f, 4f, 4f, 9f, 4f)
                line(15f, 4f, 20f, 4f, 20f, 9f)
                line(20f, 15f, 20f, 20f, 15f, 20f)
                line(9f, 20f, 4f, 20f, 4f, 15f)
                drawCircle(tint, 2.2f * u, Offset(12f * u, 12f * u))
            }
            "media" -> {
                drawPath(
                    Path().apply {
                        moveTo(8f * u, 6f * u)
                        lineTo(18f * u, 12f * u)
                        lineTo(8f * u, 18f * u)
                        close()
                    },
                    tint,
                )
            }
            "player" -> {
                box(3f, 4.5f, 18f, 15f, 4f)
                drawPath(
                    Path().apply {
                        moveTo(10f * u, 8.5f * u)
                        lineTo(16f * u, 12f * u)
                        lineTo(10f * u, 15.5f * u)
                        close()
                    },
                    tint,
                )
            }
            "battery" -> {
                box(3.5f, 7.5f, 15.5f, 9f, 2.2f)
                line(20.5f, 10.5f, 20.5f, 13.5f)
                drawRoundRect(tint, Offset(6f * u, 10f * u), Size(8f * u, 4f * u), CornerRadius(1f * u))
            }
            "ringer" -> {
                drawPath(
                    Path().apply {
                        moveTo(6.5f * u, 16.5f * u)
                        lineTo(7.8f * u, 14.5f * u)
                        lineTo(7.8f * u, 10.5f * u)
                        cubicTo(7.8f * u, 6.2f * u, 16.2f * u, 6.2f * u, 16.2f * u, 10.5f * u)
                        lineTo(16.2f * u, 14.5f * u)
                        lineTo(17.5f * u, 16.5f * u)
                        close()
                    },
                    tint,
                    style = style,
                )
                line(12f, 4.5f, 12f, 6.2f)
                drawArc(tint, 15f, 150f, false, Offset(9.8f * u, 16.2f * u), Size(4.4f * u, 3.6f * u), style = style)
            }
            "app" -> box(4.5f, 4.5f, 15f, 15f, 4f)
            else -> box(9.2f, 5f, 5.6f, 14f, 2.8f)
        }
    }
}
