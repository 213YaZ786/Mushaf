package org.mushaf.app.data

import android.app.Application
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mushaf.app.FakeHttps
import org.mushaf.app.Stores
import org.mushaf.app.Stores.Companion.onMain
import org.mushaf.app.Stores.Companion.settle
import org.mushaf.app.core.hifz.PageState
import org.mushaf.app.core.net.Net
import org.mushaf.app.core.quran.Riwayah
import org.mushaf.app.data.hifz.HifzFile
import org.mushaf.app.data.quran.PageFonts
import org.mushaf.app.data.quran.Script
import org.mushaf.app.data.sources.Sources
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * What the phone keeps for the reader is whole, or asked again: the timings, the page fonts, the hifz, the ayah heard
 * last. https://developer.android.com/training/testing/local-tests/robolectric
 */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36])
class KeptOnPhoneTest {

    private lateinit var stores: Stores
    private val files get() = stores.context.filesDir

    @Before
    fun aPhone() {
        stores = Stores(RuntimeEnvironment.getApplication())
        FakeHttps.offline()
    }

    @Test
    fun aTimingWithoutAyatIsNotKept() {
        FakeHttps.answer { Stores.answer(2, ayat = 0).toByteArray() }
        assertThrows(IllegalStateException::class.java) { runBlocking { stores.recitations.surah(7, 2) } }
        assertFalse(File(files, "recitations/7/2.json").exists())
    }

    @Test
    fun aTimingKeptWithoutAyatIsAskedAgain() {
        stores.timed(2, ayat = 0)
        FakeHttps.answer { Stores.answer(2).toByteArray() }
        assertEquals(7, runBlocking { stores.recitations.surah(7, 2) }.ayat.size)
        FakeHttps.offline()
        assertEquals(7, runBlocking { stores.recitations.surah(7, 2) }.ayat.size)
    }

    @Test
    fun newAyatOnAPagePlannedAreRevisedEveryDayAgain() {
        val hifz = stores.hifz
        val today = hifz.today()
        val ayat = runBlocking { stores.quran.ayat() }.filter { it.page == 50 }.map { it.key }
        // Half the page known for long, its next revision far away.
        runBlocking { hifz.setKnown(ayat.take(3), true) }
        val old = PageState(50, learnedOn = today - 200, due = today + 60, interval = 90, ease = 2.6f, reps = 8)
        stores.kept.enqueueDiskWrite("hifz.json") { kotlinx.serialization.json.Json.encodeToString(HifzFile(known = hifz.state.value.known, pages = listOf(old))) }
        hifz.reload()
        runBlocking { hifz.setKnown(ayat.drop(3), true) }
        val now = hifz.state.value.pages.single()
        assertEquals(today, now.learnedOn)
        assertEquals(today + 1, now.due)
        // What was known of it stays counted.
        assertEquals(8, now.reps)
        // The same ayat marked again are not new.
        stores.kept.enqueueDiskWrite("hifz.json") { kotlinx.serialization.json.Json.encodeToString(HifzFile(known = hifz.state.value.known, pages = listOf(old))) }
        hifz.reload()
        runBlocking { hifz.setKnown(ayat, true) }
        assertEquals(old, hifz.state.value.pages.single())
    }

    @Test
    fun theAyahHeardLastFollowsTheRiwayah() {
        stores.settings.update { it.copy(lastHeard = "1:3") }
        onMain { stores.riwayat.change(Riwayah.WARSH) }
        // Warsh counts the basmala of Al-Fatihah apart: the same words are its 1:2.
        assertEquals("1:2", stores.settings.current.lastHeard)
        onMain { stores.riwayat.change(Riwayah.HAFS) }
        assertEquals("1:3", stores.settings.current.lastHeard)
    }

    /** A font reduced to its table directory, a CPAL of two palettes and an hdmx: https://learn.microsoft.com/en-us/typography/opentype/spec/cpal */
    private fun font(): ByteArray = ByteArrayOutputStream().also { bytes ->
        DataOutputStream(bytes).apply {
            writeInt(0x00010000); writeShort(2); writeShort(32); writeShort(1); writeShort(0)
            writeBytes("CPAL"); writeInt(0); writeInt(44); writeInt(24)
            writeBytes("hdmx"); writeInt(0); writeInt(68); writeInt(4)
            writeShort(0); writeShort(1); writeShort(2); writeShort(2); writeInt(16)
            writeShort(0); writeShort(1)
            writeInt(0x000000ff); writeInt(-1)
            writeInt(0)
        }
    }.toByteArray()

    private fun ByteArray.has(tag: String) = String(this, Charsets.ISO_8859_1).contains(tag)

    /** The page fonts, page 1's fingerprint being [font]'s in a sources list of the test's own. */
    private fun fonts(): PageFonts {
        val sha = MessageDigest.getInstance("SHA-256").digest(font()).joinToString("") { "%02x".format(it) }
        val list = File("src/main/assets/sources.json").readText().replace(""""version": 1,""", """"version": 999999,""")
            .replace(""""fontHashes": {}""", """"fontHashes": {"print 1": "$sha", "tajweed 1": "$sha"}""")
        File(files, "sources.json").writeText(list)
        return PageFonts(stores.context, Sources(stores.context), CoroutineScope(Dispatchers.Default))
    }

    @Test
    fun aFontIsRepairedBeforeItHasItsName() {
        val fonts = fonts()
        FakeHttps.answer { font() }
        runBlocking { fonts.get(Script.PRINT, 1) }
        assertFalse(File(files, "fonts/print/p1.ttf").readBytes().has("hdmx"))
        // What a download leaves to do is done on the part: stopped there, there is no font to draw with.
        val target = File(files, "fonts/print/p2.ttf")
        var named = true
        assertThrows(IllegalStateException::class.java) {
            Net.download("https://verses.quran.foundation/p2.ttf", target, maxBytes = 1000, finish = { named = target.exists(); error("killed") })
        }
        assertFalse(named || target.exists())
    }

    @Test
    fun aFontKeptUnrepairedIsRepairedWhenShown() {
        val fonts = fonts()
        val old = File(files, "fonts/print/p1.ttf").apply { parentFile!!.mkdirs(); writeBytes(font()) }
        assertNotNull(fonts.family(Script.PRINT, 1))
        assertFalse(old.readBytes().has("hdmx"))
    }

    @Test
    fun theTajweedCopyIsNotMadeWhileDrawing() {
        val fonts = fonts()
        File(files, "fonts/tajweed/p1.ttf").apply { parentFile!!.mkdirs() }.writeBytes(font())
        // Asked by the page being drawn: nothing is copied under it, it is drawn again when the copy is there.
        assertNull(fonts.family(Script.TAJWEED, 1, dark = true))
        settle("the dark copy") { fonts.arrived.value > 0 }
        assertNotNull(fonts.family(Script.TAJWEED, 1, dark = true))
        assertTrue(File(files, "fonts/tajweed/dark/p1.ttf").exists())
    }
}
