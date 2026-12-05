package com.mochyy.mochymusic.desktop

import com.mochyy.mochymusic.desktop.data.DesktopArtistRef
import com.mochyy.mochymusic.desktop.data.DesktopPersistedState
import com.mochyy.mochymusic.desktop.data.DesktopTrack
import com.mochyy.mochymusic.desktop.ml.AudioSpectralCnn
import com.mochyy.mochymusic.desktop.ml.BartContextualBandit
import com.mochyy.mochymusic.desktop.ml.ExplorationMode
import com.mochyy.mochymusic.desktop.ml.MatrixFactorizationModel
import com.mochyy.mochymusic.desktop.ml.MochyRecommendationEngine
import com.mochyy.mochymusic.desktop.ml.MusicKnowledgeGnn
import com.mochyy.mochymusic.desktop.ml.PersonalizedMixGenerator
import com.mochyy.mochymusic.desktop.ml.SessionTransformer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecommendationEngineTest {

    @Test
    fun stage1_matrixFactorizationAndAnnoyRetrievesPreferredTrackFirst() {
        val mf = MatrixFactorizationModel()
        repeat(6) { mf.observeInteraction("liked_1", "Artist A", implicitRating = 1.0f) }
        mf.registerCandidate("other_1", "Artist B")
        mf.registerCandidate("other_2", "Artist C")

        val neighbors = mf.nearestNeighbors(topK = 3)
        assertTrue("Annoy forest should return neighbors", neighbors.isNotEmpty())
        assertEquals("liked_1", neighbors.first().first)
    }

    @Test
    fun stage2_audioSpectralCnnExtractsNormalizedEmbeddingAndSonicTag() {
        val cnn = AudioSpectralCnn()
        // Heavy bass spectrogram frames
        val bassFrames = List(16) {
            FloatArray(16) { bin -> if (bin <= 3) 0.9f else 0.12f }
        }
        val profile = cnn.runConvForward(bassFrames)
        assertEquals(AudioSpectralCnn.EMBED_DIM, profile.embedding.size)
        assertEquals("Deep Bass", profile.sonicTag)
        assertTrue(profile.bassRatio > 0.44f)
    }

    @Test
    fun stage3_gnnAndSessionTransformerEncodeCoListeningSequence() {
        val gnn = MusicKnowledgeGnn()
        val t1 = DesktopTrack("t1", "Song 1", "Tenxi", null, artists = listOf(DesktopArtistRef("Tenxi", "UC1")))
        val t2 = DesktopTrack("t2", "Song 2", "Tenxi", null, artists = listOf(DesktopArtistRef("Tenxi", "UC1")))
        val t3 = DesktopTrack("t3", "Song 3", "Other", null, artists = listOf(DesktopArtistRef("Other", "UC2")))
        gnn.ingestTrack(t1)
        gnn.ingestTrack(t2)
        gnn.ingestTrack(t3)
        gnn.ingestSequentialTransition("t1", "t2")

        val transformer = SessionTransformer()
        val ctx = transformer.encodeSession(listOf(gnn.trackEmbedding("t1"), gnn.trackEmbedding("t2")))
        assertEquals(32, ctx.size)
        assertTrue(ctx.any { it != 0f })
    }

    @Test
    fun stage4_bartContextualBanditBalancesExploitAndExplore() {
        val bandit = BartContextualBandit()
        val strongFeat = floatArrayOf(0.95f, 0.85f, 0.90f, 0.20f)
        val novelFeat = floatArrayOf(0.55f, 0.60f, 0.55f, 1.00f)

        repeat(4) { bandit.updateReward("fav", strongFeat, reward = 1.0f) }

        val focusFav = bandit.scoreCandidate("fav", strongFeat, ExplorationMode.EXPLOIT)
        val discoveryNovel = bandit.scoreCandidate("fresh_new", novelFeat, ExplorationMode.EXPLORE)
        assertTrue("Discovery mode should boost explore bonus for unseen track", discoveryNovel.exploreBonus > focusFav.exploreBonus)
    }

    @Test
    fun fullPipelineRanksCandidatesCleanly() {
        val engine = MochyRecommendationEngine()
        val tracks = (1..8).map { i ->
            DesktopTrack("id_$i", "Track $i", "Artist $i", null, 200)
        }
        engine.onTrackPlayed(tracks[0])
        engine.onPositiveFeedback(tracks[0], 1.0f)
        val ranked = engine.rankCandidates(tracks, playCounts = mapOf("id_1" to 5), limit = 6)
        assertEquals(6, ranked.size)
        assertTrue(ranked.all { it.matchPercent in 62..99 && it.badge.isNotBlank() })
    }

    @Test
    fun snapshotExportAndRestorePreservesLearnedState() {
        val engine1 = MochyRecommendationEngine()
        val t1 = DesktopTrack("snap_1", "Snap Track", "Artist X", null, 210)
        engine1.onTrackPlayed(t1)
        engine1.onPositiveFeedback(t1, 1.0f)
        val bassFrame = List(16) { bin -> if (bin <= 3) 0.92f else 0.10f }
        repeat(18) { engine1.onAudioSpectrumFrame(t1.id, bassFrame) }

        val snapshot = engine1.exportSnapshot()
        assertEquals(32, snapshot.mfUserVector.size)
        assertTrue(snapshot.banditTotalPulls >= 2)
        assertEquals("Deep Bass", snapshot.cnnProfiles[t1.id]?.sonicTag)

        val engine2 = MochyRecommendationEngine()
        engine2.restoreSnapshot(snapshot)
        assertEquals("Deep Bass", engine2.getSonicTag(t1.id))
    }

    @Test
    fun personalizedMixesDiversifyArtistsAndBuildDiscoverWeekly() {
        val engine = MochyRecommendationEngine()
        val recent = listOf(
            DesktopTrack("r1", "Song A1", "Artist A", "https://img/1", 200),
            DesktopTrack("r2", "Song A2", "Artist A", "https://img/2", 200),
            DesktopTrack("r3", "Song A3", "Artist A", "https://img/3", 200),
            DesktopTrack("r4", "Song B1", "Artist B", "https://img/4", 200),
        )
        val unseen = (1..8).map { i ->
            DesktopTrack("u$i", "Fresh $i", "Fresh Artist ${(i % 4) + 1}", "https://img/u$i", 210)
        }
        val state = DesktopPersistedState(
            recentTracks = recent,
            likedTracks = listOf(recent[0], recent[3]),
            playCounts = mapOf("r1" to 5, "r4" to 3),
        )
        engine.bootstrap(state)

        // MMR diversity caps max 2 per artist
        val diversified = PersonalizedMixGenerator.diversify(recent + unseen, limit = 8, maxPerArtist = 2)
        val countA = diversified.count { it.artist == "Artist A" }
        assertTrue("MMR should cap Artist A to <= 2, got $countA", countA <= 2)

        val mixes = PersonalizedMixGenerator.generateMixes(engine, state, recent + unseen)
        assertTrue("Should generate >= 4 personalized mixes", mixes.size >= 4)
        val discover = mixes.firstOrNull { it.id == "discover_weekly" }
        assertTrue("Discover Weekly should exist", discover != null)
        assertTrue("Discover Weekly must only contain unseen tracks", discover!!.tracks.none { it.id in recent.map { r -> r.id } })
    }
}
