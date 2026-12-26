package com.mattaatta.tts

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build

object TtsPrefs {
    const val PREFS_NAME = "mattaatta_prefs"
    const val KEY_READ_APP_ROUTE = "client_read_app_route"
    const val KEY_READ_ENCRYPTED_ROUTE = "client_read_encrypted_route"
    const val KEY_READ_SMS_ROUTE = "client_read_sms_route"
    const val KEY_SMS_AUTO_DELETE_ENABLED = "client_sms_auto_delete_enabled"
    const val KEY_SMS_AUTO_DELETE_MINUTES = "client_sms_auto_delete_minutes"
    const val DEFAULT_SMS_AUTO_DELETE_MINUTES = 15
    const val KEY_PHRASE_REPETITIONS = "client_read_repetitions"
    const val KEY_WORD_REPETITIONS = "client_word_repetitions"
    const val KEY_SPEECH_RATE = "client_speech_rate"
    const val KEY_READ_INTERVAL_MINUTES = "client_read_interval_minutes"
    const val KEY_PAIR_PAUSE_ENABLED = "client_pair_pause_enabled"
    const val KEY_PAIR_PAUSE_SECONDS = "client_pair_pause_seconds"
    const val KEY_PRONOUNCE_B_BEBE = "client_pronounce_b_bebe"
    const val KEY_PRONOUNCE_D_DEDO = "client_pronounce_d_dedo"
    const val KEY_PENDING_READ_JSON = "tts_pending_read_state_json"
    const val KEY_PENDING_QUEUE_JSON = "tts_pending_read_queue_json"
    const val KEY_SEEN_MSG_IDS = "tts_seen_message_ids"
    const val KEY_CHANNEL_ID = "client_link_json"

    const val DEFAULT_SPEECH_RATE = 0.85f
    const val MIN_SPEECH_RATE = 0.5f
    const val MAX_SPEECH_RATE = 1.5f

    const val DEFAULT_WORD_REPS = 1
    const val MIN_WORD_REPS = 1
    const val MAX_WORD_REPS = 5

    const val DEFAULT_READ_INTERVAL_MINUTES = 0
    const val MIN_READ_INTERVAL_MINUTES = 0
    const val MAX_READ_INTERVAL_MINUTES = 60

    const val DEFAULT_PAIR_PAUSE_ENABLED = false
    const val DEFAULT_PAIR_PAUSE_SECONDS = 2
    const val MIN_PAIR_PAUSE_SECONDS = 0
    const val MAX_PAIR_PAUSE_SECONDS = 30

    fun getSpeechRate(context: Context): Float =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getFloat(KEY_SPEECH_RATE, DEFAULT_SPEECH_RATE)
            .coerceIn(MIN_SPEECH_RATE, MAX_SPEECH_RATE)

    fun getWordRepetitions(context: Context): Int =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_WORD_REPETITIONS, DEFAULT_WORD_REPS)
            .coerceIn(MIN_WORD_REPS, MAX_WORD_REPS)

    fun getPhraseRepetitions(context: Context): Int =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_PHRASE_REPETITIONS, 1)
            .coerceIn(1, 10)

    fun getReadIntervalMinutes(context: Context): Int =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_READ_INTERVAL_MINUTES, DEFAULT_READ_INTERVAL_MINUTES)
            .coerceIn(MIN_READ_INTERVAL_MINUTES, MAX_READ_INTERVAL_MINUTES)

    fun getPairPauseEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_PAIR_PAUSE_ENABLED, DEFAULT_PAIR_PAUSE_ENABLED)

    fun getPairPauseSeconds(context: Context): Int =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_PAIR_PAUSE_SECONDS, DEFAULT_PAIR_PAUSE_SECONDS)
            .coerceIn(MIN_PAIR_PAUSE_SECONDS, MAX_PAIR_PAUSE_SECONDS)

    fun getPronounceBAsBebe(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_PRONOUNCE_B_BEBE, false)

    fun getPronounceDAsDedo(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_PRONOUNCE_D_DEDO, false)

    fun getSmsAutoDeleteEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_SMS_AUTO_DELETE_ENABLED, false)

    fun getSmsAutoDeleteMinutes(context: Context): Int =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getInt(KEY_SMS_AUTO_DELETE_MINUTES, DEFAULT_SMS_AUTO_DELETE_MINUTES)
            .coerceIn(AutoDeleteHelper.MIN_MINUTES, AutoDeleteHelper.MAX_MINUTES)

    fun savePendingRead(context: Context, state: PendingReadState?) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (state == null || state.isComplete) {
            prefs.edit().remove(KEY_PENDING_READ_JSON).apply()
        } else {
            prefs.edit().putString(KEY_PENDING_READ_JSON, com.google.gson.Gson().toJson(state)).apply()
        }
    }

    fun getPendingRead(context: Context): PendingReadState? {
        val json = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_PENDING_READ_JSON, null) ?: return null
        return try {
            val state = com.google.gson.Gson().fromJson(json, PendingReadState::class.java)
            if (state == null || state.isComplete) null else state
        } catch (_: Exception) {
            null
        }
    }

    fun savePendingQueue(context: Context, queue: List<PendingReadState>) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val filtered = queue.filter { !it.isComplete }
        if (filtered.isEmpty()) {
            prefs.edit().remove(KEY_PENDING_QUEUE_JSON).apply()
        } else {
            prefs.edit().putString(KEY_PENDING_QUEUE_JSON, com.google.gson.Gson().toJson(filtered)).apply()
        }
    }

    fun getPendingQueue(context: Context): List<PendingReadState> {
        val json = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_PENDING_QUEUE_JSON, null) ?: return emptyList()
        return try {
            val type = object : com.google.gson.reflect.TypeToken<List<PendingReadState>>() {}.type
            val list: List<PendingReadState> = com.google.gson.Gson().fromJson(json, type) ?: emptyList()
            list.filter { !it.isComplete }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun getReadAppRoute(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_READ_APP_ROUTE, true)

    fun getReadEncryptedRoute(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_READ_ENCRYPTED_ROUTE, true)

    fun getReadSmsRoute(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_READ_SMS_ROUTE, false)

    fun markSeen(context: Context, messageId: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val current = prefs.getStringSet(KEY_SEEN_MSG_IDS, emptySet())?.toMutableList() ?: mutableListOf()
        if (current.contains(messageId)) return
        current.add(messageId)
        val trimmed = if (current.size > 200) current.takeLast(200) else current
        prefs.edit().putStringSet(KEY_SEEN_MSG_IDS, trimmed.toSet()).apply()
    }

    fun markAllSeen(context: Context, messageIds: Collection<String>) {
        if (messageIds.isEmpty()) return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val current = prefs.getStringSet(KEY_SEEN_MSG_IDS, emptySet())?.toMutableSet() ?: mutableSetOf()
        current.addAll(messageIds)
        val trimmed = if (current.size > 200) current.toList().takeLast(200).toSet() else current
        prefs.edit().putStringSet(KEY_SEEN_MSG_IDS, trimmed).apply()
    }

    fun isSeen(context: Context, messageId: String): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getStringSet(KEY_SEEN_MSG_IDS, emptySet())
            ?.contains(messageId) == true

    fun hasSeenAny(context: Context): Boolean =
        !context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getStringSet(KEY_SEEN_MSG_IDS, emptySet())
            .isNullOrEmpty()

    fun clearSeen(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().remove(KEY_SEEN_MSG_IDS).apply()
    }
}

object TtsTextFormatter {
    private val pairLetterRegex = Regex("(?<=\\b\\d{1,3})([BDbd])(?=\\b)|\\b([BDbd])\\b")
    private val digitsOnlyRegex = Regex("^\\d{1,3}$")
    private val singleAnswerLetterRegex = Regex("^[A-Ea-e]$")

    /**
     * Formata o texto para leitura em voz alta agrupando pares Número+Letra
     * (ex.: "22B" ou "22 B") ANTES de expandir "B de bebé" / "D de dedo" e ANTES de repetir,
     * garantindo "22B, 22B" e "22 bê de bebé, 22 bê de bebé" (nunca "22, 22, B, B").
     */
    fun format(
        text: String,
        wordRepetitions: Int,
        pronounceBAsBebe: Boolean = false,
        pronounceDAsDedo: Boolean = false
    ): String {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return ""
        val rawTokens = trimmed.split(Regex("\\s+")).filter { it.isNotBlank() }
        val units = mutableListOf<String>()
        var i = 0
        while (i < rawTokens.size) {
            val cur = rawTokens[i]
            val next = rawTokens.getOrNull(i + 1)
            if (digitsOnlyRegex.matches(cur) && next != null && singleAnswerLetterRegex.matches(next)) {
                units.add("$cur $next")
                i += 2
            } else {
                units.add(cur)
                i += 1
            }
        }

        val expandedUnits = units.map { unit ->
            if (pronounceBAsBebe || pronounceDAsDedo) {
                unit.replace(pairLetterRegex) { match ->
                    val ch = match.value.uppercase()
                    val needsSpace = match.range.first > 0 && unit[match.range.first - 1].isDigit()
                    val prefix = if (needsSpace) " " else ""
                    when {
                        ch == "B" && pronounceBAsBebe -> "${prefix}bê de bebé"
                        ch == "D" && pronounceDAsDedo -> "${prefix}dê de dedo"
                        else -> match.value
                    }
                }
            } else {
                unit
            }
        }

        val reps = wordRepetitions.coerceIn(TtsPrefs.MIN_WORD_REPS, TtsPrefs.MAX_WORD_REPS)
        if (reps == 1) return expandedUnits.joinToString(" ")
        return expandedUnits.joinToString(", ") { unit ->
            List(reps) { unit }.joinToString(", ")
        }
    }
}

object AutoDeleteHelper {
    const val MIN_MINUTES = 5
    const val MAX_MINUTES = 120

    fun computeExpiryMs(nowMs: Long, minutes: Int): Long =
        nowMs + minutes.coerceIn(MIN_MINUTES, MAX_MINUTES) * 60_000L

    fun isExpired(autoDeleteAtMs: Long, nowMs: Long = System.currentTimeMillis()): Boolean =
        autoDeleteAtMs > 0L && nowMs >= autoDeleteAtMs
}

enum class ReadPriority(val rank: Int) {
    APP_ENCRYPTED(0),
    APP(1),
    SMS_ENCRYPTED(2),
    SMS(3)
}

data class PendingReadState(
    val messageId: String,
    val text: String,
    val totalRepetitions: Int,
    val completedRepetitions: Int,
    val nextRunAtMs: Long = 0L,
    val autoDeleteAtMs: Long = 0L,
    val priority: Int = ReadPriority.APP.rank,
    val enqueuedAtMs: Long = 0L
) {
    val remainingRepetitions: Int get() = (totalRepetitions - completedRepetitions).coerceAtLeast(0)
    val isComplete: Boolean get() = completedRepetitions >= totalRepetitions
}

sealed class SmsParseResult {
    data class Encrypted(val cipher: String) : SmsParseResult()
    data class TaggedPlain(val text: String) : SmsParseResult()
    object Ignore : SmsParseResult()
}

object SmsTtsParser {
    const val SMS_PREFIX = "[MTT]"
    private const val E2EE_PREFIX = "e2e.v1."

    fun tagOutgoingSms(plainText: String): String {
        val trimmed = plainText.trim()
        if (trimmed.isEmpty()) return trimmed
        if (trimmed.startsWith(E2EE_PREFIX) || trimmed.startsWith(SMS_PREFIX, ignoreCase = true)) {
            return trimmed
        }
        return "$SMS_PREFIX $trimmed"
    }

    fun parseIncoming(rawBody: String): SmsParseResult {
        val trimmed = rawBody.trim()
        if (trimmed.isEmpty()) return SmsParseResult.Ignore
        if (trimmed.startsWith(E2EE_PREFIX)) {
            return SmsParseResult.Encrypted(trimmed)
        }
        if (trimmed.startsWith(SMS_PREFIX, ignoreCase = true)) {
            val content = trimmed.substring(SMS_PREFIX.length).trimStart(' ', ':', '-', '\n', '\r', '\t').trim()
            return if (content.isNotBlank()) SmsParseResult.TaggedPlain(content) else SmsParseResult.Ignore
        }
        return SmsParseResult.Ignore
    }

    fun sortQueue(items: List<PendingReadState>): List<PendingReadState> =
        items.sortedWith(compareBy<PendingReadState> { it.priority }.thenBy { it.enqueuedAtMs })

    fun buildDedupId(sender: String, body: String, timestampMs: Long): String {
        val normalizedSender = sender.filter { it.isDigit() }.takeLast(12)
        val bucket = timestampMs / 60_000L
        return "sms_${normalizedSender}_${bucket}_${body.hashCode()}"
    }
}

object TtsTimingHelper {
    fun scaleDelayMs(baseMs: Long, rate: Float): Long {
        if (baseMs <= 0L) return 0L
        val safeRate = rate.coerceIn(TtsPrefs.MIN_SPEECH_RATE, TtsPrefs.MAX_SPEECH_RATE)
        return (baseMs / safeRate).toLong().coerceAtLeast(10L)
    }

    fun clampPairPauseSeconds(seconds: Int): Int =
        seconds.coerceIn(TtsPrefs.MIN_PAIR_PAUSE_SECONDS, TtsPrefs.MAX_PAIR_PAUSE_SECONDS)

    fun resolvePairDelayMs(
        pairPauseEnabled: Boolean,
        pairPauseSeconds: Int,
        defaultBaseMs: Long,
        rate: Float
    ): Long {
        return if (pairPauseEnabled) {
            clampPairPauseSeconds(pairPauseSeconds) * 1000L
        } else {
            scaleDelayMs(defaultBaseMs, rate)
        }
    }
}

object HeadsetHelper {
    fun isHeadsetConnected(context: Context): Boolean {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        for (device in devices) {
            when (device.type) {
                AudioDeviceInfo.TYPE_WIRED_HEADSET,
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                AudioDeviceInfo.TYPE_USB_HEADSET -> return true
                else -> {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                        device.type == AudioDeviceInfo.TYPE_BLE_HEADSET
                    ) {
                        return true
                    }
                }
            }
        }
        return false
    }
}
