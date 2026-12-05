// Stage 2: Audio Mel-Spectrogram Convolutional Neural Network (CNN)
// Analyzes real live 16-band mel/log-spaced FFT frames from MochyAudioHelper.swift
// to extract acoustic fingerprints and subgenre/mood descriptors for cold-start tracks.
// Part of Mochy Music Desktop Recommendation Engine (GPL-3.0).

package com.mochyy.mochymusic.desktop.ml

import kotlin.math.max

data class AudioCnnProfile(
    val embedding: FloatArray, // 16-dim L2-normalized acoustic embedding
    val sonicTag: String,      // Detected acoustic character (e.g., "Deep Bass", "Vocal Focus")
    val energy: Float,
    val bassRatio: Float,
    val brightness: Float,
)

/**
 * Lightweight real 2-layer 2D Convolutional Neural Network operating on [16 freq bands x 32 time frames]
 * mel-spectrogram patches captured from real live playback FFT frames.
 * Layer 1: 4 multi-scale 3x3 spectral-temporal conv filters (bass pulse, harmonic sustain, vocal formant, transient attack) + ReLU
 * Layer 2: Global Average + Global Max Pooling across time & frequency bands -> 16-dim L2-normalized embedding.
 */
class AudioSpectralCnn {
    companion object {
        const val FREQ_BINS = 16
        const val TIME_FRAMES = 32
        const val EMBED_DIM = 16

        // 4 hand-initialized 3x3 acoustic conv kernels (freq x time):
        // K0: Vertical/temporal onset detector (percussive transients & drums)
        private val KERNEL_TRANSIENT = arrayOf(
            floatArrayOf(-0.5f, 0.0f, 0.5f),
            floatArrayOf(-1.0f, 0.0f, 1.0f),
            floatArrayOf(-0.5f, 0.0f, 0.5f),
        )

        // K1: Horizontal harmonic sustain detector (melodic chords / ambient pads)
        private val KERNEL_HARMONIC = arrayOf(
            floatArrayOf(-0.4f, -0.4f, -0.4f),
            floatArrayOf(0.8f, 0.8f, 0.8f),
            floatArrayOf(-0.4f, -0.4f, -0.4f),
        )

        // K2: Low-mid energy smoothing kernel (bass / warmth)
        private val KERNEL_WARMTH = arrayOf(
            floatArrayOf(0.15f, 0.25f, 0.15f),
            floatArrayOf(0.25f, 0.45f, 0.25f),
            floatArrayOf(0.15f, 0.25f, 0.15f),
        )

        // K3: Diagonal spectral sweep detector (vocal pitch / synth sweeps)
        private val KERNEL_SWEEP = arrayOf(
            floatArrayOf(0.7f, 0.1f, -0.6f),
            floatArrayOf(0.1f, 0.6f, 0.1f),
            floatArrayOf(-0.6f, 0.1f, 0.7f),
        )

        private val KERNELS = listOf(KERNEL_TRANSIENT, KERNEL_HARMONIC, KERNEL_WARMTH, KERNEL_SWEEP)
    }

    private val trackBuffers = HashMap<String, ArrayDeque<FloatArray>>()
    private val profiles = HashMap<String, AudioCnnProfile>()

    /** Push one live 16-band FFT frame for the currently playing track. */
    @Synchronized
    fun ingestSpectrumFrame(trackId: String, bands: List<Float>) {
        if (bands.size < FREQ_BINS) return
        val buf = trackBuffers.getOrPut(trackId) { ArrayDeque(TIME_FRAMES + 2) }
        val frame = FloatArray(FREQ_BINS) { i -> bands[i].coerceIn(0f, 1f) }
        buf.addLast(frame)
        if (buf.size > TIME_FRAMES) buf.removeFirst()

        // Recompute CNN embedding once we have at least 12 frames (~0.5s of audio) and every 10 frames thereafter
        if (buf.size >= 12 && buf.size % 6 == 0) {
            profiles[trackId] = runConvForward(buf.toList())
        }
    }

    /** Direct forward pass for testing or offline spectrogram analysis. */
    fun runConvForward(frames: List<FloatArray>): AudioCnnProfile {
        val tLen = frames.size.coerceAtLeast(3)
        val outVec = FloatArray(EMBED_DIM)

        // 4 kernels x 4 frequency sub-bands (sub-bass, low-mid, vocal-mid, treble) -> 16-dim pooled CNN feature map
        for (kIdx in KERNELS.indices) {
            val kernel = KERNELS[kIdx]
            for (region in 0 until 4) {
                val fStart = region * 4
                val fEnd = (fStart + 4).coerceAtMost(FREQ_BINS)
                var sumAct = 0f
                var maxAct = 0f
                var count = 0

                for (t in 1 until (tLen - 1)) {
                    for (f in max(1, fStart) until minOf(fEnd, FREQ_BINS - 1)) {
                        var acc = 0f
                        for (df in -1..1) {
                            for (dt in -1..1) {
                                acc += frames[t + dt][f + df] * kernel[df + 1][dt + 1]
                            }
                        }
                        val relu = max(0f, acc)
                        sumAct += relu
                        if (relu > maxAct) maxAct = relu
                        count++
                    }
                }
                val avgPool = if (count > 0) sumAct / count else 0f
                outVec[kIdx * 4 + region] = avgPool * 0.65f + maxAct * 0.35f
            }
        }

        // Compute interpretable sonic descriptors
        var bassSum = 0f
        var midSum = 0f
        var highSum = 0f
        for (fr in frames) {
            for (i in 0..3) bassSum += fr[i]
            for (i in 4..10) midSum += fr[i]
            for (i in 11..15) highSum += fr[i]
        }
        val denom = frames.size.toFloat().coerceAtLeast(1f)
        val bassAvg = bassSum / (4f * denom)
        val midAvg = midSum / (7f * denom)
        val highAvg = highSum / (5f * denom)
        val energy = ((bassAvg + midAvg + highAvg) / 3f).coerceIn(0f, 1f)
        val total = (bassAvg + midAvg + highAvg).coerceAtLeast(1e-5f)
        val bassRatio = bassAvg / total
        val brightness = highAvg / total

        val tag = when {
            bassRatio > 0.44f && energy > 0.32f -> "Deep Bass"
            brightness > 0.34f && energy > 0.35f -> "Energetic"
            midAvg / total > 0.42f -> "Vocal Focus"
            energy < 0.24f -> "Ambient Chill"
            else -> "Balanced Acoustic"
        }

        return AudioCnnProfile(
            embedding = VecMath.normalize(outVec),
            sonicTag = tag,
            energy = energy,
            bassRatio = bassRatio,
            brightness = brightness,
        )
    }

    @Synchronized
    fun getProfile(trackId: String): AudioCnnProfile? = profiles[trackId]

    @Synchronized
    fun exportProfiles(limit: Int = 200): Map<String, AudioCnnProfile> =
        profiles.entries.take(limit).associate { it.key to it.value }

    @Synchronized
    fun restoreProfiles(saved: Map<String, AudioCnnProfile>) {
        saved.forEach { (id, prof) ->
            if (prof.embedding.size == EMBED_DIM) profiles[id] = prof
        }
    }

    /** Computes acoustic cosine similarity between a candidate track and the user's recently heard CNN profiles. */
    @Synchronized
    fun acousticAffinity(candidateId: String, recentTrackIds: List<String>): Float {
        val cand = profiles[candidateId] ?: return 0.5f
        val recentProfiles = recentTrackIds.mapNotNull { profiles[it] }
        if (recentProfiles.isEmpty()) return 0.5f
        val avgSim = recentProfiles.map { VecMath.cosine(cand.embedding, it.embedding) }.average().toFloat()
        return ((avgSim + 1f) * 0.5f).coerceIn(0f, 1f)
    }
}
