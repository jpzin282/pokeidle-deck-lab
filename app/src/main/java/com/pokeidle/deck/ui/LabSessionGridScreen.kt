package com.pokeidle.deck.ui

import android.util.Log
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.pokeidle.deck.data.Account
import com.pokeidle.deck.data.AccountConfig
import com.pokeidle.deck.diagnostics.PerformanceDiagnostics
import com.pokeidle.deck.session.RestockExtensionStatus
import com.pokeidle.deck.session.SessionManager
import com.pokeidle.deck.session.SessionState
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView

/**
 * Experimental host: all four account GeckoViews stay attached and visible in a 2x2 grid.
 * This is deliberately a measurable baseline, not a claim that background farming is solved.
 */
@Composable
fun LabSessionGridScreen(
    accounts: List<Account>,
    configs: Map<Long, AccountConfig>,
    states: Map<Long, SessionState>,
    selectedAccountId: Long?,
    sessionManager: SessionManager,
    restockExtensionStatus: RestockExtensionStatus,
    diagnostics: PerformanceDiagnostics,
    onSelect: (Long) -> Unit,
    onSettings: (Long) -> Unit,
    onRename: (Long, String) -> Unit,
    onResetSlot: (Long) -> Unit
) {
    val accountIds = remember(accounts) { accounts.map { it.id } }
    val selectedId = selectedAccountId ?: accountIds.firstOrNull()

    DisposableEffect(accountIds) {
        onDispose { sessionManager.suspendAll() }
    }

    LaunchedEffect(accountIds, selectedId) {
        selectedId?.let { sessionManager.activate(it) }
    }

    Column(Modifier.fillMaxSize().padding(4.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(Modifier.weight(1f)) {
                Text("Deck Lab · quatro sessões", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Experimento de GeckoViews anexadas",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                "Ativas: ${states.values.count { it is SessionState.Active || it is SessionState.Background }}/4",
                style = MaterialTheme.typography.labelMedium
            )
        }

        for (row in 0 until 2) {
            Row(Modifier.weight(1f).fillMaxWidth()) {
                for (column in 0 until 2) {
                    val account = accounts.getOrNull(row * 2 + column)
                    Box(Modifier.weight(1f).fillMaxHeight().padding(3.dp)) {
                        if (account != null) {
                            LabAccountPane(
                                account = account,
                                config = configs[account.id],
                                state = states[account.id],
                                selected = account.id == selectedId,
                                sessionManager = sessionManager,
                                restockExtensionStatus = restockExtensionStatus,
                                diagnostics = diagnostics,
                                onSelect = { onSelect(account.id) },
                                onSettings = { onSettings(account.id) },
                                onRename = { onRename(account.id, it) },
                                onResetSlot = { onResetSlot(account.id) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LabAccountPane(
    account: Account,
    config: AccountConfig?,
    state: SessionState?,
    selected: Boolean,
    sessionManager: SessionManager,
    restockExtensionStatus: RestockExtensionStatus,
    diagnostics: PerformanceDiagnostics,
    onSelect: () -> Unit,
    onSettings: () -> Unit,
    onRename: (String) -> Unit,
    onResetSlot: () -> Unit
) {
    val session = remember(account.id) { sessionManager.getOrCreate(account.id) }
    var menuOpen by remember(account.id) { mutableStateOf(false) }
    var renameOpen by remember(account.id) { mutableStateOf(false) }
    var renameText by remember(account.id) { mutableStateOf(account.label) }

    LaunchedEffect(account.id, config, restockExtensionStatus) {
        config?.let { sessionManager.setConfig(account.id, it) }
        if (restockExtensionStatus == RestockExtensionStatus.READY &&
            sessionManager.claimInitialLoad(account.id)
        ) {
            try {
                session.loadUri("https://pokeidle.io/")
                diagnostics.recordEvent("lab_initial_navigation_requested", account.id)
            } catch (error: Exception) {
                sessionManager.resetInitialLoad(account.id)
                diagnostics.recordEvent(
                    "lab_initial_navigation_failed",
                    account.id,
                    "error=${error.javaClass.simpleName}"
                )
                Log.e("PokeIdleDeckLab", "Falha ao iniciar conta ${account.id}", error)
            }
        }
    }

    Card(
        modifier = Modifier.fillMaxSize(),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) MaterialTheme.colorScheme.surfaceContainerHigh
            else MaterialTheme.colorScheme.surface
        )
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(start = 6.dp, end = 2.dp, top = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = onSelect,
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)
                ) {
                    Text(
                        account.label + if (selected) " · foco" else "",
                        maxLines = 1,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
                IconButton(onClick = onSettings) {
                    Icon(Icons.Default.Settings, contentDescription = "Configurações da conta")
                }
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "Menu da conta")
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Renomear") },
                            onClick = { menuOpen = false; renameText = account.label; renameOpen = true }
                        )
                        DropdownMenuItem(
                            text = { Text("Esvaziar espaço") },
                            onClick = { menuOpen = false; onResetSlot() }
                        )
                    }
                }
            }
            Text(
                text = when (state) {
                    is SessionState.Active -> "Ativa · foco"
                    is SessionState.Background -> "Ativa · segundo plano"
                    is SessionState.Suspended -> "Suspensa"
                    is SessionState.Error -> "Erro: ${state.message}"
                    else -> "Carregando"
                },
                modifier = Modifier.padding(horizontal = 8.dp),
                style = MaterialTheme.typography.labelSmall,
                color = if (state is SessionState.Error) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
            AndroidView(
                modifier = Modifier.fillMaxWidth().weight(1f),
                factory = { context ->
                    GeckoView(context).apply {
                        setSession(session)
                        diagnostics.recordEvent(
                            "lab_geckoview_attached",
                            account.id,
                            "session=${System.identityHashCode(session)}"
                        )
                    }
                },
                onRelease = { view ->
                    view.releaseSession()
                    diagnostics.recordEvent("lab_geckoview_released", account.id)
                }
            )
        }
    }

    if (renameOpen) {
        AlertDialog(
            onDismissRequest = { renameOpen = false },
            title = { Text("Renomear conta") },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    renameOpen = false
                    onRename(renameText.trim().ifBlank { account.label })
                }) { Text("Salvar") }
            },
            dismissButton = {
                TextButton(onClick = { renameOpen = false }) { Text("Cancelar") }
            }
        )
    }
}
