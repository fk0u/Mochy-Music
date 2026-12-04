// Stage 3: Graph Neural Network (2-Hop LightGCN Message Passing) + Session Transformer (Self-Attention)
// Models complex User <-> Track <-> Artist <-> Playlist relationships AND sequential listening order.
// Part of Mochy Music Desktop Recommendation Engine (GPL-3.0).

package com.mochyy.mochymusic.desktop.ml

import com.mochyy.mochymusic.desktop.data.DesktopPlaylist
import com.mochyy.mochymusic.desktop.data.DesktopTrack
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Lightweight 2-Hop Heterogeneous Graph Neural Network (LightGCN-style message passing)
 * connecting Track <-> Artist <-> Playlist <-> Co-Listening Session nodes.
 */
class MusicKnowledgeGnn {
    private val adjacency = HashMap<String, MutableMap<String, Float>>()
    private val baseEmbeddings = HashMap<String, FloatArray>()
    private var propagated = HashMap<String, FloatArray>()
    private var dirty = true

    private fun addEdge(u: String, v: String, weight: Float) {
        adjacency.getOrPut(u) { HashMap() }[v] = (adjacency[u]?.get(v) ?: 0f) + weight
        adjacency.getOrPut(v) { HashMap() }[u] = (adjacency[v]?.get(u) ?: 0f) + weight
        baseEmbeddings.putIfAbsent(u, VecMath.seededUnitVector(u))
        baseEmbeddings.putIfAbsent(v, VecMath.seededUnitVector(v))
        dirty = true
    }

    fun ingestTrack(track: DesktopTrack, weight: Float = 1.0f) {
        val tNode = "T:${track.id}"
        track.resolvedArtists().forEach { art ->
            val aNode = "A:${art.id ?: art.name.lowercase()}"
            addEdge(tNode, aNode, weight)
        }
        track.albumId?.let { albId ->
            addEdge(tNode, "ALB:$albId", weight * 0.8f)
        }
    }

    fun ingestPlaylist(playlist: DesktopPlaylist) {
        val pNode = "P:${playlist.id}"
        playlist.tracks.forEach { t ->
            ingestTrack(t, 0.8f)
            addEdge(pNode, "T:${t.id}", 1.2f)
        }
    }

    fun ingestSequentialTransition(prevTrackId: String, nextTrackId: String) {
        if (prevTrackId != nextTrackId) {
            addEdge("T:$prevTrackId", "T:$nextTrackId", 1.5f)
        }
    }

    /** Runs 2 hops of normalized neighborhood message passing (LightGCN aggregation). */
    private fun ensurePropagated() {
        if (!dirty) return
        var current = baseEmbeddings.mapValues { it.value.copyOf() }
        repeat(2) {
            val next = HashMap<String, FloatArray>(current.size)
            for ((node, emb) in current) {
                val neighbors = adjacency[node]
                if (neighbors.isNullOrEmpty()) {
                    next[node] = emb
                    continue
                }
                val acc = FloatArray(VecMath.DIM) { i -> emb[i] * 0.55f }
                val weightSum = neighbors.values.sum().coerceAtLeast(1e-5f)
                for ((nb, w) in neighbors) {
                    val nbEmb = current[nb] ?: continue
                    val factor = 0.45f * (w / weightSum)
                    for (i in 0 until VecMath.DIM) acc[i] += nbEmb[i] * factor
                }
                next[node] = VecMath.normalize(acc)
            }
            current = next
        }
        propagated = HashMap(current)
        dirty = false
    }

    fun trackEmbedding(trackId: String): FloatArray {
        ensurePropagated()
        return propagated["T:$trackId"] ?: VecMath.seededUnitVector("T:$trackId")
    }
}

/**
 * Sequential Session Transformer using Sinusoidal Positional Encoding +
 * Scaled Dot-Product Self-Attention: Attention(Q, K, V) = softmax(Q K^T / sqrt(d_k)) V.
 */
class SessionTransformer {
    private val scale = 1f / sqrt(VecMath.DIM.toFloat())

    /**
     * Encodes an ordered sequence of recent session track embeddings into a single
     * next-track context vector by attending from the most recent track over the session history.
     */
    fun encodeSession(orderedEmbeddings: List<FloatArray>): FloatArray {
        if (orderedEmbeddings.isEmpty()) return FloatArray(VecMath.DIM)
        val seq = orderedEmbeddings.takeLast(12)

        // Add sinusoidal positional encoding (recent positions carry stronger recency phase)
        val posEncoded = seq.mapIndexed { pos, vec ->
            FloatArray(VecMath.DIM) { d ->
                val freq = 1.0 / Math.pow(1000.0, (2.0 * (d / 2)) / VecMath.DIM)
                val angle = (pos + 1) * freq
                val pe = (if (d % 2 == 0) sin(angle) else cos(angle)).toFloat() * 0.12f
                vec[d] + pe
            }
        }

        // Query = most recent track representation; Keys & Values = full session sequence
        val query = posEncoded.last()
        val logits = FloatArray(posEncoded.size) { idx ->
            // Recency bias + scaled dot-product attention
            val recencyBonus = (idx.toFloat() / posEncoded.size.coerceAtLeast(1)) * 0.25f
            VecMath.dot(query, posEncoded[idx]) * scale + recencyBonus
        }

        // Numerically stable softmax
        val maxLogit = logits.maxOrNull() ?: 0f
        val exps = FloatArray(logits.size) { i -> exp((logits[i] - maxLogit).toDouble()).toFloat() }
        val expSum = exps.sum().coerceAtLeast(1e-7f)

        val context = FloatArray(VecMath.DIM)
        for (i in posEncoded.indices) {
            val attnWeight = exps[i] / expSum
            val v = posEncoded[i]
            for (d in 0 until VecMath.DIM) context[d] += attnWeight * v[d]
        }
        return VecMath.normalize(context)
    }
}
