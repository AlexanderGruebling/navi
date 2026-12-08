package dev.gruebling.navi.feature.detail

import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.gruebling.navi.core.model.ArtistJourney
import dev.gruebling.navi.core.model.JourneyShape
import dev.gruebling.navi.core.model.JourneySong
import dev.gruebling.navi.core.model.Milestone
import dev.gruebling.navi.core.model.MilestoneKind
import dev.gruebling.navi.core.model.JourneySource
import dev.gruebling.navi.core.ui.component.AccentPlayButton
import dev.gruebling.navi.core.ui.component.MonoLabel
import dev.gruebling.navi.core.ui.image.CoverArt
import dev.gruebling.navi.core.ui.theme.NaviColors
import dev.gruebling.navi.core.ui.theme.NaviType
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.time.temporal.IsoFields
import java.util.Locale
import kotlin.math.sqrt
import dev.gruebling.navi.core.ui.R as UiR

/*
 * "Your journey" on the artist page (design: claude.ai artifact "Dotwave – Your journey"). The data comes from the
 * homelab's play history, so all dates are the server's (Europe/Vienna) calendar days.
 *
 * Red marks state only: the busiest week, a #1 rank, the first of the user's top songs and the play button.
 */

/** Full journey from [ArtistJourney.STORY_AT] plays: how it started, weekly plays, numbers. */
@Composable
internal fun JourneySection(journey: ArtistJourney, today: LocalDate = LocalDate.now()) {
    val locale = currentLocale()
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Text(
                stringResource(R.string.journey_title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
            )
            MonoLabel(
                if (journey.start.source == JourneySource.BeforeHistory) {
                    stringResource(R.string.journey_before_history)
                } else {
                    stringResource(R.string.journey_since, journey.start.date.format(pattern(locale, "MMMyyyy")))
                },
                color = NaviColors.TextTertiary,
            )
        }
        Card {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MonoLabel(stringResource(R.string.journey_how_it_started), Modifier.weight(1f))
                SourceChip(journey)
            }
            Text(startSentence(journey, locale), style = SentenceStyle, color = NaviColors.TextSecondary)
            journey.event?.let { event ->
                HorizontalDivider(color = NaviColors.Surface3)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        Modifier.size(32.dp).clip(CircleShape).background(NaviColors.Surface3),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(painterResource(UiR.drawable.ic_download), null, Modifier.size(16.dp))
                    }
                    Text(
                        highlighted(stringResource(R.string.journey_event_getit, Marker), event.album),
                        style = MaterialTheme.typography.bodyMedium,
                        color = NaviColors.TextSecondary,
                    )
                }
            }
        }
        Card(spacing = 16.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.journey_plays_over_time),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                journey.shape?.let { MonoLabel(stringResource(it.label), color = NaviColors.White) }
            }
            WeekStrip(journey, locale)
        }
        if (journey.milestones.isNotEmpty()) Milestones(journey.milestones, today, locale)
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val rank = journey.rankMonth ?: journey.rankYear
            Tile(number(journey.plays, locale), stringResource(R.string.journey_plays), Modifier.weight(1f))
            Tile(number(journey.minutes, locale), stringResource(R.string.journey_minutes), Modifier.weight(1f))
            Tile(
                rank?.let { "#$it" } ?: "–",
                stringResource(if (journey.rankMonth != null) R.string.journey_this_month else R.string.journey_this_year),
                Modifier.weight(1f),
                color = if (rank == 1) MaterialTheme.colorScheme.primary else NaviColors.White,
            )
        }
        if (journey.songsInLibrary > 0) SongsHeard(journey.songsHeard, journey.songsInLibrary)
        Row(Modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tile(lastPlayed(journey.lastPlayed, today, locale), stringResource(R.string.journey_last_played), Modifier.weight(1f), small = true)
            Tile(number(journey.loved, locale), stringResource(R.string.journey_loved), Modifier.weight(1f))
        }
    }
}

/** Under [ArtistJourney.STORY_AT] plays: the source sentence and dots filling up towards the full story. */
@Composable
internal fun JourneyCompact(journey: ArtistJourney) {
    val locale = currentLocale()
    Card(Modifier.padding(top = 16.dp), spacing = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.journey_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            SourceChip(journey)
        }
        Text(startSentence(journey, locale), style = SentenceStyle, color = NaviColors.TextSecondary)
        HorizontalDivider(color = NaviColors.Surface3)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(ArtistJourney.STORY_AT) { i ->
                    Box(
                        Modifier.size(10.dp).clip(CircleShape)
                            .background(if (i < journey.plays) NaviColors.White else NaviColors.Surface3),
                    )
                }
            }
            MonoLabel(
                pluralStringResource(
                    R.plurals.journey_compact_progress, journey.plays, journey.plays, ArtistJourney.STORY_AT,
                ),
            )
        }
    }
}

/** "Your most played": the user's top songs of this artist with play counts; tapping one plays from there. */
@Composable
internal fun JourneyTopSongs(
    journey: ArtistJourney,
    starting: Int?,
    currentSongId: String?,
    onPlay: (Int?) -> Unit,
) {
    val songs = journey.topSongs.take(TOP_SONGS)
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.journey_most_played), style = MaterialTheme.typography.titleLarge)
                MonoLabel(
                    stringResource(R.string.journey_top_note, songs.size, maxOf(journey.songsHeard, journey.topSongs.size)),
                    color = NaviColors.TextTertiary,
                )
            }
            AccentPlayButton(
                onClick = { onPlay(null) },
                busy = starting == -1,
                contentDescription = stringResource(R.string.journey_play_most_played),
            )
        }
        songs.forEachIndexed { index, song ->
            JourneySongRow(index, song, busy = starting == index, isCurrent = song.id.value == currentSongId) {
                onPlay(index)
            }
        }
    }
}

@Composable
private fun JourneySongRow(index: Int, song: JourneySong, busy: Boolean, isCurrent: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clip(MaterialTheme.shapes.small)
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            "${index + 1}",
            style = NaviType.dotNumber,
            color = if (index == 0) MaterialTheme.colorScheme.primary else NaviColors.White,
            modifier = Modifier.width(22.dp),
            maxLines = 1,
        )
        CoverArt(song.id.value, 48.dp, Modifier.size(48.dp))
        Column(Modifier.weight(1f)) {
            Text(
                song.title,
                style = MaterialTheme.typography.bodyLarge,
                color = if (isCurrent) MaterialTheme.colorScheme.primary else NaviColors.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                song.album,
                style = MaterialTheme.typography.bodySmall,
                color = NaviColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (busy) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
        } else {
            MonoLabel(pluralStringResource(R.plurals.journey_plays_count, song.plays, song.plays))
        }
    }
}

// ---- pieces ---------------------------------------------------------------------------------------------------

@Composable
private fun Card(
    modifier: Modifier = Modifier,
    spacing: Dp = 12.dp,
    content: @Composable () -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(CardShape)
            .background(NaviColors.Surface1)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(spacing),
    ) { content() }
}

@Composable
private fun SourceChip(journey: ArtistJourney) {
    val start = journey.start
    val text = when (start.source) {
        JourneySource.BeforeHistory -> stringResource(R.string.journey_chip_before_history)
        JourneySource.Library -> stringResource(R.string.journey_chip_library)
        JourneySource.WeeklyDiscovery -> stringResource(
            R.string.journey_chip_weekly_discovery,
            (start.week ?: start.date).get(IsoFields.WEEK_OF_WEEK_BASED_YEAR),
        )
        JourneySource.Fm4 -> stringResource(R.string.journey_chip_fm4)
        JourneySource.GetIt -> stringResource(R.string.journey_chip_getit)
    }
    Text(
        text.uppercase(),
        style = NaviType.monoTiny,
        color = NaviColors.White,
        maxLines = 1,
        modifier = Modifier
            .padding(start = 8.dp)
            .border(1.dp, NaviColors.Outline, RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

@Composable
private fun startSentence(journey: ArtistJourney, locale: Locale): AnnotatedString {
    val start = journey.start
    val song = stringResource(R.string.journey_quote, start.title)
    val dayMonth = start.date.format(pattern(locale, "dMMMM"))
    return when (start.source) {
        JourneySource.BeforeHistory ->
            highlighted(stringResource(R.string.journey_start_before_history, Marker, start.album, dayMonth), song)
        JourneySource.Library -> highlighted(
            stringResource(R.string.journey_start_library, Marker, start.date.format(pattern(locale, "dMMMMyyyy")), start.album),
            song,
        )
        JourneySource.WeeklyDiscovery -> highlighted(
            stringResource(R.string.journey_start_weekly_discovery, Marker, (start.week ?: start.date).format(pattern(locale, "dMMMM"))),
            song,
        )
        JourneySource.Fm4 -> highlighted(stringResource(R.string.journey_start_fm4, Marker, dayMonth), song)
        JourneySource.GetIt -> highlighted(
            stringResource(R.string.journey_start_getit, Marker, (start.requested ?: start.date).format(pattern(locale, "dMMMM"))),
            start.album,
        )
    }
}

/**
 * One dot per week since the first play (two weeks per dot past [MAX_COLUMNS]), all the same size: the shade runs
 * from dim grey to white with the plays (square root, so one play still shows next to a binge), empty weeks stay in
 * the surface grey and the busiest week (the latest, on a tie) is red.
 */
@Composable
private fun WeekStrip(journey: ArtistJourney, locale: Locale) {
    val accent = MaterialTheme.colorScheme.primary
    val perColumn = if (journey.weeks.size > MAX_COLUMNS) 2 else 1
    val columns = remember(journey.weeks, perColumn) { journey.weeks.chunked(perColumn) { it.sum() } }
    val max = columns.max().coerceAtLeast(1)
    val peak = columns.lastIndexOf(max)
    val dateOf = { i: Int -> journey.weekStart.plusWeeks((i * perColumn).toLong()) }
    val dayMonth = pattern(locale, "dMMM")
    val month = pattern(locale, "MMM")
    val labels = columns.indices.mapNotNull { i ->
        val day = dateOf(i).plusDays(3) // the week's Thursday decides its month, as in ISO weeks
        when {
            i == 0 -> i to journey.start.date.format(dayMonth).mono()
            i == columns.lastIndex && columns.size > 3 -> i to stringResource(R.string.journey_now).uppercase()
            i >= 5 && i <= columns.size - 4 && day.month != dateOf(i - 1).plusDays(3).month -> i to day.format(month).mono()
            else -> null
        }
    }
    val peakDate = dateOf(peak).format(dayMonth).mono()
    val marked = remember(journey, perColumn) { journey.milestoneWeeks.map { it / perColumn }.toSet() }
    val description = stringResource(
        R.string.journey_strip_description, journey.start.date.format(dayMonth), peakDate, max,
    )
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Canvas(Modifier.fillMaxWidth().height(if (marked.isEmpty()) 10.dp else 18.dp).semantics { contentDescription = description }) {
            val step = size.width / columns.size
            val r = minOf(4.dp.toPx(), step * 0.4f)
            // A milestone in that week: a small red mark under its dot (the dot's own red stays the peak).
            marked.forEach { i ->
                drawCircle(accent, minOf(1.5.dp.toPx(), r), Offset(step * (i + 0.5f), size.height - 1.5.dp.toPx()))
            }
            columns.forEachIndexed { i, plays ->
                val color = when {
                    i == peak -> accent
                    plays == 0 -> NaviColors.Surface3
                    else -> lerp(DimDot, NaviColors.White, sqrt(plays / max.toFloat()))
                }
                drawCircle(color, r, Offset(step * (i + 0.5f), 5.dp.toPx()))
            }
        }
        // Labels start at their column's dot (the last one ends at the right edge) and skip any that would overlap.
        Layout(
            content = { labels.forEach { (_, text) -> MonoLabel(text, color = NaviColors.TextTertiary) } },
            modifier = Modifier.fillMaxWidth(),
        ) { measurables, constraints ->
            val placeables = measurables.map { it.measure(constraints.copy(minWidth = 0)) }
            val step = constraints.maxWidth / columns.size.toFloat()
            val gap = 8.dp.roundToPx()
            var end = Int.MIN_VALUE
            val xs = placeables.mapIndexed { n, p ->
                val i = labels[n].first
                val x = when {
                    i == 0 -> 0
                    i == columns.lastIndex -> constraints.maxWidth - p.width
                    else -> (step * (i + 0.5f) - 4.dp.toPx()).toInt()
                }.coerceIn(0, (constraints.maxWidth - p.width).coerceAtLeast(0))
                if (x >= end + gap) x.also { end = x + p.width } else null
            }
            layout(constraints.maxWidth, placeables.maxOfOrNull { it.height } ?: 0) {
                placeables.forEachIndexed { n, p -> xs[n]?.let { p.placeRelative(it, 0) } }
            }
        }
        HorizontalDivider(color = NaviColors.Surface3, modifier = Modifier.padding(top = 4.dp))
        Row {
            Row(Modifier.weight(1f)) {
                MonoLabel(stringResource(R.string.journey_peak, max), color = accent)
                MonoLabel(" · " + stringResource(R.string.journey_week_of, peakDate), color = NaviColors.TextTertiary)
            }
            MonoLabel(
                pluralStringResource(R.plurals.journey_weeks, journey.weeks.size, journey.weeks.size),
                color = NaviColors.TextTertiary,
            )
        }
    }
}

/** "53 of 58 songs heard": one dot per song of the artist in the library, white when heard. */
@Composable
private fun SongsHeard(heard: Int, total: Int) {
    Column(
        Modifier.fillMaxWidth().clip(CardShape).background(NaviColors.Surface1).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text("$heard", style = NaviType.dotNumber.copy(fontSize = 28.sp, lineHeight = 30.sp))
            Text(
                " " + stringResource(R.string.journey_songs_heard, total),
                style = MaterialTheme.typography.bodyMedium,
                color = NaviColors.TextSecondary,
                modifier = Modifier.weight(1f).padding(bottom = 2.dp),
            )
            MonoLabel(stringResource(R.string.journey_in_library))
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val dot = 7.dp
            val gap = 4.dp
            val perRow = ((maxWidth + gap) / (dot + gap)).toInt().coerceAtLeast(1)
            val rows = (total + perRow - 1) / perRow
            Canvas(Modifier.fillMaxWidth().height(dot * rows + gap * (rows - 1))) {
                val pitch = (dot + gap).toPx()
                val r = dot.toPx() / 2
                for (i in 0 until total) {
                    drawCircle(
                        if (i < heard) NaviColors.White else NaviColors.Surface3,
                        r,
                        Offset((i % perRow) * pitch + r, (i / perRow) * pitch + r),
                    )
                }
            }
        }
    }
}

@Composable
private fun Tile(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    color: Color = NaviColors.White,
    small: Boolean = false,
) {
    Column(
        modifier.fillMaxHeight().clip(CardShape).background(NaviColors.Surface1).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.Bottom),
    ) {
        Text(
            value,
            style = NaviType.dotNumber.copy(
                fontSize = if (small) 22.sp else 30.sp,
                lineHeight = if (small) 30.sp else 32.sp,
            ),
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        MonoLabel(label)
    }
}

// ---- formatting ---------------------------------------------------------------------------------------------

private val JourneyShape.label: Int
    get() = when (this) {
        JourneyShape.RecentBinge -> R.string.journey_shape_recent_binge
        JourneyShape.Faded -> R.string.journey_shape_faded
        JourneyShape.Steady -> R.string.journey_shape_steady
        JourneyShape.KeepsComingBack -> R.string.journey_shape_keeps_coming_back
    }

@Composable
private fun lastPlayed(day: LocalDate, today: LocalDate, locale: Locale): String {
    val days = ChronoUnit.DAYS.between(day, today).toInt()
    return when {
        days <= 0 -> stringResource(R.string.journey_today)
        days == 1 -> stringResource(R.string.journey_yesterday)
        days < 14 -> pluralStringResource(R.plurals.journey_days_ago, days, days)
        days < 60 -> pluralStringResource(R.plurals.journey_weeks_ago, days / 7, days / 7)
        else -> day.format(pattern(locale, "dMMM")).mono()
    }.uppercase()
}

@Composable
private fun currentLocale(): Locale = LocalConfiguration.current.locales[0]

private fun pattern(locale: Locale, skeleton: String): DateTimeFormatter =
    DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale)

/** Short dates for mono labels: "4 JUL", "4. JULI" → "4 JULI" (abbreviation dots dropped). */
private fun String.mono() = replace(".", "").replace(Regex("\\s+"), " ").trim().uppercase()

private fun number(n: Int, locale: Locale) = java.text.NumberFormat.getIntegerInstance(locale).format(n).replace(' ', ' ')
    .replace(' ', ' ')

/** [text] with [Marker] replaced by [highlight] in white; the rest takes the caller's (grey) color. */
private fun highlighted(text: String, highlight: String): AnnotatedString = buildAnnotatedString {
    val at = text.indexOf(Marker)
    if (at < 0) {
        append(text)
        return@buildAnnotatedString
    }
    append(text.substring(0, at))
    withStyle(SpanStyle(color = NaviColors.White)) { append(highlight) }
    append(text.substring(at + Marker.length))
}

/** Placeholder for the highlighted part of a sentence (a private-use character no string contains). */
private const val Marker = ""

private val CardShape = RoundedCornerShape(24.dp)
private val SentenceStyle @Composable get() = MaterialTheme.typography.bodyLarge.copy(fontSize = 18.sp, lineHeight = 25.sp)

/** Shade for a week with a single play next to the busiest one: clearly brighter than an empty week. */
private val DimDot = Color(0xFF555555)
private const val MAX_COLUMNS = 40
private const val TOP_SONGS = 5

/** "Milestones": what happened with this artist, newest first; the last week's in white with a red dot. */
@Composable
private fun Milestones(milestones: List<Milestone>, today: LocalDate, locale: Locale) {
    val dayMonth = pattern(locale, "dMMM")
    Card(spacing = 0.dp) {
        Row(Modifier.padding(bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.milestones_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            MonoLabel(stringResource(R.string.milestones_newest_first), color = NaviColors.TextTertiary)
        }
        milestones.take(MAX_MILESTONES).forEachIndexed { i, m ->
            if (i > 0) HorizontalDivider(color = NaviColors.Surface3)
            val day = m.at.toLocalDate()
            val fresh = !day.isBefore(today.minusDays(6))
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                MonoLabel(
                    when (day) {
                        today -> stringResource(R.string.journey_today)
                        today.minusDays(1) -> stringResource(R.string.journey_yesterday)
                        else -> day.format(dayMonth).mono()
                    },
                    Modifier.width(72.dp),
                    color = if (fresh) NaviColors.White else NaviColors.TextTertiary,
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(milestoneTitle(m, locale), style = MaterialTheme.typography.titleSmall)
                    milestoneSub(m, locale)?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = NaviColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (fresh) Box(Modifier.size(8.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary))
            }
        }
    }
}

@Composable
private fun milestoneTitle(m: Milestone, locale: Locale): String = when (m.kind) {
    MilestoneKind.ArtistPlays -> stringResource(R.string.milestone_plays, number(m.value, locale))
    MilestoneKind.Comeback -> pluralStringResource(R.plurals.milestone_back_after, m.value, m.value)
    MilestoneKind.Streak -> pluralStringResource(R.plurals.milestone_streak, m.value, m.value)
    MilestoneKind.FastStart ->
        if (m.value == 0) stringResource(R.string.milestone_fast_same_day)
        else pluralStringResource(R.plurals.milestone_fast, m.value, m.value)
    MilestoneKind.Anniversary ->
        if (m.value >= 12) stringResource(R.string.milestone_year) else stringResource(R.string.milestone_half_year)
    MilestoneKind.TotalPlays, MilestoneKind.Hours -> number(m.value, locale)
}

@Composable
private fun milestoneSub(m: Milestone, locale: Locale): String? {
    val song = m.song?.title
    return when (m.kind) {
        MilestoneKind.Comeback -> song?.let { stringResource(R.string.milestone_with, it) }
        MilestoneKind.Streak -> null
        MilestoneKind.Anniversary -> m.firstTitle?.let { stringResource(R.string.milestone_started_with, it) }
        else -> song
    }
}

private const val MAX_MILESTONES = 8
