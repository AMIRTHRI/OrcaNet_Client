package com.example.ui.tools

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.R
import com.example.data.preferences.OrcaAppSettings
import com.example.model.Profile
import com.example.service.xray.XrayServiceManager
import com.example.service.xray.XrayServiceManager.CoreSelfTestCheck
import com.example.service.xray.XrayServiceManager.CoreSelfTestReport
import com.example.service.xray.XrayServiceManager.CoreTestStatus
import com.example.ui.components.GlassSurface
import com.example.ui.theme.OrcaTokens
import kotlinx.coroutines.launch

@Composable
fun CoreTestDialog(
    isPersian: Boolean,
    activeProfile: Profile?,
    appSettings: OrcaAppSettings,
    relayProfile: Profile?,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isRunning by remember { mutableStateOf(true) }
    var report by remember { mutableStateOf<CoreSelfTestReport?>(null) }

    fun triggerTest() {
        scope.launch {
            isRunning = true
            report = XrayServiceManager.runCoreSelfTest(
                context = context,
                activeProfile = activeProfile,
                settings = appSettings,
                relayProfile = relayProfile
            )
            isRunning = false
        }
    }

    LaunchedEffect(Unit) {
        triggerTest()
    }

    Dialog(onDismissRequest = onDismiss) {
        GlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
                .testTag("core_test_dialog"),
            shape = RoundedCornerShape(26.dp),
            tint = OrcaTokens.GlassFillElevated,
            borderBrush = OrcaTokens.GlassStrokeGradient,
            borderWidth = 1.2.dp
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.VerifiedUser,
                            contentDescription = null,
                            tint = OrcaTokens.CyanNeon,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isPersian) "تست کامل هسته Xray" else stringResource(R.string.core_test_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = OrcaTokens.TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("close_core_test_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = if (isPersian) "بستن" else "Close",
                            tint = OrcaTokens.TextSecondary
                        )
                    }
                }

                val currentReport = report
                if (currentReport != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    val badgeColor = if (currentReport.overallPassed) OrcaTokens.MintNeon else OrcaTokens.RoseNeon
                    GlassSurface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        tint = badgeColor.copy(alpha = 0.12f),
                        borderWidth = 1.dp
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                            Text(
                                text = if (currentReport.overallPassed) {
                                    if (isPersian) "وضعیت هسته: آماده و سالم" else "Core Status: Healthy & Operational"
                                } else {
                                    if (isPersian) "وضعیت هسته: نیاز به بررسی" else "Core Status: Attention Required"
                                },
                                style = MaterialTheme.typography.labelLarge,
                                color = badgeColor,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${currentReport.coreVersion} • ABI: ${currentReport.abiSummary}",
                                style = MaterialTheme.typography.labelSmall,
                                color = OrcaTokens.TextSecondary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (isRunning) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(
                                color = OrcaTokens.CyanNeon,
                                strokeWidth = 3.dp
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = if (isPersian) "در حال بررسی هسته، فایل‌های Geo و تست خروجی…"
                                else "Inspecting Xray native core, Geo assets & outbound probe…",
                                style = MaterialTheme.typography.bodySmall,
                                color = OrcaTokens.TextSecondary
                            )
                        }
                    }
                } else if (currentReport != null) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(currentReport.checks, key = { it.id }) { check ->
                            CoreTestCheckRow(check = check, isPersian = isPersian)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            val r = report ?: return@OutlinedButton
                            val text = buildString {
                                appendLine("OrcaNet Core Self-Test Report")
                                appendLine("Version: ${r.coreVersion}")
                                appendLine("ABI: ${r.abiSummary}")
                                appendLine("Native Loaded: ${r.isNativeLoaded}")
                                appendLine("Geo Assets Ready: ${r.geoAssetsReady}")
                                appendLine("---")
                                r.checks.forEach { c ->
                                    appendLine("[${c.status}] ${c.title}: ${c.detail}")
                                }
                            }
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(ClipData.newPlainText("Core Test Report", text))
                            Toast.makeText(
                                context,
                                if (isPersian) "گزارش تست هسته کپی شد" else "Core test report copied",
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        enabled = !isRunning && report != null,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("copy_core_test_btn"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = null,
                            tint = OrcaTokens.CyanNeon,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isPersian) "کپی گزارش" else "Copy",
                            color = OrcaTokens.CyanNeon,
                            fontSize = 13.sp
                        )
                    }

                    Button(
                        onClick = { triggerTest() },
                        enabled = !isRunning,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("run_core_test_btn"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = OrcaTokens.VioletNeon)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isPersian) "تست مجدد" else "Run Test",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CoreTestCheckRow(
    check: CoreSelfTestCheck,
    isPersian: Boolean
) {
    val (accent, icon) = when (check.status) {
        CoreTestStatus.PASSED -> OrcaTokens.MintNeon to Icons.Filled.CheckCircle
        CoreTestStatus.WARNING -> OrcaTokens.AmberNeon to Icons.Filled.Warning
        CoreTestStatus.FAILED -> OrcaTokens.RoseNeon to Icons.Filled.Error
    }
    GlassSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        tint = Color.White.copy(alpha = 0.04f),
        borderWidth = 0.8.dp
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = check.status.name,
                    tint = accent,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isPersian) check.titleFa else check.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = OrcaTokens.TextPrimary,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = check.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = OrcaTokens.TextSecondary,
                    lineHeight = 17.sp
                )
            }
        }
    }
}
