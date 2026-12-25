package org.mushaf.app.feature.listen

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.Util
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.mushaf.app.Shown
import kotlinx.coroutines.suspendCancellableCoroutine
import org.mushaf.app.core.audio.AyahTime
import org.mushaf.app.core.audio.Heard
import org.mushaf.app.core.audio.PlaybackService
import org.mushaf.app.core.audio.SurahAudio
import org.mushaf.app.core.audio.Timing
import org.mushaf.app.core.quran.AyahKey
import org.mushaf.app.data.audio.Recitations
import org.mushaf.app.core.net.Net
import org.mushaf.app.data.quran.Quran
import org.mushaf.app.data.settings.SettingsStore

/** What the recitation is doing, for the screens. */
/** When the recitation stops by itself: at a time (millis), or at the end of the surah. */
sealed interface Sleep {
    data class At(val at: Long, val minutes: Int) : Sleep
    data object SurahEnd : Sleep
}

data class ListenState(
    val active: Boolean = false,
    val playing: Boolean = false,
    val loading: Boolean = false,
    val failed: Boolean = false,
    /** The failure came from the network, for a surah not kept on the phone. */
    val notKept: Boolean = false,
    val heard: Heard? = null,
    /** How many more times the ayah being heard comes again. */
    val repeatsLeft: Int = 0,
    /** Silent after an ayah, for the reader to say it. */
    val yourTurn: Boolean = false,
    /** The meaning of the ayah just heard, being read aloud. */
    val meaning: Boolean = false
) {
    val key: AyahKey? get() = heard?.ayah?.key
    /** The recitation is going on, its silences included: the reader's turn, the meaning, a surah on its way. */
    val busy: Boolean get() = playing || loading || yourTurn || meaning
}

/**
 * The recitation, as the app drives it: which ayah and word are heard,
 * each ayah repeated as many times as asked, a range repeated as a whole,
 * and on to the next surah at the end of one. The player itself lives in
 * PlaybackService, so it goes on in the background.
 */
class Listen(
    private val context: Context,
    private val recitations: Recitations,
    private val quran: Quran,
    private val settings: SettingsStore,
    private val translations: org.mushaf.app.data.quran.Translations,
    private val speaker: org.mushaf.app.core.speech.Speaker,
    private val scope: CoroutineScope,
    /**
     * Another player than PlaybackService's controller, for the tests.
     * https://raw.githubusercontent.com/androidx/media/release/demos/session/src/main/java/androidx/media3/demo/session/PlayerActivity.kt#initializeController
     */
    private val controllerFuture: (suspend () -> Player)? = null
) {
    private val _state = MutableStateFlow(ListenState())
    val state: StateFlow<ListenState> = _state.asStateFlow()

    private var controller: Player? = null
    /** The player being reached, by one start or several: it is made once. */
    private var connecting: Deferred<Player>? = null
    private var audio: SurahAudio? = null
    private var ticker: Job? = null
    /** The start under way, waiting for its surah or the player: one at a time, the next one or Stop cancels it. */
    private var starting: Job? = null
    /** The ayah asked and not yet in the player: on its way, or not found, then Play asks for it again. */
    private var asked: AyahKey? = null
    /** Whether a start is under way: the service waits for it instead of ending. */
    val asking: Boolean get() = starting?.isActive == true
    /** The ayah whose turn was given: a turn cut short by Play is not given again. */
    private var given: AyahKey? = null
    /**
     * True while the recitation is quiet for the reader's turn: the pause is ours, the loop goes on. False again, the
     * turn is over, whatever ended it: nothing of it is said aloud nor shown any more.
     */
    private var turnPause = false
        set(value) {
            field = value
            if (!value) speaker.stop()
            if (!value) _state.update { it.copy(yourTurn = false, meaning = false) }
        }
    /** The ayah whose repeats are being counted. */
    private var counting: AyahKey? = null
    /** A range heard again and again, until stopped. */
    private var range: ClosedRange<AyahKey>? = null
    /** Pauses once past this ayah: one ayah heard, for a game. */
    private var stopAfter: AyahKey? = null
    /** Where the recording in the player is cut: the end of [stopAfter], null when it runs whole. */
    private var cut: Long? = null

    /** For a game: another reciter than the reader's own, without changing it. */
    private var reciterFor: Int? = null

    /** Plays [key] once, then pauses; [reciter] for this time only. */
    fun playOnce(key: AyahKey, reciter: Int? = null) = playUntil(key, key, reciter)

    /** Plays from [from] to [to] once, then pauses; [reciter] for this time only. */
    fun playUntil(from: AyahKey, to: AyahKey, reciter: Int? = null) = play(from, stop = to, reciter = reciter)

    private suspend fun controller(): Player {
        controller?.let { return it }
        connecting?.takeIf { !it.isCompleted }?.let { return it.await() }
        return scope.async {
            val c = controllerFuture?.invoke() ?: suspendCancellableCoroutine { cont ->
                val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
                val future = MediaController.Builder(context, token).buildAsync()
                future.addListener({ cont.resumeWith(runCatching { future.get() }) }, ContextCompat.getMainExecutor(context))
            }
            c.addListener(object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    // The voice is back (from the notification too): a turn is over.
                    if (isPlaying && turnPause) turnPause = false
                    _state.update { it.copy(playing = isPlaying) }
                    if (isPlaying) tick() else if (!turnPause) ticker?.cancel()
                }

                /**
                 * Something else keeps the voice quiet during a turn (the headphones pulled, a call, another app): the
                 * player, already paused, only gives another reason, and the turn ends there without the voice back.
                 * https://raw.githubusercontent.com/androidx/media/release/libraries/exoplayer/src/main/java/androidx/media3/exoplayer/ExoPlayerImpl.java#L3070-L3090
                 */
                override fun onPlayWhenReadyChanged(playWhenReady: Boolean, playWhenReadyChangeReason: Int) {
                    val ours = playWhenReadyChangeReason == Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST
                    if (!playWhenReady && !ours && turnPause) { turnPause = false; ticker?.cancel() }
                }

                override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) {
                    val lost = playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS
                    if (lost && turnPause) { turnPause = false; ticker?.cancel() }
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    _state.update { it.copy(loading = playbackState == Player.STATE_BUFFERING || asking) }
                    if (playbackState == Player.STATE_ENDED) scope.launch { surahEnded() }
                }

                override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                    // The 2000s are the network's and the files' errors; a kept file is read from the phone.
                    val network = error.errorCode in 2000..2999 && c.currentMediaItem?.localConfiguration?.uri?.scheme != "file"
                    if (turnPause) { turnPause = false; ticker?.cancel() }
                    _state.update { it.copy(failed = true, notKept = network, loading = false) }
                }
            })
            controller = c
            c
        }.also { connecting = it }.await()
    }

    /**
     * Plays from [key], [until] an ayah again and again ([passage] when it began before [key]), or once to [stop] in
     * [reciter]'s voice; what is not asked this time is not kept from the time before. The start before, still waiting
     * for its surah, is dropped.
     */
    fun play(key: AyahKey, until: AyahKey? = null, stop: AyahKey? = null, reciter: Int? = null, passage: ClosedRange<AyahKey>? = until?.let { key..it }) {
        starting?.cancel()
        ticker?.cancel()
        turnPause = false
        range = passage
        stopAfter = stop
        reciterFor = reciter
        asked = key
        // Named before it runs (lazy): on the main thread it runs at once, and may lead to the next start.
        val start = scope.launch(start = CoroutineStart.LAZY) {
            _state.update { it.copy(active = true, loading = true, failed = false, notKept = false) }
            // Another surah or voice on its way: the one heard is quiet meanwhile.
            val same = audio?.let { it.surah == key.surah && it.reciter == (reciterFor ?: settings.reciter()) } == true
            if (!same && controller?.isPlaying == true) controller?.pause()
            val there = runCatching { load(key.surah, key.ayah) }.getOrElse { e ->
                if (e is CancellationException) throw e
                val offline = e is java.io.IOException && recitations.local(reciterFor ?: settings.reciter(), key.surah) == null
                _state.update { it.copy(loading = false, failed = true, notKept = offline) }
                return@launch
            }
            val c = controller()
            val a = audio ?: return@launch
            val start = a.ayat.firstOrNull { it.ayah == key.ayah } ?: a.ayat.first()
            startRepeats(start)
            // After an error the player has let the surah go: it is prepared again, else Play does nothing.
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            if (there) c.seekTo(start.from)
            c.setPlaybackSpeed(settings.current.speed)
            asked = null
            c.play()
            _state.update { it.copy(loading = c.playbackState == Player.STATE_BUFFERING) }
            if (c.isPlaying) tick()
        }
        starting = start
        start.start()
    }

    /**
     * The surah's recording in the player, ready at [from]. True when it was
     * there already: then it is moved with a seek. A new recording gets its
     * place with it, as the player drops a seek asked before it can seek.
     */
    private suspend fun load(surah: Int, from: Int): Boolean {
        val reciter = reciterFor ?: settings.reciter()
        val a = audio?.takeIf { it.surah == surah && it.reciter == reciter } ?: recitations.surah(reciter, surah)
        // One ayah or a passage heard once: the recording is cut at its end, so the
        // voice stops there to the sample, before the next ayah begins. A pause
        // sent when the end is seen arrives tens of milliseconds late, and the
        // next ayah's first sound got through.
        val end = stopAfter?.takeIf { it.surah == surah }?.let { stop -> a.ayat.firstOrNull { it.key == stop }?.to }
        if (audio === a && cut == end) return true
        // The recording's place comes from the API: played only from a known server, encrypted.
        val uri = Uri.parse(a.url)
        if (recitations.local(reciter, surah) == null && (uri.scheme != "https" || !Net.allowed(uri.host.orEmpty().lowercase()))) {
            error("recording not on a known server")
        }
        val s = quran.surah(surah)
        val item = MediaItem.Builder()
            .setUri(recitations.local(reciter, surah)?.let { Uri.fromFile(it) } ?: Uri.parse(a.url))
            .apply { if (end != null) setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setEndPositionMs(end).build()) }
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle("${s.n}. ${s.title}")
                    .setArtist(Recitations.reciter(reciter).name)
                    .build()
            )
            .build()
        val c = controller()
        val start = a.ayat.firstOrNull { it.ayah == from } ?: a.ayat.first()
        c.setMediaItem(item, start.from)
        c.prepare()
        audio = a
        cut = end
        return false
    }

    /** Where the recitation stands, kept to go on from there another time. */
    private fun keepPlace() {
        val key = _state.value.key ?: return
        settings.update { it.copy(lastHeard = key.toString()) }
    }

    fun toggle() {
        // Asked and not found (no connection): asked again as it was. Still on its way, it plays by itself.
        asked?.let { if (!asking) play(it, stop = stopAfter, reciter = reciterFor, passage = range); return }
        val c = controller ?: return
        // A tap during the reader's turn ends it: the recitation goes on at once.
        if (turnPause) { turnPause = false; c.play(); return }
        if (c.isPlaying) { c.pause(); keepPlace() } else if (c.playbackState == Player.STATE_ENDED && cut != null) {
            // Play again after an ayah heard once: on from that ayah, the recording whole.
            _state.value.key?.let { play(it) }
        } else {
            _state.update { it.copy(failed = false, notKept = false) }
            c.setPlaybackSpeed(settings.current.speed)
            // Media3's own Play: it prepares again a player an error stopped.
            Util.handlePlayButtonAction(c)
        }
    }

    fun stop() {
        starting?.cancel()
        turnPause = false
        speaker.release()
        keepPlace()
        setSleep(null)
        ticker?.cancel()
        controller?.stop()
        controller?.clearMediaItems()
        audio = null
        cut = null
        // All that was asked for this listening alone: the passage, the one ayah and the voice of a game.
        range = null
        stopAfter = null
        reciterFor = null
        asked = null
        given = null
        _state.value = ListenState()
    }

    /** The next ayah ([step] 1) or the one before ([step] -1). */
    fun skip(step: Int) {
        val now = _state.value.key ?: return
        scope.launch {
            val ayat = quran.ayat()
            if (_state.value.key != now) return@launch
            val i = ayat.indexOfFirst { it.key == now } + step
            val key = ayat.getOrNull(i)?.key ?: return@launch
            // Within what is heard once (a game's surah), it still ends where it was to, in the same voice.
            val stop = stopAfter?.takeIf { key <= it }
            play(key, stop = stop, reciter = reciterFor.takeIf { stop != null })
        }
    }

    fun setSpeed(speed: Float) {
        settings.update { it.copy(speed = speed) }
        controller?.setPlaybackSpeed(speed)
    }

    /** Turns the meaning read aloud after each ayah on or off. */
    fun setSpeakMeaning(on: Boolean) {
        settings.update { it.copy(speakMeaning = on) }
        if (!on) speaker.stop()
    }

    /**
     * The meaning of [key] to read aloud: the translation chosen in the
     * phone's language when there is one, else the first chosen; Hafs's
     * numbering, so a Warsh ayah takes the Hafs ayat it holds.
     */
    private suspend fun meaningOf(key: AyahKey): Pair<String, String?>? {
        val chosen = settings.current.translations
        val here = java.util.Locale.getDefault().language
        val language = { id: String -> translations.info(id)?.language?.let { org.mushaf.app.core.common.Languages.code(it) } }
        val id = chosen.firstOrNull { language(it) == here } ?: chosen.firstOrNull() ?: return null
        val parts = mutableListOf<String>()
        for (k in quran.hafsKeys(key)) parts += translations.text(id, k)
        val text = parts.joinToString(" ").trim()
        return if (text.isEmpty()) null else text to language(id)
    }

    /** Turns the reader's turn after each ayah on or off. */
    fun setYourTurn(on: Boolean) {
        settings.update { it.copy(yourTurn = on) }
    }

    fun setRepeat(times: Int) {
        settings.update { it.copy(repeat = times) }
        _state.value.heard?.ayah?.let { startRepeats(it) }
    }

    /** A new reciter takes over at the ayah being heard. */
    fun setReciter(id: Int) {
        settings.update { if (id > Recitations.WARSH_BASE) it.copy(warshReciter = id) else it.copy(reciter = id) }
        val key = asked ?: _state.value.key ?: return
        // A passage repeated keeps its first ayah, wherever the voice is in it.
        play(key, stop = stopAfter, passage = range)
    }

    private fun startRepeats(ayah: AyahTime) {
        counting = ayah.key
        val times = if (stopAfter != null) 1 else settings.current.repeat
        _state.update { it.copy(repeatsLeft = if (times <= 0) Int.MAX_VALUE else times - 1) }
    }

    /** Follows the voice: the ayah and word heard, the repeats. */
    private fun tick() {
        ticker?.cancel()
        // Named before it runs, as the start: it may lead to the next one.
        val ticker = scope.launch(start = CoroutineStart.LAZY) {
            while (isActive) {
                val c = controller ?: break
                val a = audio ?: break
                val ms = c.currentPosition
                // An ayah ends where the next one begins. Just before that end the
                // next one counts as heard: a pause, a repeat or the reader's turn
                // then comes in the silence after the last word, before a sound
                // of the next ayah gets through.
                val now = Timing.at(a, ms)
                val heard = now?.takeIf { ms < it.ayah.to - END_LEAD || it.ayah == a.ayat.last() }
                    ?: now?.let { Timing.at(a, it.ayah.to) }
                if (heard != null) {
                    val stop = stopAfter
                    if (stop != null && heard.ayah.key > stop) {
                        // A cut recording ends by itself, right at the ayah's end.
                        if (cut == null) c.pause()
                        stopAfter = null
                        reciterFor = null
                        break
                    }
                    if (heard.ayah.key != counting) {
                        val prev = a.ayat.firstOrNull { it.key == counting }
                        // After an ayah: its meaning read aloud, then the reader's turn, as asked; then on.
                        val s = settings.current
                        if ((s.speakMeaning || s.yourTurn) && prev != null && prev.key != given && heard.ayah.from >= prev.to) {
                            given = prev.key
                            turnPause = true
                            c.pause()
                            if (s.speakMeaning) {
                                _state.update { it.copy(meaning = true) }
                                meaningOf(prev.key)?.let { (text, language) -> speaker.say(text, language) }
                                _state.update { it.copy(meaning = false) }
                                if (!turnPause) break
                            }
                            if (s.yourTurn) {
                                _state.update { it.copy(yourTurn = true) }
                                delay(((prev.to - prev.from) / c.playbackParameters.speed).toLong())
                                _state.update { it.copy(yourTurn = false) }
                                if (!turnPause) break
                            }
                            turnPause = false
                            c.play()
                        }
                        // Past the end of the ayah being repeated: back to its start.
                        val left = _state.value.repeatsLeft
                        val r = range
                        when {
                            prev != null && left > 0 && heard.ayah.from >= prev.to -> {
                                _state.update { it.copy(repeatsLeft = if (left == Int.MAX_VALUE) left else left - 1) }
                                c.seekTo(prev.from)
                                delay(40)
                                continue
                            }
                            r != null && prev != null && prev.key == r.endInclusive && heard.ayah.key > r.endInclusive -> {
                                a.ayat.firstOrNull { it.key == r.start }?.let { c.seekTo(it.from); startRepeats(it) }
                                delay(40)
                                continue
                            }
                            else -> startRepeats(heard.ayah)
                        }
                    } else {
                        // Inside the ayah counted: its next end has its own turn.
                        given = null
                    }
                    _state.update { it.copy(heard = heard) }
                }
                // On screen the word heard is lit, so the voice is followed closely; out of sight
                // (screen off, another app) only the end of the ayah matters: one wake-up per ayah.
                // Either way the loop wakes in time for the end of the ayah, never after it.
                val untilEnd = heard?.let { ((it.ayah.to - END_LEAD - c.currentPosition) / c.playbackParameters.speed).toLong() }
                delay(
                    when {
                        untilEnd == null -> 50L
                        Shown.now -> untilEnd.coerceIn(5L, 50L)
                        else -> untilEnd.coerceIn(5L, 2_000L)
                    }
                )
            }
        }
        this.ticker = ticker
        ticker.start()
    }

    private val _sleep = MutableStateFlow<Sleep?>(null)

    /** When the recitation stops by itself, if it does. */
    val sleep: StateFlow<Sleep?> = _sleep.asStateFlow()
    private var sleepJob: Job? = null
    /** The volume before the timer lowers it, while it does. */
    private var faded: Float? = null

    fun setSleep(s: Sleep?) {
        sleepJob?.cancel()
        _sleep.value = s
        // Changed while the voice was being lowered: as loud as before again.
        faded?.let { controller?.volume = it }
        faded = null
        if (s is Sleep.At) sleepJob = scope.launch {
            delay((s.at - System.currentTimeMillis()).coerceAtLeast(0))
            fadeAndPause()
        }
    }

    /** The voice lowered over ten seconds, then paused, the volume as it was for the next time. */
    private suspend fun fadeAndPause() {
        val c = controller ?: return
        val volume = c.volume
        faded = volume
        for (i in 1..20) {
            c.volume = volume * (1f - i / 20f)
            delay(500)
        }
        // The time has come for all of it: the voice, a turn being waited for, a surah on its way.
        starting?.cancel()
        ticker?.cancel()
        turnPause = false
        c.pause()
        _state.update { it.copy(loading = false) }
        c.volume = volume
        faded = null
        _sleep.value = null
    }

    /** At the end of a surah: its last ayah repeated if asked, else on to the next surah. */
    private suspend fun surahEnded() {
        val a = audio ?: return
        // Another start was asked meanwhile: what ended is over.
        if (asked != null) return
        if (cut != null) {
            // The end of the ayah asked for, not of the surah.
            stopAfter = null
            _state.update { it.copy(playing = false) }
            return
        }
        val last = a.ayat.lastOrNull() ?: return
        val c = controller ?: return
        if (_state.value.repeatsLeft > 0) {
            _state.update { it.copy(repeatsLeft = it.repeatsLeft - 1) }
            c.seekTo(last.from)
            c.play()
            return
        }
        range?.let { r ->
            if (r.start.surah == a.surah) {
                a.ayat.firstOrNull { it.key == r.start }?.let { c.seekTo(it.from); startRepeats(it); c.play(); return }
            }
        }
        if (_sleep.value == Sleep.SurahEnd) {
            // Asked to stop at the end of the surah.
            _sleep.value = null
            _state.update { it.copy(playing = false) }
            return
        }
        if (a.surah < 114 && settings.current.continuePlaying) {
            play(AyahKey(a.surah + 1, 1), stop = stopAfter, reciter = reciterFor.takeIf { stopAfter != null })
        } else _state.update { it.copy(playing = false) }
    }
}

/**
 * How long before an ayah's end the next one counts as heard, in the
 * recording's milliseconds: a pause or a seek takes tens of milliseconds to
 * reach the player, and the last word ends 100 to 200 ms before the next
 * ayah in the timed recordings.
 */
private const val END_LEAD = 100L
