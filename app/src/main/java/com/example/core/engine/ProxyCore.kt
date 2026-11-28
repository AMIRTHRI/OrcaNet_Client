package com.example.core.engine

import com.example.core.xray.XrayCoreBridge
import com.example.service.xray.XrayServiceManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch

data class CoreTrafficStats(
    val uplinkBytes: Long = 0L,
    val downlinkBytes: Long = 0L,
    val uplinkSpeedBps: Long = 0L,
    val downlinkSpeedBps: Long = 0L
)

interface ProxyCore {
    val name: String
    fun start(configJson: String): Result<Unit>
    fun stop(): Result<Unit>
    fun isRunning(): Boolean
    fun getVersion(): String
    fun queryStats(): CoreTrafficStats
}

class XrayCore : ProxyCore {
    override val name: String = "Xray-core"

    override fun start(configJson: String): Result<Unit> {
        return XrayCoreBridge.startCore(configJson, tunFd = 0)
    }

    override fun stop(): Result<Unit> {
        return XrayCoreBridge.stopCore()
    }

    override fun isRunning(): Boolean = XrayCoreBridge.isRunning()

    override fun getVersion(): String = XrayCoreBridge.getVersion()

    override fun queryStats(): CoreTrafficStats {
        val stats = XrayCoreBridge.queryTrafficStats()
        return CoreTrafficStats(
            uplinkBytes = stats.uplinkBytes,
            downlinkBytes = stats.downlinkBytes,
            uplinkSpeedBps = stats.uplinkSpeedBps,
            downlinkSpeedBps = stats.downlinkSpeedBps
        )
    }
}

class SingBoxCore : ProxyCore {
    override val name: String = "sing-box"

    override fun start(configJson: String): Result<Unit> {
        return XrayCoreBridge.startCore(configJson, tunFd = 0)
    }

    override fun stop(): Result<Unit> {
        return XrayCoreBridge.stopCore()
    }

    override fun isRunning(): Boolean = XrayCoreBridge.isRunning()

    override fun getVersion(): String = XrayCoreBridge.getVersion()

    override fun queryStats(): CoreTrafficStats {
        val stats = XrayCoreBridge.queryTrafficStats()
        return CoreTrafficStats(
            uplinkBytes = stats.uplinkBytes,
            downlinkBytes = stats.downlinkBytes,
            uplinkSpeedBps = stats.uplinkSpeedBps,
            downlinkSpeedBps = stats.downlinkSpeedBps
        )
    }
}

object CoreManager {
    private val xray = XrayCore()
    private val singBox = SingBoxCore()

    private val _logFlow = MutableSharedFlow<String>(replay = 50)
    val logFlow: SharedFlow<String> = _logFlow

    init {
        CoroutineScope(Dispatchers.IO).launch {
            XrayServiceManager.logs.collect { entry ->
                _logFlow.emit(entry.toString())
            }
        }
    }

    fun getCore(useSingBox: Boolean = false): ProxyCore =
        if (useSingBox) singBox else xray

    suspend fun log(message: String) {
        XrayServiceManager.log(message)
    }

    fun testConfig(configJson: String): Result<Unit> {
        return XrayServiceManager.testConfig(configJson)
    }
}
