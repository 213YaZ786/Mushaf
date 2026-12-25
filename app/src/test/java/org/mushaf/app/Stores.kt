package org.mushaf.app

import android.content.Context
import android.os.Looper
import java.io.File
import java.time.Duration
import java.util.concurrent.Executor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.serialization.json.Json
import org.mushaf.app.core.audio.AyahTime
import org.mushaf.app.core.audio.SurahAudio
import org.mushaf.app.core.common.KeptFiles
import org.mushaf.app.core.speech.Speaker
import org.mushaf.app.data.audio.Recitations
import org.mushaf.app.data.backup.Backup
import org.mushaf.app.data.hifz.Hifz
import org.mushaf.app.data.khatmah.Khatmah
import org.mushaf.app.data.marks.Marks
import org.mushaf.app.data.play.Stars
import org.mushaf.app.data.quran.Quran
import org.mushaf.app.data.quran.Riwayat
import org.mushaf.app.data.quran.Tafsir
import org.mushaf.app.data.quran.Translations
import org.mushaf.app.data.settings.SettingsStore
import org.mushaf.app.data.sources.Sources
import org.mushaf.app.feature.hifz.HifzSession
import org.mushaf.app.feature.listen.Listen
import org.mushaf.app.feature.mushaf.Reader
import org.robolectric.Shadows.shadowOf

/**
 * The app's stores on the test's own folder, wired as AppModule does, written at once unless [disk] says otherwise, the
 * recitation on a [FakePlayer]: https://developer.android.com/training/testing/fundamentals/test-doubles
 */
class Stores(val context: Context, disk: Executor = Executor { it.run() }) {
    val player = FakePlayer()
    val kept = KeptFiles(context.filesDir, disk)
    val settings = SettingsStore(kept)
    val quran = Quran(context, settings)
    val sources = Sources(context)
    val reader = Reader(settings, quran)
    val marks = Marks(kept, settings.current.riwayah)
    val hifz = Hifz(kept, quran, settings.current.riwayah)
    val khatmah = Khatmah(kept, settings)
    val stars = Stars(kept)
    val session = HifzSession(hifz, reader)
    val tafsir = Tafsir(context, sources, quran)
    val recitations = Recitations(context, sources, settings)
    val listen = Listen(
        context, recitations, quran, settings, Translations(context, quran, sources), Speaker(context),
        CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    ) { player }
    val riwayat = Riwayat(settings, quran, reader, marks, hifz, session, listen)
    val backup = Backup(context.contentResolver, kept, settings, marks, hifz, khatmah, stars, listen, session, reader)

    /** The timing of [surah] by [reciter] already kept: [ayat] ayat of [each] ms, one after the other. */
    fun timed(surah: Int, ayat: Int = 7, each: Long = 1_000, reciter: Int = 7) {
        val audio = SurahAudio(reciter, surah, voice(surah, reciter), (1..ayat).map { AyahTime(surah, it, (it - 1) * each, it * each) })
        File(context.filesDir, "recitations/$reciter/$surah.json").apply { parentFile!!.mkdirs() }.writeText(Json.encodeToString(audio))
    }

    companion object {
        fun voice(surah: Int, reciter: Int = 7) = "https://download.quranicaudio.com/$reciter/$surah.mp3"

        /** A surah's timing as Quran.com answers it, [ayat] ayat of a second each. */
        fun answer(surah: Int, ayat: Int = 7) = """{"audio_files": [{"audio_url": "${voice(surah)}", "verse_timings": [""" +
            (1..ayat).joinToString { """{"verse_key": "$surah:$it", "timestamp_from": ${(it - 1) * 1000}, "timestamp_to": ${it * 1000}, "segments": []}""" } + "]}]}"

        /** Lets the main thread and the others work until [done]. */
        fun settle(what: String, done: () -> Boolean) {
            val until = System.nanoTime() + 20_000_000_000
            while (true) {
                shadowOf(Looper.getMainLooper()).idle()
                if (done()) return
                check(System.nanoTime() < until) { "never: $what" }
                Thread.sleep(2)
            }
        }

        /** The time goes on by [ms], for the voice and for all that waits. */
        fun pass(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

        /** What [work] gives, the main thread free meanwhile. */
        @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
        fun <T> onMain(work: suspend () -> T): T {
            val result = CoroutineScope(SupervisorJob() + Dispatchers.Main).async { work() }
            settle("the work") { result.isCompleted }
            result.getCompletionExceptionOrNull()?.let { throw it }
            return result.getCompleted()
        }
    }
}
