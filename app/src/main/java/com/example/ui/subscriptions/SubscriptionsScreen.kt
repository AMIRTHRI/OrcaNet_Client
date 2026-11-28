package com.example.ui.subscriptions

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RssFeed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.preferences.OrcaAppSettings
import com.example.data.preferences.OrcaPreferences
import com.example.data.repository.SubscriptionRepository
import com.example.model.Subscription
import com.example.service.subscription.SubscriptionWorker
import com.example.ui.components.GlassSurface
import com.example.ui.theme.OrcaTokens
import kotlinx.coroutines.launch

@Composable
fun SubscriptionsScreen(
    subscriptionRepository: SubscriptionRepository,
    isPersian: Boolean,
    modifier: Modifier = Modifier,
    preferences: OrcaPreferences? = null,
    onSubscriptionSaved: (Subscription) -> Unit = {},
    onSubscriptionDeleted: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val subscriptions by subscriptionRepository.getAllSubscriptions().collectAsStateWithLifecycle(initialValue = emptyList())
    val prefSettings by (preferences?.settingsFlow?.collectAsStateWithLifecycle(initialValue = OrcaAppSettings())
        ?: remember { mutableStateOf(OrcaAppSettings()) })
    var localAutoPrune by remember(prefSettings.autoPruneDeadNodes) {
        mutableStateOf(prefSettings.autoPruneDeadNodes)
    }

    val syncingMap = remember { mutableStateMapOf<String, Boolean>() }
    var editingSubscription by remember { mutableStateOf<Subscription?>(null) }
    var showEditorDialog by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp)
        ) {
            Spacer(modifier = Modifier.height(16.dp))

            // Screen Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (isPersian) "اشتراک‌ها" else "Subscriptions",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )

                    Spacer(modifier = Modifier.width(8.dp))

                    // Badge
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(OrcaTokens.VioletNeon.copy(alpha = 0.25f))
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = "${subscriptions.size}",
                            color = OrcaTokens.VioletNeon,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Update All Button (Parallel)
                    if (subscriptions.isNotEmpty()) {
                        Button(
                            onClick = {
                                scope.launch {
                                    Toast.makeText(
                                        context,
                                        if (isPersian) "در حال همگام‌سازی موازی همه اشتراک‌ها..." else "Syncing all subscriptions concurrently…",
                                        Toast.LENGTH_SHORT
                                    ).show()

                                    subscriptions.forEach { sub -> syncingMap[sub.id] = true }
                                    val results = subscriptionRepository.syncAll(
                                        pruneDeadNodes = localAutoPrune,
                                        maxConcurrency = 3
                                    ) { subId, _ ->
                                        syncingMap[subId] = false
                                    }
                                    subscriptions.forEach { sub -> syncingMap[sub.id] = false }

                                    val successCount = results.count { it.isSuccess }
                                    val prunedTotal = results.sumOf { it.prunedDeadCount }
                                    val msg = if (isPersian) {
                                        if (prunedTotal > 0) "$successCount اشتراک آپدیت شد ($prunedTotal نود خراب حذف شد)"
                                        else "$successCount اشتراک به‌روزرسانی شد"
                                    } else {
                                        if (prunedTotal > 0) "$successCount updated ($prunedTotal dead nodes pruned)"
                                        else "$successCount subscriptions updated"
                                    }
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = OrcaTokens.CyanNeon.copy(alpha = 0.2f)),
                            modifier = Modifier.testTag("update_all_subs_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Update All",
                                tint = OrcaTokens.CyanNeon,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isPersian) "آپدیت موازی" else "Parallel Sync",
                                color = OrcaTokens.CyanNeon,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        Spacer(modifier = Modifier.width(8.dp))
                    }

                    // Add Subscription Button
                    IconButton(
                        onClick = {
                            editingSubscription = null
                            showEditorDialog = true
                        },
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(OrcaTokens.VioletNeon)
                            .size(38.dp)
                            .testTag("add_subscription_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Add Subscription",
                            tint = Color.White
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Auto-Prune Dead Nodes Setting Pill
            GlassSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                tint = OrcaTokens.GlassFill,
                borderWidth = 0.9.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.CleaningServices,
                            contentDescription = null,
                            tint = if (localAutoPrune) OrcaTokens.MintNeon else OrcaTokens.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = if (isPersian) "پالایش خودکار نودهای خراب" else "Auto-Prune Dead Nodes",
                                style = MaterialTheme.typography.titleSmall,
                                color = OrcaTokens.TextPrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (isPersian)
                                    "تست سلامت و حذف خودکار سرورهای غیرفعال هنگام آپدیت"
                                else
                                    "Drop unreachable TCP nodes automatically after sync",
                                style = MaterialTheme.typography.labelSmall,
                                color = OrcaTokens.TextSecondary
                            )
                        }
                    }
                    Switch(
                        checked = localAutoPrune,
                        onCheckedChange = { enabled ->
                            localAutoPrune = enabled
                            scope.launch { preferences?.setAutoPruneDeadNodes(enabled) }
                        },
                        modifier = Modifier.testTag("auto_prune_subs_switch"),
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = OrcaTokens.MintNeon,
                            uncheckedThumbColor = OrcaTokens.TextTertiary,
                            uncheckedTrackColor = OrcaTokens.BgIndigo
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Subscriptions List or Empty State
            if (subscriptions.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = 60.dp),
                    contentAlignment = Alignment.Center
                ) {
                    GlassSurface(
                        modifier = Modifier
                            .fillMaxWidth(0.9f)
                            .clip(RoundedCornerShape(24.dp))
                            .border(
                                width = 1.dp,
                                color = OrcaTokens.VioletNeon.copy(alpha = 0.2f),
                                shape = RoundedCornerShape(24.dp)
                            ),
                        blurRadius = 24.dp
                    ) {
                        Column(
                            modifier = Modifier.padding(28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(CircleShape)
                                    .background(OrcaTokens.VioletNeon.copy(alpha = 0.15f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.RssFeed,
                                    contentDescription = null,
                                    tint = OrcaTokens.VioletNeon,
                                    modifier = Modifier.size(32.dp)
                                )
                            }

                            Spacer(modifier = Modifier.height(16.dp))

                            Text(
                                text = if (isPersian) "هنوز اشتراکی اضافه نکرده‌اید" else "No Subscriptions Added",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )

                            Spacer(modifier = Modifier.height(8.dp))

                            Text(
                                text = if (isPersian)
                                    "لینک‌های اشتراک V2Ray، Xray یا Clash خود را اضافه کنید تا سرورها به صورت خودکار دانلود و بروزرسانی شوند."
                                else
                                    "Add your V2Ray, Xray, or Clash subscription URLs to automatically fetch and keep your servers updated.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.6f),
                                textAlign = TextAlign.Center
                            )

                            Spacer(modifier = Modifier.height(20.dp))

                            Button(
                                onClick = {
                                    editingSubscription = null
                                    showEditorDialog = true
                                },
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = OrcaTokens.VioletNeon)
                            ) {
                                Icon(imageVector = Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (isPersian) "افزودن اولین اشتراک" else "Add First Subscription",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    contentPadding = PaddingValues(bottom = 90.dp)
                ) {
                    items(subscriptions, key = { it.id }) { sub ->
                        val isSyncing = syncingMap[sub.id] == true
                        SubscriptionCard(
                            subscription = sub,
                            isSyncing = isSyncing,
                            isPersian = isPersian,
                            onSync = {
                                scope.launch {
                                    syncingMap[sub.id] = true
                                    val result = subscriptionRepository.syncSubscription(
                                        id = sub.id,
                                        pruneDeadNodes = localAutoPrune
                                    )
                                    syncingMap[sub.id] = false

                                    if (result.isSuccess) {
                                        val pruneSuffix = if (result.prunedDeadCount > 0) {
                                            if (isPersian) " • ${result.prunedDeadCount} خراب حذف شد" else " • ${result.prunedDeadCount} dead pruned"
                                        } else {
                                            ""
                                        }
                                        Toast.makeText(
                                            context,
                                            if (isPersian) "اشتراک آپدیت شد (+${result.addedCount} سرور)$pruneSuffix"
                                            else "Subscription updated (+${result.addedCount} nodes)$pruneSuffix",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    } else {
                                        Toast.makeText(
                                            context,
                                            result.errorMessage ?: "Update failed",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            },
                            onEdit = {
                                editingSubscription = sub
                                showEditorDialog = true
                            },
                            onDelete = {
                                scope.launch {
                                    subscriptionRepository.deleteSubscription(sub.id, deleteNodes = true)
                                    onSubscriptionDeleted(sub.id)
                                    SubscriptionWorker.cancelAutoUpdate(context, sub.id)
                                    Toast.makeText(
                                        context,
                                        if (isPersian) "اشتراک حذف شد" else "Subscription deleted",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        )
                    }
                }
            }
        }

        // Add/Edit Dialog
        if (showEditorDialog) {
            SubscriptionEditorDialog(
                subscription = editingSubscription,
                isPersian = isPersian,
                onDismiss = { showEditorDialog = false },
                onSave = { updatedSub ->
                    showEditorDialog = false
                    scope.launch {
                        if (editingSubscription == null) {
                            subscriptionRepository.insertSubscription(updatedSub)
                            onSubscriptionSaved(updatedSub)
                            SubscriptionWorker.scheduleAutoUpdate(context, updatedSub)
                            // Trigger immediate sync on creation
                            syncingMap[updatedSub.id] = true
                            val result = subscriptionRepository.syncSubscription(updatedSub.id)
                            syncingMap[updatedSub.id] = false
                            if (result.isSuccess) {
                                Toast.makeText(
                                    context,
                                    if (isPersian) "اشتراک ذخیره و ${result.totalParsed} سرور دریافت شد"
                                    else "Subscription saved, ${result.totalParsed} nodes fetched",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        } else {
                            subscriptionRepository.updateSubscription(updatedSub)
                            onSubscriptionSaved(updatedSub)
                            SubscriptionWorker.scheduleAutoUpdate(context, updatedSub)
                            Toast.makeText(
                                context,
                                if (isPersian) "اشتراک به‌روزرسانی شد" else "Subscription updated",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                }
            )
        }
    }
}
