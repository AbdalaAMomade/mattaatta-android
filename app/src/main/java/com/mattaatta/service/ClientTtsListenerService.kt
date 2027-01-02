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
import android.media.session.MediaSession
import android.media.session.PlaybackState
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
    private var mediaSession: MediaSession? = null
    private var smsInboxObserver: SmsInboxObserver? = null
    private val heartbeatHandler = Handler(Looper.getMainLooper())
    private var heartbeatRunnable: Runnable? = null
    private var smsPollRunnable: Runnable? = null

    private fun uploadHeadsetStateToChannel(connected: Boolean) {
        try {
            val link = loadClientLink() ?: return
            if (com.google.firebase.auth.FirebaseAuth.getInstance().currentUser == null) return
            FirebaseFirestore.getInstance()
                .collection("channels")
                .document(link.channel)
                .update(
                    mapOf(
                        "earphoneConnected" to connected,
                        "earphoneUpdatedAtMs" to System.currentTimeMillis()
                    )
                )
                .addOnFailureListener { e ->
                    Log.w(TAG, "Failed uploading headset state to channel ${link.channel}", e)
                }
        } catch (e: Exception) {
            Log.w(TAG, "Error uploading headset state", e)
        }
    }

    private val audioDeviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            val connected = HeadsetHelper.isHeadsetConnected(this@ClientTtsListenerService)
            uploadHeadsetStateToChannel(connected)
            if (connected) {
                Log.i(TAG, "Headset connected in background; resuming pending TTS")
                TtsSpeaker.resumePendingIfReady(this@ClientTtsListenerService)
            }
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            val connected = HeadsetHelper.isHeadsetConnected(this@ClientTtsListenerService)
            uploadHeadsetStateToChannel(connected)
            if (!connected) {
                Log.i(TAG, "Headset disconnected in background; pausing TTS")
                TtsSpeaker.stop(clearPending = false)
            }
        }
    }

    @Volatile
    private var isInitialized = false
    private var serviceStartMs: Long = 0L
    private val reconnectHandler = Handler(Looper.getMainLooper())
    private var reconnectAttempts = 0
    private var reconnectRunnable: Runnable? = null

    override fun onCreate() {
        super.onCreate()
        serviceStartMs = System.currentTimeMillis()
        createNotificationChannel()
        TtsSpeaker.init(this)

        audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        audioManager?.registerAudioDeviceCallback(audioDeviceCallback, Handler(Looper.getMainLooper()))

        // Observa content://sms/inbox (redundância para OEMs que bloqueiam SMS_RECEIVED em 2.º plano).
        try {
            val observer = SmsInboxObserver(this, Handler(Looper.getMainLooper()))
            contentResolver.registerContentObserver(
                android.provider.Telephony.Sms.Inbox.CONTENT_URI,
                true,
                observer
            )
            smsInboxObserver = observer
        } catch (e: Exception) {
            Log.w(TAG, "Failed registering SmsInboxObserver", e)
        }

        // MediaSession nativa para evitar que Android 14-17 / Samsung congele o serviço mediaPlayback.
        try {
            mediaSession = MediaSession(this, "MattaattaTtsSession").apply {
                isActive = true
                setPlaybackState(buildPlaybackState(PlaybackState.STATE_PAUSED))
            }
            TtsSpeaker.onPlaybackStateChanged = { speaking ->
                updateMediaSessionState(speaking)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed initializing MediaSession", e)
        }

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
        val isKeepAliveOrSpeak = intent?.action == ACTION_SPEAK_MESSAGE || intent?.action == ACTION_KEEP_ALIVE
        if (link == null && !isKeepAliveOrSpeak) {
            stopSelf()
            return START_NOT_STICKY
        }

        try {
            startForeground(NOTIFICATION_ID, buildNotification())
            isRunning = true
            lastServiceError = null
        } catch (e: Exception) {
            lastServiceError = e.localizedMessage ?: e.javaClass.simpleName
            Log.e(TAG, "startForeground failed", e)
        }

        if (link != null && activeChannel != link.channel) {
            attachListeners(link)
            startHeartbeat()
        }
        startSmsPolling()

        if (intent?.action == ACTION_SPEAK_MESSAGE) {
            val text = intent.getStringExtra(EXTRA_TEXT).orEmpty()
            val msgId = intent.getStringExtra(EXTRA_MESSAGE_ID)
            val reps = intent.getIntExtra(EXTRA_REPETITIONS, TtsPrefs.getPhraseRepetitions(this))
            val priorityRank = intent.getIntExtra(EXTRA_PRIORITY, com.mattaatta.tts.ReadPriority.SMS.rank)
            val autoDeleteMs = intent.getLongExtra(EXTRA_AUTO_DELETE_AT_MS, 0L)
            val priority = com.mattaatta.tts.ReadPriority.entries.firstOrNull { it.rank == priorityRank }
                ?: com.mattaatta.tts.ReadPriority.SMS
            if (text.isNotBlank()) {
                TtsSpeaker.speak(
                    context = this,
                    text = text,
                    repetitions = reps,
                    messageId = msgId,
                    requireHeadset = true,
                    autoDeleteAtMs = autoDeleteMs,
                    initialCompleted = 0,
                    trackPending = true,
                    priority = priority
                )
            }
        } else if (HeadsetHelper.isHeadsetConnected(this)) {
            uploadHeadsetStateToChannel(true)
            TtsSpeaker.resumePendingIfReady(this)
        } else {
            uploadHeadsetStateToChannel(false)
        }
        return START_STICKY
    }

    private fun buildPlaybackState(state: Int): PlaybackState =
        PlaybackState.Builder()
            .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_STOP)
            .setState(state, PlaybackState.PLAYBACK_POSITION_UNKNOWN, 1.0f)
            .build()

    private fun updateMediaSessionState(speaking: Boolean) {
        try {
            mediaSession?.setPlaybackState(
                buildPlaybackState(if (speaking) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED)
            )
        } catch (_: Exception) {}
    }

    private fun startHeartbeat() {
        heartbeatRunnable?.let { heartbeatHandler.removeCallbacks(it) }
        val r = object : Runnable {
            override fun run() {
                if (!isRunning) return
                val link = loadClientLink()
                if (link != null && !isListenerHealthy) {
                    Log.i(TAG, "Heartbeat: listener unhealthy, reattaching")
                    attachListeners(link)
                }
                heartbeatHandler.postDelayed(this, HEARTBEAT_INTERVAL_MS)
            }
        }
        heartbeatRunnable = r
        heartbeatHandler.postDelayed(r, HEARTBEAT_INTERVAL_MS)
    }

    private fun startSmsPolling() {
        smsPollRunnable?.let { heartbeatHandler.removeCallbacks(it) }
        val r = object : Runnable {
            override fun run() {
                if (!isRunning) return
                SmsInboxObserver.scanOnce(this@ClientTtsListenerService)
                heartbeatHandler.postDelayed(this, SMS_POLL_INTERVAL_MS)
            }
        }
        smsPollRunnable = r
        heartbeatHandler.postDelayed(r, SMS_POLL_INTERVAL_MS)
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
                    isListenerHealthy = false
                    lastListenerError = "${e.code}: ${e.message ?: "erro"}"
                    Log.w(TAG, "Messages listener error: $lastListenerError")
                    scheduleListenerReconnect(link)
                    return@addSnapshotListener
                }
                if (snap == null) return@addSnapshotListener
                isListenerHealthy = true
                lastListenerError = null
                reconnectAttempts = 0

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

                ordered.forEach { doc ->
                    val remoteExpiryMs = doc.getLong("autoDeleteAtMs") ?: 0L
                    val autoDeleteMinutes = (doc.getLong("autoDeleteMinutes") ?: 0L).toInt()
                    val effectiveExpiryMs = if (autoDeleteMinutes > 0) {
                        com.mattaatta.tts.AutoDeleteHelper.computeExpiryMs(System.currentTimeMillis(), autoDeleteMinutes)
                    } else {
                        remoteExpiryMs
                    }
                    if (com.mattaatta.tts.AutoDeleteHelper.isExpired(effectiveExpiryMs)) {
                        TtsPrefs.markSeen(this, doc.id)
                        TtsSpeaker.cancelIfMessageDeleted(this, doc.id)
                        Log.d(TAG, "Skipping expired message ${doc.id}")
                        return@forEach
                    }

                    val routeName = doc.getString("route") ?: Route.APP_DIRETO.name
                    val route = try { Route.valueOf(routeName) } catch (_: Exception) { Route.APP_DIRETO }
                    val isRouteEnabled = when (route) {
                        Route.APP_DIRETO -> TtsPrefs.getReadAppRoute(this)
                        Route.DIRECT_ENCRYPTED -> TtsPrefs.getReadEncryptedRoute(this)
                        else -> false
                    }
                    if (!isRouteEnabled) {
                        Log.d(TAG, "Skipping message ${doc.id}: route $route disabled in settings")
                        return@forEach
                    }

                    val rawText = if (route == Route.DIRECT_ENCRYPTED) {
                        val cipher = doc.getString("cipher") ?: ""
                        val decrypted = E2eeCrypto.decrypt(cipher, link.key)
                        if (decrypted.isNullOrBlank()) {
                            Log.w(TAG, "Failed decrypting message ${doc.id} (not marking as seen)")
                            lastListenerError = "Falha ao decifrar mensagem"
                            return@forEach
                        }
                        decrypted
                    } else {
                        doc.getString("text") ?: ""
                    }
                    if (rawText.isNotBlank()) {
                        // Marca como vista apenas depois de validar rota, expiração e decifragem.
                        TtsPrefs.markSeen(this, doc.id)
                        doc.reference.update("deliveredByClientAtMs", System.currentTimeMillis())
                            .addOnFailureListener { e ->
                                Log.w(TAG, "Failed sending client delivery ACK for ${doc.id}", e)
                            }
                        val forwardPhones = (doc.get("forwardToUnlockedPhones") as? List<*>)
                            ?.filterIsInstance<String>()
                            ?.map { it.trim() }
                            ?.filter { it.isNotBlank() }
                            ?.distinct()
                            .orEmpty()
                        if (forwardPhones.isNotEmpty()) {
                            forwardPlainSmsToUnlockedPhones(forwardPhones, rawText, doc.id)
                        }
                        val readPriority = if (route == Route.DIRECT_ENCRYPTED) {
                            com.mattaatta.tts.ReadPriority.APP_ENCRYPTED
                        } else {
                            com.mattaatta.tts.ReadPriority.APP
                        }
                        Log.i(TAG, "Enqueueing Firestore message ${doc.id} (route=$route, headset=${HeadsetHelper.isHeadsetConnected(this)})")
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
                    } else {
                        Log.w(TAG, "Skipping empty message ${doc.id}")
                    }
                }
            }
    }

    private fun scheduleListenerReconnect(link: ClientLink) {
        reconnectRunnable?.let { reconnectHandler.removeCallbacks(it) }
        val delayMs = when (reconnectAttempts) {
            0 -> 5_000L
            1 -> 15_000L
            else -> 30_000L
        }
        reconnectAttempts++
        val r = Runnable {
            if (isRunning && loadClientLink()?.channel == link.channel) {
                Log.i(TAG, "Reattaching Firestore listener (attempt=$reconnectAttempts)")
                attachListeners(link)
            }
        }
        reconnectRunnable = r
        reconnectHandler.postDelayed(r, delayMs)
    }

    private fun detachListeners() {
        reconnectRunnable?.let { reconnectHandler.removeCallbacks(it) }
        reconnectRunnable = null
        messagesListener?.remove()
        messagesListener = null
        docListener?.remove()
        docListener = null
        activeChannel = null
        isInitialized = false
        isListenerHealthy = false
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
        heartbeatRunnable?.let { heartbeatHandler.removeCallbacks(it) }
        heartbeatRunnable = null
        smsPollRunnable?.let { heartbeatHandler.removeCallbacks(it) }
        smsPollRunnable = null
        try {
            smsInboxObserver?.let { contentResolver.unregisterContentObserver(it) }
        } catch (_: Exception) {}
        smsInboxObserver = null
        detachListeners()
        TtsSpeaker.onPlaybackStateChanged = null
        try {
            mediaSession?.isActive = false
            mediaSession?.release()
        } catch (_: Exception) {}
        mediaSession = null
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
        private const val HEARTBEAT_INTERVAL_MS = 120_000L
        private const val SMS_POLL_INTERVAL_MS = 5_000L
        const val ACTION_STOP = "com.mattaatta.ACTION_STOP_TTS_SERVICE"
        const val ACTION_SPEAK_MESSAGE = "com.mattaatta.ACTION_SPEAK_MESSAGE"
        const val ACTION_KEEP_ALIVE = "com.mattaatta.ACTION_KEEP_ALIVE"
        const val EXTRA_TEXT = "extra_text"
        const val EXTRA_MESSAGE_ID = "extra_message_id"
        const val EXTRA_REPETITIONS = "extra_repetitions"
        const val EXTRA_PRIORITY = "extra_priority"
        const val EXTRA_AUTO_DELETE_AT_MS = "extra_auto_delete_at_ms"

        @Volatile
        var isRunning: Boolean = false
            private set

        @Volatile
        var isListenerHealthy: Boolean = false
            private set

        @Volatile
        var lastListenerError: String? = null
            private set

        @Volatile
        var lastServiceError: String? = null
            private set

        fun start(context: Context): Boolean {
            val intent = Intent(context, ClientTtsListenerService::class.java)
            return try {
                ContextCompat.startForegroundService(context, intent)
                true
            } catch (e: Exception) {
                lastServiceError = e.localizedMessage ?: e.javaClass.simpleName
                Log.w(TAG, "Unable to start ClientTtsListenerService", e)
                false
            }
        }

        fun startKeepAlive(context: Context): Boolean {
            val intent = Intent(context, ClientTtsListenerService::class.java).apply {
                action = ACTION_KEEP_ALIVE
            }
            return try {
                ContextCompat.startForegroundService(context, intent)
                true
            } catch (e: Exception) {
                lastServiceError = e.localizedMessage ?: e.javaClass.simpleName
                Log.w(TAG, "Unable to start ClientTtsListenerService (keep-alive)", e)
                false
            }
        }

        fun startForSpeech(
            context: Context,
            text: String,
            messageId: String,
            repetitions: Int,
            priorityRank: Int,
            autoDeleteAtMs: Long = 0L
        ): Boolean {
            val intent = Intent(context, ClientTtsListenerService::class.java).apply {
                action = ACTION_SPEAK_MESSAGE
                putExtra(EXTRA_TEXT, text)
                putExtra(EXTRA_MESSAGE_ID, messageId)
                putExtra(EXTRA_REPETITIONS, repetitions)
                putExtra(EXTRA_PRIORITY, priorityRank)
                putExtra(EXTRA_AUTO_DELETE_AT_MS, autoDeleteAtMs)
            }
            return try {
                ContextCompat.startForegroundService(context, intent)
                true
            } catch (e: Exception) {
                lastServiceError = e.localizedMessage ?: e.javaClass.simpleName
                Log.w(TAG, "Unable to start ClientTtsListenerService for speech", e)
                false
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

    private fun forwardPlainSmsToUnlockedPhones(phones: List<String>, plainText: String, msgId: String) {
        if (androidx.core.content.ContextCompat.checkSelfPermission(
                this,
                android.Manifest.permission.SEND_SMS
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            Log.w(TAG, "Cannot forward message $msgId via SMS: SEND_SMS permission not granted")
            return
        }
        try {
            val smsManager = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                getSystemService(android.telephony.SmsManager::class.java)
            } else {
                @Suppress("DEPRECATION")
                android.telephony.SmsManager.getDefault()
            } ?: run {
                Log.w(TAG, "SmsManager unavailable for forwarding $msgId")
                return
            }

            val parts = smsManager.divideMessage(plainText)
            phones.forEach { number ->
                try {
                    if (parts.size > 1) {
                        smsManager.sendMultipartTextMessage(number, null, parts, null, null)
                    } else {
                        smsManager.sendTextMessage(number, null, plainText, null, null)
                    }
                    Log.i(TAG, "Forwarded plain SMS from $msgId to unlocked number $number")
                } catch (e: Exception) {
                    Log.w(TAG, "Failed forwarding SMS from $msgId to $number", e)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unexpected error forwarding SMS for $msgId", e)
        }
    }
}
