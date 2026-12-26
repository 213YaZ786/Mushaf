package org.mushaf.app.navigation

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import org.koin.compose.koinInject
import org.mushaf.app.feature.hifz.SimilarScreen
import org.mushaf.app.feature.hifz.TestScreen
import androidx.compose.runtime.LaunchedEffect
import org.mushaf.app.data.sources.Sources
import androidx.compose.runtime.rememberCoroutineScope
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavType
import androidx.navigation.navArgument
import kotlinx.coroutines.launch
import org.mushaf.app.core.quran.AyahKey
import org.mushaf.app.data.quran.Quran
import org.mushaf.app.feature.meaning.MeaningScreen
import org.mushaf.app.feature.offline.OfflineScreen
import org.mushaf.app.feature.welcome.WelcomeScreen
import org.mushaf.app.feature.hifz.HifzScreen
import org.mushaf.app.feature.play.PlayScreen
import org.mushaf.app.feature.play.SurahGames
import org.mushaf.app.feature.mushaf.Reader
import org.mushaf.app.feature.tafsir.TafsirScreen
import org.mushaf.app.feature.translations.TranslationsScreen
import org.mushaf.app.BuildConfig
import org.mushaf.app.data.settings.SettingsStore
import org.mushaf.app.feature.about.AboutScreen
import org.mushaf.app.feature.index.IndexScreen
import org.mushaf.app.feature.mushaf.MushafScreen
import org.mushaf.app.feature.settings.SettingsScreen
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.res.stringResource
import org.mushaf.app.R
import org.mushaf.app.core.common.FileTrouble
import org.mushaf.app.core.common.KeptFiles
import org.mushaf.app.ui.component.BoldButton
import org.mushaf.app.ui.component.SafePlayer
import org.mushaf.app.ui.component.UpdatePrompt
import org.mushaf.app.ui.glass.GlassLook
import org.mushaf.app.ui.glass.LocalGlass
import org.mushaf.app.ui.glass.glassGround
import org.mushaf.app.ui.component.ZoneAlertDialog

private object Routes {
    const val MUSHAF = "mushaf"
    const val INDEX = "index"
    const val SETTINGS = "settings"
    const val ABOUT = "about"
    const val MEANING = "meaning/{s}/{a}"
    const val TAFSIR = "tafsir/{s}/{a}"
    const val TRANSLATIONS = "translations"
    const val OFFLINE = "offline"
    const val WELCOME = "welcome"
    const val HIFZ = "hifz"
    const val HIFZ_TEST = "hifz/test"
    const val HIFZ_SIMILAR = "hifz/similar"
    const val PLAY = "play"
    const val GAMES = "play/{s}"
    fun games(s: Int) = "play/$s"
    fun meaning(k: AyahKey) = "meaning/${k.surah}/${k.ayah}"
    fun tafsir(k: AyahKey) = "tafsir/${k.surah}/${k.ayah}"
}

private fun NavBackStackEntry.key(): AyahKey =
    AyahKey(arguments?.getInt("s") ?: 1, arguments?.getInt("a") ?: 1)

private val keyArgs = listOf(navArgument("s") { type = NavType.IntType }, navArgument("a") { type = NavType.IntType })

/** The app's screens. It opens on the mushaf, at the page left last. */
@Composable
fun MushafApp() {
    val store: SettingsStore = koinInject()
    val settings by store.settings.collectAsState()
    val navController = rememberNavController()
    val sources: Sources = koinInject()
    val translations: org.mushaf.app.data.quran.Translations = koinInject()
    // A newer list of sources, from the app's repository, at most once a week;
    // then the translations chosen while offline, if any are still missing.
    LaunchedEffect(Unit) {
        sources.refresh()
        translations.ensure(store.current.translations)
    }
    val motion = MaterialTheme.motionScheme
    NavHost(
        navController = navController,
        startDestination = if (settings.welcomeSeen) Routes.MUSHAF else Routes.WELCOME,
        // Opening scales up from slightly small, going back scales down, the
        // same motion as the other apps.
        enterTransition = {
            scaleIn(initialScale = 0.92f, animationSpec = motion.defaultSpatialSpec()) + fadeIn(animationSpec = motion.defaultEffectsSpec())
        },
        exitTransition = { fadeOut(animationSpec = motion.defaultEffectsSpec()) },
        popEnterTransition = { fadeIn(animationSpec = motion.defaultEffectsSpec()) },
        popExitTransition = {
            scaleOut(targetScale = 0.92f, animationSpec = motion.defaultSpatialSpec()) + fadeOut(animationSpec = motion.defaultEffectsSpec())
        },
        modifier = Modifier.fillMaxSize()
    ) {
        composable(Routes.MUSHAF) {
            // Pure black: the page stands on black alone, no halo under it nor in its panes.
            val ground = MaterialTheme.colorScheme.background
            val look = LocalGlass.current?.let { if (ground == Color.Black) GlassLook(it.dark, it.ground, emptyList(), it.zoneTint, it.floatTint, it.accentTint) else it }
            CompositionLocalProvider(LocalGlass provides look) {
                Box(Modifier.fillMaxSize().then(if (ground == Color.Black) Modifier.glassGround(look, ground) else Modifier)) {
                    MushafScreen(
                        onOpenIndex = { navController.navigate(Routes.INDEX) },
                        onOpenSettings = { navController.navigate(Routes.SETTINGS) },
                        onOpenMeaning = { k -> navController.navigate(Routes.meaning(k)) },
                        onOpenTafsir = { k -> navController.navigate(Routes.tafsir(k)) },
                        onOpenHifz = { navController.navigate(Routes.HIFZ) },
                        onOpenPlay = { navController.navigate(Routes.PLAY) }
                    )
                }
            }
        }
        composable(Routes.PLAY) {
            ReadableScroll { PlayScreen(onBack = { navController.popBackStack() }, onOpenSurah = { navController.navigate(Routes.games(it)) }) }
        }
        composable(Routes.GAMES, arguments = listOf(navArgument("s") { type = NavType.IntType })) { entry ->
            ReadableScroll { SurahGames(entry.arguments?.getInt("s") ?: 114, onBack = { navController.popBackStack() }) }
        }
        composable(Routes.HIFZ) {
            ReadableScroll {
                HifzScreen(
                    onBack = { navController.popBackStack() },
                    onOpenMushaf = { navController.popBackStack(Routes.MUSHAF, inclusive = false) },
                    onOpenTest = { navController.navigate(Routes.HIFZ_TEST) },
                    onOpenSimilar = { navController.navigate(Routes.HIFZ_SIMILAR) }
                )
            }
        }
        composable(Routes.HIFZ_TEST) {
            TestScreen(onBack = { navController.popBackStack() })
        }
        composable(Routes.HIFZ_SIMILAR) {
            val reader: org.mushaf.app.feature.mushaf.Reader = org.koin.compose.koinInject()
            val quran: org.mushaf.app.data.quran.Quran = org.koin.compose.koinInject()
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            SimilarScreen(
                onBack = { navController.popBackStack() },
                onOpen = { k ->
                    scope.launch {
                        reader.go(quran.pageOf(k), k)
                        navController.popBackStack(Routes.MUSHAF, inclusive = false)
                    }
                }
            )
        }
        composable(Routes.MEANING, arguments = keyArgs) { entry ->
            val reader: Reader = koinInject()
            val quran: Quran = koinInject()
            val scope = rememberCoroutineScope()
            Readable {
                MeaningScreen(
                    start = entry.key(),
                    onBack = { navController.popBackStack() },
                    onOpenTranslations = { navController.navigate(Routes.TRANSLATIONS) },
                    onOpenTafsir = { k -> navController.navigate(Routes.tafsir(k)) },
                    onOpenInMushaf = { k ->
                        scope.launch {
                            reader.go(quran.pageOf(k), k)
                            navController.popBackStack(Routes.MUSHAF, inclusive = false)
                        }
                    }
                )
            }
        }
        composable(Routes.TAFSIR, arguments = keyArgs) { entry ->
            ReadableScroll { TafsirScreen(entry.key(), onBack = { navController.popBackStack() }) }
        }
        composable(Routes.WELCOME) {
            Readable {
                WelcomeScreen(onFinish = {
                    if (!navController.popBackStack()) {
                        navController.navigate(Routes.MUSHAF) { popUpTo(Routes.WELCOME) { inclusive = true } }
                    }
                })
            }
        }
        composable(Routes.OFFLINE) {
            ReadableScroll { OfflineScreen(onBack = { navController.popBackStack() }) }
        }
        composable(Routes.TRANSLATIONS) {
            Readable { TranslationsScreen(onBack = { navController.popBackStack() }) }
        }
        composable(Routes.INDEX) {
            Readable { IndexScreen(onBack = { navController.popBackStack() }) }
        }
        composable(Routes.SETTINGS) {
            ReadableScroll {
                SettingsScreen(
                    onBack = { navController.popBackStack() },
                    onOpenAbout = { navController.navigate(Routes.ABOUT) },
                    onOpenTranslations = { navController.navigate(Routes.TRANSLATIONS) },
                    onOpenOffline = { navController.navigate(Routes.OFFLINE) }
                )
            }
        }
        composable(Routes.ABOUT) {
            ReadableScroll { AboutScreen(onBack = { navController.popBackStack() }, onGuide = { navController.navigate(Routes.WELCOME) }) }
        }
    }
    // A file of the reader's that could not be read or written is said, with the way out.
    val kept: KeptFiles = koinInject()
    val trouble by kept.trouble.collectAsState()
    trouble?.let {
        ZoneAlertDialog(
            onDismissRequest = kept::told,
            text = { Text(stringResource(if (it == FileTrouble.UNREADABLE) R.string.file_unreadable else R.string.file_not_saved)) },
            confirmButton = { BoldButton(onClick = kept::told) { Text(stringResource(R.string.ok)) } }
        )
    }
    // After the NavHost, so it takes the back gesture before the NavHost's own.
    PlainBack(navController)
    if (!BuildConfig.DEBUG && settings.welcomeSeen) {
        val listen: org.mushaf.app.feature.listen.Listen = koinInject()
        val recite: org.mushaf.app.feature.recite.Recite = koinInject()
        val wordAudio: org.mushaf.app.data.audio.WordAudio = koinInject()
        // The update kit's busy check (UpdatePrompt.kt.tpl): the app is not replaced while a
        // recitation (or its meaning read aloud) plays, a word sounds, the reader recites, or a
        // SafePlayer plays. Read from StateFlow.value, safe from any thread.
        UpdatePrompt(settings.updates, BuildConfig.VERSION_NAME, busy = {
            listen.state.value.busy || recite.state.value.listening ||
                wordAudio.sound.value?.playing == true || SafePlayer.anyPlaying()
        })
    }
}
