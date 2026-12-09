package com.novacain.arc.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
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
import androidx.compose.ui.unit.sp
import com.novacain.arc.R

@Immutable
internal data class SideKeyPalette(
    val dark: Boolean,
    val background: Color,
    val card: Color,
    val cardElevated: Color,
    val sheet: Color,
    val border: Color,
    val borderStrong: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val switchCheckedTrack: Color,
    val switchCheckedThumb: Color,
    val switchUncheckedTrack: Color,
    val switchUncheckedThumb: Color,
    val buttonBg: Color,
    val buttonFg: Color,
    val secondaryBg: Color,
    val secondaryFg: Color,
    val sliderTrackActive: Color,
    val sliderTrackInactive: Color,
)

@Composable
internal fun rememberSideKeyPalette(dark: Boolean = isSystemInDarkTheme()): SideKeyPalette =
    remember(dark) {
        if (dark) {
            SideKeyPalette(
                dark = true,
                background = Color(0xFF000000),
                card = Color(0xFF111113),
                cardElevated = Color(0xFF1A1A1E),
                sheet = Color(0xFF0C0C0E),
                border = Color(0xFF1F1F22),
                borderStrong = Color(0xFF2E2E34),
                textPrimary = Color(0xFFFFFFFF),
                textSecondary = Color(0xFF8E8E93),
                switchCheckedTrack = Color(0xFFFFFFFF),
                switchCheckedThumb = Color(0xFF000000),
                switchUncheckedTrack = Color(0xFF27272A),
                switchUncheckedThumb = Color(0xFFB4B4BC),
                buttonBg = Color(0xFFFFFFFF),
                buttonFg = Color(0xFF000000),
                secondaryBg = Color(0xFF1A1A1E),
                secondaryFg = Color(0xFFFFFFFF),
                sliderTrackActive = Color(0xFFFFFFFF),
                sliderTrackInactive = Color(0xFF27272A),
            )
        } else {
            SideKeyPalette(
                dark = false,
                background = Color(0xFFF5F5F7),
                card = Color(0xFFFFFFFF),
                cardElevated = Color(0xFFF0F0F3),
                sheet = Color(0xFFFFFFFF),
                border = Color(0xFFE5E5EA),
                borderStrong = Color(0xFFD1D1D6),
                textPrimary = Color(0xFF000000),
                textSecondary = Color(0xFF6E6E73),
                switchCheckedTrack = Color(0xFF000000),
                switchCheckedThumb = Color(0xFFFFFFFF),
                switchUncheckedTrack = Color(0xFFD4D4D8),
                switchUncheckedThumb = Color(0xFFFFFFFF),
                buttonBg = Color(0xFF000000),
                buttonFg = Color(0xFFFFFFFF),
                secondaryBg = Color(0xFFEEEEF2),
                secondaryFg = Color(0xFF000000),
                sliderTrackActive = Color(0xFF000000),
                sliderTrackInactive = Color(0xFFD4D4D8),
            )
        }
    }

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
internal fun SideKeyHeading(title: String, palette: SideKeyPalette) {
    Text(
        text = title,
        modifier = Modifier.padding(start = 6.dp, top = 8.dp, bottom = 6.dp),
        color = palette.textSecondary,
        style = MaterialTheme.typography.labelLarge.copy(
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 0.2.sp,
        ),
    )
}

@Composable
internal fun SideKeyCard(
    palette: SideKeyPalette,
    radius: Dp = 22.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(radius),
        color = palette.card,
        contentColor = palette.textPrimary,
        border = BorderStroke(1.dp, palette.border),
    ) {
        Column(content = content)
    }
}

@Composable
internal fun SideKeyDivider(palette: SideKeyPalette) {
    HorizontalDivider(
        modifier = Modifier.padding(horizontal = 16.dp),
        thickness = 1.dp,
        color = palette.border,
    )
}

@Composable
internal fun SideKeySwitchRow(
    title: String,
    checked: Boolean,
    palette: SideKeyPalette,
    onChange: (Boolean) -> Unit,
) {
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
            color = palette.textPrimary,
            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = palette.switchCheckedThumb,
                checkedTrackColor = palette.switchCheckedTrack,
                checkedBorderColor = Color.Transparent,
                uncheckedThumbColor = palette.switchUncheckedThumb,
                uncheckedTrackColor = palette.switchUncheckedTrack,
                uncheckedBorderColor = Color.Transparent,
            ),
        )
    }
}

@Composable
internal fun SideKeyActionRow(
    title: String,
    action: SideKeyAction,
    palette: SideKeyPalette,
    onClick: () -> Unit,
) {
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
            color = palette.textPrimary,
            style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = action.label,
            color = palette.textSecondary,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Icon(
            painter = painterResource(R.drawable.ic_chevron_right),
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = palette.textSecondary,
        )
    }
}

@Composable
internal fun SideKeyPrimaryPillButton(
    text: String,
    palette: SideKeyPalette,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 38.dp),
        shape = RoundedCornerShape(50),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = palette.buttonBg,
            contentColor = palette.buttonFg,
            disabledContainerColor = palette.cardElevated,
            disabledContentColor = palette.textSecondary,
        ),
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp))
    }
}

@Composable
internal fun SideKeySecondaryPillButton(
    text: String,
    palette: SideKeyPalette,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 38.dp),
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, palette.borderStrong),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = palette.secondaryBg,
            contentColor = palette.secondaryFg,
            disabledContainerColor = Color.Transparent,
            disabledContentColor = palette.textSecondary,
        ),
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SideKeyActionPicker(
    title: String,
    options: List<SideKeyAction>,
    selected: String,
    palette: SideKeyPalette,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        shape = sheetShape,
        containerColor = palette.sheet,
        contentColor = palette.textPrimary,
        scrimColor = Color(0xAA000000),
        dragHandle = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(palette.border),
                )
                Box(
                    modifier = Modifier
                        .padding(top = 12.dp, bottom = 10.dp)
                        .width(36.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(50))
                        .background(palette.borderStrong),
                )
            }
        },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 18.dp, bottom = 22.dp),
        ) {
            Text(
                text = title,
                modifier = Modifier.padding(start = 6.dp, bottom = 14.dp),
                color = palette.textPrimary,
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 20.sp, fontWeight = FontWeight.SemiBold),
            )
            LazyColumn(
                modifier = Modifier.heightIn(max = 520.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                items(options, key = { it.id }) { action ->
                    val active = action.id == selected
                    val rowShape = RoundedCornerShape(16.dp)
                    val rowModifier = if (active) {
                        Modifier
                            .fillMaxWidth()
                            .clip(rowShape)
                            .background(palette.cardElevated)
                            .border(1.dp, palette.borderStrong, rowShape)
                            .clickable { onSelect(action.id) }
                    } else {
                        Modifier
                            .fillMaxWidth()
                            .clip(rowShape)
                            .clickable { onSelect(action.id) }
                    }
                    Row(
                        modifier = rowModifier
                            .padding(horizontal = 14.dp, vertical = 13.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SideKeyActionIcon(
                            id = action.id,
                            tint = if (active) palette.textPrimary else palette.textSecondary,
                        )
                        Text(
                            text = action.label,
                            modifier = Modifier.weight(1f),
                            color = palette.textPrimary,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontSize = 15.sp,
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
                                tint = palette.textPrimary,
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
                // Crisp bell icon matching the pill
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
            else -> {
                // Stock: clean vertical side-key pill outline
                box(9.2f, 5f, 5.6f, 14f, 2.8f)
            }
        }
    }
}
