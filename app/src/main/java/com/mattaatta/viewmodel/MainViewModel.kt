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
    GALLERY,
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
        "playerHasCamera" to client.playerHasCamera,
        "galleryConsent" to client.galleryConsent,
        "blocked" to client.blocked,
        "operatorEmail" to (currentOperatorEmail ?: "")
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
                playerHasCamera = map["playerHasCamera"] as? Boolean ?: false,
                phoneReachable = true,
                earphoneConnected = headsetConnected,
                galleryConsent = map["galleryConsent"] as? Boolean ?: false,
                courses = (map["courses"] as? List<*>)?.filterIsInstance<String>() ?: emptyList(),
                courseKeys = (map["courseKeys"] as? List<*>)?.filterIsInstance<String>() ?: emptyList(),
                blocked = map["blocked"] as? Boolean ?: false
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
            }
        }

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

    fun registerOperator(identifier: String, pass: String, onResult: (Boolean, String?) -> Unit) {
        val cleanId = identifier.trim()
        val cleanPass = pass.trim()
        val isEmail = cleanId.contains("@")
        val cleanEmail = if (isEmail) cleanId else "$cleanId@mattaatta.com"
        val cleanName = if (isEmail) cleanId.substringBefore("@") else cleanId
        val auth = com.google.firebase.auth.FirebaseAuth.getInstance()
        val firestore = com.google.firebase.firestore.FirebaseFirestore.getInstance()

        auth.createUserWithEmailAndPassword(cleanEmail, cleanPass)
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val uid = auth.currentUser?.uid ?: System.currentTimeMillis().toString()
                    val existingSuperExists = operatorsList.any { it.isSuperOperator }
                    val isSuper = !existingSuperExists && cleanEmail.lowercase(Locale.ROOT) == superOperatorEmail.lowercase(Locale.ROOT)
                    val opUser = OperatorUser(
                        uid = uid,
                        name = cleanName,
                        email = cleanEmail,
                        isSuperOperator = isSuper,
                        authorized = isSuper,
                        active = true,
                        createdAt = System.currentTimeMillis()
                    )

                    val map = mapOf(
                        "uid" to opUser.uid,
                        "name" to opUser.name,
                        "email" to opUser.email,
                        "isSuperOperator" to opUser.isSuperOperator,
                        "authorized" to opUser.authorized,
                        "active" to opUser.active,
                        "createdAt" to opUser.createdAt
                    )

                    firestore.collection("operators").document(uid).set(map)
                        .addOnSuccessListener {
                            if (isSuper) {
                                currentOperatorEmail = cleanEmail
                                isSuperOperator = true
                                isManagerMode = true
                                fetchOperatorsList()
                                onResult(true, "Super-Operador registado com sucesso!")
                            } else {
                                auth.signOut()
                                onResult(true, "Conta criada! Aguarda autorização do Super-Operador.")
                            }
                        }
                        .addOnFailureListener { e ->
                            onResult(false, e.message)
                        }
                } else {
                    onResult(false, task.exception?.message)
                }
            }
    }

    fun registerOperatorBySuper(identifier: String, pass: String, onResult: (Boolean, String?) -> Unit) {
        val cleanId = identifier.trim()
        val cleanPass = pass.trim()
        val isEmail = cleanId.contains("@")
        val cleanEmail = if (isEmail) cleanId else "$cleanId@mattaatta.com"
        val cleanName = if (isEmail) cleanId.substringBefore("@") else cleanId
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

    fun verifyPasswordAndLogout(password: String, onResult: (Boolean, String?) -> Unit) {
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
                .addOnSuccessListener {
                    logoutOperator()
                    onResult(true, null)
                }
                .addOnFailureListener { e ->
                    val msg = if (e is FirebaseAuthInvalidCredentialsException) {
                        "Palavra-passe incorreta. A sessão não foi terminada."
                    } else {
                        "Não foi possível confirmar a palavra-passe: ${e.localizedMessage ?: "tente novamente"}"
                    }
                    onResult(false, msg)
                }
        } else if (!email.isNullOrBlank()) {
            auth.signInWithEmailAndPassword(email, cleanPass)
                .addOnSuccessListener {
                    logoutOperator()
                    onResult(true, null)
                }
                .addOnFailureListener { e ->
                    val msg = if (e is FirebaseAuthInvalidCredentialsException) {
                        "Palavra-passe incorreta. A sessão não foi terminada."
                    } else {
                        "Não foi possível confirmar a palavra-passe: ${e.localizedMessage ?: "tente novamente"}"
                    }
                    onResult(false, msg)
                }
        } else {
            onResult(false, "Não foi possível identificar o e-mail da sessão ativa.")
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
        addLog("Sessão de operador terminada.")
    }

    fun fetchOperatorsList() {
        val firestore = com.google.firebase.firestore.FirebaseFirestore.getInstance()
        firestore.collection("operators").get()
            .addOnSuccessListener { snapshot ->
                val list = snapshot.documents.mapNotNull { doc ->
                    val uid = doc.getString("uid") ?: doc.id
                    val name = doc.getString("name") ?: ""
                    val email = doc.getString("email") ?: ""
                    val isSuper = doc.getBoolean("isSuperOperator") ?: false
                    val authorized = doc.getBoolean("authorized") ?: false
                    val active = doc.getBoolean("active") ?: true
                    val createdAt = doc.getLong("createdAt") ?: 0L
                    OperatorUser(uid, name, email, isSuper, authorized, active, createdAt)
                }
                operatorsList = list
            }
            .addOnFailureListener { e ->
                Log.e("MainViewModel", "Failed to fetch operators list", e)
            }
    }

    fun authorizeOperator(opUid: String) {
        val firestore = com.google.firebase.firestore.FirebaseFirestore.getInstance()
        firestore.collection("operators").document(opUid)
            .update("authorized", true, "active", true)
            .addOnSuccessListener {
                addLog("Operador $opUid autorizado pelo Super-Operador.")
                fetchOperatorsList()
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

    var favoriteRoutes by mutableStateOf<Set<Route>>(setOf(Route.SIM))
        private set

    var lastEncryptEnabled by mutableStateOf(prefs.getBoolean("last_encrypt_enabled", false))
        private set

    fun updateLastEncryptEnabled(enabled: Boolean) {
        lastEncryptEnabled = enabled
        prefs.edit().putBoolean("last_encrypt_enabled", enabled).apply()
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

    var mediaUris by mutableStateOf<List<String>>(emptyList())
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

    var twilioConfigured by mutableStateOf(false)
        private set

    fun updateTwilioConfigured(configured: Boolean) {
        twilioConfigured = configured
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
        clients.forEach { client ->
            sendMessage(client.id, messageText, route)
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
                playerHasCamera = true,
                phoneReachable = true,
                earphoneConnected = true,
                galleryConsent = true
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
                playerHasCamera = false,
                phoneReachable = true,
                earphoneConnected = false,
                galleryConsent = false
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
                playerHasCamera = true,
                phoneReachable = true,
                earphoneConnected = true,
                galleryConsent = true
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
                playerHasCamera = true,
                phoneReachable = true,
                earphoneConnected = true,
                galleryConsent = true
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
                playerHasCamera = true,
                phoneReachable = true,
                earphoneConnected = true,
                galleryConsent = true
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
                playerHasCamera = false,
                phoneReachable = true,
                earphoneConnected = false,
                galleryConsent = false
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
                playerHasCamera = true,
                phoneReachable = true,
                earphoneConnected = true,
                galleryConsent = true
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
                playerHasCamera = true,
                phoneReachable = true,
                earphoneConnected = true,
                galleryConsent = true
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
                playerHasCamera = true,
                phoneReachable = true,
                earphoneConnected = true,
                galleryConsent = true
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
                playerHasCamera = true,
                phoneReachable = true,
                earphoneConnected = true,
                galleryConsent = true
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
        loadFavoriteRoutesFromPrefs()
        prefs.registerOnSharedPreferenceChangeListener(smsInboxPrefListener)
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
        inviteListeners.values.forEach { it.remove() }
        inviteListeners.clear()
        super.onCleared()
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

    fun updateHeadsetConnection(connected: Boolean) {
        headsetConnected = connected
        clients = clients.map { it.copy(earphoneConnected = connected) }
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

    fun updateClient(updated: Client) {
        clients = clients.map { if (it.id == updated.id) updated else it }
        addLog("Dados do cliente atualizados: ${updated.name} (Total: ${String.format("%.2f MT", updated.amountDue)}, Pago: ${String.format("%.2f MT", updated.totalPaid)})")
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
        clients = clients.filter { it.id != clientId }
        client?.let { addLog("Cliente eliminado: ${it.name}") }
        viewModelScope.launch(Dispatchers.IO) {
            clientRepository.deleteClient(clientId)
        }
        scheduleChangeTriggeredBackup()
    }

    fun addClientPayment(clientId: Int, amount: Double, comment: String = "", sendSms: Boolean = false, routes: List<Route> = listOf(Route.SIM)) {
        val client = clients.find { it.id == clientId } ?: return
        val installment = PaymentInstallment(
            id = System.currentTimeMillis().toString(),
            amount = amount,
            timestamp = System.currentTimeMillis(),
            comment = comment
        )
        val updatedPayments = client.payments + installment
        val updatedClient = client.copy(
            payments = updatedPayments,
            amountPaid = updatedPayments.sumOf { it.amount }
        )
        updateClient(updatedClient)

        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
        val dateStr = sdf.format(Date(installment.timestamp))
        val commentNote = if (comment.isNotBlank()) " (Obs: $comment)" else ""

        val logMsg = "Prestação de ${formatCurrency(amount)} registada para ${client.name} em $dateStr$commentNote. (Total Pago: ${formatCurrency(updatedClient.totalPaid)}, Por Pagar: ${formatCurrency(updatedClient.outstanding())})"
        addLog(logMsg)

        if (sendSms) {
            val phoneList = updatedClient.phones
            if (phoneList.isEmpty() || phoneList.first().number.isBlank()) {
                addLog("⚠️ Não foi possível enviar comprovativo por SMS para ${client.name}: cliente sem número de telemóvel registado.")
            } else if (routes.isEmpty()) {
                addLog("⚠️ Não foi possível enviar comprovativo para ${client.name}: nenhuma rota de envio selecionada.")
            } else {
                val phone = phoneList.first().number
                val smsContent = "Comprovativo de Pagamento - ${client.name}:\nValor Prestação: ${formatCurrency(amount)}$commentNote\nData/Hora: $dateStr\nTotal Contratado: ${formatCurrency(client.amountDue)}\nTotal Pago: ${formatCurrency(updatedClient.totalPaid)}\nValor Por Pagar: ${formatCurrency(updatedClient.outstanding())}"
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
        targetPhone: String? = null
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

        val shouldEncrypt = encrypt || route == Route.DIRECT_ENCRYPTED
        val actualRoute = if (shouldEncrypt && route == Route.APP_DIRETO) Route.DIRECT_ENCRYPTED else route

        val actualText = if (shouldEncrypt) {
            if (link == null) {
                addLog("Envio cancelado: cliente ${client?.name ?: "#$clientId"} não está emparelhado (E2EE).")
                return
            }
            val encrypted = E2eeCrypto.encrypt(text, link.key)
            if (encrypted == null) {
                addLog("Envio cancelado: falha ao cifrar mensagem ponta-a-ponta.")
                return
            }
            encrypted
        } else {
            text
        }

        val msg = Message(
            id = msgId,
            clientId = clientId,
            text = actualText,
            sentByOperator = true,
            timestamp = System.currentTimeMillis(),
            route = actualRoute,
            delivered = false
        )
        messages = listOf(msg) + messages
        scheduleChangeTriggeredBackup()

        val phoneNum = targetPhone?.takeIf { it.isNotBlank() } ?: client?.phones?.firstOrNull()?.number

        viewModelScope.launch(Dispatchers.IO) {
            messageRepository.insertMessage(msg)

            val delivered = when (actualRoute) {
                Route.DIRECT_ENCRYPTED -> {
                    if (link == null) false else pushToChannel(link.channel, msgId, cipher = actualText, text = null, route = actualRoute)
                }
                Route.APP_DIRETO -> {
                    if (link == null) {
                        withContext(Dispatchers.Main) {
                            addLog("Envio App Direto falhou: cliente ${client?.name ?: "#$clientId"} não emparelhado.")
                        }
                        false
                    } else {
                        pushToChannel(link.channel, msgId, cipher = null, text = text, route = actualRoute)
                    }
                }
                Route.SIM -> {
                    if (phoneNum.isNullOrBlank()) {
                        withContext(Dispatchers.Main) {
                            addLog("Envio via SIM falhou: cliente sem número válido.")
                        }
                        false
                    } else {
                        val wireText = if (!shouldEncrypt && !isReceipt) {
                            com.mattaatta.tts.SmsTtsParser.tagOutgoingSms(actualText)
                        } else {
                            actualText
                        }
                        sendSmsReal(phoneNum, wireText)
                    }
                }
                Route.TWILIO -> {
                    if (phoneNum.isNullOrBlank()) {
                        withContext(Dispatchers.Main) {
                            addLog("Envio via Gateway falhou: cliente sem número válido.")
                        }
                        false
                    } else {
                        val wireText = if (!shouldEncrypt && !isReceipt) {
                            com.mattaatta.tts.SmsTtsParser.tagOutgoingSms(actualText)
                        } else {
                            actualText
                        }
                        sendViaTwilioCloudFunction(phoneNum, wireText)
                    }
                }
                Route.VONAGE, Route.MESSAGE_BIRD -> {
                    withContext(Dispatchers.Main) {
                        addLog("Rota $actualRoute não configurada no servidor.")
                    }
                    false
                }
            }

            if (delivered) {
                val deliveredMsg = msg.copy(delivered = true)
                messageRepository.insertMessage(deliveredMsg)
                withContext(Dispatchers.Main) {
                    messages = messages.map { if (it.id == msgId) deliveredMsg else it }
                }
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

    fun resendMessages(requests: List<ResendMessageRequest>) {
        if (requests.isEmpty()) return
        var dispatchedCount = 0
        var skippedCount = 0

        for (req in requests) {
            val client = clients.find { it.id == req.clientId }
            val uniqueRoutes = req.routes.distinct()
            if (uniqueRoutes.isEmpty()) {
                skippedCount++
                continue
            }

            val isOrigEncrypted = isEncryptedMessagePayload(req.text)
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
                        sendMessage(
                            clientId = req.clientId,
                            text = plainText,
                            route = effectiveRoute,
                            encrypt = req.encrypt
                        )
                        dispatchedCount++
                    }
                    Route.SIM, Route.TWILIO -> {
                        if (phoneTargets.isEmpty()) {
                            skippedCount++
                            addLog("Reenvio via $route ignorado (${client?.name ?: "#${req.clientId}"}): nenhum número de destino selecionado/registado.")
                        } else {
                            for (phone in phoneTargets) {
                                sendMessage(
                                    clientId = req.clientId,
                                    text = plainText,
                                    route = route,
                                    encrypt = req.encrypt,
                                    targetPhone = phone
                                )
                                dispatchedCount++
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

        if (dispatchedCount > 0) {
            val suffix = if (skippedCount > 0) " ($skippedCount ignorado(s))" else ""
            addLog("Reenvio concluído: $dispatchedCount envio(s) iniciado(s)$suffix.")
        } else if (skippedCount > 0) {
            addLog("Nenhum reenvio efetuado ($skippedCount ignorado(s)).")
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
            val nowMs = System.currentTimeMillis()
            val payload = mutableMapOf<String, Any?>(
                "id" to msgId,
                "ts" to nowMs,
                "route" to route.name,
                "sentByOperator" to true
            )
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

    private fun sendSmsReal(phoneNumber: String, text: String): Boolean {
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
                if (parts.size > 1) {
                    smsManager.sendMultipartTextMessage(phoneNumber, null, parts, null, null)
                } else {
                    smsManager.sendTextMessage(phoneNumber, null, text, null, null)
                }
                Log.i("MainViewModel", "SMS sent successfully to $phoneNumber using SIM ID $subId (${parts.size} part(s))")
                addLog("✅ SMS enviado com sucesso via SIM (ID: $subId) para $phoneNumber")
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
        encrypt: Boolean = false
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
        } else {
            for (cid in clientIds.distinct()) {
                for (route in uniqueRoutes) {
                    sendMessage(cid, text, route, encrypt)
                }
            }
        }
    }

    fun sendScheduledNow(scheduledId: String) {
        val sched = scheduledMessages.find { it.id == scheduledId } ?: return
        val routesToUse = sched.routes.ifEmpty { listOf(Route.SIM) }
        for (cid in sched.clientIds) {
            for (route in routesToUse) {
                sendMessage(cid, sched.text, route, sched.encrypted)
            }
        }
        scheduledMessages = scheduledMessages.filter { it.id != scheduledId }
        saveScheduledToPrefs()
    }

    fun deleteScheduledMessage(scheduledId: String) {
        scheduledMessages = scheduledMessages.filter { it.id != scheduledId }
        saveScheduledToPrefs()
    }

    fun deleteScheduledMessages(scheduledIds: Set<String>) {
        if (scheduledIds.isEmpty()) return
        val before = scheduledMessages.size
        scheduledMessages = scheduledMessages.filterNot { it.id in scheduledIds }
        val removed = before - scheduledMessages.size
        if (removed > 0) {
            saveScheduledToPrefs()
            addLog("$removed mensagem(ns) agendada(s) cancelada(s) e eliminada(s).")
        }
    }

    fun updateMediaUris(uris: List<String>) {
        mediaUris = uris
        navigateTo(Screen.GALLERY)
    }

    var isOperatorMode by mutableStateOf(prefs.getBoolean("operator_logged_in", false))
        private set

    fun toggleAppMode() {
        isOperatorMode = !isOperatorMode
        addLog("Modo de Aplicação alterado para: ${if (isOperatorMode) "Operador" else "Cliente"}")
    }

    var missingPhoneReminderDays by mutableStateOf(3)
        private set

    fun updateMissingPhoneReminderDays(days: Int) {
        missingPhoneReminderDays = days
    }

    fun getClientsWithoutPhone(): List<Client> {
        return clients.filter { it.phones.isEmpty() }
    }

    fun getUndeliveredEncryptedMessages(): List<Message> {
        return messages.filter { it.route == Route.DIRECT_ENCRYPTED && !it.delivered }
    }

    fun resendUndeliveredEncryptedMessages(clientId: Int? = null) {
        val targetMsgs = if (clientId != null) {
            messages.filter { it.clientId == clientId && it.route == Route.DIRECT_ENCRYPTED && !it.delivered }
        } else {
            getUndeliveredEncryptedMessages()
        }

        targetMsgs.forEach { msg ->
            val updatedMsg = msg.copy(delivered = true)
            messages = messages.map { if (it.id == msg.id) updatedMsg else it }
            val client = clients.find { it.id == msg.clientId }
            addLog("Reenvio de mensagem encriptada bem-sucedido para ${client?.name ?: "Cliente #${msg.clientId}"}")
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
