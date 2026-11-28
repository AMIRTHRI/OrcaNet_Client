package com.example.ui.servers

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.QrCode
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RssFeed
import androidx.compose.material.icons.filled.Search
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.parser.ShareLinkParser
import com.example.model.Profile
import com.example.model.ProtocolType
import com.example.model.TransportType
import com.example.ui.components.GlassSurface
import com.example.ui.theme.OrcaTokens
import com.example.data.repository.SubscriptionRepository
import com.example.ui.subscriptions.SubscriptionsScreen
import com.example.util.CountryDetector

import com.example.data.ai.ProxyAiService
import com.example.data.local.ProxyServer
import com.example.data.preferences.OrcaPreferences
import com.example.data.repository.ProxyServerRepository

enum class ServerGroupMode {
    SUBSCRIPTION,
    COUNTRY,
    PROTOCOL
}

private fun formatTransportDisplay(transport: TransportType): String {
    return when (transport) {
        TransportType.SPLIT_HTTP -> "XHTTP"
        TransportType.HTTP_UPGRADE -> "HTTPUpgrade"
        else -> transport.name
    }
}

@Composable
fun ServersScreen(
    profiles: List<Profile>,
    activeProfileId: String?,
    onSelectActiveProfile: (Profile) -> Unit,
    onAddClick: () -> Unit,
    onManualAddClick: () -> Unit,
    onImportClipboard: () -> Unit,
    onToggleFavorite: (Profile) -> Unit,
    onDeleteProfile: (Profile) -> Unit,
    onDeleteMultiple: (List<String>) -> Unit,
    onSaveProfile: (Profile) -> Unit,
    onTestAll: () -> Unit,
    onTestProfile: (Profile) -> Unit = {},
    subscriptionRepository: SubscriptionRepository? = null,
    proxyServerRepository: ProxyServerRepository? = null,
    proxyAiService: ProxyAiService? = null,
    proxyServers: List<ProxyServer> = emptyList(),
    onActiveProxyChanged: (ProxyServer) -> Unit = {},
    onSubscriptionSaved: (com.example.model.Subscription) -> Unit = {},
    onSubscriptionDeleted: (String) -> Unit = {},
    preferences: OrcaPreferences? = null,
    isPersian: Boolean = false
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedProtocolFilter by remember { mutableStateOf<ProtocolType?>(null) }
    var selectedCountryFilter by remember { mutableStateOf<String?>(null) }
    var groupMode by remember { mutableStateOf(ServerGroupMode.SUBSCRIPTION) }
    var showOnlyFavorites by remember { mutableStateOf(false) }
    var sortByPing by remember { mutableStateOf(false) }
    val collapsedGroups = remember { mutableStateMapOf<String, Boolean>() }

    // Multi-select state
    var isMultiSelectMode by remember { mutableStateOf(false) }
    val selectedIds = remember { mutableStateListOf<String>() }

    // Dialog states
    var editingProfile by remember { mutableStateOf<Profile?>(null) }
    var qrCodeProfile by remember { mutableStateOf<Profile?>(null) }

    val context = LocalContext.current

    val countryFilterOptions = remember(profiles) {
        profiles
            .map { CountryDetector.detectFlagAndCode(it.name, it.serverAddress) }
            .groupBy { it.second }
            .map { (code, items) -> Triple(items.first().first, code, items.size) }
            .sortedByDescending { it.third }
    }

    val filteredProfiles = remember(
        profiles,
        searchQuery,
        selectedProtocolFilter,
        selectedCountryFilter,
        showOnlyFavorites,
        sortByPing
    ) {
        val filtered = profiles.filter { p ->
            val detectedCountry = CountryDetector.detectFlagAndCode(p.name, p.serverAddress).second
            val matchesSearch = searchQuery.isBlank() ||
                p.name.contains(searchQuery, ignoreCase = true) ||
                p.serverAddress.contains(searchQuery, ignoreCase = true) ||
                p.countryCode.contains(searchQuery, ignoreCase = true) ||
                detectedCountry.contains(searchQuery, ignoreCase = true)
            val matchesProto = selectedProtocolFilter == null || p.protocol == selectedProtocolFilter
            val matchesCountry = selectedCountryFilter == null || detectedCountry == selectedCountryFilter
            val matchesFav = !showOnlyFavorites || p.isFavorite
            matchesSearch && matchesProto && matchesCountry && matchesFav
        }
        if (sortByPing) {
            filtered.sortedWith(
                compareBy(
                    { if (it.pingMs <= 0) Int.MAX_VALUE else it.pingMs },
                    { it.sortOrder }
                )
            )
        } else {
            filtered
        }
    }

    if (editingProfile != null) {
        ServerEditorDialog(
            initialProfile = editingProfile,
            onDismiss = { editingProfile = null },
            onSave = { updated ->
                onSaveProfile(updated)
                editingProfile = null
            }
        )
    }

    if (qrCodeProfile != null) {
        QrCodeDialog(
            profile = qrCodeProfile!!,
            onDismiss = { qrCodeProfile = null }
        )
    }

    var selectedSubTab by remember { mutableStateOf(0) }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 6.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(OrcaTokens.GlassFillElevated)
                .border(0.8.dp, OrcaTokens.GlassStrokeActive, RoundedCornerShape(16.dp))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (selectedSubTab == 0) OrcaTokens.VioletElectric.copy(alpha = 0.35f) else Color.Transparent)
                    .clickable { selectedSubTab = 0 }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (isPersian) "سرورها (${profiles.size})" else "Servers (${profiles.size})",
                    fontSize = 12.sp,
                    fontWeight = if (selectedSubTab == 0) FontWeight.Bold else FontWeight.Medium,
                    color = if (selectedSubTab == 0) OrcaTokens.TextPrimary else OrcaTokens.TextSecondary
                )
            }

            if (subscriptionRepository != null) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selectedSubTab == 1) OrcaTokens.CyanNeon.copy(alpha = 0.25f) else Color.Transparent)
                        .clickable { selectedSubTab = 1 }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (isPersian) "اشتراک‌ها" else "Subscriptions",
                        fontSize = 12.sp,
                        fontWeight = if (selectedSubTab == 1) FontWeight.Bold else FontWeight.Medium,
                        color = if (selectedSubTab == 1) OrcaTokens.CyanNeon else OrcaTokens.TextSecondary
                    )
                }
            }

            if (proxyServerRepository != null) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (selectedSubTab == 2) OrcaTokens.VioletElectric.copy(alpha = 0.35f) else Color.Transparent)
                        .clickable { selectedSubTab = 2 }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (isPersian) "پروکسی‌ها (${proxyServers.size})" else "Proxies (${proxyServers.size})",
                        fontSize = 12.sp,
                        fontWeight = if (selectedSubTab == 2) FontWeight.Bold else FontWeight.Medium,
                        color = if (selectedSubTab == 2) OrcaTokens.CyanNeon else OrcaTokens.TextSecondary
                    )
                }
            }
        }

        if (selectedSubTab == 1 && subscriptionRepository != null) {
            SubscriptionsScreen(
                subscriptionRepository = subscriptionRepository,
                isPersian = isPersian,
                preferences = preferences,
                onSubscriptionSaved = onSubscriptionSaved,
                onSubscriptionDeleted = onSubscriptionDeleted
            )
        } else if (selectedSubTab == 2 && proxyServerRepository != null && proxyAiService != null) {
            ProxyServersScreen(
                proxyServers = proxyServers,
                repository = proxyServerRepository,
                aiService = proxyAiService,
                onActiveChanged = onActiveProxyChanged
            )
        } else {
            val allSubscriptions by (subscriptionRepository?.getAllSubscriptions()?.collectAsStateWithLifecycle(initialValue = emptyList()) ?: remember { mutableStateOf(emptyList()) })
            val subscriptionMap = remember(allSubscriptions) { allSubscriptions.associateBy { it.id } }
            val groupedEntries = remember(filteredProfiles, subscriptionMap, groupMode, isPersian) {
                when (groupMode) {
                    ServerGroupMode.SUBSCRIPTION -> {
                        filteredProfiles.groupBy { it.subscriptionId }.map { (subId, list) ->
                            val key = "sub_${subId ?: "direct"}"
                            val title = if (subId != null) {
                                subscriptionMap[subId]?.name ?: if (isPersian) "اشتراک" else "Subscription"
                            } else {
                                if (isPersian) "کانفیگ‌های مستقیم" else "Direct Profiles"
                            }
                            Triple(key, title, list)
                        }
                    }
                    ServerGroupMode.COUNTRY -> {
                        filteredProfiles.groupBy {
                            CountryDetector.detectFlagAndCode(it.name, it.serverAddress)
                        }.entries
                            .sortedByDescending { it.value.size }
                            .map { (flagAndCode, list) ->
                                Triple(
                                    "country_${flagAndCode.second}",
                                    "${flagAndCode.first}  ${flagAndCode.second}",
                                    list
                                )
                            }
                    }
                    ServerGroupMode.PROTOCOL -> {
                        filteredProfiles.groupBy { it.protocol }
                            .entries
                            .sortedByDescending { it.value.size }
                            .map { (proto, list) ->
                                Triple("proto_${proto.name}", proto.name, list)
                            }
                    }
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Multi-select toolbar or Standard Header
                item {
            if (isMultiSelectMode) {
                MultiSelectToolbar(
                    selectedCount = selectedIds.size,
                    onSelectAll = {
                        selectedIds.clear()
                        selectedIds.addAll(filteredProfiles.map { it.id })
                    },
                    onDeleteSelected = {
                        onDeleteMultiple(selectedIds.toList())
                        selectedIds.clear()
                        isMultiSelectMode = false
                        Toast.makeText(context, "Deleted selected servers", Toast.LENGTH_SHORT).show()
                    },
                    onExportSelected = {
                        val selectedProfiles = profiles.filter { it.id in selectedIds }
                        val links = selectedProfiles.joinToString("\n") { p ->
                            p.rawShareLink.ifEmpty {
                                when (p.protocol) {
                                    ProtocolType.VLESS -> ShareLinkParser.generateVless(p)
                                    ProtocolType.VMESS -> ShareLinkParser.generateVmess(p)
                                    ProtocolType.TROJAN -> ShareLinkParser.generateTrojan(p)
                                    ProtocolType.SHADOWSOCKS -> ShareLinkParser.generateShadowsocks(p)
                                    else -> "vless://${p.uuid}@${p.serverAddress}:${p.serverPort}#${p.name}"
                                }
                            }
                        }
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("Proxy Links", links))
                        Toast.makeText(context, "Exported ${selectedProfiles.size} link(s) to clipboard", Toast.LENGTH_SHORT).show()
                        isMultiSelectMode = false
                        selectedIds.clear()
                    },
                    onCancel = {
                        isMultiSelectMode = false
                        selectedIds.clear()
                    }
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.nav_servers),
                        style = MaterialTheme.typography.headlineLarge,
                        color = OrcaTokens.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        // Test all
                        GlassSurface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(onClick = onTestAll),
                            shape = RoundedCornerShape(14.dp),
                            tint = OrcaTokens.GlassFillElevated,
                            borderWidth = 1.dp
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Refresh,
                                    contentDescription = stringResource(R.string.action_test_all),
                                    tint = OrcaTokens.CyanNeon,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.action_test_all),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = OrcaTokens.CyanNeon,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }

                        // Add Manual
                        GlassSurface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(onClick = onManualAddClick),
                            shape = RoundedCornerShape(14.dp),
                            tint = OrcaTokens.GlassFillElevated,
                            borderWidth = 1.dp
                        ) {
                            Box(modifier = Modifier.padding(8.dp)) {
                                Icon(
                                    imageVector = Icons.Filled.Add,
                                    contentDescription = stringResource(R.string.action_add),
                                    tint = OrcaTokens.VioletElectric,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Search Bar
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text(stringResource(R.string.search_servers), color = OrcaTokens.TextTertiary) },
                leadingIcon = {
                    Icon(imageVector = Icons.Filled.Search, contentDescription = null, tint = OrcaTokens.TextSecondary)
                },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = OrcaTokens.VioletElectric,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.15f),
                    focusedTextColor = OrcaTokens.TextPrimary,
                    unfocusedTextColor = OrcaTokens.TextPrimary
                ),
                singleLine = true
            )
        }

        // Group Mode Selector Pill (Subscription / Country / Protocol)
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(OrcaTokens.GlassFillElevated)
                    .border(0.8.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val modes = listOf(
                    ServerGroupMode.SUBSCRIPTION to (if (isPersian) "بر اساس اشتراک" else "Subscription"),
                    ServerGroupMode.COUNTRY to (if (isPersian) "بر اساس کشور" else "Country"),
                    ServerGroupMode.PROTOCOL to (if (isPersian) "بر اساس پروتکل" else "Protocol")
                )
                modes.forEach { (mode, label) ->
                    val selected = groupMode == mode
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selected) OrcaTokens.CyanNeon.copy(alpha = 0.22f) else Color.Transparent)
                            .clickable { groupMode = mode }
                            .padding(vertical = 8.dp)
                            .testTag("group_mode_${mode.name.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) OrcaTokens.CyanNeon else OrcaTokens.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Dynamic Country Filter Chips Row
        if (countryFilterOptions.size > 1) {
            item {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    item {
                        FilterChipPill(
                            label = if (isPersian) "همه کشورها" else "All Countries",
                            selected = selectedCountryFilter == null,
                            onClick = { selectedCountryFilter = null }
                        )
                    }
                    items(countryFilterOptions, key = { it.second }) { (flag, code, count) ->
                        FilterChipPill(
                            label = "$flag $code ($count)",
                            selected = selectedCountryFilter == code,
                            onClick = {
                                selectedCountryFilter = if (selectedCountryFilter == code) null else code
                            }
                        )
                    }
                }
            }
        }

        // Protocol & Sort Filter Chips Row
        item {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                item {
                    FilterChipPill(
                        label = stringResource(R.string.tab_all),
                        selected = selectedProtocolFilter == null && selectedCountryFilter == null && !showOnlyFavorites && !sortByPing,
                        onClick = {
                            selectedProtocolFilter = null
                            selectedCountryFilter = null
                            showOnlyFavorites = false
                            sortByPing = false
                        }
                    )
                }
                item {
                    FilterChipPill(
                        label = if (sortByPing) "⚡ Best Ping" else "⚡ Ping Sort",
                        selected = sortByPing,
                        onClick = { sortByPing = !sortByPing }
                    )
                }
                item {
                    FilterChipPill(
                        label = "★ Favorites",
                        selected = showOnlyFavorites,
                        onClick = { showOnlyFavorites = !showOnlyFavorites }
                    )
                }
                items(listOf(ProtocolType.VLESS, ProtocolType.VMESS, ProtocolType.TROJAN, ProtocolType.SHADOWSOCKS, ProtocolType.HYSTERIA2)) { proto ->
                    FilterChipPill(
                        label = proto.name,
                        selected = selectedProtocolFilter == proto,
                        onClick = {
                            selectedProtocolFilter = if (selectedProtocolFilter == proto) null else proto
                        }
                    )
                }
            }
        }

        // Quick Import Actions
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                GlassSurface(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(onClick = onImportClipboard),
                    shape = RoundedCornerShape(16.dp),
                    tint = OrcaTokens.GlassFill,
                    borderWidth = 1.dp
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ContentPaste,
                            contentDescription = null,
                            tint = OrcaTokens.VioletNeon,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.action_import_clip),
                            style = MaterialTheme.typography.bodySmall,
                            color = OrcaTokens.TextPrimary
                        )
                    }
                }

                GlassSurface(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(onClick = onAddClick),
                    shape = RoundedCornerShape(16.dp),
                    tint = OrcaTokens.GlassFill,
                    borderWidth = 1.dp
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.QrCodeScanner,
                            contentDescription = null,
                            tint = OrcaTokens.CyanNeon,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.action_scan_qr),
                            style = MaterialTheme.typography.bodySmall,
                            color = OrcaTokens.TextPrimary
                        )
                    }
                }
            }
        }

        // Server Cards List
        if (filteredProfiles.isEmpty()) {
            item {
                Spacer(modifier = Modifier.height(30.dp))
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = stringResource(R.string.no_servers_found),
                        style = MaterialTheme.typography.titleMedium,
                        color = OrcaTokens.TextSecondary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.no_servers_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = OrcaTokens.TextTertiary,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            groupedEntries.forEach { (groupKey, groupTitle, groupList) ->
                val isCollapsed = collapsedGroups[groupKey] == true

                item(key = "header_$groupKey") {
                    GlassSurface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp, bottom = 4.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                collapsedGroups[groupKey] = !isCollapsed
                            },
                        shape = RoundedCornerShape(14.dp),
                        tint = if (groupMode == ServerGroupMode.SUBSCRIPTION && groupKey != "sub_direct") {
                            OrcaTokens.VioletElectric.copy(alpha = 0.22f)
                        } else {
                            Color.White.copy(alpha = 0.06f)
                        },
                        borderWidth = 0.8.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = when (groupMode) {
                                        ServerGroupMode.SUBSCRIPTION -> if (groupKey != "sub_direct") Icons.Filled.RssFeed else Icons.Filled.CheckCircle
                                        else -> Icons.Filled.CheckCircle
                                    },
                                    contentDescription = null,
                                    tint = if (groupKey != "sub_direct") OrcaTokens.CyanNeon else OrcaTokens.VioletElectric,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = groupTitle,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = OrcaTokens.TextPrimary
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = if (isPersian) "${groupList.size} سرور" else "${groupList.size} nodes",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = OrcaTokens.CyanNeon,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Icon(
                                    imageVector = if (isCollapsed) Icons.Filled.ExpandMore else Icons.Filled.ExpandLess,
                                    contentDescription = if (isCollapsed) "Expand" else "Collapse",
                                    tint = OrcaTokens.TextSecondary,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                if (!isCollapsed) {
                    items(groupList, key = { it.id }) { profile ->
                        val isSelected = profile.id in selectedIds
                        val isActiveNode = profile.id == activeProfileId

                        AnimatedVisibility(visible = true) {
                            ServerCardItem(
                                profile = profile,
                                isActive = isActiveNode,
                                isMultiSelect = isMultiSelectMode,
                                isSelected = isSelected,
                                onClick = {
                                    if (isMultiSelectMode) {
                                        if (isSelected) selectedIds.remove(profile.id) else selectedIds.add(profile.id)
                                    } else {
                                        onSelectActiveProfile(profile)
                                    }
                                },
                                onLongClick = {
                                    if (!isMultiSelectMode) {
                                        isMultiSelectMode = true
                                        selectedIds.add(profile.id)
                                    }
                                },
                                onToggleFavorite = { onToggleFavorite(profile) },
                                onEdit = { editingProfile = profile },
                                onShowQr = { qrCodeProfile = profile },
                                onDelete = { onDeleteProfile(profile) },
                                onTestPing = { onTestProfile(profile) },
                                isPersian = isPersian
                            )
                        }
                    }
                }
            }
        }
    }
}
}
}

@Composable
private fun FilterChipPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    GlassSurface(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        tint = if (selected) OrcaTokens.GlassFillElevated else OrcaTokens.GlassFill,
        borderWidth = if (selected) 1.5.dp else 0.5.dp
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
            style = MaterialTheme.typography.labelSmall,
            color = if (selected) OrcaTokens.CyanNeon else OrcaTokens.TextSecondary,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
        )
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun ServerCardItem(
    profile: Profile,
    isActive: Boolean,
    isMultiSelect: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onToggleFavorite: () -> Unit,
    onEdit: () -> Unit,
    onShowQr: () -> Unit,
    onDelete: () -> Unit,
    onTestPing: () -> Unit = {},
    isPersian: Boolean = false
) {
    val flagAndCode = CountryDetector.detectFlagAndCode(profile.name, profile.serverAddress)

    GlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            ),
        shape = RoundedCornerShape(22.dp),
        tint = if (isActive) OrcaTokens.CyanNeon.copy(alpha = 0.14f) else OrcaTokens.GlassFill,
        borderBrush = if (isActive) OrcaTokens.ConnectedStrokeGradient else OrcaTokens.GlassStrokeGradient,
        borderWidth = if (isActive || isSelected) 1.5.dp else 1.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Checkbox for multi-select
            if (isMultiSelect) {
                Icon(
                    imageVector = if (isSelected) Icons.Filled.CheckCircle else Icons.Filled.RadioButtonUnchecked,
                    contentDescription = null,
                    tint = if (isSelected) OrcaTokens.CyanNeon else OrcaTokens.TextTertiary,
                    modifier = Modifier
                        .size(22.dp)
                        .padding(end = 6.dp)
                )
            }

            // Flag and Name
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.06f))
                        .border(0.8.dp, if (isActive) OrcaTokens.MintNeon.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.12f), RoundedCornerShape(12.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = flagAndCode.first, fontSize = 20.sp)
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = profile.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = OrcaTokens.TextPrimary,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (isActive) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(OrcaTokens.MintNeon.copy(alpha = 0.18f))
                                    .padding(horizontal = 6.dp, vertical = 1.dp)
                            ) {
                                Text(
                                    text = if (isPersian) "فعال" else "ACTIVE",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = OrcaTokens.MintNeon,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 9.sp
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(OrcaTokens.VioletNeon.copy(alpha = 0.2f))
                                .padding(horizontal = 5.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = profile.protocol.name,
                                style = MaterialTheme.typography.labelSmall,
                                color = OrcaTokens.VioletElectric,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp
                            )
                        }
                        Text(
                            text = " • ${formatTransportDisplay(profile.transport)} • ${profile.serverPort}",
                            style = MaterialTheme.typography.labelSmall,
                            color = OrcaTokens.TextTertiary
                        )
                    }
                }
            }

            // Latency & Quick Actions
            Row(verticalAlignment = Alignment.CenterVertically) {
                val displayDelay = if (profile.realDelayMs > 0) profile.realDelayMs else profile.pingMs
                val (pingText, pingColor) = when {
                    profile.realDelayMs > 0 && profile.realDelayMs < 150 -> "${profile.realDelayMs} ms" to OrcaTokens.MintNeon
                    profile.realDelayMs > 0 && profile.realDelayMs < 350 -> "${profile.realDelayMs} ms" to OrcaTokens.CyanNeon
                    profile.realDelayMs > 0 -> "${profile.realDelayMs} ms" to OrcaTokens.AmberNeon
                    profile.pingMs > 0 && profile.realDelayMs == -1 -> "${profile.pingMs} ms !" to OrcaTokens.AmberNeon
                    displayDelay > 0 && displayDelay < 150 -> "${displayDelay} ms" to OrcaTokens.MintNeon
                    displayDelay > 0 -> "${displayDelay} ms" to OrcaTokens.CyanNeon
                    profile.pingMs == -1 -> (if (isPersian) "قطع" else "Timeout") to OrcaTokens.RoseNeon
                    else -> "--" to OrcaTokens.TextTertiary
                }

                GlassSurface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onTestPing),
                    shape = RoundedCornerShape(10.dp),
                    tint = pingColor.copy(alpha = 0.14f),
                    borderBrush = Brush.horizontalGradient(
                        listOf(pingColor.copy(alpha = 0.45f), pingColor.copy(alpha = 0.2f))
                    ),
                    borderWidth = 0.7.dp
                ) {
                    Text(
                        text = pingText,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = pingColor,
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.width(4.dp))

                IconButton(onClick = onShowQr, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Filled.QrCode,
                        contentDescription = "QR Code",
                        tint = OrcaTokens.CyanNeon,
                        modifier = Modifier.size(17.dp)
                    )
                }

                IconButton(onClick = onEdit, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Filled.Edit,
                        contentDescription = "Edit",
                        tint = OrcaTokens.VioletElectric,
                        modifier = Modifier.size(17.dp)
                    )
                }

                IconButton(onClick = onToggleFavorite, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = if (profile.isFavorite) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        contentDescription = "Favorite",
                        tint = if (profile.isFavorite) OrcaTokens.MagentaNeon else OrcaTokens.TextTertiary,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }
    }
}
