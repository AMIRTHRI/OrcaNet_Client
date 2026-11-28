package com.example.ui.servers

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.NetworkCheck
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ai.ProxyAiService
import com.example.data.local.ProxyServer
import com.example.data.repository.ProxyServerRepository
import com.example.ui.components.GlassSurface
import com.example.ui.theme.OrcaTokens
import kotlinx.coroutines.launch

@Composable
fun ProxyServersScreen(
    proxyServers: List<ProxyServer>,
    repository: ProxyServerRepository,
    aiService: ProxyAiService,
    onActiveChanged: (ProxyServer) -> Unit
) {
    var editingProxy by remember { mutableStateOf<ProxyServer?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var aiDiagnosticProxy by remember { mutableStateOf<ProxyServer?>(null) }
    var isTestingAll by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    if (showCreateDialog) {
        ProxyServerEditorDialog(
            initialProxy = null,
            onDismiss = { showCreateDialog = false },
            onSave = { newProxy ->
                scope.launch {
                    repository.saveProxyServer(newProxy)
                    Toast.makeText(context, "Saved proxy server '${newProxy.name}'", Toast.LENGTH_SHORT).show()
                }
                showCreateDialog = false
            }
        )
    }

    if (editingProxy != null) {
        ProxyServerEditorDialog(
            initialProxy = editingProxy,
            onDismiss = { editingProxy = null },
            onSave = { updated ->
                scope.launch {
                    repository.updateProxyServer(updated)
                    Toast.makeText(context, "Updated proxy server '${updated.name}'", Toast.LENGTH_SHORT).show()
                }
                editingProxy = null
            }
        )
    }

    if (aiDiagnosticProxy != null) {
        ProxyAiDiagnosticDialog(
            server = aiDiagnosticProxy!!,
            aiService = aiService,
            onDismiss = { aiDiagnosticProxy = null }
        )
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("proxy_servers_screen"),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header & Quick Action Buttons
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Proxy Server Database",
                        style = MaterialTheme.typography.headlineMedium,
                        color = OrcaTokens.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${proxyServers.size} configured server(s) in Room DB",
                        style = MaterialTheme.typography.bodySmall,
                        color = OrcaTokens.TextSecondary
                    )
                }

                Button(
                    onClick = { showCreateDialog = true },
                    colors = ButtonDefaults.buttonColors(containerColor = OrcaTokens.VioletNeon),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.testTag("add_proxy_button")
                ) {
                    Icon(imageVector = Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add Proxy")
                }
            }
        }

        // Quick Controls Row (Test All & Seed Defaults if empty)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                GlassSurface(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(enabled = !isTestingAll && proxyServers.isNotEmpty()) {
                            isTestingAll = true
                            scope.launch {
                                Toast.makeText(context, "Testing ${proxyServers.size} proxy reachabilities…", Toast.LENGTH_SHORT).show()
                                proxyServers.forEach { server ->
                                    repository.testConnection(server)
                                }
                                isTestingAll = false
                                Toast.makeText(context, "Testing completed", Toast.LENGTH_SHORT).show()
                            }
                        }
                        .testTag("test_all_proxies_button"),
                    shape = RoundedCornerShape(16.dp),
                    tint = OrcaTokens.GlassFill,
                    borderWidth = 1.dp
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 12.dp, horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        if (isTestingAll) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = OrcaTokens.CyanNeon,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Speed,
                                contentDescription = null,
                                tint = OrcaTokens.CyanNeon,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isTestingAll) "Pinging…" else "Test Latencies",
                            style = MaterialTheme.typography.labelMedium,
                            color = OrcaTokens.TextPrimary
                        )
                    }
                }

                if (proxyServers.isEmpty()) {
                    GlassSurface(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable {
                                scope.launch {
                                    val samples = listOf(
                                        ProxyServer(
                                            name = "Cloudflare Warp SOCKS5",
                                            host = "127.0.0.1",
                                            port = 40000,
                                            protocol = "SOCKS5",
                                            authEnabled = false,
                                            isActive = true,
                                            notes = "Local Warp tunnel routing client"
                                        ),
                                        ProxyServer(
                                            name = "Corporate HTTP Gateway",
                                            host = "proxy.corp-network.internal",
                                            port = 8080,
                                            protocol = "HTTP",
                                            authEnabled = true,
                                            username = "corp_user",
                                            password = "corp_password",
                                            isActive = false,
                                            notes = "Office intranet bridge"
                                        ),
                                        ProxyServer(
                                            name = "Secure HTTPS Proxy",
                                            host = "secure-nl.proxyhub.net",
                                            port = 443,
                                            protocol = "HTTPS",
                                            authEnabled = false,
                                            isActive = false,
                                            notes = "TLS-encrypted web proxy"
                                        )
                                    )
                                    repository.insertProxyServers(samples)
                                    Toast.makeText(context, "Added 3 sample proxies", Toast.LENGTH_SHORT).show()
                                }
                            },
                        shape = RoundedCornerShape(16.dp),
                        tint = OrcaTokens.GlassFill,
                        borderWidth = 1.dp
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 12.dp, horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = null,
                                tint = OrcaTokens.VioletElectric,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Load Samples",
                                style = MaterialTheme.typography.labelMedium,
                                color = OrcaTokens.TextPrimary
                            )
                        }
                    }
                }
            }
        }

        // Empty State
        if (proxyServers.isEmpty()) {
            item {
                GlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 24.dp),
                    shape = RoundedCornerShape(24.dp),
                    tint = OrcaTokens.GlassFill,
                    borderWidth = 1.dp
                ) {
                    Column(
                        modifier = Modifier.padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Default.NetworkCheck,
                            contentDescription = null,
                            tint = OrcaTokens.VioletElectric,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "No Proxy Servers Configured",
                            style = MaterialTheme.typography.titleMedium,
                            color = OrcaTokens.TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Add your HTTP, HTTPS, or SOCKS5 proxy server configurations to save and manage them in the Room database.",
                            style = MaterialTheme.typography.bodySmall,
                            color = OrcaTokens.TextSecondary,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            }
        }

        // Proxy Cards List
        items(proxyServers, key = { it.id }) { server ->
            ProxyServerCard(
                server = server,
                onSelectActive = {
                    scope.launch {
                        repository.setActiveProxyServer(server.id)
                        onActiveChanged(server)
                        Toast.makeText(context, "Activated ${server.name}", Toast.LENGTH_SHORT).show()
                    }
                },
                onEdit = { editingProxy = server },
                onDelete = {
                    scope.launch {
                        repository.deleteProxyServer(server)
                        Toast.makeText(context, "Deleted ${server.name}", Toast.LENGTH_SHORT).show()
                    }
                },
                onRunAiDiagnostic = { aiDiagnosticProxy = server },
                onTestPing = {
                    scope.launch {
                        Toast.makeText(context, "Testing ${server.host}:${server.port}…", Toast.LENGTH_SHORT).show()
                        val latency = repository.testConnection(server)
                        if (latency > 0) {
                            Toast.makeText(context, "Reachable: ${latency}ms", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "Host unreachable", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            )
        }
    }
}

@Composable
fun ProxyServerCard(
    server: ProxyServer,
    onSelectActive: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onRunAiDiagnostic: () -> Unit,
    onTestPing: () -> Unit
) {
    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onSelectActive)
            .testTag("proxy_card_${server.id}"),
        shape = RoundedCornerShape(22.dp),
        tint = if (server.isActive) OrcaTokens.GlassFillElevated else OrcaTokens.GlassFill,
        borderBrush = if (server.isActive) {
            OrcaTokens.ConnectedStrokeGradient
        } else {
            OrcaTokens.GlassStrokeGradient
        },
        borderWidth = if (server.isActive) 1.5.dp else 1.dp
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            // Top Row: Active indicator, Protocol, Name, Latency badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    IconButton(
                        onClick = onSelectActive,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = if (server.isActive) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                            contentDescription = if (server.isActive) "Active" else "Select as active",
                            tint = if (server.isActive) OrcaTokens.MintNeon else Color.White.copy(alpha = 0.3f),
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = server.name,
                                style = MaterialTheme.typography.titleMedium,
                                color = OrcaTokens.TextPrimary,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (server.authEnabled) {
                                Spacer(modifier = Modifier.width(6.dp))
                                Icon(
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = "Authenticated",
                                    tint = OrcaTokens.CyanNeon,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }

                        Text(
                            text = "${server.host}:${server.port}",
                            style = MaterialTheme.typography.bodySmall,
                            color = OrcaTokens.TextSecondary
                        )
                    }
                }

                // Badges: Protocol and Latency
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(OrcaTokens.VioletElectric.copy(alpha = 0.25f))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = server.protocol,
                            style = MaterialTheme.typography.labelSmall,
                            color = OrcaTokens.CyanNeon,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                            .clickable(onClick = onTestPing)
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            text = if (server.latencyMs > 0) "${server.latencyMs}ms" else "--",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (server.latencyMs > 0) OrcaTokens.MintNeon else OrcaTokens.TextTertiary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            if (server.notes.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = server.notes,
                    style = MaterialTheme.typography.bodySmall,
                    color = OrcaTokens.TextTertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 38.dp)
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Action Buttons Row: AI Diagnostic, Edit, Delete
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 38.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Gemini AI Diagnostic Button
                GlassSurface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onRunAiDiagnostic)
                        .testTag("ai_audit_button_${server.id}"),
                    shape = RoundedCornerShape(12.dp),
                    tint = Color(0x228B5CF6),
                    borderWidth = 0.5.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = OrcaTokens.CyanNeon,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Gemini AI Audit",
                            style = MaterialTheme.typography.labelSmall,
                            color = OrcaTokens.TextPrimary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onEdit,
                        modifier = Modifier.size(32.dp).testTag("edit_proxy_${server.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Edit,
                            contentDescription = "Edit",
                            tint = OrcaTokens.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(4.dp))

                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.size(32.dp).testTag("delete_proxy_${server.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "Delete",
                            tint = Color(0xFFFF5252).copy(alpha = 0.8f),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}
