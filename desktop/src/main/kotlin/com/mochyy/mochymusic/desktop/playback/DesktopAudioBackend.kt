package com.mochyy.mochymusic.desktop.playback

interface DesktopAudioBackend {
    fun load(url: String, userAgent: String, title: String, artist: String, durationSec: Int, artworkUrl: String = "")
    fun play()
    fun pause()
    fun seek(ms: Long)
    fun setVolume(vol: Float)
    fun setRate(rate: Float)
    fun setEqualizer(enabled: Boolean, bandsDb: List<Float>) {}
    fun setStudioFx(bass: Float, spatial: Float, reverb: Float, eightD: Boolean, loudness: Boolean) {}
    fun shutdown()
}

fun isMacOs(): Boolean = System.getProperty("os.name").orEmpty().lowercase().contains("mac")
fun isWindows(): Boolean = System.getProperty("os.name").orEmpty().lowercase().contains("win")

fun createPlatformAudioPlayer(
    onState: (playing: Boolean, buffering: Boolean, positionMs: Long, durationMs: Long) -> Unit,
    onSpectrum: (List<Float>) -> Unit = {},
    onEnded: () -> Unit,
    onRemoteToggle: () -> Unit,
    onRemoteNext: () -> Unit,
    onRemotePrev: () -> Unit,
    onError: (String) -> Unit,
): DesktopAudioBackend = when {
    isMacOs() -> MacOsAudioPlayer(onState, onSpectrum, onEnded, onRemoteToggle, onRemoteNext, onRemotePrev, onError)
    isWindows() -> WindowsAudioPlayer(onState, onEnded, onError)
    else -> MacOsAudioPlayer(onState, onSpectrum, onEnded, onRemoteToggle, onRemoteNext, onRemotePrev, onError)
}
