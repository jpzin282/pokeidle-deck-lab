package com.pokeidle.deck.ui

import androidx.compose.runtime.Composable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import com.pokeidle.deck.diagnostics.PerformanceDiagnostics

@Composable
fun DeckRoot(
    vm: DeckViewModel,
    diagnostics: PerformanceDiagnostics
) {
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    WebViewLabScreen(accounts = accounts, diagnostics = diagnostics)
}
