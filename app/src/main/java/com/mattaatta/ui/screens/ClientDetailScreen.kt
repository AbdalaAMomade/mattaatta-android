package com.mattaatta.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mattaatta.crypto.QrCodeGenerator
import com.mattaatta.viewmodel.MainViewModel
import com.mattaatta.viewmodel.Screen

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ClientDetailScreen(
    viewModel: MainViewModel,
    onSpeak: (String) -> Unit
) {
    val clientId = viewModel.selectedClientId ?: return
    val client = viewModel.clients.find { it.id == clientId } ?: return

    DisposableEffect(clientId, client.link?.channel) {
        viewModel.startWatchingClientChannelStatus(clientId)
        onDispose {
            viewModel.stopWatchingClientChannelStatus(clientId)
        }
    }

    var showUnlinkConfirmation by remember { mutableStateOf(false) }
    var showRepairConfirmation by remember { mutableStateOf(false) }

    Scaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { viewModel.navigateTo(Screen.CLIENTS) }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Voltar")
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(text = client.name, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            }
            Spacer(modifier = Modifier.height(8.dp))
            val clipboard = LocalClipboardManager.current

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            val accountStatus = when {
                                client.blocked -> "Bloqueado"
                                !client.active -> "Inativo"
                                else -> "Ativo"
                            }
                            Text(
                                text = "Estado da Conta: $accountStatus",
                                fontWeight = FontWeight.SemiBold,
                                color = when {
                                    client.blocked -> MaterialTheme.colorScheme.error
                                    !client.active -> MaterialTheme.colorScheme.onSurfaceVariant
                                    else -> MaterialTheme.colorScheme.primary
                                }
                            )
                            val dynamicYear = com.mattaatta.model.computeAcademicYearLabel(
                                viewModel.getClientExamDate(client) ?: client.examDate
                            )
                            Text("Ano: $dynamicYear")
                            if (client.results.isNotBlank()) {
                                Text("Resultados: ${client.results}")
                            }
                            if (client.phones.isNotEmpty()) {
                                client.phones.forEachIndexed { idx, p ->
                                    val label = if (client.phones.size > 1) "Telemóvel ${idx + 1}" else "Telemóvel"
                                    Text("$label: ${p.number} • ${if (p.encrypted) "Dentro (SIM / Criptografado)" else "Fora (Gateway)"}")
                                }
                            } else {
                                Text("Telemóvel: Nenhum registado", color = MaterialTheme.colorScheme.error)
                            }
                            val isEarphoneConnected = client.link != null && client.earphoneConnected
                            Text(
                                text = when {
                                    client.link == null -> "Auricular Conectado: Não (não emparelhado)"
                                    isEarphoneConnected -> "Auricular Conectado: Sim"
                                    else -> "Auricular Conectado: Não (Necessário para ler mensagens)"
                                },
                                color = if (isEarphoneConnected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }

                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Emparelhamento E2EE (Canal Seguro)", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
                            val link = client.link
                            val pending = client.pendingInvite?.takeIf { it.expiresMs > System.currentTimeMillis() }
                            val statusMsg = viewModel.pairingStatusMessage
                            if (!statusMsg.isNullOrBlank()) {
                                Text(
                                    text = statusMsg,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                            if (viewModel.isGeneratingPairing) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                    Text("A gerar código QR...", fontSize = 11.sp)
                                }
                            } else if (pending != null) {
                                if (link != null) {
                                    Text(
                                        text = "O dispositivo atual (SAS: ${link.sas}) permanece ligado até o novo QR Code ser lido.",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text("Leia este QR Code no telemóvel do cliente (expira em 10 min):", fontSize = 11.sp)
                                val qrBitmap = remember(pending.code) { generateQrImageBitmap(pending.code) }
                                if (qrBitmap != null) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 4.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .background(Color.White, RoundedCornerShape(12.dp))
                                                .padding(10.dp)
                                        ) {
                                            Image(
                                                bitmap = qrBitmap,
                                                contentDescription = "QR Code de Emparelhamento",
                                                modifier = Modifier.size(180.dp)
                                            )
                                        }
                                    }
                                }
                                Text(pending.code, fontSize = 10.sp, maxLines = 2, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = { clipboard.setText(AnnotatedString(pending.code)) }) {
                                        Text("Copiar Código", fontSize = 11.sp)
                                    }
                                    TextButton(onClick = { viewModel.cancelPendingInvite(client.id) }) {
                                        Text("Cancelar", fontSize = 11.sp)
                                    }
                                }
                            } else if (link != null) {
                                Text("Ligado • Código de Verificação (SAS): ${link.sas}", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = { showRepairConfirmation = true }) {
                                        Text("Re-emparelhar", fontSize = 11.sp)
                                    }
                                    TextButton(onClick = { showUnlinkConfirmation = true }) {
                                        Text("Desvincular", fontSize = 11.sp, color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            } else {
                                Text("Cliente ainda não emparelhado para mensagens E2EE.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Button(onClick = { viewModel.startClientPairingInvite(client.id) }) {
                                    Text("Gerar Código de Emparelhamento", fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Re-pair E2EE confirmation dialog
    if (showRepairConfirmation) {
        AlertDialog(
            onDismissRequest = { showRepairConfirmation = false },
            title = { Text("Confirmar Re-emparelhamento") },
            text = { Text("Deseja gerar um novo QR Code de emparelhamento para ${client.name}? O dispositivo atual continuará ligado até que o novo QR Code seja lido.") },
            confirmButton = {
                Button(onClick = {
                    showRepairConfirmation = false
                    viewModel.startClientPairingInvite(client.id)
                }) {
                    Text("Gerar QR Code")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRepairConfirmation = false }) {
                    Text("Cancelar")
                }
            }
        )
    }

    // Unlink E2EE pairing confirmation dialog
    if (showUnlinkConfirmation) {
        AlertDialog(
            onDismissRequest = { showUnlinkConfirmation = false },
            title = { Text("Confirmar Desvinculação") },
            text = { Text("Deseja realmente desvincular o dispositivo emparelhado (E2EE) de ${client.name}? Para voltar a enviar mensagens encriptadas ou via App, será necessário emparelhar novamente.") },
            confirmButton = {
                Button(
                    onClick = {
                        showUnlinkConfirmation = false
                        viewModel.unlinkClientDevice(client.id)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Desvincular")
                }
            },
            dismissButton = {
                TextButton(onClick = { showUnlinkConfirmation = false }) {
                    Text("Cancelar")
                }
            }
        )
    }
}

private fun generateQrImageBitmap(content: String, sizePx: Int = 512): ImageBitmap? {
    return try {
        val qr = QrCodeGenerator.encode(content) ?: return null
        val scale = maxOf(1, sizePx / qr.size)
        val dim = qr.size * scale
        val bmp = Bitmap.createBitmap(dim, dim, Bitmap.Config.RGB_565)
        for (y in 0 until qr.size) {
            for (x in 0 until qr.size) {
                val color = if (qr.get(x, y)) android.graphics.Color.BLACK else android.graphics.Color.WHITE
                for (dy in 0 until scale) {
                    for (dx in 0 until scale) {
                        bmp.setPixel(x * scale + dx, y * scale + dy, color)
                    }
                }
            }
        }
        bmp.asImageBitmap()
    } catch (_: Exception) {
        null
    }
}
