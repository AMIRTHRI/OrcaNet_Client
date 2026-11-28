package com.example.model

data class Subscription(
    val id: String,
    val name: String,
    val url: String,
    val userAgent: String = "OrcaClient/1.0",
    val customHeaders: Map<String, String> = emptyMap(),
    val updateIntervalMinutes: Int = 1440, // default 24h
    val isAutoUpdate: Boolean = true,
    val updateOnlyOnWifi: Boolean = false,
    val uploadBytes: Long = 0L,
    val downloadBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val expireTimestamp: Long = 0L,
    val lastUpdated: Long = 0L,
    val nodeCount: Int = 0,
    val statusMessage: String = "",
    val webPageUrl: String = "",
    val supportUrl: String = "",
    val filterRegex: String = "",
    val isEnabled: Boolean = true
)

data class LatencyRecord(
    val id: Long = 0,
    val profileId: String,
    val timestamp: Long = System.currentTimeMillis(),
    val tcpPingMs: Int,
    val realDelayMs: Int
)

enum class RoutingOutbound {
    PROXY,
    DIRECT,
    BLOCK
}

enum class RoutingRuleType {
    DOMAIN,
    GEOSITE,
    GEOIP,
    IP_CIDR,
    PORT,
    PROTOCOL
}

data class RoutingRule(
    val id: String,
    val name: String,
    val type: RoutingRuleType,
    val values: List<String>,
    val outbound: RoutingOutbound = RoutingOutbound.PROXY,
    val isEnabled: Boolean = true,
    val priority: Int = 0
)
