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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.pokeidle.deck.headless.HeadlessConnectionStatus
import com.pokeidle.deck.headless.HeadlessCredentials
import com.pokeidle.deck.headless.HeadlessRuntime

@Composable
fun HeadlessDashboardScreen(runtime: HeadlessRuntime) {
    val states by runtime.states.collectAsState()
    val nicks = remember { mutableStateMapOf<Long, String>() }
    val tokens = remember { mutableStateMapOf<Long, String>() }
    val devices = remember { mutableStateMapOf<Long, String>() }
    val messages = remember { mutableStateMapOf<Long, String>() }

    LaunchedEffect(runtime) {
        (1L..4L).forEach { accountId ->
            runtime.credentialStore.load(accountId)?.let { credentials ->
                nicks[accountId] = credentials.nick
                tokens[accountId] = credentials.token
                devices[accountId] = credentials.dispositivo.orEmpty()
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("PokeIdle Deck — Headless Lab", style = MaterialTheme.typography.headlineSmall)
        Text(
            "Motor nativo experimental. As credenciais são armazenadas criptografadas no Android. " +
                "Insira os dados de sessão de cada conta; nunca compartilhe seu token.",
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
                        "Estado: ${snapshot?.status?.name ?: HeadlessConnectionStatus.STOPPED.name}" +
                            (snapshot?.reconnectAttempt?.takeIf { it > 0 }?.let { " · tentativa $it" } ?: ""),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    snapshot?.lastError?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                    OutlinedTextField(
                        value = nicks[accountId].orEmpty(),
                        onValueChange = { nicks[accountId] = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Nick do PokeIdle") },
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = tokens[accountId].orEmpty(),
                        onValueChange = { tokens[accountId] = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Token de sessão") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = devices[accountId].orEmpty(),
                        onValueChange = { devices[accountId] = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Dispositivo (opcional)") },
                        singleLine = true
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                val nick = nicks[accountId].orEmpty().trim()
                                val token = tokens[accountId].orEmpty().trim()
                                if (nick.isNotEmpty() && token.isNotEmpty()) {
                                    runtime.saveCredentials(
                                        accountId,
                                        HeadlessCredentials(nick, token, devices[accountId]?.trim()?.takeIf { it.isNotBlank() })
                                    )
                                    messages[accountId] = "Credenciais salvas com criptografia."
                                } else {
                                    messages[accountId] = "Informe nick e token."
                                }
                            }
                        ) { Text("Salvar") }
                        Button(
                            onClick = {
                                val nick = nicks[accountId].orEmpty().trim()
                                val token = tokens[accountId].orEmpty().trim()
                                if (nick.isNotEmpty() && token.isNotEmpty()) {
                                    runtime.saveCredentials(
                                        accountId,
                                        HeadlessCredentials(nick, token, devices[accountId]?.trim()?.ifBlank { null })
                                    )
                                }
                                val started = runtime.start(accountId)
                                messages[accountId] = if (started) "Conexão iniciada." else "Não foi possível iniciar. Verifique as credenciais ou se já está conectado."
                            }
                        ) { Text("Iniciar") }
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
}
