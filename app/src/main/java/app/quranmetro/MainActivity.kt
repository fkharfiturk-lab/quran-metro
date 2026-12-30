package app.quranmetro

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import app.quranmetro.ui.QuranApp
import app.quranmetro.ui.QuranTheme

class MainActivity : ComponentActivity() {

    /** Counts taps on the playback notification; each one asks for the player page. */
    private val playerRequests = mutableIntStateOf(0)
    private val app get() = application as QuranApplication

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Not after a rotation, which comes back with the same intent.
        if (savedInstanceState == null) take(intent)
        setContent {
            val settings by app.store.settings.collectAsState()
            LaunchedEffect(settings.dark) {
                val bars = if (settings.dark) SystemBarStyle.dark(Color.TRANSPARENT)
                else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                enableEdgeToEdge(bars, bars)
            }
            QuranTheme(settings) {
                QuranApp(app, playerRequests.intValue)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        take(intent)
    }

    override fun onStart() {
        super.onStart()
        app.player.connect()
    }

    override fun onStop() {
        app.player.disconnect()
        super.onStop()
    }

    private fun take(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_PLAYER, false) == true) playerRequests.intValue++
    }

    companion object {
        const val EXTRA_PLAYER = "app.quranmetro.PLAYER"
    }
}
