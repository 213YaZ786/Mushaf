package org.mushaf.app.core.common

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mushaf.app.data.marks.Marks
import org.mushaf.app.core.quran.AyahKey
import org.mushaf.app.core.quran.Riwayah
import org.mushaf.app.data.settings.SettingsStore

/**
 * What the reader wrote is written off the main thread, and never lost without a word: the cases of
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/datastore/datastore-core/src/commonTest/kotlin/androidx/datastore/core/SingleProcessDataStoreTest.kt
 */
class KeptFilesTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val file get() = File(folder.root, "settings.json")

    /** The disk's thread, moved on by hand. */
    private val waiting = ArrayDeque<Runnable>()
    private fun write() { while (waiting.isNotEmpty()) waiting.removeFirst().run() }

    private val kept by lazy { KeptFiles(folder.root) { waiting += it } }

    private fun aside() = folder.root.listFiles()!!.filter { it.name.startsWith("settings.json.corrupt.") }

    @Test
    fun aFileThatCannotBeReadIsSetAsideNotWrittenOver() {
        file.writeText("""{"page": 300, "lastHea""")
        val settings = SettingsStore(kept)
        assertEquals(FileTrouble.UNREADABLE, kept.trouble.value)
        settings.update { it.copy(page = 2) }
        write()
        assertEquals("""{"page": 300, "lastHea""", aside().single().readText())
        assertEquals(2, SettingsStore(KeptFiles(folder.root)).current.page)
        kept.told()
        assertNull(kept.trouble.value)
    }

    @Test
    fun aFileThatIsNotThereIsNoTrouble() {
        SettingsStore(kept)
        assertNull(kept.trouble.value)
    }

    @Test
    fun aWriteThatFailsIsSaidKeptAndTriedAgain() {
        val settings = SettingsStore(kept)
        val marks = Marks(kept, Riwayah.HAFS)
        // Something in the way: the file cannot take its name.
        File(file, "in the way").apply { parentFile!!.mkdirs() }.writeText("x")
        settings.update { it.copy(page = 77) }
        write()
        assertEquals(FileTrouble.NOT_SAVED, kept.trouble.value)
        assertEquals(77, settings.current.page)
        file.deleteRecursively()
        // The next write, of any file, takes it along.
        marks.toggleBookmark(AyahKey(2, 255))
        write()
        assertEquals(77, SettingsStore(KeptFiles(folder.root)).current.page)
        assertTrue(Marks(KeptFiles(folder.root), Riwayah.HAFS).isBookmarked(AyahKey(2, 255)))
    }

    @Test
    fun theSettingsAreWrittenOffTheThreadThatChangesThem() {
        val settings = SettingsStore(kept)
        settings.update { it.copy(page = 3) }
        settings.update { it.copy(page = 4) }
        assertFalse("written on the caller's thread", file.exists())
        // Read before it is on the disk: the last state all the same.
        settings.reload()
        assertEquals(4, settings.current.page)
        write()
        assertEquals(4, SettingsStore(KeptFiles(folder.root)).current.page)
    }
}
