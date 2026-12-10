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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mattaatta.model.Client
import com.mattaatta.model.PaymentInstallment
import com.mattaatta.model.Phone
import com.mattaatta.model.Route
import com.mattaatta.model.formatCurrency
import com.mattaatta.viewmodel.MainViewModel
import com.mattaatta.viewmodel.Screen
import kotlinx.coroutines.delay
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Date
import java.util.Locale

data class PhoneEntry(
    val id: Long = System.nanoTime(),
    var number: String,
    var encrypted: Boolean = false,
    var isEditing: Boolean = false
)

fun formatInputDigits(input: String): String {
    val digits = input.filter { it.isDigit() }
    if (digits.isEmpty()) return ""
    val amount = digits.toLong()
    val formatter = DecimalFormat("#,##0", DecimalFormatSymbols(Locale("pt", "PT")).apply {
        groupingSeparator = ' '
    })
    return formatter.format(amount)
}

fun parseInputDigits(formatted: String): Double {
    val digits = formatted.filter { it.isDigit() }
    return digits.toDoubleOrNull() ?: 0.0
}

private data class InstColorTheme(
    val headerBg: Color,
    val headerText: Color,
    val containerBorder: Color,
    val containerBg: Color,
    val courseBg: Color,
    val courseText: Color
)

private fun getInstTheme(index: Int): InstColorTheme {
    val themes = listOf(
        InstColorTheme(
            headerBg = Color(0xFF1E3A8A),
            headerText = Color(0xFFFFFFFF),
            containerBorder = Color(0xFF3B82F6),
            containerBg = Color.Transparent,
            courseBg = Color(0xFFDBEAFE),
            courseText = Color(0xFF1E40AF)
        ),
        InstColorTheme(
            headerBg = Color(0xFF065F46),
            headerText = Color(0xFFFFFFFF),
            containerBorder = Color(0xFF10B981),
            containerBg = Color.Transparent,
            courseBg = Color(0xFFD1FAE5),
            courseText = Color(0xFF064E3B)
        ),
        InstColorTheme(
            headerBg = Color(0xFF581C87),
            headerText = Color(0xFFFFFFFF),
            containerBorder = Color(0xFF8B5CF6),
            containerBg = Color.Transparent,
            courseBg = Color(0xFFEDE9FE),
            courseText = Color(0xFF4C1D95)
        ),
        InstColorTheme(
            headerBg = Color(0xFF7C2D12),
            headerText = Color(0xFFFFFFFF),
            containerBorder = Color(0xFFF59E0B),
            containerBg = Color.Transparent,
            courseBg = Color(0xFFFEF3C7),
            courseText = Color(0xFF78350F)
        ),
        InstColorTheme(
            headerBg = Color(0xFF134E4A),
            headerText = Color(0xFFFFFFFF),
            containerBorder = Color(0xFF14B8A6),
            containerBg = Color.Transparent,
            courseBg = Color(0xFFCCFBF1),
            courseText = Color(0xFF115E59)
        )
    )
    return themes[index % themes.size]
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun ClientsScreen(
    viewModel: MainViewModel,
    onScanQrClick: () -> Unit,
    onSpeak: (String) -> Unit = {}
) {
    if (!viewModel.isOperatorMode) {
        ClientSelfProfileView(viewModel, onSpeak)
        return
    }

    var searchQuery by remember { mutableStateOf("") }
    var showAddDialog by remember { mutableStateOf(false) }

    var expandedCardId by remember { mutableStateOf<Int?>(null) }
    var longClickedClient by remember { mutableStateOf<Int?>(null) }

    var clientToDelete by remember { mutableStateOf<Client?>(null) }
    var clientInUseWarning by remember { mutableStateOf<Client?>(null) }
    var clientToEdit by remember { mutableStateOf<Client?>(null) }
    var clientPaymentsDialog by remember { mutableStateOf<Client?>(null) }

    val filteredClients = viewModel.clients.filter { client ->
        client.name.contains(searchQuery, ignoreCase = true) ||
            client.disciplines.any { d -> d.contains(searchQuery, ignoreCase = true) } ||
            client.institutions.any { inst -> inst.contains(searchQuery, ignoreCase = true) }
    }.sortedWith(compareBy(java.text.Collator.getInstance(Locale("pt", "PT"))) { it.name })

    val groupedClients = remember(filteredClients) {
        val map = mutableMapOf<String, MutableMap<String, MutableList<Client>>>()
        filteredClients.forEach { client ->
            val insts = if (client.institutions.isNotEmpty()) client.institutions else listOf("Sem Instituição")
            val courses = if (client.courses.isNotEmpty()) client.courses else listOf("Geral")
            insts.forEach { inst ->
                courses.forEach { course ->
                    val courseMap = map.getOrPut(inst) { mutableMapOf() }
                    val clientList = courseMap.getOrPut(course) { mutableListOf() }
                    if (!clientList.any { it.id == client.id }) {
                        clientList.add(client)
                    }
                }
            }
        }
        val collator = java.text.Collator.getInstance(Locale("pt", "PT"))
        map.toSortedMap(compareBy(collator) { it }).mapValues { (_, courseMap) ->
            courseMap.toSortedMap(compareBy(collator) { it }).mapValues { (_, list) ->
                list.sortedWith(compareBy(collator) { it.name })
            }
        }
    }

    val sdf = SimpleDateFormat("dd-MM-yyyy HH:mm", Locale.getDefault())

    Scaffold(
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddDialog = true },
                modifier = Modifier.size(40.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = "Adicionar Cliente", modifier = Modifier.size(20.dp))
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
                        Text("Pesquisar cliente...", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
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
                Spacer(modifier = Modifier.width(8.dp))
                IconButton(onClick = onScanQrClick, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Default.Share, contentDescription = "Emparelhar QR", modifier = Modifier.size(20.dp))
                }
            }
            Spacer(modifier = Modifier.height(8.dp))

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 8.dp, bottom = 70.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (groupedClients.isEmpty()) {
                    item {
                        Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            Text("Nenhum cliente encontrado.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                } else {
                    groupedClients.entries.forEachIndexed { instIndex, (inst, courseMap) ->
                        val theme = getInstTheme(instIndex)

                        // 1. Sticky Institution Header (Rendered ONCE per institution)
                        stickyHeader(key = "sticky_inst_$inst") {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                                    .border(2.dp, theme.containerBorder, RoundedCornerShape(10.dp)),
                                color = theme.headerBg,
                                shape = RoundedCornerShape(10.dp),
                                shadowElevation = 8.dp
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "🏛️ $inst",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        color = theme.headerText
                                    )
                                }
                            }
                        }

                        courseMap.forEach { (course, clientList) ->
                            // 2. Sticky Course Header (Stacked below institution header per course)
                            stickyHeader(key = "sticky_course_${inst}_$course") {
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                        .border(1.5.dp, theme.containerBorder, RoundedCornerShape(8.dp)),
                                    color = theme.courseBg,
                                    shape = RoundedCornerShape(8.dp),
                                    shadowElevation = 4.dp
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "🎓 $course (${clientList.size})",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                            color = theme.courseText
                                        )
                                    }
                                }
                            }

                            // Client Cards with institution border wrapping
                            items(clientList, key = { client -> "${inst}_${course}_${client.id}" }) { client ->
                                val isExpanded = expandedCardId == client.id

                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 12.dp, top = 2.dp, bottom = 2.dp)
                                        .border(1.dp, theme.containerBorder.copy(alpha = 0.7f), RoundedCornerShape(10.dp)),
                                    color = MaterialTheme.colorScheme.surface,
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Card(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .combinedClickable(
                                                onClick = {
                                                    expandedCardId = if (isExpanded) null else client.id
                                                },
                                                onLongClick = {
                                                    longClickedClient = if (longClickedClient == client.id) null else client.id
                                                }
                                            ),
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                        elevation = CardDefaults.cardElevation(2.dp)
                                    ) {
                                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Row(
                                                    modifier = Modifier.weight(1f),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    if (client.phones.isEmpty() || client.institutions.isEmpty() || client.courses.isEmpty()) {
                                                        Text("⚠️", fontSize = 12.sp)
                                                        Spacer(modifier = Modifier.width(4.dp))
                                                    }

                                                    Text(text = client.name, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Icon(
                                                        imageVector = Icons.Default.ArrowForward,
                                                        contentDescription = "Seta Direita",
                                                        tint = Color(0xFF2E7D32),
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                }

                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    if (longClickedClient == client.id) {
                                                        IconButton(
                                                            onClick = {
                                                                clientToEdit = client
                                                                longClickedClient = null
                                                            },
                                                            modifier = Modifier.size(28.dp)
                                                        ) {
                                                            Icon(Icons.Default.Edit, contentDescription = "Editar", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                                        }
                                                        Spacer(modifier = Modifier.width(4.dp))
                                                        IconButton(
                                                            onClick = {
                                                                if (client.totalPaid > 0.0) {
                                                                    clientInUseWarning = client
                                                                } else {
                                                                    clientToDelete = client
                                                                }
                                                                longClickedClient = null
                                                            },
                                                            modifier = Modifier.size(28.dp)
                                                        ) {
                                                            Icon(Icons.Default.Delete, contentDescription = "Apagar", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                                                        }
                                                    } else {
                                                        Icon(
                                                            imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                                            contentDescription = "Expandir/Colapsar",
                                                            modifier = Modifier.size(18.dp)
                                                        )
                                                    }
                                                }
                                            }

                                            if (!isExpanded) {
                                                val paidPercent = if (client.amountDue > 0.0) ((client.totalPaid / client.amountDue) * 100).toInt() else 0
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Text(text = "∑: ${formatCurrency(client.amountDue, viewModel.maskFinancialInfo)}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                    Text(text = "Pago: $paidPercent%", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                                                    Text(
                                                        text = "Resto: ${formatCurrency(client.outstanding(), viewModel.maskFinancialInfo)}",
                                                        fontSize = 11.sp,
                                                        color = if (client.isPaid()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }

                                            if (isExpanded) {
                                                Text(text = "Insts: ${client.institutions.joinToString(", ")}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                if (client.courses.isNotEmpty()) {
                                                    Text(text = "Cursos: ${client.courses.joinToString(", ")}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                                Text(text = "Discs: ${client.disciplines.joinToString(", ")}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

                                                Spacer(modifier = Modifier.height(2.dp))
                                                val paidPercent = if (client.amountDue > 0.0) ((client.totalPaid / client.amountDue) * 100).toInt() else 0
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Text(text = "∑: ${formatCurrency(client.amountDue, viewModel.maskFinancialInfo)}", fontSize = 11.sp)
                                                    Text(text = "Pago: $paidPercent%", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                                                    Text(
                                                        text = "Resto: ${formatCurrency(client.outstanding(), viewModel.maskFinancialInfo)}",
                                                        fontSize = 11.sp,
                                                        color = if (client.isPaid()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }

                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    val effectiveExamDate = viewModel.getClientExamDate(client)
                                                    val examDateText = com.mattaatta.model.formatClientExamDateText(effectiveExamDate)
                                                    Text(text = examDateText, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                    TextButton(
                                                        onClick = { clientPaymentsDialog = client },
                                                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                                                        modifier = Modifier.height(26.dp)
                                                    ) {
                                                        Text("💳 Gerir Pagamentos (${client.payments.size})", fontSize = 11.sp)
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
    }

    // Add Client Dialog
    if (showAddDialog) {
        var name by remember { mutableStateOf("") }
        val addedPhones = remember { mutableStateListOf<PhoneEntry>() }
        var showNewNumberInput by remember { mutableStateOf(false) }
        var newNumberInput by remember { mutableStateOf("") }
        var newNumberEncrypted by remember { mutableStateOf(false) }
        var phonesExpanded by remember { mutableStateOf(true) }
        var phoneError by remember { mutableStateOf<String?>(null) }

        val selectedInstitutions = remember { mutableStateMapOf<String, Boolean>() }
        val selectedCourses = remember { mutableStateMapOf<String, Boolean>() }
        var amountDueInputFormatted by remember { mutableStateOf("5 000") }

        var institutionsExpanded by remember { mutableStateOf(true) }
        var coursesExpanded by remember { mutableStateOf(true) }
        var errorMessage by remember { mutableStateOf<String?>(null) }

        errorMessage?.let { err ->
            LaunchedEffect(err) {
                delay(3000)
                errorMessage = null
            }
        }

        phoneError?.let { err ->
            LaunchedEffect(err) {
                delay(3000L)
                phoneError = null
            }
        }

        val autoDisciplines = remember(selectedCourses.toMap()) {
            selectedCourses.entries.filter { it.value }.flatMap { (key, _) ->
                val parts = key.split("::")
                val inst = parts.getOrNull(0) ?: ""
                val course = parts.getOrNull(1) ?: key
                viewModel.getDisciplinesForCourse(inst, course)
            }.distinct()
        }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("Adicionar Novo Cliente", maxLines = 1, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    errorMessage?.let { err ->
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(text = err, color = MaterialTheme.colorScheme.error, fontSize = 11.sp, maxLines = 2, textAlign = TextAlign.Center)
                    }
                }
            },
            text = {
                val scrollState = rememberScrollState()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(scrollState)
                        .imePadding(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(34.dp)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (name.isEmpty()) {
                            Text("Nome do Cliente", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
                        }
                        BasicTextField(
                            value = name,
                            onValueChange = { name = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            textStyle = LocalTextStyle.current.copy(fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Números de Telemóvel (${addedPhones.size}):", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        IconButton(onClick = { showNewNumberInput = true; newNumberInput = ""; newNumberEncrypted = false }, modifier = Modifier.size(22.dp)) {
                            Icon(Icons.Default.Add, contentDescription = "Adicionar", modifier = Modifier.size(16.dp))
                        }
                    }

                    addedPhones.forEachIndexed { index, entry ->
                        Row(modifier = Modifier.fillMaxWidth().height(32.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("#${index + 1}: ${entry.number}", fontSize = 11.sp, modifier = Modifier.weight(1f))
                            Text(if (entry.encrypted) "[Cripto]" else "[Aberto]", fontSize = 10.sp)
                            IconButton(onClick = { addedPhones.removeAt(index) }, modifier = Modifier.size(22.dp)) {
                                Icon(Icons.Default.Delete, contentDescription = "Apagar", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(14.dp))
                            }
                        }
                    }

                    if (phoneError != null) {
                        Text(phoneError!!, color = MaterialTheme.colorScheme.error, fontSize = 10.sp)
                    }

                    if (showNewNumberInput) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(32.dp)
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                                    .padding(horizontal = 6.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                BasicTextField(
                                    value = newNumberInput,
                                    onValueChange = { newNumberInput = it },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                    textStyle = LocalTextStyle.current.copy(fontSize = 11.sp)
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(24.dp)
                                    .combinedClickable(
                                        onClick = {},
                                        onLongClick = {
                                            if (!newNumberEncrypted && addedPhones.any { it.encrypted }) {
                                                phoneError = "Apenas um número pode ter o cadeado fechado (encriptado) por cliente."
                                            } else {
                                                newNumberEncrypted = !newNumberEncrypted
                                                phoneError = null
                                            }
                                        }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (newNumberEncrypted) Icons.Default.Lock else Icons.Default.LockOpen,
                                    contentDescription = "Cripto",
                                    tint = if (newNumberEncrypted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .size(16.dp)
                                        .then(if (!newNumberEncrypted) Modifier.graphicsLayer(scaleX = -1f) else Modifier)
                                )
                            }
                            IconButton(
                                onClick = {
                                    if (newNumberInput.isNotBlank()) {
                                        val duplicate = viewModel.clients.any { c -> c.phones.any { p -> p.number == newNumberInput } } || addedPhones.any { it.number == newNumberInput }
                                        if (duplicate) {
                                            phoneError = "Este número já pertence a outro cliente."
                                        } else {
                                            addedPhones.add(PhoneEntry(number = newNumberInput, encrypted = newNumberEncrypted))
                                            showNewNumberInput = false
                                            phoneError = null
                                        }
                                    }
                                },
                                modifier = Modifier.size(24.dp)
                            ) {
                                Icon(Icons.Default.Check, contentDescription = "Salvar", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                            }
                        }
                    }

                    // Institutions
                    Text("Instituições:", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    Box(modifier = Modifier.fillMaxWidth().heightIn(max = 90.dp).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp)).padding(4.dp)) {
                        LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            items(viewModel.configuredInstitutions) { inst ->
                                val isSelected = selectedInstitutions[inst] == true
                                Surface(
                                    modifier = Modifier.fillMaxWidth().height(26.dp).clickable { selectedInstitutions[inst] = !isSelected },
                                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
                                ) {
                                    Row(modifier = Modifier.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(inst, fontSize = 11.sp)
                                        Checkbox(checked = isSelected, onCheckedChange = { selectedInstitutions[inst] = it }, modifier = Modifier.scale(0.55f))
                                    }
                                }
                            }
                        }
                    }

                    // Courses
                    Text("Cursos:", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    val chosenInsts = selectedInstitutions.filter { it.value }.keys
                    Box(modifier = Modifier.fillMaxWidth().heightIn(max = 100.dp).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp)).padding(4.dp)) {
                        LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            chosenInsts.forEach { inst ->
                                val coursesForInst = viewModel.institutionCourses[inst] ?: emptyList()
                                coursesForInst.forEach { course ->
                                    val itemKey = "$inst::$course"
                                    val isSelected = selectedCourses[itemKey] == true
                                    item {
                                        Surface(
                                            modifier = Modifier.fillMaxWidth().heightIn(min = 32.dp).clickable { selectedCourses[itemKey] = !isSelected },
                                            color = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text("📚 $course ($inst)", fontSize = 10.sp, modifier = Modifier.weight(1f))
                                                Checkbox(checked = isSelected, onCheckedChange = { selectedCourses[itemKey] = it }, modifier = Modifier.scale(0.55f))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Amount Due
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(34.dp)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (amountDueInputFormatted.isEmpty()) {
                            Text("Valor a Pagar (MT)", fontSize = 12.sp)
                        }
                        BasicTextField(
                            value = amountDueInputFormatted,
                            onValueChange = { amountDueInputFormatted = formatInputDigits(it) },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            textStyle = LocalTextStyle.current.copy(fontSize = 12.sp)
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val chosenInstsList = selectedInstitutions.filter { it.value }.keys.toList()
                        val chosenCoursesList = selectedCourses.filter { it.value }.keys.map { it.split("::").getOrNull(1) ?: it }.distinct()
                        val parsedAmount = parseInputDigits(amountDueInputFormatted)
                        if (name.isBlank()) {
                            errorMessage = "Preencha o nome do cliente."
                        } else if (chosenInstsList.isEmpty()) {
                            errorMessage = "Selecione pelo menos uma instituição."
                        } else if (chosenCoursesList.isEmpty()) {
                            errorMessage = "Selecione pelo menos um curso."
                        } else {
                            val newClient = Client(
                                id = (viewModel.clients.maxOfOrNull { it.id } ?: 0) + 1,
                                name = name,
                                phones = addedPhones.map { Phone(it.number, it.encrypted) },
                                institutions = chosenInstsList,
                                courses = chosenCoursesList,
                                disciplines = autoDisciplines,
                                year = "1º Ano",
                                examDate = LocalDate.now().plusDays(30),
                                amountDue = if (parsedAmount > 0.0) parsedAmount else 5000.0,
                                amountPaid = 0.0,
                                results = "Pendente",
                                playerHasCamera = true,
                                phoneReachable = true,
                                earphoneConnected = false,
                                galleryConsent = true
                            )
                            viewModel.addClient(newClient)
                            showAddDialog = false
                        }
                    }
                ) {
                    Text("Adicionar", maxLines = 1)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) {
                    Text("Cancelar", maxLines = 1)
                }
            }
        )
    }

    // Client In-Use Warning Dialog
    clientInUseWarning?.let { client ->
        AlertDialog(
            onDismissRequest = { clientInUseWarning = null },
            title = { Text("Não é possível apagar", maxLines = 1, fontSize = 14.sp, fontWeight = FontWeight.Bold) },
            text = { Text("O cliente ${client.name} não pode ser apagado pois já efetuou pagamento(s). (Valor já pago: ${formatCurrency(client.totalPaid, viewModel.maskFinancialInfo)})", fontSize = 13.sp) },
            confirmButton = { Button(onClick = { clientInUseWarning = null }) { Text("OK") } }
        )
    }

    // Client Deletion Confirmation Dialog
    clientToDelete?.let { client ->
        AlertDialog(
            onDismissRequest = { clientToDelete = null },
            title = { Text("Confirmar Exclusão", maxLines = 1, fontSize = 14.sp, fontWeight = FontWeight.Bold) },
            text = { Text("Deseja mesmo apagar o cliente ${client.name}?", fontSize = 13.sp) },
            confirmButton = {
                Button(
                    onClick = { viewModel.deleteClient(client.id); clientToDelete = null },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Apagar") }
            },
            dismissButton = { TextButton(onClick = { clientToDelete = null }) { Text("Cancelar") } }
        )
    }

    // Client Payments Management Dialog
    clientPaymentsDialog?.let { initialClient ->
        val currentClient = viewModel.clients.find { it.id == initialClient.id } ?: initialClient

        var paymentAmountFormatted by remember { mutableStateOf("") }
        var paymentCommentInput by remember { mutableStateOf("") }
        var sendSmsReceipt by remember { mutableStateOf(false) } // Default false!
        var routeSimChecked by remember { mutableStateOf(true) } // Default true
        var routeAppDiretoChecked by remember { mutableStateOf(false) }
        var routeEncryptedChecked by remember { mutableStateOf(false) }
        var routeGatewayChecked by remember { mutableStateOf(false) }
        var showNoPhoneError by remember { mutableStateOf(false) }
        var isHistoryExpanded by remember { mutableStateOf(false) } // Expandable history!

        val anyRouteChecked = routeSimChecked || routeAppDiretoChecked || routeEncryptedChecked || routeGatewayChecked
        LaunchedEffect(anyRouteChecked) {
            if (sendSmsReceipt && !anyRouteChecked) {
                sendSmsReceipt = false
                routeSimChecked = true
            }
        }

        if (showNoPhoneError) {
            LaunchedEffect(showNoPhoneError) {
                delay(3000L)
                showNoPhoneError = false
            }
        }

        // Long-click action states inside payments dialog
        var longClickedPaymentId by remember { mutableStateOf<String?>(null) }
        var editingPaymentId by remember { mutableStateOf<String?>(null) }
        var editPaymentAmountFormatted by remember { mutableStateOf("") }

        var confirmEditInstallmentDialog by remember { mutableStateOf<Pair<String, Double>?>(null) }
        var confirmDeleteInstallmentDialog by remember { mutableStateOf<PaymentInstallment?>(null) }

        var longClickedSummaryCard by remember { mutableStateOf(false) }
        var editingAmountDueUnlocked by remember { mutableStateOf(false) }
        var editedAmountDueFormatted by remember { mutableStateOf(formatInputDigits(currentClient.amountDue.toLong().toString())) }
        var confirmEditAmountDueDialog by remember { mutableStateOf<Double?>(null) }

        AlertDialog(
            onDismissRequest = { clientPaymentsDialog = null },
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Gerir Pagamentos - ",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                    Text(
                        text = currentClient.name,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        textDecoration = TextDecoration.Underline,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .clickable { clientToEdit = currentClient }
                            .padding(vertical = 2.dp)
                    )
                }
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState())
                        .imePadding(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Financial summary card (Long click reveals Lápis, Tick, Cruz, Lixo)
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .combinedClickable(
                                onClick = {},
                                onLongClick = { longClickedSummaryCard = !longClickedSummaryCard }
                            ),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Resumo Financeiro:", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                if (longClickedSummaryCard) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        // Pencil / Edit
                                        IconButton(
                                            onClick = { editingAmountDueUnlocked = true },
                                            modifier = Modifier.size(24.dp)
                                        ) {
                                            Icon(Icons.Default.Edit, contentDescription = "Editar", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                                        }
                                        // Tick / Confirm
                                        IconButton(
                                            onClick = {
                                                val parsed = parseInputDigits(editedAmountDueFormatted)
                                                if (parsed > 0.0) confirmEditAmountDueDialog = parsed
                                            },
                                            modifier = Modifier.size(24.dp)
                                        ) {
                                            Icon(Icons.Default.Check, contentDescription = "Aceitar", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                                        }
                                        // Cross / Cancel
                                        IconButton(
                                            onClick = {
                                                editingAmountDueUnlocked = false
                                                editedAmountDueFormatted = formatInputDigits(currentClient.amountDue.toLong().toString())
                                                longClickedSummaryCard = false
                                            },
                                            modifier = Modifier.size(24.dp)
                                        ) {
                                            Icon(Icons.Default.Close, contentDescription = "Cancelar", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(14.dp))
                                        }
                                        // Trash / Reset
                                        IconButton(
                                            onClick = {
                                                confirmEditAmountDueDialog = 0.0
                                            },
                                            modifier = Modifier.size(24.dp)
                                        ) {
                                            Icon(Icons.Default.Delete, contentDescription = "Limpar", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(14.dp))
                                        }
                                    }
                                }
                            }

                            if (editingAmountDueUnlocked) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Total a Pagar: ", fontSize = 12.sp)
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(30.dp)
                                            .border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(6.dp))
                                            .padding(horizontal = 6.dp),
                                        contentAlignment = Alignment.CenterStart
                                    ) {
                                        BasicTextField(
                                            value = editedAmountDueFormatted,
                                            onValueChange = { editedAmountDueFormatted = formatInputDigits(it) },
                                            modifier = Modifier.fillMaxWidth(),
                                            singleLine = true,
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            textStyle = LocalTextStyle.current.copy(fontSize = 12.sp)
                                        )
                                    }
                                }
                            } else {
                                Text("Total a Pagar (Contratado): ${formatCurrency(currentClient.amountDue, viewModel.maskFinancialInfo)}", fontSize = 12.sp)
                            }

                            Text("Total Pago: ${formatCurrency(currentClient.totalPaid, viewModel.maskFinancialInfo)}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            Text("Resto (Dívida): ${formatCurrency(currentClient.outstanding(), viewModel.maskFinancialInfo)}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = if (currentClient.isPaid()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                        }
                    }

                    // Flexible scrollable history (shows first 3, rest scrollable)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { isHistoryExpanded = !isHistoryExpanded },
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Histórico de Prestações Pagas (${currentClient.payments.size}):", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        Icon(
                            imageVector = if (isHistoryExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                            contentDescription = "Expandir/Colapsar",
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    if (isHistoryExpanded) {
                        if (currentClient.payments.isEmpty()) {
                            Text("Nenhuma prestação paga registada.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 110.dp)
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(6.dp))
                                    .padding(4.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    currentClient.payments.forEachIndexed { idx, p ->
                                        val dateStr = sdf.format(Date(p.timestamp))
                                        val isLongClicked = longClickedPaymentId == p.id
                                        val isEditing = editingPaymentId == p.id

                                        Surface(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .combinedClickable(
                                                    onClick = {},
                                                    onLongClick = {
                                                        longClickedPaymentId = if (isLongClicked) null else p.id
                                                    }
                                                ),
                                            color = MaterialTheme.colorScheme.surface,
                                            shape = RoundedCornerShape(4.dp)
                                        ) {
                                            Column(modifier = Modifier.padding(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    if (isEditing) {
                                                        Box(
                                                            modifier = Modifier
                                                                .weight(1f)
                                                                .height(28.dp)
                                                                .border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(4.dp))
                                                                .padding(horizontal = 4.dp),
                                                            contentAlignment = Alignment.CenterStart
                                                        ) {
                                                            BasicTextField(
                                                                value = editPaymentAmountFormatted,
                                                                onValueChange = { editPaymentAmountFormatted = formatInputDigits(it) },
                                                                modifier = Modifier.fillMaxWidth(),
                                                                singleLine = true,
                                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                                textStyle = LocalTextStyle.current.copy(fontSize = 11.sp)
                                                            )
                                                        }
                                                    } else {
                                                        Text("#${idx + 1}: ${formatCurrency(p.amount, viewModel.maskFinancialInfo)}", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                                    }

                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        if (isLongClicked) {
                                                            // 1. Pencil (Edit)
                                                            IconButton(
                                                                onClick = {
                                                                    editingPaymentId = p.id
                                                                    editPaymentAmountFormatted = formatInputDigits(p.amount.toLong().toString())
                                                                },
                                                                modifier = Modifier.size(24.dp)
                                                            ) {
                                                                Icon(Icons.Default.Edit, contentDescription = "Editar", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                                                            }
                                                            // 2. Tick (Confirm edit)
                                                            IconButton(
                                                                onClick = {
                                                                    val parsed = parseInputDigits(editPaymentAmountFormatted)
                                                                    if (parsed > 0.0) {
                                                                        confirmEditInstallmentDialog = Pair(p.id, parsed)
                                                                    }
                                                                },
                                                                modifier = Modifier.size(24.dp)
                                                            ) {
                                                                Icon(Icons.Default.Check, contentDescription = "Aceitar", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                                                            }
                                                            // 3. Cross (Cancel edit)
                                                            IconButton(
                                                                onClick = {
                                                                    editingPaymentId = null
                                                                    longClickedPaymentId = null
                                                                },
                                                                modifier = Modifier.size(24.dp)
                                                            ) {
                                                                Icon(Icons.Default.Close, contentDescription = "Cancelar", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(14.dp))
                                                            }
                                                            // 4. Trash Can (Delete installment)
                                                            IconButton(
                                                                onClick = {
                                                                    confirmDeleteInstallmentDialog = p
                                                                },
                                                                modifier = Modifier.size(24.dp)
                                                            ) {
                                                                Icon(Icons.Default.Delete, contentDescription = "Eliminar", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(14.dp))
                                                            }
                                                        } else {
                                                            Text(dateStr, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                        }
                                                    }
                                                }
                                                if (p.comment.isNotBlank()) {
                                                    Text("Obs: ${p.comment}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Registar Nova Prestação:", fontWeight = FontWeight.Bold, fontSize = 12.sp)

                    // Numeric input field with digit formatting during insertion
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(36.dp)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (paymentAmountFormatted.isEmpty()) {
                            Text("Valor da prestação (MT)", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
                        }
                        BasicTextField(
                            value = paymentAmountFormatted,
                            onValueChange = { paymentAmountFormatted = formatInputDigits(it) },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            textStyle = LocalTextStyle.current.copy(fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
                        )
                    }

                    // Optional Comment Field
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(36.dp)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (paymentCommentInput.isEmpty()) {
                            Text("Comentário / Observação (Opcional)", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
                        }
                        BasicTextField(
                            value = paymentCommentInput,
                            onValueChange = { paymentCommentInput = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            textStyle = LocalTextStyle.current.copy(fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
                        )
                    }

                    val hasPhone = currentClient.phones.isNotEmpty() && currentClient.phones.any { it.number.isNotBlank() }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (!sendSmsReceipt && !hasPhone) {
                                    showNoPhoneError = true
                                } else {
                                    sendSmsReceipt = !sendSmsReceipt
                                }
                            },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = sendSmsReceipt,
                            onCheckedChange = { checked ->
                                if (checked && !hasPhone) {
                                    showNoPhoneError = true
                                    sendSmsReceipt = false
                                } else {
                                    sendSmsReceipt = checked
                                }
                            }
                        )
                        Text("Enviar comprovativo automático por SMS", fontSize = 11.sp)
                    }

                    if (sendSmsReceipt) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 24.dp, top = 2.dp, bottom = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text("Rotas de Envio do Comprovativo (Múltipla escolha):", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                            
                            Row(
                                modifier = Modifier.fillMaxWidth().height(26.dp).clickable { routeSimChecked = !routeSimChecked },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(checked = routeSimChecked, onCheckedChange = { routeSimChecked = it }, modifier = Modifier.scale(0.7f))
                                Spacer(modifier = Modifier.width(2.dp))
                                Text("SIM (não criptografada)", fontSize = 11.sp)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().height(26.dp).clickable { routeAppDiretoChecked = !routeAppDiretoChecked },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(checked = routeAppDiretoChecked, onCheckedChange = { routeAppDiretoChecked = it }, modifier = Modifier.scale(0.7f))
                                Spacer(modifier = Modifier.width(2.dp))
                                Text("App Direto", fontSize = 11.sp)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().height(26.dp).clickable { routeEncryptedChecked = !routeEncryptedChecked },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(checked = routeEncryptedChecked, onCheckedChange = { routeEncryptedChecked = it }, modifier = Modifier.scale(0.7f))
                                Spacer(modifier = Modifier.width(2.dp))
                                Text("Criptografada", fontSize = 11.sp)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth().height(26.dp).clickable { routeGatewayChecked = !routeGatewayChecked },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(checked = routeGatewayChecked, onCheckedChange = { routeGatewayChecked = it }, modifier = Modifier.scale(0.7f))
                                Spacer(modifier = Modifier.width(2.dp))
                                Text("Gateway", fontSize = 11.sp)
                            }
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(20.dp)
                            .padding(horizontal = 4.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (showNoPhoneError) {
                            Text(
                                text = "Cliente sem número associado",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.error,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            },
            confirmButton = {
                val parsedAmount = parseInputDigits(paymentAmountFormatted)
                Button(
                    onClick = {
                        if (parsedAmount > 0.0) {
                            val selectedRoutes = mutableListOf<Route>()
                            if (routeSimChecked) selectedRoutes.add(Route.SIM)
                            if (routeAppDiretoChecked) selectedRoutes.add(Route.APP_DIRETO)
                            if (routeEncryptedChecked) selectedRoutes.add(Route.DIRECT_ENCRYPTED)
                            if (routeGatewayChecked) selectedRoutes.add(Route.TWILIO)

                            viewModel.addClientPayment(currentClient.id, parsedAmount, paymentCommentInput, sendSmsReceipt, selectedRoutes)
                            paymentAmountFormatted = ""
                            paymentCommentInput = ""
                        }
                    },
                    enabled = parseInputDigits(paymentAmountFormatted) > 0.0
                ) {
                    Text("Confirmar Pagamento")
                }
            },
            dismissButton = {
                TextButton(onClick = { clientPaymentsDialog = null }) {
                    Text("Fechar")
                }
            }
        )

        // Confirmation dialogs inside Gerir Pagamentos (Never closes main payments dialog on cancel/confirm!)
        confirmEditInstallmentDialog?.let { (pId, newAmount) ->
            AlertDialog(
                onDismissRequest = { confirmEditInstallmentDialog = null },
                title = { Text("Confirmar Alteração", maxLines = 1, fontSize = 14.sp, fontWeight = FontWeight.Bold) },
                text = { Text("Deseja confirmar a alteração do valor da prestação para ${formatCurrency(newAmount, viewModel.maskFinancialInfo)}?", fontSize = 13.sp) },
                confirmButton = {
                    Button(
                        onClick = {
                            viewModel.updateClientPaymentInstallment(currentClient.id, pId, newAmount)
                            confirmEditInstallmentDialog = null
                            editingPaymentId = null
                            longClickedPaymentId = null
                        }
                    ) {
                        Text("Confirmar")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { confirmEditInstallmentDialog = null }) {
                        Text("Cancelar")
                    }
                }
            )
        }

        confirmDeleteInstallmentDialog?.let { p ->
            AlertDialog(
                onDismissRequest = { confirmDeleteInstallmentDialog = null },
                title = { Text("Confirmar Eliminação", maxLines = 1, fontSize = 14.sp, fontWeight = FontWeight.Bold) },
                text = { Text("Deseja mesmo eliminar esta prestação de ${formatCurrency(p.amount, viewModel.maskFinancialInfo)}?", fontSize = 13.sp) },
                confirmButton = {
                    Button(
                        onClick = {
                            viewModel.deleteClientPaymentInstallment(currentClient.id, p.id)
                            confirmDeleteInstallmentDialog = null
                            editingPaymentId = null
                            longClickedPaymentId = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    ) {
                        Text("Eliminar")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { confirmDeleteInstallmentDialog = null }) {
                        Text("Cancelar")
                    }
                }
            )
        }

        confirmEditAmountDueDialog?.let { newDue ->
            AlertDialog(
                onDismissRequest = { confirmEditAmountDueDialog = null },
                title = { Text("Confirmar Alteração Financeira", maxLines = 1, fontSize = 14.sp, fontWeight = FontWeight.Bold) },
                text = { Text("Deseja alterar o Total a Pagar para ${formatCurrency(newDue, viewModel.maskFinancialInfo)}?", fontSize = 13.sp) },
                confirmButton = {
                    Button(
                        onClick = {
                            val updated = currentClient.copy(amountDue = newDue)
                            viewModel.updateClient(updated)
                            confirmEditAmountDueDialog = null
                            editingAmountDueUnlocked = false
                            longClickedSummaryCard = false
                        }
                    ) {
                        Text("Confirmar")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { confirmEditAmountDueDialog = null }) {
                        Text("Cancelar")
                    }
                }
            )
        }
    }

    // Client Edit Full Details Dialog ("Editar dados do cliente") with Unique Phone enforcement & full row redesign
    clientToEdit?.let { client ->
        var editedName by remember { mutableStateOf(client.name) }
        var editedAmountDueFormatted by remember { mutableStateOf(formatInputDigits(client.amountDue.toLong().toString())) }
        val editInstitutions = remember { mutableStateMapOf<String, Boolean>().apply { client.institutions.forEach { put(it, true) } } }
        val editCourses = remember {
            mutableStateMapOf<String, Boolean>().apply {
                client.institutions.forEach { inst ->
                    val instCourses = viewModel.institutionCourses[inst] ?: emptyList()
                    instCourses.forEach { course ->
                        val courseDiscs = viewModel.getDisciplinesForCourse(inst, course)
                        val shouldSelect = client.courses.contains(course) ||
                            (client.courses.isEmpty() && client.disciplines.any { d -> courseDiscs.contains(d) })
                        if (shouldSelect) {
                            put("$inst::$course", true)
                        }
                    }
                }
            }
        }

        val phoneList = remember { mutableStateListOf<Phone>().apply { addAll(client.phones) } }
        var addPhoneInput by remember { mutableStateOf("") }
        var addPhoneEncrypted by remember { mutableStateOf(false) }
        var addPhoneLongClicked by remember { mutableStateOf(false) }

        var editPhoneError by remember { mutableStateOf<String?>(null) }
        editPhoneError?.let { err ->
            LaunchedEffect(err) {
                delay(3000L)
                editPhoneError = null
            }
        }
        var phoneDeleteConfirmIdx by remember { mutableStateOf<Int?>(null) }

        var longClickedPhoneIdx by remember { mutableStateOf<Int?>(null) }
        var editingPhoneIdx by remember { mutableStateOf<Int?>(null) }
        var editPhoneStringInput by remember { mutableStateOf("") }
        var originalPhoneBeforeEdit by remember { mutableStateOf<Phone?>(null) }

        AlertDialog(
            onDismissRequest = { clientToEdit = null },
            title = { Text("Editar dados do cliente", maxLines = 1, fontSize = 14.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Sticky Name Header
                    Box(
                        modifier = Modifier.fillMaxWidth().height(36.dp).border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        BasicTextField(
                            value = editedName,
                            onValueChange = { editedName = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            textStyle = LocalTextStyle.current.copy(fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))

                    Column(
                        modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp).verticalScroll(rememberScrollState()).imePadding(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text("Números de Telemóvel (${phoneList.size}):", fontWeight = FontWeight.Bold, fontSize = 11.sp)

                        val focusRequester = remember { FocusRequester() }
                        var addPhoneEditable by remember { mutableStateOf(false) }

                        // Full-width Phone Addition Box ABOVE scrollable box
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(36.dp)
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                                .padding(horizontal = 8.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                    if (addPhoneInput.isEmpty() && !addPhoneEditable) {
                                        Text("+258... Adicionar número", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
                                    }
                                    BasicTextField(
                                        value = addPhoneInput,
                                        onValueChange = { if (addPhoneEditable) addPhoneInput = it },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .focusRequester(focusRequester),
                                        readOnly = !addPhoneEditable,
                                        singleLine = true,
                                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                        textStyle = LocalTextStyle.current.copy(fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
                                    )
                                }

                                if (addPhoneLongClicked || addPhoneInput.isNotEmpty()) {
                                    val keyboardController = LocalSoftwareKeyboardController.current
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        // 1. Pencil (Focus)
                                        IconButton(
                                            onClick = {
                                                addPhoneEditable = true
                                                focusRequester.requestFocus()
                                                keyboardController?.show()
                                            },
                                            modifier = Modifier.size(24.dp)
                                        ) {
                                            Icon(Icons.Default.Edit, contentDescription = "Foco", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                                        }
                                        // 2. Padlock (Long click toggle encrypted)
                                        Box(
                                            modifier = Modifier
                                                .size(24.dp)
                                                .combinedClickable(
                                                    onClick = {},
                                                    onLongClick = {
                                                        if (!addPhoneEncrypted && phoneList.any { it.encrypted }) {
                                                            editPhoneError = "Apenas um número pode ter o cadeado fechado (encriptado) por cliente."
                                                        } else {
                                                            addPhoneEncrypted = !addPhoneEncrypted
                                                            editPhoneError = null
                                                        }
                                                    }
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = if (addPhoneEncrypted) Icons.Default.Lock else Icons.Default.LockOpen,
                                                contentDescription = "Cadeado",
                                                tint = if (addPhoneEncrypted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier
                                                    .size(14.dp)
                                                    .then(if (!addPhoneEncrypted) Modifier.graphicsLayer(scaleX = -1f) else Modifier)
                                            )
                                        }
                                        // 3. Tick (Validate & Save)
                                        IconButton(
                                            onClick = {
                                                if (addPhoneInput.isNotBlank()) {
                                                    val duplicate = viewModel.clients.any { c -> c.id != client.id && c.phones.any { p -> p.number == addPhoneInput } } || phoneList.any { it.number == addPhoneInput }
                                                    if (duplicate) {
                                                        editPhoneError = "Este número já pertence a outro cliente."
                                                    } else {
                                                        phoneList.add(Phone(number = addPhoneInput, encrypted = addPhoneEncrypted))
                                                        addPhoneInput = ""
                                                        addPhoneEncrypted = false
                                                        addPhoneLongClicked = false
                                                        addPhoneEditable = false
                                                        editPhoneError = null
                                                    }
                                                }
                                            },
                                            modifier = Modifier.size(24.dp)
                                        ) {
                                            Icon(Icons.Default.Check, contentDescription = "Aceitar", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                                        }
                                        // 4. Cross (Cancel)
                                        IconButton(
                                            onClick = {
                                                addPhoneInput = ""
                                                addPhoneEncrypted = false
                                                addPhoneLongClicked = false
                                                addPhoneEditable = false
                                            },
                                            modifier = Modifier.size(24.dp)
                                        ) {
                                            Icon(Icons.Default.Close, contentDescription = "Cancelar", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(14.dp))
                                        }
                                    }
                                }
                            }

                            // Transparent overlay intercepting clicks/long-clicks when buttons are NOT shown and not in edit mode
                            if (!addPhoneLongClicked && !addPhoneEditable) {
                                Box(
                                    modifier = Modifier
                                        .matchParentSize()
                                        .combinedClickable(
                                            onClick = {
                                                addPhoneLongClicked = true
                                            },
                                            onLongClick = {
                                                addPhoneLongClicked = !addPhoneLongClicked
                                            }
                                        )
                                )
                            }
                        }

                        if (editPhoneError != null) {
                            Text(editPhoneError!!, color = MaterialTheme.colorScheme.error, fontSize = 10.sp)
                        }

                        // Flexible Scrollable Box for saved phone numbers (shows up to 3)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 100.dp)
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(6.dp))
                                .padding(4.dp)
                        ) {
                            if (phoneList.isEmpty()) {
                                Text("Nenhum número adicionado.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } else {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    phoneList.forEachIndexed { idx, p ->
                                        val isLongClicked = longClickedPhoneIdx == idx
                                        val isEditing = editingPhoneIdx == idx

                                        Surface(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .combinedClickable(
                                                    onClick = {},
                                                    onLongClick = {
                                                        longClickedPhoneIdx = if (isLongClicked) null else idx
                                                    }
                                                ),
                                            color = MaterialTheme.colorScheme.surface,
                                            shape = RoundedCornerShape(4.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Row(
                                                    modifier = Modifier.weight(1f),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    // Padlock icon with long-click toggle
                                                    Icon(
                                                        imageVector = if (p.encrypted) Icons.Default.Lock else Icons.Default.LockOpen,
                                                        contentDescription = "Cadeado",
                                                        tint = if (p.encrypted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier
                                                            .size(16.dp)
                                                            .then(if (!p.encrypted) Modifier.graphicsLayer(scaleX = -1f) else Modifier)
                                                            .combinedClickable(
                                                                onClick = {},
                                                                onLongClick = {
                                                                    if (!p.encrypted && phoneList.indices.any { i -> i != idx && phoneList[i].encrypted }) {
                                                                        editPhoneError = "Apenas um número pode ter o cadeado fechado (encriptado) por cliente."
                                                                    } else {
                                                                        phoneList[idx] = p.copy(encrypted = !p.encrypted)
                                                                        editPhoneError = null
                                                                    }
                                                                }
                                                            )
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    if (isEditing) {
                                                        Box(
                                                            modifier = Modifier
                                                                .weight(1f)
                                                                .height(28.dp)
                                                                .border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(4.dp))
                                                                .padding(horizontal = 4.dp),
                                                            contentAlignment = Alignment.CenterStart
                                                        ) {
                                                            BasicTextField(
                                                                value = editPhoneStringInput,
                                                                onValueChange = { editPhoneStringInput = it },
                                                                modifier = Modifier.fillMaxWidth(),
                                                                singleLine = true,
                                                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                                                textStyle = LocalTextStyle.current.copy(fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface)
                                                            )
                                                        }
                                                    } else {
                                                        Text("#${idx + 1}: ${p.number}", fontSize = 11.sp)
                                                    }
                                                }

                                                if (isLongClicked) {
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        // 1. Pencil (Editar número)
                                                        IconButton(
                                                            onClick = {
                                                                editingPhoneIdx = idx
                                                                editPhoneStringInput = p.number
                                                                originalPhoneBeforeEdit = p.copy()
                                                            },
                                                            modifier = Modifier.size(22.dp)
                                                        ) {
                                                            Icon(Icons.Default.Edit, contentDescription = "Editar", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                                                        }
                                                        // 2. Padlock (Cadeado - Long Click Toggle)
                                                        Box(
                                                            modifier = Modifier
                                                                .size(22.dp)
                                                                .combinedClickable(
                                                                    onClick = {},
                                                                    onLongClick = {
                                                                        if (!p.encrypted && phoneList.indices.any { i -> i != idx && phoneList[i].encrypted }) {
                                                                            editPhoneError = "Apenas um número pode ter o cadeado fechado (encriptado) por cliente."
                                                                        } else {
                                                                            if (originalPhoneBeforeEdit == null) originalPhoneBeforeEdit = p.copy()
                                                                            phoneList[idx] = p.copy(encrypted = !p.encrypted)
                                                                            editPhoneError = null
                                                                        }
                                                                    }
                                                                ),
                                                            contentAlignment = Alignment.Center
                                                        ) {
                                                            Icon(
                                                                imageVector = if (p.encrypted) Icons.Default.Lock else Icons.Default.LockOpen,
                                                                contentDescription = "Cadeado",
                                                                tint = if (p.encrypted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                                modifier = Modifier
                                                                    .size(14.dp)
                                                                    .then(if (!p.encrypted) Modifier.graphicsLayer(scaleX = -1f) else Modifier)
                                                            )
                                                        }
                                                        // 3. Tick (Validar e salvar)
                                                        IconButton(
                                                            onClick = {
                                                                val targetNum = if (isEditing) editPhoneStringInput else p.number
                                                                if (targetNum.isNotBlank()) {
                                                                    val exists = viewModel.clients.any { c -> c.id != client.id && c.phones.any { ph -> ph.number == targetNum } }
                                                                    if (exists) {
                                                                        editPhoneError = "Este número já pertence a outro cliente."
                                                                    } else {
                                                                        phoneList[idx] = p.copy(number = targetNum)
                                                                        editingPhoneIdx = null
                                                                        longClickedPhoneIdx = null
                                                                        originalPhoneBeforeEdit = null
                                                                        editPhoneError = null
                                                                    }
                                                                }
                                                            },
                                                            modifier = Modifier.size(22.dp)
                                                        ) {
                                                            Icon(Icons.Default.Check, contentDescription = "Aceitar", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                                                        }
                                                        // 4. Cross (Cancelar e descartar quaisquer alterações)
                                                        IconButton(
                                                            onClick = {
                                                                originalPhoneBeforeEdit?.let { orig ->
                                                                    phoneList[idx] = orig
                                                                }
                                                                editingPhoneIdx = null
                                                                longClickedPhoneIdx = null
                                                                originalPhoneBeforeEdit = null
                                                                editPhoneError = null
                                                            },
                                                            modifier = Modifier.size(22.dp)
                                                        ) {
                                                            Icon(Icons.Default.Close, contentDescription = "Cancelar", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(14.dp))
                                                        }
                                                        // 5. Trash Can (Eliminar com confirmação obrigatória)
                                                        IconButton(
                                                            onClick = {
                                                                phoneDeleteConfirmIdx = idx
                                                            },
                                                            modifier = Modifier.size(22.dp)
                                                        ) {
                                                            Icon(Icons.Default.Delete, contentDescription = "Apagar", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(14.dp))
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Institutions
                        val instCount = editInstitutions.count { it.value }
                        val instLazyListState = rememberLazyListState()
                        LaunchedEffect(client) {
                            val targetIndex = viewModel.configuredInstitutions.indexOfFirst { editInstitutions[it] == true }
                            if (targetIndex >= 0) {
                                instLazyListState.scrollToItem(targetIndex)
                            }
                        }
                        Text("Instituições associadas ($instCount):", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        Box(modifier = Modifier.fillMaxWidth().heightIn(max = 90.dp).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp)).padding(4.dp)) {
                            LazyColumn(state = instLazyListState, modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                items(viewModel.configuredInstitutions) { inst ->
                                    val isChecked = editInstitutions[inst] == true
                                    Surface(modifier = Modifier.fillMaxWidth().height(26.dp).clickable { editInstitutions[inst] = !isChecked }, color = if (isChecked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface) {
                                        Row(modifier = Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text(inst, fontSize = 11.sp)
                                            Checkbox(checked = isChecked, onCheckedChange = { editInstitutions[inst] = it }, modifier = Modifier.scale(0.6f))
                                        }
                                    }
                                }
                            }
                        }

                        // Courses (All courses for active institutions displayed; client's associated courses sorted first with the 1st highlighted)
                        val activeInstCoursesList = remember(editInstitutions.toMap(), editCourses.toMap()) {
                            val activeInsts = editInstitutions.filter { it.value }.keys
                            val list = mutableListOf<Triple<String, String, String>>() // inst, course, key
                            activeInsts.forEach { inst ->
                                val instCourses = viewModel.institutionCourses[inst] ?: emptyList()
                                instCourses.forEach { course ->
                                    val key = "$inst::$course"
                                    list.add(Triple(inst, course, key))
                                }
                            }
                            list.sortedByDescending { (_, _, key) -> editCourses[key] == true }
                        }
                        val courseCount = editCourses.count { it.value }
                        Text("Cursos associados ($courseCount):", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                        Box(modifier = Modifier.fillMaxWidth().heightIn(max = 90.dp).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp)).padding(4.dp)) {
                            if (activeInstCoursesList.isEmpty()) {
                                Text("Selecione instituições para ver os cursos.", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } else {
                                LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    itemsIndexed(activeInstCoursesList) { idx, (inst, course, key) ->
                                        val isChecked = editCourses[key] == true
                                        val isFirstAssociated = idx == 0 && isChecked
                                        Surface(
                                            modifier = Modifier.fillMaxWidth().heightIn(min = 32.dp).clickable { editCourses[key] = !isChecked },
                                            color = if (isFirstAssociated || isChecked) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text("📚 $course ($inst)", fontSize = 10.sp, fontWeight = if (isFirstAssociated) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.weight(1f))
                                                Checkbox(checked = isChecked, onCheckedChange = { editCourses[key] = it }, modifier = Modifier.scale(0.6f))
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val newInsts = editInstitutions.filter { it.value }.keys.toList()
                        val newCoursesKeys = editCourses.filter { it.value }.keys.toList()
                        val newCourses = newCoursesKeys.map { key ->
                            val parts = key.split("::")
                            parts.getOrNull(1) ?: key
                        }.distinct()

                        // Derive disciplines strictly from selected courses!
                        val newDiscs = if (newCourses.isEmpty()) {
                            emptyList()
                        } else {
                            newCoursesKeys.flatMap { key ->
                                val parts = key.split("::")
                                val inst = parts.getOrNull(0) ?: ""
                                val course = parts.getOrNull(1) ?: key
                                viewModel.getDisciplinesForCourse(inst, course)
                            }.distinct()
                        }

                        val parsedAmount = parseInputDigits(editedAmountDueFormatted)

                        val updated = client.copy(
                            name = editedName,
                            phones = phoneList.toList(),
                            institutions = newInsts,
                            courses = newCourses,
                            disciplines = newDiscs,
                            amountDue = if (parsedAmount > 0.0) parsedAmount else client.amountDue
                        )
                        viewModel.updateClient(updated)
                        clientToEdit = null
                    }
                ) { Text("Guardar") }
            },
            dismissButton = { TextButton(onClick = { clientToEdit = null }) { Text("Cancelar") } }
        )

        // Deletion Confirmation Dialog for Phone Numbers
        phoneDeleteConfirmIdx?.let { idx ->
            val phoneToDelete = phoneList.getOrNull(idx)
            AlertDialog(
                onDismissRequest = { phoneDeleteConfirmIdx = null },
                title = { Text("Confirmar Exclusão de Número", fontSize = 14.sp, fontWeight = FontWeight.Bold) },
                text = { Text("Deseja mesmo remover o número ${phoneToDelete?.number ?: ""}?", fontSize = 13.sp) },
                confirmButton = {
                    Button(
                        onClick = {
                            if (idx < phoneList.size) phoneList.removeAt(idx)
                            phoneDeleteConfirmIdx = null
                            editingPhoneIdx = null
                            longClickedPhoneIdx = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    ) {
                        Text("Remover")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { phoneDeleteConfirmIdx = null }) {
                        Text("Cancelar")
                    }
                }
            )
        }
    }
}

@Composable
fun ClientSelfProfileView(
    viewModel: MainViewModel,
    onSpeak: (String) -> Unit = {}
) {
    val myClient = viewModel.clients.firstOrNull()

    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Perfil do Cliente", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = MaterialTheme.colorScheme.primary)
        if (myClient != null) {
            Card(modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Nome: ${myClient.name}", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Text("Números de Telemóvel: ${myClient.phones.joinToString(", ") { it.number }}", fontSize = 13.sp)
                    Text("Instituições: ${myClient.institutions.joinToString(", ")}", fontSize = 13.sp)
                    if (myClient.courses.isNotEmpty()) {
                        Text("Cursos: ${myClient.courses.joinToString(", ")}", fontSize = 13.sp)
                    }
                    Text("Disciplinas: ${myClient.disciplines.joinToString(", ")}", fontSize = 13.sp)
                }
            }
            Text("Mensagens Recebidas do Operador:", fontWeight = FontWeight.Bold, fontSize = 14.sp)
            val myMessages = viewModel.messages.filter { it.clientId == myClient.id }
            LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items(myMessages) { msg ->
                    val routeVal = msg.route
                    val isEncrypted = routeVal == Route.DIRECT_ENCRYPTED
                    val decryptedText = if (isEncrypted) viewModel.decryptMessageText(msg.text) else msg.text
                    val canRead = viewModel.shouldReadMessage(routeVal)

                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("Rota: $routeVal ${if (isEncrypted) "🔐 (Encriptada)" else ""}", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                            Text(decryptedText, fontSize = 13.sp)

                            if (canRead) {
                                Button(
                                    onClick = {
                                        var count = 0
                                        val rep = viewModel.clientReadRepetitions
                                        while (count < rep) {
                                            onSpeak(decryptedText)
                                            count++
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                                ) {
                                    Text("Ouvir Mensagem (${viewModel.clientReadRepetitions}x)", fontSize = 12.sp)
                                }
                            } else if (routeVal == Route.APP_DIRETO && !viewModel.headsetConnected) {
                                Text("🎧 Conecte um auricular para ouvir esta mensagem.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        } else {
            Text("Sem perfil de cliente configurado.", fontSize = 14.sp)
        }
    }
}
