package com.mattaatta.repository

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.mattaatta.model.Client
import com.mattaatta.model.ClientLink
import com.mattaatta.model.PaymentInstallment
import com.mattaatta.model.PendingInvite
import com.mattaatta.model.Phone
import com.mattaatta.storage.AppDatabase
import com.mattaatta.storage.ClientEntity
import kotlinx.coroutines.tasks.await
import java.time.LocalDate

class ClientRepository(private val database: AppDatabase) {
    private val clientDao = database.clientDao()
    private val firestore = FirebaseFirestore.getInstance()
    private val auth = FirebaseAuth.getInstance()

    private fun authenticatedOperatorId(): String? {
        val user = auth.currentUser ?: return null
        return if (user.isAnonymous) null else user.uid
    }

    suspend fun getLocalClients(): List<Client> =
        clientDao.getAllClients().map { it.toDomain() }

    suspend fun getAllClients(): List<Client> {
        val opId = authenticatedOperatorId()
        if (opId == null) {
            return getLocalClients()
        }
        return try {
            val snapshot = firestore.collection("operators")
                .document(opId)
                .collection("clients")
                .get()
                .await()

            val remoteClients = snapshot.documents.mapNotNull { doc -> fromDocument(doc) }
            if (remoteClients.isNotEmpty()) {
                clientDao.insertAll(remoteClients.map { ClientEntity.fromDomain(it) })
                remoteClients
            } else {
                getLocalClients()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Offline fallback for getAllClients", e)
            getLocalClients()
        }
    }

    suspend fun insertClient(client: Client) {
        clientDao.insertClient(ClientEntity.fromDomain(client))
        val opId = authenticatedOperatorId() ?: return
        try {
            firestore.collection("operators")
                .document(opId)
                .collection("clients")
                .document(client.id.toString())
                .set(toFirestoreMap(client))
                .await()
        } catch (e: Exception) {
            Log.w(TAG, "Offline fallback for insertClient", e)
        }
    }

    suspend fun insertAll(clients: List<Client>) {
        clientDao.insertAll(clients.map { ClientEntity.fromDomain(it) })
        val opId = authenticatedOperatorId() ?: return
        try {
            val batch = firestore.batch()
            val colRef = firestore.collection("operators").document(opId).collection("clients")
            clients.forEach { client ->
                batch.set(colRef.document(client.id.toString()), toFirestoreMap(client))
            }
            batch.commit().await()
        } catch (e: Exception) {
            Log.w(TAG, "Offline fallback for insertAll", e)
        }
    }

    suspend fun deleteClient(clientId: Int) {
        clientDao.deleteClient(clientId)
        val opId = authenticatedOperatorId() ?: return
        try {
            firestore.collection("operators")
                .document(opId)
                .collection("clients")
                .document(clientId.toString())
                .delete()
                .await()
        } catch (e: Exception) {
            Log.w(TAG, "Offline fallback for deleteClient", e)
        }
    }

    companion object {
        private const val TAG = "ClientRepository"

        fun toFirestoreMap(client: Client): Map<String, Any?> = mapOf(
            "id" to client.id,
            "name" to client.name,
            "email" to client.email,
            "playerId" to client.playerId,
            "gender" to client.gender,
            "phones" to client.phones.map { mapOf("number" to it.number, "encrypted" to it.encrypted) },
            "institutions" to client.institutions,
            "courses" to client.courses,
            "courseKeys" to client.courseKeys,
            "disciplines" to client.disciplines,
            "year" to client.year,
            "examDate" to client.examDate.toString(),
            "amountDue" to client.amountDue,
            "amountPaid" to client.amountPaid,
            "courseAmounts" to client.courseAmounts,
            "results" to client.results,
            "phoneReachable" to client.phoneReachable,
            "earphoneConnected" to client.earphoneConnected,
            "blocked" to client.blocked,
            "payments" to client.payments.map {
                mapOf(
                    "id" to it.id,
                    "amount" to it.amount,
                    "timestamp" to it.timestamp,
                    "comment" to it.comment,
                    "courseKey" to it.courseKey
                )
            },
            "link" to client.link?.let {
                mapOf(
                    "channel" to it.channel,
                    "key" to it.key,
                    "clientUid" to it.clientUid,
                    "sas" to it.sas
                )
            },
            "pendingInvite" to client.pendingInvite?.let {
                mapOf(
                    "inviteId" to it.inviteId,
                    "channel" to it.channel,
                    "opSecret" to it.opSecret,
                    "opPub" to it.opPub,
                    "expiresMs" to it.expiresMs,
                    "code" to it.code
                )
            }
        )

        @Suppress("UNCHECKED_CAST")
        fun fromDocument(doc: DocumentSnapshot): Client? {
            return try {
                val id = (doc.getLong("id") ?: doc.id.toLongOrNull())?.toInt() ?: return null
                val name = doc.getString("name") ?: return null
                val phonesRaw = doc.get("phones") as? List<Map<String, Any?>> ?: emptyList()
                val phones = phonesRaw.mapNotNull { m ->
                    val num = m["number"] as? String ?: return@mapNotNull null
                    Phone(number = num, encrypted = m["encrypted"] as? Boolean ?: false)
                }
                val paymentsRaw = doc.get("payments") as? List<Map<String, Any?>> ?: emptyList()
                val payments = paymentsRaw.mapNotNull { m ->
                    val pid = m["id"] as? String ?: return@mapNotNull null
                    val amt = (m["amount"] as? Number)?.toDouble() ?: return@mapNotNull null
                    val ts = (m["timestamp"] as? Number)?.toLong() ?: 0L
                    val comment = m["comment"] as? String ?: ""
                    val courseKey = m["courseKey"] as? String
                    PaymentInstallment(pid, amt, ts, comment, courseKey)
                }
                val courseAmountsRaw = doc.get("courseAmounts") as? Map<*, *>
                val courseAmounts = courseAmountsRaw?.entries?.mapNotNull { (k, v) ->
                    val key = k as? String ?: return@mapNotNull null
                    val amt = (v as? Number)?.toDouble() ?: return@mapNotNull null
                    key to amt
                }?.toMap() ?: emptyMap()
                val linkMap = doc.get("link") as? Map<String, Any?>
                val link = linkMap?.let {
                    ClientLink(
                        channel = it["channel"] as? String ?: "",
                        key = it["key"] as? String ?: "",
                        clientUid = it["clientUid"] as? String ?: "",
                        sas = it["sas"] as? String ?: ""
                    )
                }
                val inviteMap = doc.get("pendingInvite") as? Map<String, Any?>
                val invite = inviteMap?.let {
                    PendingInvite(
                        inviteId = it["inviteId"] as? String ?: "",
                        channel = it["channel"] as? String ?: "",
                        opSecret = it["opSecret"] as? String ?: "",
                        opPub = it["opPub"] as? String ?: "",
                        expiresMs = (it["expiresMs"] as? Number)?.toLong() ?: 0L,
                        code = it["code"] as? String ?: ""
                    )
                }
                val examDateStr = doc.getString("examDate")
                val examDate = try {
                    if (!examDateStr.isNullOrBlank()) LocalDate.parse(examDateStr) else LocalDate.now()
                } catch (e: Exception) {
                    LocalDate.now()
                }

                Client(
                    id = id,
                    name = name,
                    phones = phones,
                    institutions = (doc.get("institutions") as? List<*>)?.filterIsInstance<String>() ?: emptyList(),
                    disciplines = (doc.get("disciplines") as? List<*>)?.filterIsInstance<String>() ?: emptyList(),
                    year = doc.getString("year") ?: "",
                    examDate = examDate,
                    amountDue = doc.getDouble("amountDue") ?: 0.0,
                    amountPaid = doc.getDouble("amountPaid") ?: 0.0,
                    results = doc.getString("results") ?: "",
                    phoneReachable = doc.getBoolean("phoneReachable") ?: true,
                    earphoneConnected = doc.getBoolean("earphoneConnected") ?: false,
                    courses = (doc.get("courses") as? List<*>)?.filterIsInstance<String>() ?: emptyList(),
                    courseKeys = (doc.get("courseKeys") as? List<*>)?.filterIsInstance<String>() ?: emptyList(),
                    payments = payments,
                    link = link,
                    pendingInvite = invite,
                    blocked = doc.getBoolean("blocked") ?: false,
                    active = doc.getBoolean("active") ?: true,
                    email = doc.getString("email") ?: "",
                    courseAmounts = courseAmounts,
                    playerId = doc.getString("playerId"),
                    gender = doc.getString("gender") ?: ""
                )
            } catch (e: Exception) {
                Log.w(TAG, "Failed to parse client document ${doc.id}", e)
                null
            }
        }
    }
}
