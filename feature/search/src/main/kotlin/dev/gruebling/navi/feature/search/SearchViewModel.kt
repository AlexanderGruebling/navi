package dev.gruebling.navi.feature.search

import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.gruebling.navi.core.data.repository.GetItRepository
import dev.gruebling.navi.core.data.repository.SearchRepository
import dev.gruebling.navi.core.model.Album
import dev.gruebling.navi.core.model.Artist
import dev.gruebling.navi.core.model.CatalogRelease
import dev.gruebling.navi.core.model.GetItStatus
import dev.gruebling.navi.core.model.PlaySource
import dev.gruebling.navi.core.model.SearchResults
import dev.gruebling.navi.core.model.Song
import dev.gruebling.navi.core.playback.PlaybackController
import javax.inject.Inject
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import dev.gruebling.navi.core.model.EnqueuePosition

@Immutable
data class SearchUiState(
    val query: String = "",
    val artists: ImmutableList<Artist> = persistentListOf(),
    val albums: ImmutableList<Album> = persistentListOf(),
    val songs: ImmutableList<Song> = persistentListOf(),
    /** The server hasn't answered for the current query yet (local results may already be shown). */
    val isSearching: Boolean = false,
    val remoteFailed: Boolean = false,
    val currentSongId: String? = null,
    /** "Not in your library": catalog releases from the getit service (empty while it is off). */
    val catalog: ImmutableList<CatalogRelease> = persistentListOf(),
    val catalogLoading: Boolean = false,
    val catalogFailed: Boolean = false,
    /** Deezer ids whose request call is on its way. */
    val requesting: ImmutableSet<Long> = persistentSetOf(),
) {
    val hasResults: Boolean get() = artists.isNotEmpty() || albums.isNotEmpty() || songs.isNotEmpty() || catalog.isNotEmpty()
}

private data class Catalog(val query: String, val releases: List<CatalogRelease>, val loading: Boolean, val failed: Boolean)

private data class Results(val query: String, val results: SearchResults, val isSearching: Boolean, val failed: Boolean)

@HiltViewModel
class SearchViewModel @Inject constructor(
    private val savedState: SavedStateHandle,
    private val repository: SearchRepository,
    private val playback: PlaybackController,
    private val getIt: GetItRepository,
) : ViewModel() {
    val query: StateFlow<String> = savedState.getStateFlow(KEY_QUERY, "")

    /**
     * Each keystroke shows the cached matches at once; the server is asked only once typing pauses for
     * [DEBOUNCE_MS]. A new keystroke cancels both (transformLatest).
     */
    private val results = query
        .map { it.trim() }
        .distinctUntilChanged()
        .transformLatest { q ->
            if (q.isEmpty()) {
                emit(Results(q, SearchResults.Empty, isSearching = false, failed = false))
                return@transformLatest
            }
            val local = repository.searchLocal(q)
            emit(Results(q, local, isSearching = true, failed = false))
            delay(DEBOUNCE_MS)
            repository.searchRemote(q).fold(
                onSuccess = { remote -> emit(Results(q, remote, isSearching = false, failed = false)) },
                onFailure = { emit(Results(q, local, isSearching = false, failed = true)) },
            )
        }

    /**
     * The catalog is asked after the library search ([CATALOG_DEBOUNCE_MS]), since it is slower (Deezer via the
     * getit service) and only matters once the library had nothing better.
     */
    private val catalog = combine(query.map { it.trim() }.distinctUntilChanged(), getIt.enabled, ::Pair)
        .transformLatest { (q, on) ->
            if (!on || q.length < MIN_CATALOG_QUERY) {
                emit(Catalog(q, emptyList(), loading = false, failed = false))
                return@transformLatest
            }
            emit(Catalog(q, emptyList(), loading = true, failed = false))
            delay(CATALOG_DEBOUNCE_MS)
            getIt.search(q).fold(
                onSuccess = { found ->
                    // Only what the library lacks (or got through a request since); the library results show the rest.
                    val missing = found.filter { !it.inLibrary || it.request != null }.take(MAX_CATALOG)
                    emit(Catalog(q, missing, loading = false, failed = false))
                },
                onFailure = { emit(Catalog(q, emptyList(), loading = false, failed = true)) },
            )
        }

    /** Catalog results with the newest state of their requests (the search answer is a snapshot). */
    private val liveCatalog = combine(catalog, getIt.requests) { c, requests ->
        val byDeezer = requests.associateBy { it.deezerId }
        c.copy(releases = c.releases.map { r -> byDeezer[r.deezerId]?.let { r.copy(request = it) } ?: r })
    }

    private val requesting = MutableStateFlow<Set<Long>>(emptySet())

    val state: StateFlow<SearchUiState> = combine(
        query,
        results,
        playback.state.map { it.current?.songId }.distinctUntilChanged(),
        liveCatalog,
        requesting,
    ) { q, r, currentSongId, c, busy ->
        // While the user types, keep the last results visible instead of flashing an empty list.
        SearchUiState(
            query = q,
            artists = r.results.artists.toImmutableList(),
            albums = r.results.albums.toImmutableList(),
            songs = r.results.songs.toImmutableList(),
            isSearching = r.isSearching || q.trim() != r.query,
            remoteFailed = r.failed,
            currentSongId = currentSongId,
            catalog = c.releases.toImmutableList(),
            catalogLoading = c.loading || q.trim() != c.query,
            catalogFailed = c.failed,
            requesting = busy.toImmutableSet(),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SearchUiState(query = query.value))

    /** "Get" on a catalog release; a failed request is queued again instead. */
    fun get(release: CatalogRelease) {
        if (release.deezerId in requesting.value) return
        requesting.update { it + release.deezerId }
        viewModelScope.launch {
            val failed = release.request?.takeIf { it.status == GetItStatus.Failed }
            if (failed != null) getIt.retry(failed.id) else getIt.request(release.deezerId)
            requesting.update { it - release.deezerId }
        }
    }

    fun onQueryChange(value: String) {
        savedState[KEY_QUERY] = value
    }

    /** Plays the song results as a queue, starting at the tapped one. */
    fun enqueueSong(index: Int, position: EnqueuePosition) {
        state.value.songs.getOrNull(index)?.let { playback.enqueue(listOf(it), position) }
    }

    fun playSong(index: Int) {
        val songs = state.value.songs
        if (index in songs.indices) playback.playSongs(songs, startIndex = index, source = PlaySource(PlaySource.Kind.Search))
    }

    private companion object {
        const val KEY_QUERY = "query"
        const val DEBOUNCE_MS = 300L
        const val CATALOG_DEBOUNCE_MS = 700L
        const val MIN_CATALOG_QUERY = 2
        const val MAX_CATALOG = 12
    }
}

