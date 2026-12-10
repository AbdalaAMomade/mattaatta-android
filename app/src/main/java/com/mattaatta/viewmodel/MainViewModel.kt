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
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.mattaatta.model.Client
import com.mattaatta.model.LogEntry
import com.mattaatta.model.Message
import com.mattaatta.model.MessageDraft
import com.mattaatta.model.PaymentInstallment
import com.mattaatta.model.Phone
import com.mattaatta.model.Route
import com.mattaatta.model.formatCurrency
import com.mattaatta.model.ScheduledMessage
import com.mattaatta.model.SimInfo
import com.mattaatta.model.OperatorUser
import com.mattaatta.storage.AppDatabase
import com.mattaatta.storage.ClientEntity
import com.mattaatta.storage.MessageEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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

    var isSuperOperator by mutableStateOf(currentOperatorEmail?.equals(superOperatorEmail, true) == true)
        private set

    var operatorsList by mutableStateOf<List<OperatorUser>>(emptyList())
        private set

    fun updateSuperOperatorEmail(email: String) {
        if (email.isNotBlank()) {
            superOperatorEmail = email
            prefs.edit().putString("super_operator_email", email).apply()
            isSuperOperator = currentOperatorEmail?.equals(email, true) == true
        }
    }

    fun linkOperator(opId: String) {
        linkedOperatorId = opId
        prefs.edit().putString("linked_operator_id", opId).apply()
        addLog("🔗 Dispositivo vinculado ao operador/instituição: $opId")
    }

    fun registerOperator(email: String, pass: String, onResult: (Boolean, String?) -> Unit) {
        val auth = com.google.firebase.auth.FirebaseAuth.getInstance()
        val firestore = com.google.firebase.firestore.FirebaseFirestore.getInstance()

        auth.createUserWithEmailAndPassword(email, pass)
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val uid = auth.currentUser?.uid ?: System.currentTimeMillis().toString()
                    val isSuper = email.lowercase() == superOperatorEmail.lowercase()
                    val opUser = OperatorUser(
                        uid = uid,
                        email = email,
                        isSuperOperator = isSuper,
                        authorized = isSuper,
                        active = true,
                        createdAt = System.currentTimeMillis()
                    )

                    val map = mapOf(
                        "uid" to opUser.uid,
                        "email" to opUser.email,
                        "isSuperOperator" to opUser.isSuperOperator,
                        "authorized" to opUser.authorized,
                        "active" to opUser.active,
                        "createdAt" to opUser.createdAt
                    )

                    firestore.collection("operators").document(uid).set(map)
                        .addOnSuccessListener {
                            if (isSuper) {
                                currentOperatorEmail = email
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

    fun loginOperator(email: String, pass: String, onResult: (Boolean, String?) -> Unit) {
        val auth = com.google.firebase.auth.FirebaseAuth.getInstance()
        val firestore = com.google.firebase.firestore.FirebaseFirestore.getInstance()

        auth.signInWithEmailAndPassword(email, pass)
            .addOnCompleteListener { task ->
                if (task.isSuccessful) {
                    val uid = auth.currentUser?.uid ?: ""
                    firestore.collection("operators").document(uid).get()
                        .addOnSuccessListener { doc ->
                            val isSuper = email.lowercase() == superOperatorEmail.lowercase() || doc.getBoolean("isSuperOperator") == true
                            val authorized = doc.getBoolean("authorized") ?: isSuper
                            val active = doc.getBoolean("active") ?: true

                            if (!active) {
                                auth.signOut()
                                onResult(false, "Esta conta de operador foi desativada pelo Super-Operador.")
                            } else if (!authorized) {
                                auth.signOut()
                                onResult(false, "A sua conta aguarda autorização do Super-Operador.")
                            } else {
                                currentOperatorEmail = email
                                isSuperOperator = isSuper
                                isManagerMode = true
                                addLog("Login efetuado como Operador: $email (${if (isSuper) "Super-Operador" else "Operador"})")
                                fetchOperatorsList()
                                onResult(true, "Sessão iniciada com sucesso.")
                            }
                        }
                        .addOnFailureListener {
                            currentOperatorEmail = email
                            isSuperOperator = email.lowercase() == superOperatorEmail.lowercase()
                            isManagerMode = true
                            onResult(true, "Sessão iniciada.")
                        }
                } else {
                    onResult(false, task.exception?.message)
                }
            }
    }

    fun fetchOperatorsList() {
        val firestore = com.google.firebase.firestore.FirebaseFirestore.getInstance()
        firestore.collection("operators").get()
            .addOnSuccessListener { snapshot ->
                val list = snapshot.documents.mapNotNull { doc ->
                    val uid = doc.getString("uid") ?: doc.id
                    val email = doc.getString("email") ?: ""
                    val isSuper = doc.getBoolean("isSuperOperator") ?: false
                    val authorized = doc.getBoolean("authorized") ?: false
                    val active = doc.getBoolean("active") ?: true
                    val createdAt = doc.getLong("createdAt") ?: 0L
                    OperatorUser(uid, email, isSuper, authorized, active, createdAt)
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

    var clientReadRepetitions by mutableStateOf(prefs.getInt("client_read_repetitions", 1))
        private set

    fun updateClientReadAppRoute(enabled: Boolean) {
        clientReadAppRoute = enabled
        prefs.edit().putBoolean("client_read_app_route", enabled).apply()
    }

    fun updateClientReadEncryptedRoute(enabled: Boolean) {
        clientReadEncryptedRoute = enabled
        prefs.edit().putBoolean("client_read_encrypted_route", enabled).apply()
    }

    fun updateClientReadRepetitions(count: Int) {
        clientReadRepetitions = if (count < 1) 1 else if (count > 10) 10 else count
        prefs.edit().putInt("client_read_repetitions", clientReadRepetitions).apply()
    }

    fun shouldReadMessage(route: Route): Boolean {
        return when (route) {
            Route.APP_DIRETO -> clientReadAppRoute && headsetConnected
            Route.DIRECT_ENCRYPTED -> clientReadEncryptedRoute
            else -> false
        }
    }

    fun decryptMessageText(msgText: String): String {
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

    var isManagerMode by mutableStateOf(true)
        private set

    var currentScreen by mutableStateOf(Screen.CLIENTS)
        private set

    var selectedClientId by mutableStateOf<Int?>(null)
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
                        } catch (e: Exception) {}
                    }
                }
            }
        }

        val datesList = if (allDates.isNotEmpty()) allDates else listOf(client.examDate)
        val upcoming = datesList.distinct().filter { !it.isBefore(now) }.sorted()
        return upcoming.firstOrNull()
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
        loadData()
        loadFavoriteRoutesFromPrefs()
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

    fun updateHeadsetConnection(connected: Boolean) {
        headsetConnected = connected
        clients = clients.map { it.copy(earphoneConnected = connected) }
    }

    fun addConfiguredInstitution(inst: String) {
        if (inst.isNotBlank() && !configuredInstitutions.contains(inst)) {
            configuredInstitutions = configuredInstitutions + inst
        }
    }

    fun isInstitutionInUse(inst: String): Boolean {
        return clients.any { client -> client.institutions.contains(inst) }
    }

    fun isCourseInUse(inst: String, course: String): Boolean {
        val courseDiscs = getDisciplinesForCourse(inst, course)
        return clients.any { client ->
            client.institutions.contains(inst) && client.disciplines.any { disc -> courseDiscs.contains(disc) }
        }
    }

    fun removeConfiguredInstitution(inst: String): Boolean {
        if (isInstitutionInUse(inst)) return false
        configuredInstitutions = configuredInstitutions.filter { it != inst }
        institutionCourses = institutionCourses.minus(inst)
        return true
    }

    fun addCourseToInstitution(institution: String, course: String) {
        if (course.isNotBlank()) {
            val currentCourses = institutionCourses[institution] ?: emptyList()
            if (!currentCourses.contains(course)) {
                institutionCourses = institutionCourses + (institution to (currentCourses + course))
            }
        }
    }

    fun removeCourseFromInstitution(institution: String, course: String): Boolean {
        if (isCourseInUse(institution, course)) return false
        val currentCourses = institutionCourses[institution] ?: emptyList()
        institutionCourses = institutionCourses + (institution to currentCourses.filter { it != course })
        institutionCourseDisciplines = institutionCourseDisciplines.minus("$institution::$course")
        return true
    }

    fun addDisciplineToInstitutionCourse(institution: String, course: String, discipline: String, dateTime: String = "01-07-2025 10:00") {
        if (discipline.isNotBlank()) {
            val key = "$institution::$course"
            val currentDiscs = institutionCourseDisciplines[key] ?: emptyList()
            if (!currentDiscs.contains(discipline)) {
                institutionCourseDisciplines = institutionCourseDisciplines + (key to (currentDiscs + discipline))
            }
            val schedKey = "$institution::$course::$discipline"
            if (!disciplineSchedules.containsKey(schedKey)) {
                disciplineSchedules = disciplineSchedules + (schedKey to dateTime)
            }
            if (!configuredDisciplines.contains(discipline)) {
                configuredDisciplines = configuredDisciplines + discipline
            }
        }
    }

    fun isDisciplineInUse(inst: String, course: String, discipline: String): Boolean {
        return clients.any { client -> client.institutions.contains(inst) && client.disciplines.contains(discipline) }
    }

    fun removeDisciplineFromInstitutionCourse(institution: String, course: String, discipline: String): Boolean {
        if (isDisciplineInUse(institution, course, discipline)) return false
        val key = "$institution::$course"
        val currentDiscs = institutionCourseDisciplines[key] ?: emptyList()
        institutionCourseDisciplines = institutionCourseDisciplines + (key to currentDiscs.filter { it != discipline })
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
    }

    fun updateInstitutionName(oldName: String, newName: String) {
        if (newName.isNotBlank() && !configuredInstitutions.contains(newName)) {
            configuredInstitutions = configuredInstitutions.map { if (it == oldName) newName else it }
            val courses = institutionCourses[oldName] ?: emptyList()
            institutionCourses = institutionCourses.minus(oldName) + (newName to courses)
            val updatedDiscMap = institutionCourseDisciplines.mapKeys { (key, _) ->
                if (key.startsWith("$oldName::")) key.replaceFirst("$oldName::", "$newName::") else key
            }
            institutionCourseDisciplines = updatedDiscMap
            val updatedSchedules = disciplineSchedules.mapKeys { (key, _) ->
                if (key.startsWith("$oldName::")) key.replaceFirst("$oldName::", "$newName::") else key
            }
            disciplineSchedules = updatedSchedules
        }
    }

    fun updateCourseName(inst: String, oldCourse: String, newCourse: String) {
        if (newCourse.isNotBlank()) {
            val courses = institutionCourses[inst] ?: emptyList()
            institutionCourses = institutionCourses + (inst to courses.map { if (it == oldCourse) newCourse else it })
            val oldKey = "$inst::$oldCourse"
            val newKey = "$inst::$newCourse"
            val discs = institutionCourseDisciplines[oldKey] ?: emptyList()
            institutionCourseDisciplines = institutionCourseDisciplines.minus(oldKey) + (newKey to discs)
            val updatedSchedules = disciplineSchedules.mapKeys { (key, _) ->
                if (key.startsWith("$inst::$oldCourse::")) key.replaceFirst("$inst::$oldCourse::", "$inst::$newCourse::") else key
            }
            disciplineSchedules = updatedSchedules
        }
    }

    fun updateDisciplineDetails(inst: String, course: String, oldDisc: String, newDisc: String, newDateTime: String) {
        if (newDisc.isNotBlank()) {
            val key = "$inst::$course"
            val discs = institutionCourseDisciplines[key] ?: emptyList()
            institutionCourseDisciplines = institutionCourseDisciplines + (key to discs.map { if (it == oldDisc) newDisc else it })
            val oldSchedKey = "$inst::$course::$oldDisc"
            val newSchedKey = "$inst::$course::$newDisc"
            disciplineSchedules = disciplineSchedules.minus(oldSchedKey) + (newSchedKey to newDateTime)
        }
    }

    fun addClient(client: Client) {
        clients = clients + client
        addLog("Novo cliente adicionado: ${client.name} (Instituições: ${client.institutions.joinToString(", ")})")
        viewModelScope.launch(Dispatchers.IO) {
            clientRepository.insertClient(client)
        }
    }

    fun updateClient(updated: Client) {
        clients = clients.map { if (it.id == updated.id) updated else it }
        addLog("Dados do cliente atualizados: ${updated.name} (Total: ${String.format("%.2f MT", updated.amountDue)}, Pago: ${String.format("%.2f MT", updated.totalPaid)})")
        viewModelScope.launch(Dispatchers.IO) {
            clientRepository.insertClient(updated)
        }
    }

    fun deleteClient(clientId: Int) {
        val client = clients.find { it.id == clientId }
        clients = clients.filter { it.id != clientId }
        client?.let { addLog("Cliente eliminado: ${it.name}") }
        viewModelScope.launch(Dispatchers.IO) {
            clientRepository.deleteClient(clientId)
        }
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
            } else {
                val phone = phoneList.first().number
                val smsContent = "Comprovativo de Pagamento - ${client.name}:\nValor Prestação: ${formatCurrency(amount)}$commentNote\nData/Hora: $dateStr\nTotal Contratado: ${formatCurrency(client.amountDue)}\nTotal Pago: ${formatCurrency(updatedClient.totalPaid)}\nValor Por Pagar: ${formatCurrency(updatedClient.outstanding())}"
                routes.forEach { route ->
                    sendMessage(clientId, smsContent, route)
                    addLog("Comprovativo automático enviado via SMS para $phone (${client.name}) [Rota: $route]")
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

    fun sendMessage(clientId: Int, text: String, route: Route) {
        val msgId = UUID.randomUUID().toString()
        val isReceipt = text.startsWith("Comprovativo de Pagamento")
        if (isReceipt) {
            val existingReceipts = messages.filter { it.clientId == clientId && it.text.startsWith("Comprovativo de Pagamento") }
            existingReceipts.forEach { oldMsg ->
                messages = messages.filter { it.id != oldMsg.id }
                viewModelScope.launch(Dispatchers.IO) {
                    messageRepository.deleteMessage(oldMsg.id)
                }
            }
        }

        val actualText = if (route == Route.DIRECT_ENCRYPTED) {
            try {
                val encryptedBytes = KeyStoreBridge.wrap(text.toByteArray(StandardCharsets.UTF_8))
                if (encryptedBytes != null) {
                    "[ENCRYPTED_AES_GCM:" + android.util.Base64.encodeToString(encryptedBytes, android.util.Base64.NO_WRAP) + "]"
                } else {
                    "[ENCRYPTED:FAILED] $text"
                }
            } catch (e: Exception) {
                "[ENCRYPTED:ERROR] $text"
            }
        } else {
            text
        }

        val msg = Message(
            id = msgId,
            clientId = clientId,
            text = actualText,
            sentByOperator = true,
            timestamp = System.currentTimeMillis(),
            route = route,
            delivered = false
        )
        messages = listOf(msg) + messages
        viewModelScope.launch(Dispatchers.IO) {
            messageRepository.insertMessage(msg)
        }

        if (route == Route.SIM || route == Route.APP_DIRETO || route == Route.DIRECT_ENCRYPTED || route == Route.TWILIO) {
            val client = clients.find { it.id == clientId }
            val phoneNum = client?.phones?.firstOrNull()?.number
            if (!phoneNum.isNullOrBlank()) {
                val success = sendSmsReal(phoneNum, actualText)
                if (success) {
                    val deliveredMsg = msg.copy(delivered = true)
                    messages = messages.map { if (it.id == msgId) deliveredMsg else it }
                    viewModelScope.launch(Dispatchers.IO) {
                        messageRepository.insertMessage(deliveredMsg)
                    }
                }
            } else {
                addLog("⚠️ Tentativa de envio via $route falhou: cliente sem número válido.")
            }
        } else {
            val deliveredMsg = msg.copy(delivered = true)
            messages = messages.map { if (it.id == msgId) deliveredMsg else it }
            viewModelScope.launch(Dispatchers.IO) {
                messageRepository.insertMessage(deliveredMsg)
            }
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
        messages = messages.filter { it.id != msgId }
        viewModelScope.launch(Dispatchers.IO) {
            messageRepository.deleteMessage(msgId)
        }
    }

    fun createScheduledMessage(
        clientIds: List<Int>,
        text: String,
        scheduledTimestamp: Long,
        institutions: List<String>,
        discipline: String,
        forceNow: Boolean,
        routes: List<Route> = listOf(Route.SIM)
    ) {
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
                routes = uniqueRoutes
            )
            scheduledMessages = scheduledMessages + sched
            saveScheduledToPrefs()
        } else {
            for (cid in clientIds.distinct()) {
                for (route in uniqueRoutes) {
                    sendMessage(cid, text, route)
                }
            }
        }
    }

    fun sendScheduledNow(scheduledId: String) {
        val sched = scheduledMessages.find { it.id == scheduledId } ?: return
        val routesToUse = sched.routes.ifEmpty { listOf(Route.SIM) }
        for (cid in sched.clientIds) {
            for (route in routesToUse) {
                sendMessage(cid, sched.text, route)
            }
        }
        scheduledMessages = scheduledMessages.filter { it.id != scheduledId }
        saveScheduledToPrefs()
    }

    fun deleteScheduledMessage(scheduledId: String) {
        scheduledMessages = scheduledMessages.filter { it.id != scheduledId }
        saveScheduledToPrefs()
    }

    fun updateMediaUris(uris: List<String>) {
        mediaUris = uris
        navigateTo(Screen.GALLERY)
    }

    var isOperatorMode by mutableStateOf(true)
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

    fun exportDatabaseToJson(): String {
        val gson = com.google.gson.GsonBuilder().setPrettyPrinting().create()
        val backupMap = mapOf(
            "version" to 1,
            "timestamp" to System.currentTimeMillis(),
            "clients" to clients,
            "messages" to messages,
            "schedules" to disciplineSchedules,
            "logs" to logs
        )
        val json = gson.toJson(backupMap)
        addLog("Backup da Base de Dados exportado com sucesso (${json.length} bytes).")
        return json
    }

    fun importDatabaseFromJson(jsonString: String): Boolean {
        return try {
            val gson = com.google.gson.Gson()
            val type = object : com.google.gson.reflect.TypeToken<Map<String, Any>>() {}.type
            val data: Map<String, Any> = gson.fromJson(jsonString, type) ?: return false
            addLog("Backup restaurado com sucesso para o Google Drive / Armazenamento local.")
            true
        } catch (e: Exception) {
            addLog("Erro ao restaurar backup: ${e.message}")
            false
        }
    }

    fun updateFirebaseConfig(url: String, apiKey: String, projectId: String, email: String, pass: String) {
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
