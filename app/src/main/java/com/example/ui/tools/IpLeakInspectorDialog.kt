package com.example.ui.tools

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.R
import com.example.core.network.NetworkDiagnosticEngine
import com.example.core.network.NetworkDiagnosticReport
import com.example.data.preferences.OrcaAppSettings
import com.example.ui.components.GlassSurface
import com.example.ui.theme.OrcaTokens
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun IpLeakInspectorDialog(
    isConnected: Boolean,
    activeServerName: String?,
    appSettings: OrcaAppSettings = OrcaAppSettings(),
    relayProfileName: String? = null,
    onDismiss: () -> Unit
) {
    var isScanning by remember { mutableStateOf(false) }
    var report by remember {
        mutableStateOf<NetworkDiagnosticReport?>(null)
    }

    val scope = rememberCoroutineScope()

    fun runScan() {
        scope.launch {
            isScanning = true
            report = NetworkDiagnosticEngine.runDiagnostic(
                isConnected = isConnected,
                appSettings = appSettings,
                activeServerName = activeServerName,
                relayServerName = relayProfileName
            )
            isScanning = false
        }
    }

    LaunchedEffect(isConnected, appSettings) {
        runScan()
    }

    val infiniteTransition = rememberInfiniteTransition(label = "radar")
    val radarAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "radar_sweep"
    )

    Dialog(onDismissRequest = onDismiss) {
        GlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
                .testTag("ip_leak_dialog"),
            shape = RoundedCornerShape(28.dp),
            tint = OrcaTokens.GlassFillElevated,
            borderBrush = OrcaTokens.ConnectedStrokeGradient,
            borderWidth = 1.2.dp
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .heightIn(max = 560.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(OrcaTokens.CyanNeon.copy(alpha = 0.15f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Radar,
                                contentDescription = null,
                                tint = OrcaTokens.CyanNeon,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.radar_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = OrcaTokens.TextPrimary,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (isConnected) {
                                    "Tunneled via ${activeServerName ?: "Orca Node"}"
                                } else {
                                    "Direct Network Audit"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isConnected) OrcaTokens.MintNeon else OrcaTokens.MagentaNeon,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("close_ip_leak")) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = OrcaTokens.TextSecondary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Diagnostic Radar Visual
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(104.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val radarColor = if (isConnected) OrcaTokens.MintNeon else OrcaTokens.CyanNeon
                    Canvas(modifier = Modifier.size(96.dp)) {
                        val center = Offset(size.width / 2f, size.height / 2f)
                        val maxR = size.minDimension / 2f
                        drawCircle(
                            color = radarColor.copy(alpha = 0.18f),
                            radius = maxR,
                            style = Stroke(width = 1.5f)
                        )
                        drawCircle(
                            color = radarColor.copy(alpha = 0.25f),
                            radius = maxR * 0.65f,
                            style = Stroke(width = 1.2f)
                        )
                        drawCircle(
                            color = radarColor.copy(alpha = 0.35f),
                            radius = maxR * 0.3f,
                            style = Stroke(width = 1.2f)
                        )
                        if (isScanning) {
                            val rad = Math.toRadians(radarAngle.toDouble())
                            val end = Offset(
                                x = center.x + (maxR * cos(rad)).toFloat(),
                                y = center.y + (maxR * sin(rad)).toFloat()
                            )
                            drawLine(
                                brush = Brush.linearGradient(
                                    listOf(radarColor.copy(alpha = 0.1f), radarColor)
                                ),
                                start = center,
                                end = end,
                                strokeWidth = 4f
                            )
                        }
                        drawCircle(color = radarColor, radius = 5f, center = center)
                    }

                    if (isScanning) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(26.dp),
                            color = OrcaTokens.CyanNeon,
                            strokeWidth = 2.dp
                        )
                    }
                }

                val activeReport = report
                if (activeReport == null) {
                    Text(
                        text = "Probing public exit IP, DoH resolvers & STUN vectors…",
                        style = MaterialTheme.typography.labelSmall,
                        color = OrcaTokens.CyanNeon,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )
                } else {
                    if (!activeReport.diagnosticError.isNullOrBlank()) {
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
                                contentDescription = "Diagnostic warning",
                                tint = OrcaTokens.MagentaNeon,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = activeReport.diagnosticError,
                                style = MaterialTheme.typography.labelSmall,
                                color = OrcaTokens.MagentaNeon,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    ShieldItem(
                        icon = Icons.Default.Public,
                        label = stringResource(R.string.ip_public_ip),
                        value = activeReport.publicIp,
                        isProtected = activeReport.isIpProtected,
                        subtext = activeReport.locationAndIsp
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    ShieldItem(
                        icon = Icons.Default.Security,
                        label = stringResource(R.string.ip_dns_status),
                        value = activeReport.dnsStatus,
                        isProtected = activeReport.isDnsProtected,
                        subtext = activeReport.dnsDetail
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    ShieldItem(
                        icon = Icons.Default.Shield,
                        label = stringResource(R.string.ip_webrtc_status),
                        value = activeReport.webrtcStatus,
                        isProtected = activeReport.isWebrtcProtected,
                        subtext = activeReport.webrtcDetail
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    ShieldItem(
                        icon = Icons.Default.Hub,
                        label = "Anti-DPI • uTLS • Multi-Hop",
                        value = "uTLS: ${activeReport.utlsFingerprint} • Fragment: ${activeReport.fragmentSummary}",
                        isProtected = activeReport.isFragmentEnabled || activeReport.isMultiHopEnabled || activeReport.isKillSwitchActive,
                        subtext = "Chain: ${activeReport.multiHopSummary} | ${activeReport.killSwitchStatus}"
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    Button(
                        onClick = { runScan() },
                        enabled = !isScanning,
                        colors = ButtonDefaults.buttonColors(containerColor = OrcaTokens.VioletNeon),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.testTag("rescan_ip_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.ip_scan_now))
                    }
                }
            }
        }
    }
}

@Composable
private fun ShieldItem(
    icon: ImageVector,
    label: String,
    value: String,
    isProtected: Boolean,
    subtext: String
) {
    GlassSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        tint = OrcaTokens.GlassFill,
        borderWidth = 0.8.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(
                        if (isProtected) OrcaTokens.MintNeon.copy(alpha = 0.15f)
                        else OrcaTokens.MagentaNeon.copy(alpha = 0.15f)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (isProtected) OrcaTokens.MintNeon else OrcaTokens.MagentaNeon,
                    modifier = Modifier.size(18.dp)
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = OrcaTokens.TextSecondary
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (isProtected) OrcaTokens.TextPrimary else OrcaTokens.MagentaNeon,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp
                )
                Text(
                    text = subtext,
                    style = MaterialTheme.typography.labelSmall,
                    color = OrcaTokens.TextTertiary,
                    fontSize = 10.sp
                )
            }

            if (isProtected) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = null,
                    tint = OrcaTokens.MintNeon,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
