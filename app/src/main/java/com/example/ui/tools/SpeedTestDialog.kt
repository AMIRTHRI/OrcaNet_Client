package com.example.ui.tools

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.R
import com.example.core.network.SpeedBenchmarkPhase
import com.example.core.network.SpeedTestEngine
import com.example.core.network.SpeedTestProgress
import com.example.model.Profile
import com.example.ui.components.GlassSurface
import com.example.ui.theme.OrcaTokens
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@Composable
fun SpeedTestDialog(
    serverName: String = "Active Tunnel Node",
    activeProfile: Profile? = null,
    isConnected: Boolean = false,
    onDismiss: () -> Unit
) {
    var progress by remember { mutableStateOf(SpeedTestProgress()) }
    var benchmarkJob by remember { mutableStateOf<Job?>(null) }

    val gaugeTarget = when (progress.phase) {
        SpeedBenchmarkPhase.DOWNLOAD -> (progress.downloadMbps / 120f).coerceIn(0f, 1f)
        SpeedBenchmarkPhase.UPLOAD -> (progress.uploadMbps / 60f).coerceIn(0f, 1f)
        SpeedBenchmarkPhase.COMPLETE -> (progress.downloadMbps / 120f).coerceIn(0f, 1f)
        SpeedBenchmarkPhase.PING -> (progress.progressFraction * 2.5f).coerceIn(0f, 0.5f)
        else -> 0f
    }

    val animatedGauge by animateFloatAsState(
        targetValue = gaugeTarget,
        animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing),
        label = "gauge"
    )

    val scope = rememberCoroutineScope()

    fun runSpeedTest() {
        benchmarkJob?.cancel()
        benchmarkJob = scope.launch {
            SpeedTestEngine.runBenchmark(
                activeProfile = activeProfile,
                isConnected = isConnected
            ).collect { update ->
                progress = update
            }
        }
    }

    LaunchedEffect(activeProfile?.id, isConnected) {
        runSpeedTest()
    }

    DisposableEffect(Unit) {
        onDispose {
            benchmarkJob?.cancel()
        }
    }

    val isRunning = progress.phase == SpeedBenchmarkPhase.PING ||
        progress.phase == SpeedBenchmarkPhase.DOWNLOAD ||
        progress.phase == SpeedBenchmarkPhase.UPLOAD

    Dialog(onDismissRequest = onDismiss) {
        GlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .testTag("speed_test_dialog"),
            shape = RoundedCornerShape(28.dp),
            tint = OrcaTokens.GlassFillElevated,
            borderBrush = OrcaTokens.ConnectedStrokeGradient,
            borderWidth = 1.2.dp
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.speedtest_title),
                            style = MaterialTheme.typography.titleLarge,
                            color = OrcaTokens.TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (progress.transportNote.isNotBlank()) {
                                "$serverName • ${progress.transportNote}"
                            } else {
                                serverName
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = OrcaTokens.CyanNeon,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("close_speed_test")) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = OrcaTokens.TextSecondary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                // Circular Speedometer Gauge
                Box(
                    modifier = Modifier.size(190.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.size(180.dp)) {
                        val strokeWidth = 14.dp.toPx()
                        drawArc(
                            color = Color.White.copy(alpha = 0.08f),
                            startAngle = 150f,
                            sweepAngle = 240f,
                            useCenter = false,
                            style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                        )
                        drawArc(
                            brush = Brush.sweepGradient(
                                listOf(OrcaTokens.VioletElectric, OrcaTokens.CyanNeon, OrcaTokens.MintNeon)
                            ),
                            startAngle = 150f,
                            sweepAngle = (240f * animatedGauge).coerceIn(0f, 240f),
                            useCenter = false,
                            style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                        )
                    }

                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = when (progress.phase) {
                                SpeedBenchmarkPhase.IDLE -> "--"
                                SpeedBenchmarkPhase.PING -> if (progress.pingMs > 0) "${progress.pingMs}" else "…"
                                SpeedBenchmarkPhase.DOWNLOAD -> if (progress.downloadMbps > 0f) "${progress.downloadMbps}" else "…"
                                SpeedBenchmarkPhase.UPLOAD -> if (progress.uploadMbps > 0f) "${progress.uploadMbps}" else "…"
                                SpeedBenchmarkPhase.COMPLETE -> "${progress.downloadMbps}"
                                SpeedBenchmarkPhase.ERROR -> "--"
                            },
                            fontSize = 34.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (progress.phase == SpeedBenchmarkPhase.ERROR) OrcaTokens.MagentaNeon else OrcaTokens.TextPrimary
                        )
                        Text(
                            text = when (progress.phase) {
                                SpeedBenchmarkPhase.PING -> "ms (Ping)"
                                SpeedBenchmarkPhase.DOWNLOAD -> "Mbps (Down)"
                                SpeedBenchmarkPhase.UPLOAD -> "Mbps (Up)"
                                SpeedBenchmarkPhase.COMPLETE -> "Mbps (Download)"
                                SpeedBenchmarkPhase.ERROR -> "Unreachable"
                                SpeedBenchmarkPhase.IDLE -> "Mbps"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (progress.phase == SpeedBenchmarkPhase.ERROR) OrcaTokens.MagentaNeon else OrcaTokens.CyanNeon,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    when (progress.phase) {
                                        SpeedBenchmarkPhase.COMPLETE -> OrcaTokens.MintNeon.copy(alpha = 0.2f)
                                        SpeedBenchmarkPhase.ERROR -> OrcaTokens.MagentaNeon.copy(alpha = 0.2f)
                                        else -> OrcaTokens.VioletElectric.copy(alpha = 0.2f)
                                    }
                                )
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = when (progress.phase) {
                                    SpeedBenchmarkPhase.IDLE -> "Ready"
                                    SpeedBenchmarkPhase.PING -> "Probing Ping & Jitter…"
                                    SpeedBenchmarkPhase.DOWNLOAD -> "Downloading Stream…"
                                    SpeedBenchmarkPhase.UPLOAD -> "Uploading Stream…"
                                    SpeedBenchmarkPhase.COMPLETE -> stringResource(R.string.speedtest_complete)
                                    SpeedBenchmarkPhase.ERROR -> "Benchmark Failed"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = when (progress.phase) {
                                    SpeedBenchmarkPhase.COMPLETE -> OrcaTokens.MintNeon
                                    SpeedBenchmarkPhase.ERROR -> OrcaTokens.MagentaNeon
                                    else -> OrcaTokens.CyanNeon
                                },
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                if (!progress.errorMessage.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(OrcaTokens.MagentaNeon.copy(alpha = 0.14f))
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Warning,
                            contentDescription = "Error",
                            tint = OrcaTokens.MagentaNeon,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = progress.errorMessage!!,
                            style = MaterialTheme.typography.labelSmall,
                            color = OrcaTokens.MagentaNeon,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                // Metric Cards Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SpeedMetricPill(
                        label = stringResource(R.string.speedtest_ping),
                        value = if (progress.pingMs > 0) "${progress.pingMs} ms" else "--",
                        accent = OrcaTokens.CyanNeon,
                        modifier = Modifier.weight(1f)
                    )
                    SpeedMetricPill(
                        label = stringResource(R.string.speedtest_jitter),
                        value = if (progress.pingMs > 0) "${progress.jitterMs} ms" else "--",
                        accent = OrcaTokens.VioletElectric,
                        modifier = Modifier.weight(1f)
                    )
                    SpeedMetricPill(
                        label = stringResource(R.string.speedtest_download),
                        value = if (progress.downloadMbps > 0f) "${progress.downloadMbps}" else "--",
                        accent = OrcaTokens.MintNeon,
                        modifier = Modifier.weight(1f)
                    )
                    SpeedMetricPill(
                        label = stringResource(R.string.speedtest_upload),
                        value = if (progress.uploadMbps > 0f) "${progress.uploadMbps}" else "--",
                        accent = OrcaTokens.MagentaNeon,
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(20.dp))

                // Action Button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    Button(
                        onClick = { runSpeedTest() },
                        enabled = !isRunning,
                        colors = ButtonDefaults.buttonColors(containerColor = OrcaTokens.VioletNeon),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.testTag("speed_test_restart_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isRunning) stringResource(R.string.speedtest_testing) else stringResource(R.string.speedtest_start))
                    }
                }
            }
        }
    }
}

@Composable
private fun SpeedMetricPill(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    GlassSurface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        tint = OrcaTokens.GlassFill,
        borderWidth = 0.8.dp
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = OrcaTokens.TextSecondary,
                fontSize = 11.sp
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium,
                color = accent,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp
            )
        }
    }
}
