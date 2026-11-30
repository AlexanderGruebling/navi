package dev.gruebling.navi.feature.releases

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.gruebling.navi.core.data.repository.AlbumRepository
import dev.gruebling.navi.core.data.repository.GetItRepository
import dev.gruebling.navi.core.data.repository.NewReleaseRepository
import dev.gruebling.navi.core.data.session.SessionManager
import dev.gruebling.navi.core.data.session.SessionState
import dev.gruebling.navi.core.model.GetItRequest
import dev.gruebling.navi.core.model.GetItStatus
import dev.gruebling.navi.core.model.NewRelease
import dev.gruebling.navi.core.model.deezerIdOf
import dev.gruebling.navi.core.playback.PlaybackController
import java.net.URI
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Immutable
data class ReleaseDetailUiState(
    val release: NewRelease? = null,
    /** True once the feed is loaded and has no such release (it dropped out and wasn't saved). */
    val missing: Boolean = false,
    /** "music.example.com", for "Not on … yet". */
    val serverHost: String? = null,
    /** "Get it" is set up and this release has a Deezer id, so it can be requested. */
    val canGet: Boolean = false,
    val request: GetItRequest? = null,
    /** The request call is on its way. */
    val requesting: Boolean = false,
    /** The last request call failed (no answer from the service, or it refused). */
    val requestFailed: Boolean = false,
) {
    /** In the library, from the feed or because a request finished since the feed was made. */
    val inLibrary: Boolean get() = release?.inLibrary == true || request?.status?.isInLibrary == true
    val libraryAlbumId get() = release?.libraryAlbumId ?: request?.libraryAlbumId
}

@HiltViewModel(assistedFactory = ReleaseDetailViewModel.Factory::class)
class ReleaseDetailViewModel @AssistedInject constructor(
    @Assisted private val releaseId: String,
    private val releases: NewReleaseRepository,
    private val albums: AlbumRepository,
    private val playback: PlaybackController,
    private val getIt: GetItRepository,
    session: SessionManager,
) : ViewModel() {
    @AssistedFactory
    interface Factory {
        fun create(releaseId: String): ReleaseDetailViewModel
    }

    private val deezerId = deezerIdOf(releaseId)
    private val requestCall = MutableStateFlow(RequestCall())

    val state: StateFlow<ReleaseDetailUiState?> = combine(
        releases.observeRelease(releaseId),
        session.state,
        getIt.enabled,
        deezerId?.let(getIt::observeRequest) ?: flowOf(null),
        requestCall,
    ) { release, s, getItOn, request, call ->
        ReleaseDetailUiState(
            release = release,
            missing = release == null,
            serverHost = (s as? SessionState.LoggedIn)?.serverUrl?.let(::hostOf),
            canGet = getItOn && deezerId != null,
            request = request,
            requesting = call.running,
            requestFailed = call.failed,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Asks the getit service for this release (or re-queues a failed request). */
    fun get() {
        val id = deezerId ?: return
        if (requestCall.value.running) return
        val failed = state.value?.request?.takeIf { it.status == GetItStatus.Failed }
        requestCall.value = RequestCall(running = true)
        viewModelScope.launch {
            val result = if (failed != null) getIt.retry(failed.id) else getIt.request(id)
            requestCall.value = RequestCall(failed = result.isFailure)
            if (result.isSuccess) markSeen()
        }
    }

    fun toggleSaved() {
        val release = state.value?.release ?: return
        viewModelScope.launch { releases.setSaved(release, !release.saved) }
    }

    fun toggleSeen() {
        val release = state.value?.release ?: return
        viewModelScope.launch { releases.setSeen(listOf(release.id), !release.seen) }
    }

    /** Opening the release page counts as having seen it. */
    fun markSeen() {
        val release = state.value?.release ?: return
        if (!release.seen) viewModelScope.launch { releases.setSeen(listOf(release.id), seen = true) }
    }

    fun play() {
        val current = state.value ?: return
        val release = current.release ?: return
        val id = current.libraryAlbumId ?: return
        viewModelScope.launch {
            playAlbum(albums, playback, id)
            releases.setSeen(listOf(release.id), seen = true)
        }
    }
}

private data class RequestCall(val running: Boolean = false, val failed: Boolean = false)

private fun hostOf(url: String): String? = runCatching { URI(url).host }.getOrNull()?.ifBlank { null }
