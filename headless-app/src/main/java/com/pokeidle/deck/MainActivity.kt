package com.pokeidle.deck

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowCompat
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.lightColorScheme
import com.pokeidle.deck.ui.HeadlessDashboardScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Keep content below the system status/navigation bars.
        WindowCompat.setDecorFitsSystemWindows(window, true)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = true
            isAppearanceLightNavigationBars = true
        }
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
