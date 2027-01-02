package com.mattaatta.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Headset
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Payment
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Search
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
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
            headerBg = Color(0xFF1A2842),
            headerText = Color(0xFFE6EDF7),
            containerBorder = Color(0xFF60A5FA),
            containerBg = Color.Transparent,
            courseBg = Color(0xFF212C40),
            courseText = Color(0xFF93C5FD)
        ),
        InstColorTheme(
            headerBg = Color(0xFF13332F),
            headerText = Color(0xFFE6EDF7),
            containerBorder = Color(0xFF2DD4BF),
            containerBg = Color.Transparent,
            courseBg = Color(0xFF1D2C3A),
            courseText = Color(0xFF5EEAD4)
        ),
        InstColorTheme(
            headerBg = Color(0xFF271E42),
            headerText = Color(0xFFE6EDF7),
            containerBorder = Color(0xFFA78BFA),
            containerBg = Color.Transparent,
            courseBg = Color(0xFF24233C),
            courseText = Color(0xFFC4B5FD)
        ),
        InstColorTheme(
            headerBg = Color(0xFF362516),
            headerText = Color(0xFFE6EDF7),
            containerBorder = Color(0xFFF59E0B),
            containerBg = Color.Transparent,
            courseBg = Color(0xFF2B2729),
            courseText = Color(0xFFFCD34D)
        ),
        InstColorTheme(
            headerBg = Color(0xFF14312B),
            headerText = Color(0xFFE6EDF7),
            containerBorder = Color(0xFF34D399),
            containerBg = Color.Transparent,
            courseBg = Color(0xFF1E2D35),
            courseText = Color(0xFF6EE7B7)
        )
    )
    return themes[index % themes.size]
}

private enum class ClientFilter(val label: String) {
    ALL("Todos"),
    NO_PHONE("Sem nº"),
    NO_INSTITUTION("Sem instituição"),
    NO_COURSE("Sem curso"),
    ACTIVE("Ativos"),
    INACTIVE("Inativos"),
    OWING("Em dívida"),
    PAID("Pagos")
}

private data class PinnedHeaderInfo(
    val instIndex: Int,
    val inst: String,
    val course: String,
    val clientCount: Int
)

@Composable
private fun InstitutionHeaderBar(inst: String, theme: InstColorTheme) {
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
                color = theme.headerText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun CourseHeaderBar(course: String, clientCount: Int, theme: InstColorTheme) {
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
                text = "🎓 $course ($clientCount)",
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                color = theme.courseText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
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
    var activeFilter by remember { mutableStateOf(ClientFilter.ALL) }
    LaunchedEffect(viewModel.pendingOpenNoPhoneFilter) {
        if (viewModel.pendingOpenNoPhoneFilter) {
            activeFilter = ClientFilter.NO_PHONE
            viewModel.consumeOpenNoPhoneFilter()
        }
    }
    LaunchedEffect(viewModel.isOperatorMode, viewModel.clients.map { it.id to it.link?.channel }) {
        viewModel.syncOperatorChannelStatusListeners()
    }
    var showAddDialog by remember { mutableStateOf(false) }

    var expandedCardId by remember { mutableStateOf<Int?>(null) }
    var menuCardKey by remember { mutableStateOf<String?>(null) }
    var assignPlayerForClient by remember { mutableStateOf<Client?>(null) }
    var viewAssignedPlayerDialog by remember { mutableStateOf<Pair<Client, com.mattaatta.model.Player>?>(null) }
    var assignPlayerFeedback by remember { mutableStateOf<String?>(null) }

    var clientToDelete by remember { mutableStateOf<Client?>(null) }
    var clientInUseWarning by remember { mutableStateOf<Client?>(null) }
    var clientToEdit by remember { mutableStateOf<Client?>(null) }
    var clientPaymentsDialog by remember { mutableStateOf<Client?>(null) }
    var showPendingProfileRequestsDialog by remember { mutableStateOf(false) }
    var intakeInviteDialogUri by remember { mutableStateOf<String?>(null) }
    var intakeInviteDialogClientName by remember { mutableStateOf("") }
    var profileRequestActionFeedback by remember { mutableStateOf<String?>(null) }
    val clipboardManager = androidx.compose.ui.platform.LocalClipboardManager.current

    LaunchedEffect(viewModel.clients.mapNotNull { it.link?.channel }) {
        viewModel.startOperatorProfileRequestsListeners()
    }

    val filteredClients = viewModel.clients.filter { client ->
        val matchesSearch = client.name.contains(searchQuery, ignoreCase = true) ||
            client.disciplines.any { d -> d.contains(searchQuery, ignoreCase = true) } ||
            client.institutions.any { inst -> inst.contains(searchQuery, ignoreCase = true) }
        val matchesFilter = when (activeFilter) {
            ClientFilter.ALL -> true
            ClientFilter.ACTIVE -> client.active
            ClientFilter.INACTIVE -> !client.active
            ClientFilter.OWING -> !client.isPaid()
            ClientFilter.PAID -> client.isPaid()
            ClientFilter.NO_PHONE -> client.phones.isEmpty()
            ClientFilter.NO_INSTITUTION -> client.institutions.isEmpty()
            ClientFilter.NO_COURSE -> client.hasInstitutionWithoutCourse(viewModel.institutionCourses)
        }
        matchesSearch && matchesFilter
    }.sortedWith(compareBy(java.text.Collator.getInstance(Locale("pt", "PT"))) { it.name })

    val groupedClients = remember(filteredClients, viewModel.institutionCourses) {
        val map = mutableMapOf<String, MutableMap<String, MutableList<Client>>>()
        filteredClients.forEach { client ->
            val insts = if (client.institutions.isNotEmpty()) client.institutions else listOf("Sem Instituição")
            insts.forEach { inst ->
                val coursesForInst = client.coursesForInstitution(inst, viewModel.institutionCourses)
                val groupCourses = if (coursesForInst.isNotEmpty()) coursesForInst else listOf(Client.NO_COURSE_LABEL)
                groupCourses.forEach { course ->
                    val courseMap = map.getOrPut(inst) { mutableMapOf() }
                    val clientList = courseMap.getOrPut(course) { mutableListOf() }
                    if (!clientList.any { it.id == client.id }) {
                        clientList.add(client)
                    }
                }
            }
        }
        val collator = java.text.Collator.getInstance(Locale("pt", "PT"))
        val noInstLabel = "Sem Instituição"
        map.toSortedMap(compareBy<String> { it == noInstLabel }.thenBy(collator) { it }).mapValues { (_, courseMap) ->
            courseMap.toSortedMap(compareBy(collator) { it }).mapValues { (_, list) ->
                list.sortedWith(compareBy(collator) { it.name })
            }
        }
    }

    val sdf = SimpleDateFormat("dd-MM-yyyy HH:mm", Locale.getDefault())

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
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
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, com.mattaatta.ui.theme.MattaattaColors.CardBorder)
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize().padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                            if (searchQuery.isEmpty()) {
                                Text("Pesquisar cliente, disciplina...", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f))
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
                            IconButton(onClick = { searchQuery = "" }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Default.Close, contentDescription = "Limpar", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
            if (viewModel.pendingProfileRequests.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showPendingProfileRequestsDialog = true },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "📩 ${viewModel.pendingProfileRequests.size} pedido(s) de adição de dados pendente(s)",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = "Rever",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
            profileRequestActionFeedback?.let { feedback ->
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = feedback,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            val noPhoneCount = remember(viewModel.clients) { viewModel.clients.count { it.phones.isEmpty() } }
            val noInstCount = remember(viewModel.clients) { viewModel.clients.count { it.institutions.isEmpty() } }
            val noCourseCount = remember(viewModel.clients, viewModel.institutionCourses) {
                viewModel.clients.count { it.hasInstitutionWithoutCourse(viewModel.institutionCourses) }
            }
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = activeFilter == ClientFilter.ALL,
                    onClick = { activeFilter = ClientFilter.ALL },
                    label = { Text(ClientFilter.ALL.label, fontSize = 11.sp, maxLines = 1) }
                )
                listOf(
                    ClientFilter.NO_PHONE to noPhoneCount,
                    ClientFilter.NO_INSTITUTION to noInstCount,
                    ClientFilter.NO_COURSE to noCourseCount
                ).forEach { (filter, count) ->
                    Box(modifier = Modifier.padding(top = 4.dp, end = 6.dp)) {
                        FilterChip(
                            selected = activeFilter == filter,
                            onClick = { activeFilter = filter },
                            label = { Text(filter.label, fontSize = 11.sp, maxLines = 1) }
                        )
                        if (count > 0) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .offset(x = 6.dp, y = (-2).dp)
                                    .height(18.dp)
                                    .widthIn(min = 18.dp)
                                    .background(
                                        color = MaterialTheme.colorScheme.error,
                                        shape = CircleShape
                                    )
                                    .border(
                                        width = 1.dp,
                                        color = MaterialTheme.colorScheme.surface,
                                        shape = CircleShape
                                    )
                                    .padding(horizontal = if (count >= 10) 4.dp else 0.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (count > 99) "99+" else count.toString(),
                                    color = MaterialTheme.colorScheme.onError,
                                    fontSize = 10.sp,
                                    lineHeight = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center,
                                    style = LocalTextStyle.current.copy(
                                        platformStyle = androidx.compose.ui.text.PlatformTextStyle(
                                            includeFontPadding = false
                                        )
                                    ),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
                VerticalDivider(
                    modifier = Modifier.height(22.dp),
                    color = MaterialTheme.colorScheme.outlineVariant
                )
                listOf(
                    ClientFilter.ACTIVE,
                    ClientFilter.INACTIVE,
                    ClientFilter.OWING,
                    ClientFilter.PAID
                ).forEach { filter ->
                    FilterChip(
                        selected = activeFilter == filter,
                        onClick = { activeFilter = filter },
                        label = { Text(filter.label, fontSize = 11.sp, maxLines = 1) }
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))

            val listState = rememberLazyListState()
            val density = LocalDensity.current
            var overlayHeightPx by remember { mutableIntStateOf(0) }

            val headerMetaList = remember(groupedClients) {
                buildList {
                    groupedClients.entries.forEachIndexed { instIndex, (inst, courseMap) ->
                        val coursesList = courseMap.entries.toList()
                        coursesList.forEachIndexed { courseIndex, (course, clientList) ->
                            val meta = PinnedHeaderInfo(
                                instIndex = instIndex,
                                inst = inst,
                                course = course,
                                clientCount = clientList.size
                            )
                            val isVeryFirstGroup = instIndex == 0 && courseIndex == 0
                            if (!isVeryFirstGroup && courseIndex == 0) {
                                add(meta) // inline institution header
                            }
                            if (!isVeryFirstGroup) {
                                add(meta) // inline course header
                            }
                            repeat(clientList.size) {
                                add(meta) // client card
                            }
                        }
                    }
                }
            }

            val activeHeader by remember(headerMetaList) {
                derivedStateOf {
                    if (headerMetaList.isEmpty()) return@derivedStateOf null
                    val visible = listState.layoutInfo.visibleItemsInfo
                    val target = visible.firstOrNull { it.offset + it.size > 0 } ?: visible.firstOrNull()
                    if (target == null) {
                        headerMetaList.first()
                    } else {
                        headerMetaList.getOrNull(target.index) ?: headerMetaList.first()
                    }
                }
            }

            val topOverlayPaddingDp = if (activeHeader != null && overlayHeightPx > 0) {
                with(density) { overlayHeightPx.toDp() }
            } else {
                8.dp
            }

            Box(modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = topOverlayPaddingDp, bottom = 70.dp),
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
                            val coursesList = courseMap.entries.toList()

                            coursesList.forEachIndexed { courseIndex, (course, clientList) ->
                                val isVeryFirstGroup = instIndex == 0 && courseIndex == 0

                                if (!isVeryFirstGroup && courseIndex == 0) {
                                    item(key = "inst_header_$inst") {
                                        InstitutionHeaderBar(inst = inst, theme = theme)
                                    }
                                }

                                if (!isVeryFirstGroup) {
                                    item(key = "course_header_${inst}_$course") {
                                        CourseHeaderBar(course = course, clientCount = clientList.size, theme = theme)
                                    }
                                }

                                // Client Cards with institution border wrapping
                                items(clientList, key = { client -> "${inst}_${course}_${client.id}" }) { client ->
                                val isExpanded = expandedCardId == client.id

                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 12.dp, top = 4.dp, end = 4.dp, bottom = 2.dp)
                                ) {
                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .border(1.dp, theme.containerBorder.copy(alpha = 0.7f), RoundedCornerShape(10.dp)),
                                        color = MaterialTheme.colorScheme.surface,
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                    Card(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                expandedCardId = if (isExpanded) null else client.id
                                            },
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
                                                    if (client.phones.isEmpty() || client.institutions.isEmpty() || client.hasInstitutionWithoutCourse(viewModel.institutionCourses)) {
                                                        Text("⚠️", fontSize = 12.sp)
                                                        Spacer(modifier = Modifier.width(4.dp))
                                                    }

                                                    Text(text = client.name, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    IconButton(
                                                        onClick = { viewModel.navigateTo(Screen.CLIENT_DETAIL, client.id) },
                                                        modifier = Modifier.size(28.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                                                            contentDescription = "Abrir detalhes",
                                                            tint = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                    }
                                                }

                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    val thisMenuKey = "$inst::$course::${client.id}"
                                                    Icon(
                                                        imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                                        contentDescription = "Expandir/Colapsar",
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                    Box {
                                                        IconButton(
                                                            onClick = { menuCardKey = if (menuCardKey == thisMenuKey) null else thisMenuKey },
                                                            modifier = Modifier.size(32.dp)
                                                        ) {
                                                            Icon(Icons.Default.MoreVert, contentDescription = "Ações", modifier = Modifier.size(18.dp))
                                                        }
                                                        DropdownMenu(
                                                            expanded = menuCardKey == thisMenuKey,
                                                            onDismissRequest = { menuCardKey = null }
                                                        ) {
                                                            DropdownMenuItem(
                                                                modifier = Modifier.height(38.dp),
                                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                                                leadingIcon = {
                                                                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                                                                },
                                                                text = { Text("Detalhes e Mensagens", fontSize = 13.sp) },
                                                                onClick = {
                                                                    menuCardKey = null
                                                                    viewModel.navigateTo(Screen.CLIENT_DETAIL, client.id)
                                                                }
                                                            )
                                                            DropdownMenuItem(
                                                                modifier = Modifier.height(38.dp),
                                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                                                leadingIcon = {
                                                                    Icon(Icons.Default.Payment, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                                                                },
                                                                text = { Text("Gerir Pagamentos", fontSize = 13.sp) },
                                                                onClick = {
                                                                    menuCardKey = null
                                                                    clientPaymentsDialog = client
                                                                }
                                                            )
                                                            DropdownMenuItem(
                                                                modifier = Modifier.height(38.dp),
                                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                                                leadingIcon = {
                                                                    Icon(Icons.Default.Edit, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                                                                },
                                                                text = { Text("Editar Dados", fontSize = 13.sp) },
                                                                onClick = {
                                                                    menuCardKey = null
                                                                    clientToEdit = client
                                                                }
                                                            )
                                                            DropdownMenuItem(
                                                                modifier = Modifier.height(38.dp),
                                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                                                leadingIcon = {
                                                                    Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.secondary)
                                                                },
                                                                text = { Text("Atribuir Jogador", fontSize = 13.sp) },
                                                                onClick = {
                                                                    menuCardKey = null
                                                                    assignPlayerFeedback = null
                                                                    assignPlayerForClient = client
                                                                }
                                                            )
                                                            DropdownMenuItem(
                                                                modifier = Modifier.height(38.dp),
                                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                                                leadingIcon = {
                                                                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.secondary)
                                                                },
                                                                text = { Text("Convite de Atualização (24h)", fontSize = 13.sp) },
                                                                onClick = {
                                                                    menuCardKey = null
                                                                    viewModel.generateProfileIntakeInvite(client.id) { ok, result ->
                                                                        if (ok && result != null) {
                                                                            intakeInviteDialogClientName = client.name
                                                                            intakeInviteDialogUri = result
                                                                        } else {
                                                                            profileRequestActionFeedback = result ?: "Erro ao gerar convite."
                                                                        }
                                                                    }
                                                                }
                                                            )
                                                            HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
                                                            DropdownMenuItem(
                                                                modifier = Modifier.height(38.dp),
                                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                                                leadingIcon = {
                                                                    Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.error)
                                                                },
                                                                text = { Text("Apagar Cliente", fontSize = 13.sp, color = MaterialTheme.colorScheme.error) },
                                                                onClick = {
                                                                    menuCardKey = null
                                                                    if (client.totalPaid > 0.0) {
                                                                        clientInUseWarning = client
                                                                    } else {
                                                                        clientToDelete = client
                                                                    }
                                                                }
                                                            )
                                                        }
                                                    }
                                                }
                                            }

                                            val hasPerCourseAmounts = course != Client.NO_COURSE_LABEL && client.courseAmounts.isNotEmpty()
                                            val cardDue = if (hasPerCourseAmounts) client.amountDueForCourse(inst, course) else client.amountDue
                                            val cardPaid = if (hasPerCourseAmounts) client.paidForCourse(inst, course) else client.totalPaid
                                            val cardOutstanding = maxOf(0.0, cardDue - cardPaid)
                                            val cardIsPaid = cardOutstanding <= 0.001

                                            if (!isExpanded) {
                                                val paidRatio = if (cardDue > 0.0) (cardPaid / cardDue).toFloat().coerceIn(0f, 1f) else 0f
                                                val paidPercent = (paidRatio * 100).toInt()
                                                LinearProgressIndicator(
                                                    progress = { paidRatio },
                                                    modifier = Modifier.fillMaxWidth().height(4.dp),
                                                    color = if (cardIsPaid) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                                                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                                                )
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Text(text = "Total: ${formatCurrency(cardDue, viewModel.maskFinancialInfo)}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                    Text(text = "Pago: $paidPercent%", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                                                    Text(
                                                        text = if (cardIsPaid) "Pago" else "Falta: ${formatCurrency(cardOutstanding, viewModel.maskFinancialInfo)}",
                                                        fontSize = 11.sp,
                                                        color = if (cardIsPaid) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }

                                            if (isExpanded) {
                                                if (client.email.isNotBlank()) {
                                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                        Icon(Icons.Default.Email, contentDescription = "E-mail", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                                                        Text(text = client.email, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                    }
                                                }
                                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                    Icon(Icons.Default.AccountBalance, contentDescription = "Instituição", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                                                    Text(text = inst, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                                if (course == Client.NO_COURSE_LABEL) {
                                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                        Icon(Icons.Default.School, contentDescription = "Curso", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(14.dp))
                                                        Text(text = "Sem curso associado", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                                                    }
                                                } else {
                                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                        Icon(Icons.Default.School, contentDescription = "Curso", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                                                        Text(text = course, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                    }
                                                    val displayDisciplines = client.disciplinesForCourse(inst, course, viewModel.institutionCourseDisciplines)
                                                        .ifEmpty { viewModel.getDisciplinesForCourse(inst, course) }
                                                    if (displayDisciplines.isNotEmpty()) {
                                                        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                            Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = "Disciplinas", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp).size(14.dp))
                                                            Text(text = displayDisciplines.joinToString(", "), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                        }
                                                    }
                                                }

                                                Spacer(modifier = Modifier.height(2.dp))
                                                val paidPercent = if (cardDue > 0.0) ((cardPaid / cardDue) * 100).toInt() else 0
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Text(text = "∑: ${formatCurrency(cardDue, viewModel.maskFinancialInfo)}", fontSize = 11.sp)
                                                    Text(text = "Pago: $paidPercent%", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                                                    Text(
                                                        text = "Resto: ${formatCurrency(cardOutstanding, viewModel.maskFinancialInfo)}",
                                                        fontSize = 11.sp,
                                                        color = if (cardIsPaid) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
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
                                                        Icon(Icons.Default.Payment, contentDescription = null, modifier = Modifier.size(14.dp))
                                                        Spacer(modifier = Modifier.width(4.dp))
                                                        Text("Gerir Pagamentos (${client.payments.size})", fontSize = 11.sp)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    }
                                    val assignedPlayer = viewModel.getPlayerById(client.playerId)
                                    val showEarphoneBadge = client.link != null && client.earphoneConnected
                                    if (showEarphoneBadge || assignedPlayer != null) {
                                        Row(
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .offset(x = 4.dp, y = (-4).dp),
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            if (assignedPlayer != null) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(22.dp)
                                                        .background(MaterialTheme.colorScheme.secondary, CircleShape)
                                                        .border(1.dp, MaterialTheme.colorScheme.surface, CircleShape)
                                                        .clickable {
                                                            viewAssignedPlayerDialog = client to assignedPlayer
                                                        },
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Person,
                                                        contentDescription = "Jogador: ${assignedPlayer.name}",
                                                        tint = MaterialTheme.colorScheme.onSecondary,
                                                        modifier = Modifier.size(13.dp)
                                                    )
                                                }
                                            }
                                            if (showEarphoneBadge) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(22.dp)
                                                        .background(Color(0xFF2E7D32), CircleShape)
                                                        .border(1.dp, MaterialTheme.colorScheme.surface, CircleShape),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.Headset,
                                                        contentDescription = "Auricular conectado",
                                                        tint = Color.White,
                                                        modifier = Modifier.size(13.dp)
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

                activeHeader?.let { header ->
                    val activeTheme = getInstTheme(header.instIndex)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .background(MaterialTheme.colorScheme.background)
                            .padding(bottom = 4.dp)
                            .onSizeChanged { overlayHeightPx = it.height }
                    ) {
                        InstitutionHeaderBar(inst = header.inst, theme = activeTheme)
                        CourseHeaderBar(course = header.course, clientCount = header.clientCount, theme = activeTheme)
                    }
                }
            }
        }
    }

    // Add Client Dialog
    if (showAddDialog) {
        var name by remember { mutableStateOf("") }
        var emailInput by remember { mutableStateOf("") }
        var selectedGender by remember { mutableStateOf("") }
        val addedPhones = remember { mutableStateListOf<PhoneEntry>() }
        var showNewNumberInput by remember { mutableStateOf(false) }
        var newNumberInput by remember { mutableStateOf("") }
        var newNumberEncrypted by remember { mutableStateOf(false) }
        var phonesExpanded by remember { mutableStateOf(true) }
        var phoneError by remember { mutableStateOf<String?>(null) }

        val selectedInstitutions = remember { mutableStateMapOf<String, Boolean>() }
        val selectedCourses = remember { mutableStateMapOf<String, Boolean>() }
        var sameValueForAllCourses by remember { mutableStateOf(true) }
        var amountDueInputFormatted by remember { mutableStateOf("0") }
        var amountPaidInputFormatted by remember { mutableStateOf("0") }
        val perCourseDue = remember { mutableStateMapOf<String, String>() }
        val perCoursePaid = remember { mutableStateMapOf<String, String>() }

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
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Género *:", fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        Row(
                            modifier = Modifier.clickable { selectedGender = com.mattaatta.model.GenderValues.FEMALE },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = selectedGender == com.mattaatta.model.GenderValues.FEMALE,
                                onClick = { selectedGender = com.mattaatta.model.GenderValues.FEMALE },
                                modifier = Modifier.size(28.dp)
                            )
                            Text("Feminino", fontSize = 11.sp)
                        }
                        Row(
                            modifier = Modifier.clickable { selectedGender = com.mattaatta.model.GenderValues.MALE },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = selectedGender == com.mattaatta.model.GenderValues.MALE,
                                onClick = { selectedGender = com.mattaatta.model.GenderValues.MALE },
                                modifier = Modifier.size(28.dp)
                            )
                            Text("Masculino", fontSize = 11.sp)
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(34.dp)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (emailInput.isEmpty()) {
                            Text("E-mail (opcional)", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
                        }
                        BasicTextField(
                            value = emailInput,
                            onValueChange = { emailInput = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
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

                    val err = phoneError
                    if (err != null) {
                        Text(err, color = MaterialTheme.colorScheme.error, fontSize = 10.sp)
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
                                            if (!newNumberEncrypted && addedPhones.count { it.encrypted } >= Client.MAX_ENCRYPTED_PHONES) {
                                                phoneError = "No máximo ${Client.MAX_ENCRYPTED_PHONES} números podem ter o cadeado fechado (encriptado) por cliente."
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
                    Box(modifier = Modifier.fillMaxWidth().heightIn(max = 90.dp).border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp)).padding(4.dp)) {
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

                    // Courses (dynamically adjusts height, shows up to 3 courses; scroll for more)
                    Text("Cursos:", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                    val chosenInsts = selectedInstitutions.filter { it.value }.keys
                    val availableCourseEntries = chosenInsts.flatMap { inst ->
                        (viewModel.institutionCourses[inst] ?: emptyList()).map { course -> inst to course }
                    }
                    val chosenCourseKeysList = selectedCourses.filter { it.value }.keys.filter { key ->
                        val inst = key.substringBefore("::", "")
                        chosenInsts.contains(inst)
                    }.distinct()
                    val coursesBoxModifier = if (availableCourseEntries.size <= 3) {
                        Modifier
                            .fillMaxWidth()
                            .wrapContentHeight()
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                            .padding(4.dp)
                    } else {
                        Modifier
                            .fillMaxWidth()
                            .height(90.dp)
                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                            .padding(4.dp)
                    }
                    Box(modifier = coursesBoxModifier) {
                        if (availableCourseEntries.isEmpty()) {
                            Text(
                                text = "Selecione uma instituição para ver os cursos.",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(4.dp)
                            )
                        } else {
                            val courseScrollState = rememberScrollState()
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(if (availableCourseEntries.size > 3) Modifier.verticalScroll(courseScrollState) else Modifier),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                availableCourseEntries.forEach { (inst, course) ->
                                    val itemKey = "$inst::$course"
                                    val isSelected = selectedCourses[itemKey] == true
                                    Surface(
                                        modifier = Modifier.fillMaxWidth().height(26.dp).clickable { selectedCourses[itemKey] = !isSelected },
                                        color = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text("📚 $course ($inst)", fontSize = 10.sp, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Checkbox(checked = isSelected, onCheckedChange = { selectedCourses[itemKey] = it }, modifier = Modifier.scale(0.55f))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Value Mode Switch
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = if (sameValueForAllCourses) {
                                "Mesmo valor para todos os cursos"
                            } else {
                                "Valores diferentes por curso"
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = sameValueForAllCourses,
                            onCheckedChange = { sameValueForAllCourses = it }
                        )
                    }

                    val valuesEnabled = chosenCourseKeysList.isNotEmpty()
                    val valueTextColor = if (valuesEnabled) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                    }
                    val valueBorderColor = if (valuesEnabled) {
                        MaterialTheme.colorScheme.outline
                    } else {
                        MaterialTheme.colorScheme.outlineVariant
                    }
                    if (sameValueForAllCourses) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text("∑", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = valueTextColor)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(34.dp)
                                    .border(1.dp, valueBorderColor, RoundedCornerShape(8.dp))
                                    .padding(horizontal = 8.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                BasicTextField(
                                    value = amountDueInputFormatted,
                                    onValueChange = { if (valuesEnabled) amountDueInputFormatted = formatInputDigits(it).ifEmpty { "0" } },
                                    enabled = valuesEnabled,
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    textStyle = LocalTextStyle.current.copy(
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = valueTextColor
                                    )
                                )
                            }
                            Text("Pago:", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = valueTextColor)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(34.dp)
                                    .border(1.dp, valueBorderColor, RoundedCornerShape(8.dp))
                                    .padding(horizontal = 8.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                BasicTextField(
                                    value = amountPaidInputFormatted,
                                    onValueChange = { if (valuesEnabled) amountPaidInputFormatted = formatInputDigits(it).ifEmpty { "0" } },
                                    enabled = valuesEnabled,
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    textStyle = LocalTextStyle.current.copy(
                                        fontSize = 12.sp,
                                        color = valueTextColor
                                    )
                                )
                            }
                        }
                    } else {
                        if (chosenCourseKeysList.isEmpty()) {
                            Text(
                                text = "Selecione pelo menos um curso para definir os valores.",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            chosenCourseKeysList.forEach { key ->
                                val inst = key.substringBefore("::")
                                val course = key.substringAfter("::")
                                val dueVal = perCourseDue[key] ?: "0"
                                val paidVal = perCoursePaid[key] ?: "0"
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("📚 $course ($inst)", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text("∑", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface)
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(34.dp)
                                                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                                                .padding(horizontal = 8.dp),
                                            contentAlignment = Alignment.CenterStart
                                        ) {
                                            BasicTextField(
                                                value = dueVal,
                                                onValueChange = { perCourseDue[key] = formatInputDigits(it).ifEmpty { "0" } },
                                                modifier = Modifier.fillMaxWidth(),
                                                singleLine = true,
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                                textStyle = LocalTextStyle.current.copy(
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                            )
                                        }
                                        Text("Pago:", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(34.dp)
                                                .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(8.dp))
                                                .padding(horizontal = 8.dp),
                                            contentAlignment = Alignment.CenterStart
                                        ) {
                                            BasicTextField(
                                                value = paidVal,
                                                onValueChange = { perCoursePaid[key] = formatInputDigits(it).ifEmpty { "0" } },
                                                modifier = Modifier.fillMaxWidth(),
                                                singleLine = true,
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                                textStyle = LocalTextStyle.current.copy(
                                                    fontSize = 12.sp,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                            )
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
                        val chosenInstsList = selectedInstitutions.filter { it.value }.keys.toList()
                        val chosenCourseKeys = selectedCourses.filter { it.value }.keys.filter { key ->
                            val inst = key.substringBefore("::", "")
                            chosenInstsList.contains(inst)
                        }.distinct()
                        val chosenCoursesList = chosenCourseKeys.map { it.split("::").getOrNull(1) ?: it }.distinct()
                        val finalDue: Double
                        val initialPayments: List<PaymentInstallment>
                        val finalPaid: Double
                        val finalCourseAmounts: Map<String, Double>
                        if (sameValueForAllCourses) {
                            finalCourseAmounts = emptyMap()
                            finalDue = parseInputDigits(amountDueInputFormatted)
                            val paidAmt = parseInputDigits(amountPaidInputFormatted)
                            finalPaid = paidAmt
                            initialPayments = if (paidAmt > 0.0) {
                                listOf(
                                    PaymentInstallment(
                                        id = java.util.UUID.randomUUID().toString(),
                                        amount = paidAmt,
                                        timestamp = System.currentTimeMillis(),
                                        comment = "Pagamento inicial",
                                        courseKey = null
                                    )
                                )
                            } else emptyList()
                        } else {
                            finalCourseAmounts = chosenCourseKeys.associateWith { parseInputDigits(perCourseDue[it] ?: "0") }
                            finalDue = finalCourseAmounts.values.sum()
                            initialPayments = chosenCourseKeys.mapNotNull { key ->
                                val paidAmt = parseInputDigits(perCoursePaid[key] ?: "0")
                                if (paidAmt > 0.0) {
                                    val courseName = key.substringAfter("::")
                                    PaymentInstallment(
                                        id = java.util.UUID.randomUUID().toString(),
                                        amount = paidAmt,
                                        timestamp = System.currentTimeMillis(),
                                        comment = "Pagamento inicial ($courseName)",
                                        courseKey = key
                                    )
                                } else null
                            }
                            finalPaid = initialPayments.sumOf { it.amount }
                        }
                        if (name.isBlank()) {
                            errorMessage = "Preencha o nome do cliente."
                        } else if (!com.mattaatta.model.GenderValues.isValid(selectedGender)) {
                            errorMessage = "Selecione o género do cliente (Feminino ou Masculino)."
                        } else if (!com.mattaatta.model.isValidOptionalEmail(emailInput)) {
                            errorMessage = "E-mail inválido."
                        } else {
                            val newClient = Client(
                                id = com.mattaatta.model.generateUniqueClientId(viewModel.clients.map { it.id }),
                                name = name,
                                phones = addedPhones.map { Phone(it.number, it.encrypted) },
                                institutions = chosenInstsList,
                                courses = chosenCoursesList,
                                courseKeys = chosenCourseKeys,
                                disciplines = autoDisciplines,
                                year = "1º Ano",
                                examDate = LocalDate.now().plusDays(30),
                                amountDue = finalDue,
                                amountPaid = finalPaid,
                                results = "Pendente",
                                phoneReachable = true,
                                earphoneConnected = false,
                                payments = initialPayments,
                                email = emailInput.trim(),
                                courseAmounts = finalCourseAmounts,
                                gender = selectedGender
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
        var selectedPaymentCourseKey by remember { mutableStateOf<String?>(null) }
        var sendSmsReceipt by remember { mutableStateOf(false) } // Default false!
        var routeSimChecked by remember { mutableStateOf(true) } // Default true
        var routeAppDiretoChecked by remember { mutableStateOf(false) }
        var routeGatewayChecked by remember { mutableStateOf(false) }
        var showNoPhoneError by remember { mutableStateOf(false) }
        var isHistoryExpanded by remember { mutableStateOf(false) } // Expandable history!

        val anyRouteChecked = routeSimChecked || routeAppDiretoChecked || routeGatewayChecked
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

        Dialog(
            onDismissRequest = { clientPaymentsDialog = null },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.95f)
                    .heightIn(max = 680.dp)
                    .imePadding(),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 6.dp
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Fixed Header
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Gerir Pagamentos",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                            Text(
                                text = currentClient.name,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (currentClient.active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                                textDecoration = TextDecoration.Underline,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { clientToEdit = currentClient }
                                    .padding(top = 4.dp, bottom = 2.dp)
                            )
                        }
                        IconButton(onClick = { clientPaymentsDialog = null }) {
                            Icon(Icons.Default.Close, contentDescription = "Fechar")
                        }
                    }
                    HorizontalDivider()

                    // Single smooth scrollable body
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Financial summary card (kept as-is; long click reveals Lápis, Tick, Cruz, Lixo)
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .combinedClickable(
                                    onClick = {},
                                    onLongClick = { longClickedSummaryCard = !longClickedSummaryCard }
                                ),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Resumo Financeiro:", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                    if (longClickedSummaryCard) {
                                        Row(
                                            modifier = Modifier
                                                .weight(1f)
                                                .padding(start = 8.dp),
                                            horizontalArrangement = Arrangement.SpaceEvenly,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            IconButton(
                                                onClick = { editingAmountDueUnlocked = true },
                                                modifier = Modifier.size(32.dp)
                                            ) {
                                                Icon(Icons.Default.Edit, contentDescription = "Editar", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                            }
                                            IconButton(
                                                onClick = {
                                                    val parsed = parseInputDigits(editedAmountDueFormatted)
                                                    if (parsed > 0.0) confirmEditAmountDueDialog = parsed
                                                },
                                                modifier = Modifier.size(32.dp)
                                            ) {
                                                Icon(Icons.Default.Check, contentDescription = "Aceitar", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                            }
                                            IconButton(
                                                onClick = {
                                                    editingAmountDueUnlocked = false
                                                    editedAmountDueFormatted = formatInputDigits(currentClient.amountDue.toLong().toString())
                                                    longClickedSummaryCard = false
                                                },
                                                modifier = Modifier.size(32.dp)
                                            ) {
                                                Icon(Icons.Default.Close, contentDescription = "Cancelar", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                            }
                                            IconButton(
                                                onClick = { confirmEditAmountDueDialog = 0.0 },
                                                modifier = Modifier.size(32.dp)
                                            ) {
                                                Icon(Icons.Default.Delete, contentDescription = "Limpar", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                            }
                                        }
                                    }
                                }

                                if (editingAmountDueUnlocked) {
                                    OutlinedTextField(
                                        value = editedAmountDueFormatted,
                                        onValueChange = { editedAmountDueFormatted = formatInputDigits(it) },
                                        label = { Text("Total a Pagar") },
                                        suffix = { Text("MT") },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }

                                // KPI tiles (mesmo estilo visual do Resumo Financeiro em Relatórios)
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (!editingAmountDueUnlocked) {
                                        Surface(
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(12.dp),
                                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                                            border = androidx.compose.foundation.BorderStroke(
                                                1.dp,
                                                MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f)
                                            )
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                                            ) {
                                                Text(
                                                    text = "Total a Pagar (Contratado)",
                                                    fontSize = 11.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                                Text(
                                                    text = formatCurrency(currentClient.amountDue, viewModel.maskFinancialInfo),
                                                    fontSize = 17.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.secondary,
                                                    style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                                                )
                                            }
                                        }
                                    }

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Surface(
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(12.dp),
                                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                            border = androidx.compose.foundation.BorderStroke(
                                                1.dp,
                                                MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
                                            )
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                            ) {
                                                Text(
                                                    text = "Total Pago",
                                                    fontSize = 11.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Spacer(modifier = Modifier.height(2.dp))
                                                Text(
                                                    text = formatCurrency(currentClient.totalPaid, viewModel.maskFinancialInfo),
                                                    fontSize = 15.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }

                                        val debtColor = if (currentClient.isPaid()) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.error
                                        }
                                        Surface(
                                            modifier = Modifier.weight(1f),
                                            shape = RoundedCornerShape(12.dp),
                                            color = debtColor.copy(alpha = 0.12f),
                                            border = androidx.compose.foundation.BorderStroke(
                                                1.dp,
                                                debtColor.copy(alpha = 0.35f)
                                            )
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                                            ) {
                                                Text(
                                                    text = "Resto (Dívida)",
                                                    fontSize = 11.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Spacer(modifier = Modifier.height(2.dp))
                                                Text(
                                                    text = formatCurrency(currentClient.outstanding(), viewModel.maskFinancialInfo),
                                                    fontSize = 15.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = debtColor,
                                                    style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // History section (collapsible, bounded up to ~4 installments with own scroll)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { isHistoryExpanded = !isHistoryExpanded },
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Histórico de Prestações Pagas (${currentClient.payments.size})", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                if (currentClient.payments.isNotEmpty()) {
                                    Text(
                                        text = "Prima longamente para editar/eliminar",
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            Icon(
                                imageVector = if (isHistoryExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                contentDescription = "Expandir/Colapsar",
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        if (isHistoryExpanded) {
                            if (currentClient.payments.isEmpty()) {
                                Text("Nenhuma prestação paga registada.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } else {
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
                                    border = androidx.compose.foundation.BorderStroke(
                                        1.dp,
                                        MaterialTheme.colorScheme.outlineVariant
                                    )
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(max = 260.dp)
                                            .verticalScroll(rememberScrollState())
                                            .padding(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                    currentClient.payments.forEachIndexed { idx, p ->
                                        val dateStr = sdf.format(Date(p.timestamp))
                                        val isLongClicked = longClickedPaymentId == p.id
                                        val isEditing = editingPaymentId == p.id
                                        val isRefundEntry = p.amount < 0.0

                                        Surface(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                                                .combinedClickable(
                                                    onClick = {},
                                                    onLongClick = {
                                                        longClickedPaymentId = if (isLongClicked) null else p.id
                                                    }
                                                ),
                                            color = MaterialTheme.colorScheme.surface,
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    if (isEditing) {
                                                        OutlinedTextField(
                                                            value = editPaymentAmountFormatted,
                                                            onValueChange = { editPaymentAmountFormatted = formatInputDigits(it) },
                                                            label = { Text("Valor") },
                                                            suffix = { Text("MT") },
                                                            singleLine = true,
                                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                    } else {
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                            modifier = Modifier.weight(1f)
                                                        ) {
                                                            Surface(
                                                                color = if (isRefundEntry) {
                                                                    MaterialTheme.colorScheme.errorContainer
                                                                } else {
                                                                    MaterialTheme.colorScheme.primaryContainer
                                                                },
                                                                shape = RoundedCornerShape(6.dp)
                                                            ) {
                                                                Text(
                                                                    text = if (isRefundEntry) "Devolução" else "Pagamento",
                                                                    fontSize = 10.sp,
                                                                    fontWeight = FontWeight.SemiBold,
                                                                    color = if (isRefundEntry) {
                                                                        MaterialTheme.colorScheme.onErrorContainer
                                                                    } else {
                                                                        MaterialTheme.colorScheme.onPrimaryContainer
                                                                    },
                                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                                )
                                                            }
                                                            Text(
                                                                text = "#${idx + 1}: ${formatCurrency(p.amount, viewModel.maskFinancialInfo)}",
                                                                fontWeight = FontWeight.Bold,
                                                                fontSize = 12.sp,
                                                                color = if (isRefundEntry) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                                                            )
                                                        }
                                                    }

                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        if (isLongClicked) {
                                                            IconButton(
                                                                onClick = {
                                                                    editingPaymentId = p.id
                                                                    editPaymentAmountFormatted = formatInputDigits(p.amount.toLong().toString())
                                                                },
                                                                modifier = Modifier.size(28.dp)
                                                            ) {
                                                                Icon(Icons.Default.Edit, contentDescription = "Editar", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                                            }
                                                            IconButton(
                                                                onClick = {
                                                                    val parsed = parseInputDigits(editPaymentAmountFormatted)
                                                                    if (parsed > 0.0) {
                                                                        confirmEditInstallmentDialog = Pair(p.id, parsed)
                                                                    }
                                                                },
                                                                modifier = Modifier.size(28.dp)
                                                            ) {
                                                                Icon(Icons.Default.Check, contentDescription = "Aceitar", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                                            }
                                                            IconButton(
                                                                onClick = {
                                                                    editingPaymentId = null
                                                                    longClickedPaymentId = null
                                                                },
                                                                modifier = Modifier.size(28.dp)
                                                            ) {
                                                                Icon(Icons.Default.Close, contentDescription = "Cancelar", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                                                            }
                                                            IconButton(
                                                                onClick = { confirmDeleteInstallmentDialog = p },
                                                                modifier = Modifier.size(28.dp)
                                                            ) {
                                                                Icon(Icons.Default.Delete, contentDescription = "Eliminar", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                                                            }
                                                        } else {
                                                            Text(dateStr, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                        }
                                                    }
                                                }
                                                val courseTag = p.courseKey?.let { key ->
                                                    val cName = key.substringAfter("::")
                                                    val iName = key.substringBefore("::")
                                                    "$cName ($iName)"
                                                } ?: if (currentClient.courseKeys.size > 1) "Distribuído igualmente" else null
                                                if (courseTag != null) {
                                                    Text(
                                                        text = "📚 $courseTag",
                                                        fontSize = 10.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        color = MaterialTheme.colorScheme.primary
                                                    )
                                                }
                                                if (p.comment.isNotBlank()) {
                                                    Text("Obs: ${p.comment}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                            }
                                        }
                                    }
                                    }
                                }
                                if (currentClient.payments.size > 4) {
                                    Text(
                                        text = "Deslize para ver mais (${currentClient.payments.size} prestações)",
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(top = 2.dp)
                                    )
                                }
                            }
                        }

                        HorizontalDivider()

                        val isDeactivated = !currentClient.active
                        val canRegisterEntry = !isDeactivated || currentClient.totalPaid > 0.001

                        Text(
                            text = if (isDeactivated) {
                                "Registar Devolução (diminui o Total Pago):"
                            } else {
                                "Registar Nova Prestação:"
                            },
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = if (isDeactivated) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                        )
                        if (isDeactivated && !canRegisterEntry) {
                            Text(
                                text = "Cliente desativado com Total Pago 0,00 MT. Não é necessário registar nenhuma prestação.",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.error
                            )
                        }

                        if (currentClient.courseKeys.size > 1) {
                            var applyDropdownExpanded by remember { mutableStateOf(false) }
                            val selectedLabel = selectedPaymentCourseKey?.let { key ->
                                val cName = key.substringAfter("::")
                                val iName = key.substringBefore("::")
                                "$cName ($iName)"
                            } ?: "Distribuir igualmente"

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "Aplicar a:",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                                Box(modifier = Modifier.weight(1f)) {
                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(36.dp)
                                            .clickable { applyDropdownExpanded = true },
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        border = androidx.compose.foundation.BorderStroke(
                                            1.dp,
                                            MaterialTheme.colorScheme.outline
                                        )
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .padding(horizontal = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = selectedLabel,
                                                fontSize = 11.sp,
                                                maxLines = 1,
                                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Icon(
                                                imageVector = Icons.Default.ArrowDropDown,
                                                contentDescription = "Selecionar destino do pagamento",
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                    DropdownMenu(
                                        expanded = applyDropdownExpanded,
                                        onDismissRequest = { applyDropdownExpanded = false }
                                    ) {
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = "Distribuir igualmente",
                                                    fontSize = 12.sp,
                                                    fontWeight = if (selectedPaymentCourseKey == null) FontWeight.Bold else FontWeight.Normal
                                                )
                                            },
                                            onClick = {
                                                selectedPaymentCourseKey = null
                                                applyDropdownExpanded = false
                                            }
                                        )
                                        currentClient.courseKeys.forEach { key ->
                                            val cName = key.substringAfter("::")
                                            val iName = key.substringBefore("::")
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        text = "$cName ($iName)",
                                                        fontSize = 12.sp,
                                                        fontWeight = if (selectedPaymentCourseKey == key) FontWeight.Bold else FontWeight.Normal
                                                    )
                                                },
                                                onClick = {
                                                    selectedPaymentCourseKey = key
                                                    applyDropdownExpanded = false
                                                }
                                            )
                                        }
                                    }
                                }
                            }

                            // Compact per-course remaining balance mini-summary
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp,
                                    MaterialTheme.colorScheme.outlineVariant
                                )
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    currentClient.courseKeys.forEach { key ->
                                        val iName = key.substringBefore("::")
                                        val cName = key.substringAfter("::")
                                        val rem = currentClient.outstandingForCourse(iName, cName)
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = "$cName ($iName)",
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = if (rem <= 0.001) "Pago" else "Falta: ${formatCurrency(rem, viewModel.maskFinancialInfo)}",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (rem <= 0.001) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        OutlinedTextField(
                            value = paymentAmountFormatted,
                            onValueChange = { if (canRegisterEntry) paymentAmountFormatted = formatInputDigits(it) },
                            enabled = canRegisterEntry,
                            label = { Text(if (isDeactivated) "Valor da devolução" else "Valor da prestação") },
                            suffix = { Text("MT") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth()
                        )

                        OutlinedTextField(
                            value = paymentCommentInput,
                            onValueChange = { if (canRegisterEntry) paymentCommentInput = it },
                            enabled = canRegisterEntry,
                            label = { Text("Comentário / Observação (Opcional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        val hasPhone = currentClient.phones.isNotEmpty() && currentClient.phones.any { it.number.isNotBlank() }
                        val smsPermContext = androidx.compose.ui.platform.LocalContext.current
                        val sendSmsPermLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                            androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
                        ) { granted ->
                            if (!granted) {
                                viewModel.addLog("⚠️ Permissão SEND_SMS negada. Conceda nas Definições do Android para enviar comprovativos via SIM.")
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (!sendSmsReceipt && !hasPhone) {
                                        showNoPhoneError = true
                                    } else {
                                        val next = !sendSmsReceipt
                                        sendSmsReceipt = next
                                        if (next && androidx.core.content.ContextCompat.checkSelfPermission(
                                                smsPermContext,
                                                android.Manifest.permission.SEND_SMS
                                            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
                                        ) {
                                            sendSmsPermLauncher.launch(android.Manifest.permission.SEND_SMS)
                                        }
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
                                        if (checked && androidx.core.content.ContextCompat.checkSelfPermission(
                                                smsPermContext,
                                                android.Manifest.permission.SEND_SMS
                                            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
                                        ) {
                                            sendSmsPermLauncher.launch(android.Manifest.permission.SEND_SMS)
                                        }
                                    }
                                }
                            )
                            Text("Enviar comprovativo", fontSize = 12.sp)
                        }

                        if (sendSmsReceipt) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, top = 2.dp, bottom = 4.dp)
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                FilterChip(
                                    selected = routeSimChecked,
                                    onClick = { routeSimChecked = !routeSimChecked },
                                    label = { Text("SIM", fontSize = 11.sp, maxLines = 1) }
                                )
                                FilterChip(
                                    selected = routeAppDiretoChecked,
                                    onClick = { routeAppDiretoChecked = !routeAppDiretoChecked },
                                    label = { Text("App", fontSize = 11.sp, maxLines = 1) }
                                )
                                FilterChip(
                                    selected = routeGatewayChecked,
                                    onClick = { routeGatewayChecked = !routeGatewayChecked },
                                    label = { Text("Gateway", fontSize = 11.sp, maxLines = 1) }
                                )
                            }
                        }

                        if (showNoPhoneError) {
                            Text(
                                text = "Cliente sem número associado",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.error,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                        }
                    }

                    HorizontalDivider()

                    // Fixed Footer
                    val parsedAmount = parseInputDigits(paymentAmountFormatted)
                    val isDeactivatedFooter = !currentClient.active
                    val canRegisterFooter = !isDeactivatedFooter || currentClient.totalPaid > 0.001
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = { clientPaymentsDialog = null }) {
                            Text("Fechar")
                        }
                        Button(
                            onClick = {
                                if (canRegisterFooter && parsedAmount > 0.0) {
                                    val selectedRoutes = mutableListOf<Route>()
                                    if (routeSimChecked) selectedRoutes.add(Route.SIM)
                                    if (routeAppDiretoChecked) selectedRoutes.add(Route.APP_DIRETO)
                                    if (routeGatewayChecked) selectedRoutes.add(Route.TWILIO)

                                    val targetCourseKey = if (currentClient.courseKeys.size > 1) {
                                        selectedPaymentCourseKey
                                    } else {
                                        currentClient.courseKeys.firstOrNull()
                                    }
                                    viewModel.addClientPayment(
                                        clientId = currentClient.id,
                                        amount = parsedAmount,
                                        comment = paymentCommentInput,
                                        sendSms = sendSmsReceipt,
                                        routes = selectedRoutes,
                                        courseKey = targetCourseKey
                                    )
                                    paymentAmountFormatted = ""
                                    paymentCommentInput = ""
                                    selectedPaymentCourseKey = null
                                }
                            },
                            enabled = canRegisterFooter && parsedAmount > 0.0
                        ) {
                            Text(if (isDeactivatedFooter) "Confirmar Devolução" else "Confirmar Pagamento")
                        }
                    }
                }
            }
        }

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
                        val key = "$inst::$course"
                        val courseDiscs = viewModel.getDisciplinesForCourse(inst, course)
                        val shouldSelect = if (client.courseKeys.isNotEmpty()) {
                            client.courseKeys.contains(key)
                        } else {
                            client.courses.contains(course) ||
                                (client.courses.isEmpty() && client.disciplines.any { d -> courseDiscs.contains(d) })
                        }
                        if (shouldSelect) {
                            put(key, true)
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

        var editedActive by remember(client.id) { mutableStateOf(client.active) }
        var editedEmail by remember(client.id) { mutableStateOf(client.email) }
        var editedGender by remember(client.id) { mutableStateOf(client.gender) }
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
                    Spacer(modifier = Modifier.height(6.dp))
                    Box(
                        modifier = Modifier.fillMaxWidth().height(34.dp).border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (editedEmail.isEmpty()) {
                            Text("E-mail (opcional)", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
                        }
                        BasicTextField(
                            value = editedEmail,
                            onValueChange = { editedEmail = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            textStyle = LocalTextStyle.current.copy(fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { editedActive = !editedActive },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (editedActive) "Cliente Ativo" else "Cliente Desativado (Devolução)",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (editedActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                            )
                            Text(
                                text = if (editedActive) "Incluído em Total a Receber" else "Cada prestação registada diminui o Total Pago",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = editedActive,
                            onCheckedChange = { editedActive = it }
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Género *:", fontSize = 11.sp, fontWeight = FontWeight.Medium)
                        Row(
                            modifier = Modifier.clickable { editedGender = com.mattaatta.model.GenderValues.FEMALE },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = editedGender == com.mattaatta.model.GenderValues.FEMALE,
                                onClick = { editedGender = com.mattaatta.model.GenderValues.FEMALE },
                                modifier = Modifier.size(28.dp)
                            )
                            Text("Feminino", fontSize = 11.sp)
                        }
                        Row(
                            modifier = Modifier.clickable { editedGender = com.mattaatta.model.GenderValues.MALE },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = editedGender == com.mattaatta.model.GenderValues.MALE,
                                onClick = { editedGender = com.mattaatta.model.GenderValues.MALE },
                                modifier = Modifier.size(28.dp)
                            )
                            Text("Masculino", fontSize = 11.sp)
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    val liveEditClient = viewModel.clients.firstOrNull { it.id == client.id } ?: client
                    val editAssignedPlayer = viewModel.getPlayerById(liveEditClient.playerId)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Jogador (Tutor)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            Text(
                                text = editAssignedPlayer?.let {
                                    val phonesText = it.formattedPhones()
                                    if (phonesText.isNotBlank()) "${it.name} ($phonesText)" else it.name
                                } ?: "Nenhum jogador atribuído",
                                fontSize = 10.sp,
                                color = if (editAssignedPlayer != null) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                assignPlayerFeedback = null
                                assignPlayerForClient = liveEditClient
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                            modifier = Modifier.height(30.dp)
                        ) {
                            Text(if (editAssignedPlayer != null) "Alterar" else "Atribuir", fontSize = 11.sp)
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))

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
                                                        if (!addPhoneEncrypted && phoneList.count { it.encrypted } >= Client.MAX_ENCRYPTED_PHONES) {
                                                            editPhoneError = "No máximo ${Client.MAX_ENCRYPTED_PHONES} números podem ter o cadeado fechado (encriptado) por cliente."
                                                        } else {
                                                            addPhoneEncrypted = !addPhoneEncrypted
                                                            editPhoneError = null
                                                        }
                                                    }
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            EncryptionPadlockIcon(
                                                locked = addPhoneEncrypted,
                                                modifier = Modifier.size(18.dp)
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

                        val editErr = editPhoneError
                        if (editErr != null) {
                            Text(editErr, color = MaterialTheme.colorScheme.error, fontSize = 10.sp)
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
                                    phoneList.indices.chunked(2).forEach { rowIndices ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            rowIndices.forEach { idx ->
                                                val p = phoneList[idx]
                                                val isLongClicked = longClickedPhoneIdx == idx
                                                val isEditing = editingPhoneIdx == idx

                                                Surface(
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .combinedClickable(
                                                            onClick = {},
                                                            onLongClick = {
                                                                longClickedPhoneIdx = if (isLongClicked) null else idx
                                                            }
                                                        ),
                                                    color = if (isLongClicked) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f) else MaterialTheme.colorScheme.surface,
                                                    shape = RoundedCornerShape(4.dp)
                                                ) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        EncryptionPadlockIcon(
                                                            locked = p.encrypted,
                                                            modifier = Modifier
                                                                .size(16.dp)
                                                                .combinedClickable(
                                                                    onClick = {},
                                                                    onLongClick = {
                                                                        if (!p.encrypted && phoneList.indices.count { i -> i != idx && phoneList[i].encrypted } >= Client.MAX_ENCRYPTED_PHONES) {
                                                                            editPhoneError = "No máximo ${Client.MAX_ENCRYPTED_PHONES} números podem ter o cadeado fechado (encriptado) por cliente."
                                                                        } else {
                                                                            phoneList[idx] = p.copy(encrypted = !p.encrypted)
                                                                            editPhoneError = null
                                                                        }
                                                                    }
                                                                )
                                                        )
                                                        Spacer(modifier = Modifier.width(4.dp))
                                                        if (isEditing) {
                                                            Box(
                                                                modifier = Modifier
                                                                    .weight(1f)
                                                                    .height(26.dp)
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
                                                            Text(
                                                                text = p.number,
                                                                fontSize = 11.sp,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                            if (rowIndices.size == 1) {
                                                Spacer(modifier = Modifier.weight(1f))
                                            }
                                        }

                                        val activeIdx = rowIndices.firstOrNull { it == longClickedPhoneIdx }
                                        if (activeIdx != null) {
                                            val p = phoneList[activeIdx]
                                            val isEditing = editingPhoneIdx == activeIdx
                                            Surface(
                                                modifier = Modifier.fillMaxWidth(),
                                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                                shape = RoundedCornerShape(4.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Text(
                                                        text = p.number,
                                                        fontSize = 10.sp,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f)
                                                    )
                                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                                        // 1. Pencil (Editar número)
                                                        IconButton(
                                                            onClick = {
                                                                editingPhoneIdx = activeIdx
                                                                editPhoneStringInput = p.number
                                                                originalPhoneBeforeEdit = p.copy()
                                                            },
                                                            modifier = Modifier.size(24.dp)
                                                        ) {
                                                            Icon(Icons.Default.Edit, contentDescription = "Editar", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                                                        }
                                                        // 2. Padlock (Cadeado - Long Click Toggle)
                                                        Box(
                                                            modifier = Modifier
                                                                .size(24.dp)
                                                                .combinedClickable(
                                                                    onClick = {},
                                                                    onLongClick = {
                                                                        if (!p.encrypted && phoneList.indices.count { i -> i != activeIdx && phoneList[i].encrypted } >= Client.MAX_ENCRYPTED_PHONES) {
                                                                            editPhoneError = "No máximo ${Client.MAX_ENCRYPTED_PHONES} números podem ter o cadeado fechado (encriptado) por cliente."
                                                                        } else {
                                                                            if (originalPhoneBeforeEdit == null) originalPhoneBeforeEdit = p.copy()
                                                                            phoneList[activeIdx] = p.copy(encrypted = !p.encrypted)
                                                                            editPhoneError = null
                                                                        }
                                                                    }
                                                                ),
                                                            contentAlignment = Alignment.Center
                                                        ) {
                                                            EncryptionPadlockIcon(
                                                                locked = p.encrypted,
                                                                modifier = Modifier.size(16.dp)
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
                                                                        phoneList[activeIdx] = p.copy(number = targetNum)
                                                                        editingPhoneIdx = null
                                                                        longClickedPhoneIdx = null
                                                                        originalPhoneBeforeEdit = null
                                                                        editPhoneError = null
                                                                    }
                                                                }
                                                            },
                                                            modifier = Modifier.size(24.dp)
                                                        ) {
                                                            Icon(Icons.Default.Check, contentDescription = "Aceitar", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                                                        }
                                                        // 4. Cross (Cancelar e descartar quaisquer alterações)
                                                        IconButton(
                                                            onClick = {
                                                                originalPhoneBeforeEdit?.let { orig ->
                                                                    phoneList[activeIdx] = orig
                                                                }
                                                                editingPhoneIdx = null
                                                                longClickedPhoneIdx = null
                                                                originalPhoneBeforeEdit = null
                                                                editPhoneError = null
                                                            },
                                                            modifier = Modifier.size(24.dp)
                                                        ) {
                                                            Icon(Icons.Default.Close, contentDescription = "Cancelar", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(14.dp))
                                                        }
                                                        // 5. Trash Can (Eliminar com confirmação obrigatória)
                                                        IconButton(
                                                            onClick = {
                                                                phoneDeleteConfirmIdx = activeIdx
                                                            },
                                                            modifier = Modifier.size(24.dp)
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
                                            modifier = Modifier.fillMaxWidth().height(26.dp).clickable { editCourses[key] = !isChecked },
                                            color = if (isFirstAssociated || isChecked) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text(
                                                    "📚 $course ($inst)",
                                                    fontSize = 10.sp,
                                                    fontWeight = if (isFirstAssociated) FontWeight.Bold else FontWeight.Normal,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f)
                                                )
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
                        val newCoursesKeys = editCourses.filter { it.value }.keys.filter { key ->
                            val inst = key.substringBefore("::", "")
                            newInsts.contains(inst)
                        }.distinct()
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

                        val assignedPlayer = viewModel.getPlayerById(client.playerId)
                        val keepPlayerId = if (assignedPlayer != null &&
                            com.mattaatta.model.PlayerAssignmentHelper.isGenderCompatible(editedGender, assignedPlayer.gender)
                        ) {
                            client.playerId
                        } else {
                            null
                        }
                        val updated = client.copy(
                            name = editedName,
                            phones = phoneList.toList(),
                            institutions = newInsts,
                            courses = newCourses,
                            courseKeys = newCoursesKeys,
                            disciplines = newDiscs,
                            amountDue = if (parsedAmount > 0.0) parsedAmount else client.amountDue,
                            active = editedActive,
                            email = if (com.mattaatta.model.isValidOptionalEmail(editedEmail)) editedEmail.trim() else client.email,
                            gender = editedGender,
                            playerId = keepPlayerId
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

    // Operator Dialog: Generated single-use 24h Intake Invite
    viewAssignedPlayerDialog?.let { (client, player) ->
        AlertDialog(
            onDismissRequest = { viewAssignedPlayerDialog = null },
            title = { Text("Jogador Atribuído", fontSize = 15.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Cliente: ${client.name}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    HorizontalDivider()
                    Text(player.name, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.secondary)
                    Text(
                        "Género: ${com.mattaatta.model.GenderValues.label(player.gender)}",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val playerPhonesText = player.formattedPhones()
                    if (playerPhonesText.isNotBlank()) {
                        Text("📞 $playerPhonesText", fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    } else {
                        Text("Sem telefone registado.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewAssignedPlayerDialog = null
                    assignPlayerFeedback = null
                    assignPlayerForClient = client
                }) {
                    Text("Alterar")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewAssignedPlayerDialog = null }) {
                    Text("Fechar")
                }
            }
        )
    }

    assignPlayerForClient?.let { targetClient ->
        AlertDialog(
            onDismissRequest = {
                assignPlayerForClient = null
                assignPlayerFeedback = null
            },
            title = { Text("Atribuir Jogador", fontSize = 15.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Cliente: ${targetClient.name}",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    assignPlayerFeedback?.let { msg ->
                        Text(msg, fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                    }
                    val clientHasValidGender = com.mattaatta.model.GenderValues.isValid(targetClient.gender)
                    val compatiblePlayers = if (clientHasValidGender) {
                        viewModel.players.filter {
                            com.mattaatta.model.PlayerAssignmentHelper.isGenderCompatible(targetClient.gender, it.gender)
                        }
                    } else {
                        emptyList()
                    }
                    if (!clientHasValidGender) {
                        Text(
                            "Defina primeiro o género do cliente (Feminino ou Masculino) em Editar Dados antes de atribuir um jogador.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.error
                        )
                    } else if (compatiblePlayers.isEmpty()) {
                        Text(
                            "Nenhum jogador do género ${com.mattaatta.model.GenderValues.label(targetClient.gender)} disponível. Adicione em Definições → Gestão de Jogadores.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        compatiblePlayers.forEach { player ->
                            val isCurrent = targetClient.playerId == player.id
                            val conflict = if (!isCurrent) viewModel.findPlayerConflict(targetClient, player.id) else null
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = conflict == null) {
                                        viewModel.assignPlayerToClient(targetClient.id, player.id) { ok, msg ->
                                            if (ok) {
                                                assignPlayerForClient = null
                                                assignPlayerFeedback = null
                                            } else {
                                                assignPlayerFeedback = msg
                                            }
                                        }
                                    },
                                colors = CardDefaults.cardColors(
                                    containerColor = when {
                                        isCurrent -> MaterialTheme.colorScheme.secondaryContainer
                                        conflict != null -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)
                                        else -> MaterialTheme.colorScheme.surfaceVariant
                                    }
                                )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(player.name, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                        val playerPhonesLine = player.formattedPhones()
                                        if (playerPhonesLine.isNotBlank()) {
                                            Text("📞 $playerPhonesLine", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        if (conflict != null) {
                                            Text(
                                                "Conflito: já tutela ${conflict.first.name} (${conflict.second})",
                                                fontSize = 10.sp,
                                                color = MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }
                                    if (isCurrent) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = "Atual",
                                            tint = MaterialTheme.colorScheme.secondary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (targetClient.playerId != null) {
                    TextButton(onClick = {
                        viewModel.assignPlayerToClient(targetClient.id, null)
                        assignPlayerForClient = null
                        assignPlayerFeedback = null
                    }) {
                        Text("Remover Jogador", color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    assignPlayerForClient = null
                    assignPlayerFeedback = null
                }) {
                    Text("Fechar")
                }
            }
        )
    }

    intakeInviteDialogUri?.let { uri ->
        AlertDialog(
            onDismissRequest = { intakeInviteDialogUri = null },
            title = { Text("Convite de Atualização (24h)", fontSize = 15.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Envie este código único para $intakeInviteDialogClientName. Expira em 24 horas e só pode ser usado uma vez. Os dados chegam cifrados (E2EE) e ficam sujeitos à sua aprovação.",
                        fontSize = 12.sp
                    )
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(uri, fontSize = 10.sp, modifier = Modifier.padding(8.dp))
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    clipboardManager.setText(androidx.compose.ui.text.AnnotatedString(uri))
                    profileRequestActionFeedback = "Convite copiado para a área de transferência."
                    intakeInviteDialogUri = null
                }) {
                    Text("Copiar Código")
                }
            },
            dismissButton = {
                TextButton(onClick = { intakeInviteDialogUri = null }) {
                    Text("Fechar")
                }
            }
        )
    }

    // Operator Dialog: Review Pending Remote Profile Addition Requests
    if (showPendingProfileRequestsDialog) {
        var rejectTarget by remember { mutableStateOf<com.mattaatta.model.ProfileUpdateRequest?>(null) }
        var rejectReason by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showPendingProfileRequestsDialog = false },
            title = { Text("Pedidos de Adição de Dados (${viewModel.pendingProfileRequests.size})", fontSize = 15.sp, fontWeight = FontWeight.Bold) },
            text = {
                if (viewModel.pendingProfileRequests.isEmpty()) {
                    Text("Nenhum pedido pendente.", fontSize = 12.sp)
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        viewModel.pendingProfileRequests.forEach { req ->
                            val targetClient = viewModel.clients.find { it.id == req.clientId }
                            val payload = req.payload
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = "${targetClient?.name ?: "Cliente #${req.clientId ?: "?"}"} • ${if (req.source == "INTAKE") "Convite único" else "Canal E2EE"}",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                    if (payload != null) {
                                        val modeLabel = when {
                                            payload.allowUpdateExisting && payload.allowAddNew -> "Atualizar, remover e adicionar"
                                            payload.allowUpdateExisting -> "Atualizar/remover existentes"
                                            else -> "Apenas adições"
                                        }
                                        Text(
                                            text = "Modo: $modeLabel",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        val proposedClient = targetClient?.let { com.mattaatta.model.applyProfileChange(it, payload) }
                                        if (targetClient != null && proposedClient != null) {
                                            if (targetClient.email != proposedClient.email) {
                                                Text(
                                                    "E-mail: ${targetClient.email.ifBlank { "(vazio)" }} → ${proposedClient.email.ifBlank { "(removido)" }}",
                                                    fontSize = 12.sp
                                                )
                                            }
                                            if (proposedClient.gender != targetClient.gender && com.mattaatta.model.GenderValues.isValid(proposedClient.gender)) {
                                                Text(
                                                    "Género: ${com.mattaatta.model.GenderValues.label(targetClient.gender)} → ${com.mattaatta.model.GenderValues.label(proposedClient.gender)}",
                                                    fontSize = 12.sp,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                            val oldPhones = targetClient.phones.map { it.number }
                                            val newPhones = proposedClient.phones.map { it.number }
                                            val addedPhones = newPhones.filter { it !in oldPhones }
                                            val removedPhones = oldPhones.filter { it !in newPhones }
                                            if (addedPhones.isNotEmpty()) {
                                                Text("+ Telefones: ${addedPhones.joinToString(", ")}", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                                            }
                                            if (removedPhones.isNotEmpty()) {
                                                Text("− Telefones: ${removedPhones.joinToString(", ")}", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                                            }
                                            val addedInsts = proposedClient.institutions.filter { it !in targetClient.institutions }
                                            val removedInsts = targetClient.institutions.filter { it !in proposedClient.institutions }
                                            if (addedInsts.isNotEmpty()) {
                                                Text("+ Instituições: ${addedInsts.joinToString(", ")}", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                                            }
                                            if (removedInsts.isNotEmpty()) {
                                                Text("− Instituições: ${removedInsts.joinToString(", ")}", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                                            }
                                            val addedCourses = proposedClient.courses.filter { it !in targetClient.courses }
                                            val removedCourses = targetClient.courses.filter { it !in proposedClient.courses }
                                            if (addedCourses.isNotEmpty()) {
                                                Text("+ Cursos: ${addedCourses.joinToString(", ")}", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                                            }
                                            if (removedCourses.isNotEmpty()) {
                                                Text("− Cursos: ${removedCourses.joinToString(", ")}", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                                            }
                                            val addedDiscs = proposedClient.disciplines.filter { it !in targetClient.disciplines }
                                            val removedDiscs = targetClient.disciplines.filter { it !in proposedClient.disciplines }
                                            if (addedDiscs.isNotEmpty()) {
                                                Text("+ Disciplinas: ${addedDiscs.joinToString(", ")}", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                                            }
                                            if (removedDiscs.isNotEmpty()) {
                                                Text("− Disciplinas: ${removedDiscs.joinToString(", ")}", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                                            }
                                        } else {
                                            if (!payload.email.isNullOrBlank()) Text("E-mail: ${payload.email}", fontSize = 12.sp)
                                            if (com.mattaatta.model.GenderValues.isValid(payload.gender)) Text("Género: ${com.mattaatta.model.GenderValues.label(payload.gender)}", fontSize = 12.sp)
                                            if (payload.phones.isNotEmpty()) Text("Telefones: ${payload.phones.joinToString(", ") { it.number }}", fontSize = 12.sp)
                                            if (payload.institutions.isNotEmpty()) Text("Instituições: ${payload.institutions.joinToString(", ")}", fontSize = 12.sp)
                                            if (payload.courses.isNotEmpty()) Text("Cursos: ${payload.courses.joinToString(", ")}", fontSize = 12.sp)
                                            if (payload.disciplines.isNotEmpty()) Text("Disciplinas: ${payload.disciplines.joinToString(", ")}", fontSize = 12.sp)
                                        }
                                    }
                                    Text(
                                        "Valores financeiros e estado administrativo nunca são alterados pelo cliente.",
                                        fontSize = 10.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Button(
                                            onClick = {
                                                viewModel.approveProfileUpdateRequest(req) { _, msg ->
                                                    profileRequestActionFeedback = msg
                                                }
                                            },
                                            modifier = Modifier.weight(1f).height(34.dp),
                                            contentPadding = PaddingValues(0.dp)
                                        ) {
                                            Text("Aprovar", fontSize = 11.sp)
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                rejectTarget = req
                                                rejectReason = ""
                                            },
                                            modifier = Modifier.weight(1f).height(34.dp),
                                            contentPadding = PaddingValues(0.dp),
                                            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                                        ) {
                                            Text("Rejeitar", fontSize = 11.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPendingProfileRequestsDialog = false }) {
                    Text("Fechar")
                }
            },
            dismissButton = {}
        )

        rejectTarget?.let { req ->
            AlertDialog(
                onDismissRequest = { rejectTarget = null },
                title = { Text("Rejeitar Pedido", fontSize = 14.sp, fontWeight = FontWeight.Bold) },
                text = {
                    OutlinedTextField(
                        value = rejectReason,
                        onValueChange = { rejectReason = it },
                        label = { Text("Motivo (opcional)") },
                        singleLine = false,
                        modifier = Modifier.fillMaxWidth()
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            viewModel.rejectProfileUpdateRequest(req, rejectReason) { _, msg ->
                                profileRequestActionFeedback = msg
                            }
                            rejectTarget = null
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    ) {
                        Text("Confirmar Rejeição")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { rejectTarget = null }) {
                        Text("Cancelar")
                    }
                }
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RemoteProfileAdditionDialog(
    viewModel: MainViewModel,
    title: String,
    existingClient: Client? = null,
    allowUpdateExisting: Boolean = false,
    allowAddNew: Boolean = true,
    onDismiss: () -> Unit,
    onSubmit: (com.mattaatta.model.ProfileAdditionPayload, (Boolean, String) -> Unit) -> Unit
) {
    val catalogInsts = viewModel.clientCatalogInstitutions
    val catalogCourses = viewModel.clientCatalogCourses
    val catalogDiscs = viewModel.clientCatalogCourseDisciplines

    val existingInstSet = existingClient?.institutions?.toSet() ?: emptySet()
    val existingCourseKeySet = existingClient?.courseKeys?.toSet() ?: emptySet()
    val existingDiscSet = existingClient?.disciplines?.toSet() ?: emptySet()
    val existingPhoneKeys = existingClient?.phones?.map { it.number.replace(Regex("\\s+"), "") }?.toSet() ?: emptySet()

    var emailInput by remember(existingClient?.id) { mutableStateOf(existingClient?.email ?: "") }
    var selectedGender by remember(existingClient?.id) { mutableStateOf(existingClient?.gender ?: "") }
    var phoneInput by remember { mutableStateOf("") }
    val phonesList = remember(existingClient?.id) {
        mutableStateListOf<Phone>().apply {
            existingClient?.phones?.let { addAll(it) }
        }
    }
    val selectedInsts = remember(existingClient?.id, catalogInsts) {
        mutableStateMapOf<String, Boolean>().apply {
            existingClient?.institutions?.filter { it in catalogInsts }?.forEach { put(it, true) }
        }
    }
    val selectedCourses = remember(existingClient?.id, catalogCourses) {
        mutableStateMapOf<String, Boolean>().apply {
            existingClient?.courseKeys?.forEach { key ->
                val inst = key.substringBefore("::")
                val course = key.substringAfter("::")
                if (catalogCourses[inst]?.contains(course) == true) put(key, true)
            }
        }
    }

    var instDropdownExpanded by remember { mutableStateOf(false) }
    var courseDropdownExpanded by remember { mutableStateOf(false) }
    var submitting by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }

    val chosenInsts = selectedInsts.filter { it.value }.keys.toList()
    val availableCourseKeys = chosenInsts.flatMap { inst ->
        (catalogCourses[inst] ?: emptyList()).map { course -> "$inst::$course" }
    }.distinct()
    val chosenCourseKeys = selectedCourses.filter { it.value && it.key in availableCourseKeys }.keys.toList()
    val availableDiscs = chosenCourseKeys.flatMap { key ->
        catalogDiscs[key] ?: emptyList()
    }.distinct()

    val instOptions = if (allowAddNew) catalogInsts else catalogInsts.filter { it in existingInstSet }
    val courseKeyOptions = if (allowAddNew) availableCourseKeys else availableCourseKeys.filter { it in existingCourseKeySet }

    AlertDialog(
        onDismissRequest = { if (!submitting) onDismiss() },
        title = { Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val modeDesc = when {
                    allowUpdateExisting && allowAddNew -> "Pode alterar, apagar dados existentes e adicionar novos dados."
                    allowUpdateExisting -> "Pode alterar ou apagar apenas dados existentes."
                    else -> "Pode apenas adicionar novos dados (dados existentes ficam bloqueados)."
                }
                Text(
                    "$modeDesc Tudo é enviado cifrado ponta-a-ponta e sujeito à aprovação do operador.",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = emailInput,
                    onValueChange = { emailInput = it },
                    enabled = allowUpdateExisting || (existingClient?.email.isNullOrBlank() && allowAddNew),
                    label = { Text("E-mail (opcional — para confirmações)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                    modifier = Modifier.fillMaxWidth()
                )

                // Género
                val canEditGender = allowUpdateExisting || (existingClient?.gender.isNullOrBlank() && allowAddNew)
                Text("Género:", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        com.mattaatta.model.GenderValues.FEMALE,
                        com.mattaatta.model.GenderValues.MALE
                    ).forEach { gValue ->
                        FilterChip(
                            selected = selectedGender == gValue,
                            onClick = { if (canEditGender) selectedGender = gValue },
                            enabled = canEditGender,
                            label = { Text(com.mattaatta.model.GenderValues.label(gValue), fontSize = 12.sp) }
                        )
                    }
                }

                // Telefones
                Text("Telefone(s):", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                if (allowAddNew) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = phoneInput,
                            onValueChange = { phoneInput = it },
                            label = { Text("Novo número") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = {
                                val clean = phoneInput.trim()
                                val key = clean.replace(Regex("\\s+"), "")
                                if (clean.replace(Regex("[^0-9+]"), "").length >= 6 &&
                                    phonesList.none { it.number.replace(Regex("\\s+"), "") == key }
                                ) {
                                    phonesList.add(Phone(number = clean, encrypted = false))
                                    phoneInput = ""
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp)
                        ) {
                            Text("+")
                        }
                    }
                }
                phonesList.forEachIndexed { idx, p ->
                    val isExistingPhone = p.number.replace(Regex("\\s+"), "") in existingPhoneKeys
                    val canRemove = allowUpdateExisting || !isExistingPhone
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("📱 ${p.number}", fontSize = 12.sp)
                        if (canRemove) {
                            TextButton(onClick = { phonesList.removeAt(idx) }) {
                                Text("Remover", fontSize = 11.sp, color = MaterialTheme.colorScheme.error)
                            }
                        } else {
                            Text("Fixo", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                if (catalogInsts.isEmpty()) {
                    Text(
                        "Catálogo do operador ainda não sincronizado. Aguarde a ligação ou contacte o operador.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.error
                    )
                } else {
                    // 1. Dropdown de Instituições
                    Text("Instituições (operador):", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { instDropdownExpanded = true },
                            enabled = instOptions.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (chosenInsts.isEmpty()) "Selecionar instituição..." else "${chosenInsts.size} selecionada(s)",
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Icon(Icons.Default.KeyboardArrowDown, contentDescription = null)
                            }
                        }
                        DropdownMenu(
                            expanded = instDropdownExpanded,
                            onDismissRequest = { instDropdownExpanded = false }
                        ) {
                            instOptions.forEach { inst ->
                                val isSelected = selectedInsts[inst] == true
                                val isLocked = !allowUpdateExisting && inst in existingInstSet
                                DropdownMenuItem(
                                    text = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Checkbox(checked = isSelected, onCheckedChange = null, enabled = !isLocked)
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(if (isLocked) "$inst (existente)" else inst, fontSize = 12.sp)
                                        }
                                    },
                                    enabled = !isLocked,
                                    onClick = {
                                        if (!isLocked) selectedInsts[inst] = !isSelected
                                    }
                                )
                            }
                        }
                    }
                    if (chosenInsts.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            chosenInsts.forEach { inst ->
                                val isLocked = !allowUpdateExisting && inst in existingInstSet
                                InputChip(
                                    selected = true,
                                    onClick = { if (!isLocked) selectedInsts[inst] = false },
                                    label = { Text(inst, fontSize = 11.sp) },
                                    trailingIcon = if (!isLocked) {
                                        { Icon(Icons.Default.Close, contentDescription = "Remover", modifier = Modifier.size(14.dp)) }
                                    } else null
                                )
                            }
                        }
                    }

                    // 2. Dropdown de Cursos
                    Text("Cursos (operador):", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { courseDropdownExpanded = true },
                            enabled = courseKeyOptions.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = when {
                                        chosenInsts.isEmpty() -> "Escolha primeiro uma instituição"
                                        courseKeyOptions.isEmpty() -> "Sem cursos disponíveis"
                                        chosenCourseKeys.isEmpty() -> "Selecionar curso..."
                                        else -> "${chosenCourseKeys.size} selecionado(s)"
                                    },
                                    fontSize = 12.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Icon(Icons.Default.KeyboardArrowDown, contentDescription = null)
                            }
                        }
                        DropdownMenu(
                            expanded = courseDropdownExpanded,
                            onDismissRequest = { courseDropdownExpanded = false }
                        ) {
                            courseKeyOptions.forEach { key ->
                                val inst = key.substringBefore("::")
                                val course = key.substringAfter("::")
                                val isSelected = selectedCourses[key] == true
                                val isLocked = !allowUpdateExisting && key in existingCourseKeySet
                                DropdownMenuItem(
                                    text = {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Checkbox(checked = isSelected, onCheckedChange = null, enabled = !isLocked)
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("$course ($inst)", fontSize = 12.sp)
                                        }
                                    },
                                    enabled = !isLocked,
                                    onClick = {
                                        if (!isLocked) selectedCourses[key] = !isSelected
                                    }
                                )
                            }
                        }
                    }
                    if (chosenCourseKeys.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            chosenCourseKeys.forEach { key ->
                                val course = key.substringAfter("::")
                                val isLocked = !allowUpdateExisting && key in existingCourseKeySet
                                InputChip(
                                    selected = true,
                                    onClick = { if (!isLocked) selectedCourses[key] = false },
                                    label = { Text(course, fontSize = 11.sp) },
                                    trailingIcon = if (!isLocked) {
                                        { Icon(Icons.Default.Close, contentDescription = "Remover", modifier = Modifier.size(14.dp)) }
                                    } else null
                                )
                            }
                        }
                    }

                    // 3. Disciplinas carregadas automaticamente (lista fixa para confirmação)
                    Text("Disciplinas (carregadas automaticamente):", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    when {
                        chosenCourseKeys.isEmpty() -> {
                            Text(
                                text = "Escolha primeiro um curso para ver as disciplinas associadas.",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        availableDiscs.isEmpty() -> {
                            Text(
                                text = "Sem disciplinas configuradas para o(s) curso(s) selecionado(s).",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        else -> {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                border = androidx.compose.foundation.BorderStroke(
                                    1.dp,
                                    MaterialTheme.colorScheme.outlineVariant
                                )
                            ) {
                                Column(
                                    modifier = Modifier.padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = "Confirme as disciplinas do(s) curso(s) selecionado(s):",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        availableDiscs.forEach { disc ->
                                            SuggestionChip(
                                                onClick = {},
                                                enabled = false,
                                                label = { Text(disc, fontSize = 11.sp) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                feedback?.let { msg ->
                    Text(msg, fontSize = 11.sp, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !submitting,
                onClick = {
                    val chosenCourseNames = chosenCourseKeys.map { it.substringAfter("::") }.distinct()
                    val chosenDiscList = availableDiscs
                    val finalPhones = phonesList.toMutableList()
                    if (allowAddNew) {
                        val typed = phoneInput.trim()
                        val key = typed.replace(Regex("\\s+"), "")
                        if (typed.replace(Regex("[^0-9+]"), "").length >= 6 &&
                            finalPhones.none { it.number.replace(Regex("\\s+"), "") == key }
                        ) {
                            finalPhones.add(Phone(number = typed, encrypted = false))
                        }
                    }
                    val payload = com.mattaatta.model.ProfileAdditionPayload(
                        email = emailInput.trim().takeIf { it.isNotEmpty() },
                        gender = selectedGender.takeIf { com.mattaatta.model.GenderValues.isValid(it) },
                        phones = finalPhones,
                        institutions = chosenInsts,
                        courses = chosenCourseNames,
                        courseKeys = chosenCourseKeys,
                        disciplines = chosenDiscList,
                        allowUpdateExisting = allowUpdateExisting,
                        allowAddNew = allowAddNew
                    )
                    submitting = true
                    feedback = null
                    onSubmit(payload) { ok, msg ->
                        submitting = false
                        if (ok) {
                            onDismiss()
                        } else {
                            feedback = msg
                        }
                    }
                }
            ) {
                Text(if (submitting) "A enviar..." else "Enviar Pedido")
            }
        },
        dismissButton = {
            TextButton(enabled = !submitting, onClick = onDismiss) {
                Text("Cancelar")
            }
        }
    )
}

@Composable
fun ClientSelfProfileView(
    viewModel: MainViewModel,
    onSpeak: (String) -> Unit = {}
) {
    val activeE2eeLink = viewModel.clientLink
    val legacyClient: Client? = if (viewModel.clientLinked && viewModel.selectedClientId != null) {
        viewModel.clients.find { it.id == viewModel.selectedClientId }
    } else null

    val currentClient = viewModel.pairedClientProfile ?: legacyClient
    val isPaired = activeE2eeLink != null || (viewModel.clientLinked && currentClient != null)
    var showPairedAddDialog by remember { mutableStateOf(false) }
    var showConfirmUpdateDialog by remember { mutableStateOf(false) }
    var modeUpdateExisting by remember { mutableStateOf(false) }
    var modeAddNew by remember { mutableStateOf(true) }
    var clientActionFeedback by remember { mutableStateOf<String?>(null) }
    var showIntakeCodeDialog by remember { mutableStateOf(false) }
    var intakeCodeInput by remember { mutableStateOf("") }
    var intakeValidating by remember { mutableStateOf(false) }
    var intakeError by remember { mutableStateOf<String?>(null) }
    var validatedIntakeUri by remember { mutableStateOf<String?>(null) }

    if (!isPaired) {
        Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("⏳ Dispositivo Não Emparelhado", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = MaterialTheme.colorScheme.primary)
                    Text(
                        "Esta aplicação ainda não está emparelhada com um operador.\n\nPor favor, aceda a 'Definições' para ler o QR Code do operador ou introduzir o Código SMS de emparelhamento de 10 dígitos.",
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center
                    )
                    Button(
                        onClick = {
                            intakeError = null
                            showConfirmUpdateDialog = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Atualizar meus dados")
                    }
                    clientActionFeedback?.let { msg ->
                        Text(msg, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
                    }
                }
            }
        }

        if (showIntakeCodeDialog) {
            AlertDialog(
                onDismissRequest = { if (!intakeValidating) showIntakeCodeDialog = false },
                title = { Text("Código de Convite (24h)", fontSize = 15.sp, fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Cole o código recebido do operador (uso único).", fontSize = 12.sp)
                        OutlinedTextField(
                            value = intakeCodeInput,
                            onValueChange = { intakeCodeInput = it },
                            label = { Text("mattaatta://intake?...") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        intakeError?.let { err ->
                            Text(err, fontSize = 11.sp, color = MaterialTheme.colorScheme.error)
                        }
                    }
                },
                confirmButton = {
                    Button(
                        enabled = !intakeValidating && intakeCodeInput.isNotBlank(),
                        onClick = {
                            val code = intakeCodeInput.trim()
                            intakeValidating = true
                            intakeError = null
                            viewModel.fetchIntakeCatalog(code) { ok, err ->
                                intakeValidating = false
                                if (ok) {
                                    validatedIntakeUri = code
                                    showIntakeCodeDialog = false
                                } else {
                                    intakeError = err ?: "Convite inválido."
                                }
                            }
                        }
                    ) {
                        Text(if (intakeValidating) "A validar..." else "Continuar")
                    }
                },
                dismissButton = {
                    TextButton(enabled = !intakeValidating, onClick = { showIntakeCodeDialog = false }) {
                        Text("Cancelar")
                    }
                }
            )
        }

        if (showConfirmUpdateDialog) {
            AlertDialog(
                onDismissRequest = { showConfirmUpdateDialog = false },
                title = { Text("Atualizar meus dados", fontSize = 15.sp, fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Selecione o que pretende fazer:", fontSize = 12.sp)
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { modeUpdateExisting = !modeUpdateExisting },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(checked = modeUpdateExisting, onCheckedChange = { modeUpdateExisting = it })
                            Text("Atualizar dados existentes", fontSize = 13.sp)
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().clickable { modeAddNew = !modeAddNew },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(checked = modeAddNew, onCheckedChange = { modeAddNew = it })
                            Text("Adicionar novos dados", fontSize = 13.sp)
                        }
                    }
                },
                confirmButton = {
                    Button(
                        enabled = modeUpdateExisting || modeAddNew,
                        onClick = {
                            showConfirmUpdateDialog = false
                            showIntakeCodeDialog = true
                        }
                    ) {
                        Text("Continuar")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showConfirmUpdateDialog = false }) {
                        Text("Cancelar")
                    }
                }
            )
        }

        validatedIntakeUri?.let { uri ->
            RemoteProfileAdditionDialog(
                viewModel = viewModel,
                title = "Atualizar meus dados",
                existingClient = currentClient,
                allowUpdateExisting = modeUpdateExisting,
                allowAddNew = modeAddNew,
                onDismiss = { validatedIntakeUri = null },
                onSubmit = { payload, cb ->
                    viewModel.submitIntakeProfileAddition(uri, payload) { ok, msg ->
                        if (ok) clientActionFeedback = msg
                        cb(ok, msg)
                    }
                }
            )
        }
        return
    }

    if (currentClient?.blocked == true) {
        Box(modifier = Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("🚫 Conta de Cliente Bloqueada", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = MaterialTheme.colorScheme.error)
                    Text("A sua conta de cliente foi bloqueada pelo operador ou pelo Super-Operador.", fontSize = 13.sp, textAlign = TextAlign.Center)
                }
            }
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Meu Perfil", fontWeight = FontWeight.Bold, fontSize = 20.sp, color = MaterialTheme.colorScheme.primary)

        if (activeE2eeLink != null) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Vinculado ao Operador (Canal Seguro)", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = MaterialTheme.colorScheme.primary)
                    viewModel.pairedOperatorLabel?.let { op ->
                        Text("Operador: ${com.mattaatta.model.maskOperatorLabel(op)}", fontSize = 12.sp)
                    }
                    Text("Código de Verificação (SAS): ${activeE2eeLink.sas}", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }
        }

        if (currentClient != null) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = currentClient.name,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (currentClient.email.isNotBlank()) {
                        Text("E-mail: ${currentClient.email}", fontSize = 13.sp)
                    }
                    if (currentClient.phones.isNotEmpty()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Phone,
                                contentDescription = "Telemóvel(eis)",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = currentClient.phones.joinToString(", ") { it.number },
                                fontSize = 13.sp
                            )
                        }
                    }
                    if (currentClient.institutions.isNotEmpty()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.AccountBalance,
                                contentDescription = "Instituições",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = currentClient.institutions.joinToString(", "),
                                fontSize = 13.sp
                            )
                        }
                    }
                    if (currentClient.courses.isNotEmpty()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.School,
                                contentDescription = "Cursos",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = currentClient.courses.joinToString(", "),
                                fontSize = 13.sp
                            )
                        }
                    }
                    val displayDisciplines = viewModel.getEffectiveDisciplinesForClient(currentClient)
                    if (displayDisciplines.isNotEmpty()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.MenuBook,
                                contentDescription = "Disciplinas",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = displayDisciplines.joinToString(", "),
                                fontSize = 13.sp
                            )
                        }
                    }
                    val dynamicYear = com.mattaatta.model.computeAcademicYearLabel(
                        viewModel.getClientExamDate(currentClient) ?: currentClient.examDate
                    )
                    Text("Ano: $dynamicYear", fontSize = 13.sp)
                    Text(
                        text = com.mattaatta.model.formatClientExamDateText(currentClient.examDate),
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
            }

            if (!viewModel.hideFinancialInfoInClientApp) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Resumo Financeiro", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = MaterialTheme.colorScheme.primary)
                        Text("Total Contratado: ${formatCurrency(currentClient.amountDue)}", fontSize = 13.sp)
                        Text("Total Pago: ${formatCurrency(currentClient.totalPaid)}", fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
                        Text(
                            text = if (currentClient.isPaid()) "Situação: Pago na totalidade" else "Por Pagar: ${formatCurrency(currentClient.outstanding())}",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (currentClient.isPaid()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary
                        )
                    }
                }
            }
        } else {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("A sincronizar informações do perfil...", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text(
                        "O seu dispositivo foi emparelhado. Os dados do seu perfil aparecerão aqui automaticamente assim que o servidor concluir a sincronização.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (activeE2eeLink != null) {
            viewModel.clientLatestProfileRequest?.let { req ->
                val statusLabel = when (req.status) {
                    "PENDING" -> "⏳ Último pedido: Pendente de aprovação do operador"
                    "APPROVED" -> "✅ Último pedido: Aprovado e aplicado"
                    "REJECTED" -> "⛔ Último pedido: Rejeitado${if (!req.reviewNote.isNullOrBlank()) " (${req.reviewNote})" else ""}"
                    else -> "Estado: ${req.status}"
                }
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                ) {
                    Text(statusLabel, fontSize = 12.sp, modifier = Modifier.padding(12.dp))
                }
            }
            Button(
                onClick = { showConfirmUpdateDialog = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Atualizar meus dados")
            }
            clientActionFeedback?.let { msg ->
                Text(msg, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
            }
        }

        Text(
            text = "As mensagens recebidas pela app encontram-se na aba Mensagens.",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }

    if (showConfirmUpdateDialog) {
        AlertDialog(
            onDismissRequest = { showConfirmUpdateDialog = false },
            title = { Text("Atualizar meus dados", fontSize = 15.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Selecione o que pretende fazer:", fontSize = 12.sp)
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { modeUpdateExisting = !modeUpdateExisting },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = modeUpdateExisting, onCheckedChange = { modeUpdateExisting = it })
                        Text("Atualizar dados existentes", fontSize = 13.sp)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().clickable { modeAddNew = !modeAddNew },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = modeAddNew, onCheckedChange = { modeAddNew = it })
                        Text("Adicionar novos dados", fontSize = 13.sp)
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = modeUpdateExisting || modeAddNew,
                    onClick = {
                        showConfirmUpdateDialog = false
                        showPairedAddDialog = true
                    }
                ) {
                    Text("Continuar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmUpdateDialog = false }) {
                    Text("Cancelar")
                }
            }
        )
    }

    if (showPairedAddDialog) {
        RemoteProfileAdditionDialog(
            viewModel = viewModel,
            title = "Atualizar meus dados",
            existingClient = currentClient,
            allowUpdateExisting = modeUpdateExisting,
            allowAddNew = modeAddNew,
            onDismiss = { showPairedAddDialog = false },
            onSubmit = { payload, cb ->
                viewModel.submitPairedProfileAddition(payload) { ok, msg ->
                    if (ok) clientActionFeedback = msg
                    cb(ok, msg)
                }
            }
        )
    }
}
