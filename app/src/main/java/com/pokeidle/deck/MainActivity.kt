package com.pokeidle.deck

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.pokeidle.deck.ui.HeadlessDashboardScreen
import com.pokeidle.deck.ui.theme.PokeIdleDeckTheme

/**
 * Headless-only Lab entry point. The experiment does not initialize a game browser:
 * the UI is a small control surface for the native WebSocket runtime.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as DeckApp
        setContent {
            PokeIdleDeckTheme {
                HeadlessDashboardScreen(app.container.headlessRuntime)
            }
        }
    }
}
