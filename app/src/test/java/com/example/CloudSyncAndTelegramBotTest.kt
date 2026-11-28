package com.example

import androidx.room.Room
import com.example.data.local.OrcaDatabase
import com.example.data.panel.PanelAccountEntity
import com.example.data.panel.PanelApiClient
import com.example.data.panel.PanelType
import com.example.data.remote.CloudProfile
import com.example.data.remote.CloudSubscription
import com.example.data.telegram.TelegramAdminBotEngine
import com.example.data.telegram.TelegramBotManager
import com.example.data.telegram.TelegramUpdateMessage
import com.example.model.Profile
import com.example.model.ProtocolType
import com.example.model.Subscription
import com.example.ui.viewmodel.CloudSyncViewModel
import kotlinx.coroutines.runBlocking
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
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.ServerSocket
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicInteger

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CloudSyncAndTelegramBotTest {

    private lateinit var db: OrcaDatabase
    private lateinit var panelApiClient: PanelApiClient
    private lateinit var botEngine: TelegramAdminBotEngine

    @Before
    fun setup() {
        val context = RuntimeEnvironment.getApplication()
        db = Room.inMemoryDatabaseBuilder(context, OrcaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        panelApiClient = PanelApiClient()
        botEngine = TelegramAdminBotEngine(
            panelDao = db.panelAccountDao(),
            licenseDao = db.issuedLicenseDao(),
            panelApiClient = panelApiClient,
            cloudRepository = null
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    // --- Cloud Sync Deletion & Non-Resurrection Tests ---

    @Test
    fun `server-confirmed reconciliation deletes removed admin and grant servers without resurrecting`() {
        val adminAssigned = Profile(
            id = "adm_vip_1",
            name = "Admin VIP Germany",
            serverAddress = "de.example.test",
            serverPort = 443,
            protocol = ProtocolType.VLESS,
            uuid = "11111111-1111-1111-1111-111111111111"
        )
        val emailGranted = Profile(
            id = "grant_sub_item",
            name = "Granted Node",
            serverAddress = "nl.example.test",
            serverPort = 443,
            protocol = ProtocolType.TROJAN,
            password = "pass"
        )
        val personalUntracked = Profile(
            id = "local_custom_1",
            name = "Personal Custom Node",
            serverAddress = "us.example.test",
            serverPort = 443,
            protocol = ProtocolType.VMESS,
            uuid = "22222222-2222-2222-2222-222222222222"
        )
        val survivingCloud = Profile(
            id = "cloud_keep_1",
            name = "Kept Cloud Server",
            serverAddress = "fi.example.test",
            serverPort = 443,
            protocol = ProtocolType.VLESS,
            uuid = "33333333-3333-3333-3333-333333333333"
        )

        val plan = CloudSyncViewModel.computeProfileReconciliation(
            localProfiles = listOf(adminAssigned, emailGranted, personalUntracked, survivingCloud),
            remoteProfiles = listOf(
                CloudProfile(
                    id = survivingCloud.id,
                    name = survivingCloud.name,
                    serverAddress = survivingCloud.serverAddress,
                    serverPort = survivingCloud.serverPort.toLong()
                )
            ),
            knownProfileIds = setOf("cloud_keep_1", "adm_vip_1"),
            locallyDeletedProfileIds = emptySet(),
            deletedSubIds = emptySet(),
            isServerConfirmed = true
        )

        assertTrue(plan.idsToDeleteLocally.contains("adm_vip_1"))
        assertTrue(plan.idsToDeleteLocally.contains("grant_sub_item"))
        assertFalse(plan.idsToDeleteLocally.contains("local_custom_1"))
        assertFalse(plan.idsToDeleteLocally.contains("cloud_keep_1"))
        assertFalse(plan.updatedKnownIds.contains("adm_vip_1"))
        assertTrue(plan.updatedKnownIds.contains("cloud_keep_1"))
    }

    @Test
    fun `cached offline snapshot never deletes local profiles or subscriptions`() {
        val adminAssigned = Profile(
            id = "adm_node_offline",
            name = "Offline Node",
            serverAddress = "offline.example.test",
            serverPort = 443,
            protocol = ProtocolType.VLESS,
            uuid = "uuid-1"
        )
        val adminSub = Subscription(
            id = "adm_sub_1",
            name = "VIP Sub",
            url = "https://sub.example.test/vip"
        )

        val profilePlan = CloudSyncViewModel.computeProfileReconciliation(
            localProfiles = listOf(adminAssigned),
            remoteProfiles = emptyList(),
            knownProfileIds = setOf("adm_node_offline"),
            locallyDeletedProfileIds = emptySet(),
            deletedSubIds = emptySet(),
            isServerConfirmed = false
        )
        val subPlan = CloudSyncViewModel.computeSubscriptionReconciliation(
            localSubs = listOf(adminSub),
            remoteSubs = emptyList(),
            knownSubIds = setOf("adm_sub_1"),
            locallyDeletedSubIds = emptySet(),
            isServerConfirmed = false
        )

        assertTrue(profilePlan.idsToDeleteLocally.isEmpty())
        assertTrue(subPlan.idsToDeleteLocally.isEmpty())
    }

    @Test
    fun `deleting a subscription also removes its child profiles and prevents deleted items from re-inserting`() {
        val childNode = Profile(
            id = "sub_child_1",
            name = "Sub Child",
            serverAddress = "child.example.test",
            serverPort = 443,
            protocol = ProtocolType.VLESS,
            uuid = "uuid-child",
            subscriptionId = "adm_sub_99"
        )
        val sub = Subscription(
            id = "adm_sub_99",
            name = "Removed Sub",
            url = "https://sub.example.test/old"
        )
        val deletedRemoteSubStillCached = CloudSubscription(
            id = "adm_sub_local_deleted",
            name = "Deleted Locally",
            url = "https://sub.example.test/deleted"
        )

        val subPlan = CloudSyncViewModel.computeSubscriptionReconciliation(
            localSubs = listOf(sub),
            remoteSubs = listOf(deletedRemoteSubStillCached),
            knownSubIds = setOf("adm_sub_99"),
            locallyDeletedSubIds = setOf("adm_sub_local_deleted"),
            isServerConfirmed = true
        )
        assertEquals(listOf("adm_sub_99"), subPlan.idsToDeleteLocally)
        assertTrue(subPlan.subscriptionsToInsertLocally.isEmpty())

        val profilePlan = CloudSyncViewModel.computeProfileReconciliation(
            localProfiles = listOf(childNode),
            remoteProfiles = emptyList(),
            knownProfileIds = emptySet(),
            locallyDeletedProfileIds = emptySet(),
            deletedSubIds = subPlan.idsToDeleteLocally.toSet(),
            isServerConfirmed = true
        )
        assertEquals(listOf("sub_child_1"), profilePlan.idsToDeleteLocally)
    }

    // --- Telegram Security, Glass Inline Menus & Panel Management Tests ---

    @Test
    fun `empty allowlist blocks admin commands while myid exposes only numeric chat id`() = runBlocking {
        assertFalse(botEngine.isAuthorized(chatId = 555L, senderId = 555L, allowedChats = emptySet()))

        val blockedPanels = botEngine.handleUpdate(
            update = TelegramUpdateMessage(1L, 555L, 555L, "stranger", "/panels"),
            allowedChats = emptySet()
        )
        assertTrue(blockedPanels.htmlText.contains("دسترسی غیرمجاز"))

        val myIdResp = botEngine.handleUpdate(
            update = TelegramUpdateMessage(2L, 555L, 555L, "owner", "/myid@OrcaBot"),
            allowedChats = emptySet()
        )
        assertTrue(myIdResp.htmlText.contains("<code>555</code>"))
        assertTrue(myIdResp.inlineKeyboard.isEmpty())
    }

    @Test
    fun `interactive add edit inspect and delete panel flow updates Room and invalidates cache`() = runBlocking {
        val adminChats = setOf(777L)

        val dashboard = botEngine.handleUpdate(
            TelegramUpdateMessage(1L, 777L, 777L, "admin", "/start"),
            adminChats
        )
        assertTrue(dashboard.inlineKeyboard.flatten().any { it.callbackData == "m:addp" && it.text.contains("➕") })

        // Start Add Panel wizard
        val step1 = botEngine.handleUpdate(
            TelegramUpdateMessage(2L, 777L, 777L, "admin", "m:addp", callbackQueryId = "cb1", messageId = 10L, isCallback = true),
            adminChats
        )
        assertTrue(step1.editInPlace)

        botEngine.handleUpdate(TelegramUpdateMessage(3L, 777L, 777L, "admin", "Germany VIP"), adminChats)
        botEngine.handleUpdate(TelegramUpdateMessage(4L, 777L, 777L, "admin", "https://127.0.0.1:2053/sec"), adminChats)
        botEngine.handleUpdate(
            TelegramUpdateMessage(5L, 777L, 777L, "admin", "w:pt:SANAEI_3XUI", callbackQueryId = "cb2", messageId = 10L, isCallback = true),
            adminChats
        )
        botEngine.handleUpdate(
            TelegramUpdateMessage(6L, 777L, 777L, "admin", "w:auth:PASS", callbackQueryId = "cb3", messageId = 10L, isCallback = true),
            adminChats
        )
        botEngine.handleUpdate(TelegramUpdateMessage(7L, 777L, 777L, "admin", "rootadmin"), adminChats)
        val createdResp = botEngine.handleUpdate(
            TelegramUpdateMessage(8L, 777L, 777L, "admin", "SuperSecret!"),
            adminChats
        )

        val panels = db.panelAccountDao().getAllPanels()
        assertEquals(1, panels.size)
        val panel = panels.first()
        assertEquals("Germany VIP", panel.name)
        assertEquals(PanelType.SANAEI_3XUI, panel.resolvedType())
        assertEquals("/sec", panel.webBasePath)
        assertTrue(createdResp.htmlText.contains("Germany VIP"))

        val pKey = panel.id.take(16)
        // Toggle insecure SSL via callback button
        botEngine.handleUpdate(
            TelegramUpdateMessage(9L, 777L, 777L, "admin", "pessl:$pKey", callbackQueryId = "cb4", messageId = 10L, isCallback = true),
            adminChats
        )
        assertTrue(db.panelAccountDao().getPanelById(panel.id)!!.allowInsecureTls)

        // Edit panel name via slash command
        botEngine.handleUpdate(
            TelegramUpdateMessage(10L, 777L, 777L, "admin", "/editpanel 1 name Berlin Pro"),
            adminChats
        )
        assertEquals("Berlin Pro", db.panelAccountDao().getPanelById(panel.id)!!.name)

        // Confirm and delete panel via inline Glass callbacks
        val confirmDel = botEngine.handleUpdate(
            TelegramUpdateMessage(11L, 777L, 777L, "admin", "pdc:$pKey", callbackQueryId = "cb5", messageId = 10L, isCallback = true),
            adminChats
        )
        assertTrue(confirmDel.inlineKeyboard.flatten().any { it.callbackData == "pdx:$pKey" })

        botEngine.handleUpdate(
            TelegramUpdateMessage(12L, 777L, 777L, "admin", "pdx:$pKey", callbackQueryId = "cb6", messageId = 10L, isCallback = true),
            adminChats
        )
        assertNull(db.panelAccountDao().getPanelById(panel.id))
    }

    @Test
    fun `panel credential cache invalidates and retries after 401 when password changes`() = runBlocking {
        val tokenCounter = AtomicInteger(0)
        val server = ServerSocket(0)
        val port = server.localPort
        val serverThread = Thread {
            try {
                while (!server.isClosed) {
                    val socket = server.accept() ?: break
                    Thread {
                        socket.use { sock ->
                            val reader = BufferedReader(InputStreamReader(sock.getInputStream(), StandardCharsets.UTF_8))
                            val requestLine = reader.readLine() ?: return@Thread
                            var authHeader = ""
                            var contentLength = 0
                            while (true) {
                                val line = reader.readLine() ?: break
                                if (line.isEmpty()) break
                                if (line.startsWith("Authorization:", ignoreCase = true)) {
                                    authHeader = line.substringAfter(":").trim()
                                } else if (line.startsWith("Content-Length:", ignoreCase = true)) {
                                    contentLength = line.substringAfter(":").trim().toIntOrNull() ?: 0
                                }
                            }
                            if (contentLength > 0) {
                                val buf = CharArray(contentLength)
                                reader.read(buf, 0, contentLength)
                            }
                            val path = requestLine.split(" ").getOrNull(1).orEmpty()
                            val (status, json) = when {
                                path.contains("/api/admin/token") -> {
                                    val n = tokenCounter.incrementAndGet()
                                    200 to """{"access_token":"tok_$n","token_type":"bearer"}"""
                                }
                                path.contains("/api/system") -> {
                                    200 to """{"mem_total":1000,"mem_used":400,"cpu_usage":12.5,"total_user":1,"users_active":1,"incoming_bandwidth":100,"outgoing_bandwidth":200}"""
                                }
                                path.contains("/api/users") -> {
                                    200 to """{"users":[{"username":"ali","status":"active","used_traffic":0,"data_limit":1073741824}]}"""
                                }
                                path.contains("/api/inbounds") -> {
                                    200 to """{"vless":[]}"""
                                }
                                path.contains("/reset") -> {
                                    if (authHeader == "Bearer tok_1") {
                                        401 to """{"detail":"Expired token"}"""
                                    } else {
                                        200 to """{"ok":true}"""
                                    }
                                }
                                else -> 404 to "{}"
                            }
                            val bodyBytes = json.toByteArray(StandardCharsets.UTF_8)
                            val headers = "HTTP/1.1 $status OK\r\nContent-Type: application/json\r\nContent-Length: ${bodyBytes.size}\r\nConnection: close\r\n\r\n"
                            val out = sock.getOutputStream()
                            out.write(headers.toByteArray(StandardCharsets.UTF_8))
                            out.write(bodyBytes)
                            out.flush()
                        }
                    }.start()
                }
            } catch (_: Exception) {
            }
        }.apply { isDaemon = true; start() }

        try {
            val panel = PanelAccountEntity(
                id = "marz_cache_test",
                name = "Local Marzban",
                panelType = PanelType.MARZBAN.name,
                baseUrl = "http://127.0.0.1:$port",
                username = "admin",
                secret = "pass1"
            )
            // Initial sync populates tok_1 in cache
            val syncRes = panelApiClient.syncPanel(panel)
            assertTrue(syncRes.isSuccess)
            assertTrue(panelApiClient.hasCachedCredentialsFor(panel.id))

            // resetUserTraffic hits 401 for tok_1, invalidates cache automatically, fetches tok_2, and succeeds
            val resetRes = panelApiClient.resetUserTraffic(panel, "ali")
            assertTrue(resetRes.isSuccess)
            assertEquals(2, tokenCounter.get())

            // Explicit invalidation clears cache completely
            panelApiClient.invalidatePanelCache(panel.id)
            assertFalse(panelApiClient.hasCachedCredentialsFor(panel.id))
        } finally {
            server.close()
            serverThread.interrupt()
        }
    }

    @Test
    fun `telegram html escaping and callback data stay within 64-byte Telegram limit`() {
        val escaped = TelegramBotManager.escapeHtml("<script>alert('x&y')</script>")
        assertEquals("&lt;script&gt;alert('x&amp;y')&lt;/script&gt;", escaped)

        val longEmojiData = "pv:" + "🚀".repeat(30)
        val trimmed = TelegramBotManager.trimCallbackData(longEmojiData)
        assertTrue(trimmed.toByteArray(Charsets.UTF_8).size <= 64)
        assertNotNull(trimmed)
    }
}
