package com.mattaatta.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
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
    viewModel: MainViewModel
) {
    var searchQuery by remember { mutableStateOf("") }
    var showCreateWizard by remember { mutableStateOf(false) }

    val allRoutes = remember { listOf(Route.SIM, Route.APP_DIRETO, Route.DIRECT_ENCRYPTED, Route.TWILIO) }
    val routeLabels = remember {
        mapOf(
            Route.SIM to "SIM",
            Route.APP_DIRETO to "App",
            Route.DIRECT_ENCRYPTED to "Criptografar",
            Route.TWILIO to "Gateway"
        )
    }
    val selectedWizardRoutes = remember { mutableStateMapOf<Route, Boolean>() }
    LaunchedEffect(showCreateWizard) {
        if (showCreateWizard) {
            allRoutes.forEach { r -> selectedWizardRoutes[r] = (r == Route.SIM) }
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

    var messageToDelete by remember { mutableStateOf<Message?>(null) }
    var draftToDelete by remember { mutableStateOf<MessageDraft?>(null) }
    var longClickedDraftId by remember { mutableStateOf<String?>(null) }
    var longClickedMessageId by remember { mutableStateOf<String?>(null) }
    var viewDraftDialog by remember { mutableStateOf<MessageDraft?>(null) }
    var viewMessageDialog by remember { mutableStateOf<Message?>(null) }
    var scheduledToDelete by remember { mutableStateOf<ScheduledMessage?>(null) }
    var reviewScheduled by remember { mutableStateOf<ScheduledMessage?>(null) }

    var showSendConfirmation by remember { mutableStateOf(false) }
    var showForcedSendConfirmation by remember { mutableStateOf(false) }

    var pendingTargetClientIds by remember { mutableStateOf<List<Int>>(emptyList()) }
    var pendingDisciplinesText by remember { mutableStateOf("") }

    val sdf = SimpleDateFormat("dd-MM-yyyy HH:mm", Locale.getDefault())

    val filteredMessages = viewModel.messages.filter { msg ->
        msg.text.contains(searchQuery, ignoreCase = true)
    }

    Scaffold(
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
            }
            Spacer(modifier = Modifier.height(12.dp))

            val pagerState = rememberPagerState(pageCount = { 2 })
            val coroutineScope = rememberCoroutineScope()

            TabRow(selectedTabIndex = pagerState.currentPage) {
                Tab(
                    selected = pagerState.currentPage == 0,
                    onClick = { coroutineScope.launch { pagerState.animateScrollToPage(0) } },
                    text = { Text("Rascunhos (${viewModel.messageDrafts.size})", fontSize = 12.sp) }
                )
                Tab(
                    selected = pagerState.currentPage == 1,
                    onClick = { coroutineScope.launch { pagerState.animateScrollToPage(1) } },
                    text = { Text("Enviadas (${filteredMessages.size})", fontSize = 12.sp) }
                )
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
                                    items(viewModel.messageDrafts) { draft ->
                                        Card(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .combinedClickable(
                                                    onClick = { viewDraftDialog = draft },
                                                    onLongClick = {
                                                        longClickedDraftId = if (longClickedDraftId == draft.id) null else draft.id
                                                    }
                                                ),
                                            elevation = CardDefaults.cardElevation(2.dp)
                                        ) {
                                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text("Rascunho de Mensagem", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
                                                    if (longClickedDraftId == draft.id) {
                                                        IconButton(onClick = { draftToDelete = draft }, modifier = Modifier.size(24.dp)) {
                                                            Icon(Icons.Default.Delete, contentDescription = "Apagar", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                                                        }
                                                    }
                                                }
                                                val instsStr = draft.institutions.filter { it.value }.keys.joinToString(", ")
                                                val discsStr = draft.disciplines.filter { it.value }.keys.joinToString(", ")
                                                if (instsStr.isNotBlank()) Text("Instituições: $instsStr", fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                if (discsStr.isNotBlank()) Text("Disciplinas: $discsStr", fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                if (draft.messageText.isNotBlank()) Text("Texto: ${draft.messageText}", fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)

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
                                items(filteredMessages) { msg ->
                                    val client = viewModel.clients.find { it.id == msg.clientId }
                                    val clientName = client?.name ?: "Cliente #${msg.clientId}"
                                    val clientDiscipline = client?.disciplines?.joinToString(", ") ?: "Geral"

                                    Card(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .combinedClickable(
                                                onClick = { viewMessageDialog = msg },
                                                onLongClick = {
                                                    longClickedMessageId = if (longClickedMessageId == msg.id) null else msg.id
                                                }
                                            ),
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
                                            if (viewModel.isOperatorMode && longClickedMessageId == msg.id) {
                                                IconButton(onClick = { messageToDelete = msg }) {
                                                    Icon(Icons.Default.Delete, contentDescription = "Apagar", tint = MaterialTheme.colorScheme.error)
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

                        // Dynamic Message Fields (Vivid highlighted colors, expanding dynamically up to 5 lines ~108dp)
                        if (chosenDisciplinesList.size == 1) {
                            val discName = chosenDisciplinesList.first().uppercase()
                            val vividPrimary = Color(0xFF2979FF) // Vivid Bright Blue
                            Text(
                                text = "Texto da Mensagem de $discName",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 13.sp,
                                color = vividPrimary
                            )
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 36.dp, max = 108.dp)
                                    .border(3.dp, vividPrimary, RoundedCornerShape(8.dp)),
                                color = Color(0xFF222222),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Box(modifier = Modifier.padding(6.dp)) {
                                    BasicTextField(
                                        value = messageTextInput,
                                        onValueChange = { messageTextInput = it },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .verticalScroll(rememberScrollState()),
                                        cursorBrush = SolidColor(Color.White),
                                        textStyle = LocalTextStyle.current.copy(fontSize = 11.sp, color = Color.White)
                                    )
                                }
                            }
                            Text(
                                text = "${messageTextInput.length} carateres",
                                fontSize = 9.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.fillMaxWidth(),
                                textAlign = TextAlign.End
                            )
                        } else if (chosenDisciplinesList.size == 2) {
                            val disc1 = chosenDisciplinesList[0]
                            val disc2 = chosenDisciplinesList[1]
                            val color1 = Color(0xFF2979FF) // Vivid Bright Blue
                            val color2 = Color(0xFFD500F9) // Vivid Electric Purple/Magenta
                            val boxBg = Color(0xFF222222)

                            Text(
                                text = "Texto da Mensagem de ${disc1.uppercase()}",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 13.sp,
                                color = color1
                            )
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 36.dp, max = 108.dp)
                                    .border(3.dp, color1, RoundedCornerShape(8.dp)),
                                color = boxBg,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Box(modifier = Modifier.padding(6.dp)) {
                                    BasicTextField(
                                        value = messageTextInput,
                                        onValueChange = { messageTextInput = it },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .verticalScroll(rememberScrollState()),
                                        cursorBrush = SolidColor(Color.White),
                                        textStyle = LocalTextStyle.current.copy(fontSize = 11.sp, color = Color.White)
                                    )
                                }
                            }
                            Text(
                                text = "${messageTextInput.length} carateres",
                                fontSize = 9.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.fillMaxWidth(),
                                textAlign = TextAlign.End
                            )

                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Texto da Mensagem de ${disc2.uppercase()}",
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 13.sp,
                                color = color2
                            )
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 36.dp, max = 108.dp)
                                    .border(3.dp, color2, RoundedCornerShape(8.dp)),
                                color = boxBg,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Box(modifier = Modifier.padding(6.dp)) {
                                    BasicTextField(
                                        value = messageTextInputSecond,
                                        onValueChange = { messageTextInputSecond = it },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .verticalScroll(rememberScrollState()),
                                        cursorBrush = SolidColor(Color.White),
                                        textStyle = LocalTextStyle.current.copy(fontSize = 11.sp, color = Color.White)
                                    )
                                }
                            }
                            Text(
                                text = "${messageTextInputSecond.length} carateres",
                                fontSize = 9.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.fillMaxWidth(),
                                textAlign = TextAlign.End
                            )
                        } else {
                            Text("Texto da Mensagem:", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 36.dp, max = 108.dp)
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp)),
                                color = Color(0xFF222222),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Box(modifier = Modifier.padding(6.dp)) {
                                    BasicTextField(
                                        value = messageTextInput,
                                        onValueChange = { messageTextInput = it },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .verticalScroll(rememberScrollState()),
                                        cursorBrush = SolidColor(Color.White),
                                        textStyle = LocalTextStyle.current.copy(fontSize = 11.sp, color = Color.White)
                                    )
                                }
                            }
                            Text(
                                text = "${messageTextInput.length} carateres",
                                fontSize = 9.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.fillMaxWidth(),
                                textAlign = TextAlign.End
                            )
                        }
                    }

                    // Always visible single horizontal line of routes with subtle vertical dividers (exact scale 0.55f as Institutions)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        allRoutes.forEachIndexed { index, route ->
                            val isChecked = selectedWizardRoutes[route] == true
                            Row(
                                modifier = Modifier
                                    .combinedClickable(
                                        onLongClick = { selectedWizardRoutes[route] = !isChecked },
                                        onClick = { }
                                    )
                                    .padding(horizontal = 1.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy((-3).dp)
                            ) {
                                Box(modifier = Modifier.scale(0.55f)) {
                                    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
                                        Checkbox(
                                            checked = isChecked,
                                            onCheckedChange = { }
                                        )
                                    }
                                }
                                Text(
                                    text = routeLabels[route] ?: route.name,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }

                            if (index < allRoutes.size - 1) {
                                Box(
                                    modifier = Modifier
                                        .width(1.dp)
                                        .height(14.dp)
                                        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                                )
                            }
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
            text = { Text("Deseja confirmar o envio desta mensagem aos clientes selecionados?", maxLines = 2) },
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
                    viewModel.createScheduledMessage(targetIds, messageTextInput, timestamp, chosenInsts, discStr, false, chosenRoutes)
                    if (selectedDisciplinesMap.filter { it.value }.keys.size == 2 && messageTextInputSecond.isNotBlank()) {
                        viewModel.createScheduledMessage(targetIds, messageTextInputSecond, timestamp + (delayMinutesInput.toLongOrNull() ?: 10L) * 60000L, chosenInsts, discStr, false, chosenRoutes)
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
                TextButton(onClick = { viewMessageDialog = null }) {
                    Text("Fechar")
                }
            },
            dismissButton = {}
        )
    }

    // Draft Delete Confirmation Dialog
    draftToDelete?.let { draft ->
        AlertDialog(
            onDismissRequest = { draftToDelete = null },
            title = { Text("Confirmar Eliminação", fontSize = 14.sp, fontWeight = FontWeight.Bold) },
            text = { Text("Deseja realmente apagar este rascunho de mensagem?", fontSize = 13.sp) },
            confirmButton = {
                Button(onClick = {
                    viewModel.removeMessageDraft(draft.id)
                    draftToDelete = null
                    longClickedDraftId = null
                }) {
                    Text("Apagar")
                }
            },
            dismissButton = {
                TextButton(onClick = { draftToDelete = null }) {
                    Text("Cancelar")
                }
            }
        )
    }

    // Sent Message Delete Confirmation Dialog
    messageToDelete?.let { msg ->
        AlertDialog(
            onDismissRequest = { messageToDelete = null },
            title = { Text("Confirmar Eliminação", fontSize = 14.sp, fontWeight = FontWeight.Bold) },
            text = { Text("Deseja realmente apagar esta mensagem enviada do registo?", fontSize = 13.sp) },
            confirmButton = {
                Button(onClick = {
                    viewModel.deleteMessage(msg.id)
                    messageToDelete = null
                    longClickedMessageId = null
                }) {
                    Text("Apagar")
                }
            },
            dismissButton = {
                TextButton(onClick = { messageToDelete = null }) {
                    Text("Cancelar")
                }
            }
        )
    }
}
