package org.mushaf.app.core.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * What the reader says, records or films never leaves the phone. These
 * checks fail the build (and so the release) the day a change would let it.
 */
class PrivacyTest {

    private val main = File("src/main")
    private val sources = main.walkTopDown().filter { it.isFile && (it.extension == "kt" || it.extension == "cpp") }.toList()
    private val manifest = File(main, "AndroidManifest.xml").readText()

    @Test
    fun theAppAsksOnlyForWhatItNeeds() {
        val asked = Regex("""uses-permission[^>]*?android:name="([^"]+)"""").findAll(manifest).map { it.groupValues[1] }.toSet()
        assertEquals(
            setOf(
                "android.permission.INTERNET",
                "android.permission.REQUEST_INSTALL_PACKAGES",
                // The update installs silently when the user leaves the app.
                "android.permission.UPDATE_PACKAGES_WITHOUT_USER_ACTION",
                "android.permission.POST_NOTIFICATIONS",
                "android.permission.FOREGROUND_SERVICE",
                "android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK",
                "android.permission.FOREGROUND_SERVICE_DATA_SYNC",
                "android.permission.WAKE_LOCK",
                // Reciting from memory, heard on the phone itself.
                "android.permission.RECORD_AUDIO"
            ),
            asked
        )
    }

    @Test
    fun theMicrophoneIsNeverOpenInTheBackground() {
        // Without a microphone service, Android gives the microphone to the app only while it is on screen.
        assertTrue(Regex("""foregroundServiceType="[^"]*(microphone|camera)""").find(manifest) == null)
    }

    @Test
    fun nothingIsSent() {
        val forbidden = listOf(
            // A request that carries a body: an upload.
            "doOutput = true", "setDoOutput(true)", "\"POST\"", "\"PUT\"", "\"PATCH\"",
            // Other ways out: raw sockets, web pages, other HTTP clients.
            "java.net.Socket", "DatagramSocket", "WebView", "okhttp", "ktor",
            // Recording to a file, or the camera.
            "setOutputFile", "MediaMuxer", "CameraManager", "android.hardware.camera", "CameraX",
            // In the speech engine: no file written, no network.
            "fopen(", "fwrite(", "socket("
        )
        val found = sources.flatMap { f ->
            val text = SourceReader(f.readText(), f.path).read()
            forbidden.filter { it in text }.map { "${f.path}: $it" }
        }
        assertEquals(emptyList<String>(), found)
    }

    @Test
    fun onlyTheSpeechScreenOpensTheMicrophone() {
        val users = sources.filter { "AudioRecord(" in SourceReader(it.readText(), it.path).read() }.map { it.name }
        assertEquals(listOf("Recite.kt"), users)
    }

    @Test
    fun aCommentIsNotCode() {
        // Let by: a line's comment, a block's.
        assertEquals("val a = 1 \nval b = 2", SourceReader("val a = 1 // WebView(\"POST\")\nval b = 2", "line").read())
        assertEquals("val a = 1  + 2", SourceReader("val a = 1 /* WebView\n * isn't \"open */ + 2", "block").read())
        assertEquals("", SourceReader("// WebView", "end").read())
        // Still found: what a string holds, and the code after it.
        for (kept in listOf(
            "val a = \"https://x\"; WebView(a)",
            "val a = \"a\\\"//\"; WebView(a)",
            "val a = \"\"\"\"https://x\\\"\"\"\"; WebView(a)",
            "val a = \"\${b(\"https://x\") { \"}\" }}//\"; WebView(a)",
            "val a = $$\"\${\"; val b = \"//\"; WebView(b)",
            "val a = '\"'; val b = '\\''; val c = '/'; WebView(\"//\")",
            "a / b; \"\"; request(\"POST\")"
        )) assertEquals(kept, SourceReader(kept, "kept").read())
    }
}

/** A source's code: its comments left out, for what they cite sends nothing, its strings kept as they are written. */
private class SourceReader(private val buffer: String, private val name: String) {

    private val limit = buffer.length
    private var pos = 0
    private val code = StringBuilder()

    fun read(): String {
        appendCode(template = false)
        return code.toString()
    }

    // The strings and their templates, as Kotlin's own lexer opens and closes them (STRING, RAW_STRING, LONG_TEMPLATE_ENTRY):
    // https://raw.githubusercontent.com/JetBrains/kotlin/master/compiler/psi/parser/src/org/jetbrains/kotlin/lexer/Kotlin.flex#L126-L217
    private fun appendCode(template: Boolean) {
        var lBraceCount = 0
        while (true) {
            val c = nextNonComment()
            if (c == -1) {
                if (template) throw syntaxError("Unterminated template")
                return
            }
            val interpolationPrefix = code.takeLastWhile { it == '$' }.length
            code.append(c.toChar())
            when (c.toChar()) {
                '\'' -> nextQuotedValue("'", interpolationPrefix)
                '"' -> if (buffer.startsWith("\"\"", pos)) {
                    pos += 2
                    code.append("\"\"")
                    nextQuotedValue("\"\"\"", interpolationPrefix)
                } else {
                    nextQuotedValue("\"", interpolationPrefix)
                }
                '{' -> lBraceCount++
                '}' -> {
                    if (template && lBraceCount == 0) return
                    lBraceCount--
                }
            }
        }
    }

    // https://raw.githubusercontent.com/google/gson/main/gson/src/main/java/com/google/gson/stream/JsonReader.java#nextNonWhitespace
    // Spaces are code here, and a # opens no comment in Kotlin or C++.
    private fun nextNonComment(): Int {
        while (true) {
            if (pos == limit) return -1
            val c = buffer[pos++].code
            if (c != '/'.code || pos == limit) return c
            when (buffer[pos]) {
                '*' -> {
                    // skip a /* c-style comment */
                    pos++
                    if (!skipTo("*/")) throw syntaxError("Unterminated comment")
                    pos += 2
                }
                '/' -> {
                    // skip a // end-of-line comment
                    pos++
                    skipToEndOfLine()
                }
                else -> return c
            }
        }
    }

    // https://raw.githubusercontent.com/google/gson/main/gson/src/main/java/com/google/gson/stream/JsonReader.java#skipToEndOfLine
    // The line's end is left to the caller: it is code.
    private fun skipToEndOfLine() {
        while (pos < limit) {
            val c = buffer[pos]
            if (c == '\n' || c == '\r') break
            pos++
        }
    }

    // https://raw.githubusercontent.com/google/gson/main/gson/src/main/java/com/google/gson/stream/JsonReader.java#skipTo
    private fun skipTo(toFind: String): Boolean {
        val length = toFind.length
        while (pos + length <= limit) {
            if (buffer.startsWith(toFind, pos)) return true
            pos++
        }
        return false
    }

    // https://raw.githubusercontent.com/google/gson/main/gson/src/main/java/com/google/gson/stream/JsonReader.java#nextQuotedValue
    private fun nextQuotedValue(quote: String, interpolationPrefix: Int) {
        val requiredInterpolationPrefix = maxOf(interpolationPrefix, 1)
        var dollars = 0
        while (pos < limit) {
            if (buffer.startsWith(quote, pos)) {
                pos += quote.length
                code.append(quote)
                // Some quotes at the end of a raw string, as """ "foo"""": the last three close it.
                while (quote.length == 3 && pos < limit && buffer[pos] == '"') code.append(buffer[pos++])
                return
            }
            val c = buffer[pos++]
            code.append(c)
            when {
                quote.length == 1 && c == '\\' -> readEscapeCharacter()
                quote.length == 1 && c == '\n' -> throw syntaxError("Unterminated string")
                quote != "'" && c == '{' && dollars >= requiredInterpolationPrefix -> appendCode(template = true)
            }
            dollars = if (c == '$') dollars + 1 else 0
        }
        throw syntaxError("Unterminated string")
    }

    // https://raw.githubusercontent.com/google/gson/main/gson/src/main/java/com/google/gson/stream/JsonReader.java#readEscapeCharacter
    // Kept as it is written: the checks look for the code's own words.
    private fun readEscapeCharacter() {
        if (pos == limit) throw syntaxError("Unterminated escape sequence")
        code.append(buffer[pos++])
    }

    private fun syntaxError(message: String) =
        AssertionError("$message: $name, line ${buffer.take(pos).count { it == '\n' } + 1}")
}
