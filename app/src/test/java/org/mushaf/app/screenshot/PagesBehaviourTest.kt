package org.mushaf.app.screenshot

import android.app.LocaleManager
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mushaf.app.R
import org.mushaf.app.data.audio.Recitations
import org.mushaf.app.data.settings.ThemeMode
import org.robolectric.annotation.Config

/**
 * What the pages do under the finger, the faults of points 1 to 7 that no picture at rest tells.
 * https://developer.android.com/develop/ui/compose/testing/apis
 */
class PagesBehaviourTest : ScreenshotBase() {

    private fun named(label: String): SemanticsMatcher =
        (hasText(label, substring = true) or hasContentDescription(label)) and hasClickAction()

    private fun bounds(matcher: SemanticsMatcher): Rect? = compose.onAllNodes(matcher).fetchSemanticsNodes().lastOrNull()?.boundsInRoot

    @Test
    fun theLastLanguageIsReached() {
        open()
        tap(R.string.settings, SHEET_MS)
        choose(R.string.language)
        // The finger's way, the list dragged up to its end.
        repeat(6) {
            compose.onAllNodes(hasScrollAction()).onLast().performTouchInput { swipeUp(durationMillis = 200) }
            rest()
        }
        val last = compose.onAllNodes(named("Oʻzbekcha")).onLast()
        last.assertIsDisplayed()
        val target = with(compose.density) { 48.dp.toPx() }
        assertTrue("whole on the screen: ${bounds(named("Oʻzbekcha"))}", bounds(named("Oʻzbekcha"))!!.height >= target)
        last.performClick()
        rest()
        assertEquals("uz", compose.activity.getSystemService(LocaleManager::class.java).applicationLocales.toLanguageTags())
    }

    @Test
    fun thePaneAndItsStripKeepTheirFoot() {
        open(Seed(Seed.SETTINGS.copy(lastHeard = "3:7"), more = { Seed.timed(it, 3, 200) }))
        tap(R.string.listen, SHEET_MS)
        val pane = named(string(R.string.sleep))
        // The pane's own head names the ayah too, under its reciter.
        val strip = named(" 3:7") and !hasText(Recitations.reciter(7).name, substring = true)
        val feet = mutableSetOf(bounds(pane)!!.bottom)
        val stripFeet = mutableSetOf<Float>()
        fun watch(ms: Long) = repeat((ms / STEP_MS).toInt()) {
            rest(STEP_MS)
            bounds(pane)?.let { feet += it.bottom }
            bounds(strip)?.let { stripFeet += it.bottom }
        }
        // It folds four seconds after the last touch.
        watch(6_000)
        assertTrue("folded", bounds(strip) != null && bounds(pane) == null)
        compose.onAllNodes(strip).onLast().performClick()
        watch(1_440)
        assertTrue("unfolded", bounds(strip) == null && bounds(pane) != null)
        assertEquals("the pane's foot: $feet", 1, feet.size)
        assertEquals("the strip's foot: $stripFeet", 1, stripFeet.size)
    }

    @Test
    fun pureBlackIsBlackUnderThePage() {
        open(Seed(Seed.SETTINGS.copy(pureBlack = true, themeMode = ThemeMode.DARK)))
        // The glass away: the page alone.
        compose.onRoot().performTouchInput { click(center) }
        rest(SHEET_MS)
        capture("page_pure_black", kept = false)
        val picture = BitmapFactory.decodeFile("build/outputs/screens/page_pure_black.png")
        // Its two margins, from the top to the foot.
        val colours = (0 until picture.height).flatMap { y -> listOf(picture.getPixel(3, y), picture.getPixel(picture.width - 4, y)) }.toSet()
        assertEquals(setOf(Color.BLACK), colours)
    }

    @Test
    @Config(qualifiers = ARABIC)
    fun inArabicTheSwipeUncoversItsAction() {
        open(Seed(marks = Seed.MARKS))
        tap(R.string.index, SHEET_MS)
        tap(R.string.saved)
        val row = named("67:1")
        val still = bounds(row)!!
        val step = with(compose.density) { 12.dp.toPx() }
        for (towards in listOf(1f, -1f)) {
            compose.onAllNodes(row).onLast().performTouchInput {
                down(center)
                repeat(6) { moveBy(Offset(towards * step, 0f)) }
            }
            rest(STEP_MS)
            val moved = compose.onAllNodes(row).fetchSemanticsNodes().last().let { it.positionInRoot.x - still.left }
            val action = bounds(hasText(string(R.string.remove_bookmark)))!!
            assertTrue("the row goes with the finger: $moved", moved * towards > 0f)
            assertTrue("the action on the side uncovered: $action", (action.center.x < still.center.x) == (towards > 0f))
            compose.onAllNodes(row).onLast().performTouchInput { cancel() }
            rest(SHEET_MS)
        }
        compose.onAllNodes(row).onLast().performTouchInput {
            down(center)
            repeat(12) { moveBy(Offset(step, 0f)) }
            up()
        }
        rest(SHEET_MS)
        assertTrue("removed", !shown("67:1"))
    }

    /**
     * The shared dialog's own button is in the phone's language too.
     * https://developer.android.com/develop/ui/compose/testing/apis
     */
    @Test
    @Config(qualifiers = ARABIC)
    fun inArabicAChoiceIsCancelledInArabic() {
        open()
        tap(R.string.settings, SHEET_MS)
        for (choice in listOf(R.string.riwayah, R.string.theme, R.string.text_size, R.string.spacing, R.string.language, R.string.updates)) {
            choose(choice)
            val button = named("إلغاء")
            assertTrue("${string(choice)}: no Arabic button", bounds(button) != null)
            assertTrue("${string(choice)}: a button in English", !shown("Cancel"))
            compose.onAllNodes(button).onLast().performClick()
            rest(SHEET_MS)
            assertTrue("${string(choice)}: closed", bounds(button) == null)
        }
    }

    @Test
    fun aSwitchRowIsOneControl() {
        open()
        tap(R.string.settings, SHEET_MS)
        for (control in compose.onAllNodes(isToggleable()).fetchSemanticsNodes()) {
            assertEquals(Role.Switch, control.config[SemanticsProperties.Role])
            assertTrue("a switch says what it sets", SemanticsProperties.Text in control.config)
        }
        val title = string(R.string.keep_screen_on)
        val row = hasText(title, substring = true) and isToggleable()
        fun state() = compose.onNode(row).fetchSemanticsNode().config[SemanticsProperties.ToggleableState]
        val before = settings.current.keepScreenOn
        assertEquals(ToggleableState(before), state())
        choose(compose.onNode(row).fetchSemanticsNode().config[SemanticsProperties.Text].first().text)
        assertEquals(!before, settings.current.keepScreenOn)
        assertEquals(ToggleableState(!before), state())
    }
}
