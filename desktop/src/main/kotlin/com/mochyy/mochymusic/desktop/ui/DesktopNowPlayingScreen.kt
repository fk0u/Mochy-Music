package com.mochyy.mochymusic.desktop.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.Download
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.desktop.data.DesktopArtistRef
import com.mochyy.mochymusic.desktop.data.DesktopLyricsAlignment
import com.mochyy.mochymusic.desktop.data.DesktopLyricsProvider
import com.mochyy.mochymusic.desktop.data.DesktopTrack
import com.mochyy.mochymusic.desktop.playback.DesktopPlaybackState

@Composable
fun DesktopNowPlayingScreen(
    playback: DesktopPlaybackState,
    immersiveAmbientBlur: Boolean,
    lyricsAlignment: DesktopLyricsAlignment,
    eqEnabled: Boolean,
    isLiked: Boolean,
    isDownloaded: Boolean,
    isDownloading: Boolean,
    downloadProgress: Float? = null,
    onClose: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleLike: (DesktopTrack) -> Unit,
    onToggleShuffle: () -> Unit,
    onToggleRepeat: () -> Unit,
    onCycleRate: () -> Unit,
    onCycleSleepTimer: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onRequestDownload: (DesktopTrack) -> Unit,
    onOpenPlaylistModal: (DesktopTrack) -> Unit,
    onAdjustLyricsOffset: (Long) -> Unit,
    onSwitchLyricsProvider: (DesktopLyricsProvider) -> Unit,
    onPlayQueueIndex: (Int) -> Unit,
    onRemoveQueueIndex: (Int) -> Unit,
    onOpenArtist: (DesktopArtistRef) -> Unit,
    onOpenAlbum: (String) -> Unit,
) {
    val track = playback.currentTrack ?: return
    var showQueueTab by remember { mutableStateOf(false) }
    var bgArtwork by remember(track.thumbnailUrl) { mutableStateOf<LoadedArtwork?>(null) }

    LaunchedEffect(track.thumbnailUrl) {
        val url = track.thumbnailUrl
        bgArtwork = if (url.isNullOrBlank()) null else DesktopImageCache.load(url)
    }

    // 60fps interpolated playback clock for silky-smooth word-by-word karaoke & lyric motion
    var smoothPosMs by remember(track.id) { mutableLongStateOf(playback.positionMs) }
    LaunchedEffect(playback.positionMs, playback.isPlaying, playback.isBuffering, playback.playbackRate) {
        smoothPosMs = playback.positionMs
        if (!playback.isPlaying || playback.isBuffering) return@LaunchedEffect
        val anchorPos = playback.positionMs
        val anchorWall = System.currentTimeMillis()
        while (true) {
            withFrameMillis {
                val elapsed = ((System.currentTimeMillis() - anchorWall) * playback.playbackRate).toLong()
                val next = (anchorPos + elapsed).coerceAtMost(playback.durationMs.coerceAtLeast(anchorPos))
                smoothPosMs = next
            }
        }
    }

    val syncedPos = smoothPosMs + playback.lyricsOffsetMs
    val activeLyricIndex = remember(playback.lyrics, syncedPos) {
        if (playback.lyrics.isEmpty() || playback.lyrics.first().timeMs < 0L) -1
        else playback.lyrics.indexOfLast { it.timeMs <= syncedPos + 160L }
    }
    val lyricsListState = rememberLazyListState()
    LaunchedEffect(activeLyricIndex) {
        if (activeLyricIndex >= 0) {
            runCatching {
                lyricsListState.animateScrollToItem(
                    index = activeLyricIndex,
                    scrollOffset = -150,
                )
            }
        }
    }

    // Real bass-reactive breathing cover scale from live FFT low bands
    val bassEnergy = remember(playback.spectrum, playback.isPlaying) {
        if (!playback.isPlaying || playback.spectrum.isEmpty()) 0f
        else playback.spectrum.take(3).average().toFloat().coerceIn(0f, 1f)
    }
    val coverScale by animateFloatAsState(
        targetValue = if (playback.isPlaying) (0.985f + bassEnergy * 0.032f) else 0.91f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = 240f),
    )

    Box(modifier = Modifier.fillMaxSize()) {
        // Layer 1: Orbiting 3-color ambient light mesh driven by cover palette
        MochyAmbientMesh(enabled = immersiveAmbientBlur, intensity = 0.62f + bassEnergy * 0.14f)

        // Layer 2: Real heavily-blurred album cover backdrop for Apple Music / Mochy depth
        if (immersiveAmbientBlur) {
            bgArtwork?.bitmap?.let { bmp ->
                Image(
                    bitmap = bmp,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = 1.25f
                            scaleY = 1.25f
                        }
                        .blur(84.dp),
                    alpha = 0.30f,
                )
                Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.42f)))
            }
        }

        Column(modifier = Modifier.fillMaxSize().padding(32.dp)) {
            // Top header bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MochyMark(size = 22.dp, tint = Color.White)
                    Text("NOW PLAYING", style = DesktopText.Ledger.copy(color = Color.White.copy(alpha = 0.85f)))
                    MochyAudioFormatBadge(
                        sourceClient = playback.sourceClient,
                        downloadFormat = track.downloadFormat,
                    )
                    playback.sonicTag?.let { tag ->
                        Text(
                            "$tag · CNN",
                            style = DesktopText.Ledger.copy(color = Color.White.copy(alpha = 0.85f)),
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.14f))
                                .padding(horizontal = 9.dp, vertical = 2.dp),
                        )
                    }
                    playback.sourceClient?.let { src ->
                        Text(
                            src,
                            style = DesktopText.Ledger.copy(color = Color.White.copy(alpha = 0.72f)),
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.10f))
                                .padding(horizontal = 9.dp, vertical = 2.dp),
                        )
                    }
                }
                MochyPillButton(text = "Close (Esc)", icon = Icons.Default.Close, onClick = onClose)
            }

            Spacer(Modifier.height(18.dp))

            Row(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Left: Bass-reactive artwork + real FFT visualizer + clickable artist/album + transport
                Column(
                    modifier = Modifier.weight(0.45f),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    DesktopArtwork(
                        url = track.thumbnailUrl,
                        size = 290.dp,
                        shape = RoundedCornerShape(26.dp),
                        modifier = Modifier
                            .graphicsLayer {
                                scaleX = coverScale
                                scaleY = coverScale
                            }
                            .border(1.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(26.dp)),
                    )

                    MochyAudioVisualizer(
                        isPlaying = playback.isPlaying && !playback.isBuffering,
                        spectrum = playback.spectrum,
                        barCount = 24,
                        maxHeight = 24.dp,
                        color = Color.White,
                    )

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(track.title, style = DesktopText.Hero, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        ClickableArtistLinks(
                            artists = track.resolvedArtists(),
                            fallbackText = track.artist,
                            style = DesktopText.Section.copy(color = Color.White.copy(alpha = 0.86f)),
                            albumTitle = track.albumTitle,
                            onOpenArtist = { ref ->
                                onClose()
                                onOpenArtist(ref)
                            },
                            onOpenAlbum = track.albumId?.let { id ->
                                {
                                    onClose()
                                    onOpenAlbum(id)
                                }
                            },
                        )
                    }

                    // 1:1 Mochy capsule seek bar
                    Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val dur = playback.durationMs.coerceAtLeast(1L).toFloat()
                        MochySeekBar(
                            progress = (playback.positionMs.toFloat() / dur).coerceIn(0f, 1f),
                            onSeekFraction = { frac -> onSeekTo((frac * dur).toLong()) },
                            modifier = Modifier.fillMaxWidth(),
                            baseHeight = 6.dp,
                            expandedHeight = 10.dp,
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(formatDuration(playback.positionMs), style = DesktopText.Ledger)
                            Text(
                                if (playback.isBuffering) "Buffering…" else formatDuration(playback.durationMs),
                                style = DesktopText.Ledger,
                            )
                        }
                    }

                    // Transport buttons
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        IconButton(onClick = onToggleShuffle) {
                            Icon(
                                Icons.Default.Shuffle,
                                contentDescription = "Shuffle",
                                tint = if (playback.shuffleEnabled) Color.White else DesktopColors.TextMuted,
                            )
                        }
                        IconButton(onClick = onPrevious) {
                            Icon(Icons.Default.SkipPrevious, contentDescription = "Previous", tint = Color.White, modifier = Modifier.size(30.dp))
                        }
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(Color.White)
                                .clickable(onClick = onTogglePlayPause),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                if (playback.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = "Play/Pause",
                                tint = Color.Black,
                                modifier = Modifier.size(32.dp),
                            )
                        }
                        IconButton(onClick = onNext) {
                            Icon(Icons.Default.SkipNext, contentDescription = "Next", tint = Color.White, modifier = Modifier.size(30.dp))
                        }
                        IconButton(onClick = onToggleRepeat) {
                            Icon(
                                if (playback.repeatOne) Icons.Default.RepeatOne else Icons.Default.Repeat,
                                contentDescription = "Repeat",
                                tint = if (playback.repeatOne) Color.White else DesktopColors.TextMuted,
                            )
                        }
                    }

                    // Action pills row 1
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MochyPillButton(
                            text = if (isLiked) "Liked" else "Like",
                            icon = if (isLiked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            selected = isLiked,
                            onClick = { onToggleLike(track) },
                        )
                        MochyPillButton(
                            text = when {
                                isDownloaded -> "Offline"
                                isDownloading -> downloadProgress?.let { "Saving ${(it * 100).toInt()}%…" } ?: "Saving…"
                                else -> "Download"
                            },
                            icon = if (isDownloaded) Icons.Default.Done else Icons.Default.Download,
                            selected = isDownloaded,
                            onClick = { if (!isDownloading) onRequestDownload(track) },
                        )
                        MochyPillButton(
                            text = "Playlist",
                            icon = Icons.Default.Add,
                            onClick = { onOpenPlaylistModal(track) },
                        )
                    }

                    // Action pills row 2: Speed, EQ, & Sleep Timer
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MochyPillButton(
                            text = "${playback.playbackRate}x",
                            selected = playback.playbackRate != 1.0f,
                            onClick = onCycleRate,
                        )
                        MochyPillButton(
                            text = if (eqEnabled) "EQ ON" else "EQ",
                            icon = Icons.Default.GraphicEq,
                            selected = eqEnabled,
                            onClick = onOpenEqualizer,
                        )
                        val timerText = playback.sleepRemainingMinutes?.let { "Sleep: ${it}m" } ?: "Sleep Timer"
                        MochyPillButton(
                            text = timerText,
                            selected = playback.sleepRemainingMinutes != null,
                            onClick = onCycleSleepTimer,
                        )
                    }
                }

                // Right: Immersive Depth-Blurred Synced Lyrics with smooth edge fade OR Up Next Queue
                Column(modifier = Modifier.weight(0.55f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            MochyPillButton(text = "Immersive Lyrics", bright = !showQueueTab, onClick = { showQueueTab = false })
                            MochyPillButton(text = "Up Next (${playback.queue.size})", bright = showQueueTab, onClick = { showQueueTab = true })
                        }
                        if (!showQueueTab && playback.lyrics.isNotEmpty() && playback.lyrics.first().timeMs >= 0L) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    "−0.25s",
                                    style = DesktopText.Ledger.copy(color = Color.White),
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.14f))
                                        .clickable { onAdjustLyricsOffset(-250L) }
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                                Text("%+.2fs".format(playback.lyricsOffsetMs / 1000f), style = DesktopText.Ledger)
                                Text(
                                    "+0.25s",
                                    style = DesktopText.Ledger.copy(color = Color.White),
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.14f))
                                        .clickable { onAdjustLyricsOffset(250L) }
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }

                    if (!showQueueTab) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                "SOURCE: ${playback.lyricsProvider ?: "YouLy Plus"} · CLICK LINE TO SEEK",
                                style = DesktopText.Ledger,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                DesktopLyricsProvider.entries.forEach { prov ->
                                    val activeProv = playback.lyricsProvider?.contains(prov.label, ignoreCase = true) == true
                                    Text(
                                        prov.label,
                                        style = DesktopText.Ledger.copy(
                                            color = if (activeProv) Color.Black else Color.White.copy(alpha = 0.78f),
                                        ),
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(if (activeProv) Color.White else Color.White.copy(alpha = 0.12f))
                                            .clickable { onSwitchLyricsProvider(prov) }
                                            .padding(horizontal = 8.dp, vertical = 3.dp),
                                    )
                                }
                            }
                        }
                        when {
                            playback.lyricsLoading -> Text("Searching YouLy Plus, LRCLIB & YouTube Music lyrics…", style = DesktopText.LyricInactive)
                            playback.lyrics.isEmpty() -> Text("No lyrics available for this track.", style = DesktopText.LyricInactive)
                            else -> Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    // True alpha-mask edge fade (zero dark rectangle artifacts!)
                                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                                    .drawWithContent {
                                        drawContent()
                                        drawRect(
                                            brush = Brush.verticalGradient(
                                                0.0f to Color.Transparent,
                                                0.12f to Color.Black,
                                                0.84f to Color.Black,
                                                1.0f to Color.Transparent,
                                            ),
                                            blendMode = BlendMode.DstIn,
                                        )
                                    },
                            ) {
                                val centered = lyricsAlignment == DesktopLyricsAlignment.CENTER
                                val scaleOrigin = TransformOrigin(if (centered) 0.5f else 0f, 0.5f)
                                LazyColumn(
                                    state = lyricsListState,
                                    verticalArrangement = Arrangement.spacedBy(22.dp),
                                    contentPadding = PaddingValues(top = 96.dp, bottom = 220.dp),
                                    modifier = Modifier.fillMaxSize(),
                                ) {
                                    itemsIndexed(playback.lyrics, key = { idx, l -> "${l.timeMs}#$idx" }) { idx, line ->
                                        val active = idx == activeLyricIndex
                                        val hasSynced = playback.lyrics.first().timeMs >= 0L
                                        val interaction = remember { MutableInteractionSource() }
                                        val hovered by interaction.collectIsHoveredAsState()
                                        val distance = if (activeLyricIndex >= 0) kotlin.math.abs(idx - activeLyricIndex) else 0

                                        val lineScale by animateFloatAsState(
                                            targetValue = if (active) 1.04f else 0.96f,
                                            animationSpec = spring(dampingRatio = 0.72f, stiffness = 210f),
                                        )
                                        val lineLiftY by animateFloatAsState(
                                            targetValue = if (active) -3.5f else 0f,
                                            animationSpec = spring(dampingRatio = 0.70f, stiffness = 190f),
                                        )
                                        val lineAlpha by animateFloatAsState(
                                            targetValue = when {
                                                active || !hasSynced -> if (line.isBackground) 0.88f else 1.0f
                                                hovered -> 0.90f
                                                distance == 1 -> 0.52f
                                                distance == 2 -> 0.36f
                                                else -> 0.24f
                                            },
                                            animationSpec = tween(320, easing = MochyEase),
                                        )
                                        val blurRadius by animateDpAsState(
                                            targetValue = when {
                                                !immersiveAmbientBlur || !hasSynced || active || hovered -> 0.dp
                                                distance == 1 -> 0.8.dp
                                                distance == 2 -> 1.6.dp
                                                else -> 2.4.dp
                                            },
                                            animationSpec = tween(320, easing = MochyEase),
                                        )

                                        // Consistent size hierarchy: active lines are ALWAYS prominent (even {bg} lines)
                                        val baseStyle = when {
                                            active && line.isBackground -> DesktopText.Title.copy(
                                                fontSize = 24.sp,
                                                lineHeight = 32.sp,
                                                fontWeight = FontWeight.Bold,
                                            )
                                            active -> DesktopText.Hero.copy(
                                                fontSize = 29.sp,
                                                lineHeight = 37.sp,
                                                fontWeight = FontWeight.Bold,
                                            )
                                            line.isBackground -> DesktopText.Title.copy(
                                                fontSize = 19.sp,
                                                lineHeight = 26.sp,
                                                fontWeight = FontWeight.Medium,
                                            )
                                            else -> DesktopText.Title.copy(
                                                fontSize = 22.sp,
                                                lineHeight = 30.sp,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                        }.copy(
                                            textAlign = if (centered) TextAlign.Center else TextAlign.Start,
                                        )

                                        if (active && line.words.isNotEmpty()) {
                                            // 60fps smooth per-word karaoke glow & alpha ramp
                                            val annotated = buildAnnotatedString {
                                                line.words.forEachIndexed { wIdx, w ->
                                                    val nextTime = line.words.getOrNull(wIdx + 1)?.timeMs ?: (w.timeMs + 380L)
                                                    val spanDur = (nextTime - w.timeMs).coerceIn(140L, 900L).toFloat()
                                                    val progress = ((syncedPos - w.timeMs + 90L) / spanDur).coerceIn(0f, 1f)
                                                    val wordAlpha = 0.34f + progress * 0.66f
                                                    withStyle(
                                                        SpanStyle(
                                                            color = Color.White.copy(alpha = wordAlpha),
                                                            shadow = if (progress > 0.35f) {
                                                                Shadow(
                                                                    color = Color.White.copy(alpha = 0.32f * progress),
                                                                    offset = Offset.Zero,
                                                                    blurRadius = 14f,
                                                                )
                                                            } else {
                                                                null
                                                            },
                                                        ),
                                                    ) {
                                                        append(w.text)
                                                    }
                                                }
                                            }
                                            Text(
                                                text = annotated,
                                                style = baseStyle,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .graphicsLayer {
                                                        transformOrigin = scaleOrigin
                                                        scaleX = lineScale
                                                        scaleY = lineScale
                                                        translationY = lineLiftY
                                                        alpha = lineAlpha
                                                    }
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .hoverable(interaction)
                                                    .clickable(enabled = line.timeMs >= 0L) { onSeekTo(line.timeMs) }
                                                    .padding(vertical = 4.dp, horizontal = 6.dp),
                                            )
                                        } else {
                                            Text(
                                                text = line.text,
                                                style = baseStyle.copy(
                                                    shadow = if (active) {
                                                        Shadow(
                                                            color = Color.White.copy(alpha = 0.25f),
                                                            offset = Offset.Zero,
                                                            blurRadius = 12f,
                                                        )
                                                    } else {
                                                        null
                                                    },
                                                ),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .graphicsLayer {
                                                        transformOrigin = scaleOrigin
                                                        scaleX = lineScale
                                                        scaleY = lineScale
                                                        translationY = lineLiftY
                                                        alpha = lineAlpha
                                                    }
                                                    .blur(blurRadius)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .hoverable(interaction)
                                                    .clickable(enabled = line.timeMs >= 0L) { onSeekTo(line.timeMs) }
                                                    .padding(vertical = 4.dp, horizontal = 6.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            itemsIndexed(playback.queue, key = { idx, t -> "${t.id}#$idx" }) { idx, item ->
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Box(modifier = Modifier.weight(1f)) {
                                        MochyTrackRow(
                                            index = idx,
                                            title = item.title,
                                            subtitle = item.artist,
                                            thumbnailUrl = item.thumbnailUrl,
                                            durationSec = item.durationSec,
                                            isCurrent = idx == playback.currentIndex,
                                            artists = item.resolvedArtists(),
                                            onOpenArtist = { ref ->
                                                onClose()
                                                onOpenArtist(ref)
                                            },
                                            onClick = { onPlayQueueIndex(idx) },
                                        )
                                    }
                                    if (idx != playback.currentIndex) {
                                        IconButton(onClick = { onRemoveQueueIndex(idx) }, modifier = Modifier.size(30.dp)) {
                                            Icon(Icons.Default.Close, contentDescription = "Remove", tint = DesktopColors.TextMuted, modifier = Modifier.size(16.dp))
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
}
