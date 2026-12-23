package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.ChartPoint
import com.example.domain.ChartSlice
import com.example.domain.GstEngine
import com.example.domain.Stage5Formatters
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalSemanticColors
import kotlin.math.abs

/**
 * Interactive Stage 5 BI Charts built strictly with Jetpack Compose Canvas.
 * Supports light & dark modes, legends, tap-to-inspect tooltips, and PNG export.
 */

@Composable
fun TrendLineChartCard(
    title: String,
    subtitle: String,
    points: List<ChartPoint>,
    primaryLabel: String,
    primaryColor: Color = MaterialTheme.colorScheme.secondary,
    secondaryLabel: String? = null,
    secondaryColor: Color = LocalSemanticColors.current.danger,
    onExportPng: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    var selectedIdx by remember(points) { mutableIntStateOf((points.size - 1).coerceAtLeast(0)) }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (onExportPng != null && points.isNotEmpty()) {
                    IconButton(
                        onClick = onExportPng,
                        modifier = Modifier.testTag("export_chart_png_${title.take(12).lowercase().replace(' ', '_')}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Image,
                            contentDescription = "Export $title as PNG",
                            modifier = Modifier.size(20.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            if (points.isEmpty() || points.all { it.valuePaise == 0L && it.secondaryValuePaise == 0L }) {
                EmptyChartNotice("No recorded transactions in this period.")
            } else {
                val safeIdx = selectedIdx.coerceIn(0, points.lastIndex)
                val sel = points[safeIdx]
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(sel.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            GstEngine.formatPaise(sel.valuePaise),
                            style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold),
                            color = primaryColor
                        )
                    }
                    if (secondaryLabel != null) {
                        Column(horizontalAlignment = Alignment.End) {
                            Text(secondaryLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                GstEngine.formatPaise(sel.secondaryValuePaise),
                                style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold),
                                color = secondaryColor
                            )
                        }
                    } else if (sel.count > 0) {
                        Text("${sel.count} entries", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                val maxAbs = remember(points, secondaryLabel) {
                    points.maxOf {
                        maxOf(abs(it.valuePaise), if (secondaryLabel != null) abs(it.secondaryValuePaise) else 0L)
                    }.coerceAtLeast(100L)
                }
                val hasNeg = remember(points, secondaryLabel) {
                    points.any { it.valuePaise < 0L || (secondaryLabel != null && it.secondaryValuePaise < 0L) }
                }
                val minVal = if (hasNeg) -maxAbs else 0L
                val rangeVal = (maxAbs - minVal).coerceAtLeast(1L).toFloat()
                val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(8f, 8f)) }
                val areaBrush = remember(primaryColor) {
                    Brush.verticalGradient(listOf(primaryColor.copy(alpha = 0.28f), primaryColor.copy(alpha = 0.02f)))
                }
                val lineStroke = remember { Stroke(width = 4.5f, cap = StrokeCap.Round, join = StrokeJoin.Round) }
                val secStroke = remember { Stroke(width = 3.5f, cap = StrokeCap.Round, join = StrokeJoin.Round) }
                val areaPath = remember { Path() }
                val linePath = remember { Path() }
                val secPath = remember { Path() }
                val gridLineColor = remember(gridColor) { gridColor.copy(alpha = 0.45f) }

                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(170.dp)
                        .pointerInput(points) {
                            detectTapGestures { offset ->
                                if (points.size > 1) {
                                    val idx = ((offset.x / size.width.coerceAtLeast(1)) * (points.size - 1) + 0.5f)
                                        .toInt().coerceIn(0, points.lastIndex)
                                    selectedIdx = idx
                                }
                            }
                        }
                ) {
                    val w = size.width
                    val h = size.height
                    val padY = 12f
                    val usableH = h - padY * 2f

                    for (i in 0..3) {
                        val gy = padY + usableH * (i / 3f)
                        drawLine(
                            color = gridLineColor,
                            start = Offset(0f, gy),
                            end = Offset(w, gy),
                            strokeWidth = 1.2f,
                            pathEffect = dashEffect
                        )
                    }

                    fun yFor(v: Long): Float = padY + usableH * (1f - ((v - minVal).toFloat() / rangeVal))
                    val stepX = if (points.size > 1) w / (points.size - 1) else 0f

                    // Area under primary line
                    areaPath.reset()
                    linePath.reset()
                    val baseY = yFor(0L)
                    points.forEachIndexed { idx, p ->
                        val x = if (points.size > 1) idx * stepX else w / 2f
                        val y = yFor(p.valuePaise)
                        if (idx == 0) {
                            linePath.moveTo(x, y)
                            areaPath.moveTo(x, baseY)
                            areaPath.lineTo(x, y)
                        } else {
                            linePath.lineTo(x, y)
                            areaPath.lineTo(x, y)
                        }
                    }
                    if (points.size > 1) {
                        areaPath.lineTo((points.size - 1) * stepX, baseY)
                        areaPath.close()
                        drawPath(path = areaPath, brush = areaBrush)
                    }
                    drawPath(linePath, color = primaryColor, style = lineStroke)

                    // Secondary line if enabled
                    if (secondaryLabel != null) {
                        secPath.reset()
                        points.forEachIndexed { idx, p ->
                            val x = if (points.size > 1) idx * stepX else w / 2f
                            val y = yFor(p.secondaryValuePaise)
                            if (idx == 0) secPath.moveTo(x, y) else secPath.lineTo(x, y)
                        }
                        drawPath(secPath, color = secondaryColor, style = secStroke)
                    }

                    // Active point indicator
                    val sx = if (points.size > 1) safeIdx * stepX else w / 2f
                    val sy = yFor(sel.valuePaise)
                    drawLine(
                        color = primaryColor.copy(alpha = 0.4f),
                        start = Offset(sx, padY),
                        end = Offset(sx, h - padY),
                        strokeWidth = 2f
                    )
                    drawCircle(color = primaryColor, radius = 9f, center = Offset(sx, sy))
                    drawCircle(color = Color.White, radius = 4f, center = Offset(sx, sy))
                }

                // First / mid / last labels
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(points.first().label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (points.size > 2) {
                        Text(points[points.size / 2].label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(points.last().label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                ChartLegendRow(
                    items = buildList {
                        add(primaryLabel to primaryColor)
                        if (secondaryLabel != null) add(secondaryLabel to secondaryColor)
                    }
                )
            }
        }
    }
}

@Composable
fun GroupedComparisonBarChartCard(
    title: String,
    subtitle: String,
    points: List<ChartPoint>,
    primaryLabel: String,
    primaryColor: Color = MaterialTheme.colorScheme.primary,
    secondaryLabel: String,
    secondaryColor: Color = MaterialTheme.colorScheme.tertiary,
    modifier: Modifier = Modifier
) {
    var selectedIdx by remember(points) { mutableIntStateOf((points.size - 1).coerceAtLeast(0)) }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            if (points.isEmpty() || points.all { it.valuePaise == 0L && it.secondaryValuePaise == 0L }) {
                EmptyChartNotice("No comparison data yet.")
            } else {
                val safeIdx = selectedIdx.coerceIn(0, points.lastIndex)
                val sel = points[safeIdx]
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(sel.label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    Text(
                        "${GstEngine.formatPaise(sel.valuePaise)} / ${GstEngine.formatPaise(sel.secondaryValuePaise)}",
                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono),
                        color = primaryColor
                    )
                }

                val maxVal = remember(points) {
                    points.maxOf { maxOf(it.valuePaise, it.secondaryValuePaise) }.coerceAtLeast(100L).toFloat()
                }
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(155.dp)
                        .pointerInput(points) {
                            detectTapGestures { offset ->
                                val idx = ((offset.x / size.width.coerceAtLeast(1)) * points.size).toInt().coerceIn(0, points.lastIndex)
                                selectedIdx = idx
                            }
                        }
                ) {
                    val slotW = size.width / points.size.coerceAtLeast(1)
                    val barW = (slotW * 0.32f).coerceAtLeast(4f).coerceAtMost(26f)
                    points.forEachIndexed { idx, p ->
                        val cx = idx * slotW + slotW / 2f
                        val h1 = (p.valuePaise.coerceAtLeast(0L) / maxVal) * (size.height - 16f)
                        val h2 = (p.secondaryValuePaise.coerceAtLeast(0L) / maxVal) * (size.height - 16f)
                        val alpha = if (idx == safeIdx) 1f else 0.55f
                        drawRoundRect(
                            color = primaryColor.copy(alpha = alpha),
                            topLeft = Offset(cx - barW - 2f, size.height - h1),
                            size = Size(barW, h1.coerceAtLeast(2f)),
                            cornerRadius = CornerRadius(6f, 6f)
                        )
                        drawRoundRect(
                            color = secondaryColor.copy(alpha = alpha),
                            topLeft = Offset(cx + 2f, size.height - h2),
                            size = Size(barW, h2.coerceAtLeast(2f)),
                            cornerRadius = CornerRadius(6f, 6f)
                        )
                    }
                }
                ChartLegendRow(listOf(primaryLabel to primaryColor, secondaryLabel to secondaryColor))
            }
        }
    }
}

@Composable
fun DonutBreakdownChartCard(
    title: String,
    subtitle: String,
    slices: List<ChartSlice>,
    modifier: Modifier = Modifier
) {
    val sem = LocalSemanticColors.current
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val palette = remember(primary, secondary, sem) {
        listOf(
            secondary,
            primary,
            sem.success,
            sem.warning,
            sem.purple,
            sem.danger,
            sem.info
        )
    }
    var selectedIdx by remember(slices) { mutableIntStateOf(0) }
    val activeStroke = remember { Stroke(width = 26f, cap = StrokeCap.Butt) }
    val inactiveStroke = remember { Stroke(width = 20f, cap = StrokeCap.Butt) }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            if (slices.isEmpty() || slices.all { it.valuePaise <= 0L }) {
                EmptyChartNotice("No breakdown data available.")
            } else {
                val safeIdx = selectedIdx.coerceIn(0, slices.lastIndex)
                val active = slices[safeIdx]
                val total = remember(slices) { slices.sumOf { it.valuePaise.coerceAtLeast(0L) }.coerceAtLeast(1L) }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(modifier = Modifier.size(136.dp), contentAlignment = Alignment.Center) {
                        Canvas(modifier = Modifier.size(128.dp)) {
                            var startAngle = -90f
                            slices.forEachIndexed { idx, slice ->
                                val sweep = (slice.valuePaise.coerceAtLeast(0L).toFloat() / total.toFloat()) * 360f
                                drawArc(
                                    color = palette[idx % palette.size].copy(alpha = if (idx == safeIdx) 1f else 0.7f),
                                    startAngle = startAngle,
                                    sweepAngle = sweep.coerceAtLeast(1f),
                                    useCenter = false,
                                    style = if (idx == safeIdx) activeStroke else inactiveStroke
                                )
                                startAngle += sweep
                            }
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                Stage5Formatters.formatPercentPlain(active.percent),
                                style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold)
                            )
                            Text(
                                active.label.take(10),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        slices.take(6).forEachIndexed { idx, slice ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (idx == safeIdx) MaterialTheme.colorScheme.surfaceContainerHighest else Color.Transparent)
                                    .clickable { selectedIdx = idx }
                                    .padding(horizontal = 6.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Box(
                                        modifier = Modifier
                                            .size(10.dp)
                                            .clip(CircleShape)
                                            .background(palette[idx % palette.size])
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        slice.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Text(
                                    GstEngine.formatPaise(slice.valuePaise),
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Medium)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun HorizontalRankBarChartCard(
    title: String,
    items: List<Triple<String, String, Long>>, // label, subtitle, amountPaise
    barColor: Color = MaterialTheme.colorScheme.secondary,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            if (items.isEmpty()) {
                EmptyChartNotice("No records found for this ranking.")
            } else {
                val maxVal = items.maxOf { it.third }.coerceAtLeast(1L).toFloat()
                items.forEach { (label, sub, amt) ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(label, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (sub.isNotBlank()) {
                                    Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                }
                            }
                            Text(
                                GstEngine.formatPaise(amt),
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.SemiBold),
                                color = barColor
                            )
                        }
                        LinearProgressIndicator(
                            progress = { (amt.coerceAtLeast(0L) / maxVal).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(4.dp)),
                            color = barColor,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun BiMetricCard(
    label: String,
    value: String,
    sublabel: String = "",
    accentColor: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                value,
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold),
                color = accentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (sublabel.isNotBlank()) {
                Text(sublabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

data class ExportFolderController(
    val folderPath: String,
    val isCustom: Boolean,
    val onChooseFolder: () -> Unit,
    val onResetFolder: () -> Unit
)

val LocalExportFolderController = staticCompositionLocalOf<ExportFolderController?> { null }

@Composable
fun ExportFolderCard(
    folderPath: String,
    isCustom: Boolean,
    onChooseFolder: () -> Unit,
    onResetFolder: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = CardDefaults.outlinedCardBorder()
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FolderOpen,
                        contentDescription = "Download folder",
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Download & Save Path",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (isCustom) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHighest
                            }
                        ) {
                            Text(
                                text = if (isCustom) "Custom" else "Default",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isCustom) {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        text = "PDF, Excel, CSV & chart exports save here",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainer
            ) {
                Text(
                    text = folderPath,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = JetBrainsMono,
                        fontWeight = FontWeight.Medium
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag("export_folder_path_text"),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onChooseFolder,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("choose_export_folder_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FolderOpen,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (isCustom) "Change Folder" else "Choose Folder",
                        maxLines = 1
                    )
                }
                if (isCustom) {
                    OutlinedButton(
                        onClick = onResetFolder,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("reset_export_folder_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.RestartAlt,
                            contentDescription = "Reset to default folder",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        Text("Reset", maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
fun Stage5ExportBar(
    onPdf: () -> Unit,
    onXlsx: () -> Unit,
    onCsv: () -> Unit,
    privacySafe: Boolean = false,
    onTogglePrivacySafe: ((Boolean) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val folderController = LocalExportFolderController.current
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (folderController != null) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainer
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 10.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FolderOpen,
                        contentDescription = "Current download path",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Save to: ${folderController.folderPath}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = folderController.onChooseFolder,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("export_bar_choose_folder_button")
                    ) {
                        Text("Choose Path", maxLines = 1)
                    }
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = onPdf,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("export_pdf_button"),
                contentPadding = PaddingValues(horizontal = 8.dp)
            ) {
                Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("PDF", maxLines = 1)
            }
            OutlinedButton(
                onClick = onXlsx,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("export_xlsx_button"),
                contentPadding = PaddingValues(horizontal = 8.dp)
            ) {
                Icon(Icons.Rounded.TableChart, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Excel", maxLines = 1)
            }
            OutlinedButton(
                onClick = onCsv,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("export_csv_button"),
                contentPadding = PaddingValues(horizontal = 8.dp)
            ) {
                Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("CSV", maxLines = 1)
            }
        }
        if (onTogglePrivacySafe != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "Privacy-safe export (hide phone/address)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Switch(checked = privacySafe, onCheckedChange = onTogglePrivacySafe)
            }
        }
    }
}

@Composable
private fun ChartLegendRow(items: List<Pair<String, Color>>) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        items.forEach { (label, color) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.size(8.dp).clip(CircleShape).background(color))
                Spacer(Modifier.width(4.dp))
                Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun EmptyChartNotice(message: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(92.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer),
        contentAlignment = Alignment.Center
    ) {
        Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
