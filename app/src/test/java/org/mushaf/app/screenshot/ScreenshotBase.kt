package org.mushaf.app.screenshot

import android.app.Application
import android.os.Looper
import android.os.SystemClock
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.annotation.StringRes
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.toSize
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.RoborazziOptions
import com.github.takahirom.roborazzi.RoborazziTaskType
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import java.time.Duration
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs
import kotlin.math.sign
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.junit.After
import org.junit.Rule
import org.junit.rules.ErrorCollector
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import org.mushaf.app.FakeHttps
import org.mushaf.app.FakePlayer
import org.mushaf.app.R
import org.mushaf.app.data.settings.SettingsStore
import org.mushaf.app.data.settings.ThemeMode
import org.mushaf.app.di.appModule
import org.mushaf.app.feature.listen.Listen
import org.mushaf.app.navigation.MushafApp
import org.mushaf.app.ui.checkScreen
import org.mushaf.app.ui.theme.MushafSurface
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock

/** The instant every test begins at, 2026-12-03T12:00:00Z, and its day. */
const val FIXED_NOW = 1_796_299_200_000L
const val FIXED_DAY = 20_790L

const val PHONE = "w411dp-h914dp-420dpi"
const val PHONE_ON_ITS_SIDE = "w914dp-h411dp-land-420dpi"
const val NARROW = "w320dp-h640dp-xhdpi"
const val TABLET = "w1280dp-h800dp-land-320dpi"
const val TABLET_UPRIGHT = "w800dp-h1280dp-320dpi"
const val ARABIC = "ar-ldrtl-w411dp-h914dp-420dpi"

/** The themes a picture is kept in; the others are drawn and measured all the same, under build/. */
enum class Kept(val day: Boolean, val night: Boolean) { BOTH(true, true), DAY(true, false), NIGHT(false, true), NONE(false, false) }

/**
 * What every picture of the app shares: MushafApp in MushafSurface, as MainActivity shows it, on the files the test gives
 * it, without a network; one activity a test, touched as the reader touches it, its pictures taken on the way.
 * https://raw.githubusercontent.com/takahirom/roborazzi/main/sample-android/src/test/java/com/github/takahirom/roborazzi/sample/ComposeTest.kt#roundTransparentResizeCompose
 * https://raw.githubusercontent.com/android/nowinandroid/main/core/screenshot-testing/src/main/kotlin/com/google/samples/apps/nowinandroid/core/testing/util/ScreenshotHelper.kt#captureForDevice
 * not ported: checkRoboAccessibility, extractSpecs (platform: the kit's checkScreen measures, the qualifiers are @Config's)
 * The clock is Robolectric's: the classes of org.mushaf.app read it where they ask System for the time.
 * https://raw.githubusercontent.com/robolectric/robolectric/master/shadows/framework/src/main/java/org/robolectric/shadows/ShadowSystem.java
 */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = Application::class, sdk = [36], qualifiers = PHONE, instrumentedPackages = ["org.mushaf.app"])
abstract class ScreenshotBase {

    // Outer to the compose rule: the clock, the zone and the language are there before the activity starts.
    @get:Rule(order = 0)
    val fixedClock = object : ExternalResource() {
        private var zone: TimeZone? = null
        private var locale: Locale? = null

        override fun before() {
            zone = TimeZone.getDefault()
            locale = Locale.getDefault()
            TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
            SystemClock.setCurrentTimeMillis(FIXED_NOW)
        }

        override fun after() {
            TimeZone.setDefault(zone)
            Locale.setDefault(locale!!)
        }
    }

    /** Every picture of a test is taken and measured, then all that is wrong is told at once. */
    @get:Rule(order = 1)
    val findings = ErrorCollector()

    @get:Rule(order = 2)
    val compose = createAndroidComposeRule<ComponentActivity>()

    @After
    fun stopKoinAgain() = stopKoin()

    private val options = RoborazziOptions(
        // Pixel for pixel: a word changed is a change.
        compareOptions = RoborazziOptions.CompareOptions(changeThreshold = 0f),
        recordOptions = RoborazziOptions.RecordOptions(resizeScale = 0.5)
    )

    protected val player = FakePlayer()

    protected val settings: SettingsStore get() = GlobalContext.get().get()

    protected fun string(@StringRes id: Int, vararg args: Any): String = compose.activity.getString(id, *args)

    /** The app's stores on the files of [seed], as a new process finds them. */
    protected fun start(seed: Seed) {
        compose.mainClock.autoAdvance = false
        Locale.setDefault(compose.activity.resources.configuration.locales[0])
        seed.write(compose.activity.filesDir)
        FakeHttps.offline()
        startKoin {
            androidContext(compose.activity.applicationContext)
            modules(appModule, module {
                // The recitation's service has no player on the JVM: https://developer.android.com/training/testing/fundamentals/test-doubles
                single {
                    Listen(androidContext(), get(), get(), get(), get(), get(), CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)) { player }
                }
            })
        }
    }

    /**
     * No ripple under the taps: Android times it itself, outside the test's clock, and it never looks the same twice.
     * https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/material3/material3/src/commonMain/kotlin/androidx/compose/material3/Ripple.kt#LocalRippleConfiguration
     */
    protected fun draw(content: @Composable () -> Unit) = compose.activity.setContent {
        CompositionLocalProvider(LocalInspectionMode provides true, LocalRippleConfiguration provides null, content = content)
    }

    /** The app opened on the files of [seed], its first page at rest. */
    protected fun open(seed: Seed = Seed()) {
        start(seed)
        draw { compose.activity.MushafSurface { MushafApp() } }
        rest(OPENING_MS)
    }

    /** The screen as it is, by day and by night. */
    protected fun shot(name: String, kept: Kept = Kept.DAY, themes: List<Boolean> = listOf(false, true)) {
        val before = settings.current.themeMode
        for (night in themes) {
            settings.update { it.copy(themeMode = if (night) ThemeMode.DARK else ThemeMode.LIGHT) }
            rest(THEME_MS)
            capture("${name}_${if (night) "dark" else "light"}", if (night) kept.night else kept.day)
        }
        settings.update { it.copy(themeMode = before) }
        rest(THEME_MS)
    }

    /** One picture, [kept] and compared or only drawn, then the common checks. */
    protected fun capture(name: String, kept: Boolean = true) {
        val path = if (kept) "src/test/screenshots/$name.png" else "build/outputs/screens/$name.png"
        val how = if (kept) options else options.copy(taskType = RoborazziTaskType.Record)
        findings.checkSucceeds {
            // A dialog, a menu: windows of their own, over the page's.
            if (WindowInspector.getGlobalWindowViews().count { it.isShown } > 1) captureScreenRoboImage(path, roborazziOptions = how)
            else compose.onRoot().captureRoboImage(path, roborazziOptions = how)
        }
        findings.checkSucceeds { checkScreen(path) }
    }

    /**
     * The time goes on by [ms], the test's and the phone's clocks together, each step once the work of the one before is
     * over: the same frames at each run.
     * https://developer.android.com/develop/ui/compose/testing/synchronization
     */
    protected fun rest(ms: Long = REST_MS, waiting: Boolean = false) {
        repeat((ms / STEP_MS).toInt()) {
            landed(waiting)
            compose.mainClock.advanceTimeBy(STEP_MS)
            ShadowSystemClock.advanceBy(Duration.ofMillis(STEP_MS))
        }
        landed(waiting)
    }

    // Asked until neither the other threads nor the main one hold anything due; [waiting] for a server that does not
    // answer, the main thread alone. The clock does not move here: the tries are counted.
    // https://raw.githubusercontent.com/robolectric/robolectric/master/shadows/framework/src/main/java/org/robolectric/shadows/ShadowPausedLooper.java#isIdle
    private fun landed(waiting: Boolean) {
        val main = shadowOf(Looper.getMainLooper())
        var tries = 0
        do {
            while (!waiting && offMainBusy()) {
                check(tries++ < TRIES) { "still at work: $coroutineScheduler" }
                Thread.sleep(1)
            }
            main.idle()
        } while (!waiting && offMainBusy() || !main.isIdle)
    }

    // Dispatchers.Default and IO share one scheduler, whose toString tells what it holds.
    // https://raw.githubusercontent.com/Kotlin/kotlinx.coroutines/1.10.2/kotlinx-coroutines-core/jvm/src/scheduling/CoroutineScheduler.kt#toString
    // not ported: parkedWorkers, blockingWorkers, cpuWorkers, dormant, terminated, queueSizes (platform: the queues, the
    // CPUs and the blocking tasks already tell)
    private fun offMainBusy(): Boolean {
        val state = coroutineScheduler.toString()
        return listOf("blocking tasks = ", "CPUs acquired = ", "global CPU queue size = ", "global blocking queue size = ").any { counter ->
            Regex(Regex.escape(counter) + "(\\d+)").find(state)?.groupValues?.get(1)?.toInt() != 0
        }
    }

    // https://raw.githubusercontent.com/Kotlin/kotlinx.coroutines/1.10.2/kotlinx-coroutines-core/jvm/src/scheduling/CoroutineScheduler.kt#CoroutineScheduler
    private val coroutineScheduler: Any by lazy {
        var type: Class<*>? = Dispatchers.Default.javaClass
        while (type != null && type.declaredFields.none { it.name == "coroutineScheduler" }) type = type.superclass
        checkNotNull(type) { "Dispatchers.Default holds no scheduler" }
            .getDeclaredField("coroutineScheduler").apply { isAccessible = true }.get(Dispatchers.Default)!!
    }

    private fun control(label: String): SemanticsNodeInteraction =
        compose.onAllNodes((hasText(label) or hasContentDescription(label)) and hasClickAction()).onLast()

    /** A tap on the control named [label], the last one drawn when several bear its name. */
    protected fun tap(label: String, ms: Long = REST_MS) {
        control(label).performClick()
        rest(ms)
    }

    protected fun tap(@StringRes id: Int, ms: Long = REST_MS) = tap(string(id), ms)

    /**
     * The same tap, on what asks a server that does not answer: the other threads are not waited for.
     * https://developer.android.com/develop/ui/compose/testing/synchronization
     */
    protected fun waitingFor(@StringRes id: Int) {
        control(string(id)).performClick()
        rest(SHEET_MS, waiting = true)
    }

    /** The control named [label] brought on screen, then clicked: a floating header may lie over it, so no finger here. */
    protected fun choose(label: String, ms: Long = REST_MS) {
        while (control(label).fetchSemanticsNode().scrollToNode()) rest()
        control(label).performSemanticsAction(SemanticsActions.OnClick)
        rest(ms)
    }

    /**
     * One scroll towards the node, false once it is in view: performScrollTo asks for a clock that runs by itself.
     * https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-test/src/commonMain/kotlin/androidx/compose/ui/test/Actions.kt#scrollToNode
     */
    private fun SemanticsNode.scrollToNode(): Boolean {
        val scrollableNode = generateSequence(parent) { it.parent }.firstOrNull { hasScrollAction().matches(it) } ?: return false
        val viewportInParent = scrollableNode.layoutInfo.coordinates.boundsInParent()
        val parentInRoot = scrollableNode.layoutInfo.coordinates.parentLayoutCoordinates?.positionInRoot() ?: Offset.Zero
        val viewport = viewportInParent.translate(parentInRoot)
        val target = Rect(positionInRoot, size.toSize())

        // The delta that scrolls the least; none when the two sides ask for opposite ways.
        // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/ui/ui-test/src/commonMain/kotlin/androidx/compose/ui/test/Actions.kt#L125-L128
        fun scrollDelta(a: Float, b: Float): Float = if (sign(a) == sign(b)) if (abs(a) < abs(b)) a else b else 0f

        // Our pages scroll one way only: no dx.
        val dy = scrollDelta(target.top - viewport.top, target.bottom - viewport.bottom)
        if (dy == 0f || SemanticsProperties.VerticalScrollAxisRange !in scrollableNode.config) return false
        compose.runOnUiThread { scrollableNode.config[SemanticsActions.ScrollBy].action?.invoke(0f, dy) }
        return true
    }

    protected fun choose(@StringRes id: Int, ms: Long = REST_MS) = choose(string(id), ms)

    /**
     * The first control named [label], when the rows under it bear its name too.
     * https://developer.android.com/develop/ui/compose/testing/apis
     */
    protected fun tapFirst(label: String) {
        compose.onAllNodes(hasText(label) and hasClickAction()).onFirst().performClick()
        rest()
    }

    /**
     * A tap on the control whose text only holds [label].
     * https://developer.android.com/develop/ui/compose/testing/apis
     */
    protected fun tapPart(label: String, ms: Long = REST_MS) {
        compose.onAllNodes(hasText(label, substring = true) and hasClickAction()).onLast().performClick()
        rest(ms)
    }

    /**
     * The control whose text holds [label], held.
     * https://developer.android.com/develop/ui/compose/testing/apis
     */
    protected fun holdPart(label: String) {
        compose.onAllNodes(hasText(label, substring = true) and hasClickAction()).onLast().performTouchInput { longClick() }
        rest(SHEET_MS)
    }

    protected fun shown(label: String): Boolean =
        compose.onAllNodes(hasText(label, substring = true) or hasContentDescription(label)).fetchSemanticsNodes().isNotEmpty()

    /** The page held at [x] and [y], as parts of the window: the words are drawn, no node names them. */
    protected fun holdPage(x: Float, y: Float) {
        compose.onRoot().performTouchInput { longClick(Offset(width * x, height * y)) }
        rest(SHEET_MS)
        check(shown(string(R.string.memorise))) { "no word at $x, $y" }
    }

    /** The list or the page dragged up to its end. */
    protected fun toTheEnd(drags: Int = 6) {
        repeat(drags) {
            compose.onAllNodes(hasScrollAction()).onFirst().performTouchInput { swipeUp(startY = height * 0.8f, endY = height * 0.2f, durationMillis = 200) }
            rest()
        }
        rest(SHEET_MS)
    }

    protected companion object {
        const val STEP_MS = 48L
        const val REST_MS = 480L
        const val THEME_MS = 336L
        /** A sheet comes 260 ms after the finger and takes 420 ms. */
        const val SHEET_MS = 960L
        /** A surah's title and its basmala are written when its page opens. */
        const val OPENING_MS = 2_400L
        private const val TRIES = 20_000
    }
}
