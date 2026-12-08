package dev.gruebling.navi.core.model

/** Listening stats of the logged-in user (homelab `wrapped --app`), for the "You" tab. */
data class ListeningStats(
    val user: String,
    /** Local time the server computed them, e.g. "2026-11-30T20:48". */
    val generated: String,
    val periods: List<StatsPeriod>,
    /** Full URL of the user's Wrapped page; null until it exists. */
    val wrappedUrl: String?,
    /** Weekly Discovery scorecard; null when the user has no Weekly Discovery weeks (or an older server). */
    val discovery: Discovery? = null,
) {
    fun period(kind: StatsPeriodKind): StatsPeriod? = periods.firstOrNull { it.kind == kind }
}

enum class StatsPeriodKind(val key: String) {
    Month("month"),
    Last30Days("30d"),
    Year("year"),
    ;

    companion object {
        fun of(key: String): StatsPeriodKind? = entries.firstOrNull { it.key == key }
    }
}

data class StatsPeriod(
    val kind: StatsPeriodKind,
    /** ISO dates, both inclusive. */
    val from: String,
    val to: String,
    val plays: Int,
    val minutes: Int,
    val songs: Int,
    val artists: Int,
    val activeDays: Int,
    val topSongs: List<StatsSong>,
    val topArtists: List<StatsArtist>,
    /** Plays per hour of day, always 24 entries. */
    val hours: List<Int>,
) {
    /** Hour with the most plays, or null without plays. */
    val peakHour: Int? get() = hours.indices.maxByOrNull { hours[it] }?.takeIf { hours[it] > 0 }
}

data class StatsSong(
    val id: SongId,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: AlbumId?,
    val plays: Int,
    val minutes: Int,
)

data class StatsArtist(
    val id: ArtistId?,
    val name: String,
    val plays: Int,
    val minutes: Int,
    val songs: Int,
    val topSong: String?,
)

/**
 * Which Weekly Discovery picks stuck (homelab `wrapped --app`, "discovery"). A pick is kept when the user loved it,
 * put it in an own playlist, played it after its week, or replayed it more than the week's typical song. A week's
 * numbers are final [finalAfterDays] after it arrived; [sources] only sum final weeks.
 */
data class Discovery(
    val finalAfterDays: Int,
    val sources: List<DiscoverySource>,
    /** Newest first. */
    val weeks: List<DiscoveryWeek>,
    /** Newest week first. */
    val keepers: List<DiscoveryKeeper>,
)

data class DiscoverySource(
    /** "lastfm", "deezer", … */
    val source: String,
    /** Final weeks only. */
    val weeks: Int,
    val songs: Int,
    val kept: Int,
    /** kept / songs of the final weeks; null before the first final week. */
    val hitRate: Double?,
    val pendingWeeks: Int,
)

data class DiscoveryWeek(
    /** ISO date the week's playlist arrived. */
    val week: String,
    val source: String,
    val final: Boolean,
    val songs: Int,
    val kept: Int,
    val tried: Int,
    val skipped: Int,
)

data class DiscoveryKeeper(
    val song: StatsSong,
    val week: String,
    /** "loved", "playlist", "after_week", "repeat". */
    val why: List<String>,
)
