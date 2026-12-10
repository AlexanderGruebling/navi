package dev.gruebling.navi.core.playback

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.session.MediaSession
import dev.gruebling.navi.core.data.di.IoDispatcher
import dev.gruebling.navi.core.database.dao.PlaybackDao
import dev.gruebling.navi.core.database.entity.QueueItemEntity
import dev.gruebling.navi.core.database.entity.QueueStateEntity
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Saves the queue to Room (debounced, plus position every 15 s while playing) and restores it. */
class QueuePersistence @Inject constructor(
    private val dao: PlaybackDao,
    @IoDispatcher private val io: CoroutineDispatcher,
) : Player.Listener {
    private lateinit var player: Player
    private lateinit var scope: CoroutineScope
    private var pendingSave: Job? = null
    private var positionSaver: Job? = null
    private var queueDirty = true

    fun attach(player: Player, scope: CoroutineScope) {
        this.player = player
        this.scope = scope
        player.addListener(this)
    }

    // Called before onEvents for the same change. Source updates (a track's duration became known) also change the
    // timeline but leave the items as they are, and they come for nearly every song.
    override fun onTimelineChanged(timeline: Timeline, reason: Int) {
        if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) queueDirty = true
    }

    override fun onEvents(player: Player, events: Player.Events) {
        if (events.containsAny(
                Player.EVENT_TIMELINE_CHANGED,
                Player.EVENT_MEDIA_ITEM_TRANSITION,
                Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                Player.EVENT_REPEAT_MODE_CHANGED,
                Player.EVENT_IS_PLAYING_CHANGED,
                Player.EVENT_POSITION_DISCONTINUITY,
            )
        ) {
            scheduleSave()
        }
        if (events.contains(Player.EVENT_IS_PLAYING_CHANGED)) {
            positionSaver?.cancel()
            if (player.isPlaying) {
                positionSaver = scope.launch {
                    while (isActive) {
                        delay(15_000)
                        save()
                    }
                }
            }
        }
    }

    private fun scheduleSave() {
        pendingSave?.cancel()
        pendingSave = scope.launch {
            delay(1_000)
            save()
        }
    }

    /** Reads the player on the main thread, writes on IO. Only rewrites the item table when the queue changed. */
    suspend fun save() {
        val items = if (queueDirty) queueItems() else null
        queueDirty = false
        val state = queueState()
        try {
            write(items, state)
        } catch (e: Throwable) {
            // Cancelled (a newer save replaced this one) or failed: the items weren't written, so the next save must
            // write them, or the stored index would point into the old queue.
            if (items != null) queueDirty = true
            throw e
        }
    }

    /**
     * Service shutdown: reads the player now (it is released right after) and writes on [scope], which outlives the
     * service, so the main thread never waits for the database (a library sync can hold it for a while). Always
     * writes the items: a debounced save that the shutdown cancels may have left them unwritten. Usually this only
     * repeats what pausing already saved.
     */
    fun saveOnShutdown(scope: CoroutineScope) {
        val items = queueItems()
        val state = queueState()
        queueDirty = false
        scope.launch { write(items, state) }
    }

    private fun queueItems(): List<QueueItemEntity> =
        (0 until player.mediaItemCount).map { MediaItems.toQueue(it, player.getMediaItemAt(it)) }

    private fun queueState() = QueueStateEntity(
        currentIndex = player.currentMediaItemIndex.coerceAtLeast(0),
        positionMs = player.currentPosition.coerceAtLeast(0),
        shuffle = player.shuffleModeEnabled,
        repeatMode = player.repeatMode,
    )

    /** Writes in order across service instances: a restarted service reads only after the last one's shutdown save. */
    private suspend fun write(items: List<QueueItemEntity>?, state: QueueStateEntity) = withContext(io) {
        dbLock.withLock {
            if (items != null) dao.replaceQueue(items, state) else dao.upsertQueueState(state)
        }
    }

    suspend fun load(): MediaSession.MediaItemsWithStartPosition? = withContext(io) {
        val (items, state) = dbLock.withLock { dao.queue() to dao.queueState() }
        if (items.isEmpty()) return@withContext null
        val index = (state?.currentIndex ?: 0).coerceIn(0, items.lastIndex)
        MediaSession.MediaItemsWithStartPosition(
            items.map(MediaItems::fromQueue),
            index,
            state?.positionMs ?: C.TIME_UNSET,
        )
    }

    /** At service start: put the last queue back without starting playback (the mini player shows it). */
    suspend fun restoreInto(player: Player) {
        if (player.mediaItemCount > 0) return
        val saved = load() ?: return
        val state = withContext(io) { dbLock.withLock { dao.queueState() } }
        // Something (a widget, a controller) started playback while we were loading: that wins.
        if (player.mediaItemCount > 0) return
        player.setMediaItems(saved.mediaItems, saved.startIndex, saved.startPositionMs)
        state?.let {
            player.shuffleModeEnabled = it.shuffle
            player.repeatMode = it.repeatMode
        }
        queueDirty = false
    }

    private companion object {
        /** One per process: every service instance (and the session callback's instance) shares it. */
        val dbLock = Mutex()
    }
}
