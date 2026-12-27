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
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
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
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .combinedClickable(
                        onClick = {},
                        onLongClick = { onToggleExpanded() }
                    ),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "🎧 Configurações de Leitura de Voz (TTS)",
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.primary
                )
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
                    Text(
                        when {
                            cachePreparing -> "A gerar áudios locais..."
                            isCacheComplete -> "🔄 Regerar Voz Instantânea"
                            else -> "⚡ Preparar Voz Instantânea"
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
                    Text(
                        if (ignoringBattery) {
                            "🔋 Segundo plano sem restrição: ✅ Ativo"
                        } else {
                            "🔋 Permitir leitura com ecrã desligado"
                        },
                        maxLines = 1,
                        fontSize = 11.sp
                    )
                }

                HorizontalDivider()

                val svcRunning = com.mattaatta.service.ClientTtsListenerService.isRunning
                val svcHealthy = com.mattaatta.service.ClientTtsListenerService.isListenerHealthy
                val svcError = com.mattaatta.service.ClientTtsListenerService.lastListenerError
                val headsetOk = com.mattaatta.tts.HeadsetHelper.isHeadsetConnected(ttsContext)
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        "Diagnóstico de Leitura",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        "Serviço: ${if (svcRunning) "Ativo" else "Parado"} • Canal: ${if (svcHealthy) "Ligado" else svcError ?: "Desligado"}",
                        fontSize = 11.sp,
                        color = if (svcRunning && svcHealthy) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
                    )
                    Text(
                        "Auricular: ${if (headsetOk) "Ligado" else "Desligado"} • Fila: ${com.mattaatta.tts.TtsSpeaker.pendingQueueCount}",
                        fontSize = 11.sp,
                        color = if (headsetOk) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
                    )
                    Text(
                        "Estado TTS: ${com.mattaatta.tts.TtsSpeaker.lastDiagnosticStatus}",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "Último SMS: ${com.mattaatta.service.SmsTtsReceiver.lastSmsDiagnostic}",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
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
