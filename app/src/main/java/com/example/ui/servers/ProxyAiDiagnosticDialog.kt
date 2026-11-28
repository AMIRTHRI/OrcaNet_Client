package com.example.ui.servers

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.data.ai.ProxyAiService
import com.example.data.local.ProxyServer
import com.example.ui.components.GlassSurface
import com.example.ui.theme.OrcaTokens
import kotlinx.coroutines.launch

@Composable
fun ProxyAiDiagnosticDialog(
    server: ProxyServer,
    aiService: ProxyAiService,
    onDismiss: () -> Unit
) {
    var activeTab by remember { mutableStateOf(0) } // 0 = Audit, 1 = Troubleshoot
    var auditOutput by remember { mutableStateOf("") }
    var isAuditing by remember { mutableStateOf(false) }
    var auditError by remember { mutableStateOf<String?>(null) }

    var troubleshootInput by remember { mutableStateOf("High latency / timeouts during web browsing") }
    var troubleshootOutput by remember { mutableStateOf("") }
    var isTroubleshooting by remember { mutableStateOf(false) }
    var troubleshootError by remember { mutableStateOf<String?>(null) }

    val scope = rememberCoroutineScope()

    fun startAudit() {
        isAuditing = true
        auditError = null
        auditOutput = ""
        scope.launch {
            try {
                aiService.auditProxyServerStream(server).collect { chunk ->
                    auditOutput = chunk
                    isAuditing = false
                }
            } catch (e: Exception) {
                auditError = e.localizedMessage ?: "Failed to generate AI diagnostic."
                isAuditing = false
            }
        }
    }

    fun startTroubleshooting() {
        if (troubleshootInput.isBlank()) return
        isTroubleshooting = true
        troubleshootError = null
        troubleshootOutput = ""
        scope.launch {
            try {
                aiService.troubleshootStream(server, troubleshootInput).collect { chunk ->
                    troubleshootOutput = chunk
                    isTroubleshooting = false
                }
            } catch (e: Exception) {
                troubleshootError = e.localizedMessage ?: "Failed to generate troubleshooting advice."
                isTroubleshooting = false
            }
        }
    }

    LaunchedEffect(server) {
        startAudit()
    }

    Dialog(onDismissRequest = onDismiss) {
        GlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.9f)
                .padding(vertical = 10.dp)
                .testTag("ai_diagnostic_dialog"),
            shape = RoundedCornerShape(26.dp),
            tint = OrcaTokens.GlassFillElevated,
            borderBrush = OrcaTokens.GlassStrokeGradient,
            borderWidth = 1.dp
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .fillMaxHeight()
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(OrcaTokens.VioletElectric.copy(alpha = 0.25f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.AutoAwesome,
                                contentDescription = null,
                                tint = OrcaTokens.CyanNeon,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = "Gemini Proxy AI Inspector",
                                style = MaterialTheme.typography.titleMedium,
                                color = OrcaTokens.TextPrimary,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${server.name} • ${server.protocol}://${server.host}:${server.port}",
                                style = MaterialTheme.typography.bodySmall,
                                color = OrcaTokens.TextSecondary
                            )
                        }
                    }

                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = OrcaTokens.TextSecondary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Tab Switcher (Audit vs Troubleshoot)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.05f))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (activeTab == 0) OrcaTokens.VioletElectric.copy(alpha = 0.35f) else Color.Transparent)
                            .clickable { activeTab = 0 }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Security Audit",
                            fontSize = 13.sp,
                            fontWeight = if (activeTab == 0) FontWeight.Bold else FontWeight.Medium,
                            color = if (activeTab == 0) OrcaTokens.CyanNeon else OrcaTokens.TextSecondary
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (activeTab == 1) OrcaTokens.VioletElectric.copy(alpha = 0.35f) else Color.Transparent)
                            .clickable { activeTab = 1 }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Troubleshooter",
                            fontSize = 13.sp,
                            fontWeight = if (activeTab == 1) FontWeight.Bold else FontWeight.Medium,
                            color = if (activeTab == 1) OrcaTokens.CyanNeon else OrcaTokens.TextSecondary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Scrollable Content
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                ) {
                    if (activeTab == 0) {
                        // Audit View
                        if (isAuditing && auditOutput.isBlank()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 40.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    CircularProgressIndicator(
                                        color = OrcaTokens.CyanNeon,
                                        modifier = Modifier.size(36.dp)
                                    )
                                    Spacer(modifier = Modifier.height(14.dp))
                                    Text(
                                        text = "Gemini is analyzing protocol security, leak vectors, and port health…",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = OrcaTokens.TextSecondary
                                    )
                                }
                            }
                        } else if (auditError != null) {
                            GlassSurface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                tint = Color(0x22FF5252),
                                borderWidth = 1.dp
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(imageVector = Icons.Default.Warning, contentDescription = null, tint = Color(0xFFFF5252))
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Diagnostic Error", color = Color(0xFFFF5252), fontWeight = FontWeight.Bold)
                                    }
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(auditError!!, color = OrcaTokens.TextPrimary, fontSize = 13.sp)
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Button(
                                        onClick = { startAudit() },
                                        colors = ButtonDefaults.buttonColors(containerColor = OrcaTokens.VioletNeon)
                                    ) {
                                        Text("Retry Audit")
                                    }
                                }
                            }
                        } else {
                            GlassSurface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                tint = Color.White.copy(alpha = 0.05f),
                                borderWidth = 1.dp
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Text(
                                        text = auditOutput,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = OrcaTokens.TextPrimary,
                                        lineHeight = 20.sp
                                    )
                                }
                            }
                        }
                    } else {
                        // Troubleshoot View
                        Text(
                            text = "Describe Connection Issue:",
                            style = MaterialTheme.typography.labelMedium,
                            color = OrcaTokens.TextSecondary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedTextField(
                            value = troubleshootInput,
                            onValueChange = { troubleshootInput = it },
                            placeholder = { Text("e.g. Connection timeout on port 1080 or TLS handshake failed", color = OrcaTokens.TextTertiary) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(90.dp)
                                .testTag("troubleshoot_input"),
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = OrcaTokens.CyanNeon,
                                unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                                focusedTextColor = OrcaTokens.TextPrimary,
                                unfocusedTextColor = OrcaTokens.TextPrimary
                            )
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Button(
                            onClick = { startTroubleshooting() },
                            enabled = !isTroubleshooting && troubleshootInput.isNotBlank(),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = OrcaTokens.VioletNeon),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("run_troubleshoot_button")
                        ) {
                            if (isTroubleshooting) {
                                CircularProgressIndicator(color = Color.White, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Analyzing root causes…")
                            } else {
                                Icon(imageVector = Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Run Gemini Diagnostic")
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        if (troubleshootOutput.isNotBlank()) {
                            GlassSurface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                tint = Color.White.copy(alpha = 0.05f),
                                borderWidth = 1.dp
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Text(
                                        text = troubleshootOutput,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = OrcaTokens.TextPrimary,
                                        lineHeight = 20.sp
                                    )
                                }
                            }
                        } else if (troubleshootError != null) {
                            Text(
                                text = troubleshootError!!,
                                color = Color(0xFFFF5252),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Bottom Footer actions
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (activeTab == 0 && !isAuditing) {
                        TextButton(onClick = { startAudit() }) {
                            Icon(imageVector = Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp), tint = OrcaTokens.CyanNeon)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Re-Audit", color = OrcaTokens.CyanNeon)
                        }
                    } else {
                        Spacer(modifier = Modifier.width(1.dp))
                    }

                    TextButton(onClick = onDismiss) {
                        Text("Close", color = OrcaTokens.TextSecondary)
                    }
                }
            }
        }
    }
}
