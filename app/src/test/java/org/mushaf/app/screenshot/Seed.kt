package org.mushaf.app.screenshot

import java.io.File
import kotlinx.serialization.json.Json
import org.mushaf.app.core.audio.AyahTime
import org.mushaf.app.core.audio.SurahAudio
import org.mushaf.app.core.audio.WordTime
import org.mushaf.app.core.hifz.PageState
import org.mushaf.app.core.quran.AyahKey
import org.mushaf.app.core.quran.Riwayah
import org.mushaf.app.core.update.UpdateMode
import org.mushaf.app.data.hifz.HifzFile
import org.mushaf.app.data.hifz.Plan
import org.mushaf.app.data.hifz.Slip
import org.mushaf.app.data.khatmah.KhatmahPlan
import org.mushaf.app.data.marks.Bookmark
import org.mushaf.app.data.marks.MarksFile
import org.mushaf.app.data.marks.Note
import org.mushaf.app.data.play.Child
import org.mushaf.app.data.play.Children
import org.mushaf.app.data.play.Star
import org.mushaf.app.data.quran.TranslationInfo
import org.mushaf.app.data.settings.Settings
import org.mushaf.app.data.settings.ThemeMode

/** The reader's files a picture starts from, each as the app itself writes it. */
class Seed(
    val settings: Settings = SETTINGS,
    val marks: MarksFile? = null,
    val hifz: HifzFile? = null,
    val khatmah: KhatmahPlan? = null,
    val children: Children? = null,
    val more: (File) -> Unit = {}
) {
    // https://developer.android.com/training/data-storage/app-specific#internal-create-files
    fun write(files: File) {
        File(files, "settings.json").writeText(Json.encodeToString(settings))
        marks?.let { File(files, settings.riwayah.file("marks")).writeText(Json.encodeToString(it)) }
        hifz?.let { File(files, settings.riwayah.file("hifz")).writeText(Json.encodeToString(it)) }
        khatmah?.let { File(files, "khatmah.json").writeText(Json.encodeToString(it)) }
        children?.let { File(files, "children.json").writeText(Json.encodeToString(it)) }
        more(files)
    }

    companion object {

        /** Page 50 opens Al Imran: a title, the basmala, a whole page. The packs were offered already. */
        val SETTINGS = Settings(
            riwayah = Riwayah.HAFS,
            updates = UpdateMode.OFF,
            themeMode = ThemeMode.LIGHT,
            welcomeSeen = true,
            page = 50,
            offered = setOf("recitation-7", "recitation-10014", "tafsir-169")
        )

        /** Six days in a row, a longer run before, two khatmahs. */
        val READER = SETTINGS.copy(
            readDays = ((FIXED_DAY - 26)..(FIXED_DAY - 17)).toList() + ((FIXED_DAY - 5)..FIXED_DAY),
            pagesByDay = ((FIXED_DAY - 5)..FIXED_DAY).associateWith { 4 },
            khatmahsDone = 2
        )

        val MARKS = MarksFile(
            bookmarks = listOf(
                Bookmark(AyahKey(2, 255), FIXED_NOW, "Du'as"),
                Bookmark(AyahKey(3, 7), FIXED_NOW, "Ayat to read with the children"),
                Bookmark(AyahKey(18, 10), FIXED_NOW, "Du'as"),
                Bookmark(AyahKey(67, 1), FIXED_NOW)
            ),
            notes = listOf(
                Note(AyahKey(3, 7), "Read its tafsir again before the lesson of Friday evening, and ask the teacher which of the two stops he follows.", FIXED_NOW),
                Note(AyahKey(59, 22), "To learn next", FIXED_NOW)
            ),
            collections = listOf("Du'as", "Ayat to read with the children")
        )

        private const val JUZ_29 = 5_241
        private const val LAST = 6_235

        /** The last two juz known, three of their pages this week, a few older ones due, words that slipped. */
        val HIFZ = HifzFile(
            known = "$JUZ_29-$LAST",
            pages = (562..604).map { page ->
                val day = FIXED_DAY.toInt()
                if (page < 565) PageState(page, learnedOn = day - 2, due = day)
                else PageState(page, learnedOn = day - 90, due = if (page % 3 == 0) day - 1 else day + page % 20, interval = page % 28 + 1, reps = page % 5, last = day - page % 25)
            },
            slips = listOf(
                Slip(AyahKey(67, 3), 4, 3, FIXED_DAY.toInt() - 1),
                Slip(AyahKey(78, 6), 2, 2, FIXED_DAY.toInt() - 4),
                Slip(AyahKey(112, 4), 3, 1, FIXED_DAY.toInt() - 9)
            ),
            plan = Plan(),
            days = (0..4).associate { FIXED_DAY.toInt() - it to 3 }
        )

        val CHILDREN = Children(
            active = 2,
            list = listOf(
                Child(1, "Amine", mapOf(114 to setOf(Star.LISTENED))),
                Child(2, "Abdelhalim Mohammed-Elamine", mapOf(114 to Star.entries.toSet(), 113 to setOf(Star.LISTENED, Star.BUILT), 112 to setOf(Star.LISTENED)))
            )
        )

        val KHATMAH = KhatmahPlan(start = FIXED_DAY - 9, days = 30, reached = 160)

        /** Translators as the app itself names them (WelcomeScreen.kt), in the list its server gives. */
        fun catalog(files: File) = File(files, "translations/catalog.json").apply { parentFile!!.mkdirs() }.writeText(
            Json.encodeToString(
                listOf(
                    TranslationInfo("qc:31", "Muhammad Hamidullah", "French"),
                    TranslationInfo("fa:ber-ramdaneatmansou", "Ramdane At Mansour", "Kabyle (Taqbaylit)"),
                    TranslationInfo("qc:27", "Frank Bubenheim and Nadeem Elyas", "German"),
                    TranslationInfo("qc:83", "Sheikh Isa Garcia", "Spanish"),
                    TranslationInfo("qc:33", "Indonesian Islamic Affairs Ministry", "Indonesian"),
                    TranslationInfo("qc:54", "Maulana Muhammad Junagarhi", "Urdu", rtl = true),
                    TranslationInfo("qc:55", "Muhammad Sodiq Muhammad Yusuf", "Uzbek"),
                    TranslationInfo("qc:81", "Burhan Muhammad-Amin", "Kurdish", rtl = true)
                )
            )
        )

        /** The timing of [surah] kept from [reciter], its [ayat] ayat of a minute, a word every second. */
        fun timed(files: File, surah: Int, ayat: Int, reciter: Int = 7) {
            val audio = SurahAudio(reciter, surah, "https://download.quranicaudio.com/$reciter/$surah.mp3", (1..ayat).map { n ->
                val from = (n - 1) * 60_000L
                AyahTime(surah, n, from, from + 60_000, (1..60).map { WordTime(it, from + (it - 1) * 1_000L, from + it * 1_000L) })
            })
            File(files, "recitations/$reciter/$surah.json").apply { parentFile!!.mkdirs() }.writeText(Json.encodeToString(audio))
        }
    }
}
