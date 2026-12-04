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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.desktop.data.DesktopArtistRef
import com.mochyy.mochymusic.desktop.data.DesktopTrack
import com.mochyy.mochymusic.desktop.playback.DesktopPlaybackState

enum class RightDrawerMode { NONE, LYRICS, QUEUE }

@Composable
fun DesktopRightDrawer(
    mode: RightDrawerMode,
    playback: DesktopPlaybackState,
    onSeekTo: (Long) -> Unit,
    onPlayQueueIndex: (Int) -> Unit,
) {
    if (mode == RightDrawerMode.NONE) return
    val accent = LocalArtworkAccent.current
    Column(
        modifier = Modifier
            .width(340.dp)
            .fillMaxHeight()
            .background(
                Brush.verticalGradient(
                    0f to accent.copy(alpha = 0.22f),
                    0.45f to DesktopColors.Sidebar,
                    1f to DesktopColors.Background,
                ),
            )
            .padding(22.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (mode == RightDrawerMode.LYRICS) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Lyrics", style = DesktopText.Title)
                playback.lyricsProvider?.let { Text(it, style = DesktopText.Ledger) }
            }
            val syncedPos = playback.positionMs + playback.lyricsOffsetMs
            val activeIndex = remember(playback.lyrics, syncedPos) {
                if (playback.lyrics.isEmpty() || playback.lyrics.first().timeMs < 0L) -1
                else playback.lyrics.indexOfLast { it.timeMs <= syncedPos + 250L }
            }
            val listState = rememberLazyListState()
            LaunchedEffect(activeIndex) {
                if (activeIndex >= 0) {
                    runCatching { listState.animateScrollToItem((activeIndex - 2).coerceAtLeast(0)) }
                }
            }
            when {
                playback.lyricsLoading -> Text("Loading lyrics…", style = DesktopText.Sub)
                playback.lyrics.isEmpty() -> Text("No lyrics available for this track.", style = DesktopText.Sub)
                else -> LazyColumn(
                    state = listState,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    contentPadding = PaddingValues(vertical = 12.dp),
                ) {
                    itemsIndexed(playback.lyrics, key = { idx, l -> "${l.timeMs}#$idx" }) { idx, line ->
                        Text(
                            text = line.text,
                            style = if (idx == activeIndex) DesktopText.LyricActive else DesktopText.LyricInactive,
                            modifier = Modifier.clickable(enabled = line.timeMs >= 0L) { onSeekTo(line.timeMs) },
                        )
                    }
                }
            }
        } else {
            Text("Playing Next · ${playback.queue.size}", style = DesktopText.Title)
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(playback.queue, key = { idx, t -> "${t.id}#$idx" }) { idx, track ->
                    val current = idx == playback.currentIndex
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (current) Color.White.copy(alpha = 0.14f) else DesktopColors.Surface.copy(alpha = 0.7f))
                            .border(
                                1.dp,
                                if (current) Color.White.copy(alpha = 0.24f) else Color.Transparent,
                                RoundedCornerShape(12.dp),
                            )
                            .clickable { onPlayQueueIndex(idx) }
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        DesktopArtwork(url = track.thumbnailUrl, size = 40.dp, shape = RoundedCornerShape(8.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                track.title,
                                style = DesktopText.Item,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(track.artist, style = DesktopText.Sub, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun DesktopPlayerBar(
    playback: DesktopPlaybackState,
    isLiked: Boolean,
    eqEnabled: Boolean,
    drawerMode: RightDrawerMode,
    onArtworkPalette: (ArtworkGlowPalette) -> Unit,
    onExpandNowPlaying: () -> Unit,
    onOpenArtist: (DesktopArtistRef) -> Unit,
    onOpenEqualizer: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onVolumeChange: (Float) -> Unit,
    onToggleLike: (DesktopTrack) -> Unit,
    onToggleShuffle: () -> Unit,
    onToggleRepeat: () -> Unit,
    onToggleDrawer: (RightDrawerMode) -> Unit,
) {
    val track = playback.currentTrack
    val accent = LocalArtworkAccent.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp)
            .height(78.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(
                Brush.horizontalGradient(
                    0f to accent.copy(alpha = 0.28f),
                    0.4f to DesktopColors.Pill,
                    1f to DesktopColors.Pill,
                ),
            )
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(22.dp))
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        // Track info (click to open Full-Screen Now Playing)
        Row(
            modifier = Modifier
                .width(260.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(enabled = track != null, onClick = onExpandNowPlaying)
                .padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DesktopArtwork(
                url = track?.thumbnailUrl,
                size = 50.dp,
                shape = RoundedCornerShape(12.dp),
                onPaletteLoaded = onArtworkPalette,
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(track?.title ?: "Mochy Music", style = DesktopText.Item, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (playback.error != null) {
                    Text(
                        playback.error,
                        style = DesktopText.Sub.copy(color = Color(0xFFFF8A80)),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else if (track != null) {
                    ClickableArtistLinks(
                        artists = track.resolvedArtists(),
                        fallbackText = track.artist,
                        style = DesktopText.Sub.copy(color = DesktopColors.TextSecondary),
                        onOpenArtist = onOpenArtist,
                    )
                } else {
                    Text("Pick a song to start listening", style = DesktopText.Sub, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (track != null) {
                MochyAudioVisualizer(
                    isPlaying = playback.isPlaying && !playback.isBuffering,
                    spectrum = playback.spectrum,
                    barCount = 4,
                    maxHeight = 14.dp,
                    modifier = Modifier.padding(horizontal = 6.dp),
                )
                IconButton(onClick = { onToggleLike(track) }) {
                    Icon(
                        imageVector = if (isLiked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                        contentDescription = "Like",
                        tint = if (isLiked) Color.White else DesktopColors.TextMuted,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
        }

        // Center controls + seek slider
        Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                IconButton(onClick = onToggleShuffle, modifier = Modifier.size(30.dp)) {
                    Icon(
                        Icons.Default.Shuffle,
                        contentDescription = "Shuffle",
                        tint = if (playback.shuffleEnabled) Color.White else DesktopColors.TextMuted,
                        modifier = Modifier.size(17.dp),
                    )
                }
                IconButton(onClick = onPrevious, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.SkipPrevious, contentDescription = "Previous", tint = Color.White, modifier = Modifier.size(22.dp))
                }
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                        .clickable(onClick = onTogglePlayPause),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (playback.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = "Play/Pause",
                        tint = Color.Black,
                        modifier = Modifier.size(22.dp),
                    )
                }
                IconButton(onClick = onNext, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.SkipNext, contentDescription = "Next", tint = Color.White, modifier = Modifier.size(22.dp))
                }
                IconButton(onClick = onToggleRepeat, modifier = Modifier.size(30.dp)) {
                    Icon(
                        if (playback.repeatOne) Icons.Default.RepeatOne else Icons.Default.Repeat,
                        contentDescription = "Repeat",
                        tint = if (playback.repeatOne) Color.White else DesktopColors.TextMuted,
                        modifier = Modifier.size(17.dp),
                    )
                }
            }
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(formatDuration(playback.positionMs), style = DesktopText.Ledger)
                val dur = playback.durationMs.coerceAtLeast(1L).toFloat()
                MochySeekBar(
                    progress = (playback.positionMs.toFloat() / dur).coerceIn(0f, 1f),
                    onSeekFraction = { frac -> onSeekTo((frac * dur).toLong()) },
                    modifier = Modifier.weight(1f).padding(horizontal = 10.dp),
                    baseHeight = 5.dp,
                    expandedHeight = 8.dp,
                )
                Text(
                    if (playback.isBuffering) "…" else formatDuration(playback.durationMs),
                    style = DesktopText.Ledger,
                )
            }
        }

        // Right controls: EQ, lyrics, queue, volume
        Row(modifier = Modifier.width(260.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.End) {
            IconButton(onClick = onOpenEqualizer) {
                Icon(
                    Icons.Default.GraphicEq,
                    contentDescription = "Equalizer",
                    tint = if (eqEnabled) Color.White else DesktopColors.TextMuted,
                    modifier = Modifier.size(19.dp),
                )
            }
            IconButton(onClick = { onToggleDrawer(RightDrawerMode.LYRICS) }) {
                Icon(
                    Icons.Default.Subtitles,
                    contentDescription = "Lyrics",
                    tint = if (drawerMode == RightDrawerMode.LYRICS) Color.White else DesktopColors.TextMuted,
                    modifier = Modifier.size(19.dp),
                )
            }
            IconButton(onClick = { onToggleDrawer(RightDrawerMode.QUEUE) }) {
                Icon(
                    Icons.AutoMirrored.Filled.QueueMusic,
                    contentDescription = "Queue",
                    tint = if (drawerMode == RightDrawerMode.QUEUE) Color.White else DesktopColors.TextMuted,
                    modifier = Modifier.size(19.dp),
                )
            }
            Icon(
                Icons.AutoMirrored.Filled.VolumeUp,
                contentDescription = null,
                tint = DesktopColors.TextSecondary,
                modifier = Modifier.size(17.dp),
            )
            Slider(
                value = playback.volume,
                onValueChange = onVolumeChange,
                modifier = Modifier.width(96.dp),
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = Color.White,
                    inactiveTrackColor = Color.White.copy(alpha = 0.2f),
                ),
            )
        }
    }
}
