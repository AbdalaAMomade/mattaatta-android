package com.mattaatta.worker

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.mattaatta.model.OperatorUser
import kotlinx.coroutines.tasks.await
import java.util.concurrent.TimeUnit
import kotlin.math.ceil

object PendingOperatorExpiryHelper {
    const val MIN_MINUTES = 1
    const val MAX_MINUTES = 15
    const val DEFAULT_MINUTES = 15
    const val PREF_ENABLED = "pending_op_auto_delete_enabled"
    const val PREF_MINUTES = "pending_op_auto_delete_minutes"

    fun clampMinutes(minutes: Int): Int = minutes.coerceIn(MIN_MINUTES, MAX_MINUTES)

    fun isPending(op: OperatorUser): Boolean =
        !op.isSuperOperator && op.active && !op.authorized

    fun isExpired(op: OperatorUser, nowMs: Long, expiryMinutes: Int): Boolean {
        if (!isPending(op) || op.createdAt <= 0L) return false
        val ttlMs = clampMinutes(expiryMinutes).toLong() * 60_000L
        return (nowMs - op.createdAt) >= ttlMs
    }

    fun findExpired(
        operators: List<OperatorUser>,
        nowMs: Long,
        expiryMinutes: Int
    ): List<OperatorUser> = operators.filter { isExpired(it, nowMs, expiryMinutes) }

    fun remainingMinutes(op: OperatorUser, nowMs: Long, expiryMinutes: Int): Int? {
        if (!isPending(op) || op.createdAt <= 0L) return null
        val ttlMs = clampMinutes(expiryMinutes).toLong() * 60_000L
        val remainingMs = (op.createdAt + ttlMs) - nowMs
        if (remainingMs <= 0L) return 0
        return ceil(remainingMs / 60_000.0).toInt()
    }

    fun computeNextExpiryDelayMs(
        operators: List<OperatorUser>,
        nowMs: Long,
        expiryMinutes: Int
    ): Long? {
        val ttlMs = clampMinutes(expiryMinutes).toLong() * 60_000L
        val pending = operators.filter { isPending(it) && it.createdAt > 0L }
        if (pending.isEmpty()) return null
        val nextExpiryAt = pending.minOf { it.createdAt + ttlMs }
        return (nextExpiryAt - nowMs).coerceAtLeast(1_000L)
    }
}

object PendingOperatorCleanupScheduler {
    private const val UNIQUE_PERIODIC_WORK = "mattaatta_pending_op_cleanup_periodic"
    private const val UNIQUE_ONETIME_WORK = "mattaatta_pending_op_cleanup_onetime"

    fun schedule(context: Context, expiryMinutes: Int) {
        val appContext = context.applicationContext
        val wm = WorkManager.getInstance(appContext)
        val clamped = PendingOperatorExpiryHelper.clampMinutes(expiryMinutes)
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val periodicRequest = PeriodicWorkRequestBuilder<PendingOperatorCleanupWorker>(
            15L,
            TimeUnit.MINUTES
        )
            .setConstraints(constraints)
            .build()

        wm.enqueueUniquePeriodicWork(
            UNIQUE_PERIODIC_WORK,
            ExistingPeriodicWorkPolicy.UPDATE,
            periodicRequest
        )

        if (clamped < 15) {
            val oneTimeRequest = OneTimeWorkRequestBuilder<PendingOperatorCleanupWorker>()
                .setInitialDelay(clamped.toLong(), TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            wm.enqueueUniqueWork(
                UNIQUE_ONETIME_WORK,
                ExistingWorkPolicy.REPLACE,
                oneTimeRequest
            )
        } else {
            wm.cancelUniqueWork(UNIQUE_ONETIME_WORK)
        }
    }

    fun cancel(context: Context) {
        val wm = WorkManager.getInstance(context.applicationContext)
        wm.cancelUniqueWork(UNIQUE_PERIODIC_WORK)
        wm.cancelUniqueWork(UNIQUE_ONETIME_WORK)
    }
}

class PendingOperatorCleanupWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val prefs = applicationContext.getSharedPreferences("mattaatta_prefs", Context.MODE_PRIVATE)
        if (!prefs.getBoolean(PendingOperatorExpiryHelper.PREF_ENABLED, false)) {
            return Result.success()
        }
        val user = FirebaseAuth.getInstance().currentUser
        if (user == null || user.isAnonymous) {
            return Result.success()
        }

        return try {
            val firestore = FirebaseFirestore.getInstance()
            val controlSnap = firestore.collection("system").document("control").get().await()
            val enabled = controlSnap.getBoolean("pendingOpAutoDeleteEnabled")
                ?: prefs.getBoolean(PendingOperatorExpiryHelper.PREF_ENABLED, false)
            if (!enabled) {
                return Result.success()
            }
            val rawMinutes = controlSnap.getLong("pendingOpAutoDeleteMinutes")?.toInt()
                ?: prefs.getInt(
                    PendingOperatorExpiryHelper.PREF_MINUTES,
                    PendingOperatorExpiryHelper.DEFAULT_MINUTES
                )
            val expiryMinutes = PendingOperatorExpiryHelper.clampMinutes(rawMinutes)

            val snap = firestore.collection("operators")
                .whereEqualTo("isSuperOperator", false)
                .whereEqualTo("authorized", false)
                .whereEqualTo("active", true)
                .get()
                .await()

            val nowMs = System.currentTimeMillis()
            val operators = snap.documents.map { doc ->
                OperatorUser(
                    uid = doc.getString("uid") ?: doc.id,
                    name = doc.getString("name") ?: "",
                    email = doc.getString("email") ?: "",
                    isSuperOperator = doc.getBoolean("isSuperOperator") ?: false,
                    authorized = doc.getBoolean("authorized") ?: false,
                    active = doc.getBoolean("active") ?: true,
                    createdAt = doc.getLong("createdAt") ?: 0L
                )
            }

            val expired = PendingOperatorExpiryHelper.findExpired(operators, nowMs, expiryMinutes)
            expired.forEach { op ->
                firestore.collection("operators").document(op.uid).delete().await()
            }
            if (expired.isNotEmpty()) {
                Log.i(TAG, "Deleted ${expired.size} expired pending operator(s) (limit=${expiryMinutes}m)")
            }
            Result.success()
        } catch (e: Exception) {
            Log.e(TAG, "Pending operator cleanup failed", e)
            Result.retry()
        }
    }

    companion object {
        private const val TAG = "PendingOpCleanupWorker"
    }
}
