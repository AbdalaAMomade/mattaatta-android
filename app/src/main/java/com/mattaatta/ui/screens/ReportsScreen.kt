package com.mattaatta.ui.screens

import android.content.Context
import android.graphics.Color as AndroidColor
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.*
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
import androidx.compose.runtime.*
import androidx.compose.runtime.CompositionLocalProvider
import com.mattaatta.ui.theme.MattaattaColors
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mattaatta.model.Client
import com.mattaatta.viewmodel.MainViewModel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale

private data class DisciplineInstitutionEntry(
    val dateTime: String,
    val institution: String,
    val clients: List<Client>
)

private data class DisciplineReportItem(
    val discipline: String,
    val totalClients: Int,
    val allClients: List<Client>,
    val entries: List<DisciplineInstitutionEntry>,
    val sortTimestamp: Long
)

private fun parseScheduleSortMillis(dateTime: String): Long {
    val patterns = listOf("dd-MM-yyyy HH:mm", "dd/MM/yyyy HH:mm", "yyyy-MM-dd HH:mm", "dd-MM-yyyy")
    for (p in patterns) {
        try {
            val d = SimpleDateFormat(p, Locale.getDefault()).apply { isLenient = false }.parse(dateTime.trim())
            if (d != null) return d.time
        } catch (_: Exception) {}
    }
    return Long.MAX_VALUE
}

private fun buildActiveDisciplineReport(
    activeClients: List<Client>,
    viewModel: MainViewModel
): List<DisciplineReportItem> {
    // discipline -> (dateTime, institution) -> mutable map of clientId to Client
    val grouped = mutableMapOf<String, MutableMap<Pair<String, String>, MutableMap<Int, Client>>>()

    for (client in activeClients) {
        val addedPairs = mutableSetOf<Triple<String, String, String>>() // (inst, course, disc)

        // 1. From explicit courseKeys (preferred, exact mapping)
        for (key in client.courseKeys) {
            val inst = key.substringBefore("::", "").trim()
            val course = key.substringAfter("::", "").trim()
            if (inst.isEmpty() || course.isEmpty()) continue
            val discs = client.disciplinesForCourse(inst, course, viewModel.institutionCourseDisciplines)
                .ifEmpty { viewModel.getDisciplinesForCourse(inst, course) }
            for (disc in discs) {
                if (disc.isNotBlank()) addedPairs.add(Triple(inst, course, disc))
            }
        }

        // 2. Fallback from institutions/courses if courseKeys wasn't populated
        if (addedPairs.isEmpty()) {
            val insts = if (client.institutions.isNotEmpty()) client.institutions else listOf("Sem Instituição")
            for (inst in insts) {
                val coursesForInst = client.coursesForInstitution(inst, viewModel.institutionCourses)
                if (coursesForInst.isNotEmpty()) {
                    for (course in coursesForInst) {
                        val discs = client.disciplinesForCourse(inst, course, viewModel.institutionCourseDisciplines)
                            .ifEmpty { viewModel.getDisciplinesForCourse(inst, course) }
                        for (disc in discs) {
                            if (disc.isNotBlank()) addedPairs.add(Triple(inst, course, disc))
                        }
                    }
                } else {
                    for (disc in client.disciplines) {
                        if (disc.isNotBlank()) addedPairs.add(Triple(inst, "", disc))
                    }
                }
            }
        }

        for ((inst, course, disc) in addedPairs) {
            val schedule = if (course.isNotBlank()) {
                viewModel.getSchedule(inst, course, disc)
            } else {
                viewModel.disciplineSchedules[disc] ?: "—"
            }
            val entryMap = grouped.getOrPut(disc) { mutableMapOf() }
            val clientMap = entryMap.getOrPut(schedule to inst) { mutableMapOf() }
            clientMap[client.id] = client
        }
    }

    return grouped.entries.map { (disc, scheduleInstMap) ->
        val entries = scheduleInstMap.entries.map { (pair, cMap) ->
            val sortedClients = cMap.values.sortedBy { it.name.lowercase(Locale.getDefault()) }
            DisciplineInstitutionEntry(
                dateTime = pair.first,
                institution = pair.second,
                clients = sortedClients
            )
        }.sortedWith(compareBy({ parseScheduleSortMillis(it.dateTime) }, { it.institution.lowercase(Locale.getDefault()) }))

        val distinctClients = entries.flatMap { it.clients }.distinctBy { it.id }
            .sortedBy { it.name.lowercase(Locale.getDefault()) }
        val earliestTs = entries.minOfOrNull { parseScheduleSortMillis(it.dateTime) } ?: Long.MAX_VALUE

        DisciplineReportItem(
            discipline = disc,
            totalClients = distinctClients.size,
            allClients = distinctClients,
            entries = entries,
            sortTimestamp = earliestTs
        )
    }.sortedWith(compareBy({ it.sortTimestamp }, { it.discipline.lowercase(Locale.getDefault()) }))
}

private fun filterDisciplinesReport(
    report: List<DisciplineReportItem>,
    selectedPairs: Set<Pair<String, String>>
): List<DisciplineReportItem> {
    if (selectedPairs.isEmpty()) return emptyList()
    return report.mapNotNull { item ->
        val filteredEntries = item.entries.filter { entry ->
            (entry.institution to item.discipline) in selectedPairs
        }
        if (filteredEntries.isEmpty()) {
            null
        } else {
            val distinctClients = filteredEntries
                .flatMap { it.clients }
                .distinctBy { it.id }
                .sortedBy { it.name.lowercase(Locale.getDefault()) }
            val earliestTs = filteredEntries.minOfOrNull { parseScheduleSortMillis(it.dateTime) } ?: Long.MAX_VALUE
            item.copy(
                totalClients = distinctClients.size,
                allClients = distinctClients,
                entries = filteredEntries,
                sortTimestamp = earliestTs
            )
        }
    }.sortedWith(compareBy({ it.sortTimestamp }, { it.discipline.lowercase(Locale.getDefault()) }))
}

private fun writeDisciplinesReportPdf(
    context: Context,
    uri: Uri,
    report: List<DisciplineReportItem>,
    includeClientNames: Boolean
): Boolean {
    val pdf = PdfDocument()
    return try {
        val pageWidth = 595 // A4
        val pageHeight = 842
        val margin = 40f
        val maxY = pageHeight - 48f

        val titlePaint = Paint().apply {
            color = AndroidColor.BLACK
            textSize = 16f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subtitlePaint = Paint().apply {
            color = AndroidColor.DKGRAY
            textSize = 10f
        }
        val discPaint = Paint().apply {
            color = AndroidColor.BLACK
            textSize = 12f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val entryPaint = Paint().apply {
            color = AndroidColor.DKGRAY
            textSize = 10.5f
        }
        val clientPaint = Paint().apply {
            color = AndroidColor.rgb(70, 70, 70)
            textSize = 9.5f
        }
        val linePaint = Paint().apply {
            color = AndroidColor.LTGRAY
            strokeWidth = 0.8f
        }

        var pageNum = 1
        var page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
        var canvas = page.canvas
        var y = margin + 12f

        fun newPageIfNeeded(neededHeight: Float) {
            if (y + neededHeight > maxY) {
                pdf.finishPage(page)
                pageNum++
                page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create())
                canvas = page.canvas
                y = margin + 10f
            }
        }

        val generatedAt = SimpleDateFormat("dd-MM-yyyy HH:mm", Locale.getDefault()).format(Date())
        canvas.drawText("Relatório de Disciplinas (Clientes Ativos)", margin, y, titlePaint)
        y += 16f
        val namesNote = if (includeClientNames) "Com nomes de clientes" else "Apenas resumo e contagens"
        canvas.drawText("Gerado em $generatedAt • ${report.size} disciplina(s) • $namesNote", margin, y, subtitlePaint)
        y += 10f
        canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
        y += 18f

        if (report.isEmpty()) {
            canvas.drawText("Nenhuma disciplina encontrada para clientes ativos.", margin, y, entryPaint)
        } else {
            for (item in report) {
                newPageIfNeeded(38f)
                canvas.drawText("${item.discipline} (${item.totalClients})", margin, y, discPaint)
                y += 15f
                val showEntryCount = item.entries.size > 1
                for (entry in item.entries) {
                    newPageIfNeeded(18f)
                    val entryLine = if (showEntryCount) {
                        "• ${entry.dateTime}  |  ${entry.institution} (${entry.clients.size})"
                    } else {
                        "• ${entry.dateTime}  |  ${entry.institution}"
                    }
                    canvas.drawText(entryLine, margin + 12f, y, entryPaint)
                    y += 14f
                    if (includeClientNames) {
                        for (c in entry.clients) {
                            newPageIfNeeded(14f)
                            canvas.drawText("   - ${c.name} (${entry.institution})", margin + 22f, y, clientPaint)
                            y += 12f
                        }
                    }
                }
                y += 6f
                canvas.drawLine(margin, y, pageWidth - margin, y, linePaint)
                y += 14f
            }
        }

        pdf.finishPage(page)
        context.contentResolver.openOutputStream(uri)?.use { out ->
            pdf.writeTo(out)
        } ?: return false
        true
    } catch (_: Exception) {
        false
    } finally {
        pdf.close()
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ReportsScreen(
    viewModel: MainViewModel
) {
    val pagerState = rememberPagerState(pageCount = { 3 })
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current

    val clients = viewModel.clients
    val messages = viewModel.messages

    val activeClients = clients.filter { it.active }
    val inactiveClients = clients.filter { !it.active }
    var selectedYearBreakdownMetric by remember { mutableStateOf<String?>(null) }

    val disciplinesReport = remember(
        activeClients,
        viewModel.institutionCourses,
        viewModel.institutionCourseDisciplines,
        viewModel.disciplineSchedules
    ) {
        buildActiveDisciplineReport(activeClients, viewModel)
    }
    val instDisciplineGroups = remember(disciplinesReport) {
        val map = sortedMapOf<String, MutableSet<String>>(String.CASE_INSENSITIVE_ORDER)
        for (item in disciplinesReport) {
            for (entry in item.entries) {
                map.getOrPut(entry.institution) { sortedSetOf(String.CASE_INSENSITIVE_ORDER) }.add(item.discipline)
            }
        }
        map.entries.map { it.key to it.value.toList() }
    }
    val allExportPairs = remember(instDisciplineGroups) {
        buildSet {
            for ((inst, discs) in instDisciplineGroups) {
                for (disc in discs) add(inst to disc)
            }
        }
    }
    var selectedExportPairs by remember { mutableStateOf<Set<Pair<String, String>>>(emptySet()) }
    var pendingPdfReport by remember { mutableStateOf<List<DisciplineReportItem>>(emptyList()) }
    var includeClientNamesInPdf by remember { mutableStateOf(false) }
    var showPdfOptionsDialog by remember { mutableStateOf(false) }
    var pdfExportFeedback by remember { mutableStateOf<String?>(null) }
    var disciplineClientsDialogTitle by remember { mutableStateOf<String?>(null) }
    var disciplineClientsDialogList by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }

    val pdfExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri != null) {
            val reportToWrite = if (pendingPdfReport.isNotEmpty()) pendingPdfReport else disciplinesReport
            val ok = writeDisciplinesReportPdf(context, uri, reportToWrite, includeClientNamesInPdf)
            pdfExportFeedback = if (ok) "PDF exportado com sucesso." else "Erro ao exportar PDF."
        }
    }

    val dueByYear = activeClients.groupBy { it.examDate.year }.toSortedMap(compareByDescending { it })
    val paidByYear = clients.groupBy { it.examDate.year }.toSortedMap(compareByDescending { it })
    val outstandingByYear = activeClients.groupBy { it.examDate.year }.toSortedMap(compareByDescending { it })

    val defaultDueYear = com.mattaatta.model.FinancialYearHelper.closestEpochYear(activeClients)
    val defaultPaidYear = com.mattaatta.model.FinancialYearHelper.closestEpochYear(clients)

    val effectiveDueYears = com.mattaatta.model.FinancialYearHelper.effectiveSelectedYears(
        viewModel.selectedReportYearsDue, dueByYear.keys, defaultDueYear
    )
    val effectivePaidYears = com.mattaatta.model.FinancialYearHelper.effectiveSelectedYears(
        viewModel.selectedReportYearsPaid, paidByYear.keys, defaultPaidYear
    )
    val effectiveOutstandingYears = com.mattaatta.model.FinancialYearHelper.effectiveSelectedYears(
        viewModel.selectedReportYearsOutstanding, outstandingByYear.keys, defaultDueYear
    )

    val grandTotalDue = activeClients.sumOf { it.amountDue }
    val grandTotalPaid = clients.sumOf { it.totalPaid }
    val grandTotalOutstanding = maxOf(0.0, grandTotalDue - activeClients.sumOf { it.totalPaid })

    val totalDue = activeClients.filter { it.examDate.year in effectiveDueYears }.sumOf { it.amountDue }
    val totalPaid = clients.filter { it.examDate.year in effectivePaidYears }.sumOf { it.totalPaid }
    val totalOutstanding = maxOf(
        0.0,
        activeClients.filter { it.examDate.year in effectiveOutstandingYears }.sumOf { it.outstanding() }
    )

    val dueYearTag = com.mattaatta.model.FinancialYearHelper.formatYearTag(effectiveDueYears, dueByYear.keys)
    val paidYearTag = com.mattaatta.model.FinancialYearHelper.formatYearTag(effectivePaidYears, paidByYear.keys)
    val outstandingYearTag = com.mattaatta.model.FinancialYearHelper.formatYearTag(effectiveOutstandingYears, outstandingByYear.keys)

    var showActiveClientsDialog by remember { mutableStateOf(false) }
    var showInactiveClientsDialog by remember { mutableStateOf(false) }

    val simMessagesCount = messages.count { it.route == com.mattaatta.model.Route.APP_DIRETO || it.route == com.mattaatta.model.Route.DIRECT_ENCRYPTED }
    val gatewayMessagesCount = messages.size - simMessagesCount

    val sdf = SimpleDateFormat("dd-MM-yyyy HH:mm:ss", Locale.getDefault())

    if (!viewModel.isOperatorMode) {
        ClientSelfReportView(viewModel = viewModel)
        return
    }

    selectedYearBreakdownMetric?.let { initialMetric ->
        var currentMetric by remember(initialMetric) { mutableStateOf(initialMetric) }
        val byYear = when (currentMetric) {
            "PAID" -> paidByYear
            "OUTSTANDING" -> outstandingByYear
            else -> dueByYear
        }
        val defaultYear = when (currentMetric) {
            "PAID" -> defaultPaidYear
            else -> defaultDueYear
        }
        val effectiveYears = when (currentMetric) {
            "PAID" -> effectivePaidYears
            "OUTSTANDING" -> effectiveOutstandingYears
            else -> effectiveDueYears
        }
        val metricTitle = when (currentMetric) {
            "PAID" -> "Total Pago por Ano"
            "OUTSTANDING" -> "Total por Pagar por Ano"
            else -> "Total a Receber por Ano"
        }
        val grandTotal = when (currentMetric) {
            "PAID" -> grandTotalPaid
            "OUTSTANDING" -> grandTotalOutstanding
            else -> grandTotalDue
        }
        val allYearsSelected = byYear.isNotEmpty() && effectiveYears.size == byYear.size
        AlertDialog(
            onDismissRequest = { selectedYearBreakdownMetric = null },
            title = { Text(metricTitle, fontSize = 15.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        FilterChip(
                            selected = currentMetric == "DUE",
                            onClick = { currentMetric = "DUE" },
                            label = { Text("A Receber", fontSize = 11.sp, maxLines = 1) }
                        )
                        FilterChip(
                            selected = currentMetric == "PAID",
                            onClick = { currentMetric = "PAID" },
                            label = { Text("Pago", fontSize = 11.sp, maxLines = 1) }
                        )
                        FilterChip(
                            selected = currentMetric == "OUTSTANDING",
                            onClick = { currentMetric = "OUTSTANDING" },
                            label = { Text("Por Pagar", fontSize = 11.sp, maxLines = 1) }
                        )
                    }
                    Text(
                        text = "Toque no olho para escolher qual(is) ano(s) mostrar no Resumo Financeiro.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    HorizontalDivider()
                    if (byYear.isEmpty()) {
                        Text("Sem registos financeiros.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        byYear.forEach { (year, yearClients) ->
                            val yearTotal = when (currentMetric) {
                                "PAID" -> yearClients.sumOf { it.totalPaid }
                                "OUTSTANDING" -> maxOf(0.0, yearClients.sumOf { it.outstanding() })
                                else -> yearClients.sumOf { it.amountDue }
                            }
                            val isShown = year in effectiveYears
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        viewModel.toggleSelectedReportYear(currentMetric, year, byYear.keys, defaultYear)
                                    }
                                    .padding(vertical = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "$year (${yearClients.size} cliente(s))",
                                    fontSize = 13.sp,
                                    fontWeight = if (isShown) FontWeight.Bold else FontWeight.Medium,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = String.format(Locale.getDefault(), "%.2f MT", yearTotal),
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isShown) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                IconButton(
                                    onClick = {
                                        viewModel.toggleSelectedReportYear(currentMetric, year, byYear.keys, defaultYear)
                                    },
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(
                                        imageVector = if (isShown) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                        contentDescription = if (isShown) "Ocultar $year no resumo" else "Mostrar $year no resumo",
                                        tint = if (isShown) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                    HorizontalDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = byYear.isNotEmpty()) {
                                viewModel.toggleSelectAllReportYears(currentMetric, byYear.keys)
                            }
                            .padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Total Geral", fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Text(
                            text = String.format(Locale.getDefault(), "%.2f MT", grandTotal),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (allYearsSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        IconButton(
                            onClick = { viewModel.toggleSelectAllReportYears(currentMetric, byYear.keys) },
                            enabled = byYear.isNotEmpty(),
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(
                                imageVector = if (allYearsSelected) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                contentDescription = if (allYearsSelected) "Voltar à época mais próxima" else "Mostrar Total Geral no resumo",
                                tint = if (allYearsSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { selectedYearBreakdownMetric = null }) {
                    Text("Fechar")
                }
            }
        )
    }

    if (showPdfOptionsDialog) {
        val selectedCount = selectedExportPairs.size
        val totalCount = allExportPairs.size
        AlertDialog(
            onDismissRequest = { showPdfOptionsDialog = false },
            title = { Text("Exportar PDF de Disciplinas", fontSize = 15.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "$selectedCount de $totalCount selecionada(s)",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(
                                onClick = { selectedExportPairs = allExportPairs },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                modifier = Modifier.height(28.dp)
                            ) {
                                Text("Todas", fontSize = 11.sp)
                            }
                            TextButton(
                                onClick = { selectedExportPairs = emptySet() },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
                                modifier = Modifier.height(28.dp)
                            ) {
                                Text("Nenhuma", fontSize = 11.sp)
                            }
                        }
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        instDisciplineGroups.forEach { (inst, discs) ->
                            val instPairs = remember(inst, discs) { discs.map { inst to it }.toSet() }
                            val selectedInInst = instPairs.count { it in selectedExportPairs }
                            val allInInstSelected = selectedInInst == instPairs.size && instPairs.isNotEmpty()
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 6.dp, vertical = 4.dp)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                selectedExportPairs = if (allInInstSelected) {
                                                    selectedExportPairs - instPairs
                                                } else {
                                                    selectedExportPairs + instPairs
                                                }
                                            },
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Checkbox(
                                            checked = allInInstSelected,
                                            onCheckedChange = { checked ->
                                                selectedExportPairs = if (checked) {
                                                    selectedExportPairs + instPairs
                                                } else {
                                                    selectedExportPairs - instPairs
                                                }
                                            },
                                            modifier = Modifier.size(32.dp)
                                        )
                                        Text(
                                            text = inst,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.weight(1f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "$selectedInInst/${discs.size}",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(end = 6.dp)
                                        )
                                    }
                                    discs.forEach { disc ->
                                        val pair = inst to disc
                                        val checked = pair in selectedExportPairs
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(start = 20.dp)
                                                .clickable {
                                                    selectedExportPairs = if (checked) {
                                                        selectedExportPairs - pair
                                                    } else {
                                                        selectedExportPairs + pair
                                                    }
                                                },
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Checkbox(
                                                checked = checked,
                                                onCheckedChange = { isChecked ->
                                                    selectedExportPairs = if (isChecked) {
                                                        selectedExportPairs + pair
                                                    } else {
                                                        selectedExportPairs - pair
                                                    }
                                                },
                                                modifier = Modifier.size(28.dp)
                                            )
                                            Text(
                                                text = disc,
                                                fontSize = 12.sp,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { includeClientNamesInPdf = !includeClientNamesInPdf },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = includeClientNamesInPdf,
                            onCheckedChange = { includeClientNamesInPdf = it },
                            modifier = Modifier.size(32.dp)
                        )
                        Text("Incluir nomes dos clientes no PDF", fontSize = 13.sp)
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = selectedExportPairs.isNotEmpty(),
                    onClick = {
                        pendingPdfReport = filterDisciplinesReport(disciplinesReport, selectedExportPairs)
                        showPdfOptionsDialog = false
                        val fileName = "disciplinas_ativas_${LocalDate.now()}.pdf"
                        pdfExportLauncher.launch(fileName)
                    }
                ) {
                    Text("Exportar ($selectedCount)")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPdfOptionsDialog = false }) {
                    Text("Cancelar")
                }
            }
        )
    }

    disciplineClientsDialogTitle?.let { dialogTitle ->
        AlertDialog(
            onDismissRequest = { disciplineClientsDialogTitle = null },
            title = { Text(dialogTitle, fontSize = 15.sp, fontWeight = FontWeight.Bold) },
            text = {
                if (disciplineClientsDialogList.isEmpty()) {
                    Text("Nenhum cliente.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        disciplineClientsDialogList.forEach { (name, inst) ->
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(name, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("🏛️ $inst", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { disciplineClientsDialogTitle = null }) {
                    Text("Fechar")
                }
            }
        )
    }

    if (showActiveClientsDialog) {
        AlertDialog(
            onDismissRequest = { showActiveClientsDialog = false },
            title = { Text("Clientes Ativos (${activeClients.size})", fontSize = 15.sp, fontWeight = FontWeight.Bold) },
            text = {
                if (activeClients.isEmpty()) {
                    Text("Nenhum cliente ativo.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        activeClients.sortedBy { it.name.lowercase(Locale.getDefault()) }.forEach { client ->
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(client.name, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (client.institutions.isNotEmpty()) {
                                        Text(client.institutions.joinToString(", "), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Text(
                                        text = "A receber: ${com.mattaatta.model.formatCurrency(client.amountDue, viewModel.maskFinancialInfo)} • Pago: ${com.mattaatta.model.formatCurrency(client.totalPaid, viewModel.maskFinancialInfo)}",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showActiveClientsDialog = false }) { Text("Fechar") }
            }
        )
    }

    if (showInactiveClientsDialog) {
        AlertDialog(
            onDismissRequest = { showInactiveClientsDialog = false },
            title = { Text("Clientes Inativos (${inactiveClients.size})", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.error) },
            text = {
                if (inactiveClients.isEmpty()) {
                    Text("Nenhum cliente inativo.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        inactiveClients.sortedBy { it.name.lowercase(Locale.getDefault()) }.forEach { client ->
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f))
                            ) {
                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        client.name,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = MaterialTheme.colorScheme.error,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (client.institutions.isNotEmpty()) {
                                        Text(client.institutions.joinToString(", "), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Text(
                                        text = if (client.totalPaid <= 0.001) {
                                            "Devolução concluída (0,00 MT)"
                                        } else {
                                            "Total Pago por devolver: ${com.mattaatta.model.formatCurrency(client.totalPaid, viewModel.maskFinancialInfo)}"
                                        },
                                        fontSize = 11.sp,
                                        color = if (client.totalPaid <= 0.001) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showInactiveClientsDialog = false }) { Text("Fechar") }
            }
        )
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            TabRow(selectedTabIndex = pagerState.currentPage) {
                Tab(
                    selected = pagerState.currentPage == 0,
                    onClick = { coroutineScope.launch { pagerState.animateScrollToPage(0) } },
                    text = { Text("Relatórios", maxLines = 1, fontSize = 12.sp) }
                )
                Tab(
                    selected = pagerState.currentPage == 1,
                    onClick = { coroutineScope.launch { pagerState.animateScrollToPage(1) } },
                    text = { Text("Disciplinas", maxLines = 1, fontSize = 12.sp) }
                )
                Tab(
                    selected = pagerState.currentPage == 2,
                    onClick = { coroutineScope.launch { pagerState.animateScrollToPage(2) } },
                    text = { Text("Log", maxLines = 1, fontSize = 12.sp) }
                )
            }

            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxWidth().weight(1f)
            ) { page ->
                when (page) {
                    0 -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp)
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, MattaattaColors.CardBorder),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                            ) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Icon(
                                                imageVector = Icons.Default.AccountBalanceWallet,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(20.dp)
                                            )
                                            Text("Resumo Financeiro", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(20.dp),
                                            color = MaterialTheme.colorScheme.surfaceVariant
                                        ) {
                                            Text(
                                                text = "${clients.size} clientes",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                            )
                                        }
                                    }

                                    // KPI tiles (clique abre o diálogo de olhos por ano)
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Surface(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { selectedYearBreakdownMetric = "DUE" },
                                            shape = RoundedCornerShape(12.dp),
                                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f))
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Column {
                                                    Text(
                                                        text = "Total a Receber$dueYearTag",
                                                        fontSize = 11.sp,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                    Text(
                                                        text = String.format(Locale.getDefault(), "%.2f MT", totalDue),
                                                        fontSize = 17.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.secondary,
                                                        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                                                    )
                                                }
                                                Icon(
                                                    imageVector = Icons.Default.Visibility,
                                                    contentDescription = "Escolher anos",
                                                    tint = MaterialTheme.colorScheme.secondary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Surface(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clickable { selectedYearBreakdownMetric = "PAID" },
                                                shape = RoundedCornerShape(12.dp),
                                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))
                                            ) {
                                                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text(
                                                            text = "Total Pago$paidYearTag",
                                                            fontSize = 11.sp,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                        Icon(
                                                            imageVector = Icons.Default.Visibility,
                                                            contentDescription = "Escolher anos",
                                                            tint = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.size(14.dp)
                                                        )
                                                    }
                                                    Spacer(modifier = Modifier.height(2.dp))
                                                    Text(
                                                        text = String.format(Locale.getDefault(), "%.2f MT", totalPaid),
                                                        fontSize = 15.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.primary,
                                                        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
                                                        maxLines = 1
                                                    )
                                                }
                                            }
                                            Surface(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .clickable { selectedYearBreakdownMetric = "OUTSTANDING" },
                                                shape = RoundedCornerShape(12.dp),
                                                color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.14f),
                                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.38f))
                                            ) {
                                                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text(
                                                            text = "Por Pagar$outstandingYearTag",
                                                            fontSize = 11.sp,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                        Icon(
                                                            imageVector = Icons.Default.Visibility,
                                                            contentDescription = "Escolher anos",
                                                            tint = MaterialTheme.colorScheme.tertiary,
                                                            modifier = Modifier.size(14.dp)
                                                        )
                                                    }
                                                    Spacer(modifier = Modifier.height(2.dp))
                                                    Text(
                                                        text = String.format(Locale.getDefault(), "%.2f MT", totalOutstanding),
                                                        fontSize = 15.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.tertiary,
                                                        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum"),
                                                        maxLines = 1
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    // Pílulas clicáveis para Ativos / Inativos
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Surface(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clickable { showActiveClientsDialog = true },
                                            shape = RoundedCornerShape(20.dp),
                                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f))
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                                horizontalArrangement = Arrangement.Center,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.CheckCircle,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = "Ativos · ${activeClients.size}",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.primary,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                        val hasInactive = inactiveClients.isNotEmpty()
                                        Surface(
                                            modifier = Modifier
                                                .weight(1f)
                                                .clickable { showInactiveClientsDialog = true },
                                            shape = RoundedCornerShape(20.dp),
                                            color = if (hasInactive) MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surfaceVariant,
                                            border = BorderStroke(
                                                1.dp,
                                                if (hasInactive) MaterialTheme.colorScheme.error.copy(alpha = 0.45f) else MattaattaColors.CardBorder
                                            )
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                                horizontalArrangement = Arrangement.Center,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Cancel,
                                                    contentDescription = null,
                                                    tint = if (hasInactive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(15.dp)
                                                )
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text(
                                                    text = "Inativos · ${inactiveClients.size}",
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = if (hasInactive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, MattaattaColors.CardBorder),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                            ) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Icon(
                                            imageVector = Icons.Default.Forum,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.secondary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Text("Estatísticas de Mensagens", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        listOf(
                                            Triple("Total", messages.size.toString(), MaterialTheme.colorScheme.onSurface),
                                            Triple("App / E2EE", simMessagesCount.toString(), MaterialTheme.colorScheme.primary),
                                            Triple("SMS / Gateway", gatewayMessagesCount.toString(), MaterialTheme.colorScheme.secondary)
                                        ).forEach { (label, value, color) ->
                                            Surface(
                                                modifier = Modifier.weight(1f),
                                                shape = RoundedCornerShape(10.dp),
                                                color = MaterialTheme.colorScheme.surfaceVariant
                                            ) {
                                                Column(
                                                    modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
                                                    horizontalAlignment = Alignment.CenterHorizontally
                                                ) {
                                                    Text(
                                                        text = value,
                                                        fontSize = 18.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = color,
                                                        style = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")
                                                    )
                                                    Text(
                                                        text = label,
                                                        fontSize = 10.sp,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    1 -> {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
                                    Button(
                                        onClick = {
                                            selectedExportPairs = allExportPairs
                                            showPdfOptionsDialog = true
                                        },
                                        enabled = disciplinesReport.isNotEmpty(),
                                        modifier = Modifier.height(32.dp),
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp)
                                    ) {
                                        Text("Exportar PDF de Disciplinas", fontSize = 12.sp, maxLines = 1)
                                    }
                                }
                                pdfExportFeedback?.let { feedback ->
                                    Text(
                                        text = feedback,
                                        fontSize = 11.sp,
                                        color = if (feedback.startsWith("Erro")) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                                    )
                                }
                            }

                            if (disciplinesReport.isEmpty()) {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "Nenhuma disciplina associada a clientes ativos.",
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            } else {
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    items(disciplinesReport, key = { it.discipline }) { item ->
                                        Card(
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(14.dp),
                                            border = BorderStroke(1.dp, MattaattaColors.CardBorder),
                                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                                        ) {
                                            Column(
                                                modifier = Modifier.padding(12.dp),
                                                verticalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.AutoMirrored.Filled.MenuBook,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text(
                                                        text = "${item.discipline} ",
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 14.sp
                                                    )
                                                    Text(
                                                        text = "(${item.totalClients})",
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 14.sp,
                                                        color = MaterialTheme.colorScheme.primary,
                                                        textDecoration = TextDecoration.Underline,
                                                        modifier = Modifier.clickable {
                                                            disciplineClientsDialogTitle = "${item.discipline} (${item.totalClients})"
                                                            disciplineClientsDialogList = item.allClients.map { c ->
                                                                c.name to (c.institutions.joinToString(", ").ifBlank { "Sem Instituição" })
                                                            }
                                                        }
                                                    )
                                                }
                                                val showEntryCount = item.entries.size > 1
                                                item.entries.forEach { entry ->
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth().padding(start = 6.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.CalendarToday,
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            modifier = Modifier.size(12.dp)
                                                        )
                                                        Spacer(modifier = Modifier.width(4.dp))
                                                        Text(
                                                            text = entry.dateTime,
                                                            fontSize = 12.sp,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                        Text(" • ", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                        Icon(
                                                            imageVector = Icons.Default.AccountBalance,
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            modifier = Modifier.size(12.dp)
                                                        )
                                                        Spacer(modifier = Modifier.width(4.dp))
                                                        Text(
                                                            text = if (showEntryCount) "${entry.institution} " else entry.institution,
                                                            fontSize = 12.sp,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            modifier = Modifier.weight(1f, fill = false)
                                                        )
                                                        if (showEntryCount) {
                                                            Text(
                                                                text = "(${entry.clients.size})",
                                                                fontSize = 12.sp,
                                                                fontWeight = FontWeight.Bold,
                                                                color = MaterialTheme.colorScheme.primary,
                                                                textDecoration = TextDecoration.Underline,
                                                                modifier = Modifier.clickable {
                                                                    disciplineClientsDialogTitle = "${item.discipline} — ${entry.institution} (${entry.clients.size})"
                                                                    disciplineClientsDialogList = entry.clients.map { c ->
                                                                        c.name to entry.institution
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
                            }
                        }
                    }
                    2 -> {
                        var selectedFilterClientId by remember { mutableStateOf<Int?>(null) }
                        var expandedFilter by remember { mutableStateOf(false) }
                        var selectedDetailMessage by remember { mutableStateOf<com.mattaatta.model.Message?>(null) }

                        val selectedClientName = clients.find { it.id == selectedFilterClientId }?.name ?: "Todos os Clientes"
                        val filteredMsgs = if (selectedFilterClientId == null) {
                            messages
                        } else {
                            messages.filter { it.clientId == selectedFilterClientId }
                        }

                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Box(modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(
                                    onClick = { expandedFilter = true },
                                    modifier = Modifier.fillMaxWidth().height(36.dp)
                                ) {
                                    Text("Filtrar por Cliente: $selectedClientName", fontSize = 12.sp)
                                }
                                DropdownMenu(
                                    expanded = expandedFilter,
                                    onDismissRequest = { expandedFilter = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Todos os Clientes", fontSize = 12.sp) },
                                        onClick = {
                                            selectedFilterClientId = null
                                            expandedFilter = false
                                        }
                                    )
                                    clients.forEach { client ->
                                        DropdownMenuItem(
                                            text = { Text(client.name, fontSize = 12.sp) },
                                            onClick = {
                                                selectedFilterClientId = client.id
                                                expandedFilter = false
                                            }
                                        )
                                    }
                                }
                            }

                            Text("Mensagens e Comprovativos Enviados (${filteredMsgs.size}):", fontWeight = FontWeight.Bold, fontSize = 12.sp)

                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                contentPadding = PaddingValues(bottom = 70.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (filteredMsgs.isEmpty()) {
                                    item {
                                        Text("Nenhuma mensagem ou comprovativo encontrado.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                } else {
                                    items(filteredMsgs) { msg ->
                                        val client = clients.find { it.id == msg.clientId }
                                        val clientName = client?.name ?: "Cliente #${msg.clientId}"
                                        val isReceipt = msg.text.startsWith("Comprovativo de Pagamento")
                                        val titlePrefix = if (isReceipt) "💳 Comprovativo de Pagamento" else "💬 Mensagem Enviada"

                                        Card(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { selectedDetailMessage = msg },
                                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                                        ) {
                                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                    Text(titlePrefix, fontWeight = FontWeight.Bold, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                                                    Text(sdf.format(Date(msg.timestamp)), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                }
                                                Text("Cliente: $clientName", fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
                                                Text(msg.text, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                                Text("Rota: ${msg.route} • ${if (msg.delivered) "Entregue" else "Pendente"}", fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        selectedDetailMessage?.let { msg ->
                            val client = clients.find { it.id == msg.clientId }
                            val clientName = client?.name ?: "Cliente #${msg.clientId}"
                            val phoneNum = client?.phones?.firstOrNull()?.number ?: "Sem número"

                            AlertDialog(
                                onDismissRequest = { selectedDetailMessage = null },
                                title = { Text("Detalhes da Mensagem / Comprovativo", fontSize = 14.sp, fontWeight = FontWeight.Bold) },
                                text = {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text("Cliente: $clientName", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                        Text("Telemóvel: $phoneNum", fontSize = 11.sp)
                                        Text("Data/Hora: ${sdf.format(Date(msg.timestamp))}", fontSize = 11.sp)
                                        Text("Rota de Envio: ${msg.route}", fontSize = 11.sp)
                                        Text("Estado: ${if (msg.delivered) "Entregue" else "Pendente"}", fontSize = 11.sp)
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text("Conteúdo Completo:", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                        Surface(
                                            modifier = Modifier.fillMaxWidth().heightIn(max = 180.dp).verticalScroll(rememberScrollState()),
                                            color = MaterialTheme.colorScheme.surface,
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Text(msg.text, fontSize = 11.sp, modifier = Modifier.padding(8.dp))
                                        }
                                    }
                                },
                                confirmButton = {
                                    TextButton(onClick = { selectedDetailMessage = null }) {
                                        Text("Fechar", fontSize = 11.sp)
                                    }
                                },
                                dismissButton = {}
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ClientSelfReportView(viewModel: MainViewModel) {
    val client: com.mattaatta.model.Client? = if (viewModel.clientLinked && viewModel.selectedClientId != null) {
        viewModel.clients.find { it.id == viewModel.selectedClientId }
    } else null

    val currentClient = viewModel.pairedClientProfile ?: client
    val isPaired = viewModel.clientLink != null || (viewModel.clientLinked && currentClient != null)
    if (!isPaired || currentClient == null) {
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
                        "Esta aplicação ainda não está emparelhada com um operador ou nenhum cliente foi atribuído a este dispositivo.",
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Assessment, contentDescription = null, modifier = Modifier.size(20.dp))
                        Text("Meu Relatório Pessoal", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    }
                    Text(
                        text = currentClient.name,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                    val dynamicYear = com.mattaatta.model.computeAcademicYearLabel(
                        viewModel.getClientExamDate(currentClient) ?: currentClient.examDate
                    )
                    Text("Ano/Curso: $dynamicYear", fontSize = 12.sp)
                }
            }

            // Financial Summary
            if (!viewModel.hideFinancialInfoInClientApp) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Default.AccountBalanceWallet, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                            Text("Resumo Financeiro", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = MaterialTheme.colorScheme.primary)
                        }
                        val formatVal: (Double) -> String = { valVal ->
                            if (viewModel.maskFinancialInfo) "*,** MT" else "${String.format(Locale.getDefault(), "%.2f", valVal)} MT"
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Montante Total:", fontSize = 12.sp)
                            Text(formatVal(currentClient.amountDue), fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Montante Pago:", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                            Text(formatVal(currentClient.totalPaid), fontWeight = FontWeight.Bold, fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Saldo em Dívida:", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                            Text(formatVal(currentClient.outstanding()), fontWeight = FontWeight.Bold, fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }

            // Enrolled Disciplines
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                        Text("Minhas Disciplinas & Exames", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = MaterialTheme.colorScheme.primary)
                    }
                    val discEntries = remember(currentClient, viewModel.institutionCourses, viewModel.institutionCourseDisciplines, viewModel.disciplineSchedules) {
                        val pairs = mutableListOf<Triple<String, String, String>>()
                        for (key in currentClient.courseKeys) {
                            val inst = key.substringBefore("::", "").trim()
                            val course = key.substringAfter("::", "").trim()
                            if (inst.isEmpty() || course.isEmpty()) continue
                            val discs = currentClient.disciplinesForCourse(inst, course, viewModel.institutionCourseDisciplines)
                                .ifEmpty { viewModel.getDisciplinesForCourse(inst, course) }
                            for (d in discs) {
                                if (d.isNotBlank()) pairs.add(Triple(inst, course, d))
                            }
                        }
                        if (pairs.isEmpty()) {
                            val insts = if (currentClient.institutions.isNotEmpty()) currentClient.institutions else listOf("Sem Instituição")
                            for (inst in insts) {
                                val coursesForInst = currentClient.coursesForInstitution(inst, viewModel.institutionCourses)
                                if (coursesForInst.isNotEmpty()) {
                                    for (course in coursesForInst) {
                                        val discs = currentClient.disciplinesForCourse(inst, course, viewModel.institutionCourseDisciplines)
                                            .ifEmpty { viewModel.getDisciplinesForCourse(inst, course) }
                                        for (d in discs) {
                                            if (d.isNotBlank()) pairs.add(Triple(inst, course, d))
                                        }
                                    }
                                } else {
                                    for (d in currentClient.disciplines) {
                                        if (d.isNotBlank()) pairs.add(Triple(inst, "", d))
                                    }
                                }
                            }
                        }
                        pairs.groupBy { it.third }.map { (disc, list) ->
                            val details = list.map { (inst, course, d) ->
                                val schedule = if (course.isNotBlank()) {
                                    viewModel.getSchedule(inst, course, d)
                                } else {
                                    viewModel.disciplineSchedules[d] ?: "—"
                                }
                                schedule to inst
                            }.distinct()
                            disc to details
                        }
                    }
                    if (discEntries.isEmpty() && currentClient.disciplines.isEmpty()) {
                        Text("Nenhuma disciplina inscrita.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else if (discEntries.isEmpty()) {
                        currentClient.disciplines.forEach { disc ->
                            Text("• $disc", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    } else {
                        discEntries.forEach { (disc, details) ->
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("• $disc", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                details.forEach { (dateTime, inst) ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 16.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.CalendarToday,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(12.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = dateTime,
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(" • ", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Icon(
                                            imageVector = Icons.Default.AccountBalance,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(12.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = inst,
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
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
