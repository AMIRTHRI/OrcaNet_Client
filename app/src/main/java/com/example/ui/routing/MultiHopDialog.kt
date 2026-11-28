package com.example.ui.routing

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
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.R
import com.example.model.Profile
import com.example.ui.components.GlassSurface
import com.example.ui.theme.OrcaTokens

@Composable
fun MultiHopDialog(
    isMultiHopEnabled: Boolean,
    selectedRelayId: String?,
    activeExitProfile: Profile?,
    allProfiles: List<Profile>,
    isPersian: Boolean,
    onSave: (enabled: Boolean, relayProfileId: String?) -> Unit,
    onDismiss: () -> Unit
) {
    val candidateRelays = remember(allProfiles, activeExitProfile?.id) {
        allProfiles.filter { it.id != activeExitProfile?.id }
    }

    var enabled by remember { mutableStateOf(isMultiHopEnabled) }
    var currentRelayId by remember {
        mutableStateOf(
            selectedRelayId?.takeIf { id -> candidateRelays.any { it.id == id } }
                ?: candidateRelays.firstOrNull()?.id
        )
    }

    val chosenRelay = candidateRelays.firstOrNull { it.id == currentRelayId }

    Dialog(onDismissRequest = onDismiss) {
        GlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp)
                .testTag("multi_hop_dialog"),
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
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(OrcaTokens.MintNeon.copy(alpha = 0.15f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Hub,
                                contentDescription = null,
                                tint = OrcaTokens.MintNeon,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.multi_hop_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = OrcaTokens.TextPrimary,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (isPersian) "زنجیره‌سازی دو سرور (Relay ➔ Exit)" else "Double-Hop Chain Proxy (Relay ➔ Exit)",
                                style = MaterialTheme.typography.bodySmall,
                                color = OrcaTokens.CyanNeon
                            )
                        }
                    }

                    IconButton(onClick = onDismiss, modifier = Modifier.testTag("close_multi_hop_btn")) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = OrcaTokens.TextSecondary
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Master Multi-Hop Switch
                GlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    tint = OrcaTokens.GlassFill,
                    borderWidth = 0.9.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isPersian) "فعال‌سازی تونل دو مرحله‌ای" else "Enable Multi-Hop Chaining",
                                style = MaterialTheme.typography.titleSmall,
                                color = OrcaTokens.TextPrimary,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = if (isPersian) "عبور ترافیک از سرور واسط پیش از سرور نهایی" else "Route Exit node through an intermediate Relay",
                                style = MaterialTheme.typography.labelSmall,
                                color = OrcaTokens.TextSecondary
                            )
                        }
                        Switch(
                            checked = enabled && candidateRelays.isNotEmpty(),
                            enabled = candidateRelays.isNotEmpty(),
                            onCheckedChange = { enabled = it },
                            modifier = Modifier.testTag("multi_hop_toggle_switch"),
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = OrcaTokens.MintNeon,
                                uncheckedThumbColor = OrcaTokens.TextTertiary,
                                uncheckedTrackColor = OrcaTokens.BgIndigo
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Visual Chain Diagram
                GlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    tint = OrcaTokens.GlassFill,
                    borderWidth = 0.8.dp
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        ChainNodeChip(
                            title = if (isPersian) "دستگاه" else "Device",
                            accent = OrcaTokens.TextSecondary,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            tint = OrcaTokens.CyanNeon,
                            modifier = Modifier.size(16.dp)
                        )
                        ChainNodeChip(
                            title = if (enabled && chosenRelay != null) chosenRelay.name else "Direct",
                            accent = if (enabled && chosenRelay != null) OrcaTokens.MintNeon else OrcaTokens.TextTertiary,
                            modifier = Modifier.weight(1.2f)
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = null,
                            tint = OrcaTokens.VioletElectric,
                            modifier = Modifier.size(16.dp)
                        )
                        ChainNodeChip(
                            title = activeExitProfile?.name ?: "Exit",
                            accent = OrcaTokens.VioletElectric,
                            modifier = Modifier.weight(1.2f)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                if (candidateRelays.isEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(OrcaTokens.VioletElectric.copy(alpha = 0.14f))
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = null,
                            tint = OrcaTokens.CyanNeon,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isPersian) {
                                "برای ساخت زنجیره چندلایه حداقل ۲ سرور مختلف نیاز است."
                            } else {
                                "Add at least 2 saved server profiles to select a Relay hop."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = OrcaTokens.TextPrimary
                        )
                    }
                } else {
                    Text(
                        text = if (isPersian) "انتخاب سرور واسط (Relay Hop)" else "Select Relay Server (Entry Hop)",
                        style = MaterialTheme.typography.labelMedium,
                        color = OrcaTokens.TextSecondary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(210.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(candidateRelays, key = { it.id }) { relay ->
                            val isSelected = currentRelayId == relay.id
                            GlassSurface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        currentRelayId = relay.id
                                        enabled = true
                                    }
                                    .testTag("relay_option_${relay.id}"),
                                shape = RoundedCornerShape(14.dp),
                                tint = if (isSelected) OrcaTokens.GlassFillElevated else OrcaTokens.GlassFill,
                                borderBrush = if (isSelected) OrcaTokens.ConnectedStrokeGradient else OrcaTokens.GlassStrokeGradient,
                                borderWidth = if (isSelected) 1.4.dp else 0.8.dp
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = relay.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = OrcaTokens.TextPrimary,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${relay.protocol.name} • ${relay.serverAddress}:${relay.serverPort}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = OrcaTokens.CyanNeon,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (isSelected) {
                                        Icon(
                                            imageVector = Icons.Default.CheckCircle,
                                            contentDescription = "Selected relay",
                                            tint = OrcaTokens.MintNeon,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(
                            text = if (isPersian) "بستن" else "Cancel",
                            color = OrcaTokens.TextSecondary
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            onSave(enabled && currentRelayId != null, currentRelayId)
                            onDismiss()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = OrcaTokens.VioletNeon),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("save_multi_hop_btn")
                    ) {
                        Text(if (isPersian) "ذخیره زنجیره" else "Save Chain")
                    }
                }
            }
        }
    }
}

@Composable
private fun ChainNodeChip(
    title: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(accent.copy(alpha = 0.14f))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall,
            color = accent,
            fontWeight = FontWeight.Bold,
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
