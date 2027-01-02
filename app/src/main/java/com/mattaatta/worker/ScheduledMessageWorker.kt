package com.mattaatta.worker

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.SmsManager
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.google.firebase.firestore.FirebaseFirestore
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.mattaatta.crypto.E2eeCrypto
import com.mattaatta.model.Message
import com.mattaatta.model.Route
import com.mattaatta.model.ScheduledMessage
import com.mattaatta.repository.MessageRepository
import com.mattaatta.storage.AppDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.TimeUnit

object ScheduledMessageScheduler {
    private fun workName(scheduledId: String) = "mattaatta_sched_$scheduledId"

    fun schedule(context: Context, sched: ScheduledMessage) {
        val delayMs = (sched.scheduledTimestamp - System.currentTimeMillis()).coerceAtLeast(0L)
        val input = Data.Builder()
            .putString(ScheduledMessageWorker.KEY_SCHEDULED_ID, sched.id)
            .build()
        val request = OneTimeWorkRequestBuilder<ScheduledMessageWorker>()
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .setInputData(input)
            .build()
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            workName(sched.id),
            ExistingWorkPolicy.REPLACE,
            request
        )
        Log.i("ScheduledMsgScheduler", "Scheduled ${sched.id} in ${delayMs}ms")
    }

    fun cancel(context: Context, scheduledId: String) {
        WorkManager.getInstance(context.applicationContext).cancelUniqueWork(workName(scheduledId))
    }
}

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
            val prefs = applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            if (!prefs.getBoolean("operator_logged_in", false)) {
                return@withContext Result.success()
            }

            val gson = Gson()
            val json = prefs.getString(KEY_SAVED_SCHEDULED, null) ?: return@withContext Result.success()
            val type = object : TypeToken<List<ScheduledMessage>>() {}.type
            val list: List<ScheduledMessage> = try {
                gson.fromJson(json, type) ?: emptyList()
            } catch (e: Exception) {
                emptyList()
            }
            val target = list.find { it.id == scheduledId } ?: return@withContext Result.success()

            val db = AppDatabase.getDatabase(applicationContext)
            val clientDao = db.clientDao()
            val messageRepo = MessageRepository(db)
            val clientsById = clientDao.getAllClients().map { it.toDomain() }.associateBy { it.id }

            val routes = target.routes.ifEmpty { listOf(Route.SIM) }.distinct()
            val batchId = UUID.randomUUID().toString()
            val discList = target.discipline.split(",").map { it.trim() }.filter { it.isNotBlank() }.distinct()
            val instList = target.institutions.map { it.trim() }.filter { it.isNotBlank() }.distinct()
            val subId = prefs.getInt("selected_sim_sub_id", -1)

            for (clientId in target.clientIds.distinct()) {
                val client = clientsById[clientId]
                val link = client?.link
                for (route in routes) {
                    val shouldEncrypt = target.encrypted || route == Route.DIRECT_ENCRYPTED
                    val actualRoute = if (shouldEncrypt && route == Route.APP_DIRETO) Route.DIRECT_ENCRYPTED else route
                    val smsTargets: List<com.mattaatta.model.PhoneTargetResolver.SmsTarget> =
                        if (actualRoute == Route.SIM && client != null) {
                            val resolved = com.mattaatta.model.PhoneTargetResolver.resolveSmsDispatchTargets(client.phones, shouldEncrypt)
                            if (resolved.isEmpty()) continue
                            resolved
                        } else {
                            listOf(
                                com.mattaatta.model.PhoneTargetResolver.SmsTarget(
                                    number = client?.phones?.firstOrNull()?.number.orEmpty(),
                                    encrypt = shouldEncrypt
                                )
                            )
                        }

                    for (smsTarget in smsTargets) {
                        val phone = smsTarget.number
                        var encryptionFailed = false
                        val actualText = if (smsTarget.encrypt) {
                            if (link == null) {
                                Log.w(TAG, "Scheduled encrypted msg saved as pending for unpaired client #$clientId")
                                encryptionFailed = true
                                target.text
                            } else {
                                val encrypted = E2eeCrypto.encrypt(target.text, link.key)
                                if (encrypted == null) {
                                    Log.w(TAG, "Scheduled encrypted msg failed to encrypt; saved as pending for client #$clientId")
                                    encryptionFailed = true
                                    target.text
                                } else {
                                    encrypted
                                }
                            }
                        } else {
                            target.text
                        }

                        val msgId = UUID.randomUUID().toString()
                        val delivered = if (encryptionFailed) {
                            false
                        } else when (actualRoute) {
                            Route.SIM -> {
                                if (phone.isBlank()) false
                                else sendSms(applicationContext, phone, actualText, subId)
                            }
                            Route.APP_DIRETO -> {
                                if (link == null) false
                                else pushToChannel(link.channel, msgId, cipher = null, text = actualText, route = actualRoute)
                            }
                            Route.DIRECT_ENCRYPTED -> {
                                if (link == null) false
                                else pushToChannel(link.channel, msgId, cipher = actualText, text = null, route = actualRoute)
                            }
                            else -> false
                        }

                        val msg = Message(
                            id = msgId,
                            clientId = clientId,
                            text = actualText,
                            sentByOperator = true,
                            timestamp = System.currentTimeMillis(),
                            route = actualRoute,
                            delivered = delivered,
                            batchId = batchId,
                            disciplines = discList.ifEmpty { client?.disciplines.orEmpty() },
                            institutions = instList.ifEmpty { client?.institutions.orEmpty() }
                        )
                        messageRepo.insertMessage(msg)
                    }
                }
            }

            // Re-read in case other items were added concurrently
            val latestJson = prefs.getString(KEY_SAVED_SCHEDULED, null)
            val latestList: List<ScheduledMessage> = if (latestJson != null) {
                try { gson.fromJson(latestJson, type) ?: emptyList() } catch (_: Exception) { list }
            } else {
                list
            }
            val remaining = latestList.filter { it.id != scheduledId }
            prefs.edit().putString(KEY_SAVED_SCHEDULED, gson.toJson(remaining)).apply()
            Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to execute scheduled message $scheduledId", e)
            Result.retry()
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
            val payload = hashMapOf<String, Any?>(
                "id" to msgId,
                "route" to route.name,
                "timestamp" to System.currentTimeMillis(),
                "sentByOperator" to true
            )
            if (cipher != null) payload["cipher"] = cipher
            if (text != null) payload["text"] = text
            FirebaseFirestore.getInstance()
                .collection("channels")
                .document(channelId)
                .collection("messages")
                .document(msgId)
                .set(payload)
                .await()
            true
        } catch (e: Exception) {
            Log.e(TAG, "pushToChannel failed for $channelId/$msgId", e)
            false
        }
    }

    private fun sendSms(context: Context, phoneNumber: String, text: String, subId: Int): Boolean {
        return try {
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
                Log.w(TAG, "SEND_SMS permission not granted")
                return false
            }
            val smsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (subId != -1 && subId != 0 && subId != 1) {
                    context.getSystemService(SmsManager::class.java)?.createForSubscriptionId(subId)
                } else {
                    context.getSystemService(SmsManager::class.java)
                }
            } else {
                if (subId != -1 && subId != 0 && subId != 1) {
                    @Suppress("DEPRECATION")
                    SmsManager.getSmsManagerForSubscriptionId(subId)
                } else {
                    @Suppress("DEPRECATION")
                    SmsManager.getDefault()
                }
            } ?: return false
            val parts = smsManager.divideMessage(text)
            if (parts.size > 1) {
                smsManager.sendMultipartTextMessage(phoneNumber, null, parts, null, null)
            } else {
                smsManager.sendTextMessage(phoneNumber, null, text, null, null)
            }
            true
        } catch (e: Exception) {
            Log.e(TAG, "SMS send failed to $phoneNumber", e)
            false
        }
    }

    companion object {
        private const val TAG = "ScheduledMessageWorker"
        const val KEY_SCHEDULED_ID = "scheduled_id"
        const val PREFS_NAME = "mattaatta_prefs"
        const val KEY_SAVED_SCHEDULED = "saved_scheduled"
    }
}
