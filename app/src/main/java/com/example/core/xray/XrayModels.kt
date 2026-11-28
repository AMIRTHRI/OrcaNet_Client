package com.example.core.xray

import java.util.Locale

enum class XrayState {
    STOPPED,
    INITIALIZING,
    CONNECTING,
    CONNECTED,
    RECONNECTING,
    DISCONNECTING,
    ERROR;

    val isRunning: Boolean
        get() = this == CONNECTED || this == CONNECTING || this == RECONNECTING
}

enum class XrayLogLevel {
    DEBUG, INFO, WARNING, ERROR
}

data class XrayTrafficStats(
    val uplinkBytes: Long = 0L,
    val downlinkBytes: Long = 0L,
    val uplinkSpeedBps: Long = 0L,
    val downlinkSpeedBps: Long = 0L,
    val activeConnections: Int = 0,
    val deltaUpBytes: Long = 0L,
    val deltaDownBytes: Long = 0L
) {
    val formattedUpSpeed: String
        get() = formatSpeed(uplinkSpeedBps)

    val formattedDownSpeed: String
        get() = formatSpeed(downlinkSpeedBps)

    val formattedTotalUpload: String
        get() = formatBytes(uplinkBytes)

    val formattedTotalDownload: String
        get() = formatBytes(downlinkBytes)

    companion object {
        fun formatSpeed(bps: Long): String {
            val bytes = bps / 8
            return when {
                bytes < 1024 -> "$bytes B/s"
                bytes < 1024 * 1024 -> "${bytes / 1024} KB/s"
                else -> String.format(Locale.US, "%.1f MB/s", bytes.toDouble() / (1024 * 1024))
            }
        }

        fun formatBytes(bytes: Long): String {
            return when {
                bytes < 1024 -> "$bytes B"
                bytes < 1024 * 1024 -> String.format(Locale.US, "%.1f KB", bytes.toDouble() / 1024)
                bytes < 1024 * 1024 * 1024 -> String.format(Locale.US, "%.1f MB", bytes.toDouble() / (1024 * 1024))
                else -> String.format(Locale.US, "%.2f GB", bytes.toDouble() / (1024 * 1024 * 1024))
            }
        }
    }
}

data class XrayLogEntry(
    val timestamp: Long = System.currentTimeMillis(),
    val level: XrayLogLevel = XrayLogLevel.INFO,
    val message: String,
    val tag: String = "XrayCore"
) {
    val formattedTimestamp: String
        get() = java.text.SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(java.util.Date(timestamp))

    override fun toString(): String = "[$formattedTimestamp] [$level] $message"
}

data class XrayDelayResult(
    val delayMs: Long,
    val isSuccess: Boolean,
    val errorMessage: String? = null,
    val probedUrl: String? = null,
    val diagnosticHint: String? = null
)
