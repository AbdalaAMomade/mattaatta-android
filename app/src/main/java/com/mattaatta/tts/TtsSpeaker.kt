package com.mattaatta.tts

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale
import java.util.UUID

/**
 * Instância única de TextToSpeech / MediaPlayer partilhada por toda a app.
 * - Conta cada repetição APENAS no fim da leitura completa.
 * - Persiste o estado pendente para retomar (ex.: repetições 2 e 3) quando o auricular voltar a ligar.
 * - Respeita o intervalo em minutos entre repetições e cancela imediatamente se a mensagem expirar.
 */
object TtsSpeaker {
    private const val TAG = "TtsSpeaker"

    private data class QueuedClip(
        val token: VoiceToken,
        val delayAfterMs: Long,
        val finishesRepetition: Boolean
    )

    private val mainHandler = Handler(Looper.getMainLooper())
    private var appContext: Context? = null
    private var tts: TextToSpeech? = null
    private var ready = false
    private var initializing = false
    private var wakeLock: PowerManager.WakeLock? = null
    private var audioManager: AudioManager? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private var hasAudioFocus = false
    private const val ALARM_REQUEST_CODE = 4109
    private const val ACTIVE_WAKELOCK_TIMEOUT_MS = 60_000L

    private var mediaPlayer: MediaPlayer? = null
    private val clipQueue = ArrayDeque<QueuedClip>()
    private var scheduledRunnable: Runnable? = null

    private var activeRawText: String = ""
    private var activeFormattedText: String = ""
    private var activeTotalReps: Int = 0
    private var activeCompletedReps: Int = 0
    private var activeAutoDeleteAtMs: Long = 0L
    private var activeTrackPending: Boolean = false
    private var activePriority: Int = ReadPriority.APP.rank
    private var activeEnqueuedAtMs: Long = 0L
    private var currentUtteranceId: String? = null
    private var pendingTtsStart: Boolean = false
    private var requireHeadsetForActive: Boolean = false
    private val pendingQueue = mutableListOf<PendingReadState>()
    private var queueLoadedFromPrefs = false

    var isSpeaking by mutableStateOf(false)
        private set

    var onPlaybackStateChanged: ((Boolean) -> Unit)? = null

    private fun setSpeakingState(speaking: Boolean) {
        if (isSpeaking != speaking) {
            isSpeaking = speaking
            onPlaybackStateChanged?.invoke(speaking)
        }
    }

    var activeMessageId by mutableStateOf<String?>(null)
        private set

    var lastDiagnosticStatus by mutableStateOf("Aguardando mensagem")
        private set

    var pendingQueueCount by mutableStateOf(0)
        private set

    fun init(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        if (wakeLock == null) {
            val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager
            wakeLock = pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Mattaatta::TtsSpeakerWakeLock")?.apply {
                setReferenceCounted(false)
            }
        }
        if (audioManager == null) {
            audioManager = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        }
        ensureEngine()
    }

    private fun acquirePlaybackWakeLock() {
        try {
            wakeLock?.acquire(ACTIVE_WAKELOCK_TIMEOUT_MS)
        } catch (_: Exception) {}
    }

    private fun requestSpeechAudioFocus() {
        if (hasAudioFocus) return
        val am = audioManager ?: return
        try {
            val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = audioFocusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setAcceptsDelayedFocusGain(false)
                    .setOnAudioFocusChangeListener {}
                    .build()
                    .also { audioFocusRequest = it }
                am.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            }
            hasAudioFocus = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } catch (e: Exception) {
            Log.w(TAG, "Failed requesting audio focus", e)
        }
    }

    private fun abandonSpeechAudioFocus() {
        if (!hasAudioFocus) return
        val am = audioManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(null)
            }
        } catch (_: Exception) {}
        hasAudioFocus = false
    }

    private fun scheduleAlarm(context: Context, delayMs: Long) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = PendingIntent.getBroadcast(
            context,
            ALARM_REQUEST_CODE,
            Intent(context, TtsAlarmReceiver::class.java).apply {
                action = TtsAlarmReceiver.ACTION_RESUME_PENDING_TTS
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val triggerAtElapsed = SystemClock.elapsedRealtime() + delayMs.coerceAtLeast(1_000L)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAtElapsed, pi)
            } else {
                am.set(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAtElapsed, pi)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed scheduling TTS wake alarm", e)
        }
    }

    private fun cancelAlarm(context: Context?) {
        val ctx = context ?: return
        val am = ctx.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = PendingIntent.getBroadcast(
            ctx,
            ALARM_REQUEST_CODE,
            Intent(ctx, TtsAlarmReceiver::class.java).apply {
                action = TtsAlarmReceiver.ACTION_RESUME_PENDING_TTS
            },
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) ?: return
        try {
            am.cancel(pi)
            pi.cancel()
        } catch (_: Exception) {}
    }

    private fun ensureEngine() {
        if (ready && tts != null) return
        if (initializing) return
        val ctx = appContext ?: return
        initializing = true

        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {}
        tts = null
        ready = false

        tts = TextToSpeech(ctx) { status ->
            mainHandler.post {
                initializing = false
                if (status == TextToSpeech.SUCCESS) {
                    val engine = tts ?: return@post
                    engine.setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    val chosen = listOf("pt-PT", "pt-BR", "pt")
                        .map { Locale.forLanguageTag(it) }
                        .firstOrNull { engine.isLanguageAvailable(it) >= TextToSpeech.LANG_AVAILABLE }
                    if (chosen != null) {
                        engine.language = chosen
                    }
                    engine.setSpeechRate(TtsPrefs.getSpeechRate(ctx))
                    engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            mainHandler.post {
                                if (utteranceId == currentUtteranceId) {
                                    setSpeakingState(true)
                                }
                            }
                        }

                        override fun onDone(utteranceId: String?) {
                            mainHandler.post {
                                if (utteranceId != currentUtteranceId) return@post
                                onSingleRepetitionCompleted()
                            }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            onError(utteranceId, TextToSpeech.ERROR)
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            Log.w(TAG, "TTS utterance error ($utteranceId): $errorCode")
                            mainHandler.post {
                                if (utteranceId == currentUtteranceId) {
                                    finishPlayback(clearPending = false)
                                    ready = false
                                }
                            }
                        }
                    })
                    ready = true
                    if (pendingTtsStart) {
                        pendingTtsStart = false
                        speakOneTtsRepetition()
                    }
                } else {
                    Log.w(TAG, "TTS init failed: $status")
                    ready = false
                    pendingTtsStart = false
                    finishPlayback(clearPending = false)
                }
            }
        }
    }

    private fun ensureQueueLoaded(ctx: Context) {
        if (!queueLoadedFromPrefs) {
            queueLoadedFromPrefs = true
            pendingQueue.clear()
            pendingQueue.addAll(SmsTtsParser.sortQueue(TtsPrefs.getPendingQueue(ctx)))
            pendingQueueCount = pendingQueue.size
        }
    }

    private fun enqueuePendingItem(ctx: Context, item: PendingReadState) {
        ensureQueueLoaded(ctx)
        if (pendingQueue.any { it.messageId == item.messageId }) return
        pendingQueue.add(item)
        val sorted = SmsTtsParser.sortQueue(pendingQueue)
        pendingQueue.clear()
        pendingQueue.addAll(sorted)
        pendingQueueCount = pendingQueue.size
        TtsPrefs.savePendingQueue(ctx, pendingQueue)
        lastDiagnosticStatus = "Na fila (${pendingQueue.size} pendente(s))"
        Log.d(TAG, "Queued ${item.messageId} (priority=${item.priority}, queueSize=${pendingQueue.size})")
    }

    private fun dequeueAndStartNext(ctx: Context) {
        ensureQueueLoaded(ctx)
        if (pendingQueue.isEmpty()) {
            pendingQueueCount = 0
            return
        }
        if (!HeadsetHelper.isHeadsetConnected(ctx)) {
            lastDiagnosticStatus = "Aguardando auricular (${pendingQueue.size} na fila)"
            return
        }

        while (pendingQueue.isNotEmpty()) {
            val next = pendingQueue.removeAt(0)
            pendingQueueCount = pendingQueue.size
            TtsPrefs.savePendingQueue(ctx, pendingQueue)
            if (AutoDeleteHelper.isExpired(next.autoDeleteAtMs) || next.isComplete) {
                continue
            }
            Log.d(TAG, "Starting next queued message ${next.messageId} (priority=${next.priority}, remaining=${pendingQueue.size})")
            startActiveItem(ctx, next)
            return
        }
    }

    private fun startActiveItem(ctx: Context, item: PendingReadState) {
        TtsPrefs.savePendingRead(ctx, item)
        stopInternal(clearPending = false, startNext = false)
        activeMessageId = item.messageId
        activeRawText = item.text
        activeTotalReps = item.totalRepetitions
        activeCompletedReps = item.completedRepetitions
        activeAutoDeleteAtMs = item.autoDeleteAtMs
        activeTrackPending = true
        activePriority = item.priority
        activeEnqueuedAtMs = item.enqueuedAtMs
        requireHeadsetForActive = true
        startOneRepetition()
    }

    fun speak(
        context: Context,
        text: String,
        repetitions: Int = 1,
        messageId: String? = null,
        requireHeadset: Boolean = false,
        autoDeleteAtMs: Long = 0L,
        initialCompleted: Int = 0,
        trackPending: Boolean = (messageId != null && requireHeadset),
        priority: ReadPriority = ReadPriority.APP
    ) {
        if (text.isBlank()) return
        val ctx = context.applicationContext
        if (AutoDeleteHelper.isExpired(autoDeleteAtMs)) {
            if (messageId != null) cancelIfMessageDeleted(ctx, messageId)
            return
        }
        val total = repetitions.coerceIn(1, 10)
        val completed = initialCompleted.coerceIn(0, total)
        if (completed >= total) {
            if (trackPending) TtsPrefs.savePendingRead(ctx, null)
            return
        }

        val shouldTrack = trackPending && messageId != null
        // Garante que o ForegroundService (MediaSession + WakeLock) está ativo durante toda a leitura,
        // impedindo que o Android/Samsung congele o processo quando o ecrã bloqueia.
        if (requireHeadset && !com.mattaatta.service.ClientTtsListenerService.isRunning) {
            com.mattaatta.service.ClientTtsListenerService.startKeepAlive(ctx)
        }
        init(ctx)
        mainHandler.post {
            ensureQueueLoaded(ctx)
            if (shouldTrack && messageId != null) {
                val item = PendingReadState(
                    messageId = messageId,
                    text = text,
                    totalRepetitions = total,
                    completedRepetitions = completed,
                    nextRunAtMs = 0L,
                    autoDeleteAtMs = autoDeleteAtMs,
                    priority = priority.rank,
                    enqueuedAtMs = System.currentTimeMillis()
                )
                // Não interrompe uma leitura em curso (ou a aguardar intervalo de repetição).
                val headsetConnected = !requireHeadset || HeadsetHelper.isHeadsetConnected(ctx)
                val isBusyWithAnother = headsetConnected &&
                    activeMessageId != null &&
                    activeMessageId != messageId &&
                    (isSpeaking || scheduledRunnable != null || pendingTtsStart)
                if (isBusyWithAnother) {
                    enqueuePendingItem(ctx, item)
                    return@post
                }
                if (requireHeadset && !HeadsetHelper.isHeadsetConnected(ctx)) {
                    val existingPending = TtsPrefs.getPendingRead(ctx)
                    if (existingPending != null && existingPending.messageId != messageId) {
                        enqueuePendingItem(ctx, item)
                    } else {
                        TtsPrefs.savePendingRead(ctx, item)
                    }
                    lastDiagnosticStatus = "Aguardando auricular"
                    Log.d(TAG, "Deferred TTS playback (headset not connected); saved for $messageId")
                    return@post
                }
                startActiveItem(ctx, item)
                return@post
            }

            if (requireHeadset && !HeadsetHelper.isHeadsetConnected(ctx)) {
                Log.d(TAG, "Deferred manual TTS playback (headset not connected)")
                return@post
            }
            stopInternal(clearPending = false, startNext = false)
            activeMessageId = messageId
            activeRawText = text
            activeTotalReps = total
            activeCompletedReps = completed
            activeAutoDeleteAtMs = autoDeleteAtMs
            activeTrackPending = false
            activePriority = priority.rank
            activeEnqueuedAtMs = System.currentTimeMillis()
            requireHeadsetForActive = requireHeadset
            startOneRepetition()
        }
    }

    fun resumePendingIfReady(context: Context) {
        val ctx = context.applicationContext
        init(ctx)
        mainHandler.post {
            ensureQueueLoaded(ctx)
            if (!HeadsetHelper.isHeadsetConnected(ctx)) return@post
            val pending = TtsPrefs.getPendingRead(ctx)
            if (pending == null) {
                if (!isSpeaking && scheduledRunnable == null && !pendingTtsStart) {
                    dequeueAndStartNext(ctx)
                }
                return@post
            }
            if (AutoDeleteHelper.isExpired(pending.autoDeleteAtMs) || pending.isComplete) {
                TtsPrefs.savePendingRead(ctx, null)
                dequeueAndStartNext(ctx)
                return@post
            }
            if (isSpeaking && activeMessageId == pending.messageId) return@post

            val waitMs = (pending.nextRunAtMs - System.currentTimeMillis()).coerceAtLeast(0L)
            if (waitMs > 0L) {
                activeMessageId = pending.messageId
                activeRawText = pending.text
                activeTotalReps = pending.totalRepetitions
                activeCompletedReps = pending.completedRepetitions
                activeAutoDeleteAtMs = pending.autoDeleteAtMs
                activeTrackPending = true
                activePriority = pending.priority
                activeEnqueuedAtMs = pending.enqueuedAtMs
                requireHeadsetForActive = true
                scheduleAlarm(ctx, waitMs)
                scheduledRunnable?.let { mainHandler.removeCallbacks(it) }
                val r = Runnable {
                    val latest = TtsPrefs.getPendingRead(ctx) ?: run {
                        dequeueAndStartNext(ctx)
                        return@Runnable
                    }
                    if (!HeadsetHelper.isHeadsetConnected(ctx)) return@Runnable
                    if (AutoDeleteHelper.isExpired(latest.autoDeleteAtMs)) {
                        TtsPrefs.savePendingRead(ctx, null)
                        dequeueAndStartNext(ctx)
                        return@Runnable
                    }
                    startActiveItem(ctx, latest)
                }
                scheduledRunnable = r
                mainHandler.postDelayed(r, waitMs)
            } else {
                startActiveItem(ctx, pending)
            }
        }
    }

    fun cancelIfMessageDeleted(context: Context, messageId: String) {
        val ctx = context.applicationContext
        mainHandler.post {
            ensureQueueLoaded(ctx)
            val removedFromQueue = pendingQueue.removeAll { it.messageId == messageId }
            if (removedFromQueue) {
                TtsPrefs.savePendingQueue(ctx, pendingQueue)
            }
            val pending = TtsPrefs.getPendingRead(ctx)
            if (pending?.messageId == messageId) {
                TtsPrefs.savePendingRead(ctx, null)
            }
            if (activeMessageId == messageId) {
                stopInternal(clearPending = true, startNext = true)
            }
        }
    }

    private fun startOneRepetition() {
        val ctx = appContext ?: return finishPlayback(clearPending = false)
        if (AutoDeleteHelper.isExpired(activeAutoDeleteAtMs)) {
            finishPlayback(clearPending = true)
            return
        }
        if (requireHeadsetForActive && !HeadsetHelper.isHeadsetConnected(ctx)) {
            lastDiagnosticStatus = "Aguardando auricular"
            finishPlayback(clearPending = false)
            return
        }
        if (activeCompletedReps >= activeTotalReps) {
            activeMessageId?.let { id ->
                ClientSmsInboxStore.markReadCompleted(ctx, id, System.currentTimeMillis())
            }
            lastDiagnosticStatus = "Leitura concluída"
            finishPlayback(clearPending = true)
            return
        }

        acquirePlaybackWakeLock()
        requestSpeechAudioFocus()

        val wordReps = TtsPrefs.getWordRepetitions(ctx)
        val bAsBebe = TtsPrefs.getPronounceBAsBebe(ctx)
        val dAsDedo = TtsPrefs.getPronounceDAsDedo(ctx)
        val rate = TtsPrefs.getSpeechRate(ctx)
        val pairPauseEnabled = TtsPrefs.getPairPauseEnabled(ctx)
        val pairPauseSeconds = TtsPrefs.getPairPauseSeconds(ctx)
        val parsedPairs = VoiceTokenParser.parsePairs(text = activeRawText)
        if (parsedPairs != null && InstantVoiceCache.canPlayPairs(ctx, parsedPairs, bAsBebe, dAsDedo)) {
            buildSingleRepetitionClipQueue(
                pairs = parsedPairs,
                pairRepetitions = wordReps,
                rate = rate,
                pairPauseEnabled = pairPauseEnabled,
                pairPauseSeconds = pairPauseSeconds
            )
            lastDiagnosticStatus = "A ler via cache local (${String.format(Locale.getDefault(), "%.2f×", rate)})"
            setSpeakingState(true)
            playNextCachedClip()
            return
        }

        lastDiagnosticStatus = "A ler via TTS do sistema"
        fallbackCurrentRepetitionToTts()
    }

    private fun fallbackCurrentRepetitionToTts() {
        val ctx = appContext ?: return finishPlayback(clearPending = false)
        val wordReps = TtsPrefs.getWordRepetitions(ctx)
        val bAsBebe = TtsPrefs.getPronounceBAsBebe(ctx)
        val dAsDedo = TtsPrefs.getPronounceDAsDedo(ctx)
        activeFormattedText = TtsTextFormatter.format(
            text = activeRawText,
            wordRepetitions = wordReps,
            pronounceBAsBebe = bAsBebe,
            pronounceDAsDedo = dAsDedo
        )
        if (activeFormattedText.isBlank()) {
            finishPlayback(clearPending = true)
            return
        }
        acquirePlaybackWakeLock()
        requestSpeechAudioFocus()
        if (!ready || tts == null) {
            pendingTtsStart = true
            setSpeakingState(true)
            ensureEngine()
            return
        }
        speakOneTtsRepetition()
    }

    private fun onSingleRepetitionCompleted() {
        val ctx = appContext ?: return finishPlayback(clearPending = false)
        activeCompletedReps++
        Log.d(TAG, "Completed repetition $activeCompletedReps/$activeTotalReps for $activeMessageId")

        if (activeCompletedReps >= activeTotalReps) {
            activeMessageId?.let { id ->
                ClientSmsInboxStore.markReadCompleted(ctx, id, System.currentTimeMillis())
            }
            finishPlayback(clearPending = true)
            return
        }

        val intervalMin = TtsPrefs.getReadIntervalMinutes(ctx)
        val rate = TtsPrefs.getSpeechRate(ctx)
        val delayMs = if (intervalMin > 0) {
            intervalMin * 60_000L
        } else {
            TtsTimingHelper.scaleDelayMs(700L, rate)
        }
        val nextRunAtMs = System.currentTimeMillis() + delayMs

        if (activeTrackPending && activeMessageId != null) {
            TtsPrefs.savePendingRead(
                ctx,
                PendingReadState(
                    messageId = activeMessageId!!,
                    text = activeRawText,
                    totalRepetitions = activeTotalReps,
                    completedRepetitions = activeCompletedReps,
                    nextRunAtMs = nextRunAtMs,
                    autoDeleteAtMs = activeAutoDeleteAtMs,
                    priority = activePriority,
                    enqueuedAtMs = activeEnqueuedAtMs
                )
            )
        }

        // Enquanto aguarda o intervalo (em minutos), liberta o estado "isSpeaking",
        // mas agenda AlarmManager.setAndAllowWhileIdle para acordar mesmo em Doze.
        if (intervalMin > 0) {
            setSpeakingState(false)
            abandonSpeechAudioFocus()
            try {
                if (wakeLock?.isHeld == true) wakeLock?.release()
            } catch (_: Exception) {}
            scheduleAlarm(ctx, delayMs)
        } else {
            acquirePlaybackWakeLock()
        }

        val r = Runnable {
            startOneRepetition()
        }
        scheduledRunnable = r
        mainHandler.postDelayed(r, delayMs)
    }

    private fun buildSingleRepetitionClipQueue(
        pairs: List<List<VoiceToken>>,
        pairRepetitions: Int,
        rate: Float,
        pairPauseEnabled: Boolean,
        pairPauseSeconds: Int
    ) {
        clipQueue.clear()
        val pReps = pairRepetitions.coerceIn(TtsPrefs.MIN_WORD_REPS, TtsPrefs.MAX_WORD_REPS)
        val inGroupDelay = TtsTimingHelper.scaleDelayMs(30L, rate)
        val repDelay = TtsTimingHelper.scaleDelayMs(220L, rate)
        val betweenPairsDelay = TtsTimingHelper.resolvePairDelayMs(
            pairPauseEnabled = pairPauseEnabled,
            pairPauseSeconds = pairPauseSeconds,
            defaultBaseMs = 360L,
            rate = rate
        )
        pairs.forEachIndexed { pairIdx, group ->
            for (r in 0 until pReps) {
                group.forEachIndexed { tokIdx, token ->
                    val isLastInGroup = tokIdx == group.lastIndex
                    val isLastRep = r == pReps - 1
                    val isLastPair = pairIdx == pairs.lastIndex
                    val isLastClip = isLastInGroup && isLastRep && isLastPair
                    val delayMs = when {
                        !isLastInGroup -> inGroupDelay
                        !isLastRep -> repDelay
                        !isLastPair -> betweenPairsDelay
                        else -> 0L
                    }
                    clipQueue.addLast(QueuedClip(token, delayMs, isLastClip))
                }
            }
        }
    }

    private fun playNextCachedClip() {
        val ctx = appContext ?: return finishPlayback(clearPending = false)
        if (AutoDeleteHelper.isExpired(activeAutoDeleteAtMs)) {
            stopInternal(clearPending = true)
            return
        }
        if (requireHeadsetForActive && !HeadsetHelper.isHeadsetConnected(ctx)) {
            Log.d(TAG, "Stopping instant voice playback: headset disconnected (completed=$activeCompletedReps/$activeTotalReps)")
            stopInternal(clearPending = false)
            return
        }
        val next = clipQueue.removeFirstOrNull() ?: run {
            onSingleRepetitionCompleted()
            return
        }
        val file = InstantVoiceCache.resolveFile(
            context = ctx,
            token = next.token,
            bAsBebe = TtsPrefs.getPronounceBAsBebe(ctx),
            dAsDedo = TtsPrefs.getPronounceDAsDedo(ctx)
        )
        if (!file.exists()) {
            if (next.finishesRepetition) onSingleRepetitionCompleted() else playNextCachedClip()
            return
        }

        acquirePlaybackWakeLock()
        requestSpeechAudioFocus()

        releaseMediaPlayer()
        val rate = TtsPrefs.getSpeechRate(ctx).coerceIn(TtsPrefs.MIN_SPEECH_RATE, TtsPrefs.MAX_SPEECH_RATE)
        try {
            val mp = MediaPlayer()
            mediaPlayer = mp
            mp.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            mp.setDataSource(file.absolutePath)
            mp.setOnCompletionListener {
                releaseMediaPlayer()
                if (next.finishesRepetition || clipQueue.isEmpty()) {
                    onSingleRepetitionCompleted()
                } else if (next.delayAfterMs > 0L) {
                    acquirePlaybackWakeLock()
                    val r = Runnable { playNextCachedClip() }
                    scheduledRunnable = r
                    mainHandler.postDelayed(r, next.delayAfterMs)
                } else {
                    playNextCachedClip()
                }
            }
            mp.setOnErrorListener { _, what, extra ->
                Log.w(TAG, "MediaPlayer error ($what, $extra) for ${next.token.cacheKey}")
                releaseMediaPlayer()
                if (next.finishesRepetition) onSingleRepetitionCompleted() else playNextCachedClip()
                true
            }
            mp.prepare()
            setSpeakingState(true)
            mp.start()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                try {
                    val params = mp.playbackParams
                    params.speed = rate
                    mp.playbackParams = params
                    Log.d(TAG, "MediaPlayer playing ${next.token.cacheKey} at speed=${mp.playbackParams.speed} (target=$rate)")
                } catch (e: Exception) {
                    Log.w(TAG, "MediaPlayer failed applying speed=$rate; falling back to TTS", e)
                    releaseMediaPlayer()
                    clipQueue.clear()
                    fallbackCurrentRepetitionToTts()
                    return
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed playing cached clip ${next.token.cacheKey}", e)
            releaseMediaPlayer()
            if (next.finishesRepetition) onSingleRepetitionCompleted() else playNextCachedClip()
        }
    }

    private fun speakOneTtsRepetition() {
        val engine = tts ?: return finishPlayback(clearPending = false)
        val ctx = appContext ?: return finishPlayback(clearPending = false)
        if (requireHeadsetForActive && !HeadsetHelper.isHeadsetConnected(ctx)) {
            finishPlayback(clearPending = false)
            return
        }
        val rate = TtsPrefs.getSpeechRate(ctx)
        val utteranceId = "mattaatta-${UUID.randomUUID()}"
        currentUtteranceId = utteranceId

        acquirePlaybackWakeLock()
        requestSpeechAudioFocus()

        try {
            engine.setSpeechRate(rate)
            Log.d(TAG, "TTS speaking $utteranceId at rate=$rate")
            val result = engine.speak(activeFormattedText, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
            if (result == TextToSpeech.ERROR) {
                Log.w(TAG, "engine.speak returned ERROR; reinitializing")
                ready = false
                pendingTtsStart = true
                ensureEngine()
            } else {
                setSpeakingState(true)
            }
        } catch (e: Exception) {
            Log.e(TAG, "engine.speak threw exception", e)
            ready = false
            finishPlayback(clearPending = false)
        }
    }

    private fun releaseMediaPlayer() {
        try { mediaPlayer?.stop() } catch (_: Exception) {}
        try { mediaPlayer?.release() } catch (_: Exception) {}
        mediaPlayer = null
    }

    fun stop(clearPending: Boolean = false) {
        mainHandler.post {
            stopInternal(clearPending = clearPending, startNext = clearPending)
        }
    }

    private fun stopInternal(clearPending: Boolean, startNext: Boolean = false) {
        scheduledRunnable?.let { mainHandler.removeCallbacks(it) }
        scheduledRunnable = null
        cancelAlarm(appContext)
        clipQueue.clear()
        releaseMediaPlayer()
        pendingTtsStart = false
        currentUtteranceId = null
        if (isSpeaking) {
            try { tts?.stop() } catch (_: Exception) {}
        }
        finishPlayback(clearPending = clearPending, startNext = startNext)
    }

    private fun finishPlayback(clearPending: Boolean, startNext: Boolean = clearPending) {
        val ctx = appContext
        if (clearPending) {
            cancelAlarm(ctx)
            if (activeTrackPending && ctx != null) {
                TtsPrefs.savePendingRead(ctx, null)
            }
        }
        setSpeakingState(false)
        if (clearPending) {
            activeMessageId = null
            activeCompletedReps = 0
            activeTotalReps = 0
        }
        currentUtteranceId = null
        abandonSpeechAudioFocus()
        try {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        } catch (_: Exception) {}
        if (startNext && ctx != null) {
            dequeueAndStartNext(ctx)
        }
    }

    fun releaseIfIdle() {
        if (!isSpeaking) {
            try {
                if (wakeLock?.isHeld == true) wakeLock?.release()
            } catch (_: Exception) {}
        }
    }
}
