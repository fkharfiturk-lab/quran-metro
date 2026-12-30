package app.quranmetro.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.LocaleList
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import app.quranmetro.R
import app.quranmetro.data.Settings
import com.metrocompose.LocalMetroColors
import com.metrocompose.MetroTheme
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

// ---- colour -------------------------------------------------------------------------------------

object Palette {
    val Midnight = Color(0xFF0B1622)
    val Ivory = Color(0xFFF6F0E2)
    val Ink = Color(0xFF14222E)

    val Navy = Color(0xFF1D3A5A)
    val Teal = Color(0xFF0F5257)
    val Turquoise = Color(0xFF2B7F80)
    val Emerald = Color(0xFF1E6A4C)
    val Gold = Color(0xFFD2B26E)

    /** Tile colours, all dark enough for ivory text. */
    val Tiles = listOf(Teal, Navy, Emerald, Turquoise)
}

/** An accent in two weights: bright enough on midnight, deep enough on ivory. */
data class Accent(val name: String, val onDark: Color, val onLight: Color)

val Accents = listOf(
    Accent("turquoise", Color(0xFF57B5B1), Color(0xFF1F7374)),
    Accent("emerald", Color(0xFF58B88C), Color(0xFF1E6A4C)),
    Accent("gold", Color(0xFFD2B26E), Color(0xFF80601A)),
    Accent("sky", Color(0xFF7DB2DE), Color(0xFF245C8C))
)

/** Whether the geometric background is wanted (a setting). */
val LocalPatterns = staticCompositionLocalOf { true }

/**
 * MangoTile's theme over this app's two grounds. The kit derives pure white or black text from a
 * custom background; here the text is warm ivory on midnight and ink on ivory instead, set through
 * the same local every MangoTile component reads.
 */
@Composable
fun QuranTheme(settings: Settings, content: @Composable () -> Unit) {
    val dark = settings.dark
    val accent = Accents.getOrElse(settings.accent) { Accents[0] }
    MetroTheme(
        accent = if (dark) accent.onDark else accent.onLight,
        dark = dark,
        background = if (dark) Palette.Midnight else Palette.Ivory
    ) {
        val colors = MetroTheme.colors.copy(
            fg = if (dark) Palette.Ivory else Palette.Ink,
            subtle = if (dark) Color(0xFF9DB0BA) else Color(0xFF55636B),
            dim = if (dark) Color(0xFF5F7380) else Color(0xFF8C8F86)
        )
        CompositionLocalProvider(
            LocalMetroColors provides colors,
            LocalPatterns provides settings.patterns,
            // Panorama, pivots and transport all run left to right, as they did on the phone in
            // every language of this UI. Arabic text sets its own direction in [Arabic].
            LocalLayoutDirection provides LayoutDirection.Ltr,
            content = content
        )
    }
}

// ---- Arabic type --------------------------------------------------------------------------------

val Kufi = FontFamily(
    Font(R.font.noto_kufi_arabic_light, FontWeight.Light),
    Font(R.font.noto_kufi_arabic_regular, FontWeight.Normal),
    Font(R.font.noto_kufi_arabic_semibold, FontWeight.SemiBold)
)

/**
 * Arabic text: Noto Kufi, shaped and ordered right to left whatever surrounds it. [align] is
 * physical (`Left`/`Right`), because the page around it runs left to right.
 */
@Composable
fun Arabic(
    text: String,
    size: TextUnit,
    modifier: Modifier = Modifier,
    color: Color = MetroTheme.colors.fg,
    weight: FontWeight = FontWeight.Normal,
    align: TextAlign = TextAlign.Right,
    maxLines: Int = 1
) {
    Text(
        text = text,
        modifier = modifier,
        color = color,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        style = TextStyle(
            fontFamily = Kufi,
            fontWeight = weight,
            fontSize = size,
            // Kufi's dots and descenders need more room than Selawik's.
            lineHeight = size * 1.6f,
            textAlign = align,
            textDirection = TextDirection.Rtl,
            localeList = LocaleList("ar")
        )
    )
}

// ---- geometry -----------------------------------------------------------------------------------

/** Inner radius of the khatam: where the sides of its two overlaid squares cross. */
private val Khatam = (cos(PI / 4) / cos(PI / 8)).toFloat()

/** The eight-pointed star — two squares, one turned 45° — that everything here is drawn from. */
fun khatam(center: Offset, radius: Float, turn: Float = 0f): Path = Path().apply {
    for (i in 0 until 16) {
        val r = if (i % 2 == 0) radius else radius * Khatam
        val a = turn + i * PI.toFloat() / 8f
        val x = center.x + r * cos(a)
        val y = center.y + r * sin(a)
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

/**
 * Stars set point to point, which leaves the old star-and-cross tiling between them. The cell is
 * nudged so a whole number of them spans the width: the panorama draws its backdrop twice side by
 * side, and this is what keeps the join from showing.
 */
private fun DrawScope.starsAndCrosses(color: Color, target: Float, stroke: Float) {
    val across = (size.width / target).roundToInt().coerceAtLeast(1)
    val cell = size.width / across
    val down = (size.height / cell).toInt() + 1
    for (row in 0..down) for (column in 0..across) {
        drawPath(
            khatam(Offset(column * cell, row * cell), cell / 2f),
            color, style = Stroke(stroke)
        )
    }
}

/** The page ground: barely there, and absent when the setting is off. */
@Composable
fun PatternGround(modifier: Modifier = Modifier) {
    if (!LocalPatterns.current) return
    val color = MetroTheme.colors.accent.copy(alpha = 0.075f)
    Canvas(modifier.fillMaxSize().clipToBounds()) {
        starsAndCrosses(color, target = 132.dp.toPx(), stroke = 1.dp.toPx())
    }
}

/** A hairline broken by one small star: used once per page, under an Arabic heading. */
@Composable
fun StarRule(modifier: Modifier = Modifier) {
    val line = MetroTheme.colors.dim.copy(alpha = 0.6f)
    val star = MetroTheme.colors.accent
    Canvas(modifier.fillMaxWidth().height(14.dp)) {
        val r = 6.dp.toPx()
        val y = size.height / 2
        val x = size.width - r
        drawLine(line, Offset(0f, y), Offset(x - r * 2, y), 1.dp.toPx())
        drawPath(khatam(Offset(x, y), r), star, style = Stroke(1.dp.toPx()))
    }
}

/**
 * The cover a recording has instead of a photograph. Flat colour, nested stars, and the surah's
 * Arabic name in the clearing: the surah number picks the colour, the number of rings and their
 * turn, so each keeps the same recognisable face everywhere in the app.
 */
@Composable
fun SurahArtwork(
    surahNumber: Int,
    arabic: String?,
    size: Dp,
    modifier: Modifier = Modifier,
    textSize: TextUnit = TextUnit.Unspecified
) {
    val ground = Palette.Tiles[surahNumber.mod(Palette.Tiles.size)]
    Box(modifier.size(size).background(ground), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().clipToBounds()) {
            val c = Offset(this.size.width / 2, this.size.height / 2)
            val half = this.size.minDimension / 2
            val fine = (this.size.minDimension / 260f).coerceAtLeast(1f)
            if (arabic == null) {
                // List-sized: one star is all that survives at 46dp.
                drawPath(khatam(c, half * 0.72f), Palette.Ivory, style = Stroke(fine * 1.6f))
                drawPath(khatam(c, half * 0.36f), Palette.Gold, style = Stroke(fine * 1.4f))
                return@Canvas
            }
            val rings = 3 + surahNumber % 3
            val turn = if (surahNumber % 2 == 0) (PI / 8).toFloat() else 0f
            starsAndCrosses(Palette.Ivory.copy(alpha = 0.07f), this.size.width / 4, fine)
            for (i in 0 until rings) {
                val r = half * (1.12f - i * 0.36f / rings)
                drawPath(
                    khatam(c, r, if (i % 2 == 0) turn else 0f),
                    Palette.Ivory.copy(alpha = 0.16f + 0.06f * i),
                    style = Stroke(fine)
                )
            }
            val clearing = khatam(c, half * 0.74f)
            drawPath(clearing, ground)
            drawPath(clearing, Palette.Gold, style = Stroke(fine * 1.6f))
        }
        if (arabic != null) {
            Arabic(
                arabic,
                size = textSize,
                color = Palette.Ivory,
                align = TextAlign.Center,
                maxLines = 2,
                modifier = Modifier.padding(horizontal = size * 0.2f)
            )
        }
    }
}
