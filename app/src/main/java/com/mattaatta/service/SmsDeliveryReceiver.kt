package com.mattaatta.service

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.mattaatta.model.DeliveryStatus
import com.mattaatta.storage.AppDatabase
import com.mattaatta.storage.MessageEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

data class SmsStatusEvent(
    val msgId: String,
    val phoneNumber: String,
    val status: DeliveryStatus,
    val resultCode: Int
)

object SmsDeliveryEvents {
    private val _events = MutableSharedFlow<SmsStatusEvent>(extraBufferCapacity = 64)
    val events = _events.asSharedFlow()

    fun emit(event: SmsStatusEvent) {
        _events.tryEmit(event)
    }
}

class SmsDeliveryReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val msgId = intent.getStringExtra(EXTRA_MSG_ID) ?: return
        val phoneNumber = intent.getStringExtra(EXTRA_PHONE_NUMBER) ?: ""
        val rc = resultCode

        val newStatus = when (action) {
            ACTION_SMS_SENT -> if (rc == Activity.RESULT_OK) DeliveryStatus.SENT else DeliveryStatus.FAILED
            ACTION_SMS_DELIVERED -> if (rc == Activity.RESULT_OK) DeliveryStatus.DELIVERED else DeliveryStatus.FAILED
            else -> return
        }

        Log.i(TAG, "action=$action msgId=$msgId phone=$phoneNumber resultCode=$rc -> $newStatus")
        SmsDeliveryEvents.emit(SmsStatusEvent(msgId, phoneNumber, newStatus, rc))

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val dao = AppDatabase.getDatabase(context.applicationContext).messageDao()
                val entity = dao.getMessageById(msgId)
                if (entity != null) {
                    val current = entity.toDomain()
                    // Never downgrade DELIVERED back to SENT.
                    if (current.resolvedDeliveryStatus() == DeliveryStatus.DELIVERED && newStatus == DeliveryStatus.SENT) {
                        return@launch
                    }
                    val updated = current.copy(
                        delivered = newStatus == DeliveryStatus.DELIVERED,
                        deliveryStatus = newStatus
                    )
                    dao.insertMessage(MessageEntity.fromDomain(updated))
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed persisting SMS delivery status for $msgId", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val TAG = "SmsDeliveryReceiver"
        const val ACTION_SMS_SENT = "com.mattaatta.ACTION_SMS_SENT"
        const val ACTION_SMS_DELIVERED = "com.mattaatta.ACTION_SMS_DELIVERED"
        const val EXTRA_MSG_ID = "extra_msg_id"
        const val EXTRA_PHONE_NUMBER = "extra_phone_number"
    }
}
