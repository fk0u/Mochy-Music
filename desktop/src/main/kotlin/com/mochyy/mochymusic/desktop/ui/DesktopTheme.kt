// Mochy UI Kit components for macOS Desktop:
// MochyArtwork, MochyMediaCard, MochyPillButton, MochyHeroBanner, MochyTrackRow.

package com.mochyy.mochymusic.desktop.ui

import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.material.icons.filled.PlayArrow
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.desktop.data.DesktopArtistRef
import com.mochyy.mochymusic.desktop.data.DesktopTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URI
import java.util.Collections
import javax.imageio.ImageIO

data class LoadedArtwork(
    val bitmap: ImageBitmap,
    val accent: Color,
    val palette: ArtworkGlowPalette,
)

object DesktopImageCache {
    private val map = Collections.synchronizedMap(
        object : LinkedHashMap<String, LoadedArtwork>(64, 0.75f, true) {
            override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, LoadedArtwork>?): Boolean = size > 140
        },
    )

    suspend fun load(url: String): LoadedArtwork? {
        map[url]?.let { return it }
        return withContext(Dispatchers.IO) {
            runCatching {
                val conn = URI(url).toURL().openConnection()
                conn.connectTimeout = 5000
                conn.readTimeout = 5000
                conn.setRequestProperty("User-Agent", "Mozilla/5.0")
                conn.getInputStream().use { stream ->
                    val buffered = ImageIO.read(stream) ?: return@runCatching null
                    val pal = extractArtworkPalette(buffered)
                    LoadedArtwork(
                        bitmap = buffered.toComposeImageBitmap(),
                        accent = pal.primary,
                        palette = pal,
                    )
                }
            }.getOrNull()?.also { loaded ->
                map[url] = loaded
            }
        }
    }
}

@Composable
fun DesktopArtwork(
    url: String?,
    size: Dp,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(14.dp),
    onAccentLoaded: ((Color) -> Unit)? = null,
    onPaletteLoaded: ((ArtworkGlowPalette) -> Unit)? = null,
) {
    var loaded by remember(url) { mutableStateOf<LoadedArtwork?>(null) }
    LaunchedEffect(url) {
        val result = if (url.isNullOrBlank()) null else DesktopImageCache.load(url)
        loaded = result
        if (result != null) {
            onAccentLoaded?.invoke(result.accent)
            onPaletteLoaded?.invoke(result.palette)
        }
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(DesktopColors.Card),
    ) {
        loaded?.bitmap?.let { bmp ->
            Image(
                bitmap = bmp,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
        }
    }
}

@Composable
fun MochyPillButton(
    text: String,
    icon: ImageVector? = null,
    bright: Boolean = false,
    selected: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val scale by animateFloatAsState(if (hovered) 1.03f else 1f, tween(140))

    val bg = when {
        bright -> Color.White
        selected -> Color.White.copy(alpha = 0.24f)
        hovered -> Color.White.copy(alpha = 0.18f)
        else -> Color.White.copy(alpha = 0.11f)
    }
    val fg = if (bright) Color.Black else Color.White
    val border = if (bright) Color.White else Color.White.copy(alpha = if (hovered) 0.28f else 0.14f)

    Row(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .background(bg)
            .border(1.dp, border, CircleShape)
            .hoverable(interaction)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(7.dp))
        }
        Text(text, style = DesktopText.Item.copy(color = fg), maxLines = 1)
    }
}

@Composable
fun ClickableArtistLinks(
    artists: List<DesktopArtistRef>,
    fallbackText: String = "",
    style: TextStyle = DesktopText.Sub,
    hoverColor: Color = Color.White,
    albumTitle: String? = null,
    onOpenArtist: ((DesktopArtistRef) -> Unit)? = null,
    onOpenAlbum: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    if (artists.isEmpty() || onOpenArtist == null) {
        val text = listOfNotNull(fallbackText.ifBlank { null }, albumTitle).joinToString(" · ")
        if (text.isNotBlank()) {
            Text(text, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = modifier)
        }
        return
    }
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        artists.forEachIndexed { idx, ref ->
            val interaction = remember(ref) { MutableInteractionSource() }
            val hovered by interaction.collectIsHoveredAsState()
            Text(
                text = ref.name,
                style = style.copy(
                    color = if (hovered) hoverColor else style.color,
                    textDecoration = if (hovered) TextDecoration.Underline else TextDecoration.None,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .hoverable(interaction)
                    .clickable(interactionSource = interaction, indication = null) { onOpenArtist(ref) },
            )
            if (idx < artists.lastIndex) {
                Text(", ", style = style, maxLines = 1)
            }
        }
        if (!albumTitle.isNullOrBlank()) {
            Text(" · ", style = style, maxLines = 1)
            if (onOpenAlbum != null) {
                val albInteraction = remember(albumTitle) { MutableInteractionSource() }
                val albHovered by albInteraction.collectIsHoveredAsState()
                Text(
                    text = albumTitle,
                    style = style.copy(
                        color = if (albHovered) hoverColor else style.color,
                        textDecoration = if (albHovered) TextDecoration.Underline else TextDecoration.None,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .hoverable(albInteraction)
                        .clickable(interactionSource = albInteraction, indication = null, onClick = onOpenAlbum),
                )
            } else {
                Text(albumTitle, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun DesktopMediaCard(
    title: String,
    subtitle: String?,
    thumbnailUrl: String?,
    round: Boolean = false,
    badge: String? = null,
    size: Dp = 152.dp,
    onSubtitleClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val scale by animateFloatAsState(if (hovered) 1.03f else 1f, tween(160))
    val shape = if (round) CircleShape else RoundedCornerShape(16.dp)

    Column(
        modifier = Modifier
            .width(size)
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .size(size)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
                .clip(shape)
                .border(
                    width = if (hovered) 1.5.dp else 1.dp,
                    color = if (hovered) Color.White.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.08f),
                    shape = shape,
                ),
        ) {
            DesktopArtwork(url = thumbnailUrl, size = size, shape = shape)
            if (!badge.isNullOrBlank() && !round) {
                Text(
                    badge.uppercase(),
                    style = DesktopText.Ledger.copy(color = Color.White),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.72f))
                        .border(1.dp, Color.White.copy(alpha = 0.2f), CircleShape)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
            if (hovered) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp)
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color.White),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = "Play", tint = Color.Black, modifier = Modifier.size(20.dp))
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(title, style = DesktopText.Item, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (!subtitle.isNullOrBlank()) {
            Spacer(Modifier.height(2.dp))
            if (onSubtitleClick != null) {
                val subInteraction = remember(subtitle) { MutableInteractionSource() }
                val subHovered by subInteraction.collectIsHoveredAsState()
                Text(
                    subtitle,
                    style = DesktopText.Sub.copy(
                        color = if (subHovered) Color.White else DesktopColors.TextMuted,
                        textDecoration = if (subHovered) TextDecoration.Underline else TextDecoration.None,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .hoverable(subInteraction)
                        .clickable(interactionSource = subInteraction, indication = null, onClick = onSubtitleClick),
                )
            } else {
                Text(subtitle, style = DesktopText.Sub, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun MochyHeroBanner(
    track: DesktopTrack,
    label: String = "PICKED FOR YOU",
    onOpenArtist: ((DesktopArtistRef) -> Unit)? = null,
    onPlay: () -> Unit,
) {
    var heroAccent by remember(track.id) { mutableStateOf(Color(0xFF2D2D35)) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(216.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(
                Brush.horizontalGradient(
                    0f to heroAccent.copy(alpha = 0.34f),
                    0.55f to DesktopColors.Surface,
                    1f to DesktopColors.Card,
                ),
            )
            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(22.dp))
            .padding(26.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            DesktopArtwork(
                url = track.thumbnailUrl,
                size = 160.dp,
                shape = RoundedCornerShape(18.dp),
                onAccentLoaded = { heroAccent = it },
                modifier = Modifier.border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(18.dp)),
            )
            Column(
                modifier = Modifier.weight(1f).fillMaxHeight(),
                verticalArrangement = Arrangement.Center,
            ) {
                Text(label, style = DesktopText.Ledger.copy(color = Color.White.copy(alpha = 0.72f)))
                Spacer(Modifier.height(6.dp))
                Text(track.title, style = DesktopText.Hero, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                ClickableArtistLinks(
                    artists = track.resolvedArtists(),
                    fallbackText = track.artist,
                    style = DesktopText.Section,
                    onOpenArtist = onOpenArtist,
                )
                Spacer(Modifier.height(16.dp))
                MochyPillButton(
                    text = "Play Now",
                    icon = Icons.Default.PlayArrow,
                    bright = true,
                    onClick = onPlay,
                )
            }
        }
    }
}

@Composable
fun MochyTrackRow(
    index: Int,
    title: String,
    subtitle: String,
    thumbnailUrl: String?,
    durationSec: Int,
    isCurrent: Boolean = false,
    artists: List<DesktopArtistRef> = emptyList(),
    onOpenArtist: ((DesktopArtistRef) -> Unit)? = null,
    onPlayNext: (() -> Unit)? = null,
    onAddToQueue: (() -> Unit)? = null,
    onDownload: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val bg = when {
        isCurrent -> Color.White.copy(alpha = 0.13f)
        hovered -> Color.White.copy(alpha = 0.08f)
        else -> DesktopColors.Surface.copy(alpha = 0.72f)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(bg)
            .border(
                1.dp,
                if (isCurrent || hovered) Color.White.copy(alpha = 0.16f) else Color.Transparent,
                RoundedCornerShape(12.dp),
            )
            .hoverable(interaction)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "%02d".format(index + 1),
            style = DesktopText.Ledger.copy(color = if (isCurrent) Color.White else DesktopColors.TextMuted),
            modifier = Modifier.width(30.dp),
        )
        if (thumbnailUrl != null) {
            DesktopArtwork(url = thumbnailUrl, size = 40.dp, shape = RoundedCornerShape(8.dp))
            Spacer(Modifier.width(12.dp))
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = DesktopText.Item, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (artists.isNotEmpty() && onOpenArtist != null) {
                ClickableArtistLinks(
                    artists = artists,
                    fallbackText = subtitle,
                    style = DesktopText.Sub,
                    onOpenArtist = onOpenArtist,
                )
            } else if (subtitle.isNotBlank()) {
                Text(subtitle, style = DesktopText.Sub, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (hovered && (onPlayNext != null || onAddToQueue != null || onDownload != null)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(end = 10.dp)) {
                if (onPlayNext != null) {
                    Text(
                        "Next",
                        style = DesktopText.Ledger.copy(color = Color.White),
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f))
                            .clickable(onClick = onPlayNext)
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                    )
                }
                if (onAddToQueue != null) {
                    Text(
                        "+ Queue",
                        style = DesktopText.Ledger.copy(color = Color.White),
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f))
                            .clickable(onClick = onAddToQueue)
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                    )
                }
                if (onDownload != null) {
                    Text(
                        "↓ Save",
                        style = DesktopText.Ledger.copy(color = Color.White),
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.18f))
                            .clickable(onClick = onDownload)
                            .padding(horizontal = 9.dp, vertical = 4.dp),
                    )
                }
            }
        }
        if (durationSec > 0) {
            Text(formatDuration(durationSec * 1000L), style = DesktopText.Ledger)
        }
    }
}

fun formatDuration(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    return "%d:%02d".format(totalSec / 60L, totalSec % 60L)
}
