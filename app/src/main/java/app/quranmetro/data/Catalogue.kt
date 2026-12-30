package app.quranmetro.data

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONException

/**
 * Where reciters and recordings come from. The rest of the app knows only this, so another
 * catalogue — a different site, a bundled file — is one new class.
 */
interface CatalogueSource {
    /** Raw text of the reciter list, in a form [parseReciters] understands. */
    fun fetchReciters(): String
    fun fetchRecordings(reciterId: Int): String

    fun parseReciters(body: String): List<Reciter>
    fun parseRecordings(reciter: Reciter, body: String): List<Track>
}

/**
 * QuranicAudio.com's public JSON endpoints, the ones its own site is built on:
 *
 *  - `/api/qaris` — every collection, with its folder on the audio host;
 *  - `/api/qaris/{id}/audio_files/mp3` — the files that collection really has, with durations.
 *
 * Both halves of an audio URL are read from there. Folders follow no pattern
 * (`badr_al_turki/mp3/`, `muhammad_jibreel/complete/`, `fares/`), and some collections are partial,
 * so nothing is guessed: a surah the second endpoint does not list is not offered.
 */
class QuranicAudioSource : CatalogueSource {

    override fun fetchReciters(): String = get("$SITE/api/qaris")

    override fun fetchRecordings(reciterId: Int): String =
        get("$SITE/api/qaris/$reciterId/audio_files/mp3")

    override fun parseReciters(body: String): List<Reciter> {
        val array = JSONArray(body)
        return (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optInt("id")
            val full = if (o.isNull("name")) "" else o.optString("name").trim()
            val path = if (o.isNull("relative_path")) "" else o.optString("relative_path").trim('/', ' ')
            if (id <= 0 || full.isEmpty() || path.isEmpty()) return@mapNotNull null

            val tag = Regex("""\s*\[(.+?)]\s*""").find(full)
            val apiArabic = if (o.isNull("arabic_name")) null else o.optString("arabic_name").trim()
            Reciter(
                id = id,
                name = (if (tag != null) full.removeRange(tag.range) else full).trim(),
                style = tag?.groupValues?.get(1),
                arabicName = ArabicNames[id] ?: apiArabic?.ifBlank { null },
                path = "$path/",
                section = Section.of(o.optInt("section_id")),
                about = if (o.isNull("description")) null else plainText(o.optString("description"))
            )
        }
    }

    override fun parseRecordings(reciter: Reciter, body: String): List<Track> {
        val array = JSONArray(body)
        return (0 until array.length()).mapNotNull { i ->
            val o = array.optJSONObject(i) ?: return@mapNotNull null
            val surah = o.optInt("surah_id")
            val file = if (o.isNull("file_name")) "" else o.optString("file_name")
            if (surah !in 1..114 || !file.endsWith(".mp3", ignoreCase = true)) return@mapNotNull null
            val seconds = o.optJSONObject("format")?.optDouble("duration", 0.0) ?: 0.0
            Track(
                reciterId = reciter.id,
                reciterName = reciter.name,
                reciterArabic = reciter.arabicName,
                surahNumber = surah,
                url = AUDIO + reciter.path + file.replace(" ", "%20"),
                durationMs = if (seconds.isNaN()) 0L else (seconds * 1000).toLong()
            )
        }.distinctBy { it.surahNumber }.sortedBy { it.surahNumber }
    }

    private fun get(url: String): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 20_000
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("User-Agent", USER_AGENT)
            val code = connection.responseCode
            if (code != 200) throw IOException("QuranicAudio answered $code")
            return connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    companion object {
        const val SITE = "https://quranicaudio.com"
        const val AUDIO = "https://download.quranicaudio.com/quran/"
        const val USER_AGENT = "QuranMetro/1.0 (Android; personal use)"

        /** Descriptions arrive as HTML, some of it with doubly escaped quotes. */
        internal fun plainText(html: String): String? = html
            .replace(Regex("<[^>]*>"), "")
            .replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'")
            .replace(Regex("\\s+"), " ")
            .trim()
            .ifBlank { null }

        /**
         * Arabic names this app supplies itself, because the catalogue has none for these
         * collections or has a misspelt one (three "صلاح" are entered as "صلح").
         */
        internal val ArabicNames: Map<Int, String> = mapOf(
            18 to "صلاح بوخاطر",
            43 to "صلاح البدير",
            80 to "صلاح الهاشم",
            81 to "عادل الكلباني",
            97 to "ياسر الدوسري",
            104 to "ناصر القطامي",
            105 to "خالد الغامدي",
            109 to "عبد الرشيد صوفي",
            113 to "أحمد الحذيفي",
            116 to "إدريس أبكر",
            117 to "بندر بليلة",
            122 to "محمود خليل الحصري",
            129 to "محمود علي البنا",
            138 to "عادل الكلباني",
            160 to "بندر بليلة",
            164 to "محمود خليل الحصري",
            167 to "بدر التركي"
        )
    }
}

/** What a list on screen is doing. [items] stays on show while a refresh fails underneath it. */
data class Loadable<T>(
    val items: List<T> = emptyList(),
    val loading: Boolean = false,
    val failed: Boolean = false
)

/**
 * The catalogue with a disk copy in front of it: what was seen once opens at once and offline, and
 * is asked for again when it is more than a day old.
 */
class CatalogueRepository(private val source: CatalogueSource, private val folder: File) {

    private val _reciters = MutableStateFlow(Loadable<Reciter>(loading = true))
    val reciters: StateFlow<Loadable<Reciter>> = _reciters

    private val _recordings = MutableStateFlow<Map<Int, Loadable<Track>>>(emptyMap())
    val recordings: StateFlow<Map<Int, Loadable<Track>>> = _recordings

    private val recitersLock = Mutex()
    private val recordingsLock = Mutex()

    fun reciter(id: Int): Reciter? = _reciters.value.items.firstOrNull { it.id == id }

    suspend fun loadReciters(force: Boolean = false) = recitersLock.withLock {
        val current = _reciters.value
        if (current.items.isNotEmpty() && !force && !current.failed) return@withLock
        _reciters.value = current.copy(loading = true, failed = false)
        load(
            file = File(folder, "reciters.json"),
            force = force,
            fetch = source::fetchReciters,
            parse = source::parseReciters
        ) { _reciters.value = it }
    }

    suspend fun loadRecordings(reciterId: Int, force: Boolean = false) {
        if (_reciters.value.items.isEmpty()) loadReciters()
        val reciter = reciter(reciterId)
        if (reciter == null) {
            put(reciterId, Loadable(failed = true))
            return
        }
        recordingsLock.withLock {
            val current = _recordings.value[reciterId] ?: Loadable()
            if (current.items.isNotEmpty() && !force && !current.failed) return@withLock
            put(reciterId, current.copy(loading = true, failed = false))
            load(
                file = File(folder, "recordings-$reciterId.json"),
                force = force,
                fetch = { source.fetchRecordings(reciterId) },
                parse = { source.parseRecordings(reciter, it) }
            ) { put(reciterId, it) }
        }
    }

    /** The recordings themselves, for callers that are about to play them. Empty if unreachable. */
    suspend fun recordingsOf(reciterId: Int): List<Track> {
        loadRecordings(reciterId)
        return _recordings.value[reciterId]?.items.orEmpty()
    }

    private fun put(id: Int, value: Loadable<Track>) {
        _recordings.value = _recordings.value + (id to value)
    }

    private suspend fun <T> load(
        file: File,
        force: Boolean,
        fetch: () -> String,
        parse: (String) -> List<T>,
        emit: (Loadable<T>) -> Unit
    ) = withContext(Dispatchers.IO) {
        val cached = try {
            if (file.exists()) parse(file.readText()) else emptyList()
        } catch (e: JSONException) {
            emptyList()
        } catch (e: IOException) {
            emptyList()
        }
        val fresh = System.currentTimeMillis() - file.lastModified() < MAX_AGE_MS
        if (cached.isNotEmpty() && fresh && !force) {
            emit(Loadable(cached))
            return@withContext
        }
        if (cached.isNotEmpty()) emit(Loadable(cached, loading = true))
        try {
            val body = fetch()
            val items = parse(body)
            if (items.isEmpty()) throw IOException("empty catalogue")
            folder.mkdirs()
            // Through a second file, so a write cut short cannot leave half a catalogue behind.
            val part = File(folder, file.name + ".part")
            part.writeText(body)
            if (!part.renameTo(file)) {
                file.writeText(body)
                part.delete()
            }
            emit(Loadable(items))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Offline, a bad status, or an answer that is not the JSON expected. An older copy is
            // still a good catalogue, so only having nothing at all counts as a failure.
            emit(Loadable(cached, failed = cached.isEmpty()))
        }
    }

    private companion object {
        const val MAX_AGE_MS = 24L * 60 * 60 * 1000
    }
}
