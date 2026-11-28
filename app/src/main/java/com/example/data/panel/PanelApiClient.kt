package com.example.data.panel

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.URLEncoder
import java.net.UnknownHostException
import java.net.UnknownServiceException
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.X509TrustManager

class PanelApiClient {

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    private class MemoryCookieJar : CookieJar {
        private val store = ConcurrentHashMap<String, List<Cookie>>()
        override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
            val host = url.host
            store.compute(host) { _, current ->
                val existing = current.orEmpty().filter { old ->
                    cookies.none { incoming ->
                        incoming.name == old.name &&
                            incoming.domain == old.domain &&
                            incoming.path == old.path
                    }
                }
                // Cookies sharing a name but using different paths are distinct cookies and must
                // coexist; an expired Set-Cookie still replaces the prior cookie with the same tuple.
                existing + cookies
            }
        }

        override fun loadForRequest(url: HttpUrl): List<Cookie> {
            val now = System.currentTimeMillis()
            val unexpired = store.computeIfPresent(url.host) { _, current ->
                current.filter { it.expiresAt > now }
            }.orEmpty()
            // OkHttp's Cookie.matches enforces host/domain, path and Secure constraints. Without
            // it, a cookie captured for one panel route could be sent to unrelated routes on the
            // same host (or over HTTP when a Secure cookie should be withheld).
            return unexpired.filter { it.matches(url) }
        }
    }

    private val cookieJar = MemoryCookieJar()

    private val defaultClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .cookieJar(cookieJar)
        .build()

    // Used exclusively when the admin explicitly toggles "allowInsecureTls" for self-signed VPN control panels.
    private val insecureClient: OkHttpClient by lazy {
        val trustManager = object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) = Unit
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        }
        val sslContext = SSLContext.getInstance("TLS").apply {
            init(null, arrayOf(trustManager), SecureRandom())
        }
        defaultClient.newBuilder()
            .sslSocketFactory(sslContext.socketFactory, trustManager)
            .hostnameVerifier { _, _ -> true }
            .build()
    }

    private fun clientFor(panel: PanelAccountEntity): OkHttpClient =
        if (panel.allowInsecureTls) insecureClient else defaultClient

    // Cached auth tokens, resolved base URLs, and detected backend families per panelId
    private val bearerTokenCache = ConcurrentHashMap<String, String>()
    private val workingBaseCache = ConcurrentHashMap<String, String>()
    private val isXuiBackendCache = ConcurrentHashMap<String, Boolean>()

    fun invalidatePanelCache(panelId: String) {
        bearerTokenCache.remove(panelId)
        workingBaseCache.remove(panelId)
        isXuiBackendCache.remove(panelId)
    }

    internal fun hasCachedCredentialsFor(panelId: String): Boolean =
        bearerTokenCache.containsKey(panelId) ||
            workingBaseCache.containsKey(panelId) ||
            isXuiBackendCache.containsKey(panelId)

    fun normalizeOriginUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim().removeSuffix("/")
        val withScheme = if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
            trimmed
        } else {
            "https://$trimmed"
        }
        val parsed = withScheme.toHttpUrlOrNull() ?: return withScheme
        val portPart = if ((parsed.scheme == "https" && parsed.port == 443) ||
            (parsed.scheme == "http" && parsed.port == 80)
        ) {
            ""
        } else {
            ":${parsed.port}"
        }
        return "${parsed.scheme}://${parsed.host}$portPart"
    }

    fun extractSubPath(rawUrl: String): String {
        val trimmed = rawUrl.trim().removeSuffix("/")
        val withScheme = if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
            trimmed
        } else {
            "https://$trimmed"
        }
        val parsed = withScheme.toHttpUrlOrNull() ?: return ""
        val path = parsed.encodedPath.trimEnd('/')
        if (path.isBlank() || path == "/") return ""
        return path
    }

    internal fun candidateBases(panel: PanelAccountEntity): List<String> {
        val origin = normalizeOriginUrl(panel.baseUrl)
        val result = linkedSetOf<String>()

        workingBaseCache[panel.id]?.takeIf { it.isNotBlank() }?.let { cached ->
            result += cached.trimEnd('/')
        }

        val explicitSub = normalizeBasePath(panel.webBasePath)
        if (explicitSub.isNotBlank()) {
            result += "$origin$explicitSub"
        }

        val rawUrlPath = extractSubPath(panel.baseUrl).trimEnd('/')
        val cleanedUrlPath = stripKnownPanelUiSuffix(rawUrlPath)
        if (cleanedUrlPath.isNotBlank()) {
            result += "$origin$cleanedUrlPath"
        }
        if (rawUrlPath.isNotBlank() && !rawUrlPath.equals("/dashboard", ignoreCase = true)) {
            result += "$origin$rawUrlPath"
        }

        result += origin
        return result.toList()
    }

    private fun normalizeBasePath(rawPath: String): String {
        val cleaned = rawPath.trim().trimEnd('/')
        if (cleaned.isBlank() || cleaned == "/") return ""
        val prefixed = if (cleaned.startsWith("/")) cleaned else "/$cleaned"
        return stripKnownPanelUiSuffix(prefixed).ifBlank { prefixed }
    }

    private fun stripKnownPanelUiSuffix(path: String): String {
        if (path.isBlank()) return ""
        val suffixes = listOf(
            "/panel/inbounds",
            "/panel/settings",
            "/panel/xray",
            "/panel/login",
            "/dashboard/users",
            "/dashboard",
            "/inbounds",
            "/login",
            "/panel",
            "/xui"
        )
        var current = path.trimEnd('/')
        for (suffix in suffixes) {
            if (current.endsWith(suffix, ignoreCase = true)) {
                current = current.dropLast(suffix.length).trimEnd('/')
                break
            }
        }
        return current
    }

    private fun looksLikeXuiUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.contains(":2053") ||
            lower.contains(":54321") ||
            lower.contains(":2095") ||
            lower.contains(":2087") ||
            lower.contains("/xui") ||
            lower.contains("3x-ui") ||
            lower.contains("sanaei") ||
            lower.contains("alireza")
    }

    private fun isXuiPanel(panel: PanelAccountEntity): Boolean {
        return when (panel.resolvedType()) {
            PanelType.SANAEI_3XUI, PanelType.ALIREZA_XUI -> true
            PanelType.PASARGUARD, PanelType.MARZBAN, PanelType.REBECCA -> false
            PanelType.YOUPANEL, PanelType.AUTO_DETECT ->
                isXuiBackendCache[panel.id] ?: looksLikeXuiUrl(panel.baseUrl)
        }
    }

    private fun wrapPanelException(err: Throwable, panel: PanelAccountEntity): Throwable {
        if (err is IllegalStateException && !err.message.isNullOrBlank()) {
            val msg = err.message.orEmpty()
            if (msg.contains("SSL", ignoreCase = true) ||
                msg.contains("پاسخ", ignoreCase = true) ||
                msg.contains("ورود", ignoreCase = true) ||
                msg.contains("HTTP ", ignoreCase = true)
            ) {
                return err
            }
        }
        val causeChain = generateSequence(err) { it.cause }.toList()
        val msg = when {
            causeChain.any { it is SSLHandshakeException || it is SSLException } ->
                if (panel.allowInsecureTls) {
                    "خطای ارتباط امن SSL/TLS با پنل (${err.localizedMessage})"
                } else {
                    "گواهی SSL پنل معتبر نیست (Self-Signed) — در ویرایش پنل گزینه «اجازه SSL ناامن» را روشن کنید"
                }

            causeChain.any { it is UnknownServiceException } ||
                err.message?.contains("CLEARTEXT", ignoreCase = true) == true ->
                "اتصال غیررمزنگاری‌شده HTTP مسدود شده است؛ آدرس HTTPS یا تنظیمات شبکه را بررسی کنید"

            causeChain.any { it is UnknownHostException } ->
                "دامنه پنل پیدا نشد (خطای DNS) — آدرس و اینترنت را بررسی کنید"

            causeChain.any { it is SocketTimeoutException || it is ConnectException } ->
                "عدم پاسخ‌گویی یا Timeout در اتصال به پنل (${err.localizedMessage ?: "Timeout"})"

            else -> err.localizedMessage ?: "خطا در ارتباط با پنل"
        }
        return IllegalStateException(msg, err)
    }

    suspend fun syncPanel(panel: PanelAccountEntity): Result<PanelSyncSnapshot> = withContext(Dispatchers.IO) {
        runCatching {
            val type = panel.resolvedType()
            when (type) {
                PanelType.PASARGUARD,
                PanelType.MARZBAN,
                PanelType.REBECCA -> {
                    isXuiBackendCache[panel.id] = false
                    syncMarzbanFamily(panel, type)
                }

                PanelType.SANAEI_3XUI,
                PanelType.ALIREZA_XUI -> {
                    isXuiBackendCache[panel.id] = true
                    syncXuiFamily(panel, type)
                }

                PanelType.YOUPANEL,
                PanelType.AUTO_DETECT -> {
                    val preferXuiFirst = isXuiBackendCache[panel.id] ?: looksLikeXuiUrl(panel.baseUrl)
                    if (preferXuiFirst) {
                        val xuiAttempt = runCatching {
                            syncXuiFamily(
                                panel,
                                if (type == PanelType.YOUPANEL) PanelType.YOUPANEL else PanelType.SANAEI_3XUI
                            )
                        }
                        if (xuiAttempt.isSuccess) {
                            isXuiBackendCache[panel.id] = true
                            xuiAttempt.getOrThrow()
                        } else {
                            val marzbanAttempt = runCatching { syncMarzbanFamily(panel, PanelType.PASARGUARD) }
                            if (marzbanAttempt.isSuccess) {
                                isXuiBackendCache[panel.id] = false
                                marzbanAttempt.getOrThrow().copy(
                                    detectedType = if (type == PanelType.YOUPANEL) PanelType.YOUPANEL else PanelType.PASARGUARD
                                )
                            } else {
                                throw xuiAttempt.exceptionOrNull()!!
                            }
                        }
                    } else {
                        val marzbanAttempt = runCatching { syncMarzbanFamily(panel, PanelType.PASARGUARD) }
                        if (marzbanAttempt.isSuccess) {
                            isXuiBackendCache[panel.id] = false
                            marzbanAttempt.getOrThrow().copy(
                                detectedType = if (type == PanelType.YOUPANEL) PanelType.YOUPANEL else PanelType.PASARGUARD
                            )
                        } else {
                            val xuiAttempt = runCatching {
                                syncXuiFamily(
                                    panel,
                                    if (type == PanelType.YOUPANEL) PanelType.YOUPANEL else PanelType.SANAEI_3XUI
                                )
                            }
                            if (xuiAttempt.isSuccess) {
                                isXuiBackendCache[panel.id] = true
                                xuiAttempt.getOrThrow()
                            } else {
                                throw xuiAttempt.exceptionOrNull() ?: marzbanAttempt.exceptionOrNull()!!
                            }
                        }
                    }
                }
            }
        }.recoverCatching { throw wrapPanelException(it, panel) }
    }

    suspend fun createUserOnPanel(
        panel: PanelAccountEntity,
        req: CreatePanelUserRequest
    ): Result<ProvisionedPanelUser> = withContext(Dispatchers.IO) {
        runCatching {
            val snapshot = syncPanel(panel).getOrNull()
            val resolvedType = snapshot?.detectedType ?: panel.resolvedType()
            when (resolvedType) {
                PanelType.PASARGUARD,
                PanelType.MARZBAN,
                PanelType.REBECCA -> createUserMarzbanFamily(panel, resolvedType, req)

                PanelType.SANAEI_3XUI,
                PanelType.ALIREZA_XUI -> createUserXuiFamily(panel, resolvedType, snapshot?.inbounds.orEmpty(), req)

                PanelType.YOUPANEL,
                PanelType.AUTO_DETECT -> {
                    val useXui = isXuiBackendCache[panel.id] == true ||
                        (snapshot != null && snapshot.inbounds.any { it.rawStreamSettingsJson != "{}" })
                    if (useXui) {
                        createUserXuiFamily(panel, resolvedType, snapshot?.inbounds.orEmpty(), req)
                    } else {
                        createUserMarzbanFamily(panel, resolvedType, req)
                    }
                }
            }
        }.recoverCatching { throw wrapPanelException(it, panel) }
    }

    private inline fun <T> withFreshMarzbanAuthRetry(
        panel: PanelAccountEntity,
        block: (base: String, token: String) -> Pair<Int, T?>
    ): T {
        val (base1, token1) = authenticateMarzban(panel)
        val (code1, result1) = block(base1, token1)
        if (result1 != null) return result1
        if (code1 == 401 || code1 == 403) {
            bearerTokenCache.remove(panel.id)
            val (base2, token2) = authenticateMarzban(panel)
            val (code2, result2) = block(base2, token2)
            if (result2 != null) return result2
            error("HTTP $code2")
        }
        error("HTTP $code1")
    }

    suspend fun resetUserTraffic(panel: PanelAccountEntity, username: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val httpClient = clientFor(panel)
            val useXui = isXuiPanel(panel)
            if (!useXui) {
                withFreshMarzbanAuthRetry(panel) { base, token ->
                    val req = Request.Builder()
                        .url("$base/api/user/${URLEncoder.encode(username, "UTF-8")}/reset")
                        .post("{}".toRequestBody(jsonMediaType))
                        .header("Authorization", "Bearer $token")
                        .build()
                    httpClient.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) {
                            resp.code to Unit
                        } else if (resp.code == 401 || resp.code == 403) {
                            resp.code to null
                        } else {
                            error("HTTP ${resp.code}: ${resp.body?.string().orEmpty().take(200)}")
                        }
                    }
                }
            } else {
                val base = authenticateXui(panel)
                val snapshot = syncXuiFamily(panel, panel.resolvedType())
                val targetUser = snapshot.users.firstOrNull { it.username.equals(username, ignoreCase = true) }
                    ?: error("کاربر $username در پنل یافت نشد")
                val inboundId = targetUser.inboundId ?: error("Inbound ID یافت نشد")
                val req = Request.Builder()
                    .url("$base/panel/api/inbounds/$inboundId/resetClientTraffic/${URLEncoder.encode(username, "UTF-8")}")
                    .post("{}".toRequestBody(jsonMediaType))
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                }
            }
        }.recoverCatching { throw wrapPanelException(it, panel) }
    }

    suspend fun deleteUserOnPanel(panel: PanelAccountEntity, user: PanelUserSummary): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val httpClient = clientFor(panel)
            val useXui = isXuiPanel(panel)
            if (!useXui) {
                withFreshMarzbanAuthRetry(panel) { base, token ->
                    val req = Request.Builder()
                        .url("$base/api/user/${URLEncoder.encode(user.username, "UTF-8")}")
                        .delete()
                        .header("Authorization", "Bearer $token")
                        .build()
                    httpClient.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) {
                            resp.code to Unit
                        } else if (resp.code == 401 || resp.code == 403) {
                            resp.code to null
                        } else {
                            error("HTTP ${resp.code}")
                        }
                    }
                }
            } else {
                val base = authenticateXui(panel)
                val inboundId = user.inboundId ?: error("Inbound ID یافت نشد")
                val clientKey = user.uuidOrId.ifBlank { user.username }
                val endpoints = listOf(
                    "$base/panel/api/inbounds/$inboundId/delClient/${URLEncoder.encode(clientKey, "UTF-8")}",
                    "$base/panel/inbound/$inboundId/delClient/${URLEncoder.encode(clientKey, "UTF-8")}"
                )
                var succeeded = false
                var lastCode = 0
                for (endpoint in endpoints) {
                    val req = Request.Builder()
                        .url(endpoint)
                        .post("{}".toRequestBody(jsonMediaType))
                        .build()
                    httpClient.newCall(req).execute().use { resp ->
                        lastCode = resp.code
                        if (resp.isSuccessful) {
                            succeeded = true
                        }
                    }
                    if (succeeded) break
                }
                if (!succeeded) error("HTTP $lastCode")
            }
        }.recoverCatching { throw wrapPanelException(it, panel) }
    }

    // --- Marzban / PasarGuard / Rebecca implementation ---

    private fun authenticateMarzban(panel: PanelAccountEntity): Pair<String, String> {
        val candidates = candidateBases(panel)
        val httpClient = clientFor(panel)
        if (panel.resolvedAuthMode() == PanelAuthMode.API_TOKEN && panel.secret.isNotBlank()) {
            val rawToken = panel.secret.trim().removePrefix("Bearer ").trim()
            val primaryBase = workingBaseCache[panel.id] ?: candidates.first()
            for (base in candidates) {
                val probe = runCatching {
                    val req = Request.Builder()
                        .url("$base/api/system")
                        .get()
                        .header("Authorization", "Bearer $rawToken")
                        .build()
                    httpClient.newCall(req).execute().use { it.isSuccessful }
                }.getOrDefault(false)
                if (probe) {
                    workingBaseCache[panel.id] = base
                    return base to rawToken
                }
            }
            return primaryBase to rawToken
        }

        val cachedToken = bearerTokenCache[panel.id]
        val cachedBase = workingBaseCache[panel.id]
        if (!cachedToken.isNullOrBlank() && !cachedBase.isNullOrBlank()) {
            return cachedBase to cachedToken
        }

        var lastError = ""
        for (base in candidates) {
            val tokenEndpoints = listOf("$base/api/admin/token", "$base/api/admins/token")
            for (endpoint in tokenEndpoints) {
                val formBody = FormBody.Builder()
                    .add("username", panel.username.trim())
                    .add("password", panel.secret)
                    .add("grant_type", "password")
                    .build()
                val formReq = Request.Builder().url(endpoint).post(formBody).build()
                val attempt = runCatching {
                    httpClient.newCall(formReq).execute().use { resp ->
                        val raw = resp.body?.string().orEmpty()
                        if (resp.isSuccessful) {
                            val token = runCatching { JSONObject(raw).optString("access_token") }.getOrDefault("")
                            if (token.isNotBlank()) return@use Result.success(token)
                        } else if (resp.code == 415 || resp.code == 422) {
                            val jsonPayload = JSONObject()
                                .put("username", panel.username.trim())
                                .put("password", panel.secret)
                            val jsonReq = Request.Builder()
                                .url(endpoint)
                                .post(jsonPayload.toString().toRequestBody(jsonMediaType))
                                .build()
                            httpClient.newCall(jsonReq).execute().use { resp2 ->
                                val raw2 = resp2.body?.string().orEmpty()
                                if (resp2.isSuccessful) {
                                    val tok2 = runCatching { JSONObject(raw2).optString("access_token") }.getOrDefault("")
                                    if (tok2.isNotBlank()) return@use Result.success(tok2)
                                }
                                return@use Result.failure<String>(IllegalStateException("HTTP ${resp2.code}: ${raw2.take(180)}"))
                            }
                        }
                        Result.failure(IllegalStateException("HTTP ${resp.code}: ${raw.take(180)}"))
                    }
                }.getOrElse { Result.failure(it) }

                if (attempt.isSuccess) {
                    val token = attempt.getOrThrow()
                    workingBaseCache[panel.id] = base
                    bearerTokenCache[panel.id] = token
                    return base to token
                } else {
                    lastError = attempt.exceptionOrNull()?.message.orEmpty()
                }
            }
        }
        error("ورود به پنل ناموفق بود ($lastError)")
    }

    private fun syncMarzbanFamily(panel: PanelAccountEntity, type: PanelType): PanelSyncSnapshot {
        val httpClient = clientFor(panel)
        bearerTokenCache.remove(panel.id)
        val (workingBase, token) = authenticateMarzban(panel)

        val sysJson = executeAuthorizedGet(httpClient, "$workingBase/api/system", token)
        val usersJson = runCatching {
            executeAuthorizedGet(httpClient, "$workingBase/api/users?offset=0&limit=250", token)
        }.getOrElse {
            runCatching { executeAuthorizedGet(httpClient, "$workingBase/api/user?offset=0&limit=250", token) }.getOrNull()
        }

        val inboundsJson = runCatching {
            executeAuthorizedGet(httpClient, "$workingBase/api/inbounds", token)
        }.getOrNull()

        val parsedUsers = parseMarzbanUsers(usersJson, workingBase, panel.subscriptionBaseUrl)
        val parsedInbounds = parseMarzbanInbounds(inboundsJson)

        val totalUsers = sysJson.optInt("total_user", parsedUsers.size)
        val activeUsers = sysJson.optInt(
            "users_active",
            parsedUsers.count { it.status.equals("active", ignoreCase = true) }
        )
        val onlineUsers = sysJson.optInt(
            "online_users",
            parsedUsers.count { it.onlineCount > 0 }
        )
        val incoming = sysJson.optLong("incoming_bandwidth", 0L)
        val outgoing = sysJson.optLong("outgoing_bandwidth", 0L)
        val usersSumTraffic = parsedUsers.sumOf { it.usedTrafficBytes }
        val allocatedTraffic = parsedUsers.filter { it.dataLimitBytes > 0L }.sumOf { it.dataLimitBytes }
        val totalUsedBandwidth = (incoming + outgoing).takeIf { it > 0L } ?: usersSumTraffic

        return PanelSyncSnapshot(
            detectedType = type,
            workingBaseUrl = workingBase,
            totalUsers = totalUsers,
            activeUsers = activeUsers,
            onlineUsers = onlineUsers,
            incomingBandwidthBytes = if (incoming > 0L) incoming else totalUsedBandwidth,
            outgoingBandwidthBytes = outgoing,
            allocatedTrafficBytes = allocatedTraffic,
            serverTrafficLimitBytes = sysJson.optLong("bandwidth_limit", allocatedTraffic),
            memUsedBytes = sysJson.optLong("mem_used", 0L),
            memTotalBytes = sysJson.optLong("mem_total", 0L),
            cpuPercent = sysJson.optDouble("cpu_usage", 0.0),
            inbounds = parsedInbounds,
            users = parsedUsers
        )
    }

    private fun createUserMarzbanFamily(
        panel: PanelAccountEntity,
        type: PanelType,
        req: CreatePanelUserRequest
    ): ProvisionedPanelUser {
        val httpClient = clientFor(panel)
        val (workingBase, token) = authenticateMarzban(panel)

        val dataLimitBytes = if (req.dataLimitGb > 0.0) {
            (req.dataLimitGb * 1024.0 * 1024.0 * 1024.0).toLong()
        } else {
            0L
        }
        val expireSec = if (req.durationDays > 0 && !req.onHoldUntilFirstUse) {
            (System.currentTimeMillis() / 1000L) + req.durationDays.toLong() * 86400L
        } else {
            0L
        }

        val proxyMap = JSONObject().apply {
            val chosen = req.protocols.ifEmpty { listOf("vless") }
            chosen.forEach { proto ->
                when (proto.lowercase()) {
                    "vless" -> put("vless", JSONObject().apply {
                        put("id", UUID.randomUUID().toString())
                    })
                    "vmess" -> put("vmess", JSONObject().apply {
                        put("id", UUID.randomUUID().toString())
                    })
                    "trojan" -> put("trojan", JSONObject())
                    "shadowsocks" -> put("shadowsocks", JSONObject())
                }
            }
        }

        val noteBuilder = buildString {
            if (req.note.isNotBlank()) append(req.note.trim())
            if (req.maxDevices > 0) {
                if (isNotEmpty()) append(" | ")
                append("OrcaNet maxDevices=${req.maxDevices}")
            }
        }

        val groupIds = if (type == PanelType.PASARGUARD || type == PanelType.YOUPANEL || type == PanelType.AUTO_DETECT) {
            fetchFirstGroupIds(httpClient, workingBase, token)
        } else {
            emptyList()
        }

        fun buildPayload(usePasarGuardSchema: Boolean): JSONObject = JSONObject().apply {
            put("username", req.username.trim())
            if (usePasarGuardSchema) {
                put("proxy_settings", proxyMap)
                if (groupIds.isNotEmpty()) {
                    put("group_ids", JSONArray(groupIds))
                }
            } else {
                put("proxies", proxyMap)
            }
            put("data_limit", dataLimitBytes)
            put("data_limit_reset_strategy", "no_reset")
            if (req.onHoldUntilFirstUse && req.durationDays > 0) {
                put("status", "on_hold")
                put("on_hold_expire_duration", req.durationDays.toLong() * 86400L)
                put("expire", 0L)
            } else {
                put("status", "active")
                put("expire", expireSec)
            }
            if (noteBuilder.isNotBlank()) put("note", noteBuilder)
            if (req.maxDevices > 0) {
                put("max_devices", req.maxDevices)
            }
        }

        val preferPasarGuard = (type == PanelType.PASARGUARD)
        val firstPayload = buildPayload(preferPasarGuard)
        var rawResponse = ""
        var succeeded = false

        val req1 = Request.Builder()
            .url("$workingBase/api/user")
            .post(firstPayload.toString().toRequestBody(jsonMediaType))
            .header("Authorization", "Bearer $token")
            .build()
        httpClient.newCall(req1).execute().use { resp ->
            rawResponse = resp.body?.string().orEmpty()
            if (resp.isSuccessful) {
                succeeded = true
            } else if (resp.code == 422 || resp.code == 400) {
                val altPayload = buildPayload(!preferPasarGuard)
                val req2 = Request.Builder()
                    .url("$workingBase/api/user")
                    .post(altPayload.toString().toRequestBody(jsonMediaType))
                    .header("Authorization", "Bearer $token")
                    .build()
                httpClient.newCall(req2).execute().use { resp2 ->
                    val raw2 = resp2.body?.string().orEmpty()
                    if (resp2.isSuccessful) {
                        rawResponse = raw2
                        succeeded = true
                    } else {
                        error("خطا در ساخت کاربر (${resp2.code}): ${raw2.take(220)}")
                    }
                }
            } else {
                error("خطا در ساخت کاربر (${resp.code}): ${rawResponse.take(220)}")
            }
        }

        if (!succeeded) error("ساخت کاربر ناموفق بود")
        val json = JSONObject(rawResponse)
        val rawSub = json.optString("subscription_url")
        val resolvedSub = resolveSubscriptionUrl(workingBase, panel.subscriptionBaseUrl, rawSub)
        val links = mutableListOf<String>()
        val linksArr = json.optJSONArray("links")
        if (linksArr != null) {
            for (i in 0 until linksArr.length()) {
                val l = linksArr.optString(i)
                if (l.isNotBlank()) links.add(l)
            }
        }
        return ProvisionedPanelUser(
            panelId = panel.id,
            panelName = panel.name,
            panelType = type,
            username = json.optString("username", req.username),
            subscriptionUrl = resolvedSub,
            directLinks = links,
            dataLimitBytes = dataLimitBytes,
            expireAtMs = expireSec * 1000L,
            durationDays = req.durationDays,
            maxDevices = req.maxDevices
        )
    }

    private fun fetchFirstGroupIds(httpClient: OkHttpClient, base: String, token: String): List<Int> {
        return runCatching {
            val req = Request.Builder()
                .url("$base/api/groups")
                .get()
                .header("Authorization", "Bearer $token")
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                val raw = resp.body?.string().orEmpty().trim()
                val arr = if (raw.startsWith("[")) JSONArray(raw) else JSONObject(raw).optJSONArray("groups") ?: JSONArray()
                val ids = mutableListOf<Int>()
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optInt("id", -1)
                    if (id >= 0) ids.add(id)
                }
                ids.take(1)
            }
        }.getOrDefault(emptyList())
    }

    suspend fun togglePanelUserStatus(
        panel: PanelAccountEntity,
        user: PanelUserSummary,
        enable: Boolean
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val httpClient = clientFor(panel)
            val useXui = isXuiPanel(panel)
            if (!useXui) {
                withFreshMarzbanAuthRetry(panel) { base, token ->
                    val body = JSONObject().put("status", if (enable) "active" else "disabled")
                    val req = Request.Builder()
                        .url("$base/api/user/${URLEncoder.encode(user.username, "UTF-8")}")
                        .put(body.toString().toRequestBody(jsonMediaType))
                        .header("Authorization", "Bearer $token")
                        .build()
                    httpClient.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) {
                            resp.code to Unit
                        } else if (resp.code == 401 || resp.code == 403) {
                            resp.code to null
                        } else {
                            error("HTTP ${resp.code}: ${resp.body?.string().orEmpty().take(160)}")
                        }
                    }
                }
            } else {
                val base = authenticateXui(panel)
                val inboundId = user.inboundId ?: error("Inbound ID یافت نشد")
                val inboundObj = fetchSingleXuiInbound(httpClient, base, inboundId)
                    ?: error("اینباند شماره $inboundId در پنل پیدا نشد")
                val settingsStr = inboundObj.optString("settings", "{}")
                val settingsJson = runCatching { JSONObject(settingsStr) }.getOrNull() ?: JSONObject()
                val clientsArr = settingsJson.optJSONArray("clients") ?: JSONArray()

                var targetClient: JSONObject? = null
                for (i in 0 until clientsArr.length()) {
                    val c = clientsArr.optJSONObject(i) ?: continue
                    val idMatch = user.uuidOrId.isNotBlank() &&
                        (c.optString("id").equals(user.uuidOrId, ignoreCase = true) ||
                            c.optString("password").equals(user.uuidOrId, ignoreCase = true))
                    val emailMatch = c.optString("email").equals(user.username, ignoreCase = true)
                    if (idMatch || emailMatch) {
                        c.put("enable", enable)
                        targetClient = c
                        break
                    }
                }
                if (targetClient == null) error("کاربر ${user.username} در اینباند پیدا نشد")

                val clientKey = targetClient.optString("id")
                    .ifBlank { targetClient.optString("password") }
                    .ifBlank { user.uuidOrId.ifBlank { user.username } }
                val updatedSettings = JSONObject().put("clients", JSONArray().put(targetClient))
                val payload = JSONObject()
                    .put("id", inboundId)
                    .put("settings", updatedSettings.toString())

                val endpoints = listOf(
                    "$base/panel/api/inbounds/updateClient/${URLEncoder.encode(clientKey, "UTF-8")}",
                    "$base/panel/inbound/updateClient/${URLEncoder.encode(clientKey, "UTF-8")}"
                )
                var updated = false
                var lastErr = ""
                for (ep in endpoints) {
                    val req = Request.Builder()
                        .url(ep)
                        .post(payload.toString().toRequestBody(jsonMediaType))
                        .build()
                    httpClient.newCall(req).execute().use { resp ->
                        val raw = resp.body?.string().orEmpty()
                        if (resp.isSuccessful) {
                            val parsed = runCatching { JSONObject(raw) }.getOrNull()
                            if (parsed == null || parsed.optBoolean("success", true)) {
                                updated = true
                            } else {
                                lastErr = parsed.optString("msg", raw.take(150))
                            }
                        } else {
                            lastErr = "HTTP ${resp.code}"
                        }
                    }
                    if (updated) break
                }
                if (!updated) error("بروزرسانی وضعیت کلاینت ناموفق بود ($lastErr)")
            }
        }.recoverCatching { throw wrapPanelException(it, panel) }
    }

    private fun fetchSingleXuiInbound(httpClient: OkHttpClient, base: String, inboundId: Int): JSONObject? {
        runCatching {
            val req = Request.Builder().url("$base/panel/api/inbounds/get/$inboundId").get().build()
            httpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val json = JSONObject(resp.body?.string().orEmpty())
                    if (json.optBoolean("success", true)) {
                        json.optJSONObject("obj")?.let { return it }
                    }
                }
            }
        }
        val listEndpoints = listOf(
            "$base/panel/api/inbounds/list" to false,
            "$base/xui/API/inbounds/" to false,
            "$base/panel/inbound/list" to true
        )
        for ((ep, isPost) in listEndpoints) {
            val req = Request.Builder().url(ep).apply {
                if (isPost) post("{}".toRequestBody(jsonMediaType)) else get()
            }.build()
            val found = runCatching {
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use null
                    val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("obj") ?: return@use null
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        if (obj.optInt("id", -1) == inboundId) return@use obj
                    }
                    null
                }
            }.getOrNull()
            if (found != null) return found
        }
        return null
    }

    private fun executeAuthorizedGet(httpClient: OkHttpClient, url: String, token: String): JSONObject {
        val request = Request.Builder()
            .url(url)
            .get()
            .header("Authorization", "Bearer $token")
            .build()
        httpClient.newCall(request).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                error("HTTP ${resp.code} ($url): ${raw.take(180)}")
            }
            return if (raw.trim().startsWith("[")) {
                JSONObject().put("items", JSONArray(raw))
            } else {
                JSONObject(raw)
            }
        }
    }

    // --- 3x-ui (Sanaei) / Alireza / YouPanel X-UI implementation ---

    private fun authenticateXui(panel: PanelAccountEntity): String {
        val httpClient = clientFor(panel)
        val candidates = candidateBases(panel)
        var lastError: String? = null

        for (candidate in candidates) {
            val loginUrls = listOf("$candidate/login", "$candidate/panel/login")
            for (loginUrl in loginUrls) {
                val form = FormBody.Builder()
                    .add("username", panel.username.trim())
                    .add("password", panel.secret)
                    .build()
                val req = Request.Builder().url(loginUrl).post(form).build()
                val succeeded = runCatching {
                    httpClient.newCall(req).execute().use { resp ->
                        val raw = resp.body?.string().orEmpty().trim()
                        val hasSetCookie = resp.headers("Set-Cookie").isNotEmpty()
                        if (!resp.isSuccessful) {
                            lastError = "HTTP ${resp.code}"
                            return@use false
                        }
                        if (raw.startsWith("{")) {
                            val json = JSONObject(raw)
                            val okFlag = json.optBoolean("success", false)
                            if (okFlag) {
                                return@use true
                            } else {
                                lastError = json.optString("msg").ifBlank { "اطلاعات ورود اشتباه است" }
                                return@use false
                            }
                        }
                        // Reject HTML login pages that respond 200 without authenticating
                        val looksLikeHtmlLogin = raw.contains("<form", ignoreCase = true) ||
                            raw.contains("type=\"password\"", ignoreCase = true)
                        if (hasSetCookie && !looksLikeHtmlLogin) {
                            return@use true
                        }
                        lastError = if (looksLikeHtmlLogin) "مسیر یا اطلاعات ورود اشتباه است" else null
                        false
                    }
                }.getOrElse { err ->
                    if (generateSequence(err) { it.cause }.any { it is SSLHandshakeException || it is SSLException }) {
                        throw wrapPanelException(err, panel)
                    }
                    lastError = err.localizedMessage
                    false
                }

                if (succeeded) {
                    workingBaseCache[panel.id] = candidate
                    return candidate
                }
            }
        }
        error("ورود به پنل X-UI ناموفق بود: ${lastError ?: "نام کاربری یا رمز اشتباه است"}")
    }

    private fun syncXuiFamily(panel: PanelAccountEntity, type: PanelType): PanelSyncSnapshot {
        val httpClient = clientFor(panel)
        val authBase = authenticateXui(panel)
        val candidates = linkedSetOf(authBase).apply { addAll(candidateBases(panel)) }.toList()

        var workingBase = authBase
        var inboundsObj: JSONObject? = null
        var lastError = ""

        outer@ for (base in candidates) {
            val attempts = listOf(
                "$base/panel/api/inbounds/list" to false,
                "$base/xui/API/inbounds/" to false,
                "$base/panel/inbound/list" to true
            )
            for ((url, isPost) in attempts) {
                val res = runCatching {
                    val req = Request.Builder().url(url).apply {
                        if (isPost) post("{}".toRequestBody(jsonMediaType)) else get()
                    }.build()
                    httpClient.newCall(req).execute().use { resp ->
                        val raw = resp.body?.string().orEmpty().trim()
                        if (!resp.isSuccessful) error("HTTP ${resp.code}")
                        if (!raw.startsWith("{")) error("پاسخ غیرمعتبر از پنل")
                        val json = JSONObject(raw)
                        if (json.has("success") && !json.optBoolean("success", true)) {
                            error(json.optString("msg", "خطای پنل X-UI"))
                        }
                        json
                    }
                }
                if (res.isSuccess) {
                    workingBase = base
                    inboundsObj = res.getOrThrow()
                    workingBaseCache[panel.id] = base
                    break@outer
                } else {
                    lastError = res.exceptionOrNull()?.message.orEmpty()
                }
            }
        }

        val root = inboundsObj ?: error("خطا در دریافت لیست اینباندهای پنل: $lastError")
        val arr = root.optJSONArray("obj") ?: JSONArray()

        // Fetch currently online user emails when supported by 3x-ui
        val onlineEmails = mutableSetOf<String>()
        runCatching {
            val req = Request.Builder()
                .url("$workingBase/panel/api/inbounds/onlines")
                .post("{}".toRequestBody(jsonMediaType))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) {
                    val raw = resp.body?.string().orEmpty().trim()
                    if (raw.startsWith("{")) {
                        val objArr = JSONObject(raw).optJSONArray("obj")
                        if (objArr != null) {
                            for (k in 0 until objArr.length()) {
                                val em = objArr.optString(k)
                                if (em.isNotBlank()) onlineEmails.add(em.lowercase())
                            }
                        }
                    }
                }
            }
        }

        val inbounds = mutableListOf<PanelInboundInfo>()
        val users = mutableListOf<PanelUserSummary>()
        var totalUp = 0L
        var totalDown = 0L

        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val inboundId = item.optInt("id", i + 1)
            val protocol = item.optString("protocol", "vless")
            val port = item.optInt("port", 443)
            val tag = item.optString("remark", "inbound-$inboundId")
            val up = item.optLong("up", 0L)
            val down = item.optLong("down", 0L)
            val enable = item.optBoolean("enable", true)
            val streamRaw = item.optString("streamSettings", "{}")
            val streamJson = runCatching { JSONObject(streamRaw) }.getOrNull() ?: JSONObject()
            val network = streamJson.optString("network", "tcp")
            val security = streamJson.optString("security", "none")

            totalUp += up
            totalDown += down
            inbounds += PanelInboundInfo(
                id = inboundId,
                tag = tag,
                protocol = protocol,
                port = port,
                network = network,
                security = security,
                upBytes = up,
                downBytes = down,
                enabled = enable,
                rawStreamSettingsJson = streamRaw,
                listen = item.optString("listen", "")
            )

            val settingsStr = item.optString("settings", "{}")
            val settingsJson = runCatching { JSONObject(settingsStr) }.getOrNull() ?: JSONObject()
            val clientsArr = settingsJson.optJSONArray("clients") ?: JSONArray()
            val clientStatsArr = item.optJSONArray("clientStats") ?: JSONArray()

            val statsByEmail = mutableMapOf<String, JSONObject>()
            for (s in 0 until clientStatsArr.length()) {
                val st = clientStatsArr.optJSONObject(s) ?: continue
                val em = st.optString("email", "")
                if (em.isNotBlank()) statsByEmail[em] = st
            }

            val hostHeader = extractHostFromUrl(panel.baseUrl)
            for (c in 0 until clientsArr.length()) {
                val cl = clientsArr.optJSONObject(c) ?: continue
                val email = cl.optString("email", "").ifBlank { "client_${inboundId}_$c" }
                val uuid = cl.optString("id", cl.optString("password", ""))
                val clientEnable = cl.optBoolean("enable", true)
                val limitIp = cl.optInt("limitIp", 0)
                val totalGbBytes = cl.optLong("totalGB", 0L)
                val expiryMs = cl.optLong("expiryTime", 0L)
                val subId = cl.optString("subId", "")
                val stat = statsByEmail[email]
                val usedBytes = (stat?.optLong("up", 0L) ?: 0L) + (stat?.optLong("down", 0L) ?: 0L)

                val subUrl = if (subId.isNotBlank()) {
                    val subOrigin = panel.subscriptionBaseUrl.trim().removeSuffix("/").ifBlank { normalizeOriginUrl(panel.baseUrl) }
                    "$subOrigin/sub/$subId"
                } else {
                    ""
                }

                val builtLink = buildXuiShareLink(
                    protocol = protocol,
                    uuidOrPass = uuid,
                    host = hostHeader,
                    port = port,
                    remark = email,
                    network = network,
                    security = security,
                    streamJson = streamJson,
                    flow = cl.optString("flow", ""),
                    inboundSettingsJson = settingsJson,
                    clientObj = cl
                )

                val isOnline = onlineEmails.contains(email.lowercase())
                users += PanelUserSummary(
                    username = email,
                    uuidOrId = uuid,
                    status = if (clientEnable) "active" else "disabled",
                    usedTrafficBytes = usedBytes,
                    dataLimitBytes = totalGbBytes,
                    expireEpochSeconds = if (expiryMs > 0L) expiryMs / 1000L else 0L,
                    maxDevices = limitIp,
                    onlineCount = if (isOnline) 1 else 0,
                    subscriptionUrl = subUrl,
                    links = listOfNotNull(builtLink),
                    inboundId = inboundId,
                    inboundTag = tag
                )
            }
        }

        val serverStatus = listOf(
            "$workingBase/panel/api/server/status",
            "$workingBase/server/status"
        ).firstNotNullOfOrNull { statusUrl ->
            runCatching {
                val req = Request.Builder().url(statusUrl).get().build()
                httpClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) JSONObject(resp.body?.string().orEmpty()).optJSONObject("obj") else null
                }
            }.getOrNull()
        }
        val memObj = serverStatus?.optJSONObject("mem")
        val cpuPct = serverStatus?.optDouble("cpu", 0.0) ?: 0.0
        val onlineTotal = onlineEmails.size.takeIf { it > 0 } ?: (serverStatus?.optInt("online", 0) ?: 0)
        val allocatedBytes = users.filter { it.dataLimitBytes > 0L }.sumOf { it.dataLimitBytes }

        return PanelSyncSnapshot(
            detectedType = type,
            workingBaseUrl = workingBase,
            totalUsers = users.size,
            activeUsers = users.count { it.status == "active" },
            onlineUsers = onlineTotal,
            incomingBandwidthBytes = totalDown,
            outgoingBandwidthBytes = totalUp,
            allocatedTrafficBytes = allocatedBytes,
            serverTrafficLimitBytes = allocatedBytes,
            memUsedBytes = memObj?.optLong("current", 0L) ?: 0L,
            memTotalBytes = memObj?.optLong("total", 0L) ?: 0L,
            cpuPercent = cpuPct,
            inbounds = inbounds,
            users = users
        )
    }

    private fun createUserXuiFamily(
        panel: PanelAccountEntity,
        type: PanelType,
        inbounds: List<PanelInboundInfo>,
        req: CreatePanelUserRequest
    ): ProvisionedPanelUser {
        val httpClient = clientFor(panel)
        val base = authenticateXui(panel)

        val targetInbound = inbounds.firstOrNull { it.id == req.selectedInboundId }
            ?: inbounds.firstOrNull { it.enabled }
            ?: error("هیچ اینباند فعالی در پنل پیدا نشد")

        val clientId = UUID.randomUUID().toString()
        val subId = UUID.randomUUID().toString().replace("-", "").take(16)
        val totalBytes = if (req.dataLimitGb > 0.0) {
            (req.dataLimitGb * 1024.0 * 1024.0 * 1024.0).toLong()
        } else {
            0L
        }
        val expiryMs = if (req.durationDays > 0) {
            if (req.onHoldUntilFirstUse) -(req.durationDays.toLong() * 86400_000L)
            else System.currentTimeMillis() + req.durationDays.toLong() * 86400_000L
        } else {
            0L
        }

        val clientJson = JSONObject().apply {
            if (targetInbound.protocol.equals("trojan", true) ||
                targetInbound.protocol.equals("shadowsocks", true)
            ) {
                put("password", clientId)
            } else {
                put("id", clientId)
                put("alterId", 0)
            }
            if (targetInbound.security.equals("reality", true)) {
                put("flow", "xtls-rprx-vision")
            }
            put("email", req.username.trim())
            put("limitIp", req.maxDevices.coerceAtLeast(0))
            put("totalGB", totalBytes)
            put("expiryTime", expiryMs)
            put("enable", true)
            put("tgId", "")
            put("subId", subId)
            put("reset", 0)
        }

        val settingsPayload = JSONObject().put("clients", JSONArray().put(clientJson))
        val requestBody = JSONObject().apply {
            put("id", targetInbound.id)
            put("settings", settingsPayload.toString())
        }

        val addEndpoints = listOf(
            "$base/panel/api/inbounds/addClient",
            "$base/panel/inbound/addClient"
        )
        var added = false
        var lastAddErr = ""
        for (ep in addEndpoints) {
            val addReq = Request.Builder()
                .url(ep)
                .post(requestBody.toString().toRequestBody(jsonMediaType))
                .build()
            httpClient.newCall(addReq).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (resp.isSuccessful) {
                    val parsed = runCatching { JSONObject(raw) }.getOrNull()
                    if (parsed == null || parsed.optBoolean("success", true)) {
                        added = true
                    } else {
                        lastAddErr = parsed.optString("msg", "خطای ساخت کاربر در پنل")
                    }
                } else {
                    lastAddErr = "HTTP ${resp.code}: ${raw.take(180)}"
                }
            }
            if (added) break
        }
        if (!added) error("خطا در ساخت کلاینت X-UI ($lastAddErr)")

        val origin = normalizeOriginUrl(panel.baseUrl)
        val subBase = panel.subscriptionBaseUrl.trim().removeSuffix("/").ifBlank { origin }
        val subUrl = "$subBase/sub/$subId"
        val streamJson = runCatching { JSONObject(targetInbound.rawStreamSettingsJson) }.getOrDefault(JSONObject())
        val hostHeader = extractHostFromUrl(panel.baseUrl)
        val shareLink = buildXuiShareLink(
            protocol = targetInbound.protocol,
            uuidOrPass = clientId,
            host = hostHeader,
            port = targetInbound.port,
            remark = req.username.trim(),
            network = targetInbound.network,
            security = targetInbound.security,
            streamJson = streamJson,
            flow = if (targetInbound.security.equals("reality", true)) "xtls-rprx-vision" else ""
        )

        return ProvisionedPanelUser(
            panelId = panel.id,
            panelName = panel.name,
            panelType = type,
            username = req.username.trim(),
            subscriptionUrl = subUrl,
            directLinks = listOfNotNull(shareLink),
            dataLimitBytes = totalBytes,
            expireAtMs = if (expiryMs > 0L) expiryMs else 0L,
            durationDays = req.durationDays,
            maxDevices = req.maxDevices
        )
    }

    // --- JSON Parsers (pure Kotlin + org.json, testable on JVM) ---

    internal fun parseMarzbanUsers(
        root: JSONObject?,
        origin: String,
        subBaseOverride: String
    ): List<PanelUserSummary> {
        if (root == null) return emptyList()
        val arr = root.optJSONArray("users")
            ?: root.optJSONArray("items")
            ?: return emptyList()
        val out = mutableListOf<PanelUserSummary>()
        for (i in 0 until arr.length()) {
            val u = arr.optJSONObject(i) ?: continue
            val username = u.optString("username", "").ifBlank { continue }
            val linksList = mutableListOf<String>()
            val linksArr = u.optJSONArray("links")
            if (linksArr != null) {
                for (k in 0 until linksArr.length()) {
                    val l = linksArr.optString(k)
                    if (l.isNotBlank()) linksList.add(l)
                }
            }
            val note = u.optString("note", "")
            val explicitDevices = u.optInt("max_devices", 0)
            val noteDevices = Regex("maxDevices=(\\d+)").find(note)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
            val subUrl = resolveSubscriptionUrl(origin, subBaseOverride, u.optString("subscription_url", ""))
            out += PanelUserSummary(
                username = username,
                uuidOrId = username,
                status = u.optString("status", "active"),
                usedTrafficBytes = u.optLong("used_traffic", 0L),
                dataLimitBytes = u.optLong("data_limit", 0L),
                expireEpochSeconds = u.optLong("expire", 0L),
                maxDevices = if (explicitDevices > 0) explicitDevices else noteDevices,
                onlineCount = if (u.has("online_at") && !u.isNull("online_at")) 1 else 0,
                subscriptionUrl = subUrl,
                links = linksList
            )
        }
        return out
    }

    internal fun parseMarzbanInbounds(root: JSONObject?): List<PanelInboundInfo> {
        if (root == null) return emptyList()
        val list = mutableListOf<PanelInboundInfo>()
        var idx = 1
        val keys = root.keys()
        while (keys.hasNext()) {
            val proto = keys.next()
            val arr = root.optJSONArray(proto) ?: continue
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                list += PanelInboundInfo(
                    id = idx++,
                    tag = obj.optString("tag", "$proto-$idx"),
                    protocol = obj.optString("protocol", proto),
                    port = obj.optInt("port", 443),
                    network = obj.optString("network", "tcp"),
                    security = obj.optString("tls", "none")
                )
            }
        }
        return list
    }

    private fun resolveSubscriptionUrl(origin: String, overrideBase: String, rawSub: String): String {
        val trimmed = rawSub.trim()
        if (trimmed.isBlank()) return ""
        if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) return trimmed
        val base = overrideBase.trim().removeSuffix("/").ifBlank { origin }
        val normalizedPath = if (trimmed.startsWith("/")) trimmed else "/$trimmed"
        return "$base$normalizedPath"
    }

    private fun extractHostFromUrl(url: String): String {
        val withScheme = if (url.startsWith("http://", true) || url.startsWith("https://", true)) url else "https://$url"
        return withScheme.toHttpUrlOrNull()?.host ?: url
    }

    internal fun buildXuiShareLink(
        protocol: String,
        uuidOrPass: String,
        host: String,
        port: Int,
        remark: String,
        network: String,
        security: String,
        streamJson: JSONObject,
        flow: String,
        inboundSettingsJson: JSONObject = JSONObject(),
        clientObj: JSONObject? = null
    ): String? {
        if (uuidOrPass.isBlank() || host.isBlank()) return null
        val encodedRemark = URLEncoder.encode(remark, "UTF-8")
        val lowerNet = network.lowercase().ifBlank { "tcp" }
        val lowerSec = security.lowercase().ifBlank { "none" }

        fun appendCommonStreamParams(params: MutableList<String>, extractTlsDetails: Boolean) {
            if (extractTlsDetails) {
                if (lowerSec == "reality") {
                    val reality = streamJson.optJSONObject("realitySettings")
                    val settings = reality?.optJSONObject("settings")
                    val pbk = settings?.optString("publicKey", "").orEmpty()
                    val sni = reality?.optJSONArray("serverNames")?.optString(0).orEmpty()
                        .ifBlank { reality?.optString("serverName", "").orEmpty() }
                    val sid = reality?.optJSONArray("shortIds")?.optString(0).orEmpty()
                        .ifBlank { reality?.optString("shortId", "").orEmpty() }
                    val spx = settings?.optString("spiderX", "").orEmpty()
                    val fp = settings?.optString("fingerprint", "").orEmpty().ifBlank { "chrome" }
                    if (pbk.isNotBlank()) params.add("pbk=${URLEncoder.encode(pbk, "UTF-8")}")
                    if (sni.isNotBlank()) params.add("sni=${URLEncoder.encode(sni, "UTF-8")}")
                    if (sid.isNotBlank()) params.add("sid=${URLEncoder.encode(sid, "UTF-8")}")
                    if (spx.isNotBlank()) params.add("spx=${URLEncoder.encode(spx, "UTF-8")}")
                    params.add("fp=${URLEncoder.encode(fp, "UTF-8")}")
                } else if (lowerSec == "tls") {
                    val tls = streamJson.optJSONObject("tlsSettings")
                    val sni = tls?.optString("serverName", "").orEmpty()
                    val fp = tls?.optJSONObject("settings")?.optString("fingerprint", "").orEmpty()
                        .ifBlank { tls?.optString("fingerprint", "").orEmpty() }
                    val allowInsecure = tls?.optJSONObject("settings")?.optBoolean("allowInsecure", false)
                        ?: tls?.optBoolean("allowInsecure", false) ?: false
                    val alpnArr = tls?.optJSONArray("alpn")
                    val alpnList = mutableListOf<String>()
                    if (alpnArr != null) {
                        for (i in 0 until alpnArr.length()) {
                            val item = alpnArr.optString(i)
                            if (item.isNotBlank()) alpnList.add(item)
                        }
                    }
                    if (sni.isNotBlank()) params.add("sni=${URLEncoder.encode(sni, "UTF-8")}")
                    if (alpnList.isNotEmpty()) params.add("alpn=${URLEncoder.encode(alpnList.joinToString(","), "UTF-8")}")
                    if (fp.isNotBlank()) params.add("fp=${URLEncoder.encode(fp, "UTF-8")}")
                    if (allowInsecure) params.add("allowInsecure=1")
                }
            }

            when (lowerNet) {
                "ws" -> {
                    val ws = streamJson.optJSONObject("wsSettings")
                    val path = ws?.optString("path", "/")?.ifBlank { "/" } ?: "/"
                    val wsHost = ws?.optString("host", "").orEmpty()
                        .ifBlank { ws?.optJSONObject("headers")?.optString("Host", "").orEmpty() }
                    params.add("path=${URLEncoder.encode(path, "UTF-8")}")
                    if (wsHost.isNotBlank()) params.add("host=${URLEncoder.encode(wsHost, "UTF-8")}")
                }
                "grpc" -> {
                    val grpc = streamJson.optJSONObject("grpcSettings")
                    val sn = grpc?.optString("serviceName", "").orEmpty()
                    val authority = grpc?.optString("authority", "").orEmpty()
                    if (sn.isNotBlank()) params.add("serviceName=${URLEncoder.encode(sn, "UTF-8")}")
                    if (grpc?.optBoolean("multiMode", false) == true) params.add("mode=multi")
                    if (authority.isNotBlank()) params.add("authority=${URLEncoder.encode(authority, "UTF-8")}")
                }
                "httpupgrade" -> {
                    val hu = streamJson.optJSONObject("httpupgradeSettings")
                    val path = hu?.optString("path", "/")?.ifBlank { "/" } ?: "/"
                    val huHost = hu?.optString("host", "").orEmpty()
                    params.add("path=${URLEncoder.encode(path, "UTF-8")}")
                    if (huHost.isNotBlank()) params.add("host=${URLEncoder.encode(huHost, "UTF-8")}")
                }
                "xhttp", "splithttp" -> {
                    val sh = streamJson.optJSONObject("xhttpSettings") ?: streamJson.optJSONObject("splithttpSettings")
                    val path = sh?.optString("path", "/")?.ifBlank { "/" } ?: "/"
                    val shHost = sh?.optString("host", "").orEmpty()
                    val mode = sh?.optString("mode", "").orEmpty()
                    params.add("path=${URLEncoder.encode(path, "UTF-8")}")
                    if (shHost.isNotBlank()) params.add("host=${URLEncoder.encode(shHost, "UTF-8")}")
                    if (mode.isNotBlank()) params.add("mode=${URLEncoder.encode(mode, "UTF-8")}")
                }
                "tcp" -> {
                    val tcp = streamJson.optJSONObject("tcpSettings")
                    val header = tcp?.optJSONObject("header")
                    val headerType = header?.optString("type", "none").orEmpty()
                    if (headerType.equals("http", true)) {
                        params.add("headerType=http")
                        val reqObj = header?.optJSONObject("request")
                        val reqHost = reqObj?.optJSONObject("headers")?.optJSONArray("Host")?.optString(0).orEmpty()
                        val reqPath = reqObj?.optJSONArray("path")?.optString(0).orEmpty()
                        if (reqHost.isNotBlank()) params.add("host=${URLEncoder.encode(reqHost, "UTF-8")}")
                        if (reqPath.isNotBlank()) params.add("path=${URLEncoder.encode(reqPath, "UTF-8")}")
                    }
                }
            }
        }

        val formattedHost = if (host.contains(":") && !host.startsWith("[")) "[$host]" else host
        return when (protocol.lowercase()) {
            "vless" -> {
                val params = mutableListOf("type=$lowerNet", "security=$lowerSec")
                if (flow.isNotBlank()) params.add("flow=$flow")
                appendCommonStreamParams(params, extractTlsDetails = true)
                "vless://$uuidOrPass@$formattedHost:$port?${params.joinToString("&")}#$encodedRemark"
            }

            "trojan" -> {
                val params = mutableListOf("type=$lowerNet", "security=$lowerSec")
                appendCommonStreamParams(params, extractTlsDetails = true)
                "trojan://${URLEncoder.encode(uuidOrPass, "UTF-8")}@$formattedHost:$port?${params.joinToString("&")}#$encodedRemark"
            }

            "vmess" -> {
                val ws = streamJson.optJSONObject("wsSettings")
                val hu = streamJson.optJSONObject("httpupgradeSettings")
                val grpc = streamJson.optJSONObject("grpcSettings")
                val tls = streamJson.optJSONObject("tlsSettings")
                val vmessPath = when (lowerNet) {
                    "ws" -> ws?.optString("path", "/").orEmpty()
                    "httpupgrade" -> hu?.optString("path", "/").orEmpty()
                    "grpc" -> grpc?.optString("serviceName", "").orEmpty()
                    else -> ""
                }
                val vmessHost = when (lowerNet) {
                    "ws" -> ws?.optString("host", "").orEmpty()
                        .ifBlank { ws?.optJSONObject("headers")?.optString("Host", "").orEmpty() }
                    "httpupgrade" -> hu?.optString("host", "").orEmpty()
                    else -> ""
                }
                val sni = tls?.optString("serverName", "").orEmpty()
                val alpnArr = tls?.optJSONArray("alpn")
                val alpnStr = if (alpnArr != null) {
                    (0 until alpnArr.length()).mapNotNull { alpnArr.optString(it).takeIf { s -> s.isNotBlank() } }.joinToString(",")
                } else ""
                val json = JSONObject().apply {
                    put("v", "2")
                    put("ps", remark)
                    put("add", host)
                    put("port", port)
                    put("id", uuidOrPass)
                    put("aid", clientObj?.optInt("alterId", 0) ?: 0)
                    put("scy", "auto")
                    put("net", lowerNet)
                    put("type", if (lowerNet == "grpc") "gun" else "none")
                    put("host", vmessHost)
                    put("path", vmessPath)
                    put("tls", if (lowerSec == "tls") "tls" else "")
                    if (sni.isNotBlank()) put("sni", sni)
                    if (alpnStr.isNotBlank()) put("alpn", alpnStr)
                }
                val b64 = Base64.encodeToString(
                    json.toString().toByteArray(Charsets.UTF_8),
                    Base64.NO_WRAP
                )
                "vmess://$b64"
            }

            "shadowsocks" -> {
                val method = clientObj?.optString("method", "").orEmpty()
                    .ifBlank { inboundSettingsJson.optString("method", "aes-256-gcm") }
                val serverPass = inboundSettingsJson.optString("password", "").trim()
                val clientPass = clientObj?.optString("password", uuidOrPass).orEmpty().ifBlank { uuidOrPass }
                val combinedPass = if (method.startsWith("2022-", true) && serverPass.isNotBlank() && serverPass != clientPass) {
                    "$serverPass:$clientPass"
                } else {
                    clientPass
                }
                val userInfo = Base64.encodeToString(
                    "$method:$combinedPass".toByteArray(Charsets.UTF_8),
                    Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
                )
                "ss://$userInfo@$formattedHost:$port#$encodedRemark"
            }

            else -> null
        }
    }

    companion object {
        /**
         * Parses user-pasted multi-panel credentials text blocks (for convenient UI bulk-import without hardcoding secrets).
         * Supports natural bilingual format with URL + username + password lines.
         */
        fun parseBulkPanelsText(raw: String): List<PanelAccountEntity> {
            val lines = raw.lines().map { it.trim() }.filter { it.isNotBlank() }
            val result = mutableListOf<PanelAccountEntity>()
            var currentTitle = ""
            var currentUrl = ""
            var currentUser = ""
            var currentPass = ""

            fun flushIfReady() {
                if (currentUrl.isNotBlank() && currentUser.isNotBlank()) {
                    val lower = (currentTitle + " " + currentUrl).lowercase()
                    val guessedType = when {
                        lower.contains("youpanel") || lower.contains("یو پنل") || currentUrl.contains(":2053") -> PanelType.YOUPANEL
                        lower.contains("ربکا") || lower.contains("rebecca") -> PanelType.REBECCA
                        lower.contains("سنایی") || lower.contains("3x-ui") || lower.contains("sanaei") -> PanelType.SANAEI_3XUI
                        lower.contains("علیرضا") || lower.contains("alireza") -> PanelType.ALIREZA_XUI
                        lower.contains("مرزبان") || lower.contains("marzban") -> PanelType.MARZBAN
                        else -> PanelType.PASARGUARD
                    }
                    result += PanelAccountEntity(
                        name = currentTitle.ifBlank { guessedType.displayName },
                        panelType = guessedType.name,
                        baseUrl = currentUrl,
                        authMode = PanelAuthMode.PASSWORD.name,
                        username = currentUser,
                        secret = currentPass
                    )
                }
                currentTitle = ""
                currentUrl = ""
                currentUser = ""
                currentPass = ""
            }

            for (i in lines.indices) {
                val line = lines[i]
                val lower = line.lowercase()
                when {
                    lower.startsWith("http://") || lower.startsWith("https://") -> {
                        if (currentUrl.isNotBlank()) flushIfReady()
                        currentUrl = line
                    }
                    lower.startsWith("یوزرنیم") || lower.startsWith("یوزر نیم") || lower.startsWith("username") || lower.startsWith("user:") -> {
                        val inline = line.substringAfter(":", "").trim()
                        if (inline.isNotBlank()) {
                            currentUser = inline
                        } else if (i + 1 < lines.size) {
                            currentUser = lines[i + 1]
                        }
                    }
                    lower.startsWith("پسورد") || lower.startsWith("رمز") || lower.startsWith("password") || lower.startsWith("pass:") -> {
                        val inline = line.substringAfter(":", "").trim()
                        if (inline.isNotBlank()) {
                            currentPass = inline
                        } else if (i + 1 < lines.size) {
                            currentPass = lines[i + 1]
                        }
                        if (currentUrl.isNotBlank() && currentUser.isNotBlank()) {
                            flushIfReady()
                        }
                    }
                    !line.contains(" ") || lower.contains("پنل") || lower.contains("panel") || lower.contains("vip") -> {
                        if (currentUrl.isBlank() && line != currentUser && line != currentPass) {
                            currentTitle = line.trimEnd(':').trim()
                        }
                    }
                }
            }
            flushIfReady()
            return result
        }
    }
}
