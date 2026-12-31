package io.github.welel.fintracker.feature.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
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
    message: String?,
    currency: Currency,
    diameter: Dp,
    collapsed: Float,
    onCategories: (Set<String>) -> Unit,
    onAddTransaction: () -> Unit,
    caption: BudgetCaption? = null,
) {
    val colors = MaterialTheme.colorScheme
    val progress = if (items.isEmpty()) 0f else collapsed
    val areaHeight =
        if (total == null) 96.dp else lerp(diameter + 24.dp, CompactChartHeight, progress)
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
                            if (colors.surface.luminance() > 0.5f) Color(0xFFA8B5AF)
                            else colors.surfaceVariant,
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
            if (items.isNotEmpty() || caption != null) {
                val centerY = lerp(8.dp + diameter / 2, 46.dp, progress)
                val labelHeight = lerp(diameter * 0.44f, 44.dp, progress)
                val labelWidth =
                    lerp(diameter * 0.62f, (maxWidth - 120.dp).coerceAtLeast(1.dp), progress)
                val label = homeMoneyLabel(total, currency)
                val labelStyle =
                    MaterialTheme.typography.headlineMedium.copy(
                        color = colors.onSurfaceVariant,
                        fontSize = 24.sp,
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
                                (naturalWidth * (20f / 24f)),
                        )
                    }
                val fontSize = ((24f - 4f * progress) * fit).sp
                Column(
                    Modifier.align(Alignment.TopCenter)
                        .offset(y = centerY - labelHeight / 2)
                        .size(labelWidth, labelHeight),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        label,
                        modifier = Modifier.moneySemantics(moneyLabel(total, currency)),
                        maxLines = 1,
                        style = labelStyle,
                        fontSize = fontSize,
                        textAlign = TextAlign.Center,
                    )
                    if (caption != null && progress < 0.7f)
                        BudgetCaptionLabel(caption, TextAlign.Center)
                }
            }
        }
        if (message != null) {
            val shape = RoundedCornerShape(8.dp)
            Text(
                if (caption == null) message else message + "\n" + caption.text,
                modifier =
                    Modifier.align(Alignment.Center)
                        .widthIn(max = minOf(230.dp, maxWidth - 64.dp))
                        .background(colors.surfaceContainerLow.copy(alpha = 0.84f), shape)
                        .drawBehind {
                            drawRoundRect(
                                colors.outlineVariant,
                                cornerRadius = CornerRadius(8.dp.toPx()),
                                style =
                                    Stroke(
                                        1.5.dp.toPx(),
                                        pathEffect =
                                            PathEffect.dashPathEffect(
                                                floatArrayOf(6.dp.toPx(), 4.dp.toPx())
                                            ),
                                    ),
                            )
                        }
                        .padding(horizontal = 12.dp, vertical = 16.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        Box(
            Modifier.align(Alignment.BottomEnd)
                .padding(end = 8.dp, bottom = lerp(14.dp, 0.dp, progress))
                .sizeIn(minWidth = 48.dp, minHeight = 48.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                onClick = onAddTransaction,
                Modifier.size(48.dp),
                shape = CircleShape,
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
            Brush.radialGradient(
                colorStops =
                    arrayOf(INNER_RADIUS to item.color, 1f to lerp(item.color, Color.Black, 0.1f)),
                center = center,
                radius = diameter / 2,
            ),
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
        lerp(divider, track, 0.5f),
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
