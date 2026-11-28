package com.example.ui.admin

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.license.IssuedLicenseEntity
import com.example.data.panel.PanelAccountEntity
import com.example.data.panel.PanelInboundInfo
import com.example.data.panel.ProvisionedPanelUser
import com.example.ui.components.GlassSurface
import com.example.ui.theme.OrcaTokens

@Composable
fun AdminProvisionTab(
    isPersian: Boolean,
    panels: List<PanelAccountEntity>,
    inboundsMap: Map<String, List<PanelInboundInfo>>,
    isBusy: Boolean,
    lastResult: Pair<ProvisionedPanelUser, IssuedLicenseEntity>?,
    onProvision: (
        panel: PanelAccountEntity,
        username: String,
        gb: Double,
        days: Int,
        maxDevices: Int,
        inboundId: Int?,
        targetEmail: String,
        notifyTelegram: Boolean
    ) -> Unit
) {
    var selectedPanelId by remember(panels) { mutableStateOf(panels.firstOrNull()?.id) }
    val activePanel = panels.firstOrNull { it.id == selectedPanelId } ?: panels.firstOrNull()
    val inbounds = if (activePanel != null) inboundsMap[activePanel.id].orEmpty() else emptyList()

    var selectedInboundId by remember(activePanel?.id, inbounds) { mutableStateOf(inbounds.firstOrNull()?.id) }
    var username by remember { mutableStateOf("") }
    var volumeGbText by remember { mutableStateOf("50") }
    var durationDaysText by remember { mutableStateOf("30") }
    var maxDevicesText by remember { mutableStateOf("2") }
    var targetEmail by remember { mutableStateOf("") }
    var notifyTelegram by remember { mutableStateOf(true) }

    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = if (isPersian) {
                "کاربر را روی هر پنل (پاسارگارد، نامحدود، VIP، ربکا، سنایی، یوپنل...) با حجم، زمان، سقف دستگاه و کد لایسنس بدون جیمیل بسازید:"
            } else {
                "Provision a VPN account on any connected panel with traffic limit, expiry days, max devices, and auto-generated license key:"
            },
            style = MaterialTheme.typography.bodySmall,
            color = OrcaTokens.TextSecondary
        )

        if (panels.isEmpty()) {
            Text(
                text = if (isPersian) "ابتدا از تب «پنل‌ها» حداقل یک پنل اضافه کنید." else "Add at least one panel in Panels tab first.",
                color = OrcaTokens.RoseNeon,
                style = MaterialTheme.typography.bodyMedium
            )
            return
        }

        // Panel selector pills
        Row(
            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            panels.forEach { p ->
                val selected = activePanel?.id == p.id
                Box(
                    modifier = Modifier
                        .height(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selected) OrcaTokens.CyanNeon.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.05f))
                        .border(1.dp, if (selected) OrcaTokens.CyanNeon else Color.White.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
                        .clickable { selectedPanelId = p.id }
                        .padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = p.name,
                        color = if (selected) OrcaTokens.CyanNeon else OrcaTokens.TextSecondary,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                    )
                }
            }
        }

        if (inbounds.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                inbounds.forEach { inb ->
                    val selected = selectedInboundId == inb.id
                    Box(
                        modifier = Modifier
                            .height(44.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) OrcaTokens.VioletNeon.copy(alpha = 0.25f) else Color.White.copy(alpha = 0.04f))
                            .clickable { selectedInboundId = inb.id }
                            .padding(horizontal = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${inb.tag} (${inb.protocol}:${inb.port})",
                            color = if (selected) OrcaTokens.TextPrimary else OrcaTokens.TextTertiary,
                            fontSize = 11.sp
                        )
                    }
                }
            }
        }

        OutlinedTextField(
            value = username,
            onValueChange = { username = it },
            singleLine = true,
            label = { Text(if (isPersian) "نام کاربری اشتراک (مثلاً ali_vip)" else "Account Username") },
            modifier = Modifier.fillMaxWidth().testTag("provision_username_input")
        )

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = volumeGbText,
                onValueChange = { volumeGbText = it },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                label = { Text(if (isPersian) "حجم GB (0=نامحدود)" else "GB (0=Unl)") },
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = durationDaysText,
                onValueChange = { durationDaysText = it },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                label = { Text(if (isPersian) "مدت روز (0=نامحدود)" else "Days") },
                modifier = Modifier.weight(1f)
            )
            OutlinedTextField(
                value = maxDevicesText,
                onValueChange = { maxDevicesText = it },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                label = { Text(if (isPersian) "تعداد دستگاه" else "Devices") },
                modifier = Modifier.weight(1f)
            )
        }

        OutlinedTextField(
            value = targetEmail,
            onValueChange = { targetEmail = it },
            singleLine = true,
            label = { Text(if (isPersian) "ایمیل گوگل کاربر (اختیاری - ارسال خودکار)" else "Target Gmail (optional)") },
            modifier = Modifier.fillMaxWidth()
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (isPersian) "ارسال مشخصات به ربات تلگرام پس از ساخت" else "Notify Telegram bot on creation",
                style = MaterialTheme.typography.bodySmall,
                color = OrcaTokens.TextSecondary
            )
            Switch(checked = notifyTelegram, onCheckedChange = { notifyTelegram = it })
        }

        Button(
            onClick = {
                val p = activePanel ?: return@Button
                onProvision(
                    p,
                    username.trim(),
                    volumeGbText.toDoubleOrNull() ?: 0.0,
                    durationDaysText.toIntOrNull() ?: 30,
                    maxDevicesText.toIntOrNull() ?: 1,
                    selectedInboundId,
                    targetEmail.trim(),
                    notifyTelegram
                )
            },
            enabled = !isBusy && activePanel != null && username.isNotBlank(),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("provision_create_btn"),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = OrcaTokens.MintNeon)
        ) {
            if (isBusy) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), color = OrcaTokens.BgVoid, strokeWidth = 2.dp)
            } else {
                Icon(Icons.Filled.AddCircle, contentDescription = null, tint = OrcaTokens.BgVoid, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isPersian) "ساخت اکانت روی پنل + تولید لایسنس" else "Create Account & License",
                    color = OrcaTokens.BgVoid,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        if (lastResult != null) {
            val (created, lic) = lastResult
            GlassSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                tint = OrcaTokens.MintNeon.copy(alpha = 0.12f),
                borderBrush = OrcaTokens.ConnectedStrokeGradient,
                borderWidth = 1.dp
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (isPersian) "✅ اکانت آماده تحویل: ${created.username}" else "Ready: ${created.username}",
                        style = MaterialTheme.typography.titleSmall,
                        color = OrcaTokens.MintNeon,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (isPersian) "کد ابری: ${lic.code} • سقف: ${if (lic.maxDevices <= 0) "نامحدود" else "${lic.maxDevices} دستگاه"}" else "Code: ${lic.code}",
                        style = MaterialTheme.typography.bodySmall,
                        color = OrcaTokens.TextPrimary
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cb.setPrimaryClip(ClipData.newPlainText("Portable License", lic.portableKey))
                                Toast.makeText(context, "کلید بدون جیمیل کپی شد", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (isPersian) "کپی کلید ORCA1" else "Copy Key", fontSize = 11.sp)
                        }
                        if (created.subscriptionUrl.isNotBlank()) {
                            OutlinedButton(
                                onClick = {
                                    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cb.setPrimaryClip(ClipData.newPlainText("Sub URL", created.subscriptionUrl))
                                    Toast.makeText(context, "لینک اشتراک کپی شد", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.weight(1f).height(48.dp)
                            ) {
                                Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(if (isPersian) "کپی ساب" else "Copy Sub", fontSize = 11.sp)
                            }
                        }
                    }
                }
            }
        }
    }
}
