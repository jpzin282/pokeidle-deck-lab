package com.pokeidle.deck.ui

import android.net.Uri
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.weight
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.pokeidle.deck.headless.HeadlessCredentials
import org.json.JSONObject
import org.json.JSONTokener
import java.util.Base64

@Composable
fun PokeIdleLoginDialog(
    accountId: Long,
    onDismiss: () -> Unit,
    onImported: (HeadlessCredentials) -> Unit
) {
    var browser by remember { mutableStateOf<WebView?>(null) }
    var message by remember { mutableStateOf("Faça login no PokeIdle nesta janela e depois toque em Verificar login.") }
    var canInspect by remember { mutableStateOf(false) }

    DisposableEffect(browser) {
        onDispose {
            browser?.let {
                it.stopLoading()
                it.loadUrl("about:blank")
                it.removeAllViews()
                it.destroy()
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(0.96f),
            shape = MaterialTheme.shapes.large,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier.fillMaxSize().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Login — Conta $accountId", style = MaterialTheme.typography.titleLarge)
                Text(
                    "A página é carregada diretamente de pokeidle.io. O app só lê os dados de sessão do próprio site quando você solicitar a verificação.",
                    style = MaterialTheme.typography.bodySmall
                )
                AndroidView(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    factory = { context ->
                        WebView(context).apply {
                            browser = this
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.javaScriptCanOpenWindowsAutomatically = true
                            webChromeClient = WebChromeClient()
                            webViewClient = object : WebViewClient() {
                                override fun onPageFinished(view: WebView, url: String) {
                                    val uri = Uri.parse(url)
                                    val host = uri.host.orEmpty()
                                    canInspect = uri.scheme == "https" &&
                                        (host == "pokeidle.io" || host.endsWith(".pokeidle.io"))
                                    message = if (canInspect) {
                                        "Página do PokeIdle carregada. Conclua o login e verifique."
                                    } else {
                                        "Conclua a autenticação e volte para a página do PokeIdle."
                                    }
                                }
                            }
                            loadUrl("https://pokeidle.io/app")
                        }
                    },
                    update = { }
                )
                Text(message, style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onDismiss) { Text("Cancelar") }
                    Button(
                        enabled = canInspect,
                        onClick = {
                            val webView = browser ?: return@Button
                            val script = """
                                (() => {
                                  try {
                                    const s = JSON.parse(localStorage.getItem('sessao') || 'null');
                                    if (!s || typeof s.nick !== 'string' || typeof s.token !== 'string') return '';
                                    return JSON.stringify({
                                      nick: s.nick,
                                      token: s.token,
                                      dispositivo: localStorage.getItem('id-dispositivo') || null
                                    });
                                  } catch (_) { return ''; }
                                })()
                            """.trimIndent()
                            webView.evaluateJavascript(script) { raw ->
                                val encoded = runCatching {
                                    JSONTokener(raw).nextValue() as? String
                                }.getOrNull()
                                val result = runCatching {
                                    val obj = JSONObject(encoded ?: error("Sessão não encontrada"))
                                    val nick = obj.getString("nick").trim()
                                    val token = obj.getString("token").trim()
                                    require(nick.isNotEmpty())
                                    require(isUnexpiredJwt(token)) {
                                        "A sessão está inválida ou expirada. Faça login novamente."
                                    }
                                    val device = obj.optString("dispositivo").takeIf {
                                        it.isNotBlank() && it != "null"
                                    }
                                    HeadlessCredentials(nick, token, device)
                                }
                                result.onSuccess(onImported).onFailure {
                                    message = it.message?.take(180)
                                        ?: "Não foi possível ler a sessão. Confirme se o login terminou."
                                }
                            }
                        }
                    ) { Text("Verificar login") }
                }
            }
        }
    }
}

private fun isUnexpiredJwt(token: String): Boolean {
    val parts = token.split('.')
    if (parts.size !in 2..3) return false
    val payloadPart = if (parts.size == 2) parts[0] else parts[1]
    val payload = runCatching {
        val bytes = Base64.getUrlDecoder().decode(
            payloadPart.padEnd(((payloadPart.length + 3) / 4) * 4, '=')
        )
        JSONObject(String(bytes, Charsets.UTF_8))
    }.getOrNull() ?: return false
    val expiry = payload.optLong("exp", 0L)
    return expiry > System.currentTimeMillis() / 1000L
}
