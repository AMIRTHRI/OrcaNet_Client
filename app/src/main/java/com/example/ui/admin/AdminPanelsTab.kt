package com.example.ui.admin

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.data.license.LicenseManager
import com.example.data.panel.PanelAccountEntity
import com.example.data.panel.PanelAuthMode
import com.example.data.panel.PanelType
import com.example.data.panel.PanelUserSummary
import com.example.ui.components.DialogSurface
import com.example.ui.components.GlassSurface
import com.example.ui.theme.OrcaTokens

@Composable
fun AdminPanelsTab(
    isPersian: Boolean,
    panels: List<PanelAccountEntity>,
    selectedPanelId: String?,
    panelUsersMap: Map<String, List<PanelUserSummary>>,
    isBusy: Boolean,
    onSelectPanel: (String?) -> Unit,
    onRefreshAll: () -> Unit,
    onRefreshPanel: (PanelAccountEntity) -> Unit,
    onSavePanel: (PanelAccountEntity) -> Unit,
    onBulkImport: (String) -> Unit,
    onDeletePanel: (String) -> Unit,
    onResetUserTraffic: (PanelAccountEntity, String) -> Unit,
    onToggleUserStatus: (PanelAccountEntity, PanelUserSummary) -> Unit = { _, _ -> },
    onDeletePanelUser: (PanelAccountEntity, PanelUserSummary) -> Unit,
    onCreateFromUser: (PanelAccountEntity, PanelUserSummary) -> Unit
) {
    var showAddDialog by remember { mutableStateOf(false) }
    var showBulkDialog by remember { mutableStateOf(false) }
    var editingPanel by remember { mutableStateOf<PanelAccountEntity?>(null) }
    var userSearchQuery by remember { mutableStateOf("") }
    var showAllUsers by remember { mutableStateOf(false) }
    val context = LocalContext.current

    val totalUsersAll = panels.sumOf { it.totalUsers }
    val activeUsersAll = panels.sumOf { it.activeUsers }
    val totalUsedAll = panels.sumOf { it.usedTrafficBytes }
    val totalAllocatedAll = panels.sumOf { it.allocatedTrafficBytes }

    if (showAddDialog) {
        PanelEditorDialog(
            isPersian = isPersian,
            initial = editingPanel,
            onDismiss = {
                showAddDialog = false
                editingPanel = null
            },
            onSave = { panel ->
                onSavePanel(panel)
                showAddDialog = false
                editingPanel = null
            }
        )
    }

    if (showBulkDialog) {
        BulkImportPanelsDialog(
            isPersian = isPersian,
            onDismiss = { showBulkDialog = false },
            onImport = { raw ->
                onBulkImport(raw)
                showBulkDialog = false
            }
        )
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        // Aggregated Multi-Panel Bandwidth & Capacity Banner
        GlassSurface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            tint = OrcaTokens.GlassFillElevated,
            borderBrush = OrcaTokens.GlassStrokeActive,
            borderWidth = 1.dp
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = if (isPersian) "تجمیع ترافیک ${panels.size} پنل" else "Aggregated ${panels.size} Panel(s)",
                            style = MaterialTheme.typography.titleSmall,
                            color = OrcaTokens.TextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (isPersian) {
                                "کاربران: $activeUsersAll فعال از $totalUsersAll • مصرف کل: ${LicenseManager.formatBytes(totalUsedAll)}"
                            } else {
                                "Users: $activeUsersAll/$totalUsersAll active • Total Used: ${LicenseManager.formatBytes(totalUsedAll)}"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = OrcaTokens.MintNeon
                        )
                    }
                    IconButton(
                        onClick = onRefreshAll,
                        enabled = !isBusy,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("admin_refresh_all_panels_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = if (isPersian) "بروزرسانی پنل‌ها" else "Refresh panels",
                            tint = OrcaTokens.CyanNeon
                        )
                    }
                }
                if (totalAllocatedAll > 0L) {
                    val ratio = (totalUsedAll.toFloat() / totalAllocatedAll.toFloat()).coerceIn(0f, 1f)
                    LinearProgressIndicator(
                        progress = { ratio },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = OrcaTokens.CyanNeon,
                        trackColor = Color.White.copy(alpha = 0.08f)
                    )
                    Text(
                        text = if (isPersian) "مجموع حجم تخصیص داده شده: ${LicenseManager.formatBytes(totalAllocatedAll)}" else "Allocated Quota: ${LicenseManager.formatBytes(totalAllocatedAll)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = OrcaTokens.TextSecondary
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = {
                    editingPanel = null
                    showAddDialog = true
                },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("admin_add_panel_btn"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = OrcaTokens.VioletNeon)
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (isPersian) "افزودن پنل" else "Add Panel", fontWeight = FontWeight.Bold, color = Color.White)
            }
            OutlinedButton(
                onClick = { showBulkDialog = true },
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("admin_bulk_import_panels_btn"),
                shape = RoundedCornerShape(14.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, OrcaTokens.CyanNeon.copy(alpha = 0.6f))
            ) {
                Icon(Icons.Filled.FileUpload, contentDescription = null, tint = OrcaTokens.CyanNeon, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (isPersian) "ایمپورت گروهی" else "Bulk Import", color = OrcaTokens.CyanNeon, fontWeight = FontWeight.SemiBold)
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        if (panels.isEmpty()) {
            GlassSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                tint = OrcaTokens.GlassFill,
                borderWidth = 1.dp
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = if (isPersian) "هنوز پنلی متصل نشده است" else "No VPN Panels Connected Yet",
                        style = MaterialTheme.typography.titleSmall,
                        color = OrcaTokens.TextPrimary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (isPersian) {
                            "از «ایمپورت گروهی» می‌توانید لیست پنل‌های پاسارگارد، ربکا، سنایی، علیرضا، مرزبان و یوپنل را یکجا با نام کاربری و رمز یا API Token اضافه کنید و حجم و کاربران هرکدام را ببینید."
                        } else {
                            "Tap 'Add Panel' or 'Bulk Import' to connect PasarGuard, Rebecca, 3x-ui, Alireza, Marzban, or YouPanel."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = OrcaTokens.TextSecondary
                    )
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 12.dp)
            ) {
                items(panels, key = { it.id }) { panel ->
                    val isExpanded = selectedPanelId == panel.id
                    val users = panelUsersMap[panel.id].orEmpty()
                    GlassSurface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { onSelectPanel(if (isExpanded) null else panel.id) },
                        shape = RoundedCornerShape(18.dp),
                        tint = if (isExpanded) OrcaTokens.GlassFillElevated else OrcaTokens.GlassFill,
                        borderBrush = if (panel.lastStatusOk) OrcaTokens.ConnectedStrokeGradient else OrcaTokens.GlassStrokeGradient,
                        borderWidth = 1.dp
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(CircleShape)
                                            .background((if (panel.lastStatusOk) OrcaTokens.MintNeon else OrcaTokens.AmberNeon).copy(alpha = 0.16f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.Dns,
                                            contentDescription = null,
                                            tint = if (panel.lastStatusOk) OrcaTokens.MintNeon else OrcaTokens.AmberNeon,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column {
                                        Text(
                                            text = panel.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = OrcaTokens.TextPrimary,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${if (isPersian) panel.resolvedType().faName else panel.resolvedType().displayName} • ${panel.baseUrl}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = OrcaTokens.TextSecondary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                Row {
                                    IconButton(
                                        onClick = { onRefreshPanel(panel) },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(Icons.Filled.Refresh, contentDescription = "Sync panel", tint = OrcaTokens.CyanNeon, modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(
                                        onClick = { onDeletePanel(panel.id) },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(Icons.Filled.Delete, contentDescription = "Delete panel", tint = OrcaTokens.RoseNeon, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Filled.People, contentDescription = null, tint = OrcaTokens.CyanNeon, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = if (isPersian) "${panel.activeUsers}/${panel.totalUsers} کاربر (${panel.onlineUsers} آنلاین)" else "${panel.activeUsers}/${panel.totalUsers} users",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = OrcaTokens.TextPrimary
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Filled.Speed, contentDescription = null, tint = OrcaTokens.MintNeon, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = if (isPersian) "مصرف: ${LicenseManager.formatBytes(panel.usedTrafficBytes)}" else "Used: ${LicenseManager.formatBytes(panel.usedTrafficBytes)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = OrcaTokens.MintNeon
                                    )
                                }
                            }

                            if (panel.allocatedTrafficBytes > 0L) {
                                Spacer(modifier = Modifier.height(6.dp))
                                val prog = (panel.usedTrafficBytes.toFloat() / panel.allocatedTrafficBytes.toFloat()).coerceIn(0f, 1f)
                                LinearProgressIndicator(
                                    progress = { prog },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(5.dp)
                                        .clip(RoundedCornerShape(4.dp)),
                                    color = OrcaTokens.VioletElectric,
                                    trackColor = Color.White.copy(alpha = 0.08f)
                                )
                                Text(
                                    text = if (isPersian) "حجم تخصیصی پنل: ${LicenseManager.formatBytes(panel.allocatedTrafficBytes)}" else "Allocated: ${LicenseManager.formatBytes(panel.allocatedTrafficBytes)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = OrcaTokens.TextTertiary
                                )
                            }

                            if (panel.lastError.isNotBlank()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = panel.lastError,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = OrcaTokens.RoseNeon,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            if (isExpanded) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (isPersian) "کاربران روی این پنل (${users.size})" else "Panel Users (${users.size})",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = OrcaTokens.CyanNeon,
                                        fontWeight = FontWeight.Bold
                                    )
                                    TextButton(
                                        onClick = {
                                            editingPanel = panel
                                            showAddDialog = true
                                        }
                                    ) {
                                        Text(if (isPersian) "ویرایش پنل" else "Edit", color = OrcaTokens.VioletElectric, fontSize = 12.sp)
                                    }
                                }

                                if (users.isEmpty()) {
                                    Text(
                                        text = if (isPersian) "برای دیدن لیست کاربران، آیکون رفرش بالا را بزنید." else "Tap refresh to load panel users.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = OrcaTokens.TextTertiary
                                    )
                                } else {
                                    val filteredUsers = if (userSearchQuery.isBlank()) users else users.filter {
                                        it.username.contains(userSearchQuery, ignoreCase = true) ||
                                            it.inboundTag.contains(userSearchQuery, ignoreCase = true)
                                    }
                                    val visibleUsers = if (showAllUsers) filteredUsers else filteredUsers.take(30)

                                    OutlinedTextField(
                                        value = userSearchQuery,
                                        onValueChange = { userSearchQuery = it },
                                        placeholder = {
                                            Text(
                                                if (isPersian) "جستجوی کاربر یا اینباند…" else "Search user or inbound…",
                                                fontSize = 12.sp,
                                                color = OrcaTokens.TextTertiary
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(Icons.Filled.Search, contentDescription = null, tint = OrcaTokens.CyanNeon, modifier = Modifier.size(16.dp))
                                        },
                                        singleLine = true,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(bottom = 6.dp)
                                            .testTag("admin_panel_user_search"),
                                        shape = RoundedCornerShape(12.dp)
                                    )

                                    visibleUsers.forEach { user ->
                                        val isActive = user.status.equals("active", ignoreCase = true)
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 3.dp)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(Color.White.copy(alpha = 0.05f))
                                                .padding(horizontal = 10.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "${user.username} • ${user.status}" + if (user.onlineCount > 0) " ●" else "",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = if (isActive) OrcaTokens.TextPrimary else OrcaTokens.RoseNeon,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "${LicenseManager.formatBytes(user.usedTrafficBytes)} / ${LicenseManager.formatBytes(user.dataLimitBytes)}" +
                                                        (if (user.maxDevices > 0) " • ${user.maxDevices} dev" else "") +
                                                        (if (user.inboundTag.isNotBlank()) " • ${user.inboundTag}" else ""),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = OrcaTokens.TextTertiary
                                                )
                                            }
                                            Row {
                                                if (user.subscriptionUrl.isNotBlank() || user.links.isNotEmpty()) {
                                                    IconButton(
                                                        onClick = {
                                                            val sub = user.subscriptionUrl.ifBlank { user.links.firstOrNull().orEmpty() }
                                                            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                            cb.setPrimaryClip(ClipData.newPlainText("Sub", sub))
                                                            Toast.makeText(context, "کپی شد", Toast.LENGTH_SHORT).show()
                                                        },
                                                        modifier = Modifier.size(48.dp)
                                                    ) {
                                                        Icon(Icons.Filled.ContentCopy, contentDescription = "Copy link", tint = OrcaTokens.CyanNeon, modifier = Modifier.size(16.dp))
                                                    }
                                                }
                                                IconButton(
                                                    onClick = { onToggleUserStatus(panel, user) },
                                                    modifier = Modifier.size(48.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = if (isActive) Icons.Filled.Block else Icons.Filled.CheckCircle,
                                                        contentDescription = if (isActive) "Disable user" else "Enable user",
                                                        tint = if (isActive) OrcaTokens.AmberNeon else OrcaTokens.MintNeon,
                                                        modifier = Modifier.size(17.dp)
                                                    )
                                                }
                                                IconButton(
                                                    onClick = { onCreateFromUser(panel, user) },
                                                    modifier = Modifier.size(48.dp)
                                                ) {
                                                    Icon(Icons.Filled.Add, contentDescription = "Create license", tint = OrcaTokens.MintNeon, modifier = Modifier.size(17.dp))
                                                }
                                                IconButton(
                                                    onClick = { onResetUserTraffic(panel, user.username) },
                                                    modifier = Modifier.size(48.dp)
                                                ) {
                                                    Icon(Icons.Filled.RestartAlt, contentDescription = "Reset traffic", tint = OrcaTokens.AmberNeon, modifier = Modifier.size(17.dp))
                                                }
                                                IconButton(
                                                    onClick = { onDeletePanelUser(panel, user) },
                                                    modifier = Modifier.size(48.dp)
                                                ) {
                                                    Icon(Icons.Filled.Delete, contentDescription = "Delete panel user", tint = OrcaTokens.RoseNeon, modifier = Modifier.size(16.dp))
                                                }
                                            }
                                        }
                                    }

                                    if (filteredUsers.size > 30) {
                                        TextButton(
                                            onClick = { showAllUsers = !showAllUsers },
                                            modifier = Modifier.fillMaxWidth().height(48.dp)
                                        ) {
                                            Text(
                                                text = if (showAllUsers) {
                                                    if (isPersian) "نمایش کمتر" else "Show Fewer"
                                                } else {
                                                    if (isPersian) "نمایش همه ${filteredUsers.size} کاربر" else "Show All ${filteredUsers.size} Users"
                                                },
                                                color = OrcaTokens.CyanNeon,
                                                fontSize = 12.sp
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
    }
}

@Composable
private fun PanelEditorDialog(
    isPersian: Boolean,
    initial: PanelAccountEntity?,
    onDismiss: () -> Unit,
    onSave: (PanelAccountEntity) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var selectedType by remember { mutableStateOf(initial?.resolvedType() ?: PanelType.PASARGUARD) }
    var baseUrl by remember { mutableStateOf(initial?.baseUrl ?: "") }
    var authMode by remember { mutableStateOf(initial?.resolvedAuthMode() ?: PanelAuthMode.PASSWORD) }
    var username by remember { mutableStateOf(initial?.username ?: "") }
    var secret by remember { mutableStateOf(initial?.secret ?: "") }
    var webBasePath by remember { mutableStateOf(initial?.webBasePath ?: "") }
    var subBase by remember { mutableStateOf(initial?.subscriptionBaseUrl ?: "") }
    var allowInsecureTls by remember { mutableStateOf(initial?.allowInsecureTls ?: false) }

    Dialog(onDismissRequest = onDismiss) {
        DialogSurface(modifier = Modifier.fillMaxWidth().padding(8.dp), shape = RoundedCornerShape(22.dp)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (isPersian) "تنظیمات اتصال به پنل" else "Connect VPN Panel",
                    style = MaterialTheme.typography.titleLarge,
                    color = OrcaTokens.TextPrimary,
                    fontWeight = FontWeight.Bold
                )

                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PanelType.entries.forEach { t ->
                        val active = selectedType == t
                        Box(
                            modifier = Modifier
                                .height(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (active) OrcaTokens.VioletNeon.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.05f))
                                .border(1.dp, if (active) OrcaTokens.VioletNeon else Color.White.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
                                .clickable { selectedType = t }
                                .padding(horizontal = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (isPersian) t.faName else t.displayName,
                                color = if (active) OrcaTokens.TextPrimary else OrcaTokens.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(if (isPersian) "نام پنل (مثلاً پاسارگارد VIP)" else "Panel Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text(if (isPersian) "آدرس پنل (https://domain:port/subpath/)" else "Panel URL") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PanelAuthMode.entries.forEach { mode ->
                        val active = authMode == mode
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (active) OrcaTokens.CyanNeon.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.05f))
                                .clickable { authMode = mode },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (mode == PanelAuthMode.PASSWORD) (if (isPersian) "یوزر و پسورد" else "User/Pass") else "API Token",
                                color = if (active) OrcaTokens.CyanNeon else OrcaTokens.TextSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }

                if (authMode == PanelAuthMode.PASSWORD) {
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text(if (isPersian) "نام کاربری پنل" else "Username") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                OutlinedTextField(
                    value = secret,
                    onValueChange = { secret = it },
                    label = {
                        Text(
                            if (authMode == PanelAuthMode.PASSWORD) (if (isPersian) "رمز عبور پنل" else "Password")
                            else "API Bearer Token"
                        )
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = webBasePath,
                    onValueChange = { webBasePath = it },
                    label = { Text(if (isPersian) "مسیر مخفی پنل / WebBasePath (اختیاری، مثلاً /abc)" else "WebBasePath (optional, e.g. /abc)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("panel_editor_web_base_path")
                )
                OutlinedTextField(
                    value = subBase,
                    onValueChange = { subBase = it },
                    label = { Text(if (isPersian) "دامنه ساب دلخواه (اختیاری)" else "Custom Sub Base URL (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White.copy(alpha = 0.04f))
                        .clickable { allowInsecureTls = !allowInsecureTls }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isPersian) "اجازه SSL ناامن (گواهی Self-Signed)" else "Allow Insecure SSL (Self-Signed Cert)",
                            style = MaterialTheme.typography.labelMedium,
                            color = OrcaTokens.TextPrimary,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = if (isPersian) "برای پنل‌های IP یا دارای گواهی SSL شخصی فعال کنید" else "Enable if panel uses IP or self-signed TLS",
                            style = MaterialTheme.typography.labelSmall,
                            color = OrcaTokens.TextTertiary
                        )
                    }
                    Switch(
                        checked = allowInsecureTls,
                        onCheckedChange = { allowInsecureTls = it },
                        modifier = Modifier.testTag("panel_editor_insecure_tls_switch"),
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = OrcaTokens.AmberNeon
                        )
                    )
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss, modifier = Modifier.height(48.dp)) {
                        Text(if (isPersian) "انصراف" else "Cancel", color = OrcaTokens.TextSecondary)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            onSave(
                                (initial ?: PanelAccountEntity(name = name, baseUrl = baseUrl)).copy(
                                    name = name.trim().ifBlank { selectedType.faName },
                                    panelType = selectedType.name,
                                    baseUrl = baseUrl.trim(),
                                    webBasePath = webBasePath.trim(),
                                    authMode = authMode.name,
                                    username = username.trim(),
                                    secret = secret.trim(),
                                    subscriptionBaseUrl = subBase.trim(),
                                    allowInsecureTls = allowInsecureTls
                                )
                            )
                        },
                        enabled = baseUrl.isNotBlank() && secret.isNotBlank(),
                        modifier = Modifier.height(48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = OrcaTokens.VioletNeon)
                    ) {
                        Text(if (isPersian) "ذخیره و اتصال" else "Save & Connect", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun BulkImportPanelsDialog(
    isPersian: Boolean,
    onDismiss: () -> Unit,
    onImport: (String) -> Unit
) {
    var raw by remember { mutableStateOf("") }
    Dialog(onDismissRequest = onDismiss) {
        DialogSurface(modifier = Modifier.fillMaxWidth().padding(8.dp), shape = RoundedCornerShape(22.dp)) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = if (isPersian) "ایمپورت گروهی پنل‌ها" else "Bulk Import Panels",
                    style = MaterialTheme.typography.titleLarge,
                    color = OrcaTokens.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = if (isPersian) {
                        "متن شامل نام پنل، آدرس (https://...)، یوزرنیم و پسورد چند پنل را یکجا اینجا بچسبانید تا همه خودکار شناخته و متصل شوند:"
                    } else {
                        "Paste multiple panel blocks (name, URL, username, password):"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = OrcaTokens.TextSecondary
                )
                OutlinedTextField(
                    value = raw,
                    onValueChange = { raw = it },
                    minLines = 6,
                    maxLines = 10,
                    modifier = Modifier.fillMaxWidth().testTag("admin_bulk_panels_input")
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss, modifier = Modifier.height(48.dp)) {
                        Text(if (isPersian) "بستن" else "Cancel", color = OrcaTokens.TextSecondary)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = { onImport(raw) },
                        enabled = raw.isNotBlank(),
                        modifier = Modifier.height(48.dp).testTag("admin_bulk_panels_submit"),
                        colors = ButtonDefaults.buttonColors(containerColor = OrcaTokens.CyanNeon)
                    ) {
                        Text(if (isPersian) "تشخیص و اتصال" else "Import All", color = OrcaTokens.BgVoid, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
