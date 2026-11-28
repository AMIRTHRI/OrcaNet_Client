package com.example.ui.auth

import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.ui.components.DialogSurface
import com.example.ui.theme.OrcaTokens

@Composable
fun LicenseActivationDialog(
    isPersian: Boolean,
    isLoading: Boolean,
    errorMessage: String?,
    onDismiss: () -> Unit,
    onActivate: (String) -> Unit
) {
    var licenseInput by remember { mutableStateOf("") }
    val context = LocalContext.current

    Dialog(onDismissRequest = onDismiss) {
        DialogSurface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp)
                .testTag("license_activation_dialog"),
            shape = RoundedCornerShape(24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .background(OrcaTokens.MintNeon.copy(alpha = 0.18f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Key,
                            contentDescription = null,
                            tint = OrcaTokens.MintNeon,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = if (isPersian) "ورود با کد لایسنس" else "Activate License Key",
                            style = MaterialTheme.typography.titleLarge,
                            color = OrcaTokens.TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (isPersian) "بدون نیاز به جیمیل و بدون خطای 403" else "Instant activation without Gmail",
                            style = MaterialTheme.typography.bodySmall,
                            color = OrcaTokens.MintNeon
                        )
                    }
                }

                Text(
                    text = if (isPersian) {
                        "کلید لایسنس دریافت‌شده از ادمین یا ربات تلگرام (شروع با ORCA1-... برای ورود آفلاین، یا کد کوتاه ORCA-XXXX-XXXX) را وارد کنید:"
                    } else {
                        "Paste your ORCA1-... offline license key (or ORCA-XXXX-XXXX cloud code when signed in):"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = OrcaTokens.TextSecondary
                )

                OutlinedTextField(
                    value = licenseInput,
                    onValueChange = { licenseInput = it },
                    minLines = 3,
                    maxLines = 5,
                    placeholder = {
                        Text("ORCA1-... or ORCA-XXXX-XXXX", color = OrcaTokens.TextTertiary)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("license_key_input"),
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = OrcaTokens.TextPrimary,
                        unfocusedTextColor = OrcaTokens.TextPrimary,
                        focusedBorderColor = OrcaTokens.MintNeon,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.16f)
                    )
                )

                if (!errorMessage.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(OrcaTokens.RoseNeon.copy(alpha = 0.15f))
                            .padding(10.dp)
                    ) {
                        Text(
                            text = errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = OrcaTokens.RoseNeon
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = {
                            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            val clip = cb.primaryClip?.getItemAt(0)?.text?.toString().orEmpty()
                            if (clip.isNotBlank()) licenseInput = clip
                        },
                        modifier = Modifier.height(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ContentPaste,
                            contentDescription = null,
                            tint = OrcaTokens.CyanNeon,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isPersian) "چسباندن" else "Paste",
                            color = OrcaTokens.CyanNeon
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text(
                                text = if (isPersian) "انصراف" else "Cancel",
                                color = OrcaTokens.TextSecondary
                            )
                        }
                        Button(
                            onClick = { onActivate(licenseInput) },
                            enabled = !isLoading && licenseInput.isNotBlank(),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("license_activate_submit_btn"),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = OrcaTokens.MintNeon)
                        ) {
                            if (isLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = OrcaTokens.BgVoid,
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.VerifiedUser,
                                    contentDescription = null,
                                    tint = OrcaTokens.BgVoid,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isPersian) "فعال‌سازی" else "Activate",
                                    color = OrcaTokens.BgVoid,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
