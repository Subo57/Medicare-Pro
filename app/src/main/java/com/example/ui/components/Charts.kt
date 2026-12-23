package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.DailyMetricEntity
import com.example.domain.PharmacyFormatters
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalSemanticColors

@Composable
fun RevenueProfitBarChart(
    metrics: List<DailyMetricEntity>,
    modifier: Modifier = Modifier
) {
    if (metrics.isEmpty()) return

    var selectedIndex by remember(metrics) { mutableIntStateOf(metrics.lastIndex) }
    val safeIndex = selectedIndex.coerceIn(0, metrics.lastIndex)
    val selected = metrics[safeIndex]
    val maxVal = remember(metrics) { (metrics.maxOfOrNull { it.salesAmount } ?: 1.0).coerceAtLeast(1.0) }

    val primaryColor = MaterialTheme.colorScheme.primary
    val secondaryColor = MaterialTheme.colorScheme.secondary
    val profitColor = LocalSemanticColors.current.success
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f) }
    val selectedSalesBrush = remember(secondaryColor, primaryColor) {
        Brush.verticalGradient(listOf(secondaryColor, primaryColor))
    }
    val unselectedSalesBrush = remember(primaryColor) {
        Brush.verticalGradient(listOf(primaryColor.copy(alpha = 0.35f), primaryColor.copy(alpha = 0.2f)))
    }
    val unselectedProfitColor = remember(profitColor) { profitColor.copy(alpha = 0.35f) }
    val gridStrokeColor = remember(gridColor) { gridColor.copy(alpha = 0.7f) }

    Column(modifier = modifier.fillMaxWidth()) {
        // Selected point readout
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "${selected.dayLabel} • ${selected.billCount} bills",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = PharmacyFormatters.formatInr(selected.salesAmount),
                    style = MaterialTheme.typography.titleLarge.copy(
                        fontFamily = JetBrainsMono,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "Gross Profit Est.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = PharmacyFormatters.formatInr(selected.grossProfitEstimate),
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontFamily = JetBrainsMono,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = profitColor
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        // Canvas chart with dashed gridlines + paired Sales / Profit rounded bars
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(146.dp)
        ) {
            val chartHeight = size.height - 10.dp.toPx()

            // 3 subtle horizontal guide lines
            for (i in 0..2) {
                val y = chartHeight * (i / 2f) + 4.dp.toPx()
                drawLine(
                    color = gridStrokeColor,
                    start = Offset(0f, y),
                    end = Offset(size.width, y),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = if (i < 2) dashEffect else null
                )
            }

            val slotWidth = size.width / metrics.size
            val barWidth = (slotWidth * 0.34f).coerceAtMost(22.dp.toPx())
            val gap = 3.dp.toPx()
            val corner = CornerRadius(6.dp.toPx(), 6.dp.toPx())
            val topPad = 4.dp.toPx()
            val minSalesH = 6.dp.toPx()
            val minProfitH = 4.dp.toPx()
            val usableH = chartHeight - 6.dp.toPx()

            metrics.forEachIndexed { index, item ->
                val isSelected = index == safeIndex
                val centerX = slotWidth * index + slotWidth / 2f

                val salesHeight = ((item.salesAmount / maxVal) * usableH).toFloat()
                    .coerceAtLeast(minSalesH)
                val profitHeight = ((item.grossProfitEstimate / maxVal) * usableH).toFloat()
                    .coerceAtLeast(minProfitH)

                // Sales bar
                drawRoundRect(
                    brush = if (isSelected) selectedSalesBrush else unselectedSalesBrush,
                    topLeft = Offset(centerX - barWidth - gap / 2f, chartHeight - salesHeight + topPad),
                    size = Size(barWidth, salesHeight),
                    cornerRadius = corner
                )

                // Gross profit bar
                drawRoundRect(
                    color = if (isSelected) profitColor else unselectedProfitColor,
                    topLeft = Offset(centerX + gap / 2f, chartHeight - profitHeight + topPad),
                    size = Size(barWidth, profitHeight),
                    cornerRadius = corner
                )
            }
        }

        // Tappable day labels below the chart
        Row(modifier = Modifier.fillMaxWidth()) {
            metrics.forEachIndexed { index, item ->
                val isSelected = index == safeIndex
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { selectedIndex = index }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = item.dayLabel,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = if (isSelected) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(Modifier.height(6.dp))

        // Compact legend
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            LegendDot(color = MaterialTheme.colorScheme.primary, label = "Sales Revenue")
            LegendDot(color = profitColor, label = "Gross Profit (Est.)")
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
