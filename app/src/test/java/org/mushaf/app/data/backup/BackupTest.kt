package org.mushaf.app.data.backup

import android.app.Application
import android.content.ContentProvider
import android.content.ContentValues
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mushaf.app.Shown
import org.mushaf.app.Stores
import org.mushaf.app.Stores.Companion.onMain
import org.mushaf.app.Stores.Companion.pass
import org.mushaf.app.Stores.Companion.settle
import org.mushaf.app.core.quran.AyahKey
import org.mushaf.app.data.play.Star
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** The place the reader picked, which opens its file as it is asked: "w" writes over it, "wt" empties it first. */
class PickedPlace : ContentProvider() {
    /** https://developer.android.com/reference/android/content/ContentProvider#openFile(android.net.Uri,%20java.lang.String) */
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor =
        ParcelFileDescriptor.open(File(context!!.cacheDir, uri.lastPathSegment!!), ParcelFileDescriptor.parseMode(mode))

    override fun onCreate() = true
    override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, order: String?) = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0
}

/** https://developer.android.com/training/data-storage/shared/documents-files */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [36])
class BackupTest {

    private lateinit var stores: Stores
    private val place = Uri.parse("content://picked/mushaf.json")
    private val file get() = File(stores.context.cacheDir, "mushaf.json")

    @Before
    fun aPlace() {
        stores = Stores(RuntimeEnvironment.getApplication())
        Robolectric.buildContentProvider(PickedPlace::class.java).create("picked")
    }

    @Test
    fun writtenOverALongerFileItIsReadBack() {
        file.writeText("x".repeat(100_000))
        stores.settings.update { it.copy(page = 50) }
        onMain { stores.backup.write(place) }
        stores.settings.update { it.copy(page = 60) }
        assertTrue("the old file's tail is left", onMain { stores.backup.read(place) })
        assertEquals(50, stores.settings.current.page)
    }

    @Test
    fun theStarsWonBeforeTheNamesAreInIt() {
        val old = File(stores.context.filesDir, "stars.json").apply { writeText("""{"114": ["LISTENED"]}""") }
        stores.stars.reload()
        onMain { stores.backup.write(place) }
        old.delete()
        stores.stars.reload()
        assertTrue(stores.stars.stars.value.isEmpty())
        assertTrue(onMain { stores.backup.read(place) })
        assertEquals(mapOf(114 to setOf(Star.LISTENED)), stores.stars.stars.value)
    }

    @Test
    fun whatGoesOnDoesNotWriteOverWhatIsRestored() {
        Shown.now = true
        stores.timed(1)
        stores.settings.update { it.copy(page = 50, lastHeard = "2:255") }
        onMain { stores.backup.write(place) }
        // The reader goes on: page 60, the recitation and a revision under way.
        stores.reader.shown(60)
        stores.listen.play(AyahKey(1, 1))
        settle("the voice") { stores.player.isPlaying }
        onMain { stores.session.startRevision(60) }
        stores.reader.wentTo()
        assertTrue(onMain { stores.backup.read(place) })
        assertFalse(stores.listen.state.value.active)
        assertNull(stores.session.session.value)
        // The mushaf still shows page 60 until it has gone to the backup's.
        assertFalse(stores.reader.shown(60))
        pass(5_000)
        assertEquals("2:255", stores.settings.current.lastHeard)
        assertEquals(50, stores.settings.current.page)
        assertEquals(50, stores.reader.page.value)
        assertEquals(50, stores.reader.goTo.value)
        // There, it goes on as ever.
        assertTrue(stores.reader.shown(50))
        stores.reader.wentTo()
        assertTrue(stores.reader.shown(51))
        assertEquals(51, stores.settings.current.page)
    }

    /** https://developer.android.com/identity/data/autobackup#define-device-conditions */
    @Test
    fun theCloudCopyIsAskedEncrypted() {
        val rules = File("src/main/res/xml/data_extraction_rules.xml").readText()
        assertTrue("""<cloud-backup disableIfNoEncryptionCapabilities="true">""" in rules)
    }
}
