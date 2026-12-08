package dev.gruebling.navi.core.data.repository

import dev.gruebling.navi.core.data.mapping.toDomain
import dev.gruebling.navi.core.data.mapping.toEntity
import dev.gruebling.navi.core.data.session.AccountCache
import dev.gruebling.navi.core.data.util.suspendRunCatching
import dev.gruebling.navi.core.database.dao.SongDao
import dev.gruebling.navi.core.datastore.ListeningStatsStore
import dev.gruebling.navi.core.model.AlbumId
import dev.gruebling.navi.core.model.AroundItem
import dev.gruebling.navi.core.model.AroundSlot
import dev.gruebling.navi.core.model.AroundTarget
import dev.gruebling.navi.core.model.ArtistId
import dev.gruebling.navi.core.model.ArtistJourney
import dev.gruebling.navi.core.model.DayPart
import dev.gruebling.navi.core.model.Discovery
import dev.gruebling.navi.core.model.DiscoveryKeeper
import dev.gruebling.navi.core.model.DiscoverySource
import dev.gruebling.navi.core.model.DiscoveryWeek
import dev.gruebling.navi.core.model.JourneyEvent
import dev.gruebling.navi.core.model.JourneyShape
import dev.gruebling.navi.core.model.JourneySong
import dev.gruebling.navi.core.model.JourneySource
import dev.gruebling.navi.core.model.JourneyStart
import dev.gruebling.navi.core.model.ListeningStats
import dev.gruebling.navi.core.model.Milestone
import dev.gruebling.navi.core.model.MilestoneKind
import dev.gruebling.navi.core.model.NamedArtist
import dev.gruebling.navi.core.model.PlaylistId
import dev.gruebling.navi.core.model.Rediscover
import dev.gruebling.navi.core.model.RediscoverEra
import dev.gruebling.navi.core.model.RediscoverSong
import dev.gruebling.navi.core.model.Song
import dev.gruebling.navi.core.model.SongId
import dev.gruebling.navi.core.model.StatsArtist
import dev.gruebling.navi.core.model.StatsPeriod
import dev.gruebling.navi.core.model.StatsPeriodKind
import dev.gruebling.navi.core.model.StatsSong
import dev.gruebling.navi.core.model.WeekSlot
import dev.gruebling.navi.core.network.CredentialsSource
import dev.gruebling.navi.core.network.ListeningStatsApi
import dev.gruebling.navi.core.network.NotLoggedInException
import dev.gruebling.navi.core.network.SubsonicApi
import dev.gruebling.navi.core.network.model.AroundItemDto
import dev.gruebling.navi.core.network.model.ArtistJourneyDto
import dev.gruebling.navi.core.network.model.ArtistJourneysDto
import dev.gruebling.navi.core.network.model.DiscoveryDto
import dev.gruebling.navi.core.network.model.ListeningStatsDto
import dev.gruebling.navi.core.network.model.MilestoneDto
import dev.gruebling.navi.core.network.model.NamedArtistDto
import dev.gruebling.navi.core.network.model.RediscoverDto
import dev.gruebling.navi.core.network.ok
import java.net.URLEncoder
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

/**
 * The "You" tab's listening stats. The homelab computes them from Navidrome's play history (`wrapped --app`, hourly)
 * and serves one JSON file per user, so the app only downloads and maps it. The last answer is kept in memory for
 * the session; the server file is small and the tab refreshes it whenever it opens.
 */
@Singleton
class ListeningStatsRepository @Inject constructor(
    private val api: ListeningStatsApi,
    private val subsonic: SubsonicApi,
    private val songDao: SongDao,
    private val store: ListeningStatsStore,
    private val credentials: CredentialsSource,
    private val clock: Clock,
) : AccountCache {
    /** False when the user cleared the stats URL: the "You" tab is hidden then. */
    val enabled: Flow<Boolean> = store.siteUrl.map { it.isNotBlank() }.distinctUntilChanged()

    val siteUrl: Flow<String> = store.siteUrl

    private val latest = MutableStateFlow<ListeningStats?>(null)

    /** Last downloaded stats of this session, null before the first answer. */
    val stats: StateFlow<ListeningStats?> = latest.asStateFlow()

    /** Downloads the logged-in user's stats. Failures keep the last answer. */
    suspend fun refresh(): Result<ListeningStats> = suspendRunCatching {
        val (base, user) = site()
        val dto = api.stats("$base/app/${encoded(user)}.json")
        dto.toDomain(base).also { latest.value = it }
    }

    private val journeyLock = Mutex()
    private var journeys: Journeys? = null

    private class Journeys(val user: String, val fetched: Instant, val byArtist: Map<String, ArtistJourney>)

    /**
     * The user's journey with [artist] for its page; null when the user never played it. The server file holds
     * every played artist, so it is downloaded once and reused for [JOURNEYS_MAX_AGE]; a failed download falls
     * back to the last one.
     */
    suspend fun journey(artist: ArtistId): Result<ArtistJourney?> = suspendRunCatching {
        journeyLock.withLock {
            val (base, user) = site()
            val cached = journeys?.takeIf { it.user == user }
            if (cached == null || clock.now() - cached.fetched > JOURNEYS_MAX_AGE) {
                runCatching { api.artists("$base/app/${encoded(user)}-artists.json").toDomain() }
                    .onSuccess { journeys = Journeys(user, clock.now(), it) }
                    .onFailure { if (cached == null) throw it }
            }
            journeys?.byArtist?.get(artist.value)
        }
    }

    private suspend fun site(): Pair<String, String> {
        val base = store.siteUrl.first().trimEnd('/')
        check(base.isNotBlank()) { "Listening stats are turned off" }
        val user = credentials.current()?.username ?: throw NotLoggedInException()
        return base to user
    }

    private fun encoded(user: String) = URLEncoder.encode(user, "UTF-8").replace("+", "%20")

    /**
     * Playable songs for stats entries, in the given order: from the song cache where possible, the rest from the
     * server (a few at a time). Songs the server no longer has are left out.
     */
    suspend fun songs(ids: List<SongId>): Result<List<Song>> = suspendRunCatching {
        val wanted = ids.map { it.value }.distinct()
        val cached = songDao.getAll(wanted).associateBy { it.id }
        val missing = wanted.filter { it !in cached }
        val gate = Semaphore(FETCH_PARALLELISM)
        val fetched = coroutineScope {
            missing.map { id ->
                async { gate.withPermit { runCatching { subsonic.getSong(id).ok().song }.getOrNull() } }
            }.awaitAll().filterNotNull().map { it.toEntity() }
        }
        if (fetched.isNotEmpty()) songDao.upsert(fetched)
        val all = cached + fetched.associateBy { it.id }
        wanted.mapNotNull { all[it]?.toDomain() }
    }

    /** Ids of the logged-in user's dismissed Home milestones. */
    val dismissedMoments: Flow<Set<String>> = store.dismissedMoments.map { all ->
        val prefix = (credentials.current()?.username ?: return@map emptySet()) + "/"
        all.filter { it.startsWith(prefix) }.map { it.removePrefix(prefix) }.toSet()
    }

    suspend fun dismissMoment(id: String) {
        val user = credentials.current()?.username ?: return
        store.dismissMoment(user, id, latest.value?.moments.orEmpty().map { it.id }.toSet())
    }

    suspend fun setSiteUrl(url: String) {
        store.setSiteUrl(url)
        latest.value = null
        journeyLock.withLock { journeys = null }
    }

    /** Logout: the next account must not see this one's stats. */
    override suspend fun clear() {
        latest.value = null
        journeyLock.withLock { journeys = null }
    }

    private companion object {
        const val FETCH_PARALLELISM = 6
        val JOURNEYS_MAX_AGE = 30.minutes
    }
}

internal fun ListeningStatsDto.toDomain(base: String) = ListeningStats(
    user = user,
    generated = generated,
    periods = periods.mapNotNull { p ->
        val kind = StatsPeriodKind.of(p.key) ?: return@mapNotNull null
        StatsPeriod(
            kind = kind,
            from = p.from,
            to = p.to,
            plays = p.plays,
            minutes = p.minutes,
            songs = p.songs,
            artists = p.artists,
            activeDays = p.activeDays,
            topSongs = p.topSongs.map {
                StatsSong(SongId(it.id), it.title, it.artist, it.album, it.albumId?.let(::AlbumId), it.plays, it.minutes)
            },
            topArtists = p.topArtists.map {
                StatsArtist(it.id?.let(::ArtistId), it.name, it.plays, it.minutes, it.songs, it.topSong)
            },
            hours = List(24) { h -> p.hours.getOrElse(h) { 0 } },
            weekHours = p.weekHours?.takeIf { it.isNotEmpty() }?.let { week ->
                List(7) { d -> List(24) { h -> week.getOrNull(d)?.getOrNull(h) ?: 0 } }
            },
        )
    },
    wrappedUrl = wrapped?.let { "$base/${it.trimStart('/')}" },
    discovery = discovery?.toDomain()?.takeIf { it.weeks.isNotEmpty() },
    aroundNow = aroundNow?.slots.orEmpty().mapNotNull { s ->
        val part = DayPart.of(s.part) ?: return@mapNotNull null
        if (s.day !in 0..6) return@mapNotNull null
        AroundSlot(WeekSlot(s.day + 1, part), s.pick?.toDomain(), s.also.mapNotNull { it.toDomain() })
    },
    rediscover = rediscover?.let { runCatching { it.toDomain() }.getOrNull() },
    moments = moments.mapNotNull { it.toDomain() },
)

internal fun RediscoverDto.toDomain() = Rediscover(
    playlistName = playlist,
    quietDays = quietDays,
    songs = songs.map {
        RediscoverSong(
            song = StatsSong(SongId(it.id), it.title, it.artist, it.album, it.albumId?.let(::AlbumId), it.plays, 0),
            last = LocalDate.parse(it.last),
            quietDays = it.quietDays,
            era = YearMonth.parse(it.era),
        )
    },
    eras = eras.map { e ->
        RediscoverEra(YearMonth.parse(e.month), e.artists.map { it.toDomain() }, e.songs, e.quietMin, e.quietMax)
    },
    artists = artists,
)

private fun NamedArtistDto.toDomain() = NamedArtist(id?.let(::ArtistId), name)

/** Unknown kinds and unreadable dates are left out (null), so a newer server can add kinds. */
internal fun MilestoneDto.toDomain(): Milestone? = runCatching {
    Milestone(
        id = id,
        kind = MilestoneKind.of(kind) ?: return null,
        value = value,
        at = LocalDateTime.parse(at),
        song = song?.let { StatsSong(SongId(it.id), it.title, it.artist, it.album, it.albumId?.let(::AlbumId), 0, 0) },
        artist = artist?.toDomain(),
        artists = artists.map { it.toDomain() },
        firstDate = first?.date?.takeIf { it.isNotBlank() }?.let(LocalDate::parse),
        firstTitle = first?.title?.ifBlank { null },
        days = days,
        weeks = weeks,
        weekStart = weekStart?.let(LocalDate::parse)?.plusWeeks(weeksOffset.toLong()),
        songIds = songIds.map(::SongId),
    )
}.getOrNull()

internal fun DiscoveryDto.toDomain() = Discovery(
    finalAfterDays = finalAfterDays,
    sources = sources.map { DiscoverySource(it.source, it.weeks, it.songs, it.kept, it.hitRate, it.pendingWeeks) },
    weeks = weeks.map { DiscoveryWeek(it.week, it.source, it.final, it.songs, it.kept, it.tried, it.skipped) },
    keepers = keepers.map {
        DiscoveryKeeper(
            song = StatsSong(SongId(it.id), it.title, it.artist, it.album, it.albumId?.let(::AlbumId), it.plays, 0),
            week = it.week,
            why = it.why,
        )
    },
)

/** Entries with dates the app can't read are left out rather than failing the whole file. */
internal fun ArtistJourneysDto.toDomain(): Map<String, ArtistJourney> =
    artists.mapNotNull { (id, a) -> runCatching { id to a.toDomain() }.getOrNull() }.toMap()

private fun ArtistJourneyDto.toDomain(): ArtistJourney {
    val first = requireNotNull(first)
    return ArtistJourney(
        name = name,
        plays = plays,
        minutes = minutes,
        start = JourneyStart(
            source = when (first.source) {
                "before_history" -> JourneySource.BeforeHistory
                "weekly_discovery" -> JourneySource.WeeklyDiscovery
                "fm4" -> JourneySource.Fm4
                "getit" -> JourneySource.GetIt
                else -> JourneySource.Library
            },
            date = LocalDate.parse(first.date),
            songId = SongId(first.songId),
            title = first.title,
            album = first.album,
            week = first.week?.let(LocalDate::parse),
            requested = first.requested?.let(LocalDate::parse),
        ),
        event = event?.takeIf { it.kind == "getit" }?.let {
            JourneyEvent(it.album, it.albumId?.let(::AlbumId), LocalDate.parse(it.date))
        },
        weekStart = LocalDate.parse(weekStart),
        weeks = weeks,
        shape = when (shape) {
            "recent_binge" -> JourneyShape.RecentBinge
            "faded" -> JourneyShape.Faded
            "steady" -> JourneyShape.Steady
            "keeps_coming_back" -> JourneyShape.KeepsComingBack
            else -> null
        },
        lastPlayed = LocalDate.parse(last),
        rankMonth = rankMonth,
        rankYear = rankYear,
        songsHeard = songsHeard,
        songsInLibrary = songsTotal,
        loved = loved,
        topSongs = topSongs.map { JourneySong(SongId(it.id), it.title, it.album, it.albumId?.let(::AlbumId), it.plays) },
        milestones = milestones.mapNotNull { it.toDomain() },
    )
}

private fun AroundItemDto.toDomain(): AroundItem? {
    val target = when (kind) {
        "playlist" -> AroundTarget.OfPlaylist(PlaylistId(id), songs ?: 0)
        "artist" -> AroundTarget.OfArtist(ArtistId(id), album?.ifBlank { null }, songIds.map(::SongId))
        else -> return null
    }
    return AroundItem(target, name, hits, weeks, pattern.map { it != 0 }, habit, lastWeek, goTo)
}
