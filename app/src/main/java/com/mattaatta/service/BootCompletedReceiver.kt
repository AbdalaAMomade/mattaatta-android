package com.mattaatta.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.mattaatta.tts.TtsPrefs

/**
 * Reinicia automaticamente o ClientTtsListenerService após o telemóvel reiniciar
 * ou após a atualização da app, desde que o dispositivo esteja vinculado como cliente.
 */
class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }
        val appCtx = context.applicationContext
        val prefs = appCtx.getSharedPreferences(TtsPrefs.PREFS_NAME, Context.MODE_PRIVATE)
        val hasClientLink = !prefs.getString(TtsPrefs.KEY_CHANNEL_ID, null).isNullOrBlank()
        if (!hasClientLink) {
            Log.d(TAG, "No client link found after $action; skipping service restart")
            return
        }
        try {
            Log.i(TAG, "Restarting ClientTtsListenerService after $action")
            ClientTtsListenerService.start(appCtx)
        } catch (e: Exception) {
            Log.w(TAG, "Failed restarting ClientTtsListenerService after $action", e)
        }
    }

    companion object {
        private const val TAG = "BootCompletedReceiver"
    }
}
