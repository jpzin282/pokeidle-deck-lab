package com.pokeidle.deck

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.lightColorScheme
import com.pokeidle.deck.ui.HeadlessDashboardScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as HeadlessDeckApp
        setContent {
            MaterialTheme(colorScheme = lightColorScheme()) {
                Surface {
                    HeadlessDashboardScreen(app.headlessRuntime)
                }
            }
        }
    }
}
