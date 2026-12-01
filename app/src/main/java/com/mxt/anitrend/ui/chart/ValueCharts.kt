package com.mxt.anitrend.ui.chart

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlin.math.atan2

/** One exact value and its localized visible/accessibility presentation. */
data class ChartDatum(
    val id: String,
    val label: String,
    val value: Float,
    val formattedValue: String,
)

/** Accessible, selectable bar distribution. Tap a bar or select its labeled value below. */
@Composable
internal fun ValueBarChart(
    data: List<ChartDatum>,
    modifier: Modifier = Modifier,
) {
    if (data.isEmpty()) return

    var selectedId by remember(data) { mutableStateOf(data.first().id) }
    val selectedDatum = data.firstOrNull { it.id == selectedId } ?: data.first()
    val colorScheme = MaterialTheme.colorScheme
    val summary = remember(data) { data.accessibleSummary() }
    val maximum = remember(data) { data.maxOfOrNull { it.value }?.coerceAtLeast(1f) ?: 1f }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "${selectedDatum.label}: ${selectedDatum.formattedValue}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(184.dp)
                .semantics {
                    contentDescription = summary
                    stateDescription = "${selectedDatum.label}: ${selectedDatum.formattedValue}"
                }
                .pointerInput(data) {
                    detectTapGestures { tap ->
                        val inset = 8.dp.toPx()
                        val plotWidth = size.width - inset * 2f
                        if (plotWidth > 0f && tap.x >= inset && tap.x <= size.width - inset) {
                            val index = (((tap.x - inset) / plotWidth) * data.size).toInt().coerceIn(data.indices)
                            selectedId = data[index].id
                        }
                    }
                },
        ) {
            val inset = 8.dp.toPx()
            val top = 8.dp.toPx()
            val bottom = size.height - 8.dp.toPx()
            val plotWidth = size.width - inset * 2f
            val plotHeight = bottom - top
            if (plotWidth > 0f && plotHeight > 0f) {
                val gridColor = colorScheme.outlineVariant.copy(alpha = 0.55f)
                for (line in 0..4) {
                    val y = top + plotHeight * line / 4f
                    drawLine(
                        color = gridColor,
                        start = Offset(inset, y),
                        end = Offset(size.width - inset, y),
                        strokeWidth = 1.dp.toPx(),
                    )
                }
                val step = plotWidth / data.size
                val barWidth = step * 0.62f
                data.forEachIndexed { index, datum ->
                    val barHeight = (datum.value / maximum).coerceIn(0f, 1f) * plotHeight
                    val left = inset + step * index + (step - barWidth) / 2f
                    val topY = bottom - barHeight
                    val isSelected = datum.id == selectedId
                    drawRoundRect(
                        color = if (isSelected) colorScheme.primary else colorScheme.primary.copy(alpha = 0.58f),
                        topLeft = Offset(left, topY),
                        size = Size(barWidth, barHeight),
                        cornerRadius = CornerRadius(minOf(barWidth / 2f, 8.dp.toPx())),
                    )
                }
            }
        }
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(data, key = ChartDatum::id) { datum ->
                FilterChip(
                    selected = datum.id == selectedId,
                    onClick = { selectedId = datum.id },
                    label = { Text("${datum.label}: ${datum.formattedValue}", maxLines = 1) },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }
        }
    }
}

/** Accessible, selectable proportional donut distribution. */
@Composable
internal fun ValueDonutChart(
    data: List<ChartDatum>,
    modifier: Modifier = Modifier,
) {
    ValueDistributionChart(data = data, modifier = modifier, ringWidth = 28.dp)
}

/** Accessible, selectable proportional ring chart with its exact genre/value list. */
@Composable
internal fun ValueRingChart(
    data: List<ChartDatum>,
    modifier: Modifier = Modifier,
) {
    ValueDistributionChart(data = data, modifier = modifier, ringWidth = 20.dp)
}

@Composable
private fun ValueDistributionChart(
    data: List<ChartDatum>,
    modifier: Modifier,
    ringWidth: androidx.compose.ui.unit.Dp,
) {
    if (data.isEmpty()) return

    var selectedId by remember(data) { mutableStateOf(data.first().id) }
    val selectedDatum = data.firstOrNull { it.id == selectedId } ?: data.first()
    val colors = MaterialTheme.colorScheme
    val palette = remember(colors) {
        listOf(
            colors.primary,
            colors.secondary,
            colors.tertiary,
            colors.error,
            colors.primaryContainer,
            colors.secondaryContainer,
            colors.tertiaryContainer,
            colors.inversePrimary,
        )
    }
    val summary = remember(data) { data.accessibleSummary() }
    val total = remember(data) { data.sumOf { it.value.coerceAtLeast(0f).toDouble() }.toFloat() }
    val density = LocalDensity.current
    val chartSize = 176.dp
    val strokeWidth = with(density) { ringWidth.toPx() }

    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(chartSize + 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(
                modifier = Modifier
                    .size(chartSize)
                    .semantics {
                        contentDescription = summary
                        stateDescription = "${selectedDatum.label}: ${selectedDatum.formattedValue}"
                    }
                    .pointerInput(data) {
                        detectTapGestures { tap ->
                            if (total > 0f) {
                                val center = Offset(size.width / 2f, size.height / 2f)
                                val angle = Math.toDegrees(
                                    atan2(
                                        (tap.y - center.y).toDouble(),
                                        (tap.x - center.x).toDouble(),
                                    ),
                                ).toFloat()
                                val normalizedAngle = (angle + 90f + 360f) % 360f
                                val target = normalizedAngle / 360f * total
                                var accumulated = 0f
                                data.forEachIndexed { index, datum ->
                                    val amount = datum.value.coerceAtLeast(0f)
                                    if (amount > 0f && target >= accumulated && target < accumulated + amount) {
                                        selectedId = datum.id
                                        return@detectTapGestures
                                    }
                                    accumulated += amount
                                }
                            }
                        }
                    },
            ) {
                val diameter = size.minDimension
                val radius = diameter / 2f - strokeWidth / 2f
                val topLeft = Offset(center.x - radius, center.y - radius)
                val ringSize = Size(radius * 2f, radius * 2f)
                drawCircle(
                    color = colors.surfaceContainerHighest,
                    radius = radius,
                    style = Stroke(width = strokeWidth),
                )
                if (total > 0f) {
                    var startAngle = -90f
                    data.forEachIndexed { index, datum ->
                        val amount = datum.value.coerceAtLeast(0f)
                        if (amount > 0f) {
                            val sweep = amount / total * 360f
                            val isSelected = datum.id == selectedId
                            drawArc(
                                color = palette[index % palette.size].copy(alpha = if (isSelected) 1f else 0.76f),
                                startAngle = startAngle,
                                sweepAngle = (sweep - 1.5f).coerceAtLeast(0.5f),
                                useCenter = false,
                                topLeft = topLeft,
                                size = ringSize,
                                style = Stroke(
                                    width = strokeWidth * if (isSelected) 1.22f else 1f,
                                    cap = StrokeCap.Butt,
                                ),
                            )
                            startAngle += sweep
                        }
                    }
                }
            }
            Column(
                modifier = Modifier.width(104.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = selectedDatum.label,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = selectedDatum.formattedValue,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            data.forEachIndexed { index, datum ->
                val isSelected = datum.id == selectedId
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .selectable(
                            selected = isSelected,
                            role = Role.RadioButton,
                            onClick = { selectedId = datum.id },
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Spacer(
                        modifier = Modifier
                            .padding(horizontal = 4.dp)
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(palette[index % palette.size]),
                    )
                    Text(
                        text = datum.label,
                        modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = datum.formattedValue,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.End,
                    )
                }
            }
        }
    }
}

private fun List<ChartDatum>.accessibleSummary(): String = joinToString(separator = "; ") { datum ->
    "${datum.label}: ${datum.formattedValue} (${datum.value})"
}
