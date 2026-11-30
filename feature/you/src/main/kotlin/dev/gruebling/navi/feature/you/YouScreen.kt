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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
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
import androidx.compose.ui.text.withStyle
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import dev.gruebling.navi.core.ui.image.CoverArt
import dev.gruebling.navi.core.ui.theme.NaviColors
import dev.gruebling.navi.core.ui.theme.NaviType
import java.text.NumberFormat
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
    item(key = "clock-header") {
        val peak = period.peakHour
        SectionHeader(
            stringResource(R.string.you_clock),
            label = peak?.let { stringResource(R.string.you_clock_peak, "%02d:00".format(it)) },
        )
    }
    item(key = "clock-${period.kind}") { ListeningClock(period.hours, period.peakHour) }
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
    val wrapped = state.stats?.wrappedUrl
    if (onRepeat == null && wrapped == null) return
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
 * Plays per hour as a dot matrix: one column per hour, [ROWS] dots tall, lit from the bottom in proportion to the
 * busiest hour. The peak hour is drawn in the accent color.
 */
@Composable
private fun ListeningClock(hours: List<Int>, peak: Int?) {
    val accent = MaterialTheme.colorScheme.primary
    val max = (hours.maxOrNull() ?: 0).coerceAtLeast(1)
    val description = stringResource(R.string.you_clock_description, peak?.let { "%02d:00".format(it) } ?: "–")
    Column(Modifier.fillMaxWidth().padding(horizontal = ScreenPadding)) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(96.dp)
                .semantics { contentDescription = description },
        ) {
            val step = size.width / 24f
            val rowStep = size.height / ROWS
            val r = minOf(step, rowStep) * 0.32f
            for (h in 0 until 24) {
                val lit = if (hours[h] == 0) 0 else ((hours[h] * ROWS + max - 1) / max).coerceIn(1, ROWS)
                for (row in 0 until ROWS) {
                    val on = row < lit
                    val color = when {
                        !on -> NaviColors.Surface3
                        h == peak -> accent
                        else -> NaviColors.White
                    }
                    drawCircle(color, r, Offset(step * (h + 0.5f), size.height - rowStep * (row + 0.5f)))
                }
            }
        }
        // Each label centred under its hour's column (the canvas puts column h at (h + 0.5) / 24 of the width).
        Layout(
            content = {
                for (h in LABELLED_HOURS) MonoLabel("%02d".format(h), color = NaviColors.TextTertiary)
            },
            modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
        ) { measurables, constraints ->
            val placeables = measurables.map { it.measure(constraints.copy(minWidth = 0)) }
            val step = constraints.maxWidth / 24f
            layout(constraints.maxWidth, placeables.maxOf { it.height }) {
                placeables.forEachIndexed { i, p ->
                    val x = (step * (LABELLED_HOURS[i] + 0.5f) - p.width / 2f).toInt()
                    p.placeRelative(x.coerceIn(0, constraints.maxWidth - p.width), 0)
                }
            }
        }
    }
}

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
    rank: Int,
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
            .padding(horizontal = ScreenPadding - 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            rank.toString(),
            style = NaviType.dotNumber,
            color = if (rank == 1) MaterialTheme.colorScheme.primary else NaviColors.TextSecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(28.dp),
            maxLines = 1,
        )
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

private const val ROWS = 8
private val LABELLED_HOURS = intArrayOf(0, 6, 12, 18)
private const val TOP_SONGS = 10
private const val TOP_ARTISTS = 5
