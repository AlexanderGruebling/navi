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
