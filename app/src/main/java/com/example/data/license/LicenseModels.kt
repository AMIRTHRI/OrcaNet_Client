package com.example.data.license

import androidx.annotation.Keep
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Entity(tableName = "issued_licenses")
data class IssuedLicenseEntity(
    @PrimaryKey val code: String,
    val title: String,
    val grantType: String = GRANT_SUBSCRIPTION,
    val payload: String,
    val portableKey: String,
    val panelId: String = "",
    val panelName: String = "",
    val panelType: String = "",
    val panelUsername: String = "",
    val trafficLimitBytes: Long = 0L,
    val durationDays: Int = 0,
    val expireAtMs: Long = 0L,
    val maxDevices: Int = 1,
    val revoked: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis()
) {
    companion object {
        const val GRANT_SUBSCRIPTION = "SUBSCRIPTION"
        const val GRANT_PROFILE = "PROFILE"
    }
}

@Keep
@IgnoreExtraProperties
data class CloudLicenseRecord(
    @DocumentId val id: String = "",
    val code: String = "",
    val title: String = "",
    val grantType: String = IssuedLicenseEntity.GRANT_SUBSCRIPTION,
    val payload: String = "",
    val panelId: String = "",
    val panelName: String = "",
    val panelType: String = "",
    val panelUsername: String = "",
    val trafficLimitBytes: Long = 0L,
    val durationDays: Int = 0,
    val expireAtMs: Long = 0L,
    val maxDevices: Int = 1,
    val boundDeviceIds: List<String> = emptyList(),
    val claimedByUids: List<String> = emptyList(),
    val revoked: Boolean = false,
    val createdByUid: String = "",
    val createdByEmail: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toCreateMap(adminUid: String, adminEmail: String): Map<String, Any> = mapOf(
        "code" to code.trim().take(64),
        "title" to title.trim().ifBlank { "OrcaNet VIP" }.take(120),
        "grantType" to grantType,
        "payload" to payload.trim().take(8192),
        "panelId" to panelId.take(128),
        "panelName" to panelName.take(120),
        "panelType" to panelType.take(40),
        "panelUsername" to panelUsername.take(120),
        "trafficLimitBytes" to trafficLimitBytes.coerceAtLeast(0L),
        "durationDays" to durationDays.coerceIn(0, 36500),
        "expireAtMs" to expireAtMs.coerceAtLeast(0L),
        "maxDevices" to maxDevices.coerceIn(0, 50),
        "boundDeviceIds" to boundDeviceIds.take(50),
        "claimedByUids" to claimedByUids.take(50),
        "revoked" to revoked,
        "createdByUid" to adminUid,
        "createdByEmail" to adminEmail.take(200),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp()
    )
}

data class ActiveLicenseSession(
    val code: String = "",
    val title: String = "",
    val grantType: String = IssuedLicenseEntity.GRANT_SUBSCRIPTION,
    val payload: String = "",
    val panelName: String = "",
    val panelUsername: String = "",
    val trafficLimitBytes: Long = 0L,
    val expireAtMs: Long = 0L,
    val maxDevices: Int = 1,
    val activatedAtMs: Long = 0L
) {
    val isActive: Boolean get() = code.isNotBlank() && payload.isNotBlank()
    val isExpired: Boolean get() = expireAtMs > 0L && System.currentTimeMillis() > expireAtMs
}

data class DecodedPortableLicense(
    val code: String,
    val title: String,
    val grantType: String,
    val payload: String,
    val panelName: String,
    val panelUsername: String,
    val trafficLimitBytes: Long,
    val durationDays: Int,
    val expireAtMs: Long,
    val maxDevices: Int
)
