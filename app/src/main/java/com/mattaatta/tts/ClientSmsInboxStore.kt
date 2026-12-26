package com.mattaatta.tts

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

data class ClientSmsMessage(
    val id: String,
    val sender: String,
    val displayText: String,
    val encrypted: Boolean,
    val timestamp: Long,
    val readCompletedAtMs: Long = 0L
)

/**
 * Armazena localmente os SMS recebidos pelo SmsTtsReceiver (offline ou com app fechada)
 * para exibição na aba Mensagens do cliente e auto-exclusão após leitura completa.
 */
object ClientSmsInboxStore {
    const val KEY_SMS_INBOX_JSON = "client_sms_inbox_json"
    private const val MAX_MESSAGES = 100
    private val gson = Gson()
    private val listType = object : TypeToken<List<ClientSmsMessage>>() {}.type

    fun isSmsExpired(
        msg: ClientSmsMessage,
        autoDeleteEnabled: Boolean,
        autoDeleteMinutes: Int,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (!autoDeleteEnabled) return false
        if (msg.readCompletedAtMs <= 0L) return false
        val expiryMs = AutoDeleteHelper.computeExpiryMs(msg.readCompletedAtMs, autoDeleteMinutes)
        return AutoDeleteHelper.isExpired(expiryMs, nowMs)
    }

    @Synchronized
    fun load(context: Context): List<ClientSmsMessage> {
        val json = context.applicationContext
            .getSharedPreferences(TtsPrefs.PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_SMS_INBOX_JSON, null) ?: return emptyList()
        return try {
            (gson.fromJson<List<ClientSmsMessage>>(json, listType) ?: emptyList())
                .sortedByDescending { it.timestamp }
        } catch (_: Exception) {
            emptyList()
        }
    }

    @Synchronized
    private fun save(context: Context, items: List<ClientSmsMessage>) {
        val trimmed = items.sortedByDescending { it.timestamp }.take(MAX_MESSAGES)
        context.applicationContext
            .getSharedPreferences(TtsPrefs.PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_SMS_INBOX_JSON, gson.toJson(trimmed))
            .apply()
    }

    @Synchronized
    fun upsert(context: Context, message: ClientSmsMessage) {
        val current = load(context).toMutableList()
        val existingIdx = current.indexOfFirst { it.id == message.id }
        if (existingIdx >= 0) {
            val prev = current[existingIdx]
            current[existingIdx] = message.copy(
                readCompletedAtMs = maxOf(prev.readCompletedAtMs, message.readCompletedAtMs)
            )
        } else {
            current.add(0, message)
        }
        save(context, current)
    }

    @Synchronized
    fun markReadCompleted(
        context: Context,
        messageId: String,
        completedAtMs: Long = System.currentTimeMillis()
    ) {
        val current = load(context).toMutableList()
        val idx = current.indexOfFirst { it.id == messageId }
        if (idx < 0) return
        val existing = current[idx]
        if (existing.readCompletedAtMs > 0L) return
        current[idx] = existing.copy(readCompletedAtMs = completedAtMs)
        save(context, current)
    }

    @Synchronized
    fun purgeExpired(
        context: Context,
        autoDeleteEnabled: Boolean,
        autoDeleteMinutes: Int,
        nowMs: Long = System.currentTimeMillis()
    ): List<String> {
        if (!autoDeleteEnabled) return emptyList()
        val current = load(context)
        val (expired, remaining) = current.partition {
            isSmsExpired(it, autoDeleteEnabled, autoDeleteMinutes, nowMs)
        }
        if (expired.isNotEmpty()) {
            save(context, remaining)
        }
        return expired.map { it.id }
    }
}
