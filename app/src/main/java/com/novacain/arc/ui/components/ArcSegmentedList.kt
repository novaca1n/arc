package com.novacain.arc.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.novacain.arc.R
import com.novacain.arc.core.store.RestartPlan
import com.novacain.arc.runtime.pkg.TrustLevel

@Composable
fun arcSegmentedShape(
    index: Int,
    count: Int,
    pressed: Boolean = false,
    outerDp: Dp = 24.dp,
    innerDp: Dp = 6.dp,
): RoundedCornerShape {
    val springSpec = spring<Dp>(dampingRatio = 0.76f, stiffness = 460f)
    val outer by animateDpAsState(if (pressed) 16.dp else outerDp, springSpec, label = "segOuter")
    val inner by animateDpAsState(if (pressed) 12.dp else innerDp, springSpec, label = "segInner")
    val top = if (index == 0) outer else inner
    val bottom = if (index == count - 1) outer else inner
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

@Composable
fun ArcSegmentedGroup(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(3.dp),
        content = content,
    )
}

@Composable
fun ArcSegmentedCard(
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = arcSegmentedShape(index = index, count = count, pressed = false)
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surfaceContainerHigh)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        content = content,
    )
}

@Composable
fun ArcSegmentedRow(
    title: String,
    index: Int,
    count: Int,
    modifier: Modifier = Modifier,
    description: String? = null,
    subtitle: String? = null,
    titleMaxLines: Int = 2,
    subtitleMaxLines: Int = 2,
    enabled: Boolean = true,
    badgeText: String? = null,
    badgeIsWarning: Boolean = false,
    isOfficialVerified: Boolean = false,
    leading: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val shape = arcSegmentedShape(index = index, count = count, pressed = pressed)
    val colors = MaterialTheme.colorScheme
    val container by animateColorAsState(
        targetValue = if (pressed) colors.surfaceContainerHighest else colors.surfaceContainerHigh,
        animationSpec = tween(150),
        label = "rowContainer",
    )
    val textColor = if (enabled) colors.onSurface else colors.onSurface.copy(alpha = 0.42f)
    val subColor = if (enabled) colors.onSurfaceVariant else colors.onSurfaceVariant.copy(alpha = 0.42f)

    val rowModifier = modifier
        .fillMaxWidth()
        .clip(shape)
        .background(container)
        .let { base ->
            if (onClick != null) {
                base.clickable(
                    interactionSource = interaction,
                    indication = ripple(color = colors.onSurface),
                    enabled = enabled,
                    role = Role.Button,
                    onClick = onClick,
                )
            } else {
                base
            }
        }

    val hasDescription = !description.isNullOrBlank()
    val hasSubtitle = !subtitle.isNullOrBlank()
    ListItem(
        modifier = rowModifier,
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        leadingContent = leading,
        supportingContent = if (hasDescription || hasSubtitle) {
            {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (hasDescription) {
                        Text(
                            text = description.orEmpty(),
                            color = subColor,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (hasSubtitle) {
                        Text(
                            text = subtitle.orEmpty(),
                            color = if (hasDescription) subColor.copy(alpha = 0.8f) else subColor,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = subtitleMaxLines,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        } else null,
        trailingContent = if (!badgeText.isNullOrBlank() || trailing != null) {
            {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (!badgeText.isNullOrBlank()) {
                        val bg = if (badgeIsWarning) colors.errorContainer else colors.secondaryContainer
                        val fg = if (badgeIsWarning) colors.onErrorContainer else colors.onSecondaryContainer
                        Surface(color = bg, shape = RoundedCornerShape(12.dp)) {
                            Text(
                                text = badgeText,
                                color = fg,
                                maxLines = 1,
                                softWrap = false,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                    trailing?.invoke()
                }
            }
        } else null,
        headlineContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = title,
                    modifier = Modifier.weight(1f, fill = false),
                    color = textColor,
                    maxLines = titleMaxLines,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.titleMedium,
                )
                if (isOfficialVerified) VerifiedRepositoryIcon()
            }
        },
    )
}

@Composable
fun VerifiedRepositoryIcon() {
    Icon(
        painter = painterResource(R.drawable.ic_verified),
        contentDescription = "Verified official repository",
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(18.dp),
    )
}

@Composable
fun TrustBadge(
    trustLevel: TrustLevel,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val (label, bg, fg) = when (trustLevel) {
        TrustLevel.OFFICIAL -> Triple("Official", colors.primaryContainer, colors.onPrimaryContainer)
        TrustLevel.TOFU -> Triple("TOFU", colors.secondaryContainer, colors.onSecondaryContainer)
        TrustLevel.UNVERIFIED_DEV -> Triple("Dev", colors.tertiaryContainer, colors.onTertiaryContainer)
    }
    Surface(
        modifier = modifier,
        color = bg,
        shape = RoundedCornerShape(10.dp),
    ) {
        Text(
            text = label,
            color = fg,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
fun HostRestartBanner(
    restartPlan: RestartPlan,
    busy: Boolean,
    onRestartHosts: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (restartPlan.hostPackagesToRestart.isEmpty() && !restartPlan.requiresDeviceReboot) return
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = colors.secondaryContainer,
        shape = RoundedCornerShape(20.dp),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val message = when {
                restartPlan.requiresDeviceReboot && restartPlan.hostPackagesToRestart.isNotEmpty() ->
                    "Reboot required for system_server; restart ${restartPlan.hostPackagesToRestart.joinToString()}"
                restartPlan.requiresDeviceReboot ->
                    "Reboot required to apply system_server changes"
                else ->
                    "Restart ${restartPlan.hostPackagesToRestart.joinToString()} to apply changes"
            }
            Text(
                text = message,
                color = colors.onSecondaryContainer,
                style = MaterialTheme.typography.bodyMedium,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onDismiss, enabled = !busy) {
                    Text("Later")
                }
                if (restartPlan.hostPackagesToRestart.isNotEmpty()) {
                    Button(
                        onClick = onRestartHosts,
                        enabled = !busy,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.primary,
                            contentColor = colors.onPrimary,
                        ),
                    ) {
                        val label = if (restartPlan.hostPackagesToRestart.size == 1) {
                            "Restart ${restartPlan.hostPackagesToRestart.first().substringAfterLast('.')}"
                        } else {
                            "Restart hosts"
                        }
                        Text(label)
                    }
                }
            }
        }
    }
}
