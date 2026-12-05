// 1:1 Mochy Android UI Kit Parity Components for macOS & Windows Desktop:
// - MochyHomeTopGlow (ported from HomeTopGlow.kt)
// - MochySeekBar (ported from DefaultPlayerSeekBarSlider / BigSeekBar)
// - MochyAudioFormatBadge (ported from AudioFormatBadge.kt)
// - MochyHeroCarousel (ported from HeroCarousel.kt)
// - MochyEqualizerModal (real 5-band stereo biquad EQ Audio Lab)
// - MochyRecapView (ported from ui/screens/recap)

package com.mochyy.mochymusic.desktop.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.mochyy.mochymusic.desktop.data.DesktopArtistRef
import com.mochyy.mochymusic.desktop.data.DesktopEqPreset
import com.mochyy.mochymusic.desktop.data.DesktopSettings
import com.mochyy.mochymusic.desktop.data.DesktopTrack
import com.mochyy.mochymusic.desktop.data.DownloadFormat

/**
 * 1:1 port of Mochy Android HomeTopGlow:
 * Soft dual-corner radial wash hanging from the top edge, tinted by the first two covers.
 */
@Composable
fun MochyHomeTopGlow(
    coverUrls: List<String>,
    height: Dp = 260.dp,
    modifier: Modifier = Modifier,
) {
    var leftColor by remember { mutableStateOf(Color.Transparent) }
    var rightColor by remember { mutableStateOf(Color.Transparent) }

    LaunchedEffect(coverUrls) {
        val c1 = coverUrls.getOrNull(0)?.let { DesktopImageCache.load(it)?.accent }
        val c2 = coverUrls.getOrNull(1)?.let { DesktopImageCache.load(it)?.accent }
        leftColor = c1 ?: c2 ?: Color.Transparent
        rightColor = c2 ?: c1 ?: Color.Transparent
    }

    val animLeft by animateColorAsState(leftColor, tween(700))
    val animRight by animateColorAsState(rightColor, tween(700))

    Canvas(modifier = modifier.fillMaxWidth().height(height)) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        if (animLeft.alpha > 0f) {
            drawRect(
                brush = Brush.radialGradient(
                    0.0f to animLeft.copy(alpha = 0.36f),
                    0.55f to animLeft.copy(alpha = 0.14f),
                    1.0f to Color.Transparent,
                    center = Offset(w * 0.14f, 0f),
                    radius = h * 0.98f,
                ),
            )
        }
        if (animRight.alpha > 0f) {
            drawRect(
                brush = Brush.radialGradient(
                    0.0f to animRight.copy(alpha = 0.28f),
                    0.55f to animRight.copy(alpha = 0.10f),
                    1.0f to Color.Transparent,
                    center = Offset(w * 0.86f, 0f),
                    radius = h * 0.98f,
                ),
            )
        }
        // Smooth vertical bottom fade guarantee so there is never a hard horizontal seam
        drawRect(
            brush = Brush.verticalGradient(
                0.0f to Color.Transparent,
                0.65f to Color.Transparent,
                1.0f to DesktopColors.Background,
            ),
        )
    }
}

/**
 * 1:1 Mochy Android sleek capsule seek bar (no clunky circular thumb).
 * Expands smoothly on hover/drag and supports instant click-to-seek + smooth horizontal drag.
 */
@Composable
fun MochySeekBar(
    progress: Float,
    onSeekFraction: (Float) -> Unit,
    modifier: Modifier = Modifier,
    baseHeight: Dp = 6.dp,
    expandedHeight: Dp = 10.dp,
) {
    val interaction = remember { MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    var dragging by remember { mutableStateOf(false) }
    var dragFrac by remember { mutableFloatStateOf(progress) }
    var barWidth by remember { mutableFloatStateOf(1f) }

    val displayFrac = if (dragging) dragFrac else progress.coerceIn(0f, 1f)
    val trackHeight by animateDpAsState(if (hovered || dragging) expandedHeight else baseHeight, tween(140))

    Box(
        modifier = modifier
            .height(22.dp)
            .hoverable(interaction)
            .onSizeChanged { barWidth = it.width.coerceAtLeast(1).toFloat() }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val f = (offset.x / barWidth).coerceIn(0f, 1f)
                    onSeekFraction(f)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        dragging = true
                        dragFrac = (offset.x / barWidth).coerceIn(0f, 1f)
                    },
                    onDragEnd = {
                        dragging = false
                        onSeekFraction(dragFrac)
                    },
                    onDragCancel = { dragging = false },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        dragFrac = (change.position.x / barWidth).coerceIn(0f, 1f)
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().height(trackHeight)) {
            val r = CornerRadius(size.height / 2f, size.height / 2f)
            drawRoundRect(
                color = Color.White.copy(alpha = 0.20f),
                cornerRadius = r,
            )
            val fillW = (size.width * displayFrac).coerceAtLeast(size.height)
            if (displayFrac > 0.001f) {
                drawRoundRect(
                    color = Color.White,
                    size = Size(fillW.coerceAtMost(size.width), size.height),
                    cornerRadius = r,
                )
            }
        }
    }
}

/**
 * 1:1 Mochy Android Audio Format Badge (AAC / ALAC / FLAC HI-RES / MP3 320K).
 */
@Composable
fun MochyAudioFormatBadge(
    sourceClient: String?,
    downloadFormat: DownloadFormat? = null,
    modifier: Modifier = Modifier,
) {
    val label = when {
        downloadFormat == DownloadFormat.FLAC -> "HI-RES FLAC"
        downloadFormat == DownloadFormat.ALAC -> "ALAC LOSSLESS"
        downloadFormat == DownloadFormat.MP3_HIRES -> "MP3 320K"
        downloadFormat == DownloadFormat.M4A_AAC -> "AAC OFFLINE"
        sourceClient?.contains("FLAC", ignoreCase = true) == true -> "HI-RES FLAC"
        sourceClient?.contains("ALAC", ignoreCase = true) == true -> "ALAC LOSSLESS"
        sourceClient?.contains("MP3", ignoreCase = true) == true -> "MP3 320K"
        else -> "AAC 256K"
    }
    val isLossless = label.contains("FLAC") || label.contains("ALAC")
    Text(
        text = label,
        style = DesktopText.Ledger.copy(
            color = if (isLossless) Color.Black else Color.White.copy(alpha = 0.9f),
            fontWeight = FontWeight.Bold,
        ),
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (isLossless) Color.White else Color.White.copy(alpha = 0.14f))
            .border(1.dp, Color.White.copy(alpha = 0.24f), RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp),
    )
}

/**
 * 1:1 Mochy Android Hero Carousel with blurred cover backdrop, Prev/Next navigation,
 * page indicators, and clickable artist links.
 */
@Composable
fun MochyHeroCarousel(
    tracks: List<DesktopTrack>,
    label: String = "LISTEN NOW",
    onOpenArtist: (DesktopArtistRef) -> Unit,
    onPlay: (DesktopTrack) -> Unit,
) {
    if (tracks.isEmpty()) return
    val capped = remember(tracks) { tracks.take(6) }
    var pageIdx by remember(capped) { mutableIntStateOf(0) }
    val safeIdx = pageIdx.coerceIn(0, capped.lastIndex)
    val current = capped[safeIdx]
    var heroArt by remember(current.thumbnailUrl) { mutableStateOf<LoadedArtwork?>(null) }

    LaunchedEffect(current.thumbnailUrl) {
        val url = current.thumbnailUrl
        heroArt = if (url.isNullOrBlank()) null else DesktopImageCache.load(url)
    }

    val accent = heroArt?.accent ?: Color(0xFF2D2D35)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(236.dp)
            .clip(RoundedCornerShape(24.dp)),
    ) {
        heroArt?.bitmap?.let { bmp ->
            Image(
                bitmap = bmp,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize().blur(64.dp),
                alpha = 0.44f,
            )
        }
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.horizontalGradient(
                        0f to accent.copy(alpha = 0.30f),
                        0.55f to DesktopColors.Surface.copy(alpha = 0.64f),
                        1f to DesktopColors.Background.copy(alpha = 0.78f),
                    ),
                ),
        )

        AnimatedContent(
            targetState = current,
            transitionSpec = { fadeIn(tween(280, easing = MochyEase)) togetherWith fadeOut(tween(180)) },
            modifier = Modifier.fillMaxSize().padding(26.dp),
        ) { track ->
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(26.dp),
            ) {
                DesktopArtwork(
                    url = track.thumbnailUrl,
                    size = 180.dp,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.shadow(24.dp, RoundedCornerShape(18.dp)),
                )
                Column(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(label, style = DesktopText.Ledger.copy(color = Color.White.copy(alpha = 0.76f)))
                    Spacer(Modifier.height(6.dp))
                    Text(
                        track.title,
                        style = DesktopText.Hero.copy(fontSize = 34.sp, lineHeight = 38.sp, letterSpacing = (-0.05).em),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(5.dp))
                    ClickableArtistLinks(
                        artists = track.resolvedArtists(),
                        fallbackText = track.artist,
                        style = DesktopText.Section.copy(color = Color.White.copy(alpha = 0.88f)),
                        onOpenArtist = onOpenArtist,
                    )
                    Spacer(Modifier.height(18.dp))
                    MochyPillButton(
                        text = "Play Now",
                        icon = Icons.Default.PlayArrow,
                        bright = true,
                        onClick = { onPlay(track) },
                    )
                }
            }
        }

        // Carousel Prev / Next + dot indicators (top-right)
        if (capped.size > 1) {
            Row(
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                IconButton(
                    onClick = { pageIdx = (safeIdx - 1 + capped.size) % capped.size },
                    modifier = Modifier.size(30.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.14f)),
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Prev", tint = Color.White, modifier = Modifier.size(18.dp))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.padding(horizontal = 4.dp)) {
                    capped.indices.forEach { i ->
                        Box(
                            modifier = Modifier
                                .size(width = if (i == safeIdx) 18.dp else 6.dp, height = 6.dp)
                                .clip(CircleShape)
                                .background(if (i == safeIdx) Color.White else Color.White.copy(alpha = 0.3f))
                                .clickable { pageIdx = i },
                        )
                    }
                }
                IconButton(
                    onClick = { pageIdx = (safeIdx + 1) % capped.size },
                    modifier = Modifier.size(30.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.14f)),
                ) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next", tint = Color.White, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

/**
 * Studio-Grade Mochy Audio Lab Modal (beats mobile!):
 * - Live interactive 10-band ISO frequency response curve + live real-time FFT spectrum
 * - 10 ISO octave sliders (31Hz..16kHz) + 8 studio presets
 * - Real-time DSP FX: Sub-Bass Shelf Boost, M/S Spatial Stereo Widener, Schroeder Studio Reverb,
 *   8D Orbital Binaural Audio, and RMS Loudness Normalization.
 */
@Composable
fun MochyEqualizerModal(
    settings: DesktopSettings,
    spectrum: List<Float>,
    isPlaying: Boolean,
    onApplyEq: (Boolean, List<Float>) -> Unit,
    onApplyFx: (bass: Float, spatial: Float, reverb: Float, eightD: Boolean, loudness: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val labels = listOf("31", "62", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")
    val bands = settings.normalizedEqBands()
    var activeTab by remember { mutableIntStateOf(0) } // 0 = 10-Band EQ, 1 = Studio FX

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.74f))
            .clickable(onClick = onDismiss),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .width(680.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(DesktopColors.Surface)
                .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(24.dp))
                .clickable(enabled = false) {}
                .padding(26.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Default.GraphicEq, contentDescription = null, tint = Color.White, modifier = Modifier.size(24.dp))
                    Column {
                        Text("Mochy Audio Lab", style = DesktopText.Title)
                        Text("64-bit Stereo DSP · 10-Band EQ · Spatial · Reverb · 8D · Limiter", style = DesktopText.Sub)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MochyPillButton(
                        text = if (settings.eqEnabled) "EQ ON" else "EQ OFF",
                        bright = settings.eqEnabled,
                        onClick = { onApplyEq(!settings.eqEnabled, bands) },
                    )
                    MochyPillButton(text = "Close", icon = Icons.Default.Close, onClick = onDismiss)
                }
            }

            // Tab switcher + Live real-time FFT preview
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MochyPillButton(text = "10-Band EQ", bright = activeTab == 0, onClick = { activeTab = 0 })
                    MochyPillButton(text = "Studio FX", bright = activeTab == 1, onClick = { activeTab = 1 })
                }
                MochyAudioVisualizer(
                    isPlaying = isPlaying,
                    spectrum = spectrum,
                    barCount = 20,
                    maxHeight = 20.dp,
                )
            }

            if (activeTab == 0) {
                // Live Frequency Response Curve Canvas (Mochy EqGraphEditor parity)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(108.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.Black.copy(alpha = 0.65f))
                        .border(1.dp, Color.White.copy(alpha = 0.10f), RoundedCornerShape(16.dp))
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val w = size.width
                        val h = size.height
                        val midY = h * 0.5f
                        // Center 0 dB hairline
                        drawLine(Color.White.copy(alpha = 0.14f), Offset(0f, midY), Offset(w, midY), strokeWidth = 1f)
                        val pts = bands.mapIndexed { idx, db ->
                            val x = (idx.toFloat() / (bands.size - 1)) * w
                            val effectiveDb = if (settings.eqEnabled) db else 0f
                            val y = midY - (effectiveDb / 12f) * (h * 0.44f)
                            Offset(x, y)
                        }
                        val curve = Path().apply {
                            moveTo(pts.first().x, pts.first().y)
                            for (i in 0 until pts.lastIndex) {
                                val p0 = pts[i]
                                val p1 = pts[i + 1]
                                val cx = (p0.x + p1.x) * 0.5f
                                cubicTo(cx, p0.y, cx, p1.y, p1.x, p1.y)
                            }
                        }
                        drawPath(
                            path = curve,
                            color = if (settings.eqEnabled) Color.White else Color.White.copy(alpha = 0.35f),
                            style = Stroke(width = 3f, cap = StrokeCap.Round),
                        )
                        pts.forEach { p ->
                            drawCircle(Color.White, radius = 4f, center = p)
                        }
                    }
                }

                // 8 Studio Presets
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(DesktopEqPreset.entries, key = { it.name }) { preset ->
                        val matches = bands.indices.all { i -> kotlin.math.abs(bands[i] - preset.bandsDb[i]) < 0.25f }
                        MochyPillButton(
                            text = preset.label,
                            bright = settings.eqEnabled && matches,
                            onClick = { onApplyEq(true, preset.bandsDb) },
                        )
                    }
                }

                // 10 ISO Band Sliders (2 clean columns of 5)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    for (col in 0..1) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            for (row in 0..4) {
                                val idx = col * 5 + row
                                val db = bands[idx]
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text("${labels[idx]}Hz", style = DesktopText.Ledger.copy(color = Color.White), modifier = Modifier.width(44.dp))
                                    Slider(
                                        value = db,
                                        valueRange = -12f..12f,
                                        onValueChange = { nextDb ->
                                            val updated = bands.toMutableList().apply { this[idx] = nextDb }
                                            onApplyEq(true, updated)
                                        },
                                        modifier = Modifier.weight(1f).height(26.dp),
                                        colors = SliderDefaults.colors(
                                            thumbColor = Color.White,
                                            activeTrackColor = Color.White,
                                            inactiveTrackColor = Color.White.copy(alpha = 0.2f),
                                        ),
                                    )
                                    Text(
                                        "%+.1f".format(db),
                                        style = DesktopText.Ledger.copy(color = if (kotlin.math.abs(db) > 0.2f) Color.White else DesktopColors.TextMuted),
                                        modifier = Modifier.width(36.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                // Studio FX Cards: Sub-Bass Shelf, Spatial Soundstage, Studio Reverb, 8D Orbital, Loudness Norm
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // Slider FX cards
                    listOf(
                        Triple("Sub-Bass Boost (85 Hz Shelf)", settings.bassBoost, 1.0f),
                        Triple("Spatial Soundstage (M/S Widener)", settings.spatialWidth, 1.0f),
                        Triple("Studio Reverb (Schroeder Hall)", settings.reverbMix, 0.60f),
                    ).forEachIndexed { fxIdx, (title, value, maxVal) ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(DesktopColors.Card)
                                .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(14.dp))
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(title, style = DesktopText.Item)
                                Text("${((value / maxVal) * 100f).toInt()}%", style = DesktopText.Ledger.copy(color = Color.White))
                            }
                            Slider(
                                value = value,
                                valueRange = 0f..maxVal,
                                onValueChange = { v ->
                                    onApplyFx(
                                        if (fxIdx == 0) v else settings.bassBoost,
                                        if (fxIdx == 1) v else settings.spatialWidth,
                                        if (fxIdx == 2) v else settings.reverbMix,
                                        settings.eightDEnabled,
                                        settings.loudnessNorm,
                                    )
                                },
                                colors = SliderDefaults.colors(
                                    thumbColor = Color.White,
                                    activeTrackColor = Color.White,
                                    inactiveTrackColor = Color.White.copy(alpha = 0.2f),
                                ),
                            )
                        }
                    }

                    // Toggle FX cards: 8D Orbital Audio & Loudness Normalization
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(DesktopColors.Card)
                                .border(1.dp, Color.White.copy(alpha = if (settings.eightDEnabled) 0.35f else 0.08f), RoundedCornerShape(14.dp))
                                .clickable {
                                    onApplyFx(settings.bassBoost, settings.spatialWidth, settings.reverbMix, !settings.eightDEnabled, settings.loudnessNorm)
                                }
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("8D Orbital Audio", style = DesktopText.Item)
                                Text("Binaural 360° orbit", style = DesktopText.Sub)
                            }
                            Text(
                                if (settings.eightDEnabled) "ON" else "OFF",
                                style = DesktopText.Ledger.copy(color = if (settings.eightDEnabled) Color.Black else Color.White),
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (settings.eightDEnabled) Color.White else Color.White.copy(alpha = 0.14f))
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .background(DesktopColors.Card)
                                .border(1.dp, Color.White.copy(alpha = if (settings.loudnessNorm) 0.35f else 0.08f), RoundedCornerShape(14.dp))
                                .clickable {
                                    onApplyFx(settings.bassBoost, settings.spatialWidth, settings.reverbMix, settings.eightDEnabled, !settings.loudnessNorm)
                                }
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("Loudness Norm", style = DesktopText.Item)
                                Text("RMS auto-leveling", style = DesktopText.Sub)
                            }
                            Text(
                                if (settings.loudnessNorm) "ON" else "OFF",
                                style = DesktopText.Ledger.copy(color = if (settings.loudnessNorm) Color.Black else Color.White),
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(if (settings.loudnessNorm) Color.White else Color.White.copy(alpha = 0.14f))
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }

                    // Reset All FX button
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        MochyPillButton(
                            text = "Reset All DSP",
                            onClick = {
                                onApplyEq(false, DesktopEqPreset.FLAT.bandsDb)
                                onApplyFx(0f, 0f, 0f, false, false)
                            },
                        )
                    }
                }
            }
        }
    }
}

/**
 * 1:1 Mochy Android Recap card/view showing Top Played Songs (ranked 01, 02, 03),
 * Top Artists (clickable), and total listening stats.
 */
@Composable
fun MochyRecapView(
    recentTracks: List<DesktopTrack>,
    likedTracks: List<DesktopTrack>,
    downloadedCount: Int,
    playCounts: Map<String, Int>,
    onPlayTracks: (List<DesktopTrack>, Int) -> Unit,
    onOpenArtist: (DesktopArtistRef) -> Unit,
) {
    val allKnown = remember(recentTracks, likedTracks) {
        (recentTracks + likedTracks).associateBy { it.id }
    }
    val topTracks = remember(playCounts, allKnown) {
        playCounts.entries
            .sortedByDescending { it.value }
            .mapNotNull { (id, count) -> allKnown[id]?.let { it to count } }
            .take(8)
    }
    val topArtists = remember(topTracks) {
        val scoreMap = LinkedHashMap<String, Pair<DesktopArtistRef, Int>>()
        topTracks.forEach { (track, count) ->
            track.resolvedArtists().forEach { ref ->
                val cur = scoreMap[ref.name]
                scoreMap[ref.name] = ref to ((cur?.second ?: 0) + count)
            }
        }
        scoreMap.values.sortedByDescending { it.second }.take(6)
    }
    val totalPlays = playCounts.values.sum()
    val estMinutes = topTracks.sumOf { (t, c) -> (t.durationSec.coerceAtLeast(180) * c) / 60 }

    Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
        // Big Recap Hero stats row
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf(
                "TOTAL PLAYS" to totalPlays.toString(),
                "EST. MINUTES" to estMinutes.toString(),
                "LIKED SONGS" to likedTracks.size.toString(),
                "OFFLINE" to downloadedCount.toString(),
            ).forEach { (k, v) ->
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(18.dp))
                        .background(DesktopColors.Surface.copy(alpha = 0.9f))
                        .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(18.dp))
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(k, style = DesktopText.Ledger)
                    Text(v, style = DesktopText.Hero.copy(fontSize = 30.sp, letterSpacing = (-0.06).em))
                }
            }
        }

        if (topArtists.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Top Artists", style = DesktopText.Title)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(topArtists, key = { it.first.name }) { (ref, plays) ->
                        MochyPillButton(
                            text = "${ref.name} · ${plays}x",
                            onClick = { onOpenArtist(ref) },
                        )
                    }
                }
            }
        }

        if (topTracks.isEmpty()) {
            Text("Play some songs and your Mochy Recap will appear here!", style = DesktopText.Sub)
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Most Played Tracks", style = DesktopText.Title)
                val trackList = topTracks.map { it.first }
                topTracks.forEachIndexed { idx, (track, plays) ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(DesktopColors.Surface.copy(alpha = 0.85f))
                            .border(1.dp, Color.White.copy(alpha = 0.1f), RoundedCornerShape(14.dp))
                            .clickable { onPlayTracks(trackList, idx) }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Text(
                            "%02d".format(idx + 1),
                            style = DesktopText.Title.copy(
                                fontWeight = FontWeight.Bold,
                                letterSpacing = (-0.06).em,
                                color = if (idx < 3) Color.White else DesktopColors.TextMuted,
                            ),
                            modifier = Modifier.width(34.dp),
                        )
                        DesktopArtwork(url = track.thumbnailUrl, size = 44.dp, shape = RoundedCornerShape(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(track.title, style = DesktopText.Item, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            ClickableArtistLinks(
                                artists = track.resolvedArtists(),
                                fallbackText = track.artist,
                                style = DesktopText.Sub,
                                onOpenArtist = onOpenArtist,
                            )
                        }
                        Text("$plays PLAYS", style = DesktopText.Ledger.copy(color = Color.White))
                    }
                }
            }
        }
    }
}
