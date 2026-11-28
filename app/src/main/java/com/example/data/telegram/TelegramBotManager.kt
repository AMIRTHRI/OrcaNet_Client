package com.example.data.telegram

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class TelegramBotInfo(
    val id: Long,
    val username: String,
    val firstName: String
)

data class TelegramInlineButton(
    val text: String,
    val callbackData: String
)

data class TelegramUpdateMessage(
    val updateId: Long,
    val chatId: Long,
    val senderId: Long,
    val senderUsername: String,
    val text: String,
    val callbackQueryId: String? = null,
    val messageId: Long? = null,
    val isCallback: Boolean = false
)

data class TelegramBotLogEntry(
    val timestampMs: Long = System.currentTimeMillis(),
    val direction: String,
    val summary: String,
    val isError: Boolean = false
)

open class TelegramBotManager(
    private val apiBaseUrl: String = "https://api.telegram.org"
) {

    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    open suspend fun verifyBotToken(botToken: String): Result<TelegramBotInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val token = botToken.trim()
            require(token.contains(":")) { "فرمت توکن ربات تلگرام معتبر نیست" }
            val req = Request.Builder()
                .url("${apiBaseUrl.trimEnd('/')}/bot$token/getMe")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("HTTP ${resp.code}: ${raw.take(180)}")
                val root = JSONObject(raw)
                if (!root.optBoolean("ok", false)) error(root.optString("description", "Bot check failed"))
                val res = root.getJSONObject("result")
                TelegramBotInfo(
                    id = res.optLong("id"),
                    username = res.optString("username"),
                    firstName = res.optString("first_name")
                )
            }
        }
    }

    open suspend fun fetchUpdates(botToken: String, offset: Long): Result<List<TelegramUpdateMessage>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val token = botToken.trim()
                val req = Request.Builder()
                    .url("${apiBaseUrl.trimEnd('/')}/bot$token/getUpdates?timeout=5&offset=$offset")
                    .get()
                    .build()
                client.newCall(req).execute().use { resp ->
                    val raw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) error("HTTP ${resp.code}: ${raw.take(180)}")
                    val root = JSONObject(raw)
                    if (!root.optBoolean("ok", false)) error(root.optString("description", "getUpdates failed"))
                    val arr = root.optJSONArray("result") ?: JSONArray()
                    val list = mutableListOf<TelegramUpdateMessage>()
                    for (i in 0 until arr.length()) {
                        val upd = arr.optJSONObject(i) ?: continue
                        val updateId = upd.optLong("update_id")
                        val callbackQuery = upd.optJSONObject("callback_query")
                        val msg = upd.optJSONObject("message")
                            ?: callbackQuery?.optJSONObject("message")
                        val callbackData = callbackQuery?.optString("data")
                        val callbackQueryId = callbackQuery?.optString("id")?.takeIf { it.isNotBlank() }
                        if (msg != null) {
                            val chat = msg.optJSONObject("chat")
                            val from = callbackQuery?.optJSONObject("from")
                                ?: msg.optJSONObject("from")
                            val messageId = msg.optLong("message_id").takeIf { it > 0L }
                            val text = callbackData?.takeIf { it.isNotBlank() } ?: msg.optString("text", "")
                            if (chat != null && text.isNotBlank()) {
                                list += TelegramUpdateMessage(
                                    updateId = updateId,
                                    chatId = chat.optLong("id"),
                                    senderId = from?.optLong("id") ?: chat.optLong("id"),
                                    senderUsername = from?.optString("username", "").orEmpty(),
                                    text = text.trim(),
                                    callbackQueryId = callbackQueryId,
                                    messageId = messageId,
                                    isCallback = callbackQueryId != null
                                )
                            }
                        }
                    }
                    list
                }
            }
        }

    open suspend fun answerCallbackQuery(
        botToken: String,
        callbackQueryId: String,
        text: String? = null,
        showAlert: Boolean = false
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val token = botToken.trim()
            val body = JSONObject().apply {
                put("callback_query_id", callbackQueryId)
                if (!text.isNullOrBlank()) {
                    put("text", text.take(190))
                    put("show_alert", showAlert)
                }
            }
            val req = Request.Builder()
                .url("${apiBaseUrl.trimEnd('/')}/bot$token/answerCallbackQuery")
                .post(body.toString().toRequestBody(jsonMediaType))
                .build()
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("HTTP ${resp.code}: ${raw.take(140)}")
            }
        }
    }

    open suspend fun sendMessage(
        botToken: String,
        chatId: Long,
        text: String,
        inlineKeyboard: List<List<TelegramInlineButton>> = emptyList(),
        parseMode: String? = "HTML",
        withMenuKeyboard: Boolean = false
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val token = botToken.trim()
            val resolvedRows = if (inlineKeyboard.isNotEmpty()) {
                inlineKeyboard
            } else if (withMenuKeyboard) {
                defaultMainKeyboard()
            } else {
                emptyList()
            }
            val body = JSONObject().apply {
                put("chat_id", chatId)
                put("text", text.take(4096))
                put("disable_web_page_preview", true)
                if (!parseMode.isNullOrBlank()) {
                    put("parse_mode", parseMode)
                }
                if (resolvedRows.isNotEmpty()) {
                    put("reply_markup", buildInlineKeyboardJson(resolvedRows))
                }
            }
            val req = Request.Builder()
                .url("${apiBaseUrl.trimEnd('/')}/bot$token/sendMessage")
                .post(body.toString().toRequestBody(jsonMediaType))
                .build()
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    // Retry once without parseMode in case HTML entities in dynamic panel text caused HTTP 400
                    if (resp.code == 400 && !parseMode.isNullOrBlank()) {
                        body.remove("parse_mode")
                        val fallbackReq = Request.Builder()
                            .url("${apiBaseUrl.trimEnd('/')}/bot$token/sendMessage")
                            .post(body.toString().toRequestBody(jsonMediaType))
                            .build()
                        client.newCall(fallbackReq).execute().use { resp2 ->
                            val raw2 = resp2.body?.string().orEmpty()
                            if (!resp2.isSuccessful) error("HTTP ${resp2.code}: ${raw2.take(180)}")
                            return@use
                        }
                    } else {
                        error("HTTP ${resp.code}: ${raw.take(180)}")
                    }
                }
                val root = JSONObject(raw)
                if (!root.optBoolean("ok", false)) error(root.optString("description", "sendMessage failed"))
            }
        }
    }

    open suspend fun editMessageText(
        botToken: String,
        chatId: Long,
        messageId: Long,
        text: String,
        inlineKeyboard: List<List<TelegramInlineButton>> = emptyList(),
        parseMode: String? = "HTML"
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val editResult = runCatching {
            val token = botToken.trim()
            val body = JSONObject().apply {
                put("chat_id", chatId)
                put("message_id", messageId)
                put("text", text.take(4096))
                put("disable_web_page_preview", true)
                if (!parseMode.isNullOrBlank()) {
                    put("parse_mode", parseMode)
                }
                if (inlineKeyboard.isNotEmpty()) {
                    put("reply_markup", buildInlineKeyboardJson(inlineKeyboard))
                }
            }
            val req = Request.Builder()
                .url("${apiBaseUrl.trimEnd('/')}/bot$token/editMessageText")
                .post(body.toString().toRequestBody(jsonMediaType))
                .build()
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (resp.isSuccessful) {
                    val root = JSONObject(raw)
                    if (!root.optBoolean("ok", false)) {
                        val desc = root.optString("description", "editMessageText failed")
                        if (!desc.contains("message is not modified", ignoreCase = true)) error(desc)
                    }
                } else {
                    if (raw.contains("message is not modified", ignoreCase = true)) {
                        return@use
                    }
                    error("HTTP ${resp.code}: ${raw.take(180)}")
                }
            }
        }
        if (editResult.isSuccess) return@withContext editResult
        // Fallback to sending a fresh message if the original message cannot be edited
        sendMessage(
            botToken = botToken,
            chatId = chatId,
            text = text,
            inlineKeyboard = inlineKeyboard,
            parseMode = parseMode
        )
    }

    open suspend fun setMyCommands(botToken: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val token = botToken.trim()
            val arr = JSONArray()
            defaultBotCommandsList().forEach { (cmd, desc) ->
                arr.put(JSONObject().put("command", cmd).put("description", desc))
            }
            val body = JSONObject().put("commands", arr)
            val req = Request.Builder()
                .url("${apiBaseUrl.trimEnd('/')}/bot$token/setMyCommands")
                .post(body.toString().toRequestBody(jsonMediaType))
                .build()
            client.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) error("HTTP ${resp.code}: ${raw.take(160)}")
            }
        }
    }

    companion object {
        fun escapeHtml(raw: String): String {
            return raw
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
        }

        fun trimCallbackData(raw: String): String {
            val bytes = raw.toByteArray(Charsets.UTF_8)
            if (bytes.size <= 64) return raw
            var count = raw.length
            while (count > 0 && raw.substring(0, count).toByteArray(Charsets.UTF_8).size > 64) {
                count--
            }
            return raw.substring(0, count)
        }

        fun buildInlineKeyboardJson(rows: List<List<TelegramInlineButton>>): JSONObject {
            val matrix = JSONArray()
            rows.forEach { row ->
                if (row.isNotEmpty()) {
                    val rowArr = JSONArray()
                    row.forEach { btn ->
                        rowArr.put(
                            JSONObject()
                                .put("text", btn.text)
                                .put("callback_data", trimCallbackData(btn.callbackData))
                        )
                    }
                    matrix.put(rowArr)
                }
            }
            return JSONObject().put("inline_keyboard", matrix)
        }

        fun defaultMainKeyboard(): List<List<TelegramInlineButton>> = listOf(
            listOf(
                TelegramInlineButton("🖥️ پنل‌های متصل و آمار", "m:panels"),
                TelegramInlineButton("➕ افزودن پنل جدید", "m:addp")
            ),
            listOf(
                TelegramInlineButton("👤 ساخت کاربر روی پنل", "m:newu"),
                TelegramInlineButton("🎫 صدور لایسنس سریع", "m:lic")
            ),
            listOf(
                TelegramInlineButton("☁️ کاربران ابر و پاکسازی", "m:cloud"),
                TelegramInlineButton("📖 راهنما و دستورات", "m:help")
            )
        )

        fun parseAllowedChatIds(raw: String): Set<Long> {
            return raw.split(",", " ", "\n", ";")
                .mapNotNull { it.trim().toLongOrNull() }
                .toSet()
        }

        fun defaultBotCommandsList(): List<Pair<String, String>> = listOf(
            "start" to "منوی شیشه‌ای مدیریت اورکانت",
            "panels" to "فهرست پنل‌ها و آمار لحظه‌ای",
            "addpanel" to "اتصال پنل جدید وی‌پی‌ان",
            "editpanel" to "ویرایش نام، آدرس یا رمز پنل",
            "delpanel" to "حذف پنل متصل",
            "new" to "ساخت کاربر جدید و صدور لایسنس",
            "user" to "بررسی وضعیت و حجم کاربر",
            "reset" to "ریست کردن حجم مصرفی کاربر",
            "license" to "ساخت کد لایسنس و کلید بدون جیمیل",
            "wipeuser" to "پاکسازی کامل سرورهای کاربر ابر",
            "myid" to "نمایش آیدی عددی چت شما",
            "help" to "راهنمای کامل دکمه‌ها و دستورات"
        )

        fun buildWebhookCommandsSpec(): String = defaultBotCommandsList().joinToString("\n") { (cmd, desc) ->
            "$cmd - $desc"
        }
    }
}
