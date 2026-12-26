package org.mushaf.app.screenshot

import java.net.UnknownHostException
import java.util.concurrent.CountDownLatch
import org.junit.Test
import org.mushaf.app.FakeHttps
import org.mushaf.app.R
import org.robolectric.annotation.Config

/**
 * The meaning under each ayah, the tafsir (Quran.com's own answers, kept in the test's resources) and the translations.
 * https://raw.githubusercontent.com/takahirom/roborazzi/main/sample-android/src/test/java/com/github/takahirom/roborazzi/sample/ComposeTest.kt#composable
 */
class MeaningPicturesTest : ScreenshotBase() {

    private fun real(name: String) = javaClass.getResource("/tafsir/$name.json")!!.readBytes()

    @Test
    fun theMeaning() {
        open(Seed(marks = Seed.MARKS))
        tap(R.string.read_with_meaning, SHEET_MS)
        shot("meaning")
        tap(R.string.read_meaning_aloud)
        shot("meaning_aloud", Kept.NONE)
    }

    @Test
    fun aboutTheSurah() {
        open()
        tap(R.string.read_with_meaning, SHEET_MS)
        tapPart(string(R.string.about_surah))
        shot("meaning_intro")
    }

    @Test
    fun withoutTheWords() {
        open(Seed(Seed.SETTINGS.copy(wordByWord = false, airy = false)))
        tap(R.string.read_with_meaning, SHEET_MS)
        shot("meaning_compact", Kept.NIGHT)
    }

    @Test
    fun theTafsir() {
        open(Seed(Seed.SETTINGS.copy(page = 3, offered = emptySet())))
        FakeHttps.answer { url -> if (url.contains("/by_ayah/2:9")) real("by_ayah_2_9") else null }
        holdPage(0.5f, 0.3f)
        tap(R.string.tafsir, SHEET_MS)
        shot("tafsir_offer", Kept.NIGHT)
        tap(R.string.not_now)
        shot("tafsir")
        tapPart("Ibn Kathir (abridged)")
        shot("tafsir_books", Kept.NONE)
    }

    @Test
    fun theTafsirNotFetched() {
        open(Seed(Seed.SETTINGS.copy(page = 3)))
        holdPage(0.5f, 0.3f)
        tap(R.string.tafsir, SHEET_MS)
        shot("tafsir_failed", Kept.NONE)
    }

    @Test
    fun theTafsirOnItsWay() {
        open(Seed(Seed.SETTINGS.copy(page = 3)))
        holdPage(0.5f, 0.3f)
        // The server keeps its answer until the picture is taken.
        val answered = CountDownLatch(1)
        FakeHttps.answer { answered.await(); throw UnknownHostException("offline") }
        try {
            waitingFor(R.string.tafsir)
            capture("tafsir_loading_light", kept = false)
        } finally {
            answered.countDown()
        }
    }

    @Test
    fun theTranslations() {
        open(Seed(more = Seed::catalog))
        tap(R.string.settings, SHEET_MS)
        choose(R.string.translations, SHEET_MS)
        shot("translations")
        tapPart("Frank Bubenheim")
        shot("translations_failed", Kept.NONE)
    }

    @Test
    @Config(fontScale = 2f)
    fun largeText() {
        open(Seed(marks = Seed.MARKS))
        tap(R.string.read_with_meaning, SHEET_MS)
        shot("meaning_font200", themes = listOf(false))
    }

    @Test
    @Config(qualifiers = NARROW)
    fun onANarrowPhone() {
        open(Seed(marks = Seed.MARKS))
        tap(R.string.read_with_meaning, SHEET_MS)
        shot("meaning_narrow", Kept.NONE, themes = listOf(false))
    }
}
