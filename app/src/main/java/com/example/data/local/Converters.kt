package com.example.data.local

import androidx.room.TypeConverter
import com.example.model.ProtocolType
import com.example.model.SecurityType
import com.example.model.TransportType

class Converters {
    @TypeConverter
    fun fromProtocolType(value: ProtocolType): String = value.name

    @TypeConverter
    fun toProtocolType(value: String): ProtocolType = try {
        ProtocolType.valueOf(value)
    } catch (_: Exception) {
        ProtocolType.VLESS
    }

    @TypeConverter
    fun fromTransportType(value: TransportType): String = value.name

    @TypeConverter
    fun toTransportType(value: String): TransportType = try {
        TransportType.valueOf(value)
    } catch (_: Exception) {
        TransportType.TCP
    }

    @TypeConverter
    fun fromSecurityType(value: SecurityType): String = value.name

    @TypeConverter
    fun toSecurityType(value: String): SecurityType = try {
        SecurityType.valueOf(value)
    } catch (_: Exception) {
        SecurityType.NONE
    }

    @TypeConverter
    fun fromStringList(list: List<String>): String = list.joinToString(",")

    @TypeConverter
    fun toStringList(data: String): List<String> = if (data.isEmpty()) emptyList() else data.split(",")

    @TypeConverter
    fun fromIntList(list: List<Int>): String = list.joinToString(",")

    @TypeConverter
    fun toIntList(data: String): List<Int> = if (data.isEmpty()) emptyList() else data.split(",").mapNotNull { it.trim().toIntOrNull() }

    @TypeConverter
    fun fromStringMap(map: Map<String, String>): String =
        map.entries.joinToString(";") { "${it.key}=${it.value}" }

    @TypeConverter
    fun toStringMap(data: String): Map<String, String> {
        if (data.isEmpty()) return emptyMap()
        return data.split(";").mapNotNull {
            val parts = it.split("=", limit = 2)
            if (parts.size == 2) parts[0] to parts[1] else null
        }.toMap()
    }
}
