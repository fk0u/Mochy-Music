// Stage 4: Reinforcement Learning — Contextual Bandits (BaRT / LinUCB)
// Balances exploiting known user favorites vs exploring novel tracks with high upside.
// Part of Mochy Music Desktop Recommendation Engine (GPL-3.0).

package com.mochyy.mochymusic.desktop.ml

import kotlin.math.ln
import kotlin.math.sqrt

enum class ExplorationMode(val label: String, val alpha: Float, val description: String) {
    EXPLOIT("Focus", 0.20f, "Mostly songs & artists closely matching your proven taste"),
    BALANCED("Balanced", 0.55f, "BaRT optimal blend of familiar favorites and fresh discoveries"),
    EXPLORE("Discovery", 1.10f, "Actively explores novel artists, subgenres, and acoustic vibes"),
}

data class BanditScore(
    val totalScore: Float,
    val exploitReward: Float,
    val exploreBonus: Float,
    val isExplorationPick: Boolean,
)

/**
 * Diagonal-approximated LinUCB Contextual Bandit (BaRT — Bandits for Recommendations as Treatments).
 * Feature vector x (4 dims):
 *   x[0] = Matrix Factorization / Annoy latent affinity
 *   x[1] = Audio Spectral CNN acoustic match
 *   x[2] = GNN + Session Transformer sequential coherence
 *   x[3] = Novelty indicator (1.0 if never played, decays with play count)
 */
class BartContextualBandit {
    private val dim = 4
    // Ridge regression parameters: diag(A) initialized to 1.0, b initialized with sensible prior weights
    private val diagA = FloatArray(dim) { 1.0f }
    private val bVec = floatArrayOf(0.50f, 0.25f, 0.45f, 0.15f)
    private val armPulls = HashMap<String, Int>()
    private var totalPulls = 1

    /** Computes LinUCB score = theta^T x + alpha * sqrt(x^T A^{-1} x) + novelty UCB bonus. */
    @Synchronized
    fun scoreCandidate(
        trackId: String,
        contextFeatures: FloatArray,
        mode: ExplorationMode,
    ): BanditScore {
        var exploit = 0f
        var variance = 0f
        for (i in 0 until dim) {
            val thetaI = bVec[i] / diagA[i]
            val xi = contextFeatures.getOrElse(i) { 0f }
            exploit += thetaI * xi
            variance += (xi * xi) / diagA[i]
        }
        val pulls = armPulls[trackId] ?: 0
        val armUncertainty = sqrt(ln(totalPulls.toDouble() + 1.0).toFloat() / (pulls + 1f))
        val exploreBonus = mode.alpha * (sqrt(variance.coerceAtLeast(0f)) * 0.5f + armUncertainty * 0.35f)
        val total = exploit + exploreBonus
        val isExplore = pulls == 0 && exploreBonus > exploit * 0.38f

        return BanditScore(
            totalScore = total,
            exploitReward = exploit,
            exploreBonus = exploreBonus,
            isExplorationPick = isExplore,
        )
    }

    /** Online reinforcement learning update from real user reward (+1.0 like/complete, +0.5 play, -0.6 quick skip). */
    @Synchronized
    fun updateReward(trackId: String, contextFeatures: FloatArray, reward: Float) {
        val clampedReward = reward.coerceIn(-1f, 1.5f)
        for (i in 0 until dim) {
            val xi = contextFeatures.getOrElse(i) { 0f }
            diagA[i] += xi * xi
            bVec[i] += clampedReward * xi
        }
        armPulls[trackId] = (armPulls[trackId] ?: 0) + 1
        totalPulls++
    }

    @Synchronized
    fun exportState(): Triple<List<Float>, List<Float>, Pair<Map<String, Int>, Int>> =
        Triple(diagA.toList(), bVec.toList(), armPulls.toMap() to totalPulls)

    @Synchronized
    fun restoreState(savedA: List<Float>, savedB: List<Float>, savedPulls: Map<String, Int>, savedTotal: Int) {
        if (savedA.size == dim && savedB.size == dim) {
            for (i in 0 until dim) {
                diagA[i] = savedA[i].coerceAtLeast(0.5f)
                bVec[i] = savedB[i]
            }
        }
        armPulls.clear()
        armPulls.putAll(savedPulls)
        totalPulls = savedTotal.coerceAtLeast(1)
    }
}
