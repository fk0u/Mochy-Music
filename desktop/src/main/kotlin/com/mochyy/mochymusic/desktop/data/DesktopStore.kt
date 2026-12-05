package com.mochyy.mochymusic.desktop.data

import com.mochyy.mochymusic.desktop.ml.DesktopMlSnapshot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

class DesktopStore {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    private val dataDir: File = run {
        val home = System.getProperty("user.home").orEmpty()
        val os = System.getProperty("os.name").orEmpty().lowercase()
        val dir = when {
            "mac" in os -> File(home, "Library/Application Support/MochyMusic")
            "win" in os -> File(System.getenv("APPDATA") ?: home, "MochyMusic")
            else -> File(home, ".config/mochy-music")
        }
        dir.mkdirs()
        dir
    }

    private val stateFile = File(dataDir, "state.json")
    private val mlStateFile = File(dataDir, "ml_state.json")
    val downloadsDir: File = File(dataDir, "downloads").apply { mkdirs() }

    private val _state = MutableStateFlow(loadInitial())
    val state: StateFlow<DesktopPersistedState> = _state.asStateFlow()

    private fun loadInitial(): DesktopPersistedState {
        if (!stateFile.exists()) return DesktopPersistedState()
        return runCatching {
            json.decodeFromString<DesktopPersistedState>(stateFile.readText())
        }.getOrDefault(DesktopPersistedState())
    }

    @Synchronized
    private fun update(transform: (DesktopPersistedState) -> DesktopPersistedState) {
        val next = transform(_state.value)
        _state.value = next
        runCatching {
            val tmp = File(dataDir, "state.json.tmp")
            tmp.writeText(json.encodeToString(next))
            tmp.renameTo(stateFile)
        }
    }

    fun setAudioQuality(quality: DesktopAudioQuality) {
        update { it.copy(settings = it.settings.copy(audioQuality = quality)) }
    }

    fun setVolume(volume: Float) {
        update { it.copy(settings = it.settings.copy(volume = volume.coerceIn(0f, 1f))) }
    }

    fun setDefaultDownloadFormat(format: DownloadFormat) {
        update { it.copy(settings = it.settings.copy(defaultDownloadFormat = format)) }
    }

    fun setImmersiveAmbientBlur(enabled: Boolean) {
        update { it.copy(settings = it.settings.copy(immersiveAmbientBlur = enabled)) }
    }

    fun setLyricsProvider(provider: DesktopLyricsProvider) {
        update { it.copy(settings = it.settings.copy(lyricsProvider = provider)) }
    }

    fun setLyricsAlignment(alignment: DesktopLyricsAlignment) {
        update { it.copy(settings = it.settings.copy(lyricsAlignment = alignment)) }
    }

    fun setEqualizer(enabled: Boolean, bandsDb: List<Float>) {
        val clean = List(10) { idx -> bandsDb.getOrElse(idx) { 0f }.coerceIn(-12f, 12f) }
        update { it.copy(settings = it.settings.copy(eqEnabled = enabled, eqBandsDb = clean)) }
    }

    fun setStudioFx(bass: Float, spatial: Float, reverb: Float, eightD: Boolean, loudness: Boolean) {
        update {
            it.copy(
                settings = it.settings.copy(
                    bassBoost = bass.coerceIn(0f, 1f),
                    spatialWidth = spatial.coerceIn(0f, 1f),
                    reverbMix = reverb.coerceIn(0f, 0.65f),
                    eightDEnabled = eightD,
                    loudnessNorm = loudness,
                ),
            )
        }
    }

    fun clearHistory() {
        update { it.copy(recentTracks = emptyList()) }
    }

    fun toggleLike(track: DesktopTrack) {
        update { cur ->
            val list = cur.likedTracks.toMutableList()
            val idx = list.indexOfFirst { it.id == track.id }
            if (idx >= 0) list.removeAt(idx) else list.add(0, track)
            cur.copy(likedTracks = list.take(300))
        }
    }

    fun recordPlayed(track: DesktopTrack) {
        update { cur ->
            val updated = (listOf(track) + cur.recentTracks.filterNot { it.id == track.id }).take(50)
            val counts = cur.playCounts.toMutableMap()
            counts[track.id] = (counts[track.id] ?: 0) + 1
            cur.copy(recentTracks = updated, playCounts = counts)
        }
    }

    fun downloadedFile(trackId: String, format: DownloadFormat = DownloadFormat.M4A_AAC): File =
        File(downloadsDir, "$trackId.${format.extension}")

    fun findDownloadedFile(trackId: String): Pair<File, DownloadFormat>? {
        for (fmt in DownloadFormat.entries) {
            val f = downloadedFile(trackId, fmt)
            if (f.exists() && f.length() > 0L) return f to fmt
        }
        return null
    }

    fun isDownloaded(trackId: String): Boolean = findDownloadedFile(trackId) != null

    fun markDownloaded(track: DesktopTrack, format: DownloadFormat) {
        val tagged = track.copy(downloadFormat = format)
        update { cur ->
            val list = (listOf(tagged) + cur.downloadedTracks.filterNot { it.id == track.id })
            cur.copy(downloadedTracks = list)
        }
    }

    fun removeDownload(trackId: String) {
        DownloadFormat.entries.forEach { fmt -> runCatching { downloadedFile(trackId, fmt).delete() } }
        update { cur ->
            cur.copy(downloadedTracks = cur.downloadedTracks.filterNot { it.id == trackId })
        }
    }

    fun recordSearch(query: String) {
        val clean = query.trim()
        if (clean.isEmpty()) return
        update { cur ->
            val updated = (listOf(clean) + cur.recentSearches.filterNot { it.equals(clean, ignoreCase = true) }).take(15)
            cur.copy(recentSearches = updated)
        }
    }

    fun createPlaylist(name: String): DesktopPlaylist? {
        val clean = name.trim()
        if (clean.isEmpty()) return null
        val playlist = DesktopPlaylist(id = java.util.UUID.randomUUID().toString(), name = clean)
        update { cur -> cur.copy(playlists = listOf(playlist) + cur.playlists) }
        return playlist
    }

    fun deletePlaylist(playlistId: String) {
        update { cur -> cur.copy(playlists = cur.playlists.filterNot { it.id == playlistId }) }
    }

    fun addTrackToPlaylist(playlistId: String, track: DesktopTrack) {
        update { cur ->
            cur.copy(
                playlists = cur.playlists.map { pl ->
                    if (pl.id == playlistId && pl.tracks.none { it.id == track.id }) {
                        pl.copy(tracks = pl.tracks + track)
                    } else {
                        pl
                    }
                },
            )
        }
    }

    fun removeTrackFromPlaylist(playlistId: String, trackId: String) {
        update { cur ->
            cur.copy(
                playlists = cur.playlists.map { pl ->
                    if (pl.id == playlistId) pl.copy(tracks = pl.tracks.filterNot { it.id == trackId }) else pl
                },
            )
        }
    }

    fun toggleFollowArtist(artist: DesktopSavedArtist): Boolean {
        var nowFollowing = false
        update { cur ->
            val exists = cur.followedArtists.any { it.id == artist.id }
            nowFollowing = !exists
            val updated = if (exists) {
                cur.followedArtists.filterNot { it.id == artist.id }
            } else {
                listOf(artist) + cur.followedArtists
            }
            cur.copy(followedArtists = updated)
        }
        return nowFollowing
    }

    fun toggleSaveAlbum(album: DesktopSavedAlbum): Boolean {
        var nowSaved = false
        update { cur ->
            val exists = cur.savedAlbums.any { it.browseId == album.browseId }
            nowSaved = !exists
            val updated = if (exists) {
                cur.savedAlbums.filterNot { it.browseId == album.browseId }
            } else {
                listOf(album) + cur.savedAlbums
            }
            cur.copy(savedAlbums = updated)
        }
        return nowSaved
    }

    fun savePlaybackSession(queue: List<DesktopTrack>, index: Int) {
        update { cur ->
            cur.copy(
                lastQueue = queue.take(40),
                lastQueueIndex = index.coerceIn(-1, (queue.take(40).size - 1).coerceAtLeast(-1)),
            )
        }
    }

    @Synchronized
    fun saveMlSnapshot(snapshot: DesktopMlSnapshot) {
        runCatching {
            val tmp = File(dataDir, "ml_state.json.tmp")
            tmp.writeText(json.encodeToString(snapshot))
            tmp.renameTo(mlStateFile)
        }
    }

    fun loadMlSnapshot(): DesktopMlSnapshot? {
        if (!mlStateFile.exists()) return null
        return runCatching {
            json.decodeFromString<DesktopMlSnapshot>(mlStateFile.readText())
        }.getOrNull()
    }
}
