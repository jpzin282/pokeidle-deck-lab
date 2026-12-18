package com.pokeidle.deck

import android.app.Application
import com.pokeidle.deck.headless.HeadlessRuntime

class HeadlessDeckApp : Application() {
    val headlessRuntime: HeadlessRuntime by lazy { HeadlessRuntime(this) }
}
