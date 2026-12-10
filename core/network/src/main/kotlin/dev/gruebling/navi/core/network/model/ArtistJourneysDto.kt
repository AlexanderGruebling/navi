package dev.gruebling.navi.core.network.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** `<stats site>/app/<user>-artists.json`: one entry per artist the user has played, keyed by Navidrome artist id. */
@Serializable
data class ArtistJourneysDto(
    val version: Int = 1,
    val user: String = "",
    val generated: String = "",
    @SerialName("history_start") val historyStart: String = "",
    val artists: Map<String, ArtistJourneyDto> = emptyMap(),
)

@Serializable
data class ArtistJourneyDto(
    val name: String = "",
    val plays: Int = 0,
    val minutes: Int = 0,
    val first: JourneyStartDto? = null,
    val event: JourneyEventDto? = null,
    @SerialName("week_start") val weekStart: String = "",
    val weeks: List<Int> = emptyList(),
    val shape: String? = null,
    val last: String = "",
    @SerialName("rank_month") val rankMonth: Int? = null,
    @SerialName("rank_year") val rankYear: Int? = null,
    @SerialName("songs_heard") val songsHeard: Int = 0,
    @SerialName("songs_total") val songsTotal: Int = 0,
    val loved: Int = 0,
    @SerialName("top_songs") val topSongs: List<JourneySongDto> = emptyList(),
    /** Every milestone with this artist, newest first (since 2026-12-08). */
    val milestones: List<MilestoneDto> = emptyList(),
)

@Serializable
data class JourneyStartDto(
    val source: String = "",
    val date: String = "",
    @SerialName("song_id") val songId: String = "",
    val title: String = "",
    val album: String = "",
    val week: String? = null,
    val requested: String? = null,
)

@Serializable
data class JourneyEventDto(
    val kind: String = "",
    val album: String = "",
    @SerialName("album_id") val albumId: String? = null,
    val date: String = "",
)

@Serializable
data class JourneySongDto(
    val id: String,
    val title: String = "",
    val album: String = "",
    @SerialName("album_id") val albumId: String? = null,
    val plays: Int = 0,
)
