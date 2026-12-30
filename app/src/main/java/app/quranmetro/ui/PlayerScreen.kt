package app.quranmetro.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import app.quranmetro.data.Track
import app.quranmetro.data.asClock
import app.quranmetro.playback.PlayerState
import com.metrocompose.MetroIcon
import com.metrocompose.MetroLight
import com.metrocompose.MetroProgressBar
import com.metrocompose.MetroProgressDots
import com.metrocompose.MetroRisingPageState
import com.metrocompose.MetroSemilight
import com.metrocompose.MetroSlideInMillis
import com.metrocompose.MetroSlider
import com.metrocompose.MetroSwap
import com.metrocompose.MetroTheme
import com.metrocompose.TransportButton
import com.metrocompose.metroRiseDrag
import com.metrocompose.metroSlideIn
import com.metrocompose.rememberMetroSwipe

/** Content height of the strip; MangoTile adds the navigation bar to it itself. */
val MiniPlayerHeight = 66.dp

@Composable
fun MiniPlayer(ui: Ui, player: PlayerState, track: Track, rising: MetroRisingPageState) {
    val colors = MetroTheme.colors
    val position by ui.app.player.position.collectAsState()

    Column(
        Modifier
            .fillMaxWidth()
            .height(MiniPlayerHeight)
            .metroRiseDrag(rising)
            .clickable(onClick = ui.openPlayer)
    ) {
        val fraction =
            if (position.durationMs > 0) position.positionMs.toFloat() / position.durationMs else 0f
        MetroProgressBar(
            fraction.coerceIn(0f, 1f), color = colors.accent,
            trackColor = colors.dim.copy(alpha = 0.4f), height = 2.dp
        )
        Row(
            Modifier.weight(1f).padding(start = 12.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SurahArtwork(track.surahNumber, arabic = null, size = 46.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                MetroSwap(track.surah) { Latin(it.name, 18.sp) }
                Latin(
                    if (player.buffering) "buffering" else track.reciterName,
                    13.sp, color = colors.subtle
                )
            }
            MetroSwap(track.surah, Modifier.padding(horizontal = 8.dp)) { Arabic(it.arabic, 17.sp) }
            PlayButton(ui, player, touch = 46, icon = 18, ring = null)
            TransportButton(
                icon = MetroIcon.Next, contentDescription = "next surah",
                touchSize = 46.dp, iconSize = 18.dp, enabled = player.next != null,
                onClick = ui.app.player::next
            )
        }
    }
}

@Composable
private fun PlayButton(ui: Ui, player: PlayerState, touch: Int, icon: Int, ring: Int?) {
    TransportButton(
        icon = if (player.wantsToPlay) MetroIcon.Pause else MetroIcon.Play,
        contentDescription = if (player.wantsToPlay) "pause" else "play",
        touchSize = touch.dp, iconSize = icon.dp, ringSize = ring?.dp,
        onClick = ui.app.player::togglePlay
    )
}

/** The full player. Drag it down to put it away, swipe the artwork to change surah. */
@Composable
fun NowPlaying(ui: Ui, player: PlayerState, track: Track, rising: MetroRisingPageState) {
    val colors = MetroTheme.colors
    val connection = ui.app.player
    val favourites by ui.app.store.favouriteTracks.collectAsState()
    val starred = favourites.any { it.key == track.key }
    val swipe = rememberMetroSwipe(
        onNext = connection::next,
        onPrevious = connection::previousSurah,
        canGoNext = { player.next != null }
    )

    Box(Modifier.fillMaxSize().background(colors.bg).metroRiseDrag(rising)) {
        PatternGround()
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(top = 14.dp, bottom = 14.dp)
        ) {
            Latin("now playing", 30.sp, font = MetroLight, modifier = Modifier.padding(start = Gutter))
            Box(Modifier.fillMaxWidth().height(10.dp), contentAlignment = Alignment.Center) {
                if (player.buffering) MetroProgressDots(Modifier.fillMaxWidth())
            }

            BoxWithConstraints(
                Modifier.fillMaxWidth().weight(1f).metroRiseDrag(rising, swipe),
                contentAlignment = Alignment.Center
            ) {
                val side = minOf(maxWidth - Gutter * 2, maxHeight - 16.dp).coerceAtLeast(96.dp)
                val name = track.surah.arabic
                // Relative to the cover, and smaller for the handful of long names.
                val type = side.value * if (name.length > 7) 0.105f else 0.15f
                SurahArtwork(
                    track.surahNumber, name, side, textSize = type.sp,
                    modifier = Modifier
                        .graphicsLayer { translationX = swipe.offset }
                        .metroSlideIn(track.key)
                )
            }

            Row(
                Modifier.padding(start = Gutter, end = 10.dp, top = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // The three lines turn over in sequence, a beat apart, as the phone's did.
                Column(Modifier.weight(1f)) {
                    MetroSwap(track.surah, delayMillis = MetroSlideInMillis / 4) {
                        Latin(it.name, 36.sp, font = MetroLight)
                    }
                    MetroSwap(track.reciterName, delayMillis = MetroSlideInMillis / 4 + 70) {
                        Latin(it, 19.sp)
                    }
                    MetroSwap(track.surah, delayMillis = MetroSlideInMillis / 4 + 140) {
                        Latin(
                            "surah ${it.number}  ·  ${it.meaning.lowercase()}  ·  ${it.ayahs} ayahs",
                            14.sp, color = colors.subtle
                        )
                    }
                }
                TransportButton(
                    icon = if (starred) MetroIcon.StarFilled else MetroIcon.Star,
                    contentDescription = if (starred) "remove from favorites" else "add to favorites",
                    active = starred,
                    onClick = { ui.app.store.toggleTrack(track) }
                )
            }

            Scrubber(ui, track)

            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TransportButton(
                    icon = MetroIcon.Shuffle,
                    contentDescription = if (player.shuffle) "shuffle is on" else "shuffle is off",
                    active = player.shuffle, onClick = connection::toggleShuffle
                )
                TransportButton(
                    icon = MetroIcon.Previous, contentDescription = "previous surah",
                    ringSize = 48.dp, onClick = connection::previous
                )
                PlayButton(ui, player, touch = 68, icon = 26, ring = 60)
                TransportButton(
                    icon = MetroIcon.Next, contentDescription = "next surah",
                    ringSize = 48.dp, enabled = player.next != null, onClick = connection::next
                )
                TransportButton(
                    icon = if (player.repeatMode == Player.REPEAT_MODE_ONE) MetroIcon.RepeatOne
                    else MetroIcon.Repeat,
                    contentDescription = when (player.repeatMode) {
                        Player.REPEAT_MODE_ONE -> "repeating this surah"
                        Player.REPEAT_MODE_ALL -> "repeating the queue"
                        else -> "repeat is off"
                    },
                    active = player.repeatMode != Player.REPEAT_MODE_OFF,
                    onClick = connection::cycleRepeat
                )
            }

            Box(Modifier.fillMaxWidth().height(34.dp).padding(horizontal = Gutter), Alignment.BottomStart) {
                val line = player.error ?: player.next?.let { "next  ·  ${it.surah.name}" }
                if (line != null) Latin(line, 14.sp, color = colors.subtle, font = MetroSemilight)
            }
        }
    }
}

@Composable
private fun Scrubber(ui: Ui, track: Track) {
    val colors = MetroTheme.colors
    val position by ui.app.player.position.collectAsState()
    val length = position.durationMs
    // While a finger is on the bar it shows the finger; the seek happens once, on letting go.
    var held by remember(track.key) { mutableStateOf<Float?>(null) }
    val shown = held
        ?: if (length > 0) (position.positionMs.toFloat() / length).coerceIn(0f, 1f) else 0f

    Column(Modifier.padding(horizontal = Gutter).padding(top = 10.dp, bottom = 4.dp)) {
        MetroSlider(
            value = shown,
            onValueChange = { if (length > 0) held = it },
            secondaryValue =
                if (length > 0) (position.bufferedMs.toFloat() / length).coerceIn(0f, 1f) else 0f,
            onValueChangeFinished = {
                held?.let { ui.app.player.seekTo((it * length).toLong()) }
                held = null
            },
            trackHeight = 3.dp,
            thumbSize = null,
            height = 28.dp
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Latin((shown * length).toLong().asClock(), 13.sp, color = colors.subtle)
            Latin(if (length > 0) length.asClock() else "–:––", 13.sp, color = colors.subtle)
        }
    }
}
