package com.pokeidle.deck

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.os.Bundle
import android.view.FrameMetrics
import android.view.Window
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.pokeidle.deck.diagnostics.PerformanceDiagnostics
import com.pokeidle.deck.ui.theme.PokeIdleDeckTheme
import org.servo.servoview.Servo
import org.servo.servoview.ServoView

private const val GAME_URL = "https://pokeidle.io/app"

class MainActivity : ComponentActivity() {
    private lateinit var diagnostics: PerformanceDiagnostics
    private var servoView: ServoView? = null

    private val frameMetricsListener = Window.OnFrameMetricsAvailableListener { _, metrics, dropped ->
        diagnostics.recordFrame(
            totalNs = metrics.getMetric(FrameMetrics.TOTAL_DURATION),
            inputNs = metrics.getMetric(FrameMetrics.INPUT_HANDLING_DURATION),
            animationNs = metrics.getMetric(FrameMetrics.ANIMATION_DURATION),
            layoutNs = metrics.getMetric(FrameMetrics.LAYOUT_MEASURE_DURATION),
            drawNs = metrics.getMetric(FrameMetrics.DRAW_DURATION),
            syncNs = metrics.getMetric(FrameMetrics.SYNC_DURATION),
            commandNs = metrics.getMetric(FrameMetrics.COMMAND_ISSUE_DURATION),
            swapNs = metrics.getMetric(FrameMetrics.SWAP_BUFFERS_DURATION),
            gpuNs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) metrics.getMetric(FrameMetrics.GPU_DURATION) else -1L,
            deadlineNs = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) metrics.getMetric(FrameMetrics.DEADLINE) else -1L,
            droppedReports = dropped
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        diagnostics = (application as DeckApp).container.diagnostics

        setContent {
            PokeIdleDeckTheme {
                var status by remember { mutableStateOf("Iniciando Servo…") }
                val context = LocalContext.current
                val activity = remember(context) { context.findActivity() }

                Column(Modifier.fillMaxSize()) {
                    Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                        Text("Deck Lab · Servo Engine", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Experimento de um único perfil/conta. Não é ainda a versão de quatro contas.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(status, style = MaterialTheme.typography.labelSmall)
                    }

                    if (activity == null) {
                        Text("Não foi possível obter a Activity Android.", modifier = Modifier.padding(12.dp))
                    } else {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = {
                                val view = ServoView(activity)
                                val client = object : Servo.Client {
                                    override fun onAlert(message: String) {
                                        Toast.makeText(activity, message, Toast.LENGTH_LONG).show()
                                    }

                                    override fun onLoadStarted() {
                                        status = "Carregando PokeIdle…"
                                        diagnostics.recordEvent("servo_lab_load_started")
                                    }

                                    override fun onLoadEnded() {
                                        status = "Página carregada · verificar login e funcionamento"
                                        diagnostics.recordEvent("servo_lab_load_finished")
                                    }

                                    override fun onTitleChanged(title: String) {
                                        status = title.take(100)
                                    }

                                    override fun onUrlChanged(url: String) {
                                        diagnostics.recordEvent("servo_lab_url_changed", detail=url.take(180))
                                    }

                                    override fun onHistoryChanged(canGoBack: Boolean, canGoForward: Boolean) = Unit
                                    override fun onRedrawing(redrawing: Boolean) = Unit

                                    override fun onImeShow() {
                                        view.requestFocus()
                                        getSystemService(InputMethodManager::class.java)
                                            ?.showSoftInput(view, InputMethodManager.SHOW_IMPLICIT)
                                    }

                                    override fun onImeHide() {
                                        getSystemService(InputMethodManager::class.java)
                                            ?.hideSoftInputFromWindow(view.windowToken, 0)
                                    }

                                    override fun onMediaSessionMetadata(title: String, artist: String, album: String) = Unit
                                    override fun onMediaSessionPlaybackStateChange(state: Int) = Unit
                                    override fun onMediaSessionSetPositionState(duration: Float, position: Float, playbackRate: Float) = Unit
                                }
                                view.setClient(client)
                                // Servo parses this as a JSON array of command-line arguments.
                                // Experimental mode enables APIs such as IndexedDB that are not yet stable in Servo.
                                view.setServoArgs("[]", null, true)
                                view.loadUri(GAME_URL)
                                servoView = view
                                diagnostics.recordEvent("servo_lab_view_created", detail="url=$GAME_URL")
                                view
                            },
                            onRelease = { view ->
                                view.onPause()
                                if (servoView === view) servoView = null
                            }
                        )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        servoView?.onResume()
    }

    override fun onPause() {
        servoView?.onPause()
        super.onPause()
    }

    override fun onStart() {
        super.onStart()
        window.addOnFrameMetricsAvailableListener(frameMetricsListener, null)
    }

    override fun onStop() {
        window.removeOnFrameMetricsAvailableListener(frameMetricsListener)
        super.onStop()
    }

    override fun onDestroy() {
        servoView?.onPause()
        servoView = null
        super.onDestroy()
    }
}

private fun Context.findActivity(): Activity? {
    var current: Context = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return current as? Activity
}
