package com.mochyy.mochymusic.desktop.playback

import com.mochyy.mochymusic.desktop.data.DesktopStore
import com.mochyy.mochymusic.desktop.data.DesktopTrack
import com.mochyy.mochymusic.desktop.data.DownloadFormat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.Request
import java.io.File

/**
 * Multi-format offline downloader supporting:
 * - M4A / AAC (native stream, zero transcoding)
 * - ALAC (Apple Lossless via built-in macOS /usr/bin/afconvert or FFmpeg)
 * - FLAC (Lossless Hi-Res via FFmpeg)
 * - MP3 320 kbps (Hi-Res MP3 via FFmpeg)
 *
 * Uses a bounded concurrency queue (max 2 parallel downloads), real byte-progress tracking,
 * and safe subprocess output discarding to prevent FFmpeg/afconvert pipe deadlocks.
 */
class DesktopDownloadManager(
    private val store: DesktopStore,
    private val scope: CoroutineScope,
) {
    private val downloadSemaphore = Semaphore(permits = 2)

    private val _downloadingIds = MutableStateFlow<Set<String>>(emptySet())
    val downloadingIds: StateFlow<Set<String>> = _downloadingIds.asStateFlow()

    private val _progress = MutableStateFlow<Map<String, Float>>(emptyMap())
    val progress: StateFlow<Map<String, Float>> = _progress.asStateFlow()

    fun download(
        track: DesktopTrack,
        format: DownloadFormat = store.state.value.settings.defaultDownloadFormat,
        onComplete: (Boolean, String) -> Unit,
    ) {
        if (track.id in _downloadingIds.value) return
        _downloadingIds.value = _downloadingIds.value + track.id
        _progress.value = _progress.value + (track.id to 0.02f)

        scope.launch(Dispatchers.IO) {
            val resultMessage = downloadSemaphore.withPermit {
                runCatching {
                    val quality = store.state.value.settings.audioQuality
                    val stream = DesktopStreamResolver.resolve(track.id, quality).getOrThrow()
                    val req = Request.Builder()
                        .get()
                        .url(stream.url)
                        .apply { stream.headers.forEach { (k, v) -> header(k, v) } }
                        .build()

                    val rawTmp = File(store.downloadsDir, "${track.id}.raw.m4a")
                    DesktopStreamResolver.okHttp.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) error("HTTP ${resp.code}")
                        val totalBytes = resp.header("Content-Length")?.toLongOrNull() ?: -1L
                        var readBytes = 0L
                        var lastPct = -1
                        resp.body.byteStream().use { input ->
                            rawTmp.outputStream().use { output ->
                                val buf = ByteArray(16 * 1024)
                                while (true) {
                                    val n = input.read(buf)
                                    if (n <= 0) break
                                    output.write(buf, 0, n)
                                    readBytes += n
                                    if (totalBytes > 0L) {
                                        val pct = ((readBytes * 85L) / totalBytes).toInt().coerceIn(5, 85)
                                        if (pct != lastPct && pct % 4 == 0) {
                                            lastPct = pct
                                            _progress.value = _progress.value + (track.id to (pct / 100f))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (rawTmp.length() <= 0L) error("Empty audio download")
                    _progress.value = _progress.value + (track.id to 0.90f)

                    // Remove any previous format file for this track
                    DownloadFormat.entries.forEach { old -> runCatching { store.downloadedFile(track.id, old).delete() } }

                    val target = store.downloadedFile(track.id, format)
                    val finalFormat: DownloadFormat
                    val note: String

                    when (format) {
                        DownloadFormat.M4A_AAC -> {
                            rawTmp.renameTo(target)
                            finalFormat = DownloadFormat.M4A_AAC
                            note = "Downloaded \"${track.title}\" (M4A/AAC)"
                        }
                        DownloadFormat.ALAC -> {
                            val converted = convertWithAfconvertAlac(rawTmp, target) || convertWithFfmpeg(rawTmp, target, listOf("-c:a", "alac"))
                            if (converted && target.exists() && target.length() > 0L) {
                                rawTmp.delete()
                                finalFormat = DownloadFormat.ALAC
                                note = "Downloaded \"${track.title}\" (ALAC Lossless)"
                            } else {
                                val fallback = store.downloadedFile(track.id, DownloadFormat.M4A_AAC)
                                rawTmp.renameTo(fallback)
                                finalFormat = DownloadFormat.M4A_AAC
                                note = "Saved as M4A/AAC (ALAC encoder unavailable)"
                            }
                        }
                        DownloadFormat.FLAC -> {
                            val converted = convertWithFfmpeg(rawTmp, target, listOf("-c:a", "flac", "-compression_level", "5"))
                            if (converted && target.exists() && target.length() > 0L) {
                                rawTmp.delete()
                                finalFormat = DownloadFormat.FLAC
                                note = "Downloaded \"${track.title}\" (FLAC)"
                            } else {
                                val fallback = store.downloadedFile(track.id, DownloadFormat.M4A_AAC)
                                rawTmp.renameTo(fallback)
                                finalFormat = DownloadFormat.M4A_AAC
                                note = "Saved as M4A/AAC (install FFmpeg for FLAC)"
                            }
                        }
                        DownloadFormat.MP3_HIRES -> {
                            val converted = convertWithFfmpeg(rawTmp, target, listOf("-c:a", "libmp3lame", "-b:a", "320k"))
                            if (converted && target.exists() && target.length() > 0L) {
                                rawTmp.delete()
                                finalFormat = DownloadFormat.MP3_HIRES
                                note = "Downloaded \"${track.title}\" (MP3 320k)"
                            } else {
                                val fallback = store.downloadedFile(track.id, DownloadFormat.M4A_AAC)
                                rawTmp.renameTo(fallback)
                                finalFormat = DownloadFormat.M4A_AAC
                                note = "Saved as M4A/AAC (install FFmpeg for MP3)"
                            }
                        }
                    }

                    store.markDownloaded(track, finalFormat)
                    true to note
                }.getOrElse { err ->
                    false to "Download failed: ${err.message ?: "unknown error"}"
                }
            }

            _downloadingIds.value = _downloadingIds.value - track.id
            _progress.value = _progress.value - track.id
            onComplete(resultMessage.first, resultMessage.second)
        }
    }

    private fun convertWithAfconvertAlac(input: File, output: File): Boolean {
        if (!isMacOs()) return false
        val bin = File("/usr/bin/afconvert")
        if (!bin.exists()) return false
        return runCatching {
            val proc = ProcessBuilder(bin.absolutePath, "-f", "m4af", "-d", "alac", input.absolutePath, output.absolutePath)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start()
            proc.waitFor() == 0
        }.getOrDefault(false)
    }

    private fun convertWithFfmpeg(input: File, output: File, codecArgs: List<String>): Boolean {
        val ffmpeg = findFfmpeg() ?: return false
        return runCatching {
            val cmd = buildList {
                add(ffmpeg)
                add("-y")
                add("-loglevel")
                add("error")
                add("-i")
                add(input.absolutePath)
                addAll(codecArgs)
                add(output.absolutePath)
            }
            val proc = ProcessBuilder(cmd)
                .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start()
            proc.waitFor() == 0
        }.getOrDefault(false)
    }

    private fun findFfmpeg(): String? {
        val home = System.getProperty("user.home").orEmpty()
        val candidates = listOf(
            "/opt/homebrew/bin/ffmpeg",
            "/usr/local/bin/ffmpeg",
            "$home/homebrew/bin/ffmpeg",
            "/usr/bin/ffmpeg",
        )
        candidates.firstOrNull { File(it).canExecute() }?.let { return it }
        return runCatching {
            val cmd = if (isWindows()) listOf("where", "ffmpeg") else listOf("which", "ffmpeg")
            val proc = ProcessBuilder(cmd).start()
            val path = proc.inputStream.bufferedReader().readLine()?.trim()
            if (proc.waitFor() == 0 && !path.isNullOrBlank()) path else null
        }.getOrNull()
    }
}
