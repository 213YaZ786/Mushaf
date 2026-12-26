package org.mushaf.app.screenshot

import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performTextInput
import org.junit.Test
import org.mushaf.app.R
import org.robolectric.annotation.Config

/**
 * The index: the surahs, the juz, the hizb, what is saved and its dialogs, the search.
 * https://raw.githubusercontent.com/takahirom/roborazzi/main/sample-android/src/test/java/com/github/takahirom/roborazzi/sample/ComposeTest.kt#composable
 */
class IndexPicturesTest : ScreenshotBase() {

    private fun openIndex(seed: Seed = Seed()) {
        open(seed)
        tap(R.string.index, SHEET_MS)
    }

    @Test
    fun theIndex() {
        openIndex()
        shot("index")
        tap(R.string.juz)
        shot("index_juz", Kept.NONE)
        tap(R.string.hizb)
        shot("index_hizb", Kept.NIGHT)
        tap(R.string.saved)
        shot("saved_empty", Kept.NONE)
    }

    @Test
    fun whatIsSaved() {
        openIndex(Seed(marks = Seed.MARKS))
        tap(R.string.saved)
        shot("saved", Kept.NIGHT)
        tap(R.string.put_in_collection)
        shot("saved_put", Kept.NIGHT)
        tap(R.string.new_collection)
        shot("collection_new", Kept.NONE)
        tap(R.string.cancel)
        // A collection shown and tapped again: its name, its removal.
        tapFirst(Seed.MARKS.collections.last())
        tapFirst(Seed.MARKS.collections.last())
        shot("collection_edit", Kept.NIGHT)
        tap(R.string.remove)
        shot("collection_remove", Kept.NONE)
    }

    @Test
    fun aSavedAyahHeld() {
        openIndex(Seed(marks = Seed.MARKS))
        tap(R.string.saved)
        holdPart("18:10")
        shot("saved_menu")
    }

    @Test
    fun theSearch() {
        openIndex()
        compose.onNode(hasSetTextAction()).performTextInput("patience")
        rest(SHEET_MS)
        shot("search")
        compose.onNode(hasSetTextAction()).performTextInput(" zz")
        rest(SHEET_MS)
        shot("search_none", Kept.NONE)
    }

    @Test
    @Config(fontScale = 2f)
    fun largeText() {
        openIndex(Seed(marks = Seed.MARKS))
        shot("index_font200", themes = listOf(false))
        tap(R.string.saved)
        shot("saved_font200", Kept.NONE, themes = listOf(false))
    }

    @Test
    @Config(qualifiers = NARROW)
    fun onANarrowPhone() {
        openIndex(Seed(marks = Seed.MARKS))
        tap(R.string.saved)
        shot("saved_narrow", themes = listOf(false))
    }

    @Test
    @Config(qualifiers = TABLET)
    fun onATablet() {
        openIndex()
        shot("index_tablet", themes = listOf(false))
    }

    @Test
    @Config(qualifiers = ARABIC)
    fun inArabic() {
        openIndex()
        shot("index_arabic", themes = listOf(false))
    }
}
