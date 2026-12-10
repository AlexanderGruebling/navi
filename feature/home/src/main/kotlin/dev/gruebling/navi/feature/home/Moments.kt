package dev.gruebling.navi.feature.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.gruebling.navi.core.model.Milestone
import dev.gruebling.navi.core.model.MilestoneKind
import dev.gruebling.navi.core.ui.component.AccentPlayButton
import dev.gruebling.navi.core.ui.component.MonoLabel
import dev.gruebling.navi.core.ui.component.ScreenPadding
import dev.gruebling.navi.core.ui.component.SectionHeader
import dev.gruebling.navi.core.ui.component.StatusDot
import dev.gruebling.navi.core.ui.image.CoverArt
import dev.gruebling.navi.core.ui.theme.NaviColors
import dev.gruebling.navi.core.ui.theme.NaviType
import java.text.NumberFormat
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.sqrt
import dev.gruebling.navi.core.ui.R as UiR

/**
 * The milestone card at the top of Home: a big dot-matrix number, one sentence, the artist's weeks as dots (the
 * milestone's week in red), and buttons to open the journey (or the stats) and to play. The cross dismisses it for good.
 */
@Composable
internal fun MomentCard(
    moment: Milestone,
    onOpen: (Milestone) -> Unit,
    onPlay: (Milestone) -> Unit,
    onDismiss: (Milestone) -> Unit,
) {
    val locale: Locale = LocalConfiguration.current.locales[0]
    val text = momentText(moment, locale)
    Column(
        Modifier
            .padding(start = ScreenPadding, end = ScreenPadding, top = 20.dp)
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(NaviColors.Surface1)
            .padding(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 16.dp)
            .testTag("home_moment"),
        // The kicker row is 44dp tall for the dismiss button's touch target; that's enough space already.
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatusDot()
            MonoLabel(text.kicker, Modifier.weight(1f))
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .clickable(role = Role.Button, onClick = { onDismiss(moment) })
                    .testTag("home_moment_dismiss"),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(UiR.drawable.ic_close),
                    stringResource(R.string.moment_cd_dismiss),
                    tint = NaviColors.TextSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Column(Modifier.padding(end = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text.big,
                        // Trimmed, so the dot-matrix digits sit right under the label row instead of below its line gap.
                        style = NaviType.dotTitle.copy(
                            fontSize = 52.sp,
                            lineHeight = 52.sp,
                            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
                        ),
                    )
                    MonoLabel(text.unit)
                }
                Text(
                    text.title,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(bottom = 2.dp),
                )
            }
            Text(text.line, style = MaterialTheme.typography.bodyMedium, color = NaviColors.TextSecondary)
            if (moment.weeks.size >= 2) WeekStrip(moment, locale)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                val opensArtist = moment.artist?.id != null
                Box(
                    Modifier
                        .height(44.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(NaviColors.Surface3)
                        .clickable(role = Role.Button, onClick = { onOpen(moment) })
                        .padding(horizontal = 18.dp)
                        .testTag("home_moment_open"),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        stringResource(if (opensArtist) R.string.moment_open_journey else R.string.moment_open_stats),
                        style = MaterialTheme.typography.titleSmall,
                    )
                }
                if (moment.songIds.isNotEmpty() || moment.song != null) {
                    AccentPlayButton(
                        onClick = { onPlay(moment) },
                        size = 44.dp,
                        contentDescription = stringResource(R.string.around_cd_play, text.playLabel),
                        modifier = Modifier.testTag("home_moment_play"),
                    )
                }
            }
        }
    }
}

/** The artist's plays per week: dot size by plays, empty weeks dark, the milestone's week red. */
@Composable
private fun WeekStrip(moment: Milestone, locale: Locale) {
    val max = (moment.weeks.maxOrNull() ?: 0).coerceAtLeast(1)
    val start = moment.weekStart
    val markWeek = start?.let {
        java.time.temporal.ChronoUnit.WEEKS.between(it, moment.at.toLocalDate().with(java.time.DayOfWeek.MONDAY)).toInt()
    } ?: moment.weeks.lastIndex
    // The first play's own date ("4 Jul"), not the Monday of its week.
    val from = (moment.firstDate?.takeIf { it.with(java.time.DayOfWeek.MONDAY) == start } ?: start)
        ?.format(DateTimeFormatter.ofPattern("d MMM", locale)).orEmpty()
    val description = stringResource(R.string.moment_cd_strip, from)
    Column(
        Modifier.clearAndSetSemantics { contentDescription = description },
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().height(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            moment.weeks.forEachIndexed { i, plays ->
                val size = if (plays == 0) 3.dp else (5 + 7 * sqrt(plays / max.toFloat())).roundToInt().dp
                val color = when {
                    i == markWeek -> MaterialTheme.colorScheme.primary
                    plays == 0 -> NaviColors.Surface3
                    else -> NaviColors.White
                }
                Box(Modifier.size(size).clip(CircleShape).background(color))
            }
        }
        Row(Modifier.fillMaxWidth()) {
            MonoLabel(from, Modifier.weight(1f))
            MonoLabel(stringResource(R.string.moment_strip_now))
        }
    }
}

private class MomentText(
    val kicker: String,
    val big: String,
    val unit: String,
    val title: String,
    val line: AnnotatedString,
    val playLabel: String,
)

/** "100th" / "100." — German ordinals are the number with a dot. */
private fun ordinal(n: Int, locale: Locale): String {
    val number = NumberFormat.getIntegerInstance(locale).format(n)
    if (locale.language == "de") return "$number."
    val suffix = if (n % 100 in 11..13) "th" else when (n % 10) { 1 -> "st"; 2 -> "nd"; 3 -> "rd"; else -> "th" }
    return number + suffix
}

/** [format] with [highlight] as its first argument, that part drawn in white. */
private fun highlighted(format: String, highlight: String): AnnotatedString = buildAnnotatedString {
    append(format)
    val start = format.indexOf(highlight)
    if (highlight.isNotEmpty() && start >= 0) addStyle(SpanStyle(color = NaviColors.White), start, start + highlight.length)
}

@Composable
private fun momentText(m: Milestone, locale: Locale): MomentText {
    val today = LocalDate.now()
    val day = m.at.toLocalDate()
    val time = m.at.toLocalTime().format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale))
    val whenText = when (day) {
        today -> stringResource(R.string.moment_when_today, time)
        today.minusDays(1) -> stringResource(R.string.moment_when_yesterday)
        else -> day.dayOfWeek.getDisplayName(TextStyle.FULL, locale)
    }
    val kind = stringResource(
        when (m.kind) {
            MilestoneKind.Comeback -> R.string.moment_kind_comeback
            MilestoneKind.Streak -> R.string.moment_kind_streak
            MilestoneKind.FastStart -> R.string.moment_kind_fast_start
            MilestoneKind.Anniversary -> R.string.moment_kind_anniversary
            else -> R.string.moment_kind_milestone
        },
    )
    val number = NumberFormat.getIntegerInstance(locale)
    val artist = m.artist?.name.orEmpty()
    val songTitle = m.song?.title.orEmpty()
    val songArtist = m.song?.artist.orEmpty()
    val dateFormat = DateTimeFormatter.ofPattern("d MMMM", locale)
    val (big, unit) = when (m.kind) {
        MilestoneKind.Hours -> number.format(m.value) to stringResource(R.string.moment_unit_hours)
        MilestoneKind.Comeback -> number.format(m.value) to stringResource(R.string.moment_unit_days_away)
        MilestoneKind.Streak -> number.format(m.value) to stringResource(R.string.moment_unit_weeks)
        MilestoneKind.FastStart -> "20" to stringResource(R.string.moment_unit_plays)
        MilestoneKind.Anniversary ->
            if (m.value >= 12) "1" to stringResource(R.string.moment_unit_year)
            else number.format(m.value) to stringResource(R.string.moment_unit_months)
        MilestoneKind.TotalPlays, MilestoneKind.ArtistPlays -> number.format(m.value) to stringResource(R.string.moment_unit_plays)
    }
    val title = when (m.kind) {
        MilestoneKind.TotalPlays -> stringResource(R.string.moment_title_total, ordinal(m.value, locale))
        MilestoneKind.Hours -> stringResource(R.string.moment_title_hours, m.value)
        MilestoneKind.ArtistPlays -> stringResource(R.string.moment_title_artist_plays, ordinal(m.value, locale), artist)
        MilestoneKind.Comeback ->
            if (m.artists.size > 1) pluralStringResource(R.plurals.moment_title_comebacks, m.artists.size, m.artists.size)
            else stringResource(R.string.moment_title_comeback, artist)
        MilestoneKind.Streak -> stringResource(R.string.moment_title_streak, artist, m.value)
        MilestoneKind.FastStart -> stringResource(R.string.moment_title_fast_start, artist)
        MilestoneKind.Anniversary -> stringResource(
            if (m.value >= 12) R.string.moment_title_year else R.string.moment_title_half_year,
            artist,
        )
    }
    val line = when (m.kind) {
        MilestoneKind.TotalPlays ->
            highlighted(stringResource(R.string.moment_line_total, songTitle, number.format(m.value), songArtist), songTitle)
        MilestoneKind.Hours -> highlighted(stringResource(R.string.moment_line_hours, songTitle, songArtist), songTitle)
        MilestoneKind.ArtistPlays -> {
            val first = m.firstTitle
            val days = m.days
            if (first != null && days != null && days > 0 && first != songTitle) {
                highlighted(stringResource(R.string.moment_line_artist_plays, songTitle, days, first), songTitle)
            } else {
                highlighted(stringResource(R.string.moment_line_artist_plays_short, songTitle), songTitle)
            }
        }
        MilestoneKind.Comeback ->
            if (m.artists.size > 1) {
                val names = m.artists.joinToString(", ") { it.name }
                highlighted(stringResource(R.string.moment_line_comebacks, names), names)
            } else if (m.firstTitle != null && m.firstTitle == songTitle && m.firstDate != null) {
                val month = m.firstDate!!.month.getDisplayName(TextStyle.FULL_STANDALONE, locale)
                highlighted(stringResource(R.string.moment_line_comeback_first, songTitle, month), songTitle)
            } else {
                highlighted(stringResource(R.string.moment_line_comeback, songTitle), songTitle)
            }
        MilestoneKind.Streak -> {
            val weeks = pluralStringResource(R.plurals.moment_weeks, m.value, m.value)
            highlighted(stringResource(R.string.moment_line_streak, weeks), weeks)
        }
        MilestoneKind.FastStart -> {
            val plays = "20"
            if (m.value == 0) highlighted(stringResource(R.string.moment_line_fast_start_same_day, plays), plays)
            else highlighted(stringResource(R.string.moment_line_fast_start, plays, m.value), plays)
        }
        MilestoneKind.Anniversary -> {
            val first = m.firstTitle.orEmpty()
            highlighted(stringResource(R.string.moment_line_anniversary, first, m.firstDate?.format(dateFormat).orEmpty()), first)
        }
    }
    val playLabel = if (m.kind == MilestoneKind.TotalPlays || m.kind == MilestoneKind.Hours || artist.isEmpty()) songTitle else artist
    return MomentText(stringResource(R.string.moment_kicker, kind, whenText), big, unit, title, line, playLabel)
}

/**
 * "From your past": the Rediscover playlist with its cover, how many songs, and one line per era ("JUNE  Johnny Cash").
 */
@Composable
internal fun RediscoverSection(card: RediscoverCard, onOpen: () -> Unit, onPlay: () -> Unit) {
    val locale: Locale = LocalConfiguration.current.locales[0]
    val r = card.rediscover
    Column {
        SectionHeader(stringResource(R.string.rediscover_title), label = stringResource(R.string.rediscover_label))
        Column(
            Modifier
                .padding(horizontal = ScreenPadding)
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.large)
                .background(NaviColors.Surface1)
                .clickable(enabled = card.playlistId != null, onClick = onOpen)
                .padding(16.dp)
                .testTag("home_rediscover"),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                CoverArt(card.coverArtId, 84.dp, Modifier.size(84.dp), contentDescription = null)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    MonoLabel(stringResource(R.string.rediscover_kind))
                    Text(r.playlistName, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        pluralStringResource(R.plurals.rediscover_songs, r.songs.size, r.songs.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = NaviColors.TextSecondary,
                    )
                }
                AccentPlayButton(
                    onClick = onPlay,
                    size = 52.dp,
                    contentDescription = stringResource(R.string.rediscover_cd_play, r.playlistName),
                    modifier = Modifier.testTag("home_rediscover_play"),
                )
            }
            if (r.eras.isNotEmpty()) {
                HorizontalDivider(color = NaviColors.Surface3)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    r.eras.take(MAX_ERAS).forEach { era ->
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            MonoLabel(era.month.month.getDisplayName(TextStyle.FULL_STANDALONE, locale), Modifier.width(80.dp))
                            Text(
                                era.artists.joinToString(", ") { it.name },
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

private const val MAX_ERAS = 4
