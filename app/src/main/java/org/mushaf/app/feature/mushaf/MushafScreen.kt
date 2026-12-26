package org.mushaf.app.feature.mushaf

import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import org.mushaf.app.ui.glass.drawGround
import androidx.compose.material3.LocalContentColor
import androidx.compose.foundation.background
import android.app.Activity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.fontResource
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.text.style.TextAlign
import org.mushaf.app.feature.common.IconControl
import org.mushaf.app.feature.common.EvenRows
import org.mushaf.app.data.khatmah.Khatmah
import org.mushaf.app.data.quran.Script
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.animation.SizeTransform
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.pager.PagerState
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay
import org.mushaf.app.core.quran.PageLine
import org.mushaf.app.data.quran.Riwayat
import org.mushaf.app.feature.hifz.Spot
import org.mushaf.app.ui.component.PageGutter
import org.mushaf.app.ui.component.WholeText
import org.mushaf.app.ui.component.reducedMotion
import org.mushaf.app.ui.theme.quranFont
import org.mushaf.app.ui.theme.basmalaFor
import org.mushaf.app.core.quran.Riwayah
import org.mushaf.app.R
import org.mushaf.app.core.quran.AyahKey
import org.mushaf.app.core.quran.MushafPage
import org.mushaf.app.core.quran.PAGES
import org.mushaf.app.core.quran.Word
import org.mushaf.app.data.quran.PageFonts
import org.mushaf.app.data.quran.Quran
import org.mushaf.app.data.settings.SettingsStore
import org.mushaf.app.ui.component.FloatingAction
import org.mushaf.app.ui.component.FloatingFrame
import org.mushaf.app.ui.component.FloatingPane
import org.mushaf.app.ui.component.FloatingTop
import org.mushaf.app.ui.component.rememberHaptics
import org.mushaf.app.ui.icon.AppIcons
import org.mushaf.app.feature.listen.Listen
import org.mushaf.app.feature.hifz.HifzPane
import org.mushaf.app.feature.hifz.HifzSession
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.FlowRow
import org.mushaf.app.data.audio.Recitations
import org.mushaf.app.data.offline.Pack
import org.mushaf.app.feature.offline.OfferDownload
import org.mushaf.app.feature.listen.ListenPane

/**
 * The mushaf: its pages fill the window, turned from right to left. A tap
 * shows the glass over them (where the reader is, the index, settings) or
 * hides it with the system bars; a long press on a word opens its ayah.
 * On a wide window two pages face each other, as in a book.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MushafScreen(
    onOpenIndex: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenMeaning: (AyahKey) -> Unit,
    onOpenTafsir: (AyahKey) -> Unit,
    onOpenHifz: () -> Unit,
    onOpenPlay: () -> Unit
) {
    val quran: Quran = koinInject()
    val fonts: PageFonts = koinInject()
    val reader: Reader = koinInject()
    val store: SettingsStore = koinInject()
    val settings by store.settings.collectAsState()
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()

    // The riwayah's own font; Hafs alone has the print fonts of each page.
    val hafs = quranFont()
    val warsh = settings.riwayah == Riwayah.WARSH
    val surahNames = remember { FontFamily(Font(R.font.surah_names)) }
    val arrived by fonts.arrived.collectAsState()
    val marked by reader.marked.collectAsState()
    val listen: Listen = koinInject()
    val heard by listen.state.collectAsState()
    val hifz: HifzSession = koinInject()
    val session by hifz.session.collectAsState()
    val meta by produceState(quran.metaNow, quran) { value = quran.meta() }

    var chrome by rememberSaveable { mutableStateOf(true) }
    var opened by remember { mutableStateOf<Word?>(null) }
    var legend by remember { mutableStateOf(false) }
    var khatmahOpen by remember { mutableStateOf(false) }
    val khatmah: Khatmah = koinInject()
    val reduce = reducedMotion()
    val motion = MaterialTheme.motionScheme
    // The ayah's sheet waits until the ayah has lit up from the word held.
    var lit by remember { mutableStateOf(false) }
    LaunchedEffect(opened != null) {
        if (opened != null && !reduce) delay(LIT_AFTER_MS)
        lit = opened != null
    }
    // A riwayah just chosen: its name in the top pill a moment, the pages written again.
    val riwayat: Riwayat = koinInject()
    val announced by riwayat.announced.collectAsState()
    LaunchedEffect(announced) {
        if (announced == null) return@LaunchedEffect
        chrome = true
        delay(2200)
        riwayat.announcedShown()
    }
    // The page reached by a jump (the index, a search): a surah opening there rises into place.
    var jumped by remember { mutableStateOf<Int?>(null) }

    val recitations: Recitations = koinInject()
    val offline: org.mushaf.app.data.offline.Offline = koinInject()
    val surahPlaying = heard.key?.surah
    OfferDownload(
        pack = Pack.Recitation(store.reciter(settings.riwayah)),
        wanted = heard.playing && remember(settings.reciter, settings.warshReciter, settings.riwayah) { recitations.kept(store.reciter(settings.riwayah)) } < 114,
        title = stringResource(R.string.keep_recitation_offline),
        text = stringResource(if (settings.wifiOnly) R.string.offer_recitation_wifi else R.string.offer_recitation, Recitations.reciter(store.reciter(settings.riwayah)).name),
        one = stringResource(R.string.this_surah_only) to {
            // Kept like any download: in the background, its progress in a notification, again later if it fails.
            surahPlaying?.let { n -> offline.start(Pack.Surah(store.reciter(settings.riwayah), n)) }
            Unit
        }
    )

    // The basmala as this riwayah's mushaf writes it: Warsh's from its first page.
    val basmalaText by produceState(basmalaFor(settings.riwayah), settings.riwayah) {
        if (settings.riwayah == Riwayah.WARSH) {
            value = quran.page(1).words.filter { it.key.surah == 1 && it.key.ayah == 0 }.joinToString(" ") { it.text }
                .ifEmpty { basmalaFor(Riwayah.WARSH) }
        }
    }


    // The screen stays on while reading, and lets go after ten minutes without a touch,
    // unless a recitation or a hifz session goes on: a phone left aside sleeps.
    var touched by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var idle by remember { mutableStateOf(false) }
    LaunchedEffect(touched) {
        idle = false
        delay(10 * 60_000L)
        idle = true
    }
    KeepScreenOn(settings.keepScreenOn && (!idle || heard.active || session != null))
    SystemBars(visible = chrome || opened != null)
    // The glass hides itself FOLD_AFTER_MS after the last touch, the delay and the touch watch of the listen
    // pane's fold (below), as immersive mode hides the bars until the next touch
    // (https://developer.android.com/develop/ui/views/layout/immersive); a tap on the page brings it back.
    // It stays while a sheet, the legend, the khatmah or a hifz session is open.
    val glassBusy = opened != null || legend || khatmahOpen || session != null
    LaunchedEffect(chrome, touched, glassBusy) {
        if (chrome && !glassBusy) {
            delay(FOLD_AFTER_MS)
            chrome = false
        }
    }

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    touched = System.currentTimeMillis()
                }
            }
    ) {
        // Two pages need a tablet's height too; a phone on its side shows one
        // page across its width, scrolled down like a page held close.
        val spread = settings.twoPages && maxWidth > maxHeight && maxWidth >= 700.dp && maxHeight >= 500.dp
        val scrolled = !spread && maxWidth > maxHeight && maxHeight < 500.dp
        val pageHeight = maxWidth * 1.45f
        val perItem = if (spread) 2 else 1
        val count = if (spread) PAGES / 2 else PAGES
        // A new pager when one page becomes two or back: its saved place counts in spreads or in pages.
        // The saved page read through collectAsState, as ComposableStateFlowValueDetector asks
        // (https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/runtime/runtime-lint/src/main/java/androidx/compose/runtime/lint/ComposableStateFlowValueDetector.kt).
        val savedPage by reader.page.collectAsState()
        val pager = key(perItem) { rememberPagerState(initialPage = (savedPage - 1) / perItem) { count } }
        // Pinched closer: the page shown grows and moves under the finger; turning comes back at 1×.
        // From Compose's own drag state of the pager (collectIsDraggedAsState,
        // https://developer.android.com/develop/ui/compose/touch-input/user-interactions/handling-interactions).
        val dragged by pager.interactionSource.collectIsDraggedAsState()
        LaunchedEffect(dragged) { if (dragged) chrome = false }
        val zoom = remember { PageZoom() }
        LaunchedEffect(pager.currentPage) { zoom.reset() }
        val current = pager.currentPage * perItem + 1
        // A phone on its side scrolls each page (one page to an item then): its scroll state is kept by page number,
        // so a drag on the floating header scrolls the page in view.
        val pageScrolls = remember { HashMap<Int, androidx.compose.foundation.ScrollState>() }
        val settled = !pager.isScrollInProgress
        val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
        // Cream: the warm paper and brown-black ink of a printed mushaf (a warm dusk in the dark).
        val cream = if (!settings.cream) null else if (dark) CREAM_DARK else CREAM
        // The page in the phone's own colours (Material You): its main tone at the top
        // fading into its second one, clear enough to see, soft enough to read on.
        val scheme = MaterialTheme.colorScheme
        val tint = remember(scheme, dark) {
            androidx.compose.ui.graphics.Brush.linearGradient(
                listOf(
                    scheme.primaryContainer.copy(alpha = if (dark) 0.30f else 0.55f),
                    scheme.secondaryContainer.copy(alpha = if (dark) 0.18f else 0.35f),
                    scheme.tertiaryContainer.copy(alpha = if (dark) 0.26f else 0.50f)
                )
            )
        }
        // The page that turns hides the one beneath with what lies under a page
        // at rest: the cream paper, else the window's ground at this place and the tint.
        val look = org.mushaf.app.ui.glass.LocalGlass.current
        // What the tajweed greys are darkened against by day: the cream paper, else the page's darkest tone.
        val dayGround = remember(scheme, cream, look) { if (dark) null else (cream?.first ?: pageDayGround(scheme, look)).toArgb() }
        val background = scheme.background
        var pagerAt by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
        var window by remember { mutableStateOf(androidx.compose.ui.geometry.Size.Zero) }
        // Pure black: the page is the ground's black, neither tint nor halo on it; the cream paper stays cream.
        val plain = cream?.first ?: background.takeIf { dark && settings.pureBlack }
        val light = if (dark) plain ?: look?.ground ?: background else androidx.compose.ui.graphics.Color.White
        val paper: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit = remember(plain, look, background, tint) {
            if (plain != null) {
                { drawRect(plain) }
            } else {
                {
                    drawGround(look, background, pagerAt, window)
                    drawRect(tint)
                }
            }
        }
        // Where the page was last taken, as a fraction of its height: low by default, the corner.
        var grab by remember { mutableFloatStateOf(0.9f) }

        // The page shown is remembered; the fonts of the pages around it are fetched ahead, for the ground of now (null: dark).
        val fontGround by rememberUpdatedState(dayGround)
        LaunchedEffect(pager, perItem) {
            snapshotFlow { pager.currentPage }.distinctUntilChanged().collect { item ->
                val first = item * perItem + 1
                // A page left on screen while another is asked for is only passed: neither the place nor the khatmah moves.
                if (!reader.shown(first, perItem)) return@collect
                khatmah.shown(first + perItem - 1, perItem)
                fonts.prefetch(settings.script, (first - 2)..(first + perItem + 2), fontGround == null, fontGround)
            }
        }
        // The page follows the voice.
        val heardKey = heard.key
        LaunchedEffect(heardKey, settings.followVoice) {
            val key = heardKey ?: return@LaunchedEffect
            if (!settings.followVoice) return@LaunchedEffect
            val page = quran.pageOf(key)
            if (page !in current until current + perItem) pager.animateScrollToPage((page - 1) / perItem, animationSpec = motion.slowEffectsSpec())
        }
        // A page asked for by the index or a search.
        val goTo by reader.goTo.collectAsState()
        LaunchedEffect(goTo, perItem) {
            val target = goTo ?: return@LaunchedEffect
            jumped = target
            pager.scrollToPage((target - 1) / perItem)
            reader.wentTo()
        }
        // The mark of a jump stays until the reader turns the page.
        LaunchedEffect(pager) {
            snapshotFlow { pager.currentPage }.distinctUntilChanged().collect {
                if (marked != null && reader.goTo.value == null) reader.unmark()
            }
        }

        FloatingFrame(
            bottom = 0.dp,
            scroll = if (scrolled) pageScrolls.getOrPut(current) { androidx.compose.foundation.ScrollState(0) } else null,
            top = {
                AnimatedVisibility(
                    visible = chrome,
                    enter = fadeIn(motion.defaultEffectsSpec()) + slideInVertically(motion.defaultSpatialSpec()) { -it / 2 },
                    exit = fadeOut(motion.defaultEffectsSpec()) + slideOutVertically(motion.defaultSpatialSpec()) { -it / 2 }
                ) {
                    val surah = meta?.let { m -> pageSurah(m.pageStart, current)?.let { m.surahs[it - 1] } }
                    FloatingTop(
                        title = null,
                        leading = { FloatingAction(AppIcons.MenuBook, stringResource(R.string.index), onOpenIndex) },
                        trailing = { FloatingAction(AppIcons.Settings, stringResource(R.string.settings), onOpenSettings) },
                        center = {
                            FloatingPane(shape = CircleShape, onClick = { haptics.tick(); onOpenIndex() }) {
                                AnimatedContent(
                                    targetState = announced?.label ?: surah?.title ?: " ",
                                    transitionSpec = {
                                        fadeIn(motion.defaultEffectsSpec()) togetherWith fadeOut(motion.defaultEffectsSpec()) using
                                            SizeTransform { _, _ -> motion.defaultSpatialSpec() }
                                    },
                                    contentAlignment = Alignment.Center,
                                    label = "title"
                                ) { title ->
                                    Box(Modifier.heightIn(min = 48.dp).padding(horizontal = 18.dp, vertical = 10.dp), contentAlignment = Alignment.Center) {
                                        WholeText(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                                    }
                                }
                            }
                        }
                    )
                }
            },
            overlay = {
                Column(
                    Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = PageGutter, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // While it plays, the pane folds into a strip at the foot of the screen so the
                    // last lines can be followed; a tap unfolds it, and it folds again a few seconds
                    // after the last touch, as a video player's controls do (2026-10-10).
                    var unfolded by remember { mutableStateOf(true) }
                    var touched by remember { mutableIntStateOf(0) }
                    LaunchedEffect(heard.playing, unfolded, touched) {
                        if (heard.playing && unfolded) {
                            kotlinx.coroutines.delay(FOLD_AFTER_MS)
                            unfolded = false
                        }
                        if (!heard.playing) unfolded = true
                    }
                    AnimatedVisibility(
                        visible = heard.active && opened == null,
                        enter = fadeIn(motion.defaultEffectsSpec()) + slideInVertically(motion.defaultSpatialSpec()) { it / 2 },
                        exit = fadeOut(motion.defaultEffectsSpec()) + slideOutVertically(motion.defaultSpatialSpec()) { it }
                    ) {
                        // One place for both, its foot still: the pane turns into the strip and back.
                        // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/animation/animation/src/commonMain/kotlin/androidx/compose/animation/AnimatedContent.kt#AnimatedContent
                        AnimatedContent(
                            targetState = unfolded,
                            transitionSpec = {
                                fadeIn(motion.defaultEffectsSpec()) togetherWith fadeOut(motion.defaultEffectsSpec()) using
                                    SizeTransform(clip = false, sizeAnimationSpec = { _, _ -> motion.defaultSpatialSpec() })
                            },
                            contentAlignment = Alignment.BottomCenter,
                            label = "listen"
                        ) { targetState ->
                            // A touch anywhere on the pane keeps it open, seen before its controls take it.
                            // https://raw.githubusercontent.com/androidx/androidx/androidx-main/compose/foundation/foundation/src/commonMain/kotlin/androidx/compose/foundation/gestures/TapGestureDetector.kt#awaitFirstDown
                            if (!targetState) org.mushaf.app.feature.listen.ListenStrip { haptics.tick(); unfolded = true; touched++ }
                            else Box(Modifier.pointerInput(Unit) {
                                awaitEachGesture {
                                    awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                                    touched++
                                }
                            }) { ListenPane() }
                        }
                    }
                    val s = session
                    val pageWords by produceState(emptyList<Word>(), s != null, current, perItem) {
                        if (s != null) value = (current until current + perItem).flatMap { quran.page(it).words }
                    }
                    // Hidden with the rest of the glass by a tap on the page, so the lesson's lines show whole.
                    HifzPane(s, pageWords, visible = s != null && opened == null && chrome)
                }
                AnimatedVisibility(
                    visible = chrome && opened == null && !legend && !khatmahOpen && !heard.active && session == null,
                    enter = fadeIn(motion.defaultEffectsSpec()) + scaleIn(motion.defaultSpatialSpec(), initialScale = 0.92f),
                    exit = fadeOut(motion.defaultEffectsSpec()) + scaleOut(motion.defaultSpatialSpec(), targetScale = 0.92f),
                    modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 16.dp)
                ) {
                    val juz = meta?.juz?.lastOrNull { it.page <= current }?.n
                    val quarter = meta?.quarters?.lastOrNull { it.page <= current }?.n
                    val actions: @Composable () -> Unit = {
                        IconControl(AppIcons.School, stringResource(R.string.hifz), onOpenHifz)
                        IconControl(AppIcons.Puzzle, stringResource(R.string.games), onOpenPlay)
                        if (!warsh && settings.script == Script.TAJWEED && settings.script.usable) {
                            IconControl(AppIcons.Palette, stringResource(R.string.tajweed_colours), { legend = true })
                        }
                        IconControl(AppIcons.Translate, stringResource(R.string.read_with_meaning), {
                            scope.launch { onOpenMeaning(quran.firstAyah(current)) }
                        })
                        IconControl(AppIcons.Play, stringResource(R.string.listen), {
                            scope.launch {
                                // On from the ayah heard last, when it is on the pages shown; else from their first ayah.
                                val last = settings.lastHeard?.let { AyahKey.parse(it) }
                                val from = last?.takeIf { quran.pageOf(it) in current until current + perItem } ?: quran.firstAyah(current)
                                listen.play(from)
                            }
                        }, accent = true)
                    }
                    val pill: @Composable (Modifier) -> Unit = { m ->
                        PagePill(current, if (spread) current + 1 else null, juz, quarter, m) { haptics.tick(); khatmahOpen = true }
                    }
                    // The whole width used: one line where it fits, else the actions on one line and the page under them.
                    BoxWithConstraints(Modifier.padding(horizontal = PageGutter).widthIn(max = 720.dp).fillMaxWidth()) {
                        if (maxWidth >= 600.dp) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                pill(Modifier.weight(1f))
                                Box(Modifier.weight(1.4f)) { EvenRows(minSlot = 48.dp) { actions() } }
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                EvenRows(minSlot = 48.dp) { actions() }
                                pill(Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
                AnimatedVisibility(
                    visible = khatmahOpen && opened == null,
                    enter = fadeIn(motion.defaultEffectsSpec()) + slideInVertically(motion.defaultSpatialSpec()) { it / 2 },
                    exit = fadeOut(motion.defaultEffectsSpec()) + slideOutVertically(motion.defaultSpatialSpec()) { it / 2 },
                    modifier = Modifier.align(Alignment.BottomCenter)
                ) {
                    KhatmahSheet(current, onGo = { p -> khatmahOpen = false; reader.go(p) }) { khatmahOpen = false }
                }
                AnimatedVisibility(
                    visible = legend && opened == null,
                    enter = fadeIn(motion.defaultEffectsSpec()) + slideInVertically(motion.defaultSpatialSpec()) { it / 2 },
                    exit = fadeOut(motion.defaultEffectsSpec()) + slideOutVertically(motion.defaultSpatialSpec()) { it / 2 },
                    modifier = Modifier.align(Alignment.BottomCenter)
                ) {
                    TajweedLegend(dark) { legend = false }
                }
                AnimatedVisibility(
                    visible = opened != null && lit,
                    enter = fadeIn(motion.defaultEffectsSpec()) + slideInVertically(motion.defaultSpatialSpec()) { it / 2 },
                    exit = fadeOut(motion.defaultEffectsSpec()) + slideOutVertically(motion.defaultSpatialSpec()) { it / 2 },
                    modifier = Modifier.align(Alignment.BottomCenter)
                ) {
                    var last by remember { mutableStateOf(opened) }
                    opened?.let { last = it }
                    last?.let { word ->
                        AyahSheet(
                            word, hafs,
                            onClose = { opened = null },
                            onOpenMeaning = { k -> opened = null; onOpenMeaning(k) },
                            onOpenTafsir = { k -> opened = null; onOpenTafsir(k) },
                            onPlay = { k -> opened = null; listen.play(k) },
                            onRepeat = { from, to -> opened = null; listen.play(from, until = to) },
                            onMemorise = { k -> opened = null; scope.launch { hifz.startLesson(listOf(k), quran.pageOf(k)) } }
                        )
                    }
                }
            }
        ) { _ ->
            // The pages keep clear of the system bars even when those are hidden,
            // so a page never moves when the glass comes and goes.
            val bars = WindowInsets.systemBarsIgnoringVisibility.union(WindowInsets.displayCutout).asPaddingValues()
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                HorizontalPager(
                    state = pager,
                    userScrollEnabled = !zoom.zoomed,
                    beyondViewportPageCount = 1,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(if (plain != null) Modifier.background(plain) else Modifier.background(tint))
                        .onGloballyPositioned {
                            pagerAt = it.positionInRoot()
                            window = it.findRootCoordinates().size.let { s -> androidx.compose.ui.geometry.Size(s.width.toFloat(), s.height.toFloat()) }
                        }
                        // Where the finger takes the page: the fold follows it. Watched only, never taken from the pager.
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                if (size.height > 0) grab = (down.position.y / size.height).coerceIn(0f, 1f)
                            }
                        }
                ) { item ->
                    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, LocalContentColor provides (cream?.second ?: LocalContentColor.current)) {
                        Row(
                            Modifier
                                .fillMaxSize()
                                .then(if (item == pager.currentPage) Modifier.pageZoom(zoom) else Modifier)
                                .then(if (reduce) Modifier else Modifier.pageCurl(pager, item, paper, light) { grab })
                                // A page that scrolls takes the bars at its top and foot as content padding
                                // (below), so it runs under the bars to the window's edges; only the sides stay clear.
                                // https://developer.android.com/develop/ui/compose/layouts/insets
                                .padding(
                                    if (scrolled) androidx.compose.foundation.layout.PaddingValues(
                                        start = bars.calculateLeftPadding(LayoutDirection.Ltr),
                                        end = bars.calculateRightPadding(LayoutDirection.Ltr)
                                    ) else bars
                                )
                                // Airy: a margin round the text as in a printed book, so the lines breathe.
                                .padding(
                                    horizontal = when {
                                        spread -> if (settings.airy) 40.dp else 24.dp
                                        settings.airy -> maxWidth * 0.08f
                                        else -> 12.dp
                                    },
                                    vertical = if (scrolled) 0.dp else if (settings.airy) 14.dp else 8.dp
                                ),
                            horizontalArrangement = Arrangement.spacedBy(32.dp)
                        ) {
                            // Right to left: the odd page on the right, as in a printed mushaf.
                            val numbers = if (spread) listOf(item * 2 + 2, item * 2 + 1) else listOf(item + 1)
                            for (n in numbers) {
                                Box(
                                    Modifier
                                        .weight(1f)
                                        .fillMaxSize()
                                        // Padding after the scroll is the content's padding: the first line clears the
                                        // status bar and the last stays reachable above the gesture bar, while the page
                                        // itself scrolls to the screen's edges (insets doc, as for a LazyColumn's contentPadding).
                                        .then(
                                            if (scrolled) Modifier.verticalScroll(pageScrolls.getOrPut(n) { androidx.compose.foundation.ScrollState(0) }).padding(
                                                top = bars.calculateTopPadding() + if (settings.airy) 14.dp else 8.dp,
                                                bottom = bars.calculateBottomPadding() + if (settings.airy) 14.dp else 8.dp
                                            ) else Modifier
                                        )
                                ) {
                                    val page by produceState<MushafPage?>(null, n, settings.riwayah) { value = quran.page(n) }
                                    val shown = page
                                    if (shown != null) {
                                        val opensSurah = remember(shown) { shown.lines.any { it is PageLine.Title } }
                                        // Read again when a font arrives.
                                        val print = remember(n, settings.script, arrived, warsh, dark, dayGround) {
                                            if (!warsh && settings.script.usable) fonts.family(settings.script, n, dark, dayGround) else null
                                        }
                                        PageView(
                                            page = shown,
                                            print = print,
                                            hafs = hafs,
                                            basmala = remember(settings.script, arrived, warsh, dark, dayGround) {
                                                if (!warsh && settings.script.usable) fonts.family(settings.script, 1, dark, dayGround) else null
                                            },
                                            basmalaText = basmalaText,
                                            surahNames = surahNames,
                                            marked = marked ?: heard.key.takeIf { !settings.followVoice },
                                            heard = heard.key.takeIf { settings.followVoice },
                                            heardWord = heard.heard?.word,
                                            held = opened,
                                            slipped = { w -> session?.slipped?.contains(Spot(w.key, w.position)) == true },
                                            opening = opensSurah && n !in reader.opened,
                                            entrance = when {
                                                announced != null -> Entrance.INK
                                                jumped == n && opensSurah && n !in reader.opened -> Entrance.RISE
                                                else -> null
                                            },
                                            active = settled && n in current until current + perItem,
                                            onShown = {
                                                if (opensSurah) reader.opened += n
                                                if (jumped == n) jumped = null
                                            },
                                            cream = cream != null,
                                            show = { w -> session?.showOf(w) ?: WordShow.ALL },
                                            onWordTap = { w ->
                                                val sess = session
                                                if (sess != null && sess.showOf(w) != WordShow.ALL) { haptics.tick(); hifz.reveal(w); true } else false
                                            },
                                            onTap = {
                                                when {
                                                    opened != null -> opened = null
                                                    legend -> legend = false
                                                    khatmahOpen -> khatmahOpen = false
                                                    else -> chrome = !chrome
                                                }
                                            },
                                            modifier = if (scrolled) Modifier.height(pageHeight) else Modifier,
                                            onLongPress = { w ->
                                                // The basmala Warsh prints before al-Fatihah is not an ayah.
                                                if (w.key.ayah == 0) return@PageView
                                                haptics.firm()
                                                if (session != null && w.key in session!!.keys) hifz.slip(w) else opened = w
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** The surah the page starts in. */
private fun pageSurah(pageStart: List<String>, page: Int): Int? =
    pageStart.getOrNull(page - 1)?.let { AyahKey.parse(it)?.surah }

@Composable
private fun PagePill(page: Int, second: Int?, juz: Int?, quarter: Int?, modifier: Modifier, onClick: () -> Unit) {
    // A tap opens the khatmah.
    FloatingPane(shape = CircleShape, onClick = onClick, modifier = modifier) {
        val pages = if (second != null) stringResource(R.string.pages_range, page, second) else stringResource(R.string.page_title, page)
        val place = buildList {
            juz?.let { add(stringResource(R.string.juz_n, it)) }
            quarter?.let { add(hizbLabel(it)) }
        }.joinToString(", ") // as AOSP Dialer's CallLogEntryText.java joinSecondaryTextComponents (https://android.googlesource.com/platform/packages/apps/Dialer/+/refs/heads/main/java/com/android/dialer/calllogutils/CallLogEntryText.java)
        Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 18.dp, vertical = 4.dp), contentAlignment = Alignment.Center) {
            WholeText(if (place.isEmpty()) pages else "$pages, $place", style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
        }
    }
}

/** "Hizb 3", "¼ Hizb 3", "½ Hizb 3", "¾ Hizb 3" for quarter n of 240. */
@Composable
fun hizbLabel(quarter: Int): String {
    val hizb = (quarter - 1) / 4 + 1
    return when ((quarter - 1) % 4) {
        0 -> stringResource(R.string.hizb_n, hizb)
        1 -> stringResource(R.string.hizb_quarter, hizb)
        2 -> stringResource(R.string.hizb_half, hizb)
        else -> stringResource(R.string.hizb_three_quarters, hizb)
    }
}

@Composable
private fun KeepScreenOn(on: Boolean) {
    val view = LocalView.current
    DisposableEffect(on) {
        view.keepScreenOn = on
        onDispose { view.keepScreenOn = false }
    }
}

/** The status and navigation bars follow the glass: hidden with it, back with a swipe. */
@Composable
private fun SystemBars(visible: Boolean) {
    val view = LocalView.current
    DisposableEffect(visible) {
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (visible) controller?.show(WindowInsetsCompat.Type.systemBars())
        else controller?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { controller?.show(WindowInsetsCompat.Type.systemBars()) }
    }
}

/** The cream page and its ink, by day and by night. */
internal val CREAM = androidx.compose.ui.graphics.Color(0xFFF6EEDC) to androidx.compose.ui.graphics.Color(0xFF2B2118)
internal val CREAM_DARK = androidx.compose.ui.graphics.Color(0xFF1F1B15) to androidx.compose.ui.graphics.Color(0xFFEDE3CF)

/** The recitation's pane folds this long after the last touch while it plays. */
private const val FOLD_AFTER_MS = 4_000L

/** The time an ayah takes to light up from the word held. */
private const val LIT_AFTER_MS = 260L
