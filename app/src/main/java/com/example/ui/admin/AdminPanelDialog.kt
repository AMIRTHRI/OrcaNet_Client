package com.example.ui.admin

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.preferences.OrcaAppSettings
import com.example.data.remote.AdminEmailRecord
import com.example.data.remote.CloudProfile
import com.example.data.remote.CloudSubscription
import com.example.data.remote.EmailGrant
import com.example.data.remote.UserAccount
import com.example.ui.components.DialogSurface
import com.example.ui.theme.OrcaTokens
import com.example.ui.viewmodel.AdminPanelViewModel
import com.example.ui.viewmodel.CloudUiState

@Composable
fun AdminPanelDialog(
    isPersian: Boolean,
    appSettings: OrcaAppSettings,
    adminPanelViewModel: AdminPanelViewModel,
    usersState: CloudUiState<List<UserAccount>>,
    grantsState: CloudUiState<List<EmailGrant>>,
    adminEmailsState: CloudUiState<List<AdminEmailRecord>> = CloudUiState.Success(emptyList()),
    selectedTargetUid: String?,
    selectedUserProfiles: List<CloudProfile>,
    selectedUserSubscriptions: List<CloudSubscription>,
    isCloudBusy: Boolean,
    cloudStatusMessage: String?,
    cloudStatusIsError: Boolean,
    onSelectTargetUser: (String?) -> Unit,
    onAssignToEmail: (targetEmail: String, isSubscription: Boolean, title: String, rawInput: String) -> Unit,
    onDeleteUserProfile: (targetUid: String, profileId: String) -> Unit,
    onDeleteUserSubscription: (targetUid: String, subId: String) -> Unit,
    onClearAllUserConfigs: (targetUid: String, targetEmail: String?) -> Unit = { _, _ -> },
    onDeleteEmailGrant: (grantId: String) -> Unit,
    onAddAdminEmail: (email: String) -> Unit = {},
    onRemoveAdminEmail: (email: String) -> Unit = {},
    onClearCloudStatus: () -> Unit,
    onDismiss: () -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }

    val panels by adminPanelViewModel.panels.collectAsStateWithLifecycle()
    val licenses by adminPanelViewModel.issuedLicenses.collectAsStateWithLifecycle()
    val selectedPanelId by adminPanelViewModel.selectedPanelId.collectAsStateWithLifecycle()
    val panelUsersMap by adminPanelViewModel.panelUsersMap.collectAsStateWithLifecycle()
    val panelInboundsMap by adminPanelViewModel.panelInboundsMap.collectAsStateWithLifecycle()
    val isPanelBusy by adminPanelViewModel.isBusy.collectAsStateWithLifecycle()
    val panelStatusMsg by adminPanelViewModel.statusMessage.collectAsStateWithLifecycle()
    val panelStatusErr by adminPanelViewModel.statusIsError.collectAsStateWithLifecycle()
    val lastProvisioned by adminPanelViewModel.lastProvisionedResult.collectAsStateWithLifecycle()
    val botInfo by adminPanelViewModel.botInfo.collectAsStateWithLifecycle()
    val isPollingRunning by adminPanelViewModel.isBotPollingRunning.collectAsStateWithLifecycle()
    val botLogs by adminPanelViewModel.botLogs.collectAsStateWithLifecycle()

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 18.dp),
            contentAlignment = Alignment.Center
        ) {
            DialogSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .fillMaxHeight(0.92f)
                    .testTag("admin_panel_dialog"),
                shape = RoundedCornerShape(26.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    // Header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(OrcaTokens.VioletNeon.copy(alpha = 0.22f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.AdminPanelSettings,
                                    contentDescription = null,
                                    tint = OrcaTokens.CyanNeon,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = if (isPersian) "مرکز مدیریت جامع OrcaNet" else "OrcaNet Command Center",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = OrcaTokens.TextPrimary,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = if (isPersian) "مدیریت پنل‌ها • ساخت اکانت • لایسنس • ربات تلگرام" else "Multi-Panel • Provision • Licenses • Telegram Bot",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = OrcaTokens.TextSecondary
                                )
                            }
                        }

                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("admin_panel_close_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = if (isPersian) "بستن" else "Close",
                                tint = OrcaTokens.TextSecondary
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // 5 Scrollable Command Tabs
                    val tabItems = listOf(
                        Triple(0, if (isPersian) "پنل‌ها (${panels.size})" else "Panels (${panels.size})", OrcaTokens.CyanNeon),
                        Triple(1, if (isPersian) "ساخت اکانت" else "Provision", OrcaTokens.MintNeon),
                        Triple(2, if (isPersian) "لایسنس‌ها (${licenses.size})" else "Licenses (${licenses.size})", OrcaTokens.VioletNeon),
                        Triple(3, if (isPersian) "کاربران ابر" else "Cloud Users", OrcaTokens.AmberNeon),
                        Triple(4, if (isPersian) "ربات تلگرام" else "Telegram Bot", OrcaTokens.CyanNeon)
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(OrcaTokens.GlassFillElevated)
                            .border(0.8.dp, OrcaTokens.GlassStrokeActive, RoundedCornerShape(16.dp))
                            .horizontalScroll(rememberScrollState())
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        tabItems.forEach { (idx, label, accent) ->
                            val selected = selectedTab == idx
                            Box(
                                modifier = Modifier
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (selected) accent.copy(alpha = 0.24f) else Color.Transparent)
                                    .clickable { selectedTab = idx }
                                    .padding(horizontal = 14.dp)
                                    .testTag("admin_tab_$idx"),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) accent else OrcaTokens.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    if (!panelStatusMsg.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background((if (panelStatusErr) OrcaTokens.RoseNeon else OrcaTokens.MintNeon).copy(alpha = 0.14f))
                                .clickable { adminPanelViewModel.clearStatus() }
                                .padding(10.dp)
                        ) {
                            Text(
                                text = panelStatusMsg.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (panelStatusErr) OrcaTokens.RoseNeon else OrcaTokens.MintNeon
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    when (selectedTab) {
                        0 -> AdminPanelsTab(
                            isPersian = isPersian,
                            panels = panels,
                            selectedPanelId = selectedPanelId,
                            panelUsersMap = panelUsersMap,
                            isBusy = isPanelBusy,
                            onSelectPanel = { adminPanelViewModel.selectPanel(it) },
                            onRefreshAll = { adminPanelViewModel.refreshAllPanels() },
                            onRefreshPanel = { adminPanelViewModel.refreshPanel(it) },
                            onSavePanel = { adminPanelViewModel.savePanel(it) },
                            onBulkImport = { adminPanelViewModel.bulkImportPanels(it) },
                            onDeletePanel = { adminPanelViewModel.deletePanel(it) },
                            onResetUserTraffic = { p, u -> adminPanelViewModel.resetPanelUserTraffic(p, u) },
                            onToggleUserStatus = { p, u -> adminPanelViewModel.togglePanelUserStatus(p, u) },
                            onDeletePanelUser = { p, u -> adminPanelViewModel.deletePanelUser(p, u) },
                            onCreateFromUser = { p, u ->
                                val sub = u.subscriptionUrl.ifBlank { u.links.firstOrNull().orEmpty() }
                                val gb = if (u.dataLimitBytes > 0L) u.dataLimitBytes.toDouble() / (1024.0 * 1024.0 * 1024.0) else 0.0
                                adminPanelViewModel.generateStandaloneLicense(
                                    title = "${p.name} • ${u.username}",
                                    payload = sub,
                                    dataLimitGb = gb,
                                    durationDays = 30,
                                    maxDevices = u.maxDevices.coerceAtLeast(1),
                                    notifyTelegram = false
                                )
                                selectedTab = 2
                            }
                        )

                        1 -> AdminProvisionTab(
                            isPersian = isPersian,
                            panels = panels,
                            inboundsMap = panelInboundsMap,
                            isBusy = isPanelBusy,
                            lastResult = lastProvisioned,
                            onProvision = { panel, username, gb, days, maxDevices, inboundId, targetEmail, notifyTg ->
                                adminPanelViewModel.provisionUserAndLicense(
                                    panel = panel,
                                    username = username,
                                    dataLimitGb = gb,
                                    durationDays = days,
                                    maxDevices = maxDevices,
                                    selectedInboundId = inboundId,
                                    targetEmail = targetEmail,
                                    notifyTelegram = notifyTg
                                )
                            }
                        )

                        2 -> AdminLicensesTab(
                            isPersian = isPersian,
                            licenses = licenses,
                            isBusy = isPanelBusy,
                            onCreateLicense = { title, payload, gb, days, maxDevices, notifyTg ->
                                adminPanelViewModel.generateStandaloneLicense(
                                    title = title,
                                    payload = payload,
                                    dataLimitGb = gb,
                                    durationDays = days,
                                    maxDevices = maxDevices,
                                    notifyTelegram = notifyTg
                                )
                            },
                            onToggleRevoke = { adminPanelViewModel.toggleLicenseRevoke(it) },
                            onDeleteLicense = { adminPanelViewModel.deleteLicense(it) }
                        )

                        3 -> AdminCloudUsersTab(
                            isPersian = isPersian,
                            usersState = usersState,
                            grantsState = grantsState,
                            adminEmailsState = adminEmailsState,
                            selectedTargetUid = selectedTargetUid,
                            selectedUserProfiles = selectedUserProfiles,
                            selectedUserSubscriptions = selectedUserSubscriptions,
                            isBusy = isCloudBusy,
                            statusMessage = cloudStatusMessage,
                            statusIsError = cloudStatusIsError,
                            onSelectTargetUser = onSelectTargetUser,
                            onAssignToEmail = onAssignToEmail,
                            onDeleteUserProfile = onDeleteUserProfile,
                            onDeleteUserSubscription = onDeleteUserSubscription,
                            onClearAllUserConfigs = onClearAllUserConfigs,
                            onDeleteEmailGrant = onDeleteEmailGrant,
                            onAddAdminEmail = onAddAdminEmail,
                            onRemoveAdminEmail = onRemoveAdminEmail,
                            onClearStatus = onClearCloudStatus
                        )

                        4 -> AdminTelegramTab(
                            isPersian = isPersian,
                            initialToken = appSettings.telegramBotToken,
                            initialAdminChats = appSettings.telegramAdminChatIds,
                            initialPollingEnabled = appSettings.telegramPollingEnabled,
                            initialNotifyOnProvision = appSettings.telegramNotifyOnProvision,
                            botInfo = botInfo,
                            isPollingRunning = isPollingRunning,
                            logs = botLogs,
                            isBusy = isPanelBusy,
                            onSaveAndTest = { token, chats, polling, notify ->
                                adminPanelViewModel.saveAndTestTelegramBot(token, chats, polling, notify)
                            },
                            onSendPanelsReport = {
                                adminPanelViewModel.sendPanelsReportToTelegram()
                            }
                        )
                    }
                }
            }
        }
    }
}
