package app.quranmetro.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.quranmetro.data.DownloadState
import app.quranmetro.data.QuranicAudioSource
import app.quranmetro.data.Reciter
import app.quranmetro.data.Search
import app.quranmetro.data.Section
import app.quranmetro.data.Surah
import app.quranmetro.data.Surahs
import app.quranmetro.data.Track
import com.metrocompose.MetroBottomInset
import com.metrocompose.MetroButton
import com.metrocompose.MetroEmptyNote
import com.metrocompose.MetroIcon
import com.metrocompose.MetroLight
import com.metrocompose.MetroListSort
import com.metrocompose.MetroLongList
import com.metrocompose.MetroMessageBox
import com.metrocompose.MetroPivot
import com.metrocompose.MetroProgressDots
import com.metrocompose.MetroSubheader
import com.metrocompose.MetroTextBox
import com.metrocompose.MetroTheme
import com.metrocompose.SettingRow
import com.metrocompose.TransportButton
import com.metrocompose.metroCollapseOnScroll
import com.metrocompose.metroCollapsingHeader
import com.metrocompose.metroContinuum
import com.metrocompose.rememberMetroCollapse
import kotlinx.coroutines.launch

// ---- shared -------------------------------------------------------------------------------------

@Composable
fun rememberTrackActions(ui: Ui): TrackActions {
    val favourites by ui.app.store.favouriteTracks.collectAsState()
    val downloads by ui.app.downloads.downloads.collectAsState()
    return remember(favourites, downloads) {
        val starred = favourites.map { it.key }.toSet()
        val byKey = downloads.associateBy { it.track.key }
        TrackActions(
            isFavourite = { it.key in starred },
            download = { byKey[it.key] },
            onPlayFromStart = { ui.app.player.play(listOf(it), 0, fromStart = true) },
            onPlayNext = { ui.app.player.playNext(it); ui.say("${it.surah.name} plays next") },
            onFavourite = { ui.app.store.toggleTrack(it) },
            onDownload = {
                ui.app.downloads.start(listOf(it))
                ui.say(
                    if (ui.app.store.settings.value.wifiOnlyDownloads) {
                        "Downloading ${it.surah.name} when Wi-Fi is available"
                    } else "Downloading ${it.surah.name}"
                )
            },
            onRemoveDownload = { ui.app.downloads.remove(it) }
        )
    }
}

@Composable
fun CatalogueMissing(ui: Ui, loading: Boolean) = LoadingOrRetry(
    loading,
    "The list of reciters comes from quranicaudio.com, which could not be reached. " +
        "Check the connection, then try again. Your downloads still play."
) { ui.scope.launch { ui.app.catalogue.loadReciters(force = true) } }

@Composable
private fun SearchBox(query: String, placeholder: String, onChange: (String) -> Unit) {
    MetroTextBox(
        query, onChange,
        Modifier.padding(horizontal = Gutter).padding(bottom = 10.dp),
        placeholder = placeholder
    )
}

// ---- reciters -----------------------------------------------------------------------------------

private val ByName = MetroListSort.alphabetical<Reciter> { it.name }

/** The LongListSelector: letters, jump grid, and the tapped name flying into the next page's title. */
@Composable
private fun ReciterList(
    reciters: List<Reciter>,
    empty: String,
    continuum: Boolean,
    onClick: (Reciter) -> Unit
) {
    if (reciters.isEmpty()) {
        MetroEmptyNote(empty)
        return
    }
    MetroLongList(items = reciters, key = { it.id }, sort = ByName) { r ->
        ReciterRow(r, continuum) { onClick(r) }
    }
}

@Composable
fun RecitersScreen(ui: Ui) {
    val catalogue by ui.app.catalogue.reciters.collectAsState()
    val favourites by ui.app.store.favouriteReciters.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }

    QuranPage("quran", "reciters", "القرّاء") {
        SearchBox(query, "search reciters") { query = it }
        if (catalogue.items.isEmpty()) {
            CatalogueMissing(ui, catalogue.loading)
            return@QuranPage
        }
        val found = remember(catalogue.items, query) {
            catalogue.items.filter { Search.reciter(query, it) }
        }
        val pager = rememberPagerState { 5 }
        MetroPivot(
            titles = listOf("all", "favorites", "taraweeh", "riwayat", "translated"),
            modifier = Modifier.fillMaxWidth().weight(1f),
            state = pager
        ) { page ->
            val shown = when (page) {
                0 -> found
                1 -> found.filter { it.id in favourites }
                2 -> found.filter { it.section == Section.Taraweeh }
                3 -> found.filter { it.section == Section.Riwayat }
                else -> found.filter { it.section == Section.Translations }
            }
            ReciterList(
                shown,
                empty = when {
                    query.isNotBlank() -> "no reciter here matches “$query”"
                    page == 1 -> "tap the star on a reciter’s page to keep them here"
                    else -> "nothing here"
                },
                // One flying title at a time: the same reciter can be on two pivots at once.
                continuum = pager.currentPage == page
            ) { ui.nav.push(Dest.ReciterPage(it.id)) }
        }
    }
}

private val TrackSorts: List<MetroListSort<Track>> = listOf(
    MetroListSort(
        name = "by number",
        comparator = compareBy { it.surahNumber },
        header = {
            val first = (it.surahNumber - 1) / 10 * 10 + 1
            "$first – ${minOf(first + 9, 114)}"
        }
    ),
    MetroListSort.alphabetical("by name") { it.surah.name.trimStart('\'') },
    MetroListSort(
        name = "by length",
        comparator = compareBy<Track> { it.durationMs }.thenBy { it.surahNumber },
        header = {
            when {
                it.durationMs <= 0 -> "length unknown"
                it.durationMs < 5 * 60_000L -> "under 5 minutes"
                it.durationMs < 20 * 60_000L -> "5 – 20 minutes"
                it.durationMs < 60 * 60_000L -> "20 – 60 minutes"
                else -> "over an hour"
            }
        }
    )
)

@Composable
fun ReciterScreen(ui: Ui, id: Int) {
    val catalogue by ui.app.catalogue.reciters.collectAsState()
    val recordings by ui.app.catalogue.recordings.collectAsState()
    val favourites by ui.app.store.favouriteReciters.collectAsState()
    val reciter = catalogue.items.firstOrNull { it.id == id }
    val list = recordings[id]
    val tracks = list?.items.orEmpty()

    LaunchedEffect(id) { ui.app.catalogue.loadRecordings(id) }

    if (reciter == null) {
        QuranPage("quran", "reciter") { CatalogueMissing(ui, catalogue.loading) }
        return
    }

    QuranPage(reciter.detail, reciter.name, reciter.arabicName, "reciter-$id") {
        var query by rememberSaveable { mutableStateOf("") }
        val collapse = rememberMetroCollapse()
        // The buttons and the search box roll away under the heading as the list comes up.
        Column(Modifier.weight(1f).clipToBounds().metroCollapseOnScroll(collapse)) {
            Column(Modifier.metroCollapsingHeader(collapse)) {
                Row(
                    Modifier.padding(start = 16.dp, end = Gutter, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TransportButton(
                        icon = MetroIcon.Play, contentDescription = "play all", ringSize = 46.dp,
                        iconSize = 18.dp, enabled = tracks.isNotEmpty(),
                        onClick = { ui.app.player.play(tracks, 0, fromStart = true) }
                    )
                    TransportButton(
                        icon = MetroIcon.Shuffle, contentDescription = "shuffle all",
                        enabled = tracks.isNotEmpty(),
                        onClick = { ui.app.player.playShuffled(tracks) }
                    )
                    val starred = id in favourites
                    TransportButton(
                        icon = if (starred) MetroIcon.StarFilled else MetroIcon.Star,
                        contentDescription =
                            if (starred) "remove from favorites" else "add to favorites",
                        active = starred,
                        onClick = { ui.app.store.toggleReciter(id) }
                    )
                    Spacer(Modifier.weight(1f))
                    if (tracks.isNotEmpty()) {
                        Latin(count(tracks.size, "surah"), 15.sp, color = MetroTheme.colors.subtle)
                    }
                }
                SearchBox(query, "search surahs") { query = it }
            }
            MetroPivot(listOf("surahs", "about"), Modifier.fillMaxWidth().weight(1f)) { page ->
                when {
                    page == 1 -> AboutReciter(ui, reciter, tracks)
                    tracks.isEmpty() -> LoadingOrRetry(
                        list?.failed != true,
                        "These recordings could not be listed. Check the connection, then try again."
                    ) { ui.scope.launch { ui.app.catalogue.loadRecordings(id, force = true) } }
                    else -> TrackList(ui, tracks, query)
                }
            }
        }
    }
}

private fun count(n: Int, word: String) = if (n == 1) "1 $word" else "$n ${word}s"

@Composable
private fun TrackList(ui: Ui, tracks: List<Track>, query: String) {
    val player by ui.app.player.state.collectAsState()
    val history by ui.app.store.history.collectAsState()
    val actions = rememberTrackActions(ui)
    val progress = remember(history) { history.associate { it.track.key to it.progress } }
    val found = remember(tracks, query) { tracks.filter { Search.surah(query, it.surah) } }
    var sort by rememberSaveable { mutableIntStateOf(0) }

    if (found.isEmpty()) {
        MetroEmptyNote("no surah here matches “$query”")
        return
    }
    MetroLongList(
        items = found,
        key = { it.key },
        sort = TrackSorts[sort],
        filledGroupHeaders = false,
        sorts = TrackSorts, // hold a heading to change the order
        onSortSelected = { sort = it }
    ) { track ->
        TrackRow(
            track, player.track?.key == track.key, progress[track.key] ?: 0f, actions
        ) { ui.play(tracks, track) } // the whole collection is the queue, not the search result
    }
}

@Composable
private fun AboutReciter(ui: Ui, reciter: Reciter, tracks: List<Track>) {
    val context = LocalContext.current
    val colors = MetroTheme.colors
    var asking by remember { mutableStateOf(false) }
    val hours = tracks.sumOf { it.durationMs } / 3_600_000

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = Gutter)
    ) {
        Latin(
            listOfNotNull(
                reciter.detail,
                if (tracks.isEmpty()) null else count(tracks.size, "surah"),
                if (hours > 0) "about ${count(hours.toInt(), "hour")}" else null
            ).joinToString("  ·  "),
            18.sp, maxLines = 3, modifier = Modifier.padding(top = 12.dp)
        )
        if (tracks.isNotEmpty() && tracks.size < 114) {
            Latin(
                "This collection is not the complete Quran.", 16.sp, color = colors.subtle,
                maxLines = 2, modifier = Modifier.padding(top = 6.dp)
            )
        }
        if (reciter.about != null) {
            Latin(
                reciter.about, 16.sp, color = colors.subtle, maxLines = 30,
                modifier = Modifier.padding(top = 12.dp)
            )
        }
        Spacer(Modifier.height(20.dp))
        if (tracks.isNotEmpty()) MetroButton("download all") { asking = true }
        Spacer(Modifier.height(10.dp))
        MetroButton("open on quranicaudio.com") {
            try {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse("${QuranicAudioSource.SITE}/quran/${reciter.id}"))
                )
            } catch (e: ActivityNotFoundException) {
                ui.say("There is no browser on this phone")
            }
        }
        MetroBottomInset(extra = 24.dp)
    }

    MetroMessageBox(
        visible = asking,
        title = "download all?",
        message = "${count(tracks.size, "surah")}" +
            (if (hours > 0) ", about ${count(hours.toInt(), "hour")} of audio" else "") +
            ". This can take a lot of space.",
        confirm = "download",
        onConfirm = {
            asking = false
            ui.app.downloads.start(tracks)
            ui.nav.push(Dest.Downloads)
        },
        onDismiss = { asking = false }
    )
}

// ---- surahs -------------------------------------------------------------------------------------

private val SurahSorts: List<MetroListSort<Surah>> = listOf(
    MetroListSort(
        name = "by number",
        comparator = compareBy { it.number },
        header = {
            val first = (it.number - 1) / 10 * 10 + 1
            "$first – ${minOf(first + 9, 114)}"
        }
    ),
    MetroListSort.alphabetical("by name") { it.name.trimStart('\'') }
)

@Composable
fun SurahsScreen(ui: Ui) {
    var query by rememberSaveable { mutableStateOf("") }
    var sort by rememberSaveable { mutableIntStateOf(0) }
    val found = remember(query) { Surahs.all.filter { Search.surah(query, it) } }

    QuranPage("quran", "surahs", "السور") {
        SearchBox(query, "name, meaning or number") { query = it }
        if (found.isEmpty()) {
            MetroEmptyNote("no surah matches “$query”")
            return@QuranPage
        }
        MetroLongList(
            items = found,
            key = { it.number },
            sort = SurahSorts[sort],
            modifier = Modifier.weight(1f),
            filledGroupHeaders = false,
            sorts = SurahSorts,
            onSortSelected = { sort = it }
        ) { surah ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { ui.nav.push(Dest.SurahPage(surah.number)) }
                    .padding(horizontal = Gutter, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Latin(
                    "${surah.number}", 26.sp, font = MetroLight, color = MetroTheme.colors.dim,
                    modifier = Modifier.width(54.dp)
                )
                Column(Modifier.weight(1f)) {
                    Latin(
                        surah.name, 22.sp,
                        modifier = Modifier.metroContinuum("surah-${surah.number}")
                    )
                    Latin(
                        "${surah.meaning.lowercase()}  ·  ${surah.ayahs} ayahs",
                        14.sp, color = MetroTheme.colors.subtle
                    )
                }
                Arabic(surah.arabic, 23.sp, modifier = Modifier.padding(start = 12.dp))
            }
        }
    }
}

/** One surah, and everyone who could recite it. */
@Composable
fun SurahScreen(ui: Ui, number: Int) {
    val surah = Surahs[number]
    val catalogue by ui.app.catalogue.reciters.collectAsState()
    val favourites by ui.app.store.favouriteReciters.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var opening by remember { mutableStateOf(false) }

    fun play(reciter: Reciter) {
        if (opening) return
        opening = true
        ui.scope.launch {
            // Which surahs a collection has is only known once its own list has been read.
            val tracks = ui.app.catalogue.recordingsOf(reciter.id)
            opening = false
            val track = tracks.firstOrNull { it.surahNumber == number }
            when {
                track != null -> ui.play(tracks, track)
                tracks.isEmpty() -> ui.say("That collection could not be reached. Try again in a moment.")
                else -> ui.say("${reciter.name}’s collection does not include ${surah.name}")
            }
        }
    }

    QuranPage("surah $number  ·  ${surah.ayahs} ayahs", surah.name, surah.arabic, "surah-$number") {
        Box(Modifier.fillMaxWidth().height(8.dp)) {
            if (opening) MetroProgressDots(Modifier.fillMaxWidth())
        }
        SearchBox(query, "choose a reciter") { query = it }
        if (catalogue.items.isEmpty()) {
            CatalogueMissing(ui, catalogue.loading)
            return@QuranPage
        }
        val found = remember(catalogue.items, query) {
            catalogue.items.filter { Search.reciter(query, it) }
        }
        val pager = rememberPagerState(initialPage = if (favourites.isEmpty()) 1 else 0) { 2 }
        MetroPivot(
            listOf("favorites", "all reciters"), Modifier.fillMaxWidth().weight(1f), state = pager
        ) { page ->
            ReciterList(
                if (page == 0) found.filter { it.id in favourites } else found,
                empty = if (query.isNotBlank()) "no reciter here matches “$query”"
                else "tap the star on a reciter’s page to keep them here",
                continuum = false,
                onClick = ::play
            )
        }
    }
}

// ---- collection, downloads ----------------------------------------------------------------------

@Composable
fun CollectionScreen(ui: Ui, initial: Int) {
    val history by ui.app.store.history.collectAsState()
    val tracks by ui.app.store.favouriteTracks.collectAsState()
    val reciterIds by ui.app.store.favouriteReciters.collectAsState()
    val catalogue by ui.app.catalogue.reciters.collectAsState()
    val pager = rememberPagerState(initialPage = initial.coerceIn(0, 2)) { 3 }

    QuranPage("quran", "collection", "مجموعتي") {
        MetroPivot(
            listOf("recent", "favorite surahs", "favorite reciters"),
            Modifier.fillMaxWidth().weight(1f), state = pager
        ) { page ->
            when (page) {
                0 -> PlainTracks(ui, history.map { it.track }, "nothing played yet")
                1 -> PlainTracks(ui, tracks, "hold a surah, or tap the star while it plays, to keep it here")
                else -> ReciterList(
                    catalogue.items.filter { it.id in reciterIds },
                    empty = "tap the star on a reciter’s page to keep them here",
                    continuum = pager.currentPage == 2
                ) { ui.nav.push(Dest.ReciterPage(it.id)) }
            }
        }
    }
}

@Composable
private fun PlainTracks(ui: Ui, tracks: List<Track>, empty: String) {
    val player by ui.app.player.state.collectAsState()
    val history by ui.app.store.history.collectAsState()
    val progress = remember(history) { history.associate { it.track.key to it.progress } }
    val actions = rememberTrackActions(ui)
    if (tracks.isEmpty()) {
        MetroEmptyNote(empty)
        return
    }
    LazyColumn(Modifier.fillMaxSize()) {
        items(tracks, key = { it.key }) { track ->
            TrackRow(
                track, player.track?.key == track.key, progress[track.key] ?: 0f, actions,
                showReciter = true
            ) { ui.play(tracks, track) }
        }
        item { MetroBottomInset(extra = 16.dp) }
    }
}

private val ByReciter = MetroListSort<Track>(
    name = "reciter",
    comparator = compareBy<Track>({ it.reciterName }, { it.reciterId }, { it.surahNumber }),
    header = { it.reciterName }
)

@Composable
fun DownloadsScreen(ui: Ui) {
    val downloads by ui.app.downloads.downloads.collectAsState()
    val player by ui.app.player.state.collectAsState()
    val history by ui.app.store.history.collectAsState()
    val progress = remember(history) { history.associate { it.track.key to it.progress } }
    val actions = rememberTrackActions(ui)
    // Only when the set changes, not on every tick of a progress bar.
    val keys = downloads.map { it.track.key }
    val tracks = remember(keys) { downloads.map { it.track } }

    QuranPage("quran", "downloads", "التنزيلات") {
        if (downloads.isEmpty()) {
            MetroEmptyNote("hold any surah and choose download to listen to it without a connection")
            return@QuranPage
        }
        val done = downloads.count { it.state == DownloadState.Done }
        Latin(
            if (done == downloads.size) "${count(done, "surah")} available offline"
            else "$done of ${count(downloads.size, "surah")} finished",
            16.sp, color = MetroTheme.colors.subtle, modifier = Modifier.padding(start = Gutter)
        )
        MetroLongList(
            items = tracks, key = { it.key }, sort = ByReciter,
            modifier = Modifier.weight(1f), filledGroupHeaders = false
        ) { track ->
            TrackRow(track, player.track?.key == track.key, progress[track.key] ?: 0f, actions) {
                val ready = downloads.filter { it.state == DownloadState.Done }
                    .map { it.track }.sortedWith(ByReciter.comparator)
                if (ready.any { it.key == track.key }) ui.play(ready, track)
                else ui.say("${track.surah.name} has not finished downloading")
            }
        }
    }
}

// ---- settings -----------------------------------------------------------------------------------

@Composable
fun SettingsScreen(ui: Ui) {
    val store = ui.app.store
    val settings by store.settings.collectAsState()
    var clearing by remember { mutableStateOf(false) }

    QuranPage("quran", "settings", "الإعدادات") {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            SettingRow("dark theme", settings.dark) { store.update(settings.copy(dark = it)) }
            SettingRow("geometric background", settings.patterns) {
                store.update(settings.copy(patterns = it))
            }
            SettingRow("download on Wi-Fi only", settings.wifiOnlyDownloads) {
                store.update(settings.copy(wifiOnlyDownloads = it))
            }

            MetroSubheader("accent", top = 16.dp)
            AccentPicker(settings.accent, settings.dark) { store.update(settings.copy(accent = it)) }

            MetroSubheader("history", top = 24.dp)
            MetroButton("clear history", Modifier.padding(start = Gutter)) { clearing = true }

            MetroSubheader("about", top = 28.dp)
            Paragraph(
                "Recitations are streamed from quranicaudio.com, which offers them free for personal " +
                    "use. They may not be sold."
            )
            Paragraph(
                "Interface built with MangoTile (MIT). Set in Selawik by Microsoft and Noto Kufi " +
                    "Arabic by the Noto Project, both under the SIL Open Font License."
            )
            Paragraph("This app is not affiliated with QuranicAudio or Microsoft.")
            MetroBottomInset(extra = 24.dp)
        }
    }

    MetroMessageBox(
        visible = clearing,
        title = "clear history?",
        message = "Recently played surahs and your place in them will be forgotten. " +
            "Favorites and downloads stay.",
        confirm = "clear",
        onConfirm = { clearing = false; store.clearHistory() },
        onDismiss = { clearing = false }
    )
}

@Composable
private fun AccentPicker(selected: Int, dark: Boolean, onPick: (Int) -> Unit) {
    Row(Modifier.padding(start = Gutter), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Accents.forEachIndexed { i, accent ->
            Box(
                Modifier
                    .size(52.dp)
                    .background(if (dark) accent.onDark else accent.onLight)
                    .then(
                        if (i == selected) Modifier.border(3.dp, MetroTheme.colors.fg) else Modifier
                    )
                    .clickable { onPick(i) }
                    .semantics { contentDescription = accent.name }
            )
        }
    }
}

@Composable
private fun ColumnScope.Paragraph(text: String) {
    Latin(
        text, 15.sp, color = MetroTheme.colors.subtle, maxLines = 12,
        modifier = Modifier.padding(horizontal = Gutter).padding(bottom = 10.dp)
    )
}
