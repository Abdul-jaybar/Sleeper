import AVFoundation

/// Every sound in Sleeper is synthesised live, so there are no audio files to license
/// and wake sounds can swell in smoothly from silence.
final class ToneEngine {
    enum Voice { case dawnChorus, warmChords, ocean, chimes, brown, rain }

    private let engine = AVAudioEngine()
    private let synth = Synth()
    private var node: AVAudioSourceNode?
    private var stopWork: DispatchWorkItem?
    /// True from `play` until a fade-out or `stop` finishes. Used to restart after a phone call.
    private(set) var shouldBePlaying = false

    var isPlaying: Bool { engine.isRunning }

    /// Starts the engine again if something (a call, Siri, a route change) stopped it mid-sound.
    func resumeIfNeeded() {
        guard shouldBePlaying, node != nil, !engine.isRunning else { return }
        engine.prepare()
        try? engine.start()
    }

    func play(_ voice: Voice, fadeIn seconds: Double, volume: Float) {
        stopWork?.cancel()
        let format = AVAudioFormat(standardFormatWithSampleRate: 44_100, channels: 1)!
        synth.sampleRate = format.sampleRate
        synth.voice = voice
        if node == nil {
            let synth = self.synth
            let node = AVAudioSourceNode(format: format) { _, _, frameCount, audioBufferList -> OSStatus in
                let buffers = UnsafeMutableAudioBufferListPointer(audioBufferList)
                for frame in 0..<Int(frameCount) {
                    let value = synth.next()
                    for buffer in buffers {
                        let samples = UnsafeMutableBufferPointer<Float>(buffer)
                        samples[frame] = value
                    }
                }
                return noErr
            }
            engine.attach(node)
            engine.connect(node, to: engine.mainMixerNode, format: format)
            self.node = node
        }
        synth.ramp(to: volume, over: seconds)
        shouldBePlaying = true
        if !engine.isRunning {
            engine.prepare()
            try? engine.start()
        }
    }

    func fadeOut(_ seconds: Double) {
        synth.ramp(to: 0, over: seconds)
        let work = DispatchWorkItem { [weak self] in
            self?.shouldBePlaying = false
            self?.engine.stop()
        }
        stopWork = work
        DispatchQueue.main.asyncAfter(deadline: .now() + seconds + 0.2, execute: work)
    }

    func stop() {
        stopWork?.cancel()
        shouldBePlaying = false
        synth.ramp(to: 0, over: 0)
        engine.stop()
    }
}

extension ToneEngine.Voice {
    init(_ wake: WakeSound) {
        switch wake {
        case .dawnChorus: self = .dawnChorus
        case .softPiano: self = .warmChords
        case .oceanSwell: self = .ocean
        case .chimes: self = .chimes
        }
    }

    init?(_ sleep: SleepSound) {
        switch sleep {
        case .off: return nil
        case .brownNoise: self = .brown
        case .rain: self = .rain
        case .ocean: self = .ocean
        }
    }
}

/// A tiny sample-by-sample synthesiser. Runs on the audio thread.
final class Synth {
    var voice: ToneEngine.Voice = .warmChords
    var sampleRate: Double = 44_100

    private var gain: Float = 0
    private var target: Float = 0
    private var step: Float = 0
    private var time: Double = 0
    private var nextEvent: Double = 0
    private var chordIndex = 0
    private var trillLeft = 0

    private var brownState: Float = 0
    private var pink: [Float] = [0, 0, 0, 0, 0, 0, 0]
    private var lowpass: Float = 0

    private struct Note {
        var frequency: Double
        var sweep: Double
        var phase: Double = 0
        var age: Double = 0
        var attack: Double
        var decay: Double
        var amplitude: Double
        var partials: [(ratio: Double, level: Double)]
    }
    private var notes: [Note] = []

    func ramp(to value: Float, over seconds: Double) {
        target = value
        let samples = Float(max(seconds, 0.01) * sampleRate)
        step = abs(value - gain) / samples
        if seconds <= 0 { gain = value }
    }

    func next() -> Float {
        if gain < target { gain = min(target, gain + step) } else if gain > target { gain = max(target, gain - step) }
        let dt = 1 / sampleRate
        time += dt
        if time >= nextEvent { spawn() }

        var out = 0.0
        var index = 0
        while index < notes.count {
            var note = notes[index]
            let attack = min(1, note.age / note.attack)
            let envelope = note.amplitude * attack * exp(-note.age / note.decay)
            var value = 0.0
            for partial in note.partials {
                value += partial.level * sin(2 * .pi * note.phase * partial.ratio)
            }
            out += value * envelope
            note.phase += note.frequency * dt
            note.frequency = max(200, note.frequency + note.sweep * dt)
            note.age += dt
            if note.age > note.decay * 7 {
                notes.remove(at: index)
            } else {
                notes[index] = note
                index += 1
            }
        }

        switch voice {
        case .brown:
            out += Double(brownNoise()) * 0.9
        case .ocean:
            let swell = 0.35 + 0.65 * pow(0.5 + 0.5 * sin(2 * .pi * 0.085 * time), 2)
            lowpass += (brownNoise() - lowpass) * 0.08
            out += Double(lowpass) * 2.2 * swell
        case .rain:
            out += Double(pinkNoise()) * 0.35
        case .dawnChorus:
            out += Double(brownNoise()) * 0.06
        case .warmChords, .chimes:
            break
        }
        return Float(tanh(out)) * gain
    }

    private func spawn() {
        if notes.count > 24 { notes.removeFirst() }
        switch voice {
        case .warmChords:
            let chord: [Double] = [130.81, 196.00, 246.94, 293.66, 329.63, 392.00, 329.63, 246.94]
            let frequency = chord[chordIndex % chord.count]
            chordIndex += 1
            notes.append(Note(frequency: frequency, sweep: 0, attack: 0.03, decay: 1.6, amplitude: 0.28,
                              partials: [(1, 1), (2, 0.35), (3, 0.12), (4, 0.05)]))
            nextEvent = time + 0.55
        case .chimes:
            let scale: [Double] = [1046.5, 1174.7, 1318.5, 1568.0, 1760.0, 2093.0]
            notes.append(Note(frequency: scale.randomElement()!, sweep: 0, attack: 0.004, decay: 1.4,
                              amplitude: 0.16, partials: [(1, 1), (2.76, 0.4), (5.4, 0.18)]))
            nextEvent = time + Double.random(in: 0.5...2.0)
        case .dawnChorus:
            let base = Double.random(in: 2600...4400)
            notes.append(Note(frequency: base, sweep: Double.random(in: -9000...9000), attack: 0.006,
                              decay: Double.random(in: 0.025...0.06), amplitude: 0.2, partials: [(1, 1), (2, 0.1)]))
            if trillLeft > 0 {
                trillLeft -= 1
                nextEvent = time + Double.random(in: 0.07...0.12)
            } else {
                trillLeft = Int.random(in: 0...5)
                nextEvent = time + Double.random(in: 0.4...2.2)
            }
        case .rain:
            notes.append(Note(frequency: Double.random(in: 1800...5000), sweep: -3000, attack: 0.001, decay: 0.008,
                              amplitude: 0.08, partials: [(1, 1)]))
            nextEvent = time + Double.random(in: 0.01...0.12)
        case .brown, .ocean:
            nextEvent = time + 10
        }
    }

    private func brownNoise() -> Float {
        brownState = (brownState + 0.02 * Float.random(in: -1...1)) / 1.02
        return brownState * 3.5
    }

    private func pinkNoise() -> Float {
        let white = Float.random(in: -1...1)
        pink[0] = 0.99886 * pink[0] + white * 0.0555179
        pink[1] = 0.99332 * pink[1] + white * 0.0750759
        pink[2] = 0.96900 * pink[2] + white * 0.1538520
        pink[3] = 0.86650 * pink[3] + white * 0.3104856
        pink[4] = 0.55000 * pink[4] + white * 0.5329522
        pink[5] = -0.7616 * pink[5] - white * 0.0168980
        let value = pink[0] + pink[1] + pink[2] + pink[3] + pink[4] + pink[5] + pink[6] + white * 0.5362
        pink[6] = white * 0.115926
        return value * 0.11
    }
}
