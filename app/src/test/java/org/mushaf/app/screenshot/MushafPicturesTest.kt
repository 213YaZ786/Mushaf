package org.mushaf.app.screenshot

import androidx.compose.ui.test.click
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import java.io.File
import org.junit.Test
import org.mushaf.app.R
import org.mushaf.app.core.quran.Riwayah
import org.mushaf.app.data.audio.Recitations
import org.mushaf.app.data.quran.Script
import org.robolectric.annotation.Config

/**
 * The mushaf and what opens over it: the ayah's sheet, the khatmah, the legend, the recitation, a lesson by heart.
 * Each test is one activity touched as the reader does, its pictures taken on the way.
 * https://raw.githubusercontent.com/takahirom/roborazzi/main/sample-android/src/test/java/com/github/takahirom/roborazzi/sample/ComposeTest.kt#composable
 */
class MushafPicturesTest : ScreenshotBase() {

    private val playing = Seed(Seed.SETTINGS.copy(lastHeard = "3:7"), more = { Seed.timed(it, 3, 200) })
    private val reading = Seed(Seed.READER, khatmah = Seed.KHATMAH)

    @Test
    fun thePage() {
        open()
        shot("mushaf", Kept.BOTH)
        // A tap on the page takes the glass away.
        compose.onRoot().performTouchInput { click(center) }
        rest()
        shot("mushaf_bare")
    }

    @Test
    fun theAyah() {
        open(Seed(marks = Seed.MARKS))
        holdPage(0.5f, 0.63f)
        shot("ayah", Kept.NIGHT)
        choose(R.string.share)
        shot("ayah_share")
        tap(R.string.cancel)
        choose(R.string.note)
        shot("ayah_note", Kept.NIGHT)
        tap(R.string.cancel)
        choose(R.string.repeat_passage)
        shot("ayah_repeat", Kept.NIGHT)
    }

    @Test
    fun theKhatmah() {
        open(reading)
        tapPart(string(R.string.page_title, 50), SHEET_MS)
        shot("khatmah", Kept.NIGHT)
        tap(R.string.end_khatmah)
        shot("khatmah_end")
        tap(R.string.end)
        shot("khatmah_start", Kept.NONE)
    }

    @Test
    fun theKhatmahReadWhole() {
        open(Seed(Seed.READER, khatmah = Seed.KHATMAH.copy(reached = 604, ended = FIXED_DAY)))
        tapPart(string(R.string.page_title, 50), SHEET_MS)
        shot("khatmah_whole", Kept.NONE)
    }

    @Test
    fun theTajweedLegend() {
        open(Seed(Seed.SETTINGS.copy(script = Script.TAJWEED)))
        tap(R.string.tajweed_colours, SHEET_MS)
        shot("tajweed_legend")
    }

    @Test
    fun theRecitation() {
        open(Seed(Seed.SETTINGS.copy(offered = emptySet(), lastHeard = "3:7"), more = { Seed.timed(it, 3, 200) }))
        tap(R.string.listen)
        shot("listen_offer", Kept.NIGHT)
        tap(R.string.not_now)
        shot("listen")
    }

    @Test
    fun theReciters() {
        open(playing)
        tap(R.string.listen)
        tapPart(Recitations.reciter(7).name)
        shot("listen_reciters")
        tap(R.string.cancel)
        // The pane folds four seconds after the last touch.
        rest(4_800)
        shot("listen_strip", Kept.NIGHT)
    }

    @Test
    fun theRecitationNotKept() {
        open()
        tap(R.string.listen)
        shot("listen_failed", Kept.NONE)
    }

    @Test
    fun aLesson() {
        open()
        holdPage(0.5f, 0.63f)
        tap(R.string.memorise, SHEET_MS)
        shot("lesson", Kept.NONE)
        tap(R.string.hidden, SHEET_MS)
        shot("lesson_hidden", Kept.NIGHT)
        tap(R.string.recite)
        shot("model_offer")
        tap(R.string.download)
        shot("model_failed", Kept.NONE)
    }

    @Test
    fun aFileThatCannotBeRead() {
        open(Seed(more = { File(it, "marks.json").writeText("{") }))
        shot("file_unreadable")
    }

    @Test
    fun onCream() {
        open(Seed(Seed.SETTINGS.copy(cream = true, page = 604)))
        shot("mushaf_cream")
    }

    @Test
    fun onPureBlack() {
        open(Seed(Seed.SETTINGS.copy(pureBlack = true)))
        shot("mushaf_black", Kept.NIGHT, themes = listOf(true))
    }

    @Test
    fun withoutGlass() {
        open(Seed(Seed.SETTINGS.copy(glass = false), marks = Seed.MARKS))
        shot("mushaf_plain", Kept.NONE)
        holdPage(0.5f, 0.63f)
        shot("ayah_plain", Kept.NIGHT)
    }

    @Test
    fun inWarsh() {
        open(Seed(Seed.SETTINGS.copy(riwayah = Riwayah.WARSH)))
        shot("mushaf_warsh")
    }

    @Test
    @Config(fontScale = 2f)
    fun largeText() {
        open(Seed(marks = Seed.MARKS))
        shot("mushaf_font200", themes = listOf(false))
        holdPage(0.5f, 0.63f)
        shot("ayah_font200", themes = listOf(false))
    }

    @Test
    @Config(fontScale = 2f)
    fun largeTextWhileItPlays() {
        open(playing)
        tap(R.string.listen)
        shot("listen_font200", Kept.NONE, themes = listOf(false))
    }

    @Test
    @Config(fontScale = 2f)
    fun largeTextOnTheKhatmah() {
        open(reading)
        tapPart(string(R.string.page_title, 50), SHEET_MS)
        shot("khatmah_font200", Kept.NONE, themes = listOf(false))
    }

    @Test
    @Config(qualifiers = NARROW)
    fun onANarrowPhone() {
        open(playing)
        shot("mushaf_narrow", themes = listOf(false))
        tap(R.string.listen)
        shot("listen_narrow", Kept.NONE, themes = listOf(false))
    }

    @Test
    @Config(qualifiers = PHONE_ON_ITS_SIDE)
    fun onItsSide() {
        open()
        shot("mushaf_side", themes = listOf(false))
    }

    @Test
    @Config(qualifiers = TABLET)
    fun onATablet() {
        open()
        shot("mushaf_tablet", themes = listOf(false))
    }

    @Test
    @Config(qualifiers = TABLET_UPRIGHT)
    fun onATabletUpright() {
        open(Seed(marks = Seed.MARKS))
        shot("mushaf_tablet_upright", Kept.NONE, themes = listOf(false))
        holdPage(0.45f, 0.62f)
        shot("ayah_tablet_upright", themes = listOf(false))
    }

    @Test
    @Config(qualifiers = ARABIC)
    fun inArabic() {
        open(Seed(marks = Seed.MARKS))
        holdPage(0.5f, 0.63f)
        shot("ayah_arabic", themes = listOf(false))
    }
}
