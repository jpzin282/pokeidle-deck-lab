package com.pokeidle.deck.ui

import android.annotation.SuppressLint
import android.graphics.Color
import android.os.Build
import android.util.Log
import android.view.View
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.weight
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.pokeidle.deck.BuildConfig
import com.pokeidle.deck.data.Account
import com.pokeidle.deck.diagnostics.PerformanceDiagnostics

private const val TAG = "DeckLabWebView"
private const val GAME_URL = "https://pokeidle.io/"

/**
 * Android System WebView experiment using one persistent Chromium Profile per account.
 *
 * Chromium's current WebView architecture gives each Profile its own renderer process.
 * This is intentionally tested rather than assumed to be more memory efficient than GeckoView.
 */
@Composable
fun WebViewLabScreen(
    accounts: List<Account>,
    diagnostics: PerformanceDiagnostics
) {
    val multiProfileSupported = remember {
        WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)
    }
    val webViewPackage = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WebView.getCurrentWebViewPackage()?.let { "${it.packageName} ${it.versionName}" }
                ?: "WebView do sistema não identificado"
        } else {
            "WebView do sistema"
        }
    }

    LaunchedEffect(multiProfileSupported, webViewPackage) {
        diagnostics.recordEvent(
            "webview_lab_engine_detected",
            detail = "multiProfile=$multiProfileSupported; provider=$webViewPackage"
        )
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp)) {
            Text("Deck Lab · Chromium WebView", style = MaterialTheme.typography.titleMedium)
            Text(
                text = webViewPackage,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = if (multiProfileSupported) {
                    "4 perfis isolados · 1 por conta · renderers independentes"
                } else {
                    "Este WebView não oferece MULTI_PROFILE. Nenhuma conta será aberta para evitar misturar logins."
                },
                style = MaterialTheme.typography.labelSmall,
                color = if (multiProfileSupported) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.error
            )
        }

        if (!multiProfileSupported) {
            Card(Modifier.fillMaxWidth()) {
                Text(
                    "Atualize o Android System WebView pela Play Store e abra novamente o Lab. " +
                        "O teste exige suporte real a perfis separados; não usaremos um perfil compartilhado.",
                    modifier = Modifier.padding(16.dp),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        } else {
            for (row in 0 until 2) {
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    for (column in 0 until 2) {
                        val account = accounts.getOrNull(row * 2 + column)
                        Box(Modifier.weight(1f).fillMaxHeight().padding(2.dp)) {
                            if (account != null) {
                                key(account.id) {
                                    WebViewAccountTile(
                                        account = account,
                                        diagnostics = diagnostics
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun WebViewAccountTile(
    account: Account,
    diagnostics: PerformanceDiagnostics
) {
    val slot = account.slotIndex.takeIf { it >= 0 } ?: account.id.toInt()
    val profileName = remember(slot) { "pokeidle_lab_account_$slot" }
    var status by remember(account.id) { mutableStateOf("Criando perfil") }
    var progress by remember(account.id) { mutableStateOf(0) }

    Card(
        modifier = Modifier.fillMaxSize(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(account.label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                Text(
                    text = if (status == "Carregado") "OK" else "$progress%",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                status,
                modifier = Modifier.padding(horizontal = 6.dp),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            AndroidView(
                modifier = Modifier.fillMaxWidth().weight(1f),
                factory = { context ->
                    WebView(context).apply {
                        // Must be the first WebView operation after construction.
                        WebViewCompat.setProfile(this, profileName)

                        setBackgroundColor(Color.WHITE)
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.databaseEnabled = true
                        settings.javaScriptCanOpenWindowsAutomatically = true
                        settings.setSupportMultipleWindows(false)
                        settings.loadsImagesAutomatically = true
                        settings.blockNetworkImage = false
                        settings.cacheMode = android.webkit.WebSettings.LOAD_DEFAULT
                        settings.setSupportZoom(false)
                        settings.builtInZoomControls = false
                        settings.displayZoomControls = false
                        settings.mediaPlaybackRequiresUserGesture = true
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            settings.safeBrowsingEnabled = true
                        }

                        webViewClient = object : WebViewClient() {
                            override fun onPageStarted(
                                view: WebView?,
                                url: String?,
                                favicon: android.graphics.Bitmap?
                            ) {
                                status = "Carregando"
                                diagnostics.recordEvent(
                                    "webview_lab_page_started",
                                    account.id,
                                    "profile=$profileName"
                                )
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                status = "Carregado"
                                progress = 100
                                runCatching {
                                    WebViewCompat.getProfile(this@WebView).cookieManager.flush()
                                }
                                diagnostics.recordEvent(
                                    "webview_lab_page_finished",
                                    account.id,
                                    "profile=$profileName"
                                )
                            }

                            override fun onReceivedError(
                                view: WebView?,
                                request: WebResourceRequest?,
                                error: WebResourceError?
                            ) {
                                if (request?.isForMainFrame == true) {
                                    status = "Erro de rede"
                                    diagnostics.recordEvent(
                                        "webview_lab_main_frame_error",
                                        account.id,
                                        "code=${error?.errorCode}"
                                    )
                                }
                            }

                            override fun onRenderProcessGone(
                                view: WebView?,
                                detail: RenderProcessGoneDetail?
                            ): Boolean {
                                status = "Renderer encerrado"
                                diagnostics.recordEvent(
                                    "webview_lab_renderer_gone",
                                    account.id,
                                    "crash=${detail?.didCrash()}"
                                )
                                Log.e(TAG, "Renderer encerrado para slot $slot; crash=${detail?.didCrash()}")
                                return true
                            }
                        }

                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                progress = newProgress
                                if (newProgress < 100 && status != "Erro de rede") {
                                    status = "Carregando"
                                }
                            }
                        }

                        if (BuildConfig.DEBUG) {
                            WebView.setWebContentsDebuggingEnabled(true)
                        }

                        diagnostics.recordEvent(
                            "webview_lab_created",
                            account.id,
                            "profile=$profileName; webView=${System.identityHashCode(this)}"
                        )
                        loadUrl(GAME_URL)
                    }
                },
                onRelease = { webView ->
                    runCatching {
                        WebViewCompat.getProfile(webView).cookieManager.flush()
                    }
                    webView.stopLoading()
                    webView.webChromeClient = null
                    webView.webViewClient = WebViewClient()
                    webView.removeAllViews()
                    webView.destroy()
                    diagnostics.recordEvent(
                        "webview_lab_destroyed",
                        account.id,
                        "profile=$profileName"
                    )
                }
            )
        }
    }
}
