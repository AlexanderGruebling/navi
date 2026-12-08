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
