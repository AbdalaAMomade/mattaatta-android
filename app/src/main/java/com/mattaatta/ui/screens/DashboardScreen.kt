package com.mattaatta.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mattaatta.model.Client
import com.mattaatta.viewmodel.MainViewModel
import com.mattaatta.viewmodel.Screen

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    viewModel: MainViewModel,
    onPickMediaClick: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }

    val filteredClients = viewModel.clients.filter {
        it.name.contains(searchQuery, ignoreCase = true) ||
            it.disciplines.any { d -> d.contains(searchQuery, ignoreCase = true) } ||
            it.institutions.any { inst -> inst.contains(searchQuery, ignoreCase = true) }
    }.sortedWith(compareBy(java.text.Collator.getInstance(java.util.Locale("pt", "PT"))) { it.name })

    Scaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (searchQuery.isEmpty()) {
                    Text("Pesquisar cliente, disciplina...", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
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
            Spacer(modifier = Modifier.height(16.dp))

            val totalDue = viewModel.clients.sumOf { it.amountDue }
            val totalPaid = viewModel.clients.sumOf { it.amountPaid }
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Resumo Financeiro", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Total a Receber: ${String.format("%.2f MT", totalDue - totalPaid)}")
                    Text("Total Cobrado: ${String.format("%.2f MT", totalPaid)}")
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            Text("Clientes (${filteredClients.size})", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Spacer(modifier = Modifier.height(8.dp))

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(filteredClients) { client ->
                    ClientItemCard(client = client, viewModel = viewModel) {
                        viewModel.navigateTo(Screen.CLIENT_DETAIL, client.id)
                    }
                }
            }
        }
    }
}

@Composable
fun ClientItemCard(client: Client, viewModel: MainViewModel, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        elevation = CardDefaults.cardElevation(2.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = client.name, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                val statusText = if (client.isPaid()) "Pago" else "Dívida: ${client.outstanding()} MT"
                Text(
                    text = statusText,
                    color = if (client.isPaid()) MaterialConfig.successColor() else MaterialTheme.colorScheme.error,
                    fontSize = 14.sp
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            val courseStr = if (client.courses.isNotEmpty()) "Cursos: ${client.courses.joinToString(", ")} • " else ""
            Text(text = "${client.institutions.joinToString(", ")} • ${courseStr}Discs: ${client.disciplines.joinToString(", ")}", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f))
            Spacer(modifier = Modifier.height(2.dp))
            val effectiveExamDate = viewModel.getClientExamDate(client)
            val examDateText = com.mattaatta.model.formatClientExamDateText(effectiveExamDate)
            Text(text = examDateText, fontSize = 12.sp)
        }
    }
}

object MaterialConfig {
    @Composable
    fun successColor() = Color(0xFF2E7D32)
}
