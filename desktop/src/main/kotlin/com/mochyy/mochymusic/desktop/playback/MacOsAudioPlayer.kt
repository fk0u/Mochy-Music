package com.mochyy.mochymusic.desktop.playback

import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import kotlin.concurrent.thread

class MacOsAudioPlayer(
    private val onState: (playing: Boolean, buffering: Boolean, positionMs: Long, durationMs: Long) -> Unit,
    private val onSpectrum: (List<Float>) -> Unit = {},
    private val onEnded: () -> Unit,
    private val onRemoteToggle: () -> Unit,
    private val onRemoteNext: () -> Unit,
    private val onRemotePrev: () -> Unit,
    private val onError: (String) -> Unit,
) : DesktopAudioBackend {
    private var process: Process? = null
    private var writer: BufferedWriter? = null

    @Synchronized
    private fun ensureStarted(): Boolean {
        if (process?.isAlive == true && writer != null) return true
        val helperBin = extractHelperBinary() ?: run {
            onError("Native macOS audio helper not found in bundle.")
            return false
        }
        return runCatching {
            val proc = ProcessBuilder(helperBin.absolutePath)
                .redirectErrorStream(false)
                .start()
            process = proc
            writer = BufferedWriter(OutputStreamWriter(proc.outputStream, Charsets.UTF_8))

            thread(isDaemon = true, name = "mochy-audio-reader") {
                BufferedReader(InputStreamReader(proc.inputStream, Charsets.UTF_8)).use { reader ->
                    while (true) {
                        val line = reader.readLine() ?: break
                        handleLine(line)
                    }
                }
            }
            true
        }.onFailure {
            onError("Failed to start macOS audio helper: ${it.message}")
        }.getOrDefault(false)
    }

    private fun handleLine(line: String) {
        when {
            line.startsWith("STATE:") -> {
                val parts = line.split(":")
                if (parts.size >= 5) {
                    val playing = parts[1] == "1"
                    val buffering = parts[2] == "1"
                    val posMs = parts[3].toLongOrNull() ?: 0L
                    val durMs = parts[4].toLongOrNull() ?: 0L
                    onState(playing, buffering, posMs, durMs)
                }
            }
            line.startsWith("SPECTRUM:") -> {
                val bands = line.removePrefix("SPECTRUM:")
                    .split(",")
                    .mapNotNull { it.toFloatOrNull()?.coerceIn(0f, 1f) }
                if (bands.isNotEmpty()) onSpectrum(bands)
            }
            line == "EVENT:ENDED" -> onEnded()
            line == "EVENT:TOGGLE" -> onRemoteToggle()
            line == "EVENT:NEXT" -> onRemoteNext()
            line == "EVENT:PREV" -> onRemotePrev()
            line.startsWith("ERROR:") -> onError(line.removePrefix("ERROR:"))
        }
    }

    @Synchronized
    private fun send(command: String) {
        if (!ensureStarted()) return
        runCatching {
            writer?.write(command)
            writer?.newLine()
            writer?.flush()
        }.onFailure {
            onError("Audio helper IPC error: ${it.message}")
        }
    }

    override fun load(url: String, userAgent: String, title: String, artist: String, durationSec: Int, artworkUrl: String) {
        val safeTitle = title.replace("\t", " ").replace("\n", " ")
        val safeArtist = artist.replace("\t", " ").replace("\n", " ")
        val safeUa = userAgent.replace("\t", " ").replace("\n", " ")
        val safeArt = artworkUrl.replace("\t", " ").replace("\n", " ")
        send("LOAD\t$url\t$safeUa\t$safeTitle\t$safeArtist\t$durationSec\t$safeArt")
    }

    override fun play() = send("PLAY")
    override fun pause() = send("PAUSE")
    override fun seek(ms: Long) = send("SEEK\t${ms.coerceAtLeast(0L)}")
    override fun setVolume(vol: Float) = send("VOLUME\t${vol.coerceIn(0f, 1f)}")
    override fun setRate(rate: Float) = send("RATE\t${rate.coerceIn(0.5f, 2.0f)}")
    override fun setEqualizer(enabled: Boolean, bandsDb: List<Float>) {
        val flag = if (enabled) "1" else "0"
        val encoded = List(10) { i -> "%.2f".format(java.util.Locale.US, bandsDb.getOrElse(i) { 0f }.coerceIn(-12f, 12f)) }.joinToString(",")
        send("EQ\t$flag\t$encoded")
    }

    override fun setStudioFx(bass: Float, spatial: Float, reverb: Float, eightD: Boolean, loudness: Boolean) {
        val b = "%.3f".format(java.util.Locale.US, bass.coerceIn(0f, 1f))
        val s = "%.3f".format(java.util.Locale.US, spatial.coerceIn(0f, 1f))
        val r = "%.3f".format(java.util.Locale.US, reverb.coerceIn(0f, 0.65f))
        val d8 = if (eightD) "1" else "0"
        val norm = if (loudness) "1" else "0"
        send("FX\t$b\t$s\t$r\t$d8\t$norm")
    }

    @Synchronized
    override fun shutdown() {
        runCatching {
            writer?.write("QUIT")
            writer?.newLine()
            writer?.flush()
        }
        runCatching { process?.destroy() }
        process = null
        writer = null
    }

    private fun extractHelperBinary(): File? {
        val stream = javaClass.classLoader.getResourceAsStream("macos/mochy-audio-helper") ?: return null
        val cacheDir = File(System.getProperty("java.io.tmpdir"), "mochy-music-macos")
        cacheDir.mkdirs()
        val outFile = File(cacheDir, "mochy-audio-helper-v7")
        if (!outFile.exists() || outFile.length() == 0L) {
            stream.use { input ->
                outFile.outputStream().use { output -> input.copyTo(output) }
            }
            outFile.setExecutable(true)
        }
        return outFile
    }
}
