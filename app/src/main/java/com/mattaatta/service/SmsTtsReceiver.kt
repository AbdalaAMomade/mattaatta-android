package com.mattaatta.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.provider.Telephony
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
 * Mantém WakeLock + goAsync() para funcionar mesmo com o telemóvel bloqueado / ecrã apagado.
 */
class SmsTtsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return

        val pendingResult = try { goAsync() } catch (_: Exception) { null }
        var deferFinish = false
        val appCtx = context.applicationContext
        val pm = appCtx.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Mattaatta::SmsTtsReceiverLock")?.apply {
            setReferenceCounted(false)
            try { acquire(20_000L) } catch (_: Exception) {}
        }

        try {
            val prefs = appCtx.getSharedPreferences(TtsPrefs.PREFS_NAME, Context.MODE_PRIVATE)
            val linkJson = prefs.getString(TtsPrefs.KEY_CHANNEL_ID, null)
            val hasClientLink = !linkJson.isNullOrBlank()

            // Só ignora se estiver em modo Operador puro (sem vínculo de cliente).
            if (prefs.getBoolean("operator_logged_in", false) && !hasClientLink) {
                lastSmsDiagnostic = "Ignorado: dispositivo em modo Operador"
                Log.d(TAG, lastSmsDiagnostic)
                return
            }

            if (!TtsPrefs.getReadSmsRoute(appCtx)) {
                lastSmsDiagnostic = "Ignorado: interruptor Ler SMS desligado"
                Log.d(TAG, lastSmsDiagnostic)
                return
            }

            val messages = try {
                Telephony.Sms.Intents.getMessagesFromIntent(intent)
            } catch (e: Exception) {
                lastSmsDiagnostic = "Erro ao extrair SMS: ${e.message}"
                Log.w(TAG, lastSmsDiagnostic, e)
                return
            }
            if (messages.isNullOrEmpty()) {
                lastSmsDiagnostic = "SMS recebido vazio"
                return
            }

            // Concatena SMS multipart agrupados pelo remetente.
            val grouped = linkedMapOf<String, Pair<StringBuilder, Long>>()
            for (sms in messages) {
                val sender = sms.originatingAddress.orEmpty()
                val body = sms.messageBody.orEmpty()
                val ts = sms.timestampMillis
                val entry = grouped.getOrPut(sender) { StringBuilder() to ts }
                entry.first.append(body)
            }

            val clientLink = linkJson?.let {
                try { Gson().fromJson(it, ClientLink::class.java) } catch (_: Exception) { null }
            }

            for ((sender, pair) in grouped) {
                val fullBody = pair.first.toString()
                val ts = pair.second
                val parsed = SmsTtsParser.parseIncoming(fullBody)
                if (parsed is SmsParseResult.Ignore) {
                    lastSmsDiagnostic = "Ignorado (sem código [MTT]/e2e.v1.): de $sender"
                    Log.d(TAG, lastSmsDiagnostic)
                    continue
                }

                val dedupId = SmsTtsParser.buildDedupId(sender, fullBody, ts)
                if (TtsPrefs.isSeen(appCtx, dedupId)) {
                    Log.d(TAG, "Duplicate SMS ignored (id=$dedupId)")
                    continue
                }

                val (readableText, priority) = when (parsed) {
                    is SmsParseResult.Encrypted -> {
                        if (!TtsPrefs.getReadEncryptedRoute(appCtx)) {
                            lastSmsDiagnostic = "SMS encriptado ignorado: opção encriptada desligada"
                            Log.d(TAG, lastSmsDiagnostic)
                            continue
                        }
                        val key = clientLink?.key
                        if (key.isNullOrBlank()) {
                            lastSmsDiagnostic = "SMS encriptado ignorado: chave E2EE ausente"
                            Log.w(TAG, lastSmsDiagnostic)
                            continue
                        }
                        val decrypted = E2eeCrypto.decrypt(parsed.cipher, key)
                        if (decrypted.isNullOrBlank()) {
                            lastSmsDiagnostic = "SMS encriptado: falha ao decifrar"
                            Log.w(TAG, lastSmsDiagnostic)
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

                // Garante que o serviço de escuta está ativo quando há vínculo de cliente.
                if (hasClientLink && !ClientTtsListenerService.isRunning) {
                    ClientTtsListenerService.start(appCtx)
                }

                lastSmsDiagnostic = if (isEncryptedSms) {
                    "SMS encriptado enfileirado (de $sender)"
                } else {
                    "SMS [MTT] enfileirado (de $sender)"
                }
                Log.i(TAG, "$lastSmsDiagnostic (priority=$priority, id=$dedupId)")

                // Encaminha primeiro para o ForegroundService; se o Android bloquear arranque em background,
                // usa fallback direto segurando WakeLock + goAsync() por até 8s para garantir início imediato.
                val handedOff = ClientTtsListenerService.startForSpeech(
                    context = appCtx,
                    text = readableText,
                    messageId = dedupId,
                    repetitions = TtsPrefs.getPhraseRepetitions(appCtx),
                    priorityRank = priority.rank,
                    autoDeleteAtMs = 0L
                )
                if (!handedOff) {
                    deferFinish = true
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
                    android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
                        try {
                            if (wakeLock?.isHeld == true) wakeLock.release()
                        } catch (_: Exception) {}
                        try {
                            pendingResult?.finish()
                        } catch (_: Exception) {}
                    }, 15_000L)
                }
            }
        } finally {
            if (!deferFinish) {
                try {
                    if (wakeLock?.isHeld == true) wakeLock.release()
                } catch (_: Exception) {}
                try {
                    pendingResult?.finish()
                } catch (_: Exception) {}
            }
        }
    }

    companion object {
        private const val TAG = "SmsTtsReceiver"

        var lastSmsDiagnostic by mutableStateOf("Nenhum SMS recebido nesta sessão")
            private set
    }
}
