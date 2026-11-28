package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.model.Subscription

@Entity(tableName = "subscriptions")
data class SubscriptionEntity(
    @PrimaryKey val id: String,
    val name: String,
    val url: String,
    val userAgent: String = "OrcaClient/1.0",
    val customHeaders: Map<String, String> = emptyMap(),
    val updateIntervalMinutes: Int = 1440,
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
) {
    fun toDomain(): Subscription = Subscription(
        id = id,
        name = name,
        url = url,
        userAgent = userAgent,
        customHeaders = customHeaders,
        updateIntervalMinutes = updateIntervalMinutes,
        isAutoUpdate = isAutoUpdate,
        updateOnlyOnWifi = updateOnlyOnWifi,
        uploadBytes = uploadBytes,
        downloadBytes = downloadBytes,
        totalBytes = totalBytes,
        expireTimestamp = expireTimestamp,
        lastUpdated = lastUpdated,
        nodeCount = nodeCount,
        statusMessage = statusMessage,
        webPageUrl = webPageUrl,
        supportUrl = supportUrl,
        filterRegex = filterRegex,
        isEnabled = isEnabled
    )

    companion object {
        fun fromDomain(sub: Subscription): SubscriptionEntity = SubscriptionEntity(
            id = sub.id,
            name = sub.name,
            url = sub.url,
            userAgent = sub.userAgent,
            customHeaders = sub.customHeaders,
            updateIntervalMinutes = sub.updateIntervalMinutes,
            isAutoUpdate = sub.isAutoUpdate,
            updateOnlyOnWifi = sub.updateOnlyOnWifi,
            uploadBytes = sub.uploadBytes,
            downloadBytes = sub.downloadBytes,
            totalBytes = sub.totalBytes,
            expireTimestamp = sub.expireTimestamp,
            lastUpdated = sub.lastUpdated,
            nodeCount = sub.nodeCount,
            statusMessage = sub.statusMessage,
            webPageUrl = sub.webPageUrl,
            supportUrl = sub.supportUrl,
            filterRegex = sub.filterRegex,
            isEnabled = sub.isEnabled
        )
    }
}
