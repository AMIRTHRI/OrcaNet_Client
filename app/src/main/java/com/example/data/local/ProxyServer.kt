package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "proxy_servers",
    indices = [
        Index("isActive"),
        Index("protocol")
    ]
)
data class ProxyServer(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val name: String,
    val host: String,
    val port: Int,
    val protocol: String = "HTTP",
    val authEnabled: Boolean = false,
    val username: String = "",
    val password: String = "",
    val isActive: Boolean = false,
    val latencyMs: Int = -1,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)
