package com.example.ui.subscriptions

import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.model.Subscription
import com.example.ui.components.GlassSurface
import com.example.ui.theme.OrcaTokens
import java.util.UUID

@Composable
fun SubscriptionEditorDialog(
    subscription: Subscription?,
    isPersian: Boolean,
    onDismiss: () -> Unit,
    onSave: (Subscription) -> Unit
) {
    val context = LocalContext.current
    val isEdit = subscription != null

    var name by remember { mutableStateOf(subscription?.name ?: "") }
    var url by remember { mutableStateOf(subscription?.url ?: "") }
    var userAgent by remember { mutableStateOf(subscription?.userAgent ?: "OrcaClient/1.0") }
    var updateIntervalMinutes by remember { mutableIntStateOf(subscription?.updateIntervalMinutes ?: 1440) }
    var updateOnlyOnWifi by remember { mutableStateOf(subscription?.updateOnlyOnWifi ?: false) }
    var filterRegex by remember { mutableStateOf(subscription?.filterRegex ?: "") }

    val intervalOptions = listOf(
        0 to if (isPersian) "غیرفعال" else "Disabled",
        60 to if (isPersian) "۱ ساعت" else "1 hour",
        360 to if (isPersian) "۶ ساعت" else "6 hours",
        720 to if (isPersian) "۱۲ ساعت" else "12 hours",
        1440 to if (isPersian) "۲۴ ساعت" else "24 hours"
    )

    Dialog(onDismissRequest = onDismiss) {
        GlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp)),
            blurRadius = 32.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = if (isEdit) {
                        if (isPersian) "ویرایش اشتراک" else "Edit Subscription"
                    } else {
                        if (isPersian) "افزودن اشتراک" else "Add Subscription"
                    },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )

                Spacer(modifier = Modifier.height(16.dp))

                // Name
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(if (isPersian) "نام اشتراک" else "Subscription Name") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = OrcaTokens.VioletNeon,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    )
                )

                Spacer(modifier = Modifier.height(12.dp))

                // URL + Paste Button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text(if (isPersian) "آدرس لینک اشتراک (URL)" else "Subscription URL") },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = OrcaTokens.CyanNeon,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        )
                    )

                    Spacer(modifier = Modifier.width(8.dp))

                    Button(
                        onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            val clipText = clipboard.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
                            if (clipText.isNotBlank()) {
                                url = clipText
                                if (name.isBlank()) {
                                    name = "Sub-${System.currentTimeMillis() % 1000}"
                                }
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = OrcaTokens.CyanNeon.copy(alpha = 0.2f))
                    ) {
                        Text(if (isPersian) "چسباندن" else "Paste", color = OrcaTokens.CyanNeon, fontSize = 12.sp)
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Update Interval Options
                Text(
                    text = if (isPersian) "بازه به‌روزرسانی خودکار" else "Auto-Update Interval",
                    fontSize = 13.sp,
                    color = Color.White.copy(alpha = 0.8f),
                    fontWeight = FontWeight.SemiBold
                )

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    intervalOptions.forEach { (mins, label) ->
                        val selected = updateIntervalMinutes == mins
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(
                                    if (selected) OrcaTokens.VioletNeon.copy(alpha = 0.35f)
                                    else Color.White.copy(alpha = 0.06f)
                                )
                                .clickable { updateIntervalMinutes = mins }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                fontSize = 11.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                color = if (selected) OrcaTokens.MintNeon else Color.White.copy(alpha = 0.65f)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // WiFi Only Toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isPersian) "به‌روزرسانی فقط با وای‌فای (Wi-Fi)" else "Update only on Wi-Fi",
                        color = Color.White.copy(alpha = 0.9f),
                        fontSize = 13.sp
                    )
                    Switch(
                        checked = updateOnlyOnWifi,
                        onCheckedChange = { updateOnlyOnWifi = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = OrcaTokens.CyanNeon,
                            checkedTrackColor = OrcaTokens.CyanNeon.copy(alpha = 0.4f)
                        )
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Regex / Keyword Filter
                OutlinedTextField(
                    value = filterRegex,
                    onValueChange = { filterRegex = it },
                    label = { Text(if (isPersian) "فیلتر عبارات منظم (اختیاری مثلا DE|NL|US)" else "Filter Regex (e.g. DE|NL|US)") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = OrcaTokens.MintNeon,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    )
                )

                Spacer(modifier = Modifier.height(20.dp))

                // Action Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(if (isPersian) "انصراف" else "Cancel", color = Color.White.copy(alpha = 0.6f))
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Button(
                        onClick = {
                            if (url.isBlank()) {
                                Toast.makeText(
                                    context,
                                    if (isPersian) "لطفاً آدرس لینک را وارد کنید" else "Please enter subscription URL",
                                    Toast.LENGTH_SHORT
                                ).show()
                                return@Button
                            }

                            val result = (subscription ?: Subscription(
                                id = UUID.randomUUID().toString(),
                                name = name.ifBlank { "Subscription" },
                                url = url.trim()
                            )).copy(
                                name = name.ifBlank { "Subscription" },
                                url = url.trim(),
                                userAgent = userAgent,
                                updateIntervalMinutes = updateIntervalMinutes,
                                isAutoUpdate = updateIntervalMinutes > 0,
                                updateOnlyOnWifi = updateOnlyOnWifi,
                                filterRegex = filterRegex.trim()
                            )

                            onSave(result)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = OrcaTokens.VioletNeon),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(if (isPersian) "ذخیره" else "Save", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
