package org.mushaf.app.feature.listen

import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import org.koin.compose.koinInject
import org.mushaf.app.R
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import org.mushaf.app.feature.common.TextControl
import org.mushaf.app.feature.common.IconControl
import org.mushaf.app.feature.common.EvenRows
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import kotlinx.coroutines.delay
import org.mushaf.app.data.audio.Recitations
import org.mushaf.app.data.quran.Quran
import org.mushaf.app.data.settings.SettingsStore
import org.mushaf.app.ui.component.ChoiceDialog
import org.mushaf.app.ui.component.FloatingAction
import org.mushaf.app.ui.component.FloatingPane
import org.mushaf.app.ui.component.LoadingMark
import org.mushaf.app.ui.component.rememberHaptics
import org.mushaf.app.ui.icon.AppIcons

private val REPEATS = listOf(1, 2, 3, 5, 10, 0)
private val SPEEDS = listOf(0.75f, 1f, 1.25f, 1.5f)

@Composable
fun repeatLabel(n: Int) = when (n) { 0 -> stringResource(R.string.again_and_again); 1 -> stringResource(R.string.once); else -> pluralStringResource(R.plurals.n_times, n, n) }

/**
 * The recitation's controls on one pane of glass at the foot of the page:
 * who recites and where, play, the ayah before and after, how many times
 * each ayah is heard, the speed. Its parts wrap on a narrow screen.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ListenPane(modifier: Modifier = Modifier) {
    val listen: Listen = koinInject()
    val quran: Quran = koinInject()
    val store: SettingsStore = koinInject()
    val settings by store.settings.collectAsState()
    val state by listen.state.collectAsState()
    val haptics = rememberHaptics()
    var choosing by remember { mutableStateOf(false) }
    val surah by produceState<String?>(null, state.key?.surah) { value = state.key?.let { quran.surah(it.surah).title } }

    // Sleep: in 15, 30 or 60 minutes, at the end of the surah, or not.
    val sleep by listen.sleep.collectAsState()
    val left by produceState(0, sleep) {
        while (true) {
            value = (sleep as? Sleep.At)?.let { ((it.at - System.currentTimeMillis() + 59_999) / 60_000).toInt() } ?: 0
            delay(15_000)
        }
    }

    FloatingPane(shape = RoundedCornerShape(28.dp), modifier = modifier.widthIn(max = 560.dp).fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // The reciter: a tap chooses another.
                Column(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable(role = Role.Button) { haptics.tick(); choosing = true }
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalArrangement = Arrangement.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(AppIcons.Headphones, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                        // The name, then the style on its own line, both whole.
                        Column {
                            Recitations.reciter(store.reciter(settings.riwayah)).label("\n").lines().forEachIndexed { i, line ->
                                Text(line, style = if (i == 0) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                    val quiet = Modifier.alpha(0f).clearAndSetSemantics {}
                    // What comes after each ayah keeps its room between two, so the pane stays still.
                    Box {
                        if (settings.speakMeaning) Text(stringResource(R.string.meaning_now), style = MaterialTheme.typography.bodyMedium, modifier = quiet)
                        if (settings.yourTurn) Text(stringResource(R.string.your_turn_now), style = MaterialTheme.typography.bodyMedium, modifier = quiet)
                        val status = when {
                            state.meaning -> stringResource(R.string.meaning_now)
                            state.yourTurn -> stringResource(R.string.your_turn_now)
                            state.failed && state.notKept -> stringResource(R.string.playback_not_kept)
                            state.failed -> stringResource(R.string.playback_failed)
                            state.key != null -> listOfNotNull(
                                "${surah ?: ""} ${state.key}",
                                repeatLabel(settings.repeat).lowercase().takeIf { settings.repeat != 1 },
                                when (sleep) {
                                    null -> null
                                    Sleep.SurahEnd -> stringResource(R.string.stops_surah_end)
                                    is Sleep.At -> stringResource(R.string.stops_in_min, left)
                                }
                            ).joinToString(", ") // as AOSP Dialer's CallLogEntryText.java joinSecondaryTextComponents (https://android.googlesource.com/platform/packages/apps/Dialer/+/refs/heads/main/java/com/android/dialer/calllogutils/CallLogEntryText.java)
                            else -> stringResource(R.string.starting)
                        }
                        Text(status, style = MaterialTheme.typography.bodyMedium, color = if (state.failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                FloatingAction(AppIcons.Close, stringResource(R.string.stop), { haptics.tick(); listen.stop() })
            }
            Spacer(Modifier.size(10.dp))
            // The controls share the whole width.
            EvenRows(minSlot = 46.dp) {
                IconControl(AppIcons.SkipPrevious, stringResource(R.string.ayah_before), { listen.skip(-1) })
                IconControl(
                    if (state.playing) AppIcons.Pause else AppIcons.Play,
                    if (state.playing) stringResource(R.string.pause) else stringResource(R.string.play),
                    { haptics.toggle(!state.playing); listen.toggle() },
                    accent = true
                ) { if (state.loading) LoadingMark(size = 20.dp) }
                IconControl(AppIcons.SkipNext, stringResource(R.string.next_ayah), { listen.skip(1) })
                TextControl(if (settings.repeat == 1) stringResource(R.string.once) else if (settings.repeat == 0) "∞" else "${settings.repeat}×", {
                    haptics.tick()
                    listen.setRepeat(REPEATS[(REPEATS.indexOf(settings.repeat) + 1) % REPEATS.size])
                }, others = listOf(stringResource(R.string.once)))
                // The meaning read aloud after each ayah, by the phone's own voice.
                TextControl(stringResource(R.string.meaning), {
                    haptics.toggle(!settings.speakMeaning)
                    listen.setSpeakMeaning(!settings.speakMeaning)
                }, accent = settings.speakMeaning)
                // The reader's turn after each ayah, to say it after the reciter.
                TextControl(stringResource(R.string.your_turn), {
                    haptics.toggle(!settings.yourTurn)
                    listen.setYourTurn(!settings.yourTurn)
                }, accent = settings.yourTurn)
                TextControl("${settings.speed}×".replace(".0×", "×"), {
                    haptics.tick()
                    listen.setSpeed(SPEEDS[(SPEEDS.indexOf(settings.speed).coerceAtLeast(0) + 1) % SPEEDS.size])
                })
                TextControl(
                    when (sleep) {
                        null -> stringResource(R.string.sleep)
                        Sleep.SurahEnd -> stringResource(R.string.surah)
                        is Sleep.At -> stringResource(R.string.n_min, left)
                    },
                    {
                        haptics.tick()
                        listen.setSleep(
                            when (val s = sleep) {
                                null -> Sleep.At(System.currentTimeMillis() + 15 * 60_000L, 15)
                                is Sleep.At -> when (s.minutes) {
                                    15 -> Sleep.At(System.currentTimeMillis() + 30 * 60_000L, 30)
                                    30 -> Sleep.At(System.currentTimeMillis() + 60 * 60_000L, 60)
                                    else -> Sleep.SurahEnd
                                }
                                Sleep.SurahEnd -> null
                            }
                        )
                    },
                    accent = sleep != null,
                    others = listOf(stringResource(R.string.sleep), stringResource(R.string.surah), stringResource(R.string.n_min, 60))
                )
            }
        }
    }
    if (choosing) {
        ChoiceDialog(
            title = stringResource(R.string.reciter),
            options = Recitations.of(settings.riwayah).map { it.id to it.label() },
            selected = store.reciter(settings.riwayah),
            onPick = { listen.setReciter(it) },
            onDismiss = { choosing = false },
            cancel = stringResource(R.string.cancel)
        )
    }
}

/**
 * The recitation folded while it plays: a small pill of glass at the foot of
 * the screen, the ayah being heard in it, its playing bars moving; a tap
 * unfolds the controls.
 */
@Composable
fun ListenStrip(onOpen: () -> Unit) {
    val listen: Listen = koinInject()
    val quran: Quran = koinInject()
    val state by listen.state.collectAsState()
    val surah by produceState<String?>(null, state.key?.surah) { value = state.key?.let { quran.surah(it.surah).title } }
    val beat = androidx.compose.animation.core.rememberInfiniteTransition(label = "playing")
    val bars = (0 until 3).map { i ->
        beat.animateFloat(
            initialValue = 0.35f, targetValue = 1f,
            animationSpec = 
androidx.compose.animation.core.infiniteRepeatable(androidx.compose.animation.core.tween(420 + i * 130), androidx.compose.animation.core.RepeatMode.Reverse),
            label = "bar$i"
        )
    }
    FloatingPane(shape = RoundedCornerShape(50), onClick = onOpen) {
        Row(Modifier.heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            val primary = MaterialTheme.colorScheme.primary
            androidx.compose.foundation.Canvas(Modifier.size(16.dp)) {
                val w = size.width / 5f
                bars.forEachIndexed { i, b ->
                    val h = size.height * (if (state.playing) b.value else 0.35f)
                    drawRoundRect(primary, topLeft = androidx.compose.ui.geometry.Offset(i * 2 * w, size.height - h), size = androidx.compose.ui.geometry.Size(w, h), cornerRadius = androidx.compose.ui.geometry.CornerRadius(w / 2))
                }
            }
            Spacer(Modifier.size(10.dp))
            Text(
                state.key?.let { "${surah ?: ""} $it" }.orEmpty(),
                style = MaterialTheme.typography.labelLarge,
                modifier = Modifier.weight(1f, fill = false)
            )
            Spacer(Modifier.size(6.dp))
            Icon(AppIcons.ExpandLess, contentDescription = stringResource(R.string.show), tint = primary, modifier = Modifier.size(18.dp))
        }
    }
}
