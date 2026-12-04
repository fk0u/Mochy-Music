package com.mochyy.mochymusic.desktop.playback

import com.mochyy.mochymusic.desktop.data.DesktopLyricsProvider
import com.mochyy.mochymusic.desktop.data.DesktopTrack
import com.mochyy.mochymusic.desktop.data.LrcParser
import com.mochyy.mochymusic.desktop.data.LyricLine
import com.music.innertube.YouTube
import com.music.innertube.models.WatchEndpoint
import com.music.lrclib.LrcLib
import com.music.youlyplus.YouLyPlus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class LyricsResult(
    val lines: List<LyricLine>,
    val provider: String?,
    val synced: Boolean,
)

/**
 * Multi-provider lyrics waterfall:
 * Defaults to YouLy Plus (word/syllable-synced & line-synced, 1:1 with Mochy Android),
 * with ordered fallback across LRCLIB and YouTube Music.
 */
object DesktopLyricsManager {
    suspend fun fetch(
        track: DesktopTrack,
        preferred: DesktopLyricsProvider = DesktopLyricsProvider.YOULY_PLUS,
    ): LyricsResult = withContext(Dispatchers.IO) {
        val order = listOf(preferred) + DesktopLyricsProvider.entries.filterNot { it == preferred }
        for (provider in order) {
            val result = when (provider) {
                DesktopLyricsProvider.YOULY_PLUS -> fetchYouLyPlus(track)
                DesktopLyricsProvider.LRCLIB -> fetchLrcLib(track)
                DesktopLyricsProvider.YOUTUBE -> fetchYouTube(track)
            }
            if (result != null && result.lines.isNotEmpty()) return@withContext result
        }
        LyricsResult(lines = emptyList(), provider = null, synced = false)
    }

    private suspend fun fetchYouLyPlus(track: DesktopTrack): LyricsResult? {
        val durSec = if (track.durationSec > 0) track.durationSec else -1
        val raw = YouLyPlus.getLyrics(
            title = track.title,
            artist = track.artist,
            duration = durSec,
            album = track.albumTitle,
            id = track.id,
        ).getOrNull() ?: return null
        if (raw.isBlank()) return null
        val lines = LrcParser.parse(raw)
        if (lines.isEmpty()) return null
        val synced = lines.first().timeMs >= 0L
        val wordSynced = lines.any { it.words.isNotEmpty() }
        val label = when {
            wordSynced -> "YouLy Plus · Word-Synced"
            synced -> "YouLy Plus · Synced"
            else -> "YouLy Plus"
        }
        return LyricsResult(lines = lines, provider = label, synced = synced)
    }

    private suspend fun fetchLrcLib(track: DesktopTrack): LyricsResult? {
        val durSec = if (track.durationSec > 0) track.durationSec else -1
        val raw = LrcLib.getLyrics(
            title = track.title,
            artist = track.artist,
            duration = durSec,
            album = track.albumTitle,
        ).getOrNull() ?: return null
        if (raw.isBlank()) return null
        val lines = LrcParser.parse(raw)
        if (lines.isEmpty()) return null
        val synced = lines.first().timeMs >= 0L
        return LyricsResult(
            lines = lines,
            provider = if (synced) "LRCLIB · Synced" else "LRCLIB",
            synced = synced,
        )
    }

    private suspend fun fetchYouTube(track: DesktopTrack): LyricsResult? {
        val raw = runCatching {
            val next = YouTube.next(WatchEndpoint(videoId = track.id)).getOrNull()
            val endpoint = next?.lyricsEndpoint ?: return@runCatching null
            YouTube.lyrics(endpoint).getOrNull()
        }.getOrNull() ?: return null
        if (raw.isBlank()) return null
        val lines = LrcParser.parse(raw)
        if (lines.isEmpty()) return null
        return LyricsResult(lines = lines, provider = "YouTube Music", synced = false)
    }
}
