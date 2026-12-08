package com.novacain.arc.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.novacain.arc.R
import com.novacain.arc.sdk.UiSchemaItem
import com.novacain.arc.ui.components.ArcSegmentedCard
import com.novacain.arc.ui.components.ArcSegmentedGroup
import com.novacain.arc.ui.components.ArcSegmentedRow
import com.novacain.arc.ui.state.UiSchemaState
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun UiSchemaRenderer(
    schema: List<UiSchemaItem>,
    rawPrefsJson: String,
    onUpdateJson: (String) -> Unit,
    onTriggerAction: (UiSchemaItem.Action) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (schema.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    val values = remember(schema, rawPrefsJson) { UiSchemaState.readValues(schema, rawPrefsJson) }
    var activeSelect by remember { mutableStateOf<UiSchemaItem.Select?>(null) }

    ArcSegmentedGroup(modifier = modifier) {
        schema.forEachIndexed { index, item ->
            when (item) {
                is UiSchemaItem.Section -> {
                    Column(modifier = Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp)) {
                        Text(item.title, style = MaterialTheme.typography.titleMedium, color = colors.onSurface)
                        item.summary?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
                        }
                    }
                }

                is UiSchemaItem.Toggle -> {
                    val checked = values[item.key] as? Boolean ?: item.defaultValue
                    ArcSegmentedRow(
                        title = item.title,
                        subtitle = item.summary,
                        subtitleMaxLines = 3,
                        index = index,
                        count = schema.size,
                        trailing = {
                            Switch(
                                checked = checked,
                                onCheckedChange = {
                                    onUpdateJson(UiSchemaState.writeToggle(rawPrefsJson, item.key, it))
                                },
                            )
                        },
                        onClick = {
                            onUpdateJson(UiSchemaState.writeToggle(rawPrefsJson, item.key, !checked))
                        },
                    )
                }

                is UiSchemaItem.Slider -> {
                    val persisted = (values[item.key] as? Float ?: item.defaultValue)
                        .coerceIn(item.min, item.max)
                    var sliderValue by remember(item.key, persisted) {
                        mutableFloatStateOf(
                            UiSchemaState.snapAndClamp(persisted, item.min, item.max, item.step),
                        )
                    }
                    val discreteSteps = remember(item.min, item.max, item.step) {
                        if (item.step <= 0f) {
                            0
                        } else {
                            val totalIntervals = ((item.max - item.min) / item.step).roundToInt()
                            if (totalIntervals in 2..10) totalIntervals - 1 else 0
                        }
                    }

                    ArcSegmentedCard(index = index, count = schema.size) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (!item.summary.isNullOrBlank()) {
                                    Text(
                                        text = item.summary.orEmpty(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.onSurfaceVariant,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Text(
                                text = UiSchemaState.formatSliderValue(item, sliderValue),
                                style = MaterialTheme.typography.labelLarge,
                                color = colors.primary,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                        Slider(
                            value = sliderValue,
                            onValueChange = { next ->
                                sliderValue = UiSchemaState.snapAndClamp(next, item.min, item.max, item.step)
                            },
                            onValueChangeFinished = {
                                onUpdateJson(UiSchemaState.writeSlider(rawPrefsJson, item, sliderValue))
                            },
                            valueRange = item.min..item.max,
                            steps = discreteSteps,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                is UiSchemaItem.Select -> {
                    val selected = values[item.key] as? String ?: item.defaultValue
                    val selectedLabel = item.options.firstOrNull { it.value == selected }?.label ?: selected
                    val inlineChips = item.options.size <= 4 && item.options.all { it.label.length <= 24 }
                    if (inlineChips) {
                        ArcSegmentedCard(index = index, count = schema.size) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (!item.summary.isNullOrBlank()) {
                                    Text(
                                        text = item.summary.orEmpty(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.onSurfaceVariant,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            FlowRow(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                item.options.forEach { opt ->
                                    FilterChip(
                                        selected = opt.value == selected,
                                        onClick = {
                                            onUpdateJson(
                                                UiSchemaState.writeSelect(rawPrefsJson, item, opt.value),
                                            )
                                        },
                                        label = {
                                            Text(
                                                text = opt.label,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        },
                                    )
                                }
                            }
                        }
                    } else {
                        ArcSegmentedRow(
                            title = item.title,
                            subtitle = item.summary,
                            subtitleMaxLines = 3,
                            index = index,
                            count = schema.size,
                            trailing = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = selectedLabel,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = colors.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.widthIn(max = 140.dp),
                                    )
                                    Icon(
                                        painter = painterResource(R.drawable.ic_chevron_right),
                                        contentDescription = null,
                                        tint = colors.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            },
                            onClick = { activeSelect = item },
                        )
                    }
                }

                is UiSchemaItem.Action -> {
                    ArcSegmentedRow(
                        title = item.title,
                        subtitle = item.summary,
                        subtitleMaxLines = 3,
                        index = index,
                        count = schema.size,
                        trailing = {
                            Button(onClick = { onTriggerAction(item) }) {
                                Text("Run", maxLines = 1, softWrap = false)
                            }
                        },
                        onClick = { onTriggerAction(item) },
                    )
                }
            }
        }
    }

    activeSelect?.let { selectItem ->
        val selected = values[selectItem.key] as? String ?: selectItem.defaultValue
        ModalBottomSheet(
            onDismissRequest = { activeSelect = null },
            dragHandle = { BottomSheetDefaults.DragHandle() },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(selectItem.title, style = MaterialTheme.typography.headlineSmall)
                if (!selectItem.summary.isNullOrBlank()) {
                    Text(
                        text = selectItem.summary.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                }
                selectItem.options.forEach { opt ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onUpdateJson(UiSchemaState.writeSelect(rawPrefsJson, selectItem, opt.value))
                                activeSelect = null
                            }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        RadioButton(selected = opt.value == selected, onClick = null)
                        Text(opt.label, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
    }
}
