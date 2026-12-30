package com.mattaatta.ui.screens

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.PlayArrow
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mattaatta.crypto.QrCodeGenerator
import com.mattaatta.model.Route
import com.mattaatta.model.RouteSelectionState
import com.mattaatta.model.formatCurrency
import com.mattaatta.viewmodel.MainViewModel
import com.mattaatta.viewmodel.Screen
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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

    var messageText by remember { mutableStateOf("") }
    var showSendConfirmation by remember { mutableStateOf(false) }
    var showEarphoneWarning by remember { mutableStateOf(false) }
    var showSimConsentDialog by remember { mutableStateOf(false) }
    var showUnlinkConfirmation by remember { mutableStateOf(false) }
    var showRepairConfirmation by remember { mutableStateOf(false) }
    val allRoutes = remember { listOf(Route.SIM, Route.APP_DIRETO, Route.TWILIO) }
    val routeLabels = remember {
        mapOf(
            Route.SIM to "SIM",
            Route.APP_DIRETO to "App",
            Route.TWILIO to "Gateway"
        )
    }
    val routeStates = remember {
        mutableStateMapOf<Route, RouteSelectionState>().apply {
            val saved = viewModel.lastRouteStates
            allRoutes.forEach { r -> this[r] = saved[r] ?: RouteSelectionState.NONE }
            if (values.all { it == RouteSelectionState.NONE }) {
                this[Route.SIM] = RouteSelectionState.PLAIN
            }
        }
    }

    val clientMessages = viewModel.messages.filter { it.clientId == clientId }

    Scaffold { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .imePadding()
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
                            Text(
                                text = "Auricular Conectado: ${if (client.earphoneConnected) "Sim" else "Não (Necessário para ler mensagens)"}",
                                color = if (client.earphoneConnected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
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

                item {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Mensagens", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }

                items(clientMessages) { msg ->
                    val isEncrypted = viewModel.isEncryptedMessagePayload(msg.text) || msg.route == Route.DIRECT_ENCRYPTED
                    val displayText = viewModel.decryptMessageText(msg.text, client.link?.key)
                    val routeTag = when (msg.route) {
                        Route.SIM -> "SIM"
                        Route.APP_DIRETO -> "App"
                        Route.DIRECT_ENCRYPTED -> "App 🔒"
                        Route.TWILIO -> "Gateway"
                        else -> msg.route.name
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = if (msg.sentByOperator) Arrangement.End else Arrangement.Start
                    ) {
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = if (msg.sentByOperator) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.widthIn(max = 280.dp)
                        ) {
                            Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = if (isEncrypted && msg.route != Route.DIRECT_ENCRYPTED) "$routeTag 🔒" else routeTag,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = displayText,
                                        modifier = Modifier.weight(1f, fill = false),
                                        fontSize = 13.sp
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    IconButton(
                                        onClick = {
                                            if (client.earphoneConnected) {
                                                onSpeak(displayText)
                                            } else {
                                                showEarphoneWarning = true
                                            }
                                        },
                                        modifier = Modifier.size(24.dp)
                                    ) {
                                        Icon(Icons.Default.PlayArrow, contentDescription = "Ler por voz", modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                allRoutes.forEach { route ->
                    val st = routeStates[route] ?: RouteSelectionState.NONE
                    RouteChipWithLockBadge(
                        label = routeLabels[route] ?: route.name,
                        state = st,
                        onClick = { routeStates[route] = st.next() }
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 38.dp, max = 110.dp)
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    contentAlignment = Alignment.BottomStart
                ) {
                    if (messageText.isEmpty()) {
                        Text("Escrever mensagem...", color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f), fontSize = 12.sp)
                    }
                    BasicTextField(
                        value = messageText,
                        onValueChange = { if (it.length <= 500) messageText = it },
                        modifier = Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        textStyle = LocalTextStyle.current.copy(fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                IconButton(
                    onClick = {
                        val anyRoute = routeStates.values.any { it != RouteSelectionState.NONE }
                        if (messageText.isNotBlank() && anyRoute) {
                            showSendConfirmation = true
                        }
                    },
                    colors = IconButtonDefaults.iconButtonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Enviar", tint = MaterialTheme.colorScheme.onPrimary)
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

    // Send confirmation dialog
    if (showSendConfirmation) {
        val chosenSummary = allRoutes.mapNotNull { r ->
            when (routeStates[r] ?: RouteSelectionState.NONE) {
                RouteSelectionState.NONE -> null
                RouteSelectionState.PLAIN -> routeLabels[r] ?: r.name
                RouteSelectionState.ENCRYPTED -> "${routeLabels[r] ?: r.name} 🔒"
            }
        }.joinToString(", ")
        val twilioNeedsFallback = (routeStates[Route.TWILIO] ?: RouteSelectionState.NONE) != RouteSelectionState.NONE && !viewModel.twilioConfigured
        AlertDialog(
            onDismissRequest = { showSendConfirmation = false },
            title = { Text("Confirmar Envio") },
            text = { Text("Deseja enviar esta mensagem para ${client.name} via $chosenSummary?") },
            confirmButton = {
                Button(onClick = {
                    showSendConfirmation = false
                    viewModel.updateLastRouteStates(routeStates.toMap())
                    if (twilioNeedsFallback) {
                        showSimConsentDialog = true
                    } else {
                        allRoutes.forEach { r ->
                            val st = routeStates[r] ?: RouteSelectionState.NONE
                            if (st != RouteSelectionState.NONE) {
                                viewModel.sendMessage(clientId, messageText, r, encrypt = (st == RouteSelectionState.ENCRYPTED))
                            }
                        }
                        messageText = ""
                    }
                }) {
                    Text("Confirmar e Enviar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSendConfirmation = false }) {
                    Text("Cancelar")
                }
            }
        )
    }

    // SIM Consent Dialog when Twilio is not configured
    if (showSimConsentDialog) {
        val twilioEnc = routeStates[Route.TWILIO] == RouteSelectionState.ENCRYPTED
        AlertDialog(
            onDismissRequest = { showSimConsentDialog = false },
            title = { Text("Consentimento de Envio via SIM Local") },
            text = { Text("O serviço de envio de mensagens (Twilio) não está configurado nas definições. Deseja enviar esta mensagem através do SIM local?") },
            confirmButton = {
                Button(onClick = {
                    val sentRoutes = mutableSetOf<Route>()
                    allRoutes.forEach { r ->
                        val st = routeStates[r] ?: RouteSelectionState.NONE
                        if (st != RouteSelectionState.NONE) {
                            val targetRoute = if (r == Route.TWILIO) Route.SIM else r
                            val enc = if (r == Route.TWILIO) twilioEnc else (st == RouteSelectionState.ENCRYPTED)
                            if (targetRoute !in sentRoutes) {
                                sentRoutes.add(targetRoute)
                                viewModel.sendMessage(clientId, messageText, targetRoute, encrypt = enc)
                            }
                        }
                    }
                    messageText = ""
                    showSimConsentDialog = false
                }) {
                    Text("Consentir e Enviar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSimConsentDialog = false }) {
                    Text("Cancelar")
                }
            }
        )
    }

    // Earphone warning dialog
    if (showEarphoneWarning) {
        AlertDialog(
            onDismissRequest = { showEarphoneWarning = false },
            title = { Text("Auricular Desconectado") },
            text = { Text("As mensagens só podem ser lidas por voz (decifradas) se o auricular estiver ligado/conectado.") },
            confirmButton = {
                Button(onClick = { showEarphoneWarning = false }) {
                    Text("OK")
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
