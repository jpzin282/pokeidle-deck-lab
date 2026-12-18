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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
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
    val tokens = remember { mutableStateMapOf<Long, String>() }
    val devices = remember { mutableStateMapOf<Long, String>() }
    val messages = remember { mutableStateMapOf<Long, String>() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(runtime) {
        val saved = withContext(Dispatchers.IO) {
            (1L..4L).associateWith { runtime.credentialStore.load(it) }
        }
        saved.forEach { (accountId, credentials) ->
            credentials?.let {
                nicks[accountId] = it.nick
                tokens[accountId] = it.token
                devices[accountId] = it.dispositivo.orEmpty()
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
                                    val credentials = HeadlessCredentials(
                                        nick, token, devices[accountId]?.trim()?.takeIf { it.isNotBlank() }
                                    )
                                    scope.launch {
                                        messages[accountId] = runCatching {
                                            withContext(Dispatchers.IO) {
                                                runtime.saveCredentials(accountId, credentials)
                                            }
                                            "Credenciais salvas com criptografia."
                                        }.getOrElse { "Falha ao salvar credenciais: ${it.javaClass.simpleName}" }
                                    }
                                } else {
                                    messages[accountId] = "Informe nick e token."
                                }
                            }
                        ) { Text("Salvar") }
                        Button(
                            onClick = {
                                val nick = nicks[accountId].orEmpty().trim()
                                val token = tokens[accountId].orEmpty().trim()
                                scope.launch {
                                    val started = withContext(Dispatchers.IO) {
                                        if (nick.isNotEmpty() && token.isNotEmpty()) {
                                            runtime.saveCredentials(
                                                accountId,
                                                HeadlessCredentials(
                                                    nick, token,
                                                    devices[accountId]?.trim()?.takeIf { it.isNotBlank() }
                                                )
                                            )
                                        }
                                        runtime.start(accountId)
                                    }
                                    messages[accountId] = if (started) "Conexão iniciada." else "Não foi possível iniciar. Verifique as credenciais ou se já está conectado."
                                }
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
