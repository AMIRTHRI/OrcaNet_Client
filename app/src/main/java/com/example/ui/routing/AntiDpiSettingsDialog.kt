package com.example.ui.routing

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.SportsEsports
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.R
import com.example.data.preferences.OrcaAppSettings
import com.example.ui.components.GlassSurface
import com.example.ui.theme.OrcaTokens

@Composable
fun AntiDpiSettingsDialog(
    appSettings: OrcaAppSettings,
    isPersian: Boolean,
    onSave: (
        fragmentEnabled: Boolean,
        packets: String,
        length: String,
        interval: String,
        utlsFingerprint: String,
        muxEnabled: Boolean,
        muxConcurrency: Int,
        gamingModeEnabled: Boolean
    ) -> Unit,
    onDismiss: () -> Unit
) {
    var fragmentEnabled by remember { mutableStateOf(appSettings.isFragmentEnabled) }
    var packets by remember { mutableStateOf(appSettings.fragmentPackets) }
    var length by remember { mutableStateOf(appSettings.fragmentLength) }
    var interval by remember { mutableStateOf(appSettings.fragmentInterval) }
    var selectedFingerprint by remember { mutableStateOf(appSettings.utlsFingerprint) }
    var muxEnabled by remember { mutableStateOf(appSettings.isMuxEnabled) }
    var muxConcurrency by remember { mutableStateOf(appSettings.muxConcurrency.coerceIn(1, 32)) }
    var gamingModeEnabled by remember { mutableStateOf(appSettings.isGamingModeEnabled) }

    val fingerprints = remember {
        listOf("chrome", "firefox", "safari", "ios", "android", "randomized", "none")
    }

    Dialog(onDismissRequest = onDismiss) {
        GlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
                .testTag("anti_dpi_dialog"),
            shape = RoundedCornerShape(26.dp),
            tint = OrcaTokens.GlassFillElevated,
            borderBrush = OrcaTokens.GlassStrokeGradient,
            borderWidth = 1.2.dp
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .heightIn(max = 560.dp)
                    .verticalScroll(rememberScrollState())
            ) {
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
                                .background(OrcaTokens.VioletElectric.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Security,
                                contentDescription = null,
                                tint = OrcaTokens.VioletElectric,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.anti_dpi_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = OrcaTokens.TextPrimary,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (isPersian) "تکه‌تکه‌سازی بسته‌های TLS و شبیه‌سازی uTLS" else "Xray Fragmentation & uTLS Browser Spoofing",
                                style = MaterialTheme.typography.bodySmall,
                                color = OrcaTokens.CyanNeon
                            )
                        }
                    }

                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("close_anti_dpi_btn")) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = OrcaTokens.TextSecondary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Fragment Master Toggle
                GlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    tint = OrcaTokens.GlassFill,
                    borderWidth = 0.9.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isPersian) "فعال‌سازی TCP/TLS Fragment" else "Enable TLS/TCP Fragment",
                                style = MaterialTheme.typography.titleSmall,
                                color = OrcaTokens.TextPrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (isPersian) "عبور از فیلترینگ SNI و سیستم‌های DPI" else "Split ClientHello packets to evade SNI DPI",
                                style = MaterialTheme.typography.labelSmall,
                                color = OrcaTokens.TextSecondary
                            )
                        }
                        Switch(
                            checked = fragmentEnabled,
                            onCheckedChange = { fragmentEnabled = it },
                            modifier = Modifier.testTag("fragment_toggle_switch"),
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = OrcaTokens.VioletNeon,
                                uncheckedThumbColor = OrcaTokens.TextTertiary,
                                uncheckedTrackColor = OrcaTokens.BgIndigo
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Quick Presets
                Text(
                    text = if (isPersian) "پریست‌های سریع Fragment" else "Fragment Presets",
                    style = MaterialTheme.typography.labelMedium,
                    color = OrcaTokens.TextSecondary,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PresetChip(
                        label = if (isPersian) "متعادل (TLSHello)" else "Balanced",
                        selected = packets == "tlshello" && length == "100-200",
                        modifier = Modifier
                            .weight(1f)
                            .testTag("fragment_preset_balanced"),
                        onClick = {
                            fragmentEnabled = true
                            packets = "tlshello"
                            length = "100-200"
                            interval = "10-20"
                        }
                    )
                    PresetChip(
                        label = if (isPersian) "ضد DPI شدید" else "Aggressive",
                        selected = packets == "1-3" && length == "10-30",
                        modifier = Modifier
                            .weight(1f)
                            .testTag("fragment_preset_aggressive"),
                        onClick = {
                            fragmentEnabled = true
                            packets = "1-3"
                            length = "10-30"
                            interval = "5-15"
                        }
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Fragment Parameters
                OutlinedTextField(
                    value = packets,
                    onValueChange = { packets = it },
                    label = { Text("Packets (e.g. tlshello, 1-3)") },
                    singleLine = true,
                    enabled = fragmentEnabled,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("fragment_packets_input"),
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = OrcaTokens.VioletElectric,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                        focusedTextColor = OrcaTokens.TextPrimary,
                        unfocusedTextColor = OrcaTokens.TextPrimary
                    )
                )

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = length,
                        onValueChange = { length = it },
                        label = { Text("Length (Bytes)") },
                        singleLine = true,
                        enabled = fragmentEnabled,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("fragment_length_input"),
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = OrcaTokens.VioletElectric,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                            focusedTextColor = OrcaTokens.TextPrimary,
                            unfocusedTextColor = OrcaTokens.TextPrimary
                        )
                    )
                    OutlinedTextField(
                        value = interval,
                        onValueChange = { interval = it },
                        label = { Text("Interval (ms)") },
                        singleLine = true,
                        enabled = fragmentEnabled,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("fragment_interval_input"),
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = OrcaTokens.VioletElectric,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                            focusedTextColor = OrcaTokens.TextPrimary,
                            unfocusedTextColor = OrcaTokens.TextPrimary
                        )
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                // uTLS Browser Fingerprint Selector
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Fingerprint,
                        contentDescription = null,
                        tint = OrcaTokens.MintNeon,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isPersian) "اثر انگشت uTLS مرورگر" else "uTLS Client Fingerprint",
                        style = MaterialTheme.typography.titleSmall,
                        color = OrcaTokens.TextPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    fingerprints.forEach { fp ->
                        val isSelected = selectedFingerprint == fp
                        GlassSurface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { selectedFingerprint = fp }
                                .testTag("utls_chip_$fp"),
                            shape = RoundedCornerShape(12.dp),
                            tint = if (isSelected) OrcaTokens.VioletNeon.copy(alpha = 0.35f) else OrcaTokens.GlassFill,
                            borderBrush = if (isSelected) OrcaTokens.ConnectedStrokeGradient else OrcaTokens.GlassStrokeGradient,
                            borderWidth = if (isSelected) 1.3.dp else 0.8.dp
                        ) {
                            Text(
                                text = fp,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isSelected) OrcaTokens.MintNeon else OrcaTokens.TextSecondary,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Mux / XUDP Speed Engine
                GlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    tint = OrcaTokens.GlassFill,
                    borderWidth = 0.9.dp
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Bolt,
                                    contentDescription = null,
                                    tint = OrcaTokens.CyanNeon,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(
                                        text = if (isPersian) "موتور شتاب‌دهنده Mux / XUDP" else "Mux / XUDP Engine",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = OrcaTokens.TextPrimary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = if (isPersian)
                                            "افزایش سرعت وب‌گردی (غیرفعال خودکار روی Reality/XHTTP/Hysteria2)"
                                        else
                                            "Multiplex streams (auto-skipped on Reality/XHTTP/UDP)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = OrcaTokens.TextSecondary
                                    )
                                }
                            }
                            Switch(
                                checked = muxEnabled,
                                onCheckedChange = { muxEnabled = it },
                                modifier = Modifier.testTag("mux_toggle_switch"),
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = OrcaTokens.CyanNeon,
                                    uncheckedThumbColor = OrcaTokens.TextTertiary,
                                    uncheckedTrackColor = OrcaTokens.BgIndigo
                                )
                            )
                        }

                        if (muxEnabled) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = if (isPersian) "تعداد کانکشن همزمان (Concurrency)" else "Mux Concurrency",
                                style = MaterialTheme.typography.labelSmall,
                                color = OrcaTokens.TextSecondary
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(4, 8, 16).forEach { level ->
                                    PresetChip(
                                        label = "$level streams",
                                        selected = muxConcurrency == level,
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("mux_concurrency_$level"),
                                        onClick = { muxConcurrency = level }
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Gaming Mode & Low-Jitter Ping Keep-Alive
                GlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    tint = OrcaTokens.GlassFill,
                    borderWidth = 0.9.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.SportsEsports,
                                contentDescription = null,
                                tint = OrcaTokens.MintNeon,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = if (isPersian) "حالت گیمینگ و کاهش نوسان پینگ" else "Gaming Mode (Low-Jitter Ping)",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = OrcaTokens.TextPrimary,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = if (isPersian)
                                        "بهینه‌سازی Keep-Alive و پاسخ سریع برای کاهش لگ"
                                    else
                                        "Tighter TCP Keep-Alive, HappyEyeballs & handshake",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = OrcaTokens.TextSecondary
                                )
                            }
                        }
                        Switch(
                            checked = gamingModeEnabled,
                            onCheckedChange = { gamingModeEnabled = it },
                            modifier = Modifier.testTag("gaming_mode_switch"),
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = OrcaTokens.MintNeon,
                                uncheckedThumbColor = OrcaTokens.TextTertiary,
                                uncheckedTrackColor = OrcaTokens.BgIndigo
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(
                            text = if (isPersian) "انصراف" else "Cancel",
                            color = OrcaTokens.TextSecondary
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            onSave(
                                fragmentEnabled,
                                packets.ifBlank { "tlshello" },
                                length.ifBlank { "100-200" },
                                interval.ifBlank { "10-20" },
                                selectedFingerprint,
                                muxEnabled,
                                muxConcurrency,
                                gamingModeEnabled
                            )
                            onDismiss()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = OrcaTokens.VioletNeon),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("save_anti_dpi_btn")
                    ) {
                        Text(if (isPersian) "ذخیره و اعمال" else "Apply Optimization")
                    }
                }
            }
        }
    }
}

@Composable
private fun PresetChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    GlassSurface(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        tint = if (selected) OrcaTokens.CyanNeon.copy(alpha = 0.2f) else OrcaTokens.GlassFill,
        borderBrush = if (selected) OrcaTokens.ConnectedStrokeGradient else OrcaTokens.GlassStrokeGradient,
        borderWidth = if (selected) 1.2.dp else 0.8.dp
    ) {
        Box(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) OrcaTokens.CyanNeon else OrcaTokens.TextSecondary,
                fontWeight = FontWeight.SemiBold,
                fontSize = 11.sp
            )
        }
    }
}
