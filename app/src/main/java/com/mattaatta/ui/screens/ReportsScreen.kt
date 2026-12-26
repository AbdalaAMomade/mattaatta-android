package com.mattaatta.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mattaatta.viewmodel.MainViewModel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ReportsScreen(
    viewModel: MainViewModel
) {
    val pagerState = rememberPagerState(pageCount = { 2 })
    val coroutineScope = rememberCoroutineScope()

    val clients = viewModel.clients
    val messages = viewModel.messages
    val undeliveredEncrypted = viewModel.getUndeliveredEncryptedMessages()

    val totalDue = clients.sumOf { it.amountDue }
    val totalPaid = clients.sumOf { it.totalPaid }
    val totalOutstanding = totalDue - totalPaid

    val simMessagesCount = messages.count { it.route == com.mattaatta.model.Route.APP_DIRETO || it.route == com.mattaatta.model.Route.DIRECT_ENCRYPTED }
    val gatewayMessagesCount = messages.size - simMessagesCount

    val sdf = SimpleDateFormat("dd-MM-yyyy HH:mm:ss", Locale.getDefault())

    if (!viewModel.isOperatorMode) {
        ClientSelfReportView(viewModel = viewModel)
        return
    }

    Scaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            TabRow(selectedTabIndex = pagerState.currentPage) {
                Tab(
                    selected = pagerState.currentPage == 0,
                    onClick = { coroutineScope.launch { pagerState.animateScrollToPage(0) } },
                    text = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Relatórios", maxLines = 1)
                            if (undeliveredEncrypted.isNotEmpty()) {
                                Spacer(modifier = Modifier.width(4.dp))
                                Badge(containerColor = MaterialTheme.colorScheme.error) {
                                    Text("${undeliveredEncrypted.size}", fontSize = 9.sp)
                                }
                            }
                        }
                    }
                )
                Tab(
                    selected = pagerState.currentPage == 1,
                    onClick = { coroutineScope.launch { pagerState.animateScrollToPage(1) } },
                    text = { Text("Log de Atividades", maxLines = 1) }
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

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
                            // Undelivered Encrypted Messages Alert Card with Fallback Retry
                            if (undeliveredEncrypted.isNotEmpty()) {
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                                ) {
                                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text(
                                            "⚠️ ${undeliveredEncrypted.size} Mensagem(ns) Encriptada(s) Pendente(s) de Relatório de Entrega",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp,
                                            color = MaterialTheme.colorScheme.onErrorContainer
                                        )
                                        Text(
                                            "Fallback exponencial ativado. Pode tentar novo envio agora para todas ou individualmente.",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onErrorContainer
                                        )
                                        Button(
                                            onClick = { viewModel.resendUndeliveredEncryptedMessages() },
                                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                                        ) {
                                            Text("Reenviar Todas (Fallback)")
                                        }

                                        undeliveredEncrypted.forEach { msg ->
                                            val c = clients.find { it.id == msg.clientId }
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text("Cliente: ${c?.name ?: "ID #${msg.clientId}"}", fontSize = 11.sp, maxLines = 1, modifier = Modifier.weight(1f))
                                                TextButton(onClick = { viewModel.resendUndeliveredEncryptedMessages(msg.clientId) }) {
                                                    Text("Reenviar", fontSize = 11.sp)
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                            ) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Resumo Financeiro", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                                    Text("Total a Pagar (Contratado): ${String.format(Locale.getDefault(), "%.2f MT", totalDue)}")
                                    Text("Total Pago: ${String.format(Locale.getDefault(), "%.2f MT", totalPaid)}")
                                    Text("Total por Pagar (Dívida): ${String.format(Locale.getDefault(), "%.2f MT", totalOutstanding)}")
                                    Text("Total de Clientes: ${clients.size}")
                                }
                            }

                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                            ) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Estatísticas de Mensagens", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                                    Text("Total de Mensagens: ${messages.size}")
                                    Text("Enviadas via SIM (Criptografadas / App Direto): $simMessagesCount")
                                    Text("Enviadas via Gateways (Twilio/Vonage/etc.): $gatewayMessagesCount")
                                }
                            }
                        }
                    }
                    1 -> {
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
                    Text("📊 Meu Relatório Pessoal", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text("Cliente: ${currentClient.name}", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text("Ano/Curso: ${currentClient.year}", fontSize = 12.sp)
                }
            }

            // Financial Summary
            if (!viewModel.hideFinancialInfoInClientApp) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("💰 Resumo Financeiro", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = MaterialTheme.colorScheme.primary)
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
                    Text("📚 Minhas Disciplinas & Exames", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = MaterialTheme.colorScheme.primary)
                    if (currentClient.disciplines.isEmpty()) {
                        Text("Nenhuma disciplina inscrita.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        currentClient.disciplines.forEach { disc ->
                            Text("• $disc", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        }
    }
