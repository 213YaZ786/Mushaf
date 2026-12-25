package org.mushaf.app.core.audio

import android.app.Application
import androidx.media3.common.Player
import androidx.media3.session.MediaSession
import java.util.concurrent.CountDownLatch
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.mushaf.app.FakeHttps
import org.mushaf.app.Shown
import org.mushaf.app.Stores
import org.mushaf.app.Stores.Companion.pass
import org.mushaf.app.Stores.Companion.settle
import org.mushaf.app.core.quran.AyahKey
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * The app closed at the end of a surah, the next one slow to come: the service waits for it, and ends once nothing comes.
 * https://robolectric.org/javadoc/4.16/org/robolectric/Robolectric.html
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36])
class PlaybackServiceTest {

    private lateinit var stores: Stores

    @Before
    fun closed() {
        stores = Stores(RuntimeEnvironment.getApplication())
        startKoin { modules(module { single { stores.listen } }) }
        Shown.now = false
    }

    @After
    fun over() = stopKoin()

    @Test
    fun itWaitsForASlowSurahThenEnds() {
        val latch = CountDownLatch(1)
        FakeHttps.answer { latch.await(); null }
        stores.listen.play(AyahKey(2, 1))
        val controller = Robolectric.buildService(PlaybackService::class.java).create()
        val service = controller.get()
        val session = PlaybackService::class.java.getDeclaredField("session").apply { isAccessible = true }.get(service) as MediaSession
        // The recording is over: with nothing in it, the player says so at once.
        session.player.prepare()
        assertEquals(Player.STATE_ENDED, session.player.playbackState)
        pass(20_000)
        assertTrue(stores.listen.asking)
        assertFalse("ended while the next surah is on its way", shadowOf(service).isStoppedBySelf)
        assertTrue(stores.listen.state.value.active)
        // Not found: nothing more is coming, the service goes and the pane closes.
        latch.countDown()
        settle("not found") { !stores.listen.asking }
        pass(3_500)
        assertTrue(shadowOf(service).isStoppedBySelf)
        assertFalse(stores.listen.state.value.active)
        controller.destroy()
    }
}
