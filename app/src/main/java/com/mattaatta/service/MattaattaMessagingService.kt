package com.mattaatta.service

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import com.google.gson.Gson
import com.mattaatta.crypto.E2eeCrypto
import com.mattaatta.model.ClientLink
import com.mattaatta.model.Route
import com.mattaatta.tts.AutoDeleteHelper
import com.mattaatta.tts.ReadPriority
import com.mattaatta.tts.TtsPrefs
import com.mattaatta.tts.TtsSpeaker

/**
 * Recebe data messages FCM de alta prioridade (priority = "high") para acordar o
 * dispositivo mesmo em Doze / ecrã bloqueado / app fechada e disparar a leitura TTS.
 */
class MattaattaMessagingService : FirebaseMessagingService() {

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        val appCtx = applicationContext
        val prefs = appCtx.getSharedPreferences(TtsPrefs.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_FCM_TOKEN, token).apply()

        val linkJson = prefs.getString(TtsPrefs.KEY_CHANNEL_ID, null) ?: return
        val link = try {
            Gson().fromJson(linkJson, ClientLink::class.java)
        } catch (_: Exception) {
            null
        } ?: return

        uploadTokenToChannel(link.channel, token)
    }

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)
        val data = remoteMessage.data
        if (data["type"] != "channel_message") return

        val appCtx = applicationContext
        val pm = appCtx.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Mattaatta::FcmWakeLock")?.apply {
            setReferenceCounted(false)
            try { acquire(20_000L) } catch (_: Exception) {}
        }

        try {
            val prefs = appCtx.getSharedPreferences(TtsPrefs.PREFS_NAME, Context.MODE_PRIVATE)
            val linkJson = prefs.getString(TtsPrefs.KEY_CHANNEL_ID, null) ?: return
            val link = try {
                Gson().fromJson(linkJson, ClientLink::class.java)
            } catch (_: Exception) {
                null
            } ?: return

            val channelId = data["channelId"].orEmpty()
            if (channelId.isNotBlank() && channelId != link.channel) return

            val msgId = data["msgId"].orEmpty()
            if (msgId.isBlank() || TtsPrefs.isSeen(appCtx, msgId)) return

            val autoDeleteMinutes = data["autoDeleteMinutes"]?.toIntOrNull() ?: 0
            val remoteExpiryMs = data["autoDeleteAtMs"]?.toLongOrNull() ?: 0L
            val effectiveExpiryMs = if (autoDeleteMinutes > 0) {
                AutoDeleteHelper.computeExpiryMs(System.currentTimeMillis(), autoDeleteMinutes)
            } else {
                remoteExpiryMs
            }
            if (AutoDeleteHelper.isExpired(effectiveExpiryMs)) {
                TtsPrefs.markSeen(appCtx, msgId)
                TtsSpeaker.cancelIfMessageDeleted(appCtx, msgId)
                return
            }

            val routeName = data["route"] ?: Route.APP_DIRETO.name
            val route = try { Route.valueOf(routeName) } catch (_: Exception) { Route.APP_DIRETO }
            val routeEnabled = when (route) {
                Route.APP_DIRETO -> TtsPrefs.getReadAppRoute(appCtx)
                Route.DIRECT_ENCRYPTED -> TtsPrefs.getReadEncryptedRoute(appCtx)
                else -> false
            }
            if (!routeEnabled) return

            val readableText = if (route == Route.DIRECT_ENCRYPTED) {
                val cipher = data["cipher"].orEmpty()
                E2eeCrypto.decrypt(cipher, link.key)
            } else {
                data["text"].orEmpty()
            }
            if (readableText.isNullOrBlank()) {
                Log.w(TAG, "FCM message $msgId empty or failed to decrypt")
                return
            }

            TtsPrefs.markSeen(appCtx, msgId)
            val priority = if (route == Route.DIRECT_ENCRYPTED) {
                ReadPriority.APP_ENCRYPTED
            } else {
                ReadPriority.APP
            }

            val handedOff = ClientTtsListenerService.startForSpeech(
                context = appCtx,
                text = readableText,
                messageId = msgId,
                repetitions = TtsPrefs.getPhraseRepetitions(appCtx),
                priorityRank = priority.rank,
                autoDeleteAtMs = effectiveExpiryMs
            )
            if (!handedOff) {
                TtsSpeaker.speak(
                    context = appCtx,
                    text = readableText,
                    repetitions = TtsPrefs.getPhraseRepetitions(appCtx),
                    messageId = msgId,
                    requireHeadset = true,
                    autoDeleteAtMs = effectiveExpiryMs,
                    initialCompleted = 0,
                    trackPending = true,
                    priority = priority
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error handling FCM high-priority message", e)
        } finally {
            Handler(Looper.getMainLooper()).postDelayed({
                try {
                    if (wakeLock?.isHeld == true) wakeLock.release()
                } catch (_: Exception) {}
            }, 15_000L)
        }
    }

    companion object {
        private const val TAG = "MattaattaFCM"
        const val KEY_FCM_TOKEN = "client_fcm_token"

        fun uploadTokenToChannel(channelId: String, token: String) {
            if (channelId.isBlank() || token.isBlank()) return
            FirebaseFirestore.getInstance()
                .collection("channels")
                .document(channelId)
                .update(
                    mapOf(
                        "fcmToken" to token,
                        "fcmUpdatedAtMs" to System.currentTimeMillis()
                    )
                )
                .addOnFailureListener { e ->
                    Log.w(TAG, "Failed uploading FCM token to channel $channelId: ${e.localizedMessage}")
                }
        }
    }
}
