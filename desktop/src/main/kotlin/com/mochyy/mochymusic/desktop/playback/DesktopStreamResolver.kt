package com.mochyy.mochymusic.desktop.playback

import com.metrolist.innertubex.InnerTube as InnerTubeX
import com.metrolist.innertubex.InnerTubeLogger
import com.metrolist.innertubex.cipher.PlayerConfigRepository
import com.metrolist.innertubex.cipher.RemotePlayerConfigStore
import com.metrolist.innertubex.cipher.YouTubeCipherService
import com.metrolist.innertubex.extraction.AudioQuality as XAudioQuality
import com.metrolist.innertubex.extraction.ContentHints
import com.metrolist.innertubex.extraction.InnerTubeExtractor
import com.metrolist.innertubex.extraction.TokenProvider
import com.metrolist.innertubex.extraction.TokenProviderCapabilities
import com.metrolist.innertubex.extraction.YtConfigParserImpl
import com.metrolist.innertubex.extraction.generateClientPlaybackNonce
import com.metrolist.innertubex.models.YouTubeLocale as XLocale
import com.mochyy.mochymusic.desktop.data.DesktopAudioQuality
import com.music.innertube.NewPipeExtractor
import com.music.innertube.YouTube
import com.music.innertube.models.YouTubeClient
import com.music.innertube.models.response.PlayerResponse
import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Full port of Mochy Android's stream resolution backend (InnerTubeX + YTPlayerUtils client walk +
 * NewPipe deobfuscation + HTTP byte-range validation), tuned for macOS AVFoundation (MP4/AAC first).
 */
object DesktopStreamResolver {
    val okHttp: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    // Matches Android's YTPlayerUtils: VISIONOS first (direct non-ciphered full-file streams, no PoToken),
    // followed by IPADOS, ANDROID_VR, TVHTML5 embedded, IOS, ANDROID_CREATOR, MOBILE.
    private val fallbackClients = listOf(
        YouTubeClient.VISIONOS,
        YouTubeClient.IPADOS,
        YouTubeClient.ANDROID_VR_1_43_32,
        YouTubeClient.ANDROID_VR_1_61_48,
        YouTubeClient.ANDROID_VR_1_65_10,
        YouTubeClient.ANDROID_VR_NO_AUTH,
        YouTubeClient.TVHTML5_SIMPLY_EMBEDDED_PLAYER,
        YouTubeClient.IOS,
        YouTubeClient.ANDROID_CREATOR,
        YouTubeClient.MOBILE,
    )

    private val noOpTokens = object : TokenProvider {
        override val capabilities = TokenProviderCapabilities(providers = emptySet(), usesWebView = false)
        override suspend fun getPoToken(videoId: String, visitorData: String, cookie: String?) = null
    }

    private val xHttp: HttpClient by lazy {
        HttpClient(OkHttp) {
            expectSuccess = false
            install(ContentNegotiation) {
                json(Json { ignoreUnknownKeys = true; explicitNulls = false; encodeDefaults = true })
            }
            engine { preconfigured = okHttp }
        }
    }

    private val xInnerTube: InnerTubeX by lazy {
        InnerTubeX(xHttp, logger = InnerTubeLogger {}).apply {
            locale = XLocale(gl = YouTube.locale.gl, hl = YouTube.locale.hl)
        }
    }

    private val xExtractor: InnerTubeExtractor by lazy {
        val logger = InnerTubeLogger {}
        val configStore = RemotePlayerConfigStore(xHttp, PlayerConfigRepository.disabled(), logger)
        val cipher = YouTubeCipherService(xHttp, configStore, logger)
        InnerTubeExtractor(
            configParser = YtConfigParserImpl(xHttp, xInnerTube, configStore, logger, cipher),
            cipherService = cipher,
            innerTube = xInnerTube,
            tokenProvider = noOpTokens,
            logger = logger,
        )
    }

    data class ResolvedStream(
        val url: String,
        val headers: Map<String, String>,
        val mimeType: String,
        val durationMs: Long,
        val sourceClient: String,
    )

    suspend fun resolve(videoId: String, quality: DesktopAudioQuality): Result<ResolvedStream> = withContext(Dispatchers.IO) {
        // Ensure we have a valid visitorData (required by VISIONOS & InnerTubeX)
        if (YouTube.visitorData.isNullOrBlank()) {
            YouTube.visitorData().getOrNull()?.let { YouTube.visitorData = it }
        }

        // 1. Primary backend: InnerTubeX (same as Mochy Android), requesting MP4/AAC for native macOS AVPlayer
        tryInnerTubeX(videoId)?.let { return@withContext Result.success(it) }

        // 2. Fallback backend: Mochy Android's client walk (VISIONOS first, with visitorData refresh & NewPipe)
        var lastError: Throwable? = null
        val signatureTimestamp = runCatching { NewPipeExtractor.getSignatureTimestamp(videoId).getOrNull() }.getOrNull()

        for (client in fallbackClients) {
            var response = YouTube.player(
                videoId = videoId,
                client = client,
                signatureTimestamp = if (client.useSignatureTimestamp) signatureTimestamp else null,
            ).getOrElse {
                lastError = it
                continue
            }

            // VISIONOS bot-check recovery: mint a fresh visitor ID and retry once (same as YTPlayerUtils.kt)
            if (client == YouTubeClient.VISIONOS && response.playabilityStatus.status != "OK") {
                YouTube.refreshVisitorData(YouTubeClient.VISIONOS).getOrNull()?.let { fresh ->
                    YouTube.visitorData = fresh
                    response = YouTube.player(videoId = videoId, client = client).getOrNull() ?: response
                }
            }

            if (response.playabilityStatus.status != "OK") {
                lastError = IllegalStateException(response.playabilityStatus.reason ?: response.playabilityStatus.status)
                continue
            }

            val candidates = rankedMp4Formats(response, quality)
            val headers = client.streamHeaders()
            for (format in candidates) {
                val url = resolveFormatUrl(format, videoId) ?: continue
                if (validateStatus(url, headers, format.contentLength)) {
                    val durationMs = format.approxDurationMs?.toLongOrNull()
                        ?: response.videoDetails?.lengthSeconds?.toLongOrNull()?.times(1000L)
                        ?: 0L
                    return@withContext Result.success(
                        ResolvedStream(
                            url = url,
                            headers = headers,
                            mimeType = format.mimeType,
                            durationMs = durationMs,
                            sourceClient = client.clientName,
                        ),
                    )
                }
            }
        }

        // 3. Final fallback: NewPipe StreamInfo extraction directly
        val newPipeStreams = runCatching { YouTube.getNewPipeStreamUrls(videoId) }.getOrDefault(emptyList())
        val mp4NewPipe = newPipeStreams.firstOrNull { it.first in setOf(140, 141, 139) } ?: newPipeStreams.firstOrNull()
        if (mp4NewPipe != null) {
            val headers = YouTubeClient.WEB.streamHeaders()
            if (validateStatus(mp4NewPipe.second, headers, null)) {
                return@withContext Result.success(
                    ResolvedStream(
                        url = mp4NewPipe.second,
                        headers = headers,
                        mimeType = "audio/mp4",
                        durationMs = 0L,
                        sourceClient = "NewPipe",
                    ),
                )
            }
        }

        Result.failure(lastError ?: IllegalStateException("No playable audio stream found"))
    }

    private suspend fun tryInnerTubeX(videoId: String): ResolvedStream? = runCatching {
        xInnerTube.locale = XLocale(gl = YouTube.locale.gl, hl = YouTube.locale.hl)
        val hints = ContentHints()
            .withStreamCapabilities(allowHls = false, allowSabr = false, allowBoundedRange = false)

        val stream = withTimeoutOrNull(12_000L) {
            xExtractor.extract(
                videoId = videoId,
                hints = hints,
                excludedClients = emptySet(),
                audioQuality = XAudioQuality.MP4,
                clientPlaybackNonce = generateClientPlaybackNonce(),
            )
        } ?: return null

        if (stream.sabrBootstrap != null || stream.audioUrl.isBlank()) return null
        val mime = stream.mimeType ?: "audio/mp4"
        if (!mime.contains("mp4", ignoreCase = true)) return null

        val headers = mapOf(
            "User-Agent" to YouTubeClient.USER_AGENT_WEB,
            "Accept" to "*/*",
            "Accept-Language" to "en-US,en;q=0.9",
            "Referer" to "https://music.youtube.com/",
            "Origin" to "https://music.youtube.com",
        )
        if (!validateStatus(stream.audioUrl, headers, null)) return null

        ResolvedStream(
            url = stream.audioUrl,
            headers = headers,
            mimeType = mime,
            durationMs = (stream.mediaMetadata?.durationSeconds ?: 0L) * 1000L,
            sourceClient = "InnerTubeX/${stream.clientName}",
        )
    }.getOrNull()

    private fun rankedMp4Formats(
        response: PlayerResponse,
        quality: DesktopAudioQuality,
    ): List<PlayerResponse.StreamingData.Format> {
        val allAudio = response.streamingData?.adaptiveFormats
            .orEmpty()
            .filter { it.isAudio }
        if (allAudio.isEmpty()) return emptyList()

        val originals = allAudio.filter { it.isOriginal }.ifEmpty { allAudio }
        val mp4 = originals.filter { it.mimeType.contains("audio/mp4", ignoreCase = true) }
            .ifEmpty { originals }
        val withinCap = mp4.filter { it.bitrate <= quality.maxBitrate }.sortedByDescending { it.bitrate }
        val aboveCap = mp4.filter { it.bitrate > quality.maxBitrate }.sortedBy { it.bitrate }
        return withinCap + aboveCap
    }

    private fun resolveFormatUrl(format: PlayerResponse.StreamingData.Format, videoId: String): String? {
        if (!format.url.isNullOrBlank()) return format.url
        return runCatching { NewPipeExtractor.getStreamUrl(format, videoId) }.getOrNull()
    }

    private fun YouTubeClient.streamHeaders(): Map<String, String> = buildMap {
        put("User-Agent", userAgent)
        put("Accept", "*/*")
        put("Accept-Language", "en-US,en;q=0.9")
        when (clientName) {
            "WEB_REMIX" -> {
                put("Referer", "https://music.youtube.com/")
                put("Origin", "https://music.youtube.com")
            }
            "WEB_CREATOR" -> {
                put("Referer", "https://studio.youtube.com/")
                put("Origin", "https://studio.youtube.com")
            }
            else -> {
                put("Referer", "https://www.youtube.com/")
                put("Origin", "https://www.youtube.com")
            }
        }
    }

    // Matches YTPlayerUtils.validateStatus: probes a byte range to verify 200/206 before handing to AVPlayer
    private fun validateStatus(url: String, headers: Map<String, String>, contentLength: Long?): Boolean {
        val offset = contentLength?.takeIf { it > 1L }?.minus(1L) ?: 0L
        return runCatching {
            val req = Request.Builder()
                .get()
                .url(url)
                .header("Range", "bytes=$offset-$offset")
                .apply { headers.forEach { (k, v) -> header(k, v) } }
                .build()
            okHttp.newCall(req).execute().use { resp ->
                resp.isSuccessful || resp.code == 206 || (resp.code == 416 && contentLength == null)
            }
        }.getOrDefault(false)
    }
}
