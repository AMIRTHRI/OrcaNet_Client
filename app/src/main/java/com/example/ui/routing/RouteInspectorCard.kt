package com.example.ui.routing

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.AltRoute
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.config.ConfigBuilder
import com.example.core.config.RouteDecision
import com.example.data.preferences.OrcaAppSettings
import com.example.ui.components.GlassSurface
import com.example.ui.theme.OrcaTokens

@Composable
fun RouteInspectorCard(
    appSettings: OrcaAppSettings,
    isPersian: Boolean = false
) {
    var targetInput by remember { mutableStateOf("snapp.ir") }
    var simulateUdp443 by remember { mutableStateOf(false) }

    val evaluation = remember(targetInput, appSettings, simulateUdp443) {
        ConfigBuilder.evaluateTrafficRoute(
            target = targetInput,
            settings = appSettings,
            isUdp443 = simulateUdp443
        )
    }

    val decisionColor by animateColorAsState(
        targetValue = when (evaluation.decision) {
            RouteDecision.DIRECT -> OrcaTokens.MintNeon
            RouteDecision.PROXY -> OrcaTokens.CyanNeon
            RouteDecision.BLOCK -> OrcaTokens.RoseNeon
        },
        animationSpec = tween(250),
        label = "route_decision_color"
    )

    val decisionIcon = when (evaluation.decision) {
        RouteDecision.DIRECT -> Icons.Default.Shield
        RouteDecision.PROXY -> Icons.Default.Public
        RouteDecision.BLOCK -> Icons.Default.Block
    }

    val decisionLabel = when (evaluation.decision) {
        RouteDecision.DIRECT -> if (isPersian) "مستقیم (DIRECT)" else "DIRECT BYPASS"
        RouteDecision.PROXY -> if (isPersian) "تونل پروکسی (PROXY)" else "PROXY TUNNEL"
        RouteDecision.BLOCK -> if (isPersian) "مسدود (BLOCK)" else "BLOCKED"
    }

    val quickSamples = listOf(
        "snapp.ir",
        "youtube.com",
        "192.168.1.1",
        "doubleclick.net",
        "gemini.google.com"
    )

    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("routing_inspector_card"),
        shape = RoundedCornerShape(22.dp),
        tint = OrcaTokens.GlassFillElevated,
        borderBrush = Brush.horizontalGradient(
            listOf(decisionColor.copy(alpha = 0.65f), OrcaTokens.VioletElectric.copy(alpha = 0.28f))
        ),
        borderWidth = 1.dp
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(OrcaTokens.CyanNeon.copy(alpha = 0.16f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.AltRoute,
                            contentDescription = null,
                            tint = OrcaTokens.CyanNeon,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = if (isPersian) "شبیه‌ساز زنده مسیر ترافیک" else "Live Route Inspector",
                            style = MaterialTheme.typography.titleSmall,
                            color = OrcaTokens.TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (isPersian) "تست دقیق تصمیم هسته پیش از اتصال" else "Simulate how Xray routes any domain or IP",
                            style = MaterialTheme.typography.labelSmall,
                            color = OrcaTokens.TextSecondary
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .defaultMinSize(minHeight = 48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (simulateUdp443) OrcaTokens.AmberNeon.copy(alpha = 0.2f)
                            else Color.White.copy(alpha = 0.06f)
                        )
                        .border(
                            width = 0.9.dp,
                            color = if (simulateUdp443) OrcaTokens.AmberNeon.copy(alpha = 0.6f)
                            else Color.White.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(12.dp)
                        )
                        .clickable { simulateUdp443 = !simulateUdp443 }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                        .testTag("routing_inspector_udp443_chip"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (simulateUdp443) "UDP:443 ON" else "TCP/HTTP",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (simulateUdp443) OrcaTokens.AmberNeon else OrcaTokens.TextSecondary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = targetInput,
                onValueChange = { targetInput = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("routing_inspector_input"),
                singleLine = true,
                placeholder = {
                    Text(
                        text = if (isPersian) "دامنه یا IP وارد کنید (مثلاً snapp.ir یا 8.8.8.8)" else "Enter domain or IP (e.g. youtube.com)",
                        color = OrcaTokens.TextTertiary,
                        fontSize = 12.sp
                    )
                },
                shape = RoundedCornerShape(14.dp),
                textStyle = MaterialTheme.typography.bodySmall,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = decisionColor,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.16f),
                    focusedTextColor = OrcaTokens.TextPrimary,
                    unfocusedTextColor = OrcaTokens.TextPrimary
                )
            )

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                quickSamples.forEach { sample ->
                    val selected = targetInput.trim().equals(sample, ignoreCase = true)
                    Row(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (selected) OrcaTokens.CyanNeon.copy(alpha = 0.18f)
                                else Color.White.copy(alpha = 0.05f)
                            )
                            .border(
                                width = 0.8.dp,
                                color = if (selected) OrcaTokens.CyanNeon.copy(alpha = 0.55f)
                                else Color.White.copy(alpha = 0.12f),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable { targetInput = sample }
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                            .testTag("routing_inspector_chip_${sample.replace('.', '_')}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = sample,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) OrcaTokens.CyanNeon else OrcaTokens.TextSecondary,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(decisionColor.copy(alpha = 0.14f))
                    .border(0.9.dp, decisionColor.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .testTag("routing_inspector_result"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = decisionIcon,
                        contentDescription = decisionLabel,
                        tint = decisionColor,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = decisionLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = decisionColor,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = evaluation.matchedRule,
                            style = MaterialTheme.typography.labelSmall,
                            color = OrcaTokens.TextSecondary
                        )
                    }
                }
            }
        }
    }
}
