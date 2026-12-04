package com.mochyy.mochymusic.desktop.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.desktop.data.DesktopArtistRef
import com.mochyy.mochymusic.desktop.data.DesktopTrack
import com.mochyy.mochymusic.desktop.data.toDesktopTrack
import com.music.innertube.YouTube
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import com.music.innertube.pages.ExplorePage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class ExploreSearchTab(val label: String, val filter: YouTube.SearchFilter?) {
    ALL("All", null),
    SONGS("Songs", YouTube.SearchFilter.FILTER_SONG),
    ALBUMS("Albums", YouTube.SearchFilter.FILTER_ALBUM),
    ARTISTS("Artists", YouTube.SearchFilter.FILTER_ARTIST),
    PLAYLISTS("Playlists", YouTube.SearchFilter.FILTER_COMMUNITY_PLAYLIST),
}

/**
 * Unified Explore + Search page:
 * - Always-ready Search bar at top with live suggestions, recent searches, and filter tabs
 * - Below: New Release Albums & colorful Moods & Genres when not searching, seamlessly animating to rich results when searching
 */
@Composable
fun DesktopExploreScreen(
    recentSearches: List<String>,
    currentTrackId: String?,
    searchFocus: FocusRequester,
    onRecordSearch: (String) -> Unit,
    onPlayTrack: (DesktopTrack) -> Unit,
    onPlayNext: (DesktopTrack) -> Unit,
    onAddToQueue: (DesktopTrack) -> Unit,
    onRequestDownload: (DesktopTrack) -> Unit,
    onOpenAlbum: (String, String?) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onOpenArtist: (DesktopArtistRef) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf(ExploreSearchTab.ALL) }
    var suggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    var searchResults by remember { mutableStateOf<List<YTItem>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var showingResults by remember { mutableStateOf(false) }

    var explorePage by remember { mutableStateOf<ExplorePage?>(null) }
    var exploreLoading by remember { mutableStateOf(true) }
    var exploreError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun loadExplore() {
        scope.launch {
            exploreLoading = true
            exploreError = null
            val res = withContext(Dispatchers.IO) { YouTube.explore() }
            res.onSuccess { explorePage = it }.onFailure { exploreError = it.message ?: "Failed to load Explore" }
            exploreLoading = false
        }
    }

    fun runSearch(q: String, tab: ExploreSearchTab = activeFilter) {
        val clean = q.trim()
        if (clean.isEmpty()) {
            showingResults = false
            searchResults = emptyList()
            return
        }
        query = clean
        activeFilter = tab
        suggestions = emptyList()
        showingResults = true
        onRecordSearch(clean)
        scope.launch {
            searching = true
            searchResults = withContext(Dispatchers.IO) {
                if (tab.filter != null) {
                    YouTube.search(clean, tab.filter).getOrNull()?.items.orEmpty()
                } else {
                    val songs = YouTube.search(clean, YouTube.SearchFilter.FILTER_SONG).getOrNull()?.items.orEmpty().take(12)
                    val albums = YouTube.search(clean, YouTube.SearchFilter.FILTER_ALBUM).getOrNull()?.items.orEmpty().take(4)
                    val artists = YouTube.search(clean, YouTube.SearchFilter.FILTER_ARTIST).getOrNull()?.items.orEmpty().take(3)
                    songs + albums + artists
                }
            }
            searching = false
        }
    }

    LaunchedEffect(Unit) { loadExplore() }

    LaunchedEffect(query) {
        val clean = query.trim()
        if (clean.length < 2) {
            suggestions = emptyList()
            if (clean.isEmpty()) showingResults = false
            return@LaunchedEffect
        }
        delay(280)
        suggestions = withContext(Dispatchers.IO) {
            YouTube.searchSuggestions(clean).getOrNull()?.queries.orEmpty().take(6)
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Explore & Search", style = DesktopText.Hero)

        // Unified frosted search bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            BasicTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                textStyle = DesktopText.Item,
                cursorBrush = SolidColor(Color.White),
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(searchFocus)
                    .clip(CircleShape)
                    .background(DesktopColors.Pill.copy(alpha = 0.85f))
                    .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
                    .onPreviewKeyEvent { ev ->
                        if (ev.type == KeyEventType.KeyDown && (ev.key == Key.Enter || ev.key == Key.NumPadEnter)) {
                            runSearch(query)
                            true
                        } else {
                            false
                        }
                    }
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                decorationBox = { inner ->
                    if (query.isEmpty()) Text("Search songs, albums, artists, moods… (⌘/Ctrl+F)", style = DesktopText.Sub)
                    inner()
                },
            )
            MochyPillButton(text = "Search", icon = Icons.Default.Search, bright = true, onClick = { runSearch(query) })
            if (query.isNotEmpty() || showingResults) {
                MochyPillButton(
                    text = "Clear",
                    icon = Icons.Default.Close,
                    onClick = {
                        query = ""
                        suggestions = emptyList()
                        showingResults = false
                        searchResults = emptyList()
                    },
                )
            }
        }

        // Live suggestions or recent searches
        if (suggestions.isNotEmpty() && !searching) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(suggestions, key = { it }) { sug ->
                    MochyPillButton(text = sug, onClick = { runSearch(sug) })
                }
            }
        } else if (!showingResults && recentSearches.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(recentSearches, key = { it }) { chip ->
                    MochyPillButton(text = chip, onClick = { runSearch(chip) })
                }
            }
        }

        AnimatedContent(
            targetState = showingResults,
            transitionSpec = { fadeIn(tween(240, easing = MochyEase)) togetherWith fadeOut(tween(160)) },
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) { inSearchMode ->
            if (inSearchMode) {
                Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ExploreSearchTab.entries.forEach { tab ->
                            MochyPillButton(
                                text = tab.label,
                                bright = activeFilter == tab,
                                onClick = {
                                    activeFilter = tab
                                    if (query.isNotBlank()) runSearch(query, tab)
                                },
                            )
                        }
                    }
                    when {
                        searching -> Text("Searching…", style = DesktopText.Section)
                        searchResults.isEmpty() -> Text("No results found for \"$query\".", style = DesktopText.Section)
                        else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                            itemsIndexed(searchResults, key = { idx, item -> "${item.id}#$idx" }) { idx, item ->
                                val songTrack = (item as? SongItem)?.toDesktopTrack()
                                val rowArtists = when (item) {
                                    is SongItem -> item.artists.map { DesktopArtistRef(it.name, it.id) }
                                    is AlbumItem -> item.artists?.map { DesktopArtistRef(it.name, it.id) }.orEmpty()
                                    else -> emptyList()
                                }
                                MochyTrackRow(
                                    index = idx,
                                    title = item.title,
                                    subtitle = when (item) {
                                        is SongItem -> item.artists.joinToString(", ") { it.name }
                                        is AlbumItem -> "Album · ${item.artists?.joinToString(", ") { it.name } ?: item.year?.toString().orEmpty()}"
                                        is PlaylistItem -> "Playlist · ${item.author?.name ?: item.songCountText.orEmpty()}"
                                        is ArtistItem -> "Artist"
                                    },
                                    thumbnailUrl = item.thumbnail,
                                    durationSec = (item as? SongItem)?.duration ?: 0,
                                    isCurrent = item.id == currentTrackId,
                                    artists = rowArtists,
                                    onOpenArtist = onOpenArtist,
                                    onPlayNext = songTrack?.let { t -> { onPlayNext(t) } },
                                    onAddToQueue = songTrack?.let { t -> { onAddToQueue(t) } },
                                    onDownload = songTrack?.let { t -> { onRequestDownload(t) } },
                                    onClick = {
                                        when (item) {
                                            is SongItem -> onPlayTrack(item.toDesktopTrack())
                                            is AlbumItem -> onOpenAlbum(item.browseId, null)
                                            is PlaylistItem -> onOpenPlaylist(item.id)
                                            is ArtistItem -> onOpenArtist(DesktopArtistRef(item.title, item.id))
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(24.dp),
                ) {
                    when {
                        exploreLoading && explorePage == null -> item(key = "loading") {
                            Text("Loading Explore…", style = DesktopText.Section)
                        }
                        exploreError != null && explorePage == null -> item(key = "error") {
                            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text(exploreError ?: "Failed to load", style = DesktopText.Section)
                                MochyPillButton(text = "Retry", icon = Icons.Default.Refresh, bright = true, onClick = ::loadExplore)
                            }
                        }
                        else -> {
                            val explore = explorePage ?: return@LazyColumn
                            if (explore.newReleaseAlbums.isNotEmpty()) {
                                item(key = "new_releases") {
                                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                        Text("New Release Albums", style = DesktopText.Section)
                                        LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                            items(explore.newReleaseAlbums, key = { it.browseId }) { album ->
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
                            if (explore.moodAndGenres.isNotEmpty()) {
                                item(key = "genres_title") { Text("Moods & Genres", style = DesktopText.Section) }
                                val chunked = explore.moodAndGenres.chunked(4)
                                items(chunked.size, key = { "row_$it" }) { rowIdx ->
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        chunked[rowIdx].forEach { item ->
                                            val stripe = Color(item.stripeColor.toInt() or 0xFF000000.toInt())
                                            Row(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(56.dp)
                                                    .clip(RoundedCornerShape(14.dp))
                                                    .background(DesktopColors.Surface.copy(alpha = 0.85f))
                                                    .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(14.dp))
                                                    .clickable { runSearch(item.title, ExploreSearchTab.SONGS) },
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Box(modifier = Modifier.width(6.dp).fillMaxHeight().background(stripe))
                                                Spacer(Modifier.width(12.dp))
                                                Text(
                                                    text = item.title,
                                                    style = DesktopText.Item,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.padding(end = 10.dp),
                                                )
                                            }
                                        }
                                        repeat(4 - chunked[rowIdx].size) { Spacer(Modifier.weight(1f)) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
