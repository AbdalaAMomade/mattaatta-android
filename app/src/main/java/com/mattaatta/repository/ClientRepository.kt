package com.mattaatta.repository

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.mattaatta.model.Client
import com.mattaatta.storage.AppDatabase
import com.mattaatta.storage.ClientEntity
import kotlinx.coroutines.tasks.await

class ClientRepository(private val database: AppDatabase) {
    private val clientDao = database.clientDao()
    private val firestore = FirebaseFirestore.getInstance()
    private val auth = FirebaseAuth.getInstance()

    private val operatorId: String
        get() = auth.currentUser?.uid ?: "default_operator"

    suspend fun getAllClients(): List<Client> {
        try {
            val snapshot = firestore.collection("operators")
                .document(operatorId)
                .collection("clients")
                .get()
                .await()

            val remoteClients = snapshot.documents.mapNotNull { doc ->
                doc.toObject(Client::class.java)
            }
            if (remoteClients.isNotEmpty()) {
                clientDao.insertAll(remoteClients.map { ClientEntity.fromDomain(it) })
            }
            return remoteClients
        } catch (e: Exception) {
            return clientDao.getAllClients().map { it.toDomain() }
        }
    }

    suspend fun insertClient(client: Client) {
        clientDao.insertClient(ClientEntity.fromDomain(client))
        try {
            firestore.collection("operators")
                .document(operatorId)
                .collection("clients")
                .document(client.id.toString())
                .set(client)
                .await()
        } catch (e: Exception) {
            // Offline fallback
        }
    }

    suspend fun insertAll(clients: List<Client>) {
        clientDao.insertAll(clients.map { ClientEntity.fromDomain(it) })
        try {
            val batch = firestore.batch()
            val colRef = firestore.collection("operators").document(operatorId).collection("clients")
            clients.forEach { client ->
                batch.set(colRef.document(client.id.toString()), client)
            }
            batch.commit().await()
        } catch (e: Exception) {
            // Offline fallback
        }
    }

    suspend fun deleteClient(clientId: Int) {
        clientDao.deleteClient(clientId)
        try {
            firestore.collection("operators")
                .document(operatorId)
                .collection("clients")
                .document(clientId.toString())
                .delete()
                .await()
        } catch (e: Exception) {
            // Offline fallback
        }
    }
}
