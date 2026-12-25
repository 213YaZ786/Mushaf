package org.mushaf.app.data.quran

import android.app.Application
import java.io.File
import java.io.IOException
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mushaf.app.FakeHttps
import org.mushaf.app.Stores
import org.mushaf.app.core.net.Net
import org.mushaf.app.core.quran.AyahKey
import org.mushaf.app.core.quran.Riwayah
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The tafsir of ayat explained together, on the real answers for 2:7 to 2:10 (src/test/resources/tafsir), fetched from
 * https://api.quran.com/api/v4/tafsirs/169/by_ayah/2:9 and https://api.quran.com/api/v4/tafsirs/169/by_chapter/2
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36])
class TafsirTest {

    private val book = Tafsir.BOOKS.first { it.id == 169 }
    private val asked = CopyOnWriteArrayList<String>()
    private lateinit var stores: Stores
    private val dir get() = File(stores.context.filesDir, "tafsir/169")

    private fun real(name: String) = javaClass.getResource("/tafsir/$name.json")!!.readBytes()

    private fun kept(key: String, text: String) = File(dir, key.replace(':', '_') + ".txt").apply { parentFile!!.mkdirs() }.writeText(text)

    private fun tafsir(ayah: Int) = runBlocking { stores.tafsir.of(book, AyahKey(2, ayah)) }

    @Before
    fun quranCom() {
        stores = Stores(RuntimeEnvironment.getApplication())
        FakeHttps.answer { url ->
            asked += url
            when {
                url.contains("/by_chapter/2?") -> real("by_chapter_2")
                url.endsWith("/by_ayah/2:8") || url.endsWith("/by_ayah/2:9") -> real("by_ayah_2_9")
                else -> null
            }
        }
    }

    /** The whole book asked, surah 2 alone left to fetch. */
    private fun download() = runBlocking {
        for (n in 1..114) if (n != 2) File(dir, "done_$n").apply { parentFile!!.mkdirs() }.writeText("2")
        stores.tafsir.download(book) { }
    }

    @Test
    fun aGroupKeptWithItsBookGivesItsTextToEachAyah() {
        download()
        FakeHttps.offline()
        val eight = tafsir(8)
        assertEquals(setOf("2:8-9"), eight.keys)
        assertEquals("# Meaning of Nifaq", eight.values.single().first())
        assertTrue(eight.values.single()[1].startsWith("Nifaq means to show conformity"))
        // The server leaves 2:9 empty in the surah: it was kept empty.
        assertEquals(eight, tafsir(9))
        // An ayah with a text of its own: its own, and no group named.
        assertEquals(mapOf("" to listOf("# Meaning of Khatama", "As-Suddi said that,")), tafsir(7))
        assertEquals("# The Meaning of `Disease' in this Ayah", tafsir(10).getValue("").first())
    }

    @Test
    fun anAyahAskedAloneNamesItsGroup() {
        assertEquals(setOf("2:8-9"), tafsir(9).keys)
        // Kept for the other too: nothing more is asked.
        val calls = asked.size
        assertEquals(tafsir(9), tafsir(8))
        assertEquals(calls, asked.size)
    }

    @Test
    fun anEmptyFileFromBeforeIsAskedAgain() {
        kept("2:9", "")
        File(dir, "done_2").writeText("")
        assertTrue(tafsir(9).values.single().isNotEmpty())
        // The mark that said surah 2 was whole goes, so the surah is fetched again.
        assertEquals(0, runBlocking { stores.tafsir.kept(book) })
        assertFalse(File(dir, "done_2").exists())
    }

    @Test
    fun offlineAnEmptyFileIsNotShownAsAText() {
        kept("2:9", "")
        FakeHttps.offline()
        // Said by the page as no connection, with Try again.
        val said = assertThrows(IOException::class.java) { tafsir(9) }
        assertFalse(said is Net.Missing)
    }

    @Test
    fun aTextIsNeverGivenToAnAyahOutsideItsGroup() {
        // The server answers another group than the ayah asked for.
        FakeHttps.answer { real("by_ayah_2_9") }
        assertThrows(Net.Missing::class.java) { tafsir(10) }
        assertFalse(File(dir, "2_10.txt").exists())
        // And what it answers for 2:8 and 2:9 goes to no third ayah.
        tafsir(8)
        assertEquals(setOf("2_8.txt", "2_9.txt"), dir.list()!!.toSet())
    }

    @Test
    fun whatTheBookHasNothingOnIsSaid() {
        assertThrows(Net.Missing::class.java) { tafsir(200) }
        // Kept as nothing with the book, said offline too.
        download()
        FakeHttps.offline()
        assertEquals(emptyList<String>(), tafsir(200).getValue(""))
    }

    @Test
    fun warshNamesTheAyatInItsOwnNumbers() {
        stores.settings.update { it.copy(riwayah = Riwayah.WARSH) }
        // Hafs 2:8 and 2:9 are Warsh 2:7 and 2:8.
        val warsh = runBlocking { stores.quran.warshKey(AyahKey(2, 8)) }
        assertEquals(AyahKey(2, 7), warsh)
        assertEquals(setOf("2:7-8"), runBlocking { stores.tafsir.of(book, warsh) }.keys)
    }
}
