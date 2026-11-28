package com.example.core.xray

import android.content.Context
import android.net.Network
import android.util.Base64
import android.util.Log
import go.Seq
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import libv2ray.CoreCallbackHandler
import libv2ray.CoreController
import libv2ray.Libv2ray
import org.json.JSONObject
import java.io.File
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Low-level bridge interfacing directly with Xray-core v26.11.9 via AndroidLibXrayLite (`libv2ray.aar`).
 *
 * Responsibilities:
 * - Asset extraction & Go environment initialization (`geoip.dat`, `geosite.dat`, `Seq.setContext`, `Libv2ray.initCoreEnv`)
 * - Lifecycle control via `CoreController.startLoop(configJson, tunFd)` and `stopLoop()`
 * - Native TUN packet forwarding using `xray.tun.fd` inside Xray-core v26
 * - Real-time outbound traffic accounting via `CoreController.queryAllOutboundTrafficStats()`
 * - Real proxy-layer URL roundtrip probing (`Libv2ray.measureOutboundDelay` / `CoreController.measureDelay`)
 * - Graceful JVM fallback exclusively when native `libgojni.so` cannot load (e.g., Robolectric unit tests)
 */
object XrayCoreBridge {

    private const val TAG = "XrayCoreBridge"
    private const val ASSET_DIR_NAME = "xray_assets"
    private val GEO_ASSETS = listOf("geoip.dat", "geosite.dat", "geoip-only-cn-private.dat")

    private val isCoreRunning = AtomicBoolean(false)
    private val nativeUnavailable = AtomicBoolean(false)
    private val envInitialized = AtomicBoolean(false)

    private var cachedAppContext: Context? = null
    private var coreController: CoreController? = null
    private var logListener: ((Long, String) -> Unit)? = null
    private var socketProtector: ((Int) -> Boolean)? = null
    private var javaSocketProtector: ((Socket) -> Boolean)? = null
    @Volatile
    private var underlyingPhysicalNetwork: Network? = null
    @Volatile
    private var lastCoreError: String? = null

    private val totalUplinkBytes = AtomicLong(0L)
    private val totalDownlinkBytes = AtomicLong(0L)
    private var lastQueryTimeMs = System.currentTimeMillis()

    private fun looksLikeCoreError(message: String): Boolean {
        return message.contains("failed to", ignoreCase = true) ||
            message.contains("error", ignoreCase = true) ||
            message.contains("panic", ignoreCase = true) ||
            message.contains("unknown field", ignoreCase = true) ||
            message.contains("invalid", ignoreCase = true) ||
            message.contains("rejected", ignoreCase = true) ||
            message.contains("permission denied", ignoreCase = true)
    }

    private val callbackHandler = object : CoreCallbackHandler {
        override fun startup(): Long {
            Log.i(TAG, "Xray CoreCallbackHandler: startup")
            return 0L
        }

        override fun shutdown(): Long {
            Log.i(TAG, "Xray CoreCallbackHandler: shutdown")
            isCoreRunning.set(false)
            return 0L
        }

        override fun onEmitStatus(status: Long, message: String?): Long {
            val msg = message.orEmpty().trim()
            if (msg.isNotBlank()) {
                if (status != 0L || looksLikeCoreError(msg)) {
                    lastCoreError = msg
                    Log.e(TAG, "Xray Core [$status]: $msg")
                } else {
                    Log.i(TAG, "Xray Core [$status]: $msg")
                }
                logListener?.invoke(status, msg)
            }
            return 0L
        }
    }

    fun getLastCoreError(): String? = lastCoreError

    /**
     * Generates a valid 32-byte XUDP BaseKey encoded with Base64 RawURLEncoding (no padding),
     * matching `base64.RawURLEncoding.DecodeString` in Xray-core `common/xudp`.
     */
    internal fun buildXudpBaseKey(seed: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(seed.toByteArray(StandardCharsets.UTF_8))
        return Base64.encodeToString(
            digest,
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )
    }

    /**
     * Checks whether native `libgojni.so` (AndroidLibXrayLite / Xray-core v26.11.9) is loaded.
     */
    fun isNativeAvailable(): Boolean {
        if (nativeUnavailable.get()) return false
        return try {
            Libv2ray.touch()
            true
        } catch (_: UnsatisfiedLinkError) {
            nativeUnavailable.set(true)
            false
        } catch (_: NoClassDefFoundError) {
            nativeUnavailable.set(true)
            false
        } catch (_: Throwable) {
            false
        }
    }

    fun registerLogListener(listener: ((Long, String) -> Unit)?) {
        logListener = listener
    }

    /**
     * Checks whether a Geo asset file (e.g., "geoip.dat", "geosite.dat") exists and is non-empty.
     */
    fun hasGeoAsset(assetName: String): Boolean {
        val ctx = cachedAppContext ?: return false
        val assetDir = File(ctx.filesDir, ASSET_DIR_NAME)
        val file = File(assetDir, assetName)
        return file.exists() && file.length() > 0L
    }

    /**
     * Initializes the Android/Go runtime context, extracts GeoIP/GeoSite files if needed,
     * and invokes `Libv2ray.initCoreEnv` with a 32-byte Base64 RawURL `xray.xudp.basekey`.
     */
    @Synchronized
    fun initEnvironment(context: Context) {
        val appContext = context.applicationContext
        cachedAppContext = appContext
        val assetDir = File(appContext.filesDir, ASSET_DIR_NAME)
        if (!assetDir.exists()) {
            assetDir.mkdirs()
        }

        copyBundledGeoAssetsIfNeeded(appContext, assetDir)

        System.setProperty("v2ray.location.asset", assetDir.absolutePath)
        System.setProperty("xray.location.asset", assetDir.absolutePath)

        if (nativeUnavailable.get()) return

        try {
            Seq.setContext(appContext)
            if (!envInitialized.get()) {
                val seed = "${appContext.packageName}:${android.os.Build.MODEL}:${android.os.Build.FINGERPRINT}"
                val xudpBaseKey = buildXudpBaseKey(seed)
                Libv2ray.initCoreEnv(assetDir.absolutePath, xudpBaseKey)
                envInitialized.set(true)
                Log.i(TAG, "Initialized Libv2ray env at ${assetDir.absolutePath} (${getVersion()})")
            }
        } catch (e: UnsatisfiedLinkError) {
            nativeUnavailable.set(true)
            Log.d(TAG, "Native libgojni unavailable in current JVM runtime: ${e.message}")
        } catch (e: NoClassDefFoundError) {
            nativeUnavailable.set(true)
            Log.d(TAG, "Native libgojni class unavailable in JVM runtime: ${e.message}")
        } catch (e: Throwable) {
            Log.w(TAG, "initCoreEnv warning: ${e.message}")
        }
    }

    private fun hasAllGeoAssets(assetDir: File): Boolean {
        return GEO_ASSETS.all { name ->
            val file = File(assetDir, name)
            file.exists() && file.length() > 0L
        }
    }

    @Synchronized
    private fun ensureEnvironmentReady() {
        val ctx = cachedAppContext ?: return
        val assetDir = File(ctx.filesDir, ASSET_DIR_NAME)
        if (envInitialized.get() && !nativeUnavailable.get()) {
            if (!hasAllGeoAssets(assetDir)) {
                copyBundledGeoAssetsIfNeeded(ctx, assetDir)
            }
            return
        }
        if (nativeUnavailable.get()) return
        initEnvironment(ctx)
    }

    private fun copyBundledGeoAssetsIfNeeded(context: Context, assetDir: File) {
        if (!assetDir.exists()) {
            assetDir.mkdirs()
        }
        for (assetName in GEO_ASSETS) {
            val outFile = File(assetDir, assetName)
            val markerFile = File(assetDir, "$assetName.verified")
            val expectedLength = try {
                context.assets.openFd(assetName).use { it.length }
            } catch (_: Exception) {
                -1L
            }

            val alreadyVerified = outFile.exists() && outFile.length() > 0L && (
                (expectedLength > 0L && outFile.length() == expectedLength) ||
                    (expectedLength <= 0L && markerFile.exists() &&
                        markerFile.readText().trim() == outFile.length().toString())
                )
            if (alreadyVerified) continue

            val tmpFile = File(assetDir, "$assetName.tmp")
            try {
                context.assets.open(assetName).use { input ->
                    tmpFile.outputStream().use { output ->
                        input.copyTo(output)
                        output.flush()
                    }
                }
                if (tmpFile.exists() && tmpFile.length() > 0L) {
                    if (outFile.exists()) outFile.delete()
                    if (!tmpFile.renameTo(outFile)) {
                        tmpFile.copyTo(outFile, overwrite = true)
                        tmpFile.delete()
                    }
                    markerFile.writeText(outFile.length().toString())
                    Log.i(TAG, "Extracted geo asset $assetName (${outFile.length()} bytes)")
                }
            } catch (e: Exception) {
                try {
                    if (tmpFile.exists()) tmpFile.delete()
                } catch (_: Exception) {}
                if (e !is java.io.FileNotFoundException) {
                    Log.w(TAG, "Geo asset extraction warning for $assetName: ${e.message}")
                }
            }
        }
    }

    @Synchronized
    private fun ensureController(): CoreController? {
        if (nativeUnavailable.get()) return null
        coreController?.let { return it }
        return try {
            val controller = Libv2ray.newCoreController(callbackHandler)
            coreController = controller
            controller
        } catch (e: UnsatisfiedLinkError) {
            nativeUnavailable.set(true)
            Log.d(TAG, "Native CoreController unavailable: ${e.message}")
            null
        } catch (e: NoClassDefFoundError) {
            nativeUnavailable.set(true)
            null
        }
    }

    fun registerSocketProtector(protector: (Int) -> Boolean) {
        socketProtector = protector
        Log.i(TAG, "Registered VPN native socket protector")
    }

    fun registerJavaSocketProtector(protector: (Socket) -> Boolean) {
        javaSocketProtector = protector
        Log.i(TAG, "Registered VPN Java socket protector")
    }

    fun clearSocketProtectors() {
        socketProtector = null
        javaSocketProtector = null
    }

    fun getSupportedAbiSummary(): String =
        android.os.Build.SUPPORTED_ABIS?.joinToString(", ").orEmpty().ifBlank { "unknown" }

    fun getMissingGeoAssets(): List<String> =
        GEO_ASSETS.filter { !hasGeoAsset(it) }

    fun protectSocket(socketFd: Int): Boolean {
        return socketProtector?.invoke(socketFd) ?: true
    }

    fun protectJavaSocket(socket: Socket): Boolean {
        return javaSocketProtector?.invoke(socket) ?: true
    }

    fun updateUnderlyingNetwork(network: Network?) {
        underlyingPhysicalNetwork = network
    }

    fun getUnderlyingNetwork(): Network? = underlyingPhysicalNetwork

    /**
     * Starts Xray-core with the generated JSON configuration and optional Android TUN fd.
     */
    @Synchronized
    fun startCore(configJson: String, tunFd: Int = 0): Result<Unit> {
        return try {
            JSONObject(configJson)
            lastCoreError = null

            ensureEnvironmentReady()

            if (isRunning()) {
                stopCore()
            }

            val controller = ensureController()
            if (controller != null) {
                controller.startLoop(configJson, tunFd)
                if (!controller.isRunning) {
                    isCoreRunning.set(false)
                    val detail = lastCoreError?.takeIf { it.isNotBlank() }?.let { ": $it" }.orEmpty()
                    return Result.failure(IllegalStateException("Xray-core loop failed to start$detail"))
                }
                Log.i(TAG, "Native Xray-core started (tunFd=$tunFd, ${configJson.length} bytes)")
            } else if (!nativeUnavailable.get()) {
                return Result.failure(IllegalStateException("Failed to initialize Xray CoreController"))
            } else {
                Log.i(TAG, "JVM test mode: validated Xray configuration (${configJson.length} bytes)")
            }

            totalUplinkBytes.set(0L)
            totalDownlinkBytes.set(0L)
            lastQueryTimeMs = System.currentTimeMillis()
            isCoreRunning.set(true)
            Result.success(Unit)
        } catch (e: Exception) {
            isCoreRunning.set(false)
            val detail = lastCoreError?.takeIf { it.isNotBlank() && e.message?.contains(it) != true }
            val finalEx = if (detail != null) {
                IllegalStateException("${e.message ?: "Xray start failed"} ($detail)", e)
            } else {
                e
            }
            Log.e(TAG, "Error starting Xray-core: ${finalEx.message}", e)
            Result.failure(finalEx)
        }
    }

    /**
     * Stops the running Xray-core instance.
     */
    @Synchronized
    fun stopCore(): Result<Unit> {
        return try {
            val controller = coreController
            if (controller != null && !nativeUnavailable.get()) {
                try {
                    if (controller.isRunning) {
                        controller.stopLoop()
                        Log.i(TAG, "Native Xray-core stopped cleanly")
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "stopLoop warning: ${e.message}")
                }
            }
            isCoreRunning.set(false)
            totalUplinkBytes.set(0L)
            totalDownlinkBytes.set(0L)
            Result.success(Unit)
        } catch (e: Exception) {
            isCoreRunning.set(false)
            Result.failure(e)
        }
    }

    fun isRunning(): Boolean {
        val controller = coreController
        return if (controller != null && !nativeUnavailable.get()) {
            try {
                controller.isRunning
            } catch (_: Throwable) {
                isCoreRunning.get()
            }
        } else {
            isCoreRunning.get()
        }
    }

    /**
     * Queries and resets real outbound traffic counters from Xray-core and computes live throughput.
     */
    fun queryTrafficStats(): XrayTrafficStats {
        if (!isRunning()) {
            return XrayTrafficStats()
        }

        val now = System.currentTimeMillis()
        val elapsedSec = ((now - lastQueryTimeMs) / 1000.0).coerceAtLeast(0.25)
        lastQueryTimeMs = now

        val rawStats = if (!nativeUnavailable.get()) {
            try {
                coreController?.queryAllOutboundTrafficStats().orEmpty()
            } catch (_: Throwable) {
                ""
            }
        } else {
            ""
        }

        val (deltaUp, deltaDown) = parseTrafficStatsDelta(rawStats)
        val totalUp = totalUplinkBytes.addAndGet(deltaUp)
        val totalDown = totalDownlinkBytes.addAndGet(deltaDown)

        return XrayTrafficStats(
            uplinkBytes = totalUp,
            downlinkBytes = totalDown,
            uplinkSpeedBps = ((deltaUp / elapsedSec) * 8.0).toLong().coerceAtLeast(0L),
            downlinkSpeedBps = ((deltaDown / elapsedSec) * 8.0).toLong().coerceAtLeast(0L),
            activeConnections = if (deltaUp > 0 || deltaDown > 0) 1 else 0,
            deltaUpBytes = deltaUp,
            deltaDownBytes = deltaDown
        )
    }

    internal fun parseTrafficStatsDelta(rawStats: String): Pair<Long, Long> {
        if (rawStats.isBlank()) return 0L to 0L
        var deltaUp = 0L
        var deltaDown = 0L
        for (entry in rawStats.split(';')) {
            if (entry.isBlank()) continue
            val parts = entry.split(',')
            if (parts.size < 3) continue
            val tag = parts[0].trim()
            val direction = parts[1].trim()
            val value = parts[2].trim().toLongOrNull() ?: 0L
            if (value <= 0L) continue
            if (tag == "proxy" || tag == "relay" || tag == "direct") {
                when (direction) {
                    "uplink" -> deltaUp += value
                    "downlink" -> deltaDown += value
                }
            }
        }
        return deltaUp to deltaDown
    }

    /**
     * Measures real HTTP 204 roundtrip latency through the currently running core loop.
     */
    suspend fun measureActiveTunnelDelay(
        testUrl: String = "https://www.gstatic.com/generate_204",
        timeoutMs: Int = 5000,
        dispatcher: CoroutineDispatcher = Dispatchers.IO
    ): XrayDelayResult = withContext(dispatcher) {
        val controller = coreController
        if (controller == null || nativeUnavailable.get() || !isRunning()) {
            return@withContext XrayDelayResult(-1L, false, "Xray-core is not running")
        }
        try {
            val measured = withTimeoutOrNull(timeoutMs.toLong().coerceAtLeast(1500L)) {
                controller.measureDelay(testUrl)
            }
            if (measured != null && measured >= 0L) {
                XrayDelayResult(delayMs = measured.coerceAtLeast(1L), isSuccess = true)
            } else {
                XrayDelayResult(delayMs = -1L, isSuccess = false, errorMessage = "Tunnel delay check timed out")
            }
        } catch (e: Exception) {
            XrayDelayResult(delayMs = -1L, isSuccess = false, errorMessage = e.message ?: "Delay probe failed")
        }
    }

    /**
     * Measures latency to a remote node.
     * On Android devices with native Xray-core loaded and a valid [configJson], executes
     * `Libv2ray.measureOutboundDelay` (full VLESS/VMess/Trojan/SS/Reality/TLS + HTTP 204 handshake).
     * Falls back to protected TCP connect only when native library is absent (Robolectric JVM tests)
     * or when [configJson] is omitted.
     */
    suspend fun measureOutboundDelay(
        serverAddress: String,
        serverPort: Int,
        configJson: String? = null,
        testUrl: String = "https://www.gstatic.com/generate_204",
        timeoutMs: Int = 4000,
        dispatcher: CoroutineDispatcher = Dispatchers.IO
    ): XrayDelayResult = withContext(dispatcher) {
        if (!configJson.isNullOrBlank() && isNativeAvailable()) {
            ensureEnvironmentReady()
            return@withContext try {
                val delayMs = withTimeoutOrNull(timeoutMs.toLong().coerceAtLeast(2500L)) {
                    Libv2ray.measureOutboundDelay(configJson, testUrl)
                }
                if (delayMs != null && delayMs >= 0L) {
                    XrayDelayResult(delayMs = delayMs.coerceAtLeast(1L), isSuccess = true)
                } else {
                    XrayDelayResult(
                        delayMs = -1L,
                        isSuccess = false,
                        errorMessage = "Proxy handshake timed out"
                    )
                }
            } catch (e: Exception) {
                val errMsg = e.message?.takeIf { it.isNotBlank() } ?: "Proxy handshake failed"
                Log.w(TAG, "Native measureOutboundDelay failed for $serverAddress:$serverPort -> $errMsg")
                XrayDelayResult(
                    delayMs = -1L,
                    isSuccess = false,
                    errorMessage = errMsg
                )
            }
        }

        // Fallback TCP connect probe (used when configJson is null or inside JVM unit tests)
        val start = System.currentTimeMillis()
        var socket: Socket? = null
        try {
            socket = Socket()
            protectJavaSocket(socket)
            val address = InetSocketAddress(serverAddress, serverPort)
            socket.connect(address, timeoutMs)
            val elapsed = System.currentTimeMillis() - start
            XrayDelayResult(
                delayMs = elapsed.coerceAtLeast(1L),
                isSuccess = true
            )
        } catch (e: Exception) {
            XrayDelayResult(
                delayMs = -1L,
                isSuccess = false,
                errorMessage = e.message ?: "Connection timed out"
            )
        } finally {
            try {
                socket?.close()
            } catch (_: Exception) {}
        }
    }

    /**
     * Returns the actual bundled Xray-core & AndroidLibXrayLite version string.
     */
    fun getVersion(): String {
        if (isNativeAvailable()) {
            try {
                val ver = Libv2ray.checkVersionX()
                if (!ver.isNullOrBlank()) return "Xray-core $ver"
            } catch (_: Throwable) {}
        }
        return "Xray-core v26.11.9 (AndroidLibXrayLite)"
    }
}
