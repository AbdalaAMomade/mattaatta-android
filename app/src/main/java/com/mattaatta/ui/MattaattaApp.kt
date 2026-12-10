package com.mattaatta.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
    onPickMediaClick: () -> Unit,
    onScanQrClick: () -> Unit,
    onSpeak: (String) -> Unit
) {
    MattaattaTheme {
        if (viewModel.isLocked) {
            LockScreen(onAuthenticateClick = onAuthenticateClick)
        } else {
            Scaffold(
                bottomBar = {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        color = NavigationBarDefaults.containerColor,
                        tonalElevation = NavigationBarDefaults.Elevation
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 2.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val items = if (viewModel.isOperatorMode) {
                                listOf(
                                    Triple(Screen.CLIENTS, Icons.Default.Person, "Clientes"),
                                    Triple(Screen.MESSAGES, Icons.Default.Email, "Mensagens"),
                                    Triple(Screen.GALLERY, Icons.Default.Add, "Galeria"),
                                    Triple(Screen.REPORTS, Icons.Default.List, "Relatório"),
                                    Triple(Screen.SETTINGS, Icons.Default.Settings, "Configurações")
                                )
                            } else {
                                listOf(
                                    Triple(Screen.CLIENTS, Icons.Default.Person, "Cliente"),
                                    Triple(Screen.MESSAGES, Icons.Default.Email, "Mensagens"),
                                    Triple(Screen.GALLERY, Icons.Default.Add, "Galeria"),
                                    Triple(Screen.SETTINGS, Icons.Default.Settings, "Configurações")
                                )
                            }

                            for ((screen, icon, label) in items) {
                                val selected = viewModel.currentScreen == screen
                                val color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .clickable { viewModel.navigateTo(screen) }
                                        .padding(vertical = 2.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center
                                ) {
                                    CompositionLocalProvider(LocalContentColor provides color) {
                                        Box {
                                            Icon(
                                                imageVector = icon,
                                                contentDescription = label,
                                                modifier = Modifier.size(16.dp),
                                                tint = color
                                            )
                                            if (screen == Screen.REPORTS && viewModel.getUndeliveredEncryptedMessages().isNotEmpty()) {
                                                Badge(
                                                    modifier = Modifier
                                                        .align(Alignment.TopEnd)
                                                        .size(6.dp),
                                                    containerColor = MaterialTheme.colorScheme.error
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(1.dp))
                                        Text(
                                            text = label,
                                            fontSize = 8.sp,
                                            maxLines = 1,
                                            softWrap = false,
                                            color = color
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            ) { padding ->
                Box(modifier = Modifier.padding(padding)) {
                    when (viewModel.currentScreen) {
                        Screen.CLIENTS -> ClientsScreen(viewModel = viewModel, onScanQrClick = onScanQrClick, onSpeak = onSpeak)
                        Screen.MESSAGES -> MessagesScreen(viewModel = viewModel)
                        Screen.GALLERY -> GalleryScreen(viewModel = viewModel, onPickMediaClick = onPickMediaClick)
                        Screen.REPORTS -> ReportsScreen(viewModel = viewModel)
                        Screen.SETTINGS -> SettingsScreen(viewModel = viewModel, onScanQrClick = onScanQrClick)
                        Screen.CLIENT_DETAIL -> ClientDetailScreen(viewModel = viewModel, onSpeak = onSpeak)
                    }
                }
            }
        }
    }
}
