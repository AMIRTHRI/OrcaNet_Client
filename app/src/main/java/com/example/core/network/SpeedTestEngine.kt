package com.example.core.network

import com.example.core.xray.XrayCoreBridge
import com.example.model.Profile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.io.BufferedInputStream
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.net.URL
import kotlin.math.abs
import kotlin.math.roundToInt

enum class SpeedBenchmarkPhase {
    IDLE,
    PING,
    DOWNLOAD,
    UPLOAD,
    COMPLETE,
    ERROR
}

data class SpeedTestProgress(
    val phase: SpeedBenchmarkPhase = SpeedBenchmarkPhase.IDLE,
    val pingMs: Int = 0,
    val jitterMs: Int = 0,
    val downloadMbps: Float = 0f,
    val uploadMbps: Float = 0f,
    val progressFraction: Float = 0f,
    val transportNote: String = "",
    val errorMessage: String? = null
)

/**
 * Real-world network latency, jitter, download, and upload throughput benchmark engine.
 * Routes through Xray's local HTTP proxy (`127.0.0.1:10809`, fallback SOCKS `10808`)
 * when connected so DNS resolves cleanly inside the encrypted tunnel.
 */
object SpeedTestEngine {

    private val DOWNLOAD_TEST_URLS = listOf(
        "https://speed.cloudflare.com/__down?bytes=3000000",
        "https://proof.ovh.net/files/10Mb.dat"
    )
    private val UPLOAD_TEST_URLS = listOf(
        "https://speed.cloudflare.com/__up",
        "https://httpbin.org/post"
    )
    private const val FALLBACK_PING_URL = "https://cp.cloudflare.com/generate_204"
    private const val STANDARD_BROWSER_UA =
        "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
    private const val PROXY_HOST = "127.0.0.1"
    private const val HTTP_PORT = 10809
    private const val SOCKS_PORT = 10808

    fun runBenchmark(
        activeProfile: Profile? = null,
        isConnected: Boolean = false
    ): Flow<SpeedTestProgress> = flow {
        val useHttpProxy = isConnected && isLocalPortListening(PROXY_HOST, HTTP_PORT)
        val useSocksProxy = !useHttpProxy && isConnected && isLocalPortListening(PROXY_HOST, SOCKS_PORT)
        val useProxy = useHttpProxy || useSocksProxy
        val proxyPort = if (useHttpProxy) HTTP_PORT else SOCKS_PORT
        val proxyType = if (useHttpProxy) Proxy.Type.HTTP else Proxy.Type.SOCKS

        val transportLabel = when {
            useHttpProxy -> "Xray HTTP Tunnel (127.0.0.1:$HTTP_PORT)"
            useSocksProxy -> "Xray SOCKS5 Tunnel (127.0.0.1:$SOCKS_PORT)"
            isConnected && activeProfile != null -> "Direct Proxy Probe (${activeProfile.name})"
            else -> "Direct Network"
        }

        emit(
            SpeedTestProgress(
                phase = SpeedBenchmarkPhase.PING,
                transportNote = transportLabel
            )
        )

        // Phase 1: Real Ping & Jitter (5 probes)
        val pingSamples = mutableListOf<Long>()
        repeat(5) { idx ->
            val sample = if (activeProfile != null && !useProxy) {
                PingManager.testTcpPing(
                    host = activeProfile.serverAddress,
                    port = activeProfile.serverPort,
                    timeoutMs = 2200
                )
            } else {
                PingManager.testHttpDelay(
                    testUrl = FALLBACK_PING_URL,
                    proxyHost = PROXY_HOST,
                    proxyPort = proxyPort,
                    useProxy = useProxy,
                    proxyType = proxyType,
                    timeoutMs = 2500
                )
            }
            if (sample > 0L) {
                pingSamples.add(sample)
            }
            val (avg, jitter) = computeAverageAndJitter(pingSamples)
            emit(
                SpeedTestProgress(
                    phase = SpeedBenchmarkPhase.PING,
                    pingMs = avg,
                    jitterMs = jitter,
                    progressFraction = (idx + 1) / 5f * 0.2f,
                    transportNote = transportLabel
                )
            )
        }

        if (pingSamples.isEmpty()) {
            emit(
                SpeedTestProgress(
                    phase = SpeedBenchmarkPhase.ERROR,
                    transportNote = transportLabel,
                    errorMessage = "Network unreachable or target node timed out"
                )
            )
            return@flow
        }

        val (finalPing, finalJitter) = computeAverageAndJitter(pingSamples)

        // Phase 2: Real Streaming Download
        emit(
            SpeedTestProgress(
                phase = SpeedBenchmarkPhase.DOWNLOAD,
                pingMs = finalPing,
                jitterMs = finalJitter,
                progressFraction = 0.22f,
                transportNote = transportLabel
            )
        )

        var measuredDownMbps = 0f
        var downloadError: String? = null
        for (downUrl in DOWNLOAD_TEST_URLS) {
            if (measuredDownMbps > 0f) break
            var conn: HttpURLConnection? = null
            try {
                val url = URL(downUrl)
                conn = openHttpConnection(url, useProxy, proxyType, proxyPort, connectTimeoutMs = 5000, readTimeoutMs = 6000)
                conn.requestMethod = "GET"
                conn.useCaches = false

                val responseCode = conn.responseCode
                if (responseCode in 200..299) {
                    val startNs = System.nanoTime()
                    var lastEmitMs = 0L
                    var totalBytes = 0L
                    val buffer = ByteArray(16 * 1024)
                    val maxDurationMs = 5000L

                    BufferedInputStream(conn.inputStream).use { input ->
                        while (true) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            totalBytes += read
                            val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
                            if (elapsedMs - lastEmitMs >= 150L && elapsedMs > 0L) {
                                lastEmitMs = elapsedMs
                                measuredDownMbps = calculateMbps(totalBytes, elapsedMs)
                                val frac = 0.22f + (elapsedMs.toFloat() / maxDurationMs).coerceIn(0f, 1f) * 0.38f
                                emit(
                                    SpeedTestProgress(
                                        phase = SpeedBenchmarkPhase.DOWNLOAD,
                                        pingMs = finalPing,
                                        jitterMs = finalJitter,
                                        downloadMbps = measuredDownMbps,
                                        progressFraction = frac,
                                        transportNote = transportLabel
                                    )
                                )
                            }
                            if (elapsedMs >= maxDurationMs) break
                        }
                    }
                    val totalElapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                    if (totalBytes > 0L) {
                        measuredDownMbps = calculateMbps(totalBytes, totalElapsedMs)
                        downloadError = null
                    } else {
                        downloadError = "Download stream returned 0 bytes"
                    }
                } else {
                    downloadError = "Download endpoint HTTP $responseCode"
                }
            } catch (e: Exception) {
                downloadError = e.localizedMessage ?: "Download test failed"
            } finally {
                try { conn?.disconnect() } catch (_: Exception) {}
            }
        }

        if (measuredDownMbps <= 0f && downloadError != null) {
            emit(
                SpeedTestProgress(
                    phase = SpeedBenchmarkPhase.ERROR,
                    pingMs = finalPing,
                    jitterMs = finalJitter,
                    transportNote = transportLabel,
                    errorMessage = downloadError
                )
            )
            return@flow
        }

        // Phase 3: Real Streaming Upload
        emit(
            SpeedTestProgress(
                phase = SpeedBenchmarkPhase.UPLOAD,
                pingMs = finalPing,
                jitterMs = finalJitter,
                downloadMbps = measuredDownMbps,
                progressFraction = 0.62f,
                transportNote = transportLabel
            )
        )

        var measuredUpMbps = 0f
        var uploadError: String? = null
        for (upUrl in UPLOAD_TEST_URLS) {
            if (measuredUpMbps > 0f) break
            var conn: HttpURLConnection? = null
            try {
                val url = URL(upUrl)
                conn = openHttpConnection(url, useProxy, proxyType, proxyPort, connectTimeoutMs = 5000, readTimeoutMs = 6000)
                conn.requestMethod = "POST"
                conn.doOutput = true
                conn.useCaches = false
                conn.setChunkedStreamingMode(16 * 1024)
                conn.setRequestProperty("Content-Type", "application/octet-stream")

                val chunk = ByteArray(16 * 1024) { 0x5A }
                val startNs = System.nanoTime()
                var lastEmitMs = 0L
                var totalSent = 0L
                val maxBytes = 1_500_000L
                val maxDurationMs = 4000L

                conn.outputStream.use { out ->
                    while (totalSent < maxBytes) {
                        out.write(chunk)
                        totalSent += chunk.size
                        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
                        if (elapsedMs - lastEmitMs >= 150L && elapsedMs > 0L) {
                            lastEmitMs = elapsedMs
                            val liveMbps = calculateMbps(totalSent, elapsedMs)
                            val frac = 0.62f + (elapsedMs.toFloat() / maxDurationMs).coerceIn(0f, 1f) * 0.35f
                            emit(
                                SpeedTestProgress(
                                    phase = SpeedBenchmarkPhase.UPLOAD,
                                    pingMs = finalPing,
                                    jitterMs = finalJitter,
                                    downloadMbps = measuredDownMbps,
                                    uploadMbps = liveMbps,
                                    progressFraction = frac,
                                    transportNote = transportLabel
                                )
                            )
                        }
                        if (elapsedMs >= maxDurationMs) break
                    }
                    out.flush()
                }
                val respCode = conn.responseCode
                val totalElapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                if (respCode in 200..299 && totalSent > 0L) {
                    measuredUpMbps = calculateMbps(totalSent, totalElapsedMs)
                    uploadError = null
                } else {
                    uploadError = "Upload endpoint HTTP $respCode"
                }
            } catch (e: Exception) {
                uploadError = e.localizedMessage ?: "Upload test failed"
            } finally {
                try { conn?.disconnect() } catch (_: Exception) {}
            }
        }

        emit(
            SpeedTestProgress(
                phase = SpeedBenchmarkPhase.COMPLETE,
                pingMs = finalPing,
                jitterMs = finalJitter,
                downloadMbps = measuredDownMbps,
                uploadMbps = measuredUpMbps,
                progressFraction = 1f,
                transportNote = transportLabel,
                errorMessage = uploadError
            )
        )
    }.flowOn(Dispatchers.IO)

    internal fun computeAverageAndJitter(samples: List<Long>): Pair<Int, Int> {
        if (samples.isEmpty()) return 0 to 0
        val avg = samples.average().roundToInt().coerceAtLeast(1)
        val jitter = if (samples.size >= 2) {
            samples.zipWithNext { a, b -> abs(a - b) }.average().roundToInt()
        } else {
            0
        }
        return avg to jitter
    }

    internal fun calculateMbps(bytes: Long, durationMs: Long): Float {
        if (bytes <= 0L || durationMs <= 0L) return 0f
        val bitsPerSec = (bytes * 8.0) / (durationMs / 1000.0)
        val mbps = (bitsPerSec / 1_000_000.0).toFloat()
        return ((mbps * 10f).roundToInt() / 10f).coerceAtLeast(0.1f)
    }

    private fun isLocalPortListening(host: String, port: Int): Boolean {
        var s: Socket? = null
        return try {
            s = Socket()
            XrayCoreBridge.protectJavaSocket(s)
            s.connect(InetSocketAddress(host, port), 200)
            true
        } catch (_: Exception) {
            false
        } finally {
            try { s?.close() } catch (_: Exception) {}
        }
    }

    private fun openHttpConnection(
        url: URL,
        useProxy: Boolean,
        proxyType: Proxy.Type,
        proxyPort: Int,
        connectTimeoutMs: Int,
        readTimeoutMs: Int
    ): HttpURLConnection {
        val conn = if (useProxy) {
            val proxy = Proxy(proxyType, InetSocketAddress(PROXY_HOST, proxyPort))
            url.openConnection(proxy) as HttpURLConnection
        } else {
            url.openConnection() as HttpURLConnection
        }
        conn.connectTimeout = connectTimeoutMs
        conn.readTimeout = readTimeoutMs
        conn.setRequestProperty("User-Agent", STANDARD_BROWSER_UA)
        return conn
    }
}
