// Official Mochy Music Brand Identity for macOS Desktop.
// Preserves the official Mochy Mark (ic_mochy_mark.xml), Inter + BBH Bartle typography,
// pure-dark monochrome color system, and adaptive artwork accent glow.

package com.mochyy.mochymusic.desktop.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import java.awt.image.BufferedImage
import kotlin.math.cos
import kotlin.math.sin

val MochyEase = CubicBezierEasing(0.2f, 0f, 0f, 1f)

data class ArtworkGlowPalette(
    val primary: Color = Color(0xFF3A3A4A),
    val secondary: Color = Color(0xFF1F2638),
    val tertiary: Color = Color(0xFF2E2238),
)

val LocalArtworkAccent = compositionLocalOf { Color(0xFF3A3A4A) }
val LocalArtworkPalette = compositionLocalOf { ArtworkGlowPalette() }

object MochyFonts {
    val Inter: FontFamily = FontFamily(
        Font(resource = "fonts/inter_regular.ttf", weight = FontWeight.Normal),
        Font(resource = "fonts/inter_medium.ttf", weight = FontWeight.Medium),
        Font(resource = "fonts/inter_semibold.ttf", weight = FontWeight.SemiBold),
        Font(resource = "fonts/inter_bold.ttf", weight = FontWeight.Bold),
    )

    val Display: FontFamily = FontFamily(
        Font(resource = "fonts/bbh_bartle_regular.ttf", weight = FontWeight.Normal),
    )
}

object DesktopColors {
    val Background = Color(0xFF000000)
    val Sidebar = Color(0xFF0B0B0D)
    val Surface = Color(0xFF141416)
    val Card = Color(0xFF1B1B1E)
    val CardRaised = Color(0xFF26262B)
    val Pill = Color(0xFF151517)
    val PillEdge = Color(0xFF2C2C32)
    val Border = Color(0xFF232328)
    val Accent = Color(0xFFFFFFFF)
    val AccentTint = Color(0xFFE0E0E0)
    val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xFFB3B3BC)
    val TextMuted = Color(0xFF777782)
}

object DesktopText {
    private val tight = (-0.04).em
    private val mediumTight = (-0.02).em

    val Brand = TextStyle(
        fontFamily = MochyFonts.Inter,
        fontSize = 20.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = tight,
        color = DesktopColors.TextPrimary,
    )
    val Hero = TextStyle(
        fontFamily = MochyFonts.Inter,
        fontSize = 32.sp,
        lineHeight = 36.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = tight,
        color = DesktopColors.TextPrimary,
    )
    val Title = TextStyle(
        fontFamily = MochyFonts.Inter,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = tight,
        color = DesktopColors.TextPrimary,
    )
    val Section = TextStyle(
        fontFamily = MochyFonts.Inter,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = mediumTight,
        color = DesktopColors.TextSecondary,
    )
    val Item = TextStyle(
        fontFamily = MochyFonts.Inter,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = mediumTight,
        color = DesktopColors.TextPrimary,
    )
    val Sub = TextStyle(
        fontFamily = MochyFonts.Inter,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium,
        color = DesktopColors.TextMuted,
    )
    val Ledger = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontSize = 11.sp,
        letterSpacing = 0.04.em,
        color = DesktopColors.TextMuted,
    )
    val LyricActive = TextStyle(
        fontFamily = MochyFonts.Inter,
        fontSize = 20.sp,
        lineHeight = 28.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = mediumTight,
        color = DesktopColors.TextPrimary,
    )
    val LyricInactive = TextStyle(
        fontFamily = MochyFonts.Inter,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Medium,
        color = DesktopColors.TextMuted,
    )
}

private val MochyDarkColorScheme = darkColorScheme(
    primary = Color(0xFFE0E0E0),
    onPrimary = Color.Black,
    primaryContainer = Color(0xFF333333),
    onPrimaryContainer = Color.White,
    secondary = Color(0xFFB0B0B0),
    onSecondary = Color.Black,
    secondaryContainer = Color(0xFF2C2C2C),
    onSecondaryContainer = Color.White,
    background = Color.Black,
    onBackground = Color.White,
    surface = Color(0xFF0E0E10),
    onSurface = Color.White,
    surfaceVariant = Color(0xFF1A1A1D),
    onSurfaceVariant = Color.White,
)

private val MochyTypography = Typography(
    displayLarge = DesktopText.Hero,
    titleLarge = DesktopText.Title,
    titleMedium = DesktopText.Section,
    bodyLarge = DesktopText.Item,
    bodyMedium = DesktopText.Sub,
    labelMedium = DesktopText.Sub,
)

@Composable
fun MochyDesktopTheme(
    palette: ArtworkGlowPalette = ArtworkGlowPalette(),
    content: @Composable () -> Unit,
) {
    val c1 by animateColorAsState(targetValue = palette.primary, animationSpec = tween(900))
    val c2 by animateColorAsState(targetValue = palette.secondary, animationSpec = tween(1100))
    val c3 by animateColorAsState(targetValue = palette.tertiary, animationSpec = tween(1300))
    val animatedPalette = ArtworkGlowPalette(c1, c2, c3)
    CompositionLocalProvider(
        LocalArtworkAccent provides c1,
        LocalArtworkPalette provides animatedPalette,
    ) {
        MaterialTheme(
            colorScheme = MochyDarkColorScheme,
            typography = MochyTypography,
            content = content,
        )
    }
}

/**
 * Immersive animated ambient light mesh with orbiting blurred radial orbs driven by the track's cover palette.
 */
@Composable
fun MochyAmbientMesh(
    enabled: Boolean = true,
    intensity: Float = 0.55f,
    modifier: Modifier = Modifier,
) {
    val palette = LocalArtworkPalette.current
    if (!enabled) {
        Box(modifier = modifier.fillMaxSize().background(DesktopColors.Background))
        return
    }
    val transition = rememberInfiniteTransition()
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = (Math.PI * 2).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 16_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
    )

    Box(modifier = modifier.fillMaxSize().background(DesktopColors.Background)) {
        Canvas(modifier = Modifier.fillMaxSize().blur(76.dp)) {
            val w = size.width
            val h = size.height
            val cx1 = w * (0.28f + 0.14f * cos(angle))
            val cy1 = h * (0.30f + 0.14f * sin(angle))
            val cx2 = w * (0.72f + 0.14f * sin(angle * 0.8f))
            val cy2 = h * (0.62f + 0.16f * cos(angle * 0.8f))
            val cx3 = w * (0.50f + 0.18f * cos(angle * 1.2f + 1.5f))
            val cy3 = h * (0.22f + 0.12f * sin(angle * 1.2f + 1.5f))

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(palette.primary.copy(alpha = intensity), Color.Transparent),
                    center = Offset(cx1, cy1),
                    radius = maxOf(w, h) * 0.55f,
                ),
                radius = maxOf(w, h) * 0.55f,
                center = Offset(cx1, cy1),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(palette.secondary.copy(alpha = intensity * 0.85f), Color.Transparent),
                    center = Offset(cx2, cy2),
                    radius = maxOf(w, h) * 0.52f,
                ),
                radius = maxOf(w, h) * 0.52f,
                center = Offset(cx2, cy2),
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(palette.tertiary.copy(alpha = intensity * 0.65f), Color.Transparent),
                    center = Offset(cx3, cy3),
                    radius = maxOf(w, h) * 0.45f,
                ),
                radius = maxOf(w, h) * 0.45f,
                center = Offset(cx3, cy3),
            )
        }
        // Dark scrim to preserve crisp high-contrast typography over bright album art
        Box(modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.42f)))
    }
}

/**
 * Official Mochy Mark vector (ported 1:1 from app/src/main/res/drawable/ic_mochy_mark.xml).
 * Viewport: 128 x 139, translated (-58, -48).
 */
@Composable
fun MochyMark(
    modifier: Modifier = Modifier,
    size: Dp = 26.dp,
    tint: Color = Color.White,
) {
    Canvas(modifier = modifier.size(size)) {
        val sx = this.size.width / 128f
        val sy = this.size.height / 139f
        val s = minOf(sx, sy)
        val offsetX = (this.size.width - 128f * s) / 2f
        val offsetY = (this.size.height - 139f * s) / 2f

        translate(left = offsetX, top = offsetY) {
            scale(scaleX = s, scaleY = s, pivot = androidx.compose.ui.geometry.Offset.Zero) {
                translate(left = -58f, top = -48f) {
                    // Outer rounded play triangle
                    val triangle = Path().apply {
                        moveTo(163.5f, 96.3493f)
                        cubicTo(180.167f, 105.972f, 180.167f, 130.028f, 163.5f, 139.651f)
                        lineTo(108f, 171.694f)
                        cubicTo(91.3333f, 181.316f, 70.5f, 169.288f, 70.5f, 150.043f)
                        lineTo(70.5f, 85.9569f)
                        cubicTo(70.5f, 66.7119f, 91.3333f, 54.6838f, 108f, 64.3063f)
                        lineTo(163.5f, 96.3493f)
                        close()
                    }
                    drawPath(
                        path = triangle,
                        color = tint,
                        style = Stroke(width = 19f, join = StrokeJoin.Round),
                    )

                    // Happy eye (^ chevron)
                    val eye = Path().apply {
                        moveTo(97f, 112f)
                        lineTo(108.5f, 98f)
                        lineTo(120f, 112f)
                    }
                    drawPath(
                        path = eye,
                        color = tint,
                        style = Stroke(width = 11f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )

                    // Smile curve
                    val smile = Path().apply {
                        moveTo(110.325f, 125f)
                        cubicTo(111.871f, 133.439f, 121.868f, 148.704f, 142.944f, 149.92f)
                    }
                    drawPath(
                        path = smile,
                        color = tint,
                        style = Stroke(width = 11f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                }
            }
        }
    }
}

/**
 * Extracts a 3-color ambient glow palette from an album cover BufferedImage (pure JVM, zero Android deps).
 */
fun extractArtworkPalette(image: BufferedImage): ArtworkGlowPalette {
    val w = image.width.coerceAtLeast(1)
    val h = image.height.coerceAtLeast(1)
    fun sampleRegion(xStart: Int, xEnd: Int, yStart: Int, yEnd: Int, fallback: Color): Color {
        val stepX = ((xEnd - xStart) / 8).coerceAtLeast(1)
        val stepY = ((yEnd - yStart) / 8).coerceAtLeast(1)
        var rSum = 0L
        var gSum = 0L
        var bSum = 0L
        var count = 0L
        var y = yStart
        while (y < yEnd) {
            var x = xStart
            while (x < xEnd) {
                val rgb = image.getRGB(x.coerceIn(0, w - 1), y.coerceIn(0, h - 1))
                val r = (rgb shr 16) and 0xFF
                val g = (rgb shr 8) and 0xFF
                val b = rgb and 0xFF
                val max = maxOf(r, g, b)
                val min = minOf(r, g, b)
                if (max > 35 && (max - min) > 18) {
                    rSum += r
                    gSum += g
                    bSum += b
                    count++
                }
                x += stepX
            }
            y += stepY
        }
        if (count == 0L) return fallback
        return Color(
            red = (rSum / count).toInt().coerceIn(48, 225),
            green = (gSum / count).toInt().coerceIn(48, 225),
            blue = (bSum / count).toInt().coerceIn(48, 225),
        )
    }

    val p1 = sampleRegion(0, w, 0, h, Color(0xFF3A3A4A))
    val p2 = sampleRegion(0, w / 2, h / 2, h, p1.copy(red = (p1.red * 0.7f).coerceAtLeast(0.15f)))
    val p3 = sampleRegion(w / 2, w, 0, h / 2, p1.copy(blue = (p1.blue * 1.15f).coerceAtMost(0.9f)))
    return ArtworkGlowPalette(primary = p1, secondary = p2, tertiary = p3)
}

fun extractArtworkAccent(image: BufferedImage): Color = extractArtworkPalette(image).primary
