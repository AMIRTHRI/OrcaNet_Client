package com.example.data.remote

import androidx.annotation.Keep
import com.example.data.parser.ShareLinkParser
import com.example.model.Profile
import com.example.model.ProtocolType
import com.example.model.SecurityType
import com.example.model.Subscription
import com.example.model.TransportType
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.security.MessageDigest

@Keep
@IgnoreExtraProperties
data class UserAccount(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String? = null,
    val lastSyncedAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class EmailGrant(
    @DocumentId val id: String = "",
    val targetEmail: String = "",
    val grantType: String = GRANT_TYPE_SUBSCRIPTION,
    val title: String = "",
    val payload: String = "",
    val createdByUid: String = "",
    val createdByEmail: String = "",
    val claimedByUid: String? = null,
    val claimed: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    companion object {
        const val GRANT_TYPE_PROFILE = "PROFILE"
        const val GRANT_TYPE_SUBSCRIPTION = "SUBSCRIPTION"
    }
}

@Keep
@IgnoreExtraProperties
data class AdminEmailRecord(
    @DocumentId val id: String = "",
    val email: String = "",
    val role: String = "ADMIN",
    val addedByUid: String = "",
    val addedByEmail: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val serverAddress: String = "",
    val serverPort: Long = 443L,
    val protocol: String = ProtocolType.VLESS.name,
    val transport: String = TransportType.TCP.name,
    val security: String = SecurityType.NONE.name,
    val rawShareLink: String = "",
    val subscriptionId: String? = null,
    val favorite: Boolean = false,
    val countryCode: String = "",
    val sortOrder: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toDomainProfile(): Profile {
        val parsed = rawShareLink.takeIf { it.isNotBlank() }?.let {
            ShareLinkParser.parse(it).firstOrNull()
        }
        val resolvedProto = enumValues<ProtocolType>().firstOrNull { it.name == protocol } ?: ProtocolType.VLESS
        val resolvedTransport = enumValues<TransportType>().firstOrNull { it.name == transport } ?: TransportType.TCP
        val resolvedSecurity = enumValues<SecurityType>().firstOrNull { it.name == security } ?: SecurityType.NONE
        val safePort = serverPort.toInt().coerceIn(1, 65535)

        return if (parsed != null) {
            parsed.copy(
                id = id.ifBlank { parsed.id },
                name = name.ifBlank { parsed.name },
                subscriptionId = subscriptionId?.takeIf { it.isNotBlank() },
                isFavorite = favorite,
                countryCode = countryCode.ifBlank { parsed.countryCode },
                sortOrder = sortOrder.toInt().coerceAtLeast(0),
                rawShareLink = rawShareLink
            )
        } else {
            Profile(
                id = id.ifBlank { "cloud_${serverAddress}_${safePort}" },
                name = name.ifBlank { serverAddress },
                serverAddress = serverAddress,
                serverPort = safePort,
                protocol = resolvedProto,
                transport = resolvedTransport,
                security = resolvedSecurity,
                subscriptionId = subscriptionId?.takeIf { it.isNotBlank() },
                isFavorite = favorite,
                countryCode = countryCode,
                sortOrder = sortOrder.toInt().coerceAtLeast(0),
                rawShareLink = rawShareLink
            )
        }
    }
}

@Keep
@IgnoreExtraProperties
data class CloudSubscription(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val url: String = "",
    val enabled: Boolean = true,
    val autoUpdate: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toDomainSubscription(): Subscription {
        return Subscription(
            id = id,
            name = name,
            url = url,
            isEnabled = enabled,
            isAutoUpdate = autoUpdate
        )
    }
}

internal fun sanitizeFirestoreId(raw: String): String {
    val trimmed = raw.trim()
    val validRegex = Regex("^[a-zA-Z0-9_\\-]+$")
    if (trimmed.isNotEmpty() && trimmed.length <= 128 && validRegex.matches(trimmed)) {
        return trimmed
    }
    val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
    return digest.take(16).joinToString("") { "%02x".format(it) }
}

internal fun Profile.toFirestoreCreateMap(uid: String): Map<String, Any> {
    val resolvedLink = rawShareLink.ifBlank {
        when (protocol) {
            ProtocolType.VLESS -> ShareLinkParser.generateVless(this)
            ProtocolType.VMESS -> ShareLinkParser.generateVmess(this)
            ProtocolType.TROJAN -> ShareLinkParser.generateTrojan(this)
            ProtocolType.SHADOWSOCKS -> ShareLinkParser.generateShadowsocks(this)
            else -> ""
        }
    }.take(8192)
    val safeSubId = subscriptionId?.takeIf { it.isNotBlank() }?.let(::sanitizeFirestoreId)

    @Suppress("UNCHECKED_CAST")
    return mapOf(
        "userId" to uid,
        "name" to name.trim().ifBlank { serverAddress }.take(120),
        "serverAddress" to serverAddress.trim().ifBlank { "unknown" }.take(255),
        "serverPort" to serverPort.coerceIn(1, 65535),
        "protocol" to protocol.name.take(30),
        "transport" to transport.name.take(30),
        "security" to security.name.take(30),
        "rawShareLink" to resolvedLink,
        "subscriptionId" to safeSubId,
        "favorite" to isFavorite,
        "countryCode" to countryCode.take(16),
        "sortOrder" to sortOrder.coerceIn(0, 1_000_000),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    ).filterValues { it != null } as Map<String, Any>
}

internal fun Profile.toFirestoreUpdateMap(): Map<String, Any> {
    val resolvedLink = rawShareLink.ifBlank {
        when (protocol) {
            ProtocolType.VLESS -> ShareLinkParser.generateVless(this)
            ProtocolType.VMESS -> ShareLinkParser.generateVmess(this)
            ProtocolType.TROJAN -> ShareLinkParser.generateTrojan(this)
            ProtocolType.SHADOWSOCKS -> ShareLinkParser.generateShadowsocks(this)
            else -> ""
        }
    }.take(8192)
    val safeSubId = subscriptionId?.takeIf { it.isNotBlank() }?.let(::sanitizeFirestoreId)

    @Suppress("UNCHECKED_CAST")
    return mapOf(
        "name" to name.trim().ifBlank { serverAddress }.take(120),
        "serverAddress" to serverAddress.trim().ifBlank { "unknown" }.take(255),
        "serverPort" to serverPort.coerceIn(1, 65535),
        "protocol" to protocol.name.take(30),
        "transport" to transport.name.take(30),
        "security" to security.name.take(30),
        "rawShareLink" to resolvedLink,
        "subscriptionId" to safeSubId,
        "favorite" to isFavorite,
        "countryCode" to countryCode.take(16),
        "sortOrder" to sortOrder.coerceIn(0, 1_000_000),
        "updatedAt" to FieldValue.serverTimestamp()
    ).filterValues { it != null } as Map<String, Any>
}

internal fun Subscription.toFirestoreCreateMap(uid: String): Map<String, Any> {
    return mapOf(
        "userId" to uid,
        "name" to name.trim().ifBlank { "Subscription" }.take(120),
        "url" to url.trim().ifBlank { "https://invalid" }.take(2048),
        "enabled" to isEnabled,
        "autoUpdate" to isAutoUpdate,
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

internal fun Subscription.toFirestoreUpdateMap(): Map<String, Any> {
    return mapOf(
        "name" to name.trim().ifBlank { "Subscription" }.take(120),
        "url" to url.trim().ifBlank { "https://invalid" }.take(2048),
        "enabled" to isEnabled,
        "autoUpdate" to isAutoUpdate,
        "updatedAt" to FieldValue.serverTimestamp()
    )
}
