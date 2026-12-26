package org.mushaf.app.screenshot

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.work.Configuration
import androidx.work.WorkManager
import java.io.File
import org.junit.Before
import org.junit.Test
import org.mushaf.app.R
import org.mushaf.app.data.settings.ThemeMode
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Settings and its dialogs, what is kept offline, About, the guide of the first launch.
 * https://raw.githubusercontent.com/takahirom/roborazzi/main/sample-android/src/test/java/com/github/takahirom/roborazzi/sample/ComposeTest.kt#composable
 */
class SettingsPicturesTest : ScreenshotBase() {

    private fun openSettings(seed: Seed = Seed()) {
        open(seed)
        tap(R.string.settings, SHEET_MS)
    }

    @Test
    fun theSettings() {
        openSettings()
        shot("settings")
        toTheEnd(3)
        shot("settings_end", Kept.NONE)
    }

    @Test
    fun theirDialogs() {
        openSettings()
        for ((row, name, kept) in listOf(
            Triple(R.string.riwayah, "settings_riwayah", Kept.DAY),
            Triple(R.string.pages, "settings_pages", Kept.NONE),
            Triple(R.string.text_size, "settings_text_size", Kept.DAY),
            Triple(R.string.updates, "settings_updates", Kept.NIGHT),
            Triple(R.string.language, "settings_language", Kept.NONE)
        )) {
            choose(row)
            shot(name, kept)
            tap(R.string.cancel)
        }
    }

    @Test
    fun aBackupReadAgain() {
        openSettings()
        choose(R.string.restore)
        // The system's picker gives a file which is no backup.
        val picked = Uri.parse("content://documents/other.json")
        shadowOf(compose.activity.contentResolver).registerInputStream(picked, "{}".byteInputStream())
        val asked = shadowOf(compose.activity).nextStartedActivityForResult
        shadowOf(compose.activity).receiveResult(asked.intent, Activity.RESULT_OK, Intent().setData(picked))
        rest()
        shot("settings_restore", Kept.NIGHT)
        tap(R.string.restore)
        shot("settings_restore_failed", Kept.NONE)
    }

    /**
     * The app's own provider of WorkManager is not there under a plain Application.
     * https://developer.android.com/develop/background-work/background-tasks/persistent/configuration/custom-configuration
     */
    @Before
    fun workManager() {
        val context = compose.activity.applicationContext
        if (!WorkManager.isInitialized()) WorkManager.initialize(context, Configuration.Builder().build())
    }

    @Test
    fun whatIsKeptOffline() {
        openSettings(Seed(more = { files ->
            File(files, "tafsir/169").mkdirs()
            for (n in 1..114) File(files, "tafsir/169/done_$n").writeText("2")
            File(files, "audio/7").mkdirs()
            for (n in 78..114) File(files, "audio/7/$n.mp3").writeText("")
        }))
        choose(R.string.keep_offline, SHEET_MS)
        shot("offline", Kept.NIGHT)
        toTheEnd()
        shot("offline_end", Kept.NONE)
    }

    @Test
    fun about() {
        openSettings()
        choose(R.string.about, SHEET_MS)
        shot("about")
        toTheEnd()
        shot("about_end", Kept.NONE)
    }

    @Test
    fun theGuide() {
        open(Seed(Seed.SETTINGS.copy(welcomeSeen = false)))
        shot("guide_1")
        for ((page, kept) in listOf(2 to Kept.DAY, 3 to Kept.NIGHT, 4 to Kept.NONE, 5 to Kept.NIGHT)) {
            tap(R.string.next, SHEET_MS)
            shot("guide_$page", kept)
        }
    }

    @Test
    fun withoutGlass() {
        openSettings(Seed(Seed.SETTINGS.copy(glass = false, pureBlack = true)))
        shot("settings_plain", Kept.NIGHT)
    }

    @Test
    @Config(fontScale = 2f)
    fun largeText() {
        openSettings()
        shot("settings_font200", themes = listOf(false))
        choose(R.string.language)
        shot("settings_language_font200", Kept.NONE, themes = listOf(false))
    }

    @Test
    @Config(fontScale = 2f)
    fun theGuideInLargeText() {
        open(Seed(Seed.SETTINGS.copy(welcomeSeen = false, themeMode = ThemeMode.DARK)))
        tap(R.string.next, SHEET_MS)
        shot("guide_font200", Kept.NIGHT, themes = listOf(true))
    }

    @Test
    @Config(qualifiers = TABLET)
    fun onATablet() {
        openSettings()
        shot("settings_tablet", themes = listOf(false))
    }

    @Test
    @Config(qualifiers = ARABIC)
    fun inArabic() {
        openSettings()
        shot("settings_arabic", Kept.NONE, themes = listOf(false))
    }
}
