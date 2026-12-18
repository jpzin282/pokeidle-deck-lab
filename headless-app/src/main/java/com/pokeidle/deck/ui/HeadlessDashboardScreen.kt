package com.pokeidle.deck.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pokeidle.deck.headless.HeadlessConnectionStatus
import com.pokeidle.deck.headless.HeadlessCredentials
import com.pokeidle.deck.headless.HeadlessRuntime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun HeadlessDashboardScreen(runtime: HeadlessRuntime) {
    val states by runtime.states.collectAsState()
    val nicks = remember { mutableStateMapOf<Long, String>() }
    val messages = remember { mutableStateMapOf<Long, String>() }
    var loginAccount by remember { mutableStateOf<Long?>(null) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(runtime) {
        val saved = withContext(Dispatchers.IO) {
            (1L..4L).associateWith { runtime.credentialStore.load(it) }
        }
        saved.forEach { (accountId, credentials) ->
            credentials?.let { nicks[accountId] = it.nick }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("PokeIdle Deck — Headless Lab", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Entre pelo site oficial. Depois de confirmar o login, o app importa a sessão e a guarda criptografada neste aparelho. Não compartilhe códigos ou tokens.",
            style = MaterialTheme.typography.bodyMedium
        )

        (1L..4L).forEach { accountId ->
            val snapshot = states[accountId]
            Card(Modifier.fillMaxWidth()) {
                Column(
                    Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("Conta $accountId", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Conta: ${nicks[accountId] ?: "não vinculada"}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        "Estado: ${snapshot?.status?.name ?: HeadlessConnectionStatus.STOPPED.name}" +
                            (snapshot?.reconnectAttempt?.takeIf { it > 0 }?.let { " · tentativa $it" } ?: ""),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    snapshot?.lastError?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { loginAccount = accountId }) {
                            Text(if (nicks[accountId] == null) "Entrar pelo PokeIdle" else "Trocar conta")
                        }
                        Button(onClick = {
                            scope.launch {
                                val started = withContext(Dispatchers.IO) { runtime.start(accountId) }
                                messages[accountId] = if (started) {
                                    "Conexão iniciada. Aguarde a confirmação do servidor."
                                } else {
                                    "Não foi possível iniciar. Faça login primeiro ou verifique se a conta já está ativa."
                                }
                            }
                        }) { Text("Iniciar") }
                        OutlinedButton(onClick = {
                            runtime.stop(accountId)
                            messages[accountId] = "Conta parada."
                        }) { Text("Parar") }
                    }
                    messages[accountId]?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }

    loginAccount?.let { accountId ->
        PokeIdleLoginDialog(
            accountId = accountId,
            onDismiss = { loginAccount = null },
            onImported = { credentials ->
                scope.launch {
                    val result = runCatching {
                        withContext(Dispatchers.IO) {
                            runtime.saveCredentials(accountId, credentials)
                        }
                    }
                    if (result.isSuccess) {
                        nicks[accountId] = credentials.nick
                        messages[accountId] = "Sessão de ${credentials.nick} importada e protegida neste aparelho."
                        loginAccount = null
                    } else {
                        messages[accountId] = "Não foi possível proteger a sessão. Tente novamente."
                    }
                }
            }
        )
    }
}
