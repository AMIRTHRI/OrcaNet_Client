package com.example.ui.admin

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Key
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.license.IssuedLicenseEntity
import com.example.data.license.LicenseManager
import com.example.ui.components.GlassSurface
import com.example.ui.theme.OrcaTokens

@Composable
fun AdminLicensesTab(
    isPersian: Boolean,
    licenses: List<IssuedLicenseEntity>,
    isBusy: Boolean,
    onCreateLicense: (title: String, payload: String, gb: Double, days: Int, maxDevices: Int, notifyTelegram: Boolean) -> Unit,
    onToggleRevoke: (IssuedLicenseEntity) -> Unit,
    onDeleteLicense: (String) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var payload by remember { mutableStateOf("") }
    var gbText by remember { mutableStateOf("50") }
    var daysText by remember { mutableStateOf("30") }
    var devicesText by remember { mutableStateOf("2") }
    var notifyTg by remember { mutableStateOf(false) }

    val context = LocalContext.current

    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        contentPadding = PaddingValues(bottom = 12.dp)
    ) {
        item {
            GlassSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                tint = OrcaTokens.GlassFillElevated,
                borderBrush = OrcaTokens.GlassStrokeActive,
                borderWidth = 1.dp
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (isPersian) "ساخت کد لایسنس (بدون نیاز به جیمیل)" else "Generate License Key",
                        style = MaterialTheme.typography.titleSmall,
                        color = OrcaTokens.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        singleLine = true,
                        label = { Text(if (isPersian) "عنوان پلن (مثلاً VIP 1 Month)" else "Plan Title") },
                        modifier = Modifier.fillMaxWidth().testTag("license_gen_title")
                    )
                    OutlinedTextField(
                        value = payload,
                        onValueChange = { payload = it },
                        minLines = 2,
                        maxLines = 4,
                        label = { Text(if (isPersian) "لینک اشتراک یا کانفیگ vless://" else "Sub URL or vless:// link") },
                        modifier = Modifier.fillMaxWidth().testTag("license_gen_payload")
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = gbText,
                            onValueChange = { gbText = it },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            label = { Text("GB (0=∞)") },
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = daysText,
                            onValueChange = { daysText = it },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            label = { Text(if (isPersian) "روز" else "Days") },
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = devicesText,
                            onValueChange = { devicesText = it },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            label = { Text(if (isPersian) "دستگاه" else "Devices") },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isPersian) "ارسال لایسنس به ربات تلگرام" else "Send to Telegram",
                            style = MaterialTheme.typography.bodySmall,
                            color = OrcaTokens.TextSecondary
                        )
                        Switch(checked = notifyTg, onCheckedChange = { notifyTg = it })
                    }
                    Button(
                        onClick = {
                            onCreateLicense(
                                title,
                                payload,
                                gbText.toDoubleOrNull() ?: 0.0,
                                daysText.toIntOrNull() ?: 30,
                                devicesText.toIntOrNull() ?: 1,
                                notifyTg
                            )
                            title = ""
                            payload = ""
                        },
                        enabled = !isBusy && payload.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("license_gen_submit_btn"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = OrcaTokens.VioletNeon)
                    ) {
                        Icon(Icons.Filled.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isPersian) "تولید کد + کلید آفلاین ORCA1" else "Generate License Key",
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        if (licenses.isEmpty()) {
            item {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (isPersian) "هنوز لایسنسی صادر نشده است" else "No licenses issued yet",
                        color = OrcaTokens.TextSecondary
                    )
                }
            }
        } else {
            items(licenses, key = { it.code }) { lic ->
                GlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    tint = OrcaTokens.GlassFill,
                    borderBrush = if (lic.revoked) OrcaTokens.ErrorStrokeGradient else OrcaTokens.GlassStrokeGradient,
                    borderWidth = 1.dp
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${lic.title} (${lic.code})",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (lic.revoked) OrcaTokens.RoseNeon else OrcaTokens.TextPrimary,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${LicenseManager.formatBytes(lic.trafficLimitBytes)} • ${if (lic.durationDays <= 0) "نامحدود" else "${lic.durationDays} روز"} • ${if (lic.maxDevices <= 0) "نامحدود دستگاه" else "${lic.maxDevices} دستگاه"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = OrcaTokens.MintNeon
                                )
                            }
                            Row {
                                IconButton(
                                    onClick = {
                                        val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                        cb.setPrimaryClip(ClipData.newPlainText("Orca License", lic.portableKey))
                                        Toast.makeText(context, "کلید ورود ORCA1 کپی شد", Toast.LENGTH_SHORT).show()
                                    },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Filled.ContentCopy, contentDescription = "Copy key", tint = OrcaTokens.CyanNeon, modifier = Modifier.size(18.dp))
                                }
                                IconButton(
                                    onClick = { onToggleRevoke(lic) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(
                                        imageVector = if (lic.revoked) Icons.Filled.CheckCircle else Icons.Filled.Block,
                                        contentDescription = "Revoke/Restore",
                                        tint = if (lic.revoked) OrcaTokens.MintNeon else OrcaTokens.AmberNeon,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { onDeleteLicense(lic.code) },
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Delete", tint = OrcaTokens.RoseNeon, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                        Text(
                            text = lic.portableKey,
                            style = MaterialTheme.typography.labelSmall,
                            color = OrcaTokens.TextTertiary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
