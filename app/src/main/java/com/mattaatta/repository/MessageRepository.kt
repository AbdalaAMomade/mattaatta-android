package com.mattaatta.repository

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.mattaatta.model.Message
import com.mattaatta.storage.AppDatabase
import com.mattaatta.storage.MessageEntity
import kotlinx.coroutines.tasks.await

class MessageRepository(private val database: AppDatabase) {
    private val messageDao = database.messageDao()
    private val firestore = FirebaseFirestore.getInstance()
    private val auth = FirebaseAuth.getInstance()

    private val operatorId: String
        get() = auth.currentUser?.uid ?: "default_operator"

    suspend fun getAllMessages(): List<Message> {
        try {
            val snapshot = firestore.collection("operators")
                .document(operatorId)
                .collection("messages")
                .get()
                .await()

            val remoteMessages = snapshot.documents.mapNotNull { doc ->
                doc.toObject(Message::class.java)
            }
            if (remoteMessages.isNotEmpty()) {
                messageDao.insertAll(remoteMessages.map { MessageEntity.fromDomain(it) })
            }
            return remoteMessages
        } catch (e: Exception) {
            return messageDao.getAllMessages().map { it.toDomain() }
        }
    }

    suspend fun insertMessage(message: Message) {
        messageDao.insertMessage(MessageEntity.fromDomain(message))
        try {
            firestore.collection("operators")
                .document(operatorId)
                .collection("messages")
                .document(message.id)
                .set(message)
                .await()
        } catch (e: Exception) {
            // Offline fallback
        }
    }

    suspend fun insertAll(messages: List<Message>) {
        messageDao.insertAll(messages.map { MessageEntity.fromDomain(it) })
        try {
            val batch = firestore.batch()
            val colRef = firestore.collection("operators").document(operatorId).collection("messages")
            messages.forEach { msg ->
                batch.set(colRef.document(msg.id), msg)
            }
            batch.commit().await()
        } catch (e: Exception) {
            // Offline fallback
        }
    }

    suspend fun deleteMessage(msgId: String) {
        messageDao.deleteMessage(msgId)
        try {
            firestore.collection("operators")
                .document(operatorId)
                .collection("messages")
                .document(msgId)
                .delete()
                .await()
        } catch (e: Exception) {
            // Offline fallback
        }
    }
}
