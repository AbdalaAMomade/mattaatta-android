package com.mattaatta.ui

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mattaatta.ui.screens.*
import com.mattaatta.ui.theme.MattaattaTheme
import com.mattaatta.viewmodel.MainViewModel
import com.mattaatta.viewmodel.Screen

@Suppress("ComposableNaming")
@Composable
fun MattaattaApp(
    viewModel: MainViewModel,
    onAuthenticateClick: () -> Unit,
    onScanQrClick: () -> Unit,
    onSpeak: (String) -> Unit,
    onSpeakRepeated: (String, Int) -> Unit = { text, _ -> onSpeak(text) }
) {
    val appContext = androidx.compose.ui.platform.LocalContext.current
    var inboxInitialized by remember { mutableStateOf(false) }
    val seenMessageIds = remember { mutableSetOf<String>() }

    LaunchedEffect(
        viewModel.clientInboxMessages,
        viewModel.isOperatorMode,
        viewModel.isLocked,
        viewModel.headsetConnected
    ) {
        if (viewModel.isOperatorMode) return@LaunchedEffect
        val messages = viewModel.clientInboxMessages
        if (!inboxInitialized) {
            seenMessageIds.addAll(messages.map { it.id })
            if (messages.isNotEmpty()) {
                inboxInitialized = true
            }
            return@LaunchedEffect
        }
        if (com.mattaatta.service.ClientTtsListenerService.isRunning &&
            com.mattaatta.service.ClientTtsListenerService.isListenerHealthy
        ) {
            // Só delega ao serviço quando ele está ativo e com listener Firestore saudável;
            // caso contrário, a UI assume a leitura como fallback.
            seenMessageIds.addAll(messages.map { it.id })
            return@LaunchedEffect
        }
        val unread = messages.filter {
            it.id !in seenMessageIds && !com.mattaatta.tts.TtsPrefs.isSeen(appContext, it.id)
        }
        val newestUnread = unread.maxByOrNull { it.timestamp }
        if (newestUnread != null && viewModel.shouldReadMessage(newestUnread.route)) {
            seenMessageIds.addAll(unread.map { it.id })
            com.mattaatta.tts.TtsPrefs.markAllSeen(appContext, unread.map { it.id })
            val readableText = if (newestUnread.route == com.mattaatta.model.Route.DIRECT_ENCRYPTED) {
                viewModel.decryptMessageText(newestUnread.text)
            } else {
                newestUnread.text
            }
            val readPriority = if (newestUnread.route == com.mattaatta.model.Route.DIRECT_ENCRYPTED) {
                com.mattaatta.tts.ReadPriority.APP_ENCRYPTED
            } else {
                com.mattaatta.tts.ReadPriority.APP
            }
            com.mattaatta.tts.TtsSpeaker.speak(
                context = appContext,
                text = readableText,
                repetitions = viewModel.clientReadRepetitions,
                messageId = newestUnread.id,
                requireHeadset = true,
                priority = readPriority
            )
        }
    }

    MattaattaTheme(darkTheme = viewModel.darkThemeEnabled) {
        viewModel.pendingAutoSendPrompt?.let { prompt ->
            AlertDialog(
                onDismissRequest = { viewModel.dismissAutoSendPendingPrompt() },
                title = { Text("Enviar Mensagem Pendente?") },
                text = {
                    Text(
                        "${prompt.reasonText} e tem ${prompt.messageIds.size} mensagem(ns) em Pendentes. Deseja enviá-la(s) agora?"
                    )
                },
                confirmButton = {
                    Button(onClick = { viewModel.confirmAutoSendPendingForClient() }) {
                        Text("Enviar Agora")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { viewModel.dismissAutoSendPendingPrompt() }) {
                        Text("Cancelar")
                    }
                }
            )
        }
        if (viewModel.isLocked) {
            LockScreen(
                onAuthenticateClick = onAuthenticateClick,
                errorMessage = viewModel.lockErrorMessage
            )
        } else {
            val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
            val items = if (viewModel.isOperatorMode) {
                listOf(
                    Triple(Screen.CLIENTS, Icons.Default.Person, "Clientes"),
                    Triple(Screen.MESSAGES, Icons.Default.Email, "Mensagens"),
                    Triple(Screen.REPORTS, Icons.AutoMirrored.Filled.List, "Relatórios"),
                    Triple(Screen.SETTINGS, Icons.Default.Settings, "Definições")
                )
            } else {
                listOf(
                    Triple(Screen.CLIENTS, Icons.Default.Person, "Meu Perfil"),
                    Triple(Screen.MESSAGES, Icons.Default.Email, "Mensagens"),
                    Triple(Screen.REPORTS, Icons.AutoMirrored.Filled.List, "Relatório"),
                    Triple(Screen.SETTINGS, Icons.Default.Settings, "Definições")
                )
            }
            val undeliveredCount = if (viewModel.isOperatorMode) viewModel.getUndeliveredMessages().size else 0

            val contentBody: @Composable () -> Unit = {
                when (viewModel.currentScreen) {
                    Screen.CLIENTS -> ClientsScreen(viewModel = viewModel, onScanQrClick = onScanQrClick, onSpeak = onSpeak)
                    Screen.MESSAGES -> MessagesScreen(viewModel = viewModel, onSpeak = onSpeak, onSpeakRepeated = onSpeakRepeated)
                    Screen.REPORTS -> ReportsScreen(viewModel = viewModel)
                    Screen.SETTINGS -> SettingsScreen(viewModel = viewModel, onScanQrClick = onScanQrClick, onSpeakRepeated = onSpeakRepeated)
                    Screen.CLIENT_DETAIL -> ClientDetailScreen(viewModel = viewModel, onSpeak = onSpeak)
                }
            }

            if (isLandscape) {
                Row(modifier = Modifier.fillMaxSize()) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        windowInsets = NavigationRailDefaults.windowInsets
                    ) {
                        Spacer(modifier = Modifier.weight(1f))
                        for ((screen, icon, label) in items) {
                            val selected = viewModel.currentScreen == screen ||
                                (screen == Screen.CLIENTS && viewModel.currentScreen == Screen.CLIENT_DETAIL)
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.navigateTo(screen) },
                                icon = {
                                    BadgedBox(
                                        badge = {
                                            if (screen == Screen.MESSAGES && undeliveredCount > 0) {
                                                Badge(containerColor = MaterialTheme.colorScheme.error) {
                                                    Text("$undeliveredCount", fontSize = 9.sp)
                                                }
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = icon,
                                            contentDescription = label,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                },
                                label = {
                                    Text(
                                        text = label,
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            )
                        }
                        Spacer(modifier = Modifier.weight(1f))
                    }
                    VerticalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                    )
                    Scaffold(
                        modifier = Modifier.weight(1f),
                        containerColor = MaterialTheme.colorScheme.background,
                        contentWindowInsets = ScaffoldDefaults.contentWindowInsets.exclude(
                            WindowInsets.safeDrawing.only(WindowInsetsSides.Start)
                        )
                    ) { padding ->
                        Box(
                            modifier = Modifier
                                .padding(padding)
                                .consumeWindowInsets(padding)
                        ) {
                            contentBody()
                        }
                    }
                }
            } else {
                Scaffold(
                    containerColor = MaterialTheme.colorScheme.background,
                    bottomBar = {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            tonalElevation = 4.dp
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .windowInsetsPadding(WindowInsets.navigationBars)
                                    .height(52.dp)
                                    .padding(horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                for ((screen, icon, label) in items) {
                                    val selected = viewModel.currentScreen == screen ||
                                        (screen == Screen.CLIENTS && viewModel.currentScreen == Screen.CLIENT_DETAIL)
                                    val contentColor = if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                    Column(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null,
                                                onClick = { viewModel.navigateTo(screen) }
                                            ),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(
                                                    if (selected) {
                                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                                                    } else {
                                                        Color.Transparent
                                                    }
                                                )
                                                .padding(horizontal = 14.dp, vertical = 2.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            BadgedBox(
                                                badge = {
                                                    if (screen == Screen.MESSAGES && undeliveredCount > 0) {
                                                        Badge(containerColor = MaterialTheme.colorScheme.error) {
                                                            Text("$undeliveredCount", fontSize = 9.sp)
                                                        }
                                                    }
                                                }
                                            ) {
                                                Icon(
                                                    imageVector = icon,
                                                    contentDescription = label,
                                                    tint = contentColor,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = label,
                                            fontSize = 10.sp,
                                            lineHeight = 11.sp,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                            color = contentColor,
                                            maxLines = 1,
                                            softWrap = false,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                ) { padding ->
                    Box(
                        modifier = Modifier
                            .padding(padding)
                            .consumeWindowInsets(padding)
                    ) {
                        contentBody()
                    }
                }
            }
        }
    }
}
