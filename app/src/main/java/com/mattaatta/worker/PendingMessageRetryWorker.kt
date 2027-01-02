package com.mattaatta.worker

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.SmsManager
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.google.firebase.firestore.FirebaseFirestore
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.mattaatta.crypto.E2eeCrypto
import com.mattaatta.model.DeliveryStatus
import com.mattaatta.model.Message
import com.mattaatta.model.PhoneTargetResolver
import com.mattaatta.model.Route
import com.mattaatta.repository.ClientRepository
import com.mattaatta.repository.MessageRepository
import com.mattaatta.storage.AppDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit

object PendingRetryPolicy {
    const val PREFS_NAME = "mattaatta_prefs"
    const val KEY_ENABLED = "auto_retry_pending_enabled"
    const val KEY_INTERVAL_MINUTES = "auto_retry_pending_interval_minutes"
    const val KEY_MAX_ATTEMPTS = "auto_retry_pending_max_attempts"
    const val KEY_RETRY_COUNTS_JSON = "pending_retry_counts_json"

    const val MIN_INTERVAL_MINUTES = 5
    const val MAX_INTERVAL_MINUTES = 60
    const val DEFAULT_INTERVAL_MINUTES = 15

    const val MIN_MAX_ATTEMPTS = 1
    const val MAX_MAX_ATTEMPTS = 10
    const val DEFAULT_MAX_ATTEMPTS = 3

    fun coerceInterval(minutes: Int): Int =
        minutes.coerceIn(MIN_INTERVAL_MINUTES, MAX_INTERVAL_MINUTES)

    fun coerceMaxAttempts(attempts: Int): Int =
        attempts.coerceIn(MIN_MAX_ATTEMPTS, MAX_MAX_ATTEMPTS)

    fun shouldRetry(
        sentByOperator: Boolean,
        delivered: Boolean,
        currentAttempts: Int,
        maxAttempts: Int
    ): Boolean = sentByOperator && !delivered && currentAttempts < coerceMaxAttempts(maxAttempts)

    fun nextAttemptCount(currentAttempts: Int): Int = currentAttempts.coerceAtLeast(0) + 1
}

object PendingMessageRetryScheduler {
    private const val UNIQUE_WORK_NAME = "mattaatta_auto_retry_pending"

    fun schedule(context: Context, intervalMinutes: Int) {
        val safeMinutes = PendingRetryPolicy.coerceInterval(intervalMinutes).toLong()
        val request = OneTimeWorkRequestBuilder<PendingMessageRetryWorker>()
            .setInitialDelay(safeMinutes, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            UNIQUE_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )
        Log.i("PendingRetryScheduler", "Scheduled pending retry worker in ${safeMinutes}m")
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_WORK_NAME)
        Log.i("PendingRetryScheduler", "Cancelled pending retry worker")
    }
}

class PendingMessageRetryWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val prefs = applicationContext.getSharedPreferences(PendingRetryPolicy.PREFS_NAME, Context.MODE_PRIVATE)
        val enabled = prefs.getBoolean(PendingRetryPolicy.KEY_ENABLED, false)
        if (!enabled) return@withContext Result.success()

        val intervalMinutes = PendingRetryPolicy.coerceInterval(
            prefs.getInt(PendingRetryPolicy.KEY_INTERVAL_MINUTES, PendingRetryPolicy.DEFAULT_INTERVAL_MINUTES)
        )
        val maxAttempts = PendingRetryPolicy.coerceMaxAttempts(
            prefs.getInt(PendingRetryPolicy.KEY_MAX_ATTEMPTS, PendingRetryPolicy.DEFAULT_MAX_ATTEMPTS)
        )

        try {
            val db = AppDatabase.getDatabase(applicationContext)
            val messageRepo = MessageRepository(db)
            val clientRepo = ClientRepository(db)
            val allMsgs = messageRepo.getAllMessages()
            val clientsById = clientRepo.getAllClients().associateBy { it.id }

            val gson = Gson()
            val mapType = object : TypeToken<MutableMap<String, Int>>() {}.type
            val rawCounts = prefs.getString(PendingRetryPolicy.KEY_RETRY_COUNTS_JSON, null)
            val retryCounts: MutableMap<String, Int> = if (!rawCounts.isNullOrBlank()) {
                try {
                    gson.fromJson<MutableMap<String, Int>>(rawCounts, mapType) ?: mutableMapOf()
                } catch (_: Exception) {
                    mutableMapOf()
                }
            } else {
                mutableMapOf()
            }

            // Clean retry counts for delivered or deleted messages
            val pendingIds = allMsgs.filter { it.sentByOperator && !it.delivered }.map { it.id }.toSet()
            retryCounts.keys.retainAll(pendingIds)

            val subId = prefs.getInt("selected_sim_sub_id", -1)
            val toRetry = allMsgs.filter { msg ->
                val attempts = retryCounts[msg.id] ?: 0
                PendingRetryPolicy.shouldRetry(
                    sentByOperator = msg.sentByOperator,
                    delivered = msg.delivered,
                    currentAttempts = attempts,
                    maxAttempts = maxAttempts
                )
            }

            var retried = 0
            for (msg in toRetry) {
                val client = clientsById[msg.clientId] ?: continue
                val link = client.link
                val currentAttempts = retryCounts[msg.id] ?: 0
                retryCounts[msg.id] = PendingRetryPolicy.nextAttemptCount(currentAttempts)

                val delivered = when (msg.route) {
                    Route.APP_DIRETO -> {
                        if (link == null) false
                        else {
                            val existingAck = fetchAck(link.channel, msg.id)
                            if (existingAck) {
                                true
                            } else {
                                pushToChannel(link.channel, msg.id, cipher = null, text = msg.text, route = msg.route)
                            }
                        }
                    }
                    Route.DIRECT_ENCRYPTED -> {
                        if (link == null) false
                        else {
                            val existingAck = fetchAck(link.channel, msg.id)
                            if (existingAck) {
                                true
                            } else {
                                val cipher = if (msg.text.startsWith("E2EE:")) msg.text else E2eeCrypto.encrypt(msg.text, link.key)
                                if (cipher == null) false
                                else pushToChannel(link.channel, msg.id, cipher = cipher, text = null, route = msg.route)
                            }
                        }
                    }
                    Route.SIM -> {
                        val wasEncrypted = msg.text.startsWith("E2EE:")
                        val targets = PhoneTargetResolver.resolveSmsDispatchTargets(client.phones, requestEncrypt = wasEncrypted)
                        if (targets.isEmpty()) false
                        else {
                            val plainText = if (wasEncrypted && link != null) {
                                E2eeCrypto.decrypt(msg.text, link.key) ?: msg.text
                            } else {
                                msg.text
                            }
                            targets.all { target ->
                                val isPadlocked = client.phones.any { it.number == target.number && it.encrypted }
                                val wireText = if (target.encrypt && link != null) {
                                    E2eeCrypto.encrypt(plainText, link.key) ?: plainText
                                } else if (isPadlocked) {
                                    com.mattaatta.tts.SmsTtsParser.tagOutgoingSms(plainText)
                                } else {
                                    plainText
                                }
                                sendSms(applicationContext, target.number, wireText, subId)
                            }
                        }
                    }
                    else -> false
                }

                retried++
                if (msg.route == Route.APP_DIRETO || msg.route == Route.DIRECT_ENCRYPTED) {
                    val ackConfirmed = link != null && fetchAck(link.channel, msg.id)
                    if (ackConfirmed) {
                        val updated: Message = msg.copy(
                            delivered = true,
                            deliveryStatus = DeliveryStatus.DELIVERED
                        )
                        messageRepo.insertMessage(updated)
                        retryCounts.remove(msg.id)
                    } else if (delivered) {
                        messageRepo.insertMessage(msg.copy(deliveryStatus = DeliveryStatus.SENT))
                    }
                } else if (delivered) {
                    messageRepo.insertMessage(msg.copy(deliveryStatus = DeliveryStatus.SENT))
                }
            }

            prefs.edit().putString(PendingRetryPolicy.KEY_RETRY_COUNTS_JSON, gson.toJson(retryCounts)).apply()
            Log.i(TAG, "Auto-retry finished: $retried message(s) processed (max=$maxAttempts)")

            if (prefs.getBoolean(PendingRetryPolicy.KEY_ENABLED, false)) {
                PendingMessageRetryScheduler.schedule(applicationContext, intervalMinutes)
            }
            Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "Auto-retry worker failed", e)
            if (prefs.getBoolean(PendingRetryPolicy.KEY_ENABLED, false)) {
                PendingMessageRetryScheduler.schedule(applicationContext, intervalMinutes)
            }
            Result.retry()
        }
    }

    private suspend fun fetchAck(channelId: String, msgId: String): Boolean {
        return try {
            val snap = FirebaseFirestore.getInstance()
                .collection("channels")
                .document(channelId)
                .collection("messages")
                .document(msgId)
                .get()
                .await()
            (snap.getLong("deliveredByClientAtMs") ?: 0L) > 0L
        } catch (_: Exception) {
            false
        }
    }

    private suspend fun pushToChannel(
        channelId: String,
        msgId: String,
        cipher: String?,
        text: String?,
        route: Route
    ): Boolean {
        return try {
            val payload = hashMapOf<String, Any>(
                "id" to msgId,
                "ts" to System.currentTimeMillis(),
                "route" to route.name
            )
            if (cipher != null) payload["cipher"] = cipher
            if (text != null) payload["text"] = text
            FirebaseFirestore.getInstance()
                .collection("channels")
                .document(channelId)
                .collection("messages")
                .document(msgId)
                .set(payload, com.google.firebase.firestore.SetOptions.merge())
                .await()
            true
        } catch (e: Exception) {
            Log.w(TAG, "Failed pushing retry msg $msgId to channel $channelId", e)
            false
        }
    }

    private fun sendSms(context: Context, phoneNumber: String, text: String, subId: Int): Boolean {
        return try {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
                Log.w(TAG, "SEND_SMS permission not granted for auto-retry")
                return false
            }
            val smsManager: SmsManager = if (subId >= 0) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    context.getSystemService(SmsManager::class.java).createForSubscriptionId(subId)
                } else {
                    @Suppress("DEPRECATION")
                    SmsManager.getSmsManagerForSubscriptionId(subId)
                }
            } else {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    context.getSystemService(SmsManager::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    SmsManager.getDefault()
                }
            }
            val parts = smsManager.divideMessage(text)
            if (parts.size > 1) {
                smsManager.sendMultipartTextMessage(phoneNumber, null, parts, null, null)
            } else {
                smsManager.sendTextMessage(phoneNumber, null, text, null, null)
            }
            true
        } catch (e: Exception) {
            Log.w(TAG, "Failed sending auto-retry SMS to $phoneNumber", e)
            false
        }
    }

    companion object {
        private const val TAG = "PendingMsgRetryWorker"
    }
}
