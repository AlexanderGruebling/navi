package dev.gruebling.navi.core.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.test.utils.TestExoPlayerBuilder
import androidx.test.core.app.ApplicationProvider
import dev.gruebling.navi.core.database.entity.QueueItemEntity
import dev.gruebling.navi.core.network.model.PlayEventDto
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * The test player never loads anything, so "playing" is handed to the tracker directly ([play] / [pause]); queue
 * moves go through the real player, so transition reasons and neighbours are ExoPlayer's own.
 */
@RunWith(RobolectricTestRunner::class)
class PlayEventTrackerTest {
    private lateinit var player: ExoPlayer
    private val events = mutableListOf<PlayEventDto>()
    private var elapsed = 0L
    private var wall = 1_800_000_000_000L
    private val clock = object : Clock {
        override fun now(): Instant = Instant.fromEpochMilliseconds(wall)
    }

    @Before
    fun setUp() {
        player = TestExoPlayerBuilder(ApplicationProvider.getApplicationContext()).build()
        player.setMediaItems(listOf("a", "b", "c", "d").map { item(it, "playlist", "wd") })
    }

    @After
    fun tearDown() = player.release()

    private fun item(id: String, kind: String? = null, sourceId: String? = null): MediaItem = MediaItems.fromQueue(
        QueueItemEntity(
            position = 0, songId = id, title = id, artist = null, album = null, albumId = null, artistId = null,
            coverArt = null, durationMs = 200_000, sourceKind = kind, sourceId = sourceId,
        ),
    )

    private fun TestScope.tracker(): PlayEventTracker {
        val scope = TestScope(UnconfinedTestDispatcher(testScheduler))
        return PlayEventTracker(
            record = { events += it },
            flush = {},
            clock = clock,
            appScope = scope,
            appVersion = "test",
            elapsedRealtime = { elapsed },
        ).also { it.attach(player, backgroundScope) }
    }

    private fun PlayEventTracker.play() = onIsPlayingChanged(true)
    private fun PlayEventTracker.pause() = onIsPlayingChanged(false)

    private fun listen(ms: Long) {
        elapsed += ms
        wall += ms
    }

    @Test
    fun `early next is a skip with its source`() = runTest {
        val t = tracker()
        t.play()
        listen(5_000)
        player.seekToNext()
        val e = events.single()
        assertEquals("a", e.songId)
        assertEquals("next", e.end)
        assertEquals(5_000, e.listenedMs)
        assertEquals(200_000, e.durationMs)
        assertEquals("playlist", e.source?.kind)
        assertEquals("wd", e.source?.id)
        assertFalse(e.scrobbled)
        assertEquals("test", e.app)
    }

    @Test
    fun `previous and jumps are told apart`() = runTest {
        val t = tracker()
        player.seekToDefaultPosition(1)
        t.play()
        listen(1_000)
        player.seekToPrevious() // early in the song: goes to the previous item
        t.play()
        listen(1_000)
        player.seekToDefaultPosition(3)
        assertEquals(listOf("b" to "previous", "a" to "jump"), events.map { it.songId to it.end })
    }

    @Test
    fun `a song that never played is no event`() = runTest {
        tracker()
        player.seekToNext()
        player.seekToNext()
        assertTrue(events.isEmpty())
    }

    @Test
    fun `pauses don't count as listening`() = runTest {
        val t = tracker()
        t.play()
        listen(100_000)
        t.pause()
        listen(600_000)
        t.play()
        listen(30_000)
        player.seekToNext()
        val e = events.single()
        assertEquals(130_000, e.listenedMs)
        assertTrue(e.scrobbled) // over half of 200 s
        assertEquals(e.startedAt + 730_000, e.endedAt)
    }

    @Test
    fun `finishing on its own is completed`() = runTest {
        val t = tracker()
        t.play()
        listen(200_000)
        t.onMediaItemTransition(player.currentMediaItem, Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)
        val e = events.single()
        assertEquals("completed", e.end)
        assertEquals(200_000, e.endPosMs)
    }

    @Test
    fun `a new queue ends the song and its items carry the new source`() = runTest {
        val t = tracker()
        t.play()
        listen(10_000)
        player.setMediaItems(listOf(item("x", "album", "al1")))
        t.play()
        listen(10_000)
        t.finish()
        assertEquals(listOf("a" to "new_queue", "x" to "stopped"), events.map { it.songId to it.end })
        assertEquals("album", events[1].source?.kind)
    }

    @Test
    fun `seeks and restarts are counted`() = runTest {
        val t = tracker()
        t.play()
        listen(10_000)
        player.seekTo(60_000)
        player.seekTo(0)
        player.seekToNext()
        val e = events.single()
        assertEquals(1, e.seeks)
        assertEquals(1, e.restarts)
    }

    @Test
    fun `the same song swapped in place stays one listen`() = runTest {
        val t = tracker()
        t.play()
        listen(10_000)
        t.onMediaItemTransition(item("a"), Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)
        listen(10_000)
        player.seekToNext()
        val e = events.single()
        assertEquals(20_000, e.listenedMs)
        assertEquals(1, e.seeks)
    }

    @Test
    fun `shuffle and repeat are reported`() = runTest {
        val t = tracker()
        player.repeatMode = Player.REPEAT_MODE_ALL
        t.play()
        listen(1_000)
        player.shuffleModeEnabled = true
        player.seekToNext()
        val e = events.single()
        assertTrue(e.shuffle)
        assertEquals("all", e.repeat)
        assertEquals("next", e.end)
    }
}
