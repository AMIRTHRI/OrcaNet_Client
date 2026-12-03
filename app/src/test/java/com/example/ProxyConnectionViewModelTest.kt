package com.example

import com.example.model.Profile
import com.example.model.ProtocolType
import com.example.service.VpnController
import com.example.ui.components.ConnectionStatus
import com.example.ui.viewmodel.ProxyConnectionUiState
import com.example.ui.viewmodel.ProxyConnectionViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ProxyConnectionViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var viewModelStore: ViewModelStore

    private fun newViewModel(): ProxyConnectionViewModel {
        val factory = object : ViewModelProvider.Factory {
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                if (!modelClass.isAssignableFrom(ProxyConnectionViewModel::class.java)) {
                    throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
                }
                @Suppress("UNCHECKED_CAST")
                return ProxyConnectionViewModel(ioDispatcher = testDispatcher) as T
            }
        }
        return ViewModelProvider(viewModelStore, factory)[ProxyConnectionViewModel::class.java]
    }

    @Before
    fun setup() {
        viewModelStore = ViewModelStore()
        Dispatchers.setMain(testDispatcher)
        // VpnController is a process-wide singleton; reset its status before each test
        // so a late Robolectric service callback cannot start the periodic monitor.
        VpnController.updateStatus(ConnectionStatus.Disconnected)
        VpnController.updateError(null)
    }

    @After
    fun tearDown() {
        // Cancel ViewModel scopes and periodic jobs before the next Robolectric test.
        viewModelStore.clear()
        VpnController.updateStatus(ConnectionStatus.Disconnected)
        VpnController.updateError(null)
        Dispatchers.resetMain()
    }

    @Test
    fun testInitialUiState() {
        val viewModel = newViewModel()
        val state = viewModel.uiState.value

        assertFalse(state.isConnected)
        assertFalse(state.isConnecting)
        assertEquals(ConnectionStatus.Disconnected, state.connectionStatus)
        assertNull(state.latencyMs)
        assertFalse(state.isTestingLatency)
        assertEquals("--", state.formattedLatency)
    }

    @Test
    fun testFormattedLatencyCases() {
        val defaultState = ProxyConnectionUiState()
        assertEquals("--", defaultState.formattedLatency)

        val testingState = ProxyConnectionUiState(isTestingLatency = true)
        assertEquals("…", testingState.formattedLatency)

        val measuredState = ProxyConnectionUiState(latencyMs = 38L)
        assertEquals("38 ms", measuredState.formattedLatency)

        val failedState = ProxyConnectionUiState(latencyMs = -1L)
        assertEquals("--", failedState.formattedLatency)
    }

    @Test
    fun testConnectAndDisconnect() = runTest {
        val context = RuntimeEnvironment.getApplication()
        val viewModel = newViewModel()
        // Avoid advancing an endless periodic monitor in this deterministic unit test.
        viewModel.setPeriodicLatencyCheckEnabled(false)

        val sampleProfile = Profile(
            id = "node_vm_1",
            name = "Tokyo Express",
            serverAddress = "127.0.0.1",
            serverPort = 443,
            protocol = ProtocolType.VLESS,
            uuid = "1234-5678-90ab-cdef"
        )

        // Connect
        viewModel.connect(context, sampleProfile)
        advanceUntilIdle()

        assertEquals("Tokyo Express", VpnController.activeServerName.value)
        assertEquals(sampleProfile, VpnController.activeProfile.value)

        // Disconnect
        viewModel.disconnect(context)
        advanceUntilIdle()

        assertEquals(ConnectionStatus.Disconnected, VpnController.status.value)
        assertNull(viewModel.latencyMs.value)
    }

    @Test
    fun testMeasureLatencyFlow() = runTest(testDispatcher) {
        val server = java.net.ServerSocket(0)
        val port = server.localPort
        Thread {
            try {
                server.accept()?.close()
            } catch (_: Exception) {}
        }.start()

        val viewModel = newViewModel()

        val targetProfile = Profile(
            id = "node_test_lat",
            name = "Frankfurt Edge",
            serverAddress = "127.0.0.1",
            serverPort = port,
            protocol = ProtocolType.VLESS,
            uuid = "abcdef-1234-5678"
        )

        viewModel.measureLatency(targetProfile)
        testScheduler.advanceUntilIdle()

        server.close()

        // Latency test completes and updates latencyMs flow
        assertFalse(viewModel.isTestingLatency.value)
        assertNotNull(viewModel.latencyMs.value)
    }

    @Test
    fun testTogglePeriodicLatencyMonitoring() {
        val viewModel = newViewModel()

        assertTrue(viewModel.isPeriodicLatencyCheckEnabled.value)
        viewModel.setPeriodicLatencyCheckEnabled(false)
        assertFalse(viewModel.isPeriodicLatencyCheckEnabled.value)
        viewModel.setPeriodicLatencyCheckEnabled(true)
        assertTrue(viewModel.isPeriodicLatencyCheckEnabled.value)
    }

    @Test
    fun testAutoFailoverSettingsAndBackupProbing() = runTest(testDispatcher) {
        val backupServer = java.net.ServerSocket(0)
        val backupPort = backupServer.localPort
        Thread {
            try {
                backupServer.accept()?.close()
            } catch (_: Exception) {}
        }.start()

        val viewModel = newViewModel()
        assertTrue(viewModel.isAutoFailoverEnabled.value)
        assertEquals(100, viewModel.connectionHealthScore.value)

        viewModel.setAutoFailoverEnabled(false)
        assertFalse(viewModel.isAutoFailoverEnabled.value)
        viewModel.setAutoFailoverEnabled(true)
        viewModel.setFailoverThresholdMs(1800)

        val backupProfile = Profile(
            id = "backup_fast",
            name = "Backup Edge",
            serverAddress = "127.0.0.1",
            serverPort = backupPort,
            protocol = ProtocolType.VLESS,
            uuid = "1234-5678-90ab"
        )

        var switchedTo: Profile? = null
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }
        viewModel.updateCandidateProfiles(listOf(backupProfile))
        viewModel.registerFailoverCallback { next -> switchedTo = next }

        viewModel.forceFailoverNow()
        testScheduler.advanceUntilIdle()
        backupServer.close()

        assertNotNull(switchedTo)
        assertEquals("backup_fast", switchedTo?.id)
        assertEquals(1, viewModel.uiState.value.failoverCount)
        assertEquals("Backup Edge", viewModel.uiState.value.lastFailoverServer)
        collectJob.cancel()
    }

    @Test
    fun testVpnControllerErrorPropagationAndClearError() = runTest(testDispatcher) {
        val viewModel = newViewModel()
        val collectJob = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.uiState.collect {}
        }

        VpnController.updateError("REALITY public key (pbk) is missing")
        VpnController.updateStatus(ConnectionStatus.Error)
        testScheduler.advanceUntilIdle()

        assertEquals(ConnectionStatus.Error, viewModel.uiState.value.connectionStatus)
        assertEquals("REALITY public key (pbk) is missing", viewModel.uiState.value.errorMessage)

        viewModel.clearError()
        testScheduler.advanceUntilIdle()

        assertEquals(ConnectionStatus.Disconnected, viewModel.uiState.value.connectionStatus)
        assertEquals(null, viewModel.uiState.value.errorMessage)
        collectJob.cancel()
    }

    @Test
    fun testAutoFailoverThresholdAndCooldownGuard() = runTest(testDispatcher) {
        val viewModel = newViewModel()
        viewModel.setPeriodicLatencyCheckEnabled(false)
        val active = Profile(
            id = "active_1",
            name = "Active",
            serverAddress = "127.0.0.1",
            serverPort = 1,
            protocol = ProtocolType.VLESS,
            uuid = "u1"
        )
        val backup = Profile(
            id = "backup_1",
            name = "Backup",
            serverAddress = "127.0.0.1",
            serverPort = 2,
            protocol = ProtocolType.VLESS,
            uuid = "u2"
        )
        viewModel.updateCandidateProfiles(listOf(active, backup))
        val context = RuntimeEnvironment.getApplication()
        VpnController.startVpn(context, active)
        VpnController.updateStatus(ConnectionStatus.Connected)
        testScheduler.advanceUntilIdle()

        // 2 consecutive failures must NOT trigger auto-failover (threshold is 3)
        repeat(2) {
            viewModel.measureLatency(active, timeoutMs = 200)
            testScheduler.advanceUntilIdle()
        }
        assertEquals(0, viewModel.uiState.value.failoverCount)

        // 3rd failure happens -> cooldown blocks an immediate repeat scan within 60s
        viewModel.measureLatency(active, timeoutMs = 200)
        testScheduler.advanceUntilIdle()
        // Immediate repeat call within 60s window must be suppressed by cooldown
        viewModel.maybeTriggerAutoFailover(nowMs = System.currentTimeMillis() + 5_000L)
        testScheduler.advanceUntilIdle()
        assertEquals(0, viewModel.uiState.value.failoverCount)

        // Reset status for clean isolation
        VpnController.stopVpn(context)
        VpnController.updateStatus(ConnectionStatus.Disconnected)
        testScheduler.advanceUntilIdle()
    }
}
