package com.example

import com.example.data.parser.SubscriptionUserInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SubscriptionUserInfoParserTest {

    @Test
    fun parseStandardHeader() {
        val header = "upload=1073741824; download=10737418240; total=107374182400; expire=1700000000"
        val info = SubscriptionUserInfo.parse(header)

        assertEquals(1073741824L, info.uploadBytes) // 1 GB
        assertEquals(10737418240L, info.downloadBytes) // 10 GB
        assertEquals(107374182400L, info.totalBytes) // 100 GB
        assertEquals(1700000000L, info.expireTimestamp)
        assertEquals(11811160064L, info.usedBytes) // 11 GB
        assertEquals(11.0f, info.usagePercentage, 0.1f)
    }

    @Test
    fun parseHeaderWithSpacesAndMixedSeparators() {
        val header = " upload = 500 , download = 1500 ; total = 4000 ; expire = 2000000000 "
        val info = SubscriptionUserInfo.parse(header)

        assertEquals(500L, info.uploadBytes)
        assertEquals(1500L, info.downloadBytes)
        assertEquals(4000L, info.totalBytes)
        assertEquals(2000000000L, info.expireTimestamp)
        assertEquals(2000L, info.usedBytes)
        assertEquals(50.0f, info.usagePercentage, 0.01f)
    }

    @Test
    fun parseEmptyOrNullHeader() {
        val infoNull = SubscriptionUserInfo.parse(null)
        assertEquals(0L, infoNull.totalBytes)
        assertEquals("0 B", infoNull.formattedUsed())
        assertEquals("∞", infoNull.formattedTotal())

        val infoEmpty = SubscriptionUserInfo.parse("")
        assertEquals(0L, infoEmpty.totalBytes)
    }

    @Test
    fun formatBytesCalculations() {
        assertEquals("0 B", SubscriptionUserInfo.formatBytes(0))
        assertEquals("1.00 KB", SubscriptionUserInfo.formatBytes(1024))
        assertEquals("1.50 MB", SubscriptionUserInfo.formatBytes(1024 * 1024 + 512 * 1024))
        assertEquals("10.00 GB", SubscriptionUserInfo.formatBytes(10L * 1024 * 1024 * 1024))
    }
}
