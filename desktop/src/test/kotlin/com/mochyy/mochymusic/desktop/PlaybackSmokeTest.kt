package com.mochyy.mochymusic.desktop

import com.mochyy.mochymusic.desktop.data.DesktopAudioQuality
import com.mochyy.mochymusic.desktop.playback.DesktopStreamResolver
import com.mochyy.mochymusic.desktop.playback.LocalAudioProxy
import com.mochyy.mochymusic.desktop.playback.MacOsAudioPlayer
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Ignore
import org.junit.Test
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

class PlaybackSmokeTest {
    @Ignore("Live network & macOS AVPlayer integration test — run manually on macOS")
    @Test
    fun resolvesAndPlaysLiveAudioStreamThroughMacOsAvPlayer() = runBlocking {
        val result = DesktopStreamResolver.resolve("dQw4w9WgXcQ", DesktopAudioQuality.MEDIUM)
        assertTrue("Stream resolve failed: ${result.exceptionOrNull()}", result.isSuccess)
        val stream = result.getOrThrow()
        println("Resolved via ${stream.sourceClient} (${stream.mimeType}), durationMs=${stream.durationMs}")

        val proxy = LocalAudioProxy(DesktopStreamResolver.okHttp)
        val played = AtomicBoolean(false)
        val maxPosMs = AtomicLong(0L)
        val errorRef = AtomicReference<String?>(null)

        val player = MacOsAudioPlayer(
            onState = { playing, _, posMs, _ ->
                if (playing) played.set(true)
                if (posMs > maxPosMs.get()) maxPosMs.set(posMs)
            },
            onEnded = {},
            onRemoteToggle = {},
            onRemoteNext = {},
            onRemotePrev = {},
            onError = { err -> errorRef.set(err) },
        )

        try {
            val proxyUrl = proxy.register(stream.url, stream.headers, stream.mimeType)
            player.setVolume(0.0f)
            player.load(proxyUrl, "", "Smoke Test", "Mochy", (stream.durationMs / 1000L).toInt())

            val deadline = System.currentTimeMillis() + 10_000L
            while (System.currentTimeMillis() < deadline && maxPosMs.get() < 500L && errorRef.get() == null) {
                Thread.sleep(250)
            }
            println("AVPlayer result: played=${played.get()}, maxPosMs=${maxPosMs.get()}, error=${errorRef.get()}")
            assertTrue("AVPlayer error: ${errorRef.get()}", errorRef.get() == null)
            assertTrue("Expected AVPlayer to advance playback (>0ms), got ${maxPosMs.get()}ms", maxPosMs.get() > 0L)
        } finally {
            player.shutdown()
            proxy.stop()
        }
    }
}
