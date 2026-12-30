package app.quranmetro.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

data class Settings(
    val dark: Boolean = true,
    val accent: Int = 0,
    val patterns: Boolean = true,
    val wifiOnlyDownloads: Boolean = true
)

/** The queue as it was when it last changed, so reopening the app puts it back. */
data class SavedQueue(val tracks: List<Track>, val index: Int, val positionMs: Long)

/**
 * Everything the listener has told the app: favourites, history with positions, settings and the
 * queue. Small and local, so one preferences file holds it; each part is also a flow for the UI.
 *
 * Called from the main thread only.
 */
class UserStore(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("quran-metro", Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(
        Settings(
            dark = prefs.getBoolean("dark", true),
            accent = prefs.getInt("accent", 0),
            patterns = prefs.getBoolean("patterns", true),
            wifiOnlyDownloads = prefs.getBoolean("wifiOnly", true)
        )
    )
    val settings: StateFlow<Settings> = _settings

    fun update(settings: Settings) {
        _settings.value = settings
        prefs.edit()
            .putBoolean("dark", settings.dark)
            .putInt("accent", settings.accent)
            .putBoolean("patterns", settings.patterns)
            .putBoolean("wifiOnly", settings.wifiOnlyDownloads)
            .apply()
    }

    // ---- favourites -----------------------------------------------------------------------------

    private val _favouriteReciters = MutableStateFlow(
        prefs.getString("favouriteReciters", "").orEmpty()
            .split(',').mapNotNull { it.toIntOrNull() }
    )
    /** Newest first. */
    val favouriteReciters: StateFlow<List<Int>> = _favouriteReciters

    fun toggleReciter(id: Int) {
        val now = _favouriteReciters.value
        _favouriteReciters.value = if (id in now) now - id else listOf(id) + now
        prefs.edit().putString("favouriteReciters", _favouriteReciters.value.joinToString(",")).apply()
    }

    private val _favouriteTracks = MutableStateFlow(readTracks("favouriteTracks"))
    /** Newest first. */
    val favouriteTracks: StateFlow<List<Track>> = _favouriteTracks

    fun toggleTrack(track: Track) {
        val now = _favouriteTracks.value
        _favouriteTracks.value =
            if (now.any { it.key == track.key }) now.filterNot { it.key == track.key }
            else listOf(track) + now
        prefs.edit().putString("favouriteTracks", write(_favouriteTracks.value)).apply()
    }

    // ---- history --------------------------------------------------------------------------------

    private val _history = MutableStateFlow(
        readArray("history") { o ->
            o.optJSONObject("track")?.let(Track::fromJson)?.let {
                HistoryEntry(it, o.optLong("position"), o.optLong("at"))
            }
        }
    )
    /** Most recently played first, one entry per recording. */
    val history: StateFlow<List<HistoryEntry>> = _history

    fun record(track: Track, positionMs: Long) {
        val rest = _history.value.filterNot { it.track.key == track.key }
        _history.value =
            (listOf(HistoryEntry(track, positionMs, System.currentTimeMillis())) + rest).take(200)
        writeHistory()
    }

    fun resumePosition(track: Track): Long =
        _history.value.firstOrNull { it.track.key == track.key }
            ?.takeIf { it.resumable }?.positionMs ?: 0L

    fun clearHistory() {
        _history.value = emptyList()
        writeHistory()
    }

    private fun writeHistory() {
        val array = JSONArray()
        _history.value.forEach {
            array.put(
                JSONObject()
                    .put("track", it.track.toJson())
                    .put("position", it.positionMs)
                    .put("at", it.playedAt)
            )
        }
        prefs.edit().putString("history", array.toString()).apply()
    }

    // ---- queue ----------------------------------------------------------------------------------

    fun saveQueue(tracks: List<Track>) {
        prefs.edit().putString("queue", write(tracks)).apply()
    }

    fun savePlace(index: Int, positionMs: Long) {
        prefs.edit().putInt("queueIndex", index).putLong("queuePosition", positionMs).apply()
    }

    fun savedQueue(): SavedQueue? {
        val tracks = readTracks("queue")
        if (tracks.isEmpty()) return null
        return SavedQueue(
            tracks,
            prefs.getInt("queueIndex", 0).coerceIn(tracks.indices),
            prefs.getLong("queuePosition", 0L).coerceAtLeast(0L)
        )
    }

    var repeatMode: Int
        get() = prefs.getInt("repeat", 0)
        set(value) = prefs.edit().putInt("repeat", value).apply()

    var shuffle: Boolean
        get() = prefs.getBoolean("shuffle", false)
        set(value) = prefs.edit().putBoolean("shuffle", value).apply()

    // ---- downloads (owned by DownloadRepository, stored here) -------------------------------------

    fun readDownloads(): List<Download> = readArray("downloads") { o ->
        o.optJSONObject("track")?.let(Track::fromJson)?.let {
            Download(it, o.optLong("id"), if (o.optBoolean("done")) DownloadState.Done else DownloadState.Waiting)
        }
    }

    fun writeDownloads(downloads: List<Download>) {
        val array = JSONArray()
        downloads.forEach {
            array.put(
                JSONObject()
                    .put("track", it.track.toJson())
                    .put("id", it.id)
                    .put("done", it.state == DownloadState.Done)
            )
        }
        prefs.edit().putString("downloads", array.toString()).apply()
    }

    // ---- plumbing -------------------------------------------------------------------------------

    private fun write(tracks: List<Track>): String =
        JSONArray().apply { tracks.forEach { put(it.toJson()) } }.toString()

    private fun readTracks(key: String): List<Track> = readArray(key, Track::fromJson)

    private fun <T> readArray(key: String, map: (JSONObject) -> T?): List<T> = try {
        val array = JSONArray(prefs.getString(key, null) ?: "[]")
        (0 until array.length()).mapNotNull { i -> array.optJSONObject(i)?.let(map) }
    } catch (e: JSONException) {
        emptyList()
    }
}
