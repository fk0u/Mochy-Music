// Native macOS audio helper v6 for Mochy Music Desktop (Intel/AMD x86_64 + Apple Silicon arm64).
// Features: AVFoundation (AVPlayer), local & HTTP playback, playback rate control,
// real-time 5-band stereo biquad Equalizer (60Hz/230Hz/910Hz/3.6kHz/14kHz),
// real-time 16-band FFT spectrum via MTAudioProcessingTap + Accelerate (vDSP),
// macOS Control Center / Now Playing metadata + album artwork, and Media Keys (F7/F8/F9).
// Part of Mochy Music (https://github.com/realidkroo/Mochy-Music), GPL-3.0.

import Foundation
import AVFoundation
import MediaPlayer
import AppKit
import Accelerate

// Real-time 5-band stereo biquad peaking EQ (Audio EQ Cookbook)
final class FiveBandEqualizer {
    static let freqs: [Double] = [60.0, 230.0, 910.0, 3600.0, 14000.0]
    private let lock = NSLock()
    private var enabled: Bool = false
    private var gainsDb: [Double] = [0, 0, 0, 0, 0]
    private var sampleRate: Double = 44100.0

    // Biquad coefficients per band (b0, b1, b2, a1, a2)
    private var b0 = [Double](repeating: 1, count: 5)
    private var b1 = [Double](repeating: 0, count: 5)
    private var b2 = [Double](repeating: 0, count: 5)
    private var a1 = [Double](repeating: 0, count: 5)
    private var a2 = [Double](repeating: 0, count: 5)

    // Filter state for up to 2 channels x 5 bands (z1, z2)
    private var z1 = [[Double]](repeating: [Double](repeating: 0, count: 5), count: 2)
    private var z2 = [[Double]](repeating: [Double](repeating: 0, count: 5), count: 2)

    func setSampleRate(_ sr: Double) {
        guard sr > 8000 else { return }
        lock.lock()
        if abs(sr - sampleRate) > 1.0 {
            sampleRate = sr
            recomputeCoefficientsLocked()
        }
        lock.unlock()
    }

    func configure(enabled: Bool, gainsDb: [Double]) {
        lock.lock()
        self.enabled = enabled
        for i in 0..<min(5, gainsDb.count) {
            self.gainsDb[i] = max(-12.0, min(12.0, gainsDb[i]))
        }
        recomputeCoefficientsLocked()
        lock.unlock()
    }

    func resetState() {
        lock.lock()
        z1 = [[Double]](repeating: [Double](repeating: 0, count: 5), count: 2)
        z2 = [[Double]](repeating: [Double](repeating: 0, count: 5), count: 2)
        lock.unlock()
    }

    private func recomputeCoefficientsLocked() {
        let q = 1.15
        for i in 0..<5 {
            let db = gainsDb[i]
            if abs(db) < 0.05 {
                b0[i] = 1; b1[i] = 0; b2[i] = 0; a1[i] = 0; a2[i] = 0
                continue
            }
            let A = pow(10.0, db / 40.0)
            let w0 = 2.0 * Double.pi * min(Self.freqs[i], sampleRate * 0.45) / sampleRate
            let cosW0 = cos(w0)
            let sinW0 = sin(w0)
            let alpha = sinW0 / (2.0 * q)

            let nb0 = 1.0 + alpha * A
            let nb1 = -2.0 * cosW0
            let nb2 = 1.0 - alpha * A
            let na0 = 1.0 + alpha / A
            let na1 = -2.0 * cosW0
            let na2 = 1.0 - alpha / A

            b0[i] = nb0 / na0
            b1[i] = nb1 / na0
            b2[i] = nb2 / na0
            a1[i] = na1 / na0
            a2[i] = na2 / na0
        }
    }

    func processInPlace(_ ptr: UnsafeMutablePointer<Float>, count: Int, channel: Int) {
        guard count > 0, channel < 2 else { return }
        lock.lock()
        let isOn = enabled
        if !isOn {
            lock.unlock()
            return
        }
        let cb0 = b0, cb1 = b1, cb2 = b2, ca1 = a1, ca2 = a2
        var cz1 = z1[channel]
        var cz2 = z2[channel]
        lock.unlock()

        for n in 0..<count {
            var x = Double(ptr[n])
            for b in 0..<5 {
                let y = cb0[b] * x + cz1[b]
                cz1[b] = cb1[b] * x - ca1[b] * y + cz2[b]
                cz2[b] = cb2[b] * x - ca2[b] * y
                x = y
            }
            // Soft limiter to prevent digital clipping on heavy bass boosts
            if x > 0.98 { x = 0.98 + 0.02 * tanh((x - 0.98) * 10.0) }
            else if x < -0.98 { x = -0.98 + 0.02 * tanh((x + 0.98) * 10.0) }
            ptr[n] = Float(x)
        }

        lock.lock()
        z1[channel] = cz1
        z2[channel] = cz2
        lock.unlock()
    }
}

final class SpectrumAnalyzer {
    static let bandCount = 16
    private let fftSize = 512
    private let log2n: vDSP_Length = 9 // 2^9 = 512
    private let fftSetup: FFTSetup?
    private var window: [Float]
    private var ringBuffer: [Float]
    private var ringPos = 0
    private let lock = NSLock()
    private var bands: [Float] = Array(repeating: 0, count: 16)
    private var smoothed: [Float] = Array(repeating: 0, count: 16)
    private var lastUpdateTime: CFAbsoluteTime = 0

    init() {
        fftSetup = vDSP_create_fftsetup(log2n, FFTRadix(kFFTRadix2))
        window = [Float](repeating: 0, count: fftSize)
        vDSP_hann_window(&window, vDSP_Length(fftSize), Int32(vDSP_HANN_NORM))
        ringBuffer = [Float](repeating: 0, count: fftSize)
    }

    deinit {
        if let setup = fftSetup {
            vDSP_destroy_fftsetup(setup)
        }
    }

    func reset() {
        lock.lock()
        bands = Array(repeating: 0, count: Self.bandCount)
        smoothed = Array(repeating: 0, count: Self.bandCount)
        ringPos = 0
        lock.unlock()
    }

    func pushSamples(_ ptr: UnsafePointer<Float>, count: Int) {
        guard count > 0, let setup = fftSetup else { return }
        var i = 0
        while i < count {
            ringBuffer[ringPos] = ptr[i]
            ringPos += 1
            if ringPos >= fftSize {
                ringPos = 0
                computeFFT(setup: setup)
            }
            i += 1
        }
    }

    private func computeFFT(setup: FFTSetup) {
        var windowed = [Float](repeating: 0, count: fftSize)
        vDSP_vmul(ringBuffer, 1, window, 1, &windowed, 1, vDSP_Length(fftSize))

        let half = fftSize / 2
        var real = [Float](repeating: 0, count: half)
        var imag = [Float](repeating: 0, count: half)
        var mags = [Float](repeating: 0, count: half)

        real.withUnsafeMutableBufferPointer { rBuf in
            imag.withUnsafeMutableBufferPointer { iBuf in
                var split = DSPSplitComplex(realp: rBuf.baseAddress!, imagp: iBuf.baseAddress!)
                windowed.withUnsafeBufferPointer { wBuf in
                    wBuf.baseAddress!.withMemoryRebound(to: DSPComplex.self, capacity: half) { complexPtr in
                        vDSP_ctoz(complexPtr, 2, &split, 1, vDSP_Length(half))
                    }
                }
                vDSP_fft_zrip(setup, &split, 1, log2n, FFTDirection(FFT_FORWARD))
                vDSP_zvmags(&split, 1, &mags, 1, vDSP_Length(half))
            }
        }

        let binEdges = [1, 2, 3, 5, 7, 10, 14, 20, 28, 38, 52, 70, 95, 128, 175, 220, 255]
        var nextBands = [Float](repeating: 0, count: Self.bandCount)
        for b in 0..<Self.bandCount {
            let start = binEdges[b]
            let end = max(start + 1, binEdges[b + 1])
            var sum: Float = 0
            for k in start..<min(end, half) {
                sum += mags[k]
            }
            let avg = sum / Float(end - start)
            let db = 10.0 * log10f(max(avg, 1e-7))
            let norm = max(0.0, min(1.0, (db + 38.0) / 52.0))
            nextBands[b] = norm
        }

        lock.lock()
        for b in 0..<Self.bandCount {
            let cur = smoothed[b]
            let target = nextBands[b]
            smoothed[b] = target > cur ? (cur * 0.35 + target * 0.65) : (cur * 0.78 + target * 0.22)
            bands[b] = smoothed[b]
        }
        lastUpdateTime = CFAbsoluteTimeGetCurrent()
        lock.unlock()
    }

    func snapshot(isPlaying: Bool) -> [Float] {
        lock.lock()
        defer { lock.unlock() }
        let stale = (CFAbsoluteTimeGetCurrent() - lastUpdateTime) > 0.35
        if !isPlaying || stale {
            for b in 0..<Self.bandCount {
                smoothed[b] *= 0.65
                if smoothed[b] < 0.01 { smoothed[b] = 0 }
                bands[b] = smoothed[b]
            }
        }
        return bands
    }
}

final class AudioTapContext {
    let analyzer = SpectrumAnalyzer()
    let equalizer = FiveBandEqualizer()
}

private func tapInit(
    tap: MTAudioProcessingTap,
    clientInfo: UnsafeMutableRawPointer?,
    tapStorageOut: UnsafeMutablePointer<UnsafeMutableRawPointer?>
) {
    tapStorageOut.pointee = clientInfo
}

private func tapFinalize(tap: MTAudioProcessingTap) {}

private func tapPrepare(
    tap: MTAudioProcessingTap,
    maxFrames: CMItemCount,
    processingFormat: UnsafePointer<AudioStreamBasicDescription>
) {
    let storage = MTAudioProcessingTapGetStorage(tap)
    let ctx = Unmanaged<AudioTapContext>.fromOpaque(storage).takeUnretainedValue()
    ctx.equalizer.setSampleRate(processingFormat.pointee.mSampleRate)
    ctx.equalizer.resetState()
}

private func tapUnprepare(tap: MTAudioProcessingTap) {}

private func tapProcess(
    tap: MTAudioProcessingTap,
    numberFrames: CMItemCount,
    flags: MTAudioProcessingTapFlags,
    bufferListInOut: UnsafeMutablePointer<AudioBufferList>,
    numberFramesOut: UnsafeMutablePointer<CMItemCount>,
    flagsOut: UnsafeMutablePointer<MTAudioProcessingTapFlags>
) {
    let status = MTAudioProcessingTapGetSourceAudio(tap, numberFrames, bufferListInOut, flagsOut, nil, numberFramesOut)
    guard status == noErr, numberFramesOut.pointee > 0 else { return }

    let storage = MTAudioProcessingTapGetStorage(tap)
    let ctx = Unmanaged<AudioTapContext>.fromOpaque(storage).takeUnretainedValue()
    let count = Int(numberFramesOut.pointee)

    let abl = UnsafeMutableAudioBufferListPointer(bufferListInOut)
    for (chIdx, buf) in abl.enumerated() {
        if let data = buf.mData {
            let floatPtr = data.assumingMemoryBound(to: Float.self)
            ctx.equalizer.processInPlace(floatPtr, count: count, channel: chIdx)
            if chIdx == 0 {
                ctx.analyzer.pushSamples(floatPtr, count: count)
            }
        }
    }
}

final class AudioEngine {
    private var player: AVPlayer?
    private var endObserver: NSObjectProtocol?
    private var statusObservation: NSKeyValueObservation?
    private var timeTimer: DispatchSourceTimer?
    private var spectrumTimer: DispatchSourceTimer?
    private let tapContext = AudioTapContext()
    private var volume: Float = 1.0
    private var playbackRate: Float = 1.0
    private var currentTitle: String = ""
    private var currentArtist: String = ""
    private var currentDurationSec: Double = 0.0
    private var currentArtwork: MPMediaItemArtwork?
    private var endedEmitted = false

    init() {
        setupRemoteCommands()
        startProgressTimer()
        startSpectrumTimer()
    }

    private func emit(_ line: String) {
        print(line)
        fflush(stdout)
    }

    private func setupRemoteCommands() {
        let center = MPRemoteCommandCenter.shared()
        center.playCommand.isEnabled = true
        center.pauseCommand.isEnabled = true
        center.togglePlayPauseCommand.isEnabled = true
        center.nextTrackCommand.isEnabled = true
        center.previousTrackCommand.isEnabled = true

        center.playCommand.addTarget { [weak self] _ in
            self?.play()
            return .success
        }
        center.pauseCommand.addTarget { [weak self] _ in
            self?.pause()
            return .success
        }
        center.togglePlayPauseCommand.addTarget { [weak self] _ in
            self?.emit("EVENT:TOGGLE")
            return .success
        }
        center.nextTrackCommand.addTarget { [weak self] _ in
            self?.emit("EVENT:NEXT")
            return .success
        }
        center.previousTrackCommand.addTarget { [weak self] _ in
            self?.emit("EVENT:PREV")
            return .success
        }
    }

    private func updateNowPlaying() {
        guard !currentTitle.isEmpty else { return }
        let posSec = player?.currentTime().seconds ?? 0.0
        let validPos = posSec.isFinite && posSec >= 0 ? posSec : 0.0
        let isPlaying = (player?.rate ?? 0) > 0
        var info: [String: Any] = [
            MPMediaItemPropertyTitle: currentTitle,
            MPMediaItemPropertyArtist: currentArtist,
            MPNowPlayingInfoPropertyElapsedPlaybackTime: validPos,
            MPNowPlayingInfoPropertyPlaybackRate: isPlaying ? Double(playbackRate) : 0.0,
        ]
        if currentDurationSec > 0 {
            info[MPMediaItemPropertyPlaybackDuration] = currentDurationSec
        }
        if let art = currentArtwork {
            info[MPMediaItemPropertyArtwork] = art
        }
        MPNowPlayingInfoCenter.default().nowPlayingInfo = info
    }

    private func fetchArtworkAsync(urlString: String, forTitle: String) {
        currentArtwork = nil
        guard !urlString.isEmpty, let url = URL(string: urlString) else { return }
        URLSession.shared.dataTask(with: url) { [weak self] data, _, _ in
            guard let self = self, let data = data, let image = NSImage(data: data) else { return }
            let artwork = MPMediaItemArtwork(boundsSize: image.size) { _ in image }
            DispatchQueue.main.async {
                if self.currentTitle == forTitle {
                    self.currentArtwork = artwork
                    self.updateNowPlaying()
                }
            }
        }.resume()
    }

    private func attachAudioTap(to item: AVPlayerItem, asset: AVURLAsset) {
        let ctxPtr = Unmanaged.passUnretained(tapContext).toOpaque()
        asset.loadValuesAsynchronously(forKeys: ["tracks"]) { [weak self, weak item] in
            guard let self = self, let item = item else { return }
            let tracks = asset.tracks(withMediaType: .audio)
            guard let audioTrack = tracks.first else { return }

            var callbacks = MTAudioProcessingTapCallbacks(
                version: kMTAudioProcessingTapCallbacksVersion_0,
                clientInfo: ctxPtr,
                init: tapInit,
                finalize: tapFinalize,
                prepare: tapPrepare,
                unprepare: tapUnprepare,
                process: tapProcess
            )

            #if compiler(>=6.2)
            var tap: MTAudioProcessingTap?
            let err = MTAudioProcessingTapCreate(
                kCFAllocatorDefault,
                &callbacks,
                kMTAudioProcessingTapCreationFlag_PostEffects,
                &tap
            )
            guard err == noErr, let createdTap = tap else { return }
            #else
            var tap: Unmanaged<MTAudioProcessingTap>?
            let err = MTAudioProcessingTapCreate(
                kCFAllocatorDefault,
                &callbacks,
                kMTAudioProcessingTapCreationFlag_PostEffects,
                &tap
            )
            guard err == noErr, let createdTap = tap?.takeRetainedValue() else { return }
            #endif

            let inputParams = AVMutableAudioMixInputParameters(track: audioTrack)
            inputParams.audioTapProcessor = createdTap
            let mix = AVMutableAudioMix()
            mix.inputParameters = [inputParams]

            DispatchQueue.main.async {
                if self.player?.currentItem === item {
                    item.audioMix = mix
                }
            }
        }
    }

    private func startProgressTimer() {
        let timer = DispatchSource.makeTimerSource(queue: .main)
        timer.schedule(deadline: .now() + .milliseconds(250), repeating: .milliseconds(250))
        timer.setEventHandler { [weak self] in
            guard let self = self, let p = self.player else { return }
            let pos = p.currentTime().seconds
            let posMs = (pos.isFinite && pos >= 0) ? Int64(pos * 1000.0) : 0
            let itemDur = p.currentItem?.duration.seconds ?? 0.0
            let effectiveDurSec = self.currentDurationSec > 0
                ? self.currentDurationSec
                : (itemDur.isFinite && itemDur > 0 ? itemDur : 0.0)
            let durMs = Int64(effectiveDurSec * 1000.0)
            let playing = p.rate > 0 ? 1 : 0
            let buffering = (p.timeControlStatus == .waitingToPlayAtSpecifiedRate) ? 1 : 0
            self.emit("STATE:\(playing):\(buffering):\(posMs):\(durMs)")

            if !self.endedEmitted && self.currentDurationSec > 5.0 && itemDur > self.currentDurationSec * 1.35 && pos >= self.currentDurationSec + 0.6 {
                self.endedEmitted = true
                p.pause()
                self.emit("EVENT:ENDED")
            }
        }
        timer.resume()
        timeTimer = timer
    }

    private func startSpectrumTimer() {
        let timer = DispatchSource.makeTimerSource(queue: .main)
        timer.schedule(deadline: .now() + .milliseconds(50), repeating: .milliseconds(45))
        timer.setEventHandler { [weak self] in
            guard let self = self, let p = self.player else { return }
            let isPlaying = p.rate > 0 && p.timeControlStatus != .waitingToPlayAtSpecifiedRate
            let snap = self.tapContext.analyzer.snapshot(isPlaying: isPlaying)
            let hasEnergy = snap.contains { $0 > 0.005 }
            if isPlaying || hasEnergy {
                let encoded = snap.map { String(format: "%.3f", $0) }.joined(separator: ",")
                self.emit("SPECTRUM:\(encoded)")
            }
        }
        timer.resume()
        spectrumTimer = timer
    }

    func setEqualizer(enabled: Bool, gains: [Double]) {
        tapContext.equalizer.configure(enabled: enabled, gainsDb: gains)
    }

    func load(urlString: String, userAgent: String, title: String, artist: String, durationSec: Double, artworkUrl: String) {
        if let obs = endObserver {
            NotificationCenter.default.removeObserver(obs)
            endObserver = nil
        }
        statusObservation?.invalidate()
        statusObservation = nil
        player?.pause()
        tapContext.analyzer.reset()
        tapContext.equalizer.resetState()
        endedEmitted = false

        let url: URL?
        if urlString.hasPrefix("/") {
            url = URL(fileURLWithPath: urlString)
        } else {
            url = URL(string: urlString)
        }
        guard let validUrl = url else {
            emit("ERROR:Invalid audio URL")
            return
        }

        currentTitle = title
        currentArtist = artist
        currentDurationSec = durationSec
        fetchArtworkAsync(urlString: artworkUrl, forTitle: title)

        var options: [String: Any] = [:]
        if !userAgent.isEmpty && !validUrl.isFileURL {
            options["AVURLAssetHTTPHeaderFieldsKey"] = ["User-Agent": userAgent]
        }
        let asset = AVURLAsset(url: validUrl, options: options)
        let item = AVPlayerItem(asset: asset)

        endObserver = NotificationCenter.default.addObserver(
            forName: .AVPlayerItemDidPlayToEndTime,
            object: item,
            queue: .main
        ) { [weak self] _ in
            guard let self = self, !self.endedEmitted else { return }
            self.endedEmitted = true
            self.emit("EVENT:ENDED")
        }

        statusObservation = item.observe(\.status, options: [.new]) { [weak self] observedItem, _ in
            if observedItem.status == .failed {
                let msg = observedItem.error?.localizedDescription ?? "AVPlayer failed to load stream"
                self?.emit("ERROR:\(msg)")
            }
        }

        let newPlayer = AVPlayer(playerItem: item)
        newPlayer.volume = volume
        newPlayer.automaticallyWaitsToMinimizeStalling = true
        player = newPlayer
        attachAudioTap(to: item, asset: asset)
        newPlayer.playImmediately(atRate: playbackRate)
        updateNowPlaying()
    }

    func play() {
        endedEmitted = false
        player?.playImmediately(atRate: playbackRate)
        updateNowPlaying()
    }

    func pause() {
        player?.pause()
        updateNowPlaying()
    }

    func seek(ms: Int64) {
        endedEmitted = false
        let time = CMTime(value: max(0, ms), timescale: 1000)
        player?.seek(to: time) { [weak self] _ in
            self?.updateNowPlaying()
        }
    }

    func setVolume(_ vol: Float) {
        volume = min(1.0, max(0.0, vol))
        player?.volume = volume
    }

    func setRate(_ rate: Float) {
        playbackRate = min(2.0, max(0.5, rate))
        if let p = player, p.rate > 0 {
            p.rate = playbackRate
        }
        updateNowPlaying()
    }

    func stop() {
        player?.pause()
        player = nil
        tapContext.analyzer.reset()
        currentArtwork = nil
        MPNowPlayingInfoCenter.default().nowPlayingInfo = nil
    }
}

let engine = AudioEngine()

DispatchQueue.global(qos: .userInitiated).async {
    while let line = readLine() {
        let trimmed = line.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.isEmpty { continue }
        DispatchQueue.main.async {
            if trimmed.hasPrefix("LOAD\t") {
                let parts = trimmed.components(separatedBy: "\t")
                if parts.count >= 6 {
                    let artworkUrl = parts.count >= 7 ? parts[6] : ""
                    engine.load(
                        urlString: parts[1],
                        userAgent: parts[2],
                        title: parts[3],
                        artist: parts[4],
                        durationSec: Double(parts[5]) ?? 0.0,
                        artworkUrl: artworkUrl
                    )
                }
            } else if trimmed == "PLAY" {
                engine.play()
            } else if trimmed == "PAUSE" {
                engine.pause()
            } else if trimmed == "STOP" {
                engine.stop()
            } else if trimmed.hasPrefix("SEEK\t") {
                if let ms = Int64(trimmed.dropFirst(5)) {
                    engine.seek(ms: ms)
                }
            } else if trimmed.hasPrefix("VOLUME\t") {
                if let vol = Float(trimmed.dropFirst(7)) {
                    engine.setVolume(vol)
                }
            } else if trimmed.hasPrefix("RATE\t") {
                if let r = Float(trimmed.dropFirst(5)) {
                    engine.setRate(r)
                }
            } else if trimmed.hasPrefix("EQ\t") {
                // Format: EQ\t1\t0.0,2.5,0.0,1.5,3.0
                let parts = trimmed.components(separatedBy: "\t")
                if parts.count >= 3 {
                    let on = parts[1] == "1"
                    let gains = parts[2].split(separator: ",").compactMap { Double($0) }
                    engine.setEqualizer(enabled: on, gains: gains)
                }
            } else if trimmed == "QUIT" {
                engine.stop()
                exit(0)
            }
        }
    }
    DispatchQueue.main.async {
        engine.stop()
        exit(0)
    }
}

RunLoop.main.run()
