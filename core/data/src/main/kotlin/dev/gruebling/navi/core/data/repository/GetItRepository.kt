package dev.gruebling.navi.core.data.repository

import dev.gruebling.navi.core.data.di.ApplicationScope
import dev.gruebling.navi.core.data.session.AccountCache
import dev.gruebling.navi.core.data.util.suspendRunCatching
import dev.gruebling.navi.core.datastore.GetItStore
import dev.gruebling.navi.core.model.AlbumId
import dev.gruebling.navi.core.model.CatalogRelease
import dev.gruebling.navi.core.model.GetItRequest
import dev.gruebling.navi.core.model.GetItStatus
import dev.gruebling.navi.core.model.ReleaseType
import dev.gruebling.navi.core.network.CredentialsSource
import dev.gruebling.navi.core.network.GetItApi
import dev.gruebling.navi.core.network.GetItUrls
import dev.gruebling.navi.core.network.NotLoggedInException
import dev.gruebling.navi.core.network.model.GetItCreateDto
import dev.gruebling.navi.core.network.model.GetItRequestDto
import dev.gruebling.navi.core.network.model.GetItSearchResultDto
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * "Get it" requests. The getit service owns them (they are shared by every device and user), so nothing is stored
 * here: [requests] asks the service while someone watches it, every [ACTIVE_POLL_MS] while a download runs and every
 * [IDLE_POLL_MS] otherwise. Creating or retrying a request updates the list at once and wakes the poller.
 */
@Singleton
class GetItRepository @Inject constructor(
    private val api: GetItApi,
    private val store: GetItStore,
    private val credentials: CredentialsSource,
    @ApplicationScope scope: CoroutineScope,
) : AccountCache {
    /** False when the user cleared the service URL: every "Get it" control is hidden then. */
    val enabled: Flow<Boolean> = store.serverUrl.map { it.isNotBlank() }.distinctUntilChanged()

    val serverUrl: Flow<String> = store.serverUrl

    private val latest = MutableStateFlow<List<GetItRequest>>(emptyList())
    private val wake = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** All requests, newest first. Empty while the feature is off or before the first answer. */
    val requests: StateFlow<List<GetItRequest>> = channelFlow {
        launch {
            store.serverUrl.collectLatest { url ->
                if (url.isBlank()) {
                    latest.value = emptyList()
                    return@collectLatest
                }
                while (true) {
                    refreshRequests()
                    val active = latest.value.any { it.status.isActive }
                    withTimeoutOrNull(if (active) ACTIVE_POLL_MS else IDLE_POLL_MS) { wake.first() }
                }
            }
        }
        latest.collect { send(it) }
    }.stateIn(scope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun observeRequest(deezerId: Long): Flow<GetItRequest?> =
        requests.map { list -> list.firstOrNull { it.deezerId == deezerId } }.distinctUntilChanged()

    /** Asks the service for the request list now. Failures keep the last list. */
    suspend fun refreshRequests(): Result<Unit> = suspendRunCatching {
        val base = store.serverUrl.first()
        if (base.isBlank()) return@suspendRunCatching
        latest.value = api.requests(url(base, listOf("requests"))).requests.map { it.toDomain() }
    }

    /** Catalog search: albums, EPs and singles the service finds, each with library and request state. */
    suspend fun search(query: String): Result<List<CatalogRelease>> = suspendRunCatching {
        val base = store.serverUrl.first()
        if (base.isBlank()) return@suspendRunCatching emptyList()
        api.search(url(base, listOf("search"), listOf("q" to query))).results.map { it.toDomain() }
    }

    /** Asks for a release. A release the service already knows returns its existing request. */
    suspend fun request(deezerId: Long): Result<GetItRequest> = suspendRunCatching {
        val base = store.serverUrl.first().ifBlank { error("Get it is off") }
        api.create(url(base, listOf("requests")), GetItCreateDto(deezerId)).toDomain().also(::remember)
    }

    /** Re-queues a failed or partial request. */
    suspend fun retry(requestId: Long): Result<GetItRequest> = suspendRunCatching {
        val base = store.serverUrl.first().ifBlank { error("Get it is off") }
        api.retry(url(base, listOf("requests", requestId.toString(), "retry"))).toDomain().also(::remember)
    }

    suspend fun setServerUrl(url: String) = store.setServerUrl(url)

    /** Logout: the list belongs to the server the user was logged in to. */
    override suspend fun clear() {
        latest.value = emptyList()
    }

    private fun remember(request: GetItRequest) {
        latest.update { list -> listOf(request) + list.filterNot { it.id == request.id } }
        wake.tryEmit(Unit)
    }

    private fun url(base: String, path: List<String>, query: List<Pair<String, String>> = emptyList()): String =
        GetItUrls.build(base, credentials.current() ?: throw NotLoggedInException(), path, query).toString()

    private companion object {
        const val ACTIVE_POLL_MS = 4_000L
        const val IDLE_POLL_MS = 60_000L
    }
}

internal fun GetItRequestDto.toDomain() = GetItRequest(
    id = id,
    deezerId = deezerId,
    title = title.orEmpty(),
    artist = artist.orEmpty(),
    type = releaseTypeOf(type),
    coverUrl = cover,
    trackCount = trackCount,
    requestedBy = requestedBy,
    status = statusOf(status),
    doneTracks = doneTracks,
    totalTracks = totalTracks,
    error = error,
    missing = missing,
    libraryAlbumId = navidromeAlbumId?.ifBlank { null }?.let(::AlbumId),
)

internal fun GetItSearchResultDto.toDomain() = CatalogRelease(
    deezerId = deezerId,
    title = title,
    artist = artist,
    type = releaseTypeOf(type),
    coverUrl = cover,
    coverUrlLarge = coverBig ?: cover,
    trackCount = trackCount,
    explicit = explicit,
    inLibrary = inLibrary,
    libraryAlbumId = navidromeAlbumId?.ifBlank { null }?.let(::AlbumId),
    matchedTrack = matchedTrack,
    request = request?.toDomain(),
)

private fun releaseTypeOf(type: String?): ReleaseType = when (type) {
    "ep" -> ReleaseType.Ep
    "single" -> ReleaseType.Single
    else -> ReleaseType.Album // album, compilation
}

private fun statusOf(status: String): GetItStatus = when (status) {
    "queued" -> GetItStatus.Queued
    "matching" -> GetItStatus.Matching
    "downloading" -> GetItStatus.Downloading
    "finishing" -> GetItStatus.Finishing
    "done" -> GetItStatus.Done
    "partial" -> GetItStatus.Partial
    else -> GetItStatus.Failed
}
