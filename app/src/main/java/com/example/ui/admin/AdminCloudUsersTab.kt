package com.example.ui.admin

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Dns
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.RssFeed
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.remote.AdminEmailRecord
import com.example.data.remote.CloudProfile
import com.example.data.remote.CloudSubscription
import com.example.data.remote.CloudSyncRepository
import com.example.data.remote.EmailGrant
import com.example.data.remote.UserAccount
import com.example.ui.components.GlassSurface
import com.example.ui.theme.OrcaTokens
import com.example.ui.viewmodel.CloudUiState

@Composable
fun AdminCloudUsersTab(
    isPersian: Boolean,
    usersState: CloudUiState<List<UserAccount>>,
    grantsState: CloudUiState<List<EmailGrant>>,
    adminEmailsState: CloudUiState<List<AdminEmailRecord>> = CloudUiState.Success(emptyList()),
    selectedTargetUid: String?,
    selectedUserProfiles: List<CloudProfile>,
    selectedUserSubscriptions: List<CloudSubscription>,
    isBusy: Boolean,
    statusMessage: String?,
    statusIsError: Boolean,
    onSelectTargetUser: (String?) -> Unit,
    onAssignToEmail: (targetEmail: String, isSubscription: Boolean, title: String, rawInput: String) -> Unit,
    onDeleteUserProfile: (targetUid: String, profileId: String) -> Unit,
    onDeleteUserSubscription: (targetUid: String, subId: String) -> Unit,
    onClearAllUserConfigs: (targetUid: String, targetEmail: String?) -> Unit = { _, _ -> },
    onDeleteEmailGrant: (grantId: String) -> Unit,
    onAddAdminEmail: (email: String) -> Unit = {},
    onRemoveAdminEmail: (email: String) -> Unit = {},
    onClearStatus: () -> Unit
) {
    var subSection by remember { mutableIntStateOf(0) } // 0 = Users, 1 = Push to Email, 2 = Pending Grants, 3 = Admins
    var searchQuery by remember { mutableStateOf("") }
    var targetEmail by remember { mutableStateOf("") }
    var isSubscriptionMode by remember { mutableStateOf(true) }
    var assignTitle by remember { mutableStateOf("") }
    var assignPayload by remember { mutableStateOf("") }
    var newAdminEmail by remember { mutableStateOf("") }
    var pendingWipeUser by remember { mutableStateOf<UserAccount?>(null) }

    pendingWipeUser?.let { wipeAccount ->
        val wipeUid = wipeAccount.userId.ifBlank { wipeAccount.id }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pendingWipeUser = null },
            containerColor = OrcaTokens.DialogFill,
            title = {
                Text(
                    text = if (isPersian) "پاکسازی کامل سرورهای کاربر؟" else "Clear All Assigned Servers?",
                    color = OrcaTokens.TextPrimary,
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                Text(
                    text = if (isPersian) {
                        "تمام سرورها، اشتراک‌ها و حواله‌های اختصاص‌یافته به «${wipeAccount.email ?: wipeAccount.displayName}» از ابر حذف می‌شوند و با زدن همگام‌سازی روی گوشی کاربر، قبلی‌ها هم پاک شده و برنمی‌گردند."
                    } else {
                        "All cloud servers, subscriptions, and pending email grants for '${wipeAccount.email ?: wipeAccount.displayName}' will be permanently deleted and removed on their next sync."
                    },
                    color = OrcaTokens.TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onClearAllUserConfigs(wipeUid, wipeAccount.email)
                        pendingWipeUser = null
                    },
                    modifier = Modifier.height(48.dp).testTag("admin_confirm_wipe_user_btn"),
                    colors = ButtonDefaults.buttonColors(containerColor = OrcaTokens.RoseNeon)
                ) {
                    Text(if (isPersian) "بله، پاکسازی کامل" else "Yes, Clear All", color = Color.White, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(
                    onClick = { pendingWipeUser = null },
                    modifier = Modifier.height(48.dp)
                ) {
                    Text(if (isPersian) "انصراف" else "Cancel", color = OrcaTokens.TextSecondary)
                }
            }
        )
    }

    val users = (usersState as? CloudUiState.Success)?.data ?: emptyList()
    val grants = (grantsState as? CloudUiState.Success)?.data ?: emptyList()
    val adminEmails = (adminEmailsState as? CloudUiState.Success)?.data ?: emptyList()
    val filteredUsers = remember(users, searchQuery) {
        if (searchQuery.isBlank()) users else {
            val q = searchQuery.trim()
            users.filter {
                it.displayName.contains(q, ignoreCase = true) ||
                    (it.email?.contains(q, ignoreCase = true) == true)
            }
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(OrcaTokens.GlassFillElevated)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf(
                if (isPersian) "کاربران (${users.size})" else "Users (${users.size})",
                if (isPersian) "ارسال ایمیل" else "Push Email",
                if (isPersian) "انتظار (${grants.size})" else "Grants (${grants.size})",
                if (isPersian) "ادمین‌ها (${adminEmails.size + 1})" else "Admins (${adminEmails.size + 1})"
            ).forEachIndexed { idx, label ->
                val selected = subSection == idx
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) OrcaTokens.CyanNeon.copy(alpha = 0.22f) else Color.Transparent)
                        .clickable { subSection = idx }
                        .testTag("admin_cloud_subtab_$idx"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        fontSize = 10.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) OrcaTokens.CyanNeon else OrcaTokens.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        when (subSection) {
            0 -> {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = OrcaTokens.CyanNeon) },
                    placeholder = { Text(if (isPersian) "جستجو با نام یا ایمیل..." else "Search users...") },
                    modifier = Modifier.fillMaxWidth().testTag("admin_user_search_input"),
                    shape = RoundedCornerShape(14.dp)
                )
                if (!statusMessage.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = statusMessage,
                        color = if (statusIsError) OrcaTokens.RoseNeon else OrcaTokens.MintNeon,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.clickable { onClearStatus() }
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                if (usersState is CloudUiState.Loading) {
                    Box(modifier = Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = OrcaTokens.CyanNeon)
                    }
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
                        items(filteredUsers, key = { it.userId.ifBlank { it.id } }) { account ->
                            val uid = account.userId.ifBlank { account.id }
                            val isExpanded = selectedTargetUid == uid
                            GlassSurface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable { onSelectTargetUser(if (isExpanded) null else uid) },
                                shape = RoundedCornerShape(16.dp),
                                tint = if (isExpanded) OrcaTokens.GlassFillElevated else OrcaTokens.GlassFill,
                                borderWidth = 1.dp
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                                            Box(
                                                modifier = Modifier.size(34.dp).clip(CircleShape).background(OrcaTokens.CyanNeon.copy(alpha = 0.14f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(Icons.Filled.Person, contentDescription = null, tint = OrcaTokens.CyanNeon, modifier = Modifier.size(18.dp))
                                            }
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Column {
                                                Text(account.displayName.ifBlank { "OrcaNet User" }, style = MaterialTheme.typography.titleSmall, color = OrcaTokens.TextPrimary)
                                                Text(account.email ?: "No email", style = MaterialTheme.typography.labelSmall, color = OrcaTokens.TextSecondary)
                                            }
                                        }
                                        if (!account.email.isNullOrBlank()) {
                                            Button(
                                                onClick = {
                                                    targetEmail = account.email
                                                    onClearStatus()
                                                    subSection = 1
                                                },
                                                modifier = Modifier.height(44.dp),
                                                colors = ButtonDefaults.buttonColors(containerColor = OrcaTokens.VioletNeon)
                                            ) {
                                                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(14.dp))
                                                Spacer(modifier = Modifier.width(4.dp))
                                                Text(if (isPersian) "ارسال" else "Assign", fontSize = 11.sp, color = Color.White)
                                            }
                                        }
                                    }
                                    if (isExpanded) {
                                        Spacer(modifier = Modifier.height(8.dp))
                                        if (selectedUserSubscriptions.isEmpty() && selectedUserProfiles.isEmpty()) {
                                            Text(
                                                text = if (isPersian) "هیچ سرور یا اشتراکی در فضای ابری این اکانت ثبت نشده است." else "No cloud servers or subscriptions assigned.",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = OrcaTokens.TextTertiary,
                                                modifier = Modifier.padding(vertical = 4.dp)
                                            )
                                        } else {
                                            selectedUserSubscriptions.forEach { sub ->
                                                CloudNodeItemRow(Icons.Filled.RssFeed, OrcaTokens.CyanNeon, sub.name, sub.url) {
                                                    onDeleteUserSubscription(uid, sub.id)
                                                }
                                            }
                                            selectedUserProfiles.forEach { node ->
                                                CloudNodeItemRow(Icons.Filled.Dns, OrcaTokens.MintNeon, node.name, "${node.protocol} • ${node.serverAddress}:${node.serverPort}") {
                                                    onDeleteUserProfile(uid, node.id)
                                                }
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Button(
                                            onClick = { pendingWipeUser = account },
                                            enabled = !isBusy,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(48.dp)
                                                .testTag("admin_wipe_user_btn_$uid"),
                                            shape = RoundedCornerShape(12.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = OrcaTokens.RoseNeon.copy(alpha = 0.22f)
                                            )
                                        ) {
                                            Icon(Icons.Filled.Delete, contentDescription = null, tint = OrcaTokens.RoseNeon, modifier = Modifier.size(16.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = if (isPersian) "پاکسازی کامل سرورهای این اکانت" else "Clear All Assigned Servers",
                                                color = OrcaTokens.RoseNeon,
                                                fontSize = 12.sp,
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

            1 -> {
                Column(
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = targetEmail,
                        onValueChange = { targetEmail = it; onClearStatus() },
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Filled.Email, contentDescription = null, tint = OrcaTokens.CyanNeon) },
                        label = { Text(if (isPersian) "ایمیل گوگل کاربر" else "Target Google Email") },
                        modifier = Modifier.fillMaxWidth().testTag("admin_email_input")
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(true to (if (isPersian) "لینک اشتراک" else "Sub URL"), false to (if (isPersian) "سرور مستقیم" else "Direct Node")).forEach { (isSub, lbl) ->
                            val selected = isSubscriptionMode == isSub
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected) OrcaTokens.CyanNeon.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.04f))
                                    .border(1.dp, if (selected) OrcaTokens.CyanNeon else Color.White.copy(alpha = 0.12f), RoundedCornerShape(12.dp))
                                    .clickable { isSubscriptionMode = isSub },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(lbl, color = if (selected) OrcaTokens.CyanNeon else OrcaTokens.TextSecondary, fontSize = 12.sp)
                            }
                        }
                    }
                    OutlinedTextField(
                        value = assignTitle,
                        onValueChange = { assignTitle = it },
                        singleLine = true,
                        label = { Text(if (isPersian) "عنوان (اختیاری)" else "Title") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = assignPayload,
                        onValueChange = { assignPayload = it; onClearStatus() },
                        minLines = 3,
                        maxLines = 5,
                        label = { Text(if (isPersian) "لینک اشتراک یا کانفیگ" else "Subscription URL or Config") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (!statusMessage.isNullOrBlank()) {
                        Text(statusMessage, color = if (statusIsError) OrcaTokens.RoseNeon else OrcaTokens.MintNeon, style = MaterialTheme.typography.bodySmall)
                    }
                    Button(
                        onClick = { onAssignToEmail(targetEmail, isSubscriptionMode, assignTitle, assignPayload) },
                        enabled = !isBusy,
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = OrcaTokens.VioletNeon)
                    ) {
                        Text(if (isPersian) "ارسال برای کاربر" else "Push to User", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }

            2 -> {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 12.dp)) {
                    items(grants, key = { it.id }) { grant ->
                        GlassSurface(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), tint = OrcaTokens.GlassFill, borderWidth = 1.dp) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(grant.targetEmail, style = MaterialTheme.typography.titleSmall, color = OrcaTokens.TextPrimary)
                                    Text(
                                        "${grant.title} • ${if (grant.claimed) "دریافت شده" else "در انتظار"}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (grant.claimed) OrcaTokens.MintNeon else OrcaTokens.CyanNeon
                                    )
                                }
                                IconButton(onClick = { onDeleteEmailGrant(grant.id) }, modifier = Modifier.size(48.dp)) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Delete grant", tint = OrcaTokens.RoseNeon)
                                }
                            }
                        }
                    }
                }
            }

            else -> {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedTextField(
                        value = newAdminEmail,
                        onValueChange = {
                            newAdminEmail = it
                            onClearStatus()
                        },
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Filled.PersonAdd, contentDescription = null, tint = OrcaTokens.CyanNeon) },
                        label = { Text(if (isPersian) "جیمیل ادمین جدید" else "New Admin Gmail") },
                        placeholder = { Text("partner@gmail.com") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_add_admin_email_input"),
                        shape = RoundedCornerShape(14.dp)
                    )

                    if (!statusMessage.isNullOrBlank()) {
                        Text(
                            text = statusMessage,
                            color = if (statusIsError) OrcaTokens.RoseNeon else OrcaTokens.MintNeon,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }

                    Button(
                        onClick = {
                            onAddAdminEmail(newAdminEmail)
                            newAdminEmail = ""
                        },
                        enabled = !isBusy && newAdminEmail.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("admin_add_admin_email_btn"),
                        colors = ButtonDefaults.buttonColors(containerColor = OrcaTokens.VioletNeon),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Filled.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp), tint = Color.White)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isPersian) "افزودن دسترسی ادمین" else "Grant Admin Access",
                            color = Color.White,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(bottom = 12.dp)
                    ) {
                        item(key = "primary_root_admin") {
                            GlassSurface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                tint = OrcaTokens.GlassFillElevated,
                                borderWidth = 1.dp
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Filled.AdminPanelSettings, contentDescription = null, tint = OrcaTokens.MintNeon, modifier = Modifier.size(20.dp))
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = CloudSyncRepository.PRIMARY_ADMIN_EMAIL,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = OrcaTokens.TextPrimary,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = if (isPersian) "ادمین اصلی (غیرقابل حذف)" else "Root Admin (Protected)",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = OrcaTokens.MintNeon
                                        )
                                    }
                                }
                            }
                        }

                        items(adminEmails, key = { it.email.ifBlank { it.id } }) { admin ->
                            val emailText = admin.email.ifBlank { admin.id }
                            val isPrimary = emailText.equals(CloudSyncRepository.PRIMARY_ADMIN_EMAIL, ignoreCase = true)
                            if (!isPrimary) {
                                GlassSurface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(14.dp),
                                    tint = OrcaTokens.GlassFill,
                                    borderWidth = 1.dp
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = emailText,
                                                style = MaterialTheme.typography.titleSmall,
                                                color = OrcaTokens.TextPrimary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = if (isPersian) "ادمین همکار" else "Delegated Admin",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = OrcaTokens.CyanNeon
                                            )
                                        }
                                        IconButton(
                                            onClick = { onRemoveAdminEmail(emailText) },
                                            modifier = Modifier
                                                .size(48.dp)
                                                .testTag("remove_admin_$emailText")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Delete,
                                                contentDescription = if (isPersian) "حذف ادمین" else "Remove admin",
                                                tint = OrcaTokens.RoseNeon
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
private fun CloudNodeItemRow(icon: ImageVector, accent: Color, title: String, subtitle: String, onDelete: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White.copy(alpha = 0.05f))
            .padding(start = 10.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Column {
                Text(title, style = MaterialTheme.typography.bodySmall, color = OrcaTokens.TextPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = OrcaTokens.TextTertiary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        IconButton(onClick = onDelete, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Filled.Delete, contentDescription = "Delete item", tint = OrcaTokens.RoseNeon, modifier = Modifier.size(16.dp))
        }
    }
}
