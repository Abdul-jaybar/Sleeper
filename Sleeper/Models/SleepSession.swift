import Foundation
import SwiftData

/// One night of sleep. Stored only on the device with SwiftData.
@Model
final class SleepSession {
    var id: UUID
    var start: Date
    var end: Date?
    var alarmTime: Date?
    /// "timelapse" or "anonymous"
    var modeRaw: String
    var timelapseFileName: String?
    /// One value per minute, 0...1. Combined camera and phone movement.
    var movementByMinute: [Double]
    /// One value per minute, 0...1. Average loudness.
    var noiseByMinute: [Double]
    /// Minute indices where snoring was heard.
    var snoreMinutes: [Int]
    /// Count of loud, sudden sounds.
    var disturbances: Int
    var score: Int
    /// 1...5, how the person felt when they woke up.
    var mood: Int
    var sharedToFeed: Bool
    var wokeBySmartAlarm: Bool

    init(start: Date = .now, mode: SessionMode, alarmTime: Date?) {
        self.id = UUID()
        self.start = start
        self.end = nil
        self.alarmTime = alarmTime
        self.modeRaw = mode.rawValue
        self.timelapseFileName = nil
        self.movementByMinute = []
        self.noiseByMinute = []
        self.snoreMinutes = []
        self.disturbances = 0
        self.score = 0
        self.mood = 0
        self.sharedToFeed = false
        self.wokeBySmartAlarm = false
    }

    var mode: SessionMode { SessionMode(rawValue: modeRaw) ?? .anonymous }

    var duration: TimeInterval { (end ?? .now).timeIntervalSince(start) }

    var snoreDuration: TimeInterval { TimeInterval(snoreMinutes.count * 60) }

    var timelapseURL: URL? {
        guard let timelapseFileName else { return nil }
        let url = FileStore.timelapseFolder.appendingPathComponent(timelapseFileName)
        return FileManager.default.fileExists(atPath: url.path) ? url : nil
    }

    /// Let nights be posted again after they leave the friends feed. Without an id, all of them.
    @MainActor
    static func markUnposted(_ id: UUID? = nil, in context: ModelContext) {
        let posted = (try? context.fetch(FetchDescriptor<SleepSession>())) ?? []
        for session in posted where session.sharedToFeed && (id == nil || session.id == id) { session.sharedToFeed = false }
        try? context.save()
    }

    /// Minutes grouped into estimated phases. Estimated from movement and sound only.
    var phases: PhaseBreakdown { PhaseBreakdown(movement: movementByMinute, noise: noiseByMinute) }
}

enum SessionMode: String, CaseIterable, Identifiable {
    case timelapse, anonymous
    var id: String { rawValue }
    var title: String { self == .timelapse ? "Timelapse" : "Anonymous" }
    var subtitle: String {
        self == .timelapse ? "Film your night, share the flex" : "No camera. Just the numbers"
    }
    var icon: String { self == .timelapse ? "video.fill" : "eye.slash.fill" }
}

/// Rough phases from movement and sound. These are estimates, not medical sleep stages.
struct PhaseBreakdown {
    var still = 0
    var light = 0
    var restless = 0

    init(movement: [Double], noise: [Double]) {
        for i in 0..<max(movement.count, noise.count) {
            let m = i < movement.count ? movement[i] : 0
            let n = i < noise.count ? noise[i] : 0
            let level = max(m, n * 0.6)
            switch level {
            case ..<0.08: still += 1
            case ..<0.3: light += 1
            default: restless += 1
            }
        }
    }

    var total: Int { max(still + light + restless, 1) }
    func fraction(_ value: Int) -> Double { Double(value) / Double(total) }
}

enum FileStore {
    static var timelapseFolder: URL {
        let url = URL.documentsDirectory.appendingPathComponent("Timelapses", isDirectory: true)
        try? FileManager.default.createDirectory(at: url, withIntermediateDirectories: true)
        return url
    }

    static func deleteAllTimelapses() {
        try? FileManager.default.removeItem(at: timelapseFolder)
    }
}
