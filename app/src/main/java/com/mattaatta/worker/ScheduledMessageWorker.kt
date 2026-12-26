package com.mattaatta.worker

import android.content.Context
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.mattaatta.model.Message
import com.mattaatta.model.Route
import com.mattaatta.model.ScheduledMessage
import com.mattaatta.repository.MessageRepository
import com.mattaatta.storage.AppDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.UUID

class ScheduledMessageWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val scheduledId = inputData.getString(KEY_SCHEDULED_ID)
        if (scheduledId.isNullOrBlank()) {
            return@withContext Result.failure()
        }

        try {
            val masterKey = MasterKey.Builder(applicationContext)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            val prefs = EncryptedSharedPreferences.create(
                applicationContext,
                PREFS_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )

            val gson = Gson()
            val json = prefs.getString(KEY_SAVED_SCHEDULED, null) ?: return@withContext Result.success()
            val type = object : TypeToken<List<ScheduledMessage>>() {}.type
            val list: List<ScheduledMessage> = gson.fromJson(json, type) ?: emptyList()
            val target = list.find { it.id == scheduledId } ?: return@withContext Result.success()

            val db = AppDatabase.getDatabase(applicationContext)
            val messageRepo = MessageRepository(db)
            val routes = target.routes.ifEmpty { listOf(Route.APP_DIRETO) }

            for (clientId in target.clientIds.distinct()) {
                for (route in routes.distinct()) {
                    val msg = Message(
                        id = UUID.randomUUID().toString(),
                        clientId = clientId,
                        text = target.text,
                        sentByOperator = true,
                        timestamp = System.currentTimeMillis(),
                        route = route,
                        delivered = route == Route.APP_DIRETO
                    )
                    messageRepo.insertMessage(msg)
                }
            }

            val remaining = list.filter { it.id != scheduledId }
            prefs.edit().putString(KEY_SAVED_SCHEDULED, gson.toJson(remaining)).apply()
            Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to execute scheduled message", e)
            Result.retry()
        }
    }

    companion object {
        private const val TAG = "ScheduledMessageWorker"
        const val KEY_SCHEDULED_ID = "scheduled_id"
        const val PREFS_NAME = "mattaatta_secure_prefs"
        const val KEY_SAVED_SCHEDULED = "saved_scheduled"
    }
}
