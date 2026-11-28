package com.example.data.panel

import androidx.room.Entity
import androidx.room.PrimaryKey
import java.util.UUID

enum class PanelType(val displayName: String, val faName: String) {
    PASARGUARD("PasarGuard", "پاسارگارد"),
    MARZBAN("Marzban", "مرزبان"),
    REBECCA("Rebecca", "ربکا"),
    SANAEI_3XUI("3x-ui (Sanaei)", "ثنایی (3x-ui)"),
    ALIREZA_XUI("x-ui (Alireza)", "علیرضا (x-ui)"),
    YOUPANEL("YouPanel", "یو پنل"),
    AUTO_DETECT("Auto Detect", "تشخیص خودکار")
}

enum class PanelAuthMode(val displayName: String) {
    PASSWORD("Username + Password"),
    API_TOKEN("API Token / Bearer")
}

@Entity(tableName = "panel_accounts")
data class PanelAccountEntity(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val name: String,
    val panelType: String = PanelType.PASARGUARD.name,
    val baseUrl: String,
    val authMode: String = PanelAuthMode.PASSWORD.name,
    val username: String = "",
    val secret: String = "", // password or pre-issued API token (stored dynamically at runtime, never hardcoded)
    val webBasePath: String = "",
    val subscriptionBaseUrl: String = "",
    val totalTrafficBytes: Long = 0L,
    val usedTrafficBytes: Long = 0L,
    val allocatedTrafficBytes: Long = 0L,
    val totalUsers: Int = 0,
    val activeUsers: Int = 0,
    val onlineUsers: Int = 0,
    val memUsedBytes: Long = 0L,
    val memTotalBytes: Long = 0L,
    val cpuPercent: Double = 0.0,
    val lastSyncedAt: Long = 0L,
    val lastStatusOk: Boolean = false,
    val lastError: String = "",
    val allowInsecureTls: Boolean = false
) {
    fun resolvedType(): PanelType =
        enumValues<PanelType>().firstOrNull { it.name == panelType } ?: PanelType.PASARGUARD

    fun resolvedAuthMode(): PanelAuthMode =
        enumValues<PanelAuthMode>().firstOrNull { it.name == authMode } ?: PanelAuthMode.PASSWORD

    val remainingTrafficBytes: Long
        get() = (totalTrafficBytes - usedTrafficBytes).coerceAtLeast(0L)
}

data class PanelInboundInfo(
    val id: Int,
    val tag: String,
    val protocol: String,
    val port: Int,
    val network: String = "tcp",
    val security: String = "none",
    val upBytes: Long = 0L,
    val downBytes: Long = 0L,
    val enabled: Boolean = true,
    val rawStreamSettingsJson: String = "{}",
    val listen: String = ""
)

data class PanelUserSummary(
    val username: String,
    val uuidOrId: String = "",
    val status: String = "active",
    val usedTrafficBytes: Long = 0L,
    val dataLimitBytes: Long = 0L,
    val expireEpochSeconds: Long = 0L,
    val maxDevices: Int = 0,
    val onlineCount: Int = 0,
    val subscriptionUrl: String = "",
    val links: List<String> = emptyList(),
    val inboundId: Int? = null,
    val inboundTag: String = ""
) {
    val remainingBytes: Long
        get() = if (dataLimitBytes <= 0L) Long.MAX_VALUE else (dataLimitBytes - usedTrafficBytes).coerceAtLeast(0L)
}

data class PanelSyncSnapshot(
    val detectedType: PanelType,
    val workingBaseUrl: String,
    val totalUsers: Int = 0,
    val activeUsers: Int = 0,
    val onlineUsers: Int = 0,
    val incomingBandwidthBytes: Long = 0L,
    val outgoingBandwidthBytes: Long = 0L,
    val allocatedTrafficBytes: Long = 0L,
    val serverTrafficLimitBytes: Long = 0L,
    val memUsedBytes: Long = 0L,
    val memTotalBytes: Long = 0L,
    val cpuPercent: Double = 0.0,
    val inbounds: List<PanelInboundInfo> = emptyList(),
    val users: List<PanelUserSummary> = emptyList()
)

data class CreatePanelUserRequest(
    val username: String,
    val dataLimitGb: Double, // <= 0 means Unlimited
    val durationDays: Int,   // <= 0 means Unlimited
    val maxDevices: Int,     // <= 0 means Unlimited
    val selectedInboundId: Int? = null,
    val protocols: List<String> = listOf("vless", "vmess", "trojan"),
    val onHoldUntilFirstUse: Boolean = false,
    val note: String = ""
)

data class ProvisionedPanelUser(
    val panelId: String,
    val panelName: String,
    val panelType: PanelType,
    val username: String,
    val subscriptionUrl: String,
    val directLinks: List<String>,
    val dataLimitBytes: Long,
    val expireAtMs: Long,
    val durationDays: Int,
    val maxDevices: Int
)
