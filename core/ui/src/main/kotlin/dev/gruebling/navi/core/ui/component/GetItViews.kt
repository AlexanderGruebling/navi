package dev.gruebling.navi.core.ui.component

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.gruebling.navi.core.model.CatalogRelease
import dev.gruebling.navi.core.model.GetItRequest
import dev.gruebling.navi.core.model.GetItStatus
import dev.gruebling.navi.core.ui.R
import dev.gruebling.navi.core.ui.theme.NaviColors

/** "Queued", "Downloading 3 of 12", "In library · 1 missing", "Failed". */
@Composable
fun getItStatusText(request: GetItRequest): String = when (request.status) {
    GetItStatus.Queued -> stringResource(R.string.getit_status_queued)
    GetItStatus.Matching -> stringResource(R.string.getit_status_matching)
    GetItStatus.Downloading -> stringResource(R.string.getit_status_downloading, request.doneTracks, request.totalTracks)
    GetItStatus.Finishing -> stringResource(R.string.getit_status_finishing)
    GetItStatus.Done -> stringResource(R.string.getit_status_done)
    GetItStatus.Partial -> pluralStringResource(R.plurals.getit_status_partial, request.missing.size, request.missing.size)
    GetItStatus.Failed -> stringResource(R.string.getit_status_failed)
}

/**
 * The one "Get it" control, sized for list rows: Get → spinner with progress → Open, or Retry after a failure.
 * [libraryAlbumId]-less finished requests (Navidrome hasn't scanned yet) show a plain "In library" label.
 */
@Composable
fun GetItButton(
    request: GetItRequest?,
    inLibrary: Boolean,
    onGet: () -> Unit,
    onOpen: (() -> Unit)?,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    busy: Boolean = false,
) {
    val status = request?.status
    when {
        inLibrary || status?.isInLibrary == true -> if (onOpen != null) {
            SmallPill(stringResource(R.string.getit_open), onClick = onOpen, modifier = modifier, filled = true)
        } else {
            MonoLabel(stringResource(R.string.getit_status_done), modifier, color = NaviColors.TextTertiary)
        }
        busy || status?.isActive == true -> Row(
            modifier.heightIn(min = 36.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = NaviColors.White, trackColor = NaviColors.Outline)
            if (request != null && status == GetItStatus.Downloading && request.totalTracks > 0) {
                MonoLabel("${request.doneTracks}/${request.totalTracks}", color = NaviColors.TextSecondary)
            }
        }
        status == GetItStatus.Failed -> SmallPill(stringResource(R.string.getit_retry), onClick = onRetry, modifier = modifier)
        else -> SmallPill(stringResource(R.string.getit_get), onClick = onGet, modifier = modifier, icon = R.drawable.ic_download)
    }
}

@Composable
private fun SmallPill(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: Int? = null, filled: Boolean = false) {
    val shape = RoundedCornerShape(18.dp)
    val fg = if (filled) NaviColors.Black else NaviColors.White
    Row(
        modifier
            .height(36.dp)
            .clip(shape)
            .then(if (filled) Modifier.background(NaviColors.White, shape) else Modifier)
            .border(BorderStroke(1.dp, NaviColors.White), shape)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        icon?.let { Icon(painterResource(it), contentDescription = null, tint = fg, modifier = Modifier.size(16.dp)) }
        Text(text, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, color = fg)
    }
}

/** One catalog release in a list: cover (dashed: not in the library), title, "Artist · EP · 5 songs", the Get control. */
@Composable
fun CatalogReleaseRow(
    release: CatalogRelease,
    onGet: () -> Unit,
    onOpenAlbum: ((String) -> Unit)?,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    busy: Boolean = false,
) {
    val albumId = release.request?.libraryAlbumId ?: release.libraryAlbumId
    val inLibrary = release.inLibrary || release.request?.status?.isInLibrary == true
    Row(
        modifier.fillMaxWidth().heightIn(min = 72.dp).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ReleaseCover(release.coverUrl, inLibrary = inLibrary, size = 56.dp, cornerRadius = 8.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(release.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                catalogMeta(release),
                style = MaterialTheme.typography.bodySmall,
                color = NaviColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            val req = release.request
            if (req != null && (req.status.isActive || req.status == GetItStatus.Failed || req.status == GetItStatus.Partial)) {
                MonoLabel(getItStatusText(req), color = if (req.status == GetItStatus.Failed) NaviColors.Accent else NaviColors.TextTertiary)
            }
        }
        GetItButton(
            request = release.request,
            inLibrary = inLibrary,
            onGet = onGet,
            onOpen = if (albumId != null && onOpenAlbum != null) ({ onOpenAlbum(albumId.value) }) else null,
            onRetry = onRetry,
            busy = busy,
        )
    }
}

/** "Laufey · EP · 5 songs", plus "· “Clockwork”" when a song title matched. */
@Composable
fun catalogMeta(release: CatalogRelease): String = buildList {
    add(release.artist)
    add(releaseTypeName(release.type))
    release.trackCount?.takeIf { it > 0 }?.let { add(pluralStringResource(R.plurals.getit_songs, it, it)) }
    release.matchedTrack?.let { add("“$it”") }
}.joinToString(" · ")
