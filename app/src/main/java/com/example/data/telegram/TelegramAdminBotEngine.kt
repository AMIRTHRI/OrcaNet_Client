package com.example.data.telegram

import com.example.data.license.CloudLicenseRecord
import com.example.data.license.IssuedLicenseEntity
import com.example.data.license.LicenseManager
import com.example.data.local.IssuedLicenseDao
import com.example.data.local.PanelAccountDao
import com.example.data.panel.CreatePanelUserRequest
import com.example.data.panel.PanelAccountEntity
import com.example.data.panel.PanelApiClient
import com.example.data.panel.PanelAuthMode
import com.example.data.panel.PanelInboundInfo
import com.example.data.panel.PanelSyncSnapshot
import com.example.data.panel.PanelType
import com.example.data.panel.PanelUserSummary
import com.example.data.remote.CloudSyncRepository
import com.example.data.remote.UserAccount
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

data class TelegramBotResponse(
    val htmlText: String,
    val inlineKeyboard: List<List<TelegramInlineButton>> = emptyList(),
    val callbackToast: String? = null,
    val editInPlace: Boolean = false
)

internal sealed interface TelegramWizardState {
    data class AddPanelName(val chatId: Long) : TelegramWizardState
    data class AddPanelUrl(val name: String) : TelegramWizardState
    data class AddPanelType(val name: String, val baseUrl: String) : TelegramWizardState
    data class AddPanelAuthMode(val name: String, val baseUrl: String, val panelType: PanelType) : TelegramWizardState
    data class AddPanelUsername(val name: String, val baseUrl: String, val panelType: PanelType) : TelegramWizardState
    data class AddPanelSecret(
        val name: String,
        val baseUrl: String,
        val panelType: PanelType,
        val authMode: PanelAuthMode,
        val username: String
    ) : TelegramWizardState

    data class EditPanelField(val panelId: String, val field: String) : TelegramWizardState

    data class AddUserUsername(val panelId: String) : TelegramWizardState
    data class AddUserGb(val panelId: String, val username: String) : TelegramWizardState
    data class AddUserDays(val panelId: String, val username: String, val gb: Double) : TelegramWizardState
    data class AddUserDevices(val panelId: String, val username: String, val gb: Double, val days: Int) : TelegramWizardState

    data object QuickLicenseTitle : TelegramWizardState
    data class QuickLicenseGb(val title: String) : TelegramWizardState
    data class QuickLicenseDays(val title: String, val gb: Double) : TelegramWizardState
    data class QuickLicenseDevices(val title: String, val gb: Double, val days: Int) : TelegramWizardState
    data class QuickLicensePayload(val title: String, val gb: Double, val days: Int, val devices: Int) : TelegramWizardState
}

class TelegramAdminBotEngine(
    private val panelDao: PanelAccountDao,
    private val licenseDao: IssuedLicenseDao,
    private val panelApiClient: PanelApiClient,
    private val cloudRepository: CloudSyncRepository?,
    private val onPanelSnapshotUpdated: (panelId: String, snap: PanelSyncSnapshot) -> Unit = { _, _ -> },
    private val cachedUsersProvider: (panelId: String) -> List<PanelUserSummary> = { emptyList() },
    private val cachedInboundsProvider: (panelId: String) -> List<PanelInboundInfo> = { emptyList() },
    private val onSelectPanel: (panelId: String?) -> Unit = {}
) {
    private val wizardStates = ConcurrentHashMap<Long, TelegramWizardState>()
    private val panelUserTokenMap = ConcurrentHashMap<String, Pair<String, String>>() // token -> (panelId, username)
    private val cloudUserTokenMap = ConcurrentHashMap<String, Pair<String, String>>() // token -> (uid, email)

    fun isAuthorized(chatId: Long, senderId: Long, allowedChats: Set<Long>): Boolean {
        if (allowedChats.isEmpty()) return false
        return allowedChats.contains(chatId) || allowedChats.contains(senderId)
    }

    suspend fun handleUpdate(
        update: TelegramUpdateMessage,
        allowedChats: Set<Long>
    ): TelegramBotResponse {
        val normalized = update.text.trim()
        val cmd = normalized.split(Regex("\\s+")).firstOrNull()?.lowercase()?.substringBefore("@").orEmpty()

        if (!isAuthorized(update.chatId, update.senderId, allowedChats)) {
            if (cmd == "/myid" || cmd == "/start") {
                return TelegramBotResponse(
                    htmlText = buildString {
                        appendLine("🔐 <b>ربات مدیریت اورکانت (حالت قفل امنیتی)</b>")
                        appendLine("━━━━━━━━━━━━━━━━━━━━")
                        if (allowedChats.isEmpty()) {
                            appendLine("⚠️ هنوز هیچ شناسه ادمینی در اپلیکیشن تنظیم نشده است.")
                        } else {
                            appendLine("⛔ شناسه شما در لیست ادمین‌های مجاز نیست.")
                        }
                        appendLine("\n🆔 <b>شناسه عددی چت شما:</b> <code>${update.chatId}</code>")
                        appendLine("این عدد را در بخش <b>ربات تلگرام</b> پنل ادمین اورکانت وارد و ذخیره کنید تا منوی شیشه‌ای فعال شود.")
                    },
                    callbackToast = "دسترسی مجاز نیست",
                    editInPlace = false
                )
            }
            return TelegramBotResponse(
                htmlText = "⛔ <b>دسترسی غیرمجاز</b>\nشناسه چت شما (<code>${update.chatId}</code>) در لیست ادمین‌های مجاز ثبت نشده است.",
                callbackToast = "دسترسی غیرمجاز",
                editInPlace = false
            )
        }

        if (update.isCallback) {
            return handleCallback(update.chatId, normalized)
        }

        // Check slash commands (commands always override an open text wizard)
        if (normalized.startsWith("/")) {
            wizardStates.remove(update.chatId)
            return handleSlashCommand(update.chatId, normalized)
        }

        // Handle active text-entry wizard step
        val activeWizard = wizardStates[update.chatId]
        if (activeWizard != null) {
            return handleWizardText(update.chatId, activeWizard, normalized)
        }

        return TelegramBotResponse(
            htmlText = "💡 دستور ناشناخته یا منو بسته است. از دکمه‌های زیر استفاده کنید:",
            inlineKeyboard = mainMenuKeyboard(panelDao.getAllPanels().size)
        )
    }

    private suspend fun handleSlashCommand(chatId: Long, raw: String): TelegramBotResponse {
        val parts = raw.trim().split(Regex("\\s+"))
        val cmd = parts.firstOrNull()?.lowercase()?.substringBefore("@").orEmpty()
        return when (cmd) {
            "/start", "/menu" -> buildMainDashboard(editInPlace = false)
            "/myid" -> TelegramBotResponse(
                htmlText = "🆔 شناسه عددی شما: <code>$chatId</code>",
                inlineKeyboard = backHomeKeyboard()
            )
            "/help" -> buildHelpCard(editInPlace = false)
            "/panels" -> {
                panelDao.getAllPanels().forEach { syncSinglePanel(it) }
                buildPanelsListCard(editInPlace = false)
            }
            "/addpanel" -> handleAddPanelSlash(chatId, parts)
            "/editpanel" -> handleEditPanelSlash(parts)
            "/delpanel" -> handleDeletePanelSlash(parts)
            "/new" -> handleNewUserSlash(chatId, parts)
            "/user" -> handleInspectUserSlash(parts)
            "/reset" -> handleResetUserSlash(parts)
            "/license" -> handleLicenseSlash(parts)
            "/wipeuser" -> handleWipeCloudUserSlash(parts)
            else -> TelegramBotResponse(
                htmlText = "❌ دستور <code>${escape(cmd)}</code> شناخته نشد.",
                inlineKeyboard = mainMenuKeyboard(panelDao.getAllPanels().size)
            )
        }
    }

    private suspend fun handleCallback(chatId: Long, data: String): TelegramBotResponse {
        val segs = data.split(":")
        return when (segs.firstOrNull()) {
            "m" -> when (segs.getOrNull(1)) {
                "main" -> {
                    wizardStates.remove(chatId)
                    buildMainDashboard(editInPlace = true)
                }
                "cancel" -> {
                    wizardStates.remove(chatId)
                    buildMainDashboard(editInPlace = true, toast = "عملیات لغو شد")
                }
                "panels" -> buildPanelsListCard(editInPlace = true)
                "syncall" -> {
                    val all = panelDao.getAllPanels()
                    var ok = 0
                    all.forEach { if (syncSinglePanel(it) != null) ok++ }
                    buildPanelsListCard(editInPlace = true, toast = "$ok از ${all.size} پنل آنلاین شد")
                }
                "addp" -> {
                    wizardStates[chatId] = TelegramWizardState.AddPanelName(chatId)
                    TelegramBotResponse(
                        htmlText = "➕ <b>افزودن پنل جدید VPN (مرحله ۱ از ۵)</b>\n━━━━━━━━━━━━━━━━━━━━\nلطفاً یک <b>نام نمایشی</b> برای پنل ارسال کنید (مثلاً: <code>آلمان اصلی</code>):",
                        inlineKeyboard = cancelKeyboard(),
                        editInPlace = true
                    )
                }
                "newu" -> buildSelectPanelForNewUserCard(editInPlace = true)
                "lic" -> {
                    wizardStates[chatId] = TelegramWizardState.QuickLicenseTitle
                    TelegramBotResponse(
                        htmlText = "🎫 <b>صدور کلید لایسنس VIP (مرحله ۱ از ۴)</b>\n━━━━━━━━━━━━━━━━━━━━\nلطفاً <b>عنوان اشتراک یا نام مشتری</b> را تایپ و ارسال کنید:",
                        inlineKeyboard = cancelKeyboard(),
                        editInPlace = true
                    )
                }
                "cloud" -> buildCloudUsersCard(page = 0, editInPlace = true)
                "help" -> buildHelpCard(editInPlace = true)
                else -> buildMainDashboard(editInPlace = true)
            }

            "pv" -> {
                val panel = findPanelByKey(segs.getOrNull(1)) ?: return panelNotFoundResponse()
                buildPanelDetailsCard(panel, editInPlace = true)
            }

            "ps" -> {
                val panel = findPanelByKey(segs.getOrNull(1)) ?: return panelNotFoundResponse()
                val snap = syncSinglePanel(panel)
                val reloaded = panelDao.getPanelById(panel.id) ?: panel
                buildPanelDetailsCard(
                    reloaded,
                    editInPlace = true,
                    toast = if (snap != null) "پنل همگام‌سازی شد ✅" else "خطا در اتصال به پنل ⚠️"
                )
            }

            "pe" -> {
                val panel = findPanelByKey(segs.getOrNull(1)) ?: return panelNotFoundResponse()
                buildEditPanelMenu(panel, editInPlace = true)
            }

            "pef" -> {
                val panel = findPanelByKey(segs.getOrNull(1)) ?: return panelNotFoundResponse()
                val field = segs.getOrNull(2).orEmpty()
                val prompt = when (field) {
                    "name" -> "🏷️ نام فعلی: <code>${escape(panel.name)}</code>\nنام جدید پنل را ارسال کنید:"
                    "url" -> "🌐 آدرس فعلی: <code>${escape(panel.baseUrl)}</code>\nآدرس کامل جدید (با https://) را ارسال کنید:"
                    "path" -> "📂 مسیر فعلی: <code>${escape(panel.webBasePath.ifBlank { "/" })}</code>\nمسیر جدید WebBasePath را ارسال کنید (یا <code>-</code> برای پاک کردن):"
                    "sub" -> "🔗 دامنه ساب فعلی: <code>${escape(panel.subscriptionBaseUrl.ifBlank { "خودکار" })}</code>\nدامنه لینک سابسکریپشن جدید را ارسال کنید (یا <code>-</code> برای حالت خودکار):"
                    "user" -> "👤 یوزرنیم فعلی: <code>${escape(panel.username.ifBlank { "-" })}</code>\nنام کاربری جدید پنل را ارسال کنید:"
                    "pass" -> "🔐 رمز یا توکن جدید پنل را ارسال کنید:"
                    else -> return panelNotFoundResponse()
                }
                wizardStates[chatId] = TelegramWizardState.EditPanelField(panel.id, field)
                TelegramBotResponse(
                    htmlText = "✏️ <b>ویرایش پنل «${escape(panel.name)}»</b>\n━━━━━━━━━━━━━━━━━━━━\n$prompt",
                    inlineKeyboard = listOf(listOf(TelegramInlineButton("❌ انصراف و بازگشت", "pv:${panelKey(panel.id)}"))),
                    editInPlace = true
                )
            }

            "petm" -> {
                val panel = findPanelByKey(segs.getOrNull(1)) ?: return panelNotFoundResponse()
                val pKey = panelKey(panel.id)
                val rows = PanelType.entries.chunked(2).map { pair ->
                    pair.map { t ->
                        val mark = if (panel.resolvedType() == t) "✅ " else ""
                        TelegramInlineButton("$mark${t.faName}", "pet:$pKey:${t.ordinal}")
                    }
                } + listOf(listOf(TelegramInlineButton("⬅️ بازگشت به ویرایش", "pe:$pKey")))
                TelegramBotResponse(
                    htmlText = "🎛️ <b>انتخاب نوع پنل برای «${escape(panel.name)}»</b>\nنوع فعلی: <b>${escape(panel.resolvedType().faName)}</b>",
                    inlineKeyboard = rows,
                    editInPlace = true
                )
            }

            "pet" -> {
                val panel = findPanelByKey(segs.getOrNull(1)) ?: return panelNotFoundResponse()
                val typeOrd = segs.getOrNull(2)?.toIntOrNull()
                val newType = PanelType.entries.getOrNull(typeOrd ?: -1) ?: return panelNotFoundResponse()
                val updated = panel.copy(panelType = newType.name)
                panelApiClient.invalidatePanelCache(updated.id)
                panelDao.upsertPanel(updated)
                cloudRepository?.adminSavePanelConfig(updated)
                buildEditPanelMenu(updated, editInPlace = true, toast = "نوع پنل به ${newType.faName} تغییر یافت")
            }

            "pessl" -> {
                val panel = findPanelByKey(segs.getOrNull(1)) ?: return panelNotFoundResponse()
                val updated = panel.copy(allowInsecureTls = !panel.allowInsecureTls)
                panelApiClient.invalidatePanelCache(updated.id)
                panelDao.upsertPanel(updated)
                cloudRepository?.adminSavePanelConfig(updated)
                buildEditPanelMenu(
                    updated,
                    editInPlace = true,
                    toast = if (updated.allowInsecureTls) "SSL ناامن مجاز شد" else "بررسی سخت‌گیرانه SSL فعال شد"
                )
            }

            "pdc" -> {
                val panel = findPanelByKey(segs.getOrNull(1)) ?: return panelNotFoundResponse()
                val pKey = panelKey(panel.id)
                TelegramBotResponse(
                    htmlText = buildString {
                        appendLine("🗑️ <b>تایید حذف پنل مدیریتی</b>")
                        appendLine("━━━━━━━━━━━━━━━━━━━━")
                        appendLine("آیا از حذف کامل پنل زیر مطمئن هستید؟")
                        appendLine("🖥️ نام: <b>${escape(panel.name)}</b>")
                        appendLine("🌐 آدرس: <code>${escape(panel.baseUrl)}</code>")
                    },
                    inlineKeyboard = listOf(
                        listOf(
                            TelegramInlineButton("✅ بله، حذف شود", "pdx:$pKey"),
                            TelegramInlineButton("❌ انصراف", "pv:$pKey")
                        )
                    ),
                    editInPlace = true
                )
            }

            "pdx" -> {
                val panel = findPanelByKey(segs.getOrNull(1)) ?: return panelNotFoundResponse()
                panelApiClient.invalidatePanelCache(panel.id)
                panelDao.deletePanelById(panel.id)
                cloudRepository?.adminDeletePanelConfig(panel.id)
                onSelectPanel(panelDao.getAllPanels().firstOrNull()?.id)
                buildPanelsListCard(editInPlace = true, toast = "پنل «${panel.name}» حذف شد 🗑️")
            }

            "pu" -> {
                val panel = findPanelByKey(segs.getOrNull(1)) ?: return panelNotFoundResponse()
                val page = segs.getOrNull(2)?.toIntOrNull()?.coerceAtLeast(0) ?: 0
                buildPanelUsersPageCard(panel, page, editInPlace = true)
            }

            "uc" -> {
                val panel = findPanelByKey(segs.getOrNull(1)) ?: return panelNotFoundResponse()
                wizardStates[chatId] = TelegramWizardState.AddUserUsername(panel.id)
                TelegramBotResponse(
                    htmlText = "👤 <b>ساخت کاربر روی پنل «${escape(panel.name)}»</b>\n━━━━━━━━━━━━━━━━━━━━\nلطفاً <b>نام کاربری</b> (حروف انگلیسی یا عدد) را ارسال کنید:",
                    inlineKeyboard = listOf(listOf(TelegramInlineButton("❌ انصراف", "pv:${panelKey(panel.id)}"))),
                    editInPlace = true
                )
            }

            "uv" -> {
                val entry = panelUserTokenMap[segs.getOrNull(1).orEmpty()] ?: return userNotFoundResponse()
                val panel = panelDao.getPanelById(entry.first) ?: return panelNotFoundResponse()
                buildPanelUserDetailCard(panel, entry.second, editInPlace = true)
            }

            "ur" -> {
                val entry = panelUserTokenMap[segs.getOrNull(1).orEmpty()] ?: return userNotFoundResponse()
                val panel = panelDao.getPanelById(entry.first) ?: return panelNotFoundResponse()
                val res = panelApiClient.resetUserTraffic(panel, entry.second)
                if (res.isSuccess) syncSinglePanel(panel)
                buildPanelUserDetailCard(
                    panel,
                    entry.second,
                    editInPlace = true,
                    toast = if (res.isSuccess) "حجم مصرفی ریست شد 🔄" else "خطا در ریست حجم ⚠️"
                )
            }

            "ut" -> {
                val entry = panelUserTokenMap[segs.getOrNull(1).orEmpty()] ?: return userNotFoundResponse()
                val panel = panelDao.getPanelById(entry.first) ?: return panelNotFoundResponse()
                val users = cachedUsersProvider(panel.id).ifEmpty { syncSinglePanel(panel)?.users.orEmpty() }
                val user = users.firstOrNull { it.username == entry.second } ?: return userNotFoundResponse()
                val enable = !user.status.equals("active", ignoreCase = true)
                val res = panelApiClient.togglePanelUserStatus(panel, user, enable)
                if (res.isSuccess) syncSinglePanel(panel)
                buildPanelUserDetailCard(
                    panel,
                    entry.second,
                    editInPlace = true,
                    toast = if (res.isSuccess) {
                        if (enable) "کاربر فعال شد ✅" else "کاربر غیرفعال شد ⏸️"
                    } else "خطا در تغییر وضعیت ⚠️"
                )
            }

            "ul" -> {
                val entry = panelUserTokenMap[segs.getOrNull(1).orEmpty()] ?: return userNotFoundResponse()
                val panel = panelDao.getPanelById(entry.first) ?: return panelNotFoundResponse()
                val users = cachedUsersProvider(panel.id).ifEmpty { syncSinglePanel(panel)?.users.orEmpty() }
                val user = users.firstOrNull { it.username == entry.second } ?: return userNotFoundResponse()
                val payload = user.subscriptionUrl.ifBlank { user.links.joinToString("\n") }
                if (payload.isBlank()) {
                    return TelegramBotResponse(
                        htmlText = "⚠️ این کاربر لینک اشتراک یا کانفیگ مستقیم ندارد.",
                        inlineKeyboard = listOf(listOf(TelegramInlineButton("⬅️ بازگشت", "uv:${segs.getOrNull(1)}"))),
                        callbackToast = "لینکی یافت نشد",
                        editInPlace = true
                    )
                }
                val isSub = user.subscriptionUrl.isNotBlank()
                val grantType = if (isSub) IssuedLicenseEntity.GRANT_SUBSCRIPTION else IssuedLicenseEntity.GRANT_PROFILE
                val code = LicenseManager.generateShortCode()
                val now = System.currentTimeMillis()
                val remainingDays = if (user.expireEpochSeconds > 0L) {
                    ((user.expireEpochSeconds * 1000L - now) / 86400_000L).toInt().coerceAtLeast(1)
                } else 0
                val expMs = if (user.expireEpochSeconds > 0L) user.expireEpochSeconds * 1000L else 0L
                val key = LicenseManager.encodePortableKey(
                    code = code,
                    title = "${panel.name} • ${user.username}",
                    grantType = grantType,
                    payload = payload,
                    panelName = panel.name,
                    panelUsername = user.username,
                    trafficLimitBytes = user.dataLimitBytes,
                    durationDays = remainingDays,
                    expireAtMs = expMs,
                    maxDevices = user.maxDevices
                )
                saveIssuedLicense(code, "${panel.name} • ${user.username}", grantType, payload, key, panel, user.username, user.dataLimitBytes, remainingDays, expMs, user.maxDevices)
                TelegramBotResponse(
                    htmlText = buildString {
                        appendLine("🎫 <b>لایسنس اختصاصی صادر شد!</b>")
                        appendLine("━━━━━━━━━━━━━━━━━━━━")
                        appendLine("🖥️ پنل: <b>${escape(panel.name)}</b>")
                        appendLine("👤 کاربر: <code>${escape(user.username)}</code>")
                        appendLine("🆔 کد لایسنس: <code>$code</code>")
                        appendLine("\n🔐 <b>کلید ورود بدون نیاز به جیمیل:</b>")
                        appendLine("<code>${escape(key)}</code>")
                    },
                    inlineKeyboard = listOf(listOf(TelegramInlineButton("⬅️ بازگشت به مشخصات کاربر", "uv:${segs.getOrNull(1)}"))),
                    callbackToast = "لایسنس صادر شد 🎫",
                    editInPlace = true
                )
            }

            "udc" -> {
                val tok = segs.getOrNull(1).orEmpty()
                val entry = panelUserTokenMap[tok] ?: return userNotFoundResponse()
                TelegramBotResponse(
                    htmlText = "⚠️ آیا از حذف کاربر <code>${escape(entry.second)}</code> از پنل مطمئن هستید؟",
                    inlineKeyboard = listOf(
                        listOf(
                            TelegramInlineButton("✅ بله، حذف کاربر", "udx:$tok"),
                            TelegramInlineButton("❌ انصراف", "uv:$tok")
                        )
                    ),
                    editInPlace = true
                )
            }

            "udx" -> {
                val entry = panelUserTokenMap[segs.getOrNull(1).orEmpty()] ?: return userNotFoundResponse()
                val panel = panelDao.getPanelById(entry.first) ?: return panelNotFoundResponse()
                val users = cachedUsersProvider(panel.id).ifEmpty { syncSinglePanel(panel)?.users.orEmpty() }
                val user = users.firstOrNull { it.username == entry.second } ?: return userNotFoundResponse()
                val res = panelApiClient.deleteUserOnPanel(panel, user)
                if (res.isSuccess) syncSinglePanel(panel)
                buildPanelUsersPageCard(
                    panel,
                    0,
                    editInPlace = true,
                    toast = if (res.isSuccess) "کاربر ${user.username} حذف شد 🗑️" else "خطا در حذف کاربر ⚠️"
                )
            }

            "cu" -> buildCloudUsersCard(page = segs.getOrNull(1)?.toIntOrNull()?.coerceAtLeast(0) ?: 0, editInPlace = true)

            "cuc" -> {
                val tok = segs.getOrNull(1).orEmpty()
                val entry = cloudUserTokenMap[tok] ?: return TelegramBotResponse(
                    htmlText = "❌ حساب کاربری یافت نشد.",
                    inlineKeyboard = backHomeKeyboard(),
                    editInPlace = true
                )
                TelegramBotResponse(
                    htmlText = buildString {
                        appendLine("🧹 <b>تایید پاکسازی کامل سرورهای کاربر ابر</b>")
                        appendLine("━━━━━━━━━━━━━━━━━━━━")
                        appendLine("📧 ایمیل: <code>${escape(entry.second.ifBlank { entry.first })}</code>")
                        appendLine("تمام سرورها، اشتراک‌ها و حواله‌های ابری این کاربر حذف می‌شوند و با سینک مجدد دیگر برنمی‌گردند.")
                    },
                    inlineKeyboard = listOf(
                        listOf(
                            TelegramInlineButton("✅ بله، پاکسازی کامل شود", "cux:$tok"),
                            TelegramInlineButton("❌ انصراف", "cu:0")
                        )
                    ),
                    editInPlace = true
                )
            }

            "cux" -> {
                val entry = cloudUserTokenMap[segs.getOrNull(1).orEmpty()] ?: return TelegramBotResponse(
                    htmlText = "❌ حساب کاربری یافت نشد.",
                    inlineKeyboard = backHomeKeyboard(),
                    editInPlace = true
                )
                val res = cloudRepository?.adminClearAllUserConfigs(entry.first, entry.second.takeIf { it.isNotBlank() })
                if (res == null) {
                    return TelegramBotResponse(
                        htmlText = "⚠️ فضای ابری متصل نیست.",
                        inlineKeyboard = listOf(listOf(TelegramInlineButton("⬅️ بازگشت", "cu:0"))),
                        editInPlace = true
                    )
                }
                res.fold(
                    onSuccess = { count ->
                        TelegramBotResponse(
                            htmlText = "✅ <b>پاکسازی کامل انجام شد!</b>\n━━━━━━━━━━━━━━━━━━━━\n📧 اکانت: <code>${escape(entry.second.ifBlank { entry.first })}</code>\n🗑️ تعداد موارد حذف‌شده: <b>$count</b>\nبا زدن Sync روی گوشی کاربر، سرورهای قبلی نیز پاک می‌شوند.",
                            inlineKeyboard = listOf(
                                listOf(TelegramInlineButton("⬅️ بازگشت به کاربران ابر", "cu:0")),
                                listOf(TelegramInlineButton("🏠 منوی اصلی", "m:main"))
                            ),
                            callbackToast = "$count مورد پاکسازی شد ✅",
                            editInPlace = true
                        )
                    },
                    onFailure = { err ->
                        TelegramBotResponse(
                            htmlText = "❌ خطا در پاکسازی: ${escape(err.localizedMessage ?: "ناموفق")}",
                            inlineKeyboard = listOf(listOf(TelegramInlineButton("⬅️ بازگشت", "cu:0"))),
                            editInPlace = true
                        )
                    }
                )
            }

            "w" -> handleWizardCallback(chatId, segs.drop(1))

            else -> buildMainDashboard(editInPlace = true)
        }
    }

    private suspend fun handleWizardCallback(chatId: Long, args: List<String>): TelegramBotResponse {
        val kind = args.firstOrNull().orEmpty()
        val valStr = args.getOrNull(1).orEmpty()
        val state = wizardStates[chatId] ?: return buildMainDashboard(editInPlace = true, toast = "نشست منقضی شد")

        return when {
            kind == "pt" && state is TelegramWizardState.AddPanelType -> {
                val type = runCatching { PanelType.valueOf(valStr) }.getOrDefault(PanelType.AUTO_DETECT)
                wizardStates[chatId] = TelegramWizardState.AddPanelAuthMode(state.name, state.baseUrl, type)
                TelegramBotResponse(
                    htmlText = "🔐 <b>افزودن پنل «${escape(state.name)}» (مرحله ۴ از ۵)</b>\nنوع انتخابی: <b>${escape(type.faName)}</b>\nروش احراز هویت پنل را انتخاب کنید:",
                    inlineKeyboard = listOf(
                        listOf(
                            TelegramInlineButton("👤 یوزرنیم و رمز عبور", "w:auth:PASS"),
                            TelegramInlineButton("🔑 توکن Bearer API", "w:auth:TOK")
                        ),
                        listOf(TelegramInlineButton("❌ انصراف", "m:cancel"))
                    ),
                    editInPlace = true
                )
            }

            kind == "auth" && state is TelegramWizardState.AddPanelAuthMode -> {
                if (valStr == "TOK") {
                    wizardStates[chatId] = TelegramWizardState.AddPanelSecret(
                        name = state.name,
                        baseUrl = state.baseUrl,
                        panelType = state.panelType,
                        authMode = PanelAuthMode.API_TOKEN,
                        username = ""
                    )
                    TelegramBotResponse(
                        htmlText = "🔑 لطفاً <b>API Token (Bearer)</b> پنل را ارسال کنید:",
                        inlineKeyboard = cancelKeyboard(),
                        editInPlace = true
                    )
                } else {
                    wizardStates[chatId] = TelegramWizardState.AddPanelUsername(state.name, state.baseUrl, state.panelType)
                    TelegramBotResponse(
                        htmlText = "👤 لطفاً <b>نام کاربری ادمین پنل</b> را ارسال کنید:",
                        inlineKeyboard = cancelKeyboard(),
                        editInPlace = true
                    )
                }
            }

            kind == "gb" && state is TelegramWizardState.AddUserGb -> {
                val gb = valStr.toDoubleOrNull() ?: 0.0
                promptAddUserDays(chatId, state.panelId, state.username, gb, editInPlace = true)
            }

            kind == "day" && state is TelegramWizardState.AddUserDays -> {
                val days = valStr.toIntOrNull() ?: 30
                promptAddUserDevices(chatId, state.panelId, state.username, state.gb, days, editInPlace = true)
            }

            kind == "dev" && state is TelegramWizardState.AddUserDevices -> {
                val devices = valStr.toIntOrNull() ?: 1
                wizardStates.remove(chatId)
                executeProvisionOnPanel(state.panelId, state.username, state.gb, state.days, devices, editInPlace = true)
            }

            kind == "gb" && state is TelegramWizardState.QuickLicenseGb -> {
                val gb = valStr.toDoubleOrNull() ?: 0.0
                wizardStates[chatId] = TelegramWizardState.QuickLicenseDays(state.title, gb)
                TelegramBotResponse(
                    htmlText = "⏳ <b>مدت اعتبار لایسنس «${escape(state.title)}» (مرحله ۳ از ۴)</b>\nمدت روز را انتخاب کنید یا عدد تایپ کنید:",
                    inlineKeyboard = daysPresetKeyboard() + cancelKeyboard(),
                    editInPlace = true
                )
            }

            kind == "day" && state is TelegramWizardState.QuickLicenseDays -> {
                val days = valStr.toIntOrNull() ?: 30
                wizardStates[chatId] = TelegramWizardState.QuickLicenseDevices(state.title, state.gb, days)
                TelegramBotResponse(
                    htmlText = "📱 <b>سقف دستگاه مجاز (مرحله ۴ از ۴)</b>\nتعداد کاربر همزمان را انتخاب کنید:",
                    inlineKeyboard = devicesPresetKeyboard() + cancelKeyboard(),
                    editInPlace = true
                )
            }

            kind == "dev" && state is TelegramWizardState.QuickLicenseDevices -> {
                val dev = valStr.toIntOrNull() ?: 1
                wizardStates[chatId] = TelegramWizardState.QuickLicensePayload(state.title, state.gb, state.days, dev)
                TelegramBotResponse(
                    htmlText = "🔗 لطفاً <b>لینک سابسکریپشن</b> یا <b>کانفیگ VLESS/VMess/Trojan</b> را ارسال کنید:",
                    inlineKeyboard = cancelKeyboard(),
                    editInPlace = true
                )
            }

            else -> buildMainDashboard(editInPlace = true)
        }
    }

    private suspend fun handleWizardText(
        chatId: Long,
        state: TelegramWizardState,
        text: String
    ): TelegramBotResponse {
        val cleaned = text.trim()
        return when (state) {
            is TelegramWizardState.AddPanelName -> {
                wizardStates[chatId] = TelegramWizardState.AddPanelUrl(cleaned.take(80))
                TelegramBotResponse(
                    htmlText = "🌐 <b>آدرس پنل «${escape(cleaned)}» (مرحله ۲ از ۵)</b>\nآدرس کامل پنل را با <code>https://</code> ارسال کنید:\nمثال: <code>https://sub.domain.com:2053</code>",
                    inlineKeyboard = cancelKeyboard()
                )
            }

            is TelegramWizardState.AddPanelUrl -> {
                val normalizedUrl = normalizeHttpUrl(cleaned) ?: return TelegramBotResponse(
                    htmlText = "⚠️ آدرس نامعتبر است! لطفاً آدرس دقیق پنل را وارد کنید (مثلاً <code>https://panel.example.com</code>):",
                    inlineKeyboard = cancelKeyboard()
                )
                wizardStates[chatId] = TelegramWizardState.AddPanelType(state.name, normalizedUrl)
                val rows = PanelType.entries.chunked(2).map { pair ->
                    pair.map { TelegramInlineButton("🖥️ ${it.faName}", "w:pt:${it.name}") }
                } + cancelKeyboard()
                TelegramBotResponse(
                    htmlText = "🎛️ <b>انتخاب نوع پنل (مرحله ۳ از ۵)</b>\nنوع پنل <b>${escape(state.name)}</b> را انتخاب کنید:",
                    inlineKeyboard = rows
                )
            }

            is TelegramWizardState.AddPanelType -> {
                TelegramBotResponse(
                    htmlText = "لطفاً نوع پنل را از دکمه‌های شیشه‌ای زیر انتخاب کنید:",
                    inlineKeyboard = PanelType.entries.chunked(2).map { pair ->
                        pair.map { TelegramInlineButton("🖥️ ${it.faName}", "w:pt:${it.name}") }
                    } + cancelKeyboard()
                )
            }

            is TelegramWizardState.AddPanelAuthMode -> {
                TelegramBotResponse(
                    htmlText = "روش احراز هویت را از دکمه‌های زیر انتخاب کنید:",
                    inlineKeyboard = listOf(
                        listOf(
                            TelegramInlineButton("👤 یوزرنیم و رمز عبور", "w:auth:PASS"),
                            TelegramInlineButton("🔑 توکن Bearer API", "w:auth:TOK")
                        )
                    ) + cancelKeyboard()
                )
            }

            is TelegramWizardState.AddPanelUsername -> {
                wizardStates[chatId] = TelegramWizardState.AddPanelSecret(
                    name = state.name,
                    baseUrl = state.baseUrl,
                    panelType = state.panelType,
                    authMode = PanelAuthMode.PASSWORD,
                    username = cleaned
                )
                TelegramBotResponse(
                    htmlText = "🔑 اکنون <b>رمز عبور (Password)</b> پنل را ارسال کنید:",
                    inlineKeyboard = cancelKeyboard()
                )
            }

            is TelegramWizardState.AddPanelSecret -> {
                wizardStates.remove(chatId)
                val allowInsecure = cleaned.endsWith(" --insecure", ignoreCase = true)
                val secretClean = cleaned.removeSuffix(" --insecure").trim()
                val newPanel = PanelAccountEntity(
                    id = UUID.randomUUID().toString(),
                    name = state.name,
                    panelType = state.panelType.name,
                    baseUrl = state.baseUrl,
                    authMode = state.authMode.name,
                    username = state.username,
                    secret = secretClean,
                    webBasePath = panelApiClient.extractSubPath(state.baseUrl),
                    allowInsecureTls = allowInsecure
                )
                panelDao.upsertPanel(newPanel)
                cloudRepository?.adminSavePanelConfig(newPanel)
                onSelectPanel(newPanel.id)
                syncSinglePanel(newPanel)
                val reloaded = panelDao.getPanelById(newPanel.id) ?: newPanel
                buildPanelDetailsCard(reloaded, editInPlace = false)
            }

            is TelegramWizardState.EditPanelField -> {
                wizardStates.remove(chatId)
                val panel = panelDao.getPanelById(state.panelId) ?: return panelNotFoundResponse()
                val updated = applyPanelFieldUpdate(panel, state.field, cleaned)
                    ?: return TelegramBotResponse(
                        htmlText = "❌ مقدار واردشده برای این فیلد معتبر نیست.",
                        inlineKeyboard = listOf(listOf(TelegramInlineButton("⬅️ بازگشت", "pe:${panelKey(panel.id)}")))
                    )
                panelApiClient.invalidatePanelCache(updated.id)
                panelDao.upsertPanel(updated)
                cloudRepository?.adminSavePanelConfig(updated)
                syncSinglePanel(updated)
                val reloaded = panelDao.getPanelById(updated.id) ?: updated
                buildPanelDetailsCard(reloaded, editInPlace = false)
            }

            is TelegramWizardState.AddUserUsername -> {
                val safeUser = cleaned.replace(Regex("[^a-zA-Z0-9_.-]"), "")
                if (safeUser.length < 2) {
                    return TelegramBotResponse(
                        htmlText = "⚠️ نام کاربری باید حداقل ۲ کاراکتر انگلیسی یا عدد باشد. دوباره ارسال کنید:",
                        inlineKeyboard = cancelKeyboard()
                    )
                }
                wizardStates[chatId] = TelegramWizardState.AddUserGb(state.panelId, safeUser)
                TelegramBotResponse(
                    htmlText = "📦 <b>تعیین حجم برای <code>${escape(safeUser)}</code></b>\nاز دکمه‌های زیر انتخاب کنید یا عدد دلخواه (به گیگابایت، مثلاً <code>25</code>) بفرستید:",
                    inlineKeyboard = gbPresetKeyboard() + cancelKeyboard()
                )
            }

            is TelegramWizardState.AddUserGb -> {
                val gb = cleaned.toDoubleOrNull() ?: return TelegramBotResponse(
                    htmlText = "⚠️ لطفاً عدد حجم (GB) را وارد کنید یا از دکمه‌ها استفاده نمایید:",
                    inlineKeyboard = gbPresetKeyboard() + cancelKeyboard()
                )
                promptAddUserDays(chatId, state.panelId, state.username, gb, editInPlace = false)
            }

            is TelegramWizardState.AddUserDays -> {
                val days = cleaned.toIntOrNull() ?: return TelegramBotResponse(
                    htmlText = "⚠️ لطفاً تعداد روز را به صورت عدد وارد کنید:",
                    inlineKeyboard = daysPresetKeyboard() + cancelKeyboard()
                )
                promptAddUserDevices(chatId, state.panelId, state.username, state.gb, days, editInPlace = false)
            }

            is TelegramWizardState.AddUserDevices -> {
                val dev = cleaned.toIntOrNull() ?: return TelegramBotResponse(
                    htmlText = "⚠️ لطفاً تعداد دستگاه مجاز را به صورت عدد وارد کنید:",
                    inlineKeyboard = devicesPresetKeyboard() + cancelKeyboard()
                )
                wizardStates.remove(chatId)
                executeProvisionOnPanel(state.panelId, state.username, state.gb, state.days, dev, editInPlace = false)
            }

            is TelegramWizardState.QuickLicenseTitle -> {
                wizardStates[chatId] = TelegramWizardState.QuickLicenseGb(cleaned.take(80))
                TelegramBotResponse(
                    htmlText = "📦 <b>حجم لایسنس «${escape(cleaned)}» (مرحله ۲ از ۴)</b>\nحجم را انتخاب کنید:",
                    inlineKeyboard = gbPresetKeyboard() + cancelKeyboard()
                )
            }

            is TelegramWizardState.QuickLicenseGb -> {
                val gb = cleaned.toDoubleOrNull() ?: 0.0
                wizardStates[chatId] = TelegramWizardState.QuickLicenseDays(state.title, gb)
                TelegramBotResponse(
                    htmlText = "⏳ <b>مدت اعتبار (مرحله ۳ از ۴)</b>:",
                    inlineKeyboard = daysPresetKeyboard() + cancelKeyboard()
                )
            }

            is TelegramWizardState.QuickLicenseDays -> {
                val days = cleaned.toIntOrNull() ?: 30
                wizardStates[chatId] = TelegramWizardState.QuickLicenseDevices(state.title, state.gb, days)
                TelegramBotResponse(
                    htmlText = "📱 <b>سقف دستگاه مجاز (مرحله ۴ از ۴)</b>:",
                    inlineKeyboard = devicesPresetKeyboard() + cancelKeyboard()
                )
            }

            is TelegramWizardState.QuickLicenseDevices -> {
                val dev = cleaned.toIntOrNull() ?: 1
                wizardStates[chatId] = TelegramWizardState.QuickLicensePayload(state.title, state.gb, state.days, dev)
                TelegramBotResponse(
                    htmlText = "🔗 لطفاً لینک ساب یا کانفیگ را ارسال کنید:",
                    inlineKeyboard = cancelKeyboard()
                )
            }

            is TelegramWizardState.QuickLicensePayload -> {
                wizardStates.remove(chatId)
                issueStandaloneLicenseCard(state.title, state.gb, state.days, state.devices, cleaned)
            }
        }
    }

    private fun promptAddUserDays(
        chatId: Long,
        panelId: String,
        username: String,
        gb: Double,
        editInPlace: Boolean
    ): TelegramBotResponse {
        wizardStates[chatId] = TelegramWizardState.AddUserDays(panelId, username, gb)
        val gbStr = if (gb <= 0.0) "نامحدود" else "${gb.toInt().takeIf { it.toDouble() == gb } ?: gb} GB"
        return TelegramBotResponse(
            htmlText = "⏳ <b>مدت اعتبار برای <code>${escape(username)}</code></b> (حجم: <b>$gbStr</b>)\nمدت زمان را انتخاب یا عدد روز را تایپ کنید:",
            inlineKeyboard = daysPresetKeyboard() + cancelKeyboard(),
            editInPlace = editInPlace
        )
    }

    private fun promptAddUserDevices(
        chatId: Long,
        panelId: String,
        username: String,
        gb: Double,
        days: Int,
        editInPlace: Boolean
    ): TelegramBotResponse {
        wizardStates[chatId] = TelegramWizardState.AddUserDevices(panelId, username, gb, days)
        return TelegramBotResponse(
            htmlText = "📱 <b>تعداد کاربر همزمان برای <code>${escape(username)}</code></b>\nسقف اتصال را انتخاب کنید:",
            inlineKeyboard = devicesPresetKeyboard() + cancelKeyboard(),
            editInPlace = editInPlace
        )
    }

    private suspend fun executeProvisionOnPanel(
        panelId: String,
        username: String,
        gb: Double,
        days: Int,
        devices: Int,
        editInPlace: Boolean
    ): TelegramBotResponse {
        val panel = panelDao.getPanelById(panelId) ?: return panelNotFoundResponse()
        val res = panelApiClient.createUserOnPanel(
            panel,
            CreatePanelUserRequest(
                username = username,
                dataLimitGb = gb,
                durationDays = days,
                maxDevices = devices
            )
        )
        return res.fold(
            onSuccess = { created ->
                syncSinglePanel(panel)
                val sub = created.subscriptionUrl.ifBlank { created.directLinks.firstOrNull().orEmpty() }
                val grantType = if (created.subscriptionUrl.isNotBlank()) {
                    IssuedLicenseEntity.GRANT_SUBSCRIPTION
                } else {
                    IssuedLicenseEntity.GRANT_PROFILE
                }
                val code = LicenseManager.generateShortCode()
                val portable = LicenseManager.encodePortableKey(
                    code = code,
                    title = "${panel.name} • ${created.username}",
                    grantType = grantType,
                    payload = sub,
                    panelName = panel.name,
                    panelUsername = created.username,
                    trafficLimitBytes = created.dataLimitBytes,
                    durationDays = days,
                    expireAtMs = created.expireAtMs,
                    maxDevices = devices
                )
                saveIssuedLicense(
                    code = code,
                    title = "${panel.name} • ${created.username}",
                    grantType = grantType,
                    payload = sub,
                    portableKey = portable,
                    panel = panel,
                    panelUsername = created.username,
                    dataLimitBytes = created.dataLimitBytes,
                    durationDays = days,
                    expireAtMs = created.expireAtMs,
                    maxDevices = devices
                )
                TelegramBotResponse(
                    htmlText = buildString {
                        appendLine("✅ <b>اکانت با موفقیت ساخته شد!</b>")
                        appendLine("━━━━━━━━━━━━━━━━━━━━")
                        appendLine("🖥️ پنل: <b>${escape(panel.name)}</b>")
                        appendLine("👤 نام کاربری: <code>${escape(created.username)}</code>")
                        appendLine("📦 حجم: <b>${if (gb <= 0.0) "نامحدود" else "$gb GB"}</b> • ⏳ <b>${if (days <= 0) "نامحدود" else "$days روز"}</b> • 📱 <b>${if (devices <= 0) "نامحدود" else "$devices دستگاه"}</b>")
                        if (sub.isNotBlank()) {
                            appendLine("\n🔗 <b>لینک اشتراک:</b>\n<code>${escape(sub)}</code>")
                        }
                        appendLine("\n🎫 کد ابری: <code>$code</code>")
                        appendLine("🔐 <b>کلید ورود بدون جیمیل اورکانت:</b>\n<code>${escape(portable)}</code>")
                    },
                    inlineKeyboard = listOf(
                        listOf(
                            TelegramInlineButton("➕ ساخت کاربر دیگر", "uc:${panelKey(panel.id)}"),
                            TelegramInlineButton("🖥️ جزئیات پنل", "pv:${panelKey(panel.id)}")
                        ),
                        listOf(TelegramInlineButton("🏠 منوی اصلی", "m:main"))
                    ),
                    editInPlace = editInPlace
                )
            },
            onFailure = { err ->
                TelegramBotResponse(
                    htmlText = "❌ <b>خطا در ساخت کاربر روی پنل</b>\n${escape(err.localizedMessage ?: "خطای ناشناخته")}",
                    inlineKeyboard = listOf(
                        listOf(TelegramInlineButton("🔄 تلاش مجدد", "uc:${panelKey(panel.id)}")),
                        listOf(TelegramInlineButton("🏠 منوی اصلی", "m:main"))
                    ),
                    editInPlace = editInPlace
                )
            }
        )
    }

    private suspend fun handleAddPanelSlash(chatId: Long, parts: List<String>): TelegramBotResponse {
        if (parts.size == 1) {
            wizardStates[chatId] = TelegramWizardState.AddPanelName(chatId)
            return TelegramBotResponse(
                htmlText = "➕ <b>افزودن پنل جدید (مرحله ۱ از ۵)</b>\nنام نمایشی پنل را وارد کنید:",
                inlineKeyboard = cancelKeyboard()
            )
        }
        if (parts.size < 5) {
            return TelegramBotResponse(
                htmlText = "❌ فرمت: <code>/addpanel نام URL یوزر رمز [نوع]</code>",
                inlineKeyboard = backHomeKeyboard()
            )
        }
        val name = parts[1]
        val url = normalizeHttpUrl(parts[2]) ?: return TelegramBotResponse(
            htmlText = "❌ آدرس URL پنل معتبر نیست.",
            inlineKeyboard = backHomeKeyboard()
        )
        val user = parts[3]
        val secret = parts[4]
        val type = parts.getOrNull(5)?.let { rawType ->
            PanelType.entries.firstOrNull {
                it.name.equals(rawType, true) || it.displayName.equals(rawType, true)
            }
        } ?: PanelType.AUTO_DETECT

        val panel = PanelAccountEntity(
            id = UUID.randomUUID().toString(),
            name = name,
            panelType = type.name,
            baseUrl = url,
            authMode = if (user == "-") PanelAuthMode.API_TOKEN.name else PanelAuthMode.PASSWORD.name,
            username = if (user == "-") "" else user,
            secret = secret,
            webBasePath = panelApiClient.extractSubPath(url)
        )
        panelDao.upsertPanel(panel)
        cloudRepository?.adminSavePanelConfig(panel)
        syncSinglePanel(panel)
        return buildPanelDetailsCard(panelDao.getPanelById(panel.id) ?: panel, editInPlace = false)
    }

    private suspend fun handleEditPanelSlash(parts: List<String>): TelegramBotResponse {
        if (parts.size < 4) {
            return TelegramBotResponse(
                htmlText = "❌ فرمت: <code>/editpanel شماره_پنل فیلد مقدار</code>\nفیلدها: <code>name | url | path | sub | user | pass | type | ssl</code>",
                inlineKeyboard = backHomeKeyboard()
            )
        }
        val idx = (parts[1].toIntOrNull() ?: 1) - 1
        val panel = panelDao.getAllPanels().getOrNull(idx) ?: return panelNotFoundResponse()
        val field = parts[2].lowercase()
        val value = parts.drop(3).joinToString(" ")
        val updated = applyPanelFieldUpdate(panel, field, value) ?: return TelegramBotResponse(
            htmlText = "❌ فیلد یا مقدار واردشده نامعتبر است.",
            inlineKeyboard = listOf(listOf(TelegramInlineButton("✏️ منوی ویرایش پنل", "pe:${panelKey(panel.id)}")))
        )
        panelApiClient.invalidatePanelCache(updated.id)
        panelDao.upsertPanel(updated)
        cloudRepository?.adminSavePanelConfig(updated)
        syncSinglePanel(updated)
        return buildPanelDetailsCard(panelDao.getPanelById(updated.id) ?: updated, editInPlace = false)
    }

    private suspend fun handleDeletePanelSlash(parts: List<String>): TelegramBotResponse {
        if (parts.size < 2) {
            return TelegramBotResponse(
                htmlText = "❌ فرمت: <code>/delpanel شماره_پنل</code>",
                inlineKeyboard = backHomeKeyboard()
            )
        }
        val idx = (parts[1].toIntOrNull() ?: 1) - 1
        val panel = panelDao.getAllPanels().getOrNull(idx) ?: return panelNotFoundResponse()
        val pKey = panelKey(panel.id)
        return TelegramBotResponse(
            htmlText = "🗑️ آیا از حذف پنل <b>${escape(panel.name)}</b> مطمئن هستید؟",
            inlineKeyboard = listOf(
                listOf(
                    TelegramInlineButton("✅ بله، حذف شود", "pdx:$pKey"),
                    TelegramInlineButton("❌ انصراف", "pv:$pKey")
                )
            )
        )
    }

    private suspend fun handleNewUserSlash(chatId: Long, parts: List<String>): TelegramBotResponse {
        if (parts.size == 1) return buildSelectPanelForNewUserCard(editInPlace = false)
        if (parts.size < 5) {
            return TelegramBotResponse(
                htmlText = "❌ فرمت صحیح: <code>/new شماره_پنل نام حجمGB روز [دستگاه]</code>\nمثال: <code>/new 1 reza 30 30 2</code>",
                inlineKeyboard = backHomeKeyboard()
            )
        }
        val idx = (parts[1].toIntOrNull() ?: 1) - 1
        val panel = panelDao.getAllPanels().getOrNull(idx) ?: return panelNotFoundResponse()
        val uname = parts[2]
        val gb = parts[3].toDoubleOrNull() ?: 0.0
        val days = parts[4].toIntOrNull() ?: 30
        val dev = parts.getOrNull(5)?.toIntOrNull() ?: 1
        return executeProvisionOnPanel(panel.id, uname, gb, days, dev, editInPlace = false)
    }

    private suspend fun handleInspectUserSlash(parts: List<String>): TelegramBotResponse {
        if (parts.size < 3) {
            return TelegramBotResponse("❌ فرمت: <code>/user شماره_پنل نام_کاربری</code>", backHomeKeyboard())
        }
        val idx = (parts[1].toIntOrNull() ?: 1) - 1
        val panel = panelDao.getAllPanels().getOrNull(idx) ?: return panelNotFoundResponse()
        syncSinglePanel(panel)
        return buildPanelUserDetailCard(panel, parts[2], editInPlace = false)
    }

    private suspend fun handleResetUserSlash(parts: List<String>): TelegramBotResponse {
        if (parts.size < 3) {
            return TelegramBotResponse("❌ فرمت: <code>/reset شماره_پنل نام_کاربری</code>", backHomeKeyboard())
        }
        val idx = (parts[1].toIntOrNull() ?: 1) - 1
        val panel = panelDao.getAllPanels().getOrNull(idx) ?: return panelNotFoundResponse()
        return panelApiClient.resetUserTraffic(panel, parts[2]).fold(
            onSuccess = {
                syncSinglePanel(panel)
                TelegramBotResponse(
                    "✅ حجم کاربر <code>${escape(parts[2])}</code> در پنل <b>${escape(panel.name)}</b> ریست شد.",
                    listOf(listOf(TelegramInlineButton("🖥️ مشاهده پنل", "pv:${panelKey(panel.id)}")))
                )
            },
            onFailure = {
                TelegramBotResponse("❌ خطا: ${escape(it.localizedMessage ?: "ناموفق")}", backHomeKeyboard())
            }
        )
    }

    private suspend fun handleLicenseSlash(parts: List<String>): TelegramBotResponse {
        if (parts.size < 6) {
            return TelegramBotResponse("❌ فرمت: <code>/license عنوان GB روز دستگاه لینک</code>", backHomeKeyboard())
        }
        val title = parts[1]
        val gb = parts[2].toDoubleOrNull() ?: 0.0
        val days = parts[3].toIntOrNull() ?: 30
        val devices = parts[4].toIntOrNull() ?: 1
        val link = parts.drop(5).joinToString(" ")
        return issueStandaloneLicenseCard(title, gb, days, devices, link)
    }

    private suspend fun handleWipeCloudUserSlash(parts: List<String>): TelegramBotResponse {
        if (parts.size < 2) {
            return buildCloudUsersCard(page = 0, editInPlace = false)
        }
        val repo = cloudRepository ?: return TelegramBotResponse("⚠️ فضای ابری متصل نیست.", backHomeKeyboard())
        val email = parts[1].trim().lowercase()
        val account = repo.findUserByEmail(email)
            ?: return TelegramBotResponse("❌ کاربری با ایمیل <code>${escape(email)}</code> یافت نشد.", backHomeKeyboard())
        val tok = shortToken(account.userId)
        cloudUserTokenMap[tok] = account.userId to email
        return TelegramBotResponse(
            htmlText = "🧹 آیا تمام سرورها و اشتراک‌های اختصاصی <code>${escape(email)}</code> پاکسازی کامل شوند؟",
            inlineKeyboard = listOf(
                listOf(
                    TelegramInlineButton("✅ بله، پاکسازی کامل", "cux:$tok"),
                    TelegramInlineButton("❌ انصراف", "cu:0")
                )
            )
        )
    }

    // --- UI Builders ---

    private suspend fun buildMainDashboard(editInPlace: Boolean, toast: String? = null): TelegramBotResponse {
        val panels = panelDao.getAllPanels()
        val onlineCount = panels.count { it.lastStatusOk }
        val activeUsers = panels.sumOf { it.activeUsers }
        val onlineUsers = panels.sumOf { it.onlineUsers }
        val licCount = licenseDao.getAllLicenses().size
        val text = buildString {
            appendLine("💎 <b>مرکز مدیریت شیشه‌ای ربات اورکانت</b>")
            appendLine("━━━━━━━━━━━━━━━━━━━━")
            appendLine("🖥️ پنل‌های متصل: <b>${panels.size}</b> (🟢 $onlineCount آنلاین)")
            appendLine("👥 کاربران فعال: <b>$activeUsers</b> (⚡ $onlineUsers آنلاین)")
            appendLine("🎫 لایسنس‌های صادرشده: <b>$licCount</b>")
            appendLine("\nاز دکمه‌های شیشه‌ای زیر بخش موردنظر را انتخاب کنید:")
        }
        return TelegramBotResponse(
            htmlText = text,
            inlineKeyboard = mainMenuKeyboard(panels.size),
            callbackToast = toast,
            editInPlace = editInPlace
        )
    }

    private suspend fun buildPanelsListCard(editInPlace: Boolean, toast: String? = null): TelegramBotResponse {
        val all = panelDao.getAllPanels()
        val text = if (all.isEmpty()) {
            "🖥️ <b>فهرست پنل‌های مدیریت</b>\n━━━━━━━━━━━━━━━━━━━━\nهنوز هیچ پنلی متصل نیست. با دکمه زیر اولین پنل خود را اضافه کنید:"
        } else {
            buildString {
                appendLine("🖥️ <b>فهرست پنل‌های متصل (${all.size} پنل)</b>")
                appendLine("━━━━━━━━━━━━━━━━━━━━")
                all.forEachIndexed { idx, p ->
                    val dot = if (p.lastStatusOk) "🟢" else "🔴"
                    appendLine("${idx + 1}. $dot <b>${escape(p.name)}</b> • <i>${escape(p.resolvedType().faName)}</i>")
                    appendLine("   👥 ${p.activeUsers}/${p.totalUsers} فعال (⚡ ${p.onlineUsers} آنلاین) | 📊 ${LicenseManager.formatBytes(p.usedTrafficBytes)}")
                }
                appendLine("\nبرای مشاهده مشخصات کامل، ویرایش یا مدیریت کاربران، روی پنل کلیک کنید:")
            }
        }
        val panelButtons = all.map { p ->
            val dot = if (p.lastStatusOk) "🟢" else "🔴"
            val label = "$dot ${p.name} • ${p.resolvedType().faName} (${p.activeUsers}/${p.totalUsers})"
            listOf(TelegramInlineButton(label.take(46), "pv:${panelKey(p.id)}"))
        }
        val footer = listOf(
            listOf(
                TelegramInlineButton("➕ افزودن پنل جدید", "m:addp"),
                TelegramInlineButton("🔄 بروزرسانی همه پنل‌ها", "m:syncall")
            ),
            listOf(TelegramInlineButton("🏠 بازگشت به منوی اصلی", "m:main"))
        )
        return TelegramBotResponse(
            htmlText = text,
            inlineKeyboard = panelButtons + footer,
            callbackToast = toast,
            editInPlace = editInPlace
        )
    }

    private fun buildPanelDetailsCard(
        p: PanelAccountEntity,
        editInPlace: Boolean,
        toast: String? = null
    ): TelegramBotResponse {
        val pKey = panelKey(p.id)
        val inbounds = cachedInboundsProvider(p.id)
        val statusLabel = if (p.lastStatusOk) "🟢 آنلاین و متصل" else "🔴 آفلاین / خطا"
        val ramText = if (p.memTotalBytes > 0L) {
            "${LicenseManager.formatBytes(p.memUsedBytes)} از ${LicenseManager.formatBytes(p.memTotalBytes)}"
        } else "نامشخص"
        val text = buildString {
            appendLine("🖥️ <b>مشخصات کامل پنل: ${escape(p.name)}</b>")
            appendLine("━━━━━━━━━━━━━━━━━━━━")
            appendLine("📡 وضعیت: <b>$statusLabel</b>")
            appendLine("🎛️ نوع پنل: <b>${escape(p.resolvedType().faName)}</b>")
            appendLine("🌐 آدرس: <code>${escape(p.baseUrl)}</code>")
            if (p.webBasePath.isNotBlank()) appendLine("📂 مسیر: <code>${escape(p.webBasePath)}</code>")
            if (p.subscriptionBaseUrl.isNotBlank()) appendLine("🔗 دامنه ساب: <code>${escape(p.subscriptionBaseUrl)}</code>")
            appendLine("🔐 امنیت SSL: ${if (p.allowInsecureTls) "🔓 Self-Signed مجاز" else "🛡️ تایید سخت‌گیرانه SSL"}")
            appendLine("👤 ادمین: <code>${escape(p.username.ifBlank { "API Token" })}</code>")
            appendLine("\n📊 <b>منابع و آمار زنده:</b>")
            appendLine("⚡ پردازنده (CPU): <b>${p.cpuPercent.roundToInt()}%</b> | 🧠 رم: <b>$ramText</b>")
            appendLine("👥 کاربران: <b>${p.totalUsers}</b> کل • <b>${p.activeUsers}</b> فعال • <b>${p.onlineUsers}</b> آنلاین")
            appendLine("📦 ترافیک مصرفی: <b>${LicenseManager.formatBytes(p.usedTrafficBytes)}</b>")
            if (p.allocatedTrafficBytes > 0L) {
                appendLine("📈 مجموع حجم تخصیصی: <b>${LicenseManager.formatBytes(p.allocatedTrafficBytes)}</b>")
            }
            if (inbounds.isNotEmpty()) {
                appendLine("🔌 اینباندها (${inbounds.size}): " + inbounds.take(4).joinToString(" • ") { "${it.protocol.uppercase()}:${it.port}" })
            }
            if (!p.lastStatusOk && p.lastError.isNotBlank()) {
                appendLine("\n⚠️ <b>آخرین خطا:</b> <i>${escape(p.lastError.take(160))}</i>")
            }
        }
        val rows = listOf(
            listOf(
                TelegramInlineButton("🔄 همگام‌سازی زنده پنل", "ps:$pKey"),
                TelegramInlineButton("👥 لیست کاربران (${p.totalUsers})", "pu:$pKey:0")
            ),
            listOf(
                TelegramInlineButton("➕ ساخت کاربر جدید", "uc:$pKey"),
                TelegramInlineButton("✏️ ویرایش و تغییر پنل", "pe:$pKey")
            ),
            listOf(
                TelegramInlineButton("🗑️ حذف کامل پنل", "pdc:$pKey")
            ),
            listOf(
                TelegramInlineButton("⬅️ فهرست پنل‌ها", "m:panels"),
                TelegramInlineButton("🏠 منوی اصلی", "m:main")
            )
        )
        return TelegramBotResponse(text, rows, callbackToast = toast, editInPlace = editInPlace)
    }

    private fun buildEditPanelMenu(
        p: PanelAccountEntity,
        editInPlace: Boolean,
        toast: String? = null
    ): TelegramBotResponse {
        val pKey = panelKey(p.id)
        val sslState = if (p.allowInsecureTls) "روشن 🔓" else "خاموش 🛡️"
        return TelegramBotResponse(
            htmlText = buildString {
                appendLine("✏️ <b>ویرایش تنظیمات پنل «${escape(p.name)}»</b>")
                appendLine("━━━━━━━━━━━━━━━━━━━━")
                appendLine("🏷️ نام: <b>${escape(p.name)}</b>")
                appendLine("🌐 آدرس: <code>${escape(p.baseUrl)}</code>")
                appendLine("🎛️ نوع: <b>${escape(p.resolvedType().faName)}</b>")
                appendLine("📂 مسیر: <code>${escape(p.webBasePath.ifBlank { "/" })}</code>")
                appendLine("کدام بخش را می‌خواهید تغییر دهید؟")
            },
            inlineKeyboard = listOf(
                listOf(
                    TelegramInlineButton("🏷️ تغییر نام پنل", "pef:$pKey:name"),
                    TelegramInlineButton("🌐 تغییر آدرس URL", "pef:$pKey:url")
                ),
                listOf(
                    TelegramInlineButton("📂 تغییر WebBasePath", "pef:$pKey:path"),
                    TelegramInlineButton("🔗 تغییر دامنه ساب", "pef:$pKey:sub")
                ),
                listOf(
                    TelegramInlineButton("👤 تغییر نام کاربری", "pef:$pKey:user"),
                    TelegramInlineButton("🔐 تغییر رمز / توکن", "pef:$pKey:pass")
                ),
                listOf(
                    TelegramInlineButton("🎛️ تغییر نوع پنل", "petm:$pKey"),
                    TelegramInlineButton("🔓 SSL ناامن: $sslState", "pessl:$pKey")
                ),
                listOf(TelegramInlineButton("⬅️ بازگشت به مشخصات پنل", "pv:$pKey"))
            ),
            callbackToast = toast,
            editInPlace = editInPlace
        )
    }

    private suspend fun buildPanelUsersPageCard(
        panel: PanelAccountEntity,
        page: Int,
        editInPlace: Boolean,
        toast: String? = null
    ): TelegramBotResponse {
        val pKey = panelKey(panel.id)
        val users = cachedUsersProvider(panel.id).ifEmpty {
            syncSinglePanel(panel)?.users.orEmpty()
        }
        val pageSize = 6
        val totalPages = ((users.size + pageSize - 1) / pageSize).coerceAtLeast(1)
        val safePage = page.coerceIn(0, totalPages - 1)
        val slice = users.drop(safePage * pageSize).take(pageSize)

        val text = if (users.isEmpty()) {
            "👥 <b>کاربران پنل «${escape(panel.name)}»</b>\n━━━━━━━━━━━━━━━━━━━━\nهیچ کاربری یافت نشد یا پنل نیاز به همگام‌سازی دارد."
        } else {
            buildString {
                appendLine("👥 <b>کاربران «${escape(panel.name)}»</b> (صفحه ${safePage + 1} از $totalPages)")
                appendLine("━━━━━━━━━━━━━━━━━━━━")
                slice.forEach { u ->
                    val dot = when {
                        u.onlineCount > 0 -> "⚡"
                        u.status.equals("active", true) -> "🟢"
                        else -> "🔴"
                    }
                    val limit = if (u.dataLimitBytes <= 0L) "♾️" else LicenseManager.formatBytes(u.dataLimitBytes)
                    appendLine("$dot <b>${escape(u.username)}</b> • ${LicenseManager.formatBytes(u.usedTrafficBytes)} / $limit")
                }
            }
        }
        val userRows = slice.map { u ->
            val tok = shortToken("${panel.id}:${u.username}")
            panelUserTokenMap[tok] = panel.id to u.username
            val icon = if (u.status.equals("active", true)) "🟢" else "🔴"
            listOf(TelegramInlineButton("$icon مدیریت ${u.username}".take(42), "uv:$tok"))
        }
        val navRow = buildList {
            if (safePage > 0) add(TelegramInlineButton("◀️ قبلی", "pu:$pKey:${safePage - 1}"))
            if (safePage < totalPages - 1) add(TelegramInlineButton("بعدی ▶️", "pu:$pKey:${safePage + 1}"))
        }
        val extraRows = buildList {
            if (navRow.isNotEmpty()) add(navRow)
            add(listOf(TelegramInlineButton("➕ ساخت کاربر جدید در این پنل", "uc:$pKey")))
            add(
                listOf(
                    TelegramInlineButton("⬅️ مشخصات پنل", "pv:$pKey"),
                    TelegramInlineButton("🏠 منوی اصلی", "m:main")
                )
            )
        }
        return TelegramBotResponse(text, userRows + extraRows, callbackToast = toast, editInPlace = editInPlace)
    }

    private suspend fun buildPanelUserDetailCard(
        panel: PanelAccountEntity,
        username: String,
        editInPlace: Boolean,
        toast: String? = null
    ): TelegramBotResponse {
        val users = cachedUsersProvider(panel.id).ifEmpty { syncSinglePanel(panel)?.users.orEmpty() }
        val user = users.firstOrNull { it.username.equals(username, ignoreCase = true) }
            ?: return userNotFoundResponse()
        val tok = shortToken("${panel.id}:${user.username}")
        panelUserTokenMap[tok] = panel.id to user.username
        val pKey = panelKey(panel.id)
        val isActive = user.status.equals("active", ignoreCase = true)
        val bar = renderProgressBar(user.usedTrafficBytes, user.dataLimitBytes)
        val limitText = if (user.dataLimitBytes <= 0L) "نامحدود ♾️" else LicenseManager.formatBytes(user.dataLimitBytes)

        val text = buildString {
            appendLine("👤 <b>پرونده کاربر: ${escape(user.username)}</b>")
            appendLine("━━━━━━━━━━━━━━━━━━━━")
            appendLine("🖥️ پنل: <b>${escape(panel.name)}</b>")
            appendLine("📡 وضعیت: ${if (isActive) "🟢 فعال" else "🔴 غیرفعال"} ${if (user.onlineCount > 0) "• ⚡ آنلاین" else ""}")
            appendLine("📊 مصرف: <b>${LicenseManager.formatBytes(user.usedTrafficBytes)}</b> از <b>$limitText</b>")
            if (bar.isNotBlank()) appendLine("📈 پیشرفت: <code>$bar</code>")
            appendLine("📱 سقف دستگاه: <b>${if (user.maxDevices <= 0) "نامحدود" else user.maxDevices}</b>")
            if (user.subscriptionUrl.isNotBlank()) {
                appendLine("\n🔗 <b>لینک ساب:</b>\n<code>${escape(user.subscriptionUrl)}</code>")
            }
        }
        return TelegramBotResponse(
            htmlText = text,
            inlineKeyboard = listOf(
                listOf(
                    TelegramInlineButton("🔄 ریست حجم مصرفی", "ur:$tok"),
                    TelegramInlineButton(if (isActive) "⏸️ غیرفعال کردن" else "▶️ فعال کردن", "ut:$tok")
                ),
                listOf(
                    TelegramInlineButton("🎫 صدور لایسنس اورکانت", "ul:$tok"),
                    TelegramInlineButton("🗑️ حذف کاربر", "udc:$tok")
                ),
                listOf(
                    TelegramInlineButton("⬅️ فهرست کاربران", "pu:$pKey:0"),
                    TelegramInlineButton("🏠 منوی اصلی", "m:main")
                )
            ),
            callbackToast = toast,
            editInPlace = editInPlace
        )
    }

    private suspend fun buildSelectPanelForNewUserCard(editInPlace: Boolean): TelegramBotResponse {
        val all = panelDao.getAllPanels()
        if (all.isEmpty()) {
            return TelegramBotResponse(
                htmlText = "⚠️ هنوز هیچ پنلی اضافه نشده است. ابتدا یک پنل متصل کنید:",
                inlineKeyboard = listOf(
                    listOf(TelegramInlineButton("➕ افزودن پنل جدید", "m:addp")),
                    listOf(TelegramInlineButton("🏠 منوی اصلی", "m:main"))
                ),
                editInPlace = editInPlace
            )
        }
        val rows = all.map { p ->
            val dot = if (p.lastStatusOk) "🟢" else "⚪"
            listOf(TelegramInlineButton("$dot ساخت کاربر روی «${p.name}»", "uc:${panelKey(p.id)}"))
        } + listOf(listOf(TelegramInlineButton("🏠 منوی اصلی", "m:main")))
        return TelegramBotResponse(
            htmlText = "👤 <b>ساخت سریع کاربر VPN</b>\n━━━━━━━━━━━━━━━━━━━━\nپنل مقصد را انتخاب کنید:",
            inlineKeyboard = rows,
            editInPlace = editInPlace
        )
    }

    private suspend fun buildCloudUsersCard(page: Int, editInPlace: Boolean): TelegramBotResponse {
        val repo = cloudRepository ?: return TelegramBotResponse(
            htmlText = "⚠️ همگام‌سازی ابری برای این نشست فعال نیست.",
            inlineKeyboard = backHomeKeyboard(),
            editInPlace = editInPlace
        )
        val users = repo.fetchAllUsersServerFirst().getOrElse { err ->
            return TelegramBotResponse(
                htmlText = "❌ خطا در خواندن کاربران ابر: ${escape(err.localizedMessage ?: "ناموفق")}",
                inlineKeyboard = backHomeKeyboard(),
                editInPlace = editInPlace
            )
        }
        val pageSize = 5
        val totalPages = ((users.size + pageSize - 1) / pageSize).coerceAtLeast(1)
        val safePage = page.coerceIn(0, totalPages - 1)
        val slice = users.drop(safePage * pageSize).take(pageSize)
        val text = if (users.isEmpty()) {
            "☁️ <b>کاربران ابری اورکانت</b>\n━━━━━━━━━━━━━━━━━━━━\nهنوز هیچ کاربری با گوگل وارد نشده است."
        } else {
            buildString {
                appendLine("☁️ <b>کاربران ابری (${users.size})</b> • صفحه ${safePage + 1}/$totalPages")
                appendLine("━━━━━━━━━━━━━━━━━━━━")
                appendLine("برای <b>پاکسازی کامل سرورهای هر اکانت</b> (و حذف دائمی با سینک کاربر) روی دکمه مربوطه بزنید:")
                slice.forEach { u ->
                    appendLine("• <b>${escape(u.displayName.ifBlank { "OrcaNet User" })}</b> — <code>${escape(u.email ?: u.userId)}</code>")
                }
            }
        }
        val rows = slice.map { u ->
            val uid = u.userId.ifBlank { u.id }
            val tok = shortToken(uid)
            cloudUserTokenMap[tok] = uid to u.email.orEmpty()
            val label = "🧹 پاکسازی ${u.email ?: u.displayName}"
            listOf(TelegramInlineButton(label.take(44), "cuc:$tok"))
        }
        val nav = buildList {
            if (safePage > 0) add(TelegramInlineButton("◀️ قبلی", "cu:${safePage - 1}"))
            if (safePage < totalPages - 1) add(TelegramInlineButton("بعدی ▶️", "cu:${safePage + 1}"))
        }
        val footer = buildList {
            if (nav.isNotEmpty()) add(nav)
            add(listOf(TelegramInlineButton("🏠 بازگشت به منوی اصلی", "m:main")))
        }
        return TelegramBotResponse(text, rows + footer, editInPlace = editInPlace)
    }

    private suspend fun issueStandaloneLicenseCard(
        title: String,
        gb: Double,
        days: Int,
        devices: Int,
        payload: String
    ): TelegramBotResponse {
        val code = LicenseManager.generateShortCode()
        val bytes = if (gb > 0) (gb * 1024 * 1024 * 1024).toLong() else 0L
        val exp = if (days > 0) System.currentTimeMillis() + days * 86400_000L else 0L
        val grantType = if (payload.startsWith("http", true)) IssuedLicenseEntity.GRANT_SUBSCRIPTION else IssuedLicenseEntity.GRANT_PROFILE
        val key = LicenseManager.encodePortableKey(
            code = code,
            title = title,
            grantType = grantType,
            payload = payload,
            trafficLimitBytes = bytes,
            durationDays = days,
            expireAtMs = exp,
            maxDevices = devices
        )
        saveIssuedLicense(code, title, grantType, payload, key, null, "", bytes, days, exp, devices)
        return TelegramBotResponse(
            htmlText = buildString {
                appendLine("🎫 <b>لایسنس جدید صادر شد!</b>")
                appendLine("━━━━━━━━━━━━━━━━━━━━")
                appendLine("📌 عنوان: <b>${escape(title)}</b>")
                appendLine("📦 حجم: <b>${if (gb <= 0) "نامحدود" else "$gb GB"}</b> • ⏳ <b>${if (days <= 0) "نامحدود" else "$days روز"}</b>")
                appendLine("🆔 کد لایسنس: <code>$code</code>")
                appendLine("\n🔐 <b>کلید ورود بدون جیمیل:</b>\n<code>${escape(key)}</code>")
            },
            inlineKeyboard = listOf(
                listOf(TelegramInlineButton("🎫 صدور لایسنس دیگر", "m:lic")),
                listOf(TelegramInlineButton("🏠 منوی اصلی", "m:main"))
            )
        )
    }

    private fun buildHelpCard(editInPlace: Boolean): TelegramBotResponse = TelegramBotResponse(
        htmlText = buildString {
            appendLine("📖 <b>راهنمای کامل مدیریت شیشه‌ای ربات</b>")
            appendLine("━━━━━━━━━━━━━━━━━━━━")
            appendLine("<b>مدیریت پنل‌ها:</b>")
            appendLine("• /panels — لیست و آمار زنده پنل‌ها")
            appendLine("• /addpanel — اتصال پنل جدید (ویزارد شیشه‌ای)")
            appendLine("• /editpanel <code>شماره فیلد مقدار</code> — تغییر نام، آدرس، رمز یا نوع")
            appendLine("• /delpanel <code>شماره</code> — حذف پنل")
            appendLine("\n<b>مدیریت کاربران و لایسنس:</b>")
            appendLine("• /new <code>پنل نام GB روز [دستگاه]</code> — ساخت کاربر + کلید")
            appendLine("• /user <code>پنل نام</code> — جزئیات و مصرف کاربر")
            appendLine("• /reset <code>پنل نام</code> — ریست حجم مصرفی")
            appendLine("• /license <code>عنوان GB روز دستگاه لینک</code> — صدور لایسنس")
            appendLine("\n<b>حساب‌های ابری:</b>")
            appendLine("• /wipeuser <code>ایمیل</code> — پاکسازی کامل سرورهای کاربر")
            appendLine("• /myid — دریافت آیدی عددی تلگرام")
        },
        inlineKeyboard = listOf(
            listOf(
                TelegramInlineButton("🖥️ رفتن به پنل‌ها", "m:panels"),
                TelegramInlineButton("🏠 منوی اصلی", "m:main")
            )
        ),
        editInPlace = editInPlace
    )

    // --- Helpers ---

    private suspend fun syncSinglePanel(panel: PanelAccountEntity): PanelSyncSnapshot? {
        return panelApiClient.syncPanel(panel).getOrNull()?.also { snap ->
            panelDao.upsertPanel(
                panel.copy(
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
            )
            onPanelSnapshotUpdated(panel.id, snap)
        }
    }

    private suspend fun saveIssuedLicense(
        code: String,
        title: String,
        grantType: String,
        payload: String,
        portableKey: String,
        panel: PanelAccountEntity?,
        panelUsername: String,
        dataLimitBytes: Long,
        durationDays: Int,
        expireAtMs: Long,
        maxDevices: Int
    ) {
        licenseDao.upsertLicense(
            IssuedLicenseEntity(
                code = code,
                title = title,
                grantType = grantType,
                payload = payload,
                portableKey = portableKey,
                panelId = panel?.id.orEmpty(),
                panelName = panel?.name.orEmpty(),
                panelType = panel?.panelType.orEmpty(),
                panelUsername = panelUsername,
                trafficLimitBytes = dataLimitBytes,
                durationDays = durationDays,
                expireAtMs = expireAtMs,
                maxDevices = maxDevices
            )
        )
        cloudRepository?.adminCreateLicense(
            CloudLicenseRecord(
                code = code,
                title = title,
                grantType = grantType,
                payload = payload,
                panelId = panel?.id.orEmpty(),
                panelName = panel?.name.orEmpty(),
                panelType = panel?.panelType.orEmpty(),
                panelUsername = panelUsername,
                trafficLimitBytes = dataLimitBytes,
                durationDays = durationDays,
                expireAtMs = expireAtMs,
                maxDevices = maxDevices
            )
        )
    }

    private fun applyPanelFieldUpdate(panel: PanelAccountEntity, field: String, value: String): PanelAccountEntity? {
        return when (field) {
            "name" -> value.trim().takeIf { it.isNotEmpty() }?.let { panel.copy(name = it.take(80)) }
            "url" -> normalizeHttpUrl(value)?.let {
                panel.copy(baseUrl = it, webBasePath = panelApiClient.extractSubPath(it))
            }
            "path" -> panel.copy(webBasePath = if (value.trim() == "-") "" else value.trim())
            "sub" -> panel.copy(subscriptionBaseUrl = if (value.trim() == "-") "" else (normalizeHttpUrl(value) ?: return null))
            "user" -> panel.copy(username = value.trim(), authMode = PanelAuthMode.PASSWORD.name)
            "pass" -> value.trim().takeIf { it.isNotEmpty() }?.let { panel.copy(secret = it) }
            "type" -> PanelType.entries.firstOrNull {
                it.name.equals(value.trim(), true) || it.displayName.equals(value.trim(), true)
            }?.let { panel.copy(panelType = it.name) }
            "ssl" -> {
                val insecure = value.equals("insecure", true) || value.equals("true", true) || value.equals("on", true)
                panel.copy(allowInsecureTls = insecure)
            }
            else -> null
        }
    }

    private suspend fun findPanelByKey(key: String?): PanelAccountEntity? {
        if (key.isNullOrBlank()) return null
        return panelDao.getPanelById(key)
            ?: panelDao.getAllPanels().firstOrNull { panelKey(it.id) == key }
    }

    private fun panelKey(panelId: String): String = panelId.take(16)

    private fun shortToken(seed: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(seed.toByteArray(Charsets.UTF_8))
        return digest.take(5).joinToString("") { "%02x".format(it) }
    }

    private fun normalizeHttpUrl(raw: String): String? {
        val trimmed = raw.trim().removeSuffix("/")
        if (trimmed.isBlank() || trimmed.contains(" ")) return null
        val withScheme = if (trimmed.startsWith("http://", true) || trimmed.startsWith("https://", true)) {
            trimmed
        } else {
            "https://$trimmed"
        }
        return if (withScheme.startsWith("http://", true) || withScheme.startsWith("https://", true)) {
            withScheme
        } else null
    }

    private fun renderProgressBar(used: Long, limit: Long): String {
        if (limit <= 0L) return ""
        val pct = ((used.toDouble() / limit.toDouble()) * 100.0).coerceIn(0.0, 100.0)
        val filled = (pct / 10.0).roundToInt().coerceIn(0, 10)
        return "▓".repeat(filled) + "░".repeat(10 - filled) + " ${pct.roundToInt()}%"
    }

    private fun escape(raw: String): String = TelegramBotManager.escapeHtml(raw)

    private fun panelNotFoundResponse() = TelegramBotResponse(
        htmlText = "❌ پنل موردنظر یافت نشد.",
        inlineKeyboard = listOf(listOf(TelegramInlineButton("🖥️ فهرست پنل‌ها", "m:panels"))),
        callbackToast = "پنل یافت نشد",
        editInPlace = true
    )

    private fun userNotFoundResponse() = TelegramBotResponse(
        htmlText = "❌ کاربر موردنظر در پنل یافت نشد.",
        inlineKeyboard = listOf(listOf(TelegramInlineButton("🖥️ فهرست پنل‌ها", "m:panels"))),
        callbackToast = "کاربر یافت نشد",
        editInPlace = true
    )

    private fun mainMenuKeyboard(panelCount: Int): List<List<TelegramInlineButton>> = listOf(
        listOf(
            TelegramInlineButton("🖥️ پنل‌ها و وضعیت کامل ($panelCount)", "m:panels"),
            TelegramInlineButton("➕ افزودن پنل جدید", "m:addp")
        ),
        listOf(
            TelegramInlineButton("👤 ساخت کاربر روی پنل", "m:newu"),
            TelegramInlineButton("🎫 صدور لایسنس VIP", "m:lic")
        ),
        listOf(
            TelegramInlineButton("☁️ کاربران ابر و پاکسازی", "m:cloud"),
            TelegramInlineButton("🔄 بروزرسانی همه پنل‌ها", "m:syncall")
        ),
        listOf(TelegramInlineButton("📖 راهنمای کامل و دستورات", "m:help"))
    )

    private fun backHomeKeyboard(): List<List<TelegramInlineButton>> =
        listOf(listOf(TelegramInlineButton("🏠 بازگشت به منوی اصلی", "m:main")))

    private fun cancelKeyboard(): List<List<TelegramInlineButton>> =
        listOf(listOf(TelegramInlineButton("❌ انصراف و بازگشت", "m:cancel")))

    private fun gbPresetKeyboard(): List<List<TelegramInlineButton>> = listOf(
        listOf(
            TelegramInlineButton("📦 ۱۰ گیگابایت", "w:gb:10"),
            TelegramInlineButton("📦 ۳۰ گیگابایت", "w:gb:30")
        ),
        listOf(
            TelegramInlineButton("📦 ۵۰ گیگابایت", "w:gb:50"),
            TelegramInlineButton("📦 ۱۰۰ گیگابایت", "w:gb:100")
        ),
        listOf(TelegramInlineButton("♾️ حجم نامحدود", "w:gb:0"))
    )

    private fun daysPresetKeyboard(): List<List<TelegramInlineButton>> = listOf(
        listOf(
            TelegramInlineButton("⏳ ۷ روزه", "w:day:7"),
            TelegramInlineButton("⏳ ۳۰ روزه (۱ ماه)", "w:day:30")
        ),
        listOf(
            TelegramInlineButton("⏳ ۹۰ روزه (۳ ماه)", "w:day:90"),
            TelegramInlineButton("♾️ زمان نامحدود", "w:day:0")
        )
    )

    private fun devicesPresetKeyboard(): List<List<TelegramInlineButton>> = listOf(
        listOf(
            TelegramInlineButton("📱 ۱ دستگاه", "w:dev:1"),
            TelegramInlineButton("📱 ۲ دستگاه", "w:dev:2"),
            TelegramInlineButton("📱 ۳ دستگاه", "w:dev:3")
        ),
        listOf(TelegramInlineButton("♾️ بدون محدودیت دستگاه", "w:dev:0"))
    )
}
