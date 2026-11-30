package dev.gruebling.navi.feature.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.gruebling.navi.core.data.repository.GetItRepository
import dev.gruebling.navi.core.model.GetItRequest
import dev.gruebling.navi.core.model.GetItStatus
import dev.gruebling.navi.core.ui.component.GetItButton
import dev.gruebling.navi.core.ui.component.MonoLabel
import dev.gruebling.navi.core.ui.component.ReleaseCover
import dev.gruebling.navi.core.ui.component.ScreenPadding
import dev.gruebling.navi.core.ui.component.getItStatusText
import dev.gruebling.navi.core.ui.component.releaseTypeName
import dev.gruebling.navi.core.ui.theme.NaviColors
import javax.inject.Inject
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Immutable
data class RequestsUi(val requests: ImmutableList<GetItRequest> = persistentListOf())

/** Library → Requests: every "Get it" request on the server (both users'), newest first. */
@HiltViewModel
class RequestsViewModel @Inject constructor(private val getIt: GetItRepository) : ViewModel() {
    /** Whether the tab is shown at all. */
    val enabled: StateFlow<Boolean> = getIt.enabled.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val state: StateFlow<RequestsUi> = getIt.requests
        .map { RequestsUi(it.toImmutableList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RequestsUi())

    fun retry(request: GetItRequest) {
        viewModelScope.launch { getIt.retry(request.id) }
    }

    fun refresh() {
        viewModelScope.launch { getIt.refreshRequests() }
    }
}

@Composable
internal fun RequestsTab(viewModel: RequestsViewModel, listState: LazyListState, onOpenAlbum: (String) -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    LazyColumn(state = listState, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
        if (state.requests.isEmpty()) {
            item(key = "empty") {
                Text(
                    stringResource(R.string.library_requests_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = NaviColors.TextSecondary,
                    modifier = Modifier.padding(horizontal = ScreenPadding, vertical = 8.dp),
                )
            }
            return@LazyColumn
        }
        items(state.requests, key = { it.id }, contentType = { "request" }) { request ->
            RequestRow(request, onRetry = { viewModel.retry(request) }, onOpenAlbum = onOpenAlbum)
        }
    }
}

@Composable
private fun RequestRow(request: GetItRequest, onRetry: () -> Unit, onOpenAlbum: (String) -> Unit) {
    val albumId = request.libraryAlbumId
    val open = albumId?.let { { onOpenAlbum(it.value) } }
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (open != null) Modifier.clickable(onClick = open) else Modifier)
            .heightIn(min = 72.dp)
            .padding(horizontal = ScreenPadding, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ReleaseCover(request.coverUrl, inLibrary = request.status.isInLibrary, size = 56.dp, cornerRadius = 8.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(request.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(
                    request.artist,
                    releaseTypeName(request.type),
                    request.requestedBy?.let { stringResource(R.string.library_requests_by, it) },
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = NaviColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            MonoLabel(
                getItStatusText(request),
                color = if (request.status == GetItStatus.Failed) NaviColors.Accent else NaviColors.TextTertiary,
            )
            val detail = when (request.status) {
                GetItStatus.Failed -> request.error
                GetItStatus.Partial -> request.missing.joinToString(", ")
                else -> null
            }
            detail?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = NaviColors.TextTertiary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        GetItButton(
            request = request,
            inLibrary = false,
            onGet = onRetry,
            onOpen = open,
            onRetry = onRetry,
        )
    }
}
