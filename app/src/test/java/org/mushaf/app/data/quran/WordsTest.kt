package org.mushaf.app.data.quran

import android.app.Application
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mushaf.app.Stores
import org.mushaf.app.core.quran.AyahKey
import org.mushaf.app.core.quran.Riwayah
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * Every ayah whole, whatever page it ends on, and one way only to its words. The app's own assets, read on the JVM:
 * https://developer.android.com/training/testing/local-tests/robolectric
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36])
class WordsTest {

    /** The words of [riwayah] as its files hold them, all pages one after the other, as tools/verify_text.py reads them. */
    private fun verified(riwayah: Riwayah): Map<String, List<String>> = (1..604)
        .flatMap { File("src/main/assets/${riwayah.folder}/pages/%03d.txt".format(java.util.Locale.ROOT, it)).readLines() }
        .map { it.split('\t') }.filter { it.size > 5 && it[2].first() !in "tbz" }
        .groupBy({ it[1].substringBeforeLast(':') }, { it[3] })

    private fun plain(riwayah: Riwayah): Map<String, String> =
        File("src/main/assets/${riwayah.folder}/ayat.txt").readLines().filter { it.isNotBlank() }.map { it.split('\t') }.associate { it[0] to it[4] }

    private fun whole(riwayah: Riwayah, ayat: Int) = runBlocking {
        val stores = Stores(RuntimeEnvironment.getApplication())
        stores.settings.update { it.copy(riwayah = riwayah) }
        val verified = verified(riwayah)
        val order = stores.quran.ayat().map { it.key }
        assertEquals(ayat, order.size)
        val cut = order.filter { key -> stores.quran.words(key).map { it.text } != verified["$key"] }
        assertEquals("cut or wrong", emptyList<AyahKey>(), cut)
        // Each one ends with its number, once.
        val open = order.filter { key -> stores.quran.words(key).let { w -> !w.last().end || w.count { it.end } != 1 } }
        assertEquals("without its end", emptyList<AyahKey>(), open)
        stores
    }

    @Test
    fun everyAyahOfHafsIsWhole() { whole(Riwayah.HAFS, 6236) }

    @Test
    fun everyAyahOfWarshIsWhole() {
        val stores = whole(Riwayah.WARSH, 6214)
        // Warsh's words also carry the plain letters of the verified ayat, a second time.
        val plain = plain(Riwayah.WARSH)
        val other = runBlocking { stores.quran.ayat().map { it.key }.filter { key -> stores.quran.words(key).filter { !it.end }.joinToString(" ") { it.plain } != plain["$key"] } }
        assertEquals(emptyList<AyahKey>(), other)
    }

    @Test
    fun theFourAyatOfWarshOnTwoPages() = runBlocking {
        val stores = Stores(RuntimeEnvironment.getApplication())
        stores.settings.update { it.copy(riwayah = Riwayah.WARSH) }
        val two = stores.quran.ayat().map { it.key }.filter { stores.quran.parts(it).size > 1 }
        assertEquals(listOf(AyahKey(4, 44), AyahKey(20, 86), AyahKey(24, 36), AyahKey(24, 42)), two)
        for (key in two) {
            val (first, second) = stores.quran.parts(key)
            assertEquals(first.page + 1, second.page)
            assertTrue(first.words.isNotEmpty() && second.words.isNotEmpty())
        }
    }

    /**
     * Read in order, ayah then word, a page's words never go back a line: the number of 84:21 was printed a line too
     * early. Each page's own lines, as https://raw.githubusercontent.com/zonetecde/mushaf-layout/main/mushaf/page-589.json
     */
    @Test
    fun noWordIsOnALineBeforeTheOneItFollows() = runBlocking {
        val stores = Stores(RuntimeEnvironment.getApplication())
        for (riwayah in Riwayah.entries) {
            stores.settings.update { it.copy(riwayah = riwayah) }
            val back = (1..604).flatMap { n ->
                stores.quran.page(n).words.sortedWith(compareBy({ it.key }, { it.position })).zipWithNext().filter { (a, b) -> b.line < a.line }
                    .map { (_, b) -> "$riwayah page $n, ${b.key}:${b.position}" }
            }
            assertEquals(emptyList<String>(), back)
        }
    }

    /**
     * The five words Quran.com puts a line too early are on the line they are printed on (LINES of tools/quran_data.py,
     * which says how it was measured): https://raw.githubusercontent.com/zonetecde/mushaf-layout/main/mushaf/page-177.json
     */
    @Test
    fun theWordsPutBackOnTheirLine() = runBlocking {
        val stores = Stores(RuntimeEnvironment.getApplication())
        val table = Regex("""\((\d+), "(\d+:\d+):(\d+)"\): (\d+)""")
            .findAll(File("../tools/quran_data.py").readLines().single { it.startsWith("LINES = ") }).map { it.groupValues.drop(1) }.toList()
        assertEquals(5, table.size)
        for ((page, ayah, position, line) in table) {
            val word = stores.quran.page(page.toInt()).words.single { "${it.key}" == ayah && it.position == position.toInt() }
            assertEquals("$ayah:$position", line.toInt(), word.line)
        }
    }

    /** A screen that takes an ayah's words from one page would cut these four: Quran.words is the only way. */
    @Test
    fun noOtherCodeTakesAnAyahFromAPage() {
        val one = Regex("""words\s*\.(filter|any|first|firstOrNull|last|lastOrNull|takeWhile|partition|filterNot)\s*\{[^}\n]*\bkey\s*[!=]=""")
        // The hifz pane asks which of its ayat are on the page, not for their words.
        val which = "session.keys.filter { k -> words.any { it.key == k } }"
        val found = File("src/main/java").walk().filter { it.extension == "kt" && it.name != "Quran.kt" }.flatMap { file ->
            file.readLines().filter { one.containsMatchIn(it) && which !in it }.map { "${file.name}: ${it.trim()}" }
        }.toList()
        assertEquals(emptyList<String>(), found)
    }
}
