package com.mattaatta.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mattaatta.crypto.QrCodeGenerator
import com.mattaatta.model.Phone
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
    var showAddPhoneDialog by remember { mutableStateOf(false) }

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
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.WarningAmber,
                                        contentDescription = "Sem número registado",
                                        tint = Color(0xFFF59E0B),
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        "Telemóvel: Nenhum registado",
                                        color = MaterialTheme.colorScheme.error,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = { showAddPhoneDialog = true },
                                modifier = Modifier.height(32.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp)
                            ) {
                                Text("+ Adicionar número", fontSize = 11.sp, maxLines = 1)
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

    if (showAddPhoneDialog) {
        val mozPhoneRegex = remember { Regex("^8[2-8]\\d{7}$") }
        fun normalizeMoz9(raw: String): String {
            val digits = raw.filter { it.isDigit() }
            return when {
                digits.startsWith("00258") && digits.length >= 14 -> digits.drop(5).take(9)
                digits.startsWith("258") && digits.length == 12 -> digits.drop(3)
                else -> digits
            }
        }

        val existingPhoneOwners = remember(viewModel.clients) {
            buildMap<String, Pair<Int, String>> {
                viewModel.clients.forEach { c ->
                    c.phones.forEach { p ->
                        val norm = normalizeMoz9(p.number)
                        if (norm.length == 9) put(norm, c.id to c.name)
                    }
                }
            }
        }

        val pendingPhones = remember { mutableStateListOf("" to false) }
        val rowErrors = pendingPhones.mapIndexed { idx, (num, _) ->
            when {
                num.isEmpty() -> null
                num.length == 1 && num != "8" -> "Deve iniciar por 82–88"
                num.length >= 2 && num.substring(0, 2) !in setOf("82", "83", "84", "85", "86", "87", "88") -> "Prefixo inválido (82–88)"
                num.length < 9 -> "Informe 9 dígitos (${num.length}/9)"
                !mozPhoneRegex.matches(num) -> "Número inválido (82–88, 9 dígitos)"
                pendingPhones.take(idx).any { it.first == num } -> "Número repetido acima"
                existingPhoneOwners.containsKey(num) -> {
                    val (ownerId, ownerName) = existingPhoneOwners.getValue(num)
                    if (ownerId == client.id) "Já registado neste cliente" else "Já usado por $ownerName"
                }
                else -> null
            }
        }
        val nonEmptyCount = pendingPhones.count { it.first.isNotEmpty() }
        val canSavePhones = nonEmptyCount > 0 && pendingPhones.indices.all { idx ->
            pendingPhones[idx].first.isEmpty() || rowErrors[idx] == null
        }
        val canAddAnotherPhone = pendingPhones.isNotEmpty() &&
            pendingPhones.last().first.length == 9 &&
            rowErrors.last() == null

        AlertDialog(
            onDismissRequest = { showAddPhoneDialog = false },
            title = { Text("Adicionar Número(s)", fontSize = 15.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        "9 dígitos (82–88) para ${client.name}. Toque no cadeado para encriptar.",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    pendingPhones.forEachIndexed { idx, (digits, isEncrypted) ->
                        val err = rowErrors[idx]
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(36.dp)
                                        .border(
                                            width = if (err != null) 1.5.dp else 1.dp,
                                            color = if (err != null) {
                                                MaterialTheme.colorScheme.error
                                            } else {
                                                MaterialTheme.colorScheme.outline
                                            },
                                            shape = RoundedCornerShape(8.dp)
                                        )
                                        .padding(horizontal = 8.dp),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "+258 ",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Box(
                                            modifier = Modifier.weight(1f),
                                            contentAlignment = Alignment.CenterStart
                                        ) {
                                            if (digits.isEmpty()) {
                                                Text(
                                                    text = "841234567",
                                                    fontSize = 12.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                                                )
                                            }
                                            BasicTextField(
                                                value = digits,
                                                onValueChange = { input ->
                                                    val clean = input.filter { it.isDigit() }.take(9)
                                                    pendingPhones[idx] = clean to isEncrypted
                                                },
                                                singleLine = true,
                                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                                textStyle = LocalTextStyle.current.copy(
                                                    fontSize = 13.sp,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                ),
                                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .size(32.dp)
                                        .clickable { pendingPhones[idx] = digits to !isEncrypted },
                                    contentAlignment = Alignment.Center
                                ) {
                                    EncryptionPadlockIcon(
                                        locked = isEncrypted,
                                        unlockedColor = MaterialTheme.colorScheme.onSurface,
                                        shackleStrokeFraction = 0.115f,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                                if (pendingPhones.size > 1) {
                                    IconButton(
                                        onClick = { pendingPhones.removeAt(idx) },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Remover número",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                            if (err != null) {
                                Text(
                                    text = err,
                                    color = MaterialTheme.colorScheme.error,
                                    fontSize = 10.sp,
                                    modifier = Modifier.padding(start = 6.dp, top = 1.dp)
                                )
                            }
                        }
                    }
                    TextButton(
                        onClick = { if (canAddAnotherPhone) pendingPhones.add("" to false) },
                        enabled = canAddAnotherPhone,
                        modifier = Modifier.fillMaxWidth().height(34.dp),
                        contentPadding = PaddingValues(0.dp)
                    ) {
                        Text("+ Outro número", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = canSavePhones,
                    onClick = {
                        val newPhones = pendingPhones.mapNotNull { (digits, enc) ->
                            if (mozPhoneRegex.matches(digits)) Phone(number = "+258$digits", encrypted = enc) else null
                        }.distinctBy { it.number }
                        if (newPhones.isNotEmpty()) {
                            viewModel.updateClient(client.copy(phones = client.phones + newPhones))
                            showAddPhoneDialog = false
                        }
                    }
                ) {
                    Text("Guardar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddPhoneDialog = false }) {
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
