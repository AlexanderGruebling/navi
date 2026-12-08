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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.gruebling.navi.core.model.AroundItem
import dev.gruebling.navi.core.model.AroundTarget
import dev.gruebling.navi.core.model.DayPart
import dev.gruebling.navi.core.model.WeekSlot
import dev.gruebling.navi.core.ui.component.AccentPlayButton
import dev.gruebling.navi.core.ui.component.MonoLabel
import dev.gruebling.navi.core.ui.component.ScreenPadding
import dev.gruebling.navi.core.ui.component.SectionHeader
import dev.gruebling.navi.core.ui.image.CoverArt
import dev.gruebling.navi.core.ui.theme.NaviColors
import java.time.DayOfWeek
import java.time.format.TextStyle
import java.util.Locale

/** Slot names in the current language: "Tuesday", "Tuesday evening", "Tuesday evenings". */
private class SlotNames(val day: String, val label: String, val plural: String)

@Composable
private fun slotNames(slot: WeekSlot): SlotNames {
    val locale: Locale = LocalConfiguration.current.locales[0]
    val day = remember(slot.dayOfWeek, locale) { DayOfWeek.of(slot.dayOfWeek).getDisplayName(TextStyle.FULL, locale) }
    val (part, parts) = when (slot.part) {
        DayPart.Morning -> R.string.around_part_morning to R.string.around_part_mornings
        DayPart.Afternoon -> R.string.around_part_afternoon to R.string.around_part_afternoons
        DayPart.Evening -> R.string.around_part_evening to R.string.around_part_evenings
    }
    return SlotNames(
        day = day,
        label = stringResource(R.string.around_slot, day, stringResource(part)),
        plural = stringResource(R.string.around_slot, day, stringResource(parts)),
    )
}

/** Header plus the "Around now" card: the slot's big pick with its weekly dots, and up to three more below. */
@Composable
internal fun AroundNowSection(
    card: AroundNowCard,
    onPlay: (AroundItem) -> Unit,
    onOpen: (AroundItem) -> Unit,
) {
    val names = slotNames(card.slot.slot)
    Column {
        SectionHeader(stringResource(R.string.around_title), label = names.label)
        Column(
            Modifier
                .padding(horizontal = ScreenPadding)
                .fillMaxWidth()
                .clip(MaterialTheme.shapes.large)
                .background(NaviColors.Surface1)
                .testTag("home_around_now"),
        ) {
            AroundPick(card.pick, names, onPlay = { onPlay(card.pick.item) }, onOpen = { onOpen(card.pick.item) })
            if (card.also.isNotEmpty()) {
                HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = NaviColors.Surface3)
                Column(Modifier.padding(vertical = 4.dp)) {
                    card.also.forEach { entry -> AroundRow(entry, names, onOpen = { onOpen(entry.item) }) }
                }
            }
        }
    }
}

@Composable
private fun AroundPick(entry: AroundEntry, names: SlotNames, onPlay: () -> Unit, onOpen: () -> Unit) {
    val item = entry.item
    Column(
        Modifier
            .clickable(onClick = onOpen)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            CoverArt(entry.coverArtId, 72.dp, Modifier.size(72.dp), shape = item.coverShape(), contentDescription = null)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                MonoLabel(
                    stringResource(
                        when {
                            item.goTo -> R.string.around_kind_go_to
                            item.target is AroundTarget.OfPlaylist -> R.string.around_kind_playlist
                            else -> R.string.around_kind_artist
                        },
                    ),
                )
                Text(item.name, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    when (val t = item.target) {
                        is AroundTarget.OfPlaylist -> pluralStringResource(R.plurals.around_songs, t.songCount, t.songCount)
                        is AroundTarget.OfArtist -> stringResource(R.string.around_artist_queue, names.day)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = NaviColors.TextSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            AccentPlayButton(
                onClick = onPlay,
                contentDescription = stringResource(R.string.around_cd_play, item.name),
                modifier = Modifier.testTag("home_around_play"),
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            WeekDots(item.pattern)
            val count = stringResource(R.string.around_count, item.pattern.count { it }, item.pattern.size)
            val sentence = stringResource(
                when {
                    item.goTo -> R.string.around_reason_go_to
                    item.target is AroundTarget.OfArtist -> R.string.around_reason_artist
                    else -> R.string.around_reason_playlist
                },
                count,
                names.plural,
            )
            val start = sentence.indexOf(count)
            Text(
                buildAnnotatedString {
                    append(sentence)
                    if (start >= 0) addStyle(SpanStyle(color = NaviColors.White), start, start + count.length)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = NaviColors.TextSecondary,
            )
        }
    }
}

/** One dot per recent week of this slot: white = played it, dark = didn't. Same size, no red (red is for state). */
@Composable
private fun WeekDots(pattern: List<Boolean>) {
    Row(Modifier.clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        pattern.forEach { on ->
            Box(Modifier.size(8.dp).clip(CircleShape).background(if (on) NaviColors.White else NaviColors.Surface3))
        }
    }
}

@Composable
private fun AroundRow(entry: AroundEntry, names: SlotNames, onOpen: () -> Unit) {
    val item = entry.item
    val sub = when (val t = item.target) {
        is AroundTarget.OfPlaylist ->
            if (item.goTo) stringResource(R.string.around_sub_go_to)
            else stringResource(R.string.around_sub_playlist, pluralStringResource(R.plurals.around_songs, t.songCount, t.songCount))
        is AroundTarget.OfArtist ->
            t.album?.let { stringResource(R.string.around_sub_artist_album, it) } ?: stringResource(R.string.around_kind_artist)
    }
    val meta = if (item.habit) stringResource(R.string.around_meta_days, item.hits, names.day)
    else stringResource(R.string.around_meta_last_week)
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(role = Role.Button, onClick = onOpen)
            .height(60.dp)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CoverArt(entry.coverArtId, 44.dp, Modifier.size(44.dp), shape = item.coverShape(small = true), contentDescription = null)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(item.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = NaviColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        MonoLabel(meta)
    }
}

/** Artists round, playlists as rounded squares, like everywhere else in the app. */
@Composable
private fun AroundItem.coverShape(small: Boolean = false): Shape =
    if (target is AroundTarget.OfArtist) CircleShape
    else if (small) MaterialTheme.shapes.extraSmall else MaterialTheme.shapes.small
