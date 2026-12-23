package io.github.amandhakar.sonique.ui

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.amandhakar.sonique.SoniqueApplication
import io.github.amandhakar.sonique.ui.theme.SoniqueTheme

class MainActivity : ComponentActivity() {
    /** Set when the media notification or the widget asks for the Now Playing screen. */
    private var openPlayer by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) openPlayer = intent.getBooleanExtra(EXTRA_OPEN_PLAYER, false)
        val prefs = (application as SoniqueApplication).graph.prefs
        setContent {
            val wallpaper by prefs.wallpaperColors.collectAsState()
            SoniqueTheme(dynamicColor = wallpaper) {
                SoniqueApp(openPlayerRequested = openPlayer, onPlayerOpened = { openPlayer = false })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_PLAYER, false)) openPlayer = true
    }

    companion object {
        const val EXTRA_OPEN_PLAYER = "openPlayer"
    }
}
