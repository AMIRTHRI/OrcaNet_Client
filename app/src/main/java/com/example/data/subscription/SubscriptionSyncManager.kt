package com.example.data.subscription

import com.example.core.network.PingManager
import com.example.data.local.OrcaDatabase
import com.example.data.local.ProfileEntity
import com.example.data.local.SubscriptionEntity
import com.example.data.parser.ShareLinkParser
import com.example.data.parser.SubscriptionUserInfo
import com.example.model.Profile
import com.example.model.ProtocolType
import com.example.model.Subscription
import com.example.model.TransportType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.regex.Pattern

data class SubscriptionSyncResult(
    val isSuccess: Boolean,
    val totalParsed: Int = 0,
    val addedCount: Int = 0,
    val updatedCount: Int = 0,
    val removedCount: Int = 0,
    val prunedDeadCount: Int = 0,
    val userInfo: SubscriptionUserInfo? = null,
    val errorMessage: String? = null
)

class SubscriptionSyncManager(
    private val database: OrcaDatabase,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
) {
    private val profileDao = database.profileDao()
    private val subscriptionDao = database.subscriptionDao()

    suspend fun sync(
        subscriptionId: String,
        pruneDeadNodes: Boolean = false
    ): SubscriptionSyncResult = withContext(Dispatchers.IO) {
        val entity = subscriptionDao.getSubscriptionById(subscriptionId)
            ?: return@withContext SubscriptionSyncResult(
                isSuccess = false,
                errorMessage = "Subscription not found"
            )

        val subscription = entity.toDomain()
        return@withContext syncSubscription(subscription, pruneDeadNodes = pruneDeadNodes)
    }

    suspend fun syncAllConcurrently(
        subscriptionIds: List<String>,
        maxConcurrency: Int = 3,
        pruneDeadNodes: Boolean = false,
        onCompleted: suspend (String, SubscriptionSyncResult) -> Unit = { _, _ -> }
    ): List<SubscriptionSyncResult> = coroutineScope {
        if (subscriptionIds.isEmpty()) return@coroutineScope emptyList()
        val semaphore = Semaphore(maxConcurrency.coerceIn(1, 5))
        subscriptionIds.map { subId ->
            async(Dispatchers.IO) {
                semaphore.withPermit {
                    val res = sync(subId, pruneDeadNodes = pruneDeadNodes)
                    onCompleted(subId, res)
                    res
                }
            }
        }.awaitAll()
    }

    suspend fun syncSubscription(
        subscription: Subscription,
        pruneDeadNodes: Boolean = false
    ): SubscriptionSyncResult = withContext(Dispatchers.IO) {
        try {
            val requestBuilder = Request.Builder()
                .url(subscription.url)
                .header("User-Agent", subscription.userAgent.ifBlank { "OrcaClient/1.0 (Android; v2ray/clash)" })
                .header("Accept", "*/*")

            // Add custom headers if specified
            for ((key, value) in subscription.customHeaders) {
                requestBuilder.header(key, value)
            }

            val request = requestBuilder.build()
            val response = try {
                val direct = client.newCall(request).execute()
                if (!direct.isSuccessful && com.example.core.network.OrcaProxySelector.isLocalXrayTunnelReady()) {
                    direct.close()
                    client.newBuilder()
                        .proxy(java.net.Proxy(java.net.Proxy.Type.HTTP, java.net.InetSocketAddress("127.0.0.1", 10809)))
                        .build()
                        .newCall(request)
                        .execute()
                } else {
                    direct
                }
            } catch (directErr: Exception) {
                if (com.example.core.network.OrcaProxySelector.isLocalXrayTunnelReady()) {
                    client.newBuilder()
                        .proxy(java.net.Proxy(java.net.Proxy.Type.HTTP, java.net.InetSocketAddress("127.0.0.1", 10809)))
                        .build()
                        .newCall(request)
                        .execute()
                } else {
                    throw directErr
                }
            }

            if (!response.isSuccessful) {
                val errorMsg = "HTTP error ${response.code}: ${response.message}"
                updateSubscriptionStatus(subscription, false, errorMsg)
                return@withContext SubscriptionSyncResult(isSuccess = false, errorMessage = errorMsg)
            }

            // Parse Subscription-Userinfo header
            val userInfoHeader = response.header("Subscription-Userinfo")
                ?: response.header("subscription-userinfo")
            val userInfo = SubscriptionUserInfo.parse(userInfoHeader)

            // Parse response body
            val bodyString = response.body?.string().orEmpty()
            if (bodyString.isBlank()) {
                val errorMsg = "Response body is empty"
                updateSubscriptionStatus(subscription, false, errorMsg)
                return@withContext SubscriptionSyncResult(isSuccess = false, errorMessage = errorMsg)
            }

            // Parse profiles from body (supports base64, plain-text lines, clash/singbox format)
            val parsedRawProfiles = ShareLinkParser.parseSubscription(bodyString)

            if (parsedRawProfiles.isEmpty()) {
                val errorMsg = "No valid proxy configs found in subscription"
                updateSubscriptionStatus(subscription, false, errorMsg)
                return@withContext SubscriptionSyncResult(isSuccess = false, errorMessage = errorMsg)
            }

            // Apply include/exclude regex filters
            val filteredProfiles = applyFilters(parsedRawProfiles, subscription.filterRegex)

            // Deduplicate and merge with existing profiles in DB
            val existingEntities = profileDao.getProfilesBySubscription(subscription.id)
            val existingByFingerprint = existingEntities.associateBy { computeNodeFingerprint(it.toDomain()) }

            var addedCount = 0
            var updatedCount = 0
            val newEntities = mutableListOf<ProfileEntity>()
            val processedFingerprints = mutableSetOf<String>()

            for (parsed in filteredProfiles) {
                val fingerprint = computeNodeFingerprint(parsed)
                if (processedFingerprints.contains(fingerprint)) {
                    continue // Deduplicate within same subscription payload
                }
                processedFingerprints.add(fingerprint)

                val existing = existingByFingerprint[fingerprint]
                if (existing != null) {
                    // Update while preserving user custom stats and favorites
                    val merged = parsed.copy(
                        id = existing.id,
                        subscriptionId = subscription.id,
                        isFavorite = existing.isFavorite,
                        pingMs = existing.pingMs,
                        realDelayMs = existing.realDelayMs,
                        lastTestTime = existing.lastTestTime,
                        sortOrder = existing.sortOrder,
                        createdAt = existing.createdAt
                    )
                    newEntities.add(ProfileEntity.fromDomain(merged))
                    updatedCount++
                } else {
                    // New profile
                    val brandNew = parsed.copy(
                        id = UUID.randomUUID().toString(),
                        subscriptionId = subscription.id,
                        createdAt = System.currentTimeMillis()
                    )
                    newEntities.add(ProfileEntity.fromDomain(brandNew))
                    addedCount++
                }
            }

            // Optional safe dead-node pruning (TCP handshake probe; preserves UDP protocols & protects against full offline wipe)
            var prunedDeadCount = 0
            val finalEntities = if (pruneDeadNodes && newEntities.size > 1) {
                val semaphore = Semaphore(12)
                val probed = coroutineScope {
                    newEntities.map { entity ->
                        async(Dispatchers.IO) {
                            val domain = entity.toDomain()
                            if (!isTcpProbeCandidate(domain)) {
                                entity to true
                            } else {
                                val ping = semaphore.withPermit {
                                    PingManager.testTcpPing(domain.serverAddress, domain.serverPort, timeoutMs = 2000).toInt()
                                }
                                val updatedEntity = if (ping > 0) {
                                    entity.copy(pingMs = ping, lastTestTime = System.currentTimeMillis())
                                } else {
                                    entity
                                }
                                updatedEntity to (ping > 0)
                            }
                        }
                    }.awaitAll()
                }
                val alive = probed.filter { it.second }.map { it.first }
                if (alive.isNotEmpty()) {
                    prunedDeadCount = newEntities.size - alive.size
                    alive
                } else {
                    // Never wipe all nodes if user's network was temporarily offline during sync
                    newEntities
                }
            } else {
                newEntities
            }

            // Identify stale profiles to remove
            val idsToKeep = finalEntities.map { it.id }.toSet()
            val idsToDelete = existingEntities.map { it.id }.filter { !idsToKeep.contains(it) }

            // Apply changes to DB in atomic sequence
            if (idsToDelete.isNotEmpty()) {
                profileDao.deleteProfilesByIds(idsToDelete)
            }
            if (finalEntities.isNotEmpty()) {
                profileDao.insertProfiles(finalEntities)
            }

            // Update Subscription Entity
            val statusDetail = if (prunedDeadCount > 0) {
                "Updated (${finalEntities.size} nodes, pruned $prunedDeadCount dead)"
            } else {
                "Updated successfully (${finalEntities.size} nodes)"
            }
            val updatedSub = subscription.copy(
                uploadBytes = if (userInfo.uploadBytes > 0) userInfo.uploadBytes else subscription.uploadBytes,
                downloadBytes = if (userInfo.downloadBytes > 0) userInfo.downloadBytes else subscription.downloadBytes,
                totalBytes = if (userInfo.totalBytes > 0) userInfo.totalBytes else subscription.totalBytes,
                expireTimestamp = if (userInfo.expireTimestamp > 0) userInfo.expireTimestamp else subscription.expireTimestamp,
                lastUpdated = System.currentTimeMillis(),
                nodeCount = finalEntities.size,
                statusMessage = statusDetail
            )
            subscriptionDao.updateSubscription(SubscriptionEntity.fromDomain(updatedSub))

            return@withContext SubscriptionSyncResult(
                isSuccess = true,
                totalParsed = parsedRawProfiles.size,
                addedCount = addedCount,
                updatedCount = updatedCount,
                removedCount = idsToDelete.size,
                prunedDeadCount = prunedDeadCount,
                userInfo = userInfo
            )
        } catch (e: Exception) {
            val errorMsg = e.localizedMessage ?: "Sync error: ${e.javaClass.simpleName}"
            updateSubscriptionStatus(subscription, false, errorMsg)
            return@withContext SubscriptionSyncResult(
                isSuccess = false,
                errorMessage = errorMsg
            )
        }
    }

    private suspend fun updateSubscriptionStatus(subscription: Subscription, success: Boolean, msg: String) {
        val updated = subscription.copy(
            statusMessage = msg,
            lastUpdated = System.currentTimeMillis()
        )
        subscriptionDao.updateSubscription(SubscriptionEntity.fromDomain(updated))
    }

    companion object {
        fun computeNodeFingerprint(profile: Profile): String {
            if (profile.rawShareLink.isNotBlank()) {
                return profile.rawShareLink.trim()
            }
            return "${profile.protocol}:${profile.serverAddress.trim().lowercase()}:${profile.serverPort}:${profile.transport}:${profile.security}:${profile.path}:${profile.serviceName}:${profile.sni}:${profile.uuid}:${profile.password}"
        }

        fun applyFilters(profiles: List<Profile>, filterRegex: String): List<Profile> {
            if (filterRegex.isBlank()) return profiles

            return try {
                val pattern = Pattern.compile(filterRegex.trim(), Pattern.CASE_INSENSITIVE)
                profiles.filter { profile ->
                    val matchTarget = "${profile.name} ${profile.serverAddress} ${profile.countryCode}"
                    pattern.matcher(matchTarget).find()
                }
            } catch (_: Exception) {
                // If regex is invalid, return unfiltered
                profiles
            }
        }

        internal fun isTcpProbeCandidate(profile: Profile): Boolean {
            return profile.protocol != ProtocolType.HYSTERIA2 &&
                profile.protocol != ProtocolType.WIREGUARD &&
                profile.protocol != ProtocolType.TUIC &&
                profile.transport != TransportType.MKCP &&
                profile.transport != TransportType.QUIC
        }
    }
}
