package com.mattaatta.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.wifi.WifiManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.google.firebase.firestore.DocumentChange
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.gson.Gson
import com.mattaatta.MainActivity
import com.mattaatta.crypto.E2eeCrypto
import com.mattaatta.model.ClientLink
import com.mattaatta.model.Route
import com.mattaatta.tts.HeadsetHelper
import com.mattaatta.tts.TtsPrefs
import com.mattaatta.tts.TtsSpeaker

class ClientTtsListenerService : Service() {

    private var messagesListener: ListenerRegistration? = null
    private var docListener: ListenerRegistration? = null
    private var activeChannel: String? = null
    private var serviceWakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var audioManager: AudioManager? = null

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            if (HeadsetHelper.isHeadsetConnected(this@ClientTtsListenerService)) {
                Log.i(TAG, "Headset connected in background; resuming pending TTS")
                TtsSpeaker.resumePendingIfReady(this@ClientTtsListenerService)
            }
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            if (!HeadsetHelper.isHeadsetConnected(this@ClientTtsListenerService)) {
                Log.i(TAG, "Headset disconnected in background; pausing TTS")
                TtsSpeaker.stop(clearPending = false)
            }
        }
    }

    @Volatile
    private var isInitialized = false
    private var serviceStartMs: Long = 0L

    override fun onCreate() {
        super.onCreate()
        serviceStartMs = System.currentTimeMillis()
        createNotificationChannel()
        TtsSpeaker.init(this)

        audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        audioManager?.registerAudioDeviceCallback(audioDeviceCallback, Handler(Looper.getMainLooper()))

        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        serviceWakeLock = pm?.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "Mattaatta::ClientListenerWakeLock"
        )?.apply {
            setReferenceCounted(false)
            try { acquire() } catch (_: Exception) {}
        }

        val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        val lockMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            WifiManager.WIFI_MODE_FULL_LOW_LATENCY
        } else {
            @Suppress("DEPRECATION")
            WifiManager.WIFI_MODE_FULL_HIGH_PERF
        }
        wifiLock = wm?.createWifiLock(lockMode, "Mattaatta::ClientListenerWifiLock")?.apply {
            setReferenceCounted(false)
            try { acquire() } catch (_: Exception) {}
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        val link = loadClientLink()
        if (link == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        startForeground(NOTIFICATION_ID, buildNotification())
        isRunning = true

        if (activeChannel != link.channel) {
            attachListeners(link)
        }
        return START_STICKY
    }

    private fun loadClientLink(): ClientLink? {
        val json = getSharedPreferences(TtsPrefs.PREFS_NAME, Context.MODE_PRIVATE)
            .getString(TtsPrefs.KEY_CHANNEL_ID, null) ?: return null
        return try {
            Gson().fromJson(json, ClientLink::class.java)
        } catch (_: Exception) {
            null
        }
    }

    private fun attachListeners(link: ClientLink) {
        detachListeners()
        activeChannel = link.channel
        val firestore = FirebaseFirestore.getInstance()
        val channelRef = firestore.collection("channels").document(link.channel)

        docListener = channelRef.addSnapshotListener { snap, e ->
            if (e != null || snap == null) return@addSnapshotListener
            if (!snap.exists() || snap.getBoolean("unlinked") == true) {
                Log.i(TAG, "Channel unlinked, stopping ClientTtsListenerService")
                stopSelf()
            }
        }

        messagesListener = channelRef
            .collection("messages")
            .orderBy("ts", Query.Direction.DESCENDING)
            .addSnapshotListener { snap, e ->
                if (e != null) {
                    Log.w(TAG, "Messages listener error: ${e.code} ${e.message}")
                    return@addSnapshotListener
                }
                if (snap == null) return@addSnapshotListener

                // Cancela imediatamente qualquer leitura se a mensagem for apagada pelo operador / auto-exclusão.
                snap.documentChanges
                    .filter { it.type == DocumentChange.Type.REMOVED }
                    .forEach { change ->
                        TtsSpeaker.cancelIfMessageDeleted(this, change.document.id)
                    }

                val recentThresholdMs = serviceStartMs - 60_000L
                val toRead = if (!isInitialized) {
                    isInitialized = true
                    val docs = snap.documents
                    if (!TtsPrefs.hasSeenAny(this)) {
                        // Primeiro arranque: evita ler todo o histórico antigo, mas lê mensagens recentes.
                        val oldDocs = docs.filter { (it.getLong("ts") ?: 0L) < recentThresholdMs }
                        TtsPrefs.markAllSeen(this, oldDocs.map { it.id })
                        docs.filter {
                            (it.getLong("ts") ?: 0L) >= recentThresholdMs && !TtsPrefs.isSeen(this, it.id)
                        }
                    } else {
                        // Reinício do serviço: lê qualquer mensagem ainda não vista (mesmo se > 60s durante Doze).
                        docs.filter { !TtsPrefs.isSeen(this, it.id) }
                    }
                } else {
                    snap.documentChanges
                        .filter { it.type == DocumentChange.Type.ADDED }
                        .map { it.document }
                        .filter { !TtsPrefs.isSeen(this, it.id) }
                }

                if (toRead.isEmpty()) return@addSnapshotListener
                val ordered = toRead.sortedBy { it.getLong("ts") ?: 0L }
                TtsPrefs.markAllSeen(this, ordered.map { it.id })

                ordered.forEach { doc ->
                    val remoteExpiryMs = doc.getLong("autoDeleteAtMs") ?: 0L
                    val autoDeleteMinutes = (doc.getLong("autoDeleteMinutes") ?: 0L).toInt()
                    // Calcula a expiração localmente usando a duração em minutos para evitar
                    // cortes prematuros quando os relógios do operador e do cliente diferem.
                    val effectiveExpiryMs = if (autoDeleteMinutes > 0) {
                        com.mattaatta.tts.AutoDeleteHelper.computeExpiryMs(System.currentTimeMillis(), autoDeleteMinutes)
                    } else {
                        remoteExpiryMs
                    }
                    if (com.mattaatta.tts.AutoDeleteHelper.isExpired(effectiveExpiryMs)) {
                        TtsSpeaker.cancelIfMessageDeleted(this, doc.id)
                        return@forEach
                    }

                    val routeName = doc.getString("route") ?: Route.APP_DIRETO.name
                    val route = try { Route.valueOf(routeName) } catch (_: Exception) { Route.APP_DIRETO }
                    val headsetOk = HeadsetHelper.isHeadsetConnected(this)
                    val isRouteEnabled = when (route) {
                        Route.APP_DIRETO -> TtsPrefs.getReadAppRoute(this)
                        Route.DIRECT_ENCRYPTED -> TtsPrefs.getReadEncryptedRoute(this)
                        else -> false
                    }
                    if (!isRouteEnabled) return@forEach

                    val rawText = if (route == Route.DIRECT_ENCRYPTED) {
                        val cipher = doc.getString("cipher") ?: ""
                        E2eeCrypto.decrypt(cipher, link.key) ?: ""
                    } else {
                        doc.getString("text") ?: ""
                    }
                    if (rawText.isNotBlank()) {
                        // Mesmo se !headsetOk, TtsSpeaker guarda o estado pendente para iniciar assim que o auricular ligar.
                        val readPriority = if (route == Route.DIRECT_ENCRYPTED) {
                            com.mattaatta.tts.ReadPriority.APP_ENCRYPTED
                        } else {
                            com.mattaatta.tts.ReadPriority.APP
                        }
                        TtsSpeaker.speak(
                            context = this,
                            text = rawText,
                            repetitions = TtsPrefs.getPhraseRepetitions(this),
                            messageId = doc.id,
                            requireHeadset = true,
                            autoDeleteAtMs = effectiveExpiryMs,
                            initialCompleted = 0,
                            trackPending = true,
                            priority = readPriority
                        )
                    }
                }
            }
    }

    private fun detachListeners() {
        messagesListener?.remove()
        messagesListener = null
        docListener?.remove()
        docListener = null
        activeChannel = null
        isInitialized = false
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Leitura automática de mensagens",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Mantém a leitura de mensagens por voz ativa em segundo plano."
                setSound(null, null)
                enableVibration(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Mattaatta — Escuta ativa")
            .setContentText("A ler novas mensagens assim que chegarem.")
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentIntent(pi)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        // Mantém a escuta ativa mesmo depois de deslizar a app dos recentes.
        if (loadClientLink() != null) {
            start(this)
        }
    }

    override fun onDestroy() {
        isRunning = false
        detachListeners()
        try {
            audioManager?.unregisterAudioDeviceCallback(audioDeviceCallback)
        } catch (_: Exception) {}
        audioManager = null
        try {
            if (serviceWakeLock?.isHeld == true) serviceWakeLock?.release()
        } catch (_: Exception) {}
        serviceWakeLock = null
        try {
            if (wifiLock?.isHeld == true) wifiLock?.release()
        } catch (_: Exception) {}
        wifiLock = null
        TtsSpeaker.releaseIfIdle()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        private const val TAG = "ClientTtsService"
        private const val CHANNEL_ID = "mattaatta_tts_listener"
        private const val NOTIFICATION_ID = 4102
        const val ACTION_STOP = "com.mattaatta.ACTION_STOP_TTS_SERVICE"

        @Volatile
        var isRunning: Boolean = false
            private set

        fun start(context: Context) {
            val intent = Intent(context, ClientTtsListenerService::class.java)
            try {
                ContextCompat.startForegroundService(context, intent)
            } catch (e: Exception) {
                Log.w(TAG, "Unable to start ClientTtsListenerService", e)
            }
        }

        fun stop(context: Context) {
            try {
                val intent = Intent(context, ClientTtsListenerService::class.java).apply {
                    action = ACTION_STOP
                }
                context.startService(intent)
            } catch (_: Exception) {
                try {
                    context.stopService(Intent(context, ClientTtsListenerService::class.java))
                } catch (_: Exception) {}
            }
        }
    }
}
