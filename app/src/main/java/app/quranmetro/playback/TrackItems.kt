package app.quranmetro.playback

import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import app.quranmetro.R
import app.quranmetro.data.Track
import org.json.JSONException
import org.json.JSONObject

private const val TRACK = "app.quranmetro.TRACK"

/**
 * A [Track] as the player sees it. The whole track rides along in the extras, so whatever is
 * playing can be shown again without asking the catalogue about it.
 *
 * The address goes in the request metadata: a controller's `uri` is dropped on its way to the
 * session, by design, and [PlaybackService] is what turns the request into something playable.
 */
fun Track.toMediaItem(context: Context): MediaItem = MediaItem.Builder()
    .setMediaId(key)
    .setRequestMetadata(
        MediaItem.RequestMetadata.Builder().setMediaUri(Uri.parse(url)).build()
    )
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle("${surah.name}  ·  ${surah.arabic}")
            .setArtist(reciterName)
            .setAlbumTitle("Quran")
            .setTrackNumber(surahNumber)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .setArtworkUri(
                Uri.parse("android.resource://${context.packageName}/${R.drawable.recitation_artwork}")
            )
            .setExtras(Bundle().apply { putString(TRACK, toJson().toString()) })
            .build()
    )
    .build()

fun MediaItem.toTrack(): Track? = try {
    mediaMetadata.extras?.getString(TRACK)?.let { Track.fromJson(JSONObject(it)) }
} catch (e: JSONException) {
    null
}
