package dev.gruebling.navi.feature.home

import dev.gruebling.navi.core.model.ArtistId
import dev.gruebling.navi.core.model.CoverArtId
import dev.gruebling.navi.core.model.ListeningStats
import dev.gruebling.navi.core.model.Milestone
import dev.gruebling.navi.core.model.MilestoneKind
import dev.gruebling.navi.core.model.NamedArtist
import dev.gruebling.navi.core.model.Playlist
import dev.gruebling.navi.core.model.PlaylistGroup
import dev.gruebling.navi.core.model.PlaylistId
import dev.gruebling.navi.core.model.Rediscover
import dev.gruebling.navi.core.model.RediscoverSong
import dev.gruebling.navi.core.model.SongId
import dev.gruebling.navi.core.model.StatsSong
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MomentsTest {
    private val today = LocalDate.of(2026, 12, 8)

    private fun moment(id: String, at: String, kind: MilestoneKind = MilestoneKind.ArtistPlays) =
        Milestone(id, kind, 100, LocalDateTime.parse(at), artist = NamedArtist(ArtistId("bib"), "BIBIZA"))

    private fun stats(moments: List<Milestone> = emptyList(), rediscover: Rediscover? = null) =
        ListeningStats("sheet", "", emptyList(), null, moments = moments, rediscover = rediscover)

    @Test
    fun `the newest moment not dismissed wins, older than a week never`() {
        val newest = moment("a", "2026-12-08T18:53")
        val older = moment("b", "2026-12-04T11:51")
        val stale = moment("c", "2026-12-01T10:00")
        val s = stats(listOf(newest, older, stale))
        assertEquals("a", currentMoment(s, emptySet(), today)?.id)
        assertEquals("b", currentMoment(s, setOf("a"), today)?.id)
        assertNull(currentMoment(s, setOf("a", "b"), today))
        assertNull(currentMoment(null, emptySet(), today))
    }

    private fun rediscover(songs: Int) = Rediscover(
        playlistName = "Rediscover",
        quietDays = 30,
        songs = List(songs) {
            RediscoverSong(StatsSong(SongId("s$it"), "t", "a", "al", null, 3, 0), today.minusDays(40), 40, YearMonth.of(2026, 6))
        },
        eras = emptyList(),
        artists = 1,
    )

    private fun playlist(name: String) = Playlist(
        id = PlaylistId("p-$name"), name = name, comment = null, owner = "sheet", songCount = 15, durationSec = 0,
        coverArt = CoverArtId("pl-$name"), changed = null, isSmart = false, group = PlaylistGroup.ForYou, pinned = false,
        sortOrder = null, hasNewContent = false,
    )

    @Test
    fun `rediscover finds its playlist by name and hides below five songs`() {
        val card = rediscoverCard(stats(rediscover = rediscover(15)), listOf(playlist("On Repeat"), playlist("rediscover")))!!
        assertEquals(PlaylistId("p-rediscover"), card.playlistId)
        assertEquals("pl-rediscover", card.coverArtId)
        // Not in the library yet: the card still shows and plays the song list.
        assertNull(rediscoverCard(stats(rediscover = rediscover(15)), emptyList())!!.playlistId)
        assertNull(rediscoverCard(stats(rediscover = rediscover(4)), listOf(playlist("Rediscover"))))
        assertNull(rediscoverCard(stats(), emptyList()))
    }
}
