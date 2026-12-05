package com.mochyy.mochymusic.desktop.playback

import com.mochyy.mochymusic.desktop.data.DesktopLogger
import com.mochyy.mochymusic.desktop.data.DesktopLyricsProvider
import com.mochyy.mochymusic.desktop.data.DesktopStore
import com.mochyy.mochymusic.desktop.data.DesktopTrack
import com.mochyy.mochymusic.desktop.data.LyricLine
import com.mochyy.mochymusic.desktop.data.toDesktopTrack
import com.mochyy.mochymusic.desktop.ml.MochyRecommendationEngine
import com.music.innertube.YouTube
import com.music.innertube.models.WatchEndpoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

data class DesktopPlaybackState(
    val currentTrack: DesktopTrack? = null,
    val queue: List<DesktopTrack> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val volume: Float = 0.85f,
    val playbackRate: Float = 1.0f,
    val shuffleEnabled: Boolean = false,
    val repeatOne: Boolean = false,
    val lyrics: List<LyricLine> = emptyList(),
    val lyricsProvider: String? = null,
    val lyricsOffsetMs: Long = 0L,
    val lyricsLoading: Boolean = false,
    val sourceClient: String? = null,
    val sleepRemainingMinutes: Int? = null,
    val spectrum: List<Float> = emptyList(),
    val sonicTag: String? = null,
    val error: String? = null,
)

class DesktopPlaybackController(
    private val store: DesktopStore,
    private val scope: CoroutineScope,
    private val mlEngine: MochyRecommendationEngine = MochyRecommendationEngine(),
) {
    private val _state = MutableStateFlow(
        DesktopPlaybackState(volume = store.state.value.settings.volume),
    )
    val state: StateFlow<DesktopPlaybackState> = _state.asStateFlow()

    private data class CachedStream(val stream: DesktopStreamResolver.ResolvedStream, val cachedAtMs: Long)
    private val prefetchCache = ConcurrentHashMap<String, CachedStream>()

    private var resolveJob: Job? = null
    private var prefetchJob: Job? = null
    private var lyricsJob: Job? = null
    private var sleepJob: Job? = null
    private val localProxy = LocalAudioProxy(DesktopStreamResolver.okHttp)

    private val audio: DesktopAudioBackend = createPlatformAudioPlayer(
        onState = { playing, buffering, posMs, durMs ->
            val cur = _state.value
            val effectiveDur = if (cur.durationMs > 0L) cur.durationMs else durMs
            _state.value = cur.copy(
                isPlaying = playing,
                isBuffering = buffering,
                positionMs = if (effectiveDur > 0L) posMs.coerceAtMost(effectiveDur) else posMs,
                durationMs = effectiveDur,
            )
        },
        onSpectrum = { bands ->
            val curTrackId = _state.value.currentTrack?.id
            if (curTrackId != null) {
                mlEngine.onAudioSpectrumFrame(curTrackId, bands)
            }
            val tag = curTrackId?.let { mlEngine.getSonicTag(it) }
            _state.value = _state.value.copy(spectrum = bands, sonicTag = tag ?: _state.value.sonicTag)
        },
        onEnded = {
            _state.value.currentTrack?.let { finished ->
                mlEngine.onPositiveFeedback(finished, weight = 1.0f)
            }
            if (_state.value.repeatOne) {
                seekTo(0L)
                audio.play()
            } else {
                skipNext()
            }
        },
        onRemoteToggle = { togglePlayPause() },
        onRemoteNext = { skipNext() },
        onRemotePrev = { skipPrevious() },
        onError = { msg ->
            DesktopLogger.error("Audio", msg)
            _state.value = _state.value.copy(isBuffering = false, isPlaying = false, error = msg)
        },
    )

    private var restoredUnloaded = false

    fun restoreSession(queue: List<DesktopTrack>, index: Int) {
        if (queue.isEmpty() || index !in queue.indices || _state.value.currentTrack != null) return
        val track = queue[index]
        restoredUnloaded = true
        _state.value = _state.value.copy(
            currentTrack = track,
            queue = queue,
            currentIndex = index,
            durationMs = track.durationSec * 1000L,
            sonicTag = mlEngine.getSonicTag(track.id),
        )
        loadLyrics(track)
    }

    fun playTracks(tracks: List<DesktopTrack>, startIndex: Int = 0, fetchRadioIfSingle: Boolean = true) {
        if (tracks.isEmpty()) return
        restoredUnloaded = false
        val idx = startIndex.coerceIn(0, tracks.lastIndex)
        _state.value = _state.value.copy(queue = tracks, currentIndex = idx, error = null)
        store.savePlaybackSession(tracks, idx)
        loadAndPlay(idx)

        if (fetchRadioIfSingle && tracks.size == 1) {
            val seed = tracks[0]
            scope.launch(Dispatchers.IO) {
                val radio = YouTube.next(WatchEndpoint(videoId = seed.id)).getOrNull()
                    ?.items
                    .orEmpty()
                    .map { it.toDesktopTrack() }
                    .filterNot { it.id == seed.id }
                    .take(25)
                if (radio.isNotEmpty() && _state.value.currentTrack?.id == seed.id) {
                    val ranked = mlEngine.rankCandidates(
                        candidates = radio,
                        playCounts = store.state.value.playCounts,
                        excludeIds = setOf(seed.id),
                        limit = 25,
                    ).map { it.track }
                    _state.value = _state.value.copy(queue = _state.value.queue + ranked)
                    prefetchNext()
                }
            }
        }
    }

    fun playQueueIndex(index: Int) {
        if (index !in _state.value.queue.indices) return
        restoredUnloaded = false
        _state.value = _state.value.copy(currentIndex = index, error = null)
        store.savePlaybackSession(_state.value.queue, index)
        loadAndPlay(index)
    }

    private fun loadAndPlay(index: Int) {
        val track = _state.value.queue.getOrNull(index) ?: return
        _state.value = _state.value.copy(
            currentTrack = track,
            isBuffering = true,
            isPlaying = false,
            positionMs = 0L,
            durationMs = track.durationSec * 1000L,
            lyrics = emptyList(),
            lyricsProvider = null,
            lyricsOffsetMs = 0L,
            lyricsLoading = true,
            sonicTag = mlEngine.getSonicTag(track.id),
            error = null,
        )

        store.recordPlayed(track)
        mlEngine.onTrackPlayed(track)
        loadLyrics(track)

        resolveJob?.cancel()
        resolveJob = scope.launch(Dispatchers.IO) {
            // 1. Offline downloaded file plays directly with zero network latency
            val offline = store.findDownloadedFile(track.id)
            if (offline != null) {
                val (file, fmt) = offline
                val settings = store.state.value.settings
                audio.setVolume(_state.value.volume)
                audio.setRate(_state.value.playbackRate)
                audio.setEqualizer(settings.eqEnabled, settings.normalizedEqBands())
                audio.setStudioFx(settings.bassBoost, settings.spatialWidth, settings.reverbMix, settings.eightDEnabled, settings.loudnessNorm)
                audio.load(
                    url = file.absolutePath,
                    userAgent = "",
                    title = track.title,
                    artist = track.artist,
                    durationSec = track.durationSec,
                    artworkUrl = track.thumbnailUrl.orEmpty(),
                )
                _state.value = _state.value.copy(sourceClient = "Offline · ${fmt.badge}")
                prefetchNext()
                return@launch
            }

            // 2. Check warm prefetch cache (< 20 minutes old) for instant Next transitions
            val cached = prefetchCache[track.id]?.takeIf { System.currentTimeMillis() - it.cachedAtMs < 20 * 60_000L }
            val resolved = if (cached != null) {
                Result.success(cached.stream)
            } else {
                val quality = store.state.value.settings.audioQuality
                DesktopStreamResolver.resolve(track.id, quality)
            }

            resolved.onSuccess { stream ->
                val proxyUrl = localProxy.register(stream.url, stream.headers, stream.mimeType)
                val settings = store.state.value.settings
                audio.setVolume(_state.value.volume)
                audio.setRate(_state.value.playbackRate)
                audio.setEqualizer(settings.eqEnabled, settings.normalizedEqBands())
                audio.setStudioFx(settings.bassBoost, settings.spatialWidth, settings.reverbMix, settings.eightDEnabled, settings.loudnessNorm)
                audio.load(
                    url = proxyUrl,
                    userAgent = "",
                    title = track.title,
                    artist = track.artist,
                    durationSec = (stream.durationMs / 1000L).toInt().coerceAtLeast(track.durationSec),
                    artworkUrl = track.thumbnailUrl.orEmpty(),
                )
                _state.value = _state.value.copy(
                    durationMs = if (stream.durationMs > 0L) stream.durationMs else _state.value.durationMs,
                    sourceClient = stream.sourceClient,
                )
                DesktopLogger.info("Playback", "Playing \"${track.title}\" via ${stream.sourceClient} (${stream.mimeType})")
                prefetchNext()
            }.onFailure { err ->
                DesktopLogger.error("Stream", "Resolve failed for \"${track.title}\": ${err.message}")
                _state.value = _state.value.copy(
                    isBuffering = false,
                    isPlaying = false,
                    error = err.message ?: "Unable to resolve audio stream",
                )
            }
        }
    }

    private fun prefetchNext() {
        val cur = _state.value
        val nextTrack = cur.queue.getOrNull(cur.currentIndex + 1) ?: return
        if (store.isDownloaded(nextTrack.id) || prefetchCache.containsKey(nextTrack.id)) return
        prefetchJob?.cancel()
        prefetchJob = scope.launch(Dispatchers.IO) {
            delay(2_500L)
            val quality = store.state.value.settings.audioQuality
            DesktopStreamResolver.resolve(nextTrack.id, quality).onSuccess { stream ->
                if (prefetchCache.size > 16) prefetchCache.clear()
                prefetchCache[nextTrack.id] = CachedStream(stream, System.currentTimeMillis())
            }
        }
    }

    private fun loadLyrics(track: DesktopTrack, preferred: DesktopLyricsProvider = store.state.value.settings.lyricsProvider) {
        lyricsJob?.cancel()
        lyricsJob = scope.launch(Dispatchers.IO) {
            val result = DesktopLyricsManager.fetch(track, preferred)
            if (_state.value.currentTrack?.id == track.id) {
                _state.value = _state.value.copy(
                    lyrics = result.lines,
                    lyricsProvider = result.provider,
                    lyricsLoading = false,
                )
            }
        }
    }

    fun reloadLyrics(preferred: DesktopLyricsProvider) {
        val track = _state.value.currentTrack ?: return
        _state.value = _state.value.copy(lyricsLoading = true, lyrics = emptyList(), lyricsProvider = null)
        loadLyrics(track, preferred)
    }

    fun applyEqualizer(enabled: Boolean, bandsDb: List<Float>) {
        store.setEqualizer(enabled, bandsDb)
        audio.setEqualizer(enabled, bandsDb)
    }

    fun applyStudioFx(bass: Float, spatial: Float, reverb: Float, eightD: Boolean, loudness: Boolean) {
        store.setStudioFx(bass, spatial, reverb, eightD, loudness)
        audio.setStudioFx(bass, spatial, reverb, eightD, loudness)
    }

    fun togglePlayPause() {
        val cur = _state.value
        if (cur.currentTrack == null) return
        if (restoredUnloaded && cur.currentIndex in cur.queue.indices) {
            restoredUnloaded = false
            loadAndPlay(cur.currentIndex)
            return
        }
        if (cur.isPlaying) {
            audio.pause()
            _state.value = cur.copy(isPlaying = false)
        } else {
            audio.play()
            _state.value = cur.copy(isPlaying = true)
        }
    }

    fun seekTo(ms: Long) {
        val clamped = ms.coerceIn(0L, _state.value.durationMs.coerceAtLeast(0L))
        audio.seek(clamped)
        _state.value = _state.value.copy(positionMs = clamped)
    }

    fun seekBy(deltaMs: Long) = seekTo(_state.value.positionMs + deltaMs)

    fun setVolume(volume: Float) {
        val clamped = volume.coerceIn(0f, 1f)
        audio.setVolume(clamped)
        store.setVolume(clamped)
        _state.value = _state.value.copy(volume = clamped)
    }

    fun cyclePlaybackRate() {
        val next = when (_state.value.playbackRate) {
            in 0.0f..0.85f -> 1.0f
            in 0.85f..1.1f -> 1.25f
            in 1.1f..1.35f -> 1.5f
            else -> 0.75f
        }
        audio.setRate(next)
        _state.value = _state.value.copy(playbackRate = next)
    }

    fun adjustLyricsOffset(deltaMs: Long) {
        val next = (_state.value.lyricsOffsetMs + deltaMs).coerceIn(-3_000L, 3_000L)
        _state.value = _state.value.copy(lyricsOffsetMs = next)
    }

    fun skipNext() {
        val cur = _state.value
        if (cur.queue.isEmpty()) return
        // Negative RL signal if user skips within the first 15 seconds of a track
        if (cur.currentTrack != null && cur.positionMs in 1_500L..15_000L) {
            mlEngine.onQuickSkip(cur.currentTrack)
        }
        val nextIdx = if (cur.shuffleEnabled && cur.queue.size > 1) {
            (cur.queue.indices - cur.currentIndex).random()
        } else {
            cur.currentIndex + 1
        }
        if (nextIdx in cur.queue.indices) playQueueIndex(nextIdx)
    }

    fun skipPrevious() {
        if (_state.value.positionMs > 4_000L) {
            seekTo(0L)
            return
        }
        val prevIdx = _state.value.currentIndex - 1
        if (prevIdx in _state.value.queue.indices) playQueueIndex(prevIdx)
    }

    fun toggleShuffle() {
        _state.value = _state.value.copy(shuffleEnabled = !_state.value.shuffleEnabled)
    }

    fun toggleRepeatOne() {
        _state.value = _state.value.copy(repeatOne = !_state.value.repeatOne)
    }

    fun playNextInQueue(track: DesktopTrack) {
        val cur = _state.value
        if (cur.queue.isEmpty()) {
            playTracks(listOf(track))
            return
        }
        val insertAt = (cur.currentIndex + 1).coerceAtMost(cur.queue.size)
        val updated = cur.queue.toMutableList().apply { add(insertAt, track) }
        _state.value = cur.copy(queue = updated)
        prefetchNext()
    }

    fun addToQueue(track: DesktopTrack) {
        val cur = _state.value
        if (cur.queue.isEmpty()) {
            playTracks(listOf(track))
            return
        }
        _state.value = cur.copy(queue = cur.queue + track)
    }

    fun addAllToQueue(tracks: List<DesktopTrack>) {
        if (tracks.isEmpty()) return
        val cur = _state.value
        if (cur.queue.isEmpty()) {
            playTracks(tracks, 0, fetchRadioIfSingle = false)
            return
        }
        _state.value = cur.copy(queue = cur.queue + tracks)
    }

    fun removeFromQueue(index: Int) {
        val cur = _state.value
        if (index !in cur.queue.indices || index == cur.currentIndex) return
        val updated = cur.queue.toMutableList().apply { removeAt(index) }
        val newIdx = if (index < cur.currentIndex) cur.currentIndex - 1 else cur.currentIndex
        _state.value = cur.copy(queue = updated, currentIndex = newIdx)
    }

    fun setSleepTimer(minutes: Int?) {
        sleepJob?.cancel()
        if (minutes == null || minutes <= 0) {
            _state.value = _state.value.copy(sleepRemainingMinutes = null)
            return
        }
        _state.value = _state.value.copy(sleepRemainingMinutes = minutes)
        sleepJob = scope.launch {
            var remaining = minutes
            while (remaining > 0) {
                delay(60_000L)
                remaining--
                _state.value = _state.value.copy(sleepRemainingMinutes = remaining.takeIf { it > 0 })
            }
            if (_state.value.isPlaying) togglePlayPause()
        }
    }

    fun shutdown() {
        resolveJob?.cancel()
        prefetchJob?.cancel()
        lyricsJob?.cancel()
        sleepJob?.cancel()
        runCatching { store.savePlaybackSession(_state.value.queue, _state.value.currentIndex) }
        runCatching { store.saveMlSnapshot(mlEngine.exportSnapshot()) }
        audio.shutdown()
        localProxy.stop()
    }
}
