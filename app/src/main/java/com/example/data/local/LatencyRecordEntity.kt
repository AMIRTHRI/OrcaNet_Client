package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.model.LatencyRecord

@Entity(
    tableName = "latency_records",
    indices = [
        Index("profileId"),
        Index("timestamp")
    ]
)
data class LatencyRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val profileId: String,
    val timestamp: Long = System.currentTimeMillis(),
    val tcpPingMs: Int,
    val realDelayMs: Int
) {
    fun toDomain(): LatencyRecord = LatencyRecord(
        id = id,
        profileId = profileId,
        timestamp = timestamp,
        tcpPingMs = tcpPingMs,
        realDelayMs = realDelayMs
    )

    companion object {
        fun fromDomain(record: LatencyRecord): LatencyRecordEntity = LatencyRecordEntity(
            id = record.id,
            profileId = record.profileId,
            timestamp = record.timestamp,
            tcpPingMs = record.tcpPingMs,
            realDelayMs = record.realDelayMs
        )
    }
}
