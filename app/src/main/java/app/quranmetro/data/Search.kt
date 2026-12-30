package app.quranmetro.data

/**
 * Search as people type it. Latin ignores case, hyphens, apostrophes and spaces ("al baqara" finds
 * Al-Baqarah); Arabic ignores vowel marks and the letters commonly typed for one another.
 */
object Search {

    fun normalise(text: String): String = buildString {
        for (c in text.lowercase()) {
            when (c) {
                'أ', 'إ', 'آ', 'ٱ' -> append('ا')
                'ى', 'ئ' -> append('ي')
                'ؤ' -> append('و')
                'ة' -> append('ه')
                'ء' -> Unit
                in '٠'..'٩' -> append('0' + (c - '٠'))
                else -> if (c.isLetterOrDigit() && c != 'ـ') append(c)
            }
        }
    }

    fun matches(query: String, vararg fields: String?): Boolean {
        val q = normalise(query)
        return q.isEmpty() || fields.any { it != null && normalise(it).contains(q) }
    }

    /** A number means the surah with that number, not every surah whose number contains it. */
    fun surah(query: String, surah: Surah): Boolean {
        val q = normalise(query)
        q.toIntOrNull()?.let { return surah.number == it }
        return matches(q, surah.name, surah.arabic, surah.meaning)
    }

    fun reciter(query: String, reciter: Reciter): Boolean =
        matches(query, reciter.name, reciter.style, reciter.arabicName, reciter.section.label)
}
