package dev.gruebling.navi.feature.home

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dev.gruebling.navi.core.data.repository.AlbumRepository
import dev.gruebling.navi.core.data.repository.ListeningStatsRepository
import dev.gruebling.navi.core.data.repository.NewReleaseRepository
import dev.gruebling.navi.core.data.repository.PlaylistRepository
import dev.gruebling.navi.core.model.Album
import dev.gruebling.navi.core.model.AlbumListType
import dev.gruebling.navi.core.model.AroundItem
import dev.gruebling.navi.core.model.AroundSlot
import dev.gruebling.navi.core.model.AroundTarget
import dev.gruebling.navi.core.model.ListeningStats
import dev.gruebling.navi.core.model.Milestone
import dev.gruebling.navi.core.model.Rediscover
import dev.gruebling.navi.core.model.NewRelease
import dev.gruebling.navi.core.model.PlaySource
import dev.gruebling.navi.core.model.Playlist
import dev.gruebling.navi.core.model.PlaylistGroup
import dev.gruebling.navi.core.model.PlaylistId
import dev.gruebling.navi.core.model.WeekSlot
import dev.gruebling.navi.core.data.session.SessionManager
import dev.gruebling.navi.core.data.session.SessionState
import dev.gruebling.navi.core.playback.PlaybackController
import dev.gruebling.navi.core.data.util.NetworkMonitor
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import javax.inject.Inject
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Immutable
data class PlaylistSection(val group: PlaylistGroup, val playlists: ImmutableList<Playlist>)

@Immutable
data class AlbumSection(val type: AlbumListType, val albums: ImmutableList<Album>)

/** One entry of the "Around now" card, with the cover to show (playlist cover, or the artist image). */
@Immutable
data class AroundEntry(val item: AroundItem, val coverArtId: String?)

/** Home's "Around now" card: what the user usually plays in the current weekday slot. Null = hidden. */
@Immutable
data class AroundNowCard(val slot: AroundSlot, val pick: AroundEntry, val also: ImmutableList<AroundEntry>)

/** Home's "From your past" card: the automatic Rediscover playlist, when the server has one with enough songs. */
@Immutable
data class RediscoverCard(
    val rediscover: Rediscover,
    /** The server playlist of that name; null until the library knows it (play then uses the song list). */
    val playlistId: PlaylistId?,
    val coverArtId: String?,
)

/** Home's "New releases" row: the newest releases, unseen first. Empty = the row is hidden. */
@Immutable
data class NewReleasesRow(val releases: ImmutableList<NewRelease> = persistentListOf(), val unseen: Int = 0)

@Immutable
data class HomeUiState(
    /** The newest milestone the user hasn't dismissed; null = no card. */
    val moment: Milestone? = null,
    val aroundNow: AroundNowCard? = null,
    val rediscover: RediscoverCard? = null,
    val newReleases: NewReleasesRow = NewReleasesRow(),
    val playlistSections: ImmutableList<PlaylistSection> = persistentListOf(),
    val albumSections: ImmutableList<AlbumSection> = persistentListOf(),
    val isRefreshing: Boolean = false,
    val refreshFailed: Boolean = false,
    /** Nothing cached yet (first start): show a spinner instead of an empty page. */
    val isLoadingFirstTime: Boolean = true,
    /** Login name, for the greeting and the avatar. */
    val username: String? = null,
    /** Host name of the server ("music.example.com"), shown in the status line. */
    val serverHost: String? = null,
    /** Whether the last refresh reached the server; null until the first one has finished. False without network. */
    val serverReachable: Boolean? = null,
    /** The device has no network at all (not just an unreachable server). */
    val noNetwork: Boolean = false,
)

private const val HOME_RELEASES = 12

private val HOME_ALBUM_LISTS = listOf(AlbumListType.RecentlyPlayed, AlbumListType.RecentlyAdded, AlbumListType.MostPlayed)

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val playlists: PlaylistRepository,
    private val albums: AlbumRepository,
    private val newReleases: NewReleaseRepository,
    private val listening: ListeningStatsRepository,
    private val playback: PlaybackController,
    private val session: SessionManager,
    network: NetworkMonitor,
) : ViewModel() {
    private val hasNetwork = network.hasNetwork.stateIn(viewModelScope, SharingStarted.Eagerly, true)

    private val refreshing = MutableStateFlow(false)
    /** Null until the first refresh has finished. */
    private val refreshFailed = MutableStateFlow<Boolean?>(null)

    private val albumSections = combine(HOME_ALBUM_LISTS.map { type -> albums.observeAlbumList(type) }) { lists ->
        HOME_ALBUM_LISTS.zip(lists.toList()) { type, list -> AlbumSection(type, list.toImmutableList()) }
            .filter { it.albums.isNotEmpty() }
            .toImmutableList()
    }

    private val releaseRow = newReleases.observeReleases().map { all ->
        NewReleasesRow(
            releases = all.sortedBy { it.seen }.take(HOME_RELEASES).toImmutableList(),
            unseen = all.count { !it.seen },
        )
    }

    /** The current weekday slot; ticks when the next one starts (only while Home is collected). */
    private val slotNow: Flow<WeekSlot> = flow {
        while (true) {
            val now = LocalDateTime.now()
            emit(WeekSlot.at(now))
            delay(Duration.between(now, WeekSlot.nextChange(now)).toMillis() + SLOT_TICK_SLACK_MS)
        }
    }.distinctUntilChanged()

    private val aroundCard = combine(listening.stats, slotNow, playlists.observePlaylists()) { stats, slot, playlistList ->
        aroundNowCard(stats, slot, playlistList.associate { it.id to it.coverArt?.value })
    }

    private val momentCard = combine(listening.stats, listening.dismissedMoments) { stats, dismissed ->
        currentMoment(stats, dismissed, LocalDate.now())
    }

    private val rediscoverCard = combine(listening.stats, playlists.observePlaylists()) { stats, playlistList ->
        rediscoverCard(stats, playlistList)
    }

    val state: StateFlow<HomeUiState> = combine(
        playlists.observePlaylists(),
        albumSections,
        combine(refreshing, refreshFailed, hasNetwork, ::Triple),
        session.state,
        combine(releaseRow, aroundCard, momentCard, rediscoverCard, ::Personal),
    ) { playlistList, albumList, (isRefreshing, failed, online), sessionState, personal ->
        val (releases, around, moment, rediscover) = personal
        val login = sessionState as? SessionState.LoggedIn
        val sections = playlistList.groupBy { it.group }
            .toSortedMap(compareBy { it.ordinal })
            .map { (group, items) -> PlaylistSection(group, items.toImmutableList()) }
            .toImmutableList()
        HomeUiState(
            moment = moment,
            aroundNow = around,
            rediscover = rediscover,
            newReleases = releases,
            playlistSections = sections,
            albumSections = albumList,
            isRefreshing = isRefreshing,
            refreshFailed = online && failed == true,
            isLoadingFirstTime = sections.isEmpty() && albumList.isEmpty() && failed != true,
            username = login?.username,
            serverHost = login?.serverUrl?.let(::hostOf),
            // Without network the answer is known right away, whatever the last refresh said.
            serverReachable = if (!online) false else failed?.not(),
            noNetwork = !online,
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    init {
        refresh(userInitiated = false)
        // Back online: reload, so the status and the lists catch up without a pull.
        viewModelScope.launch {
            hasNetwork.drop(1).filter { it }.collect { refresh(userInitiated = false) }
        }
    }

    fun refresh(userInitiated: Boolean = true) {
        if (refreshing.value) return
        viewModelScope.launch {
            if (userInitiated) refreshing.value = true
            // The release feed is another server: its failures don't count as "server unreachable".
            launch { newReleases.refresh() }
            // Stats site (wrapped) is optional and separate too; the card just stays hidden without it.
            launch { if (listening.enabled.first()) listening.refresh() }
            val results = buildList {
                add(async { playlists.refreshPlaylists() })
                HOME_ALBUM_LISTS.forEach { add(async { albums.refreshAlbumList(it) }) }
            }.awaitAll()
            refreshFailed.value = results.any { it.isFailure }
            refreshing.value = false
        }
    }

    /** Play button on a playlist card: uses cached tracks, loads them first if there are none. */
    fun playPlaylist(id: PlaylistId) {
        viewModelScope.launch {
            var songs = playlists.observePlaylist(id).first()?.songs.orEmpty()
            if (songs.isEmpty()) {
                playlists.refreshPlaylist(id)
                songs = playlists.observePlaylist(id).first()?.songs.orEmpty()
            }
            if (songs.isNotEmpty()) playback.playSongs(songs, source = PlaySource(PlaySource.Kind.Playlist, id.value))
        }
    }

    /** Play on a milestone: its song first, then the artist's most played. Total plays / hours: that one song. */
    fun playMoment(moment: Milestone) {
        val ids = moment.songIds.ifEmpty { listOfNotNull(moment.song?.id) }
        if (ids.isEmpty()) return
        viewModelScope.launch {
            val songs = listening.songs(ids).getOrNull().orEmpty()
            if (songs.isNotEmpty()) playback.playSongs(songs, source = PlaySource(PlaySource.Kind.Home, "moment"))
        }
    }

    fun dismissMoment(moment: Milestone) {
        viewModelScope.launch { listening.dismissMoment(moment.id) }
    }

    /** The server playlist when the library has it (keeps its order), else the songs from the stats file. */
    fun playRediscover() {
        val card = state.value.rediscover ?: return
        val id = card.playlistId
        if (id != null) return playPlaylist(id)
        viewModelScope.launch {
            val songs = listening.songs(card.rediscover.songs.map { it.song.id }).getOrNull().orEmpty()
            if (songs.isNotEmpty()) playback.playSongs(songs, source = PlaySource(PlaySource.Kind.Home, "rediscover"))
        }
    }

    /** Play on the "Around now" card: a playlist as it is; for an artist the server's queue (this slot's songs first). */
    fun playAround(item: AroundItem) {
        when (val target = item.target) {
            is AroundTarget.OfPlaylist -> playPlaylist(target.id)
            is AroundTarget.OfArtist -> viewModelScope.launch {
                val songs = listening.songs(target.songs).getOrNull().orEmpty()
                if (songs.isNotEmpty()) playback.playSongs(songs, source = PlaySource(PlaySource.Kind.Home, "around_now"))
            }
        }
    }
}

private const val SLOT_TICK_SLACK_MS = 1_000L

/** How long a milestone stays on Home (the server sends a week's worth; this guards a stale file). */
private const val MOMENT_DAYS = 7L

private data class Personal(
    val releases: NewReleasesRow,
    val around: AroundNowCard?,
    val moment: Milestone?,
    val rediscover: RediscoverCard?,
)

/** The newest milestone of the last week that the user hasn't dismissed (the server sends them newest first). */
internal fun currentMoment(stats: ListeningStats?, dismissed: Set<String>, today: LocalDate): Milestone? =
    stats?.moments?.firstOrNull { it.id !in dismissed && !it.at.toLocalDate().isBefore(today.minusDays(MOMENT_DAYS - 1)) }

internal fun rediscoverCard(stats: ListeningStats?, playlistList: List<Playlist>): RediscoverCard? {
    val rediscover = stats?.rediscover?.takeIf { it.worthShowing } ?: return null
    val playlist = playlistList.firstOrNull { it.name.equals(rediscover.playlistName, ignoreCase = true) }
    return RediscoverCard(rediscover, playlist?.id, playlist?.coverArt?.value)
}

/**
 * The card for [slot]: its pick and the rest, or null when the slot has no habit (or the stats aren't loaded).
 * Playlist covers come from the playlist cache; artists use Navidrome's artist image ("ar-<id>").
 */
internal fun aroundNowCard(stats: ListeningStats?, slot: WeekSlot, playlistCovers: Map<PlaylistId, String?>): AroundNowCard? {
    val entry = stats?.aroundNow?.firstOrNull { it.slot == slot } ?: return null
    val pick = entry.pick ?: return null
    fun cover(item: AroundItem) = when (val t = item.target) {
        is AroundTarget.OfPlaylist -> playlistCovers[t.id]
        is AroundTarget.OfArtist -> "ar-${t.id.value}"
    }
    return AroundNowCard(
        slot = entry,
        pick = AroundEntry(pick, cover(pick)),
        also = entry.also.map { AroundEntry(it, cover(it)) }.toImmutableList(),
    )
}

/** "https://music.example.com:4533/navidrome" → "music.example.com". Plain string work: never fails, keeps any host. */
internal fun hostOf(serverUrl: String): String? =
    serverUrl.substringAfter("://").substringBefore('/').substringBefore('?').substringAfterLast('@')
        .let { if (it.startsWith("[")) it.substringBefore(']') + "]" else it.substringBefore(':') }
        .ifBlank { null }
