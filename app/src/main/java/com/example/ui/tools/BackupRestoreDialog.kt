package com.example.ui.tools

import android.content.ClipData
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.example.data.local.ProxyServer
import com.example.data.parser.ShareLinkParser
import com.example.data.repository.ProfileRepository
import com.example.data.repository.ProxyServerRepository
import com.example.model.Profile
import com.example.model.ProtocolType
import com.example.ui.components.GlassSurface
import com.example.ui.theme.OrcaTokens
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

internal fun buildBackupJson(profiles: List<Profile>, proxyServers: List<ProxyServer>): String {
    val root = JSONObject()
    root.put("version", 2)
    root.put("app", "OrcaNet")

    val proxiesArr = JSONArray()
    proxyServers.forEach { p ->
        proxiesArr.put(JSONObject().apply {
            put("name", p.name)
            put("host", p.host)
            put("port", p.port)
            put("protocol", p.protocol)
            put("auth", p.authEnabled)
            if (p.authEnabled) {
                put("username", p.username)
                put("password", p.password)
            }
            if (p.notes.isNotBlank()) put("notes", p.notes)
        })
    }
    root.put("proxies", proxiesArr)

    val profilesArr = JSONArray()
    profiles.forEach { prof ->
        val shareLink = when {
            prof.rawShareLink.isNotBlank() -> prof.rawShareLink
            prof.protocol == ProtocolType.VLESS -> ShareLinkParser.generateVless(prof)
            prof.protocol == ProtocolType.VMESS -> ShareLinkParser.generateVmess(prof)
            prof.protocol == ProtocolType.TROJAN -> ShareLinkParser.generateTrojan(prof)
            prof.protocol == ProtocolType.SHADOWSOCKS -> ShareLinkParser.generateShadowsocks(prof)
            else -> ""
        }
        profilesArr.put(JSONObject().apply {
            put("name", prof.name)
            put("protocol", prof.protocol.name)
            put("server", prof.serverAddress)
            put("port", prof.serverPort)
            if (shareLink.isNotBlank()) put("shareLink", shareLink)
        })
    }
    root.put("profiles", profilesArr)
    return root.toString(2)
}

internal suspend fun restoreFromBackupText(
    rawInput: String,
    profileRepository: ProfileRepository,
    proxyServerRepository: ProxyServerRepository
): Int {
    val trimmed = rawInput.trim()
    if (trimmed.isEmpty()) return 0

    var restoredCount = 0
    if (trimmed.startsWith("{")) {
        val root = runCatching { JSONObject(trimmed) }.getOrNull()
        if (root != null && (root.has("profiles") || root.has("proxies"))) {
            val profilesArr = root.optJSONArray("profiles")
            if (profilesArr != null) {
                val links = buildList {
                    for (i in 0 until profilesArr.length()) {
                        val obj = profilesArr.optJSONObject(i) ?: continue
                        val link = obj.optString("shareLink", "").trim()
                        if (link.isNotBlank()) add(link)
                    }
                }
                if (links.isNotEmpty()) {
                    restoredCount += profileRepository.importFromText(links.joinToString("\n"))
                }
            }

            val proxiesArr = root.optJSONArray("proxies")
            if (proxiesArr != null) {
                val toInsert = buildList {
                    for (i in 0 until proxiesArr.length()) {
                        val obj = proxiesArr.optJSONObject(i) ?: continue
                        val host = obj.optString("host", "").trim()
                        val port = obj.optInt("port", 0)
                        if (host.isNotBlank() && port in 1..65535) {
                            add(
                                ProxyServer(
                                    name = obj.optString("name", host).ifBlank { host },
                                    host = host,
                                    port = port,
                                    protocol = obj.optString("protocol", "HTTP").ifBlank { "HTTP" },
                                    authEnabled = obj.optBoolean("auth", false),
                                    username = obj.optString("username", ""),
                                    password = obj.optString("password", ""),
                                    notes = obj.optString("notes", "")
                                )
                            )
                        }
                    }
                }
                if (toInsert.isNotEmpty()) {
                    proxyServerRepository.insertProxyServers(toInsert)
                    restoredCount += toInsert.size
                }
            }
            if (restoredCount > 0) return restoredCount
        }
    }

    return profileRepository.importFromText(trimmed)
}

@Composable
fun BackupRestoreDialog(
    profiles: List<Profile>,
    proxyServers: List<ProxyServer>,
    profileRepository: ProfileRepository,
    proxyServerRepository: ProxyServerRepository,
    onDismiss: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Export, 1 = Restore
    var restoreInput by remember { mutableStateOf("") }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val exportJson = remember(profiles, proxyServers) {
        buildBackupJson(profiles, proxyServers)
    }

    Dialog(onDismissRequest = onDismiss) {
        GlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .testTag("backup_restore_dialog"),
            shape = RoundedCornerShape(26.dp),
            tint = OrcaTokens.GlassFillElevated,
            borderBrush = OrcaTokens.GlassStrokeGradient,
            borderWidth = 1.2.dp
        ) {
            Column(modifier = Modifier.padding(22.dp)) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.backup_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = OrcaTokens.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("close_backup_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = OrcaTokens.TextSecondary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Subtabs
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.06f))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selectedTab == 0) OrcaTokens.VioletElectric.copy(alpha = 0.35f) else Color.Transparent)
                            .clickable { selectedTab = 0 }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Export (${profiles.size + proxyServers.size})",
                            fontSize = 12.sp,
                            fontWeight = if (selectedTab == 0) FontWeight.Bold else FontWeight.Medium,
                            color = if (selectedTab == 0) OrcaTokens.CyanNeon else Color.White.copy(alpha = 0.6f)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selectedTab == 1) OrcaTokens.VioletElectric.copy(alpha = 0.35f) else Color.Transparent)
                            .clickable { selectedTab = 1 }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Restore",
                            fontSize = 12.sp,
                            fontWeight = if (selectedTab == 1) FontWeight.Bold else FontWeight.Medium,
                            color = if (selectedTab == 1) Color.White else Color.White.copy(alpha = 0.6f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                if (selectedTab == 0) {
                    OutlinedTextField(
                        value = exportJson,
                        onValueChange = {},
                        readOnly = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = OrcaTokens.VioletElectric,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                            focusedTextColor = OrcaTokens.TextSecondary,
                            unfocusedTextColor = OrcaTokens.TextSecondary
                        )
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Button(
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                val clip = ClipData.newPlainText("Orca Backup", exportJson)
                                clipboard.setPrimaryClip(clip)
                                Toast.makeText(context, context.getString(R.string.backup_copied), Toast.LENGTH_SHORT).show()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = OrcaTokens.VioletNeon),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(imageVector = Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.backup_export))
                        }
                    }
                } else {
                    OutlinedTextField(
                        value = restoreInput,
                        onValueChange = { restoreInput = it },
                        placeholder = { Text("Paste JSON backup or proxy share links here…", color = OrcaTokens.TextTertiary) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = OrcaTokens.VioletElectric,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                            focusedTextColor = OrcaTokens.TextPrimary,
                            unfocusedTextColor = OrcaTokens.TextPrimary
                        )
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                val clipText = clipboard.primaryClip?.getItemAt(0)?.text?.toString() ?: ""
                                restoreInput = clipText
                            }
                        ) {
                            Text("Paste Clipboard", color = OrcaTokens.CyanNeon)
                        }

                        Button(
                            onClick = {
                                if (restoreInput.isNotBlank()) {
                                    scope.launch {
                                        val count = restoreFromBackupText(
                                            rawInput = restoreInput,
                                            profileRepository = profileRepository,
                                            proxyServerRepository = proxyServerRepository
                                        )
                                        if (count > 0) {
                                            Toast.makeText(context, "Restored $count server(s) successfully!", Toast.LENGTH_SHORT).show()
                                            onDismiss()
                                        } else {
                                            Toast.makeText(context, "No valid configs detected in input", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                            },
                            enabled = restoreInput.isNotBlank(),
                            colors = ButtonDefaults.buttonColors(containerColor = OrcaTokens.VioletNeon),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(imageVector = Icons.Default.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Restore Now")
                        }
                    }
                }
            }
        }
    }
}
