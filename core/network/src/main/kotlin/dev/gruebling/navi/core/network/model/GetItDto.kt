package dev.gruebling.navi.core.network.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** JSON of the getit service (homelab `knossos/getit`). */
@Serializable
data class GetItRequestDto(
    val id: Long,
    @SerialName("deezer_id") val deezerId: Long,
    val title: String? = null,
    val artist: String? = null,
    val type: String? = null,
    val cover: String? = null,
    @SerialName("track_count") val trackCount: Int? = null,
    @SerialName("requested_by") val requestedBy: String? = null,
    val status: String,
    @SerialName("done_tracks") val doneTracks: Int = 0,
    @SerialName("total_tracks") val totalTracks: Int = 0,
    val error: String? = null,
    val missing: List<String> = emptyList(),
    @SerialName("navidrome_album_id") val navidromeAlbumId: String? = null,
)

@Serializable
data class GetItRequestsDto(val requests: List<GetItRequestDto> = emptyList())

@Serializable
data class GetItSearchResultDto(
    @SerialName("deezer_id") val deezerId: Long,
    val title: String = "",
    val artist: String = "",
    val type: String? = null,
    val cover: String? = null,
    @SerialName("cover_big") val coverBig: String? = null,
    @SerialName("track_count") val trackCount: Int? = null,
    val explicit: Boolean = false,
    @SerialName("in_library") val inLibrary: Boolean = false,
    @SerialName("navidrome_album_id") val navidromeAlbumId: String? = null,
    @SerialName("matched_track") val matchedTrack: String? = null,
    val request: GetItRequestDto? = null,
)

@Serializable
data class GetItSearchDto(val results: List<GetItSearchResultDto> = emptyList())

@Serializable
data class GetItCreateDto(@SerialName("deezer_id") val deezerId: Long)
