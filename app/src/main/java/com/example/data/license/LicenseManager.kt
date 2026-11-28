package com.example.data.license

import android.util.Base64
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom

object LicenseManager {

    private const val PREFIX = "ORCA1-"
    private const val INTEGRITY_SALT = "OrcaNet-Portable-License-v1"
    private const val CODE_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private val random = SecureRandom()

    fun generateShortCode(): String {
        val part1 = (1..4).map { CODE_ALPHABET[random.nextInt(CODE_ALPHABET.length)] }.joinToString("")
        val part2 = (1..4).map { CODE_ALPHABET[random.nextInt(CODE_ALPHABET.length)] }.joinToString("")
        return "ORCA-$part1-$part2"
    }

    fun encodePortableKey(
        code: String,
        title: String,
        grantType: String,
        payload: String,
        panelName: String = "",
        panelUsername: String = "",
        trafficLimitBytes: Long = 0L,
        durationDays: Int = 0,
        expireAtMs: Long = 0L,
        maxDevices: Int = 1
    ): String {
        val core = JSONObject().apply {
            put("c", code.trim())
            put("t", title.trim().ifBlank { "OrcaNet Plan" })
            put("g", grantType)
            put("p", payload.trim())
            if (panelName.isNotBlank()) put("pn", panelName.trim())
            if (panelUsername.isNotBlank()) put("pu", panelUsername.trim())
            put("tb", trafficLimitBytes.coerceAtLeast(0L))
            put("d", durationDays.coerceAtLeast(0))
            put("e", expireAtMs.coerceAtLeast(0L))
            put("m", maxDevices.coerceIn(0, 50))
            put("sig", computeIntegrityTag(code.trim(), payload.trim(), expireAtMs, maxDevices))
        }
        val bytes = core.toString().toByteArray(Charsets.UTF_8)
        val encoded = Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        return "$PREFIX$encoded"
    }

    fun decodePortableKey(rawKey: String): Result<DecodedPortableLicense> = runCatching {
        val trimmed = rawKey.trim()
        require(trimmed.startsWith(PREFIX, ignoreCase = false)) {
            "کد لایسنس آفلاین باید با $PREFIX شروع شود"
        }
        val b64 = trimmed.removePrefix(PREFIX)
        val decodedBytes = Base64.decode(b64, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
        val json = JSONObject(String(decodedBytes, Charsets.UTF_8))

        val code = json.getString("c").trim()
        val title = json.optString("t", "OrcaNet Plan")
        val grantType = json.optString("g", IssuedLicenseEntity.GRANT_SUBSCRIPTION)
        val payload = json.getString("p").trim()
        val panelName = json.optString("pn", "")
        val panelUsername = json.optString("pu", "")
        val trafficLimitBytes = json.optLong("tb", 0L)
        val durationDays = json.optInt("d", 0)
        val expireAtMs = json.optLong("e", 0L)
        val maxDevices = json.optInt("m", 1)
        val sig = json.optString("sig", "")

        val expectedSig = computeIntegrityTag(code, payload, expireAtMs, maxDevices)
        require(sig == expectedSig) {
            "امضای لایسنس نامعتبر است یا کلید دستکاری شده است"
        }
        require(payload.isNotBlank()) { "محتوای اشتراک یا سرور داخل لایسنس خالی است" }
        require(expireAtMs == 0L || System.currentTimeMillis() <= expireAtMs) {
            "اعتبار زمانی این لایسنس به پایان رسیده است"
        }

        DecodedPortableLicense(
            code = code,
            title = title,
            grantType = grantType,
            payload = payload,
            panelName = panelName,
            panelUsername = panelUsername,
            trafficLimitBytes = trafficLimitBytes,
            durationDays = durationDays,
            expireAtMs = expireAtMs,
            maxDevices = maxDevices
        )
    }

    fun isPortableKey(input: String): Boolean = input.trim().startsWith(PREFIX)

    fun isCloudShortCode(input: String): Boolean =
        Regex("^ORCA-[A-Z0-9]{4}-[A-Z0-9]{4}$", RegexOption.IGNORE_CASE).matches(input.trim())

    private fun computeIntegrityTag(
        code: String,
        payload: String,
        expireAtMs: Long,
        maxDevices: Int
    ): String {
        val raw = "$INTEGRITY_SALT|$code|$payload|$expireAtMs|$maxDevices"
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.take(6).joinToString("") { "%02x".format(it) }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "نامحدود"
        val gb = bytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
        return if (gb >= 1.0) String.format("%.2f GB", gb)
        else {
            val mb = bytes.toDouble() / (1024.0 * 1024.0)
            String.format("%.1f MB", mb)
        }
    }
}
