package org.mushaf.app

import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/**
 * A voice that goes with the test's clock: what a real player would say to its listeners, without sound nor threads.
 * On Media3's own base for custom players:
 * https://raw.githubusercontent.com/androidx/media/release/libraries/common/src/main/java/androidx/media3/common/SimpleBasePlayer.java
 */
class FakePlayer : SimpleBasePlayer(Looper.getMainLooper()) {

    private var item: MediaItem? = null
    private var now = Player.STATE_IDLE
    private var wanted = false
    private var why = Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST
    private var quiet = Player.PLAYBACK_SUPPRESSION_REASON_NONE
    private var error: PlaybackException? = null
    private var speed = PlaybackParameters.DEFAULT
    private var loud = 1f
    private var from = 0L
    private var since = 0L

    /** Every recording given to the player, and every place it was sent to. */
    val items = mutableListOf<MediaItem>()
    val seeks = mutableListOf<Long>()

    private fun at(): Long {
        val plays = wanted && now == Player.STATE_READY && quiet == Player.PLAYBACK_SUPPRESSION_REASON_NONE
        return if (plays) from + ((SystemClock.uptimeMillis() - since) * speed.speed).toLong() else from
    }

    private fun change(what: () -> Unit): ListenableFuture<*> {
        from = at()
        since = SystemClock.uptimeMillis()
        what()
        return Futures.immediateVoidFuture()
    }

    /** Something the player did by itself, told to its listeners. */
    private fun happens(what: () -> Unit) {
        change(what)
        invalidateState()
    }

    /** The end of the recording. */
    fun end() = happens { now = Player.STATE_ENDED }

    /** The connection lost. */
    fun fail() = happens {
        now = Player.STATE_IDLE
        error = PlaybackException("offline", null, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)
    }

    /** The headphones pulled. */
    fun unplugged() = happens { wanted = false; why = Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY }

    /** A call: the voice is kept quiet as long as it lasts. */
    fun call(on: Boolean) = happens {
        quiet = if (on) Player.PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS else Player.PLAYBACK_SUPPRESSION_REASON_NONE
    }

    override fun getState(): State = State.Builder()
        .setAvailableCommands(Player.Commands.Builder().addAllCommands().build())
        .setPlaylist(item?.let { listOf(MediaItemData.Builder("voice").setMediaItem(it).setIsSeekable(true).setDurationUs(3_600_000_000).build()) }.orEmpty())
        .setPlaybackState(now)
        .setPlayWhenReady(wanted, why)
        .setPlaybackSuppressionReason(quiet)
        .setPlayerError(error)
        .setPlaybackParameters(speed)
        .setVolume(loud)
        .setContentPositionMs { at() }
        .build()

    override fun handleSetPlayWhenReady(playWhenReady: Boolean) = change {
        wanted = playWhenReady
        why = Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST
    }

    override fun handlePrepare() = change {
        now = if (item == null) Player.STATE_ENDED else Player.STATE_READY
        error = null
    }

    override fun handleStop() = change { now = Player.STATE_IDLE }

    override fun handleRelease() = change { now = Player.STATE_IDLE }

    override fun handleSetPlaybackParameters(playbackParameters: PlaybackParameters) = change { speed = playbackParameters }

    override fun handleSetVolume(volume: Float, volumeOperationType: Int) = change { loud = volume }

    override fun handleSetMediaItems(mediaItems: MutableList<MediaItem>, startIndex: Int, startPositionMs: Long) = change {
        item = mediaItems.single()
        items += mediaItems
        from = if (startPositionMs == C.TIME_UNSET) 0 else startPositionMs
    }

    override fun handleRemoveMediaItems(fromIndex: Int, toIndex: Int) = change {
        item = null
        now = if (now == Player.STATE_IDLE) now else Player.STATE_ENDED
    }

    override fun handleSeek(mediaItemIndex: Int, positionMs: Long, seekCommand: Int) = change {
        from = if (positionMs == C.TIME_UNSET) 0 else positionMs
        seeks += from
        if (now == Player.STATE_ENDED && item != null) now = Player.STATE_READY
    }
}
