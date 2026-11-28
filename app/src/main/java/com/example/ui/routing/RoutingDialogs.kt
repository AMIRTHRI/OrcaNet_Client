package com.example.ui.routing

import android.content.Intent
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.automirrored.filled.Rule
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.TextButton
import androidx.compose.runtime.rememberCoroutineScope
import com.example.R
import com.example.core.network.PingManager
import com.example.ui.components.GlassSurface
import com.example.ui.theme.OrcaTokens
import kotlinx.coroutines.launch

data class ProxyAppItem(
    val packageName: String,
    val appName: String
)

@Composable
fun PerAppProxyDialog(
    initialBypassedPackages: Set<String> = emptySet(),
    onSave: (Set<String>) -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var searchQuery by remember { mutableStateOf("") }

    val installedApps = remember(context, initialBypassedPackages) {
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = try {
            pm.queryIntentActivities(mainIntent, 0)
        } catch (_: Exception) {
            emptyList()
        }
        val mapped = resolved
            .mapNotNull { info ->
                val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                if (pkg == context.packageName) return@mapNotNull null
                val label = try {
                    info.loadLabel(pm).toString()
                } catch (_: Exception) {
                    pkg
                }
                ProxyAppItem(pkg, label)
            }
            .distinctBy { it.packageName }
            .toMutableList()

        // Ensure any previously saved bypassed package stays visible even if query didn't list it
        for (savedPkg in initialBypassedPackages) {
            if (savedPkg.isNotBlank() && savedPkg != context.packageName && mapped.none { it.packageName == savedPkg }) {
                mapped.add(ProxyAppItem(savedPkg, savedPkg))
            }
        }
        mapped.sortedBy { it.appName.lowercase() }
    }

    val bypassedMap = remember(initialBypassedPackages) {
        mutableStateMapOf<String, Boolean>().apply {
            initialBypassedPackages.forEach { put(it, true) }
        }
    }

    val filteredApps = remember(installedApps, searchQuery) {
        if (searchQuery.isBlank()) installedApps
        else installedApps.filter {
            it.appName.contains(searchQuery, ignoreCase = true) ||
                it.packageName.contains(searchQuery, ignoreCase = true)
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        GlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .testTag("split_tunnel_dialog"),
            shape = RoundedCornerShape(26.dp),
            tint = OrcaTokens.GlassFillElevated,
            borderBrush = OrcaTokens.GlassStrokeGradient,
            borderWidth = 1.2.dp
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.split_tunnel_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = OrcaTokens.TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = stringResource(R.string.split_tunnel_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = OrcaTokens.TextSecondary
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        Icon(imageVector = Icons.Default.Close, contentDescription = "Close", tint = OrcaTokens.TextSecondary)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search installed apps…", color = OrcaTokens.TextTertiary, fontSize = 13.sp) },
                    leadingIcon = {
                        Icon(imageVector = Icons.Default.Search, contentDescription = null, tint = OrcaTokens.CyanNeon, modifier = Modifier.size(18.dp))
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = OrcaTokens.CyanNeon,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.16f),
                        focusedTextColor = OrcaTokens.TextPrimary,
                        unfocusedTextColor = OrcaTokens.TextPrimary
                    )
                )

                Spacer(modifier = Modifier.height(12.dp))

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(280.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (filteredApps.isEmpty()) {
                        item {
                            Text(
                                text = "No matching launchable apps found",
                                style = MaterialTheme.typography.bodySmall,
                                color = OrcaTokens.TextTertiary,
                                modifier = Modifier.padding(vertical = 24.dp)
                            )
                        }
                    } else {
                        items(filteredApps, key = { it.packageName }) { app ->
                            val isBypassed = bypassedMap[app.packageName] == true
                            GlassSurface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                tint = OrcaTokens.GlassFill,
                                borderWidth = 0.8.dp
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Apps,
                                            contentDescription = null,
                                            tint = if (isBypassed) OrcaTokens.MintNeon else OrcaTokens.CyanNeon,
                                            modifier = Modifier.size(22.dp)
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column {
                                            Text(
                                                text = app.appName,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = OrcaTokens.TextPrimary,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = if (isBypassed) "Direct (Bypass VPN) • ${app.packageName}" else "Tunneled via Xray • ${app.packageName}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (isBypassed) OrcaTokens.MintNeon else OrcaTokens.CyanNeon,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.width(8.dp))

                                    Switch(
                                        checked = !isBypassed,
                                        onCheckedChange = { useVpn ->
                                            if (useVpn) {
                                                bypassedMap.remove(app.packageName)
                                            } else {
                                                bypassedMap[app.packageName] = true
                                            }
                                        },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = Color.White,
                                            checkedTrackColor = OrcaTokens.VioletNeon,
                                            uncheckedThumbColor = OrcaTokens.TextTertiary,
                                            uncheckedTrackColor = OrcaTokens.BgIndigo
                                        )
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val bypassCount = bypassedMap.count { it.value }
                    Text(
                        text = "$bypassCount bypassed",
                        style = MaterialTheme.typography.labelSmall,
                        color = OrcaTokens.TextSecondary
                    )
                    Button(
                        onClick = {
                            val selectedBypass = bypassedMap.filterValues { it }.keys.toSet()
                            onSave(selectedBypass)
                            Toast.makeText(context, "Split tunneling rules applied (${selectedBypass.size} bypassed)", Toast.LENGTH_SHORT).show()
                            onDismiss()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = OrcaTokens.VioletNeon),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Apply Rules")
                    }
                }
            }
        }
    }
}

data class DnsOption(
    val name: String,
    val primary: String,
    val secondary: String,
    val dohUrl: String,
    val tag: String
)

@Composable
fun DnsSettingsDialog(
    selectedDns: String = "Cloudflare (DoH)",
    isPersian: Boolean = false,
    onSelectDns: (DnsOption) -> Unit,
    onDismiss: () -> Unit
) {
    val dnsList = remember {
        listOf(
            DnsOption("Cloudflare (DoH)", "1.1.1.1", "1.0.0.1", "https://1.1.1.1/dns-query", "Fastest & Zero Logs"),
            DnsOption("Google DNS", "8.8.8.8", "8.8.4.4", "https://dns.google/dns-query", "Global Reliability"),
            DnsOption("AdGuard DNS", "94.140.14.14", "94.140.15.15", "https://dns.adguard-dns.com/dns-query", "Ad & Tracker Blocking"),
            DnsOption("Quad9 Privacy", "9.9.9.9", "149.112.112.112", "https://dns.quad9.net/dns-query", "Malware Shield"),
            DnsOption("Shecan (Bypass 403)", "178.22.122.100", "185.51.200.2", "178.22.122.100", "Developer Sanctions Bypass")
        )
    }

    var currentOption by remember(selectedDns) {
        mutableStateOf(
            dnsList.firstOrNull { selectedDns.contains(it.primary) || selectedDns == it.name } ?: dnsList.first()
        )
    }
    var isBenchmarking by remember { mutableStateOf(false) }
    val dnsLatencies = remember { mutableStateMapOf<String, Long>() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    val fastestReachable = remember(dnsLatencies.toMap()) {
        dnsList
            .mapNotNull { option ->
                val ms = dnsLatencies[option.name]
                if (ms != null && ms > 0L) option to ms else null
            }
            .minByOrNull { it.second }
    }

    Dialog(onDismissRequest = onDismiss) {
        GlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .testTag("dns_settings_dialog"),
            shape = RoundedCornerShape(26.dp),
            tint = OrcaTokens.GlassFillElevated,
            borderBrush = OrcaTokens.GlassStrokeGradient,
            borderWidth = 1.2.dp
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(OrcaTokens.CyanNeon.copy(alpha = 0.15f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(imageVector = Icons.Default.Dns, contentDescription = null, tint = OrcaTokens.CyanNeon, modifier = Modifier.size(20.dp))
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.dns_dialog_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = OrcaTokens.TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        Icon(imageVector = Icons.Default.Close, contentDescription = "Close", tint = OrcaTokens.TextSecondary)
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Benchmark Action Bar
                GlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable(enabled = !isBenchmarking) {
                            scope.launch {
                                isBenchmarking = true
                                val results = PingManager.benchmarkDnsServers(
                                    dnsList.map { Triple(it.name, it.primary, it.dohUrl) }
                                )
                                dnsLatencies.clear()
                                dnsLatencies.putAll(results)
                                isBenchmarking = false
                                val best = dnsList
                                    .mapNotNull { opt -> results[opt.name]?.takeIf { it > 0L }?.let { opt to it } }
                                    .minByOrNull { it.second }
                                if (best == null) {
                                    Toast.makeText(
                                        context,
                                        if (isPersian) "پاسخی از سرورهای DNS دریافت نشد" else "No DNS servers responded",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        }
                        .testTag("benchmark_dns_btn"),
                    shape = RoundedCornerShape(14.dp),
                    tint = OrcaTokens.CyanNeon.copy(alpha = 0.12f),
                    borderBrush = OrcaTokens.GlassStrokeActive,
                    borderWidth = 0.9.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (isBenchmarking) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                color = OrcaTokens.CyanNeon,
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isPersian) "در حال تست سرعت همه DNSها..." else "Benchmarking all DNS resolvers…",
                                style = MaterialTheme.typography.labelMedium,
                                color = OrcaTokens.CyanNeon,
                                fontWeight = FontWeight.SemiBold
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Speed,
                                contentDescription = null,
                                tint = OrcaTokens.CyanNeon,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (isPersian) "تست سرعت همه DNSها" else "Benchmark All DNS",
                                style = MaterialTheme.typography.labelMedium,
                                color = OrcaTokens.CyanNeon,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(dnsList) { dns ->
                        val isSelected = currentOption.name == dns.name
                        val latency = dnsLatencies[dns.name]
                        val isFastest = fastestReachable?.first?.name == dns.name
                        GlassSurface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    currentOption = dns
                                },
                            shape = RoundedCornerShape(14.dp),
                            tint = if (isSelected) OrcaTokens.GlassFillElevated else OrcaTokens.GlassFill,
                            borderBrush = if (isSelected) OrcaTokens.ConnectedStrokeGradient else OrcaTokens.GlassStrokeGradient,
                            borderWidth = if (isSelected) 1.5.dp else 0.8.dp
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = dns.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = OrcaTokens.TextPrimary,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        if (isFastest) {
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Box(
                                                modifier = Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(OrcaTokens.MintNeon.copy(alpha = 0.2f))
                                                    .padding(horizontal = 6.dp, vertical = 1.dp)
                                            ) {
                                                Text(
                                                    text = if (isPersian) "سریع‌ترین" else "FASTEST",
                                                    fontSize = 9.sp,
                                                    color = OrcaTokens.MintNeon,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = "${dns.primary} • ${dns.secondary}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = OrcaTokens.CyanNeon
                                    )
                                    Text(
                                        text = dns.tag,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = OrcaTokens.TextTertiary,
                                        fontSize = 10.sp
                                    )
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (latency != null) {
                                        val (latText, latColor) = when {
                                            latency < 0L -> (if (isPersian) "قطع" else "Timeout") to OrcaTokens.RoseNeon
                                            latency < 120L -> "$latency ms" to OrcaTokens.MintNeon
                                            latency < 260L -> "$latency ms" to OrcaTokens.CyanNeon
                                            else -> "$latency ms" to OrcaTokens.AmberNeon
                                        }
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(latColor.copy(alpha = 0.16f))
                                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                        ) {
                                            Text(
                                                text = latText,
                                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                                color = latColor,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }

                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = "Selected",
                                            tint = OrcaTokens.MintNeon,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (fastestReachable != null) {
                        TextButton(
                            onClick = {
                                val best = fastestReachable.first
                                onSelectDns(best)
                                onDismiss()
                            },
                            modifier = Modifier.testTag("apply_fastest_dns_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Bolt,
                                contentDescription = null,
                                tint = OrcaTokens.MintNeon,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (isPersian) "اعمال سریع‌ترین (${fastestReachable.second}ms)"
                                else "Apply Fastest (${fastestReachable.second}ms)",
                                color = OrcaTokens.MintNeon,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.width(1.dp))
                    }

                    Button(
                        onClick = {
                            onSelectDns(currentOption)
                            onDismiss()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = OrcaTokens.VioletNeon),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(if (isPersian) "ذخیره DNS" else "Save DNS")
                    }
                }
            }
        }
    }
}

internal fun parseCustomRuleTokens(raw: String): Set<String> {
    return raw.lines()
        .asSequence()
        .map { it.substringBefore("#").trim() }
        .filter { it.isNotBlank() }
        .flatMap { line -> line.split(',', ';', ' ', '\t').asSequence() }
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .toCollection(LinkedHashSet())
}

@Composable
fun CustomRulesDialog(
    initialDirectRules: Set<String> = emptySet(),
    initialProxyRules: Set<String> = emptySet(),
    initialBlockRules: Set<String> = emptySet(),
    isPersian: Boolean = false,
    onSave: (direct: Set<String>, proxy: Set<String>, block: Set<String>) -> Unit,
    onDismiss: () -> Unit
) {
    var directText by remember(initialDirectRules) {
        mutableStateOf(initialDirectRules.joinToString("\n"))
    }
    var proxyText by remember(initialProxyRules) {
        mutableStateOf(initialProxyRules.joinToString("\n"))
    }
    var blockText by remember(initialBlockRules) {
        mutableStateOf(initialBlockRules.joinToString("\n"))
    }
    val context = LocalContext.current

    fun appendPreset(current: String, entries: List<String>): String {
        val merged = parseCustomRuleTokens(current).toMutableSet()
        merged.addAll(entries)
        return merged.joinToString("\n")
    }

    Dialog(onDismissRequest = onDismiss) {
        GlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
                .testTag("custom_rules_dialog"),
            shape = RoundedCornerShape(26.dp),
            tint = OrcaTokens.GlassFillElevated,
            borderBrush = OrcaTokens.GlassStrokeGradient,
            borderWidth = 1.2.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(OrcaTokens.VioletNeon.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(imageVector = Icons.AutoMirrored.Filled.Rule, contentDescription = null, tint = OrcaTokens.CyanNeon, modifier = Modifier.size(20.dp))
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = if (isPersian) "قوانین سفارشی مسیریابی و بایپس" else "Custom Bypass & Routing Rules",
                                style = MaterialTheme.typography.titleMedium,
                                color = OrcaTokens.TextPrimary,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (isPersian) "دامنه، CIDR (مثل 192.168.0.0/16)، geosite: و geoip:" else "Domains, CIDRs (e.g. 192.168.0.0/16), geosite: & geoip:",
                                style = MaterialTheme.typography.labelSmall,
                                color = OrcaTokens.TextSecondary
                            )
                        }
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp)) {
                        Icon(imageVector = Icons.Default.Close, contentDescription = "Close", tint = OrcaTokens.TextSecondary)
                    }
                }

                // Quick Preset Chips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        (if (isPersian) "+ بانک و دامنه ایران" else "+ Iran Direct") to {
                            directText = appendPreset(directText, listOf("domain:ir", "geosite:category-ir", "geoip:ir"))
                        },
                        (if (isPersian) "+ مسدودسازی تبلیغات" else "+ Block Ads") to {
                            blockText = appendPreset(blockText, listOf("geosite:category-ads-all"))
                        },
                        (if (isPersian) "+ تلگرام با پروکسی" else "+ Telegram Proxy") to {
                            proxyText = appendPreset(proxyText, listOf("geosite:telegram", "geoip:telegram"))
                        }
                    ).forEach { (label, action) ->
                        Box(
                            modifier = Modifier
                                .height(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(OrcaTokens.CyanNeon.copy(alpha = 0.14f))
                                .border(1.dp, OrcaTokens.CyanNeon.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                .clickable { action() }
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(label, fontSize = 12.sp, color = OrcaTokens.CyanNeon, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                Text(
                    text = if (isPersian) "مستقیم / بایپس (Direct Bypass)" else "Direct Bypass Rules",
                    style = MaterialTheme.typography.labelMedium,
                    color = OrcaTokens.MintNeon,
                    fontWeight = FontWeight.Bold
                )
                OutlinedTextField(
                    value = directText,
                    onValueChange = { directText = it },
                    placeholder = { Text("domain:ir\nsnapp.ir\n185.143.232.0/22\ngeosite:category-ir", fontSize = 12.sp, color = OrcaTokens.TextTertiary) },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth().testTag("custom_rules_direct_input"),
                    shape = RoundedCornerShape(14.dp)
                )

                Text(
                    text = if (isPersian) "عبور اجباری از تونل (Proxy)" else "Force Proxy Rules",
                    style = MaterialTheme.typography.labelMedium,
                    color = OrcaTokens.CyanNeon,
                    fontWeight = FontWeight.Bold
                )
                OutlinedTextField(
                    value = proxyText,
                    onValueChange = { proxyText = it },
                    placeholder = { Text("youtube.com\nfull:gemini.google.com\ngeosite:telegram", fontSize = 12.sp, color = OrcaTokens.TextTertiary) },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth().testTag("custom_rules_proxy_input"),
                    shape = RoundedCornerShape(14.dp)
                )

                Text(
                    text = if (isPersian) "مسدودسازی (Block)" else "Block Rules",
                    style = MaterialTheme.typography.labelMedium,
                    color = OrcaTokens.RoseNeon,
                    fontWeight = FontWeight.Bold
                )
                OutlinedTextField(
                    value = blockText,
                    onValueChange = { blockText = it },
                    placeholder = { Text("geosite:category-ads-all\ntracking.example.com", fontSize = 12.sp, color = OrcaTokens.TextTertiary) },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth().testTag("custom_rules_block_input"),
                    shape = RoundedCornerShape(14.dp)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = {
                            directText = ""
                            proxyText = ""
                            blockText = ""
                        },
                        modifier = Modifier.height(48.dp)
                    ) {
                        Text(if (isPersian) "پاک کردن" else "Clear All", color = OrcaTokens.RoseNeon)
                    }
                    Row {
                        TextButton(onClick = onDismiss, modifier = Modifier.height(48.dp)) {
                            Text(if (isPersian) "بستن" else "Cancel", color = OrcaTokens.TextSecondary)
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Button(
                            onClick = {
                                val direct = parseCustomRuleTokens(directText)
                                val proxy = parseCustomRuleTokens(proxyText)
                                val block = parseCustomRuleTokens(blockText)
                                onSave(direct, proxy, block)
                                Toast.makeText(
                                    context,
                                    if (isPersian) "قوانین مسیریابی ذخیره شد (${direct.size + proxy.size + block.size} قانون)" else "Saved ${direct.size + proxy.size + block.size} routing rule(s)",
                                    Toast.LENGTH_SHORT
                                ).show()
                                onDismiss()
                            },
                            modifier = Modifier.height(48.dp).testTag("custom_rules_save_btn"),
                            colors = ButtonDefaults.buttonColors(containerColor = OrcaTokens.VioletNeon),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(if (isPersian) "ذخیره و اعمال" else "Save & Apply", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}
