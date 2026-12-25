package org.mushaf.app.core.common

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What went wrong with the reader's own files, to be said on screen. */
enum class FileTrouble { UNREADABLE, NOT_SAVED }

/**
 * The reader's own files (settings, bookmarks, hifz, khatmah, stars), as Android keeps its own preferences: a store
 * changes in memory at once, its file is written after on the disk's thread, one commit at a time, an intermediate state
 * left out when a later one waits.
 * https://raw.githubusercontent.com/aosp-mirror/platform_frameworks_base/master/core/java/android/app/SharedPreferencesImpl.java#L672-L704
 *
 * Two things more than Android does: a write that fails is said, kept in memory and tried again with the next one; a file
 * that cannot be read is set aside under another name, never written over, as DataStore without a corruption handler:
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/datastore/datastore-core/src/commonMain/kotlin/androidx/datastore/core/DataStoreImpl.kt#readDataOrHandleCorruption
 * not ported: readDataOrHandleCorruption (point 13, the file is set aside in loadFromDisk instead of failing each read)
 */
class KeptFiles(private val dir: File, private val disk: Executor = Executors.newSingleThreadExecutor()) {

    /** The text a file must hold (null: no file), made when first needed. */
    private class MemoryCommit(text: () -> String?) {
        val text: String? by lazy(text)
    }

    private val lock = Any()
    private val writingToDiskLock = Any()

    /** The commits not on the disk yet, by file. */
    private val waiting = LinkedHashMap<String, MemoryCommit>()

    /** Files the phone could not read this time, though they may be sound: set aside before anything is written there. */
    private val held = mutableSetOf<String>()

    /** Whether the last write failed: said once, not at each page turned. */
    private var failed = false

    private val _trouble = MutableStateFlow<FileTrouble?>(null)
    val trouble: StateFlow<FileTrouble?> = _trouble.asStateFlow()

    /** The reader has been told. */
    fun told() {
        _trouble.value = null
    }

    /**
     * What [name] holds, read by [parse], its last commit first when the disk does not have it yet; null when there is no
     * file, or when it cannot be read, which is said.
     */
    fun <T : Any> loadFromDisk(name: String, parse: (String) -> T): T? {
        val commit = synchronized(lock) { waiting[name] }
        if (commit != null) return commit.text?.let(parse)
        val file = File(dir, name)
        if (!file.exists()) return null
        try {
            return parse(file.readText())
        } catch (_: IOException) {
            // The disk failed, not the file: the next launch may read it, so it keeps its name until something is written.
            synchronized(lock) { held += name }
        } catch (_: Exception) {
            if (backupCorruptFile(file) == null) synchronized(lock) { held += name }
        }
        _trouble.value = FileTrouble.UNREADABLE
        return null
    }

    /** Has [name] hold [text] from now on; null takes the file away. */
    fun enqueueDiskWrite(name: String, text: () -> String?) {
        synchronized(lock) { waiting[name] = MemoryCommit(text) }
        disk.execute { synchronized(writingToDiskLock) { writeToDisk() } }
    }

    /** Writes every commit waiting, those that failed before too. */
    private fun writeToDisk() {
        var result = true
        for ((name, commit) in synchronized(lock) { waiting.toMap() }) {
            try {
                writeToFile(File(dir, name), commit)
                // A later commit of the same file stays, for its own turn.
                synchronized(lock) { if (waiting[name] === commit) waiting.remove(name) }
            } catch (_: IOException) {
                result = false
            }
        }
        if (!result && !failed) _trouble.value = FileTrouble.NOT_SAVED
        failed = !result
    }

    /** https://raw.githubusercontent.com/aosp-mirror/platform_frameworks_base/master/core/java/android/app/SharedPreferencesImpl.java#writeToFile */
    private fun writeToFile(file: File, commit: MemoryCommit) {
        if (synchronized(lock) { file.name in held }) {
            if (file.exists() && backupCorruptFile(file) == null) throw IOException("${file.name} is held")
            synchronized(lock) { held -= file.name }
        }
        val text = commit.text
        if (text != null) file.writeTextAtomically(text) else Files.deleteIfExists(file.toPath())
    }

    /**
     * Moves [file] beside itself, under a name of its own; null when the phone refuses.
     * https://raw.githubusercontent.com/vitorpamplona/amethyst/HEAD/desktopApp/src/jvmMain/kotlin/com/vitorpamplona/amethyst/desktop/account/DesktopAccountStorage.kt#backupCorruptFile
     */
    private fun backupCorruptFile(file: File): File? {
        val backup = File(file.parent, "${file.name}.corrupt.${System.currentTimeMillis()}")
        return try {
            Files.move(file.toPath(), backup.toPath()).toFile()
        } catch (_: IOException) {
            null
        }
    }

    /**
     * Puts [files] (name to text) in place of the ones there: all written beside first, then renamed, so a full disk
     * changes nothing. What waited to be written under these names is dropped.
     */
    fun replace(files: Map<String, String>) = synchronized(writingToDiskLock) {
        val written = files.keys.associateWith { File(dir, "$it.restored") }
        try {
            for ((name, temp) in written) FileOutputStream(temp).use { str ->
                str.write(files.getValue(name).toByteArray())
                str.fd.sync()
            }
            synchronized(lock) { waiting.keys -= files.keys; held -= files.keys }
            for ((name, temp) in written) {
                Files.move(temp.toPath(), File(dir, name).toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            }
        } finally {
            written.values.forEach { it.delete() }
        }
    }
}
