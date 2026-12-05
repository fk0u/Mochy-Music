package com.mochyy.mochymusic.desktop.ui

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.desktop.data.DesktopArtistRef
import com.mochyy.mochymusic.desktop.data.DesktopAudioQuality
import com.mochyy.mochymusic.desktop.data.DesktopLogger
import com.mochyy.mochymusic.desktop.data.DesktopLyricsAlignment
import com.mochyy.mochymusic.desktop.data.DesktopLyricsProvider
import com.mochyy.mochymusic.desktop.data.DesktopPersistedState
import com.mochyy.mochymusic.desktop.data.DesktopPlaylist
import com.mochyy.mochymusic.desktop.data.DesktopSavedAlbum
import com.mochyy.mochymusic.desktop.data.DesktopSavedArtist
import com.mochyy.mochymusic.desktop.data.DesktopSettings
import com.mochyy.mochymusic.desktop.data.DesktopTrack
import com.mochyy.mochymusic.desktop.data.LogLevel
import com.mochyy.mochymusic.desktop.data.toDesktopTrack
import com.mochyy.mochymusic.desktop.ml.ExplorationMode
import com.mochyy.mochymusic.desktop.ml.MochyRecommendationEngine
import com.mochyy.mochymusic.desktop.ml.PersonalizedMix
import com.mochyy.mochymusic.desktop.ml.PersonalizedMixGenerator
import com.music.innertube.YouTube
import com.music.innertube.models.AlbumItem
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.PlaylistItem
import com.music.innertube.models.SongItem
import com.music.innertube.models.YTItem
import com.music.innertube.pages.HomePage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface DesktopDetailTarget {
    data class Album(val browseId: String, val releaseHint: String? = null) : DesktopDetailTarget
    data class Playlist(val playlistId: String) : DesktopDetailTarget
    data class Artist(val browseId: String) : DesktopDetailTarget
    data class Mix(val mix: PersonalizedMix) : DesktopDetailTarget
}

@Composable
private fun MochySectionHeader(title: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            title,
            style = DesktopText.Title.copy(fontSize = 21.sp, letterSpacing = (-0.04).em),
        )
        Spacer(Modifier.width(4.dp))
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = DesktopColors.TextMuted,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
fun DesktopHomeScreen(
    persisted: DesktopPersistedState,
    mlEngine: MochyRecommendationEngine,
    mlMode: ExplorationMode,
    onSelectMlMode: (ExplorationMode) -> Unit,
    onPlayTrack: (DesktopTrack) -> Unit,
    onPlayTracks: (List<DesktopTrack>, Int) -> Unit,
    onOpenMix: (PersonalizedMix) -> Unit,
    onOpenAlbum: (String, String?) -> Unit,
    onOpenPlaylist: (String) -> Unit,
    onOpenArtist: (DesktopArtistRef) -> Unit,
) {
    val recentTracks = persisted.recentTracks
    val playCounts = persisted.playCounts
    var homePage by remember { mutableStateOf<HomePage?>(null) }
    var expandedPool by remember { mutableStateOf<List<DesktopTrack>>(emptyList()) }
    var selectedChip by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun load(params: String? = null, chipTitle: String? = null) {
        scope.launch {
            loading = true
            error = null
            selectedChip = chipTitle
            val res = withContext(Dispatchers.IO) { YouTube.home(params = params) }
            res.onSuccess { homePage = it }.onFailure { error = it.message ?: "Failed to load home" }
            loading = false
        }
    }

    LaunchedEffect(Unit) { load() }

    val homeSongs = remember(homePage) {
        homePage?.sections
            ?.asSequence()
            ?.flatMap { it.items.asSequence() }
            ?.filterIsInstance<SongItem>()
            ?.map { it.toDesktopTrack() }
            ?.toList()
            .orEmpty()
    }

    // Expand candidate pool asynchronously via YouTube Radio seeds so Discover Weekly & Daily Mixes have fresh songs
    LaunchedEffect(homeSongs, recentTracks.firstOrNull()?.id) {
        val seedPool = (homeSongs + persisted.likedTracks + recentTracks).distinctBy { it.id }
        if (expandedPool.isEmpty() && seedPool.isNotEmpty()) {
            expandedPool = seedPool
        }
        val expanded = PersonalizedMixGenerator.expandCandidatePool(persisted, homeSongs)
        if (expanded.isNotEmpty()) {
            expandedPool = expanded
        }
    }

    val heroTracks: List<DesktopTrack> = remember(recentTracks, homeSongs) {
        (recentTracks.take(4) + homeSongs).distinctBy { it.id }.take(6)
    }
    val topGlowCovers = remember(heroTracks) { heroTracks.mapNotNull { it.thumbnailUrl }.take(2) }

    val personalizedMixes = remember(expandedPool, persisted.likedTracks, recentTracks, playCounts) {
        PersonalizedMixGenerator.generateMixes(mlEngine, persisted, expandedPool)
    }

    // Diverse "For You" picks: strictly excludes the 4 most recently played tracks & caps max 2 per artist (MMR)
    val mlSmartMix = remember(expandedPool, recentTracks, playCounts, mlMode) {
        val excludeRecent = recentTracks.take(4).map { it.id }.toSet()
        val ranked = mlEngine.rankCandidates(
            candidates = expandedPool,
            playCounts = playCounts,
            excludeIds = excludeRecent,
            limit = 28,
        ).map { it.track }
        PersonalizedMixGenerator.diversify(ranked, limit = 12, maxPerArtist = 2)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // 1:1 Mochy Android HomeTopGlow hanging from top edge (seamless fade, zero hard seam)
        MochyHomeTopGlow(coverUrls = topGlowCovers, height = 340.dp)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 32.dp, vertical = 26.dp),
            verticalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            if (heroTracks.isNotEmpty()) {
                item(key = "hero") {
                    MochyHeroCarousel(
                        tracks = heroTracks,
                        label = if (recentTracks.isNotEmpty()) "LISTEN NOW" else "MOCHY PICK",
                        onOpenArtist = onOpenArtist,
                        onPlay = onPlayTrack,
                    )
                }
            }

            if (personalizedMixes.isNotEmpty()) {
                item(key = "made_for_you_mixes") {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        MochySectionHeader("Made For You")
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            items(personalizedMixes, key = { it.id }) { mix ->
                                MochyMixCard(
                                    mix = mix,
                                    onPlayMix = { onPlayTracks(mix.tracks, 0) },
                                    onOpenMix = { onOpenMix(mix) },
                                )
                            }
                        }
                    }
                }
            }

            if (mlSmartMix.isNotEmpty()) {
                item(key = "ml_smart_mix") {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        MochySectionHeader("For You")
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            items(mlSmartMix, key = { "ml_${it.id}" }) { track ->
                                val firstArtist = track.resolvedArtists().firstOrNull()
                                DesktopMediaCard(
                                    title = track.title,
                                    subtitle = track.artist,
                                    thumbnailUrl = track.thumbnailUrl,
                                    onSubtitleClick = firstArtist?.let { a -> { onOpenArtist(a) } },
                                    onClick = { onPlayTrack(track) },
                                )
                            }
                        }
                    }
                }
            }

            if (recentTracks.isNotEmpty()) {
            item(key = "recent") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    MochySectionHeader("Recently Played")
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        items(recentTracks, key = { it.id }) { track ->
                            val firstArtist = track.resolvedArtists().firstOrNull()
                            DesktopMediaCard(
                                title = track.title,
                                subtitle = track.artist,
                                thumbnailUrl = track.thumbnailUrl,
                                onSubtitleClick = firstArtist?.let { a -> { onOpenArtist(a) } },
                                onClick = { onPlayTrack(track) },
                            )
                        }
                    }
                }
            }
        }

        when {
            loading && homePage == null -> item(key = "loading") {
                Text("Loading recommendations…", style = DesktopText.Section)
            }
            error != null && homePage == null -> item(key = "err") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(error ?: "Failed to load", style = DesktopText.Section)
                    MochyPillButton(text = "Retry", icon = Icons.Default.Refresh, bright = true, onClick = { load() })
                }
            }
            else -> {
                val sections = homePage?.sections.orEmpty().filter { it.items.isNotEmpty() }
                itemsIndexed(sections, key = { idx, s -> "${s.title}#$idx" }) { _, section ->
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        MochySectionHeader(section.title)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            itemsIndexed(section.items, key = { idx, item -> "${item.id}#$idx" }) { _, item ->
                                val cardArtist: DesktopArtistRef? = when (item) {
                                    is SongItem -> item.artists.firstOrNull()?.let { DesktopArtistRef(it.name, it.id) }
                                    is AlbumItem -> item.artists?.firstOrNull()?.let { DesktopArtistRef(it.name, it.id) }
                                    else -> null
                                }
                                DesktopMediaCard(
                                    title = item.title,
                                    subtitle = item.desktopSubtitle(),
                                    thumbnailUrl = item.thumbnail,
                                    round = item is ArtistItem,
                                    onSubtitleClick = cardArtist?.let { a -> { onOpenArtist(a) } },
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
            }
        }
    }
    }
}

private enum class LibraryTab(val label: String) {
    LIKED("Liked Songs"),
    DOWNLOADS("Offline"),
    ARTISTS("Artists"),
    ALBUMS("Albums & EPs"),
    RECENT("History"),
    PLAYLISTS("Playlists"),
    RECAP("Recap"),
}

@Composable
fun DesktopLibraryScreen(
    likedTracks: List<DesktopTrack>,
    downloadedTracks: List<DesktopTrack>,
    recentTracks: List<DesktopTrack>,
    followedArtists: List<DesktopSavedArtist>,
    savedAlbums: List<DesktopSavedAlbum>,
    playlists: List<DesktopPlaylist>,
    playCounts: Map<String, Int>,
    totalPlays: Int,
    currentTrackId: String?,
    onPlayTracks: (List<DesktopTrack>, Int) -> Unit,
    onPlayNext: (DesktopTrack) -> Unit,
    onAddToQueue: (DesktopTrack) -> Unit,
    onRemoveDownload: (String) -> Unit,
    onOpenDownloadsFolder: () -> Unit,
    onClearHistory: () -> Unit,
    onCreatePlaylist: (String) -> Unit,
    onDeletePlaylist: (String) -> Unit,
    onOpenArtist: (DesktopArtistRef) -> Unit,
    onOpenAlbum: (String, String?) -> Unit,
) {
    var tab by remember { mutableStateOf(LibraryTab.LIKED) }
    var filterQuery by remember { mutableStateOf("") }
    var newPlaylistName by remember { mutableStateOf("") }
    var selectedPlaylistId by remember { mutableStateOf<String?>(null) }

    val cleanFilter = filterQuery.trim()
    val filteredLiked = remember(likedTracks, cleanFilter) {
        if (cleanFilter.isEmpty()) likedTracks
        else likedTracks.filter { it.title.contains(cleanFilter, true) || it.artist.contains(cleanFilter, true) }
    }
    val filteredDownloads = remember(downloadedTracks, cleanFilter) {
        if (cleanFilter.isEmpty()) downloadedTracks
        else downloadedTracks.filter { it.title.contains(cleanFilter, true) || it.artist.contains(cleanFilter, true) }
    }
    val filteredRecent = remember(recentTracks, cleanFilter) {
        if (cleanFilter.isEmpty()) recentTracks
        else recentTracks.filter { it.title.contains(cleanFilter, true) || it.artist.contains(cleanFilter, true) }
    }
    val filteredArtists = remember(followedArtists, cleanFilter) {
        if (cleanFilter.isEmpty()) followedArtists
        else followedArtists.filter { it.name.contains(cleanFilter, true) }
    }
    val filteredAlbums = remember(savedAlbums, cleanFilter) {
        if (cleanFilter.isEmpty()) savedAlbums
        else savedAlbums.filter { it.title.contains(cleanFilter, true) || it.artistName.contains(cleanFilter, true) }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(28.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("Library", style = DesktopText.Hero)
            // Compact Mochy Recap Stats strip
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(DesktopColors.Surface)
                    .border(1.dp, DesktopColors.Border, CircleShape)
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Text("$totalPlays PLAYS", style = DesktopText.Ledger.copy(color = Color.White))
                Text("${likedTracks.size} LIKED", style = DesktopText.Ledger)
                Text("${downloadedTracks.size} OFFLINE", style = DesktopText.Ledger)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LibraryTab.entries.forEach { t ->
                    MochyPillButton(text = t.label, bright = tab == t, onClick = { tab = t; selectedPlaylistId = null })
                }
            }
            if (tab != LibraryTab.RECAP) {
                BasicTextField(
                    value = filterQuery,
                    onValueChange = { filterQuery = it },
                    singleLine = true,
                    textStyle = DesktopText.Sub.copy(color = Color.White),
                    cursorBrush = SolidColor(Color.White),
                    modifier = Modifier
                        .width(210.dp)
                        .clip(CircleShape)
                        .background(DesktopColors.Pill)
                        .border(1.dp, DesktopColors.PillEdge, CircleShape)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    decorationBox = { inner ->
                        if (filterQuery.isEmpty()) Text("Filter library…", style = DesktopText.Sub)
                        inner()
                    },
                )
            }
        }

        when (tab) {
            LibraryTab.DOWNLOADS -> {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${filteredDownloads.size} OFFLINE TRACKS", style = DesktopText.Ledger)
                    if (filteredDownloads.isNotEmpty()) {
                        MochyPillButton(text = "Play All", icon = Icons.Default.PlayArrow, bright = true, onClick = { onPlayTracks(filteredDownloads, 0) })
                    }
                    MochyPillButton(text = "Open Folder", icon = Icons.Default.FolderOpen, onClick = onOpenDownloadsFolder)
                }
                if (filteredDownloads.isEmpty()) {
                    Text("Open Now Playing (⌘E) and click Download to save songs for offline playback.", style = DesktopText.Sub)
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        itemsIndexed(filteredDownloads, key = { _, t -> t.id }) { idx, track ->
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Column(modifier = Modifier.weight(1f)) {
                                    MochyTrackRow(
                                        index = idx,
                                        title = track.title,
                                        subtitle = "${track.artist} · Offline ${track.downloadFormat?.badge ?: "AAC"}",
                                        thumbnailUrl = track.thumbnailUrl,
                                        durationSec = track.durationSec,
                                        isCurrent = track.id == currentTrackId,
                                        artists = track.resolvedArtists(),
                                        onOpenArtist = onOpenArtist,
                                        onPlayNext = { onPlayNext(track) },
                                        onAddToQueue = { onAddToQueue(track) },
                                        onClick = { onPlayTracks(filteredDownloads, idx) },
                                    )
                                }
                                IconButton(onClick = { onRemoveDownload(track.id) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete offline file", tint = DesktopColors.TextMuted)
                                }
                            }
                        }
                    }
                }
            }
            LibraryTab.ARTISTS -> {
                if (filteredArtists.isEmpty()) {
                    Text("Open any artist page and click Follow to save your favorite artists here.", style = DesktopText.Sub)
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        val rows = filteredArtists.chunked(5)
                        items(rows.size, key = { "art_row_$it" }) { rIdx ->
                            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                                rows[rIdx].forEach { artist ->
                                    DesktopMediaCard(
                                        title = artist.name,
                                        subtitle = "Artist",
                                        thumbnailUrl = artist.thumbnailUrl,
                                        round = true,
                                        onClick = { onOpenArtist(DesktopArtistRef(artist.name, artist.id)) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            LibraryTab.ALBUMS -> {
                if (filteredAlbums.isEmpty()) {
                    Text("Open any Album, EP, or Single page and click Save to build your collection.", style = DesktopText.Sub)
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        val rows = filteredAlbums.chunked(5)
                        items(rows.size, key = { "alb_row_$it" }) { rIdx ->
                            Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                                rows[rIdx].forEach { alb ->
                                    DesktopMediaCard(
                                        title = alb.title,
                                        subtitle = listOfNotNull(alb.artistName, alb.year?.toString()).joinToString(" · "),
                                        thumbnailUrl = alb.thumbnailUrl,
                                        badge = alb.releaseType,
                                        onSubtitleClick = { onOpenArtist(DesktopArtistRef(alb.artistName, alb.artistId)) },
                                        onClick = { onOpenAlbum(alb.browseId, alb.releaseType) },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            LibraryTab.LIKED -> {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${filteredLiked.size} SONGS", style = DesktopText.Ledger)
                    if (filteredLiked.isNotEmpty()) {
                        MochyPillButton(text = "Play All", icon = Icons.Default.PlayArrow, bright = true, onClick = { onPlayTracks(filteredLiked, 0) })
                        MochyPillButton(text = "Shuffle", icon = Icons.Default.Shuffle, onClick = { onPlayTracks(filteredLiked.shuffled(), 0) })
                    }
                }
                if (filteredLiked.isEmpty()) {
                    Text("Click the heart icon in the player bar to save songs here.", style = DesktopText.Sub)
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        itemsIndexed(filteredLiked, key = { _, t -> t.id }) { idx, track ->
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
                                onClick = { onPlayTracks(filteredLiked, idx) },
                            )
                        }
                    }
                }
            }
            LibraryTab.RECENT -> {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("${filteredRecent.size} RECENTLY PLAYED", style = DesktopText.Ledger)
                    if (recentTracks.isNotEmpty()) {
                        MochyPillButton(text = "Clear History", icon = Icons.Default.Delete, onClick = onClearHistory)
                    }
                }
                if (filteredRecent.isEmpty()) {
                    Text("Songs you play will appear here.", style = DesktopText.Sub)
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        itemsIndexed(filteredRecent, key = { _, t -> t.id }) { idx, track ->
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
                                onClick = { onPlayTracks(filteredRecent, idx) },
                            )
                        }
                    }
                }
            }
            LibraryTab.RECAP -> {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    item(key = "recap_view") {
                        MochyRecapView(
                            recentTracks = recentTracks,
                            likedTracks = likedTracks,
                            downloadedCount = downloadedTracks.size,
                            playCounts = playCounts,
                            onPlayTracks = onPlayTracks,
                            onOpenArtist = onOpenArtist,
                        )
                    }
                }
            }
            LibraryTab.PLAYLISTS -> {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BasicTextField(
                        value = newPlaylistName,
                        onValueChange = { newPlaylistName = it },
                        singleLine = true,
                        textStyle = DesktopText.Item,
                        cursorBrush = SolidColor(Color.White),
                        modifier = Modifier
                            .width(280.dp)
                            .clip(CircleShape)
                            .background(DesktopColors.Pill)
                            .border(1.dp, DesktopColors.PillEdge, CircleShape)
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        decorationBox = { inner ->
                            if (newPlaylistName.isEmpty()) Text("New playlist name…", style = DesktopText.Sub)
                            inner()
                        },
                    )
                    MochyPillButton(
                        text = "Create",
                        icon = Icons.Default.Add,
                        bright = true,
                        onClick = {
                            if (newPlaylistName.isNotBlank()) {
                                onCreatePlaylist(newPlaylistName)
                                newPlaylistName = ""
                            }
                        },
                    )
                }
                val activePl = playlists.firstOrNull { it.id == selectedPlaylistId }
                if (activePl != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        MochyPillButton(text = "All Playlists", icon = Icons.AutoMirrored.Filled.ArrowBack, onClick = { selectedPlaylistId = null })
                        Text(activePl.name, style = DesktopText.Title)
                        if (activePl.tracks.isNotEmpty()) {
                            MochyPillButton(text = "Play", icon = Icons.Default.PlayArrow, bright = true, onClick = { onPlayTracks(activePl.tracks, 0) })
                        }
                    }
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        itemsIndexed(activePl.tracks, key = { idx, t -> "${t.id}#$idx" }) { idx, track ->
                            MochyTrackRow(
                                index = idx,
                                title = track.title,
                                subtitle = track.artist,
                                thumbnailUrl = track.thumbnailUrl,
                                durationSec = track.durationSec,
                                isCurrent = track.id == currentTrackId,
                                artists = track.resolvedArtists(),
                                onOpenArtist = onOpenArtist,
                                onClick = { onPlayTracks(activePl.tracks, idx) },
                            )
                        }
                    }
                } else if (playlists.isEmpty()) {
                    Text("No custom playlists yet. Create one above!", style = DesktopText.Sub)
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(playlists, key = { it.id }) { pl ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(DesktopColors.Surface)
                                    .border(1.dp, DesktopColors.Border, RoundedCornerShape(14.dp))
                                    .clickable { selectedPlaylistId = pl.id }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                DesktopArtwork(url = pl.tracks.firstOrNull()?.thumbnailUrl, size = 46.dp, shape = RoundedCornerShape(10.dp))
                                Spacer(Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(pl.name, style = DesktopText.Item)
                                    Text("${pl.tracks.size} songs", style = DesktopText.Sub)
                                }
                                IconButton(onClick = { onDeletePlaylist(pl.id) }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete", tint = DesktopColors.TextMuted)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DesktopDetailScreen(
    target: DesktopDetailTarget,
    currentTrackId: String?,
    onBack: () -> Unit,
    onPlayTracks: (List<DesktopTrack>, Int) -> Unit,
    onPlayNext: (DesktopTrack) -> Unit,
    onAddToQueue: (DesktopTrack) -> Unit,
    onRequestDownload: (DesktopTrack) -> Unit,
    onAddAllToQueue: (List<DesktopTrack>) -> Unit,
    onOpenAlbum: (String, String?) -> Unit,
    onOpenArtist: (DesktopArtistRef) -> Unit,
) {
    var title by remember(target) { mutableStateOf("") }
    var subtitle by remember(target) { mutableStateOf("") }
    var description by remember(target) { mutableStateOf<String?>(null) }
    var coverUrl by remember(target) { mutableStateOf<String?>(null) }
    var tracks by remember(target) { mutableStateOf<List<DesktopTrack>>(emptyList()) }
    var otherVersions by remember(target) { mutableStateOf<List<AlbumItem>>(emptyList()) }
    var accent by remember(target) { mutableStateOf(Color(0xFF2D2D36)) }
    var loading by remember(target) { mutableStateOf(true) }

    LaunchedEffect(target) {
        loading = true
        when (target) {
            is DesktopDetailTarget.Album -> {
                val page = withContext(Dispatchers.IO) { YouTube.album(target.browseId).getOrNull() }
                if (page != null) {
                    title = page.album.title
                    subtitle = listOfNotNull(
                        page.album.artists?.joinToString(", ") { it.name },
                        page.album.year?.toString(),
                    ).joinToString(" · ")
                    description = page.description
                    coverUrl = page.album.thumbnail
                    tracks = page.songs.map { it.toDesktopTrack() }
                    otherVersions = page.otherVersions
                }
            }
            is DesktopDetailTarget.Playlist -> {
                val page = withContext(Dispatchers.IO) { YouTube.playlist(target.playlistId).getOrNull() }
                if (page != null) {
                    title = page.playlist.title
                    subtitle = page.playlist.author?.name ?: page.playlist.songCountText.orEmpty()
                    coverUrl = page.playlist.thumbnail
                    tracks = page.songs.map { it.toDesktopTrack() }
                }
            }
            is DesktopDetailTarget.Artist, is DesktopDetailTarget.Mix -> Unit
        }
        loading = false
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(28.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item(key = "back") {
            MochyPillButton(text = "Back", icon = Icons.AutoMirrored.Filled.ArrowBack, onClick = onBack)
        }

        item(key = "header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(
                        Brush.horizontalGradient(
                            0f to accent.copy(alpha = 0.34f),
                            0.6f to DesktopColors.Surface,
                            1f to DesktopColors.Card,
                        ),
                    )
                    .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(22.dp))
                    .padding(24.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DesktopArtwork(
                    url = coverUrl,
                    size = 190.dp,
                    shape = RoundedCornerShape(18.dp),
                    onAccentLoaded = { accent = it },
                    modifier = Modifier.border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(18.dp)),
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        if (target is DesktopDetailTarget.Album) "ALBUM" else "PLAYLIST",
                        style = DesktopText.Ledger.copy(color = Color.White.copy(alpha = 0.72f)),
                    )
                    Text(title.ifBlank { "Loading…" }, style = DesktopText.Hero, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (subtitle.isNotBlank()) Text(subtitle, style = DesktopText.Section)
                    if (!description.isNullOrBlank()) {
                        Text(description!!, style = DesktopText.Sub, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                    if (tracks.isNotEmpty()) {
                        val totalMin = tracks.sumOf { it.durationSec } / 60
                        Text("${tracks.size} SONGS · $totalMin MIN", style = DesktopText.Ledger)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MochyPillButton(text = "Play All", icon = Icons.Default.PlayArrow, bright = true, onClick = { onPlayTracks(tracks, 0) })
                            MochyPillButton(text = "Shuffle", icon = Icons.Default.Shuffle, onClick = { onPlayTracks(tracks.shuffled(), 0) })
                            MochyPillButton(text = "+ Queue", onClick = { onAddAllToQueue(tracks) })
                        }
                    }
                }
            }
        }

        if (loading) {
            item(key = "loading") { Text("Loading tracks…", style = DesktopText.Section) }
        } else {
            itemsIndexed(tracks, key = { idx, t -> "${t.id}#$idx" }) { idx, track ->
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

            if (otherVersions.isNotEmpty()) {
                item(key = "other_versions") {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        MochySectionHeader("Other Versions")
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                            items(otherVersions, key = { it.browseId }) { album ->
                                DesktopMediaCard(
                                    title = album.title,
                                    subtitle = album.year?.toString() ?: "Album",
                                    thumbnailUrl = album.thumbnail,
                                    onClick = { onOpenAlbum(album.browseId, null) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DesktopSettingsScreen(
    settings: DesktopSettings,
    sleepRemainingMinutes: Int?,
    onSelectQuality: (DesktopAudioQuality) -> Unit,
    onSelectDownloadFormat: (com.mochyy.mochymusic.desktop.data.DownloadFormat) -> Unit,
    onSelectLyricsProvider: (DesktopLyricsProvider) -> Unit,
    onSelectLyricsAlignment: (DesktopLyricsAlignment) -> Unit,
    onOpenEqualizer: () -> Unit,
    onToggleAmbientBlur: () -> Unit,
    onCycleSleepTimer: () -> Unit,
    onExportDeviceLog: () -> Unit,
    onOpenLogsFolder: () -> Unit,
    onClearDeviceLogs: () -> Unit,
) {
    val arch = remember { "${System.getProperty("os.name")} · ${System.getProperty("os.arch")}" }
    val logEntries by DesktopLogger.entries.collectAsState()
    var logFilter by remember { mutableStateOf<LogLevel?>(null) }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "title") { Text("Settings", style = DesktopText.Hero) }
        item(key = "quality") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(DesktopColors.Surface.copy(alpha = 0.88f))
                    .border(1.dp, DesktopColors.Border, RoundedCornerShape(18.dp))
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val engineLabel = if (com.mochyy.mochymusic.desktop.playback.isWindows()) {
                    "Audio Quality · Native Windows MediaPlayer"
                } else {
                    "Audio Quality · Native macOS AVFoundation"
                }
                Text(engineLabel, style = DesktopText.Section)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    DesktopAudioQuality.entries.forEach { q ->
                        MochyPillButton(
                            text = q.label,
                            bright = q == settings.audioQuality,
                            onClick = { onSelectQuality(q) },
                        )
                    }
                }
            }
        }
        item(key = "download_format") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(DesktopColors.Surface.copy(alpha = 0.88f))
                    .border(1.dp, DesktopColors.Border, RoundedCornerShape(18.dp))
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Default Download Format (Offline Music)", style = DesktopText.Section)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    com.mochyy.mochymusic.desktop.data.DownloadFormat.entries.forEach { fmt ->
                        MochyPillButton(
                            text = fmt.badge,
                            bright = fmt == settings.defaultDownloadFormat,
                            onClick = { onSelectDownloadFormat(fmt) },
                        )
                    }
                }
                Text("M4A/AAC & ALAC work natively on macOS. FLAC & MP3 320k use FFmpeg when installed.", style = DesktopText.Sub)
            }
        }
        item(key = "equalizer") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(DesktopColors.Surface.copy(alpha = 0.88f))
                    .border(1.dp, DesktopColors.Border, RoundedCornerShape(18.dp))
                    .padding(20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Audio Lab · 5-Band Equalizer", style = DesktopText.Section)
                    Text("Real-time 60Hz–14kHz stereo biquad DSP with presets (Bass Boost, Vocal, Electronic).", style = DesktopText.Sub)
                }
                MochyPillButton(
                    text = if (settings.eqEnabled) "EQ ON · Edit" else "Open EQ",
                    bright = settings.eqEnabled,
                    onClick = onOpenEqualizer,
                )
            }
        }
        item(key = "lyrics_settings") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(DesktopColors.Surface.copy(alpha = 0.88f))
                    .border(1.dp, DesktopColors.Border, RoundedCornerShape(18.dp))
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Lyrics Source & Alignment", style = DesktopText.Section)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    DesktopLyricsProvider.entries.forEach { prov ->
                        MochyPillButton(
                            text = prov.label,
                            bright = prov == settings.lyricsProvider,
                            onClick = { onSelectLyricsProvider(prov) },
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Alignment:", style = DesktopText.Sub)
                    DesktopLyricsAlignment.entries.forEach { align ->
                        MochyPillButton(
                            text = align.label,
                            bright = align == settings.lyricsAlignment,
                            onClick = { onSelectLyricsAlignment(align) },
                        )
                    }
                }
            }
        }
        item(key = "ambient_blur") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(DesktopColors.Surface.copy(alpha = 0.88f))
                    .border(1.dp, DesktopColors.Border, RoundedCornerShape(18.dp))
                    .padding(20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Immersive Ambient Light & Blur Motion", style = DesktopText.Section)
                    Text("Animated 3-color artwork glow & depth-blurred lyrics in Now Playing.", style = DesktopText.Sub)
                }
                MochyPillButton(
                    text = if (settings.immersiveAmbientBlur) "ON" else "OFF",
                    bright = settings.immersiveAmbientBlur,
                    onClick = onToggleAmbientBlur,
                )
            }
        }
        item(key = "sleep") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(DesktopColors.Surface)
                    .border(1.dp, DesktopColors.Border, RoundedCornerShape(18.dp))
                    .padding(20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Sleep Timer", style = DesktopText.Section)
                    Text("Automatically pause music after 15, 30, or 60 minutes.", style = DesktopText.Sub)
                }
                MochyPillButton(
                    text = sleepRemainingMinutes?.let { "$it min" } ?: "Off",
                    bright = sleepRemainingMinutes != null,
                    onClick = onCycleSleepTimer,
                )
            }
        }
        item(key = "shortcuts") {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(DesktopColors.Surface)
                    .border(1.dp, DesktopColors.Border, RoundedCornerShape(18.dp))
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text("Keyboard Shortcuts", style = DesktopText.Section)
                Text("Space: Play/Pause · ⌘/Ctrl+F: Search · ⌘/Ctrl+E: Full-Screen Player · ⌘/Ctrl+L: Lyrics · ⌘/Ctrl+←/→: Prev/Next · ⌘/Ctrl+↑/↓: Volume", style = DesktopText.Sub)
                Text("macOS Media Keys & Control Center artwork, plus native Windows MediaPlayer are supported out of the box.", style = DesktopText.Sub)
            }
        }
        item(key = "device_logs") {
            val filteredLogs = remember(logEntries, logFilter) {
                val list = if (logFilter == null) logEntries else logEntries.filter { it.level == logFilter }
                list.takeLast(14).asReversed()
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(DesktopColors.Surface.copy(alpha = 0.88f))
                    .border(1.dp, DesktopColors.Border, RoundedCornerShape(18.dp))
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("Device Diagnostics & Persistent Logs", style = DesktopText.Section)
                        Text(DesktopLogger.logFile.absolutePath, style = DesktopText.Ledger)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MochyPillButton(text = "Save Log to Desktop", bright = true, onClick = onExportDeviceLog)
                        MochyPillButton(text = "Open Folder", icon = Icons.Default.FolderOpen, onClick = onOpenLogsFolder)
                        MochyPillButton(text = "Clear", icon = Icons.Default.Delete, onClick = onClearDeviceLogs)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MochyPillButton(text = "All (${logEntries.size})", bright = logFilter == null, onClick = { logFilter = null })
                    LogLevel.entries.forEach { lvl ->
                        MochyPillButton(
                            text = lvl.tag,
                            bright = logFilter == lvl,
                            onClick = { logFilter = if (logFilter == lvl) null else lvl },
                        )
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.Black.copy(alpha = 0.72f))
                        .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    if (filteredLogs.isEmpty()) {
                        Text("No log entries recorded yet.", style = DesktopText.Ledger)
                    } else {
                        filteredLogs.forEach { entry ->
                            val color = when (entry.level) {
                                LogLevel.ERROR -> Color(0xFFFF8A80)
                                LogLevel.WARN -> Color(0xFFFFD180)
                                LogLevel.INFO -> DesktopColors.TextSecondary
                            }
                            Text(
                                entry.formatLine(),
                                style = DesktopText.Ledger.copy(color = color),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
        item(key = "about") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(DesktopColors.Surface)
                    .border(1.dp, DesktopColors.Border, RoundedCornerShape(18.dp))
                    .padding(20.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MochyMark(size = 42.dp, tint = Color.White)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Mochy Music · Desktop Edition ($arch)", style = DesktopText.Item)
                    Text(
                        "Built on Mochy Music by realidkroo (github.com/realidkroo/Mochy-Music), licensed under GPL-3.0. " +
                            "Credits to ViviMusic, Metrolist, InnerTube, YouLy Plus (LyricsPlus), and LRCLIB. Free and open source forever.",
                        style = DesktopText.Sub,
                    )
                }
            }
        }
    }
}

private fun YTItem.desktopSubtitle(): String? = when (this) {
    is SongItem -> artists.joinToString(", ") { it.name }
    is AlbumItem -> "Album · ${artists?.joinToString(", ") { it.name } ?: year?.toString().orEmpty()}"
    is PlaylistItem -> "Playlist · ${author?.name ?: songCountText.orEmpty()}"
    is ArtistItem -> "Artist"
}
