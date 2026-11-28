package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.xray.XrayTrafficStats
import com.example.ui.theme.OrcaTokens

/**
 * Obsidian Glass real-time dual-line sparkline visualizing the rolling 30-second
 * Download (CyanNeon) and Upload (VioletElectric) throughput pulse.
 */
@Composable
fun LiveThroughputSparkline(
    downHistoryBps: List<Float>,
    upHistoryBps: List<Float>,
    isActive: Boolean,
    isPersian: Boolean,
    modifier: Modifier = Modifier
) {
    val peakBps = maxOf(
        downHistoryBps.maxOrNull() ?: 0f,
        upHistoryBps.maxOrNull() ?: 0f
    ).toLong()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("live_throughput_sparkline")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(OrcaTokens.CyanNeon)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (isPersian) "دریافت" else "RX",
                        style = MaterialTheme.typography.labelSmall,
                        color = OrcaTokens.TextSecondary,
                        fontSize = 10.sp
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(OrcaTokens.VioletElectric)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (isPersian) "ارسال" else "TX",
                        style = MaterialTheme.typography.labelSmall,
                        color = OrcaTokens.TextSecondary,
                        fontSize = 10.sp
                    )
                }
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.White.copy(alpha = 0.06f))
                    .padding(horizontal = 7.dp, vertical = 2.dp)
            ) {
                Text(
                    text = if (isActive && peakBps > 0L) {
                        val peakStr = XrayTrafficStats.formatSpeed(peakBps)
                        if (isPersian) "اوج: $peakStr" else "Peak $peakStr"
                    } else {
                        if (isPersian) "پالس زنده ۳۰ ثانیه" else "30s Live Pulse"
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = if (isActive && peakBps > 0L) OrcaTokens.CyanNeon else OrcaTokens.TextTertiary,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color.White.copy(alpha = 0.03f))
                .padding(horizontal = 4.dp, vertical = 4.dp)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val width = size.width
                val height = size.height
                if (width <= 0f || height <= 0f) return@Canvas

                val topPad = 4.dp.toPx()
                val bottomPad = 4.dp.toPx()
                val usableHeight = (height - topPad - bottomPad).coerceAtLeast(1f)

                // Subtle telemetry guide lines
                val dashEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
                listOf(0.25f, 0.6f, 0.92f).forEach { fraction ->
                    val y = topPad + usableHeight * fraction
                    drawLine(
                        color = Color.White.copy(alpha = 0.07f),
                        start = Offset(0f, y),
                        end = Offset(width, y),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = dashEffect
                    )
                }

                if (!isActive || downHistoryBps.size < 2) {
                    val baseY = topPad + usableHeight * 0.85f
                    drawLine(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                OrcaTokens.VioletElectric.copy(alpha = 0.16f),
                                OrcaTokens.CyanNeon.copy(alpha = 0.30f),
                                OrcaTokens.VioletElectric.copy(alpha = 0.16f)
                            )
                        ),
                        start = Offset(0f, baseY),
                        end = Offset(width, baseY),
                        strokeWidth = 1.6.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    return@Canvas
                }

                val sampleCount = 30
                val downPoints = padHistory(downHistoryBps, sampleCount)
                val upPoints = padHistory(upHistoryBps, sampleCount)
                val maxScale = maxOf(
                    downPoints.maxOrNull() ?: 0f,
                    upPoints.maxOrNull() ?: 0f,
                    8192f // Minimum floor (1 KB/s) for balanced flatline readability
                )

                fun buildSmoothPath(values: List<Float>): Pair<Path, Offset> {
                    val path = Path()
                    val stepX = if (values.size > 1) width / (values.size - 1) else width
                    var prevX = 0f
                    var prevY = topPad + usableHeight * (1f - (values.first() / maxScale).coerceIn(0f, 1f))
                    path.moveTo(prevX, prevY)
                    for (i in 1 until values.size) {
                        val x = i * stepX
                        val y = topPad + usableHeight * (1f - (values[i] / maxScale).coerceIn(0f, 1f))
                        val midX = (prevX + x) / 2f
                        path.cubicTo(midX, prevY, midX, y, x, y)
                        prevX = x
                        prevY = y
                    }
                    return path to Offset(prevX, prevY)
                }

                // Upload series behind Download
                val (upPath, _) = buildSmoothPath(upPoints)
                drawPath(
                    path = upPath,
                    color = OrcaTokens.VioletElectric.copy(alpha = 0.72f),
                    style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )

                // Download series with vertical gradient area fill
                val (downPath, lastDownOffset) = buildSmoothPath(downPoints)
                val fillPath = Path().apply {
                    addPath(downPath)
                    lineTo(width, height)
                    lineTo(0f, height)
                    close()
                }
                drawPath(
                    path = fillPath,
                    brush = Brush.verticalGradient(
                        colors = listOf(
                            OrcaTokens.CyanNeon.copy(alpha = 0.28f),
                            OrcaTokens.CyanNeon.copy(alpha = 0.01f)
                        ),
                        startY = topPad,
                        endY = height
                    )
                )
                drawPath(
                    path = downPath,
                    color = OrcaTokens.CyanNeon,
                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )

                // Active head indicator glow
                drawCircle(
                    color = OrcaTokens.CyanNeon.copy(alpha = 0.35f),
                    radius = 5.dp.toPx(),
                    center = lastDownOffset
                )
                drawCircle(
                    color = OrcaTokens.MintNeon,
                    radius = 2.4.dp.toPx(),
                    center = lastDownOffset
                )
            }
        }
    }
}

private fun padHistory(source: List<Float>, targetSize: Int): List<Float> {
    if (source.size >= targetSize) return source.takeLast(targetSize)
    val padCount = targetSize - source.size
    return List(padCount) { 0f } + source
}
