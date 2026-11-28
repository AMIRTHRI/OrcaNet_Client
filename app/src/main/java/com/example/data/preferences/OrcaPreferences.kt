package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.license.ActiveLicenseSession
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "orca_settings")

enum class CoreBackend {
    XRAY,
    SING_BOX
}

enum class RoutingPreference {
    GLOBAL,
    BYPASS_LAN,
    BYPASS_IRAN,
    CUSTOM
}

data class OrcaAppSettings(
    val language: String = "en",
    val coreBackend: CoreBackend = CoreBackend.XRAY,
    val routingPreference: RoutingPreference = RoutingPreference.BYPASS_IRAN,
    val isKillSwitch: Boolean = false,
    val isAutoReconnect: Boolean = true,
    val isAutoFailover: Boolean = true,
    val failoverThresholdMs: Int = 2500,
    val isGlassEffects: Boolean = true,
    val activeProfileId: String? = null,
    val testUrl: String = "https://www.gstatic.com/generate_204",
    val testConcurrency: Int = 16,
    val isDarkTheme: Boolean = true,
    // Anti-DPI Fragment & uTLS settings
    val isFragmentEnabled: Boolean = false,
    val fragmentPackets: String = "tlshello",
    val fragmentLength: String = "100-200",
    val fragmentInterval: String = "10-20",
    val utlsFingerprint: String = "chrome",
    // Multi-Hop / Chain Proxy settings
    val isMultiHopEnabled: Boolean = false,
    val relayProfileId: String? = null,
    // Persisted DNS & Per-App Split Tunneling
    val dnsProviderName: String = "Cloudflare (DoH)",
    val dnsPrimaryIp: String = "1.1.1.1",
    val dnsDohUrl: String = "https://1.1.1.1/dns-query",
    val bypassedPackages: Set<String> = emptySet(),
    // Custom Domain & IP Routing Rules
    val customDirectRules: Set<String> = emptySet(),
    val customProxyRules: Set<String> = emptySet(),
    val customBlockRules: Set<String> = emptySet(),
    // License Session & Device Identity (no-Gmail activation support)
    val deviceId: String = "",
    val activeLicense: ActiveLicenseSession = ActiveLicenseSession(),
    // Telegram Bot Admin Automation settings (stored locally + admin Firestore, never hardcoded)
    val telegramBotToken: String = "",
    val telegramAdminChatIds: String = "",
    val telegramPollingEnabled: Boolean = false,
    val telegramNotifyOnProvision: Boolean = true,
    val isAutoSelectBestEnabled: Boolean = true,
    val blockQuic: Boolean = false,
    val geoAssetSource: String = "bundled",
    val geoIpCustomUrl: String = "",
    val geoSiteCustomUrl: String = "",
    val geoLastUpdatedMs: Long = 0L,
    // Speed Optimizer (Mux / XUDP), Gaming Mode, Subscription Auto-Prune & Usage Tracking
    val isMuxEnabled: Boolean = false,
    val muxConcurrency: Int = 8,
    val isGamingModeEnabled: Boolean = false,
    val autoPruneDeadNodes: Boolean = false,
    val dailyUsageDate: String = "",
    val dailyUploadBytes: Long = 0L,
    val dailyDownloadBytes: Long = 0L,
    val monthlyUsageMonth: String = "",
    val monthlyUploadBytes: Long = 0L,
    val monthlyDownloadBytes: Long = 0L,
    val isAdBlockEnabled: Boolean = false
) {
    val todayTotalBytes: Long
        get() = (dailyUploadBytes + dailyDownloadBytes).coerceAtLeast(0L)

    val monthTotalBytes: Long
        get() = (monthlyUploadBytes + monthlyDownloadBytes).coerceAtLeast(0L)
}

data class TrafficUsageSnapshot(
    val dailyDate: String = "",
    val dailyUploadBytes: Long = 0L,
    val dailyDownloadBytes: Long = 0L,
    val monthlyMonth: String = "",
    val monthlyUploadBytes: Long = 0L,
    val monthlyDownloadBytes: Long = 0L
)

internal fun accumulateTrafficUsage(
    snapshot: TrafficUsageSnapshot,
    deltaUp: Long,
    deltaDown: Long,
    currentDate: String,
    currentMonth: String
): TrafficUsageSnapshot {
    val safeUp = deltaUp.coerceAtLeast(0L)
    val safeDown = deltaDown.coerceAtLeast(0L)
    val baseDailyUp = if (snapshot.dailyDate == currentDate) snapshot.dailyUploadBytes.coerceAtLeast(0L) else 0L
    val baseDailyDown = if (snapshot.dailyDate == currentDate) snapshot.dailyDownloadBytes.coerceAtLeast(0L) else 0L
    val baseMonthlyUp = if (snapshot.monthlyMonth == currentMonth) snapshot.monthlyUploadBytes.coerceAtLeast(0L) else 0L
    val baseMonthlyDown = if (snapshot.monthlyMonth == currentMonth) snapshot.monthlyDownloadBytes.coerceAtLeast(0L) else 0L

    return TrafficUsageSnapshot(
        dailyDate = currentDate,
        dailyUploadBytes = baseDailyUp + safeUp,
        dailyDownloadBytes = baseDailyDown + safeDown,
        monthlyMonth = currentMonth,
        monthlyUploadBytes = baseMonthlyUp + safeUp,
        monthlyDownloadBytes = baseMonthlyDown + safeDown
    )
}

class OrcaPreferences(private val context: Context) {

    private object Keys {
        val LANGUAGE = stringPreferencesKey("app_language")
        val CORE_BACKEND = stringPreferencesKey("core_backend")
        val ROUTING_PREF = stringPreferencesKey("routing_pref")
        val KILL_SWITCH = booleanPreferencesKey("kill_switch")
        val AUTO_RECONNECT = booleanPreferencesKey("auto_reconnect")
        val AUTO_FAILOVER = booleanPreferencesKey("auto_failover")
        val FAILOVER_THRESHOLD_MS = intPreferencesKey("failover_threshold_ms")
        val GLASS_EFFECTS = booleanPreferencesKey("glass_effects")
        val ACTIVE_PROFILE_ID = stringPreferencesKey("active_profile_id")
        val TEST_URL = stringPreferencesKey("test_url")
        val TEST_CONCURRENCY = intPreferencesKey("test_concurrency")
        val DARK_THEME = booleanPreferencesKey("dark_theme")
        val FRAGMENT_ENABLED = booleanPreferencesKey("fragment_enabled")
        val FRAGMENT_PACKETS = stringPreferencesKey("fragment_packets")
        val FRAGMENT_LENGTH = stringPreferencesKey("fragment_length")
        val FRAGMENT_INTERVAL = stringPreferencesKey("fragment_interval")
        val UTLS_FINGERPRINT = stringPreferencesKey("utls_fingerprint")
        val MULTI_HOP_ENABLED = booleanPreferencesKey("multi_hop_enabled")
        val RELAY_PROFILE_ID = stringPreferencesKey("relay_profile_id")
        val DNS_PROVIDER_NAME = stringPreferencesKey("dns_provider_name")
        val DNS_PRIMARY_IP = stringPreferencesKey("dns_primary_ip")
        val DNS_DOH_URL = stringPreferencesKey("dns_doh_url")
        val BYPASSED_PACKAGES = stringSetPreferencesKey("bypassed_packages")
        val CUSTOM_DIRECT_RULES = stringSetPreferencesKey("custom_direct_rules")
        val CUSTOM_PROXY_RULES = stringSetPreferencesKey("custom_proxy_rules")
        val CUSTOM_BLOCK_RULES = stringSetPreferencesKey("custom_block_rules")

        val DEVICE_ID = stringPreferencesKey("orca_device_id")
        val LIC_CODE = stringPreferencesKey("lic_code")
        val LIC_TITLE = stringPreferencesKey("lic_title")
        val LIC_GRANT_TYPE = stringPreferencesKey("lic_grant_type")
        val LIC_PAYLOAD = stringPreferencesKey("lic_payload")
        val LIC_PANEL_NAME = stringPreferencesKey("lic_panel_name")
        val LIC_PANEL_USERNAME = stringPreferencesKey("lic_panel_username")
        val LIC_TRAFFIC_LIMIT = longPreferencesKey("lic_traffic_limit")
        val LIC_EXPIRE_AT_MS = longPreferencesKey("lic_expire_at_ms")
        val LIC_MAX_DEVICES = intPreferencesKey("lic_max_devices")
        val LIC_ACTIVATED_AT_MS = longPreferencesKey("lic_activated_at_ms")

        val TG_BOT_TOKEN = stringPreferencesKey("tg_bot_token")
        val TG_ADMIN_CHAT_IDS = stringPreferencesKey("tg_admin_chat_ids")
        val TG_POLLING_ENABLED = booleanPreferencesKey("tg_polling_enabled")
        val TG_NOTIFY_ON_PROVISION = booleanPreferencesKey("tg_notify_on_provision")
        val AUTO_SELECT_BEST_ENABLED = booleanPreferencesKey("auto_select_best_enabled")
        val BLOCK_QUIC = booleanPreferencesKey("block_quic")
        val GEO_ASSET_SOURCE = stringPreferencesKey("geo_asset_source")
        val GEO_IP_CUSTOM_URL = stringPreferencesKey("geo_ip_custom_url")
        val GEO_SITE_CUSTOM_URL = stringPreferencesKey("geo_site_custom_url")
        val GEO_LAST_UPDATED_MS = longPreferencesKey("geo_last_updated_ms")
        val MUX_ENABLED = booleanPreferencesKey("mux_enabled")
        val MUX_CONCURRENCY = intPreferencesKey("mux_concurrency")
        val GAMING_MODE_ENABLED = booleanPreferencesKey("gaming_mode_enabled")
        val AUTO_PRUNE_DEAD_NODES = booleanPreferencesKey("auto_prune_dead_nodes")
        val DAILY_USAGE_DATE = stringPreferencesKey("daily_usage_date")
        val DAILY_UPLOAD_BYTES = longPreferencesKey("daily_upload_bytes")
        val DAILY_DOWNLOAD_BYTES = longPreferencesKey("daily_download_bytes")
        val MONTHLY_USAGE_MONTH = stringPreferencesKey("monthly_usage_month")
        val MONTHLY_UPLOAD_BYTES = longPreferencesKey("monthly_upload_bytes")
        val MONTHLY_DOWNLOAD_BYTES = longPreferencesKey("monthly_download_bytes")
        val AD_BLOCK_ENABLED = booleanPreferencesKey("ad_block_enabled")
    }

    private fun currentDateKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    private fun currentMonthKey(): String =
        SimpleDateFormat("yyyy-MM", Locale.US).format(Date())

    val settingsFlow: Flow<OrcaAppSettings> = context.dataStore.data.map { prefs ->
        val today = currentDateKey()
        val month = currentMonthKey()
        val storedDailyDate = prefs[Keys.DAILY_USAGE_DATE].orEmpty()
        val storedMonth = prefs[Keys.MONTHLY_USAGE_MONTH].orEmpty()
        OrcaAppSettings(
            language = prefs[Keys.LANGUAGE] ?: "en",
            coreBackend = try {
                CoreBackend.valueOf(prefs[Keys.CORE_BACKEND] ?: "XRAY")
            } catch (_: Exception) {
                CoreBackend.XRAY
            },
            routingPreference = try {
                RoutingPreference.valueOf(prefs[Keys.ROUTING_PREF] ?: "BYPASS_IRAN")
            } catch (_: Exception) {
                RoutingPreference.BYPASS_IRAN
            },
            isKillSwitch = prefs[Keys.KILL_SWITCH] ?: false,
            isAutoReconnect = prefs[Keys.AUTO_RECONNECT] ?: true,
            isAutoFailover = prefs[Keys.AUTO_FAILOVER] ?: true,
            failoverThresholdMs = prefs[Keys.FAILOVER_THRESHOLD_MS] ?: 2500,
            isGlassEffects = prefs[Keys.GLASS_EFFECTS] ?: true,
            activeProfileId = prefs[Keys.ACTIVE_PROFILE_ID],
            testUrl = prefs[Keys.TEST_URL] ?: "https://www.gstatic.com/generate_204",
            testConcurrency = prefs[Keys.TEST_CONCURRENCY] ?: 16,
            isDarkTheme = prefs[Keys.DARK_THEME] ?: true,
            isFragmentEnabled = prefs[Keys.FRAGMENT_ENABLED] ?: false,
            fragmentPackets = prefs[Keys.FRAGMENT_PACKETS] ?: "tlshello",
            fragmentLength = prefs[Keys.FRAGMENT_LENGTH] ?: "100-200",
            fragmentInterval = prefs[Keys.FRAGMENT_INTERVAL] ?: "10-20",
            utlsFingerprint = prefs[Keys.UTLS_FINGERPRINT] ?: "chrome",
            isMultiHopEnabled = prefs[Keys.MULTI_HOP_ENABLED] ?: false,
            relayProfileId = prefs[Keys.RELAY_PROFILE_ID],
            dnsProviderName = prefs[Keys.DNS_PROVIDER_NAME] ?: "Cloudflare (DoH)",
            dnsPrimaryIp = prefs[Keys.DNS_PRIMARY_IP] ?: "1.1.1.1",
            dnsDohUrl = prefs[Keys.DNS_DOH_URL] ?: "https://1.1.1.1/dns-query",
            bypassedPackages = prefs[Keys.BYPASSED_PACKAGES] ?: emptySet(),
            customDirectRules = prefs[Keys.CUSTOM_DIRECT_RULES] ?: emptySet(),
            customProxyRules = prefs[Keys.CUSTOM_PROXY_RULES] ?: emptySet(),
            customBlockRules = prefs[Keys.CUSTOM_BLOCK_RULES] ?: emptySet(),
            deviceId = prefs[Keys.DEVICE_ID] ?: "",
            activeLicense = ActiveLicenseSession(
                code = prefs[Keys.LIC_CODE] ?: "",
                title = prefs[Keys.LIC_TITLE] ?: "",
                grantType = prefs[Keys.LIC_GRANT_TYPE] ?: "SUBSCRIPTION",
                payload = prefs[Keys.LIC_PAYLOAD] ?: "",
                panelName = prefs[Keys.LIC_PANEL_NAME] ?: "",
                panelUsername = prefs[Keys.LIC_PANEL_USERNAME] ?: "",
                trafficLimitBytes = prefs[Keys.LIC_TRAFFIC_LIMIT] ?: 0L,
                expireAtMs = prefs[Keys.LIC_EXPIRE_AT_MS] ?: 0L,
                maxDevices = prefs[Keys.LIC_MAX_DEVICES] ?: 1,
                activatedAtMs = prefs[Keys.LIC_ACTIVATED_AT_MS] ?: 0L
            ),
            telegramBotToken = prefs[Keys.TG_BOT_TOKEN] ?: "",
            telegramAdminChatIds = prefs[Keys.TG_ADMIN_CHAT_IDS] ?: "",
            telegramPollingEnabled = prefs[Keys.TG_POLLING_ENABLED] ?: false,
            telegramNotifyOnProvision = prefs[Keys.TG_NOTIFY_ON_PROVISION] ?: true,
            isAutoSelectBestEnabled = prefs[Keys.AUTO_SELECT_BEST_ENABLED] ?: true,
            blockQuic = prefs[Keys.BLOCK_QUIC] ?: false,
            geoAssetSource = prefs[Keys.GEO_ASSET_SOURCE] ?: "bundled",
            geoIpCustomUrl = prefs[Keys.GEO_IP_CUSTOM_URL] ?: "",
            geoSiteCustomUrl = prefs[Keys.GEO_SITE_CUSTOM_URL] ?: "",
            geoLastUpdatedMs = prefs[Keys.GEO_LAST_UPDATED_MS] ?: 0L,
            isMuxEnabled = prefs[Keys.MUX_ENABLED] ?: false,
            muxConcurrency = (prefs[Keys.MUX_CONCURRENCY] ?: 8).coerceIn(1, 32),
            isGamingModeEnabled = prefs[Keys.GAMING_MODE_ENABLED] ?: false,
            autoPruneDeadNodes = prefs[Keys.AUTO_PRUNE_DEAD_NODES] ?: false,
            dailyUsageDate = today,
            dailyUploadBytes = if (storedDailyDate == today) (prefs[Keys.DAILY_UPLOAD_BYTES] ?: 0L).coerceAtLeast(0L) else 0L,
            dailyDownloadBytes = if (storedDailyDate == today) (prefs[Keys.DAILY_DOWNLOAD_BYTES] ?: 0L).coerceAtLeast(0L) else 0L,
            monthlyUsageMonth = month,
            monthlyUploadBytes = if (storedMonth == month) (prefs[Keys.MONTHLY_UPLOAD_BYTES] ?: 0L).coerceAtLeast(0L) else 0L,
            monthlyDownloadBytes = if (storedMonth == month) (prefs[Keys.MONTHLY_DOWNLOAD_BYTES] ?: 0L).coerceAtLeast(0L) else 0L,
            isAdBlockEnabled = prefs[Keys.AD_BLOCK_ENABLED] ?: false
        )
    }

    suspend fun getOrCreateDeviceId(): String {
        val current = context.dataStore.data.first()[Keys.DEVICE_ID].orEmpty()
        if (current.isNotBlank()) return current
        val created = "dev_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        context.dataStore.edit { it[Keys.DEVICE_ID] = created }
        return created
    }

    suspend fun setActiveLicenseSession(session: ActiveLicenseSession) {
        context.dataStore.edit {
            it[Keys.LIC_CODE] = session.code
            it[Keys.LIC_TITLE] = session.title
            it[Keys.LIC_GRANT_TYPE] = session.grantType
            it[Keys.LIC_PAYLOAD] = session.payload
            it[Keys.LIC_PANEL_NAME] = session.panelName
            it[Keys.LIC_PANEL_USERNAME] = session.panelUsername
            it[Keys.LIC_TRAFFIC_LIMIT] = session.trafficLimitBytes
            it[Keys.LIC_EXPIRE_AT_MS] = session.expireAtMs
            it[Keys.LIC_MAX_DEVICES] = session.maxDevices
            it[Keys.LIC_ACTIVATED_AT_MS] = session.activatedAtMs
        }
    }

    suspend fun clearActiveLicenseSession() {
        context.dataStore.edit {
            it.remove(Keys.LIC_CODE)
            it.remove(Keys.LIC_TITLE)
            it.remove(Keys.LIC_GRANT_TYPE)
            it.remove(Keys.LIC_PAYLOAD)
            it.remove(Keys.LIC_PANEL_NAME)
            it.remove(Keys.LIC_PANEL_USERNAME)
            it.remove(Keys.LIC_TRAFFIC_LIMIT)
            it.remove(Keys.LIC_EXPIRE_AT_MS)
            it.remove(Keys.LIC_MAX_DEVICES)
            it.remove(Keys.LIC_ACTIVATED_AT_MS)
        }
    }

    suspend fun setTelegramBotSettings(
        botToken: String,
        adminChatIds: String,
        pollingEnabled: Boolean,
        notifyOnProvision: Boolean
    ) {
        context.dataStore.edit {
            it[Keys.TG_BOT_TOKEN] = botToken.trim()
            it[Keys.TG_ADMIN_CHAT_IDS] = adminChatIds.trim()
            it[Keys.TG_POLLING_ENABLED] = pollingEnabled
            it[Keys.TG_NOTIFY_ON_PROVISION] = notifyOnProvision
        }
    }

    suspend fun setLanguage(lang: String) {
        context.dataStore.edit { it[Keys.LANGUAGE] = lang }
    }

    suspend fun setCoreBackend(core: CoreBackend) {
        context.dataStore.edit { it[Keys.CORE_BACKEND] = core.name }
    }

    suspend fun setRoutingPreference(pref: RoutingPreference) {
        context.dataStore.edit { it[Keys.ROUTING_PREF] = pref.name }
    }

    suspend fun setKillSwitch(enabled: Boolean) {
        context.dataStore.edit { it[Keys.KILL_SWITCH] = enabled }
    }

    suspend fun setAutoReconnect(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_RECONNECT] = enabled }
    }

    suspend fun setAutoFailover(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_FAILOVER] = enabled }
    }

    suspend fun setFailoverThresholdMs(thresholdMs: Int) {
        context.dataStore.edit { it[Keys.FAILOVER_THRESHOLD_MS] = thresholdMs }
    }

    suspend fun setGlassEffects(enabled: Boolean) {
        context.dataStore.edit { it[Keys.GLASS_EFFECTS] = enabled }
    }

    suspend fun setActiveProfileId(id: String?) {
        context.dataStore.edit {
            if (id == null) it.remove(Keys.ACTIVE_PROFILE_ID)
            else it[Keys.ACTIVE_PROFILE_ID] = id
        }
    }

    suspend fun setFragmentSettings(
        enabled: Boolean,
        packets: String,
        length: String,
        interval: String
    ) {
        context.dataStore.edit {
            it[Keys.FRAGMENT_ENABLED] = enabled
            it[Keys.FRAGMENT_PACKETS] = packets
            it[Keys.FRAGMENT_LENGTH] = length
            it[Keys.FRAGMENT_INTERVAL] = interval
        }
    }

    suspend fun setUtlsFingerprint(fingerprint: String) {
        context.dataStore.edit { it[Keys.UTLS_FINGERPRINT] = fingerprint }
    }

    suspend fun setMultiHopSettings(enabled: Boolean, relayProfileId: String?) {
        context.dataStore.edit {
            it[Keys.MULTI_HOP_ENABLED] = enabled
            if (relayProfileId == null) it.remove(Keys.RELAY_PROFILE_ID)
            else it[Keys.RELAY_PROFILE_ID] = relayProfileId
        }
    }

    suspend fun setDnsSettings(name: String, primaryIp: String, dohUrl: String) {
        context.dataStore.edit {
            it[Keys.DNS_PROVIDER_NAME] = name
            it[Keys.DNS_PRIMARY_IP] = primaryIp
            it[Keys.DNS_DOH_URL] = dohUrl
        }
    }

    suspend fun setBypassedPackages(packages: Set<String>) {
        context.dataStore.edit { it[Keys.BYPASSED_PACKAGES] = packages }
    }

    suspend fun setCustomRoutingRules(
        directRules: Set<String>,
        proxyRules: Set<String>,
        blockRules: Set<String>
    ) {
        context.dataStore.edit {
            it[Keys.CUSTOM_DIRECT_RULES] = directRules.map { r -> r.trim() }.filter { r -> r.isNotEmpty() }.toSet()
            it[Keys.CUSTOM_PROXY_RULES] = proxyRules.map { r -> r.trim() }.filter { r -> r.isNotEmpty() }.toSet()
            it[Keys.CUSTOM_BLOCK_RULES] = blockRules.map { r -> r.trim() }.filter { r -> r.isNotEmpty() }.toSet()
        }
    }

    suspend fun setAutoSelectBestEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_SELECT_BEST_ENABLED] = enabled }
    }

    suspend fun setBlockQuic(enabled: Boolean) {
        context.dataStore.edit { it[Keys.BLOCK_QUIC] = enabled }
    }

    suspend fun setGeoAssetSettings(source: String, ipUrl: String, siteUrl: String) {
        context.dataStore.edit {
            it[Keys.GEO_ASSET_SOURCE] = source
            it[Keys.GEO_IP_CUSTOM_URL] = ipUrl.trim()
            it[Keys.GEO_SITE_CUSTOM_URL] = siteUrl.trim()
            it[Keys.GEO_LAST_UPDATED_MS] = System.currentTimeMillis()
        }
    }

    suspend fun setMuxSettings(enabled: Boolean, concurrency: Int) {
        context.dataStore.edit {
            it[Keys.MUX_ENABLED] = enabled
            it[Keys.MUX_CONCURRENCY] = concurrency.coerceIn(1, 32)
        }
    }

    suspend fun setGamingModeEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.GAMING_MODE_ENABLED] = enabled }
    }

    suspend fun setAutoPruneDeadNodes(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AUTO_PRUNE_DEAD_NODES] = enabled }
    }

    suspend fun setAdBlockEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.AD_BLOCK_ENABLED] = enabled }
    }

    suspend fun setTestUrl(url: String) {
        val cleaned = url.trim().ifBlank { "https://www.gstatic.com/generate_204" }
        context.dataStore.edit { it[Keys.TEST_URL] = cleaned }
    }

    suspend fun recordTrafficDelta(deltaUp: Long, deltaDown: Long) {
        if (deltaUp <= 0L && deltaDown <= 0L) return
        val today = currentDateKey()
        val month = currentMonthKey()
        context.dataStore.edit { prefs ->
            val current = TrafficUsageSnapshot(
                dailyDate = prefs[Keys.DAILY_USAGE_DATE].orEmpty(),
                dailyUploadBytes = prefs[Keys.DAILY_UPLOAD_BYTES] ?: 0L,
                dailyDownloadBytes = prefs[Keys.DAILY_DOWNLOAD_BYTES] ?: 0L,
                monthlyMonth = prefs[Keys.MONTHLY_USAGE_MONTH].orEmpty(),
                monthlyUploadBytes = prefs[Keys.MONTHLY_UPLOAD_BYTES] ?: 0L,
                monthlyDownloadBytes = prefs[Keys.MONTHLY_DOWNLOAD_BYTES] ?: 0L
            )
            val updated = accumulateTrafficUsage(current, deltaUp, deltaDown, today, month)
            prefs[Keys.DAILY_USAGE_DATE] = updated.dailyDate
            prefs[Keys.DAILY_UPLOAD_BYTES] = updated.dailyUploadBytes
            prefs[Keys.DAILY_DOWNLOAD_BYTES] = updated.dailyDownloadBytes
            prefs[Keys.MONTHLY_USAGE_MONTH] = updated.monthlyMonth
            prefs[Keys.MONTHLY_UPLOAD_BYTES] = updated.monthlyUploadBytes
            prefs[Keys.MONTHLY_DOWNLOAD_BYTES] = updated.monthlyDownloadBytes
        }
    }

    suspend fun resetTrafficUsage() {
        val today = currentDateKey()
        val month = currentMonthKey()
        context.dataStore.edit { prefs ->
            prefs[Keys.DAILY_USAGE_DATE] = today
            prefs[Keys.DAILY_UPLOAD_BYTES] = 0L
            prefs[Keys.DAILY_DOWNLOAD_BYTES] = 0L
            prefs[Keys.MONTHLY_USAGE_MONTH] = month
            prefs[Keys.MONTHLY_UPLOAD_BYTES] = 0L
            prefs[Keys.MONTHLY_DOWNLOAD_BYTES] = 0L
        }
    }

    suspend fun getTelegramLastUpdateOffset(): Long {
        return context.dataStore.data.first()[longPreferencesKey("tg_last_update_offset")] ?: 0L
    }

    suspend fun setTelegramLastUpdateOffset(offset: Long) {
        context.dataStore.edit { prefs ->
            prefs[longPreferencesKey("tg_last_update_offset")] = offset.coerceAtLeast(0L)
        }
    }

    private fun uidKeyPrefix(uid: String): String =
        uid.trim().replace(Regex("[^a-zA-Z0-9_-]"), "_").ifBlank { "default" }

    suspend fun getKnownCloudProfileIds(uid: String): Set<String> {
        val key = stringSetPreferencesKey("known_cloud_profiles_${uidKeyPrefix(uid)}")
        return context.dataStore.data.first()[key] ?: emptySet()
    }

    suspend fun setKnownCloudProfileIds(uid: String, ids: Set<String>) {
        val key = stringSetPreferencesKey("known_cloud_profiles_${uidKeyPrefix(uid)}")
        context.dataStore.edit { it[key] = ids }
    }

    suspend fun getKnownCloudSubIds(uid: String): Set<String> {
        val key = stringSetPreferencesKey("known_cloud_subs_${uidKeyPrefix(uid)}")
        return context.dataStore.data.first()[key] ?: emptySet()
    }

    suspend fun setKnownCloudSubIds(uid: String, ids: Set<String>) {
        val key = stringSetPreferencesKey("known_cloud_subs_${uidKeyPrefix(uid)}")
        context.dataStore.edit { it[key] = ids }
    }

    suspend fun getDeletedCloudProfileIds(uid: String): Set<String> {
        val key = stringSetPreferencesKey("deleted_cloud_profiles_${uidKeyPrefix(uid)}")
        return context.dataStore.data.first()[key] ?: emptySet()
    }

    suspend fun setDeletedCloudProfileIds(uid: String, ids: Set<String>) {
        val key = stringSetPreferencesKey("deleted_cloud_profiles_${uidKeyPrefix(uid)}")
        context.dataStore.edit { it[key] = ids }
    }

    suspend fun getDeletedCloudSubIds(uid: String): Set<String> {
        val key = stringSetPreferencesKey("deleted_cloud_subs_${uidKeyPrefix(uid)}")
        return context.dataStore.data.first()[key] ?: emptySet()
    }

    suspend fun setDeletedCloudSubIds(uid: String, ids: Set<String>) {
        val key = stringSetPreferencesKey("deleted_cloud_subs_${uidKeyPrefix(uid)}")
        context.dataStore.edit { it[key] = ids }
    }
}
