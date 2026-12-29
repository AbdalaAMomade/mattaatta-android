package com.mattaatta.service

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Telephony
import android.util.Log
import androidx.core.content.ContextCompat
import com.google.gson.Gson
import com.mattaatta.crypto.E2eeCrypto
import com.mattaatta.model.ClientLink
import com.mattaatta.tts.ClientSmsInboxStore
import com.mattaatta.tts.ClientSmsMessage
import com.mattaatta.tts.ReadPriority
import com.mattaatta.tts.SmsParseResult
import com.mattaatta.tts.SmsTtsParser
import com.mattaatta.tts.TtsPrefs
import com.mattaatta.tts.TtsSpeaker

/**
 * Observa content://sms/inbox (via ContentObserver + varredura periódica leve) como
 * redundância para o broadcast SMS_RECEIVED — essencial em Tecno / Infinix / Itel (HiOS/XOS)
 * e outros fabricantes que bloqueiam broadcasts estáticos em segundo plano.
 *
 * Processa exclusivamente SMS identificados por [MTT] ou encriptados (e2e.v1.).
 */
class SmsInboxObserver(
    private val context: Context,
    handler: Handler = Handler(Looper.getMainLooper())
) : ContentObserver(handler) {

    override fun onChange(selfChange: Boolean) {
        super.onChange(selfChange)
        scanOnce(context)
    }

    companion object {
        private const val TAG = "SmsInboxObserver"
        private const val KEY_LAST_SCAN_MS = "sms_inbox_last_scan_ms"
        private const val INITIAL_LOOKBACK_MS = 60_000L
        private const val DUPLICATE_WINDOW_MS = 120_000L

        @Synchronized
        fun scanOnce(context: Context) {
            val appCtx = context.applicationContext
            if (ContextCompat.checkSelfPermission(appCtx, Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) {
                return
            }
            val prefs = appCtx.getSharedPreferences(TtsPrefs.PREFS_NAME, Context.MODE_PRIVATE)
            val linkJson = prefs.getString(TtsPrefs.KEY_CHANNEL_ID, null)
            val hasClientLink = !linkJson.isNullOrBlank()
            if (prefs.getBoolean("operator_logged_in", false) && !hasClientLink) {
                return
            }
            if (!TtsPrefs.getReadSmsRoute(appCtx)) {
                return
            }

            val now = System.currentTimeMillis()
            val storedLast = prefs.getLong(KEY_LAST_SCAN_MS, 0L)
            val sinceMs = if (storedLast > 0L) storedLast - 15_000L else now - INITIAL_LOOKBACK_MS

            val clientLink = linkJson?.let {
                try { Gson().fromJson(it, ClientLink::class.java) } catch (_: Exception) { null }
            }

            var maxSeenTs = maxOf(storedLast, now - 5_000L)
            val existingInbox = ClientSmsInboxStore.load(appCtx)

            try {
                val projection = arrayOf(
                    Telephony.Sms.Inbox.ADDRESS,
                    Telephony.Sms.Inbox.BODY,
                    Telephony.Sms.Inbox.DATE,
                    Telephony.Sms.Inbox.DATE_SENT
                )
                val selection = "${Telephony.Sms.Inbox.DATE} >= ?"
                val selectionArgs = arrayOf(sinceMs.toString())
                val sortOrder = "${Telephony.Sms.Inbox.DATE} ASC"

                appCtx.contentResolver.query(
                    Telephony.Sms.Inbox.CONTENT_URI,
                    projection,
                    selection,
                    selectionArgs,
                    sortOrder
                )?.use { cursor ->
                    val idxAddr = cursor.getColumnIndex(Telephony.Sms.Inbox.ADDRESS)
                    val idxBody = cursor.getColumnIndex(Telephony.Sms.Inbox.BODY)
                    val idxDate = cursor.getColumnIndex(Telephony.Sms.Inbox.DATE)
                    val idxDateSent = cursor.getColumnIndex(Telephony.Sms.Inbox.DATE_SENT)

                    while (cursor.moveToNext()) {
                        val sender = if (idxAddr >= 0) cursor.getString(idxAddr).orEmpty() else ""
                        val body = if (idxBody >= 0) cursor.getString(idxBody).orEmpty() else ""
                        val date = if (idxDate >= 0) cursor.getLong(idxDate) else now
                        val dateSent = if (idxDateSent >= 0) cursor.getLong(idxDateSent) else 0L
                        val effectiveTs = if (dateSent > 0L) dateSent else date
                        if (date > maxSeenTs) maxSeenTs = date

                        val parsed = SmsTtsParser.parseIncoming(body)
                        if (parsed is SmsParseResult.Ignore) continue

                        val dedupId = SmsTtsParser.buildDedupId(sender, body, effectiveTs)
                        val altDedupId = SmsTtsParser.buildDedupId(sender, body, date)
                        if (TtsPrefs.isSeen(appCtx, dedupId) || TtsPrefs.isSeen(appCtx, altDedupId)) {
                            continue
                        }

                        val displayForInbox = when (parsed) {
                            is SmsParseResult.Encrypted -> parsed.cipher
                            is SmsParseResult.TaggedPlain -> parsed.text
                            SmsParseResult.Ignore -> continue
                        }
                        val normalizedSender = sender.filter { it.isDigit() }.takeLast(12)
                        val recentDup = existingInbox.any { prev ->
                            val prevSender = prev.sender.filter { it.isDigit() }.takeLast(12)
                            prevSender == normalizedSender &&
                                prev.displayText == displayForInbox &&
                                kotlin.math.abs(prev.timestamp - effectiveTs) <= DUPLICATE_WINDOW_MS
                        }
                        if (recentDup) {
                            TtsPrefs.markSeen(appCtx, dedupId)
                            continue
                        }

                        val (readableText, priority) = when (parsed) {
                            is SmsParseResult.Encrypted -> {
                                if (!TtsPrefs.getReadEncryptedRoute(appCtx)) continue
                                val key = clientLink?.key
                                if (key.isNullOrBlank()) continue
                                val decrypted = E2eeCrypto.decrypt(parsed.cipher, key)
                                if (decrypted.isNullOrBlank()) continue
                                decrypted to ReadPriority.SMS_ENCRYPTED
                            }
                            is SmsParseResult.TaggedPlain -> parsed.text to ReadPriority.SMS
                            SmsParseResult.Ignore -> continue
                        }

                        TtsPrefs.markSeen(appCtx, dedupId)
                        TtsPrefs.markSeen(appCtx, altDedupId)
                        ClientSmsInboxStore.upsert(
                            appCtx,
                            ClientSmsMessage(
                                id = dedupId,
                                sender = sender,
                                displayText = displayForInbox,
                                encrypted = parsed is SmsParseResult.Encrypted,
                                timestamp = effectiveTs
                            )
                        )
                        Log.i(TAG, "Captured SMS via inbox observer (priority=$priority, id=$dedupId)")
                        TtsSpeaker.speak(
                            context = appCtx,
                            text = readableText,
                            repetitions = TtsPrefs.getPhraseRepetitions(appCtx),
                            messageId = dedupId,
                            requireHeadset = true,
                            autoDeleteAtMs = 0L,
                            initialCompleted = 0,
                            trackPending = true,
                            priority = priority
                        )
                    }
                }
                prefs.edit().putLong(KEY_LAST_SCAN_MS, maxSeenTs).apply()
            } catch (e: Exception) {
                Log.w(TAG, "Failed scanning SMS inbox", e)
            }
        }
    }
}
