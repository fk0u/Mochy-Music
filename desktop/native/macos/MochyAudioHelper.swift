// Native macOS Studio Audio Engine v7 for Mochy Music Desktop (Intel/AMD x86_64 + Apple Silicon arm64).
// Full Real-Time DSP Chain inside MTAudioProcessingTap (64-bit internal precision):
//   1. 10-Band ISO Parametric Biquad Equalizer (31Hz..16kHz, +/-12 dB)
//   2. Dedicated Sub-Bass Low-Shelf Boost (85Hz)
//   3. Mid-Side (M/S) Spatial Stereo Widener
//   4. Schroeder 4-Comb + 2-Allpass Stereo Studio Reverb
//   5. 8D Binaural Orbital Auto-Panner
//   6. Real-Time RMS Loudness Normalization + Soft-Knee True-Peak Limiter
//   7. Smooth Anti-Pop Gain Ramp + 16-Band Accelerate/vDSP FFT Spectrum
// Plus macOS Control Center Now Playing + Artwork & Hardware Media Keys (F7/F8/F9).
// Part of Mochy Music (https://github.com/realidkroo/Mochy-Music), GPL-3.0.

import Foundation
import AVFoundation
import MediaPlayer
import AppKit
import Accelerate

// Lightweight Schroeder Comb Filter for Studio Reverb
final class CombFilter {
    private var buffer: [Double]
    private var idx = 0
    private var filterStore = 0.0
    private let feedback: Double
    private let damp1: Double
    private let damp2: Double

    init(delaySamples: Int, feedback: Double = 0.80, damp: Double = 0.28) {
        self.buffer = [Double](repeating: 0.0, count: max(16, delaySamples))
        self.feedback = feedback
        self.damp1 = damp
        self.damp2 = 1.0 - damp
    }

    func reset() {
        for i in 0..<buffer.count { buffer[i] = 0.0 }
        idx = 0
        filterStore = 0.0
    }

    @inline(__always)
    func process(_ input: Double) -> Double {
        let out = buffer[idx]
        filterStore = (out * damp2) + (filterStore * damp1)
        buffer[idx] = input + (filterStore * feedback)
        idx += 1
        if idx >= buffer.count { idx = 0 }
        return out
    }
}

final class AllpassFilter {
    private var buffer: [Double]
    private var idx = 0

    init(delaySamples: Int) {
        self.buffer = [Double](repeating: 0.0, count: max(8, delaySamples))
    }

    func reset() {
        for i in 0..<buffer.count { buffer[i] = 0.0 }
        idx = 0
    }

    @inline(__always)
    func process(_ input: Double) -> Double {
        let bufOut = buffer[idx]
        let out = -input + bufOut
        buffer[idx] = input + (bufOut * 0.5)
        idx += 1
        if idx >= buffer.count { idx = 0 }
        return out
    }
}

// Studio-grade Real-Time Stereo DSP Processor
final class StudioDspProcessor {
    static let eqFreqs: [Double] = [31.0, 62.0, 125.0, 250.0, 500.0, 1000.0, 2000.0, 4000.0, 8000.0, 16000.0]
    static let bandCount = 10

    private let lock = NSLock()
    private var sampleRate: Double = 44100.0

    // User DSP parameters
    private var eqEnabled = false
    private var eqGainsDb = [Double](repeating: 0.0, count: 10)
    private var bassBoost = 0.0       // 0.0 .. 1.0 (adds up to +9 dB low-shelf @ 85Hz)
    private var spatialWidth = 0.0    // 0.0 .. 1.0 (1.0x -> 1.85x M/S stereo width)
    private var reverbMix = 0.0       // 0.0 .. 0.6 (wet/dry Schroeder reverb)
    private var eightDEnabled = false
    private var loudnessNorm = false

    // 10-band EQ + 1 sub-bass low-shelf = 11 biquads per channel
    private static let filterCount = 11
    private var b0 = [Double](repeating: 1.0, count: 11)
    private var b1 = [Double](repeating: 0.0, count: 11)
    private var b2 = [Double](repeating: 0.0, count: 11)
    private var a1 = [Double](repeating: 0.0, count: 11)
    private var a2 = [Double](repeating: 0.0, count: 11)

    private var z1 = [[Double]](repeating: [Double](repeating: 0.0, count: 11), count: 2)
    private var z2 = [[Double]](repeating: [Double](repeating: 0.0, count: 11), count: 2)

    // Stereo Schroeder Reverb banks (4 parallel combs + 2 series allpass per channel)
    private var combsL: [CombFilter] = [CombFilter(delaySamples: 1116), CombFilter(delaySamples: 1188), CombFilter(delaySamples: 1277), CombFilter(delaySamples: 1356)]
    private var combsR: [CombFilter] = [CombFilter(delaySamples: 1139), CombFilter(delaySamples: 1211), CombFilter(delaySamples: 1300), CombFilter(delaySamples: 1379)]
    private var allpassL: [AllpassFilter] = [AllpassFilter(delaySamples: 556), AllpassFilter(delaySamples: 441)]
    private var allpassR: [AllpassFilter] = [AllpassFilter(delaySamples: 579), AllpassFilter(delaySamples: 464)]

    // 8D orbital phase & RMS loudness envelope
    private var eightDPhase = 0.0
    private var rmsEnvelope = 0.14
    private var fadeGain = 0.0

    func setSampleRate(_ sr: Double) {
        guard sr > 8000 else { return }
        lock.lock()
        if abs(sr - sampleRate) > 1.0 {
            sampleRate = sr
            recomputeCoefficientsLocked()
        }
        lock.unlock()
    }

    func resetState() {
        lock.lock()
        z1 = [[Double]](repeating: [Double](repeating: 0.0, count: Self.filterCount), count: 2)
        z2 = [[Double]](repeating: [Double](repeating: 0.0, count: Self.filterCount), count: 2)
        combsL.forEach { $0.reset() }
        combsR.forEach { $0.reset() }
        allpassL.forEach { $0.reset() }
        allpassR.forEach { $0.reset() }
        fadeGain = 0.0
        rmsEnvelope = 0.14
        lock.unlock()
    }

    func configureEq(enabled: Bool, gainsDb: [Double]) {
        lock.lock()
        eqEnabled = enabled
        for i in 0..<Self.bandCount {
            if i < gainsDb.count {
                eqGainsDb[i] = max(-12.0, min(12.0, gainsDb[i]))
            }
        }
        recomputeCoefficientsLocked()
        lock.unlock()
    }

    func configureFx(bass: Double, spatial: Double, reverb: Double, eightD: Bool, loudness: Bool) {
        lock.lock()
        bassBoost = max(0.0, min(1.0, bass))
        spatialWidth = max(0.0, min(1.0, spatial))
        reverbMix = max(0.0, min(0.65, reverb))
        eightDEnabled = eightD
        loudnessNorm = loudness
        recomputeCoefficientsLocked()
        lock.unlock()
    }

    private func recomputeCoefficientsLocked() {
        // 10 ISO octave peaking filters (Q = 1.41)
        let q = 1.41
        for i in 0..<Self.bandCount {
            let db = eqEnabled ? eqGainsDb[i] : 0.0
            if abs(db) < 0.05 {
                b0[i] = 1; b1[i] = 0; b2[i] = 0; a1[i] = 0; a2[i] = 0
                continue
            }
            let A = pow(10.0, db / 40.0)
            let w0 = 2.0 * Double.pi * min(Self.eqFreqs[i], sampleRate * 0.45) / sampleRate
            let cosW0 = cos(w0)
            let sinW0 = sin(w0)
            let alpha = sinW0 / (2.0 * q)

            let nb0 = 1.0 + alpha * A
            let nb1 = -2.0 * cosW0
            let nb2 = 1.0 - alpha * A
            let na0 = 1.0 + alpha / A
            let na1 = -2.0 * cosW0
            let na2 = 1.0 - alpha / A

            b0[i] = nb0 / na0; b1[i] = nb1 / na0; b2[i] = nb2 / na0
            a1[i] = na1 / na0; a2[i] = na2 / na0
        }

        // Filter #10: Dedicated Sub-Bass Low-Shelf @ 85Hz (up to +9 dB)
        let shelfIdx = 10
        let shelfDb = bassBoost * 9.0
        if shelfDb < 0.08 {
            b0[shelfIdx] = 1; b1[shelfIdx] = 0; b2[shelfIdx] = 0; a1[shelfIdx] = 0; a2[shelfIdx] = 0
        } else {
            let A = pow(10.0, shelfDb / 40.0)
            let w0 = 2.0 * Double.pi * min(85.0, sampleRate * 0.4) / sampleRate
            let cosW0 = cos(w0)
            let sinW0 = sin(w0)
            let alpha = sinW0 / 2.0 * sqrt(2.0) // S = 1.0
            let twoSqrtAAlpha = 2.0 * sqrt(A) * alpha

            let nb0 = A * ((A + 1.0) - (A - 1.0) * cosW0 + twoSqrtAAlpha)
            let nb1 = 2.0 * A * ((A - 1.0) - (A + 1.0) * cosW0)
            let nb2 = A * ((A + 1.0) - (A - 1.0) * cosW0 - twoSqrtAAlpha)
            let na0 = (A + 1.0) + (A - 1.0) * cosW0 + twoSqrtAAlpha
            let na1 = -2.0 * ((A - 1.0) + (A + 1.0) * cosW0)
            let na2 = (A + 1.0) + (A - 1.0) * cosW0 - twoSqrtAAlpha

            b0[shelfIdx] = nb0 / na0; b1[shelfIdx] = nb1 / na0; b2[shelfIdx] = nb2 / na0
            a1[shelfIdx] = na1 / na0; a2[shelfIdx] = na2 / na0
        }
    }

    func processStereo(leftPtr: UnsafeMutablePointer<Float>, rightPtr: UnsafeMutablePointer<Float>?, count: Int) {
        guard count > 0 else { return }
        lock.lock()
        let doEq = eqEnabled || bassBoost > 0.01
        let width = 1.0 + spatialWidth * 0.85
        let wet = reverbMix
        let do8D = eightDEnabled
        let doNorm = loudnessNorm
        let sr = sampleRate
        let cb0 = b0, cb1 = b1, cb2 = b2, ca1 = a1, ca2 = a2
        var z1L = z1[0], z2L = z2[0]
        var z1R = z1[1], z2R = z2[1]
        var phase8D = eightDPhase
        var env = rmsEnvelope
        var ramp = fadeGain
        lock.unlock()

        let phaseStep = (2.0 * Double.pi * 0.14) / sr // ~7s full 8D head orbit
        let rampStep = 1.0 / max(1.0, sr * 0.025)     // 25ms smooth anti-pop fade-in

        for n in 0..<count {
            var l = Double(leftPtr[n])
            var r = rightPtr != nil ? Double(rightPtr![n]) : l

            // 1. 10-Band Parametric EQ + Sub-Bass Low-Shelf
            if doEq {
                for b in 0..<Self.filterCount {
                    if cb0[b] == 1.0 && cb1[b] == 0.0 && cb2[b] == 0.0 { continue }
                    let yL = cb0[b] * l + z1L[b]
                    z1L[b] = cb1[b] * l - ca1[b] * yL + z2L[b]
                    z2L[b] = cb2[b] * l - ca2[b] * yL
                    l = yL

                    let yR = cb0[b] * r + z1R[b]
                    z1R[b] = cb1[b] * r - ca1[b] * yR + z2R[b]
                    z2R[b] = cb2[b] * r - ca2[b] * yR
                    r = yR
                }
            }

            // 2. Spatial Stereo Widener (Mid-Side matrix)
            if width > 1.005 {
                let mid = (l + r) * 0.5
                let side = (l - r) * 0.5 * width
                l = mid + side
                r = mid - side
            }

            // 3. Studio Schroeder Reverb (4 parallel combs + 2 allpass)
            if wet > 0.005 {
                let dry = 1.0 - wet * 0.45
                let monoIn = (l + r) * 0.18
                var revL = 0.0
                var revR = 0.0
                for c in 0..<4 {
                    revL += combsL[c].process(monoIn)
                    revR += combsR[c].process(monoIn)
                }
                for a in 0..<2 {
                    revL = allpassL[a].process(revL)
                    revR = allpassR[a].process(revR)
                }
                l = l * dry + revL * wet
                r = r * dry + revR * wet
            }

            // 4. 8D Orbital Binaural Auto-Panner
            if do8D {
                let pan = sin(phase8D) // -1..+1
                let angle = (pan + 1.0) * (Double.pi * 0.25)
                let gainL = cos(angle) * 1.15
                let gainR = sin(angle) * 1.15
                let depth = 0.86 + 0.14 * cos(phase8D)
                l *= gainL * depth
                r *= gainR * depth
                phase8D += phaseStep
                if phase8D > 2.0 * Double.pi { phase8D -= 2.0 * Double.pi }
            }

            // 5. Real-Time RMS Loudness Normalization (Auto-Gain)
            if doNorm {
                let energy = 0.5 * (l * l + r * r)
                env = env * 0.9995 + energy * 0.0005
                let rms = sqrt(max(env, 1e-6))
                let normGain = min(2.0, max(0.55, 0.18 / rms))
                l *= normGain
                r *= normGain
            }

            // 6. Anti-pop fade-in + True-Peak Soft-Knee Limiter (zero digital clipping)
            if ramp < 1.0 {
                ramp = min(1.0, ramp + rampStep)
                l *= ramp
                r *= ramp
            }
            if l > 0.95 { l = 0.95 + 0.05 * tanh((l - 0.95) * 12.0) }
            else if l < -0.95 { l = -0.95 + 0.05 * tanh((l + 0.95) * 12.0) }
            if r > 0.95 { r = 0.95 + 0.05 * tanh((r - 0.95) * 12.0) }
            else if r < -0.95 { r = -0.95 + 0.05 * tanh((r + 0.95) * 12.0) }

            leftPtr[n] = Float(l)
            if let rp = rightPtr { rp[n] = Float(r) }
        }

        lock.lock()
        z1[0] = z1L; z2[0] = z2L
        z1[1] = z1R; z2[1] = z2R
        eightDPhase = phase8D
        rmsEnvelope = env
        fadeGain = ramp
        lock.unlock()
    }
}

final class SpectrumAnalyzer {
    static let bandCount = 16
    private let fftSize = 512
    private let log2n: vDSP_Length = 9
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
        if let setup = fftSetup { vDSP_destroy_fftsetup(setup) }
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
            for k in start..<min(end, half) { sum += mags[k] }
            let avg = sum / Float(end - start)
            let db = 10.0 * log10f(max(avg, 1e-7))
            nextBands[b] = max(0.0, min(1.0, (db + 38.0) / 52.0))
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
    let dsp = StudioDspProcessor()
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
    ctx.dsp.setSampleRate(processingFormat.pointee.mSampleRate)
    ctx.dsp.resetState()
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
    if abl.count >= 2, let lData = abl[0].mData, let rData = abl[1].mData {
        let lPtr = lData.assumingMemoryBound(to: Float.self)
        let rPtr = rData.assumingMemoryBound(to: Float.self)
        ctx.dsp.processStereo(leftPtr: lPtr, rightPtr: rPtr, count: count)
        ctx.analyzer.pushSamples(lPtr, count: count)
    } else if let first = abl.first, let lData = first.mData {
        let lPtr = lData.assumingMemoryBound(to: Float.self)
        ctx.dsp.processStereo(leftPtr: lPtr, rightPtr: nil, count: count)
        ctx.analyzer.pushSamples(lPtr, count: count)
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

        center.playCommand.addTarget { [weak self] _ in self?.play(); return .success }
        center.pauseCommand.addTarget { [weak self] _ in self?.pause(); return .success }
        center.togglePlayPauseCommand.addTarget { [weak self] _ in self?.emit("EVENT:TOGGLE"); return .success }
        center.nextTrackCommand.addTarget { [weak self] _ in self?.emit("EVENT:NEXT"); return .success }
        center.previousTrackCommand.addTarget { [weak self] _ in self?.emit("EVENT:PREV"); return .success }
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
        if currentDurationSec > 0 { info[MPMediaItemPropertyPlaybackDuration] = currentDurationSec }
        if let art = currentArtwork { info[MPMediaItemPropertyArtwork] = art }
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
        tapContext.dsp.configureEq(enabled: enabled, gainsDb: gains)
    }

    func setStudioFx(bass: Double, spatial: Double, reverb: Double, eightD: Bool, loudness: Bool) {
        tapContext.dsp.configureFx(bass: bass, spatial: spatial, reverb: reverb, eightD: eightD, loudness: loudness)
    }

    func load(urlString: String, userAgent: String, title: String, artist: String, durationSec: Double, artworkUrl: String) {
        if let obs = endObserver { NotificationCenter.default.removeObserver(obs); endObserver = nil }
        statusObservation?.invalidate()
        statusObservation = nil
        player?.pause()
        tapContext.analyzer.reset()
        tapContext.dsp.resetState()
        endedEmitted = false

        let url = urlString.hasPrefix("/") ? URL(fileURLWithPath: urlString) : URL(string: urlString)
        guard let validUrl = url else { emit("ERROR:Invalid audio URL"); return }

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

    func play() { endedEmitted = false; player?.playImmediately(atRate: playbackRate); updateNowPlaying() }
    func pause() { player?.pause(); updateNowPlaying() }
    func seek(ms: Int64) {
        endedEmitted = false
        let time = CMTime(value: max(0, ms), timescale: 1000)
        player?.seek(to: time) { [weak self] _ in self?.updateNowPlaying() }
    }
    func setVolume(_ vol: Float) { volume = min(1.0, max(0.0, vol)); player?.volume = volume }
    func setRate(_ rate: Float) {
        playbackRate = min(2.0, max(0.5, rate))
        if let p = player, p.rate > 0 { p.rate = playbackRate }
        updateNowPlaying()
    }
    func stop() {
        player?.pause(); player = nil; tapContext.analyzer.reset(); currentArtwork = nil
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
                        urlString: parts[1], userAgent: parts[2], title: parts[3], artist: parts[4],
                        durationSec: Double(parts[5]) ?? 0.0, artworkUrl: artworkUrl
                    )
                }
            } else if trimmed == "PLAY" { engine.play() }
            else if trimmed == "PAUSE" { engine.pause() }
            else if trimmed == "STOP" { engine.stop() }
            else if trimmed.hasPrefix("SEEK\t") { if let ms = Int64(trimmed.dropFirst(5)) { engine.seek(ms: ms) } }
            else if trimmed.hasPrefix("VOLUME\t") { if let vol = Float(trimmed.dropFirst(7)) { engine.setVolume(vol) } }
            else if trimmed.hasPrefix("RATE\t") { if let r = Float(trimmed.dropFirst(5)) { engine.setRate(r) } }
            else if trimmed.hasPrefix("EQ\t") {
                // Format: EQ\t1\t0,0,0,0,0,0,0,0,0,0 (10 ISO bands)
                let parts = trimmed.components(separatedBy: "\t")
                if parts.count >= 3 {
                    let on = parts[1] == "1"
                    let gains = parts[2].split(separator: ",").compactMap { Double($0) }
                    engine.setEqualizer(enabled: on, gains: gains)
                }
            } else if trimmed.hasPrefix("FX\t") {
                // Format: FX\tbass\tspatial\treverb\teightD\tloudness
                let parts = trimmed.components(separatedBy: "\t")
                if parts.count >= 6 {
                    engine.setStudioFx(
                        bass: Double(parts[1]) ?? 0.0,
                        spatial: Double(parts[2]) ?? 0.0,
                        reverb: Double(parts[3]) ?? 0.0,
                        eightD: parts[4] == "1",
                        loudness: parts[5] == "1"
                    )
                }
            } else if trimmed == "QUIT" { engine.stop(); exit(0) }
        }
    }
    DispatchQueue.main.async { engine.stop(); exit(0) }
}

RunLoop.main.run()
