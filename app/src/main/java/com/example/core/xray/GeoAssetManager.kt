package com.example.core.xray

import android.content.Context
import android.os.Build
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import java.util.concurrent.TimeUnit

data class GeoAssetFileStatus(
    val fileName: String,
    val fileSize: Long,
    val exists: Boolean,
    val lastModifiedMs: Long,
    val isHealthy: Boolean
)

enum class GeoMirrorSource(val title: String, val baseUrl: String) {
    BUNDLED("Bundled Offline Assets", "bundled"),
    IRAN_RULES("Iran Domain & IP Rules (Chocolate4U)", "https://github.com/chocolate4u/Iran-v2ray-rules/releases/latest/download/"),
    GLOBAL_RULES("Global Geo Data (Loyalsoldier)", "https://github.com/Loyalsoldier/v2ray-rules-dat/releases/latest/download/"),
    CUSTOM("Custom Endpoint", "")
}

data class GeoUpdateResult(
    val isSuccess: Boolean,
    val message: String,
    val updatedFiles: List<String>
)

object GeoAssetManager {

    private const val TAG = "GeoAssetManager"
    private const val ASSET_DIR_NAME = "xray_assets"
    private val TARGET_FILES = listOf("geoip.dat", "geosite.dat", "geoip-only-cn-private.dat")

    private const val CHOC_GITHUB = "https://github.com/chocolate4u/Iran-v2ray-rules/releases/latest/download/"
    private const val CHOC_CDN = "https://cdn.jsdelivr.net/gh/chocolate4u/Iran-v2ray-rules@release/"
    private const val LOYAL_GITHUB = "https://github.com/Loyalsoldier/v2ray-rules-dat/releases/latest/download/"
    private const val LOYAL_CDN = "https://cdn.jsdelivr.net/gh/Loyalsoldier/v2ray-rules-dat@release/"

    fun getAssetDirectory(context: Context): File {
        val dir = File(context.applicationContext.filesDir, ASSET_DIR_NAME)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun getAssetFileStatuses(context: Context): List<GeoAssetFileStatus> {
        val dir = getAssetDirectory(context)
        return TARGET_FILES.map { fileName ->
            val file = File(dir, fileName)
            val exists = file.exists() && file.length() > 0L
            val size = if (exists) file.length() else 0L
            val lastMod = if (exists) file.lastModified() else 0L
            val isHealthy = exists && size > 50_000L
            GeoAssetFileStatus(
                fileName = fileName,
                fileSize = size,
                exists = exists,
                lastModifiedMs = lastMod,
                isHealthy = isHealthy
            )
        }
    }

    internal fun resolveMirrorUrls(
        source: GeoMirrorSource,
        customGeoIpUrl: String = "",
        customGeoSiteUrl: String = ""
    ): Map<String, List<String>> {
        return when (source) {
            GeoMirrorSource.IRAN_RULES -> mapOf(
                "geoip.dat" to listOf("${CHOC_GITHUB}geoip.dat", "${CHOC_CDN}geoip.dat"),
                "geosite.dat" to listOf("${CHOC_GITHUB}geosite.dat", "${CHOC_CDN}geosite.dat")
            )
            GeoMirrorSource.GLOBAL_RULES -> mapOf(
                "geoip.dat" to listOf("${LOYAL_GITHUB}geoip.dat", "${LOYAL_CDN}geoip.dat"),
                "geosite.dat" to listOf("${LOYAL_GITHUB}geosite.dat", "${LOYAL_CDN}geosite.dat"),
                "geoip-only-cn-private.dat" to listOf(
                    "${LOYAL_GITHUB}geoip-only-cn-private.dat",
                    "${LOYAL_CDN}geoip-only-cn-private.dat"
                )
            )
            GeoMirrorSource.CUSTOM -> linkedMapOf<String, List<String>>().apply {
                val ip = customGeoIpUrl.trim()
                val site = customGeoSiteUrl.trim()
                if (ip.isNotEmpty()) put("geoip.dat", listOf(ip))
                if (site.isNotEmpty()) put("geosite.dat", listOf(site))
            }
            GeoMirrorSource.BUNDLED -> emptyMap()
        }
    }

    suspend fun restoreBundledAssets(context: Context): GeoUpdateResult = withContext(Dispatchers.IO) {
        try {
            val assetDir = getAssetDirectory(context)
            val restored = mutableListOf<String>()
            for (fileName in TARGET_FILES) {
                val outFile = File(assetDir, fileName)
                val markerFile = File(assetDir, "$fileName.verified")
                try {
                    context.assets.open(fileName).use { input ->
                        outFile.outputStream().use { output ->
                            input.copyTo(output)
                            output.flush()
                        }
                    }
                    if (outFile.exists() && outFile.length() > 0L) {
                        markerFile.writeText(outFile.length().toString())
                        restored.add(fileName)
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Failed to restore bundled asset $fileName: ${e.message}")
                }
            }
            XrayCoreBridge.initEnvironment(context)
            GeoUpdateResult(
                isSuccess = restored.isNotEmpty(),
                message = "Successfully restored ${restored.size} bundled Geo assets",
                updatedFiles = restored
            )
        } catch (e: Exception) {
            GeoUpdateResult(
                isSuccess = false,
                message = e.localizedMessage ?: "Failed to restore bundled assets",
                updatedFiles = emptyList()
            )
        }
    }

    suspend fun updateGeoAssets(
        context: Context,
        source: GeoMirrorSource,
        customGeoIpUrl: String = "",
        customGeoSiteUrl: String = ""
    ): GeoUpdateResult = withContext(Dispatchers.IO) {
        if (source == GeoMirrorSource.BUNDLED) {
            return@withContext restoreBundledAssets(context)
        }

        val urlsByFile = resolveMirrorUrls(source, customGeoIpUrl, customGeoSiteUrl)
        if (urlsByFile.isEmpty()) {
            return@withContext GeoUpdateResult(false, "No valid download URLs specified", emptyList())
        }

        val assetDir = getAssetDirectory(context)
        val updated = mutableListOf<String>()
        val errors = mutableListOf<String>()

        val proxyClient = if (isLocalPortListening("127.0.0.1", 10809)) {
            buildHttpClient(Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", 10809)))
        } else {
            null
        }
        val directClient = buildHttpClient(null)
        val clientsToTry = listOfNotNull(proxyClient, directClient)

        for ((fileName, candidateUrls) in urlsByFile) {
            val tmpFile = File(assetDir, "$fileName.tmp")
            val targetFile = File(assetDir, fileName)
            var fileSuccess = false
            var lastErr = "Download error"

            urlLoop@ for (urlStr in candidateUrls) {
                for (client in clientsToTry) {
                    try {
                        val request = Request.Builder()
                            .url(urlStr)
                            .header("User-Agent", "OrcaNet-GeoUpdater/2.0")
                            .build()
                        client.newCall(request).execute().use { response ->
                            if (!response.isSuccessful) {
                                lastErr = "HTTP ${response.code}"
                                return@use
                            }
                            val body = response.body ?: run {
                                lastErr = "Empty response body"
                                return@use
                            }
                            body.byteStream().use { input ->
                                tmpFile.outputStream().use { output ->
                                    input.copyTo(output)
                                    output.flush()
                                }
                            }
                            if (tmpFile.exists() && tmpFile.length() > 20_000L) {
                                val headerBytes = ByteArray(96)
                                val readLen = tmpFile.inputStream().use { it.read(headerBytes) }.coerceAtLeast(0)
                                val headerStr = String(headerBytes, 0, readLen, Charsets.UTF_8).lowercase()
                                if (!headerStr.contains("<!doctype") && !headerStr.contains("<html")) {
                                    if (targetFile.exists()) targetFile.delete()
                                    if (tmpFile.renameTo(targetFile) || runCatching {
                                            tmpFile.copyTo(targetFile, overwrite = true)
                                            tmpFile.delete()
                                            true
                                        }.getOrDefault(false)
                                    ) {
                                        File(assetDir, "$fileName.verified").writeText(targetFile.length().toString())
                                        updated.add(fileName)
                                        fileSuccess = true
                                    }
                                } else {
                                    lastErr = "Received HTML instead of Geo .dat binary"
                                }
                            } else {
                                lastErr = "File too small (${tmpFile.length()} B)"
                            }
                        }
                        if (fileSuccess) break@urlLoop
                    } catch (e: Exception) {
                        lastErr = e.localizedMessage ?: "Network error"
                    } finally {
                        if (!fileSuccess && tmpFile.exists()) {
                            runCatching { tmpFile.delete() }
                        }
                    }
                }
            }

            if (!fileSuccess) {
                errors.add("$fileName: $lastErr")
            }
        }

        XrayCoreBridge.initEnvironment(context)

        val isOk = updated.isNotEmpty()
        val msg = if (isOk) {
            if (errors.isEmpty()) {
                "Successfully updated ${updated.joinToString(", ")}"
            } else {
                "Updated ${updated.joinToString(", ")} (skipped: ${errors.joinToString("; ")})"
            }
        } else {
            "Failed to update Geo assets: ${errors.joinToString(" | ")}"
        }
        GeoUpdateResult(isOk, msg, updated)
    }

    private fun buildHttpClient(proxy: Proxy?): OkHttpClient {
        return OkHttpClient.Builder()
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .apply {
                if (proxy != null) {
                    proxy(proxy)
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    val net = XrayCoreBridge.getUnderlyingNetwork()
                    if (net != null) {
                        socketFactory(net.socketFactory)
                    }
                }
            }
            .build()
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
}
