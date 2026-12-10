package dev.gruebling.navi.core.model

import java.time.LocalDate

/**
 * The user's history with one artist, from the homelab's play history (`wrapped --app`, `<user>-artists.json`):
 * how it started, plays per week, a few numbers and the user's most played songs.
 */
data class ArtistJourney(
    val name: String,
    val plays: Int,
    val minutes: Int,
    val start: JourneyStart,
    /** A recent Get it request of one of the artist's albums; null when there is none. */
    val event: JourneyEvent?,
    /** Monday of the week of the first play: [weeks] starts there, one entry per week up to this week. */
    val weekStart: LocalDate,
    val weeks: List<Int>,
    val shape: JourneyShape?,
    val lastPlayed: LocalDate,
    /** Rank among the user's artists by plays this month / this year; null when not played in that period. */
    val rankMonth: Int?,
    val rankYear: Int?,
    val songsHeard: Int,
    val songsInLibrary: Int,
    val loved: Int,
    val topSongs: List<JourneySong>,
    /** Newest first. */
    val milestones: List<Milestone> = emptyList(),
) {
    /** Indices into [weeks] that have a milestone, for the red dots. */
    val milestoneWeeks: Set<Int> get() = milestones.mapNotNull { m ->
        val monday = m.at.toLocalDate().with(java.time.DayOfWeek.MONDAY)
        java.time.temporal.ChronoUnit.WEEKS.between(weekStart, monday).toInt().takeIf { it in weeks.indices }
    }.toSet()

    /** Below this, the page shows a compact card and keeps the Last.fm top songs. */
    val hasStory: Boolean get() = plays >= STORY_AT

    companion object {
        const val STORY_AT = 5
    }
}

data class JourneyStart(
    val source: JourneySource,
    val date: LocalDate,
    val songId: SongId,
    val title: String,
    val album: String,
    /** Weekly Discovery / FM4 Charts week of the first song, from its folder. */
    val week: LocalDate?,
    /** When the album was requested with Get it. */
    val requested: LocalDate?,
)

enum class JourneySource { BeforeHistory, Library, WeeklyDiscovery, Fm4, GetIt }

data class JourneyEvent(val album: String, val albumId: AlbumId?, val date: LocalDate)

enum class JourneyShape { RecentBinge, Faded, Steady, KeepsComingBack }

data class JourneySong(val id: SongId, val title: String, val album: String, val albumId: AlbumId?, val plays: Int)
