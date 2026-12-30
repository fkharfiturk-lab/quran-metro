package app.quranmetro.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.quranmetro.data.Download
import app.quranmetro.data.DownloadState
import app.quranmetro.data.Reciter
import app.quranmetro.data.Track
import app.quranmetro.data.asClock
import com.metrocompose.MetroButton
import com.metrocompose.MetroContextMenu
import com.metrocompose.MetroLight
import com.metrocompose.MetroProgressBar
import com.metrocompose.MetroProgressDots
import com.metrocompose.MetroRegular
import com.metrocompose.MetroSemilight
import com.metrocompose.MetroTheme
import com.metrocompose.metroContinuum
import com.metrocompose.metroTilt

/** The left gutter every MangoTile list row and header stands on. */
val Gutter = 24.dp

/** One-line Latin text, ending in an ellipsis rather than a cut letter. */
@Composable
fun Latin(
    text: String,
    size: TextUnit,
    modifier: Modifier = Modifier,
    color: Color = MetroTheme.colors.fg,
    font: FontFamily = MetroRegular,
    maxLines: Int = 1,
    align: TextAlign? = null
) {
    Text(
        text = text,
        modifier = modifier,
        color = color,
        fontFamily = font,
        fontSize = size,
        lineHeight = size * 1.25f,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        textAlign = align
    )
}

/**
 * MangoTile's `MetroPage` with three things it has no slot for: an Arabic heading, a continuum key
 * on the title, and the geometric ground. Same gutter, same small overline over a large light title.
 */
@Composable
fun QuranPage(
    overline: String,
    title: String,
    arabic: String? = null,
    continuum: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Box(Modifier.fillMaxSize().background(MetroTheme.colors.bg)) {
        PatternGround()
        Column(Modifier.fillMaxSize().statusBarsPadding().padding(top = 14.dp)) {
            Text(
                text = overline.uppercase(),
                color = MetroTheme.colors.fg,
                fontFamily = MetroSemilight,
                fontSize = 13.sp,
                letterSpacing = 2.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = Gutter)
            )
            val size = when {
                title.length <= 11 -> 54.sp
                title.length <= 18 -> 42.sp
                else -> 33.sp
            }
            Latin(
                title, size, font = MetroLight, maxLines = 2,
                modifier = Modifier
                    .padding(start = 22.dp, end = Gutter)
                    .then(if (continuum != null) Modifier.metroContinuum(continuum) else Modifier)
            )
            if (arabic != null) {
                Arabic(
                    arabic, 26.sp, color = MetroTheme.colors.accent,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = Gutter)
                )
                StarRule(Modifier.padding(horizontal = Gutter))
            }
            Spacer(Modifier.size(12.dp))
            content()
        }
    }
}

/** A flat tile with room for more than MangoTile's glyph and label; it tilts the same way. */
@Composable
fun QuranTile(
    color: Color,
    width: Dp,
    height: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier
            .size(width, height)
            .metroTilt(interaction)
            .background(color)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        content = content
    )
}

/** The common face: Arabic at the top right, its English at the bottom left. */
@Composable
fun BoxScope.TileFace(arabic: String, label: String, arabicSize: TextUnit = 22.sp) {
    Arabic(
        arabic, arabicSize, color = Palette.Ivory,
        modifier = Modifier.align(Alignment.TopEnd).padding(horizontal = 10.dp, vertical = 6.dp)
    )
    Latin(
        label, 15.sp, color = Palette.Ivory,
        modifier = Modifier.align(Alignment.BottomStart).padding(10.dp)
    )
}

@Composable
fun ReciterRow(reciter: Reciter, continuum: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = Gutter, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Latin(
                reciter.name, 23.sp,
                modifier = if (continuum) Modifier.metroContinuum("reciter-${reciter.id}") else Modifier
            )
            Latin(reciter.detail, 14.sp, color = MetroTheme.colors.subtle)
        }
        if (reciter.arabicName != null) {
            Arabic(
                reciter.arabicName, 15.sp, color = MetroTheme.colors.subtle,
                modifier = Modifier.padding(start = 12.dp).width(116.dp)
            )
        }
    }
}

/** What a held recording offers. */
class TrackActions(
    val isFavourite: (Track) -> Boolean,
    val download: (Track) -> Download?,
    val onPlayFromStart: (Track) -> Unit,
    val onPlayNext: (Track) -> Unit,
    val onFavourite: (Track) -> Unit,
    val onDownload: (Track) -> Unit,
    val onRemoveDownload: (Track) -> Unit
)

/**
 * One recording in a list. Tap plays; hold unrolls MangoTile's context menu. The hairline under it
 * is how far it has been listened to, and the accent marks the one that is playing.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrackRow(
    track: Track,
    current: Boolean,
    progress: Float,
    actions: TrackActions,
    modifier: Modifier = Modifier,
    showReciter: Boolean = false,
    onClick: () -> Unit
) {
    val colors = MetroTheme.colors
    val surah = track.surah
    val download = actions.download(track)
    var menu by remember { mutableStateOf(false) }

    MetroContextMenu(
        expanded = menu,
        items = listOf(
            "play from the beginning",
            "play next",
            if (actions.isFavourite(track)) "remove from favorites" else "add to favorites",
            when (download?.state) {
                null -> "download"
                DownloadState.Done -> "delete download"
                DownloadState.Failed -> "try the download again"
                else -> "cancel download"
            }
        ),
        onSelect = {
            menu = false
            when (it) {
                0 -> actions.onPlayFromStart(track)
                1 -> actions.onPlayNext(track)
                2 -> actions.onFavourite(track)
                else ->
                    if (download == null || download.state == DownloadState.Failed) {
                        actions.onDownload(track)
                    } else {
                        actions.onRemoveDownload(track)
                    }
            }
        },
        onDismiss = { menu = false },
        modifier = modifier
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .combinedClickable(onLongClick = { menu = true }, onClick = onClick)
                .padding(horizontal = Gutter, vertical = 7.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Latin(
                    "${surah.number}", 26.sp, font = MetroLight,
                    color = if (current) colors.accent else colors.dim,
                    modifier = Modifier.width(54.dp)
                )
                Column(Modifier.weight(1f)) {
                    Latin(surah.name, 22.sp, color = if (current) colors.accent else colors.fg)
                    Latin(
                        listOfNotNull(
                            if (showReciter) track.reciterName else surah.meaning.lowercase(),
                            track.durationMs.takeIf { it > 0 }?.asClock(),
                            when (download?.state) {
                                null -> null
                                DownloadState.Done -> "offline"
                                DownloadState.Failed -> "download failed"
                                DownloadState.Waiting -> "waiting"
                                DownloadState.Running -> "${(download.progress * 100).toInt()}%"
                            }
                        ).joinToString("  ·  "),
                        14.sp, color = colors.subtle
                    )
                }
                Arabic(
                    surah.arabic, 23.sp,
                    color = if (current) colors.accent else colors.fg,
                    modifier = Modifier.padding(start = 12.dp)
                )
            }
            if (download?.state == DownloadState.Running) {
                MetroProgressBar(download.progress, Modifier.padding(start = 54.dp, top = 5.dp), height = 2.dp)
            } else if (progress > 0.01f) {
                MetroProgressBar(
                    progress, Modifier.padding(start = 54.dp, top = 5.dp),
                    color = colors.accent, trackColor = colors.dim.copy(alpha = 0.35f), height = 1.dp
                )
            }
        }
    }
}

/** What stands in for a list that is not there yet, or could not be fetched. */
@Composable
fun LoadingOrRetry(loading: Boolean, message: String, onRetry: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 20.dp)) {
        if (loading) {
            MetroProgressDots(Modifier.fillMaxWidth())
        } else {
            Latin(
                message, 18.sp, color = MetroTheme.colors.subtle, maxLines = 6,
                modifier = Modifier.padding(horizontal = Gutter)
            )
            MetroButton("try again", Modifier.padding(start = Gutter, top = 18.dp), onClick = onRetry)
        }
    }
}
