package com.mattaatta.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.util.Log
import com.google.gson.Gson
import com.mattaatta.crypto.E2eeCrypto
import com.mattaatta.model.ClientLink
import com.mattaatta.tts.ReadPriority
import com.mattaatta.tts.SmsParseResult
import com.mattaatta.tts.SmsTtsParser
import com.mattaatta.tts.TtsPrefs
import com.mattaatta.tts.TtsSpeaker

/**
 * Recebe SMS recebidos pela rede móvel (SIM ou Twilio) sem precisar de internet.
 * Apenas processa mensagens identificadas pelo código [MTT] ou encriptadas (e2e.v1.).
 * Enfileira no TtsSpeaker respeitando prioridade, auricular obrigatório e sem interromper
 * qualquer leitura já em curso.
 */
class SmsTtsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return

        val appCtx = context.applicationContext
        val prefs = appCtx.getSharedPreferences(TtsPrefs.PREFS_NAME, Context.MODE_PRIVATE)
        if (prefs.getBoolean("operator_logged_in", false)) return
        if (!TtsPrefs.getReadSmsRoute(appCtx)) return

        val messages = try {
            Telephony.Sms.Intents.getMessagesFromIntent(intent)
        } catch (e: Exception) {
            Log.w(TAG, "Failed extracting SMS messages from intent", e)
            return
        }
        if (messages.isNullOrEmpty()) return

        // Concatena SMS multipart agrupados pelo remetente.
        val grouped = linkedMapOf<String, Pair<StringBuilder, Long>>()
        for (sms in messages) {
            val sender = sms.originatingAddress.orEmpty()
            val body = sms.messageBody.orEmpty()
            val ts = sms.timestampMillis
            val entry = grouped.getOrPut(sender) { StringBuilder() to ts }
            entry.first.append(body)
        }

        val linkJson = prefs.getString(TtsPrefs.KEY_CHANNEL_ID, null)
        val clientLink = linkJson?.let {
            try { Gson().fromJson(it, ClientLink::class.java) } catch (_: Exception) { null }
        }

        for ((sender, pair) in grouped) {
            val fullBody = pair.first.toString()
            val ts = pair.second
            val parsed = SmsTtsParser.parseIncoming(fullBody)
            if (parsed is SmsParseResult.Ignore) continue

            val dedupId = SmsTtsParser.buildDedupId(sender, fullBody, ts)
            if (TtsPrefs.isSeen(appCtx, dedupId)) continue

            val (readableText, priority) = when (parsed) {
                is SmsParseResult.Encrypted -> {
                    if (!TtsPrefs.getReadEncryptedRoute(appCtx)) {
                        Log.d(TAG, "Ignoring encrypted SMS: encrypted reading disabled in settings")
                        continue
                    }
                    val key = clientLink?.key
                    if (key.isNullOrBlank()) {
                        Log.w(TAG, "Ignoring encrypted SMS: no local E2EE key available")
                        continue
                    }
                    val decrypted = E2eeCrypto.decrypt(parsed.cipher, key)
                    if (decrypted.isNullOrBlank()) {
                        Log.w(TAG, "Ignoring encrypted SMS: decryption failed")
                        continue
                    }
                    decrypted to ReadPriority.SMS_ENCRYPTED
                }
                is SmsParseResult.TaggedPlain -> parsed.text to ReadPriority.SMS
                SmsParseResult.Ignore -> continue
            }

            TtsPrefs.markSeen(appCtx, dedupId)
            val isEncryptedSms = parsed is SmsParseResult.Encrypted
            val displayForInbox = when (parsed) {
                is SmsParseResult.Encrypted -> parsed.cipher
                is SmsParseResult.TaggedPlain -> parsed.text
                SmsParseResult.Ignore -> ""
            }
            com.mattaatta.tts.ClientSmsInboxStore.upsert(
                appCtx,
                com.mattaatta.tts.ClientSmsMessage(
                    id = dedupId,
                    sender = sender,
                    displayText = displayForInbox,
                    encrypted = isEncryptedSms,
                    timestamp = ts
                )
            )
            Log.i(TAG, "Enqueueing SMS for TTS (priority=$priority, id=$dedupId)")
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

    companion object {
        private const val TAG = "SmsTtsReceiver"
    }
}
