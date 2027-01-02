package com.mattaatta.ui.screens

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import kotlinx.coroutines.launch
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Drafts
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.WarningAmber
import com.mattaatta.ui.theme.MattaattaColors
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mattaatta.model.Client
import com.mattaatta.model.Phone
import com.mattaatta.model.Route
import com.mattaatta.model.RouteSelectionState
import com.mattaatta.model.Message
import com.mattaatta.model.MessageDraft
import com.mattaatta.model.ResendMessageRequest
import com.mattaatta.model.ScheduledMessage
import com.mattaatta.model.SentMessageBatch
import com.mattaatta.model.SentMessageBatchHelper
import com.mattaatta.viewmodel.MainViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private data class DiscOption(
    val inst: String,
    val course: String,
    val disc: String,
    val schedule: String
) {
    val optionKey: String get() = "$disc::$schedule"
    val displayLabel: String get() = "$disc ($schedule)"
}

private fun isDateMatchingSchedule(examDate: java.time.LocalDate?, scheduleStr: String): Boolean {
    if (scheduleStr.isBlank()) return true
    if (examDate == null) return false
    val datePart = scheduleStr.trim().split(" ").firstOrNull() ?: ""
    val fmt = java.time.format.DateTimeFormatter.ofPattern("dd-MM-yyyy")
    return try {
        val parsedDate = java.time.LocalDate.parse(datePart, fmt)
        examDate == parsedDate
    } catch (e: Exception) {
        false
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun MessagesScreen(
    viewModel: MainViewModel,
    onSpeak: (String) -> Unit = {},
    onSpeakRepeated: (String, Int) -> Unit = { text, _ -> onSpeak(text) }
) {
    var searchQuery by remember { mutableStateOf("") }
    var showCreateWizard by remember { mutableStateOf(false) }

    val allRoutes = remember { listOf(Route.SIM, Route.APP_DIRETO, Route.TWILIO) }
    val routeLabels = remember {
        mapOf(
            Route.SIM to "SIM",
            Route.APP_DIRETO to "App",
            Route.TWILIO to "Gateway"
        )
    }
    val selectedWizardRouteStates = remember { mutableStateMapOf<Route, RouteSelectionState>() }
    LaunchedEffect(showCreateWizard) {
        if (showCreateWizard) {
            val saved = viewModel.lastRouteStates
            val hasAny = allRoutes.any { (saved[it] ?: RouteSelectionState.NONE) != RouteSelectionState.NONE }
            allRoutes.forEach { r ->
                selectedWizardRouteStates[r] = if (hasAny) {
                    saved[r] ?: RouteSelectionState.NONE
                } else {
                    if (r == Route.SIM) RouteSelectionState.PLAIN else RouteSelectionState.NONE
                }
            }
        }
    }

    val selectedInstitutions = remember { mutableStateMapOf<String, Boolean>() }
    // Multi-discipline selection map (discipline name -> boolean)
    val selectedDisciplinesMap = remember { mutableStateMapOf<String, Boolean>() }
    var wizardMessageMode by remember { mutableStateOf("MATTAATTA") } // "MATTAATTA" | "INFORMATIVA"
    val infoSelectedInstitutions = remember { mutableStateMapOf<String, Boolean>() }
    val selectedInfoCourses = remember { mutableStateMapOf<String, Boolean>() }
    val infoClientSelectionState = remember { mutableStateMapOf<Int, Boolean>() }
    var infoMessageText by remember { mutableStateOf("") }
    var pendingModeSwitch by remember { mutableStateOf<String?>(null) }

    var messageTextInput by remember { mutableStateOf("") }
    var messageTextInputSecond by remember { mutableStateOf("") }
    var dateTimeInput by remember { mutableStateOf("15-06-2025 10:00") }
    var showClearScheduleConfirmation by remember { mutableStateOf(false) }

    // Send options for 2 disciplines
    var showTwoDisciplineSendOptions by remember { mutableStateOf(false) }
    var twoDiscSendMode by remember { mutableStateOf(0) } // 0 = immediately after, 1 = X minutes after
    var delayMinutesInput by remember { mutableStateOf("10") }

    var missingPhoneClientPrompt by remember { mutableStateOf<Client?>(null) }
    var showMultipleNoPhoneDialog by remember { mutableStateOf(false) }
    var multipleNoPhoneCount by remember { mutableStateOf(0) }
    var multipleUnpairedCount by remember { mutableStateOf(0) }
    var pendingIgnoreNoPhone by remember { mutableStateOf(false) }
    var pendingCreatePendingNoPhone by remember { mutableStateOf(false) }
    var forwardToUnlockedPhone by remember { mutableStateOf(false) }

    // Map of clientId -> isSelected
    val clientSelectionState = remember { mutableStateMapOf<Int, Boolean>() }

    var selectionMode by remember { mutableStateOf(false) }
    var selectedDraftIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedMessageIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedScheduledIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedPendingIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showBulkDeleteConfirm by remember { mutableStateOf(false) }
    var showResendDialog by remember { mutableStateOf(false) }
    var quickResendMessage by remember { mutableStateOf<Message?>(null) }
    var viewDraftDialog by remember { mutableStateOf<MessageDraft?>(null) }
    var viewMessageDialog by remember { mutableStateOf<Message?>(null) }
    var viewBatchDialog by remember { mutableStateOf<SentMessageBatch?>(null) }
    var scheduledToDelete by remember { mutableStateOf<ScheduledMessage?>(null) }
    var reviewScheduled by remember { mutableStateOf<ScheduledMessage?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel.lastBatchResendEventId) {
        val summary = viewModel.lastBatchResendSummary
        if (viewModel.lastBatchResendEventId > 0 && !summary.isNullOrBlank()) {
            snackbarHostState.showSnackbar(summary)
        }
    }

    val pagerState = rememberPagerState(pageCount = { 4 })
    val coroutineScope = rememberCoroutineScope()

    fun clearSelection() {
        selectionMode = false
        selectedDraftIds = emptySet()
        selectedMessageIds = emptySet()
        selectedScheduledIds = emptySet()
        selectedPendingIds = emptySet()
        showBulkDeleteConfirm = false
        showResendDialog = false
    }

    LaunchedEffect(pagerState.currentPage) {
        clearSelection()
    }

    BackHandler(enabled = selectionMode) {
        clearSelection()
    }

    var showSendConfirmation by remember { mutableStateOf(false) }
    var showForcedSendConfirmation by remember { mutableStateOf(false) }

    var pendingTargetClientIds by remember { mutableStateOf<List<Int>>(emptyList()) }
    var pendingDisciplinesText by remember { mutableStateOf("") }

    val sdf = SimpleDateFormat("dd-MM-yyyy HH:mm", Locale.getDefault())
    val searchClientsById = remember(viewModel.clients) { viewModel.clients.associateBy { it.id } }

    val filteredMessages = remember(viewModel.messages, searchQuery, searchClientsById) {
        viewModel.messages.filter { msg ->
            com.mattaatta.model.MessageSearchHelper.matchesMessage(
                query = searchQuery,
                msg = msg,
                client = searchClientsById[msg.clientId],
                formattedDate = sdf.format(Date(msg.timestamp))
            )
        }
    }

    val undeliveredMessages = viewModel.getUndeliveredMessages()
    val filteredPendingMessages = remember(undeliveredMessages, searchQuery, searchClientsById) {
        undeliveredMessages.filter { msg ->
            com.mattaatta.model.MessageSearchHelper.matchesMessage(
                query = searchQuery,
                msg = msg,
                client = searchClientsById[msg.clientId],
                formattedDate = sdf.format(Date(msg.timestamp))
            )
        }
    }

    val filteredDrafts = remember(viewModel.messageDrafts, searchQuery) {
        viewModel.messageDrafts.filter { draft ->
            com.mattaatta.model.MessageSearchHelper.matchesDraft(searchQuery, draft)
        }
    }

    val filteredScheduled = remember(viewModel.scheduledMessages, searchQuery, searchClientsById) {
        viewModel.scheduledMessages.filter { sched ->
            com.mattaatta.model.MessageSearchHelper.matchesScheduled(
                query = searchQuery,
                sched = sched,
                clientsById = searchClientsById,
                formattedDate = sdf.format(Date(sched.scheduledTimestamp))
            )
        }
    }

    val activeTabVisibleIds: List<String> = when (pagerState.currentPage) {
        0 -> filteredMessages.map { it.id }
        1 -> filteredPendingMessages.map { it.id }
        2 -> filteredDrafts.map { it.id }
        else -> filteredScheduled.map { it.id }
    }
    val activeSelectedIds: Set<String> = when (pagerState.currentPage) {
        0 -> selectedMessageIds.intersect(activeTabVisibleIds.toSet())
        1 -> selectedPendingIds.intersect(activeTabVisibleIds.toSet())
        2 -> selectedDraftIds.intersect(activeTabVisibleIds.toSet())
        else -> selectedScheduledIds.intersect(activeTabVisibleIds.toSet())
    }
    val allActiveSelected = activeTabVisibleIds.isNotEmpty() && activeSelectedIds.size == activeTabVisibleIds.size

    fun toggleDraftSelection(id: String) {
        selectedDraftIds = if (id in selectedDraftIds) selectedDraftIds - id else selectedDraftIds + id
    }

    fun toggleMessageSelection(id: String) {
        selectedMessageIds = if (id in selectedMessageIds) selectedMessageIds - id else selectedMessageIds + id
    }

    fun toggleScheduledSelection(id: String) {
        selectedScheduledIds = if (id in selectedScheduledIds) selectedScheduledIds - id else selectedScheduledIds + id
    }

    fun togglePendingSelection(id: String) {
        selectedPendingIds = if (id in selectedPendingIds) selectedPendingIds - id else selectedPendingIds + id
    }

    fun toggleSelectAllActive() {
        val target = if (allActiveSelected) emptySet() else activeTabVisibleIds.toSet()
        when (pagerState.currentPage) {
            0 -> selectedMessageIds = target
            1 -> selectedPendingIds = target
            2 -> selectedDraftIds = target
            else -> selectedScheduledIds = target
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            if (viewModel.isOperatorMode) {
                FloatingActionButton(
                    onClick = {
                        selectedInstitutions.clear()
                        selectedDisciplinesMap.clear()
                        infoSelectedInstitutions.clear()
                        selectedInfoCourses.clear()
                        infoClientSelectionState.clear()
                        infoMessageText = ""
                        pendingModeSwitch = null
                        wizardMessageMode = "MATTAATTA"
                        clientSelectionState.clear()
                        messageTextInput = ""
                        messageTextInputSecond = ""
                        dateTimeInput = "15-06-2025 10:00"
                        showCreateWizard = true
                    },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Criar Mensagem", modifier = Modifier.size(20.dp))
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(start = 16.dp, top = 16.dp, end = 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    border = BorderStroke(1.dp, MattaattaColors.CardBorder)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    "Pesquisar mensagens...",
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                                    maxLines = 1
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true,
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                textStyle = LocalTextStyle.current.copy(fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurface)
                            )
                        }
                        if (searchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { searchQuery = "" },
                                modifier = Modifier.size(26.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Limpar pesquisa",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
                if (viewModel.isOperatorMode && !selectionMode && activeTabVisibleIds.isNotEmpty()) {
                    Spacer(modifier = Modifier.width(4.dp))
                    IconButton(
                        onClick = { selectionMode = true },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            Icons.Default.SelectAll,
                            contentDescription = "Selecionar mensagens",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))

            if (!viewModel.isOperatorMode) {
                Text("Mensagens Recebidas", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.height(6.dp))
                val bannerCtx = androidx.compose.ui.platform.LocalContext.current
                val bannerPm = remember(bannerCtx) {
                    bannerCtx.getSystemService(android.content.Context.POWER_SERVICE) as? android.os.PowerManager
                }
                val bannerIgnoringBattery = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
                    bannerPm?.isIgnoringBatteryOptimizations(bannerCtx.packageName) == true
                } else {
                    true
                }
                var bannerRefreshTick by remember { mutableStateOf(0) }
                val requiredBannerPerms = remember {
                    buildList {
                        add(android.Manifest.permission.RECEIVE_SMS)
                        add(android.Manifest.permission.READ_SMS)
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                            add(android.Manifest.permission.POST_NOTIFICATIONS)
                        }
                        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                            add(android.Manifest.permission.BLUETOOTH_CONNECT)
                        }
                    }
                }
                val missingBannerPerms = remember(bannerRefreshTick) {
                    requiredBannerPerms.filter { perm ->
                        androidx.core.content.ContextCompat.checkSelfPermission(
                            bannerCtx,
                            perm
                        ) != android.content.pm.PackageManager.PERMISSION_GRANTED
                    }
                }
                val multiPermLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                    androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()
                ) {
                    bannerRefreshTick++
                }
                val serviceRunning = com.mattaatta.service.ClientTtsListenerService.isRunning
                if (!bannerIgnoringBattery || missingBannerPerms.isNotEmpty() || !serviceRunning) {
                    Card(
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                "⚠️ Para ler mensagens com o ecrã bloqueado:",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Text(
                                "Serviço: ${if (serviceRunning) "Ativo" else "Parado"}" +
                                    if (missingBannerPerms.isNotEmpty()) {
                                        " • Falta: " + missingBannerPerms.joinToString(", ") {
                                            when (it) {
                                                android.Manifest.permission.RECEIVE_SMS -> "SMS"
                                                android.Manifest.permission.READ_SMS -> "Ler SMS"
                                                android.Manifest.permission.POST_NOTIFICATIONS -> "Notificações"
                                                android.Manifest.permission.BLUETOOTH_CONNECT -> "Bluetooth"
                                                else -> it
                                            }
                                        }
                                    } else {
                                        ""
                                    },
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (missingBannerPerms.isNotEmpty()) {
                                    Button(
                                        onClick = { multiPermLauncher.launch(missingBannerPerms.toTypedArray()) },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                    ) { Text("Ativar permissões", fontSize = 11.sp) }
                                }
                                if (!bannerIgnoringBattery && android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.M) {
                                    OutlinedButton(
                                        onClick = {
                                            try {
                                                bannerCtx.startActivity(
                                                    android.content.Intent(
                                                        android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                                        android.net.Uri.parse("package:${bannerCtx.packageName}")
                                                    )
                                                )
                                            } catch (_: Exception) {
                                                bannerCtx.startActivity(android.content.Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                                            }
                                        },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                    ) { Text("Sem restrição", fontSize = 11.sp) }
                                }
                                if (!serviceRunning) {
                                    OutlinedButton(
                                        onClick = {
                                            com.mattaatta.service.ClientTtsListenerService.startKeepAlive(bannerCtx)
                                            bannerRefreshTick++
                                        },
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                    ) { Text("Iniciar", fontSize = 11.sp) }
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                val appSourceMessages = if (viewModel.clientLink != null) {
                    viewModel.clientInboxMessages
                } else {
                    viewModel.messages.filter {
                        (viewModel.selectedClientId == null || it.clientId == viewModel.selectedClientId) &&
                            (it.route == Route.APP_DIRETO || it.route == Route.DIRECT_ENCRYPTED)
                    }
                }
                val smsInboxById = viewModel.clientSmsInboxMessages.associateBy { it.id }
                val smsSourceMessages = viewModel.clientSmsInboxMessages.map { sms ->
                    Message(
                        id = sms.id,
                        clientId = 0,
                        text = sms.displayText,
                        sentByOperator = true,
                        timestamp = sms.timestamp,
                        route = if (sms.encrypted) Route.DIRECT_ENCRYPTED else Route.SIM,
                        delivered = true
                    )
                }
                val clientMessages = (appSourceMessages + smsSourceMessages)
                    .distinctBy { it.id }
                    .sortedByDescending { it.timestamp }
                    .filter { msg ->
                        searchQuery.isBlank() || msg.text.contains(searchQuery, ignoreCase = true)
                    }
                if (clientMessages.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(
                            if (viewModel.clientLink == null && !viewModel.clientLinked && viewModel.clientSmsInboxMessages.isEmpty()) {
                                "Nenhuma mensagem recebida ainda.\nAguardando emparelhamento pelo operador ou SMS [MTT]."
                            } else {
                                "Nenhuma mensagem recebida."
                            },
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(clientMessages, key = { it.id }) { msg ->
                            val smsMeta = smsInboxById[msg.id]
                            val isSmsMsg = smsMeta != null
                            val isEncrypted = if (isSmsMsg) smsMeta!!.encrypted else msg.route == Route.DIRECT_ENCRYPTED
                            val displayText = msg.text
                            val canRead = if (isSmsMsg) {
                                viewModel.headsetConnected && (if (isEncrypted) viewModel.clientReadEncryptedRoute else viewModel.clientReadSmsRoute)
                            } else {
                                viewModel.shouldReadMessage(msg.route)
                            }
                            val badgeText = when {
                                isSmsMsg && isEncrypted -> "🔒 SMS (Encriptado)"
                                isSmsMsg -> "SMS (Offline)"
                                isEncrypted -> "🔒 Rota App (Encriptada)"
                                else -> "Rota App"
                            }
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(
                                            text = badgeText + if (smsMeta != null && smsMeta.readCompletedAtMs > 0L) " • Lida" else "",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(sdf.format(Date(msg.timestamp)), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Text(
                                        text = displayText,
                                        fontSize = if (isEncrypted) 11.sp else 13.sp,
                                        fontFamily = if (isEncrypted) androidx.compose.ui.text.font.FontFamily.Monospace else null,
                                        color = if (isEncrypted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                                        maxLines = if (isEncrypted) 4 else Int.MAX_VALUE,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                    )
                                    if (canRead) {
                                        val isThisSpeaking = com.mattaatta.tts.TtsSpeaker.isSpeaking &&
                                            com.mattaatta.tts.TtsSpeaker.activeMessageId == msg.id
                                        val msgContext = androidx.compose.ui.platform.LocalContext.current
                                        Button(
                                            onClick = {
                                                if (isThisSpeaking) {
                                                    com.mattaatta.tts.TtsSpeaker.stop()
                                                } else {
                                                    val spokenText = if (isEncrypted) {
                                                        viewModel.decryptMessageText(msg.text)
                                                    } else {
                                                        msg.text
                                                    }
                                                    com.mattaatta.tts.TtsSpeaker.speak(
                                                        context = msgContext,
                                                        text = spokenText,
                                                        repetitions = viewModel.clientReadRepetitions,
                                                        messageId = msg.id,
                                                        requireHeadset = true
                                                    )
                                                }
                                            },
                                            colors = if (isThisSpeaking) {
                                                ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                                            } else {
                                                ButtonDefaults.buttonColors()
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                if (isThisSpeaking) "⏹ Parar Leitura" else "🔊 Ouvir Mensagem (${viewModel.clientReadRepetitions}x)",
                                                fontSize = 12.sp
                                            )
                                        }
                                    } else if (!viewModel.headsetConnected) {
                                        Text(
                                            "Conecte um auricular para ouvir esta mensagem.",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                ScrollableTabRow(
                    selectedTabIndex = pagerState.currentPage,
                    edgePadding = 0.dp
                ) {
                    val clientsById = remember(viewModel.clients) { viewModel.clients.associateBy { it.id } }
                    val sentBatches = remember(filteredMessages, clientsById) {
                        SentMessageBatchHelper.groupMessages(filteredMessages, clientsById)
                    }
                    Tab(
                        selected = pagerState.currentPage == 0,
                        onClick = { coroutineScope.launch { pagerState.animateScrollToPage(0) } },
                        text = { Text("Enviadas (${sentBatches.size})", fontSize = 11.sp, maxLines = 1) }
                    )
                    Tab(
                        selected = pagerState.currentPage == 1,
                        onClick = { coroutineScope.launch { pagerState.animateScrollToPage(1) } },
                        text = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "Pendentes",
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    color = if (undeliveredMessages.isNotEmpty()) MaterialTheme.colorScheme.error else LocalContentColor.current
                                )
                                if (undeliveredMessages.isNotEmpty()) {
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Badge(containerColor = MaterialTheme.colorScheme.error) {
                                        Text("${undeliveredMessages.size}", fontSize = 9.sp)
                                    }
                                }
                            }
                        }
                    )
                    Tab(
                        selected = pagerState.currentPage == 2,
                        onClick = { coroutineScope.launch { pagerState.animateScrollToPage(2) } },
                        text = { Text("Rascunhos (${filteredDrafts.size})", fontSize = 11.sp, maxLines = 1) }
                    )
                    Tab(
                        selected = pagerState.currentPage == 3,
                        onClick = { coroutineScope.launch { pagerState.animateScrollToPage(3) } },
                        text = { Text("Agendadas (${filteredScheduled.size})", fontSize = 11.sp, maxLines = 1) }
                    )
                }
                if (selectionMode) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { clearSelection() },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = "Cancelar seleção",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Text(
                                    text = "${activeSelectedIds.size} sel.",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(
                                    onClick = { toggleSelectAllActive() },
                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                                ) {
                                    Text(
                                        text = if (allActiveSelected) "Limpar" else "Todas",
                                        fontSize = 11.sp
                                    )
                                }
                                if (pagerState.currentPage == 0 || pagerState.currentPage == 1) {
                                    IconButton(
                                        onClick = { showResendDialog = true },
                                        enabled = activeSelectedIds.isNotEmpty(),
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Filled.Send,
                                            contentDescription = "Reenviar selecionadas",
                                            tint = if (activeSelectedIds.isNotEmpty()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { showBulkDeleteConfirm = true },
                                    enabled = activeSelectedIds.isNotEmpty(),
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = "Apagar selecionadas",
                                        tint = if (activeSelectedIds.isNotEmpty()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))

                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxWidth().weight(1f)
                ) { page ->
                    when (page) {
                        2 -> {
                        // Rascunhos Subtab
                        Box(modifier = Modifier.fillMaxSize()) {
                            if (filteredDrafts.isEmpty()) {
                                EmptyStateView(
                                    icon = Icons.Default.Drafts,
                                    title = "Nenhum rascunho guardado",
                                    subtitle = "Ao sair de uma nova mensagem, ela é salva aqui automaticamente."
                                )
                            } else {
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(bottom = 70.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    items(filteredDrafts, key = { it.id }) { draft ->
                                        val isSelected = selectionMode && draft.id in selectedDraftIds
                                        Card(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .combinedClickable(
                                                    onClick = {
                                                        if (selectionMode) {
                                                            toggleDraftSelection(draft.id)
                                                        } else {
                                                            viewDraftDialog = draft
                                                        }
                                                    },
                                                    onLongClick = {
                                                        if (!selectionMode) {
                                                            selectionMode = true
                                                            selectedDraftIds = setOf(draft.id)
                                                        } else {
                                                            toggleDraftSelection(draft.id)
                                                        }
                                                    }
                                                ),
                                            shape = RoundedCornerShape(14.dp),
                                            border = BorderStroke(
                                                1.dp,
                                                if (isSelected) MaterialTheme.colorScheme.primary else MattaattaColors.CardBorder
                                            ),
                                            colors = if (isSelected) {
                                                CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
                                            } else {
                                                CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                                            },
                                            elevation = CardDefaults.cardElevation(1.dp)
                                        ) {
                                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text("Rascunho de Mensagem", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
                                                    if (selectionMode) {
                                                        Checkbox(
                                                            checked = isSelected,
                                                            onCheckedChange = { toggleDraftSelection(draft.id) },
                                                            modifier = Modifier.size(24.dp)
                                                        )
                                                    }
                                                }
                                                val instsStr = draft.institutions.filter { it.value }.keys.joinToString(", ")
                                                val discsStr = draft.disciplines.filter { it.value }.keys.joinToString(", ")
                                                if (instsStr.isNotBlank()) Text("Instituições: $instsStr", fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                if (discsStr.isNotBlank()) Text("Disciplinas: $discsStr", fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                if (draft.messageText.isNotBlank()) Text("Texto: ${draft.messageText}", fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)

                                                if (!selectionMode) {
                                                    Spacer(modifier = Modifier.height(4.dp))
                                                    Button(
                                                        onClick = {
                                                            selectedInstitutions.clear()
                                                            selectedInstitutions.putAll(draft.institutions)
                                                            selectedDisciplinesMap.clear()
                                                            selectedDisciplinesMap.putAll(draft.disciplines)
                                                            clientSelectionState.clear()
                                                            clientSelectionState.putAll(draft.clientSelection)
                                                            messageTextInput = draft.messageText
                                                            messageTextInputSecond = draft.messageTextSecond
                                                            dateTimeInput = draft.dateTime
                                                            showCreateWizard = true
                                                        },
                                                        modifier = Modifier.fillMaxWidth().height(32.dp)
                                                    ) {
                                                        Text("Continuar Rascunho", fontSize = 11.sp)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    0 -> {
                        // Enviadas Subtab (agrupadas por envio em lote)
                        val clientsById = remember(viewModel.clients) { viewModel.clients.associateBy { it.id } }
                        val sentBatches = remember(filteredMessages, clientsById) {
                            SentMessageBatchHelper.groupMessages(filteredMessages, clientsById)
                        }
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 70.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (sentBatches.isEmpty()) {
                                item {
                                    Box(modifier = Modifier.fillMaxWidth().padding(top = 48.dp)) {
                                        EmptyStateView(
                                            icon = Icons.Default.MarkEmailRead,
                                            title = "Nenhuma mensagem enviada",
                                            subtitle = "As mensagens enviadas pelo operador aparecem aqui."
                                        )
                                    }
                                }
                            } else {
                                items(sentBatches, key = { it.id }) { batch ->
                                    val batchMsgIds = batch.messages.map { it.id }.toSet()
                                    val isSelected = selectionMode && batchMsgIds.all { it in selectedMessageIds }
                                    val discLabel = batch.disciplines.joinToString(", ").ifBlank { "Geral" }
                                    val isInfoBatch = batch.disciplines.any { it.equals("Informativa", ignoreCase = true) }
                                    val instLabel = batch.institutions.joinToString(", ").ifBlank { "Geral" }
                                    val routesLabel = batch.routes.joinToString(", ") { routeLabels[it] ?: it.name }
                                    val formattedDate = sdf.format(Date(batch.timestamp))
                                    val progressFraction = if (batch.totalCount == 0) 0f else batch.deliveredCount.toFloat() / batch.totalCount.toFloat()

                                    Card(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .combinedClickable(
                                                onClick = {
                                                    if (selectionMode) {
                                                        selectedMessageIds = if (isSelected) {
                                                            selectedMessageIds - batchMsgIds
                                                        } else {
                                                            selectedMessageIds + batchMsgIds
                                                        }
                                                    } else {
                                                        viewBatchDialog = batch
                                                    }
                                                },
                                                onLongClick = {
                                                    if (!selectionMode) {
                                                        selectionMode = true
                                                        selectedMessageIds = batchMsgIds
                                                    } else {
                                                        selectedMessageIds = if (isSelected) {
                                                            selectedMessageIds - batchMsgIds
                                                        } else {
                                                            selectedMessageIds + batchMsgIds
                                                        }
                                                    }
                                                }
                                            ),
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(
                                            1.dp,
                                            when {
                                                isSelected -> MaterialTheme.colorScheme.primary
                                                isInfoBatch -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.7f)
                                                else -> MattaattaColors.CardBorder
                                            }
                                        ),
                                        colors = if (isSelected) {
                                            CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
                                        } else {
                                            CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                                        },
                                        elevation = CardDefaults.cardElevation(1.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(12.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                                Text(
                                                    text = if (isInfoBatch) "📢 Informativa" else "📚 Disciplina: $discLabel",
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 13.sp,
                                                    color = if (isInfoBatch) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "Instituição: $instLabel",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "Data/Hora: $formattedDate • Rotas: $routesLabel",
                                                    fontSize = 11.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = "Entrega: ${batch.deliveryPercent}% (${batch.deliveredCount}/${batch.totalCount})",
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = if (batch.deliveryPercent == 100) MattaattaColors.Success else MaterialTheme.colorScheme.error
                                                    )
                                                }
                                                LinearProgressIndicator(
                                                    progress = { progressFraction },
                                                    modifier = Modifier.fillMaxWidth().height(5.dp),
                                                    color = if (batch.deliveryPercent == 100) MattaattaColors.Success else MaterialTheme.colorScheme.primary,
                                                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                                                )
                                            }
                                            if (viewModel.isOperatorMode && selectionMode) {
                                                Checkbox(
                                                    checked = isSelected,
                                                    onCheckedChange = {
                                                        selectedMessageIds = if (isSelected) {
                                                            selectedMessageIds - batchMsgIds
                                                        } else {
                                                            selectedMessageIds + batchMsgIds
                                                        }
                                                    }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    3 -> {
                        // Agendadas Subtab
                        if (filteredScheduled.isEmpty()) {
                            EmptyStateView(
                                icon = Icons.Default.Schedule,
                                title = "Nenhuma mensagem agendada",
                                subtitle = "Programe envios futuros ao criar uma nova mensagem."
                            )
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(bottom = 70.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(filteredScheduled, key = { it.id }) { sched ->
                                    val isSelected = selectionMode && sched.id in selectedScheduledIds
                                    Card(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .combinedClickable(
                                                onClick = {
                                                    if (selectionMode) {
                                                        toggleScheduledSelection(sched.id)
                                                    }
                                                },
                                                onLongClick = {
                                                    if (!selectionMode) {
                                                        selectionMode = true
                                                        selectedScheduledIds = setOf(sched.id)
                                                    } else {
                                                        toggleScheduledSelection(sched.id)
                                                    }
                                                }
                                            ),
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(
                                            1.dp,
                                            if (isSelected) MaterialTheme.colorScheme.primary else MattaattaColors.CardBorder
                                        ),
                                        colors = CardDefaults.cardColors(
                                            containerColor = if (isSelected) {
                                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                            } else {
                                                MaterialTheme.colorScheme.surface
                                            }
                                        ),
                                        elevation = CardDefaults.cardElevation(1.dp)
                                    ) {
                                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "Agendada: ${sdf.format(Date(sched.scheduledTimestamp))}",
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 12.sp,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                                if (selectionMode) {
                                                    Checkbox(
                                                        checked = isSelected,
                                                        onCheckedChange = { toggleScheduledSelection(sched.id) },
                                                        modifier = Modifier.size(24.dp)
                                                    )
                                                } else {
                                                    Text(
                                                        text = "${sched.clientIds.size} dest.",
                                                        fontSize = 11.sp,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                            if (sched.discipline.isNotBlank()) {
                                                Text("Disciplinas: ${sched.discipline}", fontSize = 11.sp, color = MaterialTheme.colorScheme.secondary)
                                            }
                                            Text(sched.text, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                            Text("Rotas: ${sched.routes.joinToString(", ")}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            if (!selectionMode) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Button(
                                                        onClick = { viewModel.sendScheduledNow(sched.id) },
                                                        modifier = Modifier.weight(1f).height(32.dp),
                                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                                    ) {
                                                        Text("Enviar Agora", fontSize = 11.sp)
                                                    }
                                                    OutlinedButton(
                                                        onClick = { viewModel.deleteScheduledMessage(sched.id) },
                                                        modifier = Modifier.weight(1f).height(32.dp),
                                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                                    ) {
                                                        Text("Cancelar", fontSize = 11.sp, color = MaterialTheme.colorScheme.error)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    1 -> {
                        // Pendentes Subtab
                        if (filteredPendingMessages.isEmpty() && viewModel.lastResendSummary == null) {
                            EmptyStateView(
                                icon = Icons.Default.MarkEmailRead,
                                title = "Tudo entregue",
                                subtitle = "Nenhuma mensagem pendente de entrega."
                            )
                        } else {
                            val pendingClientsById = remember(viewModel.clients) { viewModel.clients.associateBy { it.id } }
                            val pendingBatches = remember(filteredPendingMessages, pendingClientsById) {
                                SentMessageBatchHelper.groupMessages(filteredPendingMessages, pendingClientsById)
                            }
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(bottom = 70.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (undeliveredMessages.isNotEmpty() || viewModel.lastResendSummary != null) {
                                    item(key = "pending_header_card") {
                                        Card(
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(14.dp),
                                            border = BorderStroke(
                                                1.dp,
                                                if (undeliveredMessages.isNotEmpty()) {
                                                    MaterialTheme.colorScheme.error.copy(alpha = 0.4f)
                                                } else {
                                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                                                }
                                            ),
                                            colors = CardDefaults.cardColors(
                                                containerColor = if (undeliveredMessages.isNotEmpty()) {
                                                    MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.65f)
                                                } else {
                                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                                }
                                            )
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(14.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                if (undeliveredMessages.isNotEmpty()) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.WarningAmber,
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.error,
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                        Text(
                                                            "${undeliveredMessages.size} mensagem(ns) pendente(s)",
                                                            fontWeight = FontWeight.Bold,
                                                            fontSize = 13.sp,
                                                            color = MaterialTheme.colorScheme.onErrorContainer
                                                        )
                                                    }
                                                    Text(
                                                        "Pode reenviar todas agora ou individualmente. Apenas mensagens efetivamente entregues saem desta lista.",
                                                        fontSize = 11.sp,
                                                        color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.9f)
                                                    )
                                                    Button(
                                                        onClick = { viewModel.resendUndeliveredMessages() },
                                                        enabled = !viewModel.isResendingUndeliveredEncrypted,
                                                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                                                        modifier = Modifier.height(34.dp),
                                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp)
                                                    ) {
                                                        Text(
                                                            if (viewModel.isResendingUndeliveredEncrypted) "A reenviar..." else "Reenviar Todas",
                                                            fontSize = 11.sp
                                                        )
                                                    }
                                                }
                                                viewModel.lastResendSummary?.let { summary ->
                                                    Text(
                                                        text = summary,
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = if (undeliveredMessages.isNotEmpty()) {
                                                            MaterialTheme.colorScheme.onErrorContainer
                                                        } else {
                                                            MaterialTheme.colorScheme.onPrimaryContainer
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                items(pendingBatches, key = { it.id }) { batch ->
                                    val batchIds = remember(batch.messages) { batch.messages.map { it.id }.toSet() }
                                    val isSelected = selectionMode && batchIds.isNotEmpty() && batchIds.all { it in selectedPendingIds }
                                    val isInfoBatch = batch.disciplines.isEmpty() || (batch.disciplines.size == 1 && batch.disciplines.first().equals("Geral", ignoreCase = true))
                                    val discLabel = if (isInfoBatch) "Informativa" else batch.disciplines.joinToString(", ")
                                    val instLabel = batch.institutions.joinToString(", ").ifBlank { "Sem Instituição" }
                                    val routesText = batch.routes.joinToString(", ") { route ->
                                        when (route) {
                                            Route.SIM -> "SIM"
                                            Route.APP_DIRETO -> "App"
                                            Route.DIRECT_ENCRYPTED -> "App 🔒"
                                            Route.TWILIO -> "Gateway"
                                            else -> route.name
                                        }
                                    }
                                    val uniqueClientCount = batch.messages.map { it.clientId }.distinct().size
                                    val previewText = batch.messages.firstOrNull()?.text.orEmpty()
                                    val toggleBatch: () -> Unit = {
                                        selectedPendingIds = if (batchIds.all { it in selectedPendingIds }) {
                                            selectedPendingIds - batchIds
                                        } else {
                                            selectedPendingIds + batchIds
                                        }
                                    }

                                    Card(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .combinedClickable(
                                                onClick = {
                                                    if (selectionMode) {
                                                        toggleBatch()
                                                    } else {
                                                        viewBatchDialog = batch
                                                    }
                                                },
                                                onLongClick = {
                                                    if (!selectionMode) {
                                                        selectionMode = true
                                                        selectedPendingIds = batchIds
                                                    } else {
                                                        toggleBatch()
                                                    }
                                                }
                                            ),
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(
                                            1.dp,
                                            if (isSelected) MaterialTheme.colorScheme.primary else MattaattaColors.CardBorder
                                        ),
                                        colors = if (isSelected) {
                                            CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
                                        } else {
                                            CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                                        },
                                        elevation = CardDefaults.cardElevation(1.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(12.dp),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(34.dp)
                                                    .background(
                                                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                                                        shape = CircleShape
                                                    ),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(
                                                    text = "${batch.messages.size}",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onErrorContainer
                                                )
                                            }
                                            Column(
                                                modifier = Modifier.weight(1f),
                                                verticalArrangement = Arrangement.spacedBy(3.dp)
                                            ) {
                                                Text(
                                                    text = if (isInfoBatch) "📢 Informativa" else "📚 Disciplina: $discLabel",
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 13.sp,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "$instLabel • $uniqueClientCount cliente(s)",
                                                    fontSize = 11.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "Data/Hora: ${sdf.format(Date(batch.timestamp))} • Rotas: $routesText",
                                                    fontSize = 10.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "⏳ Pendente: ${batch.messages.size} envio(s)",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.error
                                                )
                                                if (previewText.isNotBlank()) {
                                                    Text(
                                                        text = previewText,
                                                        fontSize = 11.sp,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                                                    )
                                                }
                                            }
                                            if (selectionMode) {
                                                Checkbox(
                                                    checked = isSelected,
                                                    onCheckedChange = { toggleBatch() }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Wizard Dialog for New Message (Multi-Discipline Checkboxes & Dynamic Colored Fields)
    if (showCreateWizard) {
        val isInfoMode = wizardMessageMode == "INFORMATIVA"
        val chosenInsts = if (isInfoMode) {
            viewModel.configuredInstitutions.filter { infoSelectedInstitutions[it] == true }
        } else {
            viewModel.configuredInstitutions.filter { selectedInstitutions[it] == true }
        }

        // Gather all disciplines (different names or dates/schedules) of all courses of selected institutions
        val availableDiscOptions = remember(chosenInsts, viewModel.institutionCourses, viewModel.institutionCourseDisciplines, viewModel.disciplineSchedules) {
            val list = mutableListOf<DiscOption>()
            chosenInsts.forEach { inst ->
                val courses = viewModel.institutionCourses[inst] ?: emptyList()
                courses.forEach { course ->
                    val discs = viewModel.getDisciplinesForCourse(inst, course)
                    discs.forEach { disc ->
                        val sched = viewModel.getSchedule(inst, course, disc)
                        list.add(DiscOption(inst, course, disc, sched))
                    }
                }
            }
            list.distinctBy { it.optionKey }
        }

        val validKeys = availableDiscOptions.map { it.optionKey }.toSet()
        LaunchedEffect(validKeys) {
            selectedDisciplinesMap.keys.toList().forEach { k ->
                if (!validKeys.contains(k)) selectedDisciplinesMap.remove(k)
            }
        }

        val chosenOptsList = availableDiscOptions.filter { selectedDisciplinesMap[it.optionKey] == true }
        val chosenDisciplinesList = if (isInfoMode) emptyList() else chosenOptsList.map { it.disc }

        val availableInfoCourses = remember(chosenInsts, viewModel.institutionCourses) {
            chosenInsts.flatMap { inst ->
                (viewModel.institutionCourses[inst] ?: emptyList()).map { course ->
                    inst to course
                }
            }.distinct()
        }
        LaunchedEffect(availableInfoCourses) {
            val validCourseKeys = availableInfoCourses.map { "${it.first}::${it.second}" }.toSet()
            selectedInfoCourses.keys.toList().forEach { k ->
                if (k !in validCourseKeys) selectedInfoCourses.remove(k)
            }
        }
        val chosenInfoCourseKeys = selectedInfoCourses.filter { it.value }.keys.toSet()

        // Reset recipient manual selection list cleanly per mode
        LaunchedEffect(selectedInstitutions.toMap(), selectedDisciplinesMap.toMap()) {
            if (!isInfoMode) clientSelectionState.clear()
        }
        LaunchedEffect(infoSelectedInstitutions.toMap(), selectedInfoCourses.toMap()) {
            if (isInfoMode) infoClientSelectionState.clear()
        }

        val activeClientSelection = if (isInfoMode) infoClientSelectionState else clientSelectionState

        // Recipients appear based on mode:
        // - MATTAATTA: selected institution + discipline (+ schedule match)
        // - INFORMATIVA: selected institution + optional course(s) (no discipline/schedule required)
        val compatibleClients = if (isInfoMode) {
            if (chosenInsts.isEmpty()) {
                emptyList()
            } else {
                viewModel.clients.filter { client ->
                    val belongsToSelectedInst = client.institutions.any { inst -> chosenInsts.contains(inst) }
                    if (!belongsToSelectedInst) return@filter false
                    if (chosenInfoCourseKeys.isEmpty()) return@filter true

                    chosenInfoCourseKeys.any { key ->
                        val parts = key.split("::", limit = 2)
                        val inst = parts.getOrNull(0) ?: return@any false
                        val course = parts.getOrNull(1) ?: return@any false
                        client.coursesForInstitution(inst, viewModel.institutionCourses).contains(course)
                    }
                }.sortedWith(compareBy(java.text.Collator.getInstance(Locale("pt", "PT"))) { it.name })
            }
        } else if (chosenInsts.isEmpty() || chosenOptsList.isEmpty()) {
            emptyList()
        } else {
            viewModel.clients.filter { client ->
                val belongsToSelectedInst = client.institutions.any { inst -> chosenInsts.contains(inst) }
                if (!belongsToSelectedInst) return@filter false

                chosenOptsList.any { opt ->
                    val takesDisc = client.disciplines.contains(opt.disc)
                    if (!takesDisc) return@filter false

                    val clientInsts = client.institutions.filter { chosenInsts.contains(it) }
                    val hasScheduleMatch = clientInsts.any { inst ->
                        if (client.courses.isNotEmpty()) {
                            client.courses.any { course ->
                                val sched = viewModel.getSchedule(inst, course, opt.disc)
                                sched == opt.schedule || isDateMatchingSchedule(client.examDate, opt.schedule)
                            }
                        } else {
                            val sched = viewModel.getSchedule(inst, "", opt.disc)
                            sched == opt.schedule || isDateMatchingSchedule(client.examDate, opt.schedule)
                        }
                    } || isDateMatchingSchedule(client.examDate, opt.schedule) || opt.schedule.isBlank()

                    hasScheduleMatch
                }
            }.sortedWith(compareBy(java.text.Collator.getInstance(Locale("pt", "PT"))) { it.name })
        }

        val criteriaChosen = if (isInfoMode) {
            chosenInsts.isNotEmpty()
        } else {
            chosenInsts.isNotEmpty() && chosenDisciplinesList.isNotEmpty()
        }
        val selectedCount = compatibleClients.count { activeClientSelection[it.id] != false }

        // Check if 2 disciplines have coincident date/time schedule
        val isCoincidentSchedule = !isInfoMode && chosenOptsList.size == 2 && chosenOptsList[0].schedule == chosenOptsList[1].schedule && chosenOptsList[0].schedule.isNotBlank()

        // Enable send button only if routes are selected as well
        val messageFilled = if (isInfoMode) {
            infoMessageText.isNotBlank()
        } else if (chosenOptsList.size == 2 && isCoincidentSchedule) {
            messageTextInput.isNotBlank() || messageTextInputSecond.isNotBlank()
        } else if (chosenDisciplinesList.size == 2) {
            messageTextInput.isNotBlank() && messageTextInputSecond.isNotBlank()
        } else {
            messageTextInput.isNotBlank()
        }
        val anyRouteSelected = selectedWizardRouteStates.values.any { it != RouteSelectionState.NONE }
        val canSend = criteriaChosen && selectedCount > 0 && messageFilled && anyRouteSelected

        Dialog(
            onDismissRequest = {
                viewModel.saveMessageDraft(
                    selectedInstitutions.toMap(),
                    selectedDisciplinesMap.toMap(),
                    clientSelectionState.toMap(),
                    messageTextInput,
                    messageTextInputSecond,
                    dateTimeInput
                )
                showCreateWizard = false
            }
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 640.dp)
                    .wrapContentHeight()
                    .padding(4.dp),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .wrapContentHeight()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Criar Nova Mensagem", fontWeight = FontWeight.Bold, fontSize = 15.sp)

                    // Mode selector: Mattaatta | Informativa (isolated state + confirmation when leaving non-empty mode)
                    val hasMattaattaData = selectedInstitutions.values.any { it } ||
                        selectedDisciplinesMap.values.any { it } ||
                        messageTextInput.isNotBlank() ||
                        messageTextInputSecond.isNotBlank()
                    val hasInformativaData = infoSelectedInstitutions.values.any { it } ||
                        selectedInfoCourses.values.any { it } ||
                        infoMessageText.isNotBlank()

                    fun requestModeSwitch(targetMode: String) {
                        if (targetMode == wizardMessageMode) return
                        val shouldConfirm = if (isInfoMode) hasInformativaData else hasMattaattaData
                        if (shouldConfirm) {
                            pendingModeSwitch = targetMode
                        } else {
                            wizardMessageMode = targetMode
                        }
                    }

                    val modeAccentColor = if (isInfoMode) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (!isInfoMode) {
                            Button(
                                onClick = { requestModeSwitch("MATTAATTA") },
                                modifier = Modifier.weight(1f).height(34.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                            ) {
                                Text("📚 Mattaatta", fontSize = 12.sp, maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = { requestModeSwitch("INFORMATIVA") },
                                modifier = Modifier.weight(1f).height(34.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.tertiary),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.6f))
                            ) {
                                Text("📢 Informativa", fontSize = 12.sp, maxLines = 1)
                            }
                        } else {
                            OutlinedButton(
                                onClick = { requestModeSwitch("MATTAATTA") },
                                modifier = Modifier.weight(1f).height(34.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.primary),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.6f))
                            ) {
                                Text("📚 Mattaatta", fontSize = 12.sp, maxLines = 1)
                            }
                            Button(
                                onClick = { requestModeSwitch("INFORMATIVA") },
                                modifier = Modifier.weight(1f).height(34.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.tertiary,
                                    contentColor = MaterialTheme.colorScheme.onTertiary
                                )
                            ) {
                                Text("📢 Informativa", fontSize = 12.sp, maxLines = 1)
                            }
                        }
                    }

                    // Active mode banner
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(8.dp),
                        color = if (isInfoMode) {
                            MaterialTheme.colorScheme.tertiary.copy(alpha = 0.14f)
                        } else {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                        },
                        border = BorderStroke(1.dp, modeAccentColor.copy(alpha = 0.45f))
                    ) {
                        Text(
                            text = if (isInfoMode) {
                                "📢 Modo Informativa — aviso por instituição / curso"
                            } else {
                                "📚 Modo Mattaatta — envio por disciplina e horário"
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = modeAccentColor,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                            .imePadding(),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val totalInsts = viewModel.configuredInstitutions.size
                        Text("Instituições ($totalInsts):", fontWeight = FontWeight.Bold, fontSize = 11.sp, maxLines = 1)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 85.dp)
                                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                                .padding(4.dp)
                        ) {
                            LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                items(viewModel.configuredInstitutions) { inst ->
                                    val isSelected = if (isInfoMode) {
                                        infoSelectedInstitutions[inst] == true
                                    } else {
                                        selectedInstitutions[inst] == true
                                    }
                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(26.dp)
                                            .combinedClickable(
                                                onLongClick = {
                                                    if (isInfoMode) {
                                                        infoSelectedInstitutions[inst] = !isSelected
                                                    } else {
                                                        selectedInstitutions[inst] = !isSelected
                                                        if (selectedInstitutions[inst] == false) {
                                                            val instCourses = viewModel.institutionCourses[inst] ?: emptyList()
                                                            val instDiscs = instCourses.flatMap { c -> viewModel.getDisciplinesForCourse(inst, c) }
                                                            instDiscs.forEach { d -> selectedDisciplinesMap.remove(d) }
                                                        }
                                                    }
                                                },
                                                onClick = {
                                                    if (isInfoMode) {
                                                        infoSelectedInstitutions[inst] = !isSelected
                                                    }
                                                }
                                            ),
                                        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                                        shape = MaterialTheme.shapes.small
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(inst, fontSize = 11.sp, maxLines = 1, modifier = Modifier.weight(1f))
                                            Box(modifier = Modifier.scale(0.55f)) {
                                                Checkbox(checked = isSelected, onCheckedChange = { })
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (isInfoMode) {
                            Text("Cursos (opcional — vazio = toda a instituição):", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                            val courseContainerMaxHeight = when (availableInfoCourses.size) {
                                0 -> 36.dp
                                1 -> 34.dp
                                2 -> 64.dp
                                else -> 96.dp
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = courseContainerMaxHeight)
                                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                                    .padding(4.dp)
                            ) {
                                if (availableInfoCourses.isEmpty()) {
                                    Text(
                                        if (chosenInsts.isEmpty()) "Selecione instituições primeiro."
                                        else "Sem cursos configurados para a(s) instituição(ões).",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                } else {
                                    LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        items(availableInfoCourses) { (instName, courseName) ->
                                            val key = "$instName::$courseName"
                                            val isChecked = selectedInfoCourses[key] == true
                                            Surface(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(28.dp)
                                                    .clickable { selectedInfoCourses[key] = !isChecked },
                                                color = if (isChecked) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
                                                shape = MaterialTheme.shapes.small
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Text("$courseName ($instName)", fontSize = 10.sp, maxLines = 1, modifier = Modifier.weight(1f))
                                                    Box(modifier = Modifier.scale(0.55f)) {
                                                        Checkbox(checked = isChecked, onCheckedChange = null)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                        // Disciplines Selection with Checkboxes & Dynamic Height (up to 2 disciplines with same date and time allowed)
                        Text("Disciplinas (Até 2 com mesma data e hora):", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        val discContainerMaxHeight = when (availableDiscOptions.size) {
                            0 -> 36.dp
                            1 -> 34.dp
                            2 -> 64.dp
                            else -> 96.dp
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = discContainerMaxHeight)
                                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                                .padding(4.dp)
                        ) {
                            if (availableDiscOptions.isEmpty()) {
                                Text("Selecione instituições primeiro.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } else {
                                LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    items(availableDiscOptions) { opt ->
                                        val isChecked = selectedDisciplinesMap[opt.optionKey] == true
                                        val discSchedule = opt.schedule

                                        val canToggle = isChecked || (chosenOptsList.size < 2 && (chosenOptsList.isEmpty() || run {
                                            val firstOpt = chosenOptsList.first()
                                            val isDifferentDiscAndCourse = firstOpt.disc != opt.disc && firstOpt.course != opt.course
                                            firstOpt.schedule == opt.schedule && !isDifferentDiscAndCourse
                                        }))

                                        Surface(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(28.dp)
                                                .combinedClickable(
                                                    onLongClick = {
                                                        if (!isChecked && !canToggle) return@combinedClickable
                                                        selectedDisciplinesMap[opt.optionKey] = !isChecked
                                                    },
                                                    onClick = { }
                                                ),
                                            color = if (isChecked) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
                                            shape = MaterialTheme.shapes.small
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text("${opt.disc} ($discSchedule)", fontSize = 10.sp, maxLines = 1, modifier = Modifier.weight(1f))
                                                Box(modifier = Modifier.scale(0.55f)) {
                                                    Checkbox(
                                                        checked = isChecked,
                                                        onCheckedChange = { }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        }

                        // Destinatários (Shown ONLY when discipline is selected, with warning icon reflected if client has warning signal)
                        if (criteriaChosen) {
                            Text("Destinatários ($selectedCount/${compatibleClients.size}):", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 75.dp)
                                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                                    .padding(2.dp)
                            ) {
                                LazyColumn(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                    itemsIndexed(compatibleClients) { index, client ->
                                        val isSelected = activeClientSelection[client.id] ?: true
                                        val hasWarning = client.phones.isEmpty() || client.institutions.isEmpty() || client.courses.isEmpty() || client.name.contains("⚠️")
                                        val warningPrefix = if (hasWarning) "⚠️ " else ""

                                        Surface(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(26.dp)
                                                .combinedClickable(
                                                    onLongClick = { activeClientSelection[client.id] = !isSelected },
                                                    onClick = { if (isInfoMode) activeClientSelection[client.id] = !isSelected }
                                                ),
                                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f) else MaterialTheme.colorScheme.surface
                                        ) {
                                            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                                Text("$warningPrefix${client.name}", fontSize = 11.sp, maxLines = 1, modifier = Modifier.weight(1f))
                                                Box(modifier = Modifier.scale(0.55f)) {
                                                    Checkbox(checked = isSelected, onCheckedChange = { })
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Dynamic Message Fields
                        val boxBg = MaterialTheme.colorScheme.surfaceVariant
                        val primaryBorder = MaterialTheme.colorScheme.primary
                        val secondaryBorder = MaterialTheme.colorScheme.secondary

                        if (chosenDisciplinesList.size == 1) {
                            val discName = chosenDisciplinesList.first().uppercase()
                            Text(
                                text = "Texto da Mensagem ($discName)",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = primaryBorder
                            )
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 56.dp, max = 120.dp)
                                    .border(1.5.dp, primaryBorder, RoundedCornerShape(10.dp)),
                                color = boxBg,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Box(modifier = Modifier.padding(10.dp)) {
                                    if (messageTextInput.isEmpty()) {
                                        Text("Escreva a mensagem...", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
                                    }
                                    BasicTextField(
                                        value = messageTextInput,
                                        onValueChange = { messageTextInput = it },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .verticalScroll(rememberScrollState()),
                                        cursorBrush = SolidColor(primaryBorder),
                                        textStyle = LocalTextStyle.current.copy(fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
                                    )
                                }
                            }
                            val smsCount = ((messageTextInput.length - 1).coerceAtLeast(0) / 160) + 1
                            Text(
                                text = "${messageTextInput.length} carateres • ~$smsCount SMS",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.fillMaxWidth(),
                                textAlign = TextAlign.End
                            )
                        } else if (chosenDisciplinesList.size == 2) {
                            val disc1 = chosenDisciplinesList[0]
                            val disc2 = chosenDisciplinesList[1]

                            Text(
                                text = "Mensagem 1 (${disc1.uppercase()})",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = primaryBorder
                            )
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp, max = 108.dp)
                                    .border(1.5.dp, primaryBorder, RoundedCornerShape(10.dp)),
                                color = boxBg,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Box(modifier = Modifier.padding(8.dp)) {
                                    BasicTextField(
                                        value = messageTextInput,
                                        onValueChange = { messageTextInput = it },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .verticalScroll(rememberScrollState()),
                                        cursorBrush = SolidColor(primaryBorder),
                                        textStyle = LocalTextStyle.current.copy(fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
                                    )
                                }
                            }
                            Text(
                                text = "${messageTextInput.length} carateres",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.fillMaxWidth(),
                                textAlign = TextAlign.End
                            )

                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Mensagem 2 (${disc2.uppercase()})",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = secondaryBorder
                            )
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp, max = 108.dp)
                                    .border(1.5.dp, secondaryBorder, RoundedCornerShape(10.dp)),
                                color = boxBg,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Box(modifier = Modifier.padding(8.dp)) {
                                    BasicTextField(
                                        value = messageTextInputSecond,
                                        onValueChange = { messageTextInputSecond = it },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .verticalScroll(rememberScrollState()),
                                        cursorBrush = SolidColor(secondaryBorder),
                                        textStyle = LocalTextStyle.current.copy(fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
                                    )
                                }
                            }
                            Text(
                                text = "${messageTextInputSecond.length} carateres",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.fillMaxWidth(),
                                textAlign = TextAlign.End
                            )
                        } else {
                            val currentTextVal = if (isInfoMode) infoMessageText else messageTextInput
                            Text(
                                text = if (isInfoMode) "Texto da Mensagem Informativa:" else "Texto da Mensagem:",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = if (isInfoMode) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurface
                            )
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 56.dp, max = 120.dp)
                                    .border(
                                        1.dp,
                                        if (isInfoMode) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outlineVariant,
                                        RoundedCornerShape(10.dp)
                                    ),
                                color = boxBg,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Box(modifier = Modifier.padding(10.dp)) {
                                    BasicTextField(
                                        value = currentTextVal,
                                        onValueChange = {
                                            if (isInfoMode) infoMessageText = it else messageTextInput = it
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .verticalScroll(rememberScrollState()),
                                        cursorBrush = SolidColor(modeAccentColor),
                                        textStyle = LocalTextStyle.current.copy(fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
                                    )
                                }
                            }
                            Text(
                                text = "${currentTextVal.length} carateres",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.fillMaxWidth(),
                                textAlign = TextAlign.End
                            )
                        }

                    }

                    val wizardContext = LocalContext.current
                    var scheduleTimeError by remember { mutableStateOf<String?>(null) }
                    val isScheduledFuture = remember(dateTimeInput) {
                        try {
                            val parsed = sdf.parse(dateTimeInput)
                            parsed != null && parsed.time > System.currentTimeMillis()
                        } catch (_: Exception) {
                            false
                        }
                    }
                    val openFutureSchedulePicker = {
                        val nowCal = java.util.Calendar.getInstance()
                        val startCal = java.util.Calendar.getInstance().apply {
                            if (isScheduledFuture) {
                                try {
                                    sdf.parse(dateTimeInput)?.let { time = it }
                                } catch (_: Exception) {}
                            } else {
                                add(java.util.Calendar.HOUR_OF_DAY, 1)
                                set(java.util.Calendar.SECOND, 0)
                                set(java.util.Calendar.MILLISECOND, 0)
                            }
                        }
                        val dateDialog = DatePickerDialog(
                            wizardContext,
                            { _, y, m, d ->
                                TimePickerDialog(
                                    wizardContext,
                                    { _, h, min ->
                                        val pickedCal = java.util.Calendar.getInstance().apply {
                                            set(y, m, d, h, min, 0)
                                            set(java.util.Calendar.MILLISECOND, 0)
                                        }
                                        if (pickedCal.timeInMillis > System.currentTimeMillis()) {
                                            dateTimeInput = String.format(
                                                Locale.getDefault(),
                                                "%02d-%02d-%d %02d:%02d",
                                                d,
                                                m + 1,
                                                y,
                                                h,
                                                min
                                            )
                                            scheduleTimeError = null
                                        } else {
                                            scheduleTimeError = "Escolha um horário futuro."
                                        }
                                    },
                                    startCal.get(java.util.Calendar.HOUR_OF_DAY),
                                    startCal.get(java.util.Calendar.MINUTE),
                                    true
                                ).show()
                            },
                            startCal.get(java.util.Calendar.YEAR),
                            startCal.get(java.util.Calendar.MONTH),
                            startCal.get(java.util.Calendar.DAY_OF_MONTH)
                        )
                        val todayStart = java.util.Calendar.getInstance().apply {
                            timeInMillis = nowCal.timeInMillis
                            set(java.util.Calendar.HOUR_OF_DAY, 0)
                            set(java.util.Calendar.MINUTE, 0)
                            set(java.util.Calendar.SECOND, 0)
                            set(java.util.Calendar.MILLISECOND, 0)
                        }
                        dateDialog.datePicker.minDate = todayStart.timeInMillis
                        dateDialog.show()
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        allRoutes.forEach { route ->
                            val state = selectedWizardRouteStates[route] ?: RouteSelectionState.NONE
                            RouteChipWithLockBadge(
                                label = routeLabels[route] ?: route.name,
                                state = state,
                                onClick = { selectedWizardRouteStates[route] = state.next() }
                            )
                        }
                    }

                    // Checkbox strictly below routes row, shown whenever any route is selected
                    val anyWizardRouteSelected = selectedWizardRouteStates.values.any { it != RouteSelectionState.NONE }
                    if (anyWizardRouteSelected) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { forwardToUnlockedPhone = !forwardToUnlockedPhone }
                                .padding(horizontal = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = forwardToUnlockedPhone,
                                onCheckedChange = { forwardToUnlockedPhone = it }
                            )
                            Text(
                                text = "Reencaminhar pela App para nº com cadeado aberto (não encriptado)",
                                fontSize = 11.sp,
                                lineHeight = 14.sp
                            )
                        }
                    }

                    // Schedule button strictly below the routes row
                    if (isScheduledFuture) {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                modifier = Modifier.wrapContentWidth().height(38.dp),
                                shape = RoundedCornerShape(19.dp),
                                color = Color.Transparent,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxHeight(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(38.dp)
                                            .fillMaxHeight()
                                            .clickable {
                                                dateTimeInput = ""
                                                scheduleTimeError = null
                                            },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Limpar horário agendado",
                                            tint = if (criteriaChosen && selectedCount > 0 && messageFilled) {
                                                MaterialTheme.colorScheme.error
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    VerticalDivider(
                                        modifier = Modifier.fillMaxHeight(0.6f),
                                        thickness = 1.dp,
                                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .fillMaxHeight()
                                            .clickable { openFutureSchedulePicker() }
                                            .padding(horizontal = 12.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "Agendar / Data: $dateTimeInput",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        TextButton(
                            onClick = openFutureSchedulePicker,
                            modifier = Modifier.fillMaxWidth().height(34.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                        ) {
                            Text("Definir horário futuro", fontSize = 11.sp)
                        }
                    }
                    scheduleTimeError?.let { err ->
                        Text(
                            text = err,
                            color = MaterialTheme.colorScheme.error,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }

                    // Action buttons row (Cancel, Back, Send)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = {
                                if (isInfoMode) {
                                    infoSelectedInstitutions.clear()
                                    selectedInfoCourses.clear()
                                    infoClientSelectionState.clear()
                                    infoMessageText = ""
                                } else {
                                    selectedInstitutions.clear()
                                    selectedDisciplinesMap.clear()
                                    clientSelectionState.clear()
                                    messageTextInput = ""
                                    messageTextInputSecond = ""
                                }
                                showCreateWizard = false
                            },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 2.dp, vertical = 4.dp)
                        ) {
                            Text("Cancelar", maxLines = 1, fontSize = 11.sp, color = MaterialTheme.colorScheme.error)
                        }

                        TextButton(
                            onClick = {
                                viewModel.saveMessageDraft(
                                    selectedInstitutions.toMap(),
                                    selectedDisciplinesMap.toMap(),
                                    clientSelectionState.toMap(),
                                    messageTextInput,
                                    messageTextInputSecond,
                                    dateTimeInput
                                )
                                showCreateWizard = false
                            },
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 2.dp, vertical = 4.dp)
                        ) {
                            Text("Voltar", maxLines = 1, fontSize = 11.sp)
                        }

                        Button(
                            onClick = {
                                if (canSend) {
                                    val targetClients = compatibleClients.filter { activeClientSelection[it.id] != false }
                                    pendingTargetClientIds = targetClients.map { it.id }
                                    pendingDisciplinesText = if (isInfoMode) {
                                        "Informativa"
                                    } else {
                                        chosenOptsList.map { it.disc }.distinct().joinToString(", ")
                                    }
                                    val activeRoutes = allRoutes.filter {
                                        (selectedWizardRouteStates[it] ?: RouteSelectionState.NONE) != RouteSelectionState.NONE
                                    }
                                    val needsPhone = activeRoutes.any { it == Route.SIM || it == Route.TWILIO }
                                    val needsPairing = activeRoutes.any { it == Route.APP_DIRETO } ||
                                        activeRoutes.any { selectedWizardRouteStates[it] == RouteSelectionState.ENCRYPTED }
                                    val noPhoneClients = if (needsPhone) targetClients.filter { it.phones.isEmpty() } else emptyList()
                                    val unpairedClients = if (needsPairing) targetClients.filter { it.link == null } else emptyList()
                                    val unreadyClientIds = (noPhoneClients.map { it.id } + unpairedClients.map { it.id }).toSet()

                                    pendingIgnoreNoPhone = false
                                    pendingCreatePendingNoPhone = false

                                    if (unreadyClientIds.isNotEmpty()) {
                                        multipleNoPhoneCount = noPhoneClients.size
                                        multipleUnpairedCount = unpairedClients.size
                                        showMultipleNoPhoneDialog = true
                                        showCreateWizard = false
                                    } else if (!isInfoMode && chosenDisciplinesList.size == 2) {
                                        showTwoDisciplineSendOptions = true
                                    } else {
                                        showSendConfirmation = true
                                    }
                                }
                            },
                            enabled = canSend,
                            modifier = Modifier.wrapContentWidth(),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isInfoMode) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                                contentColor = if (isInfoMode) MaterialTheme.colorScheme.onTertiary else MaterialTheme.colorScheme.onPrimary
                            )
                        ) {
                            Text(if (isScheduledFuture) "Agendar" else "Enviar", maxLines = 1, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }

    // Two-Discipline Send Options Dialog (Radio Buttons)
    if (showTwoDisciplineSendOptions) {
        val chosenDisciplinesList = selectedDisciplinesMap.filter { it.value }.keys.toList()
        val d1 = chosenDisciplinesList.getOrNull(0) ?: "Disc 1"
        val d2 = chosenDisciplinesList.getOrNull(1) ?: "Disc 2"

        AlertDialog(
            onDismissRequest = { showTwoDisciplineSendOptions = false },
            title = { Text("Opções de Envio - Duas Disciplinas", fontSize = 14.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Escolha como deseja que as mensagens sejam enviadas:", fontSize = 12.sp)

                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { twoDiscSendMode = 0 },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = twoDiscSendMode == 0, onClick = { twoDiscSendMode = 0 })
                        Text("Enviar a de $d1 e logo a seguir a de $d2", fontSize = 11.sp)
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { twoDiscSendMode = 1 },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = twoDiscSendMode == 1, onClick = { twoDiscSendMode = 1 })
                        Text("Enviar a de $d1 e X minutos depois enviar a de $d2", fontSize = 11.sp)
                    }

                    if (twoDiscSendMode == 1) {
                        val currentDelayMinutes = (delayMinutesInput.toIntOrNull() ?: 10).coerceIn(1, 30)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Atraso em minutos:",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Slider(
                                value = currentDelayMinutes.toFloat(),
                                onValueChange = { value ->
                                    delayMinutesInput = kotlin.math.round(value).toInt().coerceIn(1, 30).toString()
                                },
                                valueRange = 1f..30f,
                                steps = 28,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                text = if (currentDelayMinutes == 1) "1 minuto" else "$currentDelayMinutes minutos",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showTwoDisciplineSendOptions = false
                        showSendConfirmation = true
                    }
                ) {
                    Text("Confirmar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showTwoDisciplineSendOptions = false }) {
                    Text("Cancelar")
                }
            }
        )
    }

    // Confirm clearing scheduled date/time
    if (showClearScheduleConfirmation) {
        AlertDialog(
            onDismissRequest = { showClearScheduleConfirmation = false },
            title = { Text("Remover Data Agendada", fontSize = 14.sp, fontWeight = FontWeight.Bold) },
            text = { Text("Deseja apagar a data e hora agendadas ($dateTimeInput)? O botão voltará para Enviar (envio imediato).", fontSize = 12.sp) },
            confirmButton = {
                Button(
                    onClick = {
                        dateTimeInput = ""
                        showClearScheduleConfirmation = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Remover")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearScheduleConfirmation = false }) {
                    Text("Cancelar")
                }
            }
        )
    }

    // Multiple clients without phone number dialog (non-exclusive checkboxes)
    if (showMultipleNoPhoneDialog) {
        var checkIgnore by remember { mutableStateOf(false) }
        var checkCreatePending by remember { mutableStateOf(false) }
        val chosenDisciplinesList = selectedDisciplinesMap.filter { it.value }.keys.toList()
        AlertDialog(
            onDismissRequest = {
                showMultipleNoPhoneDialog = false
                showCreateWizard = true
            },
            title = { Text("Clientes Sem Número ou Não Emparelhados", fontSize = 14.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Existem clientes que ainda não podem receber pelas rotas selecionadas:",
                        fontSize = 12.sp
                    )
                    if (multipleNoPhoneCount > 0) {
                        Text(
                            text = "• $multipleNoPhoneCount sem número de telemóvel",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    if (multipleUnpairedCount > 0) {
                        Text(
                            text = "• $multipleUnpairedCount não emparelhado(s) com o operador",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Text(
                        text = "Como deseja proceder?",
                        fontSize = 12.sp
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { checkIgnore = !checkIgnore },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = checkIgnore,
                            onCheckedChange = { checkIgnore = it }
                        )
                        Text(
                            text = "Prosseguir ignorando os clientes sem número / não emparelhados",
                            fontSize = 12.sp
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { checkCreatePending = !checkCreatePending },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = checkCreatePending,
                            onCheckedChange = { checkCreatePending = it }
                        )
                        Text(
                            text = "Criar um card em Pendentes apenas com esses clientes",
                            fontSize = 12.sp
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = checkIgnore || checkCreatePending,
                    onClick = {
                        pendingIgnoreNoPhone = checkIgnore
                        pendingCreatePendingNoPhone = checkCreatePending
                        showMultipleNoPhoneDialog = false
                        if (wizardMessageMode != "INFORMATIVA" && chosenDisciplinesList.size == 2) {
                            showTwoDisciplineSendOptions = true
                        } else {
                            showSendConfirmation = true
                        }
                    }
                ) {
                    Text("Confirmar")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showMultipleNoPhoneDialog = false
                        showCreateWizard = true
                    }
                ) {
                    Text("Cancelar")
                }
            }
        )
    }

    // Missing phone prompt dialog
    missingPhoneClientPrompt?.let { client ->
        var newNumber by remember { mutableStateOf("") }
        var newEncrypted by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = {
                missingPhoneClientPrompt = null
                showCreateWizard = true
            },
            title = { Text("Cliente Sem Número de Telemóvel", fontSize = 14.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Ao cliente ${client.name} não está associado qualquer número de telemóvel. Por favor, adicione o número para prosseguir com o envio.", fontSize = 12.sp)
                    OutlinedTextField(
                        value = newNumber,
                        onValueChange = { newNumber = it },
                        singleLine = true,
                        label = { Text("+258...") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = newEncrypted, onCheckedChange = { newEncrypted = it })
                        Text("Marcar como encriptado (cadeado fechado)", fontSize = 11.sp)
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newNumber.isNotBlank()) {
                            val phoneObj = Phone(number = newNumber, encrypted = newEncrypted)
                            val route = if (newEncrypted) Route.DIRECT_ENCRYPTED else if (viewModel.twilioConfigured) Route.TWILIO else Route.APP_DIRETO
                            viewModel.addPhonesAndSendMessage(client.id, listOf(phoneObj), messageTextInput, route)
                            missingPhoneClientPrompt = null
                            messageTextInput = ""
                        }
                    },
                    enabled = newNumber.isNotBlank()
                ) {
                    Text("Adicionar Número e Enviar")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    missingPhoneClientPrompt = null
                    showCreateWizard = true
                }) {
                    Text("Cancelar")
                }
            }
        )
    }

    // Send / Schedule Confirmation Dialog
    if (showSendConfirmation) {
        val isConfirmScheduledFuture = remember(dateTimeInput, showSendConfirmation) {
            try {
                val parsed = sdf.parse(dateTimeInput)
                parsed != null && parsed.time > System.currentTimeMillis()
            } catch (_: Exception) {
                false
            }
        }
        AlertDialog(
            onDismissRequest = { showSendConfirmation = false },
            title = { Text(if (isConfirmScheduledFuture) "Confirmar Agendamento" else "Confirmar Envio", maxLines = 1) },
            text = {
                Text(
                    if (isConfirmScheduledFuture) {
                        "Agendar mensagem para os clientes selecionados em $dateTimeInput?"
                    } else {
                        "Enviar mensagem aos clientes selecionados?"
                    },
                    maxLines = 2
                )
            },
            confirmButton = {
                Button(onClick = {
                    val isConfirmInfoMode = wizardMessageMode == "INFORMATIVA"
                    val chosenInsts = if (isConfirmInfoMode) {
                        viewModel.configuredInstitutions.filter { infoSelectedInstitutions[it] == true }
                    } else {
                        viewModel.configuredInstitutions.filter { selectedInstitutions[it] == true }
                    }
                    val confirmSelection = if (isConfirmInfoMode) infoClientSelectionState else clientSelectionState
                    val targetIds = if (pendingTargetClientIds.isNotEmpty()) pendingTargetClientIds else {
                        viewModel.clients.filter { c ->
                            (chosenInsts.isEmpty() || c.institutions.any { inst -> chosenInsts.contains(inst) }) &&
                            (confirmSelection[c.id] != false)
                        }.map { it.id }
                    }

                    var timestamp = System.currentTimeMillis()
                    try {
                        val parsedDate = sdf.parse(dateTimeInput)
                        if (parsedDate != null) timestamp = parsedDate.time
                    } catch (e: Exception) {
                        timestamp = System.currentTimeMillis()
                    }

                    val currentRouteStates = allRoutes.associateWith {
                        selectedWizardRouteStates[it] ?: RouteSelectionState.NONE
                    }
                    viewModel.updateLastRouteStates(currentRouteStates)
                    val plainRoutes = allRoutes.filter { currentRouteStates[it] == RouteSelectionState.PLAIN }
                        .ifEmpty {
                            if (allRoutes.none { currentRouteStates[it] == RouteSelectionState.ENCRYPTED }) {
                                listOf(Route.SIM)
                            } else {
                                emptyList()
                            }
                        }
                    val encryptedRoutes = allRoutes.filter { currentRouteStates[it] == RouteSelectionState.ENCRYPTED }
                    val selectedOpts = buildList {
                        chosenInsts.forEach { inst ->
                            val courses = viewModel.institutionCourses[inst] ?: emptyList()
                            courses.forEach { course ->
                                val discs = viewModel.getDisciplinesForCourse(inst, course)
                                discs.forEach { disc ->
                                    val sched = viewModel.getSchedule(inst, course, disc)
                                    val opt = DiscOption(inst, course, disc, sched)
                                    if (selectedDisciplinesMap[opt.optionKey] == true) {
                                        add(opt)
                                    }
                                }
                            }
                        }
                    }.distinctBy { "${it.inst}::${it.disc}" }
                    val selectedDistinctDiscs = selectedOpts.map { it.disc }.distinct()
                    val isTwoSeparateDiscMessages = selectedDistinctDiscs.size == 2 && messageTextInputSecond.isNotBlank()
                    val targetClientsById = viewModel.clients.associateBy { it.id }

                    fun canClientReceiveOnRoute(client: Client, route: Route, encrypt: Boolean): Boolean {
                        val hasPhone = client.phones.isNotEmpty()
                        val isPaired = client.link != null
                        return when (route) {
                            Route.SIM, Route.TWILIO -> if (encrypt) hasPhone && isPaired else hasPhone
                            Route.APP_DIRETO, Route.DIRECT_ENCRYPTED -> isPaired
                            else -> hasPhone
                        }
                    }

                    fun dispatchBucket(
                        ids: List<Int>,
                        msgText: String,
                        msgTs: Long,
                        instList: List<String>,
                        discStr: String
                    ) {
                        val hasNoPhoneChoice = pendingIgnoreNoPhone || pendingCreatePendingNoPhone
                        val routePairs = plainRoutes.map { it to false } + encryptedRoutes.map { it to true }
                        if (!hasNoPhoneChoice) {
                            val optBatchId = UUID.randomUUID().toString()
                            if (plainRoutes.isNotEmpty()) {
                                viewModel.createScheduledMessage(ids, msgText, msgTs, instList, discStr, false, plainRoutes, false, batchId = optBatchId, forwardToUnlocked = forwardToUnlockedPhone)
                            }
                            if (encryptedRoutes.isNotEmpty()) {
                                viewModel.createScheduledMessage(ids, msgText, msgTs, instList, discStr, false, encryptedRoutes, true, batchId = optBatchId, forwardToUnlocked = forwardToUnlockedPhone)
                            }
                            return
                        }
                        val sharedBatchId = UUID.randomUUID().toString()
                        routePairs.forEach { (route, encrypt) ->
                            val readyIds = ids.filter { cid ->
                                targetClientsById[cid]?.let { canClientReceiveOnRoute(it, route, encrypt) } == true
                            }
                            val unreadyIds = ids.filterNot { it in readyIds }
                            if (pendingIgnoreNoPhone && readyIds.isNotEmpty()) {
                                viewModel.createScheduledMessage(
                                    clientIds = readyIds,
                                    text = msgText,
                                    scheduledTimestamp = msgTs,
                                    institutions = instList,
                                    discipline = discStr,
                                    forceNow = false,
                                    routes = listOf(route),
                                    encrypt = encrypt,
                                    batchId = sharedBatchId,
                                    forwardToUnlocked = forwardToUnlockedPhone
                                )
                            }
                            if (pendingCreatePendingNoPhone && unreadyIds.isNotEmpty()) {
                                viewModel.createPendingMessagesForNoPhone(
                                    clientIds = unreadyIds,
                                    text = msgText,
                                    scheduledTimestamp = msgTs,
                                    institutions = instList,
                                    discipline = discStr,
                                    routes = listOf(route),
                                    encrypt = encrypt,
                                    batchId = sharedBatchId
                                )
                            }
                        }
                    }

                    if (selectedOpts.isNotEmpty()) {
                        selectedOpts.forEach { opt ->
                            val optTargetIds = targetIds.filter { cid ->
                                val c = targetClientsById[cid] ?: return@filter false
                                c.institutions.contains(opt.inst) && c.disciplines.contains(opt.disc)
                            }.ifEmpty { targetIds }

                            val useSecondMsg = isTwoSeparateDiscMessages && opt.disc == selectedDistinctDiscs[1]
                            val msgText = if (useSecondMsg) messageTextInputSecond else messageTextInput
                            val msgTimestamp = if (useSecondMsg && twoDiscSendMode == 1) {
                                timestamp + (delayMinutesInput.toLongOrNull() ?: 10L).coerceIn(1L, 30L) * 60000L
                            } else {
                                timestamp
                            }
                            dispatchBucket(optTargetIds, msgText, msgTimestamp, listOf(opt.inst), opt.disc)
                        }
                    } else {
                        val discStr = pendingDisciplinesText
                        val bodyToSend = if (isConfirmInfoMode) infoMessageText else messageTextInput
                        dispatchBucket(targetIds, bodyToSend, timestamp, chosenInsts, discStr)
                    }

                    pendingIgnoreNoPhone = false
                    pendingCreatePendingNoPhone = false
                    forwardToUnlockedPhone = false
                    showSendConfirmation = false
                    showCreateWizard = false
                    if (isConfirmInfoMode) {
                        infoSelectedInstitutions.clear()
                        selectedInfoCourses.clear()
                        infoClientSelectionState.clear()
                        infoMessageText = ""
                    } else {
                        messageTextInput = ""
                        messageTextInputSecond = ""
                    }
                }) {
                    Text("Confirmar", maxLines = 1)
                }
            },
            dismissButton = {
                TextButton(onClick = { showSendConfirmation = false }) {
                    Text("Cancelar", maxLines = 1)
                }
            }
        )
    }
}

    // Mode switch confirmation dialog (clears leaving mode completely)
    pendingModeSwitch?.let { targetMode ->
        val leavingLabel = if (wizardMessageMode == "INFORMATIVA") "Informativa" else "Mattaatta"
        val targetLabel = if (targetMode == "INFORMATIVA") "Informativa" else "Mattaatta"
        AlertDialog(
            onDismissRequest = { pendingModeSwitch = null },
            title = { Text("Mudar para $targetLabel", fontSize = 15.sp, fontWeight = FontWeight.Bold) },
            text = {
                Text("Tudo o que foi selecionado e escrito em $leavingLabel será limpo. Deseja continuar?")
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (wizardMessageMode == "INFORMATIVA") {
                            infoSelectedInstitutions.clear()
                            selectedInfoCourses.clear()
                            infoClientSelectionState.clear()
                            infoMessageText = ""
                        } else {
                            selectedInstitutions.clear()
                            selectedDisciplinesMap.clear()
                            clientSelectionState.clear()
                            messageTextInput = ""
                            messageTextInputSecond = ""
                        }
                        wizardMessageMode = targetMode
                        pendingModeSwitch = null
                    }
                ) {
                    Text("Confirmar")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingModeSwitch = null }) {
                    Text("Cancelar")
                }
            }
        )
    }

    // View Draft Dialog
    viewDraftDialog?.let { draft ->
        AlertDialog(
            onDismissRequest = { viewDraftDialog = null },
            title = { Text("Detalhes do Rascunho", fontSize = 15.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val instsStr = draft.institutions.filter { it.value }.keys.joinToString(", ")
                    val discsStr = draft.disciplines.filter { it.value }.keys.joinToString(", ")
                    if (instsStr.isNotBlank()) Text("Instituições: $instsStr", fontSize = 12.sp)
                    if (discsStr.isNotBlank()) Text("Disciplinas: $discsStr", fontSize = 12.sp)
                    Text("Data/Hora: ${draft.dateTime}", fontSize = 12.sp)
                    if (draft.messageText.isNotBlank()) {
                        Text("Texto Principal:", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        Text(draft.messageText, fontSize = 12.sp)
                    }
                    if (draft.messageTextSecond.isNotBlank()) {
                        Text("Texto Secundário:", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        Text(draft.messageTextSecond, fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    selectedInstitutions.clear()
                    selectedInstitutions.putAll(draft.institutions)
                    selectedDisciplinesMap.clear()
                    selectedDisciplinesMap.putAll(draft.disciplines)
                    clientSelectionState.clear()
                    clientSelectionState.putAll(draft.clientSelection)
                    messageTextInput = draft.messageText
                    messageTextInputSecond = draft.messageTextSecond
                    dateTimeInput = draft.dateTime
                    viewDraftDialog = null
                    showCreateWizard = true
                }) {
                    Text("Continuar Rascunho")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewDraftDialog = null }) {
                    Text("Fechar")
                }
            }
        )
    }

    // Full-screen Sent Batch Details Dialog with Delivery Status Table
    viewBatchDialog?.let { batchSnapshot ->
        val clientsById = remember(viewModel.clients) { viewModel.clients.associateBy { it.id } }
        val liveBatch = remember(viewModel.messages, clientsById, batchSnapshot.id) {
            SentMessageBatchHelper.groupMessages(viewModel.messages, clientsById)
                .firstOrNull { it.id == batchSnapshot.id } ?: batchSnapshot
        }
        val discLabel = liveBatch.disciplines.joinToString(", ").ifBlank { "Geral" }
        val instLabel = liveBatch.institutions.joinToString(", ").ifBlank { "Geral" }
        val formattedDate = sdf.format(Date(liveBatch.timestamp))
        val uniqueTexts = liveBatch.messages.map { it.text }.distinct()
        val pendingCount = liveBatch.messages.count { !it.delivered }
        val progressFraction = if (liveBatch.totalCount == 0) 0f else liveBatch.deliveredCount.toFloat() / liveBatch.totalCount.toFloat()

        Dialog(
            onDismissRequest = { viewBatchDialog = null },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Scaffold(
                    topBar = {
                        TopAppBar(
                            title = { Text("Detalhes do Envio", fontWeight = FontWeight.Bold, fontSize = 18.sp) },
                            navigationIcon = {
                                IconButton(onClick = { viewBatchDialog = null }) {
                                    Icon(Icons.Default.Close, contentDescription = "Fechar")
                                }
                            }
                        )
                    }
                ) { innerPadding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Summary card
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(
                                    text = discLabel,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp,
                                    color = MaterialTheme.colorScheme.primary,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Text("Instituição: $instLabel", fontSize = 12.sp)
                                Text("Data/Hora: $formattedDate", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Estado de entrega: ${liveBatch.deliveryPercent}% (${liveBatch.deliveredCount}/${liveBatch.totalCount} entregue(s))",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (liveBatch.deliveryPercent == 100) Color(0xFF2E7D32) else MaterialTheme.colorScheme.error
                                )
                                LinearProgressIndicator(
                                    progress = { progressFraction },
                                    modifier = Modifier.fillMaxWidth().height(6.dp),
                                    color = if (liveBatch.deliveryPercent == 100) Color(0xFF2E7D32) else MaterialTheme.colorScheme.primary
                                )
                                if (pendingCount > 0 && viewModel.isOperatorMode) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Button(
                                        onClick = {
                                            viewModel.resendUndeliveredMessages(encryptedOnly = false)
                                        },
                                        enabled = !viewModel.isResendingUndeliveredEncrypted,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            if (viewModel.isResendingUndeliveredEncrypted) "A reenviar pendentes..."
                                            else "Reenviar Pendentes ($pendingCount neste lote)"
                                        )
                                    }
                                }
                            }
                        }

                        // Message contents
                        Text("Conteúdo da(s) Mensagem(ns)", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        uniqueTexts.forEachIndexed { idx, content ->
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    if (uniqueTexts.size > 1) {
                                        Text(
                                            text = "Mensagem ${idx + 1}",
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Text(content, fontSize = 13.sp)
                                }
                            }
                        }

                        // Delivery status table (translucent fixed Nome overlay + columns scrolling underneath)
                        Text("Estado de entrega", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        val tableScrollState = rememberScrollState()
                        val headerBg = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                        val frozenHeaderBg = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
                        val frozenSurfaceEven = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
                        val frozenSurfaceOdd = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f)
                        val rowHeight = 36.dp
                        val frozenWidth = 140.dp
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, MattaattaColors.CardBorder),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(IntrinsicSize.Min)
                                    .padding(10.dp)
                            ) {
                                // Bottom layer: scrollable columns gliding underneath Nome
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(tableScrollState)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .height(rowHeight)
                                            .background(headerBg)
                                            .padding(horizontal = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Spacer(modifier = Modifier.width(frozenWidth))
                                        Text("Estado", fontWeight = FontWeight.Bold, fontSize = 11.sp, maxLines = 1, modifier = Modifier.width(92.dp))
                                        Text("Rota", fontWeight = FontWeight.Bold, fontSize = 11.sp, maxLines = 1, modifier = Modifier.width(80.dp))
                                    }
                                    HorizontalDivider()
                                    liveBatch.messages.forEachIndexed { rowIdx, msg ->
                                        val routeText = routeLabels[msg.route] ?: msg.route.name
                                        val dStatus = msg.resolvedDeliveryStatus()
                                        val statusText = when (dStatus) {
                                            com.mattaatta.model.DeliveryStatus.DELIVERED -> "✅ Entregue"
                                            com.mattaatta.model.DeliveryStatus.SENT -> "📤 Enviado"
                                            com.mattaatta.model.DeliveryStatus.FAILED -> "❌ Falhou"
                                            com.mattaatta.model.DeliveryStatus.PENDING -> "⏳ Pendente"
                                        }
                                        val statusColor = when (dStatus) {
                                            com.mattaatta.model.DeliveryStatus.DELIVERED -> MattaattaColors.Success
                                            com.mattaatta.model.DeliveryStatus.SENT -> MaterialTheme.colorScheme.primary
                                            com.mattaatta.model.DeliveryStatus.FAILED -> MaterialTheme.colorScheme.error
                                            com.mattaatta.model.DeliveryStatus.PENDING -> MaterialTheme.colorScheme.error
                                        }
                                        val bgColor = if (rowIdx % 2 == 0) Color.Transparent else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                        Row(
                                            modifier = Modifier
                                                .height(rowHeight)
                                                .background(bgColor)
                                                .padding(horizontal = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Spacer(modifier = Modifier.width(frozenWidth))
                                            Text(
                                                statusText,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                color = statusColor,
                                                modifier = Modifier.width(92.dp)
                                            )
                                            Text(routeText, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(80.dp))
                                        }
                                        HorizontalDivider()
                                    }
                                }

                                // Top layer: subtly translucent fixed Nome column (85% opacity)
                                Row(modifier = Modifier.fillMaxHeight()) {
                                    Column(modifier = Modifier.width(frozenWidth)) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(rowHeight)
                                                .background(frozenHeaderBg)
                                                .padding(horizontal = 6.dp),
                                            contentAlignment = Alignment.CenterStart
                                        ) {
                                            Text("Nome", fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
                                        }
                                        HorizontalDivider()
                                        liveBatch.messages.forEachIndexed { rowIdx, msg ->
                                            val client = clientsById[msg.clientId]
                                            val clientName = client?.name ?: "Cliente #${msg.clientId}"
                                            val missingPhone = client == null || client.phones.isEmpty()
                                            val unpaired = client == null || client.link == null
                                            val needsAttention = missingPhone || unpaired
                                            val bgColor = if (rowIdx % 2 == 0) frozenSurfaceEven else frozenSurfaceOdd
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(rowHeight)
                                                    .background(bgColor)
                                                    .clickable(enabled = client != null) {
                                                        if (client != null) {
                                                            viewBatchDialog = null
                                                            viewModel.navigateTo(com.mattaatta.viewmodel.Screen.CLIENT_DETAIL, client.id)
                                                        }
                                                    }
                                                    .padding(horizontal = 6.dp),
                                                contentAlignment = Alignment.CenterStart
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Text(
                                                        clientName,
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        color = if (client != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f, fill = false)
                                                    )
                                                    if (needsAttention) {
                                                        Icon(
                                                            imageVector = Icons.Default.WarningAmber,
                                                            contentDescription = "Sem número ou não emparelhado",
                                                            tint = Color(0xFFF59E0B),
                                                            modifier = Modifier.size(14.dp)
                                                        )
                                                    }
                                                }
                                            }
                                            HorizontalDivider()
                                        }
                                    }

                                    VerticalDivider(
                                        modifier = Modifier.fillMaxHeight(),
                                        thickness = 1.dp,
                                        color = MattaattaColors.CardBorder.copy(alpha = 0.85f)
                                    )

                                    if (tableScrollState.value > 0) {
                                        Box(
                                            modifier = Modifier
                                                .width(10.dp)
                                                .fillMaxHeight()
                                                .background(
                                                    androidx.compose.ui.graphics.Brush.horizontalGradient(
                                                        colors = listOf(
                                                            Color.Black.copy(alpha = 0.16f),
                                                            Color.Transparent
                                                        )
                                                    )
                                                )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // View Sent Message Dialog
    viewMessageDialog?.let { msg ->
        val client = viewModel.clients.find { it.id == msg.clientId }
        val clientName = client?.name ?: "Cliente #${msg.clientId}"
        val phoneNum = client?.phones?.firstOrNull()?.number ?: "Sem número"
        val formattedDate = sdf.format(Date(msg.timestamp))

        AlertDialog(
            onDismissRequest = { viewMessageDialog = null },
            title = { Text("Detalhes da Mensagem Enviada", fontSize = 15.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Cliente: $clientName ($phoneNum)", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    Text("Data/Hora: $formattedDate", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("Rota: ${msg.route} • ${if (msg.delivered) "Entregue" else "Pendente"}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (msg.retryOfMessageId != null) {
                        Text("↻ Reenvio de mensagem anterior", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Mensagem:", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    Surface(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 150.dp).verticalScroll(rememberScrollState()),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(msg.text, fontSize = 12.sp, modifier = Modifier.padding(8.dp))
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    quickResendMessage = msg
                    viewMessageDialog = null
                }) {
                    Text("Reenviar")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewMessageDialog = null }) {
                    Text("Fechar")
                }
            }
        )
    }

    // Quick Single-Message Resend Dialog (1 tap from Sent Message Details)
    quickResendMessage?.let { msg ->
        ResendMessagesDialog(
            messages = listOf(msg),
            viewModel = viewModel,
            allRoutes = allRoutes,
            routeLabels = routeLabels,
            onDismiss = { quickResendMessage = null },
            onConfirm = { requests ->
                viewModel.resendMessages(requests)
                quickResendMessage = null
            }
        )
    }

    // Resend Selected Sent / Pending Messages Dialog
    if (showResendDialog && (pagerState.currentPage == 0 || pagerState.currentPage == 1)) {
        val targetIds = if (pagerState.currentPage == 1) selectedPendingIds else selectedMessageIds
        val selectedMessages = viewModel.messages.filter { it.id in targetIds }
        if (selectedMessages.isNotEmpty()) {
            ResendMessagesDialog(
                messages = selectedMessages,
                viewModel = viewModel,
                allRoutes = allRoutes,
                routeLabels = routeLabels,
                onDismiss = { showResendDialog = false },
                onConfirm = { requests ->
                    viewModel.resendMessages(requests)
                    clearSelection()
                }
            )
        } else {
            showResendDialog = false
        }
    }

    // Bulk Delete Confirmation Dialog
    if (showBulkDeleteConfirm && activeSelectedIds.isNotEmpty()) {
        val count = activeSelectedIds.size
        val confirmText = when (pagerState.currentPage) {
            0 -> "Deseja realmente apagar $count mensagem(ns) enviada(s) selecionada(s)?"
            1 -> "Deseja realmente apagar $count mensagem(ns) pendente(s) selecionada(s)?"
            2 -> "Deseja realmente apagar $count rascunho(s) de mensagem selecionado(s)?"
            else -> "Deseja realmente cancelar e apagar $count mensagem(ns) agendada(s) selecionada(s)?"
        }
        AlertDialog(
            onDismissRequest = { showBulkDeleteConfirm = false },
            title = { Text("Confirmar Eliminação", fontSize = 14.sp, fontWeight = FontWeight.Bold) },
            text = { Text(confirmText, fontSize = 13.sp) },
            confirmButton = {
                Button(
                    onClick = {
                        val idsToDelete = activeSelectedIds
                        when (pagerState.currentPage) {
                            0, 1 -> viewModel.deleteMessages(idsToDelete)
                            2 -> viewModel.removeMessageDrafts(idsToDelete)
                            else -> viewModel.deleteScheduledMessages(idsToDelete)
                        }
                        clearSelection()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Apagar ($count)")
                }
            },
            dismissButton = {
                TextButton(onClick = { showBulkDeleteConfirm = false }) {
                    Text("Cancelar")
                }
            }
        )
    }
}

@Composable
private fun ResendMessagesDialog(
    messages: List<Message>,
    viewModel: MainViewModel,
    allRoutes: List<Route>,
    routeLabels: Map<Route, String>,
    onDismiss: () -> Unit,
    onConfirm: (List<ResendMessageRequest>) -> Unit
) {
    val clientsById = remember(viewModel.clients) { viewModel.clients.associateBy { it.id } }
    val uniqueClientIds = remember(messages) { messages.map { it.clientId }.distinct() }
    val singleClient = if (uniqueClientIds.size == 1) clientsById[uniqueClientIds.first()] else null

    // 0 = Aplicar a todas, 1 = Por mensagem
    var configMode by remember { mutableStateOf(0) }

    // Global config state
    val globalRouteStates = remember {
        mutableStateMapOf<Route, RouteSelectionState>().apply {
            val saved = viewModel.lastRouteStates
            val hasAny = allRoutes.any { (saved[it] ?: RouteSelectionState.NONE) != RouteSelectionState.NONE }
            allRoutes.forEach { r ->
                this[r] = if (hasAny) {
                    saved[r] ?: RouteSelectionState.NONE
                } else {
                    if (r == Route.SIM) RouteSelectionState.PLAIN else RouteSelectionState.NONE
                }
            }
        }
    }
    // "__ALL__" = todos os números, "__FIRST__" = primeiro número, ou um número específico (quando singleClient != null)
    var globalPhoneMode by remember { mutableStateOf("__ALL__") }

    // Per-message config state
    val perMsgRouteStates = remember(messages) {
        mutableStateMapOf<String, Map<Route, RouteSelectionState>>().apply {
            messages.forEach { msg ->
                val initialRoute = when (msg.route) {
                    Route.DIRECT_ENCRYPTED, Route.APP_DIRETO -> Route.APP_DIRETO
                    Route.TWILIO -> Route.TWILIO
                    else -> Route.SIM
                }
                val initialState = if (msg.route == Route.DIRECT_ENCRYPTED || viewModel.isEncryptedMessagePayload(msg.text)) {
                    RouteSelectionState.ENCRYPTED
                } else {
                    RouteSelectionState.PLAIN
                }
                this[msg.id] = allRoutes.associateWith { if (it == initialRoute) initialState else RouteSelectionState.NONE }
            }
        }
    }
    // msgId -> "__ALL__" ou número específico
    val perMsgPhoneMode = remember(messages) {
        mutableStateMapOf<String, String>().apply {
            messages.forEach { msg ->
                this[msg.id] = "__ALL__"
            }
        }
    }

    fun buildRequests(): List<ResendMessageRequest> {
        return messages.flatMap { msg ->
            val client = clientsById[msg.clientId]
            if (configMode == 0) {
                val plainRoutes = allRoutes.filter { globalRouteStates[it] == RouteSelectionState.PLAIN }
                val encryptedRoutes = allRoutes.filter { globalRouteStates[it] == RouteSelectionState.ENCRYPTED }
                val sendAll = globalPhoneMode == "__ALL__"
                val targetPhones = when (globalPhoneMode) {
                    "__ALL__" -> emptyList()
                    "__FIRST__" -> listOfNotNull(client?.phones?.firstOrNull()?.number)
                    else -> listOf(globalPhoneMode)
                }
                buildList {
                    if (plainRoutes.isNotEmpty()) {
                        add(
                            ResendMessageRequest(
                                originalMessageId = msg.id,
                                clientId = msg.clientId,
                                text = msg.text,
                                routes = plainRoutes,
                                targetPhones = targetPhones,
                                sendToAllPhones = sendAll,
                                encrypt = false
                            )
                        )
                    }
                    if (encryptedRoutes.isNotEmpty()) {
                        add(
                            ResendMessageRequest(
                                originalMessageId = msg.id,
                                clientId = msg.clientId,
                                text = msg.text,
                                routes = encryptedRoutes,
                                targetPhones = targetPhones,
                                sendToAllPhones = sendAll,
                                encrypt = true
                            )
                        )
                    }
                }
            } else {
                val routeMap = perMsgRouteStates[msg.id].orEmpty()
                val plainRoutes = allRoutes.filter { routeMap[it] == RouteSelectionState.PLAIN }
                val encryptedRoutes = allRoutes.filter { routeMap[it] == RouteSelectionState.ENCRYPTED }
                val phoneMode = perMsgPhoneMode[msg.id] ?: "__ALL__"
                val sendAll = phoneMode == "__ALL__"
                val targetPhones = if (sendAll) emptyList() else listOf(phoneMode)
                buildList {
                    if (plainRoutes.isNotEmpty()) {
                        add(
                            ResendMessageRequest(
                                originalMessageId = msg.id,
                                clientId = msg.clientId,
                                text = msg.text,
                                routes = plainRoutes,
                                targetPhones = targetPhones,
                                sendToAllPhones = sendAll,
                                encrypt = false
                            )
                        )
                    }
                    if (encryptedRoutes.isNotEmpty()) {
                        add(
                            ResendMessageRequest(
                                originalMessageId = msg.id,
                                clientId = msg.clientId,
                                text = msg.text,
                                routes = encryptedRoutes,
                                targetPhones = targetPhones,
                                sendToAllPhones = sendAll,
                                encrypt = true
                            )
                        )
                    }
                }
            }
        }
    }

    val currentRequests = buildRequests()
    val hasValidRouteSelection = if (configMode == 0) {
        allRoutes.any { (globalRouteStates[it] ?: RouteSelectionState.NONE) != RouteSelectionState.NONE }
    } else {
        messages.all { msg ->
            val routeMap = perMsgRouteStates[msg.id].orEmpty()
            allRoutes.any { (routeMap[it] ?: RouteSelectionState.NONE) != RouteSelectionState.NONE }
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 620.dp)
                .wrapContentHeight()
                .padding(4.dp),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Reenviar Mensagens (${messages.size})",
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )

                // Mode toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = configMode == 0,
                        onClick = { configMode = 0 },
                        label = { Text("Aplicar a todas", fontSize = 11.sp, maxLines = 1) },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = configMode == 1,
                        onClick = { configMode = 1 },
                        label = { Text("Por mensagem", fontSize = 11.sp, maxLines = 1) },
                        modifier = Modifier.weight(1f)
                    )
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (configMode == 0) {
                        Text("Rotas de reenvio:", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            allRoutes.forEach { route ->
                                val state = globalRouteStates[route] ?: RouteSelectionState.NONE
                                RouteChipWithLockBadge(
                                    label = routeLabels[route] ?: route.name,
                                    state = state,
                                    onClick = { globalRouteStates[route] = state.next() }
                                )
                            }
                        }

                        Text("Número(s) de destino:", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        globalPhoneMode = "__ALL__"
                                    },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = globalPhoneMode == "__ALL__",
                                    onClick = {
                                        globalPhoneMode = "__ALL__"
                                    }
                                )
                                Text("Todos os números de cada cliente", fontSize = 12.sp)
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { globalPhoneMode = "__FIRST__" },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = globalPhoneMode == "__FIRST__",
                                    onClick = { globalPhoneMode = "__FIRST__" }
                                )
                                Text("Primeiro número de cada cliente", fontSize = 12.sp)
                            }
                            if (singleClient != null && singleClient.phones.isNotEmpty()) {
                                singleClient.phones.forEach { phone ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { globalPhoneMode = phone.number },
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        RadioButton(
                                            selected = globalPhoneMode == phone.number,
                                            onClick = { globalPhoneMode = phone.number }
                                        )
                                        Text(
                                            text = if (phone.encrypted) "${phone.number} (Encriptado)" else phone.number,
                                            fontSize = 12.sp
                                        )
                                    }
                                }
                            }
                        }

                        // Inline warnings summary
                        val chosenRoutes = allRoutes.filter { (globalRouteStates[it] ?: RouteSelectionState.NONE) != RouteSelectionState.NONE }
                        val hasGlobalEncrypted = allRoutes.any { globalRouteStates[it] == RouteSelectionState.ENCRYPTED }
                        val unlinkedCount = messages.count { msg ->
                            val c = clientsById[msg.clientId]
                            (hasGlobalEncrypted || Route.APP_DIRETO in chosenRoutes) && c?.link == null
                        }
                        val noPhoneCount = messages.count { msg ->
                            val c = clientsById[msg.clientId]
                            (Route.SIM in chosenRoutes || Route.TWILIO in chosenRoutes) && c?.phones.isNullOrEmpty()
                        }
                        val undecryptableCount = messages.count { msg ->
                            val c = clientsById[msg.clientId]
                            viewModel.isEncryptedMessagePayload(msg.text) &&
                                viewModel.resolvePlainTextForResend(msg.text, c?.link?.key) == null
                        }
                        val alreadyDeliveredCount = messages.count { it.delivered }
                        if (alreadyDeliveredCount > 0) {
                            Text(
                                text = "ℹ️ $alreadyDeliveredCount mensagem(ns) já constam como entregues. Reenviar criará uma nova tentativa.",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (unlinkedCount > 0) {
                            Text(
                                text = "⚠ $unlinkedCount mensagem(ns) pertencem a cliente(s) sem emparelhamento E2EE.",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        if (noPhoneCount > 0) {
                            Text(
                                text = "⚠ $noPhoneCount mensagem(ns) pertencem a cliente(s) sem número de telemóvel.",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        if (undecryptableCount > 0) {
                            Text(
                                text = "⚠ $undecryptableCount mensagem(ns) cifrada(s) sem chave E2EE disponível serão ignoradas.",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    } else {
                        messages.forEach { msg ->
                            val client = clientsById[msg.clientId]
                            val clientName = client?.name ?: "Cliente #${msg.clientId}"
                            val routeMap = perMsgRouteStates[msg.id].orEmpty()
                            val chosenRoutes = allRoutes.filter { (routeMap[it] ?: RouteSelectionState.NONE) != RouteSelectionState.NONE }
                            val phoneMode = perMsgPhoneMode[msg.id] ?: "__ALL__"
                            val isEnc = allRoutes.any { routeMap[it] == RouteSelectionState.ENCRYPTED }
                            val phones = client?.phones.orEmpty()
                            val undecryptable = viewModel.isEncryptedMessagePayload(msg.text) &&
                                viewModel.resolvePlainTextForResend(msg.text, client?.link?.key) == null

                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(clientName, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = viewModel.resolvePlainTextForResend(msg.text, client?.link?.key) ?: msg.text,
                                        fontSize = 11.sp,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        allRoutes.forEach { route ->
                                            val state = routeMap[route] ?: RouteSelectionState.NONE
                                            RouteChipWithLockBadge(
                                                label = routeLabels[route] ?: route.name,
                                                state = state,
                                                onClick = {
                                                    perMsgRouteStates[msg.id] = routeMap + (route to state.next())
                                                },
                                                fontSize = 10.sp
                                            )
                                        }
                                    }

                                    // Destination phone choices for this client
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                perMsgPhoneMode[msg.id] = "__ALL__"
                                            },
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        RadioButton(
                                            selected = phoneMode == "__ALL__",
                                            onClick = {
                                                perMsgPhoneMode[msg.id] = "__ALL__"
                                            },
                                            modifier = Modifier.size(28.dp)
                                        )
                                        Text("Todos os números (${phones.size})", fontSize = 11.sp)
                                    }
                                    phones.forEach { phone ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { perMsgPhoneMode[msg.id] = phone.number },
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            RadioButton(
                                                selected = phoneMode == phone.number,
                                                onClick = { perMsgPhoneMode[msg.id] = phone.number },
                                                modifier = Modifier.size(28.dp)
                                            )
                                            Text(
                                                text = if (phone.encrypted) "${phone.number} (Encriptado)" else phone.number,
                                                fontSize = 11.sp
                                            )
                                        }
                                    }

                                    if ((isEnc || Route.APP_DIRETO in chosenRoutes) && client?.link == null) {
                                        Text(
                                            text = "⚠ Cliente sem emparelhamento E2EE.",
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    }
                                    if ((Route.SIM in chosenRoutes || Route.TWILIO in chosenRoutes) && phones.isEmpty()) {
                                        Text(
                                            text = "⚠ Cliente sem número de telemóvel.",
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    }
                                    if (undecryptable) {
                                        Text(
                                            text = "⚠ Mensagem cifrada sem chave E2EE disponível.",
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Cancelar")
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            if (configMode == 0) {
                                viewModel.updateLastRouteStates(
                                    allRoutes.associateWith { globalRouteStates[it] ?: RouteSelectionState.NONE }
                                )
                            }
                            onConfirm(currentRequests)
                        },
                        enabled = hasValidRouteSelection
                    ) {
                        Text("Reenviar (${messages.size})")
                    }
                }
            }
        }
    }
}

private fun clientInitials(name: String): String {
    val parts = name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    return when {
        parts.isEmpty() -> "?"
        parts.size == 1 -> parts[0].take(2).uppercase(Locale.getDefault())
        else -> "${parts.first().first()}${parts.last().first()}".uppercase(Locale.getDefault())
    }
}

@Composable
private fun EmptyStateView(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            modifier = Modifier.size(56.dp),
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceVariant
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
                    modifier = Modifier.size(28.dp)
                )
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = title,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = subtitle,
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
fun RouteChipWithLockBadge(
    label: String,
    state: RouteSelectionState,
    onClick: () -> Unit,
    fontSize: TextUnit = 11.sp
) {
    val isSelected = state != RouteSelectionState.NONE
    val isEncrypted = state == RouteSelectionState.ENCRYPTED
    Box(
        modifier = Modifier
            .padding(top = 6.dp, end = 10.dp)
            .semantics {
                contentDescription = when (state) {
                    RouteSelectionState.NONE -> "$label: desativada"
                    RouteSelectionState.PLAIN -> "$label: selecionada sem encriptação"
                    RouteSelectionState.ENCRYPTED -> "$label: selecionada e encriptada"
                }
            }
    ) {
        FilterChip(
            selected = isSelected,
            onClick = onClick,
            border = BorderStroke(
                width = if (isSelected) 2.dp else 1.dp,
                color = if (isSelected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.outline
                }
            ),
            label = {
                Text(
                    text = label,
                    fontSize = fontSize,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1
                )
            }
        )
        if (isSelected) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .offset(x = 8.dp, y = (-2).dp)
                    .size(22.dp)
                    .background(MaterialTheme.colorScheme.surface, CircleShape)
                    .border(
                        width = 1.dp,
                        color = if (isEncrypted) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outline
                        },
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                EncryptionPadlockIcon(
                    locked = isEncrypted,
                    unlockedColor = MaterialTheme.colorScheme.onSurface,
                    shackleStrokeFraction = 0.115f,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
internal fun EncryptionPadlockIcon(
    locked: Boolean,
    modifier: Modifier = Modifier,
    unlockedColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    shackleStrokeFraction: Float = 0.085f
) {
    val openProgress by animateFloatAsState(
        targetValue = if (locked) 0f else 1f,
        animationSpec = tween(durationMillis = 220),
        label = "padlockOpenProgress"
    )
    val tintColor by animateColorAsState(
        targetValue = if (locked) {
            MaterialTheme.colorScheme.primary
        } else {
            unlockedColor
        },
        animationSpec = tween(durationMillis = 220),
        label = "padlockTintColor"
    )

    Canvas(
        modifier = modifier.graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
    ) {
        val w = size.width
        val h = size.height

        val bodyWidth = w * 0.50f
        val bodyHeight = h * 0.42f
        val bodyLeft = w * 0.20f
        val bodyTop = h * 0.48f
        val bodyCenterX = bodyLeft + bodyWidth / 2f

        val shackleRadius = w * 0.135f
        val shackleStroke = w * shackleStrokeFraction
        val leftLegX = bodyCenterX - shackleRadius
        val rightLegX = bodyCenterX + shackleRadius
        val archCenterY = h * 0.30f
        val legBottomY = bodyTop + h * 0.08f

        val shacklePath = Path().apply {
            moveTo(leftLegX, legBottomY)
            lineTo(leftLegX, archCenterY)
            arcTo(
                rect = androidx.compose.ui.geometry.Rect(
                    left = leftLegX,
                    top = archCenterY - shackleRadius,
                    right = rightLegX,
                    bottom = archCenterY + shackleRadius
                ),
                startAngleDegrees = 180f,
                sweepAngleDegrees = 180f,
                forceMoveTo = false
            )
            lineTo(rightLegX, legBottomY)
        }

        // Swing shackle outward around the right leg hinge when unlocked.
        val scaleX = 1f - 2f * openProgress
        val liftY = -h * 0.06f * openProgress
        withTransform({
            translate(left = 0f, top = liftY)
            scale(scaleX = scaleX, scaleY = 1f, pivot = Offset(rightLegX, bodyTop))
        }) {
            drawPath(
                path = shacklePath,
                color = tintColor,
                style = Stroke(
                    width = shackleStroke,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round
                )
            )
        }

        // Padlock body
        drawRoundRect(
            color = tintColor,
            topLeft = Offset(bodyLeft, bodyTop),
            size = Size(bodyWidth, bodyHeight),
            cornerRadius = CornerRadius(w * 0.08f, w * 0.08f)
        )

        // Keyhole cutout
        val keyholeRadius = bodyWidth * 0.11f
        val keyholeCenterY = bodyTop + bodyHeight * 0.43f
        drawCircle(
            color = Color.Transparent,
            radius = keyholeRadius,
            center = Offset(bodyCenterX, keyholeCenterY),
            blendMode = BlendMode.Clear
        )
        drawLine(
            color = Color.Transparent,
            start = Offset(bodyCenterX, keyholeCenterY),
            end = Offset(bodyCenterX, bodyTop + bodyHeight * 0.72f),
            strokeWidth = keyholeRadius * 0.9f,
            cap = StrokeCap.Round,
            blendMode = BlendMode.Clear
        )
    }
}
