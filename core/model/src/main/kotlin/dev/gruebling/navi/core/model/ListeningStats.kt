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
    /** Home's "Around now" habits; empty when the server sent none. */
    val aroundNow: List<AroundSlot> = emptyList(),
    /** Songs the user loved once and left alone; null when the server sent none. */
    val rediscover: Rediscover? = null,
    /** Milestones of the last 7 days, newest first: Home shows the first one the user hasn't dismissed. */
    val moments: List<Milestone> = emptyList(),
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

/** Part of the day for "Around now". Plays before 06:00 belong to the evening before. */
enum class DayPart(val key: String) {
    Morning("morning"),
    Afternoon("afternoon"),
    Evening("evening"),
    ;

    companion object {
        fun of(key: String): DayPart? = entries.firstOrNull { it.key == key }
    }
}

/** One of the week's 21 slots, e.g. Tuesday evening. [dayOfWeek] uses ISO numbering: 1 = Monday … 7 = Sunday. */
data class WeekSlot(val dayOfWeek: Int, val part: DayPart) {
    companion object {
        /** The slot a local time falls into: 06–12 morning, 12–17 afternoon, 17–06 evening (after midnight = the day before). */
        fun at(time: java.time.LocalDateTime): WeekSlot {
            val day = if (time.hour < 6) time.minusDays(1) else time
            val part = when (time.hour) {
                in 6..11 -> DayPart.Morning
                in 12..16 -> DayPart.Afternoon
                else -> DayPart.Evening
            }
            return WeekSlot(day.dayOfWeek.value, part)
        }

        /** When the slot after [time]'s slot starts. */
        fun nextChange(time: java.time.LocalDateTime): java.time.LocalDateTime {
            val date = time.toLocalDate()
            val boundary = listOf(6, 12, 17).firstOrNull { it > time.hour }
            return if (boundary != null) date.atTime(boundary, 0) else date.plusDays(1).atTime(6, 0)
        }
    }
}

/** What the user usually plays in [slot]: [pick] is the big one (null = nothing yet, the card stays hidden). */
data class AroundSlot(
    val slot: WeekSlot,
    val pick: AroundItem?,
    val also: List<AroundItem>,
)

sealed interface AroundTarget {
    data class OfPlaylist(val id: PlaylistId, val songCount: Int) : AroundTarget

    data class OfArtist(val id: ArtistId, val album: String?, val songs: List<SongId>) : AroundTarget
}

data class AroundItem(
    val target: AroundTarget,
    val name: String,
    /** Weeks with a play in this slot, of [weeks] weeks with any play in it. */
    val hits: Int,
    val weeks: Int,
    /** The slot's last few weeks with plays, oldest first: true = played this. */
    val pattern: List<Boolean>,
    val habit: Boolean,
    val lastWeek: Boolean,
    val goTo: Boolean,
)
