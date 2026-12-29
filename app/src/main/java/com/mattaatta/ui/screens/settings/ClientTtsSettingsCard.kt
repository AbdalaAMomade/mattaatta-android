package com.mattaatta.ui.screens.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Headset
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VolumeUp
import com.mattaatta.ui.theme.MattaattaColors
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.mattaatta.tts.InstantVoiceCache
import com.mattaatta.tts.TtsPrefs
import com.mattaatta.viewmodel.MainViewModel
import java.util.Locale

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ClientTtsSettingsCard(
    viewModel: MainViewModel,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onSpeakRepeated: (String, Int) -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, MattaattaColors.CardBorder),
        colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggleExpanded() },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Headset,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        "Configurações de Leitura de Voz (TTS)",
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = "Expandir/Colapsar"
                )
            }

            if (!expanded) return@Column

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Ler Rota App (Só com Auricular Conetado)", fontSize = 12.sp)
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
                Text("Ler Mensagens Encriptadas (Só com Auricular)", fontSize = 12.sp)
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
                Text("Manter ecrã ligado com a app aberta", fontSize = 12.sp)
                Switch(
                    checked = viewModel.clientKeepScreenOn,
                    onCheckedChange = { viewModel.updateClientKeepScreenOn(it) }
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Afixar app no primeiro plano", fontSize = 12.sp)
                Switch(
                    checked = viewModel.clientPinAppForeground,
                    onCheckedChange = { viewModel.updateClientPinAppForeground(it) }
                )
            }
            if (viewModel.clientPinAppForeground) {
                Text(
                    "Para desafixar manualmente, use o gesto do sistema ou desligue este interruptor.",
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            val smsPermContext = LocalContext.current
            var hasReceiveSmsPerm by remember {
                mutableStateOf(
                    ContextCompat.checkSelfPermission(
                        smsPermContext,
                        Manifest.permission.RECEIVE_SMS
                    ) == PackageManager.PERMISSION_GRANTED
                )
            }
            val smsPermLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission()
            ) { granted ->
                hasReceiveSmsPerm = granted
                if (granted) {
                    viewModel.updateClientReadSmsRoute(true)
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Ler SMS / Twilio (Offline, só com auricular)", fontSize = 12.sp)
                    Text(
                        "Identifica códigos [MTT] e e2e.v1. sem internet",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = viewModel.clientReadSmsRoute,
                    onCheckedChange = { enabled ->
                        if (enabled && !hasReceiveSmsPerm) {
                            smsPermLauncher.launch(Manifest.permission.RECEIVE_SMS)
                        } else {
                            viewModel.updateClientReadSmsRoute(enabled)
                        }
                    }
                )
            }
            if (viewModel.clientReadSmsRoute && !hasReceiveSmsPerm) {
                OutlinedButton(
                    onClick = { smsPermLauncher.launch(Manifest.permission.RECEIVE_SMS) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Conceder permissão para ler SMS recebidos", fontSize = 11.sp, maxLines = 1)
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Apagar SMS lidos automaticamente", fontSize = 12.sp)
                    Text(
                        if (viewModel.clientSmsAutoDeleteEnabled) {
                            "Remove SMS após ${viewModel.clientSmsAutoDeleteMinutes} min do fim da leitura"
                        } else {
                            "Desativado (apenas SMS já recebidos e lidos)"
                        },
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = viewModel.clientSmsAutoDeleteEnabled,
                    onCheckedChange = { viewModel.updateClientSmsAutoDeleteEnabled(it) }
                )
            }
            if (viewModel.clientSmsAutoDeleteEnabled) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Tempo após leitura:", fontSize = 11.sp)
                        Text(
                            "${viewModel.clientSmsAutoDeleteMinutes} min (5–120)",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Slider(
                        value = viewModel.clientSmsAutoDeleteMinutes.toFloat(),
                        onValueChange = { viewModel.updateClientSmsAutoDeleteMinutes(it.toInt()) },
                        valueRange = com.mattaatta.tts.AutoDeleteHelper.MIN_MINUTES.toFloat()..com.mattaatta.tts.AutoDeleteHelper.MAX_MINUTES.toFloat()
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Dizer \"B de bebé\" ao ler a letra B", fontSize = 12.sp)
                Switch(
                    checked = viewModel.clientPronounceBAsBebe,
                    onCheckedChange = { viewModel.updateClientPronounceBAsBebe(it) }
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Dizer \"D de dedo\" ao ler a letra D", fontSize = 12.sp)
                Switch(
                    checked = viewModel.clientPronounceDAsDedo,
                    onCheckedChange = { viewModel.updateClientPronounceDAsDedo(it) }
                )
            }

            StepperRow(
                title = "Repetições da Leitura: ${viewModel.clientReadRepetitions}",
                value = viewModel.clientReadRepetitions,
                min = 1,
                max = 10,
                onChange = { viewModel.updateClientReadRepetitions(it) }
            )

            StepperRow(
                title = "Repetições por Par/Palavra: ${viewModel.clientWordRepetitions}",
                value = viewModel.clientWordRepetitions,
                min = TtsPrefs.MIN_WORD_REPS,
                max = TtsPrefs.MAX_WORD_REPS,
                onChange = { viewModel.updateClientWordRepetitions(it) }
            )

            StepperRow(
                title = "Intervalo entre Repetições",
                subtitle = if (viewModel.clientReadIntervalMinutes == 0) {
                    "Imediato (sem espera)"
                } else {
                    "Aguardar ${viewModel.clientReadIntervalMinutes} min"
                },
                value = viewModel.clientReadIntervalMinutes,
                min = TtsPrefs.MIN_READ_INTERVAL_MINUTES,
                max = TtsPrefs.MAX_READ_INTERVAL_MINUTES,
                onChange = { viewModel.updateClientReadIntervalMinutes(it) }
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Definir tempo entre pares (máx. 30 s)", fontSize = 12.sp)
                Switch(
                    checked = viewModel.clientPairPauseEnabled,
                    onCheckedChange = { viewModel.updateClientPairPauseEnabled(it) }
                )
            }
            if (viewModel.clientPairPauseEnabled) {
                StepperRow(
                    title = "Tempo entre Pares",
                    subtitle = if (viewModel.clientPairPauseSeconds == 0) {
                        "Sem pausa extra (0 s)"
                    } else {
                        "Aguardar ${viewModel.clientPairPauseSeconds} s entre cada par"
                    },
                    value = viewModel.clientPairPauseSeconds,
                    min = TtsPrefs.MIN_PAIR_PAUSE_SECONDS,
                    max = TtsPrefs.MAX_PAIR_PAUSE_SECONDS,
                    onChange = { viewModel.updateClientPairPauseSeconds(it) }
                )
            }

            val rateLabel = when {
                viewModel.clientSpeechRate <= 0.7f -> "Lenta"
                viewModel.clientSpeechRate <= 0.95f -> "Calma"
                viewModel.clientSpeechRate <= 1.15f -> "Normal"
                else -> "Rápida"
            }
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Velocidade da Leitura", fontSize = 12.sp)
                    Text(
                        String.format(Locale.getDefault(), "%.2f× (%s)", viewModel.clientSpeechRate, rateLabel),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Slider(
                    value = viewModel.clientSpeechRate,
                    onValueChange = { viewModel.updateClientSpeechRate(it) },
                    valueRange = TtsPrefs.MIN_SPEECH_RATE..TtsPrefs.MAX_SPEECH_RATE,
                    steps = 9
                )
            }

            OutlinedButton(
                onClick = { onSpeakRepeated("1B 2D 3A 4C 5E", viewModel.clientReadRepetitions) },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("🔊 Testar Leitura (ex: 1B 2D 3A 4C 5E)", maxLines = 1)
            }

            HorizontalDivider()

            val ttsContext = LocalContext.current
            LaunchedEffect(Unit) {
                InstantVoiceCache.refreshStatus(ttsContext)
            }
            val cacheReadyCount = InstantVoiceCache.readyCount
            val cacheTotal = InstantVoiceCache.totalCount
            val cachePreparing = InstantVoiceCache.isPreparing
            val cacheStatus = InstantVoiceCache.statusMessage
            val isCacheComplete = cacheReadyCount >= cacheTotal

            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = if (isCacheComplete) {
                        "⚡ Voz Instantânea (1–100, A–E): Pronta ($cacheReadyCount/$cacheTotal)"
                    } else {
                        "⚡ Voz Instantânea (1–100, A–E): $cacheReadyCount/$cacheTotal"
                    },
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (isCacheComplete) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (cachePreparing) {
                    LinearProgressIndicator(
                        progress = { (cacheReadyCount.toFloat() / cacheTotal.toFloat()).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (!cacheStatus.isNullOrBlank()) {
                    Text(cacheStatus, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Button(
                    onClick = {
                        InstantVoiceCache.prepareCache(
                            context = ttsContext,
                            forceRegenerate = isCacheComplete
                        )
                    },
                    enabled = !cachePreparing,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = if (isCacheComplete) Icons.Default.Refresh else Icons.Default.Bolt,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    androidx.compose.foundation.layout.Spacer(modifier = Modifier.size(6.dp))
                    Text(
                        when {
                            cachePreparing -> "A gerar áudios locais..."
                            isCacheComplete -> "Regerar Voz Instantânea"
                            else -> "Preparar Voz Instantânea"
                        },
                        maxLines = 1
                    )
                }

                val pm = remember(ttsContext) {
                    ttsContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
                }
                val ignoringBattery = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    pm?.isIgnoringBatteryOptimizations(ttsContext.packageName) == true
                } else {
                    true
                }

                // Multi-permission check for reliable locked-screen TTS (SMS, Notifications, Bluetooth)
                val requiredPermissions = remember {
                    buildList {
                        add(Manifest.permission.RECEIVE_SMS)
                        add(Manifest.permission.READ_SMS)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            add(Manifest.permission.POST_NOTIFICATIONS)
                        }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            add(Manifest.permission.BLUETOOTH_CONNECT)
                        }
                    }
                }
                var permRefreshTick by remember { mutableStateOf(0) }
                val missingPermissions = remember(permRefreshTick, hasReceiveSmsPerm) {
                    requiredPermissions.filter { perm ->
                        ContextCompat.checkSelfPermission(ttsContext, perm) != PackageManager.PERMISSION_GRANTED
                    }
                }
                val multiPermLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions()
                ) { results ->
                    hasReceiveSmsPerm = results[Manifest.permission.RECEIVE_SMS]
                        ?: (ContextCompat.checkSelfPermission(ttsContext, Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED)
                    permRefreshTick++
                }

                if (missingPermissions.isNotEmpty() || !ignoringBattery) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = androidx.compose.material3.CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "⚠️ Permissões em falta para leitura bloqueado:",
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            if (missingPermissions.isNotEmpty()) {
                                val names = missingPermissions.map {
                                    when (it) {
                                        Manifest.permission.RECEIVE_SMS -> "Receber SMS"
                                        Manifest.permission.READ_SMS -> "Ler SMS"
                                        Manifest.permission.POST_NOTIFICATIONS -> "Notificações"
                                        Manifest.permission.BLUETOOTH_CONNECT -> "Bluetooth"
                                        else -> it
                                    }
                                }
                                Text(
                                    text = "• Falta: ${names.joinToString(", ")}",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Button(
                                    onClick = { multiPermLauncher.launch(missingPermissions.toTypedArray()) },
                                    modifier = Modifier.fillMaxWidth(),
                                    contentPadding = PaddingValues(vertical = 4.dp)
                                ) {
                                    Text("Conceder Permissões em Falta", fontSize = 11.sp)
                                }
                            }
                            if (!ignoringBattery) {
                                Text(
                                    text = "• Bateria ainda está com restrições.",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }
                }

                OutlinedButton(
                    onClick = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                            try {
                                val intent = Intent(
                                    Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                                    Uri.parse("package:${ttsContext.packageName}")
                                )
                                ttsContext.startActivity(intent)
                            } catch (_: Exception) {
                                ttsContext.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(
                        imageVector = Icons.Default.BatteryChargingFull,
                        contentDescription = null,
                        tint = if (ignoringBattery) MattaattaColors.Success else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    androidx.compose.foundation.layout.Spacer(modifier = Modifier.size(6.dp))
                    Text(
                        if (ignoringBattery) {
                            "Segundo plano sem restrição: Ativo"
                        } else {
                            "Permitir leitura com ecrã desligado"
                        },
                        maxLines = 1,
                        fontSize = 11.sp
                    )
                }

                HorizontalDivider()

                val svcRunning = com.mattaatta.service.ClientTtsListenerService.isRunning
                val svcHealthy = com.mattaatta.service.ClientTtsListenerService.isListenerHealthy
                val svcError = com.mattaatta.service.ClientTtsListenerService.lastListenerError
                val svcStartError = com.mattaatta.service.ClientTtsListenerService.lastServiceError
                val headsetOk = com.mattaatta.tts.HeadsetHelper.isHeadsetConnected(ttsContext)
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        "Diagnóstico de Leitura",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            Triple("Serviço", if (svcRunning) "Ativo" else "Parado", svcRunning),
                            Triple("Canal", if (svcHealthy) "Ligado" else "Erro", svcHealthy),
                            Triple("Auricular", if (headsetOk) "Ligado" else "Deslig.", headsetOk)
                        ).forEach { (label, stateText, isOk) ->
                            val dotColor = if (isOk) MattaattaColors.Success else MaterialTheme.colorScheme.error
                            androidx.compose.material3.Surface(
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(10.dp),
                                color = dotColor.copy(alpha = 0.14f),
                                border = BorderStroke(1.dp, dotColor.copy(alpha = 0.35f))
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        androidx.compose.foundation.layout.Box(
                                            modifier = Modifier
                                                .size(7.dp)
                                                .background(dotColor, CircleShape)
                                        )
                                        Text(
                                            label,
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                    }
                                    Text(
                                        stateText,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = dotColor,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                    if (!svcError.isNullOrBlank() && !svcHealthy) {
                        Text(
                            "Detalhe do canal: $svcError",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    if (!svcStartError.isNullOrBlank()) {
                        Text(
                            "Erro do serviço: $svcStartError",
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Text(
                        "Fila: ${com.mattaatta.tts.TtsSpeaker.pendingQueueCount} • Estado TTS: ${com.mattaatta.tts.TtsSpeaker.lastDiagnosticStatus}",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "Último SMS: ${com.mattaatta.service.SmsTtsReceiver.lastSmsDiagnostic}",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                HorizontalDivider()

                val bgGuide = remember { com.mattaatta.tts.BackgroundAutostartHelper.getGuide() }
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = androidx.compose.material3.CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "⚙️ Manter ativo em ${bgGuide.brandLabel}",
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        bgGuide.steps.forEach { step ->
                            Text(
                                text = step,
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { com.mattaatta.tts.BackgroundAutostartHelper.openAutostartSettings(ttsContext) },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(vertical = 4.dp)
                            ) {
                                Text("Abrir Auto-start", fontSize = 10.sp, maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = { com.mattaatta.tts.BackgroundAutostartHelper.openAppDetailsSettings(ttsContext) },
                                modifier = Modifier.weight(1f),
                                contentPadding = PaddingValues(vertical = 4.dp)
                            ) {
                                Text("Definições da App", fontSize = 10.sp, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StepperRow(
    title: String,
    subtitle: String? = null,
    value: Int,
    min: Int,
    max: Int,
    onChange: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontSize = 12.sp)
            if (subtitle != null) {
                Text(subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = { if (value > min) onChange(value - 1) },
                modifier = Modifier.size(32.dp),
                contentPadding = PaddingValues(0.dp)
            ) {
                Text("-")
            }
            Text("$value", fontWeight = FontWeight.Bold)
            Button(
                onClick = { if (value < max) onChange(value + 1) },
                modifier = Modifier.size(32.dp),
                contentPadding = PaddingValues(0.dp)
            ) {
                Text("+")
            }
        }
    }
}
