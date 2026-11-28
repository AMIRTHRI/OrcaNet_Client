package com.example.ui.admin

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.SmartToy
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.telegram.TelegramBotInfo
import com.example.data.telegram.TelegramBotLogEntry
import com.example.data.telegram.TelegramBotManager
import com.example.ui.components.GlassSurface
import com.example.ui.theme.OrcaTokens

@Composable
fun AdminTelegramTab(
    isPersian: Boolean,
    initialToken: String,
    initialAdminChats: String,
    initialPollingEnabled: Boolean,
    initialNotifyOnProvision: Boolean,
    botInfo: TelegramBotInfo?,
    isPollingRunning: Boolean,
    logs: List<TelegramBotLogEntry>,
    isBusy: Boolean,
    onSaveAndTest: (token: String, chatIds: String, polling: Boolean, notifyOnProvision: Boolean) -> Unit,
    onSendPanelsReport: () -> Unit
) {
    var botToken by remember(initialToken) { mutableStateOf(initialToken) }
    var chatIds by remember(initialAdminChats) { mutableStateOf(initialAdminChats) }
    var pollingEnabled by remember(initialPollingEnabled) { mutableStateOf(initialPollingEnabled) }
    var notifyOnProvision by remember(initialNotifyOnProvision) { mutableStateOf(initialNotifyOnProvision) }
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        GlassSurface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            tint = OrcaTokens.GlassFillElevated,
            borderBrush = if (isPollingRunning) OrcaTokens.ConnectedStrokeGradient else OrcaTokens.GlassStrokeActive,
            borderWidth = 1.dp
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.SmartToy,
                        contentDescription = null,
                        tint = if (isPollingRunning) OrcaTokens.MintNeon else OrcaTokens.CyanNeon,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (botInfo != null) {
                            "@${botInfo.username} • ${if (isPollingRunning) (if (isPersian) "در حال دریافت خودکار دستورات" else "Live Polling Active") else (if (isPersian) "تایید شده" else "Verified")}"
                        } else {
                            if (isPersian) "اتصال اتوماتیک به ربات تلگرام" else "Telegram Bot Automation"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = if (isPollingRunning) OrcaTokens.MintNeon else OrcaTokens.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = if (isPersian) {
                        "توکن ربات (@BotFather) و آیدی عددی تلگرام ادمین را وارد کنید. وقتی Polling روشن باشد، ربات با دکمه‌های شیشه‌ای و ایموجی‌دار امکان افزودن، ویرایش، حذف و مشاهده مشخصات کامل پنل‌ها، ساخت/مدیریت کاربر و پاکسازی سرورهای اکانت ابر را مستقیماً در تلگرام فراهم می‌کند. (تا زمان خالی بودن آیدی ادمین، برای امنیت فقط /myid فعال است)"
                    } else {
                        "Enter your BotFather token and Admin Chat IDs. Live polling enables Glass emoji inline keyboards to add, edit, delete & inspect VPN panels, provision users, and wipe cloud accounts directly from Telegram."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = OrcaTokens.TextSecondary
                )
            }
        }

        OutlinedTextField(
            value = botToken,
            onValueChange = { botToken = it },
            singleLine = true,
            label = { Text(if (isPersian) "توکن ربات تلگرام (Bot Token)" else "Telegram Bot Token") },
            modifier = Modifier.fillMaxWidth().testTag("tg_bot_token_input")
        )

        OutlinedTextField(
            value = chatIds,
            onValueChange = { chatIds = it },
            singleLine = true,
            label = { Text(if (isPersian) "آیدی عددی ادمین‌ها (جدا با کاما)" else "Admin Chat IDs (comma-separated)") },
            supportingText = {
                Text(
                    text = if (isPersian) {
                        "نکته: برای دریافت شناسه عددی خود، پس از وارد کردن توکن به ربات دستور /myid بفرستید."
                    } else {
                        "Tip: Send /myid to your bot after saving the token to discover your numeric Chat ID."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = OrcaTokens.TextTertiary
                )
            },
            modifier = Modifier.fillMaxWidth().testTag("tg_chat_ids_input")
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isPersian) "اجرای خودکار ربات داخل برنامه (Polling)" else "Live Auto-Polling Inside App",
                    style = MaterialTheme.typography.bodyMedium,
                    color = OrcaTokens.TextPrimary
                )
                Text(
                    text = if (isPersian) "پاسخ اتوماتیک به دستورات تلگرام" else "Respond to commands automatically",
                    style = MaterialTheme.typography.labelSmall,
                    color = OrcaTokens.TextTertiary
                )
            }
            Switch(checked = pollingEnabled, onCheckedChange = { pollingEnabled = it })
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isPersian) "ارسال خودکار مشخصات ساخت کاربر به تلگرام" else "Auto-Notify on User Provision",
                    style = MaterialTheme.typography.bodyMedium,
                    color = OrcaTokens.TextPrimary
                )
            }
            Switch(checked = notifyOnProvision, onCheckedChange = { notifyOnProvision = it })
        }

        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { onSaveAndTest(botToken, chatIds, pollingEnabled, notifyOnProvision) },
                enabled = !isBusy,
                modifier = Modifier.weight(1f).height(48.dp).testTag("tg_save_test_btn"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = OrcaTokens.VioletNeon)
            ) {
                Text(if (isPersian) "ذخیره و تست ربات" else "Save & Test", color = Color.White, fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = onSendPanelsReport,
                enabled = !isBusy && botToken.isNotBlank(),
                modifier = Modifier.weight(1f).height(48.dp).testTag("tg_send_report_btn"),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, tint = OrcaTokens.CyanNeon, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (isPersian) "ارسال گزارش پنل‌ها" else "Send Report", color = OrcaTokens.CyanNeon, fontSize = 12.sp)
            }
        }

        GlassSurface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            tint = OrcaTokens.GlassFill,
            borderWidth = 1.dp
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isPersian) "لیست دستورات ربات (برای BotFather /setcommands)" else "Supported Bot Commands",
                        style = MaterialTheme.typography.labelMedium,
                        color = OrcaTokens.CyanNeon,
                        fontWeight = FontWeight.Bold
                    )
                    OutlinedButton(
                        onClick = {
                            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cb.setPrimaryClip(ClipData.newPlainText("Bot Commands", TelegramBotManager.buildWebhookCommandsSpec()))
                            Toast.makeText(context, "دستورات ربات کپی شد", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.height(40.dp)
                    ) {
                        Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (isPersian) "کپی" else "Copy", fontSize = 11.sp)
                    }
                }
                Text(
                    text = TelegramBotManager.buildWebhookCommandsSpec(),
                    style = MaterialTheme.typography.labelSmall,
                    color = OrcaTokens.TextSecondary
                )
            }
        }

        if (logs.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black.copy(alpha = 0.35f))
                    .padding(10.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = if (isPersian) "گزارش زنده ربات:" else "Live Bot Logs:",
                        style = MaterialTheme.typography.labelSmall,
                        color = OrcaTokens.MintNeon,
                        fontWeight = FontWeight.Bold
                    )
                    logs.take(8).forEach { log ->
                        Text(
                            text = "[${log.direction}] ${log.summary}",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (log.isError) OrcaTokens.RoseNeon else OrcaTokens.TextSecondary
                        )
                    }
                }
            }
        }
    }
}
