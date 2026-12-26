package com.mattaatta.ui.screens

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import kotlinx.coroutines.launch
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Share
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.mattaatta.model.Client
import com.mattaatta.model.Phone
import com.mattaatta.model.Route
import com.mattaatta.model.Message
import com.mattaatta.model.MessageDraft
import com.mattaatta.model.ResendMessageRequest
import com.mattaatta.model.ScheduledMessage
import com.mattaatta.viewmodel.MainViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
    val selectedWizardRoutes = remember { mutableStateMapOf<Route, Boolean>() }
    var encryptMessage by remember { mutableStateOf(viewModel.lastEncryptEnabled) }
    LaunchedEffect(showCreateWizard) {
        if (showCreateWizard) {
            allRoutes.forEach { r -> selectedWizardRoutes[r] = (r == Route.SIM) }
            encryptMessage = viewModel.lastEncryptEnabled
        }
    }

    val selectedInstitutions = remember { mutableStateMapOf<String, Boolean>() }
    // Multi-discipline selection map (discipline name -> boolean)
    val selectedDisciplinesMap = remember { mutableStateMapOf<String, Boolean>() }

    var messageTextInput by remember { mutableStateOf("") }
    var messageTextInputSecond by remember { mutableStateOf("") }
    var dateTimeInput by remember { mutableStateOf("15-06-2025 10:00") }

    // Send options for 2 disciplines
    var showTwoDisciplineSendOptions by remember { mutableStateOf(false) }
    var twoDiscSendMode by remember { mutableStateOf(0) } // 0 = immediately after, 1 = X minutes after
    var delayMinutesInput by remember { mutableStateOf("10") }

    var missingPhoneClientPrompt by remember { mutableStateOf<Client?>(null) }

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

    val filteredMessages = viewModel.messages.filter { msg ->
        msg.text.contains(searchQuery, ignoreCase = true)
    }

    val undeliveredMessages = viewModel.getUndeliveredMessages()
    val filteredPendingMessages = undeliveredMessages.filter { msg ->
        msg.text.contains(searchQuery, ignoreCase = true)
    }

    val activeTabVisibleIds: List<String> = when (pagerState.currentPage) {
        0 -> viewModel.messageDrafts.map { it.id }
        1 -> filteredMessages.map { it.id }
        2 -> viewModel.scheduledMessages.map { it.id }
        else -> filteredPendingMessages.map { it.id }
    }
    val activeSelectedIds: Set<String> = when (pagerState.currentPage) {
        0 -> selectedDraftIds.intersect(activeTabVisibleIds.toSet())
        1 -> selectedMessageIds.intersect(activeTabVisibleIds.toSet())
        2 -> selectedScheduledIds.intersect(activeTabVisibleIds.toSet())
        else -> selectedPendingIds.intersect(activeTabVisibleIds.toSet())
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
            0 -> selectedDraftIds = target
            1 -> selectedMessageIds = target
            2 -> selectedScheduledIds = target
            else -> selectedPendingIds = target
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            if (viewModel.isOperatorMode) {
                FloatingActionButton(
                    onClick = {
                        selectedInstitutions.clear()
                        selectedDisciplinesMap.clear()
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
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (searchQuery.isEmpty()) {
                        Text("Pesquisar mensagens...", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
                    }
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        textStyle = LocalTextStyle.current.copy(fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
                    )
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
                Spacer(modifier = Modifier.height(8.dp))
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
                    Tab(
                        selected = pagerState.currentPage == 0,
                        onClick = { coroutineScope.launch { pagerState.animateScrollToPage(0) } },
                        text = { Text("Rascunhos (${viewModel.messageDrafts.size})", fontSize = 11.sp, maxLines = 1) }
                    )
                    Tab(
                        selected = pagerState.currentPage == 1,
                        onClick = { coroutineScope.launch { pagerState.animateScrollToPage(1) } },
                        text = { Text("Enviadas (${filteredMessages.size})", fontSize = 11.sp, maxLines = 1) }
                    )
                    Tab(
                        selected = pagerState.currentPage == 2,
                        onClick = { coroutineScope.launch { pagerState.animateScrollToPage(2) } },
                        text = { Text("Agendadas (${viewModel.scheduledMessages.size})", fontSize = 11.sp, maxLines = 1) }
                    )
                    Tab(
                        selected = pagerState.currentPage == 3,
                        onClick = { coroutineScope.launch { pagerState.animateScrollToPage(3) } },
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
                                if (pagerState.currentPage == 1 || pagerState.currentPage == 3) {
                                    IconButton(
                                        onClick = { showResendDialog = true },
                                        enabled = activeSelectedIds.isNotEmpty(),
                                        modifier = Modifier.size(34.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Send,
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
                        0 -> {
                        // Rascunhos Subtab
                        Box(modifier = Modifier.fillMaxSize()) {
                            if (viewModel.messageDrafts.isEmpty()) {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text("Nenhum rascunho guardado.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            } else {
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    contentPadding = PaddingValues(bottom = 70.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    items(viewModel.messageDrafts, key = { it.id }) { draft ->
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
                                            colors = if (isSelected) {
                                                CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))
                                            } else {
                                                CardDefaults.cardColors()
                                            },
                                            elevation = CardDefaults.cardElevation(2.dp)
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
                    1 -> {
                        // Enviadas Subtab
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 70.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (filteredMessages.isEmpty()) {
                                item {
                                    Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                                        Text("Nenhuma mensagem registada.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            } else {
                                items(filteredMessages, key = { it.id }) { msg ->
                                    val client = viewModel.clients.find { it.id == msg.clientId }
                                    val clientName = client?.name ?: "Cliente #${msg.clientId}"
                                    val clientDiscipline = client?.disciplines?.joinToString(", ") ?: "Geral"
                                    val isSelected = selectionMode && msg.id in selectedMessageIds

                                    Card(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .combinedClickable(
                                                onClick = {
                                                    if (selectionMode) {
                                                        toggleMessageSelection(msg.id)
                                                    } else {
                                                        viewMessageDialog = msg
                                                    }
                                                },
                                                onLongClick = {
                                                    if (!selectionMode) {
                                                        selectionMode = true
                                                        selectedMessageIds = setOf(msg.id)
                                                    } else {
                                                        toggleMessageSelection(msg.id)
                                                    }
                                                }
                                            ),
                                        colors = if (isSelected) {
                                            CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))
                                        } else {
                                            CardDefaults.cardColors()
                                        },
                                        elevation = CardDefaults.cardElevation(2.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(12.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Text(text = "Cliente: $clientName", fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text(text = "Disciplina: $clientDiscipline", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                Text(text = msg.text, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                                Text(text = "Rota: ${msg.route} • ${if (msg.delivered) "Entregue" else "Pendente/Sem Relatório"}", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            if (viewModel.isOperatorMode && selectionMode) {
                                                Checkbox(
                                                    checked = isSelected,
                                                    onCheckedChange = { toggleMessageSelection(msg.id) }
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    2 -> {
                        // Agendadas Subtab
                        if (viewModel.scheduledMessages.isEmpty()) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("Nenhuma mensagem agendada.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(bottom = 70.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(viewModel.scheduledMessages, key = { it.id }) { sched ->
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
                                        colors = CardDefaults.cardColors(
                                            containerColor = if (isSelected) {
                                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                                            } else {
                                                MaterialTheme.colorScheme.surfaceVariant
                                            }
                                        )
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
                    3 -> {
                        // Pendentes Subtab
                        if (filteredPendingMessages.isEmpty() && viewModel.lastResendSummary == null) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Text("Nenhuma mensagem pendente de entrega.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(bottom = 70.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (undeliveredMessages.isNotEmpty() || viewModel.lastResendSummary != null) {
                                    item(key = "pending_header_card") {
                                        Card(
                                            modifier = Modifier.fillMaxWidth(),
                                            colors = CardDefaults.cardColors(
                                                containerColor = if (undeliveredMessages.isNotEmpty()) {
                                                    MaterialTheme.colorScheme.errorContainer
                                                } else {
                                                    MaterialTheme.colorScheme.primaryContainer
                                                }
                                            )
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(12.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                if (undeliveredMessages.isNotEmpty()) {
                                                    Text(
                                                        "⚠️ ${undeliveredMessages.size} Mensagem(ns) Pendente(s) de Entrega",
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 13.sp,
                                                        color = MaterialTheme.colorScheme.onErrorContainer
                                                    )
                                                    Text(
                                                        "Pode reenviar todas agora ou individualmente. Apenas mensagens efetivamente entregues saem desta lista.",
                                                        fontSize = 11.sp,
                                                        color = MaterialTheme.colorScheme.onErrorContainer
                                                    )
                                                    Button(
                                                        onClick = { viewModel.resendUndeliveredMessages() },
                                                        enabled = !viewModel.isResendingUndeliveredEncrypted,
                                                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                                                        modifier = Modifier.height(34.dp),
                                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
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

                                items(filteredPendingMessages, key = { it.id }) { msg ->
                                    val client = viewModel.clients.find { it.id == msg.clientId }
                                    val clientName = client?.name ?: "ID #${msg.clientId}"
                                    val routeLabel = when (msg.route) {
                                        Route.SIM -> "SIM"
                                        Route.APP_DIRETO -> "App"
                                        Route.DIRECT_ENCRYPTED -> "App Encriptada"
                                        Route.TWILIO -> "Gateway"
                                        else -> msg.route.name
                                    }
                                    val isSelected = selectionMode && msg.id in selectedPendingIds

                                    Card(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .combinedClickable(
                                                onClick = {
                                                    if (selectionMode) {
                                                        togglePendingSelection(msg.id)
                                                    } else {
                                                        viewMessageDialog = msg
                                                    }
                                                },
                                                onLongClick = {
                                                    if (!selectionMode) {
                                                        selectionMode = true
                                                        selectedPendingIds = setOf(msg.id)
                                                    } else {
                                                        togglePendingSelection(msg.id)
                                                    }
                                                }
                                            ),
                                        colors = if (isSelected) {
                                            CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))
                                        } else {
                                            CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                                        },
                                        elevation = CardDefaults.cardElevation(2.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(12.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(
                                                modifier = Modifier.weight(1f),
                                                verticalArrangement = Arrangement.spacedBy(2.dp)
                                            ) {
                                                Text(
                                                    text = "$clientName • $routeLabel",
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 13.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = msg.text,
                                                    fontSize = 12.sp,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = sdf.format(Date(msg.timestamp)),
                                                    fontSize = 10.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            if (selectionMode) {
                                                Checkbox(
                                                    checked = isSelected,
                                                    onCheckedChange = { togglePendingSelection(msg.id) }
                                                )
                                            } else {
                                                TextButton(
                                                    onClick = { viewModel.resendUndeliveredMessages(messageId = msg.id) },
                                                    enabled = !viewModel.isResendingUndeliveredEncrypted
                                                ) {
                                                    Text("Reenviar", fontSize = 11.sp)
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
    }

    // Wizard Dialog for New Message (Multi-Discipline Checkboxes & Dynamic Colored Fields)
    if (showCreateWizard) {
        val chosenInsts = viewModel.configuredInstitutions.filter { selectedInstitutions[it] == true }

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
        val chosenDisciplinesList = chosenOptsList.map { it.disc }

        // Reset recipient manual selection list on any institution or discipline selection change
        LaunchedEffect(selectedInstitutions.toMap(), selectedDisciplinesMap.toMap()) {
            clientSelectionState.clear()
        }

        // Recipients appear if they belong to any selected institution and take any selected discipline option
        val compatibleClients = if (chosenInsts.isEmpty() || chosenOptsList.isEmpty()) {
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

        val criteriaChosen = chosenInsts.isNotEmpty() && chosenDisciplinesList.isNotEmpty()
        val selectedCount = compatibleClients.count { clientSelectionState[it.id] != false }

        // Check if 2 disciplines have coincident date/time schedule
        val isCoincidentSchedule = chosenOptsList.size == 2 && chosenOptsList[0].schedule == chosenOptsList[1].schedule && chosenOptsList[0].schedule.isNotBlank()

        // Enable send button only if routes are selected as well
        val messageFilled = if (chosenOptsList.size == 2 && isCoincidentSchedule) {
            messageTextInput.isNotBlank() || messageTextInputSecond.isNotBlank()
        } else if (chosenDisciplinesList.size == 2) {
            messageTextInput.isNotBlank() && messageTextInputSecond.isNotBlank()
        } else {
            messageTextInput.isNotBlank()
        }
        val anyRouteSelected = selectedWizardRoutes.values.any { it }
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

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 440.dp)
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
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                                .padding(4.dp)
                        ) {
                            LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                items(viewModel.configuredInstitutions) { inst ->
                                    val isSelected = selectedInstitutions[inst] == true
                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(26.dp)
                                            .combinedClickable(
                                                onLongClick = {
                                                    selectedInstitutions[inst] = !isSelected
                                                    if (selectedInstitutions[inst] == false) {
                                                        val instCourses = viewModel.institutionCourses[inst] ?: emptyList()
                                                        val instDiscs = instCourses.flatMap { c -> viewModel.getDisciplinesForCourse(inst, c) }
                                                        instDiscs.forEach { d -> selectedDisciplinesMap.remove(d) }
                                                    }
                                                },
                                                onClick = { }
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
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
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

                        // Destinatários (Shown ONLY when discipline is selected, with warning icon reflected if client has warning signal)
                        if (criteriaChosen) {
                            Text("Destinatários ($selectedCount/${compatibleClients.size}):", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 75.dp)
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                                    .padding(2.dp)
                            ) {
                                LazyColumn(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                                    itemsIndexed(compatibleClients) { index, client ->
                                        val isSelected = clientSelectionState[client.id] ?: true
                                        val hasWarning = client.phones.isEmpty() || client.institutions.isEmpty() || client.courses.isEmpty() || client.name.contains("⚠️")
                                        val warningPrefix = if (hasWarning) "⚠️ " else ""

                                        Surface(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(26.dp)
                                                .combinedClickable(
                                                    onLongClick = { clientSelectionState[client.id] = !isSelected },
                                                    onClick = { }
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
                            Text("Texto da Mensagem:", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 56.dp, max = 120.dp)
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(10.dp)),
                                color = boxBg,
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Box(modifier = Modifier.padding(10.dp)) {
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
                        }

                        val wizardContext = LocalContext.current
                        OutlinedButton(
                            onClick = {
                                val cal = java.util.Calendar.getInstance()
                                try {
                                    sdf.parse(dateTimeInput)?.let { cal.time = it }
                                } catch (_: Exception) {}
                                DatePickerDialog(
                                    wizardContext,
                                    { _, y, m, d ->
                                        TimePickerDialog(
                                            wizardContext,
                                            { _, h, min ->
                                                dateTimeInput = String.format(Locale.getDefault(), "%02d-%02d-%d %02d:%02d", d, m + 1, y, h, min)
                                            },
                                            cal.get(java.util.Calendar.HOUR_OF_DAY),
                                            cal.get(java.util.Calendar.MINUTE),
                                            true
                                        ).show()
                                    },
                                    cal.get(java.util.Calendar.YEAR),
                                    cal.get(java.util.Calendar.MONTH),
                                    cal.get(java.util.Calendar.DAY_OF_MONTH)
                                ).show()
                            },
                            modifier = Modifier.fillMaxWidth().height(36.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                        ) {
                            Text("Agendar / Data: $dateTimeInput", fontSize = 11.sp)
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                            .padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        allRoutes.forEach { route ->
                            val isChecked = selectedWizardRoutes[route] == true
                            FilterChip(
                                selected = isChecked,
                                onClick = { selectedWizardRoutes[route] = !isChecked },
                                label = { Text(routeLabels[route] ?: route.name, fontSize = 11.sp, maxLines = 1) }
                            )
                        }
                        IconButton(
                            onClick = { encryptMessage = !encryptMessage },
                            modifier = Modifier
                                .size(36.dp)
                                .semantics {
                                    contentDescription = if (encryptMessage) {
                                        "Criptografar mensagem: ativado"
                                    } else {
                                        "Criptografar mensagem: desativado"
                                    }
                                }
                        ) {
                            EncryptionPadlockIcon(
                                locked = encryptMessage,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }

                    // Action buttons row (Cancel, Back, Send)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = {
                                selectedInstitutions.clear()
                                selectedDisciplinesMap.clear()
                                clientSelectionState.clear()
                                messageTextInput = ""
                                messageTextInputSecond = ""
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
                                    val targetClients = compatibleClients.filter { clientSelectionState[it.id] != false }
                                    pendingTargetClientIds = targetClients.map { it.id }
                                    pendingDisciplinesText = chosenOptsList.map { it.disc }.distinct().joinToString(", ")
                                    val clientWithoutPhone = targetClients.find { it.phones.isEmpty() }

                                    if (clientWithoutPhone != null) {
                                        missingPhoneClientPrompt = clientWithoutPhone
                                        showCreateWizard = false
                                    } else if (chosenDisciplinesList.size == 2) {
                                        showTwoDisciplineSendOptions = true
                                    } else {
                                        showSendConfirmation = true
                                    }
                                }
                            },
                            enabled = canSend,
                            modifier = Modifier.weight(1f),
                            contentPadding = PaddingValues(horizontal = 2.dp, vertical = 4.dp)
                        ) {
                            Text("Enviar", maxLines = 1, fontSize = 11.sp)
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
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text("Atrás em minutos (< 31 min):", fontSize = 11.sp)
                            Spacer(modifier = Modifier.width(8.dp))
                            OutlinedTextField(
                                value = delayMinutesInput,
                                onValueChange = {
                                    val num = it.toIntOrNull() ?: 10
                                    if (num < 31) delayMinutesInput = it
                                },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.width(70.dp)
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

    // Missing phone prompt dialog
    missingPhoneClientPrompt?.let { client ->
        var newNumber by remember { mutableStateOf("") }
        var newEncrypted by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { missingPhoneClientPrompt = null },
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
                TextButton(onClick = { missingPhoneClientPrompt = null }) {
                    Text("Cancelar")
                }
            }
        )
    }

    // Send Confirmation Dialog
    if (showSendConfirmation) {
        AlertDialog(
            onDismissRequest = { showSendConfirmation = false },
            title = { Text("Confirmar Envio", maxLines = 1) },
            text = { Text("Enviar mensagem aos clientes selecionados?", maxLines = 2) },
            confirmButton = {
                Button(onClick = {
                    val chosenInsts = viewModel.configuredInstitutions.filter { selectedInstitutions[it] == true }
                    val targetIds = if (pendingTargetClientIds.isNotEmpty()) pendingTargetClientIds else {
                        viewModel.clients.filter { c ->
                            (chosenInsts.isEmpty() || c.institutions.any { inst -> chosenInsts.contains(inst) }) &&
                            (clientSelectionState[c.id] != false)
                        }.map { it.id }
                    }

                    var timestamp = System.currentTimeMillis()
                    try {
                        val parsedDate = sdf.parse(dateTimeInput)
                        if (parsedDate != null) timestamp = parsedDate.time
                    } catch (e: Exception) {
                        timestamp = System.currentTimeMillis()
                    }

                    val chosenRoutes = allRoutes.filter { selectedWizardRoutes[it] == true }.toSet().toList().ifEmpty { listOf(Route.SIM) }
                    val discStr = if (pendingDisciplinesText.isNotBlank()) pendingDisciplinesText else selectedDisciplinesMap.filter { it.value }.keys.joinToString(", ")
                    viewModel.createScheduledMessage(targetIds, messageTextInput, timestamp, chosenInsts, discStr, false, chosenRoutes, encryptMessage)
                    if (selectedDisciplinesMap.filter { it.value }.keys.size == 2 && messageTextInputSecond.isNotBlank()) {
                        viewModel.createScheduledMessage(targetIds, messageTextInputSecond, timestamp + (delayMinutesInput.toLongOrNull() ?: 10L) * 60000L, chosenInsts, discStr, false, chosenRoutes, encryptMessage)
                    }

                    showSendConfirmation = false
                    showCreateWizard = false
                    messageTextInput = ""
                    messageTextInputSecond = ""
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
    if (showResendDialog && (pagerState.currentPage == 1 || pagerState.currentPage == 3)) {
        val targetIds = if (pagerState.currentPage == 3) selectedPendingIds else selectedMessageIds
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
            0 -> "Deseja realmente apagar $count rascunho(s) de mensagem selecionado(s)?"
            1 -> "Deseja realmente apagar $count mensagem(ns) enviada(s) selecionada(s)?"
            2 -> "Deseja realmente cancelar e apagar $count mensagem(ns) agendada(s) selecionada(s)?"
            else -> "Deseja realmente apagar $count mensagem(ns) pendente(s) selecionada(s)?"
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
                            0 -> viewModel.removeMessageDrafts(idsToDelete)
                            1, 3 -> viewModel.deleteMessages(idsToDelete)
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
    val globalRoutes = remember {
        mutableStateMapOf<Route, Boolean>().apply {
            allRoutes.forEach { r -> this[r] = (r == Route.SIM) }
        }
    }
    // "__ALL__" = todos os números, "__FIRST__" = primeiro número, ou um número específico (quando singleClient != null)
    var globalPhoneMode by remember { mutableStateOf("__ALL__") }
    var globalEncrypt by remember { mutableStateOf(viewModel.lastEncryptEnabled) }

    // Per-message config state
    val perMsgRoutes = remember(messages) {
        mutableStateMapOf<String, Map<Route, Boolean>>().apply {
            messages.forEach { msg ->
                val initialRoute = when (msg.route) {
                    Route.DIRECT_ENCRYPTED, Route.APP_DIRETO -> Route.APP_DIRETO
                    Route.TWILIO -> Route.TWILIO
                    else -> Route.SIM
                }
                this[msg.id] = allRoutes.associateWith { it == initialRoute }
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
    val perMsgEncrypt = remember(messages) {
        mutableStateMapOf<String, Boolean>().apply {
            messages.forEach { msg ->
                this[msg.id] = false
            }
        }
    }

    fun buildRequests(): List<ResendMessageRequest> {
        return messages.map { msg ->
            val client = clientsById[msg.clientId]
            if (configMode == 0) {
                val chosenRoutes = allRoutes.filter { globalRoutes[it] == true }
                val sendAll = globalPhoneMode == "__ALL__"
                val targetPhones = when (globalPhoneMode) {
                    "__ALL__" -> emptyList()
                    "__FIRST__" -> listOfNotNull(client?.phones?.firstOrNull()?.number)
                    else -> listOf(globalPhoneMode)
                }
                ResendMessageRequest(
                    originalMessageId = msg.id,
                    clientId = msg.clientId,
                    text = msg.text,
                    routes = chosenRoutes,
                    targetPhones = targetPhones,
                    sendToAllPhones = sendAll,
                    encrypt = globalEncrypt
                )
            } else {
                val routeMap = perMsgRoutes[msg.id].orEmpty()
                val chosenRoutes = allRoutes.filter { routeMap[it] == true }
                val phoneMode = perMsgPhoneMode[msg.id] ?: "__ALL__"
                val sendAll = phoneMode == "__ALL__"
                val targetPhones = if (sendAll) emptyList() else listOf(phoneMode)
                ResendMessageRequest(
                    originalMessageId = msg.id,
                    clientId = msg.clientId,
                    text = msg.text,
                    routes = chosenRoutes,
                    targetPhones = targetPhones,
                    sendToAllPhones = sendAll,
                    encrypt = perMsgEncrypt[msg.id] == true
                )
            }
        }
    }

    val currentRequests = buildRequests()
    val hasValidRouteSelection = currentRequests.all { it.routes.isNotEmpty() }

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
                                val isChecked = globalRoutes[route] == true
                                FilterChip(
                                    selected = isChecked,
                                    onClick = { globalRoutes[route] = !isChecked },
                                    label = { Text(routeLabels[route] ?: route.name, fontSize = 11.sp, maxLines = 1) }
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

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { globalEncrypt = !globalEncrypt }
                                .padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                EncryptionPadlockIcon(locked = globalEncrypt, modifier = Modifier.size(22.dp))
                                Text(
                                    text = if (globalEncrypt) "Enviar encriptada" else "Enviar não encriptada",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                            Switch(
                                checked = globalEncrypt,
                                onCheckedChange = { globalEncrypt = it }
                            )
                        }

                        // Inline warnings summary
                        val chosenRoutes = allRoutes.filter { globalRoutes[it] == true }
                        val unlinkedCount = messages.count { msg ->
                            val c = clientsById[msg.clientId]
                            (globalEncrypt || Route.APP_DIRETO in chosenRoutes) && c?.link == null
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
                            val routeMap = perMsgRoutes[msg.id].orEmpty()
                            val chosenRoutes = allRoutes.filter { routeMap[it] == true }
                            val phoneMode = perMsgPhoneMode[msg.id] ?: "__ALL__"
                            val isEnc = perMsgEncrypt[msg.id] == true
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
                                            val isChecked = routeMap[route] == true
                                            FilterChip(
                                                selected = isChecked,
                                                onClick = {
                                                    perMsgRoutes[msg.id] = routeMap + (route to !isChecked)
                                                },
                                                label = { Text(routeLabels[route] ?: route.name, fontSize = 10.sp, maxLines = 1) }
                                            )
                                        }
                                    }

                                    // Destination phone choices for this client
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                perMsgPhoneMode[msg.id] = "__ALL__"
                                                perMsgEncrypt[msg.id] = false
                                            },
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        RadioButton(
                                            selected = phoneMode == "__ALL__",
                                            onClick = {
                                                perMsgPhoneMode[msg.id] = "__ALL__"
                                                perMsgEncrypt[msg.id] = false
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

                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { perMsgEncrypt[msg.id] = !isEnc },
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            EncryptionPadlockIcon(locked = isEnc, modifier = Modifier.size(18.dp))
                                            Text(
                                                text = if (isEnc) "Encriptada" else "Não encriptada",
                                                fontSize = 11.sp
                                            )
                                        }
                                        Switch(
                                            checked = isEnc,
                                            onCheckedChange = { perMsgEncrypt[msg.id] = it }
                                        )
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
                                viewModel.updateLastEncryptEnabled(globalEncrypt)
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

@Composable
private fun EncryptionPadlockIcon(
    locked: Boolean,
    modifier: Modifier = Modifier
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
            MaterialTheme.colorScheme.onSurfaceVariant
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
        val shackleStroke = w * 0.085f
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
