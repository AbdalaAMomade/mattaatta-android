package com.mattaatta.worker

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.mattaatta.model.BackupCodec
import com.mattaatta.model.BackupPayload
import com.mattaatta.repository.AcademicCatalogSnapshot
import com.mattaatta.repository.AcademicCatalogStore
import com.mattaatta.storage.AppDatabase
import kotlinx.coroutines.tasks.await
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

object BackupScheduleHelper {
    const val MIN_DAYS = 1
    const val MAX_DAYS = 30

    /**
     * Calcula o atraso em milissegundos até à próxima execução às [hour]:[minute].
     * Se a hora alvo hoje ainda não passou, agenda para hoje; caso contrário, para daqui a [intervalDays] dias.
     */
    fun computeInitialDelayMs(
        nowMs: Long,
        intervalDays: Int,
        hour: Int,
        minute: Int,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long {
        val days = intervalDays.coerceIn(MIN_DAYS, MAX_DAYS).toLong()
        val h = hour.coerceIn(0, 23)
        val m = minute.coerceIn(0, 59)
        val now = Instant.ofEpochMilli(nowMs).atZone(zoneId)
        var target: ZonedDateTime = now.withHour(h).withMinute(m).withSecond(0).withNano(0)
        if (!target.isAfter(now)) {
            target = target.plusDays(days)
        }
        return (target.toInstant().toEpochMilli() - nowMs).coerceAtLeast(1_000L)
    }

    fun computeNextRunMs(
        nowMs: Long,
        intervalDays: Int,
        hour: Int,
        minute: Int,
        zoneId: ZoneId = ZoneId.systemDefault()
    ): Long = nowMs + computeInitialDelayMs(nowMs, intervalDays, hour, minute, zoneId)
}

object CloudBackupScheduler {
    private const val UNIQUE_WORK_NAME = "mattaatta_periodic_cloud_backup"

    fun schedule(context: Context, intervalDays: Int, hour: Int, minute: Int) {
        val days = intervalDays.coerceIn(BackupScheduleHelper.MIN_DAYS, BackupScheduleHelper.MAX_DAYS)
        val initialDelayMs = BackupScheduleHelper.computeInitialDelayMs(
            nowMs = System.currentTimeMillis(),
            intervalDays = days,
            hour = hour,
            minute = minute
        )
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = PeriodicWorkRequestBuilder<CloudBackupWorker>(days.toLong(), TimeUnit.DAYS)
            .setInitialDelay(initialDelayMs, TimeUnit.MILLISECONDS)
            .setConstraints(constraints)
            .build()

        WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request
        )
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context.applicationContext).cancelUniqueWork(UNIQUE_WORK_NAME)
    }
}

class CloudBackupWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefs = applicationContext.getSharedPreferences("mattaatta_prefs", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("auto_cloud_backup_enabled", false)) {
            return Result.success()
        }
        val opUid = FirebaseAuth.getInstance().currentUser?.takeIf { !it.isAnonymous }?.uid
            ?: return Result.retry()

        return try {
            val db = AppDatabase.getDatabase(applicationContext)
            val clients = db.clientDao().getAllClients().map { it.toDomain() }
            val messages = db.messageDao().getAllMessages().map { it.toDomain() }
            val catalog = AcademicCatalogStore(prefs).load(
                AcademicCatalogSnapshot(
                    institutions = emptyList(),
                    disciplines = emptyList(),
                    institutionCourses = emptyMap(),
                    institutionCourseDisciplines = emptyMap(),
                    disciplineSchedules = emptyMap()
                )
            )
            val now = System.currentTimeMillis()
            val payload = BackupPayload(
                version = 2,
                timestamp = now,
                clients = clients,
                messages = messages,
                schedules = catalog.disciplineSchedules,
                institutions = catalog.institutions,
                disciplines = catalog.disciplines,
                institutionCourses = catalog.institutionCourses,
                institutionCourseDisciplines = catalog.institutionCourseDisciplines
            )
            val json = BackupCodec.encode(payload)

            FirebaseFirestore.getInstance()
                .collection("operators")
                .document(opUid)
                .collection("backups")
                .document("latest")
                .set(
                    mapOf(
                        "version" to 2,
                        "timestamp" to now,
                        "clientsCount" to clients.size,
                        "messagesCount" to messages.size,
                        "payloadJson" to json
                    )
                )
                .await()

            prefs.edit().putLong("last_cloud_backup_at_ms", now).apply()
            Log.i(TAG, "Scheduled cloud backup completed (${clients.size} clients, ${messages.size} messages)")
            Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "Scheduled cloud backup failed", e)
            Result.retry()
        }
    }

    companion object {
        private const val TAG = "CloudBackupWorker"
    }
}
