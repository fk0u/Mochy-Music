package com.mochyy.mochymusic.desktop.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.mochyy.mochymusic.desktop.data.DesktopPlaylist
import com.mochyy.mochymusic.desktop.data.DesktopTrack
import kotlin.math.sin

/**
 * Real-time audio spectrum visualizer driven by native macOS vDSP FFT bands.
 * Gracefully falls back to a subtle level indicator on platforms without raw PCM tap.
 */
@Composable
fun MochyAudioVisualizer(
    isPlaying: Boolean,
    spectrum: List<Float> = emptyList(),
    barCount: Int = 18,
    maxHeight: Dp = 26.dp,
    color: Color = Color.White,
    modifier: Modifier = Modifier,
) {
    val hasRealSpectrum = spectrum.isNotEmpty()
    val transition = rememberInfiniteTransition()
    val fallbackPhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
    )

    Row(
        modifier = modifier.height(maxHeight),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        repeat(barCount) { idx ->
            val targetLevel = when {
                !isPlaying -> 0.12f
                hasRealSpectrum -> {
                    // Mirror/spread 16 real FFT bands symmetrically or linearly across barCount
                    val normPos = idx.toFloat() / (barCount - 1).coerceAtLeast(1)
                    val bandFloat = normPos * (spectrum.size - 1)
                    val low = bandFloat.toInt().coerceIn(0, spectrum.lastIndex)
                    val high = (low + 1).coerceIn(0, spectrum.lastIndex)
                    val frac = bandFloat - low
                    val interpolated = spectrum[low] * (1f - frac) + spectrum[high] * frac
                    (0.14f + interpolated * 0.86f).coerceIn(0.14f, 1f)
                }
                else -> {
                    val v = (sin(fallbackPhase + idx * 0.55f) * 0.25f + 0.45f)
                    v.coerceIn(0.18f, 0.72f)
                }
            }
            val animatedLevel by animateFloatAsState(
                targetValue = targetLevel,
                animationSpec = tween(durationMillis = if (hasRealSpectrum) 55 else 140),
            )
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .height(maxHeight * animatedLevel)
                    .clip(CircleShape)
                    .background(color.copy(alpha = if (isPlaying) (0.45f + animatedLevel * 0.5f) else 0.22f)),
            )
        }
    }
}

/**
 * Floating frosted toast pill for instant interaction feedback.
 */
@Composable
fun MochyToastPill(
    message: String?,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = !message.isNullOrBlank(),
        enter = fadeIn(tween(180)),
        exit = fadeOut(tween(260)),
        modifier = modifier,
    ) {
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(DesktopColors.CardRaised)
                .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape)
                .padding(horizontal = 18.dp, vertical = 10.dp),
        ) {
            Text(message.orEmpty(), style = DesktopText.Item)
        }
    }
}

/**
 * Interactive Mochy modal to add any track to an existing custom playlist or create one on the spot.
 */
@Composable
fun MochyPlaylistPickerModal(
    track: DesktopTrack,
    playlists: List<DesktopPlaylist>,
    onAddToPlaylist: (playlistId: String, playlistName: String) -> Unit,
    onCreateAndAdd: (playlistName: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var newName by remember { mutableStateOf("") }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.68f))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .width(420.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(DesktopColors.Surface)
                .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(22.dp))
                .clickable(enabled = false) {}
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Add to Playlist", style = DesktopText.Title)
                    Text("${track.title} · ${track.artist}", style = DesktopText.Sub, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                MochyPillButton(text = "Close", icon = Icons.Default.Close, onClick = onDismiss)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BasicTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true,
                    textStyle = DesktopText.Item,
                    cursorBrush = SolidColor(Color.White),
                    modifier = Modifier
                        .weight(1f)
                        .clip(CircleShape)
                        .background(DesktopColors.Pill)
                        .border(1.dp, DesktopColors.PillEdge, CircleShape)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    decorationBox = { inner ->
                        if (newName.isEmpty()) Text("Create new playlist…", style = DesktopText.Sub)
                        inner()
                    },
                )
                MochyPillButton(
                    text = "Create",
                    icon = Icons.Default.Add,
                    bright = true,
                    onClick = {
                        if (newName.isNotBlank()) {
                            onCreateAndAdd(newName.trim())
                            newName = ""
                        }
                    },
                )
            }

            if (playlists.isEmpty()) {
                Text("No playlists yet. Create one above to save this track!", style = DesktopText.Sub)
            } else {
                LazyColumn(
                    modifier = Modifier.height(220.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(playlists, key = { it.id }) { pl ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(DesktopColors.Card)
                                .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(12.dp))
                                .clickable { onAddToPlaylist(pl.id, pl.name) }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            DesktopArtwork(url = pl.tracks.firstOrNull()?.thumbnailUrl, size = 38.dp, shape = RoundedCornerShape(8.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(pl.name, style = DesktopText.Item, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${pl.tracks.size} songs", style = DesktopText.Sub)
                            }
                            Text("+ Add", style = DesktopText.Ledger.copy(color = Color.White))
                        }
                    }
                }
            }
        }
    }
}

/**
 * Interactive Mochy modal to pick offline download format: M4A/AAC, ALAC, FLAC, or MP3 320k.
 */
@Composable
fun MochyDownloadFormatModal(
    track: DesktopTrack,
    defaultFormat: com.mochyy.mochymusic.desktop.data.DownloadFormat,
    onSelectFormat: (com.mochyy.mochymusic.desktop.data.DownloadFormat) -> Unit,
    onDismiss: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.68f))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .width(440.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(DesktopColors.Surface)
                .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(22.dp))
                .clickable(enabled = false) {}
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Download Audio", style = DesktopText.Title)
                    Text("${track.title} · ${track.artist}", style = DesktopText.Sub, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                MochyPillButton(text = "Close", icon = Icons.Default.Close, onClick = onDismiss)
            }

            com.mochyy.mochymusic.desktop.data.DownloadFormat.entries.forEach { fmt ->
                val isDefault = fmt == defaultFormat
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (isDefault) Color.White.copy(alpha = 0.13f) else DesktopColors.Card)
                        .border(
                            1.dp,
                            if (isDefault) Color.White.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.08f),
                            RoundedCornerShape(14.dp),
                        )
                        .clickable { onSelectFormat(fmt) }
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(fmt.label, style = DesktopText.Item)
                        Text(fmt.description, style = DesktopText.Sub)
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        fmt.badge,
                        style = DesktopText.Ledger.copy(color = Color.Black),
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}
