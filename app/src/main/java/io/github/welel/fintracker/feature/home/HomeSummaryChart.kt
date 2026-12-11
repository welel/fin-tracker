package io.github.welel.fintracker.feature.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import io.github.welel.fintracker.R
import io.github.welel.fintracker.domain.Currency
import io.github.welel.fintracker.feature.moneyLabel
import java.math.BigInteger
import kotlin.math.atan2
import kotlin.math.hypot

internal val CompactChartHeight = 72.dp

@Composable
internal fun HomeSummaryChart(
    items: List<SummaryItem>,
    total: BigInteger?,
    currency: Currency,
    diameter: Dp,
    collapsed: Float,
    onCategories: (Set<String>) -> Unit,
    onAddTransaction: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val progress = if (items.isEmpty()) 0f else collapsed
    val areaHeight =
        if (total == null) 60.dp else lerp(diameter + 24.dp, CompactChartHeight, progress)
    BoxWithConstraints(Modifier.fillMaxWidth().height(areaHeight)) {
        if (total != null) {
            val chartWidth = lerp(diameter, maxWidth - 28.dp, progress)
            val chartHeight = lerp(diameter, 16.dp, progress)
            val barAlpha = ((progress - 0.4f) / 0.6f).coerceIn(0f, 1f)
            val openCategories by rememberUpdatedState(onCategories)
            Canvas(
                Modifier.align(Alignment.TopCenter)
                    .offset(y = lerp(8.dp, 6.dp, progress))
                    .size(chartWidth, chartHeight)
                    .clip(CircleShape)
                    .testTag(if (progress == 1f) "category-bar" else "category-ring")
                    .pointerInput(items, barAlpha > 0.5f) {
                        detectTapGestures { point ->
                            val fraction =
                                if (barAlpha > 0.5f) point.x / size.width
                                else {
                                    val x = (point.x / size.width - 0.5f) * 2f
                                    val y = (point.y / size.height - 0.5f) * 2f
                                    if (hypot(x, y) !in INNER_RADIUS..1f) return@detectTapGestures
                                    ((Math.toDegrees(atan2(y, x).toDouble()) + 450) % 360 / 360)
                                        .toFloat()
                                }
                            var end = 0f
                            items
                                .firstOrNull {
                                    end += it.fraction
                                    fraction < end
                                }
                                ?.let { openCategories(it.categoryIds) }
                        }
                    }
            ) {
                if (barAlpha < 1f) {
                    scale(1f, size.height / size.width, pivot = Offset.Zero) {
                        drawRing(
                            items,
                            colors.surfaceVariant,
                            colors.surfaceContainerLow,
                            1f - barAlpha,
                        )
                    }
                }
                if (barAlpha > 0f) {
                    var x = 0f
                    items.forEachIndexed { index, item ->
                        val width = size.width * item.fraction
                        val gap = if (index == 0) 0f else minOf(1.dp.toPx(), width / 2f)
                        drawRect(
                            item.color,
                            Offset(x + gap, 0f),
                            Size(width - gap, size.height),
                            alpha = barAlpha,
                        )
                        x += width
                    }
                }
            }
            if (items.isNotEmpty()) {
                val centerY = lerp(8.dp + diameter / 2, 46.dp, progress)
                val labelHeight = lerp(diameter * 0.44f, 44.dp, progress)
                val labelWidth =
                    lerp(diameter * 0.62f, (maxWidth - 120.dp).coerceAtLeast(1.dp), progress)
                val label = moneyLabel(total, currency)
                val labelStyle =
                    MaterialTheme.typography.headlineMedium.copy(
                        color = colors.onSurface,
                        fontSize = 28.sp,
                    )
                val measurer = rememberTextMeasurer()
                val naturalWidth =
                    remember(label, labelStyle, measurer) {
                        measurer
                            .measure(label, labelStyle, maxLines = 1)
                            .size
                            .width
                            .coerceAtLeast(1)
                    }
                val fit =
                    with(LocalDensity.current) {
                        minOf(
                            1f,
                            (diameter * 0.62f).toPx() / naturalWidth,
                            ((maxWidth - 120.dp).coerceAtLeast(1.dp)).toPx() /
                                (naturalWidth * (20f / 28f)),
                        )
                    }
                val fontSize = ((28f - 8f * progress) * fit).sp
                Box(
                    Modifier.align(Alignment.TopCenter)
                        .offset(y = centerY - labelHeight / 2)
                        .size(labelWidth, labelHeight),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        label,
                        maxLines = 1,
                        style = labelStyle,
                        fontSize = fontSize,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
        val buttonSize = lerp(56.dp, 48.dp, progress)
        Box(
            Modifier.align(Alignment.BottomEnd)
                .padding(end = 8.dp, bottom = lerp(14.dp, 0.dp, progress))
                .sizeIn(minWidth = 48.dp, minHeight = 48.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                onClick = onAddTransaction,
                Modifier.size(buttonSize),
                shape = MaterialTheme.shapes.medium,
                color = colors.tertiaryContainer,
                contentColor = colors.onTertiaryContainer,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painterResource(R.drawable.symbol_add),
                        stringResource(R.string.transaction_add_description),
                        Modifier.size(24.dp),
                    )
                }
            }
        }
    }
}

private const val INNER_RADIUS = 0.68f

private fun DrawScope.drawRing(
    items: List<SummaryItem>,
    track: Color,
    divider: Color,
    opacity: Float,
) {
    val diameter = size.width
    val stroke = diameter * (1f - INNER_RADIUS) / 2f
    val center = Offset(diameter / 2, diameter / 2)
    val radius = (diameter - stroke) / 2
    val arcSize = Size(radius * 2, radius * 2)
    drawCircle(
        if (items.isEmpty()) track else divider,
        radius,
        center,
        alpha = opacity,
        style = Stroke(stroke),
    )
    var angle = -90f
    items.forEach { item ->
        val sweep = item.fraction * 360f
        val gap = if (items.size == 1) 0f else minOf(1.4f, sweep / 2f)
        drawArc(
            item.color,
            angle + gap / 2f,
            sweep - gap,
            false,
            Offset(stroke / 2, stroke / 2),
            arcSize,
            alpha = opacity,
            style = Stroke(stroke),
        )
        angle += sweep
    }
    drawCircle(
        track,
        diameter * INNER_RADIUS / 2 - 6.dp.toPx(),
        center,
        alpha = opacity,
        style =
            Stroke(
                2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(7.dp.toPx(), 4.dp.toPx())),
            ),
    )
}
