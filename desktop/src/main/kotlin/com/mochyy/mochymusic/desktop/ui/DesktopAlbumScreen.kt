// Full-Bleed Mochy Mobile-style Album, EP, and Single Page for Mochy Music Desktop.
// Edge-to-edge blurred artwork backdrop melting seamlessly into pure black,
// auto-classified SINGLE / EP / ALBUM metadata, clickable artists, Save, Download All,
// Other Versions, and Releases For You.

package com.mochyy.mochymusic.desktop.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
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
        contentPadding = PaddingValues(bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        if (loading) {
            item(key = "loading") {
                Column(modifier = Modifier.padding(28.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    MochyPillButton(text = "Back", icon = Icons.AutoMirrored.Filled.ArrowBack, onClick = onBack)
                    Text("Loading release…", style = DesktopText.Section)
                }
            }
            return@LazyColumn
        }

        val page = albumPage
        if (page == null) {
            item(key = "empty") {
                Column(modifier = Modifier.padding(28.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    MochyPillButton(text = "Back", icon = Icons.AutoMirrored.Filled.ArrowBack, onClick = onBack)
                    Text("Unable to load release details.", style = DesktopText.Section)
                }
            }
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

        // Full-bleed edge-to-edge Mochy Mobile blurred cover hero
        item(key = "hero") {
            Box(modifier = Modifier.fillMaxWidth()) {
                heroArtwork?.bitmap?.let { bmp ->
                    Image(
                        bitmap = bmp,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize().blur(64.dp),
                        alpha = 0.48f,
                    )
                }
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                0.0f to accent.copy(alpha = 0.28f),
                                0.55f to Color.Black.copy(alpha = 0.56f),
                                1.0f to DesktopColors.Background,
                            ),
                        ),
                )
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(22.dp),
                ) {
                    MochyPillButton(text = "Back", icon = Icons.AutoMirrored.Filled.ArrowBack, onClick = onBack)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(28.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        DesktopArtwork(
                            url = page.album.thumbnail,
                            size = 210.dp,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier.shadow(28.dp, RoundedCornerShape(18.dp)),
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    listOfNotNull(releaseType, page.album.year?.toString()).joinToString(" · "),
                                    style = DesktopText.Ledger.copy(color = Color.White.copy(alpha = 0.80f)),
                                )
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

                            Text(
                                page.album.title,
                                style = DesktopText.Hero.copy(fontSize = 36.sp, lineHeight = 40.sp, letterSpacing = (-0.05).em),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )

                            // Clickable Artist Name(s)
                            ClickableArtistLinks(
                                artists = albumArtists,
                                fallbackText = albumArtists.joinToString(", ") { it.name },
                                style = DesktopText.Section.copy(color = Color.White.copy(alpha = 0.92f), fontSize = 15.sp),
                                onOpenArtist = onOpenArtist,
                            )

                            val totalSec = tracks.sumOf { it.durationSec }
                            val durLabel = if (totalSec >= 3600) {
                                "${totalSec / 3600} HR ${(totalSec % 3600) / 60} MIN"
                            } else {
                                "${totalSec / 60} MIN ${totalSec % 60} SEC"
                            }
                            Text(
                                "${tracks.size} ${if (tracks.size == 1) "TRACK" else "TRACKS"} · $durLabel",
                                style = DesktopText.Ledger.copy(color = Color.White.copy(alpha = 0.65f)),
                            )

                            if (!page.description.isNullOrBlank()) {
                                Text(
                                    page.description!!,
                                    style = DesktopText.Sub.copy(color = Color.White.copy(alpha = 0.68f)),
                                    maxLines = if (expandDesc) 12 else 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.clickable { expandDesc = !expandDesc },
                                )
                            }

                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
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
        }

        // Tracklist
        itemsIndexed(tracks, key = { idx, t -> "${t.id}#$idx" }) { idx, track ->
            Box(modifier = Modifier.padding(horizontal = 32.dp)) {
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
        }

        // Other Versions
        if (page.otherVersions.isNotEmpty()) {
            item(key = "other_versions") {
                Column(
                    modifier = Modifier.padding(horizontal = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("Other Versions", style = DesktopText.Title.copy(fontSize = 21.sp, letterSpacing = (-0.04).em))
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

        // More Releases
        if (page.releasesForYou.isNotEmpty()) {
            item(key = "releases_for_you") {
                Column(
                    modifier = Modifier.padding(horizontal = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("More Releases", style = DesktopText.Title.copy(fontSize = 21.sp, letterSpacing = (-0.04).em))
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
