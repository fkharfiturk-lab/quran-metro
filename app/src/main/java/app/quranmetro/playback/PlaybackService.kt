package app.quranmetro.playback

import android.app.PendingIntent
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import app.quranmetro.MainActivity
import app.quranmetro.QuranApplication
import app.quranmetro.R
import app.quranmetro.data.QuranicAudioSource
import app.quranmetro.data.Track
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/**
 * The player itself. It lives in a media session service, which is what gives the app background
 * playback, the notification, lock-screen controls and headset or Bluetooth buttons: they are all
 * controllers of this one session, and so is the app's own UI ([PlayerConnection]).
 */
class PlaybackService : MediaSessionService() {

    private lateinit var player: ExoPlayer
    private lateinit var session: MediaSession
    private val app get() = application as QuranApplication
    private val main = Handler(Looper.getMainLooper())

    /** Playback stopped because the network did; pick it up again when there is one. */
    private var waitingForNetwork = false

    /** The recording that has sounded since the service started, if it is still the current one. */
    private var heard: String? = null

    private val network = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            main.post {
                if (waitingForNetwork) {
                    waitingForNetwork = false
                    player.prepare() // playWhenReady is untouched, so this resumes where it was
                }
            }
        }
    }

    /** Positions are saved as they pass, not on the way out: a killed process gets no way out. */
    private val saver = object : Runnable {
        override fun run() {
            savePlace()
            main.postDelayed(this, SAVE_EVERY_MS)
        }
    }

    private val listener = object : Player.Listener {

        override fun onTimelineChanged(timeline: Timeline, reason: Int) {
            if (reason != Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED || timeline.isEmpty) return
            app.store.saveQueue(
                (0 until player.mediaItemCount).mapNotNull { player.getMediaItemAt(it).toTrack() }
            )
            savePlace()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = savePlace()

        override fun onPositionDiscontinuity(
            oldPosition: Player.PositionInfo,
            newPosition: Player.PositionInfo,
            reason: Int
        ) {
            // Leaving one recitation for another: note how far the first one got.
            if (oldPosition.mediaItem?.mediaId == newPosition.mediaItem?.mediaId) return
            val track = oldPosition.mediaItem?.toTrack() ?: return
            if (oldPosition.positionMs > 0) app.store.record(track, oldPosition.positionMs)
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            main.removeCallbacks(saver)
            savePlace()
            if (isPlaying) main.postDelayed(saver, SAVE_EVERY_MS)
        }

        override fun onPlayerError(error: PlaybackException) {
            waitingForNetwork = when (error.errorCode) {
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> true
                else -> false
            }
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            app.store.repeatMode = repeatMode
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            app.store.shuffle = shuffleModeEnabled
        }
    }

    override fun onCreate() {
        super.onCreate()

        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(QuranicAudioSource.USER_AGENT)
            .setAllowCrossProtocolRedirects(false)
        val sources = DefaultMediaSourceFactory(DefaultDataSource.Factory(this, http))
            // Six tries with a growing pause rides out a lift or a tunnel before giving up.
            .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(6))

        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(sources)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    // Speech, not music: recitation pauses for a spoken direction or a message
                    // instead of carrying on quietly underneath it.
                    .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                    .build(),
                /* handleAudioFocus = */ true
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        player.repeatMode = app.store.repeatMode
        player.shuffleModeEnabled = app.store.shuffle
        player.addListener(listener)

        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).putExtra(MainActivity.EXTRA_PLAYER, true),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        session = MediaSession.Builder(this, player)
            .setSessionActivity(open)
            .setCallback(Callback())
            .build()

        setMediaNotificationProvider(
            DefaultMediaNotificationProvider.Builder(this).build().apply {
                setSmallIcon(R.drawable.ic_notification)
            }
        )
        getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(network)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession = session

    override fun onDestroy() {
        savePlace()
        main.removeCallbacksAndMessages(null)
        getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(network)
        player.removeListener(listener)
        session.release()
        player.release()
        super.onDestroy()
    }

    private fun savePlace() {
        val track = player.currentMediaItem?.toTrack() ?: return
        val position = player.currentPosition.coerceAtLeast(0L)
        app.store.savePlace(player.currentMediaItemIndex, position)
        // Only what has actually been listened to is history; a queue put back on launch is not.
        if (player.isPlaying) heard = track.key
        if (heard == track.key) {
            val length = player.duration
            app.store.record(
                if (length != C.TIME_UNSET && length > 0) track.copy(durationMs = length) else track,
                position
            )
        }
    }

    private inner class Callback : MediaSession.Callback {

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>
        ): ListenableFuture<MutableList<MediaItem>> {
            // The service is exported so the system can control it; choosing what plays is ours.
            if (controller.packageName != packageName) {
                return Futures.immediateFailedFuture(SecurityException("not this app"))
            }
            return Futures.immediateFuture(mediaItems.mapNotNull(::playable).toMutableList())
        }

        /** A headset button, or the system's resume card, when nothing is loaded. */
        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val saved = app.store.savedQueue()
                ?: return Futures.immediateFailedFuture(IllegalStateException("nothing to resume"))
            return Futures.immediateFuture(
                MediaSession.MediaItemsWithStartPosition(
                    saved.tracks.map { withAddress(it.toMediaItem(this@PlaybackService), it) },
                    saved.index,
                    saved.positionMs
                )
            )
        }

        private fun playable(item: MediaItem): MediaItem? =
            item.toTrack()?.let { withAddress(item, it) }
    }

    /** The downloaded file if there is one, the stream otherwise. */
    private fun withAddress(item: MediaItem, track: Track): MediaItem {
        val file = app.downloads.localFile(track)
        return item.buildUpon()
            .setUri(if (file != null) Uri.fromFile(file) else Uri.parse(track.url))
            .build()
    }

    private companion object {
        const val SAVE_EVERY_MS = 5_000L
    }
}
