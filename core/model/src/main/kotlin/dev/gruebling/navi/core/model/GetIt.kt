package dev.gruebling.navi.core.model

/**
 * "Get it": the homelab getit service downloads a release (Deezer tracklist and tags, audio from YouTube Music) into
 * the library on request. Requests belong to the server, not to this device; the app only shows and creates them.
 */
enum class GetItStatus {
    Queued, Matching, Downloading, Finishing, Done, Partial, Failed;

    /** Still being worked on: worth asking the server again soon. */
    val isActive: Boolean get() = this == Queued || this == Matching || this == Downloading || this == Finishing

    /** In the library (completely or with [GetItRequest.missing] tracks). */
    val isInLibrary: Boolean get() = this == Done || this == Partial
}

data class GetItRequest(
    val id: Long,
    /** Deezer album id; the same id the release feed uses ("deezer:<id>"). */
    val deezerId: Long,
    val title: String,
    val artist: String,
    val type: ReleaseType,
    val coverUrl: String?,
    val trackCount: Int?,
    val requestedBy: String?,
    val status: GetItStatus,
    val doneTracks: Int,
    val totalTracks: Int,
    val error: String?,
    /** Titles of tracks that couldn't be found or downloaded (status [GetItStatus.Partial]). */
    val missing: List<String>,
    /** Set once Navidrome has scanned the new album. */
    val libraryAlbumId: AlbumId?,
)

/** A catalog (Deezer) release from a "Get it" search, with whether the library already has it. */
data class CatalogRelease(
    val deezerId: Long,
    val title: String,
    val artist: String,
    val type: ReleaseType,
    val coverUrl: String?,
    val coverUrlLarge: String?,
    val trackCount: Int?,
    val explicit: Boolean,
    val inLibrary: Boolean,
    val libraryAlbumId: AlbumId?,
    /** The song title that brought this album into the results, when it didn't match by album name. */
    val matchedTrack: String?,
    val request: GetItRequest?,
)

/** The Deezer album id behind a release-feed id ("deezer:123" → 123); null for other sources. */
fun deezerIdOf(releaseId: String): Long? = releaseId.removePrefix("deezer:").takeIf { it != releaseId }?.toLongOrNull()
