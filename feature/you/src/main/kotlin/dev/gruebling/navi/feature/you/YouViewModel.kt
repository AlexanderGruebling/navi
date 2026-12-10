package dev.gruebling.navi.feature.you

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.gruebling.navi.core.data.repository.ListeningStatsRepository
import dev.gruebling.navi.core.data.repository.PlaylistRepository
import dev.gruebling.navi.core.model.ListeningStats
import dev.gruebling.navi.core.model.PlaySource
import dev.gruebling.navi.core.model.Playlist
import dev.gruebling.navi.core.model.SongId
import dev.gruebling.navi.core.model.StatsPeriodKind
import dev.gruebling.navi.core.network.CredentialsSource
import dev.gruebling.navi.core.playback.PlaybackController
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

@Immutable
data class YouUiState(
    val stats: ListeningStats? = null,
    /** False when the stats address is cleared in Settings. */
    val enabled: Boolean = true,
    val period: StatsPeriodKind = StatsPeriodKind.Month,
    val refreshing: Boolean = false,
    /** The last refresh failed; [stats] may still hold an older answer. */
    val failed: Boolean = false,
    /** The user's automatic "On Repeat" playlist, if the server has one. */
    val onRepeat: Playlist? = null,
    /** The user's automatic "Keepers" playlist (Weekly Discovery songs that stuck), if the server has one. */
    val keepers: Playlist? = null,
    /** Index into the period's top songs whose songs are being fetched for playback; -1 = all. */
    val starting: Int? = null,
    /** Same for the Discovery keepers. */
    val startingKeeper: Int? = null,
) {
    val current get() = stats?.period(period)
}

/** The "You" tab: the user's listening stats per period, with play and open actions. */
@HiltViewModel
class YouViewModel @Inject constructor(
    private val repository: ListeningStatsRepository,
    playlists: PlaylistRepository,
    private val playback: PlaybackController,
    private val credentials: CredentialsSource,
) : ViewModel() {
    private val local = MutableStateFlow(YouUiState())
    private var periodChosen = false

    val state: StateFlow<YouUiState> = combine(
        local,
        repository.stats,
        repository.enabled,
        playlists.observePlaylists(),
    ) { s, stats, enabled, lists ->
        s.copy(
            stats = stats,
            enabled = enabled,
            onRepeat = ownList(lists, ON_REPEAT),
            keepers = ownList(lists, KEEPERS),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), YouUiState(stats = repository.stats.value))

    init {
        refresh()
    }

    fun refresh() {
        if (local.value.refreshing) return
        local.update { it.copy(refreshing = true) }
        viewModelScope.launch {
            val result = repository.refresh()
            result.getOrNull()?.let { stats ->
                // Early in a month "this month" can be empty: start on the last 30 days then.
                if (!periodChosen && (stats.period(StatsPeriodKind.Month)?.plays ?: 0) == 0) {
                    local.update { it.copy(period = StatsPeriodKind.Last30Days) }
                }
            }
            local.update { it.copy(refreshing = false, failed = result.isFailure) }
        }
    }

    fun selectPeriod(kind: StatsPeriodKind) {
        periodChosen = true
        local.update { it.copy(period = kind) }
    }

    /** Plays the period's top songs, starting at [index] (or from the top when null). */
    fun play(index: Int?) {
        val top = state.value.current?.topSongs ?: return
        if (top.isEmpty() || local.value.starting != null) return
        local.update { it.copy(starting = index ?: -1) }
        viewModelScope.launch {
            playFrom(top.map { it.id }, index, "top_songs")
            local.update { it.copy(starting = null) }
        }
    }

    /** Plays the Discovery keepers, starting at [index] (or from the newest when null). */
    fun playKeepers(index: Int?) {
        val keepers = state.value.stats?.discovery?.keepers ?: return
        if (keepers.isEmpty() || local.value.startingKeeper != null) return
        local.update { it.copy(startingKeeper = index ?: -1) }
        viewModelScope.launch {
            playFrom(keepers.map { it.song.id }, index, "keepers")
            local.update { it.copy(startingKeeper = null) }
        }
    }

    private suspend fun playFrom(ids: List<SongId>, index: Int?, what: String) {
        repository.songs(ids).onSuccess { songs ->
            if (songs.isNotEmpty()) {
                val start = index?.let { i -> songs.indexOfFirst { it.id == ids[i] } }?.coerceAtLeast(0) ?: 0
                playback.playSongs(songs, startIndex = start, source = PlaySource(PlaySource.Kind.You, what))
            }
        }
    }

    /** "<name> - <user>" if it exists, else the user's own "<name>". */
    private fun ownList(lists: List<Playlist>, name: String): Playlist? {
        val user = credentials.current()?.username ?: return null
        return lists.firstOrNull { it.name.equals("$name - $user", ignoreCase = true) }
            ?: lists.firstOrNull { it.name.equals(name, ignoreCase = true) && it.owner == user }
    }

    private companion object {
        const val ON_REPEAT = "On Repeat"
        const val KEEPERS = "Keepers"
    }
}
