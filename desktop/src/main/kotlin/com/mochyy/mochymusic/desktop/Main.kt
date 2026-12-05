// Mochy Music Desktop for macOS (Intel/AMD x86_64 + Apple Silicon arm64) & Windows (x64).
// Based on Mochy Music by realidkroo (https://github.com/realidkroo/Mochy-Music), GPL-3.0.

package com.mochyy.mochymusic.desktop

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberTrayState
import androidx.compose.ui.window.rememberWindowState
import com.mochyy.mochymusic.desktop.data.DesktopArtistRef
import com.mochyy.mochymusic.desktop.data.DesktopLogger
import com.mochyy.mochymusic.desktop.data.DesktopStore
import com.mochyy.mochymusic.desktop.data.DesktopTrack
import com.mochyy.mochymusic.desktop.ml.MochyRecommendationEngine
import com.mochyy.mochymusic.desktop.playback.DesktopDownloadManager
import com.mochyy.mochymusic.desktop.playback.DesktopPlaybackController
import com.mochyy.mochymusic.desktop.playback.isMacOs
import com.mochyy.mochymusic.desktop.playback.isWindows
import com.mochyy.mochymusic.desktop.ui.ArtworkGlowPalette
import com.mochyy.mochymusic.desktop.ui.DesktopAlbumScreen
import com.mochyy.mochymusic.desktop.ui.DesktopArtistScreen
import com.mochyy.mochymusic.desktop.ui.DesktopColors
import com.mochyy.mochymusic.desktop.ui.DesktopDetailScreen
import com.mochyy.mochymusic.desktop.ui.DesktopDetailTarget
import com.mochyy.mochymusic.desktop.ui.DesktopDownloadsScreen
import com.mochyy.mochymusic.desktop.ui.DesktopExploreScreen
import com.mochyy.mochymusic.desktop.ui.DesktopHomeScreen
import com.mochyy.mochymusic.desktop.ui.DesktopLibraryScreen
import com.mochyy.mochymusic.desktop.ui.DesktopMixScreen
import com.mochyy.mochymusic.desktop.ui.DesktopNowPlayingScreen
import com.mochyy.mochymusic.desktop.ui.DesktopPlayerBar
import com.mochyy.mochymusic.desktop.ui.DesktopRightDrawer
import com.mochyy.mochymusic.desktop.ui.DesktopSettingsScreen
import com.mochyy.mochymusic.desktop.ui.DesktopText
import com.mochyy.mochymusic.desktop.ui.MochyAmbientMesh
import com.mochyy.mochymusic.desktop.ui.MochyDesktopTheme
import com.mochyy.mochymusic.desktop.ui.MochyDownloadFormatModal
import com.mochyy.mochymusic.desktop.ui.MochyEase
import com.mochyy.mochymusic.desktop.ui.MochyEqualizerModal
import com.mochyy.mochymusic.desktop.ui.MochyMark
import com.mochyy.mochymusic.desktop.ui.MochyPillButton
import com.mochyy.mochymusic.desktop.ui.MochyPlaylistPickerModal
import com.mochyy.mochymusic.desktop.ui.MochyToastPill
import com.mochyy.mochymusic.desktop.ui.RightDrawerMode
import com.music.innertube.YouTube
import com.music.innertube.models.ArtistItem
import com.music.innertube.models.YouTubeLocale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import javax.imageio.ImageIO

private enum class DesktopTab(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Default.Home),
    EXPLORE("Explore", Icons.Default.Explore),
    LIBRARY("Library", Icons.AutoMirrored.Filled.List),
    DOWNLOADS("Downloads", Icons.Default.Download),
    SETTINGS("Settings", Icons.Default.Settings),
}

fun main() {
    if (isMacOs()) {
        // Native dark macOS title bar & window chrome to match Mochy pure-dark aesthetic
        System.setProperty("apple.awt.application.appearance", "NSAppearanceNameDarkAqua")
    }
    DesktopLogger.info("App", "Starting Mochy Music Desktop on ${System.getProperty("os.name")} (${System.getProperty("os.arch")})")
    val locale = Locale.getDefault()
    YouTube.locale = YouTubeLocale(
        gl = locale.country.ifBlank { "US" },
        hl = locale.language.ifBlank { "en" },
    )
    YouTube.useLoginForBrowse = false

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    appScope.launch(Dispatchers.IO) {
        if (YouTube.visitorData == null) {
            YouTube.visitorData().getOrNull()?.let { YouTube.visitorData = it }
        }
    }

    val store = DesktopStore()
    val mlEngine = MochyRecommendationEngine().apply {
        store.loadMlSnapshot()?.let { restoreSnapshot(it) }
        bootstrap(store.state.value)
    }
    val playback = DesktopPlaybackController(store, appScope, mlEngine).apply {
        restoreSession(store.state.value.lastQueue, store.state.value.lastQueueIndex)
    }
    val downloads = DesktopDownloadManager(store, appScope)
    Runtime.getRuntime().addShutdownHook(Thread { playback.shutdown() })

    val windowIconPainter = runCatching {
        Thread.currentThread().contextClassLoader.getResourceAsStream("icons/mochy_icon.png")?.use {
            BitmapPainter(ImageIO.read(it).toComposeImageBitmap())
        }
    }.getOrNull()

    application {
        val windowState = rememberWindowState(size = DpSize(1280.dp, 820.dp))
        var windowVisible by remember { mutableStateOf(true) }
        var activeTab by remember { mutableStateOf(DesktopTab.HOME) }
        val detailStack = remember { mutableStateListOf<DesktopDetailTarget>() }
        val forwardStack = remember { mutableStateListOf<DesktopDetailTarget>() }
        var drawerMode by remember { mutableStateOf(RightDrawerMode.NONE) }
        var expandedPlayer by remember { mutableStateOf(false) }
        var artworkPalette by remember { mutableStateOf(ArtworkGlowPalette()) }
        var toastMessage by remember { mutableStateOf<String?>(null) }
        var playlistModalTrack by remember { mutableStateOf<DesktopTrack?>(null) }
        var downloadModalTrack by remember { mutableStateOf<DesktopTrack?>(null) }
        var showEqModal by remember { mutableStateOf(false) }
        val searchFocus = remember { FocusRequester() }
        val trayState = rememberTrayState()
        val trayPlayback by playback.state.collectAsState()

        // Native macOS Top Menu Bar / Windows System Tray integration
        if (windowIconPainter != null) {
            Tray(
                state = trayState,
                icon = windowIconPainter,
                tooltip = trayPlayback.currentTrack?.let { "Mochy Music · ${it.title} — ${it.artist}" } ?: "Mochy Music",
                onAction = {
                    windowVisible = true
                    windowState.isMinimized = false
                },
                menu = {
                    val cur = trayPlayback.currentTrack
                    if (cur != null) {
                        Item(
                            text = "${if (trayPlayback.isPlaying) "▶" else "⏸"} ${cur.title} — ${cur.artist}",
                            onClick = {
                                windowVisible = true
                                windowState.isMinimized = false
                                expandedPlayer = true
                            },
                        )
                        Separator()
                    }
                    Item(
                        text = if (trayPlayback.isPlaying) "Pause" else "Play",
                        onClick = playback::togglePlayPause,
                    )
                    Item("Next Track", onClick = playback::skipNext)
                    Item("Previous Track", onClick = playback::skipPrevious)
                    Separator()
                    Item(
                        text = if (windowVisible) "Hide to Top Bar" else "Show Mochy Music",
                        onClick = {
                            windowVisible = !windowVisible
                            if (windowVisible) windowState.isMinimized = false
                        },
                    )
                    Item("Open Downloads Folder", onClick = { downloads.openDownloadsFolder() })
                    Item("Save Device Log to Desktop", onClick = { DesktopLogger.exportToDesktop() })
                    Separator()
                    Item(
                        text = "Quit Mochy Music",
                        onClick = {
                            DesktopLogger.info("App", "User quit Mochy Music from Top Bar / Tray")
                            playback.shutdown()
                            exitApplication()
                        },
                    )
                },
            )
        }

        LaunchedEffect(toastMessage) {
            if (toastMessage != null) {
                delay(2400L)
                toastMessage = null
            }
        }

        fun showToast(msg: String) {
            toastMessage = msg
        }

        fun pushDetail(target: DesktopDetailTarget) {
            expandedPlayer = false
            forwardStack.clear()
            detailStack.add(target)
        }

        fun popDetail() {
            if (detailStack.isNotEmpty()) {
                val popped = detailStack.removeAt(detailStack.lastIndex)
                forwardStack.add(popped)
            }
        }

        fun forwardDetail() {
            if (forwardStack.isNotEmpty()) {
                val next = forwardStack.removeAt(forwardStack.lastIndex)
                detailStack.add(next)
            }
        }

        fun openArtist(ref: DesktopArtistRef) {
            val knownId = ref.id?.takeIf { it.isNotBlank() }
            if (knownId != null) {
                pushDetail(DesktopDetailTarget.Artist(knownId))
                return
            }
            showToast("Opening ${ref.name}…")
            appScope.launch(Dispatchers.IO) {
                val found = YouTube.search(ref.name, YouTube.SearchFilter.FILTER_ARTIST)
                    .getOrNull()
                    ?.items
                    ?.filterIsInstance<ArtistItem>()
                    ?.firstOrNull()
                withContext(Dispatchers.Main) {
                    if (found != null) {
                        pushDetail(DesktopDetailTarget.Artist(found.id))
                    } else {
                        showToast("Artist \"${ref.name}\" not found")
                    }
                }
            }
        }

        fun cycleSleepTimer() {
            val next = when (playback.state.value.sleepRemainingMinutes) {
                null -> 15
                in 1..15 -> 30
                in 16..30 -> 60
                else -> null
            }
            playback.setSleepTimer(next)
            showToast(next?.let { "Sleep Timer set to $it min" } ?: "Sleep Timer off")
        }

        Window(
            visible = windowVisible,
            onCloseRequest = {
                if (playback.state.value.isPlaying && windowIconPainter != null) {
                    // Minimize to macOS Top Bar / Windows System Tray while music keeps playing
                    windowVisible = false
                    DesktopLogger.info("App", "Window hidden to Top Bar while playing")
                } else {
                    DesktopLogger.info("App", "Shutting down Mochy Music Desktop")
                    playback.shutdown()
                    exitApplication()
                }
            },
            title = "Mochy Music",
            icon = windowIconPainter,
            state = windowState,
            onPreviewKeyEvent = { event ->
                if (event.type != KeyEventType.KeyDown) return@Window false
                val mod = event.isMetaPressed || event.isCtrlPressed
                when {
                    event.key == Key.Escape && showEqModal -> {
                        showEqModal = false
                        true
                    }
                    event.key == Key.Escape && downloadModalTrack != null -> {
                        downloadModalTrack = null
                        true
                    }
                    event.key == Key.Escape && playlistModalTrack != null -> {
                        playlistModalTrack = null
                        true
                    }
                    event.key == Key.Escape && expandedPlayer -> {
                        expandedPlayer = false
                        true
                    }
                    mod && event.key == Key.LeftBracket -> {
                        popDetail()
                        true
                    }
                    mod && event.key == Key.RightBracket -> {
                        forwardDetail()
                        true
                    }
                    mod && event.key == Key.F -> {
                        expandedPlayer = false
                        detailStack.clear()
                        activeTab = DesktopTab.EXPLORE
                        true
                    }
                    mod && event.key == Key.E && playback.state.value.currentTrack != null -> {
                        expandedPlayer = !expandedPlayer
                        true
                    }
                    mod && event.key == Key.L -> {
                        drawerMode = if (drawerMode == RightDrawerMode.LYRICS) RightDrawerMode.NONE else RightDrawerMode.LYRICS
                        true
                    }
                    mod && event.key == Key.DirectionRight -> {
                        playback.skipNext()
                        true
                    }
                    mod && event.key == Key.DirectionLeft -> {
                        playback.skipPrevious()
                        true
                    }
                    mod && event.key == Key.DirectionUp -> {
                        playback.setVolume(playback.state.value.volume + 0.08f)
                        true
                    }
                    mod && event.key == Key.DirectionDown -> {
                        playback.setVolume(playback.state.value.volume - 0.08f)
                        true
                    }
                    event.key == Key.Spacebar && playlistModalTrack == null && downloadModalTrack == null && activeTab != DesktopTab.EXPLORE && activeTab != DesktopTab.LIBRARY -> {
                        playback.togglePlayPause()
                        true
                    }
                    else -> false
                }
            },
        ) {
            val persisted by store.state.collectAsState()
            val playState by playback.state.collectAsState()
            val downloadingIds by downloads.downloadingIds.collectAsState()
            val downloadProgress by downloads.progress.collectAsState()
            val activeDownloadItems by downloads.activeItems.collectAsState()
            val failedDownloadItems by downloads.failedItems.collectAsState()
            val mlMode by mlEngine.mode.collectAsState()

            LaunchedEffect(activeTab) {
                if (activeTab == DesktopTab.EXPLORE) {
                    runCatching { searchFocus.requestFocus() }
                }
            }

            MochyDesktopTheme(palette = artworkPalette) {
                Box(modifier = Modifier.fillMaxSize().background(DesktopColors.Background)) {
                    // Subtle animated ambient light glow across the whole app
                    MochyAmbientMesh(
                        enabled = persisted.settings.immersiveAmbientBlur,
                        intensity = 0.26f,
                    )

                    AnimatedContent(
                        targetState = expandedPlayer && playState.currentTrack != null,
                        transitionSpec = {
                            (fadeIn(tween(340, easing = MochyEase)) + scaleIn(tween(380, easing = MochyEase), initialScale = 0.96f)) togetherWith
                                fadeOut(tween(220))
                        },
                        modifier = Modifier.fillMaxSize(),
                    ) { showFullPlayer ->
                        if (showFullPlayer && playState.currentTrack != null) {
                            val cur = playState.currentTrack!!
                            DesktopNowPlayingScreen(
                                playback = playState,
                                immersiveAmbientBlur = persisted.settings.immersiveAmbientBlur,
                                lyricsAlignment = persisted.settings.lyricsAlignment,
                                eqEnabled = persisted.settings.eqEnabled,
                                isLiked = persisted.likedTracks.any { it.id == cur.id },
                                isDownloaded = persisted.downloadedTracks.any { it.id == cur.id },
                                isDownloading = cur.id in downloadingIds,
                                downloadProgress = downloadProgress[cur.id],
                                onClose = { expandedPlayer = false },
                                onTogglePlayPause = playback::togglePlayPause,
                                onNext = playback::skipNext,
                                onPrevious = playback::skipPrevious,
                                onSeekTo = playback::seekTo,
                                onToggleLike = { t ->
                                    store.toggleLike(t)
                                    mlEngine.onPositiveFeedback(t, weight = 1.0f)
                                    showToast("Updated Liked Songs")
                                },
                                onToggleShuffle = playback::toggleShuffle,
                                onToggleRepeat = playback::toggleRepeatOne,
                                onCycleRate = {
                                    playback.cyclePlaybackRate()
                                    showToast("Speed: ${playback.state.value.playbackRate}x")
                                },
                                onCycleSleepTimer = ::cycleSleepTimer,
                                onOpenEqualizer = { showEqModal = true },
                                onRequestDownload = { downloadModalTrack = it },
                                onOpenPlaylistModal = { playlistModalTrack = it },
                                onAdjustLyricsOffset = playback::adjustLyricsOffset,
                                onSwitchLyricsProvider = { prov ->
                                    playback.reloadLyrics(prov)
                                    showToast("Lyrics: ${prov.label}")
                                },
                                onPlayQueueIndex = playback::playQueueIndex,
                                onRemoveQueueIndex = playback::removeFromQueue,
                                onOpenArtist = ::openArtist,
                                onOpenAlbum = { id -> pushDetail(DesktopDetailTarget.Album(id)) },
                            )
                        } else {
                            Column(modifier = Modifier.fillMaxSize()) {
                                Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                    // Left Mochy Brand Sidebar (clean, refined)
                                    Column(
                                        modifier = Modifier
                                            .width(216.dp)
                                            .fillMaxHeight()
                                            .background(DesktopColors.Sidebar.copy(alpha = 0.92f))
                                            .padding(horizontal = 16.dp, vertical = 22.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            modifier = Modifier.padding(horizontal = 6.dp),
                                        ) {
                                            MochyMark(size = 26.dp, tint = Color.White)
                                            Text("mochy", style = DesktopText.Brand.copy(fontSize = 22.sp))
                                        }
                                        Spacer(Modifier.height(18.dp))
                                        DesktopTab.entries.forEach { tab ->
                                            val selected = detailStack.isEmpty() && activeTab == tab
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clip(RoundedCornerShape(12.dp))
                                                    .background(if (selected) Color.White.copy(alpha = 0.14f) else Color.Transparent)
                                                    .border(
                                                        1.dp,
                                                        if (selected) Color.White.copy(alpha = 0.16f) else Color.Transparent,
                                                        RoundedCornerShape(12.dp),
                                                    )
                                                    .clickable {
                                                        detailStack.clear()
                                                        forwardStack.clear()
                                                        activeTab = tab
                                                    }
                                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Icon(
                                                    tab.icon,
                                                    contentDescription = tab.label,
                                                    tint = if (selected) Color.White else DesktopColors.TextMuted,
                                                    modifier = Modifier.size(19.dp),
                                                )
                                                Spacer(Modifier.width(12.dp))
                                                Text(
                                                    tab.label,
                                                    style = DesktopText.Item.copy(color = if (selected) Color.White else DesktopColors.TextSecondary),
                                                    modifier = Modifier.weight(1f),
                                                )
                                                if (tab == DesktopTab.DOWNLOADS && activeDownloadItems.isNotEmpty()) {
                                                    Text(
                                                        "${activeDownloadItems.size}",
                                                        style = DesktopText.Ledger.copy(color = Color.Black),
                                                        modifier = Modifier
                                                            .clip(CircleShape)
                                                            .background(Color.White)
                                                            .padding(horizontal = 7.dp, vertical = 2.dp),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    // Subtle vertical hairline divider
                                    Box(modifier = Modifier.width(1.dp).fillMaxHeight().background(Color.White.copy(alpha = 0.06f)))

                                    // Main content column with integrated Top Bar + smooth Mochy transitions
                                    Column(modifier = Modifier.weight(1f).fillMaxHeight()) {
                                        val topDetail = detailStack.lastOrNull()
                                        val navKey: Any = topDetail ?: activeTab

                                        // Sleek integrated Top Bar: Back/Forward, breadcrumb, active downloads, quick Search & EQ
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(52.dp)
                                                .background(DesktopColors.Background.copy(alpha = 0.72f))
                                                .padding(horizontal = 24.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(30.dp)
                                                        .clip(CircleShape)
                                                        .background(DesktopColors.Surface.copy(alpha = 0.85f))
                                                        .border(1.dp, Color.White.copy(alpha = 0.12f), CircleShape)
                                                        .clickable(enabled = detailStack.isNotEmpty(), onClick = ::popDetail),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Icon(
                                                        Icons.AutoMirrored.Filled.ArrowBack,
                                                        contentDescription = "Back (⌘[)",
                                                        tint = if (detailStack.isNotEmpty()) Color.White else DesktopColors.TextMuted.copy(alpha = 0.35f),
                                                        modifier = Modifier.size(15.dp),
                                                    )
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .size(30.dp)
                                                        .clip(CircleShape)
                                                        .background(DesktopColors.Surface.copy(alpha = 0.85f))
                                                        .border(1.dp, Color.White.copy(alpha = 0.12f), CircleShape)
                                                        .clickable(enabled = forwardStack.isNotEmpty(), onClick = ::forwardDetail),
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Icon(
                                                        Icons.AutoMirrored.Filled.ArrowForward,
                                                        contentDescription = "Forward (⌘])",
                                                        tint = if (forwardStack.isNotEmpty()) Color.White else DesktopColors.TextMuted.copy(alpha = 0.35f),
                                                        modifier = Modifier.size(15.dp),
                                                    )
                                                }
                                                Spacer(Modifier.width(6.dp))
                                                val breadcrumb = when (topDetail) {
                                                    is DesktopDetailTarget.Artist -> "Artist"
                                                    is DesktopDetailTarget.Album -> topDetail.releaseHint ?: "Album"
                                                    is DesktopDetailTarget.Playlist -> "Playlist"
                                                    is DesktopDetailTarget.Mix -> topDetail.mix.title
                                                    null -> activeTab.label
                                                }
                                                Text(breadcrumb, style = DesktopText.Section.copy(color = Color.White.copy(alpha = 0.82f)))
                                            }

                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            ) {
                                                if (activeDownloadItems.isNotEmpty()) {
                                                    MochyPillButton(
                                                        text = "Downloading (${activeDownloadItems.size})",
                                                        icon = Icons.Default.Download,
                                                        bright = true,
                                                        onClick = {
                                                            detailStack.clear()
                                                            forwardStack.clear()
                                                            activeTab = DesktopTab.DOWNLOADS
                                                        },
                                                    )
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .size(32.dp)
                                                        .clip(CircleShape)
                                                        .background(DesktopColors.Surface.copy(alpha = 0.85f))
                                                        .border(1.dp, Color.White.copy(alpha = 0.12f), CircleShape)
                                                        .clickable {
                                                            detailStack.clear()
                                                            forwardStack.clear()
                                                            activeTab = DesktopTab.EXPLORE
                                                        },
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Icon(Icons.Default.Search, contentDescription = "Search (⌘F)", tint = DesktopColors.TextSecondary, modifier = Modifier.size(16.dp))
                                                }
                                                Box(
                                                    modifier = Modifier
                                                        .size(32.dp)
                                                        .clip(CircleShape)
                                                        .background(if (persisted.settings.eqEnabled) Color.White else DesktopColors.Surface.copy(alpha = 0.85f))
                                                        .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
                                                        .clickable { showEqModal = true },
                                                    contentAlignment = Alignment.Center,
                                                ) {
                                                    Icon(
                                                        Icons.Default.GraphicEq,
                                                        contentDescription = "Equalizer",
                                                        tint = if (persisted.settings.eqEnabled) Color.Black else DesktopColors.TextSecondary,
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                }
                                            }
                                        }
                                        Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.06f)))

                                        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                        AnimatedContent(
                                            targetState = navKey,
                                            transitionSpec = {
                                                (fadeIn(tween(260, easing = MochyEase)) + scaleIn(tween(300, easing = MochyEase), initialScale = 0.985f)) togetherWith
                                                    fadeOut(tween(150))
                                            },
                                            modifier = Modifier.fillMaxSize(),
                                        ) { currentKey ->
                                            when (currentKey) {
                                                is DesktopDetailTarget.Artist -> DesktopArtistScreen(
                                                    browseId = currentKey.browseId,
                                                    currentTrackId = playState.currentTrack?.id,
                                                    isFollowing = persisted.followedArtists.any { it.id == currentKey.browseId },
                                                    onBack = ::popDetail,
                                                    onToggleFollow = { art ->
                                                        val now = store.toggleFollowArtist(art)
                                                        showToast(if (now) "Following ${art.name}" else "Unfollowed ${art.name}")
                                                    },
                                                    onPlayTracks = { tracks, idx -> playback.playTracks(tracks, idx, fetchRadioIfSingle = false) },
                                                    onStartRadio = { seed ->
                                                        playback.playTracks(listOf(seed), 0, fetchRadioIfSingle = true)
                                                        showToast("Starting Artist Radio…")
                                                    },
                                                    onPlayNext = { t -> playback.playNextInQueue(t); showToast("Playing next: ${t.title}") },
                                                    onAddToQueue = { t -> playback.addToQueue(t); showToast("Added to queue: ${t.title}") },
                                                    onRequestDownload = { downloadModalTrack = it },
                                                    onOpenAlbum = { id, hint -> pushDetail(DesktopDetailTarget.Album(id, hint)) },
                                                    onOpenPlaylist = { pushDetail(DesktopDetailTarget.Playlist(it)) },
                                                    onOpenArtist = ::openArtist,
                                                )
                                                is DesktopDetailTarget.Album -> DesktopAlbumScreen(
                                                    browseId = currentKey.browseId,
                                                    releaseHint = currentKey.releaseHint,
                                                    currentTrackId = playState.currentTrack?.id,
                                                    isSaved = persisted.savedAlbums.any { it.browseId == currentKey.browseId },
                                                    onBack = ::popDetail,
                                                    onPlayTracks = { tracks, idx -> playback.playTracks(tracks, idx, fetchRadioIfSingle = false) },
                                                    onPlayNext = { t -> playback.playNextInQueue(t); showToast("Playing next: ${t.title}") },
                                                    onAddToQueue = { t -> playback.addToQueue(t); showToast("Added to queue: ${t.title}") },
                                                    onAddAllToQueue = { list -> playback.addAllToQueue(list); showToast("Added ${list.size} tracks to queue") },
                                                    onRequestDownload = { downloadModalTrack = it },
                                                    onDownloadAll = { list ->
                                                        val fmt = persisted.settings.defaultDownloadFormat
                                                        showToast("Downloading ${list.size} tracks (${fmt.badge})…")
                                                        list.forEach { t -> downloads.download(t, fmt) { _, _ -> } }
                                                    },
                                                    onToggleSaveAlbum = { alb ->
                                                        val now = store.toggleSaveAlbum(alb)
                                                        showToast(if (now) "Saved \"${alb.title}\" to Library" else "Removed from Library")
                                                    },
                                                    onOpenAlbum = { id, hint -> pushDetail(DesktopDetailTarget.Album(id, hint)) },
                                                    onOpenArtist = ::openArtist,
                                                )
                                                is DesktopDetailTarget.Playlist -> DesktopDetailScreen(
                                                    target = currentKey,
                                                    currentTrackId = playState.currentTrack?.id,
                                                    onBack = ::popDetail,
                                                    onPlayTracks = { tracks, idx -> playback.playTracks(tracks, idx, fetchRadioIfSingle = false) },
                                                    onPlayNext = { t -> playback.playNextInQueue(t); showToast("Playing next: ${t.title}") },
                                                    onAddToQueue = { t -> playback.addToQueue(t); showToast("Added to queue: ${t.title}") },
                                                    onRequestDownload = { downloadModalTrack = it },
                                                    onAddAllToQueue = { list -> playback.addAllToQueue(list); showToast("Added ${list.size} songs to queue") },
                                                    onOpenAlbum = { id, hint -> pushDetail(DesktopDetailTarget.Album(id, hint)) },
                                                    onOpenArtist = ::openArtist,
                                                )
                                                is DesktopDetailTarget.Mix -> DesktopMixScreen(
                                                    mix = currentKey.mix,
                                                    currentTrackId = playState.currentTrack?.id,
                                                    onBack = ::popDetail,
                                                    onPlayTracks = { tracks, idx -> playback.playTracks(tracks, idx, fetchRadioIfSingle = false) },
                                                    onPlayNext = { t -> playback.playNextInQueue(t); showToast("Playing next: ${t.title}") },
                                                    onAddToQueue = { t -> playback.addToQueue(t); showToast("Added to queue: ${t.title}") },
                                                    onAddAllToQueue = { list -> playback.addAllToQueue(list); showToast("Added ${list.size} tracks to queue") },
                                                    onRequestDownload = { downloadModalTrack = it },
                                                    onDownloadAll = { list ->
                                                        val fmt = persisted.settings.defaultDownloadFormat
                                                        showToast("Downloading ${list.size} tracks (${fmt.badge})…")
                                                        list.forEach { t -> downloads.download(t, fmt) { _, _ -> } }
                                                    },
                                                    onSaveAsPlaylist = { mix ->
                                                        val pl = store.createPlaylist(mix.title)
                                                        if (pl != null) {
                                                            mix.tracks.forEach { t -> store.addTrackToPlaylist(pl.id, t) }
                                                            showToast("Saved \"${mix.title}\" to Library Playlists")
                                                        }
                                                    },
                                                    onOpenArtist = ::openArtist,
                                                )
                                                DesktopTab.HOME -> DesktopHomeScreen(
                                                    persisted = persisted,
                                                    mlEngine = mlEngine,
                                                    mlMode = mlMode,
                                                    onSelectMlMode = { m ->
                                                        mlEngine.setExplorationMode(m)
                                                        showToast("BaRT ML Mode: ${m.label}")
                                                    },
                                                    onPlayTrack = { playback.playTracks(listOf(it)) },
                                                    onPlayTracks = { tracks, idx -> playback.playTracks(tracks, idx, fetchRadioIfSingle = false) },
                                                    onOpenMix = { mix -> pushDetail(DesktopDetailTarget.Mix(mix)) },
                                                    onOpenAlbum = { id, hint -> pushDetail(DesktopDetailTarget.Album(id, hint)) },
                                                    onOpenPlaylist = { pushDetail(DesktopDetailTarget.Playlist(it)) },
                                                    onOpenArtist = ::openArtist,
                                                )
                                                DesktopTab.EXPLORE -> DesktopExploreScreen(
                                                    recentSearches = persisted.recentSearches,
                                                    currentTrackId = playState.currentTrack?.id,
                                                    searchFocus = searchFocus,
                                                    onRecordSearch = store::recordSearch,
                                                    onPlayTrack = { playback.playTracks(listOf(it)) },
                                                    onPlayNext = { t -> playback.playNextInQueue(t); showToast("Playing next: ${t.title}") },
                                                    onAddToQueue = { t -> playback.addToQueue(t); showToast("Added to queue: ${t.title}") },
                                                    onRequestDownload = { downloadModalTrack = it },
                                                    onOpenAlbum = { id, hint -> pushDetail(DesktopDetailTarget.Album(id, hint)) },
                                                    onOpenPlaylist = { pushDetail(DesktopDetailTarget.Playlist(it)) },
                                                    onOpenArtist = ::openArtist,
                                                )
                                                DesktopTab.LIBRARY -> DesktopLibraryScreen(
                                                    likedTracks = persisted.likedTracks,
                                                    downloadedTracks = persisted.downloadedTracks,
                                                    recentTracks = persisted.recentTracks,
                                                    followedArtists = persisted.followedArtists,
                                                    savedAlbums = persisted.savedAlbums,
                                                    playlists = persisted.playlists,
                                                    playCounts = persisted.playCounts,
                                                    totalPlays = persisted.playCounts.values.sum(),
                                                    currentTrackId = playState.currentTrack?.id,
                                                    onPlayTracks = { tracks, idx -> playback.playTracks(tracks, idx, fetchRadioIfSingle = false) },
                                                    onPlayNext = { t -> playback.playNextInQueue(t); showToast("Playing next: ${t.title}") },
                                                    onAddToQueue = { t -> playback.addToQueue(t); showToast("Added to queue: ${t.title}") },
                                                    onRemoveDownload = { id -> store.removeDownload(id); showToast("Removed offline file") },
                                                    onOpenDownloadsFolder = { downloads.openDownloadsFolder() },
                                                    onClearHistory = { store.clearHistory(); showToast("Cleared listening history") },
                                                    onCreatePlaylist = { name -> store.createPlaylist(name); showToast("Created playlist \"$name\"") },
                                                    onDeletePlaylist = { id -> store.deletePlaylist(id); showToast("Deleted playlist") },
                                                    onOpenArtist = ::openArtist,
                                                    onOpenAlbum = { id, hint -> pushDetail(DesktopDetailTarget.Album(id, hint)) },
                                                )
                                                DesktopTab.DOWNLOADS -> DesktopDownloadsScreen(
                                                    downloadedTracks = persisted.downloadedTracks,
                                                    activeDownloads = activeDownloadItems.values.toList(),
                                                    failedDownloads = failedDownloadItems.values.toList(),
                                                    totalBytes = downloads.totalOfflineBytes(),
                                                    publicFolderPath = downloads.publicMusicDir.absolutePath,
                                                    currentTrackId = playState.currentTrack?.id,
                                                    fileSizeProvider = downloads::trackFileSizeBytes,
                                                    onPlayTracks = { tracks, idx -> playback.playTracks(tracks, idx, fetchRadioIfSingle = false) },
                                                    onPlayNext = { t -> playback.playNextInQueue(t); showToast("Playing next: ${t.title}") },
                                                    onAddToQueue = { t -> playback.addToQueue(t); showToast("Added to queue: ${t.title}") },
                                                    onOpenArtist = ::openArtist,
                                                    onCancelDownload = { id -> downloads.cancelDownload(id); showToast("Download cancelled") },
                                                    onRetryFailed = { fail ->
                                                        showToast("Retrying \"${fail.track.title}\" (${fail.format.badge})…")
                                                        downloads.download(fail.track, fail.format) { _, msg -> showToast(msg) }
                                                    },
                                                    onDismissFailed = downloads::dismissFailed,
                                                    onReDownloadFormat = { downloadModalTrack = it },
                                                    onRevealTrack = { downloads.revealTrackFile(it) },
                                                    onRemoveDownload = { id -> store.removeDownload(id); showToast("Removed offline file") },
                                                    onOpenFolder = { downloads.openDownloadsFolder() },
                                                )
                                                DesktopTab.SETTINGS -> DesktopSettingsScreen(
                                                    settings = persisted.settings,
                                                    sleepRemainingMinutes = playState.sleepRemainingMinutes,
                                                    onSelectQuality = { q -> store.setAudioQuality(q); showToast("Audio quality: ${q.label}") },
                                                    onSelectDownloadFormat = { fmt -> store.setDefaultDownloadFormat(fmt); showToast("Default download: ${fmt.label}") },
                                                    onSelectLyricsProvider = { prov ->
                                                        store.setLyricsProvider(prov)
                                                        playback.reloadLyrics(prov)
                                                        showToast("Default lyrics: ${prov.label}")
                                                    },
                                                    onSelectLyricsAlignment = { align ->
                                                        store.setLyricsAlignment(align)
                                                        showToast("Lyrics alignment: ${align.label}")
                                                    },
                                                    onOpenEqualizer = { showEqModal = true },
                                                    onToggleAmbientBlur = {
                                                        val next = !persisted.settings.immersiveAmbientBlur
                                                        store.setImmersiveAmbientBlur(next)
                                                        showToast(if (next) "Ambient Blur & Motion ON" else "Ambient Blur & Motion OFF")
                                                    },
                                                    onCycleSleepTimer = ::cycleSleepTimer,
                                                    onExportDeviceLog = {
                                                        val file = DesktopLogger.exportToDesktop()
                                                        showToast(if (file != null) "Saved log to ${file.name}" else "Failed to export log")
                                                    },
                                                    onOpenLogsFolder = { DesktopLogger.openLogsFolder() },
                                                    onClearDeviceLogs = {
                                                        DesktopLogger.clearLogs()
                                                        showToast("Cleared device logs")
                                                    },
                                                )
                                            }
                                        }
                                        }
                                    }

                                    // Optional right Lyrics / Queue drawer
                                    DesktopRightDrawer(
                                        mode = drawerMode,
                                        playback = playState,
                                        onSeekTo = playback::seekTo,
                                        onPlayQueueIndex = playback::playQueueIndex,
                                    )
                                }

                                // Signature Mochy floating frosted player bar
                                DesktopPlayerBar(
                                    playback = playState,
                                    isLiked = playState.currentTrack?.let { cur -> persisted.likedTracks.any { it.id == cur.id } } == true,
                                    eqEnabled = persisted.settings.eqEnabled,
                                    drawerMode = drawerMode,
                                    onArtworkPalette = { artworkPalette = it },
                                    onExpandNowPlaying = { expandedPlayer = true },
                                    onOpenArtist = ::openArtist,
                                    onOpenEqualizer = { showEqModal = true },
                                    onTogglePlayPause = playback::togglePlayPause,
                                    onNext = playback::skipNext,
                                    onPrevious = playback::skipPrevious,
                                    onSeekTo = playback::seekTo,
                                    onVolumeChange = playback::setVolume,
                                    onToggleLike = { t ->
                                        store.toggleLike(t)
                                        mlEngine.onPositiveFeedback(t, weight = 1.0f)
                                        showToast("Updated Liked Songs")
                                    },
                                    onToggleShuffle = playback::toggleShuffle,
                                    onToggleRepeat = playback::toggleRepeatOne,
                                    onToggleDrawer = { target ->
                                        drawerMode = if (drawerMode == target) RightDrawerMode.NONE else target
                                    },
                                )
                            }
                        }
                    }

                    // Floating Add-to-Playlist modal
                    playlistModalTrack?.let { modalTrack ->
                        MochyPlaylistPickerModal(
                            track = modalTrack,
                            playlists = persisted.playlists,
                            onAddToPlaylist = { plId, plName ->
                                store.addTrackToPlaylist(plId, modalTrack)
                                playlistModalTrack = null
                                showToast("Added to \"$plName\"")
                            },
                            onCreateAndAdd = { plName ->
                                val created = store.createPlaylist(plName)
                                if (created != null) {
                                    store.addTrackToPlaylist(created.id, modalTrack)
                                    showToast("Created \"$plName\" & added song")
                                }
                                playlistModalTrack = null
                            },
                            onDismiss = { playlistModalTrack = null },
                        )
                    }

                    // Floating Download Format Picker modal (M4A/AAC, ALAC, FLAC, MP3 320k)
                    downloadModalTrack?.let { dlTrack ->
                        MochyDownloadFormatModal(
                            track = dlTrack,
                            defaultFormat = persisted.settings.defaultDownloadFormat,
                            onSelectFormat = { fmt ->
                                downloadModalTrack = null
                                showToast("Downloading \"${dlTrack.title}\" (${fmt.badge})…")
                                downloads.download(dlTrack, fmt) { _, msg -> showToast(msg) }
                            },
                            onDismiss = { downloadModalTrack = null },
                        )
                    }

                    // Floating Studio Audio Lab modal (10-Band EQ + Bass + Spatial + Reverb + 8D + Loudness)
                    if (showEqModal) {
                        MochyEqualizerModal(
                            settings = persisted.settings,
                            spectrum = playState.spectrum,
                            isPlaying = playState.isPlaying && !playState.isBuffering,
                            onApplyEq = { enabled, bands -> playback.applyEqualizer(enabled, bands) },
                            onApplyFx = { bass, spatial, reverb, eightD, loudness ->
                                playback.applyStudioFx(bass, spatial, reverb, eightD, loudness)
                            },
                            onDismiss = { showEqModal = false },
                        )
                    }

                    // Floating interaction toast pill
                    MochyToastPill(
                        message = toastMessage,
                        modifier = Modifier.align(Alignment.TopEnd).padding(20.dp),
                    )
                }
            }
        }
    }
}
