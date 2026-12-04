// Dedicated Album, EP, and Single Page for Mochy Music Desktop.
// Auto-detects release type (Album / EP / Single), renders blurred artwork hero,
// clickable artist links, Save to Library, Download All, Other Versions, and Releases For You.

package com.mochyy.mochymusic.desktop.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.desktop.data.DesktopArtistRef
import com.mochyy.mochymusic.desktop.data.DesktopSavedAlbum
import com.mochyy.mochymusic.desktop.data.DesktopTrack
import com.mochyy.mochymusic.desktop.data.toDesktopTrack
import com.music.innertube.YouTube
import com.music.innertube.pages.AlbumPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Classifies a YouTube Music album browseId into SINGLE, EP, or ALBUM. */
fun inferReleaseType(trackCount: Int, hint: String? = null): String {
    val h = hint.orEmpty().lowercase()
    return when {
        trackCount <= 1 -> "SINGLE"
        "ep" in h && trackCount <= 7 -> "EP"
        "single" in h && trackCount <= 3 -> "SINGLE"
        trackCount in 2..6 -> "EP"
        else -> "ALBUM"
    }
}

@Composable
fun DesktopAlbumScreen(
    browseId: String,
    releaseHint: String? = null,
    currentTrackId: String?,
    isSaved: Boolean,
    onBack: () -> Unit,
    onPlayTracks: (List<DesktopTrack>, Int) -> Unit,
    onPlayNext: (DesktopTrack) -> Unit,
    onAddToQueue: (DesktopTrack) -> Unit,
    onAddAllToQueue: (List<DesktopTrack>) -> Unit,
    onRequestDownload: (DesktopTrack) -> Unit,
    onDownloadAll: (List<DesktopTrack>) -> Unit,
    onToggleSaveAlbum: (DesktopSavedAlbum) -> Unit,
    onOpenAlbum: (String, String?) -> Unit,
    onOpenArtist: (DesktopArtistRef) -> Unit,
) {
    var albumPage by remember(browseId) { mutableStateOf<AlbumPage?>(null) }
    var heroArtwork by remember(browseId) { mutableStateOf<LoadedArtwork?>(null) }
    var loading by remember(browseId) { mutableStateOf(true) }
    var expandDesc by remember(browseId) { mutableStateOf(false) }

    LaunchedEffect(browseId) {
        loading = true
        val page = withContext(Dispatchers.IO) { YouTube.album(browseId).getOrNull() }
        albumPage = page
        val url = page?.album?.thumbnail
        if (!url.isNullOrBlank()) {
            heroArtwork = DesktopImageCache.load(url)
        }
        loading = false
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(28.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        item(key = "back") {
            MochyPillButton(text = "Back", icon = Icons.AutoMirrored.Filled.ArrowBack, onClick = onBack)
        }

        if (loading) {
            item(key = "loading") { Text("Loading release…", style = DesktopText.Section) }
            return@LazyColumn
        }

        val page = albumPage
        if (page == null) {
            item(key = "empty") { Text("Unable to load release details.", style = DesktopText.Section) }
            return@LazyColumn
        }

        val tracks = page.songs.map { song ->
            val t = song.toDesktopTrack()
            if (t.albumId == null) t.copy(albumId = browseId, albumTitle = page.album.title) else t
        }
        val releaseType = inferReleaseType(tracks.size, releaseHint)
        val albumArtists = page.album.artists
            ?.map { DesktopArtistRef(it.name, it.id) }
            ?.ifEmpty { tracks.firstOrNull()?.resolvedArtists().orEmpty() }
            ?: tracks.firstOrNull()?.resolvedArtists().orEmpty()
        val accent = heroArtwork?.accent ?: Color(0xFF33333D)

        // Immersive blurred cover hero header
        item(key = "hero") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(24.dp)),
            ) {
                heroArtwork?.bitmap?.let { bmp ->
                    Image(
                        bitmap = bmp,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize().blur(52.dp),
                        alpha = 0.38f,
                    )
                }
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.horizontalGradient(
                                0f to accent.copy(alpha = 0.32f),
                                0.55f to DesktopColors.Surface.copy(alpha = 0.78f),
                                1f to DesktopColors.Background.copy(alpha = 0.88f),
                            ),
                        ),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(26.dp),
                    horizontalArrangement = Arrangement.spacedBy(26.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    DesktopArtwork(
                        url = page.album.thumbnail,
                        size = 200.dp,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.border(1.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(18.dp)),
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                releaseType,
                                style = DesktopText.Ledger.copy(color = Color.Black),
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(Color.White)
                                    .padding(horizontal = 10.dp, vertical = 3.dp),
                            )
                            page.album.year?.let { yr ->
                                Text(yr.toString(), style = DesktopText.Ledger.copy(color = Color.White.copy(alpha = 0.78f)))
                            }
                            if (page.album.explicit) {
                                Text(
                                    "E",
                                    style = DesktopText.Ledger.copy(color = Color.White),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Color.White.copy(alpha = 0.18f))
                                        .padding(horizontal = 6.dp, vertical = 1.dp),
                                )
                            }
                        }

                        Text(page.album.title, style = DesktopText.Hero, maxLines = 2, overflow = TextOverflow.Ellipsis)

                        // Clickable Artist Name(s)
                        ClickableArtistLinks(
                            artists = albumArtists,
                            fallbackText = albumArtists.joinToString(", ") { it.name },
                            style = DesktopText.Section.copy(color = Color.White.copy(alpha = 0.9f)),
                            onOpenArtist = onOpenArtist,
                        )

                        val totalSec = tracks.sumOf { it.durationSec }
                        val durLabel = if (totalSec >= 3600) {
                            "${totalSec / 3600} HR ${(totalSec % 3600) / 60} MIN"
                        } else {
                            "${totalSec / 60} MIN ${totalSec % 60} SEC"
                        }
                        Text("${tracks.size} ${if (tracks.size == 1) "TRACK" else "TRACKS"} · $durLabel", style = DesktopText.Ledger)

                        if (!page.description.isNullOrBlank()) {
                            Text(
                                page.description!!,
                                style = DesktopText.Sub,
                                maxLines = if (expandDesc) 12 else 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.clickable { expandDesc = !expandDesc },
                            )
                        }

                        Spacer(Modifier.height(4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (tracks.isNotEmpty()) {
                                MochyPillButton(
                                    text = "Play",
                                    icon = Icons.Default.PlayArrow,
                                    bright = true,
                                    onClick = { onPlayTracks(tracks, 0) },
                                )
                                if (tracks.size > 1) {
                                    MochyPillButton(
                                        text = "Shuffle",
                                        icon = Icons.Default.Shuffle,
                                        onClick = { onPlayTracks(tracks.shuffled(), 0) },
                                    )
                                }
                            }
                            MochyPillButton(
                                text = if (isSaved) "Saved" else "Save",
                                icon = if (isSaved) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                selected = isSaved,
                                onClick = {
                                    val firstArtist = albumArtists.firstOrNull()
                                    onToggleSaveAlbum(
                                        DesktopSavedAlbum(
                                            browseId = browseId,
                                            title = page.album.title,
                                            artistName = albumArtists.joinToString(", ") { it.name }.ifBlank { "Artist" },
                                            artistId = firstArtist?.id,
                                            year = page.album.year,
                                            thumbnailUrl = page.album.thumbnail,
                                            releaseType = releaseType,
                                        ),
                                    )
                                },
                            )
                            if (tracks.isNotEmpty()) {
                                MochyPillButton(
                                    text = if (tracks.size == 1) "Download" else "Download All",
                                    icon = Icons.Default.Download,
                                    onClick = { onDownloadAll(tracks) },
                                )
                                MochyPillButton(
                                    text = "+ Queue",
                                    onClick = { onAddAllToQueue(tracks) },
                                )
                            }
                        }
                    }
                }
            }
        }

        // Tracklist
        itemsIndexed(tracks, key = { idx, t -> "${t.id}#$idx" }) { idx, track ->
            MochyTrackRow(
                index = idx,
                title = track.title,
                subtitle = track.artist,
                thumbnailUrl = null,
                durationSec = track.durationSec,
                isCurrent = track.id == currentTrackId,
                artists = track.resolvedArtists(),
                onOpenArtist = onOpenArtist,
                onPlayNext = { onPlayNext(track) },
                onAddToQueue = { onAddToQueue(track) },
                onDownload = { onRequestDownload(track) },
                onClick = { onPlayTracks(tracks, idx) },
            )
        }

        // Other Versions (Deluxe, Instrumental, Clean, etc.)
        if (page.otherVersions.isNotEmpty()) {
            item(key = "other_versions") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Other Versions", style = DesktopText.Section)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        items(page.otherVersions, key = { it.browseId }) { album ->
                            DesktopMediaCard(
                                title = album.title,
                                subtitle = album.year?.toString() ?: "Version",
                                thumbnailUrl = album.thumbnail,
                                onClick = { onOpenAlbum(album.browseId, null) },
                            )
                        }
                    }
                }
            }
        }

        // Releases For You / Related Releases
        if (page.releasesForYou.isNotEmpty()) {
            item(key = "releases_for_you") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("More Releases", style = DesktopText.Section)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        items(page.releasesForYou, key = { it.browseId }) { album ->
                            val firstArtist = album.artists?.firstOrNull()
                            DesktopMediaCard(
                                title = album.title,
                                subtitle = album.artists?.joinToString(", ") { it.name } ?: album.year?.toString(),
                                thumbnailUrl = album.thumbnail,
                                onSubtitleClick = firstArtist?.let { a -> { onOpenArtist(DesktopArtistRef(a.name, a.id)) } },
                                onClick = { onOpenAlbum(album.browseId, null) },
                            )
                        }
                    }
                }
            }
        }
    }
}
