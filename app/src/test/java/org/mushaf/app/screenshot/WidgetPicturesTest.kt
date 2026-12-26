package org.mushaf.app.screenshot

import android.content.Context
import android.content.res.Configuration
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.RemoteViews
import android.widget.TextView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.children
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.compose
import java.text.BreakIterator
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.koin.core.context.stopKoin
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

    /**
     * The [views] once Glance has composed them, the main thread doing its work meanwhile.
     * https://robolectric.org/blog/2019/06/04/paused-looper/
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun remoteViews(name: String, views: Deferred<RemoteViews>): RemoteViews {
        var tries = 0
        while (!views.isCompleted) {
            check(tries++ < 1_000) { "$name: Glance gives nothing" }
            Thread.sleep(5)
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        }
        return views.getCompleted()
    }

    /**
     * [view] whole inside [origin], its place read there: neither is attached to a window.
     * https://raw.githubusercontent.com/aosp-mirror/platform_frameworks_base/master/test-runner/src/android/test/ViewAsserts.java#assertOnScreen
     */
    private fun assertOnScreen(origin: View, view: View) {
        val x = view.left
        val y = view.top
        assertTrue("$view should have positive x and y coordinates on screen: $x, $y", x >= 0 && y >= 0)
        assertTrue(
            "$view should have x and y location on screen less than drawing width and height of root view: ${view.right}, ${view.bottom} in ${origin.width}, ${origin.height}",
            view.right <= origin.width && view.bottom <= origin.height
        )
    }

    /**
     * The text [tv] is cut off, ellipsized, or has a word on two lines.
     * https://raw.githubusercontent.com/android/android-test/main/espresso/core/java/androidx/test/espresso/matcher/LayoutMatchers.java#hasEllipsizedText
     */
    private fun hasEllipsizedText(tv: TextView): Boolean {
        val layout = tv.layout ?: return true
        val lines = layout.lineCount
        val words = BreakIterator.getLineInstance(tv.textLocale).apply { setText(tv.text.toString()) }
        return lines > 0 && layout.getEllipsisCount(lines - 1) > 0 ||
            layout.height > tv.height - tv.paddingTop - tv.paddingBottom ||
            (0 until lines - 1).any { !words.isBoundary(layout.getLineEnd(it)) }
    }

    private fun views(view: View): List<View> =
        if (view.visibility == View.GONE) emptyList() else listOf(view) + ((view as? ViewGroup)?.children?.flatMap { views(it) } ?: emptySequence())

    /** Every widget at its sizes on the phone [context] tells of. */
    private fun assertWhole(context: Context) {
        val small = listOf(DpSize(110.dp, 110.dp), DpSize(160.dp, 160.dp), DpSize(250.dp, 110.dp))
        val widgets = small.flatMap { listOf(KhatmahWidget() to it, ReadingWidget() to it) } +
            listOf(DpSize(250.dp, 110.dp), DpSize(340.dp, 200.dp)).map { AyahWidget() to it }
        // Composed together, on one thread: Glance waits as long for one as for all, and two at the same instant break each other.
        val scope = CoroutineScope(Dispatchers.Default.limitedParallelism(1))
        val views = widgets.map { (widget, size) -> scope.async { widget.compose(context, size = size) } }
        widgets.forEachIndexed { index, (widget, size) -> assertWhole(widget, context, size, remoteViews(widget.javaClass.simpleName, views[index])) }
    }

    /** The widget as a launcher lays it out at [size]: every view inside its parent, every text whole, and what it is for told. */
    private fun assertWhole(widget: GlanceAppWidget, context: Context, size: DpSize, remote: RemoteViews) {
        val configuration = context.resources.configuration
        val name = "${widget.javaClass.simpleName} ${size.width.value.toInt()}x${size.height.value.toInt()} ${configuration.locales[0]} font ${configuration.fontScale} night ${configuration.isNightModeActive}"
        val host = FrameLayout(context)
        host.addView(remote.apply(context, host))
        val density = context.resources.displayMetrics.density
        host.measure(
            View.MeasureSpec.makeMeasureSpec((size.width.value * density).toInt(), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec((size.height.value * density).toInt(), View.MeasureSpec.EXACTLY)
        )
        host.layout(0, 0, host.measuredWidth, host.measuredHeight)
        val shown = views(host)
        val texts = shown.filterIsInstance<TextView>()
        val said = texts.map { it.text.toString() } + shown.mapNotNull { it.contentDescription?.toString() }
        // The part read, the page, the du'a: the rest may be left out, never that.
        findings.checkSucceeds {
            assertTrue("$name says only $said", said.any { text -> if (widget is KhatmahWidget) text.endsWith("%") else if (widget is ReadingWidget) text.any(Char::isDigit) else text.length > 30 })
        }
        for (view in shown.drop(1)) findings.checkSucceeds {
            try {
                assertOnScreen(view.parent as View, view)
            } catch (e: AssertionError) {
                throw AssertionError("$name: ${e.message}")
            }
        }
        for (tv in texts) findings.checkSucceeds {
            assertFalse("$name: \"${tv.text}\" is not whole, ${tv.layout?.height} px of text in ${tv.height}", hasEllipsizedText(tv))
            assertTrue("$name: \"${tv.text}\" is under 14 sp", tv.textSize >= TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 14f, context.resources.displayMetrics) - 1f)
        }
    }

    private fun phone(language: String = "en", fontScale: Float = 1f, night: Boolean = false): Context =
        compose.activity.createConfigurationContext(
            Configuration(compose.activity.resources.configuration).apply {
                setLocale(Locale.forLanguageTag(language))
                this.fontScale = fontScale
                uiMode = uiMode and Configuration.UI_MODE_NIGHT_MASK.inv() or if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
            }
        )

    @Test
    fun everyTextIsWhole() {
        // No khatmah, the day's pages to read, read, the whole read; the longest name of a surah.
        val longest = Seed.READER.copy(page = 549)
        for (seed in listOf(
            Seed(Seed.READER), Seed(Seed.READER, khatmah = Seed.KHATMAH),
            Seed(longest, khatmah = Seed.KHATMAH.copy(start = FIXED_DAY)), Seed(longest, khatmah = Seed.KHATMAH.copy(reached = 604))
        )) {
            start(seed)
            for (fontScale in listOf(1f, 2f)) for (night in listOf(false, true)) assertWhole(phone(fontScale = fontScale, night = night))
            stopKoin()
        }
    }

    @Test
    fun everyTextIsWholeInEveryLanguage() {
        start(Seed(Seed.READER.copy(page = 549), khatmah = Seed.KHATMAH))
        for (language in listOf("ar", "az", "kab", "bn", "bs", "de", "es", "fa", "fr", "hi", "in", "it", "ms", "nl", "pt", "ru", "sq", "sw", "tr", "ur", "uz")) {
            // The surah's name is asked in the phone's language.
            Locale.setDefault(Locale.forLanguageTag(language))
            for (fontScale in listOf(1f, 2f)) assertWhole(phone(language, fontScale))
        }
    }

    // Drawn by Glance itself: https://developer.android.com/develop/ui/compose/glance/create-app-widget
    private fun widget(name: String, widget: GlanceAppWidget, size: DpSize, kept: Boolean = true) {
        // The rule gives its activity on the main thread only.
        val context = compose.activity
        val remote = remoteViews(name,CoroutineScope(Dispatchers.Default).async { widget.compose(context, size = size) })
        draw {
            compose.activity.MushafSurface {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    // One view a widget: kept, the first one's would be drawn for all.
                    key(name) { AndroidView(factory = { remote.apply(it, null) }, modifier = Modifier.size(size)) }
                }
            }
        }
        rest()
        capture(name, kept)
    }

    @Test
    fun theWidgets() {
        start(Seed(Seed.READER, khatmah = Seed.KHATMAH))
        // At the size it is put down, the du'a whole; the larger one has the room of its meaning.
        widget("widget_dua_small_light", AyahWidget(), DpSize(250.dp, 110.dp))
        widget("widget_dua_light", AyahWidget(), DpSize(340.dp, 200.dp))
        widget("widget_khatmah_light", KhatmahWidget(), DpSize(110.dp, 110.dp))
        widget("widget_reading_light", ReadingWidget(), DpSize(110.dp, 110.dp))
        // One cell larger: the day's pages, the days in a row and the button have their room.
        widget("widget_khatmah_160_light", KhatmahWidget(), DpSize(160.dp, 160.dp))
        widget("widget_reading_160_light", ReadingWidget(), DpSize(160.dp, 160.dp))
        widget("widget_khatmah_wide_light", KhatmahWidget(), DpSize(250.dp, 110.dp), kept = false)
    }

    @Test
    fun atNight() {
        RuntimeEnvironment.setQualifiers("+night")
        start(Seed(Seed.READER.copy(themeMode = org.mushaf.app.data.settings.ThemeMode.DARK), khatmah = Seed.KHATMAH))
        widget("widget_dua_dark", AyahWidget(), DpSize(340.dp, 200.dp))
        widget("widget_reading_dark", ReadingWidget(), DpSize(110.dp, 110.dp), kept = false)
    }
}
