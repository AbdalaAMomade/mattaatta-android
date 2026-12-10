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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mattaatta.viewmodel.MainViewModel
import kotlinx.coroutines.delay
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun SettingsScreen(
    viewModel: MainViewModel,
    onScanQrClick: () -> Unit
) {
    var url by remember { mutableStateOf(viewModel.firebaseUrl) }
    var apiKey by remember { mutableStateOf(viewModel.firebaseApiKey) }
    var projectId by remember { mutableStateOf(viewModel.firebaseProjectId) }
    var emailInput by remember { mutableStateOf("") }
    var passInput by remember { mutableStateOf("") }
    var loginError by remember { mutableStateOf(false) }
    var authMessage by remember { mutableStateOf<String?>(null) }
    var isFirebaseExpanded by remember { mutableStateOf(false) }
    var isFirebaseEditable by remember { mutableStateOf(false) }

    var newInstInput by remember { mutableStateOf("") }

    // Long click toggle state for trash can & edit icons
    var longClickedInst by remember { mutableStateOf<String?>(null) }
    var longClickedCourse by remember { mutableStateOf<Pair<String, String>?>(null) }
    var longClickedDisc by remember { mutableStateOf<Triple<String, String, String>?>(null) }

    // Edit states & dialog states
    var instToEdit by remember { mutableStateOf<String?>(null) }
    var courseToEdit by remember { mutableStateOf<Pair<String, String>?>(null) } // Pair(inst, course)
    var discToEdit by remember { mutableStateOf<Triple<String, String, String>?>(null) } // Triple(inst, course, disc)

    // Import course dialog state
    var showImportDialogForInst by remember { mutableStateOf<String?>(null) }

    // Deletion states & dialog states
    var instToDelete by remember { mutableStateOf<String?>(null) }
    var instInUseWarning by remember { mutableStateOf<String?>(null) }

    var courseToDelete by remember { mutableStateOf<Pair<String, String>?>(null) } // Pair(inst, course)
    var courseInUseWarning by remember { mutableStateOf<String?>(null) }

    var discToDelete by remember { mutableStateOf<Triple<String, String, String>?>(null) } // Triple(inst, course, disc)
    var discInUseWarning by remember { mutableStateOf<String?>(null) }

    var isInstitutionsExpanded by remember { mutableStateOf(true) }
    var expandedInstitution by remember { mutableStateOf<String?>(null) }

    val context = LocalContext.current

    Scaffold { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(16.dp)
                .imePadding(),
            contentPadding = PaddingValues(bottom = 250.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                // Mode status card
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(
                        containerColor = if (viewModel.isManagerMode) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer
                    )
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = if (viewModel.isManagerMode) "Modo Atual: Gestor" else "Modo Atual: Cliente",
                            fontSize = 18.sp,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        if (viewModel.isManagerMode) {
                            Button(onClick = { viewModel.switchToClientMode() }) {
                                Text("Mudar para Modo Cliente", maxLines = 1)
                            }
                        }
                    }
                }
            }

            if (!viewModel.isOperatorMode) {
                // ================= CLIENT SETTINGS =================
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Configurações de Leitura do Cliente (TTS)", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = MaterialTheme.colorScheme.primary)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Ler mensagens enviadas pela Rota App (Só com Auricular)", fontSize = 12.sp)
                                Switch(
                                    checked = viewModel.clientReadAppRoute,
                                    onCheckedChange = { viewModel.updateClientReadAppRoute(it) }
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Ler mensagens Encriptadas (Decifradas)", fontSize = 12.sp)
                                Switch(
                                    checked = viewModel.clientReadEncryptedRoute,
                                    onCheckedChange = { viewModel.updateClientReadEncryptedRoute(it) }
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Repetições da Leitura: ${viewModel.clientReadRepetitions}", fontSize = 12.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Button(
                                        onClick = {
                                            val current: Int = viewModel.clientReadRepetitions
                                            if (current > 1) viewModel.updateClientReadRepetitions(current - 1)
                                        },
                                        modifier = Modifier.size(32.dp),
                                        contentPadding = PaddingValues(0.dp)
                                    ) {
                                        Text("-")
                                    }
                                    Text("${viewModel.clientReadRepetitions}", fontWeight = FontWeight.Bold)
                                    Button(
                                        onClick = {
                                            val current: Int = viewModel.clientReadRepetitions
                                            if (current < 10) viewModel.updateClientReadRepetitions(current + 1)
                                        },
                                        modifier = Modifier.size(32.dp),
                                        contentPadding = PaddingValues(0.dp)
                                    ) {
                                        Text("+")
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Emparelhamento por QR Code", fontWeight = FontWeight.Bold, maxLines = 1)
                            Text("ID do Operador Vinculado: ${viewModel.linkedOperatorId}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Button(
                                onClick = onScanQrClick,
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)
                            ) {
                                Text("Ler QR Code de Emparelhamento", maxLines = 1)
                            }
                        }
                    }
                }

                if (!viewModel.isManagerMode) {
                    item {
                        Card(modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Entrar como Gestor / Operador", fontWeight = FontWeight.Bold, maxLines = 1)
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(36.dp)
                                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                                        .padding(horizontal = 8.dp),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    if (emailInput.isEmpty()) {
                                        Text("Email do Operador", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
                                    }
                                    BasicTextField(
                                        value = emailInput,
                                        onValueChange = { emailInput = it },
                                        modifier = Modifier.fillMaxWidth(),
                                        singleLine = true,
                                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                        textStyle = LocalTextStyle.current.copy(fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(36.dp)
                                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                                        .padding(horizontal = 8.dp),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    if (passInput.isEmpty()) {
                                        Text("Senha do Operador", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
                                    }
                                    BasicTextField(
                                        value = passInput,
                                        onValueChange = { passInput = it },
                                        modifier = Modifier.fillMaxWidth(),
                                        singleLine = true,
                                        visualTransformation = PasswordVisualTransformation(),
                                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                        textStyle = LocalTextStyle.current.copy(fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
                                    )
                                }
                                if (loginError) {
                                    LaunchedEffect(loginError) {
                                        delay(3000L)
                                        loginError = false
                                    }
                                    Text("Credenciais incorretas! Permanece em Modo Cliente.", color = MaterialTheme.colorScheme.error, maxLines = 1)
                                }
                                val msg = authMessage
                                if (msg != null) {
                                    Text(msg, color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = {
                                            val success = viewModel.login(emailInput, passInput)
                                            if (success) {
                                                loginError = false
                                                authMessage = "Login efetuado com sucesso!"
                                                emailInput = ""
                                                passInput = ""
                                            } else {
                                                loginError = true
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Entrar", maxLines = 1)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            if (emailInput.isNotBlank() && passInput.isNotBlank()) {
                                                viewModel.registerOperator(emailInput, passInput) { success, err ->
                                                    if (success) {
                                                        authMessage = "Operador registado com sucesso!"
                                                        emailInput = ""
                                                        passInput = ""
                                                    } else {
                                                        authMessage = "Erro: ${err ?: "Falha no registo"}"
                                                    }
                                                }
                                            } else {
                                                authMessage = "Preencha email e senha para registar."
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Registar", maxLines = 1)
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                // ================= OPERATOR SETTINGS =================
                item {
                    LaunchedEffect(Unit) {
                        viewModel.refreshSims()
                    }
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Configuração de Cartão SIM para Envio de SMS", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            Text("Selecione o cartão SIM a utilizar para enviar os comprovativos e mensagens via SIM:", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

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

                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Definições Gerais e Ocultação", fontWeight = FontWeight.Bold, maxLines = 1)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Ocultar informação financeira (Asteriscos)", fontSize = 12.sp)
                                Switch(
                                    checked = viewModel.maskFinancialInfo,
                                    onCheckedChange = { viewModel.toggleMaskFinancialInfo() }
                                )
                            }

                            Text("Lembrete de Clientes Sem Telemóvel (Dias):", fontSize = 12.sp)
                            var daysInput by remember { mutableStateOf(viewModel.missingPhoneReminderDays.toString()) }
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                OutlinedTextField(
                                    value = daysInput,
                                    onValueChange = { daysInput = it },
                                    singleLine = true,
                                    modifier = Modifier.width(80.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Button(onClick = {
                                    val d = daysInput.toIntOrNull() ?: 3
                                    viewModel.updateMissingPhoneReminderDays(d)
                                }) {
                                    Text("Salvar")
                                }
                            }

                            Spacer(modifier = Modifier.height(4.dp))
                            Text("Backup & Recuperação (Google Drive)", fontWeight = FontWeight.Bold, maxLines = 1)
                            var backupJsonOutput by remember { mutableStateOf("") }
                            var restoreJsonInput by remember { mutableStateOf("") }

                            Button(
                                onClick = { backupJsonOutput = viewModel.exportDatabaseToJson() },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Fazer Backup (Exportar Base de Dados)")
                            }

                            if (backupJsonOutput.isNotEmpty()) {
                                OutlinedTextField(
                                    value = backupJsonOutput,
                                    onValueChange = {},
                                    readOnly = true,
                                    modifier = Modifier.fillMaxWidth().height(100.dp),
                                    textStyle = LocalTextStyle.current.copy(fontSize = 10.sp)
                                )
                            }

                            OutlinedTextField(
                                value = restoreJsonInput,
                                onValueChange = { restoreJsonInput = it },
                                label = { Text("Colar JSON de Backup para Restaurar") },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = {
                                    if (restoreJsonInput.isNotBlank()) {
                                        viewModel.importDatabaseFromJson(restoreJsonInput)
                                        restoreJsonInput = ""
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                                enabled = restoreJsonInput.isNotBlank()
                            ) {
                                Text("Restaurar Backup")
                            }
                        }
                    }
                }

            item {
                Text("Gestão de Instituições, Cursos e Disciplinas", fontSize = 18.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, maxLines = 1)
            }

            // Hierarchical Institutions -> Courses -> Disciplines & Schedules management
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { isInstitutionsExpanded = !isInstitutionsExpanded },
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Instituições Configuradas", fontWeight = FontWeight.Bold, maxLines = 1)
                            Icon(
                                imageVector = if (isInstitutionsExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                contentDescription = "Expandir/Colapsar"
                            )
                        }

                        if (isInstitutionsExpanded) {
                            AddItemRow(
                                placeholder = "Adicionar nova instituição",
                                value = newInstInput,
                                onValueChange = { newInstInput = it },
                                onAdd = { viewModel.addConfiguredInstitution(it); newInstInput = "" }
                            )
                            Spacer(modifier = Modifier.height(4.dp))

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 135.dp)
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                                    .padding(4.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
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
                                                    // Edit icon
                                                    IconButton(
                                                        onClick = {
                                                            instToEdit = inst
                                                            longClickedInst = null
                                                        },
                                                        modifier = Modifier.size(28.dp)
                                                    ) {
                                                        Icon(Icons.Default.Edit, contentDescription = "Editar", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                                    }
                                                    Spacer(modifier = Modifier.width(2.dp))
                                                    // Trash icon (replaces arrow)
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
                                                        Icon(Icons.Default.Delete, contentDescription = "Apagar", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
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
                                                                    // Edit icon
                                                                    IconButton(
                                                                        onClick = {
                                                                            courseToEdit = Pair(inst, course)
                                                                            longClickedCourse = null
                                                                        },
                                                                        modifier = Modifier.size(26.dp)
                                                                    ) {
                                                                        Icon(Icons.Default.Edit, contentDescription = "Editar", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                                                                    }
                                                                    Spacer(modifier = Modifier.width(2.dp))
                                                                    // Trash icon (replaces arrow)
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
                                                                        Icon(Icons.Default.Delete, contentDescription = "Apagar", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(14.dp))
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
                                                                            Text("📅 $currentSchedule (Toque para editar)", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                                                                        }
                                                                        if (longClickedDisc == Triple(inst, course, disc)) {
                                                                            // Edit icon
                                                                            IconButton(
                                                                                onClick = {
                                                                                    discToEdit = Triple(inst, course, disc)
                                                                                    longClickedDisc = null
                                                                                },
                                                                                modifier = Modifier.size(26.dp)
                                                                            ) {
                                                                                Icon(Icons.Default.Edit, contentDescription = "Editar", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                                                                            }
                                                                            Spacer(modifier = Modifier.width(2.dp))
                                                                            // Trash icon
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

            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .combinedClickable(
                                    onClick = { isFirebaseExpanded = !isFirebaseExpanded },
                                    onLongClick = {
                                        isFirebaseEditable = !isFirebaseEditable
                                        viewModel.addLog(if (isFirebaseEditable) "🔓 Edição de Firebase desbloqueada" else "🔒 Edição de Firebase bloqueada")
                                    }
                                ),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Configuração Firebase & Operador", fontSize = 16.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, maxLines = 1)
                                Text(
                                    if (isFirebaseEditable) "🔓 Modo de Edição Ativo (Long-click para bloquear)" else "🔒 Bloqueado (Mantenha premido para editar)",
                                    fontSize = 11.sp,
                                    color = if (isFirebaseEditable) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                imageVector = if (isFirebaseExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                contentDescription = "Expandir/Colapsar"
                            )
                        }

                        if (isFirebaseExpanded) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(36.dp)
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                                    .padding(horizontal = 8.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                if (url.isEmpty()) {
                                    Text("URL da Base de Dados (Firebase)", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
                                }
                                BasicTextField(
                                    value = url,
                                    onValueChange = { if (isFirebaseEditable) url = it },
                                    enabled = isFirebaseEditable,
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    textStyle = LocalTextStyle.current.copy(fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(36.dp)
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                                    .padding(horizontal = 8.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                if (apiKey.isEmpty()) {
                                    Text("Web API Key", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
                                }
                                BasicTextField(
                                    value = apiKey,
                                    onValueChange = { if (isFirebaseEditable) apiKey = it },
                                    enabled = isFirebaseEditable,
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                    visualTransformation = PasswordVisualTransformation(),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    textStyle = LocalTextStyle.current.copy(fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(36.dp)
                                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
                                    .padding(horizontal = 8.dp),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                if (projectId.isEmpty()) {
                                    Text("ID do Projeto", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f))
                                }
                                BasicTextField(
                                    value = projectId,
                                    onValueChange = { if (isFirebaseEditable) projectId = it },
                                    enabled = isFirebaseEditable,
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    textStyle = LocalTextStyle.current.copy(fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Serviço de Envio de Mensagens (Twilio) Configurado", fontSize = 12.sp, maxLines = 1)
                                Switch(
                                    checked = viewModel.twilioConfigured,
                                    onCheckedChange = { if (isFirebaseEditable) viewModel.updateTwilioConfigured(it) },
                                    enabled = isFirebaseEditable
                                )
                            }

                            if (isFirebaseEditable) {
                                Button(
                                    onClick = {
                                        viewModel.updateFirebaseConfig(url, apiKey, projectId, "", "")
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

            item {
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = onScanQrClick,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.secondary)
                ) {
                    Text("Ler QR Code de Emparelhamento (Cliente)", maxLines = 1)
                }
            }
        }
    }
}

    // Import course dialog (named "Importar curso", multiselection with checkmarks, bottom buttons: fechar, importar)
    showImportDialogForInst?.let { targetInst ->
        val otherInstsWithCourses = viewModel.configuredInstitutions.filter { it != targetInst && (viewModel.institutionCourses[it]?.isNotEmpty() == true) }
        var selectedCoursesToImport by remember { mutableStateOf(setOf<Pair<String, String>>()) }

        AlertDialog(
            onDismissRequest = { showImportDialogForInst = null },
            title = { Text("Importar curso", maxLines = 1) },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 400.dp)
                        .verticalScroll(rememberScrollState())
                        .imePadding(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (otherInstsWithCourses.isEmpty()) {
                        Text("Nenhuma outra instituição possui cursos configurados para importar.")
                    } else {
                        Text("Selecione um ou vários cursos para importar:", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(modifier = Modifier.height(4.dp))
                        otherInstsWithCourses.forEach { srcInst ->
                            val srcCourses = viewModel.institutionCourses[srcInst] ?: emptyList()
                            if (srcCourses.isNotEmpty()) {
                                Text("• $srcInst", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                srcCourses.forEach { course ->
                                    val itemKey = Pair(srcInst, course)
                                    val isSelected = selectedCoursesToImport.contains(itemKey)
                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                selectedCoursesToImport = if (isSelected) {
                                                    selectedCoursesToImport - itemKey
                                                } else {
                                                    selectedCoursesToImport + itemKey
                                                }
                                            },
                                        color = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f) else MaterialTheme.colorScheme.surface,
                                        shape = RoundedCornerShape(6.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 8.dp, vertical = 6.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(course, fontSize = 12.sp, maxLines = 1, modifier = Modifier.weight(1f))
                                            Checkbox(
                                                checked = isSelected,
                                                onCheckedChange = { checked ->
                                                    selectedCoursesToImport = if (checked) {
                                                        selectedCoursesToImport + itemKey
                                                    } else {
                                                        selectedCoursesToImport - itemKey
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
            },
            confirmButton = {
                Button(
                    onClick = {
                        selectedCoursesToImport.forEach { (srcInst, course) ->
                            viewModel.importCourseFromInstitution(targetInst, srcInst, course)
                        }
                        showImportDialogForInst = null
                    },
                    enabled = selectedCoursesToImport.isNotEmpty()
                ) {
                    Text("Importar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialogForInst = null }) {
                    Text("Fechar")
                }
            }
        )
    }

    // Edit Dialogs
    instToEdit?.let { inst ->
        var editedName by remember { mutableStateOf(inst) }
        AlertDialog(
            onDismissRequest = { instToEdit = null },
            title = { Text("Editar Instituição", maxLines = 1) },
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
                        label = { Text("Nome da Instituição") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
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
                        label = { Text("Nome do Curso") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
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

    // Confirmation dialog to delete institution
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

    // Course deletion dialogs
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

    // Discipline deletion dialogs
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
