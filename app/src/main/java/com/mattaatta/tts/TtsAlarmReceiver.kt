package com.mattaatta.tts

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/**
 * Recebe o alarme de repetição agendado via AlarmManager.setAndAllowWhileIdle
 * para garantir que as repetições funcionem mesmo com o ecrã desligado / em Doze.
 */
class TtsAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != ACTION_RESUME_PENDING_TTS) return
        Log.d(TAG, "Alarm received to resume pending TTS")
        TtsSpeaker.resumePendingIfReady(context.applicationContext)
    }

    companion object {
        private const val TAG = "TtsAlarmReceiver"
        const val ACTION_RESUME_PENDING_TTS = "com.mattaatta.ACTION_RESUME_PENDING_TTS"
    }
}
