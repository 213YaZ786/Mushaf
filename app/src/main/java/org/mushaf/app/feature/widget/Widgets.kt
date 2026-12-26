package org.mushaf.app.feature.widget

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.util.TypedValue
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.res.ResourcesCompat
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.ContentScale
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import java.text.BreakIterator
import java.util.PriorityQueue
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.hypot
import org.koin.core.context.GlobalContext
import org.mushaf.app.MainActivity
import org.mushaf.app.R
import org.mushaf.app.core.quran.AyahKey
import org.mushaf.app.core.quran.Riwayah
import org.mushaf.app.core.reading.Days
import org.mushaf.app.data.khatmah.Khatmah
import org.mushaf.app.data.quran.Quran
import org.mushaf.app.data.settings.SettingsStore

/**
 * The home-screen widgets: the ayah of the day, the khatmah, reading on.
 * Drawn once a day by the system, and again when the app is left: nothing
 * runs for them in between.
 */
object Widgets {

    suspend fun refresh(context: Context) {
        runCatching {
            AyahWidget().updateAll(context)
            KhatmahWidget().updateAll(context)
            ReadingWidget().updateAll(context)
        }
    }

    /** Opens the app at [page]. */
    fun open(context: Context, page: Int?) = actionStartActivity(
        Intent(context, MainActivity::class.java)
            .apply { if (page != null) putExtra(org.mushaf.app.MainActivity.PAGE, page) }
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    )

    fun dark(context: Context) =
        context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    /** The ink of the phone's palette (Material You), for the words drawn as images. */
    fun ink(context: Context): Int =
        context.getColor(if (dark(context)) android.R.color.system_neutral1_50 else android.R.color.system_neutral1_900)

    fun accent(context: Context): Int =
        context.getColor(if (dark(context)) android.R.color.system_accent1_200 else android.R.color.system_accent1_600)

    fun quranFont(context: Context, riwayah: Riwayah): Typeface? =
        ResourcesCompat.getFont(context, if (riwayah == Riwayah.WARSH) R.font.uthmanic_warsh else R.font.uthmanic_hafs)

    /**
     * [text] in [typeface], its lines as wide as [availableWidth].
     * https://raw.githubusercontent.com/androidx/androidx/androidx-main/appcompat/appcompat/src/main/java/androidx/appcompat/widget/AppCompatTextViewAutoSizeHelper.java#L812-L841
     */
    fun createStaticLayoutForMeasuring(text: CharSequence, typeface: Typeface, color: Int, suggestedSizeInPx: Int, availableWidth: Int): StaticLayout {
        val tempTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
        tempTextPaint.typeface = typeface
        tempTextPaint.color = color
        tempTextPaint.textSize = suggestedSizeInPx.toFloat()
        val layoutBuilder = StaticLayout.Builder.obtain(text, 0, text.length, tempTextPaint, availableWidth)
        layoutBuilder.setAlignment(Layout.Alignment.ALIGN_CENTER)
            // A script of another font has that font's lines, as in the TextView the launcher draws.
            // https://raw.githubusercontent.com/aosp-mirror/platform_frameworks_base/master/core/java/android/widget/TextView.java#suggestedSizeFitsInSpace
            .setUseLineSpacingFromFallbacks(true)
            .setTextDirection(TextDirectionHeuristics.FIRSTSTRONG_LTR)
        return layoutBuilder.build()
    }

    /**
     * The largest of [autoSizeTextSizesInPx], smallest first, at which [text] fits whole in [availableSpace]; the smallest when none does.
     * https://raw.githubusercontent.com/androidx/androidx/androidx-main/appcompat/appcompat/src/main/java/androidx/appcompat/widget/AppCompatTextViewAutoSizeHelper.java#L666-L688
     */
    fun findLargestTextSizeWhichFits(text: CharSequence, typeface: Typeface, autoSizeTextSizesInPx: IntArray, availableSpace: RectF): Int {
        val sizesCount = autoSizeTextSizesInPx.size
        check(sizesCount != 0) { "No available text sizes to choose from." }
        var bestSizeIndex = 0
        var lowIndex = bestSizeIndex + 1
        var highIndex = sizesCount - 1
        while (lowIndex <= highIndex) {
            val sizeToTryIndex = (lowIndex + highIndex) / 2
            if (suggestedSizeFitsInSpace(text, typeface, autoSizeTextSizesInPx[sizeToTryIndex], availableSpace)) {
                bestSizeIndex = lowIndex
                lowIndex = sizeToTryIndex + 1
            } else {
                highIndex = sizeToTryIndex - 1
                bestSizeIndex = highIndex
            }
        }
        return autoSizeTextSizesInPx[bestSizeIndex]
    }

    /** https://raw.githubusercontent.com/androidx/androidx/androidx-main/appcompat/appcompat/src/main/java/androidx/appcompat/widget/AppCompatTextViewAutoSizeHelper.java#L712-L742 */
    private fun suggestedSizeFitsInSpace(text: CharSequence, typeface: Typeface, suggestedSizeInPx: Int, availableSpace: RectF): Boolean {
        val layout = createStaticLayoutForMeasuring(text, typeface, 0, suggestedSizeInPx, Math.round(availableSpace.right))
        // Height overflow.
        return layout.height <= availableSpace.bottom
    }

    /** Arabic drawn in the mushaf's font, the widgets' text having none of their own. */
    fun arabic(text: String, font: Typeface, color: Int, width: Int, size: Int): Bitmap {
        val layout = createStaticLayoutForMeasuring(text, font, color, size, width)
        val bmp = Bitmap.createBitmap(width, layout.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        layout.draw(Canvas(bmp))
        return bmp
    }

    /** A ring [fraction] full. */
    fun ring(fraction: Float, color: Int, size: Int): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val stroke = size * 0.12f
        val r = RectF(stroke / 2, stroke / 2, size - stroke / 2, size - stroke / 2)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = stroke; strokeCap = Paint.Cap.ROUND; this.color = color }
        p.alpha = 50
        c.drawArc(r, 0f, 360f, false, p)
        p.alpha = 255
        c.drawArc(r, -90f, 360f * fraction.coerceIn(0f, 1f), false, p)
        return bmp
    }
}

@Composable
private fun Card(modifier: GlanceModifier = GlanceModifier, content: @Composable () -> Unit) {
    Box(
        GlanceModifier.fillMaxSize().cornerRadius(24.dp).background(GlanceTheme.colors.widgetBackground).padding(14.dp).then(modifier),
        contentAlignment = Alignment.Center
    ) { content() }
}

/**
 * The Quran's own supplications that open "Rabbana" (Our Lord), as the
 * known list of them gives them, each checked in the text to hold the
 * word, those that only go on with a du'a begun before (10:86, 40:9) and
 * those too long for a widget (2:286, 7:89, 60:4, 66:8) left out. Hafs
 * numbering.
 */
private val DUAS = listOf(
    "2:127", "2:128", "2:201", "2:250", "3:8", "3:9", "3:16", "3:53", "3:147", "3:191", "3:192", "3:193", "3:194",
    "4:75", "5:83", "5:114", "7:23", "7:47", "7:126", "10:85", "14:38", "14:40", "14:41", "18:10", "20:45", "23:109",
    "25:65", "25:74", "40:7", "40:8", "59:10", "60:5"
).map { AyahKey.parse(it)!! }

/** A du'a of the Quran a day: the same all day, the next one the next day. */
class AyahWidget : GlanceAppWidget() {
    /** Composed at the size it has on the home screen. */
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val koin = GlobalContext.get()
        val quran = koin.get<Quran>()
        val settings = koin.get<SettingsStore>()
        // One of the Quran's own supplications (the "Rabbana" du'as) a day, in turn.
        val hafs = DUAS[abs(Days.now().toEpochDay() % DUAS.size).toInt()]
        val key = if (settings.current.riwayah == Riwayah.WARSH) quran.warshKey(hafs) else hafs
        val words = quran.words(key).joinToString(" ") { it.text }
        val meaning = quran.english(key)
        val name = quran.surah(key.surah).title
        val page = quran.pageOf(key)
        val font = Widgets.quranFont(context, settings.current.riwayah)
        val data = LongTextLayoutData(context.getString(R.string.widget_dua), words, meaning, "$name $key")
        provideContent {
            GlanceTheme {
                Card(GlanceModifier.clickable(Widgets.open(context, page))) { TextStack(data, font, Alignment.CenterVertically) }
            }
        }
    }
}

/** What the du'a's widget says: its [title], the du'a as its [text], the [meaning], its reference as the [caption]. */
private class LongTextLayoutData(val title: String, val text: String, val meaning: String, val caption: String)

/** The room of the widget's texts, the du'a whole in what the others leave it. */
private object WidgetTextDimensions {
    private val widgetPadding = 14.dp
    val captionPadding = 6.dp
    val captionFontSize = 14.sp

    // Lower bound for the du'a to have a text beside it, and its upper bound.
    val minPrimaryTextFontSize = 17.sp
    private val maxPrimaryTextFontSize = 28.sp

    /** Height and width in dp available to main content (excluding padding). */
    val contentSize: DpSize
        @Composable get() {
            val size = LocalSize.current
            return DpSize(width = size.width - widgetPadding * 2, height = size.height - widgetPadding * 2)
        }

    fun dpToPx(context: Context, dp: Dp) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, dp.value, context.resources.displayMetrics).toInt()

    fun spToPx(context: Context, value: TextUnit) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value.value, context.resources.displayMetrics).toInt()

    /**
     * The size in px of [text] with [captions] beside it.
     * https://raw.githubusercontent.com/android/platform-samples/main/samples/user-interface/appwidgets/src/main/java/com/example/platform/ui/appwidgets/glance/layout/text/layout/LongTextLayout.kt#primaryTextFontSizeAndMaxLines
     */
    @Composable
    fun primaryTextFontSizeAndMaxLines(context: Context, text: String, font: Typeface, captions: List<String>): Int {
        val availableWidthForPrimaryText = dpToPx(context, contentSize.width)
        val availableHeightForPrimaryText = dpToPx(context, contentSize.height) - captions.sumOf {
            Widgets.createStaticLayoutForMeasuring(it, Typeface.DEFAULT, 0, spToPx(context, captionFontSize), availableWidthForPrimaryText).height + dpToPx(context, captionPadding)
        }
        return Widgets.findLargestTextSizeWhichFits(
            text, font, (dpToPx(context, 8.dp)..spToPx(context, maxPrimaryTextFontSize)).toList().toIntArray(),
            RectF(0f, 0f, availableWidthForPrimaryText.toFloat(), availableHeightForPrimaryText.toFloat())
        )
    }
}

/** https://raw.githubusercontent.com/android/platform-samples/main/samples/user-interface/appwidgets/src/main/java/com/example/platform/ui/appwidgets/glance/layout/text/layout/LongTextLayout.kt#TextStack */
@Composable
private fun TextStack(data: LongTextLayoutData, font: Typeface?, verticalAlignment: Alignment.Vertical) {
    val context = LocalContext.current
    // The most of its texts that leave the du'a readable; the du'a alone when none does.
    val captions = listOf(listOf(data.title, data.meaning, data.caption), listOf(data.meaning, data.caption), listOf(data.title, data.caption), listOf(data.caption), emptyList())
        .first {
            it.isEmpty() || WidgetTextDimensions.primaryTextFontSizeAndMaxLines(context, data.text, font ?: Typeface.DEFAULT, it) >=
                WidgetTextDimensions.spToPx(context, WidgetTextDimensions.minPrimaryTextFontSize)
        }
    val style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = WidgetTextDimensions.captionFontSize, textAlign = TextAlign.Center)
    Column(modifier = GlanceModifier.fillMaxSize(), verticalAlignment = verticalAlignment, horizontalAlignment = Alignment.CenterHorizontally) {
        if (data.title in captions) Text(text = data.title, style = style, modifier = GlanceModifier.padding(bottom = WidgetTextDimensions.captionPadding))
        // Primary text
        if (font != null) Image(
            ImageProvider(
                Widgets.arabic(
                    data.text, font, Widgets.ink(context), WidgetTextDimensions.dpToPx(context, WidgetTextDimensions.contentSize.width),
                    WidgetTextDimensions.primaryTextFontSizeAndMaxLines(context, data.text, font, captions)
                )
            ),
            contentDescription = data.text,
            contentScale = ContentScale.Fit,
            modifier = GlanceModifier.fillMaxWidth().defaultWeight()
        )
        if (data.meaning in captions) Text(
            text = data.meaning,
            style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = WidgetTextDimensions.captionFontSize, textAlign = TextAlign.Center),
            modifier = GlanceModifier.padding(top = WidgetTextDimensions.captionPadding)
        )
        // Caption
        if (data.caption in captions) Text(text = data.caption, style = style, modifier = GlanceModifier.padding(top = WidgetTextDimensions.captionPadding))
    }
}

/**
 * The width of the longest word of [charSequence], under which it goes on two lines.
 * Returns the word with the longest length. To calculate it in a performant way, it applies a
 * heuristics where
 * - it first finds a set of words with the longest length
 * - finds the word with maximum width in that set
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-text/src/androidMain/kotlin/androidx/compose/ui/text/android/LayoutIntrinsics.android.kt#computeMinIntrinsicWidth
 */
private fun computeMinIntrinsicWidth(charSequence: CharSequence, textPaint: TextPaint): Float {
    val iterator = BreakIterator.getLineInstance(textPaint.textLocale)
    iterator.setText(charSequence.toString())

    // 10 is just a random number that limits the size of the candidate list
    val heapSize = 10
    // min heap that will hold [heapSize] many words with max length
    val longestWordCandidates = PriorityQueue(heapSize, Comparator<IntRange> { left, right -> (left.last - left.first) - (right.last - right.first) })

    var start = 0
    var end = iterator.next()
    while (end != BreakIterator.DONE) {
        if (longestWordCandidates.size < heapSize) {
            longestWordCandidates.add(IntRange(start, end))
        } else {
            longestWordCandidates.peek()?.let { minPair ->
                if ((minPair.last - minPair.first) < (end - start)) {
                    longestWordCandidates.poll()
                    longestWordCandidates.add(IntRange(start, end))
                }
            }
        }

        start = end
        end = iterator.next()
    }

    return if (longestWordCandidates.isEmpty()) {
        0f
    } else {
        longestWordCandidates.maxOf { range -> Layout.getDesiredWidth(charSequence, range.first, range.last, textPaint) }
    }
}

/**
 * The room of a widget: [Wide], twice as wide as high, its texts stand beside its ring; [Normal], over and under it.
 * https://raw.githubusercontent.com/android/platform-samples/main/samples/user-interface/appwidgets/src/main/java/com/example/platform/ui/appwidgets/glance/layout/text/layout/LongTextLayout.kt#LongTextLayoutSize
 */
private enum class LongTextLayoutSize {
    Wide,
    Normal;

    companion object {
        @Composable
        fun fromLocalSize(): LongTextLayoutSize {
            val size = WidgetTextDimensions.contentSize
            return if (size.width >= size.height * 2) {
                Wide
            } else {
                Normal
            }
        }
    }
}

/** A [text] of a widget in its [style], [padding] what stands around it. */
private class TextData(val text: String, val style: TextStyle, val padding: DpSize = DpSize.Zero)

/**
 * The texts that fit in space whole, every word on one line: the others are left out.
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/appcompat/appcompat/src/main/java/androidx/appcompat/widget/AppCompatTextViewAutoSizeHelper.java#L712-L742
 * not ported: suggestedSizeFitsInSpace (in Widgets.kt#suggestedSizeFitsInSpace)
 */
private object TextsInSpace {

    /** Those of [data], the most needed first, that stand together in [availableSpace], each with its height. */
    fun which(context: Context, data: List<TextData>, availableSpace: DpSize): Map<TextData, Dp> {
        val shown = mutableMapOf<TextData, Dp>()
        var availableHeight = availableSpace.height
        for (text in data) {
            val height = height(context, text, availableSpace.width) ?: continue
            if (height <= availableHeight) {
                shown[text] = height
                availableHeight -= height
            }
        }
        return shown
    }

    /** The height of [data] in [availableWidth], none when a word of it is wider. */
    fun height(context: Context, data: TextData, availableWidth: Dp): Dp? {
        // The launcher draws the text, in a font that can be a little wider than the one measured here.
        val width = WidgetTextDimensions.dpToPx(context, (availableWidth - data.padding.width) * 0.95f)
        if (width <= 0) return null
        val layout = Widgets.createStaticLayoutForMeasuring(data.text, typeface(data), 0, fontSize(context, data), width)
        if (computeMinIntrinsicWidth(data.text, layout.paint) > width) return null
        return ceil(layout.height / context.resources.displayMetrics.density + data.padding.height.value).dp
    }

    /** The smallest ring [data] stands in, from corner to corner of its text: the ring's stroke is 12 % of it on each side. */
    fun ringSize(context: Context, data: TextData): Dp {
        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG)
        textPaint.typeface = typeface(data)
        textPaint.textSize = fontSize(context, data).toFloat()
        return ceil(hypot(computeMinIntrinsicWidth(data.text, textPaint), textPaint.textSize) / 0.76f / context.resources.displayMetrics.density).dp
    }

    private fun typeface(data: TextData) = if (data.style.fontWeight == FontWeight.Bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT

    private fun fontSize(context: Context, data: TextData) = WidgetTextDimensions.spToPx(context, data.style.fontSize!!) + 1
}

/**
 * The ring in the room its texts leave.
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/glance/glance-appwidget/integration-tests/demos/src/main/java/androidx/glance/appwidget/demos/ResponsiveAppWidget.kt#Content
 */
@Composable
private fun RingContent(title: TextData, text: TextData, caption: TextData, fraction: Float) {
    val context = LocalContext.current
    val size = WidgetTextDimensions.contentSize
    val padding = WidgetTextDimensions.captionPadding
    val wide = LongTextLayoutSize.fromLocalSize() == LongTextLayoutSize.Wide
    val ringSize = TextsInSpace.ringSize(context, text)
    val shown = TextsInSpace.which(
        context, listOf(caption, title),
        if (wide) DpSize(size.width - size.height - padding * 2, size.height) else DpSize(size.width, size.height - maxOf(ringSize, 48.dp))
    )
    val boxSize = if (wide) size.height else minOf(size.width, size.height - shown.values.fold(0.dp) { sum, height -> sum + height })
    if (wide) Row(verticalAlignment = Alignment.CenterVertically) {
        ResponsiveBox(text, fraction, boxSize, ringSize <= boxSize)
        if (shown.isNotEmpty()) Column(modifier = GlanceModifier.padding(start = padding * 2), horizontalAlignment = Alignment.CenterHorizontally) {
            if (title in shown) Text(text = title.text, style = title.style)
            if (caption in shown) Text(text = caption.text, style = caption.style)
        }
    } else Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (title in shown) Text(text = title.text, style = title.style, modifier = GlanceModifier.padding(bottom = padding))
        ResponsiveBox(text, fraction, boxSize, ringSize <= boxSize)
        if (caption in shown) Text(text = caption.text, style = caption.style, modifier = GlanceModifier.padding(top = padding))
    }
}

/**
 * The ring [boxSize] wide and high, its [text] in it when [showText].
 * https://raw.githubusercontent.com/androidx/androidx/androidx-main/glance/glance-appwidget/integration-tests/demos/src/main/java/androidx/glance/appwidget/demos/ResponsiveAppWidget.kt#ResponsiveBox
 */
@Composable
private fun ResponsiveBox(text: TextData, fraction: Float, boxSize: Dp, showText: Boolean) {
    val context = LocalContext.current
    // fixed size: the ring is square, in the room measured for it, and its text shows only when it stands inside.
    Box(modifier = GlanceModifier.size(boxSize), contentAlignment = Alignment.Center) {
        Image(
            ImageProvider(Widgets.ring(fraction, Widgets.accent(context), WidgetTextDimensions.dpToPx(context, boxSize))),
            contentDescription = text.text.takeIf { !showText },
            modifier = GlanceModifier.fillMaxSize()
        )
        if (showText) Text(text = text.text, style = text.style)
    }
}

/** The khatmah: how far, and today's pages. */
class KhatmahWidget : GlanceAppWidget() {
    /** Composed at the size it has on the home screen. */
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val khatmah = GlobalContext.get().get<Khatmah>()
        val plan = khatmah.plan.value
        val portion = plan?.takeIf { !it.finished }?.portion(khatmah.today())
        val fraction = plan?.let { it.read / it.total.toFloat() } ?: 0f
        val percent = if (fraction > 0f && fraction < 0.01f) "<1%" else "${(fraction * 100).toInt()}%"
        val today = when {
            plan == null -> context.getString(R.string.widget_start_one)
            plan.finished -> context.getString(R.string.widget_read_whole)
            portion!!.done -> context.getString(R.string.widget_today_read)
            portion.toPage > portion.fromPage -> context.getString(R.string.widget_today_pages, portion.fromPage, portion.toPage)
            else -> context.getString(R.string.widget_today_page, portion.fromPage)
        }
        provideContent {
            GlanceTheme {
                Card(GlanceModifier.clickable(Widgets.open(context, portion?.fromPage))) {
                    val fontSize = WidgetTextDimensions.captionFontSize
                    val padding = DpSize(0.dp, WidgetTextDimensions.captionPadding)
                    RingContent(
                        title = TextData(context.getString(R.string.khatmah), TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = fontSize, textAlign = TextAlign.Center), padding),
                        text = TextData(percent, TextStyle(color = GlanceTheme.colors.onSurface, fontSize = fontSize, fontWeight = FontWeight.Bold)),
                        caption = TextData(today, TextStyle(color = GlanceTheme.colors.onSurface, fontSize = fontSize, textAlign = TextAlign.Center), padding),
                        fraction = fraction
                    )
                }
            }
        }
    }
}

/** Reading on: where it stopped, the days in a row, and back to it in a tap. */
class ReadingWidget : GlanceAppWidget() {
    /** Composed at the size it has on the home screen. */
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val koin = GlobalContext.get()
        val settings = koin.get<SettingsStore>().current
        val quran = koin.get<Quran>()
        val page = settings.page
        val surah = runCatching { quran.surah(quran.firstAyah(page).surah).title }.getOrDefault("")
        val streak = Days.streak(settings.readDays, Days.now().toEpochDay())
        provideContent {
            GlanceTheme {
                Card(GlanceModifier.clickable(Widgets.open(context, page))) {
                    val size = WidgetTextDimensions.contentSize
                    val fontSize = WidgetTextDimensions.captionFontSize
                    val padding = WidgetTextDimensions.captionPadding
                    val style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = fontSize, textAlign = TextAlign.Center)
                    val captionStyle = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = fontSize, textAlign = TextAlign.Center)
                    val title = TextData(context.getString(R.string.widget_reading), captionStyle, DpSize(0.dp, padding))
                    val name = TextData(surah, TextStyle(color = GlanceTheme.colors.onSurface, fontSize = fontSize, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center))
                    // The number alone where the word before it leaves it no room.
                    val number = listOf(context.getString(R.string.page_title, page), String.format(context.resources.configuration.locales[0], "%d", page))
                        .map { TextData(it, style) }.let { texts -> texts.firstOrNull { TextsInSpace.which(context, listOf(it), size).isNotEmpty() } ?: texts.last() }
                    val days = TextData(if (streak > 0) context.resources.getQuantityString(R.plurals.days_in_row, streak, streak) else "", captionStyle)
                    // Its own 16 by 7 dp around it, and what sets it apart from the texts.
                    val button = TextData(context.getString(R.string.continue_btn), TextStyle(color = GlanceTheme.colors.onPrimary, fontSize = fontSize), DpSize(32.dp, 14.dp + padding))
                    val shown = TextsInSpace.which(context, listOf(number, name, title, days, button).filter { it.text.isNotEmpty() }, size)
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        if (title in shown) Text(text = title.text, style = title.style, modifier = GlanceModifier.padding(bottom = padding))
                        if (name in shown) Text(text = name.text, style = name.style)
                        if (number in shown) Text(text = number.text, style = number.style)
                        if (days in shown) Text(text = days.text, style = days.style)
                        if (button in shown) Box(modifier = GlanceModifier.padding(top = padding)) {
                            Text(
                                text = button.text, style = button.style,
                                modifier = GlanceModifier.cornerRadius(18.dp).background(GlanceTheme.colors.primary).padding(horizontal = 16.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

class AyahWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = AyahWidget()
}

class KhatmahWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = KhatmahWidget()
}

class ReadingWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ReadingWidget()
}
