// Personalized Mix Cards (2x2 Mosaic Artwork Collage) & Full-Bleed Mochy Mobile Mix Detail Page.
// Supports Daily Mix 1/2, Discover Weekly, On Repeat, and Time-of-Day Vibe Mixes,
// with Play, Shuffle, Save as Custom Playlist, Download All, and +Queue.

package com.mochyy.mochymusic.desktop.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.desktop.data.DesktopArtistRef
import com.mochyy.mochymusic.desktop.data.DesktopTrack
import com.mochyy.mochymusic.desktop.ml.PersonalizedMix

@Composable
fun MixMosaicCover(
    urls: List<String>,
    accentColor: Color,
    size: Dp,
    titleOverlay: String? = null,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(16.dp)
    val quad = remember(urls) {
        if (urls.isEmpty()) List(4) { null }
        else List(4) { i -> urls[i % urls.size] }
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(DesktopColors.Card),
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                DesktopArtwork(url = quad[0], size = size / 2, shape = RoundedCornerShape(0.dp), modifier = Modifier.weight(1f).fillMaxHeight())
                DesktopArtwork(url = quad[1], size = size / 2, shape = RoundedCornerShape(0.dp), modifier = Modifier.weight(1f).fillMaxHeight())
            }
            Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                DesktopArtwork(url = quad[2], size = size / 2, shape = RoundedCornerShape(0.dp), modifier = Modifier.weight(1f).fillMaxHeight())
                DesktopArtwork(url = quad[3], size = size / 2, shape = RoundedCornerShape(0.dp), modifier = Modifier.weight(1f).fillMaxHeight())
            }
        }
        // Signature Mochy gradient tint & bottom vignette
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to accentColor.copy(alpha = 0.24f),
                        0.55f to Color.Transparent,
                        1.0f to Color.Black.copy(alpha = 0.82f),
                    ),
                ),
        )
        if (!titleOverlay.isNullOrBlank()) {
            Column(
                modifier = Modifier.align(Alignment.BottomStart).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(width = 22.dp, height = 3.dp)
                        .clip(CircleShape)
                        .background(accentColor.copy(alpha = 0.95f)),
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    titleOverlay,
                    style = DesktopText.Item.copy(
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.03).em,
                        color = Color.White,
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun MochyMixCard(
    mix: PersonalizedMix,
    onPlayMix: () -> Unit,
    onOpenMix: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val scale by animateFloatAsState(if (hovered) 1.03f else 1f, tween(160))
    val accent = Color(mix.accentHex)

    Column(
        modifier = Modifier
            .width(168.dp)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onOpenMix),
    ) {
        Box(
            modifier = Modifier
                .size(168.dp)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                },
        ) {
            MixMosaicCover(
                urls = mix.collageUrls,
                accentColor = accent,
                size = 168.dp,
                titleOverlay = mix.title,
            )
            if (hovered) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp)
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                        .clickable(onClick = onPlayMix),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = "Play Mix", tint = Color.Black, modifier = Modifier.size(22.dp))
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(mix.title, style = DesktopText.Item, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(2.dp))
        Text(mix.subtitle, style = DesktopText.Sub, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun DesktopMixScreen(
    mix: PersonalizedMix,
    currentTrackId: String?,
    onBack: () -> Unit,
    onPlayTracks: (List<DesktopTrack>, Int) -> Unit,
    onPlayNext: (DesktopTrack) -> Unit,
    onAddToQueue: (DesktopTrack) -> Unit,
    onAddAllToQueue: (List<DesktopTrack>) -> Unit,
    onRequestDownload: (DesktopTrack) -> Unit,
    onDownloadAll: (List<DesktopTrack>) -> Unit,
    onSaveAsPlaylist: (PersonalizedMix) -> Unit,
    onOpenArtist: (DesktopArtistRef) -> Unit,
) {
    val accent = Color(mix.accentHex)
    var heroBg by remember(mix.id) { mutableStateOf<LoadedArtwork?>(null) }

    LaunchedEffect(mix.collageUrls) {
        val url = mix.collageUrls.firstOrNull()
        heroBg = if (url.isNullOrBlank()) null else DesktopImageCache.load(url)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 36.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        // Full-bleed edge-to-edge Mochy Mobile Mix Hero
        item(key = "hero") {
            Box(modifier = Modifier.fillMaxWidth()) {
                heroBg?.bitmap?.let { bmp ->
                    Image(
                        bitmap = bmp,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.matchParentSize().blur(72.dp),
                        alpha = 0.42f,
                    )
                }
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                0.0f to accent.copy(alpha = 0.40f),
                                0.55f to Color.Black.copy(alpha = 0.58f),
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
                        MixMosaicCover(
                            urls = mix.collageUrls,
                            accentColor = accent,
                            size = 210.dp,
                            titleOverlay = mix.title,
                            modifier = Modifier.shadow(28.dp, RoundedCornerShape(18.dp)),
                        )
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("MADE FOR YOU · PERSONALIZED MIX", style = DesktopText.Ledger.copy(color = Color.White.copy(alpha = 0.78f)))
                            Text(
                                mix.title,
                                style = DesktopText.Hero.copy(fontSize = 38.sp, lineHeight = 42.sp, letterSpacing = (-0.05).em),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(mix.description, style = DesktopText.Section.copy(color = Color.White.copy(alpha = 0.84f)))
                            val totalMin = mix.tracks.sumOf { it.durationSec } / 60
                            Text("${mix.tracks.size} TRACKS · $totalMin MIN", style = DesktopText.Ledger.copy(color = Color.White.copy(alpha = 0.65f)))
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                MochyPillButton(
                                    text = "Play Mix",
                                    icon = Icons.Default.PlayArrow,
                                    bright = true,
                                    onClick = { onPlayTracks(mix.tracks, 0) },
                                )
                                MochyPillButton(
                                    text = "Shuffle",
                                    icon = Icons.Default.Shuffle,
                                    onClick = { onPlayTracks(mix.tracks.shuffled(), 0) },
                                )
                                MochyPillButton(
                                    text = "Save as Playlist",
                                    icon = Icons.Default.Add,
                                    onClick = { onSaveAsPlaylist(mix) },
                                )
                                MochyPillButton(
                                    text = "Download All",
                                    icon = Icons.Default.Download,
                                    onClick = { onDownloadAll(mix.tracks) },
                                )
                                MochyPillButton(
                                    text = "+ Queue",
                                    onClick = { onAddAllToQueue(mix.tracks) },
                                )
                            }
                        }
                    }
                }
            }
        }

        itemsIndexed(mix.tracks, key = { idx, t -> "${t.id}#$idx" }) { idx, track ->
            Box(modifier = Modifier.padding(horizontal = 32.dp)) {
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
                    onClick = { onPlayTracks(mix.tracks, idx) },
                )
            }
        }
    }
}
