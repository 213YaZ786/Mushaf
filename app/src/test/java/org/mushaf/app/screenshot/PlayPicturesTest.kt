package org.mushaf.app.screenshot

import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test
import org.koin.core.context.GlobalContext
import org.mushaf.app.R
import org.mushaf.app.core.stt.Heard
import org.mushaf.app.feature.recite.Recite
import org.mushaf.app.feature.recite.ReciteState
import org.robolectric.annotation.Config

/**
 * Play: the children and their path through Juz 'Amma, a surah's games, each game, its end.
 * https://raw.githubusercontent.com/takahirom/roborazzi/main/sample-android/src/test/java/com/github/takahirom/roborazzi/sample/ComposeTest.kt#composable
 */
class PlayPicturesTest : ScreenshotBase() {

    private fun openPlay() {
        open(Seed(children = Seed.CHILDREN, more = { Seed.timed(it, 113, 5, reciter = 168); Seed.timed(it, 113, 5, reciter = 12) }))
        tap(R.string.games, SHEET_MS)
    }

    private fun openGames() {
        openPlay()
        tap("Al-Falaq", SHEET_MS)
    }

    @Test
    fun thePath() {
        openPlay()
        shot("play")
        tap(Seed.CHILDREN.list.last().name)
        shot("play_child", Kept.NONE)
    }

    @Test
    fun theGames() {
        openGames()
        shot("games")
        tap(R.string.game_listen, SHEET_MS)
        tap(R.string.listen)
        shot("game_listen", Kept.NIGHT)
        tap(R.string.back, SHEET_MS)
        tap(R.string.game_build, SHEET_MS)
        shot("game_build")
        tap(R.string.back, SHEET_MS)
        tap(R.string.game_match, SHEET_MS)
        shot("game_match", Kept.NIGHT)
        tap(R.string.back, SHEET_MS)
        choose(R.string.game_which, SHEET_MS)
        shot("game_which", Kept.NONE)
    }

    @Test
    fun aGameToItsEnd() {
        openGames()
        tap(R.string.game_missing, SHEET_MS)
        shot("game_missing", Kept.NIGHT)
        val choice = hasClickAction() and !hasContentDescription(string(R.string.back)) and !hasText(string(R.string.next))
        for (ayah in 1..5) {
            compose.onAllNodes(choice).onFirst().performClick()
            rest()
            if (ayah == 1) shot("game_missing_said", Kept.NONE)
            tap(R.string.next)
        }
        rest(OPENING_MS)
        shot("game_over", Kept.NIGHT)
    }

    @Test
    fun theSurahRecited() {
        openGames()
        choose(R.string.game_recite, SHEET_MS)
        // The words heard so far, as the microphone would give them: this machine has none.
        @Suppress("UNCHECKED_CAST")
        val heard = Recite::class.java.getDeclaredField("_state").apply { isAccessible = true }.get(GlobalContext.get().get<Recite>()) as MutableStateFlow<ReciteState>
        heard.value = ReciteState(listening = true, marks = (0..8).associateWith { if (it == 4) Heard.SKIPPED else if (it == 6) Heard.CLOSE else Heard.RIGHT }, next = 9)
        rest()
        shot("game_recite")
    }

    @Test
    @Config(fontScale = 2f)
    fun largeText() {
        openPlay()
        shot("play_font200", Kept.NONE, themes = listOf(false))
    }
}
