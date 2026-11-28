package com.example.data.license

import com.example.data.parser.ShareLinkParser
import com.example.data.preferences.OrcaPreferences
import com.example.data.remote.CloudSyncRepository
import com.example.data.repository.ProfileRepository
import com.example.data.repository.SubscriptionRepository
import com.example.model.Subscription
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

data class LicenseActivationResult(
    val session: ActiveLicenseSession,
    val importedNodeCount: Int,
    val message: String
)

class LicenseActivationService(
    private val preferences: OrcaPreferences,
    private val subscriptionRepository: SubscriptionRepository,
    private val profileRepository: ProfileRepository,
    private val cloudRepository: CloudSyncRepository? = null
) {
    suspend fun activateLicenseKey(
        rawInput: String,
        isPersian: Boolean
    ): Result<LicenseActivationResult> = withContext(Dispatchers.IO) {
        runCatching {
            val trimmed = rawInput.trim()
            require(trimmed.isNotBlank()) {
                if (isPersian) "لطفاً کد یا کلید لایسنس را وارد کنید" else "Please enter a license key or code"
            }

            val deviceId = preferences.getOrCreateDeviceId()

            val session: ActiveLicenseSession = when {
                LicenseManager.isPortableKey(trimmed) -> {
                    val decoded = LicenseManager.decodePortableKey(trimmed).getOrThrow()
                    // Optional cloud device-limit sync if user is also signed in
                    if (cloudRepository != null && FirebaseAuth.getInstance().currentUser != null) {
                        cloudRepository.redeemLicenseIfExists(decoded.code, deviceId)
                    }
                    ActiveLicenseSession(
                        code = decoded.code,
                        title = decoded.title,
                        grantType = decoded.grantType,
                        payload = decoded.payload,
                        panelName = decoded.panelName,
                        panelUsername = decoded.panelUsername,
                        trafficLimitBytes = decoded.trafficLimitBytes,
                        expireAtMs = decoded.expireAtMs,
                        maxDevices = decoded.maxDevices,
                        activatedAtMs = System.currentTimeMillis()
                    )
                }

                LicenseManager.isCloudShortCode(trimmed) -> {
                    val repo = cloudRepository
                    val currentUser = FirebaseAuth.getInstance().currentUser
                    if (repo == null || currentUser == null) {
                        error(
                            if (isPersian) {
                                "کد کوتاه (${trimmed.uppercase()}) نیاز به اتصال ابر دارد؛ برای فعال‌سازی کاملاً آفلاین و بدون جیمیل، کلید کامل «ORCA1-...» را وارد کنید یا ابتدا با VPN وارد شوید."
                            } else {
                                "Short code requires Google Sign-In. Paste the full offline key (ORCA1-...) for Gmail-free activation, or connect VPN & sign in first."
                            }
                        )
                    }
                    val cloudRecord = repo.redeemLicenseByCode(trimmed.uppercase(), deviceId).getOrThrow()
                    ActiveLicenseSession(
                        code = cloudRecord.code,
                        title = cloudRecord.title,
                        grantType = cloudRecord.grantType,
                        payload = cloudRecord.payload,
                        panelName = cloudRecord.panelName,
                        panelUsername = cloudRecord.panelUsername,
                        trafficLimitBytes = cloudRecord.trafficLimitBytes,
                        expireAtMs = cloudRecord.expireAtMs,
                        maxDevices = cloudRecord.maxDevices,
                        activatedAtMs = System.currentTimeMillis()
                    )
                }

                else -> {
                    error(
                        if (isPersian) {
                            "فرمت لایسنس معتبر نیست. کلید لایسنس باید با ORCA1- یا ORCA- شروع شود."
                        } else {
                            "Invalid license format. Key must start with ORCA1- or ORCA-."
                        }
                    )
                }
            }

            // Apply Subscription or Server nodes locally
            var importedCount = 0
            if (session.grantType == IssuedLicenseEntity.GRANT_SUBSCRIPTION ||
                session.payload.startsWith("http://", true) ||
                session.payload.startsWith("https://", true)
            ) {
                val subId = "lic_${session.code}"
                val sub = Subscription(
                    id = subId,
                    name = session.title.ifBlank { "OrcaNet License" },
                    url = session.payload.trim(),
                    isEnabled = true,
                    isAutoUpdate = true,
                    totalBytes = session.trafficLimitBytes,
                    expireTimestamp = session.expireAtMs
                )
                subscriptionRepository.insertSubscription(sub)
                val syncResult = runCatching { subscriptionRepository.syncSubscription(subId) }.getOrNull()
                importedCount = syncResult?.totalParsed ?: 0
            } else {
                val parsed = ShareLinkParser.parse(session.payload)
                if (parsed.isNotEmpty()) {
                    val prepared = parsed.mapIndexed { idx, prof ->
                        prof.copy(
                            id = "lic_${session.code}_$idx",
                            name = if (parsed.size == 1 && session.title.isNotBlank()) session.title else prof.name
                        )
                    }
                    profileRepository.insertProfiles(prepared)
                    importedCount = prepared.size
                } else {
                    val fallbackId = UUID.randomUUID().toString()
                    error(
                        if (isPersian) "کانفیگ معتبر درون لایسنس ($fallbackId) یافت نشد"
                        else "No valid proxy nodes inside license"
                    )
                }
            }

            preferences.setActiveLicenseSession(session)

            val msg = if (isPersian) {
                if (importedCount > 0) {
                    "لایسنس «${session.title}» فعال شد و $importedCount سرور آماده اتصال اضافه گردید!"
                } else {
                    "لایسنس «${session.title}» فعال شد! اشتراک شما آماده بروزرسانی و اتصال است."
                }
            } else {
                if (importedCount > 0) {
                    "License '${session.title}' activated with $importedCount server(s)!"
                } else {
                    "License '${session.title}' activated!"
                }
            }

            LicenseActivationResult(
                session = session,
                importedNodeCount = importedCount,
                message = msg
            )
        }
    }
}
