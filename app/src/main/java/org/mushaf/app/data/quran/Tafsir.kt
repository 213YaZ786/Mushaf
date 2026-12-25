package org.mushaf.app.data.quran

import android.content.Context
import java.io.File
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.mushaf.app.core.common.writeTextAtomically
import org.mushaf.app.core.quran.AyahKey
import org.mushaf.app.core.quran.Riwayah
import org.mushaf.app.core.net.Net
import org.mushaf.app.data.sources.Sources
import kotlinx.serialization.json.jsonArray

/** A book of tafsir offered by Quran.com. */
data class TafsirBook(val id: Int, val name: String, val language: String, val rtl: Boolean)

/**
 * Explanations of an ayah from the classical books of tafsir, fetched from
 * Quran.com when asked and kept, so an ayah read once opens offline.
 */
class Tafsir(private val context: Context, private val sources: Sources, private val quran: Quran) {

    private val json = Json { ignoreUnknownKeys = true }
    private val dir = File(context.filesDir, "tafsir")

    /** The marks of the surahs kept whole, checked and written one at a time. */
    private val marks = Mutex()

    /**
     * The tafsir of [key] in [book]: each text, as paragraphs, under the ayat it is for ("2:8-9", "78:36-40, 79:1-5"),
     * or under "" when it is for this ayah alone. A book that explains ayat by groups gives one text for the group.
     */
    suspend fun of(book: TafsirBook, key: AyahKey): Map<String, List<String>> =
        // Numbered as Hafs: a Warsh ayah reads the tafsir of the Hafs ayat its words are in.
        quran.hafsKeys(key).map { ofHafs(book, it) }.distinct().map { (group, text) ->
            val covers = if (quran.riwayah == Riwayah.WARSH) group.map { quran.warshKey(it) }.distinct() else group
            // The ayat that follow each other are joined.
            val runs = mutableListOf<MutableList<AyahKey>>()
            for (k in covers) if (runs.lastOrNull()?.last() == k.copy(ayah = k.ayah - 1)) runs.last().add(k) else runs.add(mutableListOf(k))
            val label = runs.joinToString(", ") { if (it.size == 1) "${it[0]}" else "${it[0]}-${it.last().ayah}" }
            (if (covers.size > 1) label else "") to text
        }.groupBy({ it.first }, { it.second }).mapValues { (_, texts) -> texts.flatten().distinct() }

    /**
     * The group of ayat [key] is explained with, and its text. A file begins with its group ([GROUP]); one without, from
     * an earlier version, is taken as it is when its whole surah has a text for each ayah, else its group is asked for,
     * and an empty one is asked again.
     */
    private suspend fun ofHafs(book: TafsirBook, key: AyahKey): Pair<List<AyahKey>, List<String>> = withContext(Dispatchers.IO) {
        val file = File(dir, "${book.id}/${key.surah}_${key.ayah}.txt")
        val lines = if (file.exists()) file.readLines().filter { it.isNotBlank() } else emptyList()
        lines.firstOrNull()?.takeIf { it.startsWith(GROUP) }?.let { group ->
            return@withContext group.removePrefix(GROUP).split(',').mapNotNull(AyahKey::parse) to lines.drop(1)
        }
        if (lines.isNotEmpty() && kept(book) > 0 && File(dir, "${book.id}/done_${key.surah}").exists()) return@withContext listOf(key) to lines
        val answer = try {
            first { "$it/tafsirs/${book.id}/by_ayah/$key" }
        } catch (e: IOException) {
            // Offline, the text there is, from before, without the ayat it is for; else the page says it cannot be fetched.
            if (lines.isEmpty()) throw e
            return@withContext listOf(key) to lines
        }
        val tafsir = json.parseToJsonElement(answer).jsonObject["tafsir"]!!.jsonObject
        // The server names the ayat its text is for: written for these, and no other.
        val group = tafsir["verses"]!!.jsonObject.keys.mapNotNull(AyahKey::parse).sorted()
        val text = paragraphs(tafsir["text"]!!.jsonPrimitive.content)
        if (key !in group || text.isEmpty()) throw Net.Missing("no text for $key")
        file.parentFile?.mkdirs()
        for (k in group) File(file.parentFile, "${k.surah}_${k.ayah}.txt").writeTextAtomically((listOf(GROUP + group.joinToString(",")) + text).joinToString("\n"))
        group to text
    }

    /**
     * How many surahs of [book] are kept whole on the phone. An empty mark is an earlier version's, which marked surahs
     * with ayat left empty: it stays only if each ayah of its surah has its text, else the surah is to be fetched again.
     */
    suspend fun kept(book: TafsirBook): Int = withContext(Dispatchers.IO) {
        marks.withLock {
            val files = File(dir, "${book.id}").listFiles().orEmpty()
            val old = files.filter { it.name.startsWith("done_") && it.length() == 0L }
            val texts = if (old.isEmpty()) emptySet() else files.filter { it.length() > 0 }.map { it.name }.toSet()
            val ayat = if (old.isEmpty()) emptyMap() else quran.hafsOrder().groupBy { "done_${it.surah}" }
            for (mark in old) {
                if (ayat[mark.name].orEmpty().all { "${it.surah}_${it.ayah}.txt" in texts }) mark.writeText(WHOLE) else mark.delete()
            }
            File(dir, "${book.id}").list()?.count { it.startsWith("done_") && it.substringAfter('_').toIntOrNull() != null } ?: 0
        }
    }

    fun remove(book: TafsirBook) {
        File(dir, "${book.id}").deleteRecursively()
    }

    /** Keeps the whole of [book] on the phone, surah by surah; [progress] hears each surah done. */
    suspend fun download(book: TafsirBook, progress: suspend (Int) -> Unit) = withContext(Dispatchers.IO) {
        kept(book)
        for (surah in 1..114) {
            val done = File(dir, "${book.id}/done_$surah")
            if (!done.exists()) {
                val root = json.parseToJsonElement(first(16L shl 20) { "$it/tafsirs/${book.id}/by_chapter/$surah?per_page=300" }).jsonObject
                val texts = root["tafsirs"]!!.jsonArray.map { it.jsonObject }
                    .associate { AyahKey.parse(it["verse_key"]!!.jsonPrimitive.content) to paragraphs(it["text"]!!.jsonPrimitive.content) }
                // The text of a group comes with its first ayah alone, the others empty or left out: these are asked for one
                // by one, which gives the group and its text to each of its ayat. Then the ayat with a text of their own.
                for (empty in listOf(true, false)) for (key in quran.hafsOrder().filter { it.surah == surah }) {
                    val file = File(dir, "${book.id}/${key.surah}_${key.ayah}.txt")
                    if (texts[key].isNullOrEmpty() != empty || file.exists() && file.useLines { it.firstOrNull() }?.startsWith(GROUP) == true) continue
                    file.parentFile?.mkdirs()
                    val alone = if (empty) try { ofHafs(book, key); null } catch (_: Net.Missing) { emptyList() } else texts[key]
                    // An ayah the book has nothing on is kept so, to be said offline too.
                    if (alone != null) file.writeTextAtomically((listOf("$GROUP$key") + alone).joinToString("\n"))
                }
                done.writeTextAtomically(WHOLE)
            }
            progress(surah)
        }
    }

    private fun first(maxBytes: Long = 2L shl 20, path: (String) -> String): String {
        var last: Exception? = null
        for (base in sources.list.quranCom) {
            try {
                return Net.text(path(base), maxBytes)
            } catch (e: Exception) {
                last = e
            }
        }
        throw last ?: error("no source")
    }

    companion object {
        /** Begins the first line of a text kept: the ayat it is for follow. */
        private const val GROUP = "@ "

        /** What the mark of a surah kept whole holds; an earlier version's held nothing. */
        private const val WHOLE = "2"

        /** The books offered, English first, then the classical Arabic ones. */
        val BOOKS = listOf(
            TafsirBook(169, "Ibn Kathir (abridged)", "en", false),
            TafsirBook(168, "Ma'arif al-Qur'an", "en", false),
            TafsirBook(817, "Tazkirul Quran", "en", false),
            TafsirBook(16, "Al-Muyassar", "ar", true),
            TafsirBook(91, "As-Sa'di", "ar", true),
            TafsirBook(14, "Ibn Kathir", "ar", true),
            TafsirBook(15, "At-Tabari", "ar", true),
            TafsirBook(90, "Al-Qurtubi", "ar", true),
            TafsirBook(94, "Al-Baghawi", "ar", true),
            TafsirBook(93, "Al-Wasit (Tantawi)", "ar", true)
        )

        /** Paragraphs of plain text from the tafsir's markup; headings start with "# ". */
        fun paragraphs(html: String): List<String> {
            val blocks = Regex("<(h\\d|p|div)[^>]*>(.*?)</\\1>", RegexOption.DOT_MATCHES_ALL).findAll(html)
                .map { m -> (if (m.groupValues[1].startsWith("h")) "# " else "") + Translations.clean(m.groupValues[2]) }
                .filter { it.isNotBlank() && it != "# " }
                .toList()
            return blocks.ifEmpty { Translations.clean(html.replace(Regex("<br\\s*/?>"), "\n")).split('\n').filter { it.isNotBlank() } }
        }
    }
}
