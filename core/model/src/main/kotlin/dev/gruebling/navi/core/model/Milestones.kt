package dev.gruebling.navi.core.model

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

/**
 * The automatic "Rediscover" playlist (homelab `on-repeat`): songs played on a few days, then left alone for
 * [quietDays] days, grouped into [eras] by the month they were played most.
 */
data class Rediscover(
    /** Name of the server playlist. */
    val playlistName: String,
    val quietDays: Int,
    val songs: List<RediscoverSong>,
    /** Oldest first. */
    val eras: List<RediscoverEra>,
    val artists: Int,
) {
    /** Below this the Home card stays hidden. */
    val worthShowing: Boolean get() = songs.size >= MIN_SONGS

    companion object {
        const val MIN_SONGS = 5
    }
}

data class RediscoverSong(val song: StatsSong, val last: LocalDate, val quietDays: Int, val era: YearMonth)

data class RediscoverEra(val month: YearMonth, val artists: List<NamedArtist>, val songs: Int, val quietMin: Int, val quietMax: Int)

data class NamedArtist(val id: ArtistId?, val name: String)

enum class MilestoneKind(val key: String) {
    TotalPlays("total"),
    Hours("hours"),
    ArtistPlays("artist_plays"),
    Comeback("comeback"),
    Streak("streak"),
    FastStart("fast_start"),
    Anniversary("anniversary"),
    ;

    companion object {
        fun of(key: String): MilestoneKind? = entries.firstOrNull { it.key == key }
    }
}

/** A moment worth celebrating in the user's listening history (homelab `wrapped --app`). */
data class Milestone(
    val id: String,
    val kind: MilestoneKind,
    /** Plays, hours, days away (comeback), weeks (streak), days to 20 plays (fast start) or months (anniversary). */
    val value: Int,
    val at: LocalDateTime,
    val song: StatsSong? = null,
    val artist: NamedArtist? = null,
    /** Several comebacks on one day. */
    val artists: List<NamedArtist> = emptyList(),
    val firstDate: LocalDate? = null,
    val firstTitle: String? = null,
    /** Artist plays: days since the first play. */
    val days: Int? = null,
    /** The artist's plays per week (most recent last) for the dot strip; empty for total plays and hours. */
    val weeks: List<Int> = emptyList(),
    val weekStart: LocalDate? = null,
    val songIds: List<SongId> = emptyList(),
)
