package com.example.data.repository

import com.example.data.local.OrcaDatabase
import com.example.data.local.ProxyServer
import com.example.data.local.ProxyServerDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.net.InetSocketAddress
import java.net.Socket

class ProxyServerRepository(private val database: OrcaDatabase) {

    private val dao: ProxyServerDao = database.proxyServerDao()

    val allProxyServers: Flow<List<ProxyServer>> = dao.getAllProxyServers()

    val activeProxyServer: Flow<ProxyServer?> = dao.getActiveProxyServerFlow()

    suspend fun getProxyServerById(id: Long): ProxyServer? = dao.getProxyServerById(id)

    suspend fun saveProxyServer(proxyServer: ProxyServer): Long {
        val serverToSave = if (proxyServer.updatedAt <= 0L) {
            proxyServer.copy(updatedAt = System.currentTimeMillis())
        } else {
            proxyServer
        }
        val id = dao.insertProxyServer(serverToSave)
        if (serverToSave.isActive) {
            val assignedId = if (serverToSave.id != 0L) serverToSave.id else id
            dao.setActiveProxyServer(assignedId)
        }
        return id
    }

    suspend fun insertProxyServers(servers: List<ProxyServer>) {
        dao.insertProxyServers(servers)
    }

    suspend fun updateProxyServer(proxyServer: ProxyServer) {
        val updated = proxyServer.copy(updatedAt = System.currentTimeMillis())
        dao.updateProxyServer(updated)
        if (updated.isActive) {
            dao.setActiveProxyServer(updated.id)
        }
    }

    suspend fun deleteProxyServer(proxyServer: ProxyServer) {
        dao.deleteProxyServer(proxyServer)
    }

    suspend fun deleteProxyServerById(id: Long) {
        dao.deleteProxyServerById(id)
    }

    suspend fun setActiveProxyServer(id: Long) {
        dao.setActiveProxyServer(id)
    }

    suspend fun clearActiveProxyServer() {
        dao.clearActiveProxyServer()
    }

    suspend fun updateLatency(id: Long, latencyMs: Int) {
        dao.updateLatency(id, latencyMs)
    }

    suspend fun testConnection(server: ProxyServer): Int = withContext(Dispatchers.IO) {
        val startTime = System.currentTimeMillis()
        try {
            Socket().use { socket ->
                val socketAddress = InetSocketAddress(server.host, server.port)
                socket.connect(socketAddress, 3500)
                val duration = (System.currentTimeMillis() - startTime).toInt()
                val latency = if (duration <= 0) 1 else duration
                dao.updateLatency(server.id, latency)
                latency
            }
        } catch (_: Exception) {
            dao.updateLatency(server.id, -1)
            -1
        }
    }
}
