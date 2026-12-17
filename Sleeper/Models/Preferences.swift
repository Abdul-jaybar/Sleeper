import Foundation

/// Keys and defaults for @AppStorage, so every screen reads the same settings.
enum Pref {
    static let onboarded = "onboarded"
    static let displayName = "displayName"
    static let sleepGoalHours = "sleepGoalHours"          // Double
    static let alarmHour = "alarmHour"                    // Int
    static let alarmMinute = "alarmMinute"                // Int
    static let alarmEnabled = "alarmEnabled"              // Bool
    static let sunriseMinutes = "sunriseMinutes"          // Int
    static let smartWakeMinutes = "smartWakeMinutes"      // Int, 0 = off
    static let wakeSound = "wakeSound"                    // WakeSound raw
    static let sleepSound = "sleepSound"                  // SleepSound raw
    static let sleepSoundMinutes = "sleepSoundMinutes"    // Int
    static let defaultMode = "defaultMode"                // SessionMode raw
    static let redLight = "redLight"                      // Bool
    static let timelapseInterval = "timelapseInterval"    // Double seconds
    static let nightBoost = "nightBoost"                  // Bool
    static let useFrontCamera = "useFrontCamera"          // Bool
    static let snoreDetection = "snoreDetection"          // Bool
}

enum WakeSound: String, CaseIterable, Identifiable {
    case dawnChorus, softPiano, oceanSwell, chimes
    var id: String { rawValue }
    var title: String {
        switch self {
        case .dawnChorus: "Dawn Chorus"
        case .softPiano: "Warm Chords"
        case .oceanSwell: "Ocean Swell"
        case .chimes: "Glass Chimes"
        }
    }
    var icon: String {
        switch self {
        case .dawnChorus: "bird.fill"
        case .softPiano: "pianokeys"
        case .oceanSwell: "water.waves"
        case .chimes: "bell.fill"
        }
    }
}

enum SleepSound: String, CaseIterable, Identifiable {
    case off, brownNoise, rain, ocean
    var id: String { rawValue }
    var title: String {
        switch self {
        case .off: "Off"
        case .brownNoise: "Brown noise"
        case .rain: "Rain"
        case .ocean: "Ocean"
        }
    }
    var icon: String {
        switch self {
        case .off: "speaker.slash.fill"
        case .brownNoise: "waveform"
        case .rain: "cloud.rain.fill"
        case .ocean: "water.waves"
        }
    }
}

extension Date {
    /// The next time the clock shows hour:minute (today if still ahead, otherwise tomorrow).
    static func next(hour: Int, minute: Int, after now: Date = .now) -> Date {
        let cal = Calendar.current
        var comps = cal.dateComponents([.year, .month, .day], from: now)
        comps.hour = hour
        comps.minute = minute
        let today = cal.date(from: comps) ?? now
        return today > now ? today : cal.date(byAdding: .day, value: 1, to: today) ?? today
    }
}
