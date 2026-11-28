package com.example.ui.servers

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.ui.window.Dialog
import com.example.core.config.ConfigBuilder
import com.example.core.engine.CoreManager
import com.example.data.preferences.OrcaAppSettings
import com.example.model.Profile
import com.example.model.ProtocolType
import com.example.model.SecurityType
import com.example.model.TransportType
import com.example.ui.components.GlassSurface
import com.example.ui.theme.OrcaTokens
import com.example.util.CountryDetector
import java.util.UUID

@Composable
fun ServerEditorDialog(
    initialProfile: Profile? = null,
    onDismiss: () -> Unit,
    onSave: (Profile) -> Unit
) {
    var isRawJsonTab by remember { mutableStateOf(false) }

    // Form Fields
    var name by remember { mutableStateOf(initialProfile?.name ?: "New Server") }
    var address by remember { mutableStateOf(initialProfile?.serverAddress ?: "") }
    var port by remember { mutableStateOf(initialProfile?.serverPort?.toString() ?: "443") }
    var protocol by remember { mutableStateOf(initialProfile?.protocol ?: ProtocolType.VLESS) }
    var transport by remember { mutableStateOf(initialProfile?.transport ?: TransportType.TCP) }
    var security by remember { mutableStateOf(initialProfile?.security ?: SecurityType.REALITY) }

    var uuid by remember { mutableStateOf(initialProfile?.uuid ?: UUID.randomUUID().toString()) }
    var password by remember { mutableStateOf(initialProfile?.password ?: "") }
    var cipher by remember { mutableStateOf(initialProfile?.cipherMethod ?: "2022-blake3-aes-128-gcm") }

    var sni by remember { mutableStateOf(initialProfile?.sni ?: "") }
    var flow by remember { mutableStateOf(initialProfile?.flow ?: "xtls-rprx-vision") }
    var publicKey by remember { mutableStateOf(initialProfile?.publicKey ?: "") }
    var shortId by remember { mutableStateOf(initialProfile?.shortId ?: "") }
    var spiderX by remember { mutableStateOf(initialProfile?.spiderX ?: "") }
    var path by remember { mutableStateOf(initialProfile?.path ?: "") }
    var hostHeader by remember { mutableStateOf(initialProfile?.host ?: "") }
    var serviceName by remember { mutableStateOf(initialProfile?.serviceName ?: "") }
    var allowInsecure by remember { mutableStateOf(initialProfile?.allowInsecure ?: false) }

    // Raw JSON State
    var rawJsonText by remember {
        val dummyProfile = initialProfile ?: Profile(
            id = UUID.randomUUID().toString(),
            name = name,
            serverAddress = address.ifEmpty { "example.com" },
            serverPort = port.toIntOrNull() ?: 443,
            protocol = protocol,
            transport = transport,
            security = security,
            uuid = uuid,
            publicKey = publicKey
        )
        mutableStateOf(ConfigBuilder.buildXrayConfig(dummyProfile, OrcaAppSettings()))
    }

    val context = LocalContext.current

    Dialog(onDismissRequest = onDismiss) {
        GlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.9f)
                .padding(8.dp),
            shape = RoundedCornerShape(26.dp),
            tint = OrcaTokens.GlassFillElevated,
            borderBrush = OrcaTokens.GlassStrokeGradient,
            borderWidth = 1.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp)
            ) {
                // Header
                Text(
                    text = if (initialProfile == null) "Add Server" else "Edit Server",
                    style = MaterialTheme.typography.headlineMedium,
                    color = OrcaTokens.TextPrimary,
                    fontWeight = FontWeight.Bold
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Tab Switcher: Form vs Raw JSON
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GlassSurface(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { isRawJsonTab = false },
                        shape = RoundedCornerShape(12.dp),
                        tint = if (!isRawJsonTab) OrcaTokens.GlassFillElevated else OrcaTokens.GlassFill,
                        borderWidth = if (!isRawJsonTab) 1.5.dp else 1.dp
                    ) {
                        Text(
                            text = "Form Editor",
                            modifier = Modifier
                                .padding(8.dp)
                                .align(Alignment.Center),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (!isRawJsonTab) OrcaTokens.VioletElectric else OrcaTokens.TextSecondary,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    GlassSurface(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                val currentP = buildCurrentProfile(
                                    initialProfile, name, address, port, protocol, transport,
                                    security, uuid, password, cipher, sni, flow, publicKey,
                                    shortId, spiderX, path, hostHeader, serviceName, allowInsecure
                                )
                                rawJsonText = ConfigBuilder.buildXrayConfig(currentP, OrcaAppSettings())
                                isRawJsonTab = true
                            },
                        shape = RoundedCornerShape(12.dp),
                        tint = if (isRawJsonTab) OrcaTokens.GlassFillElevated else OrcaTokens.GlassFill,
                        borderWidth = if (isRawJsonTab) 1.5.dp else 1.dp
                    ) {
                        Text(
                            text = "Raw JSON",
                            modifier = Modifier
                                .padding(8.dp)
                                .align(Alignment.Center),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isRawJsonTab) OrcaTokens.CyanNeon else OrcaTokens.TextSecondary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Scrollable Content
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (!isRawJsonTab) {
                        EditorTextField(label = "Server Name / Remark", value = name, onValueChange = { name = it })

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(modifier = Modifier.weight(2f)) {
                                EditorTextField(label = "Address / IP / Domain", value = address, onValueChange = { address = it })
                            }
                            Box(modifier = Modifier.weight(1f)) {
                                EditorTextField(label = "Port", value = port, onValueChange = { port = it })
                            }
                        }

                        // Protocol selector
                        Text("Protocol", style = MaterialTheme.typography.labelMedium, color = OrcaTokens.VioletElectric)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(ProtocolType.VLESS, ProtocolType.VMESS, ProtocolType.TROJAN, ProtocolType.SHADOWSOCKS).forEach { proto ->
                                ProtocolChip(
                                    label = proto.name,
                                    selected = protocol == proto,
                                    onClick = { protocol = proto }
                                )
                            }
                        }

                        // Credentials
                        if (protocol == ProtocolType.VLESS || protocol == ProtocolType.VMESS) {
                            EditorTextField(label = "User UUID", value = uuid, onValueChange = { uuid = it })
                        }
                        if (protocol == ProtocolType.TROJAN || protocol == ProtocolType.SHADOWSOCKS) {
                            EditorTextField(label = "Password", value = password, onValueChange = { password = it })
                        }
                        if (protocol == ProtocolType.SHADOWSOCKS) {
                            EditorTextField(label = "Cipher Method", value = cipher, onValueChange = { cipher = it })
                        }

                        // Transport
                        Text("Transport Network", style = MaterialTheme.typography.labelMedium, color = OrcaTokens.VioletElectric)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(TransportType.TCP, TransportType.WS, TransportType.GRPC, TransportType.HTTP_UPGRADE).forEach { trans ->
                                ProtocolChip(
                                    label = trans.name,
                                    selected = transport == trans,
                                    onClick = { transport = trans }
                                )
                            }
                        }

                        if (transport == TransportType.WS || transport == TransportType.HTTP_UPGRADE) {
                            EditorTextField(label = "Path", value = path, onValueChange = { path = it })
                            EditorTextField(label = "Host Header", value = hostHeader, onValueChange = { hostHeader = it })
                        }
                        if (transport == TransportType.GRPC) {
                            EditorTextField(label = "gRPC Service Name", value = serviceName, onValueChange = { serviceName = it })
                        }

                        // Security
                        Text("Security Layer", style = MaterialTheme.typography.labelMedium, color = OrcaTokens.VioletElectric)
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(SecurityType.REALITY, SecurityType.TLS, SecurityType.NONE).forEach { sec ->
                                ProtocolChip(
                                    label = sec.name,
                                    selected = security == sec,
                                    onClick = { security = sec }
                                )
                            }
                        }

                        EditorTextField(label = "SNI / ServerName", value = sni, onValueChange = { sni = it })

                        if (security == SecurityType.REALITY) {
                            EditorTextField(label = "REALITY Public Key (pbk)", value = publicKey, onValueChange = { publicKey = it })
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(modifier = Modifier.weight(1f)) {
                                    EditorTextField(label = "Short ID (sid)", value = shortId, onValueChange = { shortId = it })
                                }
                                Box(modifier = Modifier.weight(1f)) {
                                    EditorTextField(label = "SpiderX (spx)", value = spiderX, onValueChange = { spiderX = it })
                                }
                            }
                            EditorTextField(label = "Flow", value = flow, onValueChange = { flow = it })
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text("Allow Insecure Certificates", style = MaterialTheme.typography.bodyMedium, color = OrcaTokens.TextPrimary)
                                Text("Skip TLS certificate chain verification", style = MaterialTheme.typography.bodySmall, color = OrcaTokens.TextTertiary)
                            }
                            Switch(
                                checked = allowInsecure,
                                onCheckedChange = { allowInsecure = it },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = OrcaTokens.VioletNeon
                                )
                            )
                        }
                    } else {
                        // Raw JSON syntax view
                        Text(
                            text = "Direct Xray core configuration syntax. Validated before saving.",
                            style = MaterialTheme.typography.bodySmall,
                            color = OrcaTokens.TextSecondary
                        )
                        OutlinedTextField(
                            value = rawJsonText,
                            onValueChange = { rawJsonText = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(380.dp),
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = OrcaTokens.CyanNeon,
                                unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                                focusedTextColor = OrcaTokens.CyanNeon,
                                unfocusedTextColor = OrcaTokens.TextPrimary
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Bottom Action Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = OrcaTokens.TextSecondary)
                    }

                    Button(
                        onClick = {
                            if (address.isBlank() && !isRawJsonTab) {
                                Toast.makeText(context, "Server address is required", Toast.LENGTH_SHORT).show()
                                return@Button
                            }

                            if (isRawJsonTab) {
                                val validation = CoreManager.testConfig(rawJsonText)
                                if (validation.isFailure) {
                                    Toast.makeText(context, "Invalid JSON: ${validation.exceptionOrNull()?.message}", Toast.LENGTH_SHORT).show()
                                    return@Button
                                }
                                val parsedJsonProfile = com.example.data.parser.ShareLinkParser
                                    .parseXrayJsonConfig(rawJsonText)
                                    .firstOrNull()
                                if (parsedJsonProfile == null) {
                                    Toast.makeText(context, "Could not extract proxy outbound from JSON", Toast.LENGTH_SHORT).show()
                                    return@Button
                                }
                                val finalJsonProfile = parsedJsonProfile.copy(
                                    id = initialProfile?.id ?: parsedJsonProfile.id,
                                    name = if (parsedJsonProfile.name == "proxy" && name.isNotBlank()) name.trim() else parsedJsonProfile.name,
                                    subscriptionId = initialProfile?.subscriptionId,
                                    isFavorite = initialProfile?.isFavorite ?: false,
                                    pingMs = initialProfile?.pingMs ?: -1,
                                    realDelayMs = initialProfile?.realDelayMs ?: -1,
                                    countryCode = CountryDetector.detectFlagAndCode(
                                        parsedJsonProfile.name,
                                        parsedJsonProfile.serverAddress
                                    ).second
                                )
                                onSave(finalJsonProfile)
                                onDismiss()
                                return@Button
                            }

                            val flagAndCode = CountryDetector.detectFlagAndCode(name, address)
                            val finalProfile = buildCurrentProfile(
                                initialProfile, name, address, port, protocol, transport,
                                security, uuid, password, cipher, sni, flow, publicKey,
                                shortId, spiderX, path, hostHeader, serviceName, allowInsecure
                            ).copy(countryCode = flagAndCode.second)

                            onSave(finalProfile)
                            onDismiss()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = OrcaTokens.VioletNeon),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("Save Server", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun ProtocolChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    GlassSurface(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        tint = if (selected) OrcaTokens.GlassFillElevated else OrcaTokens.GlassFill,
        borderWidth = if (selected) 1.5.dp else 0.5.dp
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) OrcaTokens.CyanNeon else OrcaTokens.TextSecondary,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
        )
    }
}

@Composable
private fun EditorTextField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label, color = OrcaTokens.TextSecondary) },
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = OrcaTokens.VioletElectric,
            unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
            focusedTextColor = OrcaTokens.TextPrimary,
            unfocusedTextColor = OrcaTokens.TextPrimary
        ),
        singleLine = true
    )
}

private fun buildCurrentProfile(
    existing: Profile?,
    name: String,
    address: String,
    port: String,
    protocol: ProtocolType,
    transport: TransportType,
    security: SecurityType,
    uuid: String,
    password: String,
    cipher: String,
    sni: String,
    flow: String,
    publicKey: String,
    shortId: String,
    spiderX: String,
    path: String,
    hostHeader: String,
    serviceName: String,
    allowInsecure: Boolean
): Profile {
    val effectiveFlow = if (
        protocol == ProtocolType.VLESS &&
        transport == TransportType.TCP &&
        (security == SecurityType.REALITY || security == SecurityType.TLS || security == SecurityType.XTLS)
    ) {
        flow.trim()
    } else {
        ""
    }
    return Profile(
        id = existing?.id ?: UUID.randomUUID().toString(),
        name = name.trim(),
        serverAddress = address.trim(),
        serverPort = port.toIntOrNull()?.coerceIn(1, 65535) ?: 443,
        protocol = protocol,
        transport = transport,
        security = security,
        uuid = uuid.trim(),
        password = password,
        cipherMethod = cipher.trim(),
        sni = sni.trim(),
        flow = effectiveFlow,
        publicKey = publicKey.trim(),
        shortId = shortId.trim(),
        spiderX = spiderX.trim(),
        path = path.trim(),
        host = hostHeader.trim(),
        serviceName = serviceName.trim(),
        allowInsecure = allowInsecure,
        subscriptionId = existing?.subscriptionId,
        isFavorite = existing?.isFavorite ?: false,
        pingMs = existing?.pingMs ?: -1,
        realDelayMs = existing?.realDelayMs ?: -1,
        countryCode = existing?.countryCode ?: ""
    )
}
