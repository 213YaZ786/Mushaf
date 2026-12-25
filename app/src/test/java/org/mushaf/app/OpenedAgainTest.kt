package org.mushaf.app

import android.app.Application
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.mushaf.app.Stores.Companion.pass
import org.mushaf.app.core.quran.AyahKey
import org.mushaf.app.di.appModule
import org.mushaf.app.feature.hifz.HifzPane
import org.mushaf.app.feature.hifz.Session
import org.mushaf.app.feature.hifz.SessionKind
import org.mushaf.app.feature.mushaf.Reader
import org.mushaf.app.feature.mushaf.WordShow
import org.mushaf.app.feature.recite.Recite
import org.mushaf.app.feature.recite.ReciteState
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * What the reader does with the screen changes nothing he did not ask for:
 * https://developer.android.com/guide/components/activities/testing#recreate
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36])
class OpenedAgainTest {

    @Before
    fun app() {
        startKoin { androidContext(RuntimeEnvironment.getApplication()); modules(appModule) }
    }

    @After
    fun over() = stopKoin()

    private val reader get() = GlobalContext.get().get<Reader>()

    private fun widget() = Intent(RuntimeEnvironment.getApplication(), MainActivity::class.java).putExtra(MainActivity.PAGE, 120)

    @Test
    fun theWidgetsPageIsOpenedOnce() {
        val first = Robolectric.buildActivity(MainActivity::class.java, widget()).create()
        assertEquals(120, reader.goTo.value)
        reader.wentTo()
        // The screen turned: Android makes the activity again, with the same intent.
        val state = Bundle().also { first.saveInstanceState(it) }
        Robolectric.buildActivity(MainActivity::class.java, widget()).create(state)
        assertNull("the widget's page again", reader.goTo.value)
        // From the recent apps, after Back: no saved state, the same intent.
        Robolectric.buildActivity(MainActivity::class.java, widget().addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)).create()
        assertNull("the widget's page again", reader.goTo.value)
        // The widget tapped while the app is open.
        first.newIntent(widget())
        assertEquals(120, reader.goTo.value)
    }

    @Test
    fun theRecitationGoesOnWithTheHifzPaneHidden() {
        val recite = GlobalContext.get().get<Recite>()
        // Listening, as after the microphone's button: this test has no microphone.
        @Suppress("UNCHECKED_CAST")
        val heard = Recite::class.java.getDeclaredField("_state").apply { isAccessible = true }.get(recite) as MutableStateFlow<ReciteState>
        val session = mutableStateOf<Session?>(Session(SessionKind.REVISION, 604, setOf(AyahKey(112, 1)), WordShow.HIDDEN))
        val visible = mutableStateOf(true)
        val activity = Robolectric.buildActivity(ComponentActivity::class.java).setup().get()
        activity.setContent { HifzPane(session.value, emptyList(), visible.value) }
        pass(1_000)
        heard.value = ReciteState(listening = true)
        // A tap on the page hides the pane: the voice is still followed.
        visible.value = false
        pass(1_000)
        assertTrue("a tap on the page ended it", recite.state.value.listening)
        visible.value = true
        pass(1_000)
        assertTrue(recite.state.value.listening)
        // The session over, it is over too.
        session.value = null
        pass(1_000)
        assertFalse(recite.state.value.listening)
    }
}
