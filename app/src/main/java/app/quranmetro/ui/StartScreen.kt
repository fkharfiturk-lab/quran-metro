package app.quranmetro.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.quranmetro.data.Surahs
import com.metrocompose.MetroBottomInset
import com.metrocompose.MetroEmptyNote
import com.metrocompose.MetroFlipTile
import com.metrocompose.MetroLight
import com.metrocompose.MetroPanorama
import com.metrocompose.MetroPanoramaSection
import com.metrocompose.MetroProgressBar
import com.metrocompose.MetroSubheader
import com.metrocompose.MetroSwap
import kotlinx.coroutines.delay

/**
 * Well-known collections to start from, by catalogue id: as-Sudais, al-Afasy, AbdulBaset
 * (murattal), al-Husary, al-Minshawi, al-Ghamdi, al-Muaiqly, ad-Dussary, Badr al-Turki.
 * An id the catalogue no longer has is simply not shown.
 */
private val Suggested = listOf(7, 5, 37, 16, 6, 13, 159, 97, 167)

/**
 * Start: a circular panorama — the tiles, what was played lately, and a few reciters — over the
 * geometric ground, which travels slower than the title, which travels slower than the content.
 */
@Composable
fun StartScreen(ui: Ui) {
    // The number of sections must not change while this is up: MangoTile counts pages modulo it.
    MetroPanorama(
        title = "quran",
        sections = listOf(
            MetroPanoramaSection("listen", headerPadding = Gutter) { Tiles(ui) },
            MetroPanoramaSection(
                "recent", headerPadding = Gutter,
                onHeaderClick = { ui.nav.push(Dest.Collection(0)) }
            ) { Recent(ui) },
            MetroPanoramaSection(
                "reciters", headerPadding = Gutter,
                onHeaderClick = { ui.nav.push(Dest.Reciters) }
            ) { SomeReciters(ui) }
        ),
        sectionPadding = 2.dp,
        background = { PatternGround() }
    )
}

@Composable
private fun Tiles(ui: Ui) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val gap = 10.dp
        val wide = (maxWidth - Gutter * 2).coerceAtMost(420.dp)
        val half = (wide - gap) / 2
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = Gutter),
            verticalArrangement = Arrangement.spacedBy(gap)
        ) {
            LiveTile(ui, wide, half)
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                QuranTile(Palette.Emerald, half, half, { ui.nav.push(Dest.Reciters) }) {
                    TileFace("القرّاء", "reciters", 28.sp)
                }
                QuranTile(Palette.Navy, half, half, { ui.nav.push(Dest.Surahs) }) {
                    TileFace("السور", "surahs", 28.sp)
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                SurahFlipTile(ui, half)
                Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                    val short = (half - gap) / 2
                    QuranTile(Palette.Teal, half, short, { ui.nav.push(Dest.Collection(1)) }) {
                        TileFace("المفضلة", "favorites", 18.sp)
                    }
                    QuranTile(Palette.Emerald, half, short, { ui.nav.push(Dest.Downloads) }) {
                        TileFace("التنزيلات", "downloads", 18.sp)
                    }
                }
            }
            QuranTile(Palette.Navy, wide, 64.dp, { ui.nav.push(Dest.Settings) }) {
                TileFace("الإعدادات", "settings", 18.sp)
            }
            MetroBottomInset(extra = 16.dp)
        }
    }
}

/** What is playing, or what was. The words turn over every few seconds, as a live tile's did. */
@Composable
private fun LiveTile(ui: Ui, width: Dp, height: Dp) {
    val player by ui.app.player.state.collectAsState()
    val position by ui.app.player.position.collectAsState()
    val track = player.track

    if (track == null) {
        QuranTile(Palette.Teal, width, height, { ui.nav.push(Dest.Reciters) }) {
            TileFace("اختر قارئًا", "choose a reciter to begin", 30.sp)
        }
        return
    }

    var face by remember { mutableIntStateOf(0) }
    LaunchedEffect(player.isPlaying, track.key) {
        while (player.isPlaying) {
            delay(6_000)
            face++
        }
    }
    val lines = if (face % 2 == 0) track.surah.name to track.reciterName
    else track.surah.meaning.lowercase() to "surah ${track.surahNumber}  ·  ${track.surah.ayahs} ayahs"

    QuranTile(Palette.Teal, width, height, ui.openPlayer) {
        SurahArtwork(
            track.surahNumber, track.surah.arabic, height,
            modifier = Modifier.align(Alignment.CenterEnd),
            textSize = (height.value * if (track.surah.arabic.length > 7) 0.105f else 0.15f).sp
        )
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(end = height).padding(12.dp)
        ) {
            Latin(
                if (player.wantsToPlay) "now playing" else "continue",
                14.sp, color = Palette.Gold
            )
            MetroSwap(lines) { (first, second) ->
                Column {
                    Latin(first, 23.sp, color = Palette.Ivory, font = MetroLight, maxLines = 2)
                    Latin(second, 13.sp, color = Palette.Ivory, maxLines = 2)
                }
            }
        }
        if (position.durationMs > 0) {
            MetroProgressBar(
                (position.positionMs.toFloat() / position.durationMs).coerceIn(0f, 1f),
                Modifier.align(Alignment.BottomStart),
                color = Palette.Gold, trackColor = Palette.Ivory.copy(alpha = 0.18f), height = 3.dp
            )
        }
    }
}

/** A surah to open, turning between its Arabic name and its English one, then on to another. */
@Composable
private fun SurahFlipTile(ui: Ui, size: Dp) {
    var turns by rememberSaveable { mutableIntStateOf(0) }
    val seed = rememberSaveable { (0..113).random() }
    // Moves on after each full turn. 31 shares no factor with 114, so it visits every surah.
    val surah = Surahs.all[(seed + turns / 2 * 31).mod(114)]
    LaunchedEffect(Unit) {
        while (true) {
            delay(7_000)
            turns++
        }
    }
    MetroFlipTile(
        turns = turns,
        onClick = { ui.nav.push(Dest.SurahPage(surah.number)) },
        color = Palette.Turquoise,
        size = size,
        front = {
            Arabic(
                surah.arabic, if (surah.arabic.length > 7) 24.sp else 32.sp,
                color = Palette.Ivory, align = TextAlign.Center,
                modifier = Modifier.align(Alignment.Center).padding(horizontal = 8.dp)
            )
            Latin(
                "discover", 15.sp, color = Palette.Ivory,
                modifier = Modifier.align(Alignment.BottomStart).padding(10.dp)
            )
        },
        back = {
            Column(Modifier.align(Alignment.BottomStart).padding(10.dp)) {
                Latin(surah.name, 24.sp, color = Palette.Ivory, font = MetroLight, maxLines = 2)
                Latin(surah.meaning.lowercase(), 14.sp, color = Palette.Ivory, maxLines = 2)
            }
        }
    )
}

@Composable
private fun Recent(ui: Ui) {
    val history by ui.app.store.history.collectAsState()
    val player by ui.app.player.state.collectAsState()
    val actions = rememberTrackActions(ui)
    if (history.isEmpty()) {
        MetroEmptyNote("what you listen to will be kept here, with your place in it")
        return
    }
    val shown = history.take(12)
    LazyColumn(Modifier.fillMaxSize()) {
        items(shown, key = { it.track.key }) { entry ->
            TrackRow(
                entry.track, player.track?.key == entry.track.key, entry.progress, actions,
                showReciter = true
            ) { ui.play(shown.map { it.track }, entry.track) }
        }
        item { MetroBottomInset(extra = 16.dp) }
    }
}

@Composable
private fun SomeReciters(ui: Ui) {
    val catalogue by ui.app.catalogue.reciters.collectAsState()
    val favourites by ui.app.store.favouriteReciters.collectAsState()
    if (catalogue.items.isEmpty()) {
        CatalogueMissing(ui, catalogue.loading)
        return
    }
    val byId = remember(catalogue.items) { catalogue.items.associateBy { it.id } }
    val mine = favourites.mapNotNull(byId::get)
    val others = Suggested.filter { it !in favourites }.mapNotNull(byId::get)
    LazyColumn(Modifier.fillMaxSize()) {
        if (mine.isNotEmpty()) {
            item { MetroSubheader("favorites") }
            items(mine, key = { "mine-${it.id}" }) { r ->
                ReciterRow(r, continuum = false) { ui.nav.push(Dest.ReciterPage(r.id)) }
            }
            item { MetroSubheader("more", top = 20.dp) }
        }
        items(others, key = { it.id }) { r ->
            ReciterRow(r, continuum = false) { ui.nav.push(Dest.ReciterPage(r.id)) }
        }
        item {
            Box(Modifier.padding(start = Gutter, top = 12.dp)) {
                com.metrocompose.MetroButton("all ${catalogue.items.size} collections") {
                    ui.nav.push(Dest.Reciters)
                }
            }
        }
        item { MetroBottomInset(extra = 16.dp) }
    }
}
