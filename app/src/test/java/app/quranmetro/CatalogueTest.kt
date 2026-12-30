package app.quranmetro

import app.quranmetro.data.CatalogueRepository
import app.quranmetro.data.CatalogueSource
import app.quranmetro.data.HistoryEntry
import app.quranmetro.data.QuranicAudioSource
import app.quranmetro.data.Reciter
import app.quranmetro.data.Search
import app.quranmetro.data.Section
import app.quranmetro.data.Surahs
import app.quranmetro.data.Track
import app.quranmetro.data.asClock
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The shapes below are QuranicAudio's own, trimmed. */
class CatalogueTest {

    private val source = QuranicAudioSource()

    private val qaris = """[
      {"id":167,"name":"Badr Al Turki","arabic_name":null,"relative_path":"badr_al_turki/mp3/",
       "file_formats":"mp3","section_id":1,"home":1,"description":null},
      {"id":54,"name":"AbdulBaset AbdulSamad [Warsh]","arabic_name":"عبد الباسط عبد الصمد - ورش",
       "relative_path":"abdulbaset_warsh/","file_formats":"mp3","section_id":3,"home":1,
       "description":"This is <a href=\\\"http://quranicaudio.com/quran/1\\\">live</a> &amp; whole"},
      {"id":9,"name":"","relative_path":"x/","section_id":1},
      {"id":10,"name":"No folder","relative_path":null,"section_id":1}
    ]"""

    private val files = """[
      {"id":26098,"qari_id":167,"surah_id":2,"file_name":"002.mp3","extension":"mp3",
       "format":{"size":119257260,"bit_rate":128010,"duration":7452.968}},
      {"id":26097,"qari_id":167,"surah_id":1,"file_name":"001.mp3","extension":"mp3",
       "format":{"size":638892,"bit_rate":129988,"duration":39.32}},
      {"id":1,"qari_id":167,"surah_id":1,"file_name":"001.mp3","format":null},
      {"id":2,"qari_id":167,"surah_id":0,"file_name":"intro.mp3"},
      {"id":3,"qari_id":167,"surah_id":3,"file_name":null},
      {"id":4,"qari_id":167,"surah_id":114,"file_name":"114.mp3"}
    ]"""

    @Test fun readsReciters() {
        val list = source.parseReciters(qaris)
        assertEquals(listOf(167, 54), list.map { it.id })
        assertEquals("بدر التركي", list[0].arabicName)
        assertNull(list[0].style)
        assertNull(list[0].about)
        assertEquals("AbdulBaset AbdulSamad", list[1].name)
        assertEquals("Warsh", list[1].style)
        assertEquals(Section.Riwayat, list[1].section)
        assertFalse(list[1].about!!.contains("<"))
        assertTrue(list[1].about!!.endsWith("live & whole"))
    }

    @Test fun buildsAddressesOnlyFromListedFiles() {
        val badr = source.parseReciters(qaris).first()
        val tracks = source.parseRecordings(badr, files)
        assertEquals(listOf(1, 2, 114), tracks.map { it.surahNumber })
        assertEquals("https://download.quranicaudio.com/quran/badr_al_turki/mp3/001.mp3", tracks[0].url)
        assertEquals(39_320L, tracks[0].durationMs)
        assertEquals("2:04:12", tracks[1].durationMs.asClock())
        assertEquals(0L, tracks[2].durationMs)
    }

    @Test fun tracksSurviveStorage() {
        val badr = source.parseReciters(qaris).first()
        source.parseRecordings(badr, files).forEach { assertEquals(it, Track.fromJson(it.toJson())) }
    }

    @Test fun surahTableIsWhole() {
        assertEquals(114, Surahs.all.size)
        assertEquals((1..114).toList(), Surahs.all.map { it.number })
        assertEquals(6236, Surahs.all.sumOf { it.ayahs })
    }

    @Test fun searchForgivesSpelling() {
        fun find(q: String) = Surahs.all.filter { Search.surah(q, it) }.map { it.number }
        assertTrue(2 in find("al baqara"))
        assertEquals(listOf(2), find("٢"))
        assertEquals(listOf(36), find("36"))
        assertTrue(3 in find("ال عمران"))
        assertTrue(56 in find("الواقعه"))
        assertTrue(112 in find("اخلاص"))
        assertEquals(114, find("").size)
    }

    @Test fun resumesOnlyWhatIsWorthResuming() {
        val track = source.parseRecordings(source.parseReciters(qaris).first(), files)[1]
        assertFalse(HistoryEntry(track, 4_000, 0).resumable)
        assertTrue(HistoryEntry(track, 600_000, 0).resumable)
        assertFalse(HistoryEntry(track, track.durationMs - 2_000, 0).resumable)
    }

    private inner class Fake(var up: Boolean = true, var body: String = qaris) : CatalogueSource {
        var calls = 0
        override fun fetchReciters(): String { calls++; if (!up) throw IOException("down"); return body }
        override fun fetchRecordings(reciterId: Int): String { calls++; if (!up) throw IOException("down"); return files }
        override fun parseReciters(body: String) = source.parseReciters(body)
        override fun parseRecordings(reciter: Reciter, body: String) = source.parseRecordings(reciter, body)
    }

    private fun temp(): File = Files.createTempDirectory("catalogue").toFile()

    @Test fun keepsAnOldCatalogueWhenTheSiteIsDown() = runBlocking {
        val folder = temp()
        CatalogueRepository(Fake(), folder).apply {
            loadReciters()
            assertEquals(3, recordingsOf(167).size)
        }
        File(folder, "reciters.json").setLastModified(1_000)
        val offline = CatalogueRepository(Fake(up = false), folder)
        offline.loadReciters()
        assertEquals(2, offline.reciters.value.items.size)
        assertFalse(offline.reciters.value.failed)
        assertEquals(3, offline.recordingsOf(167).size)
    }

    @Test fun reportsFailureThenRecovers() = runBlocking {
        val fake = Fake(up = false)
        val repository = CatalogueRepository(fake, temp())
        repository.loadReciters()
        assertTrue(repository.reciters.value.failed)
        assertTrue(repository.recordingsOf(167).isEmpty())
        fake.up = true
        fake.body = "<html>maintenance</html>"
        repository.loadReciters(force = true)
        assertTrue(repository.reciters.value.failed)
        fake.body = qaris
        repository.loadReciters(force = true)
        assertFalse(repository.reciters.value.failed)
        assertEquals(3, repository.recordingsOf(167).size)
        val calls = fake.calls
        repository.recordingsOf(167)
        assertEquals("a second look does not ask again", calls, fake.calls)
    }
}
