package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ProxyServerDao {
    @Query("SELECT * FROM proxy_servers ORDER BY isActive DESC, updatedAt DESC")
    fun getAllProxyServers(): Flow<List<ProxyServer>>

    @Query("SELECT * FROM proxy_servers WHERE id = :id LIMIT 1")
    suspend fun getProxyServerById(id: Long): ProxyServer?

    @Query("SELECT * FROM proxy_servers WHERE isActive = 1 LIMIT 1")
    fun getActiveProxyServerFlow(): Flow<ProxyServer?>

    @Query("SELECT * FROM proxy_servers WHERE isActive = 1 LIMIT 1")
    suspend fun getActiveProxyServer(): ProxyServer?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProxyServer(proxy: ProxyServer): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertProxyServers(proxies: List<ProxyServer>)

    @Update
    suspend fun updateProxyServer(proxy: ProxyServer)

    @Delete
    suspend fun deleteProxyServer(proxy: ProxyServer)

    @Query("DELETE FROM proxy_servers WHERE id = :id")
    suspend fun deleteProxyServerById(id: Long)

    @Query("UPDATE proxy_servers SET isActive = CASE WHEN id = :activeId THEN 1 ELSE 0 END")
    suspend fun setActiveProxyServer(activeId: Long)

    @Query("UPDATE proxy_servers SET isActive = 0")
    suspend fun clearActiveProxyServer()

    @Query("UPDATE proxy_servers SET latencyMs = :latencyMs, updatedAt = :timestamp WHERE id = :id")
    suspend fun updateLatency(id: Long, latencyMs: Int, timestamp: Long = System.currentTimeMillis())

    @Query("DELETE FROM proxy_servers")
    suspend fun clearAll()
}
