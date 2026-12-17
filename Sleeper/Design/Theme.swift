import SwiftUI

/// Sleeper's visual language: a deep night sky that warms into dawn.
/// Every colour is defined here so the whole app stays consistent.
enum Theme {
    static let ink = Color(red: 0.031, green: 0.035, blue: 0.078)
    static let night = Color(red: 0.067, green: 0.071, blue: 0.157)
    static let twilight = Color(red: 0.180, green: 0.118, blue: 0.361)
    static let moon = Color(red: 0.969, green: 0.941, blue: 0.886)
    static let dawn = Color(red: 1.000, green: 0.640, blue: 0.380)
    static let sunrise = Color(red: 1.000, green: 0.470, blue: 0.300)
    static let dusk = Color(red: 0.560, green: 0.490, blue: 1.000)
    static let ember = Color(red: 1.000, green: 0.160, blue: 0.100)
    static let mint = Color(red: 0.450, green: 0.900, blue: 0.760)
    static let card = Color.white.opacity(0.06)
    static let stroke = Color.white.opacity(0.09)
    static let secondaryText = Color.white.opacity(0.58)

    static let sky = LinearGradient(
        colors: [ink, night, twilight.opacity(0.9)],
        startPoint: .top, endPoint: .bottom)

    static let dawnGradient = LinearGradient(
        colors: [dusk, sunrise, dawn],
        startPoint: .topLeading, endPoint: .bottomTrailing)

    static func scoreColor(_ score: Int) -> Color {
        switch score {
        case 85...: return mint
        case 70..<85: return dawn
        case 50..<70: return sunrise
        default: return ember
        }
    }
}

extension Font {
    /// Big, soft numerals used for clocks and durations.
    static func clock(_ size: CGFloat, weight: Font.Weight = .thin) -> Font {
        .system(size: size, weight: weight, design: .rounded).monospacedDigit()
    }
    static func display(_ size: CGFloat, weight: Font.Weight = .bold) -> Font {
        .system(size: size, weight: weight, design: .rounded)
    }
}

extension TimeInterval {
    /// "7h 42m"
    var sleepText: String {
        let total = Int(self / 60)
        let h = total / 60, m = total % 60
        if h == 0 { return "\(m)m" }
        return m == 0 ? "\(h)h" : "\(h)h \(m)m"
    }
}

extension Date {
    var clockText: String { formatted(date: .omitted, time: .shortened) }
}
