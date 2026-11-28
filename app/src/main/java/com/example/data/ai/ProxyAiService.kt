package com.example.data.ai

import android.util.Log
import com.example.data.local.ProxyServer
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withTimeout

private const val TAG = "ProxyAiService"

class ProxyAiService {

    private val model by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.8-flash"
        )
    }

    /**
     * Streams an intelligent AI security, performance, and leak-risk audit for a proxy server configuration.
     */
    fun auditProxyServerStream(server: ProxyServer): Flow<String> = flow {
        val authStatus = if (server.authEnabled) {
            "Enabled (Username: '${server.username.ifEmpty { "anonymous" }}')"
        } else {
            "None / Open (No authentication required)"
        }

        val prompt = """
            You are a senior network security engineer and proxy infrastructure specialist.
            Perform a concise, professional security and performance diagnostic audit for the following proxy server profile:
            
            - Profile Name: ${server.name}
            - Protocol: ${server.protocol}
            - Host/IP: ${server.host}
            - Port: ${server.port}
            - Authentication: $authStatus
            - Observed Latency: ${if (server.latencyMs > 0) "${server.latencyMs} ms" else "Untested / Timeout"}
            - User Notes: ${server.notes.ifEmpty { "None" }}
            
            Structure your audit clearly with the following sections (use markdown headers and bullet points):
            1. 🛡️ Security & Encryption Posture (Assessment of ${server.protocol} protocol security, credential encryption, and eavesdropping risk)
            2. 🔍 Network & Port Analysis (Evaluate port ${server.port} - whether it is standard, likely blocked or throttled by ISPs or corporate firewalls)
            3. ⚡ Latency & Routing Performance (Analysis of connection latency and throughput tips)
            4. ⚠️ Privacy & Leak Risks (DNS leak potential, WebRTC exposure risks, header leakage)
            5. 💡 Recommended Optimizations (Actionable recommendations for the user)
            
            Keep the tone clear, actionable, technical yet accessible, without fluff.
        """.trimIndent()

        val accumulated = StringBuilder()
        try {
            withTimeout(60_000L) {
                model.generateContentStream(prompt).collect { chunk ->
                    val text = chunk.text.orEmpty()
                    accumulated.append(text)
                    emit(accumulated.toString())
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI Audit stream failed", e)
            val errorMsg = e.localizedMessage ?: "AI Audit failed to complete."
            emit("Error generating diagnostic audit: $errorMsg")
        }
    }.flowOn(Dispatchers.IO)

    /**
     * Streams troubleshooting advice for connection failures, high latency, or handshake issues.
     */
    fun troubleshootStream(server: ProxyServer, symptom: String): Flow<String> = flow {
        val prompt = """
            You are an expert network troubleshooter. A user is experiencing connection issues with their proxy server:
            
            - Proxy: ${server.name} (${server.protocol}://${server.host}:${server.port})
            - Auth Enabled: ${server.authEnabled}
            - Last Latency: ${if (server.latencyMs > 0) "${server.latencyMs} ms" else "Failed/Timeout"}
            - Reported Symptom / Error: $symptom
            
            Provide a diagnostic walkthrough with 3-4 concrete troubleshooting steps:
            1. Likely Root Causes (DNS resolution, port blocking, TLS handshake, firewall filtering, authentication)
            2. Quick Verifications (Commands or checks the user can do)
            3. Recommended Settings adjustments (Alternative ports, protocol switch, fallback routes)
            
            Keep the response concise, practical, and formatted cleanly.
        """.trimIndent()

        val accumulated = StringBuilder()
        try {
            withTimeout(60_000L) {
                model.generateContentStream(prompt).collect { chunk ->
                    accumulated.append(chunk.text.orEmpty())
                    emit(accumulated.toString())
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI Troubleshoot stream failed", e)
            emit("Error troubleshooting proxy: ${e.localizedMessage ?: "Unknown error"}")
        }
    }.flowOn(Dispatchers.IO)
}
