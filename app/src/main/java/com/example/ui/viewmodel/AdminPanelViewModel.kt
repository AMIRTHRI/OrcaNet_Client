package com.example.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.license.CloudLicenseRecord
import com.example.data.license.IssuedLicenseEntity
import com.example.data.license.LicenseManager
import com.example.data.local.OrcaDatabase
import com.example.data.panel.CreatePanelUserRequest
import com.example.data.panel.PanelAccountEntity
import com.example.data.panel.PanelApiClient
import com.example.data.panel.PanelInboundInfo
import com.example.data.panel.PanelUserSummary
import com.example.data.panel.ProvisionedPanelUser
import com.example.data.preferences.OrcaPreferences
import com.example.data.remote.CloudSyncRepository
import com.example.data.remote.EmailGrant
import com.example.data.telegram.TelegramAdminBotEngine
import com.example.data.telegram.TelegramBotInfo
import com.example.data.telegram.TelegramBotLogEntry
import com.example.data.telegram.TelegramBotManager
import com.example.data.telegram.TelegramBotResponse
import com.example.data.telegram.TelegramInlineButton
import com.example.data.telegram.TelegramUpdateMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID

class AdminPanelViewModel(
    private val database: OrcaDatabase,
    private val preferences: OrcaPreferences,
    private val cloudRepository: CloudSyncRepository?,
    val panelApiClient: PanelApiClient = PanelApiClient(),
    private val telegramBotManager: TelegramBotManager = TelegramBotManager()
) : ViewModel() {

    private val panelDao = database.panelAccountDao()
    private val licenseDao = database.issuedLicenseDao()

    val panels: StateFlow<List<PanelAccountEntity>> = panelDao.getAllPanelsFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val issuedLicenses: StateFlow<List<IssuedLicenseEntity>> = licenseDao.getAllLicensesFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    private val _selectedPanelId = MutableStateFlow<String?>(null)
    val selectedPanelId: StateFlow<String?> = _selectedPanelId.asStateFlow()

    private val _panelUsersMap = MutableStateFlow<Map<String, List<PanelUserSummary>>>(emptyMap())
    val panelUsersMap: StateFlow<Map<String, List<PanelUserSummary>>> = _panelUsersMap.asStateFlow()

    private val _panelInboundsMap = MutableStateFlow<Map<String, List<PanelInboundInfo>>>(emptyMap())
    val panelInboundsMap: StateFlow<Map<String, List<PanelInboundInfo>>> = _panelInboundsMap.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _statusIsError = MutableStateFlow(false)
    val statusIsError: StateFlow<Boolean> = _statusIsError.asStateFlow()

    private val _lastProvisionedResult = MutableStateFlow<Pair<ProvisionedPanelUser, IssuedLicenseEntity>?>(null)
    val lastProvisionedResult: StateFlow<Pair<ProvisionedPanelUser, IssuedLicenseEntity>?> =
        _lastProvisionedResult.asStateFlow()

    private val _botInfo = MutableStateFlow<TelegramBotInfo?>(null)
    val botInfo: StateFlow<TelegramBotInfo?> = _botInfo.asStateFlow()

    private val _isBotPollingRunning = MutableStateFlow(false)
    val isBotPollingRunning: StateFlow<Boolean> = _isBotPollingRunning.asStateFlow()

    private val _botLogs = MutableStateFlow<List<TelegramBotLogEntry>>(emptyList())
    val botLogs: StateFlow<List<TelegramBotLogEntry>> = _botLogs.asStateFlow()

    private var pollingJob: Job? = null
    private var lastUpdateOffset: Long = 0L

    private val telegramBotEngine = TelegramAdminBotEngine(
        panelDao = panelDao,
        licenseDao = licenseDao,
        panelApiClient = panelApiClient,
        cloudRepository = cloudRepository,
        onPanelSnapshotUpdated = { panelId, snap ->
            _panelUsersMap.value = _panelUsersMap.value + (panelId to snap.users)
            _panelInboundsMap.value = _panelInboundsMap.value + (panelId to snap.inbounds)
        },
        cachedUsersProvider = { panelId -> _panelUsersMap.value[panelId].orEmpty() },
        cachedInboundsProvider = { panelId -> _panelInboundsMap.value[panelId].orEmpty() },
        onSelectPanel = { panelId -> _selectedPanelId.value = panelId }
    )

    init {
        viewModelScope.launch {
            lastUpdateOffset = preferences.getTelegramLastUpdateOffset()
            val settings = preferences.settingsFlow.first()
            if (settings.telegramPollingEnabled && settings.telegramBotToken.isNotBlank()) {
                startTelegramPolling(settings.telegramBotToken, settings.telegramAdminChatIds)
            }
        }
    }

    fun selectPanel(panelId: String?) {
        _selectedPanelId.value = panelId
    }

    fun clearStatus() {
        _statusMessage.value = null
        _statusIsError.value = false
    }

    fun savePanel(panel: PanelAccountEntity, syncImmediately: Boolean = true) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                panelApiClient.invalidatePanelCache(panel.id)
                panelDao.upsertPanel(panel)
                cloudRepository?.adminSavePanelConfig(panel)
                _selectedPanelId.value = panel.id
                if (syncImmediately) {
                    refreshSinglePanelInternal(panel)
                } else {
                    _statusIsError.value = false
                    _statusMessage.value = "پنل «${panel.name}» ذخیره شد."
                }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun bulkImportPanels(rawText: String) {
        val parsed = PanelApiClient.parseBulkPanelsText(rawText)
        if (parsed.isEmpty()) {
            _statusIsError.value = true
            _statusMessage.value = "هیچ پنل معتبری در متن پیدا نشد. مطمئن شوید لینک HTTPS و یوزرنیم/پسورد مشخص باشد."
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            try {
                parsed.forEach { panelApiClient.invalidatePanelCache(it.id) }
                panelDao.upsertPanels(parsed)
                parsed.forEach { cloudRepository?.adminSavePanelConfig(it) }
                if (_selectedPanelId.value == null) _selectedPanelId.value = parsed.first().id
                var okCount = 0
                parsed.forEach { panel ->
                    if (refreshSinglePanelInternal(panel, silentMessage = true)) okCount++
                }
                _statusIsError.value = okCount == 0
                _statusMessage.value = "${parsed.size} پنل ایمپورت شد • $okCount پنل با موفقیت متصل و همگام‌سازی شدند."
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun deletePanel(panelId: String) {
        viewModelScope.launch {
            panelApiClient.invalidatePanelCache(panelId)
            panelDao.deletePanelById(panelId)
            cloudRepository?.adminDeletePanelConfig(panelId)
            if (_selectedPanelId.value == panelId) {
                _selectedPanelId.value = panelDao.getAllPanels().firstOrNull()?.id
            }
        }
    }

    fun refreshPanel(panel: PanelAccountEntity) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                refreshSinglePanelInternal(panel)
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun refreshAllPanels() {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val all = panelDao.getAllPanels()
                var ok = 0
                all.forEach { if (refreshSinglePanelInternal(it, silentMessage = true)) ok++ }
                _statusIsError.value = all.isNotEmpty() && ok == 0
                _statusMessage.value = if (all.isEmpty()) {
                    "هنوز هیچ پنلی اضافه نشده است."
                } else {
                    "بررسی ${all.size} پنل کامل شد ($ok پنل آنلاین)."
                }
            } finally {
                _isBusy.value = false
            }
        }
    }

    private suspend fun refreshSinglePanelInternal(
        panel: PanelAccountEntity,
        silentMessage: Boolean = false
    ): Boolean {
        val result = panelApiClient.syncPanel(panel)
        return result.fold(
            onSuccess = { snap ->
                val updated = panel.copy(
                    panelType = snap.detectedType.name,
                    totalTrafficBytes = snap.serverTrafficLimitBytes,
                    usedTrafficBytes = snap.incomingBandwidthBytes + snap.outgoingBandwidthBytes,
                    allocatedTrafficBytes = snap.allocatedTrafficBytes,
                    totalUsers = snap.totalUsers,
                    activeUsers = snap.activeUsers,
                    onlineUsers = snap.onlineUsers,
                    memUsedBytes = snap.memUsedBytes,
                    memTotalBytes = snap.memTotalBytes,
                    cpuPercent = snap.cpuPercent,
                    lastSyncedAt = System.currentTimeMillis(),
                    lastStatusOk = true,
                    lastError = ""
                )
                panelDao.upsertPanel(updated)
                _panelUsersMap.value = _panelUsersMap.value + (panel.id to snap.users)
                _panelInboundsMap.value = _panelInboundsMap.value + (panel.id to snap.inbounds)
                if (!silentMessage) {
                    _statusIsError.value = false
                    _statusMessage.value = "پنل «${panel.name}» همگام‌سازی شد (${snap.totalUsers} کاربر)."
                }
                true
            },
            onFailure = { err ->
                val msg = err.localizedMessage ?: "خطا در اتصال به پنل"
                panelDao.upsertPanel(
                    panel.copy(
                        lastSyncedAt = System.currentTimeMillis(),
                        lastStatusOk = false,
                        lastError = msg
                    )
                )
                if (!silentMessage) {
                    _statusIsError.value = true
                    _statusMessage.value = "خطا در «${panel.name}»: $msg"
                }
                false
            }
        )
    }

    fun provisionUserAndLicense(
        panel: PanelAccountEntity,
        username: String,
        dataLimitGb: Double,
        durationDays: Int,
        maxDevices: Int,
        selectedInboundId: Int? = null,
        protocols: List<String> = listOf("vless", "vmess", "trojan"),
        targetEmail: String = "",
        notifyTelegram: Boolean = true
    ) {
        if (username.isBlank()) {
            _statusIsError.value = true
            _statusMessage.value = "نام کاربری نمی‌تواند خالی باشد"
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            clearStatus()
            try {
                val created = panelApiClient.createUserOnPanel(
                    panel = panel,
                    req = CreatePanelUserRequest(
                        username = username.trim(),
                        dataLimitGb = dataLimitGb,
                        durationDays = durationDays,
                        maxDevices = maxDevices,
                        selectedInboundId = selectedInboundId,
                        protocols = protocols
                    )
                ).getOrThrow()

                val payload = created.subscriptionUrl.ifBlank { created.directLinks.joinToString("\n") }
                val grantType = if (created.subscriptionUrl.isNotBlank()) {
                    IssuedLicenseEntity.GRANT_SUBSCRIPTION
                } else {
                    IssuedLicenseEntity.GRANT_PROFILE
                }
                val shortCode = LicenseManager.generateShortCode()
                val title = "${panel.name} • ${created.username}"
                val portableKey = LicenseManager.encodePortableKey(
                    code = shortCode,
                    title = title,
                    grantType = grantType,
                    payload = payload,
                    panelName = panel.name,
                    panelUsername = created.username,
                    trafficLimitBytes = created.dataLimitBytes,
                    durationDays = durationDays,
                    expireAtMs = created.expireAtMs,
                    maxDevices = maxDevices
                )

                val licenseEntity = IssuedLicenseEntity(
                    code = shortCode,
                    title = title,
                    grantType = grantType,
                    payload = payload,
                    portableKey = portableKey,
                    panelId = panel.id,
                    panelName = panel.name,
                    panelType = created.panelType.name,
                    panelUsername = created.username,
                    trafficLimitBytes = created.dataLimitBytes,
                    durationDays = durationDays,
                    expireAtMs = created.expireAtMs,
                    maxDevices = maxDevices
                )
                licenseDao.upsertLicense(licenseEntity)

                cloudRepository?.adminCreateLicense(
                    CloudLicenseRecord(
                        code = shortCode,
                        title = title,
                        grantType = grantType,
                        payload = payload,
                        panelId = panel.id,
                        panelName = panel.name,
                        panelType = created.panelType.name,
                        panelUsername = created.username,
                        trafficLimitBytes = created.dataLimitBytes,
                        durationDays = durationDays,
                        expireAtMs = created.expireAtMs,
                        maxDevices = maxDevices
                    )
                )

                val emailTrimmed = targetEmail.trim().lowercase()
                if (emailTrimmed.contains("@") && cloudRepository != null) {
                    cloudRepository.adminCreateEmailGrant(
                        targetEmail = emailTrimmed,
                        grantType = if (grantType == IssuedLicenseEntity.GRANT_SUBSCRIPTION) {
                            EmailGrant.GRANT_TYPE_SUBSCRIPTION
                        } else {
                            EmailGrant.GRANT_TYPE_PROFILE
                        },
                        title = title,
                        payload = payload
                    )
                }

                if (notifyTelegram) {
                    sendProvisionNoticeToTelegram(created, licenseEntity)
                }

                _lastProvisionedResult.value = created to licenseEntity
                refreshSinglePanelInternal(panel, silentMessage = true)
                _statusIsError.value = false
                _statusMessage.value = "کاربر «${created.username}» ساخته شد و لایسنس $shortCode تولید گردید."
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _statusIsError.value = true
                _statusMessage.value = e.localizedMessage ?: "خطا در ساخت کاربر روی پنل"
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun generateStandaloneLicense(
        title: String,
        payload: String,
        dataLimitGb: Double,
        durationDays: Int,
        maxDevices: Int,
        notifyTelegram: Boolean = false
    ) {
        val trimmedPayload = payload.trim()
        if (trimmedPayload.isBlank()) {
            _statusIsError.value = true
            _statusMessage.value = "لینک اشتراک یا کانفیگ برای ساخت لایسنس ضروری است"
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val isSub = trimmedPayload.startsWith("http://", true) || trimmedPayload.startsWith("https://", true)
                val grantType = if (isSub) IssuedLicenseEntity.GRANT_SUBSCRIPTION else IssuedLicenseEntity.GRANT_PROFILE
                val bytes = if (dataLimitGb > 0.0) (dataLimitGb * 1024.0 * 1024.0 * 1024.0).toLong() else 0L
                val expireAtMs = if (durationDays > 0) System.currentTimeMillis() + durationDays * 86400_000L else 0L
                val shortCode = LicenseManager.generateShortCode()
                val safeTitle = title.trim().ifBlank { "OrcaNet VIP" }
                val portableKey = LicenseManager.encodePortableKey(
                    code = shortCode,
                    title = safeTitle,
                    grantType = grantType,
                    payload = trimmedPayload,
                    trafficLimitBytes = bytes,
                    durationDays = durationDays,
                    expireAtMs = expireAtMs,
                    maxDevices = maxDevices
                )
                val entity = IssuedLicenseEntity(
                    code = shortCode,
                    title = safeTitle,
                    grantType = grantType,
                    payload = trimmedPayload,
                    portableKey = portableKey,
                    trafficLimitBytes = bytes,
                    durationDays = durationDays,
                    expireAtMs = expireAtMs,
                    maxDevices = maxDevices
                )
                licenseDao.upsertLicense(entity)
                cloudRepository?.adminCreateLicense(
                    CloudLicenseRecord(
                        code = shortCode,
                        title = safeTitle,
                        grantType = grantType,
                        payload = trimmedPayload,
                        trafficLimitBytes = bytes,
                        durationDays = durationDays,
                        expireAtMs = expireAtMs,
                        maxDevices = maxDevices
                    )
                )
                if (notifyTelegram) {
                    val settings = preferences.settingsFlow.first()
                    if (settings.telegramBotToken.isNotBlank()) {
                        val escTitle = TelegramBotManager.escapeHtml(safeTitle)
                        val escKey = TelegramBotManager.escapeHtml(portableKey)
                        val msg = buildString {
                            appendLine("🔑 <b>لایسنس جدید OrcaNet ساخته شد</b>")
                            appendLine("━━━━━━━━━━━━━━━━━━━━")
                            appendLine("📌 عنوان: <b>$escTitle</b>")
                            appendLine("🎫 کد ابری: <code>$shortCode</code>")
                            appendLine("📱 سقف دستگاه: <b>${if (maxDevices <= 0) "نامحدود" else maxDevices}</b>")
                            appendLine("\n🔐 <b>کلید ورود بدون جیمیل:</b>")
                            appendLine("<code>$escKey</code>")
                        }
                        TelegramBotManager.parseAllowedChatIds(settings.telegramAdminChatIds).forEach { chatId ->
                            telegramBotManager.sendMessage(
                                botToken = settings.telegramBotToken,
                                chatId = chatId,
                                text = msg,
                                inlineKeyboard = TelegramBotManager.defaultMainKeyboard(),
                                parseMode = "HTML"
                            )
                        }
                    }
                }
                _statusIsError.value = false
                _statusMessage.value = "لایسنس $shortCode با موفقیت صادر شد."
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun toggleLicenseRevoke(license: IssuedLicenseEntity) {
        viewModelScope.launch {
            val next = !license.revoked
            licenseDao.setRevoked(license.code, next)
            cloudRepository?.adminSetLicenseRevoked(license.code, next)
        }
    }

    fun deleteLicense(code: String) {
        viewModelScope.launch {
            licenseDao.deleteLicenseByCode(code)
            cloudRepository?.adminDeleteLicense(code)
        }
    }

    fun resetPanelUserTraffic(panel: PanelAccountEntity, username: String) {
        viewModelScope.launch {
            _isBusy.value = true
            panelApiClient.resetUserTraffic(panel, username).onSuccess {
                refreshSinglePanelInternal(panel, silentMessage = true)
                _statusIsError.value = false
                _statusMessage.value = "حجم کاربر $username ریست شد."
            }.onFailure { err ->
                _statusIsError.value = true
                _statusMessage.value = err.localizedMessage ?: "خطا در ریست حجم"
            }
            _isBusy.value = false
        }
    }

    fun togglePanelUserStatus(panel: PanelAccountEntity, user: PanelUserSummary) {
        viewModelScope.launch {
            _isBusy.value = true
            val enable = !user.status.equals("active", true)
            panelApiClient.togglePanelUserStatus(panel, user, enable).onSuccess {
                refreshSinglePanelInternal(panel, silentMessage = true)
                _statusIsError.value = false
                _statusMessage.value = "وضعیت ${user.username} به ${if (enable) "فعال" else "غیرفعال"} تغییر کرد."
            }.onFailure { err ->
                _statusIsError.value = true
                _statusMessage.value = err.localizedMessage ?: "خطا در تغییر وضعیت"
            }
            _isBusy.value = false
        }
    }

    fun deletePanelUser(panel: PanelAccountEntity, user: PanelUserSummary) {
        viewModelScope.launch {
            _isBusy.value = true
            panelApiClient.deleteUserOnPanel(panel, user).onSuccess {
                refreshSinglePanelInternal(panel, silentMessage = true)
                _statusIsError.value = false
                _statusMessage.value = "کاربر ${user.username} از پنل حذف شد."
            }.onFailure { err ->
                _statusIsError.value = true
                _statusMessage.value = err.localizedMessage ?: "خطا در حذف کاربر"
            }
            _isBusy.value = false
        }
    }

    // --- Telegram Bot Automation ---

    fun saveAndTestTelegramBot(
        botToken: String,
        adminChatIds: String,
        pollingEnabled: Boolean,
        notifyOnProvision: Boolean
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            try {
                preferences.setTelegramBotSettings(botToken, adminChatIds, pollingEnabled, notifyOnProvision)
                cloudRepository?.adminSaveBotSettings(botToken, adminChatIds, pollingEnabled, notifyOnProvision)

                if (botToken.isNotBlank()) {
                    telegramBotManager.verifyBotToken(botToken).onSuccess { info ->
                        _botInfo.value = info
                        telegramBotManager.setMyCommands(botToken)
                        appendBotLog("SYS", "ربات @${info.username} (${info.firstName}) تایید شد و منوی شیشه‌ای ثبت گردید.")
                        val chatIds = TelegramBotManager.parseAllowedChatIds(adminChatIds)
                        chatIds.forEach { cid ->
                            val welcome = telegramBotEngine.handleUpdate(
                                update = TelegramUpdateMessage(
                                    updateId = 0L,
                                    chatId = cid,
                                    senderId = cid,
                                    senderUsername = "",
                                    text = "/start"
                                ),
                                allowedChats = setOf(cid)
                            )
                            telegramBotManager.sendMessage(
                                botToken = botToken,
                                chatId = cid,
                                text = welcome.htmlText,
                                inlineKeyboard = welcome.inlineKeyboard,
                                parseMode = "HTML"
                            )
                        }
                        if (pollingEnabled) {
                            startTelegramPolling(botToken, adminChatIds)
                        } else {
                            stopTelegramPolling()
                        }
                        _statusIsError.value = false
                        _statusMessage.value = "ربات @${info.username} با منوی شیشه‌ای متصل شد."
                    }.onFailure { err ->
                        _botInfo.value = null
                        stopTelegramPolling()
                        val msg = err.localizedMessage ?: "خطا در اتصال به API تلگرام"
                        appendBotLog("ERR", msg, isError = true)
                        _statusIsError.value = true
                        _statusMessage.value = "خطای ربات تلگرام: $msg (برای تست بدون فیلترشکن، VPN را روشن کنید)"
                    }
                } else {
                    stopTelegramPolling()
                    _statusIsError.value = false
                    _statusMessage.value = "تنظیمات ربات پاک شد."
                }
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun sendPanelsReportToTelegram() {
        viewModelScope.launch {
            val settings = preferences.settingsFlow.first()
            if (settings.telegramBotToken.isBlank()) {
                _statusIsError.value = true
                _statusMessage.value = "ابتدا توکن ربات تلگرام را ذخیره کنید."
                return@launch
            }
            val chatIds = TelegramBotManager.parseAllowedChatIds(settings.telegramAdminChatIds)
            if (chatIds.isEmpty()) {
                _statusIsError.value = true
                _statusMessage.value = "حداقل یک Chat ID عددی برای ادمین وارد کنید."
                return@launch
            }
            _isBusy.value = true
            try {
                val report = telegramBotEngine.handleUpdate(
                    update = TelegramUpdateMessage(
                        updateId = 0L,
                        chatId = chatIds.first(),
                        senderId = chatIds.first(),
                        senderUsername = "",
                        text = "/panels"
                    ),
                    allowedChats = chatIds
                )
                chatIds.forEach { cid ->
                    telegramBotManager.sendMessage(
                        botToken = settings.telegramBotToken,
                        chatId = cid,
                        text = report.htmlText,
                        inlineKeyboard = report.inlineKeyboard,
                        parseMode = "HTML"
                    )
                        .onSuccess { appendBotLog("OUT", "گزارش شیشه‌ای پنل‌ها به $cid ارسال شد") }
                        .onFailure { appendBotLog("ERR", it.localizedMessage ?: "ارسال ناموفق", isError = true) }
                }
                _statusIsError.value = false
                _statusMessage.value = "گزارش شیشه‌ای پنل‌ها به تلگرام ارسال شد."
            } finally {
                _isBusy.value = false
            }
        }
    }

    private suspend fun sendProvisionNoticeToTelegram(
        created: ProvisionedPanelUser,
        license: IssuedLicenseEntity
    ) {
        val settings = preferences.settingsFlow.first()
        if (!settings.telegramNotifyOnProvision || settings.telegramBotToken.isBlank()) return
        val chatIds = TelegramBotManager.parseAllowedChatIds(settings.telegramAdminChatIds)
        if (chatIds.isEmpty()) return
        val escPanel = TelegramBotManager.escapeHtml(created.panelName)
        val escUser = TelegramBotManager.escapeHtml(created.username)
        val escSub = TelegramBotManager.escapeHtml(created.subscriptionUrl)
        val escKey = TelegramBotManager.escapeHtml(license.portableKey)
        val msg = buildString {
            appendLine("✅ <b>اکانت جدید ساخته شد ($escPanel)</b>")
            appendLine("━━━━━━━━━━━━━━━━━━━━")
            appendLine("👤 نام کاربری: <code>$escUser</code>")
            appendLine("📦 حجم: <b>${if (created.dataLimitBytes <= 0L) "نامحدود" else LicenseManager.formatBytes(created.dataLimitBytes)}</b>")
            appendLine("⏳ مدت: <b>${if (created.durationDays <= 0) "نامحدود" else "${created.durationDays} روز"}</b>")
            appendLine("📱 سقف دستگاه: <b>${if (created.maxDevices <= 0) "نامحدود" else created.maxDevices}</b>")
            if (created.subscriptionUrl.isNotBlank()) {
                appendLine("\n🔗 <b>لینک اشتراک:</b>\n<code>$escSub</code>")
            }
            appendLine("\n🎫 کد لایسنس: <code>${license.code}</code>")
            appendLine("🔐 <b>کلید ورود بدون جیمیل:</b>\n<code>$escKey</code>")
        }
        val keyboard = listOf(
            listOf(
                TelegramInlineButton("🖥️ مدیریت پنل‌ها", "m:panels"),
                TelegramInlineButton("🏠 منوی اصلی", "m:main")
            )
        )
        chatIds.forEach { cid ->
            telegramBotManager.sendMessage(
                botToken = settings.telegramBotToken,
                chatId = cid,
                text = msg,
                inlineKeyboard = keyboard,
                parseMode = "HTML"
            )
        }
    }

    private fun startTelegramPolling(botToken: String, adminChatIdsRaw: String) {
        pollingJob?.cancel()
        _isBotPollingRunning.value = true
        val allowedChats = TelegramBotManager.parseAllowedChatIds(adminChatIdsRaw)
        pollingJob = viewModelScope.launch(Dispatchers.IO) {
            if (lastUpdateOffset <= 0L) {
                lastUpdateOffset = preferences.getTelegramLastUpdateOffset()
            }
            while (isActive) {
                telegramBotManager.fetchUpdates(botToken, lastUpdateOffset).onSuccess { updates ->
                    var offsetChanged = false
                    for (upd in updates) {
                        if (upd.updateId >= lastUpdateOffset) {
                            lastUpdateOffset = upd.updateId + 1
                            offsetChanged = true
                        }
                        val authorized = telegramBotEngine.isAuthorized(upd.chatId, upd.senderId, allowedChats)
                        if (!authorized) {
                            appendBotLog("DENY", "دستور غیرمجاز از چت ${upd.chatId}")
                        } else {
                            appendBotLog(
                                if (upd.isCallback) "BTN" else "IN",
                                "${upd.chatId}: ${upd.text.take(64)}"
                            )
                        }
                        val response = telegramBotEngine.handleUpdate(upd, allowedChats)
                        if (upd.isCallback && !upd.callbackQueryId.isNullOrBlank()) {
                            telegramBotManager.answerCallbackQuery(
                                botToken = botToken,
                                callbackQueryId = upd.callbackQueryId,
                                text = response.callbackToast
                            )
                        }
                        if (response.editInPlace && upd.messageId != null) {
                            telegramBotManager.editMessageText(
                                botToken = botToken,
                                chatId = upd.chatId,
                                messageId = upd.messageId,
                                text = response.htmlText,
                                inlineKeyboard = response.inlineKeyboard,
                                parseMode = "HTML"
                            )
                        } else {
                            telegramBotManager.sendMessage(
                                botToken = botToken,
                                chatId = upd.chatId,
                                text = response.htmlText,
                                inlineKeyboard = response.inlineKeyboard,
                                parseMode = "HTML"
                            )
                        }
                    }
                    if (offsetChanged) {
                        preferences.setTelegramLastUpdateOffset(lastUpdateOffset)
                    }
                }.onFailure { err ->
                    appendBotLog("ERR", err.localizedMessage ?: "Polling error", isError = true)
                    delay(5000L)
                }
                delay(1800L)
            }
            _isBotPollingRunning.value = false
        }
    }

    private fun stopTelegramPolling() {
        pollingJob?.cancel()
        pollingJob = null
        _isBotPollingRunning.value = false
    }

    internal suspend fun handleTelegramUpdateForTest(
        update: TelegramUpdateMessage,
        allowedChats: Set<Long>
    ): TelegramBotResponse = telegramBotEngine.handleUpdate(update, allowedChats)

    internal suspend fun processTelegramCommand(rawText: String): String {
        return telegramBotEngine.handleUpdate(
            update = TelegramUpdateMessage(
                updateId = 1L,
                chatId = 100L,
                senderId = 100L,
                senderUsername = "admin",
                text = rawText
            ),
            allowedChats = setOf(100L)
        ).htmlText
    }

    private fun appendBotLog(dir: String, summary: String, isError: Boolean = false) {
        val current = _botLogs.value
        _botLogs.value = (listOf(TelegramBotLogEntry(direction = dir, summary = summary, isError = isError)) + current)
            .take(50)
    }

    override fun onCleared() {
        super.onCleared()
        stopTelegramPolling()
    }
}
