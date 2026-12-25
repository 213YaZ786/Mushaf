package org.mushaf.app.feature.listen

import android.app.Application
import androidx.media3.common.C
import java.io.File
import java.util.concurrent.CountDownLatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mushaf.app.FakeHttps
import org.mushaf.app.Shown
import org.mushaf.app.Stores
import org.mushaf.app.Stores.Companion.pass
import org.mushaf.app.Stores.Companion.settle
import org.mushaf.app.Stores.Companion.voice
import org.mushaf.app.core.quran.AyahKey
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * The recitation starts, waits and stops as asked. The voice goes with the main looper's clock, which each test moves on:
 * https://developer.android.com/training/testing/local-tests/robolectric
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36])
class ListenTest {

    private lateinit var stores: Stores
    private val listen get() = stores.listen
    private val player get() = stores.player
    private val state get() = listen.state.value

    @Before
    fun aSurahTimed() {
        stores = Stores(RuntimeEnvironment.getApplication())
        stores.timed(1)
        Shown.now = true
        FakeHttps.offline()
    }

    /** Surah 2's timing comes when the latch opens. */
    private fun slow(): CountDownLatch {
        val latch = CountDownLatch(1)
        asked = false
        FakeHttps.answer { url -> asked = true; latch.await(); if ("chapter=2&" in url) Stores.answer(2).toByteArray() else null }
        return latch
    }

    @Volatile private var asked = false

    /** Surah 2 asked of the server, not answered yet: https://robolectric.org/blog/2019/06/04/paused-looper/ */
    private fun waits() {
        listen.play(AyahKey(2, 1))
        settle("asked") { asked }
    }

    private fun plays(key: AyahKey) {
        listen.play(key)
        settle("$key heard") { player.isPlaying && state.key == key }
    }

    /** The voice at the end of 1:1, the reader's turn begun. */
    private fun turn(each: Long = 1_000) {
        stores.settings.update { it.copy(yourTurn = true) }
        stores.timed(1, each = each)
        plays(AyahKey(1, 1))
        pass(each - 50)
        assertTrue(state.yourTurn)
        assertFalse(player.isPlaying)
    }

    private fun quietForGood() {
        assertFalse(state.yourTurn)
        pass(120_000)
        assertFalse("it recites again", player.playWhenReady)
        assertFalse(state.yourTurn)
    }

    @Test
    fun stoppedWhileItsSurahLoadsItStaysStopped() {
        val latch = slow()
        waits()
        assertTrue(state.active)
        listen.stop()
        latch.countDown()
        settle("the surah kept") { File(stores.context.filesDir, "recitations/7/2.json").exists() }
        // Its answer has the time to come to the main thread.
        repeat(100) { Thread.sleep(2); pass(20) }
        assertEquals("the voice starts after Stop", 0, player.items.size)
        assertFalse(state.active)
    }

    @Test
    fun ofTwoQuickChoicesTheLastIsHeard() {
        val latch = slow()
        waits()
        plays(AyahKey(1, 3))
        latch.countDown()
        settle("the surah kept") { File(stores.context.filesDir, "recitations/7/2.json").exists() }
        repeat(100) { Thread.sleep(2); pass(5) }
        assertEquals(listOf(voice(1)), player.items.map { it.localConfiguration!!.uri.toString() })
        assertEquals(AyahKey(1, 3), state.key)
    }

    @Test
    fun aGameLeftMidwayLeavesNothingOfItsOwn() {
        stores.timed(1, reciter = 6)
        listen.playOnce(AyahKey(1, 2), reciter = 6)
        settle("the game's voice") { player.isPlaying }
        assertEquals(voice(1, 6), player.items.last().localConfiguration!!.uri.toString())
        listen.stop()
        plays(AyahKey(1, 2))
        // The reader's own voice, the recording whole, on past the game's ayah.
        assertEquals(voice(1), player.items.last().localConfiguration!!.uri.toString())
        assertEquals(C.TIME_END_OF_SOURCE, player.items.last().clippingConfiguration.endPositionMs)
        pass(2_000)
        assertEquals(AyahKey(1, 4), state.key)
        assertTrue(player.isPlaying)
    }

    @Test
    fun aChoiceDuringAGameIsNotCutAtItsAyah() {
        listen.playOnce(AyahKey(1, 2))
        settle("the game's ayah") { player.isPlaying }
        plays(AyahKey(1, 5))
        assertEquals(C.TIME_END_OF_SOURCE, player.items.last().clippingConfiguration.endPositionMs)
    }

    @Test
    fun theHeadphonesPulledDuringATurnEndIt() {
        turn()
        player.unplugged()
        quietForGood()
    }

    @Test
    fun aCallDuringATurnEndsIt() {
        turn()
        player.call(true)
        pass(5_000)
        player.call(false)
        quietForGood()
    }

    @Test
    fun theSleepTimerDuringATurnEndsIt() {
        turn(each = 30_000)
        listen.setSleep(Sleep.At(System.currentTimeMillis(), 0))
        pass(12_000)
        assertNull(listen.sleep.value)
        quietForGood()
    }

    @Test
    fun playDuringATurnGoesOnAndDoesNotGiveItAgain() {
        turn()
        listen.toggle()
        pass(300)
        assertFalse("the same turn again", state.yourTurn)
        assertTrue(player.isPlaying)
        assertEquals(AyahKey(1, 2), state.key)
        // The next ayah's own turn comes as ever.
        pass(700)
        assertTrue(state.yourTurn)
    }

    @Test
    fun skippedDuringATurnTheTurnIsOver() {
        turn()
        listen.skip(1)
        settle("the next ayah") { player.playWhenReady }
        assertFalse(state.yourTurn)
        pass(500)
        assertTrue(player.isPlaying)
        assertEquals(AyahKey(1, 2), state.key)
    }

    @Test
    fun afterTheConnectionIsLostPlayPlays() {
        plays(AyahKey(1, 3))
        player.fail()
        assertTrue(state.failed && state.notKept)
        listen.toggle()
        assertTrue("Play does nothing", player.isPlaying)
        assertFalse(state.failed)
    }

    @Test
    fun aSurahNotFoundOfflineIsAskedAgainByPlay() {
        listen.play(AyahKey(2, 4))
        settle("said") { state.failed }
        assertTrue(state.notKept)
        FakeHttps.answer { Stores.answer(2).toByteArray() }
        listen.toggle()
        settle("surah 2") { player.isPlaying }
        pass(100)
        assertEquals(AyahKey(2, 4), state.key)
    }

    @Test
    fun theNextSurahIsWaitedForAsLongAsItTakes() {
        val latch = slow()
        plays(AyahKey(1, 7))
        player.end()
        pass(30_000)
        // Said as going on: the service and the updates wait for it.
        assertTrue(listen.asking)
        assertTrue(state.busy)
        latch.countDown()
        settle("surah 2") { player.isPlaying }
        assertEquals(voice(2), player.items.last().localConfiguration!!.uri.toString())
        assertFalse(listen.asking)
    }

    @Test
    fun theTimerChangedWhileTheVoiceIsLoweredGivesItBack() {
        plays(AyahKey(1, 1))
        listen.setSleep(Sleep.At(System.currentTimeMillis(), 0))
        pass(4_000)
        assertTrue(player.volume < 0.8f)
        listen.setSleep(Sleep.At(System.currentTimeMillis() + 600_000, 10))
        assertEquals(1f, player.volume)
        pass(4_000)
        assertEquals(1f, player.volume)
    }

    @Test
    fun aReciterChangedKeepsThePassageFromItsStart() {
        stores.timed(1, reciter = 6)
        listen.play(AyahKey(1, 2), until = AyahKey(1, 4))
        settle("the passage") { player.isPlaying }
        pass(1_500)
        assertEquals(AyahKey(1, 3), state.key)
        listen.setReciter(6)
        settle("the other voice") { player.isPlaying && player.items.size == 2 }
        // From 1:3 to the end of 1:4, then again from 1:2, not from where the voice was changed.
        pass(2_000)
        assertEquals(1_000L, player.seeks.last())
        assertEquals(AyahKey(1, 2), state.key)
    }

    /** The updates wait while a recitation goes on, its silences included. */
    @Test
    fun theSilencesCountAsReciting() {
        turn()
        assertTrue(state.busy)
        assertTrue(ListenState(meaning = true).busy)
        assertTrue(ListenState(loading = true).busy)
        assertFalse(ListenState(active = true).busy)
        assertTrue("listen.state.value.busy" in File("src/main/java/org/mushaf/app/navigation/MushafApp.kt").readText())
    }
}
