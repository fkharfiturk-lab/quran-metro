package app.quranmetro.playback

import android.content.ComponentName
import android.content.Context
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import app.quranmetro.data.Track
import app.quranmetro.data.UserStore
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

data class PlayerState(
    val track: Track? = null,
    val next: Track? = null,
    val isPlaying: Boolean = false,
    /** Meant to be playing: true while buffering too, and what the play button shows. */
    val wantsToPlay: Boolean = false,
    val buffering: Boolean = false,
    /** A sentence for the listener, or null. */
    val error: String? = null,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val shuffle: Boolean = false
)

data class PlayerPosition(val positionMs: Long = 0, val bufferedMs: Long = 0, val durationMs: Long = 0)

/** The UI's end of the session: every button is a call here, everything shown is read from here. */
class PlayerConnection(
    private val context: Context,
    private val store: UserStore,
    private val scope: CoroutineScope
) {
    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state

    private val _position = MutableStateFlow(PlayerPosition())
    val position: StateFlow<PlayerPosition> = _position

    private var future: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var ticker: Job? = null

    /** What was asked for before the session answered. */
    private val pending = ArrayDeque<(MediaController) -> Unit>()

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = refresh()
    }

    /** From `onStart`; [disconnect] from `onStop`. Playback does not depend on either. */
    fun connect() {
        if (future != null) return
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val building = MediaController.Builder(context, token).buildAsync()
        future = building
        building.addListener({
            if (future === building) {
                val ready = try {
                    building.get()
                } catch (e: Exception) {
                    null
                }
                if (ready == null) future = null else attach(ready)
            }
        }, ContextCompat.getMainExecutor(context))
    }

    fun disconnect() {
        ticker?.cancel()
        controller?.removeListener(listener)
        controller = null
        future?.let { MediaController.releaseFuture(it) }
        future = null
    }

    private fun attach(ready: MediaController) {
        controller = ready
        ready.addListener(listener)
        if (ready.mediaItemCount == 0) {
            // Put back what was playing last time: loaded and paused, not prepared, so nothing is
            // streamed until it is asked for.
            store.savedQueue()?.let { saved ->
                ready.setMediaItems(
                    saved.tracks.map { it.toMediaItem(context) }, saved.index, saved.positionMs
                )
            }
        }
        while (pending.isNotEmpty()) pending.removeFirst()(ready)
        refresh()
        ticker = scope.launch {
            while (true) {
                refreshPosition()
                delay(500)
            }
        }
    }

    private fun withController(action: (MediaController) -> Unit) {
        val now = controller
        if (now != null) {
            action(now)
        } else {
            pending.addLast(action)
            connect()
        }
    }

    /**
     * Replaces the queue with [tracks] and starts at [index] — from where the listener left that
     * recording, unless [fromStart].
     */
    fun play(tracks: List<Track>, index: Int, fromStart: Boolean = false) {
        val track = tracks.getOrNull(index) ?: return
        val from = if (fromStart) 0L else store.resumePosition(track)
        withController { c ->
            c.setMediaItems(tracks.map { it.toMediaItem(context) }, index, from)
            c.prepare()
            c.play()
        }
    }

    fun playShuffled(tracks: List<Track>) {
        if (tracks.isEmpty()) return
        withController { it.shuffleModeEnabled = true }
        play(tracks, tracks.indices.random(), fromStart = true)
    }

    fun togglePlay() = withController { c ->
        val busy = c.playbackState == Player.STATE_BUFFERING || c.playbackState == Player.STATE_READY
        when {
            c.playWhenReady && busy && c.playerError == null -> c.pause()
            else -> {
                if (c.playbackState == Player.STATE_ENDED) c.seekToDefaultPosition(0)
                // Idle after a restored queue or an error; preparing is also the retry.
                if (c.playbackState == Player.STATE_IDLE) c.prepare()
                c.play()
            }
        }
    }

    /** The button: back to the start of this surah first, then to the one before. */
    fun previous() = skip { it.seekToPrevious() }
    /** The swipe: always the surah before. */
    fun previousSurah() = skip { it.seekToPreviousMediaItem() }
    fun next() = skip { it.seekToNextMediaItem() }

    private fun skip(move: (MediaController) -> Unit) = withController { c ->
        move(c)
        // A surah that failed must not strand the queue: moving on tries the next one.
        if (c.playbackState == Player.STATE_IDLE && c.playWhenReady) c.prepare()
    }

    fun seekTo(positionMs: Long) = withController {
        it.seekTo(positionMs)
        refreshPosition()
    }

    fun toggleShuffle() = withController { it.shuffleModeEnabled = !it.shuffleModeEnabled }

    /** Off, all, one — the order the phone cycled through. */
    fun cycleRepeat() = withController {
        it.repeatMode = when (it.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun playNext(track: Track) = withController { c ->
        if (c.mediaItemCount == 0) {
            c.setMediaItem(track.toMediaItem(context))
            c.prepare()
        } else {
            c.addMediaItem(c.currentMediaItemIndex + 1, track.toMediaItem(context))
        }
    }

    private fun refresh() {
        val c = controller ?: return
        val next = c.nextMediaItemIndex
        _state.value = PlayerState(
            track = c.currentMediaItem?.toTrack(),
            next = if (next == C.INDEX_UNSET || next >= c.mediaItemCount) null
            else c.getMediaItemAt(next).toTrack(),
            isPlaying = c.isPlaying,
            wantsToPlay = c.playWhenReady && c.playerError == null &&
                c.playbackState != Player.STATE_ENDED && c.playbackState != Player.STATE_IDLE,
            buffering = c.playWhenReady && c.playbackState == Player.STATE_BUFFERING,
            error = c.playerError?.let(::explain),
            repeatMode = c.repeatMode,
            shuffle = c.shuffleModeEnabled
        )
        refreshPosition()
    }

    private fun refreshPosition() {
        val c = controller ?: return
        val known = c.duration
        _position.value = PlayerPosition(
            positionMs = c.currentPosition.coerceAtLeast(0L),
            bufferedMs = c.bufferedPosition.coerceAtLeast(0L),
            // Before the file is open, the catalogue's figure stands in for the player's.
            durationMs = if (known != C.TIME_UNSET && known > 0) known
            else c.currentMediaItem?.toTrack()?.durationMs ?: 0L
        )
    }

    private fun explain(error: PlaybackException): String = when (error.errorCode) {
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT ->
            "No connection. Playback resumes when you are back online."
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ->
            "This recording is not available right now. Tap play to try again, or skip it."
        else -> "This recording could not be played. Tap play to try again."
    }
}
