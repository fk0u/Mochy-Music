// Full-Bleed Mochy Mobile-style Artist Page for Mochy Music Desktop.
// Edge-to-edge blurred artist backdrop melting seamlessly into pure black,
// Follow/Following persistence, Artist Radio, Top Songs, clean borderless Albums & Singles/EPs shelves,
// inline "See All" expansion, and clickable co-artists everywhere.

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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Radio
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.desktop.data.DesktopArtistRef
import com.mochyy.mochymusic.desktop.data.DesktopSavedArtist
import com.mochyy.mochymusic.desktop.data.DesktopTrack
import com.mochyy.mochymusic.desktop.data.toDesktopTrack
import com.music.innertube.YouTube
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import com.music.innertube.pages.ArtistPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun DesktopArtistScreen(
    browseId: String,
    currentTrackId: String?,
    isFollowing: Boolean,
    onBack: () -> Unit,
    onToggleFollow: (DesktopSavedArtist) -> Unit,
    onPlayTracks: (List<DesktopTrack>, Int) -> Unit,
    onStartRadio: (DesktopTrack) -> Unit,
    onPlayNext: (DesktopTrack) -> Unit,
    onAddToQueue: (DesktopTrack) -> Unit,
    onRequestDownload: (DesktopTrack) -> Unit,
    onOpenAlbum: (String, String?) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onOpenArtist: (DesktopArtistRef) -> Unit,
) {
    var artistPage by remember(browseId) { mutableStateOf<ArtistPage?>(null) }
    var heroArtwork by remember(browseId) { mutableStateOf<LoadedArtwork?>(null) }
    var loading by remember(browseId) { mutableStateOf(true) }
    var expandBio by remember(browseId) { mutableStateOf(false) }
    val expandedSections = remember(browseId) { mutableStateMapOf<String, List<YTItem>>() }
    val scope = rememberCoroutineScope()

    LaunchedEffect(browseId) {
        loading = true
        val page = withContext(Dispatchers.IO) { YouTube.artist(browseId).getOrNull() }
        artistPage = page
        val url = page?.artist?.thumbnail
        if (!url.isNullOrBlank()) {
            heroArtwork = DesktopImageCache.load(url)
        }
        loading = false
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(26.dp),
    ) {
        if (loading) {
            item(key = "loading_header") {
                Column(modifier = Modifier.padding(28.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    MochyPillButton(text = "Back", icon = Icons.AutoMirrored.Filled.ArrowBack, onClick = onBack)
                    Text("Loading artist…", style = DesktopText.Section)
                }
            }
            return@LazyColumn
        }

        val page = artistPage
        if (page == null) {
            item(key = "empty") {
                Column(modifier = Modifier.padding(28.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    MochyPillButton(text = "Back", icon = Icons.AutoMirrored.Filled.ArrowBack, onClick = onBack)
                    Text("Unable to load artist details.", style = DesktopText.Section)
                }
            }
            return@LazyColumn
        }

        val topSongs = page.sections
            .flatMap { it.items }
            .filterIsInstance<SongItem>()
            .map { it.toDesktopTrack() }
        val accent = heroArtwork?.accent ?: Color(0xFF33333D)

        // Full-bleed edge-to-edge Mochy Mobile cinematic artist hero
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
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(28.dp),
                    ) {
                        DesktopArtwork(
                            url = page.artist.thumbnail,
                            size = 180.dp,
                            shape = CircleShape,
                            modifier = Modifier
                                .shadow(24.dp, CircleShape)
                                .border(2.dp, Color.White.copy(alpha = 0.22f), CircleShape),
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("ARTIST", style = DesktopText.Ledger.copy(color = Color.White.copy(alpha = 0.72f)))
                            Text(
                                page.artist.title,
                                style = DesktopText.Hero.copy(fontSize = 38.sp, lineHeight = 42.sp, letterSpacing = (-0.05).em),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val meta = listOfNotNull(page.monthlyListenerCount, page.subscriberCountText).joinToString(" · ")
                            if (meta.isNotBlank()) {
                                Text(meta, style = DesktopText.Section.copy(color = Color.White.copy(alpha = 0.82f)))
                            }
                            if (!page.description.isNullOrBlank()) {
                                Text(
                                    text = page.description!!,
                                    style = DesktopText.Sub.copy(color = Color.White.copy(alpha = 0.68f)),
                                    maxLines = if (expandBio) 14 else 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.clickable { expandBio = !expandBio },
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (topSongs.isNotEmpty()) {
                                    MochyPillButton(
                                        text = "Play",
                                        icon = Icons.Default.PlayArrow,
                                        bright = true,
                                        onClick = { onPlayTracks(topSongs, 0) },
                                    )
                                    MochyPillButton(
                                        text = "Shuffle",
                                        icon = Icons.Default.Shuffle,
                                        onClick = { onPlayTracks(topSongs.shuffled(), 0) },
                                    )
                                    MochyPillButton(
                                        text = "Radio",
                                        icon = Icons.Default.Radio,
                                        onClick = { onStartRadio(topSongs.first()) },
                                    )
                                }
                                MochyPillButton(
                                    text = if (isFollowing) "Following" else "Follow",
                                    icon = if (isFollowing) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                    selected = isFollowing,
                                    onClick = {
                                        onToggleFollow(
                                            DesktopSavedArtist(
                                                id = browseId,
                                                name = page.artist.title,
                                                thumbnailUrl = page.artist.thumbnail,
                                            ),
                                        )
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }

        // Artist sections: Top Songs, Albums, Singles & EPs, Videos, Featured On, Related Artists
        page.sections.filter { it.items.isNotEmpty() }.forEachIndexed { sIdx, section ->
            val sectionKey = "${section.title}_$sIdx"
            val sectionItems = expandedSections[sectionKey] ?: section.items
            val allSongs = sectionItems.all { it is SongItem }
            val isSinglesSection = section.title.contains("single", ignoreCase = true) || section.title.contains("ep", ignoreCase = true)

            item(key = "sec_$sectionKey") {
                Column(
                    modifier = Modifier.padding(horizontal = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            section.title,
                            style = DesktopText.Title.copy(fontSize = 21.sp, letterSpacing = (-0.04).em),
                        )
                        if (section.moreEndpoint != null && !expandedSections.containsKey(sectionKey)) {
                            MochyPillButton(
                                text = "See all",
                                onClick = {
                                    val ep = section.moreEndpoint ?: return@MochyPillButton
                                    scope.launch {
                                        val more = withContext(Dispatchers.IO) {
                                            YouTube.artistItems(ep).getOrNull()?.items.orEmpty()
                                        }
                                        if (more.isNotEmpty()) {
                                            expandedSections[sectionKey] = more
                                        }
                                    }
                                },
                            )
                        }
                    }

                    if (allSongs) {
                        val tracks = sectionItems.filterIsInstance<SongItem>().map { it.toDesktopTrack() }
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            tracks.forEachIndexed { idx, track ->
                                MochyTrackRow(
                                    index = idx,
                                    title = track.title,
                                    subtitle = track.artist,
                                    thumbnailUrl = track.thumbnailUrl,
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
                    } else {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            itemsIndexed(sectionItems, key = { idx, item -> "${item.id}#$idx" }) { _, item ->
                                DesktopMediaCard(
                                    title = item.title,
                                    subtitle = when (item) {
                                        is AlbumItem -> listOfNotNull(
                                            if (isSinglesSection) "Single / EP" else "Album",
                                            item.year?.toString(),
                                        ).joinToString(" · ")
                                        is PlaylistItem -> item.author?.name ?: "Playlist"
                                        is ArtistItem -> "Artist"
                                        is SongItem -> item.artists.joinToString(", ") { it.name }
                                    },
                                    thumbnailUrl = item.thumbnail,
                                    round = item is ArtistItem,
                                    onClick = {
                                        when (item) {
                                            is SongItem -> onPlayTracks(listOf(item.toDesktopTrack()), 0)
                                            is AlbumItem -> onOpenAlbum(
                                                item.browseId,
                                                if (isSinglesSection) "Single / EP" else "Album",
                                            )
                                            is PlaylistItem -> onOpenPlaylist(item.id)
                                            is ArtistItem -> onOpenArtist(DesktopArtistRef(item.title, item.id))
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
