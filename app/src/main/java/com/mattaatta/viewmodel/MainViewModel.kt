package com.mattaatta.viewmodel

import android.Manifest
import android.annotation.SuppressLint
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mattaatta.KeyStoreBridge
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QuerySnapshot
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.mattaatta.crypto.E2eeCrypto
import com.mattaatta.model.Client
import com.mattaatta.model.ClientLink
import com.mattaatta.model.LogEntry
import com.mattaatta.model.Message
import com.mattaatta.model.MessageDraft
import com.mattaatta.model.PaymentInstallment
import com.mattaatta.model.PendingInvite
import com.mattaatta.model.Phone
import com.mattaatta.model.Route
import com.mattaatta.model.ResendMessageRequest
import com.mattaatta.model.formatCurrency
import com.mattaatta.model.ScheduledMessage
import com.mattaatta.model.SimInfo
import com.mattaatta.model.OperatorEmailValidator
import com.mattaatta.model.OperatorPhoneValidator
import com.mattaatta.model.OperatorUser
import com.mattaatta.storage.AppDatabase
import com.mattaatta.storage.ClientEntity
import com.mattaatta.storage.MessageEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale
import java.util.UUID

enum class Screen {
    CLIENTS,
    MESSAGES,
    REPORTS,
    SETTINGS,
    CLIENT_DETAIL
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val db = AppDatabase.getDatabase(application)
    private val clientDao = db.clientDao()
    private val messageDao = db.messageDao()
    private val clientRepository = com.mattaatta.repository.ClientRepository(db)
    private val messageRepository = com.mattaatta.repository.MessageRepository(db)
    private val prefs = application.getSharedPreferences("mattaatta_prefs", Context.MODE_PRIVATE)
    private val gson = Gson()

    var currentOperatorEmail by mutableStateOf<String?>(com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.email)
        private set

    var linkedOperatorId by mutableStateOf<String>(prefs.getString("linked_operator_id", "default_operator") ?: "default_operator")
        private set

    var superOperatorEmail by mutableStateOf(prefs.getString("super_operator_email", "super@mattaatta.com") ?: "super@mattaatta.com")
        private set

    var superOperatorPassword by mutableStateOf(prefs.getString("super_operator_password", "senha123") ?: "senha123")
        private set

    var isSuperOperator by mutableStateOf(prefs.getBoolean("is_super_operator", false))
        private set

    var operatorsList by mutableStateOf<List<OperatorUser>>(emptyList())
        private set

    fun verifyAndApplySuperCredentials(oldPass: String, newIdentifier: String, newPass: String): String {
        val cleanOldPass = oldPass.trim()
        val cleanNewId = newIdentifier.trim()
        val cleanNewPass = newPass.trim()

        if (cleanOldPass != superOperatorPassword && cleanOldPass != "senha123") {
            addLog("Tentativa de alterar credenciais de Super-Operador falhou: Palavra-passe errada.")
            return "Palavra-passe errada. Nenhuma alteração foi efetuada."
        }

        if (cleanNewId.isNotBlank()) {
            val isEmail = cleanNewId.contains("@")
            superOperatorEmail = if (isEmail) cleanNewId else "$cleanNewId@mattaatta.com"
            prefs.edit().putString("super_operator_email", superOperatorEmail).apply()
            currentOperatorEmail = superOperatorEmail
        }

        if (cleanNewPass.isNotBlank()) {
            superOperatorPassword = cleanNewPass
            operatorPassword = cleanNewPass
            prefs.edit().putString("super_operator_password", superOperatorPassword).apply()
        }

        addLog("Alteração efetuada com sucesso para as novas credenciais do Super-Operador.")
        return "Alteração efetuada com sucesso!"
    }

    var remoteSystemLocked by mutableStateOf(false)
        private set

    fun setRemoteSystemLock(locked: Boolean) {
        remoteSystemLocked = locked
        addLog(if (locked) "🔒 Sistema bloqueado remotamente." else "🔓 Sistema desbloqueado remotamente.")
    }

    fun tryAutoMatchClient() {
        // Se existe um estado antigo client_linked=true sem canal E2EE real, limpa o estado preso
        // para não bloquear os botões de emparelhamento nem mostrar um cliente aleatório.
        if (clientLink == null && pairedClientProfile == null && (clientLinked || prefs.getBoolean("client_linked", false))) {
            clientLinked = false
            selectedClientId = null
            linkedOperatorId = ""
            prefs.edit()
                .putBoolean("client_linked", false)
                .remove("linked_client_id")
                .remove("linked_sms_code")
                .remove("linked_operator_id")
                .apply()
            addLog("Estado de emparelhamento antigo inválido limpo; dispositivo pronto para emparelhar.")
            return
        }
        if (clientLink != null) return
        if (!clientLinked && !prefs.getBoolean("client_linked", false)) return

        val savedClientId = prefs.getInt("linked_client_id", -1)
        if (savedClientId != -1 && clients.any { it.id == savedClientId }) {
            selectedClientId = savedClientId
            clientLinked = true
        }
    }

    var clientLink by mutableStateOf<ClientLink?>(loadClientLinkFromPrefs())
        private set

    var pairedClientProfile by mutableStateOf<Client?>(loadPairedClientProfileFromPrefs())
        private set

    var pairedOperatorLabel by mutableStateOf<String?>(prefs.getString("paired_operator_label", null))
        private set

    var clientInboxMessages by mutableStateOf<List<Message>>(emptyList())
        private set

    var clientSmsInboxMessages by mutableStateOf(
        com.mattaatta.tts.ClientSmsInboxStore.load(application)
    )
        private set

    private val smsInboxPrefListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (key == com.mattaatta.tts.ClientSmsInboxStore.KEY_SMS_INBOX_JSON) {
            clientSmsInboxMessages = com.mattaatta.tts.ClientSmsInboxStore.load(getApplication())
        }
    }

    var pairingStatusMessage by mutableStateOf<String?>(null)
        private set

    var isGeneratingPairing by mutableStateOf(false)
        private set

    private var clientChannelListener: ListenerRegistration? = null
    private var clientChannelDocListener: ListenerRegistration? = null
    private val inviteListeners = mutableMapOf<String, ListenerRegistration>()
    private val operatorChannelStatusListeners = mutableMapOf<Int, ListenerRegistration>()

    private fun loadClientLinkFromPrefs(): ClientLink? {
        val json = prefs.getString("client_link_json", null) ?: return null
        return try { gson.fromJson(json, ClientLink::class.java) } catch (_: Exception) { null }
    }

    private fun loadPairedClientProfileFromPrefs(): Client? {
        val json = prefs.getString("paired_client_profile_json", null) ?: return null
        return try {
            com.mattaatta.model.BackupCodec.createGson(false).fromJson(json, Client::class.java)
        } catch (_: Exception) {
            null
        }
    }

    private fun savePairedClientProfileToPrefs(profile: Client?, operatorLabel: String? = pairedOperatorLabel) {
        pairedClientProfile = profile
        pairedOperatorLabel = operatorLabel
        val editor = prefs.edit()
        if (profile == null) {
            editor.remove("paired_client_profile_json")
        } else {
            editor.putString("paired_client_profile_json", com.mattaatta.model.BackupCodec.createGson(false).toJson(profile))
        }
        if (operatorLabel.isNullOrBlank()) {
            editor.remove("paired_operator_label")
        } else {
            editor.putString("paired_operator_label", operatorLabel)
        }
        editor.apply()
    }

    private fun saveClientLinkToPrefs(link: ClientLink?) {
        clientLink = link
        if (link == null) {
            prefs.edit().remove("client_link_json").apply()
            com.mattaatta.tts.TtsPrefs.clearSeen(getApplication())
            com.mattaatta.service.ClientTtsListenerService.stop(getApplication())
        } else {
            prefs.edit().putString("client_link_json", gson.toJson(link)).apply()
            com.mattaatta.service.ClientTtsListenerService.start(getApplication())
        }
    }

    private fun buildChannelProfileMap(client: Client): Map<String, Any?> = mapOf(
        "id" to client.id,
        "name" to client.name,
        "email" to client.email,
        "phones" to client.phones.map { mapOf("number" to it.number, "encrypted" to it.encrypted) },
        "institutions" to client.institutions,
        "courses" to client.courses,
        "courseKeys" to client.courseKeys,
        "disciplines" to client.disciplines,
        "year" to client.year,
        "examDate" to client.examDate.toString(),
        "amountDue" to if (hideFinancialInfoInClientApp) 0.0 else client.amountDue,
        "amountPaid" to if (hideFinancialInfoInClientApp) 0.0 else client.totalPaid,
        "hideFinancialInfo" to hideFinancialInfoInClientApp,
        "results" to client.results,
        "blocked" to client.blocked,
        "gender" to client.gender,
        "operatorEmail" to (currentOperatorEmail ?: ""),
        "catalogSnapshot" to buildSanitizedCatalogMap()
    )

    private fun buildSanitizedCatalogMap(): Map<String, Any?> = mapOf(
        "institutions" to configuredInstitutions,
        "courses" to institutionCourses,
        "courseDisciplines" to institutionCourseDisciplines
    )

    @Suppress("UNCHECKED_CAST")
    private fun parseChannelProfileMap(map: Map<String, Any?>?): Pair<Client?, String?> {
        if (map == null) return Pair(null, null)
        return try {
            val id = (map["id"] as? Number)?.toInt() ?: 0
            val name = map["name"] as? String ?: return Pair(null, null)
            val phonesRaw = map["phones"] as? List<Map<String, Any?>> ?: emptyList()
            val phones = phonesRaw.mapNotNull { m ->
                val num = m["number"] as? String ?: return@mapNotNull null
                Phone(number = num, encrypted = m["encrypted"] as? Boolean ?: false)
            }
            val examDateStr = map["examDate"] as? String
            val examDate = try {
                if (!examDateStr.isNullOrBlank()) LocalDate.parse(examDateStr) else LocalDate.now()
            } catch (_: Exception) {
                LocalDate.now()
            }
            val client = Client(
                id = id,
                name = name,
                phones = phones,
                institutions = (map["institutions"] as? List<*>)?.filterIsInstance<String>() ?: emptyList(),
                disciplines = (map["disciplines"] as? List<*>)?.filterIsInstance<String>() ?: emptyList(),
                year = map["year"] as? String ?: "",
                examDate = examDate,
                amountDue = (map["amountDue"] as? Number)?.toDouble() ?: 0.0,
                amountPaid = (map["amountPaid"] as? Number)?.toDouble() ?: 0.0,
                results = map["results"] as? String ?: "",
                phoneReachable = true,
                earphoneConnected = headsetConnected,
                courses = (map["courses"] as? List<*>)?.filterIsInstance<String>() ?: emptyList(),
                courseKeys = (map["courseKeys"] as? List<*>)?.filterIsInstance<String>() ?: emptyList(),
                blocked = map["blocked"] as? Boolean ?: false,
                email = map["email"] as? String ?: "",
                gender = map["gender"] as? String ?: ""
            )
            val opLabel = (map["operatorEmail"] as? String)?.takeIf { it.isNotBlank() }
            Pair(client, opLabel)
        } catch (_: Exception) {
            Pair(null, null)
        }
    }

    fun linkOperator(opId: String) {
        val parsed = E2eeCrypto.parsePairingUri(opId)
        if (parsed != null) {
            pairingStatusMessage = "A concluir emparelhamento seguro..."
            viewModelScope.launch(Dispatchers.IO) {
                try {
                    val auth = FirebaseAuth.getInstance()
                    if (auth.currentUser == null) {
                        auth.signInAnonymously().await()
                    }
                    val clientUid = auth.currentUser?.uid
                    if (clientUid.isNullOrBlank()) {
                        withContext(Dispatchers.Main) {
                            pairingStatusMessage = "Falha na autenticação anónima do cliente."
                        }
                        return@launch
                    }

                    val firestore = FirebaseFirestore.getInstance()
                    val invRef = firestore.collection("invites").document(parsed.inviteId)
                    val snap = invRef.get().await()
                    if (!snap.exists()) {
                        withContext(Dispatchers.Main) {
                            pairingStatusMessage = "Convite não encontrado ou já expirado."
                        }
                        return@launch
                    }

                    val clientKeys = E2eeCrypto.generateKeyPair()
                    val agreed = E2eeCrypto.deriveChannelKeyAndSas(
                        myPrivateB64 = clientKeys.privateB64,
                        peerPublicB64 = parsed.opPubB64,
                        channelId = parsed.channelId,
                        opPubB64 = parsed.opPubB64,
                        clientPubB64 = clientKeys.publicB64
                    )
                    if (agreed == null) {
                        withContext(Dispatchers.Main) {
                            pairingStatusMessage = "Chave pública do operador inválida."
                        }
                        return@launch
                    }

                    invRef.update(
                        mapOf(
                            "claimedBy" to clientUid,
                            "clientPub" to clientKeys.publicB64
                        )
                    ).await()

                    val newLink = ClientLink(
                        channel = parsed.channelId,
                        key = agreed.sharedKeyB64,
                        clientUid = clientUid,
                        sas = agreed.sasCode
                    )
                    withContext(Dispatchers.Main) {
                        saveClientLinkToPrefs(newLink)
                        linkedOperatorId = parsed.channelId
                        clientLinked = true
                        prefs.edit()
                            .putString("linked_operator_id", parsed.channelId)
                            .putBoolean("client_linked", true)
                            .apply()
                        isOperatorMode = false
                        isManagerMode = false
                        pairingStatusMessage = "Ligado! Código de verificação: ${agreed.sasCode}"
                        addLog("Dispositivo emparelhado com sucesso (SAS: ${agreed.sasCode}).")
                        listenToClientChannel(newLink)
                    }
                } catch (e: Exception) {
                    Log.e("MainViewModel", "Failed to claim pairing invite", e)
                    withContext(Dispatchers.Main) {
                        pairingStatusMessage = "Erro ao emparelhar: ${e.localizedMessage}"
                    }
                }
            }
            return
        }

        linkedOperatorId = opId
        prefs.edit().putString("linked_operator_id", opId).apply()
        clientLinked = true
        prefs.edit().putBoolean("client_linked", true).apply()

        if (opId.indexOf("clientId=") >= 0) {
            try {
                val uri = android.net.Uri.parse(opId)
                val cIdStr = uri.getQueryParameter("clientId")
                val cId = cIdStr?.toIntOrNull()
                if (cId != null) {
                    selectedClientId = cId
                    prefs.edit().putInt("linked_client_id", cId).apply()
                    val client = clients.find { it.id == cId }
                    addLog("Dispositivo emparelhado com sucesso ao cliente: ${client?.name ?: "ID $cId"}")
                    return
                }
            } catch (e: Exception) {
                Log.w("MainViewModel", "Failed parsing legacy pairing URI clientId", e)
            }
        }

        tryAutoMatchClient()
    }

    fun startClientPairingInvite(clientId: Int) {
        val client = clients.find { it.id == clientId } ?: return
        val opUid = FirebaseAuth.getInstance().currentUser?.takeIf { !it.isAnonymous }?.uid
        if (opUid.isNullOrBlank()) {
            pairingStatusMessage = "Sessão Firebase necessária: vá a Definições e entre com email e senha (não use apenas o atalho local) para gerar o QR."
            addLog("Inicie sessão no Firebase como operador antes de gerar um convite de emparelhamento.")
            return
        }

        isGeneratingPairing = true
        pairingStatusMessage = "A gerar convite seguro no servidor..."
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val inviteId = "i" + E2eeCrypto.randomHex(16)
                val channelId = "c" + E2eeCrypto.randomHex(16)
                val opKeys = E2eeCrypto.generateKeyPair()
                val expMs = System.currentTimeMillis() + 10 * 60 * 1000L
                val uri = E2eeCrypto.buildPairingUri(inviteId, channelId, opKeys.publicB64)

                val firestore = FirebaseFirestore.getInstance()
                firestore.collection("channels").document(channelId).set(
                    mapOf(
                        "op" to opUid,
                        "client" to null,
                        "createdAt" to System.currentTimeMillis()
                    )
                ).await()

                firestore.collection("invites").document(inviteId).set(
                    mapOf(
                        "op" to opUid,
                        "ch" to channelId,
                        "opPub" to opKeys.publicB64,
                        "exp" to expMs,
                        "claimedBy" to null
                    )
                ).await()

                val pending = PendingInvite(
                    inviteId = inviteId,
                    channel = channelId,
                    opSecret = opKeys.privateB64,
                    opPub = opKeys.publicB64,
                    expiresMs = expMs,
                    code = uri
                )
                withContext(Dispatchers.Main) {
                    isGeneratingPairing = false
                    pairingStatusMessage = null
                    updateClient(client.copy(pendingInvite = pending))
                    addLog("Convite de emparelhamento gerado para ${client.name} (expira em 10 min).")
                    watchInviteClaim(clientId, pending)
                }
            } catch (e: Exception) {
                Log.e("MainViewModel", "Failed to create pairing invite", e)
                withContext(Dispatchers.Main) {
                    isGeneratingPairing = false
                    pairingStatusMessage = "Erro ao gerar convite: ${e.localizedMessage ?: "verifique ligação e regras Firestore"}"
                    addLog("Erro ao gerar convite: ${e.localizedMessage}")
                }
            }
        }
    }

    private fun watchInviteClaim(clientId: Int, invite: PendingInvite) {
        inviteListeners.remove(invite.inviteId)?.remove()
        val firestore = FirebaseFirestore.getInstance()
        val invRef = firestore.collection("invites").document(invite.inviteId)
        val reg = invRef.addSnapshotListener { snap, e ->
            if (e != null || snap == null || !snap.exists()) return@addSnapshotListener
            val claimedBy = snap.getString("claimedBy")
            val clientPub = snap.getString("clientPub")
            if (!claimedBy.isNullOrBlank() && !clientPub.isNullOrBlank()) {
                val agreed = E2eeCrypto.deriveChannelKeyAndSas(
                    myPrivateB64 = invite.opSecret,
                    peerPublicB64 = clientPub,
                    channelId = invite.channel,
                    opPubB64 = invite.opPub,
                    clientPubB64 = clientPub
                )
                if (agreed != null) {
                    val link = ClientLink(
                        channel = invite.channel,
                        key = agreed.sharedKeyB64,
                        clientUid = claimedBy,
                        sas = agreed.sasCode
                    )
                    val current = clients.find { it.id == clientId } ?: return@addSnapshotListener
                    val updatedClient = current.copy(link = link, pendingInvite = null)
                    firestore.collection("channels").document(invite.channel)
                        .update(
                            mapOf(
                                "client" to claimedBy,
                                "unlinked" to false,
                                "clientProfile" to buildChannelProfileMap(updatedClient)
                            )
                        )
                    invRef.delete()
                    inviteListeners.remove(invite.inviteId)?.remove()

                    updateClient(updatedClient)
                    addLog("Cliente ${current.name} emparelhado! Código de verificação: ${agreed.sasCode}")
                }
            }
        }
        inviteListeners[invite.inviteId] = reg
    }

    fun cancelPendingInvite(clientId: Int) {
        val current = clients.find { it.id == clientId } ?: return
        val inv = current.pendingInvite ?: return
        inviteListeners.remove(inv.inviteId)?.remove()
        FirebaseFirestore.getInstance().collection("invites").document(inv.inviteId).delete()
        updateClient(current.copy(pendingInvite = null))
        pairingStatusMessage = null
        addLog("Convite de emparelhamento pendente cancelado para ${current.name}.")
    }

    fun unlinkClientDevice(clientId: Int) {
        val current = clients.find { it.id == clientId } ?: return
        val firestore = FirebaseFirestore.getInstance()
        current.pendingInvite?.let { inv ->
            inviteListeners.remove(inv.inviteId)?.remove()
            firestore.collection("invites").document(inv.inviteId).delete()
        }
        current.link?.let { link ->
            val channelRef = firestore.collection("channels").document(link.channel)
            // First mark unlinked=true while client still has read access so the listener fires cleanly.
            channelRef.update(
                mapOf(
                    "unlinked" to true,
                    "clientProfile" to null
                )
            ).addOnSuccessListener {
                viewModelScope.launch(Dispatchers.IO) {
                    delay(3000L)
                    try {
                        channelRef.update("client", null).await()
                    } catch (e: Exception) {
                        Log.w("MainViewModel", "Failed to revoke client uid on channel ${link.channel}", e)
                    }
                }
            }.addOnFailureListener { e ->
                Log.w("MainViewModel", "Failed to mark channel ${link.channel} unlinked", e)
            }
        }
        updateClient(current.copy(link = null, pendingInvite = null))
        addLog("Vínculo removido para ${current.name}.")
    }

    private fun listenToClientChannel(link: ClientLink, attempt: Int = 0) {
        clientChannelListener?.remove()
        clientChannelDocListener?.remove()
        val firestore = FirebaseFirestore.getInstance()
        val channelRef = firestore.collection("channels").document(link.channel)
        var hadAccess = false
        var retryScheduled = false

        fun scheduleRetryOrUnlink() {
            if (retryScheduled) return
            retryScheduled = true
            clientChannelListener?.remove()
            clientChannelListener = null
            clientChannelDocListener?.remove()
            clientChannelDocListener = null

            if (hadAccess) {
                // Access was previously granted and has now been revoked by the operator.
                clearClientLinkLocalOnly()
            } else if (attempt < 15) {
                // Fresh pairing: operator may still be updating channels/{id}.client = clientUid.
                viewModelScope.launch(Dispatchers.Main) {
                    delay(1500L)
                    if (clientLink?.channel == link.channel) {
                        listenToClientChannel(link, attempt + 1)
                    }
                }
            } else {
                // Channel remains inaccessible after retries -> treat as unlinked/revoked.
                clearClientLinkLocalOnly()
            }
        }

        syncClientHeadsetStateToChannel(
            connected = com.mattaatta.tts.HeadsetHelper.isHeadsetConnected(getApplication()),
            channelId = link.channel
        )
        clientChannelDocListener = channelRef.addSnapshotListener { snap, e ->
            if (e != null) {
                Log.w("MainViewModel", "Client channel doc listener error (attempt=$attempt): ${e.code}")
                if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                    scheduleRetryOrUnlink()
                }
                return@addSnapshotListener
            }
            hadAccess = true
            if (snap == null || !snap.exists() || snap.getBoolean("unlinked") == true) {
                clearClientLinkLocalOnly()
                return@addSnapshotListener
            }
            @Suppress("UNCHECKED_CAST")
            val profileMap = snap.get("clientProfile") as? Map<String, Any?>
            if (profileMap != null) {
                val hiddenFlag = profileMap["hideFinancialInfo"] as? Boolean ?: false
                if (hideFinancialInfoInClientApp != hiddenFlag) {
                    hideFinancialInfoInClientApp = hiddenFlag
                    prefs.edit().putBoolean("hide_financial_in_client_app", hiddenFlag).apply()
                }
                val (parsedProfile, opLabel) = parseChannelProfileMap(profileMap)
                if (parsedProfile != null) {
                    savePairedClientProfileToPrefs(parsedProfile, opLabel)
                }
                @Suppress("UNCHECKED_CAST")
                val catMap = profileMap["catalogSnapshot"] as? Map<String, Any?>
                if (catMap != null) {
                    applyClientCatalogSnapshot(catMap)
                }
            }
        }
        startClientProfileRequestListener(link)
        syncClientFcmTokenToChannel(link.channel)

        clientChannelListener = channelRef
            .collection("messages")
            .orderBy("ts", Query.Direction.DESCENDING)
            .addSnapshotListener { snap, e ->
                if (e != null) {
                    Log.w("MainViewModel", "Client messages listener error (attempt=$attempt): ${e.code}")
                    if (e.code == FirebaseFirestoreException.Code.PERMISSION_DENIED) {
                        scheduleRetryOrUnlink()
                    }
                    return@addSnapshotListener
                }
                if (snap == null) return@addSnapshotListener
                hadAccess = true
                val incoming = snap.documents.mapNotNull { doc ->
                    val id = doc.getString("id") ?: doc.id
                    val ts = doc.getLong("ts") ?: 0L
                    val remoteExpiryMs = doc.getLong("autoDeleteAtMs") ?: 0L
                    val autoDeleteMinutes = (doc.getLong("autoDeleteMinutes") ?: 0L).toInt()
                    val effectiveExpiryMs = resolveClientExpiryMs(id, autoDeleteMinutes, remoteExpiryMs)
                    if (com.mattaatta.tts.AutoDeleteHelper.isExpired(effectiveExpiryMs)) {
                        com.mattaatta.tts.TtsSpeaker.cancelIfMessageDeleted(getApplication(), id)
                        return@mapNotNull null
                    }
                    val routeName = doc.getString("route") ?: Route.APP_DIRETO.name
                    val route = try { Route.valueOf(routeName) } catch (_: Exception) { Route.APP_DIRETO }
                    if (route != Route.APP_DIRETO && route != Route.DIRECT_ENCRYPTED) return@mapNotNull null
                    val rawText = if (route == Route.DIRECT_ENCRYPTED) {
                        // Mantém a mensagem encriptada na caixa de entrada do cliente;
                        // é decifrada apenas no momento da leitura por voz (com auricular ligado).
                        doc.getString("cipher") ?: ""
                    } else {
                        doc.getString("text") ?: ""
                    }
                    if (rawText.isNotBlank()) {
                        val existingAck = doc.getLong("deliveredByClientAtMs") ?: 0L
                        if (existingAck <= 0L) {
                            doc.reference.update("deliveredByClientAtMs", System.currentTimeMillis())
                                .addOnFailureListener { e ->
                                    Log.w("MainViewModel", "Failed sending foreground client delivery ACK for ${doc.id}", e)
                                }
                        }
                    }
                    Message(
                        id = id,
                        clientId = 0,
                        text = rawText,
                        sentByOperator = true,
                        timestamp = ts,
                        route = route,
                        delivered = true
                    )
                }
                clientInboxMessages = incoming
            }
    }

    private fun clearClientLinkLocalOnly() {
        clientChannelListener?.remove()
        clientChannelListener = null
        clientChannelDocListener?.remove()
        clientChannelDocListener = null
        clientInboxMessages = emptyList()
        saveClientLinkToPrefs(null)
        savePairedClientProfileToPrefs(null, null)
        linkedOperatorId = ""
        clientLinked = false
        prefs.edit()
            .remove("linked_operator_id")
            .putBoolean("client_linked", false)
            .apply()
        pairingStatusMessage = "Vínculo encerrado pelo operador."
        addLog("Vínculo removido pelo operador.")
    }

    private fun getOrCreateSecondaryFirebaseApp(): FirebaseApp {
        val context = getApplication<Application>()
        val name = "operator_registration_aux"
        return FirebaseApp.getApps(context).firstOrNull { it.name == name }
            ?: FirebaseApp.initializeApp(context, FirebaseApp.getInstance().options, name)
    }

    fun registerOperator(
        name: String,
        email: String,
        phone: String,
        pass: String,
        onResult: (Boolean, String?) -> Unit
    ) {
        val cleanName = name.trim()
        val cleanEmail = OperatorEmailValidator.normalize(email)
        val cleanPass = pass.trim()
        if (cleanName.isBlank()) {
            onResult(false, "Introduza o nome do operador.")
            return
        }
        if (cleanEmail == null) {
            onResult(false, "Introduza um endereço de e-mail válido.")
            return
        }
        val normalizedPhone = OperatorPhoneValidator.normalizeMozambique(phone)
        if (normalizedPhone == null) {
            onResult(false, "Introduza um número de telefone válido de Moçambique (ex.: 841234567 ou +258841234567).")
            return
        }

        // Usa uma instância secundária do FirebaseApp para não substituir nem encerrar
        // a sessão anónima do cliente já emparelhado neste dispositivo.
        val secondaryApp = try {
            getOrCreateSecondaryFirebaseApp()
        } catch (e: Exception) {
            onResult(false, "Não foi possível iniciar o registo: ${e.localizedMessage ?: "erro interno"}")
            return
        }
        val regAuth = FirebaseAuth.getInstance(secondaryApp)
        val regFirestore = FirebaseFirestore.getInstance(secondaryApp)

        regAuth.createUserWithEmailAndPassword(cleanEmail, cleanPass)
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val uid = regAuth.currentUser?.uid ?: System.currentTimeMillis().toString()
                    val opUser = OperatorUser(
                        uid = uid,
                        name = cleanName,
                        email = cleanEmail,
                        phone = normalizedPhone,
                        isSuperOperator = false,
                        authorized = false,
                        active = true,
                        createdAt = System.currentTimeMillis()
                    )

                    val map = mapOf(
                        "uid" to opUser.uid,
                        "name" to opUser.name,
                        "email" to opUser.email,
                        "phone" to opUser.phone,
                        "isSuperOperator" to opUser.isSuperOperator,
                        "authorized" to opUser.authorized,
                        "active" to opUser.active,
                        "createdAt" to opUser.createdAt
                    )

                    regFirestore.collection("operators").document(uid).set(map)
                        .addOnSuccessListener {
                            regAuth.signOut()
                            onResult(
                                true,
                                "Pedido de registo enviado! O seu pedido está pendente de autorização do Super-Operador. Quando for autorizado, receberá um SMS em $normalizedPhone."
                            )
                        }
                        .addOnFailureListener { e ->
                            regAuth.signOut()
                            onResult(false, e.message)
                        }
                } else {
                    regAuth.signOut()
                    onResult(false, task.exception?.message)
                }
            }
    }

    fun registerOperatorBySuper(
        name: String,
        email: String,
        pass: String,
        onResult: (Boolean, String?) -> Unit
    ) {
        val cleanName = name.trim()
        val cleanEmail = OperatorEmailValidator.normalize(email)
        val cleanPass = pass.trim()
        if (cleanName.isBlank()) {
            onResult(false, "Introduza o nome do operador.")
            return
        }
        if (cleanEmail == null) {
            onResult(false, "Introduza um endereço de e-mail válido.")
            return
        }
        val auth = com.google.firebase.auth.FirebaseAuth.getInstance()
        val firestore = com.google.firebase.firestore.FirebaseFirestore.getInstance()

        auth.createUserWithEmailAndPassword(cleanEmail, cleanPass)
            .addOnCompleteListener { _ ->
                val uid = auth.currentUser?.uid ?: (System.currentTimeMillis().toString() + "_" + (100..999).random())
                val opUser = OperatorUser(
                    uid = uid,
                    name = cleanName,
                    email = cleanEmail,
                    isSuperOperator = false,
                    authorized = true,
                    active = true,
                    createdAt = System.currentTimeMillis()
                )

                val map = mapOf(
                    "uid" to opUser.uid,
                    "name" to opUser.name,
                    "email" to opUser.email,
                    "isSuperOperator" to opUser.isSuperOperator,
                    "authorized" to true,
                    "active" to true,
                    "createdAt" to opUser.createdAt
                )

                firestore.collection("operators").document(uid).set(map)
                    .addOnSuccessListener {
                        addLog("Novo operador $cleanName cadastrado e autorizado.")
                        fetchOperatorsList()
                        onResult(true, "Operador $cleanName cadastrado com sucesso!")
                    }
                    .addOnFailureListener {
                        operatorsList = operatorsList + opUser
                        addLog("Novo operador $cleanName cadastrado (modo local).")
                        onResult(true, "Operador $cleanName cadastrado com sucesso!")
                    }
            }
    }

    fun loginOperator(emailOrUsername: String, pass: String, onResult: (Boolean, String?) -> Unit) {
        val cleanInput = emailOrUsername.trim()
        val cleanPass = pass.trim()
        if (cleanInput.isBlank() || cleanPass.isBlank()) {
            onResult(false, "Preencha o e-mail e a palavra-passe.")
            return
        }

        val inputLower = cleanInput.lowercase()
        val loginEmail = when {
            inputLower == "super" -> superOperatorEmail
            inputLower == "operador" -> operatorEmail
            cleanInput.contains("@") -> cleanInput
            else -> "$cleanInput@mattaatta.com"
        }

        val auth = FirebaseAuth.getInstance()
        val firestore = FirebaseFirestore.getInstance()

        auth.signInWithEmailAndPassword(loginEmail, cleanPass)
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val uid = auth.currentUser?.uid ?: ""
                    firestore.collection("operators").document(uid)
                        .get(com.google.firebase.firestore.Source.SERVER)
                        .addOnSuccessListener { doc ->
                            if (!doc.exists()) {
                                Log.w("MainViewModel", "Operator doc missing: operators/$uid")
                                auth.signOut()
                                onResult(false, "Documento não encontrado em Firestore: operators/$uid")
                                return@addOnSuccessListener
                            }
                            val rawData = doc.data ?: emptyMap()
                            val isDocSuper = doc.getBoolean("isSuperOperator") == true
                            val authorized = doc.getBoolean("authorized") ?: isDocSuper
                            val active = doc.getBoolean("active") ?: false

                            if (!active) {
                                Log.w("MainViewModel", "Operator doc inactive for $uid data=$rawData")
                                auth.signOut()
                                onResult(false, "Conta desativada ou campo 'active' inválido. Campos encontrados: ${rawData.keys}")
                            } else if (!authorized) {
                                Log.w("MainViewModel", "Operator doc unauthorized for $uid data=$rawData")
                                auth.signOut()
                                onResult(false, "Sem autorização: 'authorized'=${rawData["authorized"]}, 'isSuperOperator'=${rawData["isSuperOperator"]}. Campos: ${rawData.keys}")
                            } else {
                                currentOperatorEmail = loginEmail
                                isSuperOperator = isDocSuper
                                isManagerMode = true
                                isOperatorMode = true
                                prefs.edit()
                                    .putBoolean("operator_logged_in", true)
                                    .putString("operator_email", loginEmail)
                                    .putBoolean("is_super_operator", isDocSuper)
                                    .apply()
                                addLog("Login efetuado como Operador: $loginEmail")
                                if (isDocSuper) fetchOperatorsList()
                                onResult(true, "Sessão iniciada com sucesso.")
                            }
                        }
                        .addOnFailureListener { e ->
                            Log.e("MainViewModel", "Firestore operator check failed for $uid", e)
                            auth.signOut()
                            onResult(false, "Falha ao validar permissões no Firestore: ${e.localizedMessage}")
                        }
                } else {
                    onResult(false, task.exception?.localizedMessage ?: "E-mail ou palavra-passe incorretos.")
                }
            }
    }

    private fun reauthenticateCurrentOperator(password: String, onResult: (Boolean, String?) -> Unit) {
        val cleanPass = password.trim()
        if (cleanPass.isBlank()) {
            onResult(false, "Introduza a palavra-passe.")
            return
        }

        val auth = FirebaseAuth.getInstance()
        val user = auth.currentUser
        val email = user?.email ?: currentOperatorEmail

        if (user != null && !user.email.isNullOrBlank()) {
            val credential = EmailAuthProvider.getCredential(user.email!!, cleanPass)
            user.reauthenticate(credential)
                .addOnSuccessListener { onResult(true, null) }
                .addOnFailureListener { e ->
                    val msg = if (e is FirebaseAuthInvalidCredentialsException) {
                        "Palavra-passe incorreta."
                    } else {
                        "Não foi possível confirmar a palavra-passe: ${e.localizedMessage ?: "tente novamente"}"
                    }
                    onResult(false, msg)
                }
        } else if (!email.isNullOrBlank()) {
            auth.signInWithEmailAndPassword(email, cleanPass)
                .addOnSuccessListener { onResult(true, null) }
                .addOnFailureListener { e ->
                    val msg = if (e is FirebaseAuthInvalidCredentialsException) {
                        "Palavra-passe incorreta."
                    } else {
                        "Não foi possível confirmar a palavra-passe: ${e.localizedMessage ?: "tente novamente"}"
                    }
                    onResult(false, msg)
                }
        } else {
            onResult(false, "Não foi possível identificar o e-mail da sessão ativa.")
        }
    }

    fun verifyPasswordAndLogout(password: String, onResult: (Boolean, String?) -> Unit) {
        reauthenticateCurrentOperator(password) { ok, err ->
            if (ok) {
                logoutOperator()
                onResult(true, null)
            } else {
                val suffix = if (err == "Palavra-passe incorreta.") " A sessão não foi terminada." else ""
                onResult(false, "${err ?: "Palavra-passe incorreta."}$suffix")
            }
        }
    }

    fun verifyPasswordAndDeactivateAllOperators(
        password: String,
        onResult: (Boolean, String?) -> Unit
    ) {
        reauthenticateCurrentOperator(password) { ok, err ->
            if (!ok) {
                onResult(false, err ?: "Palavra-passe incorreta.")
                return@reauthenticateCurrentOperator
            }
            deactivateAllOperators(onResult)
        }
    }

    fun logoutOperator() {
        com.google.firebase.auth.FirebaseAuth.getInstance().signOut()
        prefs.edit()
            .remove("operator_logged_in")
            .remove("operator_email")
            .remove("is_super_operator")
            .apply()
        currentOperatorEmail = null
        isSuperOperator = false
        isManagerMode = false
        isOperatorMode = false
        operatorsList = emptyList()
        pendingOpCleanupJob?.cancel()
        pendingOpCleanupJob = null
        addLog("Sessão de operador terminada.")
    }

    var pendingOpAutoDeleteEnabled by mutableStateOf(
        prefs.getBoolean(com.mattaatta.worker.PendingOperatorExpiryHelper.PREF_ENABLED, false)
    )
        private set

    var pendingOpAutoDeleteMinutes by mutableStateOf(
        com.mattaatta.worker.PendingOperatorExpiryHelper.clampMinutes(
            prefs.getInt(
                com.mattaatta.worker.PendingOperatorExpiryHelper.PREF_MINUTES,
                com.mattaatta.worker.PendingOperatorExpiryHelper.DEFAULT_MINUTES
            )
        )
    )
        private set

    private var pendingOpCleanupJob: kotlinx.coroutines.Job? = null

    private fun reschedulePendingOpCleanupWorker() {
        if (isSuperOperator && pendingOpAutoDeleteEnabled) {
            com.mattaatta.worker.PendingOperatorCleanupScheduler.schedule(
                getApplication(),
                pendingOpAutoDeleteMinutes
            )
        } else {
            com.mattaatta.worker.PendingOperatorCleanupScheduler.cancel(getApplication())
        }
    }

    private fun persistPendingOpAutoDeleteSettingsToCloud() {
        if (!isSuperOperator) return
        val firestore = com.google.firebase.firestore.FirebaseFirestore.getInstance()
        firestore.collection("system").document("control")
            .set(
                mapOf(
                    "pendingOpAutoDeleteEnabled" to pendingOpAutoDeleteEnabled,
                    "pendingOpAutoDeleteMinutes" to pendingOpAutoDeleteMinutes,
                    "updatedAtMs" to System.currentTimeMillis()
                ),
                com.google.firebase.firestore.SetOptions.merge()
            )
            .addOnFailureListener { e ->
                Log.e("MainViewModel", "Failed to save pending operator auto-delete settings", e)
            }
    }

    fun syncPendingOpAutoDeleteSettings() {
        if (!isSuperOperator) return
        val firestore = com.google.firebase.firestore.FirebaseFirestore.getInstance()
        firestore.collection("system").document("control").get()
            .addOnSuccessListener { doc ->
                if (!doc.exists()) return@addOnSuccessListener
                val cloudEnabled = doc.getBoolean("pendingOpAutoDeleteEnabled")
                val cloudMinutes = doc.getLong("pendingOpAutoDeleteMinutes")?.toInt()
                if (cloudEnabled != null) {
                    pendingOpAutoDeleteEnabled = cloudEnabled
                    prefs.edit().putBoolean(
                        com.mattaatta.worker.PendingOperatorExpiryHelper.PREF_ENABLED,
                        cloudEnabled
                    ).apply()
                }
                if (cloudMinutes != null) {
                    val clamped = com.mattaatta.worker.PendingOperatorExpiryHelper.clampMinutes(cloudMinutes)
                    pendingOpAutoDeleteMinutes = clamped
                    prefs.edit().putInt(
                        com.mattaatta.worker.PendingOperatorExpiryHelper.PREF_MINUTES,
                        clamped
                    ).apply()
                }
                reschedulePendingOpCleanupWorker()
                if (pendingOpAutoDeleteEnabled) {
                    cleanupExpiredPendingOperators()
                    scheduleNextInAppPendingCleanup()
                } else {
                    pendingOpCleanupJob?.cancel()
                    pendingOpCleanupJob = null
                }
            }
            .addOnFailureListener { e ->
                Log.e("MainViewModel", "Failed to sync pending operator auto-delete settings", e)
            }
    }

    fun updatePendingOpAutoDeleteEnabled(enabled: Boolean) {
        if (!isSuperOperator) return
        pendingOpAutoDeleteEnabled = enabled
        prefs.edit().putBoolean(
            com.mattaatta.worker.PendingOperatorExpiryHelper.PREF_ENABLED,
            enabled
        ).apply()
        persistPendingOpAutoDeleteSettingsToCloud()
        reschedulePendingOpCleanupWorker()
        addLog(
            if (enabled) {
                "Eliminação automática de pedidos pendentes ativada (${pendingOpAutoDeleteMinutes} min)."
            } else {
                "Eliminação automática de pedidos pendentes desativada."
            }
        )
        if (enabled) {
            cleanupExpiredPendingOperators()
            scheduleNextInAppPendingCleanup()
        } else {
            pendingOpCleanupJob?.cancel()
            pendingOpCleanupJob = null
        }
    }

    fun updatePendingOpAutoDeleteMinutes(minutes: Int) {
        if (!isSuperOperator) return
        val clamped = com.mattaatta.worker.PendingOperatorExpiryHelper.clampMinutes(minutes)
        pendingOpAutoDeleteMinutes = clamped
        prefs.edit().putInt(
            com.mattaatta.worker.PendingOperatorExpiryHelper.PREF_MINUTES,
            clamped
        ).apply()
        persistPendingOpAutoDeleteSettingsToCloud()
        reschedulePendingOpCleanupWorker()
        addLog("Tempo para eliminar pedidos pendentes atualizado para $clamped min.")
        if (pendingOpAutoDeleteEnabled) {
            cleanupExpiredPendingOperators()
            scheduleNextInAppPendingCleanup()
        }
    }

    private fun cleanupExpiredPendingOperators() {
        if (!isSuperOperator || !pendingOpAutoDeleteEnabled) return
        val expired = com.mattaatta.worker.PendingOperatorExpiryHelper.findExpired(
            operators = operatorsList,
            nowMs = System.currentTimeMillis(),
            expiryMinutes = pendingOpAutoDeleteMinutes
        )
        if (expired.isEmpty()) return

        val firestore = com.google.firebase.firestore.FirebaseFirestore.getInstance()
        val expiredIds = expired.map { it.uid }.toSet()
        operatorsList = operatorsList.filterNot { it.uid in expiredIds }

        expired.forEach { op ->
            firestore.collection("operators").document(op.uid).delete()
                .addOnSuccessListener {
                    addLog("Pedido pendente ${op.email.ifBlank { op.uid }} eliminado automaticamente (${pendingOpAutoDeleteMinutes} min).")
                }
                .addOnFailureListener { e ->
                    Log.e("MainViewModel", "Failed to auto-delete pending operator ${op.uid}", e)
                    fetchOperatorsList()
                }
        }
    }

    private fun scheduleNextInAppPendingCleanup() {
        pendingOpCleanupJob?.cancel()
        if (!isSuperOperator || !pendingOpAutoDeleteEnabled) return
        val delayMs = com.mattaatta.worker.PendingOperatorExpiryHelper.computeNextExpiryDelayMs(
            operators = operatorsList,
            nowMs = System.currentTimeMillis(),
            expiryMinutes = pendingOpAutoDeleteMinutes
        ) ?: return

        pendingOpCleanupJob = viewModelScope.launch {
            kotlinx.coroutines.delay(delayMs)
            fetchOperatorsList()
        }
    }

    fun fetchOperatorsList() {
        val firestore = com.google.firebase.firestore.FirebaseFirestore.getInstance()
        firestore.collection("operators").get()
            .addOnSuccessListener { snapshot ->
                val list = snapshot.documents.mapNotNull { doc ->
                    val uid = doc.getString("uid") ?: doc.id
                    val name = doc.getString("name") ?: ""
                    val email = doc.getString("email") ?: ""
                    val phone = doc.getString("phone") ?: ""
                    val isSuper = doc.getBoolean("isSuperOperator") ?: false
                    val authorized = doc.getBoolean("authorized") ?: false
                    val active = doc.getBoolean("active") ?: true
                    val createdAt = doc.getLong("createdAt") ?: 0L
                    OperatorUser(uid, name, email, phone, isSuper, authorized, active, createdAt)
                }
                operatorsList = list
                if (isSuperOperator && pendingOpAutoDeleteEnabled) {
                    cleanupExpiredPendingOperators()
                    scheduleNextInAppPendingCleanup()
                }
            }
            .addOnFailureListener { e ->
                Log.e("MainViewModel", "Failed to fetch operators list", e)
            }
    }

    fun authorizeOperator(opUid: String, onResult: ((Boolean, String?) -> Unit)? = null) {
        val op = operatorsList.firstOrNull { it.uid == opUid }
        val firestore = com.google.firebase.firestore.FirebaseFirestore.getInstance()
        firestore.collection("operators").document(opUid)
            .update("authorized", true, "active", true)
            .addOnSuccessListener {
                addLog("Operador ${op?.email ?: opUid} autorizado pelo Super-Operador.")
                val targetPhone = op?.phone?.trim().orEmpty()
                val normalized = OperatorPhoneValidator.normalizeMozambique(targetPhone) ?: targetPhone
                val smsFeedback = if (normalized.isNotBlank()) {
                    val identifierText = op?.email?.takeIf { it.isNotBlank() } ?: opUid
                    val greetingName = op?.name?.takeIf { it.isNotBlank() } ?: "Operador"
                    val smsText = "Mattaatta: Ola $greetingName, o seu pedido de operador foi AUTORIZADO. Email/ID: $identifierText. Utilize a palavra-passe definida no registo para entrar."
                    val sent = sendSmsReal(normalized, smsText)
                    if (sent) {
                        "Operador autorizado e SMS enviado para $normalized."
                    } else {
                        "Operador autorizado, mas não foi possível enviar o SMS para $normalized (verifique a permissão SEND_SMS)."
                    }
                } else {
                    "Operador autorizado (sem número de telefone registado para envio de SMS)."
                }
                addLog(smsFeedback)
                fetchOperatorsList()
                onResult?.invoke(true, smsFeedback)
            }
            .addOnFailureListener { e ->
                val msg = "Erro ao autorizar operador: ${e.localizedMessage ?: "falha na rede"}"
                addLog(msg)
                onResult?.invoke(false, msg)
            }
    }

    fun deactivateOperator(opUid: String) {
        val firestore = com.google.firebase.firestore.FirebaseFirestore.getInstance()
        firestore.collection("operators").document(opUid)
            .update("active", false)
            .addOnSuccessListener {
                addLog("Operador $opUid desativado pelo Super-Operador.")
                fetchOperatorsList()
            }
    }

    fun deactivateAllOperators(onResult: ((Boolean, String?) -> Unit)? = null) {
        val toDeactivate = operatorsList.filter { !it.isSuperOperator && it.active }
        if (toDeactivate.isEmpty()) {
            onResult?.invoke(true, "Não existem operadores comuns ativos para desativar.")
            return
        }
        val firestore = com.google.firebase.firestore.FirebaseFirestore.getInstance()
        val batch = firestore.batch()
        toDeactivate.forEach { op ->
            batch.update(firestore.collection("operators").document(op.uid), "active", false)
        }
        batch.commit()
            .addOnSuccessListener {
                val msg = "${toDeactivate.size} operador(es) desativado(s) pelo Super-Operador."
                addLog(msg)
                fetchOperatorsList()
                onResult?.invoke(true, msg)
            }
            .addOnFailureListener { e ->
                val msg = "Erro ao desativar operadores: ${e.localizedMessage ?: "falha na rede"}"
                addLog(msg)
                onResult?.invoke(false, msg)
            }
    }

    fun deleteOperator(opUid: String) {
        val firestore = com.google.firebase.firestore.FirebaseFirestore.getInstance()
        firestore.collection("operators").document(opUid).delete()
            .addOnSuccessListener {
                addLog("Operador $opUid removido pelo Super-Operador.")
                fetchOperatorsList()
            }
    }

    fun deleteGlobalClient(opUid: String, clientId: Int) {
        val firestore = com.google.firebase.firestore.FirebaseFirestore.getInstance()
        firestore.collection("operators").document(opUid).collection("clients").document(clientId.toString()).delete()
            .addOnSuccessListener {
                addLog("Cliente $clientId (Operador $opUid) removido globalmente pelo Super-Operador.")
                deleteClient(clientId)
            }
    }

    fun fetchClientsForOperator(
        opUid: String,
        onResult: (List<Client>, String?) -> Unit
    ) {
        if (!isSuperOperator) {
            onResult(emptyList(), "Acesso reservado ao Super-Operador.")
            return
        }
        val firestore = com.google.firebase.firestore.FirebaseFirestore.getInstance()
        firestore.collection("operators").document(opUid).collection("clients").get()
            .addOnSuccessListener { snapshot ->
                val list = snapshot.documents
                    .mapNotNull { doc -> com.mattaatta.repository.ClientRepository.fromDocument(doc) }
                    .sortedBy { it.name.lowercase(java.util.Locale.getDefault()) }
                onResult(list, null)
            }
            .addOnFailureListener { e ->
                Log.e("MainViewModel", "Failed to fetch clients for operator $opUid", e)
                onResult(emptyList(), e.localizedMessage ?: "Erro ao carregar clientes do operador.")
            }
    }

    private fun saveDraftsToPrefs() {
        try {
            val json = gson.toJson(messageDrafts)
            prefs.edit().putString("saved_drafts", json).apply()
        } catch (e: Exception) {
            Log.e("MainViewModel", "Failed to save drafts to prefs", e)
        }
    }

    private fun loadDraftsFromPrefs(): List<MessageDraft> {
        val json = prefs.getString("saved_drafts", null) ?: return emptyList()
        val type = object : TypeToken<List<MessageDraft>>() {}.type
        return try { gson.fromJson(json, type) ?: emptyList() } catch (e: Exception) { emptyList() }
    }

    private fun saveScheduledToPrefs() {
        try {
            val json = gson.toJson(scheduledMessages)
            prefs.edit().putString("saved_scheduled", json).apply()
        } catch (e: Exception) {
            Log.e("MainViewModel", "Failed to save scheduled to prefs", e)
        }
    }

    private fun loadScheduledFromPrefs(): List<ScheduledMessage> {
        val json = prefs.getString("saved_scheduled", null) ?: return emptyList()
        val type = object : TypeToken<List<ScheduledMessage>>() {}.type
        return try { gson.fromJson(json, type) ?: emptyList() } catch (e: Exception) { emptyList() }
    }

    var players by mutableStateOf<List<com.mattaatta.model.Player>>(loadPlayersFromPrefs())
        private set

    private fun savePlayersToPrefs() {
        try {
            prefs.edit().putString("saved_players_json", gson.toJson(players)).apply()
        } catch (e: Exception) {
            Log.e("MainViewModel", "Failed to save players to prefs", e)
        }
    }

    private fun loadPlayersFromPrefs(): List<com.mattaatta.model.Player> {
        val json = prefs.getString("saved_players_json", null) ?: return emptyList()
        val type = object : TypeToken<List<com.mattaatta.model.Player>>() {}.type
        return try {
            val raw: List<com.mattaatta.model.Player> = gson.fromJson(json, type) ?: emptyList()
            // Gson pode injetar null em campos novos (como `gender`) de registos antigos
            raw.map { p ->
                val safeId: String = (p.id as String?).orEmpty().ifBlank { UUID.randomUUID().toString() }
                val safeName: String = (p.name as String?).orEmpty()
                val safePhone: String = (p.phone as String?).orEmpty()
                val safePhone2: String = (p.phone2 as String?).orEmpty()
                val safeGender: String = (p.gender as String?).orEmpty()
                p.copy(id = safeId, name = safeName, phone = safePhone, gender = safeGender, phone2 = safePhone2)
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    fun getPlayerById(playerId: String?): com.mattaatta.model.Player? {
        if (playerId.isNullOrBlank()) return null
        return players.firstOrNull { it.id == playerId }
    }

    fun addPlayer(name: String, phone: String, gender: String, phone2: String = ""): Boolean {
        val cleanName = name.trim()
        if (cleanName.isBlank() || !com.mattaatta.model.GenderValues.isValid(gender)) return false
        val newPlayer = com.mattaatta.model.Player(
            id = UUID.randomUUID().toString(),
            name = cleanName,
            phone = phone.trim(),
            gender = gender,
            phone2 = phone2.trim()
        )
        players = players + newPlayer
        savePlayersToPrefs()
        addLog("Jogador adicionado: $cleanName (${com.mattaatta.model.GenderValues.label(gender)})")
        return true
    }

    fun updatePlayer(playerId: String, name: String, phone: String, gender: String, phone2: String = ""): Boolean {
        val cleanName = name.trim()
        if (cleanName.isBlank() || !com.mattaatta.model.GenderValues.isValid(gender)) return false
        players = players.map {
            if (it.id == playerId) it.copy(name = cleanName, phone = phone.trim(), gender = gender, phone2 = phone2.trim()) else it
        }
        savePlayersToPrefs()
        // Desassocia automaticamente clientes cujo género deixou de ser compatível
        clients.filter { it.playerId == playerId && !com.mattaatta.model.PlayerAssignmentHelper.isGenderCompatible(it.gender, gender) }
            .forEach { client ->
                updateClient(client.copy(playerId = null))
                addLog("Jogador $cleanName desassociado de ${client.name} por incompatibilidade de género.")
            }
        addLog("Jogador atualizado: $cleanName")
        return true
    }

    fun deletePlayer(playerId: String): Boolean {
        val removed = players.firstOrNull { it.id == playerId } ?: return false
        val linkedClients = clients.filter { it.playerId == playerId }
        if (linkedClients.isNotEmpty()) {
            addLog("Eliminação bloqueada: o jogador ${removed.name} está associado a ${linkedClients.size} cliente(s).")
            return false
        }
        players = players.filterNot { it.id == playerId }
        savePlayersToPrefs()
        addLog("Jogador removido: ${removed.name}")
        return true
    }

    fun findPlayerConflict(targetClient: Client, playerId: String): Pair<Client, String>? {
        return com.mattaatta.model.PlayerAssignmentHelper.findScheduleConflict(
            targetClient = targetClient,
            playerId = playerId,
            allClients = clients,
            institutionCourses = institutionCourses,
            disciplineSchedules = disciplineSchedules
        )
    }

    fun assignPlayerToClient(
        clientId: Int,
        playerId: String?,
        onResult: ((Boolean, String?) -> Unit)? = null
    ) {
        val client = clients.firstOrNull { it.id == clientId } ?: run {
            onResult?.invoke(false, "Cliente não encontrado.")
            return
        }
        if (playerId == null) {
            updateClient(client.copy(playerId = null))
            addLog("Jogador desassociado do cliente ${client.name}.")
            onResult?.invoke(true, "Jogador removido do cliente.")
            return
        }
        val player = getPlayerById(playerId) ?: run {
            onResult?.invoke(false, "Jogador não encontrado.")
            return
        }
        if (!com.mattaatta.model.PlayerAssignmentHelper.isGenderCompatible(client.gender, player.gender)) {
            val msg = if (!com.mattaatta.model.GenderValues.isValid(client.gender) || !com.mattaatta.model.GenderValues.isValid(player.gender)) {
                "Defina o género do cliente e do jogador antes de associar."
            } else {
                "Incompatibilidade de género: apenas jogadores do mesmo género podem tutelar este cliente."
            }
            addLog(msg)
            onResult?.invoke(false, msg)
            return
        }
        val conflict = findPlayerConflict(client, playerId)
        if (conflict != null) {
            val (otherClient, schedule) = conflict
            val msg = "Conflito de horário: ${player.name} já tutela ${otherClient.name} em $schedule."
            addLog(msg)
            onResult?.invoke(false, msg)
            return
        }
        updateClient(client.copy(playerId = playerId))
        addLog("Jogador ${player.name} atribuído a ${client.name}.")
        onResult?.invoke(true, "Jogador ${player.name} atribuído a ${client.name}.")
    }

    var favoriteRoutes by mutableStateOf<Set<Route>>(setOf(Route.SIM))
        private set

    var lastEncryptEnabled by mutableStateOf(prefs.getBoolean("last_encrypt_enabled", false))
        private set

    fun updateLastEncryptEnabled(enabled: Boolean) {
        lastEncryptEnabled = enabled
        prefs.edit().putBoolean("last_encrypt_enabled", enabled).apply()
    }

    var lastRouteStates by mutableStateOf<Map<Route, com.mattaatta.model.RouteSelectionState>>(loadLastRouteStates())
        private set

    private fun loadLastRouteStates(): Map<Route, com.mattaatta.model.RouteSelectionState> {
        val defaultMap = mapOf(
            Route.SIM to if (prefs.getBoolean("last_encrypt_enabled", false)) {
                com.mattaatta.model.RouteSelectionState.ENCRYPTED
            } else {
                com.mattaatta.model.RouteSelectionState.PLAIN
            },
            Route.APP_DIRETO to com.mattaatta.model.RouteSelectionState.NONE,
            Route.TWILIO to com.mattaatta.model.RouteSelectionState.NONE
        )
        val json = prefs.getString("last_route_states_json", null) ?: return defaultMap
        return try {
            val raw = gson.fromJson<Map<String, String>>(
                json,
                object : TypeToken<Map<String, String>>() {}.type
            ) ?: return defaultMap
            buildMap {
                listOf(Route.SIM, Route.APP_DIRETO, Route.TWILIO).forEach { r ->
                    val st = raw[r.name]?.let {
                        try { com.mattaatta.model.RouteSelectionState.valueOf(it) } catch (_: Exception) { null }
                    } ?: com.mattaatta.model.RouteSelectionState.NONE
                    put(r, st)
                }
            }.ifEmpty { defaultMap }
        } catch (_: Exception) {
            defaultMap
        }
    }

    fun updateLastRouteStates(states: Map<Route, com.mattaatta.model.RouteSelectionState>) {
        val cleaned = buildMap {
            listOf(Route.SIM, Route.APP_DIRETO, Route.TWILIO).forEach { r ->
                put(r, states[r] ?: com.mattaatta.model.RouteSelectionState.NONE)
            }
        }
        lastRouteStates = cleaned
        val raw = cleaned.mapKeys { it.key.name }.mapValues { it.value.name }
        prefs.edit().putString("last_route_states_json", gson.toJson(raw)).apply()
        val anyEncrypted = cleaned.values.any { it == com.mattaatta.model.RouteSelectionState.ENCRYPTED }
        updateLastEncryptEnabled(anyEncrypted)
    }

    private fun loadFavoriteRoutesFromPrefs() {
        try {
            val json = prefs.getString("favorite_routes_json", null)
            if (json != null) {
                val type = object : TypeToken<List<Route>>() {}.type
                val list = gson.fromJson<List<Route>>(json, type)
                if (!list.isNullOrEmpty()) {
                    favoriteRoutes = list.toSet()
                }
            }
        } catch (e: Exception) {
            Log.e("MainViewModel", "Failed to load favorite routes", e)
        }
    }

    fun updateFavoriteRoutes(routes: Set<Route>) {
        if (routes.isNotEmpty()) {
            favoriteRoutes = routes
            try {
                val json = gson.toJson(routes.toList())
                prefs.edit().putString("favorite_routes_json", json).apply()
            } catch (e: Exception) {
                Log.e("MainViewModel", "Failed to save favorite routes", e)
            }
        }
    }

    var availableSims by mutableStateOf<List<SimInfo>>(emptyList())
        private set

    var selectedSimSubscriptionId by mutableStateOf(-1)
        private set

    fun updateSelectedSimSubscriptionId(subId: Int) {
        selectedSimSubscriptionId = subId
        addLog("SIM de envio atualizado para Subscription ID: $subId")
    }

    fun refreshSims() {
        val context = getApplication<Application>()
        availableSims = getAvailableSims(context)
    }

    var clientReadAppRoute by mutableStateOf(prefs.getBoolean("client_read_app_route", true))
        private set

    var clientKeepScreenOn by mutableStateOf(prefs.getBoolean("client_keep_screen_on", false))
        private set

    var clientPinAppForeground by mutableStateOf(prefs.getBoolean("client_pin_app_foreground", false))
        private set

    fun updateClientKeepScreenOn(enabled: Boolean) {
        clientKeepScreenOn = enabled
        prefs.edit().putBoolean("client_keep_screen_on", enabled).apply()
    }

    fun updateClientPinAppForeground(enabled: Boolean) {
        clientPinAppForeground = enabled
        prefs.edit().putBoolean("client_pin_app_foreground", enabled).apply()
        if (!enabled) {
            updateClientKeepScreenOn(false)
        }
    }

    var clientReadEncryptedRoute by mutableStateOf(prefs.getBoolean("client_read_encrypted_route", true))
        private set

    var clientReadSmsRoute by mutableStateOf(
        prefs.getBoolean(com.mattaatta.tts.TtsPrefs.KEY_READ_SMS_ROUTE, false)
    )
        private set

    var clientReadRepetitions by mutableStateOf(prefs.getInt("client_read_repetitions", 1))
        private set

    var clientWordRepetitions by mutableStateOf(
        prefs.getInt(
            com.mattaatta.tts.TtsPrefs.KEY_WORD_REPETITIONS,
            com.mattaatta.tts.TtsPrefs.DEFAULT_WORD_REPS
        ).coerceIn(com.mattaatta.tts.TtsPrefs.MIN_WORD_REPS, com.mattaatta.tts.TtsPrefs.MAX_WORD_REPS)
    )
        private set

    var clientSpeechRate by mutableStateOf(
        prefs.getFloat(
            com.mattaatta.tts.TtsPrefs.KEY_SPEECH_RATE,
            com.mattaatta.tts.TtsPrefs.DEFAULT_SPEECH_RATE
        ).coerceIn(com.mattaatta.tts.TtsPrefs.MIN_SPEECH_RATE, com.mattaatta.tts.TtsPrefs.MAX_SPEECH_RATE)
    )
        private set

    fun updateClientReadAppRoute(enabled: Boolean) {
        clientReadAppRoute = enabled
        prefs.edit().putBoolean("client_read_app_route", enabled).apply()
    }

    fun updateClientReadEncryptedRoute(enabled: Boolean) {
        clientReadEncryptedRoute = enabled
        prefs.edit().putBoolean("client_read_encrypted_route", enabled).apply()
    }

    fun updateClientReadSmsRoute(enabled: Boolean) {
        clientReadSmsRoute = enabled
        prefs.edit().putBoolean(com.mattaatta.tts.TtsPrefs.KEY_READ_SMS_ROUTE, enabled).apply()
    }

    fun updateClientReadRepetitions(count: Int) {
        clientReadRepetitions = if (count < 1) 1 else if (count > 10) 10 else count
        prefs.edit().putInt("client_read_repetitions", clientReadRepetitions).apply()
    }

    fun updateClientWordRepetitions(count: Int) {
        clientWordRepetitions = count.coerceIn(
            com.mattaatta.tts.TtsPrefs.MIN_WORD_REPS,
            com.mattaatta.tts.TtsPrefs.MAX_WORD_REPS
        )
        prefs.edit().putInt(com.mattaatta.tts.TtsPrefs.KEY_WORD_REPETITIONS, clientWordRepetitions).apply()
    }

    var clientReadIntervalMinutes by mutableStateOf(
        prefs.getInt(
            com.mattaatta.tts.TtsPrefs.KEY_READ_INTERVAL_MINUTES,
            com.mattaatta.tts.TtsPrefs.DEFAULT_READ_INTERVAL_MINUTES
        ).coerceIn(
            com.mattaatta.tts.TtsPrefs.MIN_READ_INTERVAL_MINUTES,
            com.mattaatta.tts.TtsPrefs.MAX_READ_INTERVAL_MINUTES
        )
    )
        private set

    var clientPairPauseEnabled by mutableStateOf(
        prefs.getBoolean(
            com.mattaatta.tts.TtsPrefs.KEY_PAIR_PAUSE_ENABLED,
            com.mattaatta.tts.TtsPrefs.DEFAULT_PAIR_PAUSE_ENABLED
        )
    )
        private set

    var clientPairPauseSeconds by mutableStateOf(
        prefs.getInt(
            com.mattaatta.tts.TtsPrefs.KEY_PAIR_PAUSE_SECONDS,
            com.mattaatta.tts.TtsPrefs.DEFAULT_PAIR_PAUSE_SECONDS
        ).coerceIn(
            com.mattaatta.tts.TtsPrefs.MIN_PAIR_PAUSE_SECONDS,
            com.mattaatta.tts.TtsPrefs.MAX_PAIR_PAUSE_SECONDS
        )
    )
        private set

    var clientPronounceBAsBebe by mutableStateOf(
        prefs.getBoolean(com.mattaatta.tts.TtsPrefs.KEY_PRONOUNCE_B_BEBE, false)
    )
        private set

    var clientPronounceDAsDedo by mutableStateOf(
        prefs.getBoolean(com.mattaatta.tts.TtsPrefs.KEY_PRONOUNCE_D_DEDO, false)
    )
        private set

    fun updateClientPronounceBAsBebe(enabled: Boolean) {
        clientPronounceBAsBebe = enabled
        prefs.edit().putBoolean(com.mattaatta.tts.TtsPrefs.KEY_PRONOUNCE_B_BEBE, enabled).apply()
        if (enabled && !com.mattaatta.tts.InstantVoiceCache.fileFor(getApplication(), com.mattaatta.tts.InstantVoiceCache.LETTER_B_BEBE).exists()) {
            com.mattaatta.tts.InstantVoiceCache.prepareCache(getApplication(), forceRegenerate = false)
        }
    }

    fun updateClientPronounceDAsDedo(enabled: Boolean) {
        clientPronounceDAsDedo = enabled
        prefs.edit().putBoolean(com.mattaatta.tts.TtsPrefs.KEY_PRONOUNCE_D_DEDO, enabled).apply()
        if (enabled && !com.mattaatta.tts.InstantVoiceCache.fileFor(getApplication(), com.mattaatta.tts.InstantVoiceCache.LETTER_D_DEDO).exists()) {
            com.mattaatta.tts.InstantVoiceCache.prepareCache(getApplication(), forceRegenerate = false)
        }
    }

    var appMsgAutoDeleteEnabled by mutableStateOf(prefs.getBoolean("app_msg_auto_delete_enabled", false))
        private set

    var clientSmsAutoDeleteEnabled by mutableStateOf(
        com.mattaatta.tts.TtsPrefs.getSmsAutoDeleteEnabled(application)
    )
        private set

    var clientSmsAutoDeleteMinutes by mutableStateOf(
        com.mattaatta.tts.TtsPrefs.getSmsAutoDeleteMinutes(application)
    )
        private set

    fun updateClientSmsAutoDeleteEnabled(enabled: Boolean) {
        clientSmsAutoDeleteEnabled = enabled
        prefs.edit().putBoolean(com.mattaatta.tts.TtsPrefs.KEY_SMS_AUTO_DELETE_ENABLED, enabled).apply()
    }

    fun updateClientSmsAutoDeleteMinutes(minutes: Int) {
        clientSmsAutoDeleteMinutes = minutes.coerceIn(
            com.mattaatta.tts.AutoDeleteHelper.MIN_MINUTES,
            com.mattaatta.tts.AutoDeleteHelper.MAX_MINUTES
        )
        prefs.edit().putInt(com.mattaatta.tts.TtsPrefs.KEY_SMS_AUTO_DELETE_MINUTES, clientSmsAutoDeleteMinutes).apply()
    }

    var appMsgAutoDeleteMinutes by mutableStateOf(
        prefs.getInt("app_msg_auto_delete_minutes", 30)
            .coerceIn(com.mattaatta.tts.AutoDeleteHelper.MIN_MINUTES, com.mattaatta.tts.AutoDeleteHelper.MAX_MINUTES)
    )
        private set

    fun updateClientReadIntervalMinutes(minutes: Int) {
        clientReadIntervalMinutes = minutes.coerceIn(
            com.mattaatta.tts.TtsPrefs.MIN_READ_INTERVAL_MINUTES,
            com.mattaatta.tts.TtsPrefs.MAX_READ_INTERVAL_MINUTES
        )
        prefs.edit().putInt(com.mattaatta.tts.TtsPrefs.KEY_READ_INTERVAL_MINUTES, clientReadIntervalMinutes).apply()
    }

    fun updateClientPairPauseEnabled(enabled: Boolean) {
        clientPairPauseEnabled = enabled
        prefs.edit().putBoolean(com.mattaatta.tts.TtsPrefs.KEY_PAIR_PAUSE_ENABLED, enabled).apply()
    }

    fun updateClientPairPauseSeconds(seconds: Int) {
        clientPairPauseSeconds = com.mattaatta.tts.TtsTimingHelper.clampPairPauseSeconds(seconds)
        prefs.edit().putInt(com.mattaatta.tts.TtsPrefs.KEY_PAIR_PAUSE_SECONDS, clientPairPauseSeconds).apply()
    }

    fun updateAppMsgAutoDeleteEnabled(enabled: Boolean) {
        appMsgAutoDeleteEnabled = enabled
        prefs.edit().putBoolean("app_msg_auto_delete_enabled", enabled).apply()
    }

    fun updateAppMsgAutoDeleteMinutes(minutes: Int) {
        appMsgAutoDeleteMinutes = minutes.coerceIn(
            com.mattaatta.tts.AutoDeleteHelper.MIN_MINUTES,
            com.mattaatta.tts.AutoDeleteHelper.MAX_MINUTES
        )
        prefs.edit().putInt("app_msg_auto_delete_minutes", appMsgAutoDeleteMinutes).apply()
    }

    private fun loadAutoDeleteMap(): MutableMap<String, Long> {
        val json = prefs.getString("app_msg_auto_delete_map_json", null) ?: return mutableMapOf()
        return try {
            val type = object : TypeToken<Map<String, Long>>() {}.type
            (gson.fromJson<Map<String, Long>>(json, type) ?: emptyMap()).toMutableMap()
        } catch (_: Exception) {
            mutableMapOf()
        }
    }

    private fun saveAutoDeleteExpiry(msgId: String, expiryMs: Long) {
        val map = loadAutoDeleteMap()
        if (!map.containsKey(msgId)) {
            map[msgId] = expiryMs
            prefs.edit().putString("app_msg_auto_delete_map_json", gson.toJson(map)).apply()
        }
    }

    private fun resolveClientExpiryMs(msgId: String, autoDeleteMinutes: Int, remoteAutoDeleteAtMs: Long): Long {
        val map = loadAutoDeleteMap()
        map[msgId]?.let { return it }
        val expiry = if (autoDeleteMinutes > 0) {
            com.mattaatta.tts.AutoDeleteHelper.computeExpiryMs(System.currentTimeMillis(), autoDeleteMinutes)
        } else {
            remoteAutoDeleteAtMs
        }
        if (expiry > 0L) {
            map[msgId] = expiry
            prefs.edit().putString("app_msg_auto_delete_map_json", gson.toJson(map)).apply()
        }
        return expiry
    }

    private fun startAutoDeleteTicker() {
        viewModelScope.launch(Dispatchers.IO) {
            while (true) {
                kotlinx.coroutines.delay(15_000L)
                val now = System.currentTimeMillis()
                val map = loadAutoDeleteMap()
                val expiredIds = map.filterValues { com.mattaatta.tts.AutoDeleteHelper.isExpired(it, now) }.keys.toList()
                if (expiredIds.isNotEmpty()) {
                    expiredIds.forEach { map.remove(it) }
                    prefs.edit().putString("app_msg_auto_delete_map_json", gson.toJson(map)).apply()
                    withContext(Dispatchers.Main) {
                        expiredIds.forEach { msgId ->
                            com.mattaatta.tts.TtsSpeaker.cancelIfMessageDeleted(getApplication(), msgId)
                            if (isOperatorMode) {
                                deleteMessage(msgId)
                            }
                        }
                        clientInboxMessages = clientInboxMessages.filterNot { it.id in expiredIds }
                    }
                }
                val expiredSmsIds = com.mattaatta.tts.ClientSmsInboxStore.purgeExpired(
                    context = getApplication(),
                    autoDeleteEnabled = clientSmsAutoDeleteEnabled,
                    autoDeleteMinutes = clientSmsAutoDeleteMinutes,
                    nowMs = now
                )
                if (expiredSmsIds.isNotEmpty()) {
                    withContext(Dispatchers.Main) {
                        clientSmsInboxMessages = com.mattaatta.tts.ClientSmsInboxStore.load(getApplication())
                    }
                }
            }
        }
    }

    fun updateClientSpeechRate(rate: Float) {
        clientSpeechRate = rate.coerceIn(
            com.mattaatta.tts.TtsPrefs.MIN_SPEECH_RATE,
            com.mattaatta.tts.TtsPrefs.MAX_SPEECH_RATE
        )
        prefs.edit().putFloat(com.mattaatta.tts.TtsPrefs.KEY_SPEECH_RATE, clientSpeechRate).apply()
    }

    fun shouldReadMessage(route: Route): Boolean {
        if (!headsetConnected) return false
        return when (route) {
            Route.APP_DIRETO -> clientReadAppRoute
            Route.DIRECT_ENCRYPTED -> clientReadEncryptedRoute
            Route.SIM, Route.TWILIO -> clientReadSmsRoute
            else -> false
        }
    }

    fun decryptMessageText(msgText: String, keyOverride: String? = null): String {
        if (msgText.startsWith("e2e.v1.")) {
            val k = keyOverride ?: clientLink?.key
            if (k.isNullOrBlank()) return "[Chave E2EE indisponível]"
            return E2eeCrypto.decrypt(msgText, k) ?: "[Erro ao decifrar mensagem]"
        }
        return if (msgText.startsWith("[ENCRYPTED_AES_GCM:") && msgText.endsWith("]")) {
            try {
                val base64Str = msgText.substring(19, msgText.length - 1)
                val decodedBytes = android.util.Base64.decode(base64Str, android.util.Base64.NO_WRAP)
                val decryptedBytes = KeyStoreBridge.unwrap(decodedBytes)
                if (decryptedBytes != null) {
                    String(decryptedBytes, 0, decryptedBytes.size, java.nio.charset.StandardCharsets.UTF_8)
                } else {
                    "[Erro ao decifrar mensagem]"
                }
            } catch (e: Exception) {
                Log.e("MainViewModel", "Failed to decrypt message", e)
                "[Erro de cifra]"
            }
        } else {
            msgText
        }
    }

    var lockErrorMessage by mutableStateOf<String?>(null)
        private set

    fun setLockError(msg: String) {
        lockErrorMessage = msg
    }

    fun clearLockError() {
        lockErrorMessage = null
    }

    @SuppressLint("MissingPermission")
    private fun getAvailableSims(context: Context): List<SimInfo> {
        val list = mutableListOf<SimInfo>()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP_MR1) {
                val subManager = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as? SubscriptionManager
                val subs = subManager?.activeSubscriptionInfoList
                if (!subs.isNullOrEmpty()) {
                    for (sub in subs) {
                        list.add(
                            SimInfo(
                                subscriptionId = sub.subscriptionId,
                                displayName = sub.displayName?.toString() ?: "SIM ${sub.simSlotIndex + 1}",
                                carrierName = sub.carrierName?.toString() ?: "",
                                slotIndex = sub.simSlotIndex
                            )
                        )
                    }
                }
            }
        } catch (e: Exception) {
            Log.e("MainViewModel", "Failed to get SIM list", e)
        }

        val existingSlots = list.map { it.slotIndex }.toSet()
        if (!existingSlots.contains(0)) {
            list.add(0, SimInfo(subscriptionId = 0, displayName = "SIM 1", carrierName = "Slot 1", slotIndex = 0))
        }
        if (!existingSlots.contains(1)) {
            list.add(SimInfo(subscriptionId = 1, displayName = "SIM 2", carrierName = "Slot 2", slotIndex = 1))
        }

        if (list.isEmpty()) {
            list.add(SimInfo(-1, "SIM Padrão do Sistema", "", 0))
        } else if (selectedSimSubscriptionId == -1 && list.isNotEmpty()) {
            selectedSimSubscriptionId = list.first().subscriptionId
        }
        return list
    }

    var isLocked by mutableStateOf(true)
        private set

    var isManagerMode by mutableStateOf(prefs.getBoolean("operator_logged_in", false))
        private set

    var currentScreen by mutableStateOf(Screen.CLIENTS)
        private set

    var selectedClientId by mutableStateOf<Int?>(
        prefs.getInt("linked_client_id", -1).takeIf { it != -1 }
    )
        private set

    var clients by mutableStateOf<List<Client>>(emptyList())
        private set

    var messages by mutableStateOf<List<Message>>(emptyList())
        private set

    var scheduledMessages by mutableStateOf<List<ScheduledMessage>>(emptyList())
        private set

    var operatorEmail by mutableStateOf("operador@mattaatta.com")
        private set

    var operatorPassword by mutableStateOf("senha123")
        private set

    var maskFinancialInfo by mutableStateOf(false)
        private set

    fun toggleMaskFinancialInfo() {
        maskFinancialInfo = !maskFinancialInfo
        addLog("Ocultação de informação financeira alterada para: $maskFinancialInfo")
    }

    var darkThemeEnabled by mutableStateOf(
        prefs.getBoolean("dark_theme_enabled", true)
    )
        private set

    fun updateDarkThemeEnabled(enabled: Boolean) {
        darkThemeEnabled = enabled
        prefs.edit().putBoolean("dark_theme_enabled", enabled).apply()
    }

    private fun reportYearsPrefKey(metric: String): String = when (metric) {
        "PAID" -> "report_visible_years_paid"
        "OUTSTANDING" -> "report_visible_years_outstanding"
        else -> "report_visible_years_due"
    }

    private fun loadSavedYears(metric: String): Set<Int> {
        val raw = prefs.getStringSet(reportYearsPrefKey(metric), emptySet()).orEmpty()
        return raw.mapNotNull { it.toIntOrNull() }.toSet()
    }

    var selectedReportYearsDue by mutableStateOf<Set<Int>>(loadSavedYears("DUE"))
        private set

    var selectedReportYearsPaid by mutableStateOf<Set<Int>>(loadSavedYears("PAID"))
        private set

    var selectedReportYearsOutstanding by mutableStateOf<Set<Int>>(loadSavedYears("OUTSTANDING"))
        private set

    fun getSelectedReportYears(metric: String): Set<Int> = when (metric) {
        "PAID" -> selectedReportYearsPaid
        "OUTSTANDING" -> selectedReportYearsOutstanding
        else -> selectedReportYearsDue
    }

    private fun saveSelectedReportYears(metric: String, years: Set<Int>) {
        when (metric) {
            "PAID" -> selectedReportYearsPaid = years
            "OUTSTANDING" -> selectedReportYearsOutstanding = years
            else -> selectedReportYearsDue = years
        }
        if (years.isEmpty()) {
            prefs.edit().remove(reportYearsPrefKey(metric)).apply()
        } else {
            prefs.edit().putStringSet(reportYearsPrefKey(metric), years.map { it.toString() }.toSet()).apply()
        }
    }

    fun toggleSelectedReportYear(
        metric: String,
        year: Int,
        availableYears: Set<Int>,
        defaultYear: Int?
    ) {
        val currentEffective = com.mattaatta.model.FinancialYearHelper.effectiveSelectedYears(
            savedYears = getSelectedReportYears(metric),
            availableYears = availableYears,
            defaultYear = defaultYear
        )
        val next = if (year in currentEffective) {
            currentEffective - year
        } else {
            currentEffective + year
        }
        saveSelectedReportYears(metric, next)
    }

    fun toggleSelectAllReportYears(metric: String, availableYears: Set<Int>) {
        val current = getSelectedReportYears(metric).intersect(availableYears)
        val allSelected = availableYears.isNotEmpty() && current.size == availableYears.size
        saveSelectedReportYears(metric, if (allSelected) emptySet() else availableYears)
    }

    var hideFinancialInfoInClientApp by mutableStateOf(
        prefs.getBoolean("hide_financial_in_client_app", false)
    )
        private set

    fun updateHideFinancialInfoInClientApp(hidden: Boolean) {
        hideFinancialInfoInClientApp = hidden
        prefs.edit().putBoolean("hide_financial_in_client_app", hidden).apply()
        addLog(
            if (hidden) "Informação financeira ocultada no app do cliente."
            else "Informação financeira visível no app do cliente."
        )
        val firestore = FirebaseFirestore.getInstance()
        clients.forEach { client ->
            val channel = client.link?.channel
            if (!channel.isNullOrBlank()) {
                firestore.collection("channels").document(channel)
                    .update("clientProfile", buildChannelProfileMap(client))
                    .addOnFailureListener { e ->
                        Log.w("MainViewModel", "Failed syncing hideFinancialInfo to $channel", e)
                    }
            }
        }
    }

    fun generateClientQrBitmap(clientId: Int): android.graphics.Bitmap? {
        val client = clients.find { it.id == clientId }
        val opEmail = currentOperatorEmail ?: superOperatorEmail
        val content = "mattaatta://link?op=$opEmail&clientId=$clientId&clientName=${client?.name ?: "Cliente"}"
        return try {
            val writer = com.google.zxing.qrcode.QRCodeWriter()
            val width = 512
            val height = 512
            val bitMatrix = writer.encode(content, com.google.zxing.BarcodeFormat.QR_CODE, width, height)
            val bmp = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.RGB_565)
            for (x in 0..width - 1) {
                for (y in 0..height - 1) {
                    bmp.setPixel(x, y, if (bitMatrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
                }
            }
            bmp
        } catch (e: Exception) {
            null
        }
    }

    var firebaseUrl by mutableStateOf(prefs.getString("firebase_url", "https://mattaatta-app-default-rtdb.europe-west1.firebasedatabase.app") ?: "https://mattaatta-app-default-rtdb.europe-west1.firebasedatabase.app")
        private set

    var firebaseApiKey by mutableStateOf(prefs.getString("firebase_api_key", "AIzaSyCKdqRLxkVfAH2w2jLupXGJHflGWgIb3Og") ?: "AIzaSyCKdqRLxkVfAH2w2jLupXGJHflGWgIb3Og")
        private set

    var firebaseProjectId by mutableStateOf(prefs.getString("firebase_project_id", "mattaatta-app") ?: "mattaatta-app")
        private set

    var smsGatewayConfig by mutableStateOf(
        com.mattaatta.gateway.SmsGatewayManager.load(getApplication())
    )
        private set

    var twilioConfigured by mutableStateOf(
        smsGatewayConfig.isActiveConfigured()
    )
        private set

    fun updateTwilioConfigured(configured: Boolean) {
        twilioConfigured = configured
    }

    fun updateSmsGatewayConfig(config: com.mattaatta.gateway.SmsGatewayConfig) {
        smsGatewayConfig = config
        twilioConfigured = config.isActiveConfigured()
        com.mattaatta.gateway.SmsGatewayManager.save(getApplication(), config)
        addLog("Configuração de Gateway SMS guardada (ativo: ${config.activeProvider.label}).")
    }

    fun selectActiveSmsGateway(provider: com.mattaatta.gateway.SmsGatewayProvider) {
        val updated = smsGatewayConfig.copy(activeProvider = provider)
        updateSmsGatewayConfig(updated)
    }

    fun generateOperatorQrBitmap(): android.graphics.Bitmap? {
        val content = currentOperatorEmail ?: linkedOperatorId.ifBlank { "super@mattaatta.com" }
        return try {
            val writer = com.google.zxing.qrcode.QRCodeWriter()
            val width = 512
            val height = 512
            val bitMatrix = writer.encode(content, com.google.zxing.BarcodeFormat.QR_CODE, width, height)
            val bmp = android.graphics.Bitmap.createBitmap(width, height, android.graphics.Bitmap.Config.RGB_565)
            for (x in 0..width - 1) {
                for (y in 0..height - 1) {
                    bmp.setPixel(x, y, if (bitMatrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
                }
            }
            bmp
        } catch (e: Exception) {
            null
        }
    }

    // Configured institutions and disciplines defined by operator in settings
    var configuredInstitutions by mutableStateOf<List<String>>(listOf("Universidade Eduardo Mondlane", "ISCTE", "UP", "UCM"))
        private set

    var configuredDisciplines by mutableStateOf<List<String>>(listOf("Matemática I", "Física Geral", "Engenharia Informática", "Gestão de Empresas"))
        private set

    var institutionCourses by mutableStateOf<Map<String, List<String>>>(
        mapOf(
            "Universidade Eduardo Mondlane" to listOf("Licenciatura em Informática", "Licenciatura em Engenharia Civil"),
            "ISCTE" to listOf("Licenciatura em Gestão de Empresas", "Licenciatura em Economia"),
            "UP" to listOf("Licenciatura em Educação"),
            "UCM" to listOf("Licenciatura em Direito")
        )
    )
        private set

    var institutionCourseDisciplines by mutableStateOf<Map<String, List<String>>>(
        mapOf(
            "Universidade Eduardo Mondlane::Licenciatura em Informática" to listOf("Matemática I", "Física Geral", "Engenharia Informática"),
            "Universidade Eduardo Mondlane::Licenciatura em Engenharia Civil" to listOf("Matemática I", "Física Geral"),
            "ISCTE::Licenciatura em Gestão de Empresas" to listOf("Gestão de Empresas", "Matemática I"),
            "ISCTE::Licenciatura em Economia" to listOf("Gestão de Empresas"),
            "UP::Licenciatura em Educação" to listOf("Pedagogia"),
            "UCM::Licenciatura em Direito" to listOf("Direito Civil")
        )
    )
        private set

    fun getDisciplinesForCourse(institution: String, course: String): List<String> {
        return institutionCourseDisciplines["$institution::$course"] ?: emptyList()
    }

    fun getEffectiveDisciplinesForClient(client: Client): List<String> {
        val fromCourses = client.institutions.flatMap { inst ->
            client.courses.flatMap { course ->
                getDisciplinesForCourse(inst, course)
            }
        }
        val fallbackFromAnyInst = if (fromCourses.isEmpty() && client.courses.isNotEmpty()) {
            client.courses.flatMap { course ->
                institutionCourseDisciplines.entries
                    .filter { (key, _) -> key.endsWith("::$course") }
                    .flatMap { it.value }
            }
        } else {
            emptyList()
        }
        return (fromCourses + fallbackFromAnyInst + client.disciplines)
            .filter { it.isNotBlank() }
            .distinct()
    }

    private val academicCatalogStore = com.mattaatta.repository.AcademicCatalogStore(prefs, gson)

    private fun saveAcademicCatalog() {
        academicCatalogStore.save(
            com.mattaatta.repository.AcademicCatalogSnapshot(
                institutions = configuredInstitutions,
                disciplines = configuredDisciplines,
                institutionCourses = institutionCourses,
                institutionCourseDisciplines = institutionCourseDisciplines,
                disciplineSchedules = disciplineSchedules
            )
        )
        scheduleChangeTriggeredBackup()
        syncCatalogToPairedClients()
    }

    private fun loadAcademicCatalog() {
        val defaults = com.mattaatta.repository.AcademicCatalogSnapshot(
            institutions = configuredInstitutions,
            disciplines = configuredDisciplines,
            institutionCourses = institutionCourses,
            institutionCourseDisciplines = institutionCourseDisciplines,
            disciplineSchedules = disciplineSchedules
        )
        val loaded = academicCatalogStore.load(defaults)
        configuredInstitutions = loaded.institutions
        configuredDisciplines = loaded.disciplines
        institutionCourses = loaded.institutionCourses
        institutionCourseDisciplines = loaded.institutionCourseDisciplines
        disciplineSchedules = loaded.disciplineSchedules
    }

    // Discipline to Date & Time mapping from settings (supports sharing or different dates/times per inst::course::disc)
    var disciplineSchedules by mutableStateOf<Map<String, String>>(
        run {
            val fmt = java.time.format.DateTimeFormatter.ofPattern("dd-MM-yyyy")
            val datePlus14 = java.time.LocalDate.now().plusDays(14).format(fmt)
            val datePlus5 = java.time.LocalDate.now().plusDays(5).format(fmt)
            mapOf(
                "Universidade Eduardo Mondlane::Licenciatura em Informática::Matemática I" to "$datePlus14 10:00",
                "Universidade Eduardo Mondlane::Licenciatura em Informática::Física Geral" to "$datePlus14 10:00",
                "ISCTE::Licenciatura em Gestão de Empresas::Gestão de Empresas" to "$datePlus5 11:15"
            )
        }
    )
        private set

    fun getSchedule(inst: String, course: String, disc: String): String {
        val key = "$inst::$course::$disc"
        return disciplineSchedules[key] ?: disciplineSchedules[disc] ?: "01-07-2025 10:00"
    }

    fun updateSchedule(inst: String, course: String, disc: String, dateTime: String) {
        val key = "$inst::$course::$disc"
        disciplineSchedules = disciplineSchedules + (key to dateTime)
        saveAcademicCatalog()
        addLog("Agendamento atualizado para $inst -> $course -> $disc: $dateTime")
    }

    // Message Drafts List
    var messageDrafts by mutableStateOf<List<MessageDraft>>(emptyList())
        private set

    val hasDrafts: Boolean get() = messageDrafts.isNotEmpty()

    fun saveMessageDraft(
        insts: Map<String, Boolean>,
        discs: Map<String, Boolean>,
        clientsSel: Map<Int, Boolean>,
        text1: String,
        text2: String,
        dateTime: String
    ) {
        if (text1.isBlank() && text2.isBlank() && insts.none { it.value } && discs.none { it.value }) {
            return
        }
        val newDraft = MessageDraft(
            id = UUID.randomUUID().toString(),
            institutions = insts,
            disciplines = discs,
            clientSelection = clientsSel,
            messageText = text1,
            messageTextSecond = text2,
            dateTime = dateTime,
            timestamp = System.currentTimeMillis()
        )

        val existingIndex = messageDrafts.indexOfFirst { it.isIdenticalTo(newDraft) }
        if (existingIndex >= 0) {
            val existing = messageDrafts[existingIndex].copy(timestamp = System.currentTimeMillis())
            messageDrafts = listOf(existing) + messageDrafts.filterIndexed { idx, _ -> idx != existingIndex }
            addLog("Rascunho idêntico trazido para o topo.")
        } else {
            messageDrafts = listOf(newDraft) + messageDrafts
            addLog("Novo rascunho de mensagem guardado.")
        }
        saveDraftsToPrefs()
    }

    fun removeMessageDraft(draftId: String) {
        messageDrafts = messageDrafts.filter { it.id != draftId }
        saveDraftsToPrefs()
        addLog("Rascunho eliminado.")
    }

    fun removeMessageDrafts(draftIds: Set<String>) {
        if (draftIds.isEmpty()) return
        val before = messageDrafts.size
        messageDrafts = messageDrafts.filterNot { it.id in draftIds }
        val removed = before - messageDrafts.size
        if (removed > 0) {
            saveDraftsToPrefs()
            addLog("$removed rascunho(s) eliminado(s).")
        }
    }

    fun clearAllMessageDrafts() {
        messageDrafts = emptyList()
        saveDraftsToPrefs()
        addLog("Todos os rascunhos limpos.")
    }

    fun getClientExamDate(client: Client): LocalDate? {
        val now = LocalDate.now()
        val fmt = java.time.format.DateTimeFormatter.ofPattern("dd-MM-yyyy")
        val allDates = mutableListOf<LocalDate>()

        val insts = if (client.institutions.isNotEmpty()) client.institutions else listOf("")
        val courses = if (client.courses.isNotEmpty()) client.courses else listOf("")

        for (inst in insts) {
            for (course in courses) {
                for (disc in client.disciplines) {
                    val schedStr = getSchedule(inst, course, disc)
                    if (schedStr.isNotBlank()) {
                        try {
                            val datePart = schedStr.trim().split(" ").firstOrNull() ?: ""
                            val parsed = LocalDate.parse(datePart, fmt)
                            allDates.add(parsed)
                        } catch (e: Exception) {
                            Log.w("MainViewModel", "Failed parsing discipline schedule date: $schedStr", e)
                        }
                    }
                }
            }
        }

        val datesList = if (allDates.isNotEmpty()) allDates else listOf(client.examDate)
        val upcoming = datesList.distinct().filter { !it.isBefore(now) }.sorted()
        return upcoming.firstOrNull()
    }

    fun sendBroadcastToAllClients(messageText: String, route: Route) {
        val batchId = UUID.randomUUID().toString()
        clients.forEach { client ->
            sendMessage(
                clientId = client.id,
                text = messageText,
                route = route,
                batchId = batchId,
                disciplines = client.disciplines,
                institutions = client.institutions
            )
        }
        addLog("📢 Mensagem em massa enviada para todos os clientes (${clients.size} clientes) via $route.")
    }

    fun sendBroadcastToOperators(messageText: String, route: Route) {
        try {
            val firestore = com.google.firebase.firestore.FirebaseFirestore.getInstance()
            val msgMap = mapOf(
                "sender" to (currentOperatorEmail ?: "Super-Operador"),
                "text" to messageText,
                "route" to route.name,
                "timestamp" to System.currentTimeMillis(),
                "target" to "operators"
            )
            firestore.collection("operator_messages").add(msgMap)
            addLog("📢 Mensagem enviada para todos os operadores via $route.")
        } catch (e: Exception) {
            addLog("📢 Mensagem registada no diário para operadores: $messageText")
        }
    }

    var logs by mutableStateOf<List<LogEntry>>(
        listOf(
            LogEntry(id = "1", timestamp = System.currentTimeMillis() - 3600000, description = "Sistema de Gestão inicializado com sucesso.")
        )
    )
        private set

    fun addLog(description: String) {
        val entry = LogEntry(
            id = System.currentTimeMillis().toString() + "_" + (0..999).random(),
            timestamp = System.currentTimeMillis(),
            description = description
        )
        logs = listOf(entry) + logs
    }

    fun getSeedClients(): List<Client> {
        return listOf(
            Client(
                id = 1,
                name = "Ana Maria Silva",
                phones = listOf(Phone("+258841234567", true), Phone("+258821234567", false)),
                institutions = listOf("Universidade Eduardo Mondlane"),
                courses = listOf("Licenciatura em Informática"),
                disciplines = listOf("Matemática I", "Física Geral"),
                year = "3º Ano",
                examDate = LocalDate.now().plusDays(14),
                amountDue = 5500.0,
                amountPaid = 2000.0,
                results = "Aprovado",
                phoneReachable = true,
                earphoneConnected = true
            ),
            Client(
                id = 2,
                name = "Carlos Manuel Mondlane",
                phones = listOf(Phone("+258879876543", true)),
                institutions = listOf("ISCTE"),
                courses = listOf("Licenciatura em Gestão de Empresas"),
                disciplines = listOf("Gestão de Empresas"),
                year = "2º Ano",
                examDate = LocalDate.now().plusDays(5),
                amountDue = 4000.0,
                amountPaid = 4000.0,
                results = "Pendente",
                phoneReachable = true,
                earphoneConnected = false
            ),
            Client(
                id = 3,
                name = "Beatriz Tembe (Sem Telemóvel ⚠️)",
                phones = emptyList(), // Triggers warning triangle
                institutions = listOf("Universidade Eduardo Mondlane"),
                courses = listOf("Licenciatura em Engenharia Civil"),
                disciplines = listOf("Matemática I"),
                year = "1º Ano",
                examDate = LocalDate.now().plusDays(20),
                amountDue = 5000.0,
                amountPaid = 0.0,
                results = "Pendente",
                phoneReachable = true,
                earphoneConnected = true
            ),
            Client(
                id = 4,
                name = "Daniel Muthemba (Sem Instituição/Curso ⚠️)",
                phones = listOf(Phone("+258849999999", true)),
                institutions = emptyList(), // Triggers warning triangle
                courses = emptyList(), // Triggers warning triangle
                disciplines = emptyList(),
                year = "1º Ano",
                examDate = LocalDate.now().plusDays(30),
                amountDue = 3000.0,
                amountPaid = 1000.0,
                results = "Pendente",
                phoneReachable = true,
                earphoneConnected = true
            ),
            Client(
                id = 5,
                name = "Esperança Gove",
                phones = listOf(Phone("+258823333333", true)),
                institutions = listOf("Universidade Eduardo Mondlane"),
                courses = listOf("Licenciatura em Informática"),
                disciplines = listOf("Matemática I", "Engenharia Informática"),
                year = "4º Ano",
                examDate = LocalDate.now().plusDays(10),
                amountDue = 6000.0,
                amountPaid = 6000.0, // Fully paid
                results = "Aprovado",
                phoneReachable = true,
                earphoneConnected = true
            ),
            Client(
                id = 6,
                name = "Fausto Nhantumbo",
                phones = listOf(Phone("+258874444444", false), Phone("+258845555555", true)),
                institutions = listOf("ISCTE"),
                courses = listOf("Licenciatura em Economia"),
                disciplines = listOf("Gestão de Empresas"),
                year = "2º Ano",
                examDate = LocalDate.now().plusDays(25),
                amountDue = 4500.0,
                amountPaid = 0.0,
                results = "Pendente",
                phoneReachable = true,
                earphoneConnected = false
            ),
            Client(
                id = 7,
                name = "Graça Machel",
                phones = listOf(Phone("+258846666666", true)),
                institutions = listOf("UP"),
                courses = listOf("Licenciatura em Educação"),
                disciplines = listOf("Pedagogia"),
                year = "3º Ano",
                examDate = LocalDate.now().plusDays(12),
                amountDue = 5000.0,
                amountPaid = 2500.0,
                results = "Pendente",
                phoneReachable = true,
                earphoneConnected = true
            ),
            Client(
                id = 8,
                name = "Helder Armando",
                phones = listOf(Phone("+258827777777", true)),
                institutions = listOf("UCM"),
                courses = listOf("Licenciatura em Direito"),
                disciplines = listOf("Direito Civil"),
                year = "4º Ano",
                examDate = LocalDate.now().plusDays(8),
                amountDue = 7000.0,
                amountPaid = 3500.0,
                results = "Pendente",
                phoneReachable = true,
                earphoneConnected = true
            ),
            Client(
                id = 9,
                name = "Inês Macuácua",
                phones = listOf(Phone("+258878888888", false)),
                institutions = listOf("ISCTE"),
                courses = listOf("Licenciatura em Gestão de Empresas"),
                disciplines = listOf("Matemática I"),
                year = "1º Ano",
                examDate = LocalDate.now().plusDays(40),
                amountDue = 4000.0,
                amountPaid = 4000.0,
                results = "Aprovado",
                phoneReachable = true,
                earphoneConnected = true
            ),
            Client(
                id = 10,
                name = "Joaquim Chissano",
                phones = listOf(Phone("+258849998888", true)),
                institutions = listOf("Universidade Eduardo Mondlane"),
                courses = listOf("Licenciatura em Engenharia Civil"),
                disciplines = listOf("Física Geral"),
                year = "2º Ano",
                examDate = LocalDate.now().plusDays(18),
                amountDue = 5500.0,
                amountPaid = 1500.0,
                results = "Pendente",
                phoneReachable = true,
                earphoneConnected = true
            )
        )
    }

    fun resetSeedData() {
        val seed = getSeedClients()
        clients = seed
        viewModelScope.launch(Dispatchers.IO) {
            clientRepository.insertAll(seed)
        }
        addLog("Base de dados restaurada com os 10 clientes seed padrão.")
    }

    init {
        loadAcademicCatalog()
        // Limpa qualquer estado antigo client_linked=true que não tenha um canal E2EE real.
        if (clientLink == null && prefs.getBoolean("client_linked", false)) {
            prefs.edit()
                .putBoolean("client_linked", false)
                .remove("linked_client_id")
                .remove("linked_sms_code")
                .remove("linked_operator_id")
                .apply()
        }
        loadData()
        loadClientCatalogCache()
        loadFavoriteRoutesFromPrefs()
        prefs.registerOnSharedPreferenceChangeListener(smsInboxPrefListener)
        viewModelScope.launch {
            com.mattaatta.service.SmsDeliveryEvents.events.collect { event ->
                applyMessageDeliveryStatus(event.msgId, event.status, event.phoneNumber)
            }
        }
        listenToFirebaseMessages()
        startFirestoreRealtimeSync()
        startAutoDeleteTicker()
        clientLink?.let {
            listenToClientChannel(it)
            com.mattaatta.service.ClientTtsListenerService.start(getApplication())
        }
    }

    override fun onCleared() {
        prefs.unregisterOnSharedPreferenceChangeListener(smsInboxPrefListener)
        clientChannelListener?.remove()
        clientChannelDocListener?.remove()
        clientProfileReqListener?.remove()
        operatorProfileReqListeners.values.forEach { it.remove() }
        operatorProfileReqListeners.clear()
        operatorIntakeListener?.remove()
        inviteListeners.values.forEach { it.remove() }
        inviteListeners.clear()
        super.onCleared()
    }

    // ================= REMOTE PROFILE ADDITIONS (E2EE) =================

    var clientCatalogInstitutions by mutableStateOf<List<String>>(emptyList())
        private set
    var clientCatalogCourses by mutableStateOf<Map<String, List<String>>>(emptyMap())
        private set
    var clientCatalogCourseDisciplines by mutableStateOf<Map<String, List<String>>>(emptyMap())
        private set

    private val syncedCatalogChannels = mutableSetOf<String>()

    private fun saveClientCatalogCache(
        insts: List<String>,
        courses: Map<String, List<String>>,
        discs: Map<String, List<String>>
    ) {
        try {
            val cache = mapOf(
                "institutions" to insts,
                "courses" to courses,
                "courseDisciplines" to discs
            )
            prefs.edit().putString("client_catalog_cache_json", gson.toJson(cache)).apply()
        } catch (_: Exception) {}
    }

    @Suppress("UNCHECKED_CAST")
    private fun loadClientCatalogCache() {
        val json = prefs.getString("client_catalog_cache_json", null) ?: return
        try {
            val map = gson.fromJson<Map<String, Any?>>(json, object : TypeToken<Map<String, Any?>>() {}.type) ?: return
            applyClientCatalogSnapshot(map, persist = false)
        } catch (_: Exception) {}
    }

    fun syncCatalogToPairedClients(onlyChannels: Set<String>? = null) {
        val opUid = FirebaseAuth.getInstance().currentUser?.takeIf { !it.isAnonymous }?.uid ?: return
        val targets = clients.mapNotNull { it.link }
            .filter { onlyChannels == null || it.channel in onlyChannels }
        if (targets.isEmpty()) return
        val snapshot = buildSanitizedCatalogMap()
        val db = FirebaseFirestore.getInstance()
        viewModelScope.launch(Dispatchers.IO) {
            for (link in targets) {
                try {
                    db.collection("channels")
                        .document(link.channel)
                        .update("clientProfile.catalogSnapshot", snapshot)
                        .await()
                } catch (e: Exception) {
                    Log.w("MainViewModel", "Failed syncing catalog to channel ${link.channel}: ${e.localizedMessage}")
                }
            }
            Log.d("MainViewModel", "Synced catalogSnapshot to ${targets.size} paired channel(s) for op=$opUid")
        }
    }

    var clientLatestProfileRequest by mutableStateOf<com.mattaatta.model.ProfileUpdateRequest?>(null)
        private set

    var pendingProfileRequests by mutableStateOf<List<com.mattaatta.model.ProfileUpdateRequest>>(emptyList())
        private set

    var pendingIntakeInvites by mutableStateOf<List<com.mattaatta.model.PendingIntakeInvite>>(loadPendingIntakeInvites())
        private set

    private var clientProfileReqListener: ListenerRegistration? = null
    private val operatorProfileReqListeners = mutableMapOf<String, ListenerRegistration>()
    private var operatorIntakeListener: ListenerRegistration? = null

    private fun loadPendingIntakeInvites(): List<com.mattaatta.model.PendingIntakeInvite> {
        val json = prefs.getString("pending_intake_invites_json", null) ?: return emptyList()
        return try {
            val type = object : TypeToken<List<com.mattaatta.model.PendingIntakeInvite>>() {}.type
            gson.fromJson(json, type) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun savePendingIntakeInvites(list: List<com.mattaatta.model.PendingIntakeInvite>) {
        pendingIntakeInvites = list
        prefs.edit().putString("pending_intake_invites_json", gson.toJson(list)).apply()
    }

    @Suppress("UNCHECKED_CAST")
    private fun applyClientCatalogSnapshot(catMap: Map<String, Any?>, persist: Boolean = true) {
        val insts = (catMap["institutions"] as? List<*>)?.filterIsInstance<String>() ?: emptyList()
        val coursesRaw = catMap["courses"] as? Map<String, Any?> ?: emptyMap()
        val courses = coursesRaw.mapValues { (_, v) -> (v as? List<*>)?.filterIsInstance<String>() ?: emptyList() }
        val discsRaw = catMap["courseDisciplines"] as? Map<String, Any?> ?: emptyMap()
        val discs = discsRaw.mapValues { (_, v) -> (v as? List<*>)?.filterIsInstance<String>() ?: emptyList() }
        clientCatalogInstitutions = insts
        clientCatalogCourses = courses
        clientCatalogCourseDisciplines = discs
        if (persist) {
            saveClientCatalogCache(insts, courses, discs)
        }
    }

    private fun startClientProfileRequestListener(link: ClientLink) {
        clientProfileReqListener?.remove()
        clientProfileReqListener = FirebaseFirestore.getInstance()
            .collection("channels")
            .document(link.channel)
            .collection("profileRequests")
            .orderBy("createdAtMs", Query.Direction.DESCENDING)
            .limit(1)
            .addSnapshotListener { snap, e ->
                if (e != null || snap == null) return@addSnapshotListener
                val doc = snap.documents.firstOrNull()
                if (doc == null) {
                    clientLatestProfileRequest = null
                    return@addSnapshotListener
                }
                clientLatestProfileRequest = com.mattaatta.model.ProfileUpdateRequest(
                    id = doc.getString("id") ?: doc.id,
                    source = "CHANNEL",
                    channelId = link.channel,
                    status = doc.getString("status") ?: "PENDING",
                    createdAtMs = doc.getLong("createdAtMs") ?: 0L,
                    reviewedAtMs = doc.getLong("reviewedAtMs"),
                    reviewNote = doc.getString("reviewNote")
                )
            }
    }

    fun submitPairedProfileAddition(
        rawPayload: com.mattaatta.model.ProfileAdditionPayload,
        onResult: (Boolean, String) -> Unit
    ) {
        val link = clientLink
        if (link == null) {
            onResult(false, "Dispositivo não está emparelhado.")
            return
        }
        val clean = com.mattaatta.model.validateProfileAdditionPayload(rawPayload)
        if (clean == null) {
            onResult(false, "Verifique os dados introduzidos (e-mail inválido ou nenhum dado novo).")
            return
        }
        val json = gson.toJson(clean)
        val cipher = E2eeCrypto.encrypt(json, link.key)
        if (cipher == null) {
            onResult(false, "Falha ao cifrar pedido ponta-a-ponta.")
            return
        }
        val reqId = "r" + E2eeCrypto.randomHex(16)
        val payload = mapOf(
            "id" to reqId,
            "cipher" to cipher,
            "status" to "PENDING",
            "sentByClient" to true,
            "createdAtMs" to System.currentTimeMillis(),
            "schemaVersion" to 1
        )
        viewModelScope.launch(Dispatchers.IO) {
            try {
                FirebaseFirestore.getInstance()
                    .collection("channels")
                    .document(link.channel)
                    .collection("profileRequests")
                    .document(reqId)
                    .set(payload)
                    .await()
                withContext(Dispatchers.Main) {
                    onResult(true, "Pedido enviado com segurança! Aguarde a aprovação do operador.")
                }
            } catch (e: Exception) {
                Log.e("MainViewModel", "Failed submitting profile addition request", e)
                withContext(Dispatchers.Main) {
                    onResult(false, "Erro ao enviar pedido: ${e.localizedMessage ?: "tente novamente"}")
                }
            }
        }
    }

    fun generateProfileIntakeInvite(
        targetClientId: Int?,
        onResult: (Boolean, String?) -> Unit
    ) {
        val auth = FirebaseAuth.getInstance()
        val opUid = auth.currentUser?.takeIf { !it.isAnonymous }?.uid
        if (opUid == null) {
            onResult(false, "Inicie sessão como operador para gerar um convite.")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val kp = E2eeCrypto.generateKeyPair()
                val intakeId = "p" + E2eeCrypto.randomHex(16)
                val expMs = System.currentTimeMillis() + 24L * 60L * 60L * 1000L
                val docData = mapOf(
                    "op" to opUid,
                    "opPub" to kp.publicB64,
                    "claimedBy" to null,
                    "status" to "INVITED",
                    "exp" to expMs,
                    "targetClientId" to targetClientId,
                    "catalogSnapshot" to buildSanitizedCatalogMap()
                )
                FirebaseFirestore.getInstance()
                    .collection("profileIntake")
                    .document(intakeId)
                    .set(docData)
                    .await()
                val uri = E2eeCrypto.buildIntakeUri(intakeId, kp.publicB64)
                val invite = com.mattaatta.model.PendingIntakeInvite(
                    intakeId = intakeId,
                    targetClientId = targetClientId,
                    opSecret = kp.privateB64,
                    opPub = kp.publicB64,
                    expiresMs = expMs,
                    code = uri
                )
                withContext(Dispatchers.Main) {
                    savePendingIntakeInvites(pendingIntakeInvites.filter { it.expiresMs > System.currentTimeMillis() } + invite)
                    addLog("Convite único de atualização (24h) gerado${if (targetClientId != null) " para cliente #$targetClientId" else ""}.")
                    onResult(true, uri)
                }
            } catch (e: Exception) {
                Log.e("MainViewModel", "Failed generating profile intake invite", e)
                withContext(Dispatchers.Main) {
                    onResult(false, "Erro ao gerar convite: ${e.localizedMessage}")
                }
            }
        }
    }

    fun fetchIntakeCatalog(
        inviteUriRaw: String,
        onResult: (Boolean, String?) -> Unit
    ) {
        val parsed = E2eeCrypto.parseIntakeUri(inviteUriRaw)
        if (parsed == null) {
            onResult(false, "Código/QR de convite inválido.")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val auth = FirebaseAuth.getInstance()
                if (auth.currentUser == null) {
                    auth.signInAnonymously().await()
                }
                val snap = FirebaseFirestore.getInstance()
                    .collection("profileIntake")
                    .document(parsed.intakeId)
                    .get()
                    .await()
                if (!snap.exists()) {
                    withContext(Dispatchers.Main) { onResult(false, "Convite não encontrado.") }
                    return@launch
                }
                if (snap.getString("claimedBy") != null || snap.getString("status") != "INVITED") {
                    withContext(Dispatchers.Main) { onResult(false, "Este convite já foi utilizado.") }
                    return@launch
                }
                val exp = snap.getLong("exp") ?: 0L
                if (exp <= System.currentTimeMillis()) {
                    withContext(Dispatchers.Main) { onResult(false, "Este convite já expirou.") }
                    return@launch
                }
                @Suppress("UNCHECKED_CAST")
                val catMap = snap.get("catalogSnapshot") as? Map<String, Any?>
                withContext(Dispatchers.Main) {
                    if (catMap != null) applyClientCatalogSnapshot(catMap)
                    onResult(true, null)
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) { onResult(false, "Erro ao validar convite: ${e.localizedMessage}") }
            }
        }
    }

    fun submitIntakeProfileAddition(
        inviteUriRaw: String,
        rawPayload: com.mattaatta.model.ProfileAdditionPayload,
        onResult: (Boolean, String) -> Unit
    ) {
        val parsed = E2eeCrypto.parseIntakeUri(inviteUriRaw)
        if (parsed == null) {
            onResult(false, "Código/QR de convite inválido.")
            return
        }
        val clean = com.mattaatta.model.validateProfileAdditionPayload(rawPayload)
        if (clean == null) {
            onResult(false, "Verifique os dados introduzidos (e-mail inválido ou nenhum dado novo).")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val auth = FirebaseAuth.getInstance()
                val uid = auth.currentUser?.uid ?: auth.signInAnonymously().await().user?.uid
                if (uid == null) {
                    withContext(Dispatchers.Main) { onResult(false, "Falha na autenticação anónima.") }
                    return@launch
                }
                val clientKp = E2eeCrypto.generateKeyPair()
                val agreed = E2eeCrypto.deriveChannelKeyAndSas(
                    myPrivateB64 = clientKp.privateB64,
                    peerPublicB64 = parsed.opPubB64,
                    channelId = parsed.intakeId,
                    opPubB64 = parsed.opPubB64,
                    clientPubB64 = clientKp.publicB64
                )
                if (agreed == null) {
                    withContext(Dispatchers.Main) { onResult(false, "Erro ao derivar chave E2EE.") }
                    return@launch
                }
                val cipher = E2eeCrypto.encrypt(gson.toJson(clean), agreed.sharedKeyB64)
                if (cipher == null) {
                    withContext(Dispatchers.Main) { onResult(false, "Erro ao cifrar dados.") }
                    return@launch
                }
                FirebaseFirestore.getInstance()
                    .collection("profileIntake")
                    .document(parsed.intakeId)
                    .update(
                        mapOf(
                            "claimedBy" to uid,
                            "clientPub" to clientKp.publicB64,
                            "cipher" to cipher,
                            "status" to "PENDING",
                            "submittedAtMs" to System.currentTimeMillis()
                        )
                    )
                    .await()
                withContext(Dispatchers.Main) {
                    onResult(true, "Dados enviados com segurança! Aguarde a aprovação do operador.")
                }
            } catch (e: Exception) {
                Log.e("MainViewModel", "Failed submitting intake profile addition", e)
                withContext(Dispatchers.Main) {
                    onResult(false, "Erro ao enviar (convite inválido, expirado ou já utilizado).")
                }
            }
        }
    }

    fun refreshClientSmsInbox() {
        val ctx = getApplication<Application>()
        com.mattaatta.service.SmsInboxObserver.scanOnce(ctx)
        clientSmsInboxMessages = com.mattaatta.tts.ClientSmsInboxStore.load(ctx)
    }

    private fun syncClientFcmTokenToChannel(channelId: String) {
        try {
            com.google.firebase.messaging.FirebaseMessaging.getInstance().token
                .addOnSuccessListener { token ->
                    if (!token.isNullOrBlank()) {
                        prefs.edit().putString(com.mattaatta.service.MattaattaMessagingService.KEY_FCM_TOKEN, token).apply()
                        com.mattaatta.service.MattaattaMessagingService.uploadTokenToChannel(channelId, token)
                    }
                }
                .addOnFailureListener { e ->
                    Log.w("MainViewModel", "Failed fetching FCM token: ${e.localizedMessage}")
                }
        } catch (e: Exception) {
            Log.w("MainViewModel", "FirebaseMessaging unavailable: ${e.localizedMessage}")
        }
    }

    fun startOperatorProfileRequestsListeners() {
        val opUid = FirebaseAuth.getInstance().currentUser?.takeIf { !it.isAnonymous }?.uid ?: return
        val db = FirebaseFirestore.getInstance()

        // 1. Paired clients' channel profileRequests
        val activeChannels = clients.mapNotNull { c -> c.link?.let { c to it } }
        val activeIds = activeChannels.map { it.second.channel }.toSet()
        val unsyncedIds = activeIds - syncedCatalogChannels
        if (unsyncedIds.isNotEmpty()) {
            syncedCatalogChannels.addAll(unsyncedIds)
            syncCatalogToPairedClients(unsyncedIds)
        }
        operatorProfileReqListeners.keys.filter { it !in activeIds }.forEach { ch ->
            operatorProfileReqListeners.remove(ch)?.remove()
        }
        activeChannels.forEach { (client, link) ->
            if (link.channel in operatorProfileReqListeners) return@forEach
            val reg = db.collection("channels")
                .document(link.channel)
                .collection("profileRequests")
                .whereEqualTo("status", "PENDING")
                .addSnapshotListener { snap, e ->
                    if (e != null || snap == null) return@addSnapshotListener
                    val parsed = snap.documents.mapNotNull { doc ->
                        val cipher = doc.getString("cipher") ?: return@mapNotNull null
                        val decrypted = E2eeCrypto.decrypt(cipher, link.key) ?: return@mapNotNull null
                        val raw = try {
                            gson.fromJson(decrypted, com.mattaatta.model.ProfileAdditionPayload::class.java)
                        } catch (_: Exception) {
                            null
                        } ?: return@mapNotNull null
                        val validated = com.mattaatta.model.validateProfileAdditionPayload(raw) ?: return@mapNotNull null
                        com.mattaatta.model.ProfileUpdateRequest(
                            id = doc.getString("id") ?: doc.id,
                            source = "CHANNEL",
                            channelId = link.channel,
                            clientId = client.id,
                            status = "PENDING",
                            createdAtMs = doc.getLong("createdAtMs") ?: 0L,
                            payload = validated
                        )
                    }
                    val others = pendingProfileRequests.filter { !(it.source == "CHANNEL" && it.channelId == link.channel) }
                    pendingProfileRequests = (others + parsed).sortedByDescending { it.createdAtMs }
                }
            operatorProfileReqListeners[link.channel] = reg
        }

        // 2. Unpaired clients' profileIntake
        if (operatorIntakeListener == null) {
            operatorIntakeListener = db.collection("profileIntake")
                .whereEqualTo("op", opUid)
                .whereEqualTo("status", "PENDING")
                .addSnapshotListener { snap, e ->
                    if (e != null || snap == null) return@addSnapshotListener
                    val parsed = snap.documents.mapNotNull { doc ->
                        val intakeId = doc.id
                        val invite = pendingIntakeInvites.find { it.intakeId == intakeId } ?: return@mapNotNull null
                        val clientPub = doc.getString("clientPub") ?: return@mapNotNull null
                        val cipher = doc.getString("cipher") ?: return@mapNotNull null
                        val agreed = E2eeCrypto.deriveChannelKeyAndSas(
                            myPrivateB64 = invite.opSecret,
                            peerPublicB64 = clientPub,
                            channelId = intakeId,
                            opPubB64 = invite.opPub,
                            clientPubB64 = clientPub
                        ) ?: return@mapNotNull null
                        val decrypted = E2eeCrypto.decrypt(cipher, agreed.sharedKeyB64) ?: return@mapNotNull null
                        val raw = try {
                            gson.fromJson(decrypted, com.mattaatta.model.ProfileAdditionPayload::class.java)
                        } catch (_: Exception) {
                            null
                        } ?: return@mapNotNull null
                        val validated = com.mattaatta.model.validateProfileAdditionPayload(raw) ?: return@mapNotNull null
                        val targetId = (doc.getLong("targetClientId"))?.toInt() ?: invite.targetClientId
                        com.mattaatta.model.ProfileUpdateRequest(
                            id = intakeId,
                            source = "INTAKE",
                            intakeId = intakeId,
                            clientId = targetId,
                            status = "PENDING",
                            createdAtMs = doc.getLong("submittedAtMs") ?: 0L,
                            payload = validated
                        )
                    }
                    val others = pendingProfileRequests.filter { it.source != "INTAKE" }
                    pendingProfileRequests = (others + parsed).sortedByDescending { it.createdAtMs }
                }
        }
    }

    fun approveProfileUpdateRequest(
        req: com.mattaatta.model.ProfileUpdateRequest,
        onResult: (Boolean, String) -> Unit
    ) {
        val payload = req.payload
        val clientId = req.clientId
        val client = clients.find { it.id == clientId }
        if (payload == null || client == null) {
            onResult(false, "Pedido ou cliente não encontrado.")
            return
        }
        // Enforce operator catalog allowlist for institutions, courses and disciplines
        val validInstSet = configuredInstitutions.toSet()
        val filteredInsts = payload.institutions.filter { it in validInstSet }
        val filteredCourseKeys = payload.courseKeys.filter { key ->
            val inst = key.substringBefore("::")
            val course = key.substringAfter("::")
            inst in validInstSet && (institutionCourses[inst]?.contains(course) == true)
        }
        val filteredCourses = payload.courses.filter { course ->
            filteredInsts.any { inst -> institutionCourses[inst]?.contains(course) == true } ||
                institutionCourses.values.any { it.contains(course) }
        }
        val allowedDiscsForCourses = filteredCourseKeys
            .flatMap { institutionCourseDisciplines[it] ?: emptyList() }
            .toSet()
        val filteredDiscs = payload.disciplines.filter { disc ->
            disc in allowedDiscsForCourses ||
                institutionCourseDisciplines.values.any { it.contains(disc) }
        }
        val catalogSafePayload = payload.copy(
            institutions = filteredInsts,
            courses = filteredCourses,
            courseKeys = filteredCourseKeys,
            disciplines = filteredDiscs
        )
        val updated = com.mattaatta.model.applyProfileChange(client, catalogSafePayload)
        updateClient(updated)
        val db = FirebaseFirestore.getInstance()
        val updateMap = mapOf(
            "status" to "APPROVED",
            "reviewedAtMs" to System.currentTimeMillis()
        )
        viewModelScope.launch(Dispatchers.IO) {
            try {
                if (req.source == "CHANNEL" && !req.channelId.isNullOrBlank()) {
                    db.collection("channels").document(req.channelId)
                        .collection("profileRequests").document(req.id)
                        .update(updateMap)
                        .await()
                } else if (req.source == "INTAKE" && !req.intakeId.isNullOrBlank()) {
                    db.collection("profileIntake").document(req.intakeId)
                        .update(updateMap)
                        .await()
                }
                withContext(Dispatchers.Main) {
                    pendingProfileRequests = pendingProfileRequests.filter { it.id != req.id }
                    if (req.source == "INTAKE") {
                        savePendingIntakeInvites(pendingIntakeInvites.filter { it.intakeId != req.intakeId })
                    }
                    addLog("Pedido de atualização aprovado para ${client.name}.")
                    onResult(true, "Adições aprovadas e aplicadas a ${client.name}.")
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    onResult(false, "Dados aplicados localmente, mas erro ao atualizar estado: ${e.localizedMessage}")
                }
            }
        }
    }

    fun rejectProfileUpdateRequest(
        req: com.mattaatta.model.ProfileUpdateRequest,
        reason: String,
        onResult: (Boolean, String) -> Unit
    ) {
        val db = FirebaseFirestore.getInstance()
        val cleanReason = reason.trim().take(300)
        val updateMap = mutableMapOf<String, Any>(
            "status" to "REJECTED",
            "reviewedAtMs" to System.currentTimeMillis()
        )
        if (cleanReason.isNotEmpty()) {
            updateMap["reviewNote"] = cleanReason
        }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                if (req.source == "CHANNEL" && !req.channelId.isNullOrBlank()) {
                    db.collection("channels").document(req.channelId)
                        .collection("profileRequests").document(req.id)
                        .update(updateMap)
                        .await()
                } else if (req.source == "INTAKE" && !req.intakeId.isNullOrBlank()) {
                    db.collection("profileIntake").document(req.intakeId)
                        .update(updateMap)
                        .await()
                }
                withContext(Dispatchers.Main) {
                    pendingProfileRequests = pendingProfileRequests.filter { it.id != req.id }
                    if (req.source == "INTAKE") {
                        savePendingIntakeInvites(pendingIntakeInvites.filter { it.intakeId != req.intakeId })
                    }
                    val clientName = clients.find { it.id == req.clientId }?.name ?: "Cliente"
                    addLog("Pedido de atualização rejeitado para $clientName${if (cleanReason.isNotEmpty()) ": $cleanReason" else ""}.")
                    onResult(true, "Pedido rejeitado.")
                }
            } catch (e: Exception) {
                withContext(Dispatchers.Main) {
                    onResult(false, "Erro ao rejeitar pedido: ${e.localizedMessage}")
                }
            }
        }
    }

    private fun startFirestoreRealtimeSync() {
        try {
            val firestore = com.google.firebase.firestore.FirebaseFirestore.getInstance()
            firestore.collection("clients")
                .addSnapshotListener { snapshot: com.google.firebase.firestore.QuerySnapshot?, e ->
                    if (e == null && snapshot != null) {
                        val remoteClients = snapshot.documents.mapNotNull { doc: com.google.firebase.firestore.DocumentSnapshot ->
                            val map = doc.data ?: return@mapNotNull null
                            val id = (map["id"] as? Number)?.toInt() ?: doc.id.toIntOrNull() ?: 0
                            val amountDue = (map["amountDue"] as? Number)?.toDouble() ?: 0.0
                            val amountPaid = (map["amountPaid"] as? Number)?.toDouble() ?: 0.0
                            val existing = clients.find { it.id == id }
                            existing?.copy(amountDue = amountDue, amountPaid = amountPaid)
                        }
                        if (remoteClients.isNotEmpty()) {
                            viewModelScope.launch(Dispatchers.IO) {
                                clientRepository.insertAll(remoteClients)
                                val allDbClients = clientRepository.getAllClients()
                                withContext(Dispatchers.Main) {
                                    clients = allDbClients
                                }
                            }
                        }
                    }
                }
        } catch (e: Exception) {
            Log.w("MainViewModel", "Failed starting Firestore clients realtime sync", e)
        }
    }

    private fun listenToFirebaseMessages() {
        try {
            val firestore = com.google.firebase.firestore.FirebaseFirestore.getInstance()
            firestore.collection("client_messages")
                .addSnapshotListener { snapshot, e ->
                    if (e == null && snapshot != null) {
                        val remoteMsgs = snapshot.documents.mapNotNull { doc ->
                            val id = doc.getString("id") ?: doc.id
                            val clientId = doc.getLong("clientId")?.toInt() ?: 0
                            val text = doc.getString("text") ?: ""
                            val sentByOperator = doc.getBoolean("sentByOperator") ?: true
                            val timestamp = doc.getLong("timestamp") ?: System.currentTimeMillis()
                            val routeName = doc.getString("route") ?: Route.APP_DIRETO.name
                            val route = try { Route.valueOf(routeName) } catch (ex: Exception) { Route.APP_DIRETO }
                            val delivered = doc.getBoolean("delivered") ?: true
                            Message(id, clientId, text, sentByOperator, timestamp, route, delivered)
                        }
                        if (remoteMsgs.isNotEmpty()) {
                            viewModelScope.launch(Dispatchers.IO) {
                                remoteMsgs.forEach { rm: Message ->
                                    messageRepository.insertMessage(rm)
                                }
                                val allDbMsgs = messageRepository.getAllMessages().sortedByDescending { it.timestamp }
                                withContext(Dispatchers.Main) {
                                    messages = allDbMsgs
                                }
                            }
                        }
                    }
                }
        } catch (e: Exception) {
            Log.w("MainViewModel", "Failed starting Firestore client_messages listener", e)
        }
    }

    private fun loadData() {
        viewModelScope.launch(Dispatchers.IO) {
            val dbClients = clientRepository.getAllClients()
            val dbMessages = messageRepository.getAllMessages().sortedByDescending { it.timestamp }
            val savedDrafts = loadDraftsFromPrefs()
            val savedScheduled = loadScheduledFromPrefs()

            if (dbClients.size < 10) {
                val defaultClients = getSeedClients()
                clientRepository.insertAll(defaultClients)
                withContext(Dispatchers.Main) {
                    clients = defaultClients
                }
            } else {
                withContext(Dispatchers.Main) {
                    clients = dbClients
                }
            }
            withContext(Dispatchers.Main) {
                messages = dbMessages
                messageDrafts = savedDrafts
                scheduledMessages = savedScheduled
                syncPendingAppDeliveryAcks()
            }
        }
    }

    fun unlockApp() {
        isLocked = false
    }

    fun lockApp() {
        isLocked = true
    }

    fun navigateTo(screen: Screen, clientId: Int? = null) {
        currentScreen = screen
        selectedClientId = clientId
    }

    fun login(email: String, pass: String): Boolean {
        if (email == operatorEmail && pass == operatorPassword) {
            isManagerMode = true
            return true
        }
        return false
    }

    fun switchToClientMode() {
        isManagerMode = false
    }

    var headsetConnected by mutableStateOf(false)
        private set

    var clientLinked by mutableStateOf(
        prefs.getBoolean("client_linked", false)
    )
        private set

    fun selectClientForDevice(clientId: Int) {
        selectedClientId = clientId
        clientLinked = true
        prefs.edit()
            .putBoolean("client_linked", true)
            .putInt("linked_client_id", clientId)
            .apply()
        val client = clients.find { it.id == clientId }
        addLog("Perfil de cliente selecionado para o dispositivo: ${client?.name ?: "ID $clientId"}")
    }

    private fun smsInviteId(code: String): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
            .digest("mattaatta-sms:$code".toByteArray(Charsets.UTF_8))
        val hex = digest.take(16).joinToString("") { "%02x".format(it) }
        return "i$hex"
    }

    private fun createSmsE2eeInvite(client: Client, code: String) {
        val opUid = FirebaseAuth.getInstance().currentUser?.takeIf { !it.isAnonymous }?.uid
        if (opUid.isNullOrBlank()) {
            addLog("Aviso: inicie sessão Firebase como operador antes de gerar um código SMS válido.")
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val inviteId = smsInviteId(code)
                val channelId = "c" + E2eeCrypto.randomHex(16)
                val opKeys = E2eeCrypto.generateKeyPair()
                val expMs = System.currentTimeMillis() + 25 * 60 * 1000L // 25 min (< 30 min rule max)
                val uri = E2eeCrypto.buildPairingUri(inviteId, channelId, opKeys.publicB64)

                val firestore = FirebaseFirestore.getInstance()
                firestore.collection("channels").document(channelId).set(
                    mapOf(
                        "op" to opUid,
                        "client" to null,
                        "createdAt" to System.currentTimeMillis()
                    )
                ).await()

                firestore.collection("invites").document(inviteId).set(
                    mapOf(
                        "op" to opUid,
                        "ch" to channelId,
                        "opPub" to opKeys.publicB64,
                        "exp" to expMs,
                        "claimedBy" to null
                    )
                ).await()

                val pending = PendingInvite(
                    inviteId = inviteId,
                    channel = channelId,
                    opSecret = opKeys.privateB64,
                    opPub = opKeys.publicB64,
                    expiresMs = expMs,
                    code = uri
                )
                withContext(Dispatchers.Main) {
                    val latest = clients.find { it.id == client.id } ?: client
                    updateClient(latest.copy(pendingInvite = pending, pairingSmsCode = code))
                    addLog("Convite E2EE criado para código SMS de ${latest.name} (válido por 25 min).")
                    watchInviteClaim(latest.id, pending)
                }
            } catch (e: Exception) {
                Log.e("MainViewModel", "Failed to create SMS E2EE invite", e)
                withContext(Dispatchers.Main) {
                    addLog("Erro ao registar código SMS no servidor: ${e.localizedMessage}")
                }
            }
        }
    }

    fun linkClientWithCode(code: String, onResult: (Boolean, String?) -> Unit) {
        val cleanCode = code.trim()
        if (cleanCode.length != 10 || !cleanCode.all { it.isDigit() }) {
            onResult(false, "Código de emparelhamento deve ter exatamente 10 dígitos numéricos.")
            return
        }

        viewModelScope.launch(Dispatchers.IO) {
            try {
                val auth = FirebaseAuth.getInstance()
                if (auth.currentUser == null) {
                    auth.signInAnonymously().await()
                }
                val clientUid = auth.currentUser?.uid
                if (clientUid.isNullOrBlank()) {
                    withContext(Dispatchers.Main) {
                        onResult(false, "Falha na autenticação anónima do cliente. Verifique a internet.")
                    }
                    return@launch
                }

                val inviteId = smsInviteId(cleanCode)
                val firestore = FirebaseFirestore.getInstance()
                val invRef = firestore.collection("invites").document(inviteId)
                val snap = invRef.get().await()

                if (!snap.exists()) {
                    withContext(Dispatchers.Main) {
                        onResult(false, "Código SMS inválido, expirado ou não encontrado no servidor.")
                    }
                    return@launch
                }

                val alreadyClaimed = snap.getString("claimedBy")
                val expMs = snap.getLong("exp") ?: 0L
                val channelId = snap.getString("ch")
                val opPubB64 = snap.getString("opPub")

                if (!alreadyClaimed.isNullOrBlank() || expMs <= System.currentTimeMillis()) {
                    withContext(Dispatchers.Main) {
                        onResult(false, "Este código SMS já foi utilizado ou expirou.")
                    }
                    return@launch
                }

                if (channelId.isNullOrBlank() || opPubB64.isNullOrBlank()) {
                    withContext(Dispatchers.Main) {
                        onResult(false, "Convite SMS incompleto no servidor. Gere um novo código.")
                    }
                    return@launch
                }

                val clientKeys = E2eeCrypto.generateKeyPair()
                val agreed = E2eeCrypto.deriveChannelKeyAndSas(
                    myPrivateB64 = clientKeys.privateB64,
                    peerPublicB64 = opPubB64,
                    channelId = channelId,
                    opPubB64 = opPubB64,
                    clientPubB64 = clientKeys.publicB64
                )
                if (agreed == null) {
                    withContext(Dispatchers.Main) {
                        onResult(false, "Chave pública do operador inválida.")
                    }
                    return@launch
                }

                invRef.update(
                    mapOf(
                        "claimedBy" to clientUid,
                        "clientPub" to clientKeys.publicB64
                    )
                ).await()

                val newLink = ClientLink(
                    channel = channelId,
                    key = agreed.sharedKeyB64,
                    clientUid = clientUid,
                    sas = agreed.sasCode
                )
                withContext(Dispatchers.Main) {
                    saveClientLinkToPrefs(newLink)
                    linkedOperatorId = channelId
                    clientLinked = true
                    prefs.edit()
                        .putString("linked_operator_id", channelId)
                        .putBoolean("client_linked", true)
                        .putString("linked_sms_code", cleanCode)
                        .apply()
                    isOperatorMode = false
                    isManagerMode = false
                    pairingStatusMessage = "Ligado! Código de verificação: ${agreed.sasCode}"
                    addLog("Dispositivo emparelhado via código SMS (SAS: ${agreed.sasCode}).")
                    listenToClientChannel(newLink)
                    onResult(true, "Emparelhado com sucesso! SAS: ${agreed.sasCode}")
                }
            } catch (e: Exception) {
                Log.e("MainViewModel", "Failed to claim SMS pairing invite", e)
                withContext(Dispatchers.Main) {
                    onResult(false, "Erro ao validar código SMS: ${e.localizedMessage ?: "verifique ligação e tente novamente."}")
                }
            }
        }
    }

    fun generateSmsCodeForClient(clientId: Int): String {
        val code = String.format(Locale.US, "%05d%05d", (10000..99999).random(), (10000..99999).random())
        val client: Client? = clients.find { it.id == clientId }
        if (client != null) {
            val updated = client.copy(pairingSmsCode = code)
            updateClient(updated)
            createSmsE2eeInvite(updated, code)
            addLog("Código SMS de uso único (10 dígitos) gerado para ${client.name}: $code")
        }
        return code
    }

    fun sendSmsPairingCodeToClients(clientIds: List<Int>) {
        val selectedClients = clients.filter { clientIds.contains(it.id) }
        selectedClients.forEach { client: Client ->
            val code = String.format(Locale.US, "%05d%05d", (10000..99999).random(), (10000..99999).random())
            val updated = client.copy(pairingSmsCode = code)
            updateClient(updated)
            createSmsE2eeInvite(updated, code)

            val text = "Mattaatta - Codigo de Emparelhamento: $code"
            val phone1 = if (client.phones.size > 0) client.phones[0].number else null
            val phone2 = if (client.phones.size > 1) client.phones[1].number else null

            var sent = false
            if (phone1 != null && phone1.isNotBlank()) {
                sent = sendSmsReal(phone1, text)
                if (sent) {
                    addLog("Código SMS de emparelhamento ($code) enviado via SIM para ${client.name} no 1º número: $phone1")
                }
            }
            if (!sent && phone2 != null && phone2.isNotBlank()) {
                val sent2 = sendSmsReal(phone2, text)
                if (sent2) {
                    addLog("Código SMS de emparelhamento ($code) enviado via SIM para ${client.name} no 2º número (fallback): $phone2")
                } else {
                    addLog("Aviso: Falha ao enviar SMS de emparelhamento para ambos os números de ${client.name}.")
                }
            }
        }
    }

    private fun syncClientHeadsetStateToChannel(connected: Boolean, channelId: String? = null) {
        val targetChannel = channelId ?: run {
            if (isOperatorMode) return
            clientLink?.channel
        } ?: return
        try {
            if (FirebaseAuth.getInstance().currentUser == null) return
            FirebaseFirestore.getInstance()
                .collection("channels")
                .document(targetChannel)
                .update(
                    mapOf(
                        "earphoneConnected" to connected,
                        "earphoneUpdatedAtMs" to System.currentTimeMillis()
                    )
                )
                .addOnFailureListener { e ->
                    Log.w("MainViewModel", "Failed syncing headset state to channel $targetChannel", e)
                }
        } catch (e: Exception) {
            Log.w("MainViewModel", "Error syncing headset state", e)
        }
    }

    fun syncOperatorChannelStatusListeners() {
        if (!isOperatorMode) return
        if (FirebaseAuth.getInstance().currentUser?.takeIf { !it.isAnonymous } == null) return
        val activeIds = clients.filter { it.link?.channel != null }.map { it.id }.toSet()
        val staleIds = operatorChannelStatusListeners.keys.filter { it !in activeIds }
        staleIds.forEach { stopWatchingClientChannelStatus(it) }
        activeIds.forEach { id ->
            if (!operatorChannelStatusListeners.containsKey(id)) {
                startWatchingClientChannelStatus(id)
            }
        }
    }

    fun startWatchingClientChannelStatus(clientId: Int) {
        if (!isOperatorMode) return
        stopWatchingClientChannelStatus(clientId)
        val client = clients.find { it.id == clientId } ?: return
        val channelId = client.link?.channel ?: return
        if (FirebaseAuth.getInstance().currentUser?.takeIf { !it.isAnonymous } == null) return
        val reg = FirebaseFirestore.getInstance()
            .collection("channels")
            .document(channelId)
            .addSnapshotListener { snap, e ->
                if (e != null || snap == null || !snap.exists()) return@addSnapshotListener
                val remoteEarphone = snap.getBoolean("earphoneConnected") ?: return@addSnapshotListener
                val current = clients.find { it.id == clientId } ?: return@addSnapshotListener
                if (current.earphoneConnected != remoteEarphone) {
                    val updated = current.copy(earphoneConnected = remoteEarphone)
                    clients = clients.map { if (it.id == clientId) updated else it }
                    viewModelScope.launch(Dispatchers.IO) {
                        clientRepository.insertClient(updated)
                    }
                }
            }
        operatorChannelStatusListeners[clientId] = reg
    }

    fun stopWatchingClientChannelStatus(clientId: Int) {
        operatorChannelStatusListeners.remove(clientId)?.remove()
    }

    fun updateHeadsetConnection(connected: Boolean) {
        headsetConnected = connected
        if (!isOperatorMode) {
            clients = clients.map { it.copy(earphoneConnected = connected) }
            syncClientHeadsetStateToChannel(connected)
        }
        if (!connected && com.mattaatta.tts.TtsSpeaker.isSpeaking) {
            com.mattaatta.tts.TtsSpeaker.stop(clearPending = false)
        } else if (connected && !isOperatorMode) {
            com.mattaatta.tts.TtsSpeaker.resumePendingIfReady(getApplication())
        }
    }

    private fun persistAndSyncClientChanges(updatedList: List<Client>) {
        if (updatedList.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            clientRepository.insertAll(updatedList)
            val firestore = try { com.google.firebase.firestore.FirebaseFirestore.getInstance() } catch (_: Exception) { null }
            updatedList.forEach { updated ->
                updated.link?.let { activeLink ->
                    try {
                        firestore?.collection("channels")?.document(activeLink.channel)
                            ?.update("clientProfile", buildChannelProfileMap(updated))
                    } catch (e: Exception) {
                        Log.w("MainViewModel", "Failed syncing clientProfile to channel ${activeLink.channel}", e)
                    }
                }
            }
        }
    }

    fun addConfiguredInstitution(inst: String) {
        val clean = inst.trim()
        if (clean.isNotBlank() && configuredInstitutions.none { it.equals(clean, ignoreCase = true) }) {
            configuredInstitutions = configuredInstitutions + clean
            saveAcademicCatalog()
        }
    }

    fun isInstitutionInUse(inst: String): Boolean {
        return clients.any { client -> client.institutions.contains(inst) }
    }

    fun isCourseInUse(inst: String, course: String): Boolean {
        val courseDiscs = getDisciplinesForCourse(inst, course)
        return clients.any { client ->
            client.institutions.contains(inst) && (
                client.coursesForInstitution(inst, institutionCourses).contains(course) ||
                    (client.courses.isEmpty() && client.courseKeys.isEmpty() && client.disciplines.any { disc -> courseDiscs.contains(disc) })
                )
        }
    }

    fun removeConfiguredInstitution(inst: String): Boolean {
        if (isInstitutionInUse(inst)) return false
        configuredInstitutions = configuredInstitutions.filter { it != inst }
        institutionCourses = institutionCourses.minus(inst)
        institutionCourseDisciplines = institutionCourseDisciplines.filterKeys { !it.startsWith("$inst::") }
        disciplineSchedules = disciplineSchedules.filterKeys { !it.startsWith("$inst::") }
        saveAcademicCatalog()
        return true
    }

    fun addCourseToInstitution(institution: String, course: String) {
        val clean = course.trim()
        if (clean.isNotBlank()) {
            val currentCourses = institutionCourses[institution] ?: emptyList()
            if (currentCourses.none { it.equals(clean, ignoreCase = true) }) {
                institutionCourses = institutionCourses + (institution to (currentCourses + clean))
                saveAcademicCatalog()
            }
        }
    }

    fun removeCourseFromInstitution(institution: String, course: String): Boolean {
        if (isCourseInUse(institution, course)) return false
        val currentCourses = institutionCourses[institution] ?: emptyList()
        institutionCourses = institutionCourses + (institution to currentCourses.filter { it != course })
        institutionCourseDisciplines = institutionCourseDisciplines.minus("$institution::$course")
        disciplineSchedules = disciplineSchedules.filterKeys { !it.startsWith("$institution::$course::") }
        saveAcademicCatalog()
        return true
    }

    fun addDisciplineToInstitutionCourse(institution: String, course: String, discipline: String, dateTime: String = "01-07-2025 10:00") {
        val clean = discipline.trim()
        if (clean.isNotBlank()) {
            val key = "$institution::$course"
            val currentDiscs = institutionCourseDisciplines[key] ?: emptyList()
            if (currentDiscs.none { it.equals(clean, ignoreCase = true) }) {
                institutionCourseDisciplines = institutionCourseDisciplines + (key to (currentDiscs + clean))
            }
            val schedKey = "$institution::$course::$clean"
            if (!disciplineSchedules.containsKey(schedKey)) {
                disciplineSchedules = disciplineSchedules + (schedKey to dateTime)
            }
            if (configuredDisciplines.none { it.equals(clean, ignoreCase = true) }) {
                configuredDisciplines = configuredDisciplines + clean
            }
            saveAcademicCatalog()

            // Propagar automaticamente a nova disciplina aos clientes já associados a esta instituição e curso
            val changed = mutableListOf<Client>()
            clients = clients.map { client ->
                if (client.institutions.contains(institution) &&
                    client.coursesForInstitution(institution, institutionCourses).contains(course) &&
                    client.disciplines.none { it.equals(clean, ignoreCase = true) }
                ) {
                    val updated = client.copy(disciplines = client.disciplines + clean)
                    changed.add(updated)
                    updated
                } else {
                    client
                }
            }
            persistAndSyncClientChanges(changed)
        }
    }

    fun isDisciplineInUse(inst: String, course: String, discipline: String): Boolean {
        return clients.any { client ->
            client.institutions.contains(inst) &&
                ((client.courses.isEmpty() && client.courseKeys.isEmpty()) ||
                    client.coursesForInstitution(inst, institutionCourses).contains(course)) &&
                client.disciplines.contains(discipline)
        }
    }

    fun removeDisciplineFromInstitutionCourse(institution: String, course: String, discipline: String): Boolean {
        if (isDisciplineInUse(institution, course, discipline)) return false
        val key = "$institution::$course"
        val currentDiscs = institutionCourseDisciplines[key] ?: emptyList()
        institutionCourseDisciplines = institutionCourseDisciplines + (key to currentDiscs.filter { it != discipline })
        disciplineSchedules = disciplineSchedules.minus("$institution::$course::$discipline")
        saveAcademicCatalog()
        return true
    }

    fun importCourseFromInstitution(targetInst: String, sourceInst: String, course: String) {
        val targetCourses = institutionCourses[targetInst] ?: emptyList()
        if (!targetCourses.contains(course)) {
            institutionCourses = institutionCourses + (targetInst to (targetCourses + course))
        }
        val sourceKey = "$sourceInst::$course"
        val sourceDiscs = institutionCourseDisciplines[sourceKey] ?: emptyList()
        val targetKey = "$targetInst::$course"
        institutionCourseDisciplines = institutionCourseDisciplines + (targetKey to sourceDiscs)

        sourceDiscs.forEach { disc ->
            val sourceSchedKey = "$sourceInst::$course::$disc"
            val targetSchedKey = "$targetInst::$course::$disc"
            val sched = disciplineSchedules[sourceSchedKey] ?: disciplineSchedules[disc] ?: "01-07-2025 10:00"
            disciplineSchedules = disciplineSchedules + (targetSchedKey to sched)
        }
        saveAcademicCatalog()
    }

    fun updateInstitutionName(oldName: String, newName: String) {
        val clean = newName.trim()
        if (clean.isNotBlank() && clean != oldName && configuredInstitutions.none { it.equals(clean, ignoreCase = true) }) {
            configuredInstitutions = configuredInstitutions.map { if (it == oldName) clean else it }
            val courses = institutionCourses[oldName] ?: emptyList()
            institutionCourses = institutionCourses.minus(oldName) + (clean to courses)
            val updatedDiscMap = institutionCourseDisciplines.mapKeys { (key, _) ->
                if (key.startsWith("$oldName::")) key.replaceFirst("$oldName::", "$clean::") else key
            }
            institutionCourseDisciplines = updatedDiscMap
            val updatedSchedules = disciplineSchedules.mapKeys { (key, _) ->
                if (key.startsWith("$oldName::")) key.replaceFirst("$oldName::", "$clean::") else key
            }
            disciplineSchedules = updatedSchedules
            saveAcademicCatalog()

            val changed = mutableListOf<Client>()
            clients = clients.map { client ->
                if (client.institutions.contains(oldName)) {
                    val updated = client.copy(
                        institutions = client.institutions.map { if (it == oldName) clean else it }.distinct(),
                        courseKeys = client.courseKeys.map { key ->
                            if (key.startsWith("$oldName::")) key.replaceFirst("$oldName::", "$clean::") else key
                        }.distinct()
                    )
                    changed.add(updated)
                    updated
                } else {
                    client
                }
            }
            persistAndSyncClientChanges(changed)
        }
    }

    fun updateCourseName(inst: String, oldCourse: String, newCourse: String) {
        val clean = newCourse.trim()
        if (clean.isNotBlank() && clean != oldCourse) {
            val courses = institutionCourses[inst] ?: emptyList()
            institutionCourses = institutionCourses + (inst to courses.map { if (it == oldCourse) clean else it }.distinct())
            val oldKey = "$inst::$oldCourse"
            val newKey = "$inst::$clean"
            val discs = institutionCourseDisciplines[oldKey] ?: emptyList()
            institutionCourseDisciplines = institutionCourseDisciplines.minus(oldKey) + (newKey to discs)
            val updatedSchedules = disciplineSchedules.mapKeys { (key, _) ->
                if (key.startsWith("$inst::$oldCourse::")) key.replaceFirst("$inst::$oldCourse::", "$inst::$clean::") else key
            }
            disciplineSchedules = updatedSchedules
            saveAcademicCatalog()

            val changed = mutableListOf<Client>()
            clients = clients.map { client ->
                val matchesByKey = client.courseKeys.contains(oldKey)
                val matchesLegacy = client.courseKeys.isEmpty() && client.institutions.contains(inst) && client.courses.contains(oldCourse)
                if (matchesByKey || matchesLegacy) {
                    val newKeys = client.courseKeys.map { if (it == oldKey) newKey else it }.distinct()
                    val newCourses = if (newKeys.isNotEmpty()) {
                        newKeys.map { it.substringAfter("::") }.distinct()
                    } else {
                        client.courses.map { if (it == oldCourse) clean else it }.distinct()
                    }
                    val updated = client.copy(
                        courses = newCourses,
                        courseKeys = newKeys
                    )
                    changed.add(updated)
                    updated
                } else {
                    client
                }
            }
            persistAndSyncClientChanges(changed)
        }
    }

    fun updateDisciplineDetails(inst: String, course: String, oldDisc: String, newDisc: String, newDateTime: String) {
        val clean = newDisc.trim()
        if (clean.isNotBlank()) {
            val key = "$inst::$course"
            val discs = institutionCourseDisciplines[key] ?: emptyList()
            institutionCourseDisciplines = institutionCourseDisciplines + (key to discs.map { if (it == oldDisc) clean else it }.distinct())
            val oldSchedKey = "$inst::$course::$oldDisc"
            val newSchedKey = "$inst::$course::$clean"
            disciplineSchedules = disciplineSchedules.minus(oldSchedKey) + (newSchedKey to newDateTime)
            if (oldDisc != clean) {
                configuredDisciplines = (configuredDisciplines.map { if (it == oldDisc) clean else it }).distinct()
            }
            saveAcademicCatalog()

            if (oldDisc != clean) {
                val changed = mutableListOf<Client>()
                clients = clients.map { client ->
                    if (client.institutions.contains(inst) &&
                        ((client.courses.isEmpty() && client.courseKeys.isEmpty()) ||
                            client.coursesForInstitution(inst, institutionCourses).contains(course)) &&
                        client.disciplines.contains(oldDisc)
                    ) {
                        val updated = client.copy(
                            disciplines = client.disciplines.map { if (it == oldDisc) clean else it }.distinct()
                        )
                        changed.add(updated)
                        updated
                    } else {
                        client
                    }
                }
                persistAndSyncClientChanges(changed)
            }
        }
    }

    fun addClient(client: Client) {
        clients = clients + client
        addLog("Novo cliente adicionado: ${client.name} (Instituições: ${client.institutions.joinToString(", ")})")
        viewModelScope.launch(Dispatchers.IO) {
            clientRepository.insertClient(client)
        }
        scheduleChangeTriggeredBackup()
    }

    data class PendingAutoSendPrompt(
        val clientId: Int,
        val clientName: String,
        val reasonText: String,
        val messageIds: List<String>
    )

    var pendingAutoSendPrompt by mutableStateOf<PendingAutoSendPrompt?>(null)
        private set

    fun confirmAutoSendPendingForClient() {
        val prompt = pendingAutoSendPrompt ?: return
        pendingAutoSendPrompt = null
        resendUndeliveredMessages(clientId = prompt.clientId)
    }

    fun dismissAutoSendPendingPrompt() {
        pendingAutoSendPrompt = null
    }

    fun createPendingMessagesForNoPhone(
        clientIds: List<Int>,
        text: String,
        scheduledTimestamp: Long,
        institutions: List<String>,
        discipline: String,
        routes: List<Route>,
        encrypt: Boolean,
        batchId: String = java.util.UUID.randomUUID().toString()
    ) {
        if (clientIds.isEmpty()) return
        val chosenRoutes = routes.distinct().ifEmpty { listOf(Route.SIM) }
        val discList = discipline.split(",").map { it.trim() }.filter { it.isNotBlank() && it != "Geral" }
        val nowMs = System.currentTimeMillis()
        val effectiveTs = if (scheduledTimestamp > nowMs) scheduledTimestamp else nowMs
        val created = mutableListOf<Message>()
        clientIds.forEach { cid ->
            chosenRoutes.forEach { r ->
                val actualRoute = if (encrypt && r == Route.APP_DIRETO) Route.DIRECT_ENCRYPTED else r
                created.add(
                    Message(
                        id = "pend_${java.util.UUID.randomUUID()}",
                        clientId = cid,
                        text = text,
                        sentByOperator = true,
                        timestamp = effectiveTs,
                        route = actualRoute,
                        delivered = false,
                        batchId = batchId,
                        disciplines = discList,
                        institutions = institutions
                    )
                )
            }
        }
        messages = messages + created
        addLog("Criadas ${created.size} mensagem(ns) em Pendentes para ${clientIds.size} cliente(s) sem número.")
        viewModelScope.launch(Dispatchers.IO) {
            messageRepository.insertAll(created)
        }
        scheduleChangeTriggeredBackup()
    }

    fun updateClient(updated: Client) {
        val previous = clients.find { it.id == updated.id }
        clients = clients.map { if (it.id == updated.id) updated else it }
        addLog("Dados do cliente atualizados: ${updated.name} (Total: ${String.format("%.2f MT", updated.amountDue)}, Pago: ${String.format("%.2f MT", updated.totalPaid)})")
        val phoneAdded = previous != null && previous.phones.isEmpty() && updated.phones.isNotEmpty()
        val justPaired = previous != null && previous.link == null && updated.link != null
        if (isOperatorMode && (phoneAdded || justPaired)) {
            val pendingIds = messages
                .filter { it.clientId == updated.id && it.sentByOperator && !it.delivered }
                .map { it.id }
            if (pendingIds.isNotEmpty()) {
                val reason = when {
                    phoneAdded && justPaired -> "O cliente ${updated.name} foi emparelhado e recebeu o número ${updated.phones.first().number}"
                    phoneAdded -> "Adicionou o número ${updated.phones.first().number} ao cliente ${updated.name}"
                    else -> "O cliente ${updated.name} acabou de se emparelhar"
                }
                pendingAutoSendPrompt = PendingAutoSendPrompt(
                    clientId = updated.id,
                    clientName = updated.name,
                    reasonText = reason,
                    messageIds = pendingIds
                )
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            clientRepository.insertClient(updated)
            try {
                val firestore = com.google.firebase.firestore.FirebaseFirestore.getInstance()
                val map = mapOf(
                    "id" to updated.id,
                    "name" to updated.name,
                    "amountDue" to updated.amountDue,
                    "amountPaid" to updated.totalPaid,
                    "pairingSmsCode" to updated.pairingSmsCode,
                    "active" to updated.active,
                    "updatedAt" to System.currentTimeMillis()
                )
                firestore.collection("clients").document(updated.id.toString()).set(map, com.google.firebase.firestore.SetOptions.merge())
                updated.link?.let { activeLink ->
                    firestore.collection("channels").document(activeLink.channel)
                        .update("clientProfile", buildChannelProfileMap(updated))
                }
            } catch (e: Exception) {
                Log.w("MainViewModel", "Failed updating client ${updated.id} in Firestore", e)
            }
        }
        scheduleChangeTriggeredBackup()
    }

    fun deleteClient(clientId: Int) {
        val client = clients.find { it.id == clientId }
        if (client != null && (client.link != null || client.pendingInvite != null)) {
            unlinkClientDevice(clientId)
        }
        clients = clients.filter { it.id != clientId }
        client?.let { addLog("Cliente eliminado: ${it.name}") }
        viewModelScope.launch(Dispatchers.IO) {
            clientRepository.deleteClient(clientId)
        }
        scheduleChangeTriggeredBackup()
    }

    fun setClientActive(clientId: Int, active: Boolean) {
        val client = clients.find { it.id == clientId } ?: return
        if (client.active == active) return
        updateClient(client.copy(active = active))
        addLog(
            if (active) "Cliente ativado: ${client.name}"
            else "Cliente desativado (devolução): ${client.name}"
        )
    }

    fun addClientPayment(
        clientId: Int,
        amount: Double,
        comment: String = "",
        sendSms: Boolean = false,
        routes: List<Route> = listOf(Route.SIM),
        courseKey: String? = null
    ) {
        val client = clients.find { it.id == clientId } ?: return
        val isRefund = !client.active
        val normalizedAmount = if (isRefund) {
            if (client.totalPaid <= 0.001) {
                addLog("Cliente desativado (${client.name}) já tem Total Pago 0,00 MT; não é necessário registar devolução.")
                return
            }
            -minOf(amount, client.totalPaid)
        } else {
            amount
        }

        val installment = PaymentInstallment(
            id = System.currentTimeMillis().toString(),
            amount = normalizedAmount,
            timestamp = System.currentTimeMillis(),
            comment = comment,
            courseKey = courseKey
        )
        val updatedPayments = client.payments + installment
        val newTotalPaid = maxOf(0.0, updatedPayments.sumOf { it.amount })
        val updatedClient = client.copy(
            payments = updatedPayments,
            amountPaid = newTotalPaid
        )
        updateClient(updatedClient)

        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
        val dateStr = sdf.format(Date(installment.timestamp))
        val commentNote = if (comment.isNotBlank()) " (Obs: $comment)" else ""

        val logMsg = if (isRefund) {
            "Devolução de ${formatCurrency(-normalizedAmount)} registada para ${client.name} em $dateStr$commentNote. (Total Pago restante: ${formatCurrency(updatedClient.totalPaid)})"
        } else {
            "Prestação de ${formatCurrency(amount)} registada para ${client.name} em $dateStr$commentNote. (Total Pago: ${formatCurrency(updatedClient.totalPaid)}, Por Pagar: ${formatCurrency(updatedClient.outstanding())})"
        }
        addLog(logMsg)

        if (sendSms) {
            val phoneList = updatedClient.phones
            if (phoneList.isEmpty() || phoneList.first().number.isBlank()) {
                addLog("⚠️ Não foi possível enviar comprovativo por SMS para ${client.name}: cliente sem número de telemóvel registado.")
            } else if (routes.isEmpty()) {
                addLog("⚠️ Não foi possível enviar comprovativo para ${client.name}: nenhuma rota de envio selecionada.")
            } else {
                val phone = phoneList.first().number
                val smsContent = if (isRefund) {
                    "Comprovativo de Devolução - ${client.name}:\nValor Devolvido: ${formatCurrency(-normalizedAmount)}$commentNote\nData/Hora: $dateStr\nTotal Pago Restante: ${formatCurrency(updatedClient.totalPaid)}"
                } else {
                    "Comprovativo de Pagamento - ${client.name}:\nValor Prestação: ${formatCurrency(amount)}$commentNote\nData/Hora: $dateStr\nTotal Contratado: ${formatCurrency(client.amountDue)}\nTotal Pago: ${formatCurrency(updatedClient.totalPaid)}\nValor Por Pagar: ${formatCurrency(updatedClient.outstanding())}"
                }
                routes.forEach { route ->
                    sendMessage(clientId, smsContent, route)
                    addLog("Pedido de envio de comprovativo registado para $phone (${client.name}) [Rota: $route]")
                }
            }
        }
    }

    fun updateClientPaymentInstallment(clientId: Int, installmentId: String, newAmount: Double, comment: String = "") {
        val client = clients.find { it.id == clientId } ?: return
        val updatedPayments = client.payments.map {
            if (it.id == installmentId) it.copy(amount = newAmount, comment = comment) else it
        }
        val updatedClient = client.copy(
            payments = updatedPayments,
            amountPaid = updatedPayments.sumOf { it.amount }
        )
        updateClient(updatedClient)
        addLog("Prestação do cliente ${client.name} atualizada para ${formatCurrency(newAmount)}.")
    }

    fun deleteClientPaymentInstallment(clientId: Int, installmentId: String) {
        val client = clients.find { it.id == clientId } ?: return
        val removedPayment = client.payments.find { it.id == installmentId }
        val updatedPayments = client.payments.filter { it.id != installmentId }
        val updatedClient = client.copy(
            payments = updatedPayments,
            amountPaid = updatedPayments.sumOf { it.amount }
        )
        updateClient(updatedClient)
        removedPayment?.let {
            addLog("Prestação de ${formatCurrency(it.amount)} eliminada para o cliente ${client.name}.")
        }
    }

    fun sendMessage(
        clientId: Int,
        text: String,
        route: Route,
        encrypt: Boolean = false,
        targetPhone: String? = null,
        retryOfMessageId: String? = null,
        batchId: String? = null,
        disciplines: List<String> = emptyList(),
        institutions: List<String> = emptyList(),
        forwardToUnlocked: Boolean = false,
        onResult: ((Boolean) -> Unit)? = null
    ) {
        val msgId = UUID.randomUUID().toString()
        val client = clients.find { it.id == clientId }
        val link = client?.link
        val isReceipt = text.startsWith("Comprovativo de Pagamento")
        if (isReceipt) {
            val existingReceipts = messages.filter { it.clientId == clientId && it.text.startsWith("Comprovativo de Pagamento") }
            existingReceipts.forEach { oldMsg ->
                messages = messages.filter { it.id != oldMsg.id }
                viewModelScope.launch(Dispatchers.IO) {
                    messageRepository.deleteMessage(oldMsg.id)
                    if (link != null) {
                        try {
                            FirebaseFirestore.getInstance()
                                .collection("channels")
                                .document(link.channel)
                                .collection("messages")
                                .document(oldMsg.id)
                                .delete()
                                .await()
                        } catch (e: Exception) {
                            Log.w("MainViewModel", "Failed deleting expired receipt message ${oldMsg.id}", e)
                        }
                    }
                }
            }
        }

        val isSmsLikeRoute = route == Route.SIM ||
            route == Route.TWILIO ||
            route == Route.VONAGE ||
            route == Route.MESSAGE_BIRD
        val smsTargets = if (isSmsLikeRoute) {
            com.mattaatta.model.SmsRecipientPolicy.resolveTargets(
                phones = client?.phones.orEmpty(),
                requestedEncrypt = encrypt,
                explicitTargetPhone = targetPhone
            )
        } else {
            emptyList()
        }
        val shouldEncrypt = if (isSmsLikeRoute) {
            smsTargets.any { it.encrypt }
        } else {
            encrypt || route == Route.DIRECT_ENCRYPTED
        }
        val actualRoute = if (shouldEncrypt && route == Route.APP_DIRETO) Route.DIRECT_ENCRYPTED else route

        var encryptionFailed = false
        val actualText = if (shouldEncrypt) {
            if (link == null) {
                addLog("Envio pendente: cliente ${client?.name ?: "#$clientId"} não está emparelhado (E2EE).")
                encryptionFailed = true
                text
            } else {
                val encrypted = E2eeCrypto.encrypt(text, link.key)
                if (encrypted == null) {
                    addLog("Envio pendente: falha ao cifrar mensagem ponta-a-ponta para ${client?.name ?: "#$clientId"}.")
                    encryptionFailed = true
                    text
                } else {
                    encrypted
                }
            }
        } else {
            text
        }

        val existingOriginal = retryOfMessageId?.let { origId -> messages.find { it.id == origId } }
        val resolvedDisciplines = disciplines.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        val resolvedInstitutions = institutions.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        val msg = existingOriginal ?: Message(
            id = msgId,
            clientId = clientId,
            text = actualText,
            sentByOperator = true,
            timestamp = System.currentTimeMillis(),
            route = actualRoute,
            delivered = false,
            retryOfMessageId = retryOfMessageId,
            batchId = batchId,
            disciplines = resolvedDisciplines,
            institutions = resolvedInstitutions
        )
        val effectiveMsgId = msg.id
        if (existingOriginal == null) {
            messages = listOf(msg) + messages
            scheduleChangeTriggeredBackup()
        }

        if (encryptionFailed) {
            viewModelScope.launch(Dispatchers.IO) {
                if (existingOriginal == null) {
                    messageRepository.insertMessage(msg)
                }
            }
            onResult?.invoke(false)
            return
        }

        viewModelScope.launch(Dispatchers.IO) {
            if (existingOriginal == null) {
                messageRepository.insertMessage(msg)
            }

            val unlockedForwardPhones = if (forwardToUnlocked) {
                client?.phones
                    ?.filter { !it.encrypted && it.number.isNotBlank() }
                    ?.map { it.number }
                    ?.distinct()
                    .orEmpty()
            } else {
                emptyList()
            }

            val dispatchStatus: com.mattaatta.model.DeliveryStatus = when (actualRoute) {
                Route.DIRECT_ENCRYPTED -> {
                    if (link == null) {
                        com.mattaatta.model.DeliveryStatus.FAILED
                    } else if (pushToChannel(link.channel, effectiveMsgId, cipher = actualText, text = null, route = actualRoute, forwardToUnlockedPhones = unlockedForwardPhones)) {
                        watchAppMessageDeliveryAck(link.channel, effectiveMsgId)
                        com.mattaatta.model.DeliveryStatus.SENT
                    } else {
                        com.mattaatta.model.DeliveryStatus.FAILED
                    }
                }
                Route.APP_DIRETO -> {
                    if (link == null) {
                        withContext(Dispatchers.Main) {
                            addLog("Envio App Direto falhou: cliente ${client?.name ?: "#$clientId"} não emparelhado.")
                        }
                        com.mattaatta.model.DeliveryStatus.FAILED
                    } else if (pushToChannel(link.channel, effectiveMsgId, cipher = null, text = text, route = actualRoute, forwardToUnlockedPhones = unlockedForwardPhones)) {
                        watchAppMessageDeliveryAck(link.channel, effectiveMsgId)
                        com.mattaatta.model.DeliveryStatus.SENT
                    } else {
                        com.mattaatta.model.DeliveryStatus.FAILED
                    }
                }
                Route.SIM -> {
                    if (smsTargets.isEmpty()) {
                        withContext(Dispatchers.Main) {
                            addLog("Envio via SIM falhou: cliente sem número válido.")
                        }
                        com.mattaatta.model.DeliveryStatus.FAILED
                    } else {
                        val allAccepted = smsTargets.map { target ->
                            val isPadlockedPhone = client?.phones?.any { it.number == target.phoneNumber && it.encrypted } == true
                            val wireText = if (target.encrypt) {
                                actualText
                            } else if (!isReceipt && isPadlockedPhone) {
                                com.mattaatta.tts.SmsTtsParser.tagOutgoingSms(text)
                            } else {
                                text
                            }
                            sendSmsReal(target.phoneNumber, wireText, effectiveMsgId)
                        }.all { it }
                        if (allAccepted) com.mattaatta.model.DeliveryStatus.PENDING else com.mattaatta.model.DeliveryStatus.FAILED
                    }
                }
                Route.TWILIO, Route.VONAGE, Route.MESSAGE_BIRD -> {
                    if (smsTargets.isEmpty()) {
                        withContext(Dispatchers.Main) {
                            addLog("Envio via Gateway falhou: cliente sem número válido.")
                        }
                        com.mattaatta.model.DeliveryStatus.FAILED
                    } else {
                        val allAccepted = smsTargets.map { target ->
                            val isPadlockedPhone = client?.phones?.any { it.number == target.phoneNumber && it.encrypted } == true
                            val wireText = if (target.encrypt) {
                                actualText
                            } else if (!isReceipt && isPadlockedPhone) {
                                com.mattaatta.tts.SmsTtsParser.tagOutgoingSms(text)
                            } else {
                                text
                            }
                            sendViaActiveGateway(target.phoneNumber, wireText)
                        }.all { it }
                        if (allAccepted) com.mattaatta.model.DeliveryStatus.SENT else com.mattaatta.model.DeliveryStatus.FAILED
                    }
                }
            }

            if (dispatchStatus != com.mattaatta.model.DeliveryStatus.PENDING) {
                val isDelivered = dispatchStatus == com.mattaatta.model.DeliveryStatus.DELIVERED
                val updatedMsg = if (existingOriginal != null) {
                    existingOriginal.copy(
                        delivered = isDelivered,
                        deliveryStatus = dispatchStatus,
                        route = actualRoute,
                        text = actualText
                    )
                } else {
                    msg.copy(delivered = isDelivered, deliveryStatus = dispatchStatus)
                }
                messageRepository.insertMessage(updatedMsg)
                withContext(Dispatchers.Main) {
                    messages = messages.map { if (it.id == effectiveMsgId) updatedMsg else it }
                    scheduleChangeTriggeredBackup()
                }
            }
            withContext(Dispatchers.Main) {
                onResult?.invoke(dispatchStatus != com.mattaatta.model.DeliveryStatus.FAILED)
            }
        }
    }

    fun isEncryptedMessagePayload(text: String): Boolean {
        return text.startsWith("e2e.v1.") || (text.startsWith("[ENCRYPTED_AES_GCM:") && text.endsWith("]"))
    }

    fun resolvePlainTextForResend(msgText: String, clientKey: String?): String? {
        if (!isEncryptedMessagePayload(msgText)) return msgText
        val decrypted = decryptMessageText(msgText, clientKey)
        return if (decrypted.startsWith("[Chave E2EE") || decrypted.startsWith("[Erro ao decifrar")) {
            null
        } else {
            decrypted
        }
    }

    var lastBatchResendSummary by mutableStateOf<String?>(null)
        private set

    var lastBatchResendEventId by mutableStateOf(0)
        private set

    fun resendMessages(requests: List<ResendMessageRequest>) {
        if (requests.isEmpty()) return
        var skippedCount = 0

        data class PlannedDispatch(
            val clientId: Int,
            val text: String,
            val route: Route,
            val encrypt: Boolean,
            val targetPhone: String? = null,
            val retryOfMessageId: String
        )

        val dispatches = mutableListOf<PlannedDispatch>()

        for (req in requests) {
            val client = clients.find { it.id == req.clientId }
            val uniqueRoutes = req.routes.distinct()
            if (uniqueRoutes.isEmpty()) {
                skippedCount++
                continue
            }

            val plainText = resolvePlainTextForResend(req.text, client?.link?.key)

            if (plainText == null) {
                if (!req.encrypt) {
                    skippedCount++
                    addLog("Reenvio ignorado (${client?.name ?: "#${req.clientId}"}): não foi possível decifrar a mensagem original para envio sem encriptação.")
                    continue
                }
                // Se pediu encriptação e não foi possível decifrar, evita re-encriptar ciphertext.
                skippedCount++
                addLog("Reenvio ignorado (${client?.name ?: "#${req.clientId}"}): chave E2EE indisponível para recifrar mensagem original.")
                continue
            }

            val phoneTargets = if (req.sendToAllPhones) {
                client?.phones?.map { it.number }?.filter { it.isNotBlank() }?.distinct().orEmpty()
            } else {
                req.targetPhones.filter { it.isNotBlank() }.distinct()
            }

            for (route in uniqueRoutes) {
                when (route) {
                    Route.APP_DIRETO, Route.DIRECT_ENCRYPTED -> {
                        val effectiveRoute = if (req.encrypt) Route.DIRECT_ENCRYPTED else Route.APP_DIRETO
                        dispatches.add(
                            PlannedDispatch(
                                clientId = req.clientId,
                                text = plainText,
                                route = effectiveRoute,
                                encrypt = req.encrypt,
                                retryOfMessageId = req.originalMessageId
                            )
                        )
                    }
                    Route.SIM, Route.TWILIO -> {
                        if (phoneTargets.isEmpty()) {
                            skippedCount++
                            addLog("Reenvio via $route ignorado (${client?.name ?: "#${req.clientId}"}): nenhum número de destino selecionado/registado.")
                        } else {
                            for (phone in phoneTargets) {
                                dispatches.add(
                                    PlannedDispatch(
                                        clientId = req.clientId,
                                        text = plainText,
                                        route = route,
                                        encrypt = req.encrypt,
                                        targetPhone = phone,
                                        retryOfMessageId = req.originalMessageId
                                    )
                                )
                            }
                        }
                    }
                    Route.VONAGE, Route.MESSAGE_BIRD -> {
                        skippedCount++
                        addLog("Rota $route não configurada no servidor.")
                    }
                }
            }
        }

        val finalSkipped = skippedCount
        if (dispatches.isEmpty()) {
            val summary = "Nenhum reenvio efetuado ($finalSkipped ignorado(s))."
            addLog(summary)
            lastBatchResendSummary = summary
            lastBatchResendEventId++
            return
        }

        val total = dispatches.size
        val completed = java.util.concurrent.atomic.AtomicInteger(0)
        val deliveredCount = java.util.concurrent.atomic.AtomicInteger(0)
        val failedCount = java.util.concurrent.atomic.AtomicInteger(0)

        val resendBatchId = UUID.randomUUID().toString()
        for (dispatch in dispatches) {
            sendMessage(
                clientId = dispatch.clientId,
                text = dispatch.text,
                route = dispatch.route,
                encrypt = dispatch.encrypt,
                targetPhone = dispatch.targetPhone,
                retryOfMessageId = dispatch.retryOfMessageId,
                batchId = resendBatchId,
                onResult = { ok ->
                    if (ok) deliveredCount.incrementAndGet() else failedCount.incrementAndGet()
                    if (completed.incrementAndGet() == total) {
                        val suffix = if (finalSkipped > 0) ", $finalSkipped ignorado(s)" else ""
                        val summary = "Reenvio concluído: ${deliveredCount.get()} entregue(s), ${failedCount.get()} falha(s)$suffix."
                        addLog(summary)
                        lastBatchResendSummary = summary
                        lastBatchResendEventId++
                    }
                }
            )
        }
    }

    private suspend fun pushToChannel(
        channelId: String,
        msgId: String,
        cipher: String?,
        text: String?,
        route: Route,
        forwardToUnlockedPhones: List<String> = emptyList()
    ): Boolean {
        return try {
            val nowMs = System.currentTimeMillis()
            val payload = mutableMapOf<String, Any?>(
                "id" to msgId,
                "ts" to nowMs,
                "route" to route.name,
                "sentByOperator" to true
            )
            if (forwardToUnlockedPhones.isNotEmpty()) {
                payload["forwardToUnlockedPhones"] = forwardToUnlockedPhones
            }
            if (appMsgAutoDeleteEnabled) {
                val expiryMs = com.mattaatta.tts.AutoDeleteHelper.computeExpiryMs(nowMs, appMsgAutoDeleteMinutes)
                payload["autoDeleteAtMs"] = expiryMs
                payload["autoDeleteMinutes"] = appMsgAutoDeleteMinutes
                saveAutoDeleteExpiry(msgId, expiryMs)
            }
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
            Log.e("MainViewModel", "Failed to push message to Firestore channel", e)
            withContext(Dispatchers.Main) {
                addLog("Erro ao entregar no canal do cliente: ${e.localizedMessage}")
            }
            false
        }
    }

    private suspend fun sendViaActiveGateway(phoneNumber: String, text: String): Boolean {
        val config = smsGatewayConfig
        val result = com.mattaatta.gateway.SmsGatewayManager.send(config, phoneNumber, text)
        withContext(Dispatchers.Main) {
            addLog(result.detail)
        }
        return result.ok
    }

    private suspend fun sendViaTwilioCloudFunction(phoneNumber: String, text: String): Boolean {
        return try {
            val user = FirebaseAuth.getInstance().currentUser
            if (user == null || user.isAnonymous) {
                withContext(Dispatchers.Main) {
                    addLog("Envio via Gateway falhou: operador não autenticado no Firebase.")
                }
                return false
            }
            val token = user.getIdToken(false).await()?.token
            if (token.isNullOrBlank()) {
                withContext(Dispatchers.Main) {
                    addLog("Envio via Gateway falhou: token de sessão indisponível.")
                }
                return false
            }

            val endpoint = URL("https://europe-west1-$firebaseProjectId.cloudfunctions.net/sendSms")
            val conn = (endpoint.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = 20_000
                doOutput = true
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            }

            val payload = JSONObject().apply {
                put("data", JSONObject().apply {
                    put("to", phoneNumber)
                    put("body", text)
                })
            }.toString()

            OutputStreamWriter(conn.outputStream, StandardCharsets.UTF_8).use { writer ->
                writer.write(payload)
            }

            val code = conn.responseCode
            conn.disconnect()
            if (code in 200..299) {
                withContext(Dispatchers.Main) {
                    addLog("SMS enviado com sucesso via Gateway (Twilio).")
                }
                true
            } else {
                withContext(Dispatchers.Main) {
                    addLog("Falha no Gateway Twilio (HTTP $code).")
                }
                false
            }
        } catch (e: Exception) {
            Log.e("MainViewModel", "Failed to call sendSms Cloud Function", e)
            withContext(Dispatchers.Main) {
                addLog("Erro ao contactar Gateway Twilio: ${e.localizedMessage}")
            }
            false
        }
    }

    private fun applyMessageDeliveryStatus(
        msgId: String,
        newStatus: com.mattaatta.model.DeliveryStatus,
        detailLabel: String = ""
    ) {
        val current = messages.find { it.id == msgId } ?: return
        // Never downgrade a confirmed DELIVERED message back to SENT or PENDING.
        if (current.resolvedDeliveryStatus() == com.mattaatta.model.DeliveryStatus.DELIVERED &&
            newStatus != com.mattaatta.model.DeliveryStatus.DELIVERED
        ) {
            return
        }
        val updated = current.copy(
            delivered = newStatus == com.mattaatta.model.DeliveryStatus.DELIVERED,
            deliveryStatus = newStatus
        )
        messages = messages.map { if (it.id == msgId) updated else it }
        viewModelScope.launch(Dispatchers.IO) {
            messageRepository.insertMessage(updated)
        }
        val suffix = if (detailLabel.isNotBlank()) " ($detailLabel)" else ""
        when (newStatus) {
            com.mattaatta.model.DeliveryStatus.SENT -> addLog("📤 Mensagem enviada pela rede$suffix.")
            com.mattaatta.model.DeliveryStatus.DELIVERED -> addLog("✅ Entrega confirmada$suffix.")
            com.mattaatta.model.DeliveryStatus.FAILED -> addLog("❌ Falha no envio/entrega$suffix.")
            com.mattaatta.model.DeliveryStatus.PENDING -> {}
        }
    }

    private val watchedAckMsgIds = mutableSetOf<String>()

    fun syncPendingAppDeliveryAcks() {
        if (!isOperatorMode) return
        val pendingAppMsgs = messages.filter {
            !it.delivered && (it.route == Route.APP_DIRETO || it.route == Route.DIRECT_ENCRYPTED)
        }
        for (msg in pendingAppMsgs) {
            val link = clients.find { it.id == msg.clientId }?.link ?: continue
            watchAppMessageDeliveryAck(link.channel, msg.id)
        }
    }

    private fun watchAppMessageDeliveryAck(channelId: String, msgId: String) {
        if (!watchedAckMsgIds.add(msgId)) return
        val firestore = FirebaseFirestore.getInstance()
        val docRef = firestore.collection("channels").document(channelId).collection("messages").document(msgId)
        var registration: com.google.firebase.firestore.ListenerRegistration? = null
        registration = docRef.addSnapshotListener { snap, err ->
            if (err != null) {
                Log.w("MainViewModel", "Error watching delivery ACK for $msgId", err)
                watchedAckMsgIds.remove(msgId)
                return@addSnapshotListener
            }
            val ackMs = snap?.getLong("deliveredByClientAtMs")
            if (ackMs != null && ackMs > 0L) {
                viewModelScope.launch(Dispatchers.Main) {
                    applyMessageDeliveryStatus(msgId, com.mattaatta.model.DeliveryStatus.DELIVERED, "App")
                }
                registration?.remove()
                watchedAckMsgIds.remove(msgId)
            }
        }
    }

    private fun sendSmsReal(phoneNumber: String, text: String, msgId: String = ""): Boolean {
        try {
            val context = getApplication<Application>()
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
                addLog("❌ Erro ao enviar SMS para $phoneNumber: Permissão SEND_SMS não concedida nas Definições do Android.")
                return false
            }

            val subId = selectedSimSubscriptionId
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
            }

            if (smsManager != null) {
                val parts = smsManager.divideMessage(text)
                val piFlags = android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
                fun buildPi(action: String, partIdx: Int): android.app.PendingIntent? {
                    if (msgId.isBlank()) return null
                    val intent = android.content.Intent(context, com.mattaatta.service.SmsDeliveryReceiver::class.java).apply {
                        this.action = action
                        putExtra(com.mattaatta.service.SmsDeliveryReceiver.EXTRA_MSG_ID, msgId)
                        putExtra(com.mattaatta.service.SmsDeliveryReceiver.EXTRA_PHONE_NUMBER, phoneNumber)
                    }
                    val reqCode = ("$action|$msgId|$phoneNumber|$partIdx").hashCode()
                    return android.app.PendingIntent.getBroadcast(context, reqCode, intent, piFlags)
                }

                if (parts.size > 1) {
                    val sentIntents = ArrayList(parts.indices.map { buildPi(com.mattaatta.service.SmsDeliveryReceiver.ACTION_SMS_SENT, it) })
                    val deliveryIntents = ArrayList(parts.indices.map { buildPi(com.mattaatta.service.SmsDeliveryReceiver.ACTION_SMS_DELIVERED, it) })
                    smsManager.sendMultipartTextMessage(phoneNumber, null, parts, sentIntents, deliveryIntents)
                } else {
                    smsManager.sendTextMessage(
                        phoneNumber,
                        null,
                        text,
                        buildPi(com.mattaatta.service.SmsDeliveryReceiver.ACTION_SMS_SENT, 0),
                        buildPi(com.mattaatta.service.SmsDeliveryReceiver.ACTION_SMS_DELIVERED, 0)
                    )
                }
                Log.i("MainViewModel", "SMS handed to modem for $phoneNumber using SIM ID $subId (${parts.size} part(s))")
                addLog("📤 SMS encaminhado via SIM (ID: $subId) para $phoneNumber; a aguardar confirmação da operadora.")
                return true
            } else {
                addLog("⚠️ SmsManager nulo ao tentar enviar SMS para $phoneNumber")
                return false
            }
        } catch (e: Exception) {
            Log.e("MainViewModel", "Failed to send SMS via SIM", e)
            addLog("❌ Falha ao enviar SMS para $phoneNumber: ${e.localizedMessage}")
            return false
        }
    }

    fun deleteMessage(msgId: String) {
        val target = messages.find { it.id == msgId }
        val client = target?.let { t -> clients.find { it.id == t.clientId } }
        messages = messages.filter { it.id != msgId }
        viewModelScope.launch(Dispatchers.IO) {
            messageRepository.deleteMessage(msgId)
            val channel = client?.link?.channel
            if (!channel.isNullOrBlank()) {
                try {
                    FirebaseFirestore.getInstance()
                        .collection("channels")
                        .document(channel)
                        .collection("messages")
                        .document(msgId)
                        .delete()
                        .await()
                } catch (e: Exception) {
                    Log.w("MainViewModel", "Failed to delete message $msgId from client channel", e)
                }
            }
        }
        scheduleChangeTriggeredBackup()
    }

    fun deleteMessages(msgIds: Set<String>) {
        if (msgIds.isEmpty()) return
        val clientsById = clients.associateBy { it.id }
        val channelMessagePairs = messages
            .asSequence()
            .filter { it.id in msgIds }
            .mapNotNull { msg ->
                val channel = clientsById[msg.clientId]?.link?.channel
                if (channel.isNullOrBlank()) null else channel to msg.id
            }
            .toList()
        val before = messages.size
        messages = messages.filterNot { it.id in msgIds }
        val removed = before - messages.size
        if (removed > 0) {
            addLog("$removed mensagem(ns) enviada(s) eliminada(s).")
        }
        viewModelScope.launch(Dispatchers.IO) {
            messageRepository.deleteMessages(msgIds)
            val firestore = FirebaseFirestore.getInstance()
            channelMessagePairs.groupBy({ it.first }, { it.second }).forEach { (channel, ids) ->
                try {
                    val colRef = firestore.collection("channels").document(channel).collection("messages")
                    ids.distinct().chunked(450).forEach { chunk ->
                        val batch = firestore.batch()
                        chunk.forEach { id -> batch.delete(colRef.document(id)) }
                        batch.commit().await()
                    }
                } catch (e: Exception) {
                    Log.w("MainViewModel", "Failed to batch delete messages from client channel $channel", e)
                }
            }
        }
        scheduleChangeTriggeredBackup()
    }

    fun createScheduledMessage(
        clientIds: List<Int>,
        text: String,
        scheduledTimestamp: Long,
        institutions: List<String>,
        discipline: String,
        forceNow: Boolean,
        routes: List<Route> = listOf(Route.SIM),
        encrypt: Boolean = false,
        batchId: String? = null,
        forwardToUnlocked: Boolean = false
    ) {
        updateLastEncryptEnabled(encrypt)
        if (routes.isNotEmpty()) {
            updateFavoriteRoutes(routes.toSet())
        }
        val currentTime = System.currentTimeMillis()
        val isFuture = scheduledTimestamp > currentTime && !forceNow

        val uniqueRoutes = routes.distinct()
        if (isFuture) {
            val sched = ScheduledMessage(
                id = UUID.randomUUID().toString(),
                clientIds = clientIds.distinct(),
                text = text,
                scheduledTimestamp = scheduledTimestamp,
                institutions = institutions,
                discipline = discipline,
                status = "PENDING_SCHEDULE",
                routes = uniqueRoutes,
                encrypted = encrypt
            )
            scheduledMessages = scheduledMessages + sched
            saveScheduledToPrefs()
            com.mattaatta.worker.ScheduledMessageScheduler.schedule(getApplication(), sched)
            scheduleNextDueScheduledCheck()
        } else {
            val effectiveBatchId = batchId?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString()
            val discList = discipline.split(",").map { it.trim() }.filter { it.isNotBlank() }.distinct()
            val instList = institutions.map { it.trim() }.filter { it.isNotBlank() }.distinct()
            for (cid in clientIds.distinct()) {
                val client = clients.find { it.id == cid }
                for (route in uniqueRoutes) {
                    val isSmsRoute = route == Route.SIM || route == Route.TWILIO || route == Route.VONAGE || route == Route.MESSAGE_BIRD
                    if (isSmsRoute && client != null) {
                        val targets = com.mattaatta.model.PhoneTargetResolver.resolveSmsDispatchTargets(client.phones, encrypt)
                        if (targets.isEmpty()) {
                            addLog("Envio SMS ignorado: ${client.name} não tem número de telefone registado.")
                            continue
                        }
                        targets.forEach { target ->
                            sendMessage(
                                clientId = cid,
                                text = text,
                                route = route,
                                encrypt = target.encrypt,
                                targetPhone = target.number,
                                batchId = effectiveBatchId,
                                disciplines = discList,
                                institutions = instList
                            )
                        }
                    } else {
                        sendMessage(
                            clientId = cid,
                            text = text,
                            route = route,
                            encrypt = encrypt,
                            batchId = effectiveBatchId,
                            disciplines = discList,
                            institutions = instList,
                            forwardToUnlocked = forwardToUnlocked
                        )
                    }
                }
            }
        }
    }

    fun sendScheduledNow(scheduledId: String) {
        val sched = scheduledMessages.find { it.id == scheduledId } ?: return
        val routesToUse = sched.routes.ifEmpty { listOf(Route.SIM) }
        val batchId = UUID.randomUUID().toString()
        val discList = sched.discipline.split(",").map { it.trim() }.filter { it.isNotBlank() }.distinct()
        val instList = sched.institutions.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        for (cid in sched.clientIds) {
            val client = clients.find { it.id == cid }
            for (route in routesToUse) {
                val isSmsRoute = route == Route.SIM || route == Route.TWILIO || route == Route.VONAGE || route == Route.MESSAGE_BIRD
                if (isSmsRoute && client != null) {
                    val targets = com.mattaatta.model.PhoneTargetResolver.resolveSmsDispatchTargets(client.phones, sched.encrypted)
                    if (targets.isEmpty()) {
                        addLog("Envio agendado SMS ignorado: ${client.name} não tem número de telefone registado.")
                        continue
                    }
                    targets.forEach { target ->
                        sendMessage(
                            clientId = cid,
                            text = sched.text,
                            route = route,
                            encrypt = target.encrypt,
                            targetPhone = target.number,
                            batchId = batchId,
                            disciplines = discList,
                            institutions = instList
                        )
                    }
                } else {
                    sendMessage(
                        clientId = cid,
                        text = sched.text,
                        route = route,
                        encrypt = sched.encrypted,
                        batchId = batchId,
                        disciplines = discList,
                        institutions = instList
                    )
                }
            }
        }
        scheduledMessages = scheduledMessages.filter { it.id != scheduledId }
        saveScheduledToPrefs()
        com.mattaatta.worker.ScheduledMessageScheduler.cancel(getApplication(), scheduledId)
        scheduleNextDueScheduledCheck()
    }

    fun deleteScheduledMessage(scheduledId: String) {
        scheduledMessages = scheduledMessages.filter { it.id != scheduledId }
        saveScheduledToPrefs()
        com.mattaatta.worker.ScheduledMessageScheduler.cancel(getApplication(), scheduledId)
        scheduleNextDueScheduledCheck()
    }

    fun deleteScheduledMessages(scheduledIds: Set<String>) {
        if (scheduledIds.isEmpty()) return
        val before = scheduledMessages.size
        scheduledMessages = scheduledMessages.filterNot { it.id in scheduledIds }
        val removed = before - scheduledMessages.size
        if (removed > 0) {
            scheduledIds.forEach { id ->
                com.mattaatta.worker.ScheduledMessageScheduler.cancel(getApplication(), id)
            }
            saveScheduledToPrefs()
            scheduleNextDueScheduledCheck()
            addLog("$removed mensagem(ns) agendada(s) cancelada(s) e eliminada(s).")
        }
    }

    private var scheduledCheckJob: kotlinx.coroutines.Job? = null

    fun checkAndDispatchDueScheduledMessages() {
        if (!isOperatorMode) return
        // Re-sincroniza com prefs caso o ScheduledMessageWorker já tenha enviado alguma em segundo plano
        val saved = loadScheduledFromPrefs()
        if (saved.map { it.id }.toSet() != scheduledMessages.map { it.id }.toSet()) {
            scheduledMessages = saved
            viewModelScope.launch(Dispatchers.IO) {
                val latestMsgs = messageRepository.getAllMessages()
                withContext(Dispatchers.Main) {
                    messages = latestMsgs
                }
            }
        }
        val now = System.currentTimeMillis()
        val due = scheduledMessages.filter { it.scheduledTimestamp <= now }
        due.forEach { sched ->
            sendScheduledNow(sched.id)
        }
        scheduleNextDueScheduledCheck()
    }

    private fun scheduleNextDueScheduledCheck() {
        scheduledCheckJob?.cancel()
        if (!isOperatorMode || scheduledMessages.isEmpty()) return
        val now = System.currentTimeMillis()
        val nextTs = scheduledMessages.minOfOrNull { it.scheduledTimestamp } ?: return
        val delayMs = (nextTs - now).coerceIn(1_000L, 30_000L)
        scheduledCheckJob = viewModelScope.launch {
            delay(delayMs)
            checkAndDispatchDueScheduledMessages()
        }
    }

    var isOperatorMode by mutableStateOf(prefs.getBoolean("operator_logged_in", false))
        private set

    fun toggleAppMode() {
        isOperatorMode = !isOperatorMode
        addLog("Modo de Aplicação alterado para: ${if (isOperatorMode) "Operador" else "Cliente"}")
    }

    var missingPhoneReminderDays by mutableStateOf(
        prefs.getInt(
            com.mattaatta.worker.MissingPhoneReminderHelper.PREF_DAYS,
            com.mattaatta.worker.MissingPhoneReminderHelper.DEFAULT_DAYS
        )
    )
        private set

    var pendingOpenNoPhoneFilter by mutableStateOf(false)
        private set

    fun requestOpenNoPhoneFilter() {
        navigateTo(Screen.CLIENTS)
        pendingOpenNoPhoneFilter = true
    }

    fun consumeOpenNoPhoneFilter() {
        pendingOpenNoPhoneFilter = false
    }

    fun updateMissingPhoneReminderDays(days: Int) {
        val normalized = if (days <= 0) 0 else com.mattaatta.worker.MissingPhoneReminderHelper.clampDays(days)
        missingPhoneReminderDays = normalized
        prefs.edit()
            .putInt(com.mattaatta.worker.MissingPhoneReminderHelper.PREF_DAYS, normalized)
            .apply()
        val appContext = getApplication<Application>()
        if (normalized > 0) {
            com.mattaatta.worker.MissingPhoneReminderScheduler.schedule(appContext, normalized)
            addLog("Lembrete de números pendentes ativado: a cada $normalized dia(s).")
        } else {
            com.mattaatta.worker.MissingPhoneReminderScheduler.cancel(appContext)
            addLog("Lembrete de números pendentes desativado.")
        }
    }

    fun getClientsWithoutPhone(): List<Client> {
        return clients.filter { it.active && it.phones.isEmpty() }
    }

    fun getUndeliveredEncryptedMessages(): List<Message> {
        return messages.filter { it.route == Route.DIRECT_ENCRYPTED && !it.delivered }
    }

    fun getUndeliveredMessages(): List<Message> {
        return messages.filter { it.sentByOperator && !it.delivered }
    }

    var isResendingUndeliveredEncrypted by mutableStateOf(false)
        private set

    var lastResendSummary by mutableStateOf<String?>(null)
        private set

    fun resendUndeliveredEncryptedMessages(clientId: Int? = null) {
        resendUndeliveredMessages(clientId = clientId, encryptedOnly = true)
    }

    fun resendUndeliveredMessages(
        messageId: String? = null,
        clientId: Int? = null,
        encryptedOnly: Boolean = false
    ) {
        if (isResendingUndeliveredEncrypted) return
        val baseList = if (encryptedOnly) getUndeliveredEncryptedMessages() else getUndeliveredMessages()
        val targetMsgs = when {
            messageId != null -> baseList.filter { it.id == messageId }
            clientId != null -> baseList.filter { it.clientId == clientId }
            else -> baseList
        }
        if (targetMsgs.isEmpty()) return

        isResendingUndeliveredEncrypted = true
        lastResendSummary = null
        viewModelScope.launch(Dispatchers.IO) {
            var succeeded = 0
            var failed = 0
            try {
                for (msg in targetMsgs) {
                    val client = clients.find { it.id == msg.clientId }
                    val clientLabel = client?.name ?: "Cliente #${msg.clientId}"
                    val phoneNum = client?.phones?.firstOrNull()?.number
                    var textToPersist = msg.text

                    val resendStatus: com.mattaatta.model.DeliveryStatus = when (msg.route) {
                        Route.DIRECT_ENCRYPTED -> {
                            val link = client?.link
                            if (link == null) {
                                withContext(Dispatchers.Main) {
                                    addLog("Reenvio falhou ($clientLabel): cliente não está emparelhado (E2EE).")
                                }
                                com.mattaatta.model.DeliveryStatus.FAILED
                            } else {
                                val cipherToSend = if (msg.text.startsWith("e2e.v1.")) {
                                    msg.text
                                } else {
                                    val plainText = resolvePlainTextForResend(msg.text, link.key)
                                    if (plainText == null) {
                                        withContext(Dispatchers.Main) {
                                            addLog("Reenvio falhou ($clientLabel): não foi possível decifrar a mensagem original.")
                                        }
                                        null
                                    } else {
                                        E2eeCrypto.encrypt(plainText, link.key).also {
                                            if (it == null) {
                                                withContext(Dispatchers.Main) {
                                                    addLog("Reenvio falhou ($clientLabel): erro ao cifrar mensagem ponta-a-ponta.")
                                                }
                                            }
                                        }
                                    }
                                }
                                if (cipherToSend == null) {
                                    com.mattaatta.model.DeliveryStatus.FAILED
                                } else {
                                    textToPersist = cipherToSend
                                    if (pushToChannel(
                                            channelId = link.channel,
                                            msgId = msg.id,
                                            cipher = cipherToSend,
                                            text = null,
                                            route = Route.DIRECT_ENCRYPTED
                                        )
                                    ) {
                                        watchAppMessageDeliveryAck(link.channel, msg.id)
                                        com.mattaatta.model.DeliveryStatus.SENT
                                    } else {
                                        com.mattaatta.model.DeliveryStatus.FAILED
                                    }
                                }
                            }
                        }
                        Route.APP_DIRETO -> {
                            val link = client?.link
                            if (link == null) {
                                withContext(Dispatchers.Main) {
                                    addLog("Reenvio App falhou ($clientLabel): cliente não emparelhado.")
                                }
                                com.mattaatta.model.DeliveryStatus.FAILED
                            } else if (pushToChannel(
                                    channelId = link.channel,
                                    msgId = msg.id,
                                    cipher = null,
                                    text = msg.text,
                                    route = Route.APP_DIRETO
                                )
                            ) {
                                watchAppMessageDeliveryAck(link.channel, msg.id)
                                com.mattaatta.model.DeliveryStatus.SENT
                            } else {
                                com.mattaatta.model.DeliveryStatus.FAILED
                            }
                        }
                        Route.SIM -> {
                            if (phoneNum.isNullOrBlank()) {
                                withContext(Dispatchers.Main) {
                                    addLog("Reenvio via SIM falhou ($clientLabel): cliente sem número válido.")
                                }
                                com.mattaatta.model.DeliveryStatus.FAILED
                            } else if (sendSmsReal(phoneNum, msg.text, msgId = msg.id)) {
                                com.mattaatta.model.DeliveryStatus.PENDING
                            } else {
                                com.mattaatta.model.DeliveryStatus.FAILED
                            }
                        }
                        Route.TWILIO, Route.VONAGE, Route.MESSAGE_BIRD -> {
                            if (phoneNum.isNullOrBlank()) {
                                withContext(Dispatchers.Main) {
                                    addLog("Reenvio via Gateway falhou ($clientLabel): cliente sem número válido.")
                                }
                                com.mattaatta.model.DeliveryStatus.FAILED
                            } else if (sendViaActiveGateway(phoneNum, msg.text)) {
                                com.mattaatta.model.DeliveryStatus.SENT
                            } else {
                                com.mattaatta.model.DeliveryStatus.FAILED
                            }
                        }
                    }

                    val updatedMsg = msg.copy(
                        text = textToPersist,
                        delivered = resendStatus == com.mattaatta.model.DeliveryStatus.DELIVERED,
                        deliveryStatus = resendStatus
                    )
                    messageRepository.insertMessage(updatedMsg)
                    withContext(Dispatchers.Main) {
                        messages = messages.map { if (it.id == msg.id) updatedMsg else it }
                    }
                    if (resendStatus != com.mattaatta.model.DeliveryStatus.FAILED) {
                        succeeded++
                        withContext(Dispatchers.Main) {
                            val label = if (resendStatus == com.mattaatta.model.DeliveryStatus.PENDING) {
                                "encaminhado; a aguardar confirmação da operadora"
                            } else {
                                "enviado; a aguardar confirmação de entrega"
                            }
                            addLog("Reenvio (${msg.route}) para $clientLabel: $label.")
                        }
                    } else {
                        failed++
                        withContext(Dispatchers.Main) {
                            addLog("Reenvio falhou (${msg.route}) para $clientLabel.")
                        }
                    }
                }
            } finally {
                val summary = "Reenvio concluído: $succeeded encaminhada(s), $failed falha(s)."
                withContext(Dispatchers.Main) {
                    isResendingUndeliveredEncrypted = false
                    lastResendSummary = summary
                    addLog(summary)
                }
            }
        }
    }

    fun addPhonesAndSendMessage(clientId: Int, newPhones: List<Phone>, messageText: String, route: Route) {
        val client = clients.find { it.id == clientId } ?: return
        val updatedClient = client.copy(phones = client.phones + newPhones)
        updateClient(updatedClient)
        addLog("Novo(s) número(s) associado(s) a ${client.name}: ${newPhones.joinToString(", ") { it.number }}")

        // Send message to newly associated numbers
        sendMessage(clientId, messageText, route)
    }

    var autoRetryPendingEnabled by mutableStateOf(
        prefs.getBoolean(com.mattaatta.worker.PendingRetryPolicy.KEY_ENABLED, false)
    )
        private set

    var autoRetryPendingIntervalMinutes by mutableStateOf(
        com.mattaatta.worker.PendingRetryPolicy.coerceInterval(
            prefs.getInt(
                com.mattaatta.worker.PendingRetryPolicy.KEY_INTERVAL_MINUTES,
                com.mattaatta.worker.PendingRetryPolicy.DEFAULT_INTERVAL_MINUTES
            )
        )
    )
        private set

    var autoRetryPendingMaxAttempts by mutableStateOf(
        com.mattaatta.worker.PendingRetryPolicy.coerceMaxAttempts(
            prefs.getInt(
                com.mattaatta.worker.PendingRetryPolicy.KEY_MAX_ATTEMPTS,
                com.mattaatta.worker.PendingRetryPolicy.DEFAULT_MAX_ATTEMPTS
            )
        )
    )
        private set

    fun updateAutoRetryPendingEnabled(enabled: Boolean) {
        autoRetryPendingEnabled = enabled
        prefs.edit().putBoolean(com.mattaatta.worker.PendingRetryPolicy.KEY_ENABLED, enabled).apply()
        if (enabled && isOperatorMode) {
            com.mattaatta.worker.PendingMessageRetryScheduler.schedule(
                getApplication(),
                autoRetryPendingIntervalMinutes
            )
            addLog("Reenvio automático ativado (a cada ${autoRetryPendingIntervalMinutes} min, até ${autoRetryPendingMaxAttempts} tentativa(s)).")
        } else {
            com.mattaatta.worker.PendingMessageRetryScheduler.cancel(getApplication())
            if (!enabled) addLog("Reenvio automático desativado.")
        }
    }

    fun updateAutoRetryPendingIntervalMinutes(minutes: Int) {
        val safe = com.mattaatta.worker.PendingRetryPolicy.coerceInterval(minutes)
        autoRetryPendingIntervalMinutes = safe
        prefs.edit().putInt(com.mattaatta.worker.PendingRetryPolicy.KEY_INTERVAL_MINUTES, safe).apply()
        if (autoRetryPendingEnabled && isOperatorMode) {
            com.mattaatta.worker.PendingMessageRetryScheduler.schedule(getApplication(), safe)
        }
    }

    fun updateAutoRetryPendingMaxAttempts(maxAttempts: Int) {
        val safe = com.mattaatta.worker.PendingRetryPolicy.coerceMaxAttempts(maxAttempts)
        autoRetryPendingMaxAttempts = safe
        prefs.edit().putInt(com.mattaatta.worker.PendingRetryPolicy.KEY_MAX_ATTEMPTS, safe).apply()
    }

    var autoCloudBackupEnabled by mutableStateOf(prefs.getBoolean("auto_cloud_backup_enabled", false))
        private set

    var autoBackupIntervalDays by mutableStateOf(
        prefs.getInt("auto_backup_interval_days", 1)
            .coerceIn(com.mattaatta.worker.BackupScheduleHelper.MIN_DAYS, com.mattaatta.worker.BackupScheduleHelper.MAX_DAYS)
    )
        private set

    var autoBackupHour by mutableStateOf(prefs.getInt("auto_backup_hour", 22).coerceIn(0, 23))
        private set

    var autoBackupMinute by mutableStateOf(prefs.getInt("auto_backup_minute", 0).coerceIn(0, 59))
        private set

    var autoBackupOnChangeEnabled by mutableStateOf(prefs.getBoolean("auto_backup_on_change_enabled", true))
        private set

    var lastCloudBackupAtMs by mutableStateOf(prefs.getLong("last_cloud_backup_at_ms", 0L))
        private set

    var isBackupBusy by mutableStateOf(false)
        private set

    var backupStatusMessage by mutableStateOf<String?>(null)
        private set

    private var changeBackupJob: kotlinx.coroutines.Job? = null

    private fun reschedulePeriodicCloudBackup() {
        if (autoCloudBackupEnabled) {
            com.mattaatta.worker.CloudBackupScheduler.schedule(
                context = getApplication(),
                intervalDays = autoBackupIntervalDays,
                hour = autoBackupHour,
                minute = autoBackupMinute
            )
        } else {
            com.mattaatta.worker.CloudBackupScheduler.cancel(getApplication())
        }
    }

    private fun scheduleChangeTriggeredBackup() {
        if (!autoCloudBackupEnabled || !autoBackupOnChangeEnabled || !isOperatorMode) return
        val opUid = FirebaseAuth.getInstance().currentUser?.takeIf { !it.isAnonymous }?.uid
        if (opUid.isNullOrBlank()) return
        changeBackupJob?.cancel()
        changeBackupJob = viewModelScope.launch {
            kotlinx.coroutines.delay(5_000L)
            uploadCloudBackupNow()
        }
    }

    fun updateAutoCloudBackupEnabled(enabled: Boolean) {
        autoCloudBackupEnabled = enabled
        prefs.edit().putBoolean("auto_cloud_backup_enabled", enabled).apply()
        reschedulePeriodicCloudBackup()
        if (enabled && isOperatorMode) {
            uploadCloudBackupNow()
        }
    }

    fun updateAutoBackupIntervalDays(days: Int) {
        autoBackupIntervalDays = days.coerceIn(
            com.mattaatta.worker.BackupScheduleHelper.MIN_DAYS,
            com.mattaatta.worker.BackupScheduleHelper.MAX_DAYS
        )
        prefs.edit().putInt("auto_backup_interval_days", autoBackupIntervalDays).apply()
        reschedulePeriodicCloudBackup()
    }

    fun updateAutoBackupTime(hour: Int, minute: Int) {
        autoBackupHour = hour.coerceIn(0, 23)
        autoBackupMinute = minute.coerceIn(0, 59)
        prefs.edit()
            .putInt("auto_backup_hour", autoBackupHour)
            .putInt("auto_backup_minute", autoBackupMinute)
            .apply()
        reschedulePeriodicCloudBackup()
    }

    fun updateAutoBackupOnChangeEnabled(enabled: Boolean) {
        autoBackupOnChangeEnabled = enabled
        prefs.edit().putBoolean("auto_backup_on_change_enabled", enabled).apply()
    }

    fun exportDatabaseToJson(): String {
        val payload = com.mattaatta.model.BackupPayload(
            version = 2,
            timestamp = System.currentTimeMillis(),
            clients = clients,
            messages = messages,
            schedules = disciplineSchedules,
            institutions = configuredInstitutions,
            disciplines = configuredDisciplines,
            institutionCourses = institutionCourses,
            institutionCourseDisciplines = institutionCourseDisciplines
        )
        val json = com.mattaatta.model.BackupCodec.encode(payload)
        addLog("Backup JSON gerado (${clients.size} clientes, ${messages.size} mensagens, ${json.length} bytes).")
        return json
    }

    fun importDatabaseFromJson(
        jsonString: String,
        onResult: ((Boolean, String) -> Unit)? = null
    ): Boolean {
        val decoded = com.mattaatta.model.BackupCodec.decode(jsonString)
        if (decoded == null) {
            val msg = "Ficheiro de backup inválido ou vazio."
            backupStatusMessage = msg
            addLog(msg)
            onResult?.invoke(false, msg)
            return false
        }

        isBackupBusy = true
        viewModelScope.launch(Dispatchers.IO) {
            try {
                if (decoded.clients.isNotEmpty()) {
                    clientRepository.insertAll(decoded.clients)
                }
                decoded.messages.forEach { messageRepository.insertMessage(it) }
                val allClients = clientRepository.getAllClients()
                val allMessages = messageRepository.getAllMessages().sortedByDescending { it.timestamp }

                withContext(Dispatchers.Main) {
                    clients = allClients
                    messages = allMessages
                    if (decoded.institutions.isNotEmpty()) {
                        configuredInstitutions = decoded.institutions
                    }
                    if (decoded.disciplines.isNotEmpty()) {
                        configuredDisciplines = decoded.disciplines
                    }
                    if (decoded.institutionCourses.isNotEmpty()) {
                        institutionCourses = decoded.institutionCourses
                    }
                    if (decoded.institutionCourseDisciplines.isNotEmpty()) {
                        institutionCourseDisciplines = decoded.institutionCourseDisciplines
                    }
                    if (decoded.schedules.isNotEmpty()) {
                        disciplineSchedules = decoded.schedules
                    }
                    saveAcademicCatalog()
                    isBackupBusy = false
                    val msg = "Restaurado: ${decoded.clients.size} clientes, ${decoded.messages.size} mensagens e ${decoded.institutions.size} instituições."
                    backupStatusMessage = msg
                    addLog(msg)
                    onResult?.invoke(true, msg)
                }
            } catch (e: Exception) {
                Log.e("MainViewModel", "Failed restoring backup", e)
                withContext(Dispatchers.Main) {
                    isBackupBusy = false
                    val msg = "Erro ao restaurar backup: ${e.localizedMessage ?: e.message}"
                    backupStatusMessage = msg
                    addLog(msg)
                    onResult?.invoke(false, msg)
                }
            }
        }
        return true
    }

    fun uploadCloudBackupNow(onResult: ((Boolean, String) -> Unit)? = null) {
        val opUid = FirebaseAuth.getInstance().currentUser?.takeIf { !it.isAnonymous }?.uid
        if (opUid.isNullOrBlank()) {
            val msg = "Inicie sessão como operador Firebase para fazer backup na nuvem."
            backupStatusMessage = msg
            onResult?.invoke(false, msg)
            return
        }
        isBackupBusy = true
        backupStatusMessage = "A enviar backup para a nuvem..."
        val json = exportDatabaseToJson()
        val now = System.currentTimeMillis()
        viewModelScope.launch(Dispatchers.IO) {
            try {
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
                withContext(Dispatchers.Main) {
                    lastCloudBackupAtMs = now
                    prefs.edit().putLong("last_cloud_backup_at_ms", now).apply()
                    isBackupBusy = false
                    val msg = "Backup na nuvem concluído (${clients.size} clientes, ${messages.size} mensagens)."
                    backupStatusMessage = msg
                    addLog(msg)
                    onResult?.invoke(true, msg)
                }
            } catch (e: Exception) {
                Log.e("MainViewModel", "Failed uploading cloud backup", e)
                withContext(Dispatchers.Main) {
                    isBackupBusy = false
                    val msg = "Erro no backup na nuvem: ${e.localizedMessage ?: "verifique regras Firestore (operators/{uid}/backups)."}"
                    backupStatusMessage = msg
                    addLog(msg)
                    onResult?.invoke(false, msg)
                }
            }
        }
    }

    fun restoreCloudBackup(onResult: ((Boolean, String) -> Unit)? = null) {
        val opUid = FirebaseAuth.getInstance().currentUser?.takeIf { !it.isAnonymous }?.uid
        if (opUid.isNullOrBlank()) {
            val msg = "Inicie sessão como operador Firebase para restaurar da nuvem."
            backupStatusMessage = msg
            onResult?.invoke(false, msg)
            return
        }
        isBackupBusy = true
        backupStatusMessage = "A procurar backup na nuvem..."
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val snap = FirebaseFirestore.getInstance()
                    .collection("operators")
                    .document(opUid)
                    .collection("backups")
                    .document("latest")
                    .get()
                    .await()
                val json = snap.getString("payloadJson")
                withContext(Dispatchers.Main) {
                    if (!snap.exists() || json.isNullOrBlank()) {
                        isBackupBusy = false
                        val msg = "Nenhum backup encontrado na nuvem para este operador."
                        backupStatusMessage = msg
                        addLog(msg)
                        onResult?.invoke(false, msg)
                    } else {
                        importDatabaseFromJson(json, onResult)
                    }
                }
            } catch (e: Exception) {
                Log.e("MainViewModel", "Failed restoring cloud backup", e)
                withContext(Dispatchers.Main) {
                    isBackupBusy = false
                    val msg = "Erro ao restaurar da nuvem: ${e.localizedMessage ?: e.message}"
                    backupStatusMessage = msg
                    addLog(msg)
                    onResult?.invoke(false, msg)
                }
            }
        }
    }

    fun updateFirebaseConfig(url: String, apiKey: String, projectId: String, email: String = "", pass: String = "") {
        firebaseUrl = if (url.isNotBlank()) url else "https://mattaatta-app-default-rtdb.europe-west1.firebasedatabase.app"
        firebaseApiKey = if (apiKey.isNotBlank()) apiKey else "AIzaSyCKdqRLxkVfAH2w2jLupXGJHflGWgIb3Og"
        firebaseProjectId = if (projectId.isNotBlank()) projectId else "mattaatta-app"
        prefs.edit()
            .putString("firebase_url", firebaseUrl)
            .putString("firebase_api_key", firebaseApiKey)
            .putString("firebase_project_id", firebaseProjectId)
            .apply()
        if (email.isNotBlank()) operatorEmail = email
        if (pass.isNotBlank()) operatorPassword = pass
        addLog("Configuração do Firebase atualizada para o projeto $firebaseProjectId")
    }
}
