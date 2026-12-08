package dev.gruebling.navi.feature.you

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.em
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.withStyle
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.text.format.DateFormat
import dev.gruebling.navi.core.model.Discovery
import dev.gruebling.navi.core.model.DiscoveryWeek
import dev.gruebling.navi.core.model.StatsArtist
import dev.gruebling.navi.core.model.StatsPeriod
import dev.gruebling.navi.core.model.StatsPeriodKind
import dev.gruebling.navi.core.model.StatsSong
import dev.gruebling.navi.core.ui.component.AccentPlayButton
import dev.gruebling.navi.core.ui.component.MonoLabel
import dev.gruebling.navi.core.ui.component.NaviChip
import dev.gruebling.navi.core.ui.component.ScreenPadding
import dev.gruebling.navi.core.ui.component.ScreenTitle
import dev.gruebling.navi.core.ui.component.SectionHeader
import dev.gruebling.navi.core.ui.component.StatusLabel
import dev.gruebling.navi.core.ui.image.CoverArt
import dev.gruebling.navi.core.ui.theme.NaviColors
import dev.gruebling.navi.core.ui.theme.NaviType
import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import dev.gruebling.navi.core.ui.R as UiR

@Composable
fun YouScreen(
    onOpenArtist: (String) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    viewModel: YouViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    YouContent(
        state = state,
        onRefresh = viewModel::refresh,
        onSelectPeriod = viewModel::selectPeriod,
        onPlay = viewModel::play,
        onPlayKeeper = viewModel::playKeepers,
        onOpenArtist = onOpenArtist,
        onOpenPlaylist = onOpenPlaylist,
    )
}

@Composable
internal fun YouContent(
    state: YouUiState,
    onRefresh: () -> Unit,
    onSelectPeriod: (StatsPeriodKind) -> Unit,
    onPlay: (Int?) -> Unit,
    onPlayKeeper: (Int?) -> Unit,
    onOpenArtist: (String) -> Unit,
    onOpenPlaylist: (String) -> Unit,
) {
    PullToRefreshBox(isRefreshing = state.refreshing && state.stats != null, onRefresh = onRefresh, modifier = Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize()) {
            item(key = "title") { ScreenTitle(stringResource(R.string.you_title)) }
            val stats = state.stats
            when {
                !state.enabled -> item(key = "off") { Note(stringResource(R.string.you_off)) }
                stats == null && state.refreshing -> item(key = "loading") {
                    Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.dp)
                    }
                }
                stats == null -> item(key = "failed") { Note(stringResource(R.string.you_failed)) }
                else -> {
                    item(key = "periods") { PeriodChips(state.period, stats.periods.map { it.kind }, onSelectPeriod) }
                    if (state.failed) item(key = "stale") { Note(stringResource(R.string.you_failed)) }
                    val period = state.current
                    if (period == null || period.plays == 0) {
                        item(key = "empty") { Note(stringResource(R.string.you_empty)) }
                    } else {
                        periodSections(period, state, onPlay, onOpenArtist)
                    }
                    stats.discovery?.let { discoverySection(it, state, onPlayKeeper) }
                    extras(state, onOpenPlaylist)
                    item(key = "updated") {
                        MonoLabel(
                            stringResource(R.string.you_updated, stats.generated.substringAfter('T')),
                            modifier = Modifier.padding(horizontal = ScreenPadding, vertical = 24.dp),
                            color = NaviColors.TextTertiary,
                        )
                    }
                }
            }
        }
    }
}

private fun LazyListScope.periodSections(
    period: StatsPeriod,
    state: YouUiState,
    onPlay: (Int?) -> Unit,
    onOpenArtist: (String) -> Unit,
) {
    item(key = "hero-${period.kind}") { Hero(period) }
    period.weekHours?.let { week ->
        val peak = period.peakSlot
        item(key = "clock-header") {
            SectionHeader(
                stringResource(R.string.you_clock),
                label = peak?.let { (day, hour) -> stringResource(R.string.you_clock_peak, slotLabel(day, hour)) },
            )
        }
        item(key = "clock-${period.kind}") { ListeningClock(week, peak) }
    }
    item(key = "songs-header") {
        Row(
            Modifier.fillMaxWidth().padding(start = ScreenPadding, end = ScreenPadding, top = 24.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.you_top_songs), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            AccentPlayButton(
                onClick = { onPlay(null) },
                size = 44.dp,
                busy = state.starting == -1,
                contentDescription = stringResource(R.string.you_play_all),
            )
        }
    }
    val songs = period.topSongs.take(TOP_SONGS)
    itemsIndexed(songs, key = { _, s -> "song-${period.kind}-${s.id.value}" }) { i, song ->
        SongRow(i + 1, song, busy = state.starting == i, onClick = { onPlay(i) })
    }
    if (period.topArtists.isNotEmpty()) {
        item(key = "artists-header") { SectionHeader(stringResource(R.string.you_top_artists)) }
        itemsIndexed(period.topArtists.take(TOP_ARTISTS), key = { _, a -> "artist-${period.kind}-${a.name}" }) { i, artist ->
            ArtistRow(i + 1, artist, onClick = artist.id?.let { id -> { onOpenArtist(id.value) } })
        }
    }
}

private fun LazyListScope.extras(state: YouUiState, onOpenPlaylist: (String) -> Unit) {
    val onRepeat = state.onRepeat
    val keepers = state.keepers
    val wrapped = state.stats?.wrappedUrl
    if (onRepeat == null && keepers == null && wrapped == null) return
    item(key = "more-header") { SectionHeader(stringResource(R.string.you_more)) }
    if (onRepeat != null) {
        item(key = "on-repeat") {
            LinkRow(
                coverArtId = onRepeat.coverArt?.value,
                title = onRepeat.name,
                subtitle = stringResource(R.string.you_on_repeat_note),
                onClick = { onOpenPlaylist(onRepeat.id.value) },
            )
        }
    }
    if (keepers != null) {
        item(key = "keepers-list") {
            LinkRow(
                coverArtId = keepers.coverArt?.value,
                title = keepers.name,
                subtitle = stringResource(R.string.you_keepers_note),
                onClick = { onOpenPlaylist(keepers.id.value) },
            )
        }
    }
    if (wrapped != null) {
        item(key = "wrapped") {
            val uriHandler = LocalUriHandler.current
            val year = state.stats?.period(StatsPeriodKind.Year)?.from?.take(4).orEmpty()
            LinkRow(
                coverArtId = null,
                title = stringResource(R.string.you_wrapped, year),
                subtitle = stringResource(R.string.you_wrapped_note),
                onClick = { uriHandler.openUri(wrapped) },
                external = true,
            )
        }
    }
}

/**
 * Weekly Discovery scorecard: hit rate per source (Last.fm, Deezer) over the final weeks, one dot row per week
 * (kept / tried / skipped) and the newest keepers, playable.
 */
private fun LazyListScope.discoverySection(discovery: Discovery, state: YouUiState, onPlayKeeper: (Int?) -> Unit) {
    item(key = "discovery-header") {
        SectionHeader(stringResource(R.string.you_discovery), label = stringResource(R.string.you_discovery_label))
    }
    item(key = "discovery-rates") { DiscoveryRates(discovery) }
    item(key = "discovery-legend") {
        Row(
            Modifier.fillMaxWidth().padding(start = ScreenPadding, end = ScreenPadding, top = 20.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            StatusLabel(stringResource(R.string.you_discovery_kept), dotColor = MaterialTheme.colorScheme.primary)
            StatusLabel(stringResource(R.string.you_discovery_tried), dotColor = NaviColors.White)
            StatusLabel(stringResource(R.string.you_discovery_skipped), dotColor = NaviColors.Surface3)
        }
    }
    itemsIndexed(discovery.weeks.take(WEEKS), key = { _, w -> "week-${w.week}" }) { _, week -> WeekRow(week) }
    val keepers = discovery.keepers.take(KEEPERS)
    item(key = "keepers-header") {
        Row(
            Modifier.fillMaxWidth().padding(start = ScreenPadding, end = ScreenPadding, top = 24.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.you_keepers), style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            if (keepers.isNotEmpty()) {
                AccentPlayButton(
                    onClick = { onPlayKeeper(null) },
                    size = 44.dp,
                    busy = state.startingKeeper == -1,
                    contentDescription = stringResource(R.string.you_play_keepers),
                )
            }
        }
    }
    if (keepers.isEmpty()) {
        item(key = "keepers-none") { Note(stringResource(R.string.you_keepers_none)) }
    }
    itemsIndexed(keepers, key = { _, k -> "keeper-${k.song.id.value}" }) { i, keeper ->
        val why = keeper.why.mapNotNull { it.whyLabel }.map { stringResource(it) }
        RankedRow(
            rank = null,
            onClick = { onPlayKeeper(i) },
            leading = { CoverArt(keeper.song.id.value, 44.dp, Modifier.size(44.dp)) },
            title = keeper.song.title,
            subtitle = (listOf(keeper.song.artist) + why).joinToString(" · "),
            trailing = {
                if (state.startingKeeper == i) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    MonoLabel(shortDate(keeper.week), color = NaviColors.TextTertiary)
                }
            },
        )
    }
}

/** One tile per source with its hit rate; until a week is final, a note on when the first result comes. */
@Composable
private fun DiscoveryRates(discovery: Discovery) {
    // Oldest source first (Last.fm, then Deezer), by the first week each one picked.
    val order = discovery.weeks.asReversed().map { it.source }.distinct()
    val sources = discovery.sources.sortedBy { order.indexOf(it.source).let { i -> if (i < 0) Int.MAX_VALUE else i } }
    val percent = NumberFormat.getPercentInstance()
    Column(Modifier.fillMaxWidth().padding(horizontal = ScreenPadding)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            for (src in sources) {
                Stat(
                    AnnotatedString(src.hitRate?.let(percent::format) ?: "–"),
                    if (src.weeks > 0) {
                        "${sourceName(src.source)} · " + pluralStringResource(R.plurals.you_discovery_weeks, src.weeks, src.weeks)
                    } else {
                        sourceName(src.source)
                    },
                    Modifier.weight(1f),
                )
            }
        }
        // Only for a source without any final week yet ("–" in its tile).
        val unrated = discovery.sources.filter { it.weeks == 0 }.map { it.source }.toSet()
        val pending = discovery.weeks.filter { !it.final && it.source in unrated }.minByOrNull { it.week }
        if (pending != null) {
            val firstResult = runCatching {
                shortDate(LocalDate.parse(pending.week).plusDays(discovery.finalAfterDays.toLong()).toString())
            }.getOrDefault("")
            Text(
                stringResource(R.string.you_discovery_pending, discovery.finalAfterDays, sourceName(pending.source), firstResult),
                style = MaterialTheme.typography.bodySmall,
                color = NaviColors.TextSecondary,
                modifier = Modifier.padding(top = 10.dp),
            )
        }
    }
}

/** A week as a row of dots: kept (accent), tried (white), skipped (dim), in that order. */
@Composable
private fun WeekRow(week: DiscoveryWeek) {
    val accent = MaterialTheme.colorScheme.primary
    val description = stringResource(R.string.you_discovery_week_description, week.kept, week.songs, week.tried, week.skipped)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = ScreenPadding, vertical = 6.dp)
            .semantics(mergeDescendants = true) { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.width(64.dp)) {
            MonoLabel(shortDate(week.week), color = if (week.final) NaviColors.TextSecondary else NaviColors.TextTertiary)
            MonoLabel(sourceName(week.source), color = NaviColors.TextTertiary)
        }
        Canvas(Modifier.weight(1f).height(14.dp)) {
            val n = maxOf(week.songs, DOTS_MIN)
            val step = size.width / n
            val r = minOf(step, size.height) * 0.34f
            for (i in 0 until week.songs) {
                val color = when {
                    i < week.kept -> accent
                    i < week.kept + week.tried -> NaviColors.White
                    else -> NaviColors.Surface3
                }
                drawCircle(color, r, Offset(step * (i + 0.5f), size.height / 2))
            }
        }
        Text(
            "${week.kept}/${week.songs}",
            style = NaviType.dotNumber.copy(fontSize = 18.sp, lineHeight = 20.sp),
            color = if (week.final) NaviColors.White else NaviColors.TextTertiary,
            textAlign = TextAlign.End,
            modifier = Modifier.width(48.dp),
            maxLines = 1,
        )
    }
}

private fun sourceName(source: String) = when (source) {
    "lastfm" -> "Last.fm"
    "deezer" -> "Deezer"
    else -> source.replaceFirstChar { it.uppercase() }
}

private val String.whyLabel: Int?
    get() = when (this) {
        "loved" -> R.string.you_why_loved
        "playlist" -> R.string.you_why_playlist
        "after_week" -> R.string.you_why_after_week
        "repeat" -> R.string.you_why_repeat
        else -> null
    }

/** "2026-12-08" -> "8 Dec" / "8. Dez." in the device language. */
private fun shortDate(iso: String): String = runCatching {
    LocalDate.parse(iso).format(DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(Locale.getDefault(), "dMMM")))
}.getOrDefault(iso)

@Composable
private fun PeriodChips(selected: StatsPeriodKind, available: List<StatsPeriodKind>, onSelect: (StatsPeriodKind) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = ScreenPadding, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        StatsPeriodKind.entries.filter { it in available }.forEach { kind ->
            NaviChip(stringResource(kind.label), selected = kind == selected, onClick = { onSelect(kind) })
        }
    }
}

private val StatsPeriodKind.label: Int
    get() = when (this) {
        StatsPeriodKind.Month -> R.string.you_period_month
        StatsPeriodKind.Last30Days -> R.string.you_period_30d
        StatsPeriodKind.Year -> R.string.you_period_year
    }

/** Minutes big in Doto, plays and active days next to it. */
@Composable
private fun Hero(period: StatsPeriod) {
    val numbers = NumberFormat.getIntegerInstance()
    Column(Modifier.fillMaxWidth().padding(horizontal = ScreenPadding, vertical = 8.dp)) {
        Text(
            grouped(numbers.format(period.minutes)),
            style = NaviType.dotTitle.copy(fontSize = 64.sp, lineHeight = 66.sp),
            maxLines = 1,
        )
        MonoLabel(stringResource(R.string.you_minutes))
        Row(Modifier.fillMaxWidth().padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Stat(grouped(numbers.format(period.plays)), stringResource(R.string.you_plays), Modifier.weight(1f))
            Stat(grouped(numbers.format(period.songs)), stringResource(R.string.you_songs), Modifier.weight(1f))
            Stat(grouped(numbers.format(period.activeDays)), stringResource(R.string.you_days), Modifier.weight(1f))
        }
    }
}

@Composable
private fun Stat(value: AnnotatedString, label: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(MaterialTheme.shapes.medium)
            .background(NaviColors.Surface1)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(value, style = NaviType.dotNumber.copy(fontSize = 26.sp, lineHeight = 28.sp), maxLines = 1)
        MonoLabel(label)
    }
}

/**
 * Some locales (de-AT, fr) group digits with a (narrow) no-break space, which Doto draws as a full-width gap
 * ("1   689"). Shrink those separators to a thin gap; dot and comma separators stay as they are.
 */
private fun grouped(number: String): AnnotatedString = buildAnnotatedString {
    for (c in number) {
        if (c.isWhitespace() || c == '\u202F') {
            withStyle(SpanStyle(fontSize = 0.3.em)) { append(' ') }
        } else {
            append(c)
        }
    }
}

/**
 * Plays per weekday and hour as a dot grid: one row per weekday (Monday first), one column per hour. A dot's shade
 * runs from dim grey to white with its plays relative to the busiest slot, which is drawn in the accent color; empty
 * slots stay in the surface grey.
 */
@Composable
private fun ListeningClock(week: List<List<Int>>, peak: Pair<Int, Int>?) {
    val accent = MaterialTheme.colorScheme.primary
    val max = week.maxOf { it.max() }.coerceAtLeast(1)
    val description = peak?.let { (day, hour) ->
        stringResource(R.string.you_clock_description, dayName(day, TextStyle.FULL), "%02d:00".format(hour))
    }
    val dayLabels = remember { List(7) { dayName(it, TextStyle.NARROW) } }
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = NaviColors.TextTertiary)
    Column(Modifier.fillMaxWidth().padding(horizontal = ScreenPadding)) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .aspectRatio((DAY_GUTTER_SLOTS + 24f) / 7f)
                .semantics { description?.let { contentDescription = it } },
        ) {
            val step = size.width / (DAY_GUTTER_SLOTS + 24f)
            val left = step * DAY_GUTTER_SLOTS
            for (day in 0 until 7) {
                val cy = step * (day + 0.5f)
                val label = measurer.measure(dayLabels[day], labelStyle)
                drawText(label, topLeft = Offset(0f, cy - label.size.height / 2f))
                for (hour in 0 until 24) {
                    val plays = week[day][hour]
                    val color = when {
                        plays == 0 -> NaviColors.Surface3
                        peak == day to hour -> accent
                        // From a dim grey (one play) to white (as many plays as the busiest slot).
                        else -> lerp(DIM_DOT, NaviColors.White, plays / max.toFloat())
                    }
                    drawCircle(color, step * 0.32f, Offset(left + step * (hour + 0.5f), cy))
                }
            }
        }
        // Each label centred under its hour's column, past the weekday gutter.
        Layout(
            content = {
                for (h in LABELLED_HOURS) MonoLabel("%02d".format(h), color = NaviColors.TextTertiary)
            },
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        ) { measurables, constraints ->
            val placeables = measurables.map { it.measure(constraints.copy(minWidth = 0)) }
            val step = constraints.maxWidth / (DAY_GUTTER_SLOTS + 24f)
            layout(constraints.maxWidth, placeables.maxOf { it.height }) {
                placeables.forEachIndexed { i, p ->
                    val x = (step * (DAY_GUTTER_SLOTS + LABELLED_HOURS[i] + 0.5f) - p.width / 2f).toInt()
                    p.placeRelative(x.coerceIn(0, constraints.maxWidth - p.width), 0)
                }
            }
        }
    }
}

/** "Wed 10:00" for the header label. */
private fun slotLabel(day: Int, hour: Int) = "${dayName(day, TextStyle.SHORT)} %02d:00".format(hour)

/** Weekday name, 0 = Monday, in the device language. */
private fun dayName(day: Int, style: TextStyle): String =
    DayOfWeek.of(day + 1).getDisplayName(style, Locale.getDefault())

@Composable
private fun SongRow(rank: Int, song: StatsSong, busy: Boolean, onClick: () -> Unit) {
    RankedRow(
        rank = rank,
        onClick = onClick,
        leading = { CoverArt(song.id.value, 44.dp, Modifier.size(44.dp)) },
        title = song.title,
        subtitle = song.artist,
        trailing = {
            if (busy) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            } else {
                MonoLabel(pluralStringResource(R.plurals.you_plays_count, song.plays, song.plays))
            }
        },
    )
}

@Composable
private fun ArtistRow(rank: Int, artist: StatsArtist, onClick: (() -> Unit)?) {
    RankedRow(
        rank = rank,
        onClick = onClick,
        leading = { CoverArt(artist.id?.value, 44.dp, Modifier.size(44.dp), shape = CircleShape) },
        title = artist.name,
        subtitle = artist.topSong?.let { stringResource(R.string.you_artist_top_song, it) },
        trailing = { MonoLabel(pluralStringResource(R.plurals.you_plays_count, artist.plays, artist.plays)) },
    )
}

@Composable
private fun RankedRow(
    rank: Int?,
    onClick: (() -> Unit)?,
    leading: @Composable () -> Unit,
    title: String,
    subtitle: String?,
    trailing: @Composable () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(60.dp)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            // Ranked rows pull the number into the margin; plain rows line up with the rest of the screen.
            .padding(horizontal = if (rank != null) ScreenPadding - 8.dp else ScreenPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (rank != null) {
            Text(
                rank.toString(),
                style = NaviType.dotNumber,
                color = if (rank == 1) MaterialTheme.colorScheme.primary else NaviColors.TextSecondary,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(28.dp),
                maxLines = 1,
            )
        }
        leading()
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = NaviColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        trailing()
    }
}

@Composable
private fun LinkRow(coverArtId: String?, title: String, subtitle: String, onClick: () -> Unit, external: Boolean = false) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = ScreenPadding, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        CoverArt(coverArtId, 56.dp, Modifier.size(56.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = NaviColors.TextSecondary, maxLines = 2)
        }
        if (external) {
            Icon(painterResource(UiR.drawable.ic_open_external), contentDescription = null, tint = NaviColors.TextSecondary)
        }
    }
}

@Composable
private fun Note(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = NaviColors.TextSecondary,
        modifier = Modifier.padding(horizontal = ScreenPadding, vertical = 16.dp),
    )
}

/** Width of the weekday label column, in grid cells. */
private const val DAY_GUTTER_SLOTS = 1.5f

/** Listening clock shade for a single play: clearly brighter than an empty slot (Surface3). */
private val DIM_DOT = Color(0xFF555555)
private val LABELLED_HOURS = intArrayOf(0, 6, 12, 18)
private const val TOP_SONGS = 10
private const val TOP_ARTISTS = 5
private const val WEEKS = 8
private const val KEEPERS = 5
/** Dot rows are laid out for at least this many songs, so short weeks keep the same dot size. */
private const val DOTS_MIN = 25
