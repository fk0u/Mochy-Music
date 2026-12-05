// Stage 1: Online Matrix Factorization (SGD Latent Space) + Annoy (Approximate Nearest Neighbor Forest)
// Part of Mochy Music Desktop Recommendation Engine (GPL-3.0).

package com.mochyy.mochymusic.desktop.ml

import kotlin.math.sqrt
import kotlin.random.Random

/**
 * 32-dimensional latent vector math utilities.
 */
object VecMath {
    const val DIM = 32

    fun dot(a: FloatArray, b: FloatArray): Float {
        val n = minOf(a.size, b.size)
        var s = 0f
        for (i in 0 until n) s += a[i] * b[i]
        return s
    }

    fun norm(a: FloatArray): Float {
        var s = 0f
        for (v in a) s += v * v
        return sqrt(s)
    }

    fun normalize(a: FloatArray): FloatArray {
        val n = norm(a)
        if (n < 1e-7f) return a.copyOf()
        return FloatArray(a.size) { i -> a[i] / n }
    }

    fun cosine(a: FloatArray, b: FloatArray): Float {
        val na = norm(a)
        val nb = norm(b)
        if (na < 1e-7f || nb < 1e-7f) return 0f
        return (dot(a, b) / (na * nb)).coerceIn(-1f, 1f)
    }

    /** Deterministic pseudo-random unit vector seeded by an ID (cold-start latent prior). */
    fun seededUnitVector(seedKey: String, dim: Int = DIM): FloatArray {
        val rng = Random(seedKey.hashCode().toLong() * 2654435761L)
        val raw = FloatArray(dim) { (rng.nextFloat() * 2f - 1f) }
        return normalize(raw)
    }
}

/**
 * Real Annoy (Approximate Nearest Neighbor Oh Yeah) Random-Projection Forest.
 * Partitions vectors using recursive random hyperplanes (midpoints between two sampled points)
 * and searches candidate leaves across `numTrees` trees in O(numTrees * log N).
 */
class AnnoyForest(
    private val numTrees: Int = 8,
    private val maxLeafSize: Int = 8,
    private val seed: Int = 42,
) {
    private sealed interface Node {
        data class Split(
            val normal: FloatArray,
            val offset: Float,
            val left: Node,
            val right: Node,
        ) : Node

        data class Leaf(val ids: List<String>) : Node
    }

    private var vectors: Map<String, FloatArray> = emptyMap()
    private var trees: List<Node> = emptyList()

    fun build(items: Map<String, FloatArray>) {
        vectors = items.mapValues { VecMath.normalize(it.value) }
        if (vectors.isEmpty()) {
            trees = emptyList()
            return
        }
        val allIds = vectors.keys.toList()
        val rng = Random(seed)
        trees = List(numTrees) { buildTree(allIds, rng, depth = 0) }
    }

    private fun buildTree(ids: List<String>, rng: Random, depth: Int): Node {
        if (ids.size <= maxLeafSize || depth >= 14) return Node.Leaf(ids)

        val aId = ids[rng.nextInt(ids.size)]
        var bId = ids[rng.nextInt(ids.size)]
        if (bId == aId && ids.size > 1) {
            bId = ids[(ids.indexOf(aId) + 1) % ids.size]
        }
        val va = vectors[aId] ?: return Node.Leaf(ids)
        val vb = vectors[bId] ?: return Node.Leaf(ids)

        val dim = va.size
        val normal = FloatArray(dim) { i -> va[i] - vb[i] }
        if (VecMath.norm(normal) < 1e-6f) return Node.Leaf(ids)
        val unitNormal = VecMath.normalize(normal)
        var offset = 0f
        for (i in 0 until dim) offset += unitNormal[i] * ((va[i] + vb[i]) * 0.5f)

        val leftIds = ArrayList<String>(ids.size / 2)
        val rightIds = ArrayList<String>(ids.size / 2)
        for (id in ids) {
            val v = vectors[id] ?: continue
            if (VecMath.dot(v, unitNormal) <= offset) leftIds.add(id) else rightIds.add(id)
        }
        if (leftIds.isEmpty() || rightIds.isEmpty()) return Node.Leaf(ids)

        return Node.Split(
            normal = unitNormal,
            offset = offset,
            left = buildTree(leftIds, rng, depth + 1),
            right = buildTree(rightIds, rng, depth + 1),
        )
    }

    /** Returns top-K approximate nearest neighbors sorted by cosine similarity descending. */
    fun search(query: FloatArray, topK: Int = 15, excludeIds: Set<String> = emptySet()): List<Pair<String, Float>> {
        if (trees.isEmpty() || vectors.isEmpty()) return emptyList()
        val q = VecMath.normalize(query)
        val candidates = LinkedHashSet<String>()

        for (tree in trees) {
            collectLeaf(tree, q, candidates)
        }

        // If the forest is tiny, ensure we always have enough candidates
        if (candidates.size < topK * 2 && vectors.size <= 256) {
            candidates.addAll(vectors.keys)
        }

        return candidates
            .asSequence()
            .filter { it !in excludeIds }
            .mapNotNull { id -> vectors[id]?.let { v -> id to VecMath.cosine(q, v) } }
            .sortedByDescending { it.second }
            .take(topK)
            .toList()
    }

    private fun collectLeaf(node: Node, q: FloatArray, out: MutableSet<String>) {
        when (node) {
            is Node.Leaf -> out.addAll(node.ids)
            is Node.Split -> {
                val margin = VecMath.dot(q, node.normal) - node.offset
                if (margin <= 0f) {
                    collectLeaf(node.left, q, out)
                    if (margin > -0.08f) collectLeaf(node.right, q, out)
                } else {
                    collectLeaf(node.right, q, out)
                    if (margin < 0.08f) collectLeaf(node.left, q, out)
                }
            }
        }
    }
}

/**
 * Online Matrix Factorization (regularized SGD) mapping the user and tracks into a shared 32-dim latent space.
 */
class MatrixFactorizationModel(
    private val learningRate: Float = 0.08f,
    private val reg: Float = 0.02f,
) {
    private var userVector: FloatArray = FloatArray(VecMath.DIM) { 0.1f }
    private val itemVectors = HashMap<String, FloatArray>()
    private val annoy = AnnoyForest(numTrees = 8, maxLeafSize = 6)
    private var dirty = true

    fun userEmbedding(): FloatArray = VecMath.normalize(userVector)

    fun exportUserVector(): List<Float> = userVector.toList()

    fun restoreUserVector(saved: List<Float>) {
        if (saved.size == VecMath.DIM) {
            userVector = VecMath.normalize(saved.toFloatArray())
            dirty = true
        }
    }

    fun itemEmbedding(trackId: String, artistKey: String): FloatArray {
        return itemVectors.getOrPut(trackId) {
            val base = VecMath.seededUnitVector("track:$trackId")
            val art = VecMath.seededUnitVector("artist:$artistKey")
            VecMath.normalize(FloatArray(VecMath.DIM) { i -> base[i] * 0.65f + art[i] * 0.35f })
        }
    }

    /** Online SGD step: minimizes (rating - u·v_i)^2 + reg * (||u||^2 + ||v_i||^2). */
    fun observeInteraction(trackId: String, artistKey: String, implicitRating: Float) {
        val v = itemEmbedding(trackId, artistKey)
        val pred = VecMath.dot(userVector, v)
        val err = (implicitRating - pred).coerceIn(-2f, 2f)

        val nextU = FloatArray(VecMath.DIM)
        val nextV = FloatArray(VecMath.DIM)
        for (i in 0 until VecMath.DIM) {
            nextU[i] = userVector[i] + learningRate * (err * v[i] - reg * userVector[i])
            nextV[i] = v[i] + learningRate * (err * userVector[i] - reg * v[i])
        }
        userVector = VecMath.normalize(nextU)
        itemVectors[trackId] = VecMath.normalize(nextV)
        dirty = true
    }

    fun registerCandidate(trackId: String, artistKey: String) {
        if (!itemVectors.containsKey(trackId)) {
            itemEmbedding(trackId, artistKey)
            dirty = true
        }
    }

    fun nearestNeighbors(topK: Int = 20, excludeIds: Set<String> = emptySet()): List<Pair<String, Float>> {
        if (dirty) {
            annoy.build(itemVectors)
            dirty = false
        }
        return annoy.search(userEmbedding(), topK = topK, excludeIds = excludeIds)
    }

    fun predictAffinity(trackId: String, artistKey: String): Float {
        val v = itemEmbedding(trackId, artistKey)
        return ((VecMath.cosine(userEmbedding(), v) + 1f) * 0.5f).coerceIn(0f, 1f)
    }
}
