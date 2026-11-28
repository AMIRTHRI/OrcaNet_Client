package com.example.data.parser

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class SubscriptionUserInfo(
    val uploadBytes: Long = 0L,
    val downloadBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val expireTimestamp: Long = 0L
) {
    val usedBytes: Long
        get() = uploadBytes + downloadBytes

    val usagePercentage: Float
        get() = if (totalBytes > 0) {
            ((usedBytes.toFloat() / totalBytes.toFloat()) * 100f).coerceIn(0f, 100f)
        } else {
            0f
        }

    val remainingBytes: Long
        get() = if (totalBytes > usedBytes) totalBytes - usedBytes else 0L

    val isExpired: Boolean
        get() = expireTimestamp > 0 && expireTimestamp * 1000L < System.currentTimeMillis()

    fun formattedUsed(): String = formatBytes(usedBytes)
    fun formattedTotal(): String = if (totalBytes > 0) formatBytes(totalBytes) else "∞"
    fun formattedRemaining(): String = if (totalBytes > 0) formatBytes(remainingBytes) else "∞"

    fun formattedExpiryDate(locale: Locale = Locale.getDefault()): String {
        if (expireTimestamp <= 0) return "No Expiry"
        val millis = if (expireTimestamp < 10_000_000_000L) expireTimestamp * 1000L else expireTimestamp
        val diffDays = (millis - System.currentTimeMillis()) / (1000 * 60 * 60 * 24)
        val sdf = SimpleDateFormat("yyyy-MM-dd", locale)
        val dateStr = sdf.format(Date(millis))
        return when {
            diffDays < 0 -> "Expired ($dateStr)"
            diffDays == 0L -> "Expires today"
            diffDays == 1L -> "Expires tomorrow"
            diffDays < 30L -> "$diffDays days left ($dateStr)"
            else -> dateStr
        }
    }

    companion object {
        fun formatBytes(bytes: Long): String {
            if (bytes <= 0) return "0 B"
            val units = arrayOf("B", "KB", "MB", "GB", "TB", "PB")
            var value = bytes.toDouble()
            var unitIndex = 0
            while (value >= 1024 && unitIndex < units.size - 1) {
                value /= 1024
                unitIndex++
            }
            return String.format(Locale.US, "%.2f %s", value, units[unitIndex])
        }

        /**
         * Parses "Subscription-Userinfo: upload=1073741824; download=10737418240; total=107374182400; expire=1700000000"
         */
        fun parse(headerValue: String?): SubscriptionUserInfo {
            if (headerValue.isNullOrBlank()) return SubscriptionUserInfo()

            var upload = 0L
            var download = 0L
            var total = 0L
            var expire = 0L

            val tokens = headerValue.split(';', ',')
            for (token in tokens) {
                val parts = token.trim().split('=', limit = 2)
                if (parts.size == 2) {
                    val key = parts[0].trim().lowercase()
                    val value = parts[1].trim().toLongOrNull() ?: 0L
                    when (key) {
                        "upload" -> upload = value
                        "download" -> download = value
                        "total" -> total = value
                        "expire" -> expire = value
                    }
                }
            }

            return SubscriptionUserInfo(
                uploadBytes = upload,
                downloadBytes = download,
                totalBytes = total,
                expireTimestamp = expire
            )
        }
    }
}
