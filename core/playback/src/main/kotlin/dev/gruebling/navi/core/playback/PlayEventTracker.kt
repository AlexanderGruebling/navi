package dev.gruebling.navi.core.playback

import android.content.Context
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import dagger.hilt.android.qualifiers.ApplicationContext
import dev.gruebling.navi.core.data.di.ApplicationScope
import dev.gruebling.navi.core.data.repository.PlayEventRepository
import dev.gruebling.navi.core.model.PlaySource
import dev.gruebling.navi.core.network.model.PlayEventDto
import dev.gruebling.navi.core.network.model.PlaySourceDto
import java.util.UUID
import javax.inject.Inject
import kotlin.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Records one event per song that actually played: how long it was heard, how it ended (finished, next, previous, a
 * jump in the queue, a new queue, stopped), seeks and restarts, shuffle / repeat and where it was played from
 * ([PlaySource] on the item). Scrobbles only say "this counted as a play"; these also show the songs skipped after a
 * few seconds. Sent to the stats site by [PlayEventRepository].
 *
 * A song that becomes current but never plays (skipped while paused or buffering, jumped over offline) is no event.
 */
class PlayEventTracker internal constructor(
    private val record: suspend (PlayEventDto) -> Unit,
    private val flush: suspend () -> Unit,
    private val clock: Clock,
    /** Not the service scope: the last event is written while the service shuts down. */
    private val appScope: CoroutineScope,
    private val appVersion: String?,
    /** Monotonic time for "how long was it heard". */
    private val elapsedRealtime: () -> Long = SystemClock::elapsedRealtime,
) : Player.Listener {
    @Inject constructor(
        repository: PlayEventRepository,
        clock: Clock,
        @ApplicationContext context: Context,
        @ApplicationScope appScope: CoroutineScope,
    ) : this({ repository.record(it) }, { repository.flush() }, clock, appScope, versionName(context))

    private lateinit var player: Player
    private lateinit var scope: CoroutineScope
    private var ticker: Job? = null
    private var session: Session? = null

    // The neighbours of the current item, as they were before a transition: tells next / previous / jump apart.
    private var nextIndex = C.INDEX_UNSET
    private var previousIndex = C.INDEX_UNSET

    private class Session(
        val songId: String,
        val durationMs: Long,
        val source: PlaySource?,
        startPosMs: Long,
    ) {
        val id: String = UUID.randomUUID().toString()
        var startedAt = 0L
        var startPosMs = startPosMs
        var played = false
        var listenedMs = 0L
        var resumedAt: Long? = null
        var lastPosMs = startPosMs
        var seeks = 0
        var restarts = 0
    }

    fun attach(player: Player, scope: CoroutineScope) {
        this.player = player
        this.scope = scope
        player.addListener(this)
        scope.launch { flush() } // events left over from an earlier session
        player.currentMediaItem?.let { open(it) }
        refreshNeighbours()
        if (player.isPlaying) onIsPlayingChanged(true)
    }

    /** The service is going away: the current song ends here. */
    fun finish() {
        ticker?.cancel()
        close(END_STOPPED)
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        val current = session
        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED && mediaItem?.mediaId == current?.songId) {
            // The same song swapped in place: a seek in a transcoded stream (TranscodeSeekingPlayer), or a new queue
            // starting with the song that is playing. Either way still the same listen.
            current?.let { it.seeks++ }
            refreshNeighbours()
            return
        }
        val end = when (reason) {
            Player.MEDIA_ITEM_TRANSITION_REASON_AUTO, Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT -> END_COMPLETED
            Player.MEDIA_ITEM_TRANSITION_REASON_SEEK -> when (player.currentMediaItemIndex) {
                nextIndex -> END_NEXT
                previousIndex -> END_PREVIOUS
                else -> END_JUMP
            }
            else -> END_NEW_QUEUE
        }
        close(end)
        mediaItem?.let { open(it) }
        refreshNeighbours()
        if (player.isPlaying) onIsPlayingChanged(true)
    }

    override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) {
        val s = session ?: return
        if (oldPosition.mediaItem?.mediaId == s.songId) s.lastPosMs = oldPosition.positionMs
        val sameItem = oldPosition.mediaItemIndex == newPosition.mediaItemIndex
        if (reason == Player.DISCONTINUITY_REASON_SEEK && sameItem && newPosition.mediaItem?.mediaId == s.songId) {
            // "previous" late in a song restarts it; a seek to the very start counts the same.
            if (newPosition.positionMs < RESTART_MS && oldPosition.positionMs >= RESTART_MS) s.restarts++ else s.seeks++
            s.lastPosMs = newPosition.positionMs
        }
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        val s = session ?: return
        if (isPlaying) {
            if (!s.played) {
                s.played = true
                s.startedAt = clock.now().toEpochMilliseconds()
                s.startPosMs = player.currentPosition.coerceAtLeast(0)
            }
            if (s.resumedAt == null) s.resumedAt = elapsedRealtime()
            ticker?.cancel()
            ticker = scope.launch {
                while (isActive) {
                    delay(TICK_MS)
                    notePosition()
                }
            }
        } else {
            ticker?.cancel()
            notePosition()
            pauseClock(s)
        }
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        when (playbackState) {
            // The end of the queue: the last song finished. A new play starts a new listen of it.
            Player.STATE_ENDED -> {
                close(END_COMPLETED)
                player.currentMediaItem?.let { open(it) }
            }
            // stop() or a playback error.
            Player.STATE_IDLE -> if (session?.played == true) {
                val end = if (player.playerError != null) END_ERROR else END_STOPPED
                close(end)
                player.currentMediaItem?.let { open(it) }
            }
        }
    }

    override fun onTimelineChanged(timeline: Timeline, reason: Int) = refreshNeighbours()
    override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = refreshNeighbours()
    override fun onRepeatModeChanged(repeatMode: Int) = refreshNeighbours()

    private fun refreshNeighbours() {
        if (!::player.isInitialized) return
        nextIndex = player.nextMediaItemIndex
        previousIndex = player.previousMediaItemIndex
    }

    private fun notePosition() {
        val s = session ?: return
        if (player.currentMediaItem?.mediaId == s.songId) s.lastPosMs = player.currentPosition.coerceAtLeast(0)
    }

    private fun pauseClock(s: Session) {
        s.resumedAt?.let { s.listenedMs += elapsedRealtime() - it }
        s.resumedAt = null
    }

    private fun open(item: MediaItem) {
        session = Session(
            songId = item.mediaId,
            durationMs = item.mediaMetadata.durationMs ?: 0L,
            source = MediaItems.source(item),
            startPosMs = player.currentPosition.coerceAtLeast(0),
        )
    }

    private fun close(end: String) {
        val s = session ?: return
        session = null
        pauseClock(s)
        if (!s.played) return
        val duration = s.durationMs.takeIf { it > 0 } ?: 0L
        val endPos = if (end == END_COMPLETED && duration > 0) duration else s.lastPosMs
        val event = PlayEventDto(
            id = s.id,
            songId = s.songId,
            startedAt = s.startedAt,
            endedAt = clock.now().toEpochMilliseconds().coerceAtLeast(s.startedAt),
            listenedMs = s.listenedMs,
            durationMs = duration,
            startPosMs = s.startPosMs,
            endPosMs = endPos,
            end = end,
            source = s.source?.let { PlaySourceDto(it.kind.wire, it.id) },
            shuffle = player.shuffleModeEnabled,
            repeat = when (player.repeatMode) {
                Player.REPEAT_MODE_ONE -> "one"
                Player.REPEAT_MODE_ALL -> "all"
                else -> "off"
            },
            seeks = s.seeks,
            restarts = s.restarts,
            // Same rule as the Scrobbler.
            scrobbled = duration >= 30_000 && s.listenedMs >= minOf(duration / 2, 240_000),
            app = appVersion,
        )
        appScope.launch { record(event) }
    }

    private companion object {
        fun versionName(context: Context): String? = try {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        } catch (_: Exception) {
            null
        }

        const val TICK_MS = 5_000L
        /** A seek that lands this close to the start counts as starting the song over. */
        const val RESTART_MS = 3_000L
        const val END_COMPLETED = "completed"
        const val END_NEXT = "next"
        const val END_PREVIOUS = "previous"
        const val END_JUMP = "jump"
        const val END_NEW_QUEUE = "new_queue"
        const val END_STOPPED = "stopped"
        const val END_ERROR = "error"
    }
}
