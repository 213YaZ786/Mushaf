package org.mushaf.app.screenshot

import org.junit.Test
import org.mushaf.app.R
import org.mushaf.app.core.quran.Riwayah
import org.mushaf.app.data.hifz.HifzFile
import org.mushaf.app.data.hifz.Plan
import org.robolectric.annotation.Config

/**
 * Hifz: its questions the first time, the day's work, the map of the pages, the test, the ayat that read alike.
 * https://raw.githubusercontent.com/takahirom/roborazzi/main/sample-android/src/test/java/com/github/takahirom/roborazzi/sample/ComposeTest.kt#composable
 */
class HifzPicturesTest : ScreenshotBase() {

    private fun openHifz(seed: Seed = Seed(hifz = Seed.HIFZ)) {
        open(seed)
        tap(R.string.hifz, SHEET_MS)
    }

    @Test
    fun theQuestions() {
        openHifz(Seed())
        shot("hifz_setup")
    }

    @Test
    fun theDay() {
        openHifz()
        shot("hifz")
        toTheEnd()
        shot("hifz_pages")
    }

    @Test
    fun aPageRevised() {
        openHifz()
        // The button at the top: the map's square bears the page's name too.
        tapFirst(string(R.string.page_title, 562))
        rest(SHEET_MS)
        shot("revision")
    }

    @Test
    fun theTest() {
        openHifz()
        choose(R.string.continue_ayah, SHEET_MS)
        shot("hifz_test", Kept.NONE)
        tap(R.string.show)
        shot("hifz_test_shown", Kept.NIGHT)
    }

    @Test
    fun theTestWithNothingKnown() {
        openHifz(Seed(hifz = HifzFile(plan = Plan())))
        choose(R.string.continue_ayah, SHEET_MS)
        shot("hifz_test_empty", Kept.NONE)
    }

    @Test
    fun theAyatThatReadAlike() {
        openHifz()
        choose(R.string.similar_ayat, SHEET_MS)
        shot("similar", Kept.NIGHT)
    }

    @Test
    fun noneInWarsh() {
        openHifz(Seed(Seed.SETTINGS.copy(riwayah = Riwayah.WARSH), hifz = HifzFile(plan = Plan())))
        choose(R.string.similar_ayat, SHEET_MS)
        shot("similar_none", Kept.NONE)
    }

    @Test
    @Config(fontScale = 2f)
    fun largeText() {
        openHifz()
        shot("hifz_font200", Kept.NONE, themes = listOf(false))
    }

    @Test
    @Config(qualifiers = NARROW)
    fun onANarrowPhone() {
        openHifz()
        shot("hifz_narrow", themes = listOf(false))
    }
}
