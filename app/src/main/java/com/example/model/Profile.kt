package com.example.model

enum class ProtocolType {
    VLESS,
    VMESS,
    TROJAN,
    SHADOWSOCKS,
    SOCKS,
    HTTP,
    WIREGUARD,
    HYSTERIA2,
    TUIC
}

enum class TransportType {
    TCP,
    WS,
    GRPC,
    HTTP_UPGRADE,
    SPLIT_HTTP,
    HTTP2,
    MKCP,
    QUIC
}

enum class SecurityType {
    NONE,
    TLS,
    REALITY,
    XTLS
}

enum class UtlsFingerprint(val value: String) {
    CHROME("chrome"),
    FIREFOX("firefox"),
    SAFARI("safari"),
    IOS("ios"),
    ANDROID("android"),
    EDGE("edge"),
    RANDOM("random"),
    RANDOMIZED("randomized")
}

data class Profile(
    val id: String,
    val name: String,
    val serverAddress: String,
    val serverPort: Int,
    val protocol: ProtocolType,
    val transport: TransportType = TransportType.TCP,
    val security: SecurityType = SecurityType.NONE,
    // Credentials
    val uuid: String = "",
    val password: String = "",
    val alterId: Int = 0,
    val cipherMethod: String = "", // for Shadowsocks (e.g. 2022-blake3-aes-128-gcm, chacha20-ietf-poly1305)
    // TLS / REALITY settings
    val sni: String = "",
    val alpn: List<String> = emptyList(),
    val fingerprint: String = "chrome",
    val allowInsecure: Boolean = false,
    val flow: String = "", // e.g. xtls-rprx-vision
    val publicKey: String = "", // REALITY pbk
    val shortId: String = "",   // REALITY sid
    val spiderX: String = "",   // REALITY spx
    // Transport parameters
    val path: String = "",      // WebSocket path, HTTP path
    val host: String = "",      // HTTP host header, WS host header
    val serviceName: String = "", // gRPC serviceName
    val kcpHeaderType: String = "none",
    val kcpSeed: String = "",
    // WireGuard / Hysteria / TUIC specific
    val privateKey: String = "",
    val peerPublicKey: String = "",
    val localAddress: String = "",
    val mtu: Int = 1420,
    val reserved: List<Int> = emptyList(),
    val congestionControl: String = "bbr",
    // Metadata
    val subscriptionId: String? = null,
    val isFavorite: Boolean = false,
    val pingMs: Int = -1,
    val realDelayMs: Int = -1,
    val lastTestTime: Long = 0L,
    val uploadBytes: Long = 0L,
    val downloadBytes: Long = 0L,
    val countryCode: String = "",
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val rawShareLink: String = ""
)
