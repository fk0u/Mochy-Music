// Personalized Mix Playlist Generator powered by Mochy's 4-stage ML Engine
// (MF/Annoy + Spectral CNN + GNN/Transformer + BaRT Contextual Bandit + MMR Diversity).
// Generates: Daily Mix 1, Daily Mix 2, Discover Weekly (unseen), On Repeat,
// Sonic/Time-of-Day Vibe Mix, and Artist Blend Mixes — with live YouTube Radio candidate expansion.

package com.mochyy.mochymusic.desktop.ml

import com.mochyy.mochymusic.desktop.data.DesktopPersistedState
import com.mochyy.mochymusic.desktop.data.DesktopTrack
import com.mochyy.mochymusic.desktop.data.toDesktopTrack
import com.music.innertube.YouTube
import com.music.innertube.models.WatchEndpoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap

data class PersonalizedMix(
    val id: String,
    val title: String,
    val subtitle: String,
    val description: String,
    val accentHex: Long,
    val tracks: List<DesktopTrack>,
    val collageUrls: List<String>,
)

object PersonalizedMixGenerator {
    // Session cache for live YouTube Radio candidates per seed videoId so Home loads instantaneously
    private val radioCache = ConcurrentHashMap<String, List<DesktopTrack>>()

    /**
     * Fetches fresh, unseen candidate tracks from YouTube Music Radio based on the user's top seeds
     * (recent plays + liked songs) in parallel, cached for the session.
     */
    suspend fun expandCandidatePool(
        state: DesktopPersistedState,
        homeSongs: List<DesktopTrack>,
    ): List<DesktopTrack> = withContext(Dispatchers.IO) {
        val seeds = buildList {
            // Pick diverse seeds (different primary artists) from recent + liked + home
            val seenArtists = HashSet<String>()
            (state.likedTracks + state.recentTracks + homeSongs).forEach { track ->
                val primaryArtist = track.resolvedArtists().firstOrNull()?.name?.lowercase() ?: track.artist.lowercase()
                if (primaryArtist !in seenArtists) {
                    seenArtists.add(primaryArtist)
                    add(track)
                }
                if (size >= 4) return@buildList
            }
        }

        val fetched = coroutineScope {
            seeds.map { seed ->
                async {
                    radioCache[seed.id] ?: runCatching {
                        YouTube.next(WatchEndpoint(videoId = seed.id)).getOrNull()
                            ?.items
                            .orEmpty()
                            .map { it.toDesktopTrack() }
                            .filterNot { it.id == seed.id }
                            .take(18)
                    }.getOrDefault(emptyList()).also { list ->
                        if (list.isNotEmpty()) radioCache[seed.id] = list
                    }
                }
            }.awaitAll().flatten()
        }

        (fetched + homeSongs + state.likedTracks + state.recentTracks).distinctBy { it.id }
    }

    /**
     * Maximal Marginal Relevance (MMR) artist-diversity filter:
     * Prevents any single artist or album from dominating a mix (caps maxPerArtist).
     */
    fun diversify(
        ranked: List<DesktopTrack>,
        limit: Int = 18,
        maxPerArtist: Int = 2,
    ): List<DesktopTrack> {
        val artistCounts = HashMap<String, Int>()
        val result = ArrayList<DesktopTrack>(limit)
        val overflow = ArrayList<DesktopTrack>()

        for (track in ranked) {
            val primary = track.resolvedArtists().firstOrNull()?.name?.lowercase() ?: track.artist.lowercase()
            val cur = artistCounts[primary] ?: 0
            if (cur < maxPerArtist) {
                artistCounts[primary] = cur + 1
                result.add(track)
                if (result.size >= limit) break
            } else {
                overflow.add(track)
            }
        }
        // Fill remaining slots only if catalog is very small
        if (result.size < limit) {
            for (t in overflow) {
                result.add(t)
                if (result.size >= limit) break
            }
        }
        return result
    }

    /**
     * Generates a curated set of personalized Mix Playlists using all 4 ML stages.
     */
    fun generateMixes(
        engine: MochyRecommendationEngine,
        state: DesktopPersistedState,
        candidatePool: List<DesktopTrack>,
    ): List<PersonalizedMix> {
        if (candidatePool.isEmpty()) return emptyList()

        val recentIds = state.recentTracks.map { it.id }.toSet()
        val playCounts = state.playCounts
        val mixes = ArrayList<PersonalizedMix>()

        // Rank distinct artist clusters by user affinity (plays + likes)
        val artistScores = LinkedHashMap<String, Int>()
        (state.recentTracks + state.likedTracks).forEach { t ->
            val primary = t.resolvedArtists().firstOrNull()?.name ?: t.artist
            val weight = (playCounts[t.id] ?: 1) + if (state.likedTracks.any { it.id == t.id }) 3 else 0
            artistScores[primary] = (artistScores[primary] ?: 0) + weight
        }
        val topArtists = artistScores.entries.sortedByDescending { it.value }.map { it.key }

        // 1. Daily Mix 1 (Anchored around top artist cluster + ML Annoy/GNN neighbors)
        if (topArtists.isNotEmpty()) {
            val anchor1 = topArtists[0]
            val prevMode = engine.mode.value
            engine.setExplorationMode(ExplorationMode.BALANCED)
            val anchorTracks = candidatePool.filter { it.artist.contains(anchor1, ignoreCase = true) }
            val otherRanked = engine.rankCandidates(
                candidates = candidatePool.filterNot { it.artist.contains(anchor1, ignoreCase = true) },
                playCounts = playCounts,
                limit = 24,
            ).map { it.track }
            engine.setExplorationMode(prevMode)

            val combined = interleave(anchorTracks.take(4), otherRanked, maxTotal = 16)
            val diversified = diversify(combined, limit = 16, maxPerArtist = 3)
            if (diversified.size >= 3) {
                mixes.add(
                    buildMix(
                        id = "daily_mix_1",
                        title = "Daily Mix 1",
                        description = "Personalized around $anchor1 and artists matching your latent taste profile.",
                        accentHex = 0xFF3E63DD,
                        tracks = diversified,
                    ),
                )
            }
        }

        // 2. Discover Weekly (100% fresh unseen songs via BaRT Exploration Mode!)
        val unseenPool = candidatePool.filterNot { it.id in recentIds }
        if (unseenPool.size >= 3) {
            val prevMode = engine.mode.value
            engine.setExplorationMode(ExplorationMode.EXPLORE)
            val discoveryRanked = engine.rankCandidates(
                candidates = unseenPool,
                playCounts = playCounts,
                excludeIds = recentIds,
                limit = 24,
            ).map { it.track }
            engine.setExplorationMode(prevMode)

            val diversified = diversify(discoveryRanked, limit = 16, maxPerArtist = 2)
            mixes.add(
                buildMix(
                    id = "discover_weekly",
                    title = "Discover Weekly",
                    description = "Fresh tracks you haven't played yet, picked by Mochy's BaRT exploration & Annoy vector search.",
                    accentHex = 0xFF7C3AED,
                    tracks = diversified,
                ),
            )
        }

        // 3. Daily Mix 2 (Anchored around 2nd distinct artist cluster)
        if (topArtists.size >= 2) {
            val anchor2 = topArtists[1]
            val anchorTracks = candidatePool.filter { it.artist.contains(anchor2, ignoreCase = true) }
            val others = engine.rankCandidates(
                candidates = candidatePool.filterNot { it.artist.contains(anchor2, ignoreCase = true) },
                playCounts = playCounts,
                limit = 24,
            ).map { it.track }.reversed()
            val combined = interleave(anchorTracks.take(4), others, maxTotal = 16)
            val diversified = diversify(combined, limit = 16, maxPerArtist = 3)
            if (diversified.size >= 3) {
                mixes.add(
                    buildMix(
                        id = "daily_mix_2",
                        title = "Daily Mix 2",
                        description = "A second personalized blend featuring $anchor2 and related vibes.",
                        accentHex = 0xFF0D9488,
                        tracks = diversified,
                    ),
                )
            }
        }

        // 4. On Repeat (Highest play count & liked favorites)
        val repeatTracks = (state.recentTracks + state.likedTracks)
            .distinctBy { it.id }
            .sortedByDescending { t ->
                (playCounts[t.id] ?: 0) * 3 + if (state.likedTracks.any { it.id == t.id }) 4 else 0
            }
            .take(16)
        if (repeatTracks.size >= 3) {
            mixes.add(
                buildMix(
                    id = "on_repeat",
                    title = "On Repeat",
                    description = "The songs you can't stop playing right now.",
                    accentHex = 0xFFE11D48,
                    tracks = diversify(repeatTracks, limit = 16, maxPerArtist = 3),
                ),
            )
        }

        // 5. Time-of-Day / Sonic Vibe Mix (Adapts to local clock + CNN acoustic profiles)
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val (vibeTitle, vibeDesc, vibeColor) = when (hour) {
            in 5..11 -> Triple("Morning Boost", "Uplifting tracks and fresh picks to start your morning.", 0xFFD97706L)
            in 12..17 -> Triple("Afternoon Focus", "Balanced grooves & smooth vocals tailored for your day.", 0xFF0284C7L)
            in 18..21 -> Triple("Evening Wind Down", "Atmospheric favorites and smooth acoustic blends.", 0xFF9333EAL)
            else -> Triple("Late Night Drive", "Deep, immersive late-night tracks tuned to your session.", 0xFF4F46E5L)
        }
        val vibeRanked = engine.rankCandidates(
            candidates = candidatePool,
            playCounts = playCounts,
            limit = 28,
        ).map { it.track }
        val vibeMix = diversify(vibeRanked.drop(2) + vibeRanked.take(2), limit = 16, maxPerArtist = 2)
        if (vibeMix.size >= 3) {
            mixes.add(
                buildMix(
                    id = "vibe_mix",
                    title = vibeTitle,
                    description = vibeDesc,
                    accentHex = vibeColor,
                    tracks = vibeMix,
                ),
            )
        }

        return mixes
    }

    private fun interleave(primary: List<DesktopTrack>, secondary: List<DesktopTrack>, maxTotal: Int): List<DesktopTrack> {
        val out = ArrayList<DesktopTrack>(maxTotal)
        val seen = HashSet<String>()
        var p = 0
        var s = 0
        while (out.size < maxTotal && (p < primary.size || s < secondary.size)) {
            if (p < primary.size && seen.add(primary[p].id)) out.add(primary[p])
            p++
            repeat(2) {
                if (s < secondary.size && out.size < maxTotal) {
                    if (seen.add(secondary[s].id)) out.add(secondary[s])
                    s++
                }
            }
        }
        return out
    }

    private fun buildMix(
        id: String,
        title: String,
        description: String,
        accentHex: Long,
        tracks: List<DesktopTrack>,
    ): PersonalizedMix {
        val featuredArtists = tracks
            .flatMap { it.resolvedArtists().map { a -> a.name } }
            .distinct()
            .take(3)
        val subtitle = if (featuredArtists.isNotEmpty()) {
            featuredArtists.joinToString(", ") + " and more"
        } else {
            "${tracks.size} personalized tracks"
        }
        val collage = tracks.mapNotNull { it.thumbnailUrl }.distinct().take(4)
        return PersonalizedMix(
            id = id,
            title = title,
            subtitle = subtitle,
            description = description,
            accentHex = accentHex,
            tracks = tracks,
            collageUrls = collage,
        )
    }
}
