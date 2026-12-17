import CoreHaptics
import UIKit

/// Central place for every haptic in the app, so they feel deliberate and consistent.
final class Haptics {
    static let shared = Haptics()
    private var engine: CHHapticEngine?

    private init() { prepareEngine() }

    private func prepareEngine() {
        guard CHHapticEngine.capabilitiesForHardware().supportsHaptics else { return }
        do {
            let engine = try CHHapticEngine()
            engine.isAutoShutdownEnabled = true
            engine.resetHandler = { [weak self] in try? self?.engine?.start() }
            try engine.start()
            self.engine = engine
        } catch {
            engine = nil
        }
    }

    func tap(_ style: UIImpactFeedbackGenerator.FeedbackStyle = .light) {
        UIImpactFeedbackGenerator(style: style).impactOccurred()
    }

    func select() { UISelectionFeedbackGenerator().selectionChanged() }

    func success() { UINotificationFeedbackGenerator().notificationOccurred(.success) }

    func warning() { UINotificationFeedbackGenerator().notificationOccurred(.warning) }

    /// A slow "exhale": soft taps that fade, used when a night begins.
    func goodnight() {
        play(events: (0..<5).map { i in
            let t = Double(i) * 0.18
            let intensity = Float(0.7 - Double(i) * 0.12)
            return transient(at: t, intensity: intensity, sharpness: 0.15)
        })
    }

    /// Plugging in the charger: a rising hum that ends in a click, like docking.
    func chargerConnected() {
        var events: [CHHapticEvent] = []
        events.append(CHHapticEvent(
            eventType: .hapticContinuous,
            parameters: [
                CHHapticEventParameter(parameterID: .hapticIntensity, value: 0.35),
                CHHapticEventParameter(parameterID: .hapticSharpness, value: 0.1),
            ],
            relativeTime: 0, duration: 0.45))
        events.append(transient(at: 0.5, intensity: 1.0, sharpness: 0.6))
        events.append(transient(at: 0.62, intensity: 0.5, sharpness: 0.3))
        let curve = CHHapticParameterCurve(
            parameterID: .hapticIntensityControl,
            controlPoints: [
                .init(relativeTime: 0, value: 0.2),
                .init(relativeTime: 0.45, value: 1.0),
            ],
            relativeTime: 0)
        play(events: events, curves: [curve])
    }

    /// Gentle heartbeat used while the alarm rings.
    func wakePulse() {
        play(events: [
            transient(at: 0, intensity: 0.8, sharpness: 0.3),
            transient(at: 0.16, intensity: 0.5, sharpness: 0.2),
        ])
    }

    /// Building ticks while the user holds to end the night.
    func holdTick(progress: Double) {
        play(events: [transient(at: 0, intensity: Float(0.25 + progress * 0.7), sharpness: Float(0.2 + progress * 0.6))])
    }

    private func transient(at time: TimeInterval, intensity: Float, sharpness: Float) -> CHHapticEvent {
        CHHapticEvent(
            eventType: .hapticTransient,
            parameters: [
                CHHapticEventParameter(parameterID: .hapticIntensity, value: intensity),
                CHHapticEventParameter(parameterID: .hapticSharpness, value: sharpness),
            ],
            relativeTime: time)
    }

    private func play(events: [CHHapticEvent], curves: [CHHapticParameterCurve] = []) {
        guard let engine else {
            tap(.soft)
            return
        }
        do {
            try engine.start()
            let pattern = try CHHapticPattern(events: events, parameterCurves: curves)
            let player = try engine.makePlayer(with: pattern)
            try player.start(atTime: CHHapticTimeImmediate)
        } catch {
            tap(.soft)
        }
    }
}
