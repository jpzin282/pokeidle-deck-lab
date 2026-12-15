package com.pokeidle.deck.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pokeidle.deck.diagnostics.PerformanceDiagnostics
import com.pokeidle.deck.session.SessionManager

@Composable
fun DeckRoot(
    vm: DeckViewModel,
    sessionManager: SessionManager,
    diagnostics: PerformanceDiagnostics
) {
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val states by vm.sessionStates.collectAsStateWithLifecycle()
    val accountConfigs by vm.accountConfigs.collectAsStateWithLifecycle()
    val focused by vm.focused.collectAsStateWithLifecycle()
    val settingsFor by vm.settingsFor.collectAsStateWithLifecycle()
    val settingsConfig by vm.settingsConfig.collectAsStateWithLifecycle()
    val memorySaverEnabled by vm.memorySaverEnabled.collectAsStateWithLifecycle()
    val autoBackgroundUltraEnabled by vm.autoBackgroundUltraEnabled.collectAsStateWithLifecycle()
    val restockExtensionStatus by vm.restockExtensionStatus.collectAsStateWithLifecycle()
    val settingsAccount = settingsFor?.let { id -> accounts.find { it.id == id } }

    when {
        settingsAccount != null && settingsConfig != null -> SettingsScreen(
            settingsAccount,
            settingsConfig!!,
            memorySaverEnabled,
            autoBackgroundUltraEnabled,
            restockExtensionStatus,
            diagnostics,
            { vm.setMemorySaverEnabled(it) },
            { vm.setAutoBackgroundUltraEnabled(it) },
            { vm.saveConfig(it) },
            { vm.closeSettings() },
            { vm.clearAccountData(settingsAccount.id) }
        )
        else -> LabSessionGridScreen(
            accounts = accounts,
            configs = accountConfigs,
            states = states,
            selectedAccountId = focused,
            sessionManager = sessionManager,
            restockExtensionStatus = restockExtensionStatus,
            diagnostics = diagnostics,
            onSelect = { vm.focus(it) },
            onSettings = { vm.openSettings(it) },
            onRename = { id, name -> vm.rename(id, name) },
            onResetSlot = { vm.deleteAccount(it) }
        )
    }
}
