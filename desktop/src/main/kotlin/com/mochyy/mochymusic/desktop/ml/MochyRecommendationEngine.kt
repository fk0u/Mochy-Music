// Unified 4-Stage ML Recommendation Orchestrator for Mochy Music Desktop:
// Stage 1: Matrix Factorization + Annoy Vector Search
// Stage 2: Audio Mel-Spectrogram CNN (live FFT frames)
// Stage 3: Heterogeneous GNN + Session Transformer (Self-Attention)
// Stage 4: Contextual Bandit (BaRT / LinUCB Exploit vs Explore)

package com.mochyy.mochymusic.desktop.ml

import com.mochyy.mochymusic.desktop.data.DesktopPersistedState
import com.mochyy.mochymusic.desktop.data.DesktopTrack
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import java.util.concurrent.ConcurrentHashMap

@Serializable
data class PersistedSonicProfile(
    val embedding: List<Float>,
    val sonicTag: String,
    val energy: Float,
    val bassRatio: Float,
    val brightness: Float,
)

@Serializable
data class DesktopMlSnapshot(
    val mfUserVector: List<Float> = emptyList(),
    val banditDiagA: List<Float> = emptyList(),
    val banditBVec: List<Float> = emptyList(),
    val banditArmPulls: Map<String, Int> = emptyMap(),
    val banditTotalPulls: Int = 1,
    val cnnProfiles: Map<String, PersistedSonicProfile> = emptyMap(),
)

data class RankedRecommendation(
    val track: DesktopTrack,
    val score: Float,
    val matchPercent: Int,
    val badge: String, // e.g., "96% Match · Exploit", "Discovery · BaRT", "Deep Bass · CNN"
    val isExploration: Boolean,
)

class MochyRecommendationEngine {
    private val mfModel = MatrixFactorizationModel()
    private val spectralCnn = AudioSpectralCnn()
    private val knowledgeGnn = MusicKnowledgeGnn()
    private val sessionTransformer = SessionTransformer()
    private val bartBandit = BartContextualBandit()

    private val sessionHistory = ArrayDeque<String>(24)
    private val lastContextByTrack = ConcurrentHashMap<String, FloatArray>()
    private val catalogById = ConcurrentHashMap<String, DesktopTrack>()

    private val _mode = MutableStateFlow(ExplorationMode.BALANCED)
    val mode: StateFlow<ExplorationMode> = _mode.asStateFlow()

    fun setExplorationMode(next: ExplorationMode) {
        _mode.value = next
    }

    fun exportSnapshot(): DesktopMlSnapshot {
        val (diagA, bVec, pullsPair) = bartBandit.exportState()
        val cnnMap = spectralCnn.exportProfiles(limit = 200).mapValues { (_, p) ->
            PersistedSonicProfile(
                embedding = p.embedding.toList(),
                sonicTag = p.sonicTag,
                energy = p.energy,
                bassRatio = p.bassRatio,
                brightness = p.brightness,
            )
        }
        return DesktopMlSnapshot(
            mfUserVector = mfModel.exportUserVector(),
            banditDiagA = diagA,
            banditBVec = bVec,
            banditArmPulls = pullsPair.first,
            banditTotalPulls = pullsPair.second,
            cnnProfiles = cnnMap,
        )
    }

    fun restoreSnapshot(snapshot: DesktopMlSnapshot) {
        mfModel.restoreUserVector(snapshot.mfUserVector)
        bartBandit.restoreState(
            savedA = snapshot.banditDiagA,
            savedB = snapshot.banditBVec,
            savedPulls = snapshot.banditArmPulls,
            savedTotal = snapshot.banditTotalPulls,
        )
        spectralCnn.restoreProfiles(
            snapshot.cnnProfiles.mapValues { (_, p) ->
                AudioCnnProfile(
                    embedding = p.embedding.toFloatArray(),
                    sonicTag = p.sonicTag,
                    energy = p.energy,
                    bassRatio = p.bassRatio,
                    brightness = p.brightness,
                )
            },
        )
    }

    /** Bootstraps MF latent space, GNN graph, and BaRT priors from persisted user library & history. */
    fun bootstrap(state: DesktopPersistedState) {
        state.playlists.forEach { pl ->
            knowledgeGnn.ingestPlaylist(pl)
            pl.tracks.forEach { registerTrack(it) }
        }
        state.likedTracks.forEach { t ->
            registerTrack(t)
            mfModel.observeInteraction(t.id, t.artist, implicitRating = 1.0f)
        }
        state.recentTracks.asReversed().forEachIndexed { idx, t ->
            registerTrack(t)
            val count = (state.playCounts[t.id] ?: 1).coerceAtMost(10)
            val rating = (0.45f + count * 0.08f).coerceAtMost(1.0f)
            mfModel.observeInteraction(t.id, t.artist, implicitRating = rating)
            if (idx > 0) {
                knowledgeGnn.ingestSequentialTransition(state.recentTracks.asReversed()[idx - 1].id, t.id)
            }
            pushSessionTrack(t.id)
        }
    }

    fun registerTrack(track: DesktopTrack) {
        catalogById[track.id] = track
        mfModel.registerCandidate(track.id, track.artist)
        knowledgeGnn.ingestTrack(track)
    }

    /** Feeds real live 16-band FFT spectrum frames into the Audio Spectral CNN (Stage 2). */
    fun onAudioSpectrumFrame(trackId: String, bands: List<Float>) {
        spectralCnn.ingestSpectrumFrame(trackId, bands)
    }

    fun getSonicTag(trackId: String): String? = spectralCnn.getProfile(trackId)?.sonicTag

    /** Records a track play transition into MF, GNN, Session Transformer, and BaRT Bandit. */
    fun onTrackPlayed(track: DesktopTrack) {
        registerTrack(track)
        val prevId = sessionHistory.lastOrNull()
        if (prevId != null && prevId != track.id) {
            knowledgeGnn.ingestSequentialTransition(prevId, track.id)
        }
        pushSessionTrack(track.id)
        mfModel.observeInteraction(track.id, track.artist, implicitRating = 0.65f)
        val features = lastContextByTrack[track.id] ?: computeContextFeatures(track, playCount = 1)
        bartBandit.updateReward(track.id, features, reward = 0.55f)
    }

    /** Positive reinforcement when user likes or finishes >70% of a track. */
    fun onPositiveFeedback(track: DesktopTrack, weight: Float = 1.0f) {
        registerTrack(track)
        mfModel.observeInteraction(track.id, track.artist, implicitRating = weight)
        val features = lastContextByTrack[track.id] ?: computeContextFeatures(track, playCount = 1)
        bartBandit.updateReward(track.id, features, reward = weight)
    }

    /** Negative reinforcement when user skips a track quickly (< 15 seconds). */
    fun onQuickSkip(track: DesktopTrack) {
        registerTrack(track)
        mfModel.observeInteraction(track.id, track.artist, implicitRating = -0.35f)
        val features = lastContextByTrack[track.id] ?: computeContextFeatures(track, playCount = 1)
        bartBandit.updateReward(track.id, features, reward = -0.60f)
    }

    private fun pushSessionTrack(trackId: String) {
        if (sessionHistory.lastOrNull() == trackId) return
        sessionHistory.addLast(trackId)
        if (sessionHistory.size > 20) sessionHistory.removeFirst()
    }

    private fun computeContextFeatures(track: DesktopTrack, playCount: Int): FloatArray {
        // Feature 0: Stage 1 MF / Annoy latent affinity
        val mfAffinity = mfModel.predictAffinity(track.id, track.artist)

        // Feature 1: Stage 2 Audio Spectral CNN acoustic match
        val cnnAffinity = spectralCnn.acousticAffinity(track.id, sessionHistory.toList())

        // Feature 2: Stage 3 GNN + Session Transformer sequential coherence
        val sessionEmbeddings = sessionHistory.map { knowledgeGnn.trackEmbedding(it) }
        val gnnCoherence = if (sessionEmbeddings.isEmpty()) {
            0.5f
        } else {
            val sessionVec = sessionTransformer.encodeSession(sessionEmbeddings)
            val candVec = knowledgeGnn.trackEmbedding(track.id)
            ((VecMath.cosine(sessionVec, candVec) + 1f) * 0.5f).coerceIn(0f, 1f)
        }

        // Feature 3: Novelty signal for BaRT exploration
        val novelty = 1f / (1f + playCount.toFloat())

        return floatArrayOf(mfAffinity, cnnAffinity, gnnCoherence, novelty)
    }

    /**
     * Ranks any candidate track list (e.g. YouTube Radio queue or Home candidates)
     * through all 4 ML stages: Annoy + Spectral CNN + GNN/Transformer + BaRT Bandit.
     */
    fun rankCandidates(
        candidates: List<DesktopTrack>,
        playCounts: Map<String, Int> = emptyMap(),
        excludeIds: Set<String> = emptySet(),
        limit: Int = 20,
    ): List<RankedRecommendation> {
        if (candidates.isEmpty()) return emptyList()
        val unique = candidates.distinctBy { it.id }.filterNot { it.id in excludeIds }
        unique.forEach { registerTrack(it) }

        // Stage 1 Annoy fast neighbor lookup boost
        val annoyBoost = mfModel.nearestNeighbors(topK = 30, excludeIds = excludeIds).toMap()
        val activeMode = _mode.value

        return unique.map { track ->
            val plays = playCounts[track.id] ?: 0
            val features = computeContextFeatures(track, plays)
            lastContextByTrack[track.id] = features

            val annoyBonus = ((annoyBoost[track.id] ?: 0f) + 1f) * 0.08f
            val bandit = bartBandit.scoreCandidate(track.id, features, activeMode)
            val finalScore = bandit.totalScore + annoyBonus
            val matchPct = ((features[0] * 0.45f + features[2] * 0.35f + features[1] * 0.20f) * 100f)
                .toInt()
                .coerceIn(62, 99)

            val sonicTag = spectralCnn.getProfile(track.id)?.sonicTag
            val badge = when {
                bandit.isExplorationPick -> "Discovery · BaRT"
                sonicTag != null -> "$sonicTag · CNN"
                else -> "$matchPct% Match · Annoy"
            }

            RankedRecommendation(
                track = track,
                score = finalScore,
                matchPercent = matchPct,
                badge = badge,
                isExploration = bandit.isExplorationPick,
            )
        }
            .sortedByDescending { it.score }
            .take(limit)
    }
}
