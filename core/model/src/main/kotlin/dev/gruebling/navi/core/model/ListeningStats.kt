package dev.gruebling.navi.core.model

/** Listening stats of the logged-in user (homelab `wrapped --app`), for the "You" tab. */
data class ListeningStats(
    val user: String,
    /** Local time the server computed them, e.g. "2026-11-30T20:48". */
    val generated: String,
    val periods: List<StatsPeriod>,
    /** Full URL of the user's Wrapped page; null until it exists. */
    val wrappedUrl: String?,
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
    /**
     * Plays per weekday and hour: 7 rows (Monday first) of 24, in the server's local time; null when the server
     * doesn't send them yet.
     */
    val weekHours: List<List<Int>>? = null,
) {
    /** Hour with the most plays, or null without plays. */
    val peakHour: Int? get() = hours.indices.maxByOrNull { hours[it] }?.takeIf { hours[it] > 0 }

    /** The busiest weekday (0 = Monday) and hour, or null without plays. */
    val peakSlot: Pair<Int, Int>? get() {
        val week = weekHours ?: return null
        var best: Pair<Int, Int>? = null
        var most = 0
        week.forEachIndexed { day, row ->
            row.forEachIndexed { hour, plays -> if (plays > most) { most = plays; best = day to hour } }
        }
        return best
    }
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
