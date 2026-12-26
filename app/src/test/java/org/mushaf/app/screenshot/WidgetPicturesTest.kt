package org.mushaf.app.screenshot

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.compose
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import org.junit.Test
import org.mushaf.app.feature.widget.AyahWidget
import org.mushaf.app.feature.widget.KhatmahWidget
import org.mushaf.app.feature.widget.ReadingWidget
import org.mushaf.app.ui.theme.MushafSurface
import org.robolectric.RuntimeEnvironment

/**
 * The home screen's widgets at the size they are put down, their RemoteViews made by Glance and applied as a launcher does.
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/glance/glance-appwidget/src/main/java/androidx/glance/appwidget/AppWidgetComposer.kt#compose
 * https://developer.android.com/reference/android/widget/RemoteViews#apply(android.content.Context,%20android.view.ViewGroup)
 */
class WidgetPicturesTest : ScreenshotBase() {

    @OptIn(ExperimentalCoroutinesApi::class)
    // Drawn by Glance itself: https://developer.android.com/develop/ui/compose/glance/create-app-widget
    private fun widget(name: String, widget: GlanceAppWidget, size: DpSize, kept: Boolean = true) {
        // The rule gives its activity on the main thread only.
        val context = compose.activity
        val views = CoroutineScope(Dispatchers.Default).async { widget.compose(context, size = size) }
        var tries = 0
        while (!views.isCompleted) {
            check(tries++ < 1_000) { "$name: Glance gives nothing" }
            Thread.sleep(5)
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        }
        val remote = views.getCompleted()
        draw {
            compose.activity.MushafSurface {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    AndroidView(factory = { remote.apply(it, null) }, modifier = Modifier.size(size))
                }
            }
        }
        rest()
        capture(name, kept)
    }

    @Test
    fun theWidgets() {
        start(Seed(Seed.READER, khatmah = Seed.KHATMAH))
        // At the size it is put down the du'a is a few pixels high: the picture kept is a larger one, the du'a whole.
        widget("widget_dua_small_light", AyahWidget(), DpSize(250.dp, 110.dp), kept = false)
        widget("widget_dua_light", AyahWidget(), DpSize(340.dp, 200.dp))
        widget("widget_khatmah_light", KhatmahWidget(), DpSize(110.dp, 110.dp))
        widget("widget_reading_light", ReadingWidget(), DpSize(110.dp, 110.dp))
    }

    @Test
    fun atNight() {
        RuntimeEnvironment.setQualifiers("+night")
        start(Seed(Seed.READER.copy(themeMode = org.mushaf.app.data.settings.ThemeMode.DARK), khatmah = Seed.KHATMAH))
        widget("widget_dua_dark", AyahWidget(), DpSize(340.dp, 200.dp))
        widget("widget_reading_dark", ReadingWidget(), DpSize(110.dp, 110.dp), kept = false)
    }
}
