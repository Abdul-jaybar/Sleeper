import AVFoundation
import SwiftData
import SwiftUI

struct NightConfig {
    var mode: SessionMode
    var alarmTime: Date?
    var sunriseMinutes: Int
    var smartWakeMinutes: Int
    var wakeSound: WakeSound
    var sleepSound: SleepSound
    var sleepSoundMinutes: Int
    var timelapseInterval: TimeInterval
    var nightBoost: Bool
    var frontCamera: Bool
    var snoreDetection: Bool
    var goalHours: Double
}

/// Runs one night from "Start" to "Good morning": camera, microphone, motion,
/// the sunrise screen, the alarm sound and saving the result.
@MainActor
final class NightController: ObservableObject {
    enum Phase: Equatable { case idle, sleeping, sunrise, ringing, saving }

    @Published private(set) var phase: Phase = .idle
    @Published private(set) var sunriseProgress: Double = 0
    @Published private(set) var alarmTime: Date?
    @Published private(set) var startedAt: Date?
    @Published private(set) var snoresTonight = 0
    @Published private(set) var framesSaved = 0
    @Published private(set) var liveLoudness: Double = 0
    @Published private(set) var isFilming = false
    @Published private(set) var isListening = false
    @Published var finishedSession: SleepSession?

    let recorder = TimelapseRecorder()
    private let sound = SoundMonitor()
    private let motion = MotionMonitor()
    private let tone = ToneEngine()

    private var config: NightConfig?
    private var session: SleepSession?
    private var context: ModelContext?
    private var ticker: Timer?
    private var sleepSoundEnds: Date?

    private var minuteStart = Date()
    private var movementSum = 0.0
    private var movementPeak = 0.0
    private var movementCount = 0
    private var noiseSum = 0.0
    private var noiseCount = 0
    private var snoredThisMinute = false
    private var recentMovement: [Double] = []
    private var lastPulse = Date.distantPast
    private var audioObservers: [NSObjectProtocol] = []

    var isActive: Bool { phase != .idle }

    // MARK: Start

    func start(_ config: NightConfig, context: ModelContext) async {
        guard phase == .idle else { return }
        self.config = config
        self.context = context
        let session = SleepSession(mode: config.mode, alarmTime: config.alarmTime)
        context.insert(session)
        try? context.save()
        self.session = session
        startedAt = session.start
        alarmTime = config.alarmTime
        snoresTonight = 0
        framesSaved = 0
        minuteStart = .now
        resetMinute()
        recentMovement = []

        AudioSetup.configureForNight()
        Screen.beginNight()

        if config.mode == .timelapse, await Permissions.camera() {
            do {
                try recorder.configure(front: config.frontCamera)
                recorder.onMovement = { [weak self] value in
                    Task { @MainActor in self?.addMovement(value) }
                }
                recorder.onFrameSaved = { [weak self] count in
                    Task { @MainActor in self?.framesSaved = count }
                }
                recorder.start(interval: config.timelapseInterval, nightBoost: config.nightBoost,
                               fileName: "\(session.id.uuidString).mov")
                isFilming = true
            } catch {
                isFilming = false
            }
        }

        if await Permissions.microphone() {
            sound.onLevel = { [weak self] level in Task { @MainActor in self?.addNoise(level) } }
            sound.onSnore = { [weak self] in Task { @MainActor in self?.snoreHeard() } }
            sound.onDisturbance = { [weak self] in Task { @MainActor in self?.session?.disturbances += 1 } }
            do {
                try sound.start(detectSnoring: config.snoreDetection)
                isListening = true
            } catch {
                isListening = false
            }
        }

        motion.onMovement = { [weak self] value in Task { @MainActor in self?.addMovement(value) } }
        motion.start()

        if let voice = ToneEngine.Voice(config.sleepSound) {
            tone.play(voice, fadeIn: 6, volume: 0.32)
            sleepSoundEnds = Date().addingTimeInterval(TimeInterval(config.sleepSoundMinutes * 60))
        }

        if let alarm = config.alarmTime {
            Task { await BackupAlarm.schedule(at: alarm) }
        }

        ticker = Timer.scheduledTimer(withTimeInterval: 1, repeats: true) { [weak self] _ in
            Task { @MainActor in self?.tick() }
        }
        watchAudioInterruptions()
        Haptics.shared.goodnight()
        withAnimation(.easeInOut(duration: 0.6)) { phase = .sleeping }
    }

    // MARK: Audio interruptions

    /// A phone call, Siri or headphones being unplugged stops audio engines.
    /// For an alarm clock that must never be silent in the morning, so restart them.
    private func watchAudioInterruptions() {
        let center = NotificationCenter.default
        let recover: @Sendable (Notification) -> Void = { [weak self] _ in
            Task { @MainActor in self?.recoverAudio() }
        }
        audioObservers = [
            center.addObserver(forName: AVAudioSession.interruptionNotification, object: nil, queue: .main) { note in
                let raw = note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt
                if raw == AVAudioSession.InterruptionType.ended.rawValue { recover(note) }
            },
            center.addObserver(forName: AVAudioSession.mediaServicesWereResetNotification, object: nil, queue: .main, using: recover),
            center.addObserver(forName: .AVAudioEngineConfigurationChange, object: nil, queue: .main, using: recover),
        ]
    }

    private func stopWatchingAudio() {
        for observer in audioObservers { NotificationCenter.default.removeObserver(observer) }
        audioObservers = []
    }

    private func recoverAudio() {
        guard phase != .idle, phase != .saving else { return }
        AudioSetup.configureForNight()
        if isListening { sound.restartIfNeeded() }
        tone.resumeIfNeeded()
    }

    // MARK: Signals

    private func addMovement(_ value: Double) {
        movementSum += value
        movementPeak = max(movementPeak, value)
        movementCount += 1
        recentMovement.append(value)
        if recentMovement.count > 120 { recentMovement.removeFirst(recentMovement.count - 120) }
    }

    private func addNoise(_ level: Double) {
        liveLoudness = level
        noiseSum += level
        noiseCount += 1
    }

    private func snoreHeard() {
        snoredThisMinute = true
        snoresTonight += 1
    }

    private func resetMinute() {
        movementSum = 0; movementPeak = 0; movementCount = 0
        noiseSum = 0; noiseCount = 0
        snoredThisMinute = false
    }

    private func closeMinute() {
        guard let session else { return }
        let average = movementCount > 0 ? movementSum / Double(movementCount) : 0
        session.movementByMinute.append(min(1, average * 0.6 + movementPeak * 0.4))
        session.noiseByMinute.append(noiseCount > 0 ? noiseSum / Double(noiseCount) : 0)
        if snoredThisMinute { session.snoreMinutes.append(session.movementByMinute.count - 1) }
        resetMinute()
        minuteStart = .now
        if session.movementByMinute.count % 10 == 0 { try? context?.save() }
    }

    // MARK: Clock

    private func tick() {
        let now = Date()
        if now.timeIntervalSince(minuteStart) >= 60 { closeMinute() }

        if let ends = sleepSoundEnds, now >= ends, phase == .sleeping {
            tone.fadeOut(90)
            sleepSoundEnds = nil
        }

        guard let config, let alarm = alarmTime else { return }
        let sunriseLength = TimeInterval(max(config.sunriseMinutes, 0) * 60)
        let sunriseStart = alarm.addingTimeInterval(-sunriseLength)

        switch phase {
        case .sleeping:
            if sunriseLength > 0, now >= sunriseStart {
                if sleepSoundEnds != nil { tone.fadeOut(20); sleepSoundEnds = nil }
                withAnimation(.easeInOut(duration: 2)) { phase = .sunrise }
            } else if now >= alarm {
                ring(smart: false)
            }
            checkSmartWake(now: now, alarm: alarm, config: config)
        case .sunrise:
            let progress = sunriseLength > 0 ? min(1, max(0, now.timeIntervalSince(sunriseStart) / sunriseLength)) : 1
            sunriseProgress = progress
            // Light rises slowly at first, like real dawn.
            Screen.brightness = CGFloat(0.02 + 0.98 * pow(progress, 2.2))
            if now >= alarm { ring(smart: false) } else { checkSmartWake(now: now, alarm: alarm, config: config) }
        case .ringing:
            sunriseProgress = 1
            Screen.brightness = 1
            if now.timeIntervalSince(lastPulse) >= 3 {
                lastPulse = now
                Haptics.shared.wakePulse()
            }
        case .idle, .saving:
            break
        }
    }

    /// Smart wake: inside the window before the alarm, ring when the sleeper is already stirring.
    private func checkSmartWake(now: Date, alarm: Date, config: NightConfig) {
        guard phase != .ringing, config.smartWakeMinutes > 0,
              now >= alarm.addingTimeInterval(-TimeInterval(config.smartWakeMinutes * 60)) else { return }
        let lastTwoMinutes = recentMovement.suffix(120)
        guard lastTwoMinutes.count >= 60 else { return }
        let stirring = lastTwoMinutes.filter { $0 > 0.35 }.count
        if stirring >= 8 { ring(smart: true) }
    }

    private func ring(smart: Bool) {
        guard phase != .ringing, let config else { return }
        session?.wokeBySmartAlarm = smart
        tone.play(ToneEngine.Voice(config.wakeSound), fadeIn: 40, volume: 1)
        withAnimation(.easeInOut(duration: 1.2)) { phase = .ringing }
    }

    // MARK: Actions

    func snooze(minutes: Int = 9) {
        guard phase == .ringing else { return }
        tone.fadeOut(1.5)
        let newAlarm = Date().addingTimeInterval(TimeInterval(minutes * 60))
        alarmTime = newAlarm
        Task { await BackupAlarm.schedule(at: newAlarm) }
        Haptics.shared.tap(.medium)
        let backToSunrise = (config?.sunriseMinutes ?? 0) > 0
        if !backToSunrise { Screen.brightness = 0.02 }
        withAnimation(.easeInOut(duration: 1)) { phase = backToSunrise ? .sunrise : .sleeping }
    }

    /// Ends the night, saves everything and shows the summary.
    func finish() async {
        guard phase != .idle, phase != .saving, let session else { return }
        phase = .saving
        ticker?.invalidate()
        ticker = nil
        stopWatchingAudio()
        tone.fadeOut(1.2)
        sound.stop()
        motion.stop()
        BackupAlarm.cancel()
        if movementCount > 0 || noiseCount > 0 { closeMinute() }
        isListening = false

        session.end = .now
        if isFilming {
            session.timelapseFileName = await recorder.stop()
            isFilming = false
        }
        let previous = (try? context?.fetch(FetchDescriptor<SleepSession>(sortBy: [SortDescriptor(\.start, order: .reverse)]))) ?? []
        session.score = SleepScorer.breakdown(for: session, goalHours: config?.goalHours ?? 8, previous: previous).total
        try? context?.save()

        Screen.endNight()
        AudioSetup.release()
        Haptics.shared.success()
        finishedSession = session
        self.session = nil
        withAnimation(.easeInOut(duration: 0.5)) { phase = .idle }
    }

    /// Nights cut short by a crash or the phone dying are closed at their last saved minute.
    static func recoverUnfinished(in context: ModelContext) {
        let open = (try? context.fetch(FetchDescriptor<SleepSession>(predicate: #Predicate { $0.end == nil }))) ?? []
        for session in open {
            let minutes = max(session.movementByMinute.count, session.noiseByMinute.count)
            if minutes < 5 {
                context.delete(session)
            } else {
                session.end = session.start.addingTimeInterval(TimeInterval(minutes * 60))
                session.score = SleepScorer.breakdown(for: session, goalHours: 8, previous: []).total
            }
        }
        try? context.save()
        BackupAlarm.cancel()
    }
}
