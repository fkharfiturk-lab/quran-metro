package app.quranmetro.data

import org.json.JSONObject

/** The groups QuranicAudio files its collections under (`/api/sections`). */
enum class Section(val id: Int, val label: String) {
    Recitations(1, "recitations"),
    Taraweeh(2, "haramain taraweeh"),
    Riwayat(3, "non-hafs riwayat"),
    Translations(4, "with translation"),
    Other(0, "other");

    companion object {
        fun of(id: Int): Section = entries.firstOrNull { it.id == id } ?: Other
    }
}

/**
 * One collection in the catalogue. A reciter with three recorded khatmas is three of these, which
 * is how the site lists them.
 */
data class Reciter(
    val id: Int,
    /** The name without its bracketed tag: "AbdulBaset AbdulSamad". */
    val name: String,
    /** What the brackets said — "Warsh", "Mujawwad", "Taraweeh" — or null when they said nothing. */
    val style: String?,
    val arabicName: String?,
    /** Folder on the audio host, always ending in a slash. Differs per reciter; never derived. */
    val path: String,
    val section: Section,
    val about: String?
) {
    /** One quiet line under the name. States a style only when the catalogue does. */
    val detail: String
        get() = listOfNotNull(style?.lowercase(), section.label).joinToString("  ·  ")
}

/** One surah by one reciter: everything needed to play, list or resume it without the catalogue. */
data class Track(
    val reciterId: Int,
    val reciterName: String,
    val reciterArabic: String?,
    val surahNumber: Int,
    val url: String,
    val durationMs: Long
) {
    val key: String get() = "$reciterId:$surahNumber"
    val surah: Surah get() = Surahs[surahNumber]

    fun toJson(): JSONObject = JSONObject()
        .put("reciterId", reciterId)
        .put("reciterName", reciterName)
        .put("reciterArabic", reciterArabic ?: "")
        .put("surah", surahNumber)
        .put("url", url)
        .put("durationMs", durationMs)

    companion object {
        /** Null rather than an exception for anything malformed, so one bad row cannot lose a list. */
        fun fromJson(json: JSONObject): Track? {
            val surah = json.optInt("surah")
            val url = json.optString("url")
            if (surah !in 1..114 || !url.startsWith("https://")) return null
            return Track(
                reciterId = json.optInt("reciterId"),
                reciterName = json.optString("reciterName"),
                reciterArabic = json.optString("reciterArabic").ifBlank { null },
                surahNumber = surah,
                url = url,
                durationMs = json.optLong("durationMs")
            )
        }
    }
}

data class HistoryEntry(val track: Track, val positionMs: Long, val playedAt: Long) {
    /** 0..1, or 0 when the length is unknown. */
    val progress: Float
        get() = if (track.durationMs > 0) {
            (positionMs.toFloat() / track.durationMs).coerceIn(0f, 1f)
        } else 0f

    /** Worth resuming: past the opening seconds and not already at the end. */
    val resumable: Boolean
        get() = positionMs > 10_000 &&
            (track.durationMs <= 0 || positionMs < track.durationMs - 10_000)
}

/** "2:04:13", "39:05", "0:39". */
fun Long.asClock(): String {
    val total = (this / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = total % 3600 / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(java.util.Locale.ROOT, h, m, s)
    else "%d:%02d".format(java.util.Locale.ROOT, m, s)
}
