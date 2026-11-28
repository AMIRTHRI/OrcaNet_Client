package com.example

import com.example.core.network.PingManager
import com.example.model.Profile
import com.example.model.ProtocolType
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.ServerSocket

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PingManagerTest {

    @Test
    fun testTcpPing_successfulLocalServer() = runTest {
        // Spin up a temporary local socket server to simulate reachable node
        val server = ServerSocket(0)
        val port = server.localPort

        Thread {
            try {
                val client = server.accept()
                client.close()
            } catch (_: Exception) {}
        }.start()

        val ping = PingManager.testTcpPing("127.0.0.1", port, timeoutMs = 1500)
        server.close()

        assertTrue("Ping should be positive for active server, got: $ping", ping > 0)
    }

    @Test
    fun testTcpPing_unreachableServer_returnsMinusOne() = runTest {
        // Reserved unassigned port / non-routable address
        val ping = PingManager.testTcpPing("192.0.2.1", 54321, timeoutMs = 300)
        assertEquals(-1L, ping)
    }

    @Test
    fun testConcurrentBatchTesting() = runTest {
        val server1 = ServerSocket(0)
        val server2 = ServerSocket(0)

        Thread {
            try {
                server1.accept()?.close()
            } catch (_: Exception) {}
        }.start()

        Thread {
            try {
                server2.accept()?.close()
            } catch (_: Exception) {}
        }.start()

        val p1 = Profile(
            id = "node_p1",
            name = "Local 1",
            serverAddress = "127.0.0.1",
            serverPort = server1.localPort,
            protocol = ProtocolType.VLESS,
            uuid = "1234-uuid"
        )
        val p2 = Profile(
            id = "node_p2",
            name = "Local 2",
            serverAddress = "127.0.0.1",
            serverPort = server2.localPort,
            protocol = ProtocolType.VLESS,
            uuid = "5678-uuid"
        )

        val testedMap = java.util.concurrent.ConcurrentHashMap<String, Int>()
        PingManager.testAllProfilesConcurrently(listOf(p1, p2), maxConcurrency = 4) { id, ping, _ ->
            testedMap[id] = ping
        }

        server1.close()
        server2.close()

        assertEquals(2, testedMap.size)
        assertTrue((testedMap["node_p1"] ?: -1) > 0)
        assertTrue((testedMap["node_p2"] ?: -1) > 0)
    }

    @Test
    fun testProfile_udpProtocolDoesNotShortCircuitOnTcpFailure() = runTest {
        val server = ServerSocket(0)
        val port = server.localPort
        Thread {
            try {
                server.accept()?.close()
            } catch (_: Exception) {}
        }.start()

        val hy2Profile = Profile(
            id = "hy2_udp",
            name = "Local Hy2",
            serverAddress = "127.0.0.1",
            serverPort = port,
            protocol = ProtocolType.HYSTERIA2,
            password = "pass"
        )
        // In non-native JVM test mode, measureOutboundDelay uses protected TCP connect to verify
        // that testProfile reached XrayServiceManager.measureNodeLatency cleanly without aborting
        val (ping, realDelay) = PingManager.testProfile(hy2Profile, timeoutMs = 1500)
        server.close()

        assertTrue("UDP Hysteria2 profile should reach outbound delay probe", realDelay > 0)
        assertEquals(realDelay, ping)
    }
}
