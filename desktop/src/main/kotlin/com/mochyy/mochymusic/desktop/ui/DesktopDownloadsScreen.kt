// Dedicated Flagship Downloads Manager Page for Mochy Music Desktop.
// Shows real disk usage, active download progress bars with Cancel, failed items with Retry,
// format filters (FLAC / ALAC / MP3 320k / M4A), Reveal in Finder/Explorer, and offline playback.

package com.mochyy.mochymusic.desktop.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.desktop.data.DesktopArtistRef
import com.mochyy.mochymusic.desktop.data.DesktopTrack
import com.mochyy.mochymusic.desktop.data.DownloadFormat
import com.mochyy.mochymusic.desktop.playback.ActiveDownloadItem
import com.mochyy.mochymusic.desktop.playback.FailedDownloadItem

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024L * 1024L -> "%.2f GB".format(bytes / (1024.0 * 1024.0 * 1024.0))
    bytes >= 1024L * 1024L -> "%.1f MB".format(bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> "${bytes / 1024L} KB"
    else -> "$bytes B"
}

@Composable
fun DesktopDownloadsScreen(
    downloadedTracks: List<DesktopTrack>,
    activeDownloads: List<ActiveDownloadItem>,
    failedDownloads: List<FailedDownloadItem>,
    totalBytes: Long,
    publicFolderPath: String,
    currentTrackId: String?,
    fileSizeProvider: (String) -> Long,
    onPlayTracks: (List<DesktopTrack>, Int) -> Unit,
    onPlayNext: (DesktopTrack) -> Unit,
    onAddToQueue: (DesktopTrack) -> Unit,
    onOpenArtist: (DesktopArtistRef) -> Unit,
    onCancelDownload: (String) -> Unit,
    onRetryFailed: (FailedDownloadItem) -> Unit,
    onDismissFailed: (String) -> Unit,
    onReDownloadFormat: (DesktopTrack) -> Unit,
    onRevealTrack: (DesktopTrack) -> Unit,
    onRemoveDownload: (String) -> Unit,
    onOpenFolder: () -> Unit,
) {
    var selectedFormat by remember { mutableStateOf<DownloadFormat?>(null) }
    var searchQuery by remember { mutableStateOf("") }

    val filteredTracks = remember(downloadedTracks, selectedFormat, searchQuery) {
        val q = searchQuery.trim()
        downloadedTracks.filter { t ->
            val fmtOk = selectedFormat == null || (t.downloadFormat ?: DownloadFormat.M4A_AAC) == selectedFormat
            val qOk = q.isEmpty() || t.title.contains(q, ignoreCase = true) || t.artist.contains(q, ignoreCase = true)
            fmtOk && qOk
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 32.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        // Header & Actions
        item(key = "header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Downloads", style = DesktopText.Hero)
                    Text("Saved offline & exported to $publicFolderPath", style = DesktopText.Sub)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (filteredTracks.isNotEmpty()) {
                        MochyPillButton(
                            text = "Play All",
                            icon = Icons.Default.PlayArrow,
                            bright = true,
                            onClick = { onPlayTracks(filteredTracks, 0) },
                        )
                        MochyPillButton(
                            text = "Shuffle",
                            icon = Icons.Default.Shuffle,
                            onClick = { onPlayTracks(filteredTracks.shuffled(), 0) },
                        )
                    }
                    MochyPillButton(
                        text = "Open Folder",
                        icon = Icons.Default.FolderOpen,
                        onClick = onOpenFolder,
                    )
                }
            }
        }

        // Storage & Queue Overview Cards
        item(key = "stats") {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                listOf(
                    "OFFLINE TRACKS" to downloadedTracks.size.toString(),
                    "STORAGE USED" to formatBytes(totalBytes),
                    "ACTIVE QUEUE" to activeDownloads.size.toString(),
                    "FAILED" to failedDownloads.size.toString(),
                ).forEach { (label, value) ->
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(18.dp))
                            .background(DesktopColors.Surface.copy(alpha = 0.88f))
                            .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(18.dp))
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(label, style = DesktopText.Ledger)
                        Text(value, style = DesktopText.Hero.copy(fontSize = 26.sp, letterSpacing = (-0.05).em))
                    }
                }
            }
        }

        // Active Downloads with live progress bar + Cancel
        if (activeDownloads.isNotEmpty()) {
            item(key = "active_header") {
                Text("Downloading Now (${activeDownloads.size})", style = DesktopText.Title.copy(fontSize = 19.sp))
            }
            items(activeDownloads, key = { "active_${it.track.id}" }) { item ->
                val animProg by animateFloatAsState(item.progress.coerceIn(0f, 1f), tween(180))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(DesktopColors.Surface.copy(alpha = 0.92f))
                        .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        DesktopArtwork(url = item.track.thumbnailUrl, size = 46.dp, shape = RoundedCornerShape(10.dp))
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(item.track.title, style = DesktopText.Item, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${item.track.artist} · ${item.statusText}", style = DesktopText.Sub, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text(
                            item.format.badge,
                            style = DesktopText.Ledger.copy(color = Color.Black),
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color.White)
                                .padding(horizontal = 9.dp, vertical = 3.dp),
                        )
                        IconButton(onClick = { onCancelDownload(item.track.id) }, modifier = Modifier.size(30.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Cancel", tint = DesktopColors.TextSecondary, modifier = Modifier.size(18.dp))
                        }
                    }
                    // Smooth animated capsule progress bar
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(animProg)
                                .clip(CircleShape)
                                .background(Color.White),
                        )
                    }
                }
            }
        }

        // Failed Downloads with Retry
        if (failedDownloads.isNotEmpty()) {
            item(key = "failed_header") {
                Text("Needs Attention (${failedDownloads.size})", style = DesktopText.Title.copy(fontSize = 19.sp, color = Color(0xFFFF8A80)))
            }
            items(failedDownloads, key = { "failed_${it.track.id}" }) { fail ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF2A1416))
                        .border(1.dp, Color(0xFFFF8A80).copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    DesktopArtwork(url = fail.track.thumbnailUrl, size = 42.dp, shape = RoundedCornerShape(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(fail.track.title, style = DesktopText.Item, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(fail.error, style = DesktopText.Sub.copy(color = Color(0xFFFFB4AB)), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    MochyPillButton(text = "Retry", icon = Icons.Default.Refresh, bright = true, onClick = { onRetryFailed(fail) })
                    IconButton(onClick = { onDismissFailed(fail.track.id) }) {
                        Icon(Icons.Default.Close, contentDescription = "Dismiss", tint = DesktopColors.TextMuted)
                    }
                }
            }
        }

        // Format Filter + Search Bar
        item(key = "filters") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MochyPillButton(text = "All", bright = selectedFormat == null, onClick = { selectedFormat = null })
                    DownloadFormat.entries.forEach { fmt ->
                        MochyPillButton(
                            text = fmt.badge,
                            bright = selectedFormat == fmt,
                            onClick = { selectedFormat = if (selectedFormat == fmt) null else fmt },
                        )
                    }
                }
                BasicTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    singleLine = true,
                    textStyle = DesktopText.Sub.copy(color = Color.White),
                    cursorBrush = SolidColor(Color.White),
                    modifier = Modifier
                        .width(220.dp)
                        .clip(CircleShape)
                        .background(DesktopColors.Pill)
                        .border(1.dp, DesktopColors.PillEdge, CircleShape)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    decorationBox = { inner ->
                        if (searchQuery.isEmpty()) Text("Filter downloads…", style = DesktopText.Sub)
                        inner()
                    },
                )
            }
        }

        // Completed Offline Tracks
        if (filteredTracks.isEmpty()) {
            item(key = "empty_downloads") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(DesktopColors.Surface.copy(alpha = 0.7f))
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, tint = DesktopColors.TextMuted, modifier = Modifier.size(34.dp))
                    Text(
                        if (downloadedTracks.isEmpty()) "No offline songs yet" else "No downloads match this filter",
                        style = DesktopText.Title,
                    )
                    Text(
                        "Click Download on any song, album, or in Now Playing (⌘E) to save M4A/AAC, ALAC, FLAC, or MP3 320k.",
                        style = DesktopText.Sub,
                    )
                }
            }
        } else {
            itemsIndexed(filteredTracks, key = { _, t -> "done_${t.id}" }) { idx, track ->
                val sizeBytes = remember(track.id, totalBytes) { fileSizeProvider(track.id) }
                val badge = track.downloadFormat?.badge ?: "AAC"
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        MochyTrackRow(
                            index = idx,
                            title = track.title,
                            subtitle = "${track.artist} · $badge · ${formatBytes(sizeBytes)}",
                            thumbnailUrl = track.thumbnailUrl,
                            durationSec = track.durationSec,
                            isCurrent = track.id == currentTrackId,
                            artists = track.resolvedArtists(),
                            onOpenArtist = onOpenArtist,
                            onPlayNext = { onPlayNext(track) },
                            onAddToQueue = { onAddToQueue(track) },
                            onDownload = { onReDownloadFormat(track) },
                            onClick = { onPlayTracks(filteredTracks, idx) },
                        )
                    }
                    Text(
                        badge,
                        style = DesktopText.Ledger.copy(color = Color.White),
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.White.copy(alpha = 0.12f))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                    Text(
                        formatBytes(sizeBytes),
                        style = DesktopText.Ledger,
                        modifier = Modifier.width(62.dp),
                    )
                    IconButton(onClick = { onRevealTrack(track) }) {
                        Icon(Icons.Default.FolderOpen, contentDescription = "Reveal in Finder", tint = DesktopColors.TextSecondary, modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = { onRemoveDownload(track.id) }) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete offline file", tint = DesktopColors.TextMuted, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}
