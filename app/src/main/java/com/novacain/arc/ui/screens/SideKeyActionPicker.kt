package com.novacain.arc.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.novacain.arc.R

internal data class SideKeyAction(val id: String, val label: String, val description: String)

private val actions = listOf(
    SideKeyAction("stock", "Stock", "Keep the original button action"),
    SideKeyAction("none", "None", "Leave this gesture unassigned"),
    SideKeyAction("torch", "Flashlight", "Toggle the rear flashlight"),
    SideKeyAction("screenshot", "Screenshot", "Capture the screen without the overlay"),
    SideKeyAction("camera", "Camera", "Open the camera"),
    SideKeyAction("media", "Play / Pause", "Toggle the current media session"),
    SideKeyAction("player", "Mini Player", "Show media controls and track position"),
    SideKeyAction("battery", "Battery", "Show charge level and status"),
    SideKeyAction("ringer", "Ringer Mode", "Cycle ring, vibrate and silent"),
    SideKeyAction("screen_clips", "Screen Clips", "Open the capture tool"),
    SideKeyAction("app", "Open app", "Open the configured app"),
).associateBy { it.id }

internal fun sideKeyAction(id: String): SideKeyAction = actions[id] ?: actions.getValue("none")

@Composable
internal fun SideKeyHeading(title: String) {
    Text(
        title, Modifier.padding(start = 4.dp, top = 14.dp, bottom = 7.dp),
        color = MaterialTheme.colorScheme.onSurface,
        style = MaterialTheme.typography.titleLarge,
    )
}

@Composable
internal fun SideKeySwitch(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
        color = colors.surfaceContainerHigh, contentColor = colors.onSurface,
        onClick = { onChange(!checked) },
    ) {
        Row(
            Modifier.padding(start = 16.dp, end = 12.dp).heightIn(min = 54.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, Modifier.weight(1f), color = colors.onSurface, style = MaterialTheme.typography.titleSmall)
            Switch(checked, onCheckedChange = onChange)
        }
    }
}

@Composable
internal fun SideKeyActionRow(title: String, action: SideKeyAction, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(18.dp),
        color = colors.surfaceContainerHigh, contentColor = colors.onSurface, onClick = onClick,
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SideKeyIconTile(action.id, false)
            Column(Modifier.weight(1f)) {
                Text(title, color = colors.onSurface, style = MaterialTheme.typography.titleSmall)
                Text(action.label, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            Icon(painterResource(R.drawable.ic_chevron_right), null, Modifier.size(18.dp), tint = colors.onSurfaceVariant)
        }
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
        containerColor = colors.surfaceContainer,
        contentColor = colors.onSurface,
    ) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 16.dp)) {
            Text(title, color = colors.onSurface, style = MaterialTheme.typography.headlineSmall)
            Text("Choose an action", Modifier.padding(bottom = 14.dp), color = colors.onSurfaceVariant)
            LazyColumn(
                modifier = Modifier.heightIn(max = 595.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(options, key = { it.id }) { action ->
                    val active = action.id == selected
                    val foreground = if (active) colors.onPrimaryContainer else colors.onSurface
                    Surface(
                        onClick = { onSelect(action.id) }, modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(17.dp),
                        color = if (active) colors.primaryContainer else colors.surfaceContainerHigh,
                        contentColor = foreground,
                    ) {
                        Row(
                            Modifier.padding(horizontal = 10.dp, vertical = 5.dp).heightIn(min = 48.dp),
                            horizontalArrangement = Arrangement.spacedBy(11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            SideKeyIconTile(action.id, active)
                            Column(Modifier.weight(1f)) {
                                Text(action.label, color = foreground, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    action.description,
                                    color = if (active) foreground else colors.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                )
                            }
                            if (active) Icon(painterResource(R.drawable.ic_check), "Selected", Modifier.size(19.dp), tint = foreground)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SideKeyIconTile(id: String, active: Boolean) {
    val colors = MaterialTheme.colorScheme
    Surface(
        color = if (active) colors.primary else colors.secondaryContainer,
        shape = RoundedCornerShape(12.dp),
    ) {
        Box(Modifier.size(37.dp), contentAlignment = Alignment.Center) {
            SideKeyActionIcon(id, if (active) colors.onPrimary else colors.onSecondaryContainer)
        }
    }
}

@Composable
private fun SideKeyActionIcon(id: String, tint: Color) {
    Canvas(Modifier.size(21.dp)) {
        val u = size.width / 24f
        val w = 1.65f * u
        val style = Stroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun line(vararg xy: Float) = drawPath(Path().apply {
            moveTo(xy[0] * u, xy[1] * u)
            for (i in 2 until xy.size step 2) lineTo(xy[i] * u, xy[i + 1] * u)
        }, tint, style = style)
        fun box(x: Float, y: Float, h: Float, width: Float, r: Float = 2f) =
            drawRoundRect(tint, Offset(x * u, y * u), Size(width * u, h * u), CornerRadius(r * u), style = style)
        when (id) {
            "none" -> {
                drawCircle(tint, 8.5f * u, style = style)
                line(6f, 18f, 18f, 6f)
            }
            "torch" -> line(6f, 3f, 18f, 3f, 15f, 9f, 14f, 11f, 14f, 21f, 10f, 21f, 10f, 11f, 9f, 9f, 6f, 3f)
            "camera" -> {
                box(3f, 6f, 13f, 18f)
                line(8f, 6f, 10f, 3f, 15f, 3f, 17f, 6f)
                drawCircle(tint, 3.2f * u, Offset(12f * u, 12.5f * u), style = style)
            }
            "screenshot", "screen_clips" -> {
                line(4f, 9f, 4f, 4f, 9f, 4f)
                line(15f, 4f, 20f, 4f, 20f, 9f)
                line(20f, 15f, 20f, 20f, 15f, 20f)
                line(9f, 20f, 4f, 20f, 4f, 15f)
                drawCircle(tint, 2.4f * u, style = style)
            }
            "media", "player" -> {
                if (id == "player") box(2f, 3f, 18f, 20f, 5f)
                line(9f, 7f, 17f, 12f, 9f, 17f, 9f, 7f)
            }
            "battery" -> {
                drawArc(tint, -90f, 280f, false, Offset(3f * u, 3f * u), Size(18f * u, 18f * u), style = style)
                line(13f, 7f, 10f, 12f, 14f, 12f, 11f, 17f)
            }
            "ringer" -> {
                line(5f, 9f, 9f, 9f, 14f, 4f, 14f, 20f, 9f, 15f, 5f, 15f, 5f, 9f)
                drawArc(tint, -52f, 104f, false, Offset(7f * u, 5f * u), Size(14f * u, 14f * u), style = style)
            }
            "app" -> box(4f, 4f, 16f, 16f, 4f)
            else -> line(4f, 15f, 8f, 15f, 12f, 6f, 16f, 15f, 20f, 15f)
        }
    }
}
