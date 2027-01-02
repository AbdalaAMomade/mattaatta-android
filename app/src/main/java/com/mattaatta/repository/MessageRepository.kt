package com.mattaatta.repository

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.mattaatta.model.Message
import com.mattaatta.model.Route
import com.mattaatta.storage.AppDatabase
import com.mattaatta.storage.MessageEntity
import kotlinx.coroutines.tasks.await

class MessageRepository(private val database: AppDatabase) {
    private val messageDao = database.messageDao()
    private val firestore = FirebaseFirestore.getInstance()
    private val auth = FirebaseAuth.getInstance()

    private fun authenticatedOperatorId(): String? {
        val user = auth.currentUser ?: return null
        return if (user.isAnonymous) null else user.uid
    }

    suspend fun getLocalMessages(): List<Message> =
        messageDao.getAllMessages().map { it.toDomain() }

    suspend fun getAllMessages(): List<Message> {
        val opId = authenticatedOperatorId() ?: return getLocalMessages()
        return try {
            val snapshot = firestore.collection("operators")
                .document(opId)
                .collection("messages")
                .get()
                .await()

            val remoteMessages = snapshot.documents.mapNotNull { doc -> fromDocument(doc) }
            if (remoteMessages.isNotEmpty()) {
                messageDao.insertAll(remoteMessages.map { MessageEntity.fromDomain(it) })
                remoteMessages
            } else {
                getLocalMessages()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Offline fallback for getAllMessages", e)
            getLocalMessages()
        }
    }

    suspend fun insertMessage(message: Message) {
        messageDao.insertMessage(MessageEntity.fromDomain(message))
        val opId = authenticatedOperatorId() ?: return
        try {
            firestore.collection("operators")
                .document(opId)
                .collection("messages")
                .document(message.id)
                .set(toFirestoreMap(message))
                .await()
        } catch (e: Exception) {
            Log.w(TAG, "Offline fallback for insertMessage", e)
        }
    }

    suspend fun insertAll(messages: List<Message>) {
        messageDao.insertAll(messages.map { MessageEntity.fromDomain(it) })
        val opId = authenticatedOperatorId() ?: return
        try {
            val batch = firestore.batch()
            val colRef = firestore.collection("operators").document(opId).collection("messages")
            messages.forEach { msg ->
                batch.set(colRef.document(msg.id), toFirestoreMap(msg))
            }
            batch.commit().await()
        } catch (e: Exception) {
            Log.w(TAG, "Offline fallback for insertAll", e)
        }
    }

    suspend fun deleteMessage(msgId: String) {
        messageDao.deleteMessage(msgId)
        val opId = authenticatedOperatorId() ?: return
        try {
            firestore.collection("operators")
                .document(opId)
                .collection("messages")
                .document(msgId)
                .delete()
                .await()
        } catch (e: Exception) {
            Log.w(TAG, "Offline fallback for deleteMessage", e)
        }
    }

    suspend fun deleteMessages(msgIds: Collection<String>) {
        val uniqueIds = msgIds.distinct()
        if (uniqueIds.isEmpty()) return

        uniqueIds.chunked(ROOM_DELETE_CHUNK_SIZE).forEach { chunk ->
            messageDao.deleteMessages(chunk)
        }

        val opId = authenticatedOperatorId() ?: return
        try {
            val colRef = firestore.collection("operators").document(opId).collection("messages")
            uniqueIds.chunked(FIRESTORE_BATCH_LIMIT).forEach { chunk ->
                val batch = firestore.batch()
                chunk.forEach { msgId ->
                    batch.delete(colRef.document(msgId))
                }
                batch.commit().await()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Offline fallback for deleteMessages", e)
        }
    }

    companion object {
        private const val TAG = "MessageRepository"
        private const val ROOM_DELETE_CHUNK_SIZE = 500
        private const val FIRESTORE_BATCH_LIMIT = 450

        fun toFirestoreMap(msg: Message): Map<String, Any?> = mapOf(
            "id" to msg.id,
            "clientId" to msg.clientId,
            "text" to msg.text,
            "sentByOperator" to msg.sentByOperator,
            "timestamp" to msg.timestamp,
            "route" to msg.route.name,
            "delivered" to msg.delivered,
            "retryOfMessageId" to msg.retryOfMessageId,
            "batchId" to msg.batchId,
            "disciplines" to msg.disciplines,
            "institutions" to msg.institutions,
            "deliveryStatus" to msg.resolvedDeliveryStatus().name
        )

        fun fromDocument(doc: DocumentSnapshot): Message? {
            return try {
                val id = doc.getString("id") ?: doc.id
                val clientId = doc.getLong("clientId")?.toInt() ?: return null
                val text = doc.getString("text") ?: ""
                val sentByOperator = doc.getBoolean("sentByOperator") ?: true
                val timestamp = doc.getLong("timestamp") ?: 0L
                val routeName = doc.getString("route") ?: Route.APP_DIRETO.name
                val route = try { Route.valueOf(routeName) } catch (_: Exception) { Route.APP_DIRETO }
                val delivered = doc.getBoolean("delivered") ?: false
                val retryOfMessageId = doc.getString("retryOfMessageId")
                val batchId = doc.getString("batchId")
                val disciplines = (doc.get("disciplines") as? List<*>)?.filterIsInstance<String>()
                    ?.map { it.trim() }?.filter { it.isNotBlank() }?.distinct().orEmpty()
                val institutions = (doc.get("institutions") as? List<*>)?.filterIsInstance<String>()
                    ?.map { it.trim() }?.filter { it.isNotBlank() }?.distinct().orEmpty()
                val deliveryStatus = com.mattaatta.model.DeliveryStatus.fromName(doc.getString("deliveryStatus"))
                Message(
                    id = id,
                    clientId = clientId,
                    text = text,
                    sentByOperator = sentByOperator,
                    timestamp = timestamp,
                    route = route,
                    delivered = delivered,
                    retryOfMessageId = retryOfMessageId,
                    batchId = batchId,
                    disciplines = disciplines,
                    institutions = institutions,
                    deliveryStatus = deliveryStatus
                )
            } catch (e: Exception) {
                Log.w(TAG, "Failed to parse message document ${doc.id}", e)
                null
            }
        }
    }
}
