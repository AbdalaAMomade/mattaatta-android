package com.mattaatta.ui.screens

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.mattaatta.viewmodel.MainViewModel
import kotlinx.coroutines.delay
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun SettingsScreen(
    viewModel: MainViewModel,
    onScanQrClick: () -> Unit,
    onSpeakRepeated: (String, Int) -> Unit = { _, _ -> }
) {
    var url by remember { mutableStateOf(viewModel.firebaseUrl) }
    var apiKey by remember { mutableStateOf(viewModel.firebaseApiKey) }
    var projectId by remember { mutableStateOf(viewModel.firebaseProjectId) }
    var nameInput by remember { mutableStateOf("") }
    var emailInput by remember { mutableStateOf("") }
    var phoneInput by remember { mutableStateOf("") }
    var passInput by remember { mutableStateOf("") }
    var loginError by remember { mutableStateOf(false) }
    var authMessage by remember { mutableStateOf<String?>(null) }

    // Dialog & credential edit states
    var showSuperEditDialog by remember { mutableStateOf(false) }
    var showSuperConfirmDialog by remember { mutableStateOf(false) }
    var tempNewIdentifier by remember { mutableStateOf(viewModel.superOperatorEmail) }
    var tempNewPass by remember { mutableStateOf("") }
    var oldPassConfirmInput by remember { mutableStateOf("") }
    var resultOutcomeMessage by remember { mutableStateOf<String?>(null) }

    // Collapsible states
    var showSuperOperatorPanelDialog by remember { mutableStateOf(false) }
    var isFirebaseExpanded by remember { mutableStateOf(false) }
    var isFirebaseEditable by remember { mutableStateOf(false) }
    var isSimConfigExpanded by remember { mutableStateOf(false) }
    var isGeneralSettingsExpanded by remember { mutableStateOf(false) }
    var isQrPairingExpanded by remember { mutableStateOf(false) }
    var isClientTtsExpanded by remember { mutableStateOf(false) }
    var isRegisterOperatorExpanded by remember { mutableStateOf(false) }
    var isClientPairingExpanded by remember { mutableStateOf(false) }
    var isOperatorLoginExpanded by remember { mutableStateOf(false) }
    var operatorAuthMode by remember { mutableStateOf<String?>(null) } // null, "LOGIN", "REGISTER"

    DisposableEffect(Unit) {
        onDispose {
            showSuperOperatorPanelDialog = false
            isFirebaseExpanded = false
            isSimConfigExpanded = false
            isGeneralSettingsExpanded = false
            isQrPairingExpanded = false
            isClientTtsExpanded = false
            isRegisterOperatorExpanded = false
            isClientPairingExpanded = false
            isOperatorLoginExpanded = false
            operatorAuthMode = null
        }
    }

    // Dialog states
    var showInstitutionsDialog by remember { mutableStateOf(false) }
    var showPlayersDialog by remember { mutableStateOf(false) }
    var showAddPlayerDialog by remember { mutableStateOf(false) }
    var longClickedPlayerId by remember { mutableStateOf<String?>(null) }
    var playerToEdit by remember { mutableStateOf<com.mattaatta.model.Player?>(null) }
    var playerToDelete by remember { mutableStateOf<com.mattaatta.model.Player?>(null) }
    var showClientSelectionForQrDialog by remember { mutableStateOf(false) }
    var showActualQrDialog by remember { mutableStateOf(false) }
    var clientForQrGenerated by remember { mutableStateOf<com.mattaatta.model.Client?>(null) }
    var showSmsPairingDialog by remember { mutableStateOf(false) }
    var confirmDialogAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    var confirmDialogTitle by remember { mutableStateOf("") }
    var confirmDialogMessage by remember { mutableStateOf("") }
    var showLogoutPasswordDialog by remember { mutableStateOf(false) }
    var logoutPasswordInput by remember { mutableStateOf("") }
    var logoutPasswordError by remember { mutableStateOf<String?>(null) }
    var logoutVerifying by remember { mutableStateOf(false) }
    var longClickedOperatorUid by remember { mutableStateOf<String?>(null) }
    var operatorForClientsDialog by remember { mutableStateOf<com.mattaatta.model.OperatorUser?>(null) }
    var showDeactivateAllPasswordDialog by remember { mutableStateOf(false) }
    var deactivateAllPasswordInput by remember { mutableStateOf("") }
    var deactivateAllPasswordError by remember { mutableStateOf<String?>(null) }
    var deactivateAllVerifying by remember { mutableStateOf(false) }
    var showOperatorRegSuccessDialog by remember { mutableStateOf<String?>(null) }

    var newInstInput by remember { mutableStateOf("") }

    // Long click toggle state for trash can & edit icons
    var longClickedInst by remember { mutableStateOf<String?>(null) }
    var longClickedCourse by remember { mutableStateOf<Pair<String, String>?>(null) }
    var longClickedDisc by remember { mutableStateOf<Triple<String, String, String>?>(null) }

    // Edit states & dialog states
    var instToEdit by remember { mutableStateOf<String?>(null) }
    var courseToEdit by remember { mutableStateOf<Pair<String, String>?>(null) }
    var discToEdit by remember { mutableStateOf<Triple<String, String, String>?>(null) }

    // Import course dialog state
    var showImportDialogForInst by remember { mutableStateOf<String?>(null) }

    // Deletion states & warning dialogs
    var instToDelete by remember { mutableStateOf<String?>(null) }
    var instInUseWarning by remember { mutableStateOf<String?>(null) }

    var courseToDelete by remember { mutableStateOf<Pair<String, String>?>(null) }
    var courseInUseWarning by remember { mutableStateOf<String?>(null) }

    var discToDelete by remember { mutableStateOf<Triple<String, String, String>?>(null) }
    var discInUseWarning by remember { mutableStateOf<String?>(null) }

    var expandedInstitution by remember { mutableStateOf<String?>(null) }

    val context = LocalContext.current

    Box(modifier = Modifier.fillMaxSize()) {
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(start = 16.dp, top = 16.dp, end = 16.dp)
                .imePadding(),
            contentPadding = PaddingValues(bottom = 250.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header: Profile & Active Role Status Card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = when {
                            viewModel.isSuperOperator -> MaterialTheme.colorScheme.primaryContainer
                            viewModel.isOperatorMode -> MaterialTheme.colorScheme.secondaryContainer
                            else -> MaterialTheme.colorScheme.surfaceVariant
                        }
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            val roleText = when {
                                viewModel.isSuperOperator -> "👑 Papel: Super-Operador"
                                viewModel.isOperatorMode -> "👔 Papel: Operador (Gestor)"
                                else -> "👤 Papel: Cliente"
                            }
                            Text(
                                text = roleText,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                            val currentEmail = viewModel.currentOperatorEmail
                            if (currentEmail != null && viewModel.isOperatorMode) {
                                Text(
                                    text = currentEmail,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }

                        if (viewModel.isOperatorMode) {
                            IconButton(
                                onClick = {
                                    val roleLabel = if (viewModel.isSuperOperator) "Super-Operador" else "Operador"
                                    confirmDialogTitle = "Terminar Sessão"
                                    confirmDialogMessage = "Deseja realmente terminar a sessão de $roleLabel? Será solicitada a palavra-passe no passo seguinte."
                                    confirmDialogAction = {
                                        logoutPasswordInput = ""
                                        logoutPasswordError = null
                                        logoutVerifying = false
                                        showLogoutPasswordDialog = true
                                    }
                                },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PowerSettingsNew,
                                    contentDescription = "Terminar Sessão",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
            }

            if (viewModel.isOperatorMode) {
                // ================= OPERATOR SETTINGS =================

                if (!viewModel.isSuperOperator) {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f))
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("👔 Painel de Controlo do Operador", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = MaterialTheme.colorScheme.secondary)
                                Text("Gestor Ativo: ${viewModel.currentOperatorEmail ?: "Operador"}", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                Text("Sessão ativa e mantida. Utilize os cartões abaixo para gerir clientes, SMS, instituições e horários.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }

                // 🏛️ Card 1 (Inamovível/Primeiro Card): Gestão de Instituições, Cursos e Disciplinas
                item {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showInstitutionsDialog = true },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.3f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "🏛️ Gestão de Instituições, Cursos e Disciplinas",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    "Toque para abrir o gestor hierárquico de instituições, cursos e horários",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { showInstitutionsDialog = true }) {
                                Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Abrir Gestor")
                            }
                        }
                    }
                }

                // 👥 Gestão de Jogadores (colaboradores que tutelam clientes em dias de exame)
                item {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showPlayersDialog = true },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "👥 Gestão de Jogadores (${viewModel.players.size})",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    "Adicionar, editar ou remover colaboradores que tutelam clientes",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            IconButton(onClick = { showPlayersDialog = true }) {
                                Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Abrir Gestão de Jogadores")
                            }
                        }
                    }
                }

                // 👑 Card 2 (Apenas Super-Operador): Painel de Controlo do Super-Operador
                if (viewModel.isSuperOperator) {
                    item {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showSuperOperatorPanelDialog = true }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        "👑 Painel de Controlo do Super-Operador",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 15.sp,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        "Toque para abrir a gestão de operadores, autorizações e bloqueio remoto",
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowDown,
                                    contentDescription = "Abrir Painel de Controlo"
                                )
                            }
                        }
                    }
                }

                // 🔥 Card 3 (Apenas Super-Operador): Configuração Firebase & Nuvem
                if (viewModel.isSuperOperator) {
                    item {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .combinedClickable(
                                            onClick = { isFirebaseExpanded = !isFirebaseExpanded },
                                            onLongClick = { isFirebaseEditable = !isFirebaseEditable }
                                        ),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("🔥 Configuração Firebase & Nuvem", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = MaterialTheme.colorScheme.primary)
                                    Icon(
                                        imageVector = if (isFirebaseExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                        contentDescription = "Expandir/Colapsar"
                                    )
                                }

                                if (isFirebaseExpanded) {
                                    Text(
                                        text = if (isFirebaseEditable) "Edição Desbloqueada (Prima longamente no título para bloquear)" else "Modo de Leitura (Prima longamente no título para editar)",
                                        fontSize = 11.sp,
                                        color = if (isFirebaseEditable) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )

                                    OutlinedTextField(
                                        value = url,
                                        onValueChange = { if (isFirebaseEditable) url = it },
                                        enabled = isFirebaseEditable,
                                        label = { Text("URL da Base de Dados Firebase") },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    OutlinedTextField(
                                        value = apiKey,
                                        onValueChange = { if (isFirebaseEditable) apiKey = it },
                                        enabled = isFirebaseEditable,
                                        label = { Text("Web API Key") },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    OutlinedTextField(
                                        value = projectId,
                                        onValueChange = { if (isFirebaseEditable) projectId = it },
                                        enabled = isFirebaseEditable,
                                        label = { Text("ID do Projeto") },
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    if (isFirebaseEditable) {
                                        Button(
                                            onClick = {
                                                viewModel.updateFirebaseConfig(url, apiKey, projectId)
                                                isFirebaseEditable = false
                                            },
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text("Guardar Configuração", maxLines = 1)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 📱 Card 4: Configuração de Cartão SIM (Dual-SIM)
                item {
                    LaunchedEffect(Unit) {
                        viewModel.refreshSims()
                    }
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { isSimConfigExpanded = !isSimConfigExpanded },
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("📱 Configuração de Cartão SIM para Envio de SMS", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Icon(
                                    imageVector = if (isSimConfigExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                    contentDescription = "Expandir/Colapsar"
                                )
                            }

                            if (isSimConfigExpanded) {
                                Text("Selecione o cartão SIM a utilizar para enviar comprovativos e SMS:", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

                                val sims = viewModel.availableSims
                                if (sims.isEmpty()) {
                                    Text("Nenhum SIM detetado ou permissões pendentes.", fontSize = 11.sp, color = MaterialTheme.colorScheme.error)
                                    Button(onClick = { viewModel.refreshSims() }, modifier = Modifier.height(32.dp)) {
                                        Text("Atualizar SIMs", fontSize = 11.sp)
                                    }
                                } else {
                                    sims.forEach { sim ->
                                        val isSelected = viewModel.selectedSimSubscriptionId == sim.subscriptionId
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(32.dp)
                                                .clickable { viewModel.updateSelectedSimSubscriptionId(sim.subscriptionId) },
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text("${sim.displayName} (${sim.carrierName.ifBlank { "Slot ${sim.slotIndex + 1}" }})", fontSize = 12.sp)
                                            RadioButton(
                                                selected = isSelected,
                                                onClick = { viewModel.updateSelectedSimSubscriptionId(sim.subscriptionId) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // 🌐 Card 4.5: Configuração de Gateways SMS (Twilio, Vonage, MessageBird)
                if (viewModel.isOperatorMode || viewModel.isSuperOperator) {
                    item {
                        var isGatewayExpanded by remember { mutableStateOf(false) }
                        var editingConfig by remember(viewModel.smsGatewayConfig) {
                            mutableStateOf(viewModel.smsGatewayConfig)
                        }
                        var gatewayFeedback by remember { mutableStateOf<String?>(null) }
                        var gatewayFeedbackIsError by remember { mutableStateOf(false) }
                        val activeProvider = editingConfig.activeProvider

                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { isGatewayExpanded = !isGatewayExpanded },
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            "🌐 Configuração de Gateways SMS",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp
                                        )
                                        val activeCfg = viewModel.smsGatewayConfig
                                        val statusLabel = if (activeCfg.isActiveConfigured()) "Configurado" else "Não configurado"
                                        Text(
                                            "Ativo: ${activeCfg.activeProvider.label} • $statusLabel",
                                            fontSize = 11.sp,
                                            color = if (activeCfg.isActiveConfigured()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Icon(
                                        imageVector = if (isGatewayExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                        contentDescription = "Expandir/Colapsar"
                                    )
                                }

                                if (isGatewayExpanded) {
                                    Text(
                                        "Escolha o gateway ativo usado ao enviar pela rota Gateway (credenciais guardadas de forma encriptada no telemóvel):",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        com.mattaatta.gateway.SmsGatewayProvider.entries.forEach { provider ->
                                            val isSelected = activeProvider == provider
                                            val configured = editingConfig.isProviderConfigured(provider)
                                            FilterChip(
                                                selected = isSelected,
                                                onClick = {
                                                    editingConfig = editingConfig.copy(activeProvider = provider)
                                                    gatewayFeedback = null
                                                },
                                                label = {
                                                    Text(
                                                        text = if (configured) "${provider.label} ✓" else provider.label,
                                                        fontSize = 11.sp,
                                                        maxLines = 1
                                                    )
                                                },
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }

                                    when (activeProvider) {
                                        com.mattaatta.gateway.SmsGatewayProvider.TWILIO -> {
                                            OutlinedTextField(
                                                value = editingConfig.twilioAccountSid,
                                                onValueChange = { editingConfig = editingConfig.copy(twilioAccountSid = it); gatewayFeedback = null },
                                                label = { Text("Account SID (AC...)") },
                                                singleLine = true,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                            OutlinedTextField(
                                                value = editingConfig.twilioAuthToken,
                                                onValueChange = { editingConfig = editingConfig.copy(twilioAuthToken = it); gatewayFeedback = null },
                                                label = { Text("Auth Token") },
                                                singleLine = true,
                                                visualTransformation = PasswordVisualTransformation(),
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                            OutlinedTextField(
                                                value = editingConfig.twilioFrom,
                                                onValueChange = { editingConfig = editingConfig.copy(twilioFrom = it); gatewayFeedback = null },
                                                label = { Text("Remetente / Número From (ex: +15005550006)") },
                                                singleLine = true,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                        com.mattaatta.gateway.SmsGatewayProvider.VONAGE -> {
                                            OutlinedTextField(
                                                value = editingConfig.vonageApiKey,
                                                onValueChange = { editingConfig = editingConfig.copy(vonageApiKey = it); gatewayFeedback = null },
                                                label = { Text("API Key") },
                                                singleLine = true,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                            OutlinedTextField(
                                                value = editingConfig.vonageApiSecret,
                                                onValueChange = { editingConfig = editingConfig.copy(vonageApiSecret = it); gatewayFeedback = null },
                                                label = { Text("API Secret") },
                                                singleLine = true,
                                                visualTransformation = PasswordVisualTransformation(),
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                            OutlinedTextField(
                                                value = editingConfig.vonageFrom,
                                                onValueChange = { editingConfig = editingConfig.copy(vonageFrom = it); gatewayFeedback = null },
                                                label = { Text("Remetente / From (ex: Mattaatta ou número)") },
                                                singleLine = true,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                        com.mattaatta.gateway.SmsGatewayProvider.MESSAGE_BIRD -> {
                                            OutlinedTextField(
                                                value = editingConfig.messageBirdApiKey,
                                                onValueChange = { editingConfig = editingConfig.copy(messageBirdApiKey = it); gatewayFeedback = null },
                                                label = { Text("API Key (AccessKey)") },
                                                singleLine = true,
                                                visualTransformation = PasswordVisualTransformation(),
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                            OutlinedTextField(
                                                value = editingConfig.messageBirdOriginator,
                                                onValueChange = { editingConfig = editingConfig.copy(messageBirdOriginator = it); gatewayFeedback = null },
                                                label = { Text("Originator / Remetente (ex: Mattaatta)") },
                                                singleLine = true,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    }

                                    gatewayFeedback?.let { msg ->
                                        Text(
                                            text = msg,
                                            fontSize = 11.sp,
                                            color = if (gatewayFeedbackIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                                        )
                                    }

                                    Button(
                                        onClick = {
                                            viewModel.updateSmsGatewayConfig(editingConfig)
                                            if (editingConfig.isActiveConfigured()) {
                                                gatewayFeedbackIsError = false
                                                gatewayFeedback = "Gateway ${activeProvider.label} guardado e ativado com sucesso."
                                            } else {
                                                gatewayFeedbackIsError = true
                                                gatewayFeedback = "Gateway ${activeProvider.label} selecionado, mas faltam credenciais obrigatórias."
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text("Guardar e Ativar ${activeProvider.label}", maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }

                // 💾 Card 5: Definições Gerais & Backup
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { isGeneralSettingsExpanded = !isGeneralSettingsExpanded },
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("💾 Definições Gerais & Backup de Dados", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Icon(
                                    imageVector = if (isGeneralSettingsExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                    contentDescription = "Expandir/Colapsar"
                                )
                            }

                            if (isGeneralSettingsExpanded) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Ocultar Valores Financeiros (*,** MT)", fontSize = 12.sp)
                                    Switch(
                                        checked = viewModel.maskFinancialInfo,
                                        onCheckedChange = { viewModel.toggleMaskFinancialInfo() }
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Ocultar informação financeira no app do cliente", fontSize = 12.sp)
                                        Text(
                                            "Os comprovativos de pagamento por SMS continuam a ser enviados.",
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = viewModel.hideFinancialInfoInClientApp,
                                        onCheckedChange = { viewModel.updateHideFinancialInfoInClientApp(it) }
                                    )
                                }
                                HorizontalDivider()
                                val undeliveredCount = viewModel.getUndeliveredMessages().size
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        "Reenvio de Mensagens Pendentes",
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.sp
                                    )
                                    Text(
                                        if (undeliveredCount > 0) {
                                            "Existem $undeliveredCount mensagem(ns) sem confirmação de entrega positiva."
                                        } else {
                                            "Todas as mensagens enviadas têm estado de entrega positivo."
                                        },
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Button(
                                        enabled = undeliveredCount > 0 && !viewModel.isResendingUndeliveredEncrypted,
                                        onClick = {
                                            confirmDialogTitle = "Reenviar Mensagens Pendentes"
                                            confirmDialogMessage = "Deseja repetir automaticamente o envio das $undeliveredCount mensagem(ns) que não tiveram estado de entrega positivo pela sua rota original?"
                                            confirmDialogAction = {
                                                viewModel.resendUndeliveredMessages(encryptedOnly = false)
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            if (viewModel.isResendingUndeliveredEncrypted) {
                                                "A reenviar mensagens pendentes..."
                                            } else {
                                                "Reenviar Pendentes ($undeliveredCount)"
                                            },
                                            maxLines = 1
                                        )
                                    }
                                    viewModel.lastResendSummary?.let { summary ->
                                        Text(
                                            summary,
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                "Reenvio automático de pendentes",
                                                fontWeight = FontWeight.Medium,
                                                fontSize = 12.sp
                                            )
                                            Text(
                                                if (viewModel.autoRetryPendingEnabled) {
                                                    "A cada ${viewModel.autoRetryPendingIntervalMinutes} min, até ${viewModel.autoRetryPendingMaxAttempts} tentativa(s) (App e SMS/SIM)."
                                                } else {
                                                    "Desativado"
                                                },
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Switch(
                                            checked = viewModel.autoRetryPendingEnabled,
                                            onCheckedChange = { viewModel.updateAutoRetryPendingEnabled(it) }
                                        )
                                    }
                                    if (viewModel.autoRetryPendingEnabled) {
                                        Column(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalArrangement = Arrangement.spacedBy(2.dp)
                                        ) {
                                            Text(
                                                "Intervalo: ${viewModel.autoRetryPendingIntervalMinutes} min",
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Slider(
                                                value = viewModel.autoRetryPendingIntervalMinutes.toFloat(),
                                                onValueChange = { raw ->
                                                    val snapped = ((raw / 5f).toInt() * 5).coerceIn(
                                                        com.mattaatta.worker.PendingRetryPolicy.MIN_INTERVAL_MINUTES,
                                                        com.mattaatta.worker.PendingRetryPolicy.MAX_INTERVAL_MINUTES
                                                    )
                                                    viewModel.updateAutoRetryPendingIntervalMinutes(snapped)
                                                },
                                                valueRange = com.mattaatta.worker.PendingRetryPolicy.MIN_INTERVAL_MINUTES.toFloat()..com.mattaatta.worker.PendingRetryPolicy.MAX_INTERVAL_MINUTES.toFloat(),
                                                steps = 10,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                            Text(
                                                "Máximo de tentativas: ${viewModel.autoRetryPendingMaxAttempts}",
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            Slider(
                                                value = viewModel.autoRetryPendingMaxAttempts.toFloat(),
                                                onValueChange = { raw ->
                                                    viewModel.updateAutoRetryPendingMaxAttempts(
                                                        kotlin.math.round(raw).toInt()
                                                    )
                                                },
                                                valueRange = com.mattaatta.worker.PendingRetryPolicy.MIN_MAX_ATTEMPTS.toFloat()..com.mattaatta.worker.PendingRetryPolicy.MAX_MAX_ATTEMPTS.toFloat(),
                                                steps = 8,
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        }
                                    }
                                }
                                val missingPhoneCount = viewModel.getClientsWithoutPhone().size
                                val notifContext = LocalContext.current
                                val notifPermLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                                    contract = androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
                                ) { _ -> }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            "Lembrete de Números Pendentes",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            if (viewModel.missingPhoneReminderDays > 0) {
                                                "Ativo: notifica a cada ${viewModel.missingPhoneReminderDays} dia(s) ($missingPhoneCount sem nº)"
                                            } else {
                                                "Desativado"
                                            },
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = viewModel.missingPhoneReminderDays > 0,
                                        onCheckedChange = { enable ->
                                            if (enable) {
                                                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU &&
                                                    androidx.core.content.ContextCompat.checkSelfPermission(
                                                        notifContext,
                                                        android.Manifest.permission.POST_NOTIFICATIONS
                                                    ) != android.content.pm.PackageManager.PERMISSION_GRANTED
                                                ) {
                                                    notifPermLauncher.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                                                }
                                                viewModel.updateMissingPhoneReminderDays(
                                                    com.mattaatta.worker.MissingPhoneReminderHelper.DEFAULT_DAYS
                                                )
                                            } else {
                                                viewModel.updateMissingPhoneReminderDays(0)
                                            }
                                        }
                                    )
                                }
                                if (viewModel.missingPhoneReminderDays > 0) {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text("Intervalo de notificação:", fontSize = 12.sp)
                                            Text(
                                                "${viewModel.missingPhoneReminderDays} dia(s) (máx. ${com.mattaatta.worker.MissingPhoneReminderHelper.MAX_DAYS})",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        Slider(
                                            value = viewModel.missingPhoneReminderDays.toFloat(),
                                            onValueChange = { viewModel.updateMissingPhoneReminderDays(it.toInt()) },
                                            valueRange = com.mattaatta.worker.MissingPhoneReminderHelper.MIN_DAYS.toFloat()..com.mattaatta.worker.MissingPhoneReminderHelper.MAX_DAYS.toFloat()
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Tema Escuro", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                        Text(
                                            if (viewModel.darkThemeEnabled) "Ativado (recomendado)" else "Desativado (tema claro)",
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = viewModel.darkThemeEnabled,
                                        onCheckedChange = { viewModel.updateDarkThemeEnabled(it) }
                                    )
                                }

                                HorizontalDivider()

                                // Auto-exclusão de mensagens enviadas pela rota App (1..120 min)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Apagar automaticamente (Rota App)", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                        Text(
                                            if (viewModel.appMsgAutoDeleteEnabled) {
                                                "Apaga em todos os dispositivos após ${viewModel.appMsgAutoDeleteMinutes} min"
                                            } else {
                                                "Desativado (mensagens permanecem até apagar manualmente)"
                                            },
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = viewModel.appMsgAutoDeleteEnabled,
                                        onCheckedChange = { viewModel.updateAppMsgAutoDeleteEnabled(it) }
                                    )
                                }
                                if (viewModel.appMsgAutoDeleteEnabled) {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text("Tempo até apagar:", fontSize = 12.sp)
                                            Text(
                                                "${viewModel.appMsgAutoDeleteMinutes} min (máx. 120)",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        Slider(
                                            value = viewModel.appMsgAutoDeleteMinutes.toFloat(),
                                            onValueChange = { viewModel.updateAppMsgAutoDeleteMinutes(it.toInt()) },
                                            valueRange = com.mattaatta.tts.AutoDeleteHelper.MIN_MINUTES.toFloat()..com.mattaatta.tts.AutoDeleteHelper.MAX_MINUTES.toFloat()
                                        )
                                    }
                                }

                                HorizontalDivider()

                                val backupContext = LocalContext.current
                                var pendingRestoreJson by remember { mutableStateOf<String?>(null) }
                                var backupFeedback by remember { mutableStateOf<String?>(null) }
                                var backupFeedbackError by remember { mutableStateOf(false) }

                                val exportLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                                    contract = androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")
                                ) { uri ->
                                    if (uri == null) return@rememberLauncherForActivityResult
                                    try {
                                        val json = viewModel.exportDatabaseToJson()
                                        backupContext.contentResolver.openOutputStream(uri)?.use { out ->
                                            out.write(json.toByteArray(Charsets.UTF_8))
                                            out.flush()
                                        }
                                        backupFeedbackError = false
                                        backupFeedback = "✅ Backup JSON guardado com sucesso (${json.length} bytes)."
                                    } catch (e: Exception) {
                                        backupFeedbackError = true
                                        backupFeedback = "Erro ao guardar backup: ${e.localizedMessage ?: e.message}"
                                    }
                                }

                                val importLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                                    contract = androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
                                ) { uri ->
                                    if (uri == null) return@rememberLauncherForActivityResult
                                    try {
                                        val json = backupContext.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
                                        if (json.isNullOrBlank()) {
                                            backupFeedbackError = true
                                            backupFeedback = "O ficheiro selecionado está vazio."
                                        } else {
                                            pendingRestoreJson = json
                                        }
                                    } catch (e: Exception) {
                                        backupFeedbackError = true
                                        backupFeedback = "Erro ao ler ficheiro: ${e.localizedMessage ?: e.message}"
                                    }
                                }

                                pendingRestoreJson?.let { jsonToRestore ->
                                    val preview = remember(jsonToRestore) { com.mattaatta.model.BackupCodec.decode(jsonToRestore) }
                                    AlertDialog(
                                        onDismissRequest = { pendingRestoreJson = null },
                                        title = { Text("Confirmar Restauro", fontWeight = FontWeight.Bold) },
                                        text = {
                                            if (preview == null) {
                                                Text("O ficheiro selecionado não é um backup válido do Mattaatta.")
                                            } else {
                                                Text(
                                                    "Deseja restaurar este backup?\n\n" +
                                                        "• Clientes: ${preview.clients.size}\n" +
                                                        "• Mensagens: ${preview.messages.size}\n" +
                                                        "• Instituições: ${preview.institutions.size}"
                                                )
                                            }
                                        },
                                        confirmButton = {
                                            if (preview != null) {
                                                Button(onClick = {
                                                    pendingRestoreJson = null
                                                    viewModel.importDatabaseFromJson(jsonToRestore) { ok, msg ->
                                                        backupFeedbackError = !ok
                                                        backupFeedback = msg
                                                    }
                                                }) { Text("Restaurar") }
                                            }
                                        },
                                        dismissButton = {
                                            TextButton(onClick = { pendingRestoreJson = null }) { Text("Cancelar") }
                                        }
                                    )
                                }

                                Text("Backup Local / Google Drive (por operador)", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                                Button(
                                    onClick = {
                                        val stamp = java.text.SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(java.util.Date())
                                        exportLauncher.launch("mattaatta_backup_$stamp.json")
                                    },
                                    enabled = !viewModel.isBackupBusy,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Exportar Backup JSON (Drive / Local)", maxLines = 1)
                                }
                                OutlinedButton(
                                    onClick = {
                                        importLauncher.launch(arrayOf("application/json", "*/*"))
                                    },
                                    enabled = !viewModel.isBackupBusy,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Restaurar Backup JSON (Drive / Local)", maxLines = 1)
                                }

                                HorizontalDivider()

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Backup Automático na Nuvem", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                        val lastStr = if (viewModel.lastCloudBackupAtMs > 0L) {
                                            "Último: ${java.text.SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(java.util.Date(viewModel.lastCloudBackupAtMs))}"
                                        } else {
                                            "Privado da conta do operador atual"
                                        }
                                        Text(lastStr, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Switch(
                                        checked = viewModel.autoCloudBackupEnabled,
                                        onCheckedChange = { viewModel.updateAutoCloudBackupEnabled(it) }
                                    )
                                }
                                if (viewModel.autoCloudBackupEnabled) {
                                    // Intervalo em dias (1..30)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            "Repetir a cada: ${viewModel.autoBackupIntervalDays} dia(s)",
                                            fontSize = 12.sp
                                        )
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Button(
                                                onClick = {
                                                    if (viewModel.autoBackupIntervalDays > com.mattaatta.worker.BackupScheduleHelper.MIN_DAYS) {
                                                        viewModel.updateAutoBackupIntervalDays(viewModel.autoBackupIntervalDays - 1)
                                                    }
                                                },
                                                modifier = Modifier.size(30.dp),
                                                contentPadding = PaddingValues(0.dp)
                                            ) { Text("-") }
                                            Text("${viewModel.autoBackupIntervalDays}", fontWeight = FontWeight.Bold)
                                            Button(
                                                onClick = {
                                                    if (viewModel.autoBackupIntervalDays < com.mattaatta.worker.BackupScheduleHelper.MAX_DAYS) {
                                                        viewModel.updateAutoBackupIntervalDays(viewModel.autoBackupIntervalDays + 1)
                                                    }
                                                },
                                                modifier = Modifier.size(30.dp),
                                                contentPadding = PaddingValues(0.dp)
                                            ) { Text("+") }
                                        }
                                    }

                                    // Hora do backup agendado
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        val timeText = String.format(
                                            Locale.getDefault(),
                                            "%02d:%02d",
                                            viewModel.autoBackupHour,
                                            viewModel.autoBackupMinute
                                        )
                                        Text("Hora agendada: $timeText", fontSize = 12.sp)
                                        OutlinedButton(
                                            onClick = {
                                                TimePickerDialog(
                                                    backupContext,
                                                    { _, h, min -> viewModel.updateAutoBackupTime(h, min) },
                                                    viewModel.autoBackupHour,
                                                    viewModel.autoBackupMinute,
                                                    true
                                                ).show()
                                            }
                                        ) {
                                            Text("Definir Hora", fontSize = 11.sp, maxLines = 1)
                                        }
                                    }

                                    // Backup imediato a cada alteração
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            "Backup imediato ao alterar dados",
                                            fontSize = 12.sp,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Switch(
                                            checked = viewModel.autoBackupOnChangeEnabled,
                                            onCheckedChange = { viewModel.updateAutoBackupOnChangeEnabled(it) }
                                        )
                                    }

                                    val nextRunMs = remember(
                                        viewModel.autoBackupIntervalDays,
                                        viewModel.autoBackupHour,
                                        viewModel.autoBackupMinute
                                    ) {
                                        com.mattaatta.worker.BackupScheduleHelper.computeNextRunMs(
                                            nowMs = System.currentTimeMillis(),
                                            intervalDays = viewModel.autoBackupIntervalDays,
                                            hour = viewModel.autoBackupHour,
                                            minute = viewModel.autoBackupMinute
                                        )
                                    }
                                    Text(
                                        text = "Próximo agendado: ${java.text.SimpleDateFormat("dd/MM/yyyy 'às' HH:mm", Locale.getDefault()).format(java.util.Date(nextRunMs))}",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = {
                                            viewModel.uploadCloudBackupNow { ok, msg ->
                                                backupFeedbackError = !ok
                                                backupFeedback = msg
                                            }
                                        },
                                        enabled = !viewModel.isBackupBusy,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Enviar Agora", fontSize = 11.sp, maxLines = 1)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            viewModel.restoreCloudBackup { ok, msg ->
                                                backupFeedbackError = !ok
                                                backupFeedback = msg
                                            }
                                        },
                                        enabled = !viewModel.isBackupBusy,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Restaurar Nuvem", fontSize = 11.sp, maxLines = 1)
                                    }
                                }

                                val feedbackText = backupFeedback ?: viewModel.backupStatusMessage
                                if (!feedbackText.isNullOrBlank()) {
                                    Text(
                                        text = feedbackText,
                                        fontSize = 11.sp,
                                        color = if (backupFeedbackError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }

                // 🔗 Card 6: Emparelhamento por QR Code
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { isQrPairingExpanded = !isQrPairingExpanded },
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("🔗 Emparelhamento de Dispositivos", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Icon(
                                    imageVector = if (isQrPairingExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                    contentDescription = "Expandir/Colapsar"
                                )
                            }

                            if (isQrPairingExpanded) {
                                Text("ID/Email do Operador Ativo: ${viewModel.currentOperatorEmail ?: viewModel.linkedOperatorId}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Button(
                                    onClick = { showClientSelectionForQrDialog = true },
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                                ) {
                                    Text("Gerar & Mostrar QR Code para Cliente", maxLines = 1)
                                }
                                Button(
                                    onClick = { showSmsPairingDialog = true },
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)
                                ) {
                                    Text("Gerar Código SMS de Uso Único", maxLines = 1)
                                }
                            }
                        }
                    }
                }
            } else {
                // ================= CLIENT SETTINGS =================

                // 🎧 Card 1: Configurações de Leitura do Cliente (TTS)
                item {
                    com.mattaatta.ui.screens.settings.ClientTtsSettingsCard(
                        viewModel = viewModel,
                        expanded = isClientTtsExpanded,
                        onToggleExpanded = { isClientTtsExpanded = !isClientTtsExpanded },
                        onSpeakRepeated = onSpeakRepeated
                    )
                }

                // 🔗 Card 2: Emparelhamento de Cliente por QR Code ou Código SMS
                item {
                    val isClientPaired = viewModel.clientLink != null
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { isClientPairingExpanded = !isClientPairingExpanded },
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("🔗 Emparelhar com Operador", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = MaterialTheme.colorScheme.primary)
                                Icon(
                                    imageVector = if (isClientPairingExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                    contentDescription = "Expandir/Colapsar"
                                )
                            }
                            if (isClientPairingExpanded) {
                            Text(
                                if (isClientPaired) "Estado: ✅ Dispositivo Vinculado ao Operador (apenas o operador pode desvincular)" else "Estado: ⏳ Aguardando Emparelhamento",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = if (isClientPaired) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                            )

                            Spacer(modifier = Modifier.height(4.dp))
                            Text("Opção 1: Escanear QR Code", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                            Button(
                                onClick = onScanQrClick,
                                enabled = !isClientPaired,
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)
                            ) {
                                Text("Ler QR Code do Operador", maxLines = 1)
                            }

                            var qrCodeManualInput by remember { mutableStateOf("") }
                            var qrCodeManualError by remember { mutableStateOf<String?>(null) }
                            OutlinedTextField(
                                value = qrCodeManualInput,
                                onValueChange = {
                                    qrCodeManualInput = it
                                    qrCodeManualError = null
                                },
                                enabled = !isClientPaired,
                                label = { Text("Colar código do QR Code") },
                                singleLine = true,
                                isError = qrCodeManualError != null,
                                modifier = Modifier.fillMaxWidth()
                            )
                            qrCodeManualError?.let { err ->
                                Text(err, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                            }
                            viewModel.pairingStatusMessage?.takeIf { it.isNotBlank() }?.let { status ->
                                Text(status, color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
                            }
                            OutlinedButton(
                                enabled = !isClientPaired && qrCodeManualInput.isNotBlank(),
                                onClick = {
                                    val clean = qrCodeManualInput.trim()
                                    if (com.mattaatta.crypto.E2eeCrypto.parsePairingUri(clean) == null) {
                                        qrCodeManualError = "Código de emparelhamento inválido. Copie o código completo debaixo do QR Code."
                                    } else {
                                        qrCodeManualError = null
                                        viewModel.linkOperator(clean)
                                        qrCodeManualInput = ""
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Vincular com Código QR", maxLines = 1)
                            }

                            Spacer(modifier = Modifier.height(4.dp))
                            Text("Opção 2: Inserir Código SMS de Uso Único (10 dígitos)", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                            var smsCodeInput by remember { mutableStateOf("") }
                            var smsCodeMessage by remember { mutableStateOf<String?>(null) }
                            var smsCodeIsError by remember { mutableStateOf(false) }
                            OutlinedTextField(
                                value = smsCodeInput,
                                onValueChange = { if (it.length <= 10) smsCodeInput = it },
                                enabled = !isClientPaired,
                                label = { Text("Código SMS (10 dígitos, ex: 1234567890)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.fillMaxWidth()
                            )
                            val msgSms = smsCodeMessage
                            if (msgSms != null) {
                                Text(
                                    msgSms,
                                    color = if (smsCodeIsError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                    fontSize = 12.sp
                                )
                            }
                            Button(
                                enabled = !isClientPaired,
                                onClick = {
                                    if (smsCodeInput.isNotBlank()) {
                                        viewModel.linkClientWithCode(smsCodeInput) { success, msg ->
                                            smsCodeIsError = !success
                                            smsCodeMessage = msg ?: if (success) "Emparelhado com sucesso!" else "Código inválido"
                                            if (success) smsCodeInput = ""
                                        }
                                    } else {
                                        smsCodeIsError = true
                                        smsCodeMessage = "Insira o código SMS de 10 dígitos enviado pelo operador."
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Vincular com Código SMS", maxLines = 1)
                            }
                            }
                        }
                    }
                }

                // 🗑️ Card (Cliente): Auto-eliminação de SMS recebidos por SIM dentro da Mattaatta
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        "🗑️ Auto-eliminação de SMS (SIM)",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp
                                    )
                                    Text(
                                        if (viewModel.clientSmsAutoDeleteEnabled) {
                                            "Ativo: apaga após ${viewModel.clientSmsAutoDeleteMinutes} min da leitura."
                                        } else {
                                            "Desativado — SMS lidos permanecem na caixa interna."
                                        },
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = viewModel.clientSmsAutoDeleteEnabled,
                                    onCheckedChange = { viewModel.updateClientSmsAutoDeleteEnabled(it) }
                                )
                            }
                            if (viewModel.clientSmsAutoDeleteEnabled) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "Tempo após leitura:",
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        "${viewModel.clientSmsAutoDeleteMinutes} min",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Slider(
                                    value = viewModel.clientSmsAutoDeleteMinutes.toFloat(),
                                    onValueChange = { viewModel.updateClientSmsAutoDeleteMinutes(it.toInt()) },
                                    valueRange = com.mattaatta.tts.AutoDeleteHelper.MIN_MINUTES.toFloat()..com.mattaatta.tts.AutoDeleteHelper.MAX_MINUTES.toFloat(),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            Text(
                                "Nota: por restrição do Android, este interruptor apaga apenas os SMS guardados dentro da Mattaatta (não apaga do app nativo de mensagens).",
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // 🔑 Card 3 (Permanente): Entrar como Gestor / Super-Operador
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        isOperatorLoginExpanded = !isOperatorLoginExpanded
                                        if (!isOperatorLoginExpanded) {
                                            operatorAuthMode = null
                                            authMessage = null
                                            loginError = false
                                        }
                                    },
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("🔑 Entrar como Gestor / Super-Operador", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Icon(
                                    imageVector = if (isOperatorLoginExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                    contentDescription = "Expandir/Colapsar"
                                )
                            }
                            if (isOperatorLoginExpanded) {
                                Text(
                                    "Escolha uma opção abaixo:",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    if (operatorAuthMode == "LOGIN") {
                                        Button(
                                            onClick = {
                                                operatorAuthMode = "LOGIN"
                                                authMessage = null
                                                loginError = false
                                            },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text("Iniciar sessão", maxLines = 1, fontSize = 12.sp)
                                        }
                                    } else {
                                        OutlinedButton(
                                            onClick = {
                                                operatorAuthMode = "LOGIN"
                                                authMessage = null
                                                loginError = false
                                            },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text("Iniciar sessão", maxLines = 1, fontSize = 12.sp)
                                        }
                                    }

                                    if (operatorAuthMode == "REGISTER") {
                                        Button(
                                            onClick = {
                                                operatorAuthMode = "REGISTER"
                                                authMessage = null
                                                loginError = false
                                            },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text("Registar-se", maxLines = 1, fontSize = 12.sp)
                                        }
                                    } else {
                                        OutlinedButton(
                                            onClick = {
                                                operatorAuthMode = "REGISTER"
                                                authMessage = null
                                                loginError = false
                                            },
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text("Registar-se", maxLines = 1, fontSize = 12.sp)
                                        }
                                    }
                                }

                                if (operatorAuthMode != null) {
                                    if (operatorAuthMode == "REGISTER") {
                                        OutlinedTextField(
                                            value = nameInput,
                                            onValueChange = { nameInput = it },
                                            label = { Text("Nome do Operador *") },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                    OutlinedTextField(
                                        value = emailInput,
                                        onValueChange = { emailInput = it },
                                        label = { Text("E-mail do Operador *") },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    if (operatorAuthMode == "REGISTER") {
                                        OutlinedTextField(
                                            value = phoneInput,
                                            onValueChange = { phoneInput = it },
                                            label = { Text("Telefone * (ex.: 841234567)") },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                    OutlinedTextField(
                                        value = passInput,
                                        onValueChange = { passInput = it },
                                        label = { Text("Palavra-passe do Operador *") },
                                        singleLine = true,
                                        visualTransformation = PasswordVisualTransformation(),
                                        modifier = Modifier.fillMaxWidth()
                                    )

                                    if (loginError) {
                                        LaunchedEffect(loginError) {
                                            delay(5000L)
                                            loginError = false
                                        }
                                    }
                                    val msg = authMessage
                                    if (msg != null) {
                                        Text(
                                            text = msg,
                                            color = if (loginError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                            fontSize = 12.sp
                                        )
                                    }

                                    Button(
                                        onClick = {
                                            if (operatorAuthMode == "LOGIN") {
                                                viewModel.loginOperator(emailInput, passInput) { success, err ->
                                                    if (success) {
                                                        loginError = false
                                                        authMessage = "Sessão iniciada com sucesso!"
                                                        emailInput = ""
                                                        passInput = ""
                                                        operatorAuthMode = null
                                                    } else {
                                                        authMessage = err ?: "Erro ao iniciar sessão"
                                                        loginError = true
                                                    }
                                                }
                                            } else {
                                                if (nameInput.isBlank() || emailInput.isBlank() || phoneInput.isBlank() || passInput.isBlank()) {
                                                    loginError = true
                                                    authMessage = "Preencha nome, e-mail válido, telefone válido e palavra-passe para registar."
                                                } else if (!com.mattaatta.model.OperatorEmailValidator.isValid(emailInput)) {
                                                    loginError = true
                                                    authMessage = "Endereço de e-mail inválido."
                                                } else if (!com.mattaatta.model.OperatorPhoneValidator.isValidMozambique(phoneInput)) {
                                                    loginError = true
                                                    authMessage = "Número de telefone inválido. Use 9 dígitos iniciados por 82–87 (com ou sem +258)."
                                                } else {
                                                    loginError = false
                                                    viewModel.registerOperator(nameInput, emailInput, phoneInput, passInput) { success, msgReg ->
                                                        if (success) {
                                                            loginError = false
                                                            val info = msgReg ?: "Pedido enviado! Aguarda autorização do Super-Operador."
                                                            authMessage = info
                                                            showOperatorRegSuccessDialog = info
                                                            nameInput = ""
                                                            emailInput = ""
                                                            phoneInput = ""
                                                            passInput = ""
                                                            operatorAuthMode = null
                                                        } else {
                                                            loginError = true
                                                            authMessage = "Erro: ${msgReg ?: "Falha no registo"}"
                                                        }
                                                    }
                                                }
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text("Submeter", maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // ================= PLAYERS (JOGADORES) MANAGEMENT IN-APP OVERLAY =================
    // Rendered inside the main SettingsScreen Box (not a separate Dialog window) so the
    // Scaffold + FloatingActionButton share the exact same coordinate space & insets as
    // ClientsScreen and never clip behind the system navigation bar.
    if (showPlayersDialog) {
        androidx.activity.compose.BackHandler {
            showPlayersDialog = false
            longClickedPlayerId = null
        }
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            Scaffold(
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                topBar = {
                    TopAppBar(
                        windowInsets = WindowInsets(0, 0, 0, 0),
                        title = {
                            Text(
                                "👥 Gestão de Jogadores (${viewModel.players.size})",
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp
                            )
                        },
                        navigationIcon = {
                            IconButton(
                                onClick = {
                                    showPlayersDialog = false
                                    longClickedPlayerId = null
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Fechar Gestão de Jogadores"
                                )
                            }
                        }
                    )
                },
                floatingActionButton = {
                    FloatingActionButton(
                        onClick = {
                            longClickedPlayerId = null
                            showAddPlayerDialog = true
                        },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Adicionar Jogador",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .verticalScroll(rememberScrollState())
                        .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (viewModel.players.isEmpty()) {
                        Text(
                            "Nenhum jogador registado. Toque em + para adicionar.",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Text(
                            "Prima longamente num jogador para Editar ou Apagar.",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        viewModel.players.forEach { player ->
                            val assignedCount = viewModel.clients.count { it.playerId == player.id }
                            val isLongClicked = longClickedPlayerId == player.id
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .combinedClickable(
                                        onClick = {},
                                        onLongClick = {
                                            longClickedPlayerId = if (isLongClicked) null else player.id
                                        }
                                    ),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 7.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(player.name, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                "Género: ${com.mattaatta.model.GenderValues.label(player.gender)}",
                                                fontSize = 11.sp,
                                                color = if (com.mattaatta.model.GenderValues.isValid(player.gender)) {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                } else {
                                                    MaterialTheme.colorScheme.error
                                                },
                                                maxLines = 1
                                            )
                                            Text(
                                                "• $assignedCount cliente(s) tutelado(s)",
                                                fontSize = 10.sp,
                                                color = MaterialTheme.colorScheme.primary,
                                                maxLines = 1,
                                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                            )
                                        }
                                        val pPhones = player.formattedPhones()
                                        if (pPhones.isNotBlank()) {
                                            Text("📞 $pPhones", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                                        }
                                    }
                                    if (isLongClicked) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            IconButton(
                                                onClick = {
                                                    playerToEdit = player
                                                    longClickedPlayerId = null
                                                },
                                                modifier = Modifier.size(34.dp)
                                            ) {
                                                Icon(Icons.Default.Edit, contentDescription = "Editar", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                            }
                                            IconButton(
                                                onClick = {
                                                    playerToDelete = player
                                                    longClickedPlayerId = null
                                                },
                                                modifier = Modifier.size(34.dp)
                                            ) {
                                                Icon(Icons.Default.Delete, contentDescription = "Apagar", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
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

    // ================= SUPER-OPERATOR CONTROL PANEL FULL-SCREEN WINDOW =================
    if (showSuperOperatorPanelDialog && viewModel.isSuperOperator) {
        LaunchedEffect(Unit) {
            viewModel.syncPendingOpAutoDeleteSettings()
            viewModel.fetchOperatorsList()
        }
        Dialog(
            onDismissRequest = {
                showSuperOperatorPanelDialog = false
                longClickedOperatorUid = null
            },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background
            ) {
                Scaffold(
                    topBar = {
                        TopAppBar(
                            title = {
                                Text(
                                    "👑 Painel de Controlo",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 18.sp
                                )
                            },
                            navigationIcon = {
                                IconButton(
                                    onClick = {
                                        showSuperOperatorPanelDialog = false
                                        longClickedOperatorUid = null
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Fechar Painel"
                                    )
                                }
                            }
                        )
                    }
                ) { innerPadding ->
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Remote Kill Switch
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    "Controlo Global do Sistema",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Button(
                                    onClick = {
                                        confirmDialogTitle = if (viewModel.remoteSystemLocked) "Desbloquear Sistema" else "Bloquear Sistema Globalmente"
                                        confirmDialogMessage = if (viewModel.remoteSystemLocked) "Deseja reativar o acesso de todas as aplicações?" else "Deseja bloquear remotamente todas as aplicações no sistema?"
                                        confirmDialogAction = { viewModel.setRemoteSystemLock(!viewModel.remoteSystemLocked) }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (viewModel.remoteSystemLocked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                    )
                                ) {
                                    Text(
                                        text = if (viewModel.remoteSystemLocked) "🔓 Desbloquear Sistema Globalmente" else "🔒 Bloquear Remotamente Todas as Apps",
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        // Cadastrar Novo Operador (recolhível)
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                var newOpNameInput by remember { mutableStateOf("") }
                                var newOpEmailInput by remember { mutableStateOf("") }
                                var newOpPassInput by remember { mutableStateOf("") }
                                var regOpMessage by remember { mutableStateOf<String?>(null) }

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { isRegisterOperatorExpanded = !isRegisterOperatorExpanded },
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("Cadastrar Novo Operador", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                    Icon(
                                        imageVector = if (isRegisterOperatorExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                        contentDescription = "Expandir/Colapsar"
                                    )
                                }

                                if (isRegisterOperatorExpanded) {
                                    OutlinedTextField(
                                        value = newOpNameInput,
                                        onValueChange = { newOpNameInput = it },
                                        label = { Text("Nome do Novo Operador *") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    OutlinedTextField(
                                        value = newOpEmailInput,
                                        onValueChange = { newOpEmailInput = it },
                                        label = { Text("E-mail do Novo Operador *") },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    OutlinedTextField(
                                        value = newOpPassInput,
                                        onValueChange = { newOpPassInput = it },
                                        label = { Text("Palavra-passe do Operador *") },
                                        singleLine = true,
                                        visualTransformation = PasswordVisualTransformation(),
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    val msgOp = regOpMessage
                                    if (msgOp != null) {
                                        Text(msgOp, color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
                                    }
                                    Button(
                                        onClick = {
                                            if (newOpNameInput.isBlank() || newOpEmailInput.isBlank() || newOpPassInput.isBlank()) {
                                                regOpMessage = "Preencha o nome, o e-mail válido e a palavra-passe."
                                            } else if (!com.mattaatta.model.OperatorEmailValidator.isValid(newOpEmailInput)) {
                                                regOpMessage = "Endereço de e-mail inválido."
                                            } else {
                                                viewModel.registerOperatorBySuper(newOpNameInput, newOpEmailInput, newOpPassInput) { success, msg ->
                                                    regOpMessage = msg ?: if (success) "Operador cadastrado com sucesso!" else "Erro ao cadastrar operador"
                                                    if (success) {
                                                        newOpNameInput = ""
                                                        newOpEmailInput = ""
                                                        newOpPassInput = ""
                                                    }
                                                }
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text("Cadastrar & Autorizar Operador", maxLines = 1)
                                    }
                                }
                            }
                        }

                        // Auto-delete pending operator authorization requests
                        var nowTickMs by remember { mutableStateOf(System.currentTimeMillis()) }
                        LaunchedEffect(viewModel.pendingOpAutoDeleteEnabled, showSuperOperatorPanelDialog) {
                            while (viewModel.pendingOpAutoDeleteEnabled && showSuperOperatorPanelDialog) {
                                nowTickMs = System.currentTimeMillis()
                                kotlinx.coroutines.delay(30_000L)
                            }
                        }

                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            "Eliminar pedidos pendentes automaticamente",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            if (viewModel.pendingOpAutoDeleteEnabled) {
                                                "Ativo: elimina após ${viewModel.pendingOpAutoDeleteMinutes} min"
                                            } else {
                                                "Desativado"
                                            },
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = viewModel.pendingOpAutoDeleteEnabled,
                                        onCheckedChange = {
                                            viewModel.updatePendingOpAutoDeleteEnabled(it)
                                        }
                                    )
                                }

                                if (viewModel.pendingOpAutoDeleteEnabled) {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text("Tempo até eliminar:", fontSize = 12.sp)
                                            Text(
                                                "${viewModel.pendingOpAutoDeleteMinutes} min (máx. ${com.mattaatta.worker.PendingOperatorExpiryHelper.MAX_MINUTES})",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                        }
                                        Slider(
                                            value = viewModel.pendingOpAutoDeleteMinutes.toFloat(),
                                            onValueChange = { viewModel.updatePendingOpAutoDeleteMinutes(it.toInt()) },
                                            valueRange = com.mattaatta.worker.PendingOperatorExpiryHelper.MIN_MINUTES.toFloat()..com.mattaatta.worker.PendingOperatorExpiryHelper.MAX_MINUTES.toFloat()
                                        )
                                    }
                                }
                            }
                        }

                        // Gestão de Operadores e Autorizações
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                val activeNonSuperCount = viewModel.operatorsList.count { !it.isSuperOperator && it.active }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "Gestão de Operadores e Autorizações",
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp,
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedButton(
                                        enabled = activeNonSuperCount > 0,
                                        onClick = {
                                            deactivateAllPasswordInput = ""
                                            deactivateAllPasswordError = null
                                            showDeactivateAllPasswordDialog = true
                                        },
                                        modifier = Modifier.height(30.dp),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                                    ) {
                                        Text("Desativar Todos", fontSize = 11.sp, maxLines = 1)
                                    }
                                }
                                if (viewModel.operatorsList.any { !it.isSuperOperator }) {
                                    Text(
                                        "Prima longamente no nome do operador para mostrar Desativar e Remover.",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (viewModel.operatorsList.isEmpty()) {
                                    Text("Nenhum operador registado no sistema.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                } else {
                                    viewModel.operatorsList.forEach { op: com.mattaatta.model.OperatorUser ->
                                        val showSensitiveActions = longClickedOperatorUid == op.uid
                                        Card(
                                            modifier = Modifier.fillMaxWidth(),
                                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                                        ) {
                                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                    verticalAlignment = Alignment.CenterVertically
                                                ) {
                                                    val displayName = if (op.name.isNotBlank()) "${op.name} (${if (op.email.isNotBlank()) op.email else op.uid})" else if (op.email.isNotBlank()) op.email else op.uid
                                                    Column(
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .combinedClickable(
                                                                onClick = {},
                                                                onLongClick = {
                                                                    if (!op.isSuperOperator) {
                                                                        longClickedOperatorUid = if (showSensitiveActions) null else op.uid
                                                                    }
                                                                }
                                                            )
                                                    ) {
                                                        Text(displayName, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                                        if (op.phone.isNotBlank()) {
                                                            Text("📞 ${op.phone}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                        }
                                                        if (viewModel.pendingOpAutoDeleteEnabled) {
                                                            val remMin = com.mattaatta.worker.PendingOperatorExpiryHelper.remainingMinutes(
                                                                op = op,
                                                                nowMs = nowTickMs,
                                                                expiryMinutes = viewModel.pendingOpAutoDeleteMinutes
                                                            )
                                                            if (remMin != null) {
                                                                Text(
                                                                    text = if (remMin <= 0) "Expirado — a eliminar..." else "Expira em $remMin min",
                                                                    fontSize = 11.sp,
                                                                    color = MaterialTheme.colorScheme.error
                                                                )
                                                            }
                                                        }
                                                    }
                                                    val statusText = when {
                                                        op.isSuperOperator -> "👑 Super"
                                                        !op.active -> "⛔ Desativado"
                                                        !op.authorized -> "⏳ Pendente"
                                                        else -> "✅ Ativo"
                                                    }
                                                    Text(statusText, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                                }

                                                OutlinedButton(
                                                    onClick = { operatorForClientsDialog = op },
                                                    modifier = Modifier.fillMaxWidth().height(32.dp),
                                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                                ) {
                                                    Text("Ver clientes", fontSize = 11.sp, maxLines = 1)
                                                }

                                                if (!op.isSuperOperator) {
                                                    val showAuthorizeButton = !op.authorized || !op.active
                                                    val showDeactivateButton = showSensitiveActions && op.authorized && op.active
                                                    val showRemoveButton = showSensitiveActions
                                                    if (showAuthorizeButton || showDeactivateButton || showRemoveButton) {
                                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                            if (showAuthorizeButton) {
                                                                Button(
                                                                    onClick = {
                                                                        confirmDialogTitle = "Autorizar Operador"
                                                                        val phoneNote = if (op.phone.isNotBlank()) "\nSerá enviado SMS de autorização para ${op.phone}." else ""
                                                                        confirmDialogMessage = "Deseja mesmo autorizar o operador ${op.email}?$phoneNote"
                                                                        confirmDialogAction = {
                                                                            viewModel.authorizeOperator(op.uid) { _, msg ->
                                                                                if (!msg.isNullOrBlank()) {
                                                                                    resultOutcomeMessage = msg
                                                                                }
                                                                            }
                                                                        }
                                                                    },
                                                                    modifier = Modifier.weight(1f).height(32.dp),
                                                                    contentPadding = PaddingValues(0.dp)
                                                                ) {
                                                                    Text("Autorizar", fontSize = 11.sp)
                                                                }
                                                            }
                                                            if (showDeactivateButton) {
                                                                OutlinedButton(
                                                                    onClick = {
                                                                        confirmDialogTitle = "Desativar Operador"
                                                                        confirmDialogMessage = "Deseja mesmo desativar o operador ${op.email}?"
                                                                        confirmDialogAction = {
                                                                            viewModel.deactivateOperator(op.uid)
                                                                            longClickedOperatorUid = null
                                                                        }
                                                                    },
                                                                    modifier = Modifier.weight(1f).height(32.dp),
                                                                    contentPadding = PaddingValues(0.dp)
                                                                ) {
                                                                    Text("Desativar", fontSize = 11.sp)
                                                                }
                                                            }
                                                            if (showRemoveButton) {
                                                                OutlinedButton(
                                                                    onClick = {
                                                                        confirmDialogTitle = "Remover Operador"
                                                                        confirmDialogMessage = "Deseja mesmo eliminar permanentemente o operador ${op.email}?"
                                                                        confirmDialogAction = {
                                                                            viewModel.deleteOperator(op.uid)
                                                                            longClickedOperatorUid = null
                                                                        }
                                                                    },
                                                                    modifier = Modifier.weight(1f).height(32.dp),
                                                                    contentPadding = PaddingValues(0.dp),
                                                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                                                                ) {
                                                                    Text("Remover", fontSize = 11.sp)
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

                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            HorizontalDivider()
                            TextButton(
                                onClick = {
                                    tempNewIdentifier = viewModel.superOperatorEmail
                                    tempNewPass = ""
                                    showSuperEditDialog = true
                                },
                                modifier = Modifier.fillMaxWidth(),
                                contentPadding = PaddingValues(vertical = 6.dp)
                            ) {
                                Text(
                                    text = "Alterar credenciais do superoperador",
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                            }
                            Spacer(modifier = Modifier.height(16.dp))
                        }
                    }
                }
            }
        }
    }

    // ================= SUPER-OPERATOR: NOMINAL CLIENT LIST DIALOG =================
    operatorForClientsDialog?.let { selectedOp ->
        var opClients by remember(selectedOp.uid) { mutableStateOf<List<com.mattaatta.model.Client>>(emptyList()) }
        var isLoadingOpClients by remember(selectedOp.uid) { mutableStateOf(true) }
        var opClientsError by remember(selectedOp.uid) { mutableStateOf<String?>(null) }
        var opClientSearch by remember(selectedOp.uid) { mutableStateOf("") }

        LaunchedEffect(selectedOp.uid) {
            isLoadingOpClients = true
            opClientsError = null
            viewModel.fetchClientsForOperator(selectedOp.uid) { list, err ->
                opClients = list
                opClientsError = err
                isLoadingOpClients = false
            }
        }

        val query = opClientSearch.trim().lowercase(Locale.getDefault())
        val filteredClients = remember(opClients, query) {
            if (query.isEmpty()) opClients
            else opClients.filter { it.name.lowercase(Locale.getDefault()).contains(query) }
        }
        val opLabel = selectedOp.name.ifBlank { selectedOp.email.ifBlank { selectedOp.uid } }

        AlertDialog(
            onDismissRequest = { operatorForClientsDialog = null },
            title = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Clientes de $opLabel", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    if (!isLoadingOpClients && opClientsError == null) {
                        Text(
                            text = if (query.isEmpty()) {
                                "Total: ${opClients.size}"
                            } else {
                                "Mostrando: ${filteredClients.size} de ${opClients.size}"
                            },
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = opClientSearch,
                        onValueChange = { opClientSearch = it },
                        label = { Text("Pesquisar por nome") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    when {
                        isLoadingOpClients -> {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator()
                            }
                        }
                        opClientsError != null -> {
                            Text(
                                text = opClientsError ?: "Erro ao carregar clientes.",
                                color = MaterialTheme.colorScheme.error,
                                fontSize = 12.sp
                            )
                        }
                        opClients.isEmpty() -> {
                            Text(
                                text = "Nenhum cliente registado para este operador.",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        filteredClients.isEmpty() -> {
                            Text(
                                text = "Nenhum cliente encontrado para \"$opClientSearch\".",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        else -> {
                            LazyColumn(
                                modifier = Modifier.fillMaxWidth().heightIn(max = 360.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                items(filteredClients.size, key = { filteredClients[it].id }) { index ->
                                    val client = filteredClients[index]
                                    Card(
                                        modifier = Modifier.fillMaxWidth(),
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(10.dp),
                                            verticalArrangement = Arrangement.spacedBy(3.dp)
                                        ) {
                                            Text(
                                                text = "${index + 1}. ${client.name.ifBlank { "Sem nome" }}",
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp
                                            )
                                            if (client.phones.isNotEmpty()) {
                                                Text(
                                                    text = "📞 ${client.phones.joinToString(", ") { it.number }}",
                                                    fontSize = 11.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            if (client.institutions.isNotEmpty()) {
                                                Text(
                                                    text = "🏛️ ${client.institutions.joinToString(", ")}",
                                                    fontSize = 11.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            if (client.disciplines.isNotEmpty()) {
                                                Text(
                                                    text = "📘 ${client.disciplines.joinToString(", ")}",
                                                    fontSize = 11.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            val activeLabel = when {
                                                client.blocked -> "🚫 Bloqueado"
                                                !client.active -> "⛔ Inativo"
                                                else -> "✅ Ativo"
                                            }
                                            val paymentLabel = if (client.isPaid()) "Pago" else "Pendente"
                                            Text(
                                                text = "$activeLabel • $paymentLabel",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = if (client.isPaid() && client.active && !client.blocked) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                }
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
                TextButton(onClick = { operatorForClientsDialog = null }) {
                    Text("Fechar")
                }
            }
        )
    }

    if (showAddPlayerDialog) {
        PlayerFormDialog(
            title = "Adicionar Jogador",
            initialName = "",
            initialPhone = "",
            initialPhone2 = "",
            initialGender = "",
            onDismiss = { showAddPlayerDialog = false },
            onSave = { name, phone, phone2, gender ->
                if (viewModel.addPlayer(name, phone, gender, phone2)) {
                    showAddPlayerDialog = false
                }
            }
        )
    }

    playerToEdit?.let { player ->
        PlayerFormDialog(
            title = "Editar Jogador",
            initialName = player.name,
            initialPhone = player.phone,
            initialPhone2 = player.phone2,
            initialGender = player.gender,
            onDismiss = { playerToEdit = null },
            onSave = { name, phone, phone2, gender ->
                viewModel.updatePlayer(player.id, name, phone, gender, phone2)
                playerToEdit = null
            }
        )
    }

    playerToDelete?.let { player ->
        val assignedClients = viewModel.clients.filter { it.playerId == player.id }
        if (assignedClients.isNotEmpty()) {
            val clientNames = assignedClients.joinToString("\n") { "• ${it.name}" }
            AlertDialog(
                onDismissRequest = { playerToDelete = null },
                title = { Text("Não é possível apagar", fontSize = 15.sp, fontWeight = FontWeight.Bold) },
                text = {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 260.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            "O jogador ${player.name} está associado a ${assignedClients.size} cliente(s) e não pode ser apagado:",
                            fontSize = 13.sp
                        )
                        Text(
                            text = clientNames,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.error
                        )
                        Text(
                            "Desassocie primeiro este(s) cliente(s) para poder apagar o jogador.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                confirmButton = {
                    Button(onClick = { playerToDelete = null }) {
                        Text("OK")
                    }
                }
            )
        } else {
            AlertDialog(
                onDismissRequest = { playerToDelete = null },
                title = { Text("Confirmar Eliminação", fontSize = 15.sp, fontWeight = FontWeight.Bold) },
                text = {
                    Text(
                        "Deseja mesmo apagar o jogador ${player.name}? Esta ação não pode ser desfeita."
                    )
                },
                confirmButton = {
                    Button(
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        onClick = {
                            viewModel.deletePlayer(player.id)
                            playerToDelete = null
                        }
                    ) {
                        Text("Apagar")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { playerToDelete = null }) {
                        Text("Cancelar")
                    }
                }
            )
        }
    }

    // ================= DYNAMIC INSTITUTIONS MANAGEMENT DIALOG =================
    if (showInstitutionsDialog) {
        AlertDialog(
            onDismissRequest = { showInstitutionsDialog = false },
            title = {
                Text("🏛️ Gestão de Instituições, Cursos e Disciplinas", fontWeight = FontWeight.Bold, fontSize = 16.sp)
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 650.dp)
                        .verticalScroll(rememberScrollState())
                        .imePadding(),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AddItemRow(
                        placeholder = "Adicionar nova instituição",
                        value = newInstInput,
                        onValueChange = { newInstInput = it },
                        onAdd = { viewModel.addConfiguredInstitution(it); newInstInput = "" }
                    )
                    Spacer(modifier = Modifier.height(4.dp))

                    if (viewModel.configuredInstitutions.isEmpty()) {
                        Text("Nenhuma instituição configurada.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        viewModel.configuredInstitutions.forEach { inst ->
                            val isInstExpanded = (expandedInstitution == inst)
                            val courses = viewModel.institutionCourses[inst] ?: emptyList()

                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .combinedClickable(
                                        onClick = {
                                            expandedInstitution = if (expandedInstitution == inst) null else inst
                                        },
                                        onLongClick = {
                                            longClickedInst = if (longClickedInst == inst) null else inst
                                        }
                                    ),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text("🏛️ $inst (${courses.size} cursos)", fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, modifier = Modifier.weight(1f))
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            if (longClickedInst == inst) {
                                                IconButton(
                                                    onClick = {
                                                        instToEdit = inst
                                                        longClickedInst = null
                                                    },
                                                    modifier = Modifier.size(28.dp)
                                                ) {
                                                    Icon(Icons.Default.Edit, contentDescription = "Editar instituição", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                                }
                                                Spacer(modifier = Modifier.width(2.dp))
                                                IconButton(
                                                    onClick = {
                                                        if (viewModel.isInstitutionInUse(inst)) {
                                                            instInUseWarning = inst
                                                        } else {
                                                            instToDelete = inst
                                                        }
                                                        longClickedInst = null
                                                    },
                                                    modifier = Modifier.size(28.dp)
                                                ) {
                                                    Icon(Icons.Default.Delete, contentDescription = "Apagar instituição", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                                                }
                                            } else {
                                                Icon(
                                                    imageVector = if (isInstExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                                    contentDescription = "Expandir"
                                                )
                                            }
                                        }
                                    }

                                    if (isInstExpanded) {
                                        Spacer(modifier = Modifier.height(4.dp))
                                        var newCourseInput by remember { mutableStateOf("") }
                                        AddItemRow(
                                            placeholder = "Adicionar novo curso",
                                            value = newCourseInput,
                                            onValueChange = { newCourseInput = it },
                                            onAdd = { viewModel.addCourseToInstitution(inst, it); newCourseInput = "" },
                                            trailingActionIcon = {
                                                IconButton(
                                                    onClick = { showImportDialogForInst = inst },
                                                    modifier = Modifier.size(32.dp)
                                                ) {
                                                    Icon(Icons.Default.Share, contentDescription = "Importar curso", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                                }
                                            }
                                        )

                                        Spacer(modifier = Modifier.height(4.dp))
                                        courses.forEach { course ->
                                            var isCourseExpanded by remember { mutableStateOf(false) }
                                            val disciplines = viewModel.getDisciplinesForCourse(inst, course)

                                            Surface(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .combinedClickable(
                                                        onClick = { isCourseExpanded = !isCourseExpanded },
                                                        onLongClick = {
                                                            longClickedCourse = if (longClickedCourse == Pair(inst, course)) null else Pair(inst, course)
                                                        }
                                                    ),
                                                color = MaterialTheme.colorScheme.surface,
                                                shape = RoundedCornerShape(6.dp)
                                            ) {
                                                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Text("📚 $course (${disciplines.size} disciplinas)", fontWeight = FontWeight.Medium, fontSize = 13.sp, maxLines = 1, modifier = Modifier.weight(1f))
                                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                                            if (longClickedCourse == Pair(inst, course)) {
                                                                IconButton(
                                                                    onClick = {
                                                                        courseToEdit = Pair(inst, course)
                                                                        longClickedCourse = null
                                                                    },
                                                                    modifier = Modifier.size(26.dp)
                                                                ) {
                                                                    Icon(Icons.Default.Edit, contentDescription = "Editar curso", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                                                                }
                                                                Spacer(modifier = Modifier.width(2.dp))
                                                                IconButton(
                                                                    onClick = {
                                                                        if (viewModel.isCourseInUse(inst, course)) {
                                                                            courseInUseWarning = course
                                                                        } else {
                                                                            courseToDelete = Pair(inst, course)
                                                                        }
                                                                        longClickedCourse = null
                                                                    },
                                                                    modifier = Modifier.size(26.dp)
                                                                ) {
                                                                    Icon(Icons.Default.Delete, contentDescription = "Apagar curso", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(14.dp))
                                                                }
                                                            } else {
                                                                Icon(
                                                                    imageVector = if (isCourseExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                                                    contentDescription = "Expandir"
                                                                )
                                                            }
                                                        }
                                                    }

                                                    if (isCourseExpanded) {
                                                        Spacer(modifier = Modifier.height(2.dp))
                                                        var newDiscInput by remember { mutableStateOf("") }
                                                        AddItemRow(
                                                            placeholder = "Adicionar nova disciplina",
                                                            value = newDiscInput,
                                                            onValueChange = { newDiscInput = it },
                                                            onAdd = { viewModel.addDisciplineToInstitutionCourse(inst, course, it); newDiscInput = "" }
                                                        )

                                                        Spacer(modifier = Modifier.height(4.dp))
                                                        disciplines.forEach { disc ->
                                                            val currentSchedule = viewModel.getSchedule(inst, course, disc)
                                                            Surface(
                                                                modifier = Modifier
                                                                    .fillMaxWidth()
                                                                    .combinedClickable(
                                                                        onClick = {
                                                                            val parts = currentSchedule.split(" ")
                                                                            val dateParts = parts.getOrNull(0)?.split("-") ?: listOf("13", "12", "2026")
                                                                            val timeParts = parts.getOrNull(1)?.split(":") ?: listOf("10", "00")
                                                                            val (day, month, year) = if ((dateParts.getOrNull(0)?.length ?: 0) == 4) {
                                                                                Triple(dateParts.getOrNull(2)?.toIntOrNull() ?: 13, (dateParts.getOrNull(1)?.toIntOrNull() ?: 12) - 1, dateParts.getOrNull(0)?.toIntOrNull() ?: 2026)
                                                                            } else {
                                                                                Triple(dateParts.getOrNull(0)?.toIntOrNull() ?: 13, (dateParts.getOrNull(1)?.toIntOrNull() ?: 12) - 1, dateParts.getOrNull(2)?.toIntOrNull() ?: 2026)
                                                                            }
                                                                            val hour = timeParts.getOrNull(0)?.toIntOrNull() ?: 10
                                                                            val minute = timeParts.getOrNull(1)?.toIntOrNull() ?: 0

                                                                            DatePickerDialog(context, { _, y, m, d ->
                                                                                TimePickerDialog(context, { _, h, min ->
                                                                                    val formatted = String.format(Locale.getDefault(), "%02d-%02d-%d %02d:%02d", d, m + 1, y, h, min)
                                                                                    viewModel.updateSchedule(inst, course, disc, formatted)
                                                                                }, hour, minute, true).show()
                                                                            }, year, month, day).show()
                                                                        },
                                                                        onLongClick = {
                                                                            longClickedDisc = if (longClickedDisc == Triple(inst, course, disc)) null else Triple(inst, course, disc)
                                                                        }
                                                                    ),
                                                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                                                shape = RoundedCornerShape(4.dp)
                                                            ) {
                                                                Row(
                                                                    modifier = Modifier
                                                                        .fillMaxWidth()
                                                                        .padding(8.dp),
                                                                    horizontalArrangement = Arrangement.SpaceBetween,
                                                                    verticalAlignment = Alignment.CenterVertically
                                                                ) {
                                                                    Column(modifier = Modifier.weight(1f)) {
                                                                        Text("• $disc", fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
                                                                        Text("📅 $currentSchedule (Toque para editar data)", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                                                                    }
                                                                    if (longClickedDisc == Triple(inst, course, disc)) {
                                                                        IconButton(
                                                                            onClick = {
                                                                                discToEdit = Triple(inst, course, disc)
                                                                                longClickedDisc = null
                                                                            },
                                                                            modifier = Modifier.size(26.dp)
                                                                        ) {
                                                                            Icon(Icons.Default.Edit, contentDescription = "Editar disciplina", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                                                                        }
                                                                        Spacer(modifier = Modifier.width(2.dp))
                                                                        IconButton(
                                                                            onClick = {
                                                                                if (viewModel.isDisciplineInUse(inst, course, disc)) {
                                                                                    discInUseWarning = disc
                                                                                } else {
                                                                                    discToDelete = Triple(inst, course, disc)
                                                                                }
                                                                                longClickedDisc = null
                                                                            },
                                                                            modifier = Modifier.size(26.dp)
                                                                        ) {
                                                                            Icon(Icons.Default.Delete, contentDescription = "Apagar disciplina", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(14.dp))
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
                    }
                }
            },
            confirmButton = {
                Button(onClick = { showInstitutionsDialog = false }) {
                    Text("Concluir")
                }
            }
        )
    }

    // Modal Dialogs for Edit, Deletion & Confirmation
    instToEdit?.let { inst ->
        var editedName by remember { mutableStateOf(inst) }
        AlertDialog(
            onDismissRequest = { instToEdit = null },
            title = { Text("Editar Instituição", maxLines = 1) },
            text = {
                OutlinedTextField(
                    value = editedName,
                    onValueChange = { editedName = it },
                    singleLine = true,
                    label = { Text("Nome da Instituição") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.updateInstitutionName(inst, editedName)
                        instToEdit = null
                    }
                ) {
                    Text("Guardar")
                }
            },
            dismissButton = {
                TextButton(onClick = { instToEdit = null }) {
                    Text("Cancelar")
                }
            }
        )
    }

    courseToEdit?.let { (inst, course) ->
        var editedName by remember { mutableStateOf(course) }
        AlertDialog(
            onDismissRequest = { courseToEdit = null },
            title = { Text("Editar Curso", maxLines = 1) },
            text = {
                OutlinedTextField(
                    value = editedName,
                    onValueChange = { editedName = it },
                    singleLine = true,
                    label = { Text("Nome do Curso") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.updateCourseName(inst, course, editedName)
                        courseToEdit = null
                    }
                ) {
                    Text("Guardar")
                }
            },
            dismissButton = {
                TextButton(onClick = { courseToEdit = null }) {
                    Text("Cancelar")
                }
            }
        )
    }

    discToEdit?.let { (inst, course, disc) ->
        var editedName by remember { mutableStateOf(disc) }
        var editedSchedule by remember { mutableStateOf(viewModel.getSchedule(inst, course, disc)) }
        AlertDialog(
            onDismissRequest = { discToEdit = null },
            title = { Text("Editar Disciplina e Agendamento", maxLines = 1) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .imePadding(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = editedName,
                        onValueChange = { editedName = it },
                        singleLine = true,
                        label = { Text("Nome da Disciplina") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(
                        onClick = {
                            val parts = editedSchedule.split(" ")
                            val dateParts = parts.getOrNull(0)?.split("-") ?: listOf("13", "12", "2026")
                            val timeParts = parts.getOrNull(1)?.split(":") ?: listOf("10", "00")
                            val (day, month, year) = if ((dateParts.getOrNull(0)?.length ?: 0) == 4) {
                                Triple(dateParts.getOrNull(2)?.toIntOrNull() ?: 13, (dateParts.getOrNull(1)?.toIntOrNull() ?: 12) - 1, dateParts.getOrNull(0)?.toIntOrNull() ?: 2026)
                            } else {
                                Triple(dateParts.getOrNull(0)?.toIntOrNull() ?: 13, (dateParts.getOrNull(1)?.toIntOrNull() ?: 12) - 1, dateParts.getOrNull(2)?.toIntOrNull() ?: 2026)
                            }
                            val hour = timeParts.getOrNull(0)?.toIntOrNull() ?: 10
                            val minute = timeParts.getOrNull(1)?.toIntOrNull() ?: 0

                            DatePickerDialog(context, { _, y, m, d ->
                                TimePickerDialog(context, { _, h, min ->
                                    editedSchedule = String.format(Locale.getDefault(), "%02d-%02d-%d %02d:%02d", d, m + 1, y, h, min)
                                }, hour, minute, true).show()
                            }, year, month, day).show()
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Data/Hora: $editedSchedule")
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.updateDisciplineDetails(inst, course, disc, editedName, editedSchedule)
                        discToEdit = null
                    }
                ) {
                    Text("Guardar")
                }
            },
            dismissButton = {
                TextButton(onClick = { discToEdit = null }) {
                    Text("Cancelar")
                }
            }
        )
    }

    instToDelete?.let { inst ->
        AlertDialog(
            onDismissRequest = { instToDelete = null },
            title = { Text("Confirmar Exclusão", maxLines = 1) },
            text = { Text("Deseja mesmo apagar a instituição $inst?", maxLines = 1) },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.removeConfiguredInstitution(inst)
                        instToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Apagar", maxLines = 1)
                }
            },
            dismissButton = {
                TextButton(onClick = { instToDelete = null }) {
                    Text("Cancelar", maxLines = 1)
                }
            }
        )
    }

    instInUseWarning?.let { inst ->
        AlertDialog(
            onDismissRequest = { instInUseWarning = null },
            title = { Text("Não é possível apagar", maxLines = 1) },
            text = { Text("A instituição $inst não pode ser apagada pois foi escolhida por pelo menos um cliente.", maxLines = 2) },
            confirmButton = {
                Button(onClick = { instInUseWarning = null }) {
                    Text("OK", maxLines = 1)
                }
            }
        )
    }

    courseToDelete?.let { (inst, course) ->
        AlertDialog(
            onDismissRequest = { courseToDelete = null },
            title = { Text("Confirmar Exclusão", maxLines = 1) },
            text = { Text("Deseja mesmo apagar o curso $course?", maxLines = 1) },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.removeCourseFromInstitution(inst, course)
                        courseToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Apagar", maxLines = 1)
                }
            },
            dismissButton = {
                TextButton(onClick = { courseToDelete = null }) {
                    Text("Cancelar", maxLines = 1)
                }
            }
        )
    }

    courseInUseWarning?.let { course ->
        AlertDialog(
            onDismissRequest = { courseInUseWarning = null },
            title = { Text("Não é possível apagar", maxLines = 1) },
            text = { Text("O curso $course não pode ser apagado pois foi escolhido por pelo menos um cliente nesta instituição.", maxLines = 2) },
            confirmButton = {
                Button(onClick = { courseInUseWarning = null }) {
                    Text("OK", maxLines = 1)
                }
            }
        )
    }

    discToDelete?.let { (inst, course, disc) ->
        AlertDialog(
            onDismissRequest = { discToDelete = null },
            title = { Text("Confirmar Exclusão", maxLines = 1) },
            text = { Text("Deseja mesmo apagar a disciplina $disc?", maxLines = 1) },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.removeDisciplineFromInstitutionCourse(inst, course, disc)
                        discToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Apagar", maxLines = 1)
                }
            },
            dismissButton = {
                TextButton(onClick = { discToDelete = null }) {
                    Text("Cancelar", maxLines = 1)
                }
            }
        )
    }

    discInUseWarning?.let { disc ->
        AlertDialog(
            onDismissRequest = { discInUseWarning = null },
            title = { Text("Não é possível apagar", maxLines = 1) },
            text = { Text("A disciplina $disc não pode ser apagada pois foi escolhida por pelo menos um cliente nesta instituição.", maxLines = 2) },
            confirmButton = {
                Button(onClick = { discInUseWarning = null }) {
                    Text("OK", maxLines = 1)
                }
            }
        )
    }

    showImportDialogForInst?.let { targetInst ->
        val otherInstitutions = viewModel.configuredInstitutions.filter { it != targetInst }
        var selectedSourceInst by remember { mutableStateOf(otherInstitutions.getOrNull(0) ?: "") }
        val sourceCourses = viewModel.institutionCourses[selectedSourceInst] ?: emptyList()
        var selectedSourceCourse by remember { mutableStateOf(sourceCourses.getOrNull(0) ?: "") }

        AlertDialog(
            onDismissRequest = { showImportDialogForInst = null },
            title = { Text("Importar Curso de Outra Instituição", maxLines = 1) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (otherInstitutions.isEmpty()) {
                        Text("Não existem outras instituições com cursos configurados.", fontSize = 12.sp)
                    } else {
                        Text("Selecione a instituição de origem:", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        otherInstitutions.forEach { inst ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedSourceInst = inst
                                        selectedSourceCourse = (viewModel.institutionCourses[inst] ?: emptyList()).getOrNull(0) ?: ""
                                    },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(selected = selectedSourceInst == inst, onClick = {
                                    selectedSourceInst = inst
                                    selectedSourceCourse = (viewModel.institutionCourses[inst] ?: emptyList()).getOrNull(0) ?: ""
                                })
                                Text(inst, fontSize = 12.sp)
                            }
                        }

                        if (selectedSourceInst.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text("Selecione o curso a importar:", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            val availCourses = viewModel.institutionCourses[selectedSourceInst] ?: emptyList()
                            if (availCourses.isEmpty()) {
                                Text("Esta instituição não possui cursos.", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                            } else {
                                availCourses.forEach { course ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { selectedSourceCourse = course },
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        RadioButton(selected = selectedSourceCourse == course, onClick = { selectedSourceCourse = course })
                                        Text(course, fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (otherInstitutions.isNotEmpty() && selectedSourceCourse.isNotEmpty()) {
                    Button(
                        onClick = {
                            viewModel.importCourseFromInstitution(targetInst, selectedSourceInst, selectedSourceCourse)
                            showImportDialogForInst = null
                        }
                    ) {
                        Text("Importar")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialogForInst = null }) {
                    Text("Cancelar")
                }
            }
        )
    }

    if (confirmDialogAction != null) {
        val action = confirmDialogAction
        AlertDialog(
            onDismissRequest = { confirmDialogAction = null },
            title = { Text(confirmDialogTitle, maxLines = 1) },
            text = { Text(confirmDialogMessage) },
            confirmButton = {
                Button(
                    onClick = {
                        action?.invoke()
                        confirmDialogAction = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Confirmar")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDialogAction = null }) {
                    Text("Cancelar")
                }
            }
        )
    }

    if (showSuperEditDialog) {
        AlertDialog(
            onDismissRequest = { showSuperEditDialog = false },
            title = { Text("Alterar Credenciais do Super-Operador", maxLines = 1) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = tempNewIdentifier,
                        onValueChange = { tempNewIdentifier = it },
                        label = { Text("Novo Nome ou E-mail") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = tempNewPass,
                        onValueChange = { tempNewPass = it },
                        label = { Text("Nova Palavra-passe") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showSuperEditDialog = false
                        oldPassConfirmInput = ""
                        showSuperConfirmDialog = true
                    }
                ) {
                    Text("Guardar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSuperEditDialog = false }) {
                    Text("Voltar")
                }
            }
        )
    }

    if (showSuperConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showSuperConfirmDialog = false },
            title = { Text("Confirmar Senha Anterior", maxLines = 1) },
            text = {
                OutlinedTextField(
                    value = oldPassConfirmInput,
                    onValueChange = { oldPassConfirmInput = it },
                    label = { Text("Insira a Senha/Palavra-passe Anterior") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showSuperConfirmDialog = false
                        resultOutcomeMessage = viewModel.verifyAndApplySuperCredentials(oldPassConfirmInput, tempNewIdentifier, tempNewPass)
                    }
                ) {
                    Text("Confirmar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSuperConfirmDialog = false }) {
                    Text("Voltar")
                }
            }
        )
    }

    resultOutcomeMessage?.let { msg: String ->
        AlertDialog(
            onDismissRequest = { resultOutcomeMessage = null },
            title = { Text("Resultado da Alteração", maxLines = 1) },
            text = { Text(msg) },
            confirmButton = {
                Button(onClick = { resultOutcomeMessage = null }) {
                    Text("OK")
                }
            }
        )
    }

    if (showDeactivateAllPasswordDialog) {
        val activeCount = viewModel.operatorsList.count { !it.isSuperOperator && it.active }
        AlertDialog(
            onDismissRequest = {
                if (!deactivateAllVerifying) showDeactivateAllPasswordDialog = false
            },
            title = { Text("Desativar Todos os Operadores", fontSize = 15.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Esta ação irá desativar $activeCount operador(es) comum(ns) ativo(s). O Super-Operador não será desativado.\nIntroduza a palavra-passe do Super-Operador para confirmar:",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = deactivateAllPasswordInput,
                        onValueChange = {
                            deactivateAllPasswordInput = it
                            deactivateAllPasswordError = null
                        },
                        label = { Text("Palavra-passe do Super-Operador") },
                        singleLine = true,
                        enabled = !deactivateAllVerifying,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    deactivateAllPasswordError?.let { err ->
                        Text(err, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                    }
                    if (deactivateAllVerifying) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Text("A verificar palavra-passe...", fontSize = 11.sp)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !deactivateAllVerifying && deactivateAllPasswordInput.isNotBlank(),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        deactivateAllVerifying = true
                        deactivateAllPasswordError = null
                        viewModel.verifyPasswordAndDeactivateAllOperators(deactivateAllPasswordInput) { success, msg ->
                            deactivateAllVerifying = false
                            if (success) {
                                showDeactivateAllPasswordDialog = false
                                deactivateAllPasswordInput = ""
                                longClickedOperatorUid = null
                                resultOutcomeMessage = msg ?: "Operadores desativados com sucesso."
                            } else {
                                deactivateAllPasswordError = msg ?: "Palavra-passe incorreta."
                            }
                        }
                    }
                ) {
                    Text("Confirmar e Desativar")
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !deactivateAllVerifying,
                    onClick = {
                        showDeactivateAllPasswordDialog = false
                        deactivateAllPasswordInput = ""
                        deactivateAllPasswordError = null
                    }
                ) {
                    Text("Cancelar")
                }
            }
        )
    }

    showOperatorRegSuccessDialog?.let { regMsg ->
        AlertDialog(
            onDismissRequest = { showOperatorRegSuccessDialog = null },
            title = { Text("Pedido Pendente de Autorização", fontSize = 15.sp, fontWeight = FontWeight.Bold) },
            text = { Text(regMsg) },
            confirmButton = {
                Button(onClick = { showOperatorRegSuccessDialog = null }) {
                    Text("Entendi")
                }
            }
        )
    }

    if (showLogoutPasswordDialog) {
        val roleLabel = if (viewModel.isSuperOperator) "Super-Operador" else "Operador"
        AlertDialog(
            onDismissRequest = {
                if (!logoutVerifying) showLogoutPasswordDialog = false
            },
            title = { Text("Confirmar Palavra-passe ($roleLabel)", fontSize = 15.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Introduza a palavra-passe da conta ${viewModel.currentOperatorEmail ?: roleLabel} para terminar a sessão:",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = logoutPasswordInput,
                        onValueChange = {
                            logoutPasswordInput = it
                            logoutPasswordError = null
                        },
                        label = { Text("Palavra-passe do $roleLabel") },
                        singleLine = true,
                        enabled = !logoutVerifying,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    logoutPasswordError?.let { err ->
                        Text(err, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                    }
                    if (logoutVerifying) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Text("A verificar palavra-passe...", fontSize = 11.sp)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !logoutVerifying && logoutPasswordInput.isNotBlank(),
                    onClick = {
                        logoutVerifying = true
                        logoutPasswordError = null
                        viewModel.verifyPasswordAndLogout(logoutPasswordInput) { success, err ->
                            logoutVerifying = false
                            if (success) {
                                showLogoutPasswordDialog = false
                                logoutPasswordInput = ""
                                authMessage = "Sessão terminada com segurança."
                            } else {
                                logoutPasswordError = err ?: "Palavra-passe incorreta."
                            }
                        }
                    }
                ) {
                    Text("Confirmar e Terminar")
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !logoutVerifying,
                    onClick = {
                        showLogoutPasswordDialog = false
                        logoutPasswordInput = ""
                        logoutPasswordError = null
                    }
                ) {
                    Text("Cancelar")
                }
            }
        )
    }

    if (showClientSelectionForQrDialog) {
        val allClients = viewModel.clients
        AlertDialog(
            onDismissRequest = { showClientSelectionForQrDialog = false },
            title = { Text("Selecionar Cliente para Gerar QR Code", fontSize = 15.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 400.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (allClients.isEmpty()) {
                        Text("Nenhum cliente registado no sistema.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        Text("Escolha o cliente cujo perfil será atribuído ao escanear o QR:", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(modifier = Modifier.height(4.dp))
                        allClients.forEach { client ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        clientForQrGenerated = client
                                        showClientSelectionForQrDialog = false
                                        showActualQrDialog = true
                                    },
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(client.name, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    Text("Selecionar ➔", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showClientSelectionForQrDialog = false }) {
                    Text("Cancelar")
                }
            }
        )
    }

    if (showActualQrDialog) {
        val client = clientForQrGenerated
        val qrBmp: android.graphics.Bitmap? = if (client != null) viewModel.generateClientQrBitmap(client.id) else null
        AlertDialog(
            onDismissRequest = { showActualQrDialog = false },
            title = { Text("QR Code para ${client?.name ?: "Cliente"}", maxLines = 1) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Peça ao cliente para escanear este código na aplicação dele:", fontSize = 12.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                    if (qrBmp != null) {
                        androidx.compose.foundation.Image(
                            bitmap = qrBmp.asImageBitmap(),
                            contentDescription = "QR Code",
                            modifier = Modifier.size(240.dp)
                        )
                    } else {
                        Text("Erro ao gerar QR Code", color = MaterialTheme.colorScheme.error)
                    }
                    Text("Cliente Atribuído: ${client?.name ?: "N/D"}", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                }
            },
            confirmButton = {
                Button(onClick = { showActualQrDialog = false }) {
                    Text("Fechar")
                }
            }
        )
    }

    if (showSmsPairingDialog) {
        val allClients = viewModel.clients
        val selectedSmsClients = remember { mutableStateMapOf<Int, Boolean>() }
        var selectAllSms by remember { mutableStateOf(false) }

        AlertDialog(
            onDismissRequest = { showSmsPairingDialog = false },
            title = { Text("Gerar & Enviar Código SMS de Uso Único", fontSize = 15.sp, fontWeight = FontWeight.Bold) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 400.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                selectAllSms = !selectAllSms
                                allClients.forEach { c -> selectedSmsClients[c.id] = selectAllSms }
                            },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Selecionar Todos (${allClients.size})", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Checkbox(
                            checked = selectAllSms,
                            onCheckedChange = { checked ->
                                selectAllSms = checked
                                allClients.forEach { c -> selectedSmsClients[c.id] = checked }
                            }
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    allClients.forEach { client ->
                        val isChecked = selectedSmsClients[client.id] == true
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { selectedSmsClients[client.id] = !isChecked },
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(client.name, fontSize = 12.sp, maxLines = 1, modifier = Modifier.weight(1f))
                            Checkbox(
                                checked = isChecked,
                                onCheckedChange = { checked -> selectedSmsClients[client.id] = checked }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val idsToSend = allClients.filter { selectedSmsClients[it.id] == true }.map { it.id }
                        if (idsToSend.isNotEmpty()) {
                            viewModel.sendSmsPairingCodeToClients(idsToSend)
                        }
                        showSmsPairingDialog = false
                    }
                ) {
                    Text("Enviar Código SMS (Rota SIM)")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSmsPairingDialog = false }) {
                    Text("Cancelar")
                }
            }
        )
    }
}

@Composable
fun AddItemRow(
    placeholder: String,
    value: String,
    onValueChange: (String) -> Unit,
    onAdd: (String) -> Unit,
    trailingActionIcon: (@Composable () -> Unit)? = null
) {
    var isFocused by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current

    Row(
        modifier = Modifier.fillMaxWidth(),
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
            if (value.isEmpty()) {
                Text(placeholder, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { isFocused = it.isFocused },
                singleLine = true,
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                textStyle = LocalTextStyle.current.copy(fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
            )
        }
        if (isFocused || value.isNotEmpty()) {
            Spacer(modifier = Modifier.width(4.dp))
            IconButton(
                onClick = {
                    if (value.isNotBlank()) {
                        onAdd(value)
                    }
                    focusManager.clearFocus()
                },
                modifier = Modifier.size(32.dp)
            ) {
                Icon(Icons.Default.Check, contentDescription = "Aceitar", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            }
            IconButton(
                onClick = {
                    onValueChange("")
                    focusManager.clearFocus()
                },
                modifier = Modifier.size(32.dp)
            ) {
                Icon(Icons.Default.Close, contentDescription = "Cancelar", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
            }
        } else if (trailingActionIcon != null) {
            Spacer(modifier = Modifier.width(4.dp))
            trailingActionIcon()
        }
    }
}

@Composable
private fun PlayerFormDialog(
    title: String,
    initialName: String,
    initialPhone: String,
    initialPhone2: String,
    initialGender: String,
    onDismiss: () -> Unit,
    onSave: (name: String, phone: String, phone2: String, gender: String) -> Unit
) {
    var name by remember(title, initialName) { mutableStateOf(initialName) }
    var phone by remember(title, initialPhone) { mutableStateOf(initialPhone) }
    var phone2 by remember(title, initialPhone2) { mutableStateOf(initialPhone2) }
    var gender by remember(title, initialGender) { mutableStateOf(initialGender) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(36.dp)
                        .border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp))
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (name.isEmpty()) {
                        Text("Nome *", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
                    }
                    BasicTextField(
                        value = name,
                        onValueChange = { name = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        textStyle = LocalTextStyle.current.copy(fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (phone.isEmpty()) {
                            Text("Telemóvel 1", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
                        }
                        BasicTextField(
                            value = phone,
                            onValueChange = { phone = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            textStyle = LocalTextStyle.current.copy(fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                            .padding(horizontal = 8.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (phone2.isEmpty()) {
                            Text("Telemóvel 2", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
                        }
                        BasicTextField(
                            value = phone2,
                            onValueChange = { phone2 = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                            textStyle = LocalTextStyle.current.copy(fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Género *:", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Row(
                        modifier = Modifier.clickable { gender = com.mattaatta.model.GenderValues.FEMALE },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = gender == com.mattaatta.model.GenderValues.FEMALE,
                            onClick = { gender = com.mattaatta.model.GenderValues.FEMALE },
                            modifier = Modifier.size(28.dp)
                        )
                        Text("Feminino", fontSize = 12.sp)
                    }
                    Row(
                        modifier = Modifier.clickable { gender = com.mattaatta.model.GenderValues.MALE },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = gender == com.mattaatta.model.GenderValues.MALE,
                            onClick = { gender = com.mattaatta.model.GenderValues.MALE },
                            modifier = Modifier.size(28.dp)
                        )
                        Text("Masculino", fontSize = 12.sp)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank() && com.mattaatta.model.GenderValues.isValid(gender),
                onClick = { onSave(name, phone, phone2, gender) }
            ) {
                Text("Guardar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        }
    )
}
