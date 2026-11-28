package com.example

import com.example.data.subscription.SubscriptionSyncManager
import com.example.model.Profile
import com.example.model.ProtocolType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SubscriptionSyncManagerTest {

    @Test
    fun computeNodeFingerprintDistinguishesDistinctNodes() {
        val p1 = Profile(
            id = "1",
            name = "US Node",
            serverAddress = "us.example.com",
            serverPort = 443,
            protocol = ProtocolType.VLESS,
            uuid = "uuid-1234"
        )
        val p2 = Profile(
            id = "2",
            name = "DE Node",
            serverAddress = "de.example.com",
            serverPort = 443,
            protocol = ProtocolType.VLESS,
            uuid = "uuid-1234"
        )
        val p3 = Profile(
            id = "3",
            name = "US Node Altered",
            serverAddress = "US.EXAMPLE.COM",
            serverPort = 443,
            protocol = ProtocolType.VLESS,
            uuid = "uuid-1234"
        )

        val fp1 = SubscriptionSyncManager.computeNodeFingerprint(p1)
        val fp2 = SubscriptionSyncManager.computeNodeFingerprint(p2)
        val fp3 = SubscriptionSyncManager.computeNodeFingerprint(p3)

        assertEquals(fp1, fp3)
        assertTrue(fp1 != fp2)
    }

    @Test
    fun filterProfilesMatchesRegex() {
        val list = listOf(
            Profile(id = "1", name = "🇩🇪 Germany HighSpeed", serverAddress = "de.server.net", serverPort = 443, protocol = ProtocolType.VLESS, countryCode = "DE"),
            Profile(id = "2", name = "🇺🇸 US Turbo", serverAddress = "us.server.net", serverPort = 443, protocol = ProtocolType.VLESS, countryCode = "US"),
            Profile(id = "3", name = "🇳🇱 Netherlands VIP", serverAddress = "nl.server.net", serverPort = 443, protocol = ProtocolType.VLESS, countryCode = "NL")
        )

        // Filter Germany and Netherlands only
        val filtered = SubscriptionSyncManager.applyFilters(list, "(Germany|Netherlands|NL|DE)")
        assertEquals(2, filtered.size)
        assertEquals("1", filtered[0].id)
        assertEquals("3", filtered[1].id)
    }
}
