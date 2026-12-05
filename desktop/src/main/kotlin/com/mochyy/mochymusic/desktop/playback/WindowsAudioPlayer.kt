package com.mochyy.mochymusic.desktop.playback

import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import kotlin.concurrent.thread

/**
 * Native Windows audio backend using built-in WPF System.Windows.Media.MediaPlayer via PowerShell.
 * Zero external dependencies on Windows 10/11; plays local .m4a files and LocalAudioProxy HTTP streams.
 */
class WindowsAudioPlayer(
    private val onState: (playing: Boolean, buffering: Boolean, positionMs: Long, durationMs: Long) -> Unit,
    private val onEnded: () -> Unit,
    private val onError: (String) -> Unit,
) : DesktopAudioBackend {

    private var process: Process? = null
    private var writer: BufferedWriter? = null

    @Synchronized
    private fun ensureStarted(): Boolean {
        if (process?.isAlive == true && writer != null) return true
        val scriptFile = writeHelperScript()
        return runCatching {
            val proc = ProcessBuilder(
                "powershell.exe",
                "-NoProfile",
                "-NonInteractive",
                "-STA",
                "-ExecutionPolicy",
                "Bypass",
                "-File",
                scriptFile.absolutePath,
            ).redirectErrorStream(false).start()
            process = proc
            writer = BufferedWriter(OutputStreamWriter(proc.outputStream, Charsets.UTF_8))

            thread(isDaemon = true, name = "mochy-win-audio-reader") {
                BufferedReader(InputStreamReader(proc.inputStream, Charsets.UTF_8)).use { reader ->
                    while (true) {
                        val line = reader.readLine() ?: break
                        handleLine(line)
                    }
                }
            }
            true
        }.onFailure {
            onError("Failed to start Windows audio helper: ${it.message}")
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
            line == "EVENT:ENDED" -> onEnded()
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
            onError("Windows audio IPC error: ${it.message}")
        }
    }

    override fun load(url: String, userAgent: String, title: String, artist: String, durationSec: Int, artworkUrl: String) {
        send("LOAD\t$url\t$durationSec")
    }

    override fun play() = send("PLAY")
    override fun pause() = send("PAUSE")
    override fun seek(ms: Long) = send("SEEK\t${ms.coerceAtLeast(0L)}")
    override fun setVolume(vol: Float) = send("VOLUME\t${vol.coerceIn(0f, 1f)}")
    override fun setRate(rate: Float) = send("RATE\t${rate.coerceIn(0.5f, 2.0f)}")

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

    private fun writeHelperScript(): File {
        val dir = File(System.getProperty("java.io.tmpdir"), "mochy-music-windows").apply { mkdirs() }
        val file = File(dir, "mochy-audio-helper-v2.ps1")
        if (!file.exists()) {
            file.writeText(
                $$"""
                Add-Type -AssemblyName PresentationCore
                Add-Type -AssemblyName WindowsBase

                $player = New-Object System.Windows.Media.MediaPlayer
                $isPlaying = $false
                $ended = $false
                $rate = 1.0
                $authDurMs = 0

                $player.Add_MediaEnded({
                    if (-not $script:ended) {
                        $script:isPlaying = $false
                        $script:ended = $true
                        [Console]::Out.WriteLine("EVENT:ENDED")
                        [Console]::Out.Flush()
                    }
                })

                $player.Add_MediaFailed({
                    param($s, $e)
                    $script:isPlaying = $false
                    $msg = if ($e.ErrorException) { $e.ErrorException.Message } else { "Windows MediaPlayer failed" }
                    [Console]::Out.WriteLine("ERROR:$msg")
                    [Console]::Out.Flush()
                })

                $queue = [System.Collections.Concurrent.ConcurrentQueue[string]]::new()
                $readerJob = [System.Threading.Tasks.Task]::Run([Action]{
                    while (($line = [Console]::In.ReadLine()) -ne $null) {
                        $queue.Enqueue($line)
                    }
                    $queue.Enqueue("QUIT")
                })

                $dispatcher = [System.Windows.Threading.Dispatcher]::CurrentDispatcher
                $timer = New-Object System.Windows.Threading.DispatcherTimer
                $timer.Interval = [TimeSpan]::FromMilliseconds(150)
                $tickCount = 0

                $timer.Add_Tick({
                    $cmd = $null
                    while ($queue.TryDequeue([ref]$cmd)) {
                        if ($cmd.StartsWith("LOAD`t")) {
                            $parts = $cmd.Split("`t")
                            $url = $parts[1]
                            $script:authDurMs = if ($parts.Length -ge 3) { ([int64]$parts[2]) * 1000 } else { 0 }
                            $script:ended = $false
                            try {
                                $uri = New-Object System.Uri($url)
                                $player.Open($uri)
                                $player.SpeedRatio = $script:rate
                                $player.Play()
                                $script:isPlaying = $true
                            } catch {
                                [Console]::Out.WriteLine("ERROR:$($_.Exception.Message)")
                                [Console]::Out.Flush()
                            }
                        } elseif ($cmd -eq "PLAY") {
                            $script:ended = $false
                            $player.Play()
                            $player.SpeedRatio = $script:rate
                            $script:isPlaying = $true
                        } elseif ($cmd -eq "PAUSE") {
                            $player.Pause()
                            $script:isPlaying = $false
                        } elseif ($cmd.StartsWith("SEEK`t")) {
                            $script:ended = $false
                            $ms = [double]$cmd.Substring(5)
                            $player.Position = [TimeSpan]::FromMilliseconds($ms)
                        } elseif ($cmd.StartsWith("VOLUME`t")) {
                            $player.Volume = [double]$cmd.Substring(7)
                        } elseif ($cmd.StartsWith("RATE`t")) {
                            $script:rate = [double]$cmd.Substring(5)
                            $player.SpeedRatio = $script:rate
                        } elseif ($cmd -eq "QUIT") {
                            $player.Close()
                            $timer.Stop()
                            $dispatcher.InvokeShutdown()
                            return
                        }
                    }

                    $script:tickCount++
                    if ($script:tickCount % 2 -eq 0 -and $player.Source -ne $null) {
                        $posMs = [int64]$player.Position.TotalMilliseconds
                        $natMs = if ($player.NaturalDuration.HasTimeSpan) { [int64]$player.NaturalDuration.TimeSpan.TotalMilliseconds } else { 0 }
                        $durMs = if ($script:authDurMs -gt 0) { $script:authDurMs } else { $natMs }
                        $pFlag = if ($script:isPlaying) { 1 } else { 0 }
                        $bFlag = if ($player.IsBuffering) { 1 } else { 0 }
                        [Console]::Out.WriteLine("STATE:${pFlag}:${bFlag}:${posMs}:${durMs}")
                        [Console]::Out.Flush()

                        if (-not $script:ended -and $script:authDurMs -gt 5000 -and $natMs -gt ($script:authDurMs * 1.35) -and $posMs -ge ($script:authDurMs + 600)) {
                            $script:ended = $true
                            $script:isPlaying = $false
                            $player.Pause()
                            [Console]::Out.WriteLine("EVENT:ENDED")
                            [Console]::Out.Flush()
                        }
                    }
                })

                $timer.Start()
                [System.Windows.Threading.Dispatcher]::Run()
                """.trimIndent(),
            )
        }
        return file
    }
}
