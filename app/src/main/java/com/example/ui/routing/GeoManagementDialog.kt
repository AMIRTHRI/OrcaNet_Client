package com.example.ui.routing

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.core.config.ConfigBuilder
import com.example.core.xray.GeoAssetManager
import com.example.core.xray.GeoMirrorSource
import com.example.data.preferences.OrcaPreferences
import com.example.ui.components.DialogSurface
import com.example.ui.components.GlassSurface
import com.example.ui.theme.OrcaTokens
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun resolveInitialGeoMirror(sourceKey: String): GeoMirrorSource {
    return when (sourceKey.uppercase()) {
        "IRAN_RULES" -> GeoMirrorSource.IRAN_RULES
        "GLOBAL_RULES" -> GeoMirrorSource.GLOBAL_RULES
        "CUSTOM" -> GeoMirrorSource.CUSTOM
        else -> GeoMirrorSource.IRAN_RULES
    }
}

private fun mirrorDisplayTitle(source: GeoMirrorSource, isPersian: Boolean): String {
    if (!isPersian) return source.title
    return when (source) {
        GeoMirrorSource.BUNDLED -> "فایل‌های آفلاین داخلی برنامه"
        GeoMirrorSource.IRAN_RULES -> "قوانین ایران (Chocolate4U + jsDelivr)"
        GeoMirrorSource.GLOBAL_RULES -> "دیتابیس جهانی (Loyalsoldier + jsDelivr)"
        GeoMirrorSource.CUSTOM -> "آدرس سفارشی (Custom URL)"
    }
}

@Composable
fun GeoManagementDialog(
    preferences: OrcaPreferences? = null,
    initialSource: String = "bundled",
    initialCustomIpUrl: String = "",
    initialCustomSiteUrl: String = "",
    isPersian: Boolean = false,
    onGeoUpdated: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var fileStatuses by remember { mutableStateOf(GeoAssetManager.getAssetFileStatuses(context)) }
    var selectedMirror by remember { mutableStateOf(resolveInitialGeoMirror(initialSource)) }
    var customGeoIpUrl by remember { mutableStateOf(initialCustomIpUrl) }
    var customGeoSiteUrl by remember { mutableStateOf(initialCustomSiteUrl) }
    var isExpandedMirrorMenu by remember { mutableStateOf(false) }
    var isUpdating by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var isSuccessMessage by remember { mutableStateOf(true) }

    var testRuleInput by remember { mutableStateOf("geosite:category-ir") }
    var testRuleResult by remember { mutableStateOf<String?>(null) }

    val dateFormat = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US) }

    Dialog(onDismissRequest = onDismiss) {
        DialogSurface(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 690.dp)
                .testTag("geo_management_dialog"),
            shape = RoundedCornerShape(26.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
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
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(OrcaTokens.MintNeon.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Security,
                                contentDescription = null,
                                tint = OrcaTokens.MintNeon
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Text(
                                text = if (isPersian) "مدیریت GeoIP و GeoSite" else "GeoIP & GeoSite Manager",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = OrcaTokens.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (isPersian) "پایگاه داده مسیریابی و میرورهای خودکار" else "Routing Database & Mirror Hub",
                                style = MaterialTheme.typography.bodySmall,
                                color = OrcaTokens.TextSecondary
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { fileStatuses = GeoAssetManager.getAssetFileStatuses(context) },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("geo_refresh_status_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = if (isPersian) "بروزرسانی وضعیت" else "Refresh status",
                                tint = OrcaTokens.CyanNeon
                            )
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("geo_close_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = if (isPersian) "بستن" else "Close",
                                tint = OrcaTokens.TextSecondary
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(fileStatuses, key = { it.fileName }) { status ->
                        val accent = if (status.isHealthy) OrcaTokens.MintNeon else OrcaTokens.RoseNeon
                        GlassSurface(
                            shape = RoundedCornerShape(16.dp),
                            tint = OrcaTokens.GlassFill,
                            borderBrush = Brush.horizontalGradient(
                                listOf(accent.copy(alpha = 0.5f), Color.White.copy(alpha = 0.1f))
                            ),
                            borderWidth = 1.dp
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = status.fileName,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = OrcaTokens.TextPrimary
                                    )
                                    val sizeKb = status.fileSize / 1024
                                    val modStr = if (status.lastModifiedMs > 0L) {
                                        dateFormat.format(Date(status.lastModifiedMs))
                                    } else {
                                        if (isPersian) "ناموجود" else "Missing"
                                    }
                                    Text(
                                        text = if (isPersian) {
                                            "حجم: $sizeKb KB • وضعیت: ${if (status.isHealthy) "سالم" else "نیاز به دانلود"} • $modStr"
                                        } else {
                                            "Size: $sizeKb KB • ${if (status.isHealthy) "Healthy" else "Needs Update"} • $modStr"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (status.isHealthy) OrcaTokens.TextSecondary else OrcaTokens.RoseNeon
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(30.dp)
                                        .clip(CircleShape)
                                        .background(accent.copy(alpha = 0.18f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (status.isHealthy) Icons.Default.CheckCircle else Icons.Default.Warning,
                                        contentDescription = if (status.isHealthy) "Healthy" else "Warning",
                                        tint = accent,
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                        }
                    }

                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp)
                        ) {
                            Text(
                                text = if (isPersian) "انتخاب منبع دانلود (با میرور پشتیبان CDN)" else "Select Download Mirror (with jsDelivr Fallback)",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = OrcaTokens.TextPrimary
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(OrcaTokens.GlassFillElevated)
                                    .border(1.dp, OrcaTokens.CyanNeon.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                                    .clickable { isExpandedMirrorMenu = true }
                                    .padding(horizontal = 14.dp, vertical = 12.dp)
                                    .testTag("geo_mirror_selector")
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = mirrorDisplayTitle(selectedMirror, isPersian),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = OrcaTokens.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Icon(
                                        imageVector = Icons.Default.CloudDownload,
                                        contentDescription = null,
                                        tint = OrcaTokens.CyanNeon
                                    )
                                }
                                DropdownMenu(
                                    expanded = isExpandedMirrorMenu,
                                    onDismissRequest = { isExpandedMirrorMenu = false }
                                ) {
                                    GeoMirrorSource.values().forEach { mirror ->
                                        DropdownMenuItem(
                                            text = { Text(mirrorDisplayTitle(mirror, isPersian)) },
                                            onClick = {
                                                selectedMirror = mirror
                                                isExpandedMirrorMenu = false
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (selectedMirror == GeoMirrorSource.CUSTOM) {
                        item {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedTextField(
                                    value = customGeoIpUrl,
                                    onValueChange = { customGeoIpUrl = it },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("geo_custom_ip_url_input"),
                                    singleLine = true,
                                    label = { Text(if (isPersian) "لینک مستقیم geoip.dat" else "Direct geoip.dat URL") },
                                    placeholder = { Text("https://.../geoip.dat", color = OrcaTokens.TextTertiary) },
                                    shape = RoundedCornerShape(14.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = OrcaTokens.CyanNeon,
                                        unfocusedBorderColor = Color.White.copy(alpha = 0.18f),
                                        focusedTextColor = OrcaTokens.TextPrimary,
                                        unfocusedTextColor = OrcaTokens.TextPrimary
                                    )
                                )
                                OutlinedTextField(
                                    value = customGeoSiteUrl,
                                    onValueChange = { customGeoSiteUrl = it },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("geo_custom_site_url_input"),
                                    singleLine = true,
                                    label = { Text(if (isPersian) "لینک مستقیم geosite.dat" else "Direct geosite.dat URL") },
                                    placeholder = { Text("https://.../geosite.dat", color = OrcaTokens.TextTertiary) },
                                    shape = RoundedCornerShape(14.dp),
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = OrcaTokens.CyanNeon,
                                        unfocusedBorderColor = Color.White.copy(alpha = 0.18f),
                                        focusedTextColor = OrcaTokens.TextPrimary,
                                        unfocusedTextColor = OrcaTokens.TextPrimary
                                    )
                                )
                            }
                        }
                    }

                    if (statusMessage != null) {
                        item {
                            val accent = if (isSuccessMessage) OrcaTokens.MintNeon else OrcaTokens.RoseNeon
                            GlassSurface(
                                shape = RoundedCornerShape(14.dp),
                                tint = accent.copy(alpha = 0.16f),
                                borderBrush = Brush.horizontalGradient(
                                    listOf(accent.copy(alpha = 0.6f), accent.copy(alpha = 0.2f))
                                ),
                                borderWidth = 1.dp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("geo_status_banner")
                            ) {
                                Text(
                                    text = statusMessage!!,
                                    modifier = Modifier.padding(12.dp),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = accent
                                )
                            }
                        }
                    }

                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp)
                        ) {
                            Text(
                                text = if (isPersian) "بررسی سینتکس قوانین Geo / دامنه" else "Rule Token Validator",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = OrcaTokens.TextPrimary
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = testRuleInput,
                                    onValueChange = { testRuleInput = it },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("geo_rule_test_input"),
                                    singleLine = true,
                                    placeholder = { Text("geosite:category-ir / 192.168.1.0/24", color = OrcaTokens.TextTertiary, fontSize = 12.sp) },
                                    shape = RoundedCornerShape(14.dp),
                                    textStyle = MaterialTheme.typography.bodySmall,
                                    colors = OutlinedTextFieldDefaults.colors(
                                        focusedBorderColor = OrcaTokens.VioletElectric,
                                        unfocusedBorderColor = Color.White.copy(alpha = 0.18f),
                                        focusedTextColor = OrcaTokens.TextPrimary,
                                        unfocusedTextColor = OrcaTokens.TextPrimary
                                    )
                                )
                                Button(
                                    onClick = {
                                        val (domains, ips) = ConfigBuilder.classifyCustomRuleTokens(setOf(testRuleInput))
                                        testRuleResult = when {
                                            domains.isNotEmpty() ->
                                                if (isPersian) "دامنه معتبر: ${domains.first()}" else "Valid Domain Rule: ${domains.first()}"
                                            ips.isNotEmpty() ->
                                                if (isPersian) "آی‌پی / رنج معتبر: ${ips.first()}" else "Valid IP/CIDR Rule: ${ips.first()}"
                                            else ->
                                                if (isPersian) "فرمت قانون نامعتبر است" else "Invalid rule token syntax"
                                        }
                                    },
                                    modifier = Modifier
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("geo_rule_test_btn"),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = OrcaTokens.VioletNeon)
                                ) {
                                    Text(if (isPersian) "بررسی" else "Test", color = Color.White, fontSize = 12.sp)
                                }
                            }
                            if (testRuleResult != null) {
                                Text(
                                    text = testRuleResult!!,
                                    modifier = Modifier.padding(top = 6.dp),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = OrcaTokens.CyanNeon,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            scope.launch {
                                isUpdating = true
                                statusMessage = if (isPersian) "در حال بازیابی فایل‌های آفلاین…" else "Restoring bundled assets…"
                                val res = GeoAssetManager.restoreBundledAssets(context)
                                if (res.isSuccess) {
                                    preferences?.setGeoAssetSettings("BUNDLED", "", "")
                                    onGeoUpdated()
                                }
                                fileStatuses = GeoAssetManager.getAssetFileStatuses(context)
                                isUpdating = false
                                isSuccessMessage = res.isSuccess
                                statusMessage = res.message
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("geo_restore_bundled_btn"),
                        shape = RoundedCornerShape(14.dp),
                        enabled = !isUpdating
                    ) {
                        Text(
                            text = if (isPersian) "بازیابی پیش‌فرض" else "Restore Bundled",
                            color = OrcaTokens.TextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Button(
                        onClick = {
                            scope.launch {
                                isUpdating = true
                                statusMessage = if (isPersian) "در حال دانلود از میرور انتخابی…" else "Downloading from ${selectedMirror.title}…"
                                val res = GeoAssetManager.updateGeoAssets(
                                    context = context,
                                    source = selectedMirror,
                                    customGeoIpUrl = customGeoIpUrl,
                                    customGeoSiteUrl = customGeoSiteUrl
                                )
                                if (res.isSuccess) {
                                    preferences?.setGeoAssetSettings(
                                        source = selectedMirror.name,
                                        ipUrl = customGeoIpUrl,
                                        siteUrl = customGeoSiteUrl
                                    )
                                    onGeoUpdated()
                                }
                                fileStatuses = GeoAssetManager.getAssetFileStatuses(context)
                                isUpdating = false
                                isSuccessMessage = res.isSuccess
                                statusMessage = res.message
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("geo_update_now_btn"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = OrcaTokens.CyanNeon),
                        enabled = !isUpdating
                    ) {
                        if (isUpdating) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = OrcaTokens.BgVoid,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Text(
                                text = if (isPersian) "آپدیت اکنون" else "Update Now",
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
