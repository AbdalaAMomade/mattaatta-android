package com.mattaatta.worker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.mattaatta.MainActivity
import com.mattaatta.storage.AppDatabase
import java.util.concurrent.TimeUnit

object MissingPhoneReminderHelper {
    const val MIN_DAYS = 1
    const val MAX_DAYS = 30
    const val DEFAULT_DAYS = 3
    const val PREF_DAYS = "missing_phone_reminder_days"
    const val CHANNEL_ID = "missing_phone_reminders"
    const val CHANNEL_NAME = "Mattaatta — Lembretes"
    const val NOTIFICATION_ID = 4107
    const val EXTRA_OPEN_NO_PHONE_FILTER = "open_no_phone_filter"

    fun clampDays(days: Int): Int = days.coerceIn(MIN_DAYS, MAX_DAYS)

    fun buildNotificationContent(names: List<String>): Pair<String, String>? {
        val cleanNames = names.map { it.trim() }.filter { it.isNotBlank() }
        if (cleanNames.isEmpty()) return null
        val title = "Números de telefone pendentes"
        val body = when (cleanNames.size) {
            1 -> "1 cliente ativo está sem telefone: ${cleanNames.first()}."
            2 -> "2 clientes ativos estão sem telefone: ${cleanNames[0]}, ${cleanNames[1]}."
            else -> {
                val preview = cleanNames.take(2).joinToString(", ")
                val remaining = cleanNames.size - 2
                "${cleanNames.size} clientes ativos estão sem telefone (ex.: $preview +$remaining)."
            }
        }
        return title to body
    }
}

object MissingPhoneReminderScheduler {
    private const val UNIQUE_WORK_NAME = "mattaatta_missing_phone_reminder"

    fun schedule(context: Context, days: Int) {
        val appContext = context.applicationContext
        val clampedDays = MissingPhoneReminderHelper.clampDays(days)
        val request = PeriodicWorkRequestBuilder<MissingPhoneReminderWorker>(
            clampedDays.toLong(),
            TimeUnit.DAYS
        )
            .setInitialDelay(clampedDays.toLong(), TimeUnit.DAYS)
            .build()

        WorkManager.getInstance(appContext).enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
        Log.i("MissingPhoneReminder", "Scheduled missing phone reminder every $clampedDays day(s).")
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_WORK_NAME)
        Log.i("MissingPhoneReminder", "Cancelled missing phone reminder.")
    }
}

class MissingPhoneReminderWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            val prefs = applicationContext.getSharedPreferences("mattaatta_prefs", Context.MODE_PRIVATE)
            val isOperatorLoggedIn = prefs.getBoolean("operator_logged_in", false)
            if (!isOperatorLoggedIn) {
                return Result.success()
            }

            val missingClients = AppDatabase.getDatabase(applicationContext)
                .clientDao()
                .getAllClients()
                .map { it.toDomain() }
                .filter { it.active && it.phones.isEmpty() }

            val content = MissingPhoneReminderHelper.buildNotificationContent(
                missingClients.map { it.name }
            ) ?: return Result.success()

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(
                    applicationContext,
                    Manifest.permission.POST_NOTIFICATIONS
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                Log.w("MissingPhoneReminder", "POST_NOTIFICATIONS not granted; skipping reminder.")
                return Result.success()
            }

            ensureChannel(applicationContext)

            val tapIntent = Intent(applicationContext, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                putExtra(MissingPhoneReminderHelper.EXTRA_OPEN_NO_PHONE_FILTER, true)
            }
            val pendingIntent = PendingIntent.getActivity(
                applicationContext,
                MissingPhoneReminderHelper.NOTIFICATION_ID,
                tapIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val notification = NotificationCompat.Builder(
                applicationContext,
                MissingPhoneReminderHelper.CHANNEL_ID
            )
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(content.first)
                .setContentText(content.second)
                .setStyle(NotificationCompat.BigTextStyle().bigText(content.second))
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .build()

            NotificationManagerCompat.from(applicationContext)
                .notify(MissingPhoneReminderHelper.NOTIFICATION_ID, notification)

            Result.success()
        } catch (e: Exception) {
            Log.e("MissingPhoneReminder", "Failed to run missing phone reminder worker", e)
            Result.retry()
        }
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val existing = manager.getNotificationChannel(MissingPhoneReminderHelper.CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    MissingPhoneReminderHelper.CHANNEL_ID,
                    MissingPhoneReminderHelper.CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Lembretes periódicos sobre clientes ativos sem número de telefone."
                }
                manager.createNotificationChannel(channel)
            }
        }
    }
}
