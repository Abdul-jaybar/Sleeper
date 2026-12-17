import AVFoundation
import SoundAnalysis

/// Listens through the microphone. Uses Apple's built-in sound classifier, on the device,
/// to spot snoring. Nothing is recorded or uploaded.
final class SoundMonitor: NSObject, SNResultsObserving {
    /// Once a second: loudness between 0 and 1 (background thread).
    var onLevel: ((Double) -> Void)?
    var onSnore: (() -> Void)?
    var onDisturbance: (() -> Void)?

    private let engine = AVAudioEngine()
    private var analyzer: SNAudioStreamAnalyzer?
    private let analysisQueue = DispatchQueue(label: "app.sleeper.sound", qos: .utility)
    private var levelSum = 0.0
    private var levelCount = 0
    private var lastReport = Date()
    private var baseline = 0.15
    private var lastDisturbance = Date.distantPast
    private var lastSnore = Date.distantPast
    private(set) var isRunning = false

    func start(detectSnoring: Bool) throws {
        guard !isRunning else { return }
        let input = engine.inputNode
        let format = input.outputFormat(forBus: 0)
        guard format.sampleRate > 0 else { throw MonitorError.noMicrophone }

        if detectSnoring {
            let analyzer = SNAudioStreamAnalyzer(format: format)
            let request = try SNClassifySoundRequest(classifierIdentifier: .version1)
            try analyzer.add(request, withObserver: self)
            self.analyzer = analyzer
        }

        input.installTap(onBus: 0, bufferSize: 8192, format: format) { [weak self] buffer, time in
            guard let self else { return }
            self.measure(buffer)
            if let analyzer = self.analyzer {
                self.analysisQueue.async { analyzer.analyze(buffer, atAudioFramePosition: time.sampleTime) }
            }
        }
        engine.prepare()
        try engine.start()
        isRunning = true
    }

    /// Restarts listening after an interruption. Reinstalls the tap because the
    /// microphone's format can change when the audio route changes.
    func restartIfNeeded() {
        guard isRunning, !engine.isRunning else { return }
        let detect = analyzer != nil
        stop()
        try? start(detectSnoring: detect)
    }

    func stop() {
        guard isRunning else { return }
        engine.inputNode.removeTap(onBus: 0)
        engine.stop()
        analyzer?.completeAnalysis()
        analyzer = nil
        isRunning = false
    }

    private func measure(_ buffer: AVAudioPCMBuffer) {
        guard let samples = buffer.floatChannelData?[0] else { return }
        let count = Int(buffer.frameLength)
        guard count > 0 else { return }
        var sum: Float = 0
        for i in 0..<count { sum += samples[i] * samples[i] }
        let rms = sqrt(sum / Float(count))
        let db = 20 * log10(max(rms, 0.000_001))
        let level = Double(min(1, max(0, (db + 65) / 50)))

        levelSum += level
        levelCount += 1
        // Sudden loud sound well above the room's usual level.
        if level > 0.55, level - baseline > 0.3, Date().timeIntervalSince(lastDisturbance) > 20 {
            lastDisturbance = Date()
            onDisturbance?()
        }
        baseline = baseline * 0.995 + level * 0.005

        if Date().timeIntervalSince(lastReport) >= 1 {
            onLevel?(levelSum / Double(max(levelCount, 1)))
            levelSum = 0
            levelCount = 0
            lastReport = Date()
        }
    }

    func request(_ request: SNRequest, didProduce result: SNResult) {
        guard let result = result as? SNClassificationResult,
              let snore = result.classification(forIdentifier: "snoring"),
              snore.confidence > 0.5,
              Date().timeIntervalSince(lastSnore) > 5 else { return }
        lastSnore = Date()
        onSnore?()
    }

    enum MonitorError: Error { case noMicrophone }
}
