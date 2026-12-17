import AVFoundation
import SwiftUI
import UIKit

/// Watches the battery so the app can celebrate plugging in and warn before a long night unplugged.
@MainActor
final class BatteryMonitor: ObservableObject {
    @Published private(set) var isCharging = false
    @Published private(set) var level: Float = 1
    /// Changes every time a charger is connected, to drive animations.
    @Published private(set) var plugEvent = 0

    private var observers: [NSObjectProtocol] = []

    init() {
        UIDevice.current.isBatteryMonitoringEnabled = true
        read(initial: true)
        let center = NotificationCenter.default
        observers.append(center.addObserver(forName: UIDevice.batteryStateDidChangeNotification, object: nil, queue: .main) { [weak self] _ in
            MainActor.assumeIsolated { self?.read(initial: false) }
        })
        observers.append(center.addObserver(forName: UIDevice.batteryLevelDidChangeNotification, object: nil, queue: .main) { [weak self] _ in
            MainActor.assumeIsolated { self?.read(initial: true) }
        })
    }

    private func read(initial: Bool) {
        let state = UIDevice.current.batteryState
        let charging = state == .charging || state == .full
        level = UIDevice.current.batteryLevel < 0 ? 1 : UIDevice.current.batteryLevel
        if charging && !isCharging && !initial {
            plugEvent += 1
            Haptics.shared.chargerConnected()
        }
        isCharging = charging
    }
}

/// Screen brightness and auto-lock. Sleeper keeps the screen on but almost black overnight.
@MainActor
enum Screen {
    private static var savedBrightness: CGFloat?

    static var brightness: CGFloat {
        get { UIScreen.main.brightness }
        set { UIScreen.main.brightness = min(1, max(0, newValue)) }
    }

    static func beginNight() {
        if savedBrightness == nil { savedBrightness = UIScreen.main.brightness }
        UIApplication.shared.isIdleTimerDisabled = true
    }

    static func endNight() {
        UIApplication.shared.isIdleTimerDisabled = false
        if let savedBrightness { UIScreen.main.brightness = savedBrightness }
        savedBrightness = nil
    }
}

enum AudioSetup {
    static func configureForNight() {
        let session = AVAudioSession.sharedInstance()
        try? session.setCategory(.playAndRecord, mode: .default, options: [.mixWithOthers, .defaultToSpeaker])
        try? session.setActive(true)
    }

    static func release() {
        try? AVAudioSession.sharedInstance().setActive(false, options: .notifyOthersOnDeactivation)
    }

    static var outputVolume: Float { AVAudioSession.sharedInstance().outputVolume }
}

enum Permissions {
    static func camera() async -> Bool {
        switch AVCaptureDevice.authorizationStatus(for: .video) {
        case .authorized: return true
        case .notDetermined: return await AVCaptureDevice.requestAccess(for: .video)
        default: return false
        }
    }

    static func microphone() async -> Bool {
        switch AVAudioApplication.shared.recordPermission {
        case .granted: return true
        case .undetermined: return await AVAudioApplication.requestRecordPermission()
        default: return false
        }
    }
}
