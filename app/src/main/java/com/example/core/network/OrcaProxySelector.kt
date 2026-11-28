package com.example.core.network

import com.example.core.xray.XrayCoreBridge
import com.example.core.xray.XrayState
import com.example.service.xray.XrayServiceManager
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ProxySelector
import java.net.SocketAddress
import java.net.URI
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Routes OrcaNet's own cloud/Google/Firebase/Telegram HTTP & gRPC requests through Xray's local
 * inbound (`127.0.0.1:10809` HTTP, `127.0.0.1:10808` SOCKS5) whenever the VPN tunnel is active.
 *
 * Why this is essential:
 * [com.example.service.OrcaVpnService] must exclude OrcaNet's own package via
 * `addDisallowedApplication(packageName)` so Xray-core's native Go outbound sockets never loop back
 * into `tun0`. Without this selector, in-app Firebase Auth (`identitytoolkit.googleapis.com`),
 * Cloud Firestore (`firestore.googleapis.com`), App Check, Firebase AI, and Telegram calls would
 * bypass the VPN and fail with HTTP 403 / timeouts in restricted networks even while VPN is connected.
 *
 * Go sockets inside `libgojni.so` do NOT consult `java.net.ProxySelector`, so routing Java/OkHttp/gRPC
 * calls for cloud endpoints through `127.0.0.1:10809` has zero risk of routing loops.
 */
object OrcaProxySelector : ProxySelector() {

    private const val PROXY_HOST = "127.0.0.1"
    private const val HTTP_INBOUND_PORT = 10809
    private const val SOCKS_INBOUND_PORT = 10808

    private val installed = AtomicBoolean(false)
    @Volatile
    private var delegate: ProxySelector? = null

    private val tunneledHostSuffixes = listOf(
        "googleapis.com",
        "google.com",
        "gstatic.com",
        "googleusercontent.com",
        "googlemail.com",
        "firebaseio.com",
        "firebaseapp.com",
        "firebase.google.com",
        "web.app",
        "recaptcha.net",
        "gvt1.com",
        "gvt2.com",
        "1e100.net",
        "api.telegram.org"
    )

    fun install() {
        if (installed.compareAndSet(false, true)) {
            val current = getDefault()
            if (current !== this) {
                delegate = current
                setDefault(this)
            }
        }
    }

    internal fun shouldRouteHostThroughVpn(host: String?): Boolean {
        val clean = host?.trim()?.lowercase().orEmpty()
        if (clean.isEmpty()) return false
        if (clean == "localhost" || clean == "127.0.0.1" || clean == "::1" || clean == "0.0.0.0") {
            return false
        }
        return tunneledHostSuffixes.any { suffix ->
            clean == suffix || clean.endsWith(".$suffix")
        }
    }

    internal fun isLocalXrayTunnelReady(): Boolean {
        return XrayServiceManager.state.value == XrayState.CONNECTED && XrayCoreBridge.isRunning()
    }

    override fun select(uri: URI?): List<Proxy> {
        if (uri == null) return listOf(Proxy.NO_PROXY)
        val host = uri.host
        if (isLocalXrayTunnelReady() && shouldRouteHostThroughVpn(host)) {
            val scheme = uri.scheme?.lowercase().orEmpty()
            return if (scheme == "socket") {
                listOf(Proxy(Proxy.Type.SOCKS, InetSocketAddress(PROXY_HOST, SOCKS_INBOUND_PORT)))
            } else {
                listOf(Proxy(Proxy.Type.HTTP, InetSocketAddress(PROXY_HOST, HTTP_INBOUND_PORT)))
            }
        }
        return delegate?.select(uri) ?: listOf(Proxy.NO_PROXY)
    }

    override fun connectFailed(uri: URI?, sa: SocketAddress?, ioe: IOException?) {
        delegate?.connectFailed(uri, sa, ioe)
    }
}
