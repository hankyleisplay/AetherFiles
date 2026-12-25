package com.aether.files.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.aether.files.model.FileCategory
import com.aether.files.model.StorageSummary
import com.aether.files.ui.theme.AetherTheme
import com.aether.files.util.FormatUtils

@Composable
fun StorageDonutChart(
    summary: StorageSummary,
    modifier: Modifier = Modifier,
    size: Dp = 128.dp,
    strokeWidth: Dp = 14.dp
) {
    val extended = AetherTheme.colors
    val percent = (summary.usedFraction * 100f).toInt().coerceIn(0, 100)

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val strokePx = strokeWidth.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(this.size.width - strokePx, this.size.height - strokePx)
            val topLeft = Offset(inset, inset)

            // Track ring
            drawArc(
                color = extended.chartTrack,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Butt)
            )

            if (summary.totalBytes > 0L) {
                var startAngle = -90f
                val totalFloat = summary.totalBytes.toFloat()

                for (stat in summary.categoryStats) {
                    if (stat.totalBytes <= 0L) continue
                    val sweep = (stat.totalBytes / totalFloat) * 360f
                    if (sweep >= 0.8f) {
                        drawArc(
                            color = extended.colorFor(stat.category),
                            startAngle = startAngle,
                            sweepAngle = (sweep - 1.2f).coerceAtLeast(0.8f),
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round)
                        )
                        startAngle += sweep
                    }
                }

                if (summary.otherBytes > 0L) {
                    val sweep = (summary.otherBytes / totalFloat) * 360f
                    if (sweep >= 0.8f) {
                        drawArc(
                            color = extended.other,
                            startAngle = startAngle,
                            sweepAngle = (sweep - 1.2f).coerceAtLeast(0.8f),
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokePx, cap = StrokeCap.Round)
                        )
                    }
                }
            }
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "$percent%",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "已使用",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StorageSegmentedBar(
    summary: StorageSummary,
    modifier: Modifier = Modifier
) {
    val extended = AetherTheme.colors
    val segments = buildList {
        summary.categoryStats.forEach { stat ->
            if (stat.totalBytes > 0L) {
                add(stat.category to stat.totalBytes)
            }
        }
        if (summary.otherBytes > 0L) {
            add(FileCategory.OTHER to summary.otherBytes)
        }
    }
    val total = summary.totalBytes.coerceAtLeast(1L)

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(extended.chartTrack)
        ) {
            segments.forEach { (category, bytes) ->
                val weight = (bytes.toFloat() / total.toFloat()).coerceAtLeast(0.008f)
                Box(
                    modifier = Modifier
                        .weight(weight)
                        .height(10.dp)
                        .background(extended.colorFor(category))
                )
            }
            val freeWeight = (summary.availableBytes.toFloat() / total.toFloat()).coerceAtLeast(0f)
            if (freeWeight > 0f) {
                Spacer(modifier = Modifier.weight(freeWeight))
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Compact legend wrapping cleanly across lines
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val topLegend = buildList {
                summary.categoryStats
                    .filter { it.totalBytes > 0L }
                    .sortedByDescending { it.totalBytes }
                    .take(3)
                    .forEach { add(Triple(it.category.labelZh, extended.colorFor(it.category), it.totalBytes)) }
                if (summary.otherBytes > 0L) {
                    add(Triple("其他系統", extended.other, summary.otherBytes))
                }
            }
            topLegend.forEach { (label, color, bytes) ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(color)
                    )
                    Text(
                        text = "$label ${FormatUtils.formatFileSize(bytes)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
