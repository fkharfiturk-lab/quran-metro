package app.quranmetro.data

import android.app.DownloadManager
import android.content.Context
import android.database.Cursor
import android.net.Uri
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class DownloadState { Waiting, Running, Done, Failed }

data class Download(
    val track: Track,
    /** Android's own id for the transfer. */
    val id: Long,
    val state: DownloadState,
    val progress: Float = 0f
)

/**
 * Offline copies, transferred by Android's DownloadManager: it carries on after the app is closed,
 * waits for Wi-Fi, resumes a dropped connection and shows its own notification.
 *
 * Files land in the app's own storage as `recitations/<reciter>/<surah>.mp3`, for example
 * `recitations/badr-al-turki-167/002-al-baqarah.mp3`, and leave with the app.
 */
class DownloadRepository(
    private val context: Context,
    private val store: UserStore,
    private val scope: CoroutineScope
) {
    private val manager = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
    private var watcher: Job? = null

    private val _downloads = MutableStateFlow(store.readDownloads())
    val downloads: StateFlow<List<Download>> = _downloads

    init {
        watch()
    }

    private fun relativePath(track: Track): String {
        val surah = track.surah
        return "recitations/${slug(track.reciterName)}-${track.reciterId}/" +
            "%03d-%s.mp3".format(Locale.ROOT, surah.number, slug(surah.name))
    }

    private fun slug(text: String): String =
        text.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "x" }

    private fun fileOf(track: Track): File? =
        context.getExternalFilesDir(null)?.let { File(it, relativePath(track)) }

    /** The finished file, or null — a transfer in progress is never offered to the player. */
    fun localFile(track: Track): File? {
        val done = _downloads.value.any { it.track.key == track.key && it.state == DownloadState.Done }
        return if (done) fileOf(track)?.takeIf { it.length() > 0 } else null
    }

    fun start(tracks: List<Track>) {
        val known = _downloads.value
            .filter { it.state != DownloadState.Failed }
            .map { it.track.key }.toSet()
        val added = tracks.filter { it.key !in known }.mapNotNull { track ->
            val file = fileOf(track) ?: return@mapNotNull null
            file.parentFile?.mkdirs()
            file.delete() // DownloadManager would otherwise write "001-1.mp3" beside a leftover
            val request = DownloadManager.Request(Uri.parse(track.url))
                .setTitle("${track.surah.name} — ${track.reciterName}")
                .setDescription("Quran")
                .setMimeType("audio/mpeg")
                .setAllowedOverMetered(!store.settings.value.wifiOnlyDownloads)
                .setAllowedOverRoaming(false)
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
                .addRequestHeader("User-Agent", QuranicAudioSource.USER_AGENT)
                .setDestinationUri(Uri.fromFile(file))
            Download(track, manager.enqueue(request), DownloadState.Waiting)
        }
        if (added.isEmpty()) return
        val keys = added.map { it.track.key }.toSet()
        publish(_downloads.value.filterNot { it.track.key in keys } + added)
        watch()
    }

    /** Cancels it if it is running, deletes it if it is finished. */
    fun remove(track: Track) {
        val entry = _downloads.value.firstOrNull { it.track.key == track.key } ?: return
        manager.remove(entry.id)
        fileOf(track)?.delete()
        publish(_downloads.value.filterNot { it.track.key == track.key })
    }

    private fun publish(list: List<Download>) {
        _downloads.value = list
        store.writeDownloads(list)
    }

    /** Polls while anything is unfinished; DownloadManager reports progress no other way. */
    private fun watch() {
        if (watcher?.isActive == true) return
        watcher = scope.launch {
            while (true) {
                val pending = _downloads.value.filter {
                    it.state == DownloadState.Waiting || it.state == DownloadState.Running
                }
                if (pending.isEmpty()) break
                val seen = withContext(Dispatchers.IO) { query(pending.map { it.id }) }
                val asked = pending.map { it.id }.toSet()
                val before = _downloads.value
                val after = before.map { d ->
                    if (d.id !in asked) d
                    // No row means it was cancelled from the notification or the Downloads app.
                    else seen[d.id]?.let { d.copy(state = it.first, progress = it.second) }
                        ?: d.copy(state = DownloadState.Failed)
                }
                if (after.map { it.state } != before.map { it.state }) publish(after)
                else _downloads.value = after
                delay(1000)
            }
        }
    }

    private fun query(ids: List<Long>): Map<Long, Pair<DownloadState, Float>> {
        val result = HashMap<Long, Pair<DownloadState, Float>>()
        manager.query(DownloadManager.Query().setFilterById(*ids.toLongArray()))?.use { c: Cursor ->
            val id = c.getColumnIndexOrThrow(DownloadManager.COLUMN_ID)
            val status = c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)
            val done = c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
            val total = c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
            while (c.moveToNext()) {
                val size = c.getLong(total)
                val fraction =
                    if (size > 0) (c.getLong(done).toFloat() / size).coerceIn(0f, 1f) else 0f
                val state = when (c.getInt(status)) {
                    DownloadManager.STATUS_SUCCESSFUL -> DownloadState.Done
                    DownloadManager.STATUS_FAILED -> DownloadState.Failed
                    DownloadManager.STATUS_RUNNING -> DownloadState.Running
                    else -> DownloadState.Waiting // pending, or paused until there is Wi-Fi
                }
                result[c.getLong(id)] = state to fraction
            }
        }
        return result
    }
}
