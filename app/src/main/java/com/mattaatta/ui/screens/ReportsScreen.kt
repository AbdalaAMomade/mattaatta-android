package com.mattaatta.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mattaatta.viewmodel.MainViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReportsScreen(
    viewModel: MainViewModel
) {
    var selectedTab by remember { mutableStateOf(0) }

    val clients = viewModel.clients
    val messages = viewModel.messages
    val undeliveredEncrypted = viewModel.getUndeliveredEncryptedMessages()

    val totalDue = clients.sumOf { it.amountDue }
    val totalPaid = clients.sumOf { it.totalPaid }
    val totalOutstanding = totalDue - totalPaid

    val simMessagesCount = messages.count { it.route == com.mattaatta.model.Route.APP_DIRETO || it.route == com.mattaatta.model.Route.DIRECT_ENCRYPTED }
    val gatewayMessagesCount = messages.size - simMessagesCount

    val sdf = SimpleDateFormat("dd-MM-yyyy HH:mm:ss", Locale.getDefault())

    Scaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            TabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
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
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = { Text("Log de Atividades", maxLines = 1) }
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            when (selectedTab) {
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
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp),
                        contentPadding = PaddingValues(bottom = 70.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (viewModel.logs.isEmpty()) {
                            item {
                                Text("Nenhuma atividade registada no log.", modifier = Modifier.padding(16.dp))
                            }
                        } else {
                            items(viewModel.logs) { log ->
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                                ) {
                                    Column(modifier = Modifier.padding(12.dp)) {
                                        Text(
                                            text = sdf.format(Date(log.timestamp)),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(text = log.description, fontSize = 13.sp)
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
