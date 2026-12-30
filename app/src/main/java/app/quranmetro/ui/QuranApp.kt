package app.quranmetro.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.sp
import app.quranmetro.QuranApplication
import app.quranmetro.data.Track
import com.metrocompose.MetroBackStack
import com.metrocompose.MetroBottomBar
import com.metrocompose.MetroNavHost
import com.metrocompose.MetroRisingPage
import com.metrocompose.MetroSemilight
import com.metrocompose.MetroTheme
import com.metrocompose.MetroTopBanner
import com.metrocompose.rememberMetroBackStack
import com.metrocompose.rememberMetroRisingPage
import kotlinx.coroutines.CoroutineScope

sealed interface Dest {
    data object Start : Dest
    data object Reciters : Dest
    data class ReciterPage(val id: Int) : Dest
    data object Surahs : Dest
    data class SurahPage(val number: Int) : Dest
    data class Collection(val page: Int) : Dest
    data object Downloads : Dest
    data object Settings : Dest
}

/** A destination as text, so the back stack survives the process and not only a rotation. */
fun encodeDest(dest: Dest): String = when (dest) {
    Dest.Start -> "start"
    Dest.Reciters -> "reciters"
    is Dest.ReciterPage -> "reciter|${dest.id}"
    Dest.Surahs -> "surahs"
    is Dest.SurahPage -> "surah|${dest.number}"
    is Dest.Collection -> "collection|${dest.page}"
    Dest.Downloads -> "downloads"
    Dest.Settings -> "settings"
}

fun decodeDest(text: String): Dest {
    val number = text.substringAfter('|', "").toIntOrNull()
    return when (text.substringBefore('|')) {
        "reciters" -> Dest.Reciters
        "reciter" -> if (number != null) Dest.ReciterPage(number) else Dest.Reciters
        "surahs" -> Dest.Surahs
        "surah" -> if (number in 1..114) Dest.SurahPage(number!!) else Dest.Surahs
        "collection" -> Dest.Collection(number ?: 0)
        "downloads" -> Dest.Downloads
        "settings" -> Dest.Settings
        else -> Dest.Start
    }
}

/** What every screen needs: the app's objects, the way around, and a line to speak through. */
class Ui(
    val app: QuranApplication,
    val nav: MetroBackStack<Dest>,
    val scope: CoroutineScope,
    val say: (String) -> Unit,
    val openPlayer: () -> Unit
) {
    fun play(tracks: List<Track>, track: Track, fromStart: Boolean = false) {
        val index = tracks.indexOfFirst { it.key == track.key }
        if (index >= 0) app.player.play(tracks, index, fromStart)
    }
}

@Composable
fun QuranApp(app: QuranApplication, playerRequests: Int) {
    val nav = rememberMetroBackStack(Dest.Start, ::encodeDest, ::decodeDest)
    val scope = rememberCoroutineScope()
    var playerOpen by rememberSaveable { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    // Kept after the banner is told to leave, so it does not empty itself on the way up.
    var lastMessage by remember { mutableStateOf("") }

    val ui = remember(nav) {
        Ui(
            app = app,
            nav = nav,
            scope = scope,
            say = { message = it; lastMessage = it },
            openPlayer = { playerOpen = true }
        )
    }
    val player by app.player.state.collectAsState()

    LaunchedEffect(Unit) { app.catalogue.loadReciters() }
    LaunchedEffect(playerRequests) { if (playerRequests > 0) playerOpen = true }
    LaunchedEffect(player.error) { player.error?.let(ui.say) }

    BoxWithConstraints(Modifier.fillMaxSize().background(MetroTheme.colors.bg)) {
        // The page and the strip are one movement: a finger holds it anywhere in between.
        val rising = rememberMetroRisingPage(
            open = playerOpen,
            fromHeight = MiniPlayerHeight,
            windowHeight = maxHeight
        ) { playerOpen = it }

        Column(Modifier.fillMaxSize()) {
            Pages(ui, stripShown = player.track != null, modifier = Modifier.weight(1f))
            MetroBottomBar(visible = player.track != null) {
                player.track?.let { MiniPlayer(ui, player, it, rising) }
            }
        }

        MetroRisingPage(rising) {
            player.track?.let { NowPlaying(ui, player, it, rising) }
        }
        BackHandler(enabled = playerOpen) { playerOpen = false }

        MetroTopBanner(visible = message != null, onHide = { message = null }, resetKey = message) {
            Latin(lastMessage, 16.sp, font = MetroSemilight, maxLines = 3)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Pages(ui: Ui, stripShown: Boolean, modifier: Modifier) {
    // The strip draws over the navigation bar, so while it is there the pages above it must not
    // leave room for that bar a second time.
    val insets = if (stripShown) Modifier.consumeWindowInsets(WindowInsets.navigationBars) else Modifier
    Box(modifier.then(insets)) {
        MetroNavHost(backStack = ui.nav, modifier = Modifier.fillMaxSize()) { dest ->
            when (dest) {
                Dest.Start -> StartScreen(ui)
                Dest.Reciters -> RecitersScreen(ui)
                is Dest.ReciterPage -> ReciterScreen(ui, dest.id)
                Dest.Surahs -> SurahsScreen(ui)
                is Dest.SurahPage -> SurahScreen(ui, dest.number)
                is Dest.Collection -> CollectionScreen(ui, dest.page)
                Dest.Downloads -> DownloadsScreen(ui)
                Dest.Settings -> SettingsScreen(ui)
            }
        }
    }
}
