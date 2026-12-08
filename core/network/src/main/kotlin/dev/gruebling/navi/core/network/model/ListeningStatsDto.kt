package dev.gruebling.navi.core.network.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** `wrapped --app` output (homelab, `/app/<user>.json`): listening stats per period for the "You" tab. */
@Serializable
data class ListeningStatsDto(
    val version: Int = 1,
    val user: String = "",
    val generated: String = "",
    val periods: List<StatsPeriodDto> = emptyList(),
    /** Path of the user's Wrapped page relative to the stats site, e.g. "2026/"; null until it exists. */
    val wrapped: String? = null,
    /** Weekly Discovery scorecard (since 2026-12-08); null without Weekly Discovery weeks. */
    val discovery: DiscoveryDto? = null,
    /** Habits per weekday slot for Home's "Around now" card; null when the server has no history for the user. */
    @SerialName("around_now") val aroundNow: AroundNowDto? = null,
    /** Songs the user loved once and left alone, for the "Rediscover" playlist and Home card (since 2026-12-08). */
    val rediscover: RediscoverDto? = null,
    /** Milestones of the last 7 days for Home, newest first (since 2026-12-08). */
    val moments: List<MilestoneDto> = emptyList(),
)

@Serializable
data class RediscoverDto(
    /** Name of the server playlist built from [songs]. */
    val playlist: String = "Rediscover",
    @SerialName("quiet_days") val quietDays: Int = 30,
    /** Grouped by [RediscoverSongDto.era], oldest era first. */
    val songs: List<RediscoverSongDto> = emptyList(),
    val eras: List<RediscoverEraDto> = emptyList(),
    val artists: Int = 0,
)

@Serializable
data class RediscoverSongDto(
    val id: String,
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    @SerialName("album_id") val albumId: String? = null,
    val plays: Int = 0,
    /** ISO date of the last play. */
    val last: String = "",
    @SerialName("quiet_days") val quietDays: Int = 0,
    /** "2026-06": the month the song was played most. */
    val era: String = "",
)

@Serializable
data class RediscoverEraDto(
    val month: String,
    val artists: List<NamedArtistDto> = emptyList(),
    val songs: Int = 0,
    @SerialName("quiet_min") val quietMin: Int = 0,
    @SerialName("quiet_max") val quietMax: Int = 0,
)

@Serializable
data class NamedArtistDto(
    val id: String? = null,
    val name: String = "",
)

/** A milestone: in the stats file's `moments` (Home) and in each artist journey's `milestones`. */
@Serializable
data class MilestoneDto(
    /** Stable, for remembering that the user dismissed it. */
    val id: String,
    /** "total", "hours", "artist_plays", "comeback", "streak", "fast_start" or "anniversary". */
    val kind: String,
    /** Plays, hours, days away (comeback), weeks (streak), days to 20 plays (fast_start) or months (anniversary). */
    val value: Int,
    /** Local date and time, e.g. "2026-12-08T18:53". */
    val at: String,
    val song: MilestoneSongDto? = null,
    val artist: NamedArtistDto? = null,
    /** Comebacks on the same day, grouped. */
    val artists: List<NamedArtistDto> = emptyList(),
    /** The artist's first play. */
    val first: MilestoneFirstDto? = null,
    /** artist_plays: days since the first play. */
    val days: Int? = null,
    /** Monday of [weeks]' first entry: the artist's plays per week, for the dot strip. */
    @SerialName("week_start") val weekStart: String? = null,
    val weeks: List<Int> = emptyList(),
    @SerialName("weeks_offset") val weeksOffset: Int = 0,
    /** What "play" starts: the milestone's song first, then the artist's most played. */
    @SerialName("song_ids") val songIds: List<String> = emptyList(),
)

@Serializable
data class MilestoneSongDto(
    val id: String,
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    @SerialName("album_id") val albumId: String? = null,
)

@Serializable
data class MilestoneFirstDto(
    val date: String = "",
    val title: String = "",
    @SerialName("song_id") val songId: String = "",
)

@Serializable
data class DiscoveryDto(
    @SerialName("final_after_days") val finalAfterDays: Int = 28,
    val sources: List<DiscoverySourceDto> = emptyList(),
    val weeks: List<DiscoveryWeekDto> = emptyList(),
    val keepers: List<DiscoveryKeeperDto> = emptyList(),
)

@Serializable
data class DiscoverySourceDto(
    val source: String,
    val weeks: Int = 0,
    val songs: Int = 0,
    val kept: Int = 0,
    @SerialName("hit_rate") val hitRate: Double? = null,
    @SerialName("pending_weeks") val pendingWeeks: Int = 0,
)

@Serializable
data class DiscoveryWeekDto(
    val week: String,
    val source: String = "",
    val final: Boolean = false,
    val songs: Int = 0,
    val kept: Int = 0,
    val tried: Int = 0,
    val skipped: Int = 0,
)

@Serializable
data class DiscoveryKeeperDto(
    val id: String,
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    @SerialName("album_id") val albumId: String? = null,
    val week: String = "",
    val plays: Int = 0,
    val why: List<String> = emptyList(),
)

@Serializable
data class AroundNowDto(
    /** 21 entries: Monday morning first, then afternoon and evening, then Tuesday… */
    val slots: List<AroundSlotDto> = emptyList(),
)

@Serializable
data class AroundSlotDto(
    /** 0 = Monday. */
    val day: Int,
    /** "morning" (06–12), "afternoon" (12–17) or "evening" (17–06). */
    val part: String,
    val pick: AroundItemDto? = null,
    val also: List<AroundItemDto> = emptyList(),
)

@Serializable
data class AroundItemDto(
    /** "playlist" or "artist". */
    val kind: String,
    /** Navidrome playlist or artist id. */
    val id: String,
    val name: String = "",
    /** Weeks with a play in this slot, of [weeks] weeks with any play in it. */
    val hits: Int = 0,
    val weeks: Int = 0,
    /** The slot's last weeks with plays, oldest first: 1 = played this. */
    val pattern: List<Int> = emptyList(),
    val plays: Int = 0,
    /** A real habit; false = only played in this slot last week. */
    val habit: Boolean = false,
    @SerialName("last_week") val lastWeek: Boolean = false,
    /** The user's go-to playlist (the top habit in most slots). */
    @SerialName("go_to") val goTo: Boolean = false,
    /** Playlists: number of songs. */
    val songs: Int? = null,
    /** Artists: the album played most in this slot. */
    val album: String? = null,
    /** Artists: what to play, the slot's songs first. */
    @SerialName("song_ids") val songIds: List<String> = emptyList(),
)

@Serializable
data class StatsPeriodDto(
    /** "month", "30d" or "year". */
    val key: String,
    val from: String = "",
    val to: String = "",
    val plays: Int = 0,
    val minutes: Int = 0,
    val songs: Int = 0,
    val artists: Int = 0,
    @SerialName("active_days") val activeDays: Int = 0,
    @SerialName("top_songs") val topSongs: List<StatsSongDto> = emptyList(),
    @SerialName("top_artists") val topArtists: List<StatsArtistDto> = emptyList(),
    /** Plays per hour of day, 24 entries. */
    val hours: List<Int> = emptyList(),
    /** Plays per weekday (Monday first) and hour, 7 x 24; missing on older servers. */
    @SerialName("week_hours") val weekHours: List<List<Int>>? = null,
)

@Serializable
data class StatsSongDto(
    val id: String,
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    @SerialName("album_id") val albumId: String? = null,
    val plays: Int = 0,
    val minutes: Int = 0,
)

@Serializable
data class StatsArtistDto(
    val id: String? = null,
    val name: String = "",
    val plays: Int = 0,
    val minutes: Int = 0,
    val songs: Int = 0,
    @SerialName("top_song") val topSong: String? = null,
)
