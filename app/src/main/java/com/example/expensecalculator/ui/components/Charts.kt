package com.example.expensecalculator.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

data class ChartSlice(val value: Float, val color: Color)

@Composable
fun DonutChart(
    slices: List<ChartSlice>,
    modifier: Modifier = Modifier,
    size: Dp = 180.dp,
    thickness: Dp = 22.dp,
    center: @Composable () -> Unit = {},
) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(slices) {
        progress.snapTo(0f)
        progress.animateTo(1f, tween(700, easing = FastOutSlowInEasing))
    }
    val track = MaterialTheme.colorScheme.surfaceVariant
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val stroke = thickness.toPx()
            val arcSize = Size(this.size.width - stroke, this.size.height - stroke)
            val topLeft = Offset(stroke / 2, stroke / 2)
            drawArc(track, 0f, 360f, false, topLeft, arcSize, style = Stroke(stroke))
            val total = slices.sumOf { it.value.toDouble() }.toFloat()
            if (total <= 0f) return@Canvas
            val gap = if (slices.size > 1) 2.5f else 0f
            var start = -90f
            slices.forEach { s ->
                val sweep = 360f * (s.value / total) * progress.value
                if (sweep > gap) {
                    drawArc(
                        s.color, start + gap / 2, sweep - gap, false, topLeft, arcSize,
                        style = Stroke(stroke, cap = StrokeCap.Butt),
                    )
                }
                start += sweep
            }
        }
        center()
    }
}

data class BarGroup(val label: String, val values: List<Float>)

/** Grouped vertical bars (e.g. income vs expense per month). */
@Composable
fun BarChart(
    groups: List<BarGroup>,
    colors: List<Color>,
    modifier: Modifier = Modifier,
    height: Dp = 160.dp,
    highlightLast: Boolean = true,
    valueLabel: (Float) -> String = { "" },
) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(groups) {
        progress.snapTo(0f)
        progress.animateTo(1f, tween(600, easing = FastOutSlowInEasing))
    }
    val max = groups.flatMap { it.values }.maxOrNull()?.takeIf { it > 0 } ?: 1f
    val grid = MaterialTheme.colorScheme.outlineVariant
    Column(modifier.fillMaxWidth()) {
        Text(
            valueLabel(max), style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            Modifier.fillMaxWidth().height(height),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.Bottom,
        ) {
            groups.forEachIndexed { gi, g ->
                val dim = highlightLast && gi != groups.lastIndex
                Canvas(Modifier.weight(1f).fillMaxHeight()) {
                    // baseline grid
                    drawLine(grid, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
                    val n = g.values.size
                    val barW = (size.width * 0.6f / n).coerceAtMost(14.dp.toPx())
                    val totalW = barW * n + (n - 1) * 3.dp.toPx()
                    var x = (size.width - totalW) / 2
                    g.values.forEachIndexed { i, v ->
                        val h = (v / max) * size.height * progress.value
                        val c = colors[i % colors.size].let { if (dim) it.copy(alpha = 0.55f) else it }
                        if (h > 0f) {
                            drawRoundRect(
                                c, Offset(x, size.height - h), Size(barW, h),
                                CornerRadius(barW / 2, barW / 2),
                            )
                        }
                        x += barW + 3.dp.toPx()
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth()) {
            groups.forEach { g ->
                Text(
                    g.label, Modifier.weight(1f), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Thin daily spending bars for one month. */
@Composable
fun DailySpark(values: List<Double>, color: Color, modifier: Modifier = Modifier, height: Dp = 64.dp) {
    val max = values.maxOrNull()?.takeIf { it > 0 } ?: 1.0
    val track = MaterialTheme.colorScheme.surfaceVariant
    Canvas(modifier.fillMaxWidth().height(height)) {
        val n = values.size.coerceAtLeast(1)
        val slot = size.width / n
        val w = (slot * 0.6f).coerceAtLeast(2f)
        values.forEachIndexed { i, v ->
            // The first day is on the right in right-to-left languages.
            val slotX = (if (layoutDirection == LayoutDirection.Rtl) n - 1 - i else i) * slot
            val x = slotX + (slot - w) / 2
            drawRoundRect(track, Offset(x, 0f), Size(w, size.height), CornerRadius(w / 2))
            val h = (v / max).toFloat() * size.height
            if (h > 0) drawRoundRect(color, Offset(x, size.height - h), Size(w, h), CornerRadius(w / 2))
        }
    }
}

@Composable
fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(10.dp)) { drawCircle(color) }
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelMedium)
    }
}
