package com.mochyy.mochymusic.desktop.data

import com.music.innertube.models.SongItem
import kotlinx.serialization.Serializable

@Serializable
enum class DownloadFormat(val label: String, val badge: String, val extension: String, val description: String) {
    M4A_AAC("M4A / AAC", "AAC", "m4a", "Native stream, fast & compact (works everywhere)"),
    ALAC("ALAC (Apple Lossless)", "ALAC", "alac.m4a", "Lossless container via native macOS afconvert / FFmpeg"),
    FLAC("FLAC (Hi-Res Lossless)", "FLAC", "flac", "Lossless FLAC audio (uses FFmpeg)"),
    MP3_HIRES("MP3 (320 kbps Hi-Res)", "MP3 320k", "mp3", "High-bitrate 320 kbps MP3 (uses FFmpeg)"),
}

@Serializable
data class DesktopArtistRef(
    val name: String,
    val id: String? = null,
)

@Serializable
data class DesktopSavedArtist(
    val id: String,
    val name: String,
    val thumbnailUrl: String? = null,
)

@Serializable
data class DesktopSavedAlbum(
    val browseId: String,
    val title: String,
    val artistName: String,
    val artistId: String? = null,
    val year: Int? = null,
    val thumbnailUrl: String? = null,
    val releaseType: String = "Album",
)

@Serializable
data class DesktopTrack(
    val id: String,
    val title: String,
    val artist: String,
    val thumbnailUrl: String?,
    val durationSec: Int = 0,
    val albumTitle: String? = null,
    val albumId: String? = null,
    val artists: List<DesktopArtistRef> = emptyList(),
    val downloadFormat: DownloadFormat? = null,
) {
    /** Returns individual clickable artists even for older persisted tracks that only saved a joined string. */
    fun resolvedArtists(): List<DesktopArtistRef> =
        if (artists.isNotEmpty()) artists
        else artist.split(",", "&", " feat. ", " ft. ")
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.equals("Unknown Artist", ignoreCase = true) }
            .map { DesktopArtistRef(name = it, id = null) }
}

fun SongItem.toDesktopTrack(): DesktopTrack = DesktopTrack(
    id = id,
    title = title,
    artist = artists.joinToString(", ") { it.name }.ifBlank { "Unknown Artist" },
    thumbnailUrl = thumbnail.ifBlank { null },
    durationSec = duration ?: 0,
    albumTitle = album?.name,
    albumId = album?.id,
    artists = artists.map { DesktopArtistRef(name = it.name, id = it.id) },
)

@Serializable
enum class DesktopAudioQuality(val label: String, val maxBitrate: Int) {
    LOW("Low (64–96 kbps)", 96_000),
    MEDIUM("Medium (128–160 kbps)", 160_000),
    HIGH("High (Best AAC/M4A)", Int.MAX_VALUE),
}

@Serializable
enum class DesktopLyricsProvider(val label: String) {
    YOULY_PLUS("YouLy Plus"),
    LRCLIB("LRCLIB"),
    YOUTUBE("YouTube Music"),
}

@Serializable
enum class DesktopLyricsAlignment(val label: String) {
    LEFT("Left"),
    CENTER("Center"),
}

enum class DesktopEqPreset(val label: String, val bandsDb: List<Float>) {
    FLAT("Flat", listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)),
    AUDIOPHILE("Audiophile", listOf(1.5f, 1.0f, 0.5f, 0.0f, -0.5f, 0.0f, 0.5f, 1.5f, 2.0f, 1.5f)),
    BASS_BOOST("Deep Bass", listOf(6.5f, 5.5f, 4.0f, 2.0f, 0.5f, 0.0f, 0.0f, 0.5f, 1.0f, 1.0f)),
    VOCAL("Vocal Clarity", listOf(-1.5f, -1.0f, 0.0f, 1.5f, 3.0f, 4.0f, 3.5f, 2.0f, 1.0f, 0.5f)),
    ELECTRONIC("Electronic", listOf(5.5f, 4.5f, 2.5f, 0.0f, -1.5f, 0.5f, 2.0f, 3.5f, 4.5f, 4.0f)),
    ACOUSTIC("Acoustic", listOf(2.0f, 1.5f, 1.0f, 1.0f, 1.5f, 1.5f, 2.0f, 2.5f, 2.0f, 1.5f)),
    CONCERT("Concert Hall", listOf(3.0f, 2.5f, 1.5f, 0.5f, 0.0f, 0.5f, 1.5f, 2.5f, 3.5f, 3.0f)),
    LATE_NIGHT("Late Night", listOf(3.0f, 2.5f, 1.5f, 0.5f, -0.5f, -1.0f, -1.5f, -2.0f, -2.5f, -3.0f)),
}

@Serializable
data class DesktopSettings(
    val audioQuality: DesktopAudioQuality = DesktopAudioQuality.HIGH,
    val volume: Float = 0.85f,
    val defaultDownloadFormat: DownloadFormat = DownloadFormat.M4A_AAC,
    val immersiveAmbientBlur: Boolean = true,
    val lyricsProvider: DesktopLyricsProvider = DesktopLyricsProvider.YOULY_PLUS,
    val lyricsAlignment: DesktopLyricsAlignment = DesktopLyricsAlignment.LEFT,
    val eqEnabled: Boolean = false,
    val eqBandsDb: List<Float> = listOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
    val bassBoost: Float = 0f,
    val spatialWidth: Float = 0f,
    val reverbMix: Float = 0f,
    val eightDEnabled: Boolean = false,
    val loudnessNorm: Boolean = false,
) {
    /** Pads older 5-band persisted configs cleanly to 10 ISO bands. */
    fun normalizedEqBands(): List<Float> =
        if (eqBandsDb.size == 10) eqBandsDb
        else List(10) { idx -> eqBandsDb.getOrElse(idx / 2) { 0f } }
}

@Serializable
data class DesktopPlaylist(
    val id: String,
    val name: String,
    val tracks: List<DesktopTrack> = emptyList(),
)

@Serializable
data class DesktopPersistedState(
    val settings: DesktopSettings = DesktopSettings(),
    val likedTracks: List<DesktopTrack> = emptyList(),
    val recentTracks: List<DesktopTrack> = emptyList(),
    val downloadedTracks: List<DesktopTrack> = emptyList(),
    val recentSearches: List<String> = emptyList(),
    val playlists: List<DesktopPlaylist> = emptyList(),
    val followedArtists: List<DesktopSavedArtist> = emptyList(),
    val savedAlbums: List<DesktopSavedAlbum> = emptyList(),
    val playCounts: Map<String, Int> = emptyMap(),
    val lastQueue: List<DesktopTrack> = emptyList(),
    val lastQueueIndex: Int = -1,
)

data class LyricWord(
    val timeMs: Long,
    val text: String,
)

data class LyricLine(
    val timeMs: Long,
    val text: String,
    val words: List<LyricWord> = emptyList(),
    val isBackground: Boolean = false,
)

object LrcParser {
    private val lineRegex = Regex("""\[(\d{2}):(\d{2})(?:\.(\d{2,3}))?]\s*(.*)""")
    private val markerRegex = Regex("""^(\{bg}|\{agent:[^}]+})\s*""")
    private val wordTagRegex = Regex("""<(\d{2}):(\d{2})(?:\.(\d{2,3}))?>([^<]*)""")

    private fun parseMs(minStr: String, secStr: String, fracStr: String): Long {
        val min = minStr.toLongOrNull() ?: 0L
        val sec = secStr.toLongOrNull() ?: 0L
        val fracMs = when (fracStr.length) {
            2 -> (fracStr.toLongOrNull() ?: 0L) * 10L
            3 -> fracStr.toLongOrNull() ?: 0L
            else -> 0L
        }
        return min * 60_000L + sec * 1_000L + fracMs
    }

    fun parse(raw: String): List<LyricLine> {
        val synced = raw.lineSequence()
            .mapNotNull { line ->
                val match = lineRegex.find(line.trim()) ?: return@mapNotNull null
                val lineMs = parseMs(match.groupValues[1], match.groupValues[2], match.groupValues[3])
                var body = match.groupValues[4].trim()
                var isBg = false

                // Strip YouLyPlus markers like {bg} or {agent:v1}
                val markerMatch = markerRegex.find(body)
                if (markerMatch != null) {
                    if (markerMatch.groupValues[1] == "{bg}") isBg = true
                    body = body.removePrefix(markerMatch.value).trim()
                }

                // Parse YouLyPlus word/syllable timestamps <mm:ss.SSS>word
                val wordMatches = wordTagRegex.findAll(body).toList()
                if (wordMatches.isNotEmpty()) {
                    val words = wordMatches.mapNotNull { wm ->
                        val wText = wm.groupValues[4]
                        if (wText.isEmpty()) null
                        else LyricWord(parseMs(wm.groupValues[1], wm.groupValues[2], wm.groupValues[3]), wText)
                    }
                    val cleanText = words.joinToString("") { it.text }.trim()
                    if (cleanText.isEmpty()) null
                    else LyricLine(timeMs = lineMs, text = cleanText, words = words, isBackground = isBg)
                } else {
                    if (body.isEmpty()) null
                    else LyricLine(timeMs = lineMs, text = body, isBackground = isBg)
                }
            }
            .sortedBy { it.timeMs }
            .toList()

        if (synced.isNotEmpty()) return synced

        return raw.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .mapIndexed { idx, line -> LyricLine(timeMs = -idx.toLong() - 1L, text = line) }
            .toList()
    }
}
