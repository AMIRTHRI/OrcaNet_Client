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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.data.local.ProxyServer
import com.example.ui.components.GlassSurface
import com.example.ui.theme.OrcaTokens
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket

private val SUPPORTED_PROTOCOLS = listOf(
    "HTTP", "HTTPS", "SOCKS5", "SOCKS4", "VLESS", "VMESS", "TROJAN", "SHADOWSOCKS"
)

@Composable
fun ProxyServerEditorDialog(
    initialProxy: ProxyServer? = null,
    onDismiss: () -> Unit,
    onSave: (ProxyServer) -> Unit
) {
    val isEditing = initialProxy != null
    var name by remember { mutableStateOf(initialProxy?.name ?: "Personal Proxy") }
    var host by remember { mutableStateOf(initialProxy?.host ?: "") }
    var portText by remember { mutableStateOf(initialProxy?.port?.toString() ?: "1080") }
    var selectedProtocol by remember { mutableStateOf(initialProxy?.protocol ?: "SOCKS5") }
    var authEnabled by remember { mutableStateOf(initialProxy?.authEnabled ?: false) }
    var username by remember { mutableStateOf(initialProxy?.username ?: "") }
    var password by remember { mutableStateOf(initialProxy?.password ?: "") }
    var passwordVisible by remember { mutableStateOf(false) }
    var notes by remember { mutableStateOf(initialProxy?.notes ?: "") }
    var isActive by remember { mutableStateOf(initialProxy?.isActive ?: false) }

    // Latency test state
    var isTestingConnection by remember { mutableStateOf(false) }
    var testResultLatency by remember { mutableStateOf<Int?>(initialProxy?.latencyMs?.takeIf { it > 0 }) }
    var testError by remember { mutableStateOf<String?>(null) }

    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    val portNumber = portText.toIntOrNull()
    val isPortValid = portNumber != null && portNumber in 1..65535
    val isHostValid = host.isNotBlank()
    val isFormValid = isHostValid && isPortValid && name.isNotBlank()

    fun runLiveSocketTest() {
        if (!isHostValid || !isPortValid) {
            Toast.makeText(context, "Enter a valid Host and Port (1-65535) first", Toast.LENGTH_SHORT).show()
            return
        }
        isTestingConnection = true
        testError = null
        testResultLatency = null

        scope.launch {
            val startTime = System.currentTimeMillis()
            val result = withContext(Dispatchers.IO) {
                try {
                    Socket().use { socket ->
                        val socketAddress = InetSocketAddress(host.trim(), portNumber!!)
                        socket.connect(socketAddress, 3000)
                        val elapsed = (System.currentTimeMillis() - startTime).toInt()
                        if (elapsed <= 0) 1 else elapsed
                    }
                } catch (e: Exception) {
                    -1
                }
            }
            isTestingConnection = false
            if (result > 0) {
                testResultLatency = result
                Toast.makeText(context, "Connection reachable! Latency: ${result}ms", Toast.LENGTH_SHORT).show()
            } else {
                testError = "Could not connect to $host:$portNumber"
                Toast.makeText(context, "Connection test failed", Toast.LENGTH_SHORT).show()
            }
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        GlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .padding(vertical = 12.dp),
            shape = RoundedCornerShape(26.dp),
            tint = OrcaTokens.GlassFillElevated,
            borderBrush = OrcaTokens.GlassStrokeGradient,
            borderWidth = 1.dp
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = if (isEditing) "Edit Proxy Server" else "New Proxy Server",
                            style = MaterialTheme.typography.titleLarge,
                            color = OrcaTokens.TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Persisted securely in Room database",
                            style = MaterialTheme.typography.bodySmall,
                            color = OrcaTokens.TextSecondary
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = OrcaTokens.TextSecondary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Profile Name
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Proxy Name") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("proxy_name_input"),
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = OrcaTokens.VioletElectric,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                        focusedTextColor = OrcaTokens.TextPrimary,
                        unfocusedTextColor = OrcaTokens.TextPrimary
                    )
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Protocol Selector Chips
                Text(
                    text = "Protocol",
                    style = MaterialTheme.typography.labelMedium,
                    color = OrcaTokens.TextSecondary
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SUPPORTED_PROTOCOLS.take(4).forEach { proto ->
                        ProtocolChip(
                            label = proto,
                            selected = selectedProtocol == proto,
                            onClick = { selectedProtocol = proto },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SUPPORTED_PROTOCOLS.drop(4).forEach { proto ->
                        ProtocolChip(
                            label = proto,
                            selected = selectedProtocol == proto,
                            onClick = { selectedProtocol = proto },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Host & Port Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = host,
                        onValueChange = { host = it },
                        label = { Text("Host / IP Address") },
                        placeholder = { Text("e.g. 192.168.1.1 or proxy.net", color = OrcaTokens.TextTertiary) },
                        singleLine = true,
                        isError = host.isBlank(),
                        modifier = Modifier
                            .weight(2f)
                            .testTag("proxy_host_input"),
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = OrcaTokens.VioletElectric,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                            focusedTextColor = OrcaTokens.TextPrimary,
                            unfocusedTextColor = OrcaTokens.TextPrimary
                        )
                    )

                    OutlinedTextField(
                        value = portText,
                        onValueChange = { portText = it.filter { ch -> ch.isDigit() }.take(5) },
                        label = { Text("Port") },
                        placeholder = { Text("1080", color = OrcaTokens.TextTertiary) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        isError = !isPortValid,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("proxy_port_input"),
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = OrcaTokens.VioletElectric,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                            focusedTextColor = OrcaTokens.TextPrimary,
                            unfocusedTextColor = OrcaTokens.TextPrimary
                        )
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Authentication Toggle Card
                GlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    tint = Color.White.copy(alpha = 0.05f),
                    borderWidth = 1.dp
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = null,
                                    tint = OrcaTokens.CyanNeon,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Requires Authentication",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = OrcaTokens.TextPrimary
                                )
                            }
                            Switch(
                                checked = authEnabled,
                                onCheckedChange = { authEnabled = it },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = OrcaTokens.CyanNeon,
                                    checkedTrackColor = OrcaTokens.VioletNeon
                                )
                            )
                        }

                        if (authEnabled) {
                            Spacer(modifier = Modifier.height(10.dp))
                            OutlinedTextField(
                                value = username,
                                onValueChange = { username = it },
                                label = { Text("Username") },
                                singleLine = true,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("proxy_username_input"),
                                shape = RoundedCornerShape(12.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = OrcaTokens.CyanNeon,
                                    unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                                    focusedTextColor = OrcaTokens.TextPrimary,
                                    unfocusedTextColor = OrcaTokens.TextPrimary
                                )
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedTextField(
                                value = password,
                                onValueChange = { password = it },
                                label = { Text("Password") },
                                singleLine = true,
                                visualTransformation = if (passwordVisible) VisualTransformation.None else PasswordVisualTransformation(),
                                trailingIcon = {
                                    IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                        Icon(
                                            imageVector = if (passwordVisible) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                            contentDescription = "Toggle password visibility",
                                            tint = OrcaTokens.TextSecondary
                                        )
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("proxy_password_input"),
                                shape = RoundedCornerShape(12.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = OrcaTokens.CyanNeon,
                                    unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                                    focusedTextColor = OrcaTokens.TextPrimary,
                                    unfocusedTextColor = OrcaTokens.TextPrimary
                                )
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Notes / Description
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes / Tags (Optional)") },
                    placeholder = { Text("e.g. Work VPN, bypass geoblock, Frankfurt node", color = OrcaTokens.TextTertiary) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = OrcaTokens.VioletElectric,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                        focusedTextColor = OrcaTokens.TextPrimary,
                        unfocusedTextColor = OrcaTokens.TextPrimary
                    )
                )

                Spacer(modifier = Modifier.height(12.dp))

                // Active status toggle
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.05f))
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Set as Active Proxy",
                            style = MaterialTheme.typography.titleSmall,
                            color = OrcaTokens.TextPrimary
                        )
                        Text(
                            text = "Route traffic through this server profile",
                            style = MaterialTheme.typography.bodySmall,
                            color = OrcaTokens.TextSecondary
                        )
                    }
                    Switch(
                        checked = isActive,
                        onCheckedChange = { isActive = it },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = OrcaTokens.MintNeon,
                            checkedTrackColor = OrcaTokens.VioletElectric
                        )
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Test Connection Button & Result
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TextButton(
                        onClick = { runLiveSocketTest() },
                        enabled = !isTestingConnection && isHostValid && isPortValid,
                        modifier = Modifier.testTag("test_proxy_button")
                    ) {
                        if (isTestingConnection) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = OrcaTokens.CyanNeon,
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Testing Reachability…", color = OrcaTokens.CyanNeon)
                        } else {
                            Icon(
                                imageVector = Icons.Default.NetworkCheck,
                                contentDescription = null,
                                tint = OrcaTokens.CyanNeon,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Test Reachability", color = OrcaTokens.CyanNeon)
                        }
                    }

                    if (testResultLatency != null && testResultLatency!! > 0) {
                        Text(
                            text = "${testResultLatency}ms",
                            color = OrcaTokens.MintNeon,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                    } else if (testError != null) {
                        Text(
                            text = "Failed",
                            color = Color(0xFFFF5252),
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp
                        )
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                // Action Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancel", color = OrcaTokens.TextSecondary)
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Button(
                        onClick = {
                            val finalServer = ProxyServer(
                                id = initialProxy?.id ?: 0L,
                                name = name.trim(),
                                host = host.trim(),
                                port = portNumber ?: 1080,
                                protocol = selectedProtocol,
                                authEnabled = authEnabled,
                                username = if (authEnabled) username.trim() else "",
                                password = if (authEnabled) password else "",
                                isActive = isActive,
                                latencyMs = testResultLatency ?: initialProxy?.latencyMs ?: -1,
                                notes = notes.trim(),
                                createdAt = initialProxy?.createdAt ?: System.currentTimeMillis(),
                                updatedAt = System.currentTimeMillis()
                            )
                            onSave(finalServer)
                        },
                        enabled = isFormValid,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = OrcaTokens.VioletNeon),
                        modifier = Modifier.testTag("save_proxy_button")
                    ) {
                        Icon(imageVector = Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isEditing) "Update" else "Save to Database")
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
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (selected) OrcaTokens.VioletElectric.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.05f)
            )
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) OrcaTokens.CyanNeon else OrcaTokens.TextSecondary
        )
    }
}
