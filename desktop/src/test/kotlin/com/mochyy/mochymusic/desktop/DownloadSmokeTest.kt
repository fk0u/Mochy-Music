package com.mochyy.mochymusic.desktop

import com.mochyy.mochymusic.desktop.data.DesktopAudioQuality
import com.mochyy.mochymusic.desktop.data.DesktopStore
import com.mochyy.mochymusic.desktop.playback.DesktopDownloadManager
import com.mochyy.mochymusic.desktop.playback.DesktopStreamResolver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DownloadSmokeTest {

    @Test
    fun chunkedDownloaderFetchesCompleteLiveAudioFile() = runBlocking {
        val stream = DesktopStreamResolver.resolve("dQw4w9WgXcQ", DesktopAudioQuality.HIGH).getOrThrow()
        val store = DesktopStore()
        val mgr = DesktopDownloadManager(store, CoroutineScope(SupervisorJob() + Dispatchers.IO))
        val tmp = File.createTempFile("mochy-dl-test-", ".m4a")
        try {
            var maxProg = 0f
            mgr.downloadChunked(
                url = stream.url,
                headers = stream.headers,
                dest = tmp,
                onProgress = { if (it > maxProg) maxProg = it },
            )
            println("Downloaded ${tmp.length()} bytes, maxProgress=$maxProg via ${stream.sourceClient}")
            assertTrue("Downloaded file should be > 500 KB, got ${tmp.length()}", tmp.length() > 500_000L)
            assertTrue("Progress should advance past 0.5, got $maxProg", maxProg > 0.5f)
        } finally {
            tmp.delete()
        }
    }
}
