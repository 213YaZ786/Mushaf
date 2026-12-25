package org.mushaf.app.data.backup

import android.content.ContentResolver
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.SetSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import org.mushaf.app.core.common.KeptFiles
import org.mushaf.app.data.play.Star
import org.mushaf.app.feature.hifz.HifzSession
import org.mushaf.app.feature.listen.Listen
import org.mushaf.app.feature.mushaf.Reader
import org.mushaf.app.data.hifz.Hifz
import org.mushaf.app.data.hifz.HifzFile
import org.mushaf.app.data.khatmah.Khatmah
import org.mushaf.app.data.khatmah.KhatmahPlan
import org.mushaf.app.data.marks.Marks
import org.mushaf.app.data.marks.MarksFile
import org.mushaf.app.data.play.Children
import org.mushaf.app.data.play.Stars
import org.mushaf.app.data.settings.Settings
import org.mushaf.app.data.settings.SettingsStore

/** The file a backup is: what it is, when it was made, each of the reader's own files. */
@Serializable
data class BackupFile(val format: String, val version: Int, val made: Long, val files: Map<String, JsonElement>)

/**
 * The reader's own things in one file they keep where they want (the
 * phone, a card, their own cloud): bookmarks, notes and collections, hifz,
 * khatmah, the children's stars, the settings. Nothing is sent anywhere;
 * the file goes only where the reader saves it. A file read back is checked
 * whole before anything is replaced: a part that is not what it should be
 * refuses the file.
 */
class Backup(
    private val resolver: ContentResolver,
    private val kept: KeptFiles,
    private val settings: SettingsStore,
    private val marks: Marks,
    private val hifz: Hifz,
    private val khatmah: Khatmah,
    private val stars: Stars,
    private val listen: Listen,
    private val session: HifzSession,
    private val reader: Reader
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    /** Each file kept, with the shape it must have. */
    private val parts: Map<String, KSerializer<*>> = mapOf(
        "settings.json" to Settings.serializer(),
        "marks.json" to MarksFile.serializer(),
        "marks-warsh.json" to MarksFile.serializer(),
        "hifz.json" to HifzFile.serializer(),
        "hifz-warsh.json" to HifzFile.serializer(),
        "khatmah.json" to KhatmahPlan.serializer(),
        "children.json" to Children.serializer(),
        // The stars won before there were children, the first child's as long as children.json is not there.
        "stars.json" to MapSerializer(Int.serializer(), SetSerializer(Star.serializer()))
    )

    /**
     * Writes the backup to [uri]: the files there are, what waits to be written included. "wt": a longer file already
     * there is emptied first, else its tail stays after the backup and the restore refuses it.
     */
    suspend fun write(uri: Uri) = withContext(Dispatchers.IO) {
        val files = parts.mapNotNull { (name, serializer) ->
            kept.loadFromDisk(name) { text -> json.parseToJsonElement(text).also { json.decodeFromJsonElement(serializer, it) } }
                ?.let { name to it }
        }.toMap()
        val text = json.encodeToString(BackupFile.serializer(), BackupFile(FORMAT, 1, System.currentTimeMillis(), files))
        resolver.openOutputStream(uri, "wt")!!.use { it.write(text.toByteArray()) }
    }

    /** Reads a backup from [uri] and puts it in place; false when it is not one, then nothing changes. */
    suspend fun read(uri: Uri): Boolean = withContext(Dispatchers.IO) {
        val text = resolver.openInputStream(uri)!!.use { stream ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(64 shl 10)
            while (true) {
                val n = stream.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
                if (out.size() > MAX_BYTES) return@withContext false
            }
            out.toString(Charsets.UTF_8.name())
        }
        val backup = runCatching { json.decodeFromString(BackupFile.serializer(), text) }.getOrNull() ?: return@withContext false
        if (backup.format != FORMAT || backup.version != 1 || backup.files.isEmpty()) return@withContext false
        // Every part known, and each one of the shape the app reads.
        val checked = backup.files.mapValues { (name, element) ->
            val serializer = parts[name] ?: return@withContext false
            runCatching { json.decodeFromJsonElement(serializer, element) }.getOrNull() ?: return@withContext false
            element.toString()
        }
        // What plays and the hifz session write as they go: stopped first, else they write over what is restored.
        withContext(Dispatchers.Main) { listen.stop(); session.stop() }
        kept.replace(checked)
        settings.reload()
        marks.use(settings.current.riwayah)
        marks.reload()
        hifz.use(settings.current.riwayah)
        hifz.reload()
        khatmah.reload()
        stars.reload()
        // The mushaf goes to the backup's page, instead of writing over it the one it was left at.
        reader.go(settings.current.page, restored = true)
        true
    }

    companion object {
        const val FORMAT = "mushaf-backup"
        /** Far more than any reader's notes; a bigger file is not a backup. */
        const val MAX_BYTES = 8 shl 20
    }
}
