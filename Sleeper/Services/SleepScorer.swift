import Foundation

/// Turns a night into a score out of 100. Simple and explainable on purpose.
enum SleepScorer {
    struct Breakdown {
        var duration: Int   // out of 50
        var calm: Int       // out of 25
        var quiet: Int      // out of 15
        var steady: Int     // out of 10
        var total: Int { duration + calm + quiet + steady }
    }

    static func breakdown(for session: SleepSession, goalHours: Double, previous: [SleepSession]) -> Breakdown {
        let hours = session.duration / 3600
        let durationRatio = min(1, hours / max(goalHours, 1))
        let duration = Int((pow(durationRatio, 1.4) * 50).rounded())

        let movement = session.movementByMinute
        let restless = movement.isEmpty ? 0.1 : movement.reduce(0, +) / Double(movement.count)
        let calm = Int(((1 - min(1, restless * 2.5)) * 25).rounded())

        let minutes = max(1, max(movement.count, session.noiseByMinute.count))
        let snoreShare = Double(session.snoreMinutes.count) / Double(minutes)
        let disturbancePenalty = min(0.5, Double(session.disturbances) * 0.04)
        let quiet = Int((max(0, 1 - snoreShare * 2.5 - disturbancePenalty) * 15).rounded())

        // Steady: similar bedtime to recent nights.
        var steady = 7
        let recent = previous.filter { $0.id != session.id && $0.end != nil }.prefix(7)
        if !recent.isEmpty {
            let minutesOfDay: (Date) -> Double = { date in
                let c = Calendar.current.dateComponents([.hour, .minute], from: date)
                var m = Double((c.hour ?? 0) * 60 + (c.minute ?? 0))
                if m < 12 * 60 { m += 24 * 60 }  // treat after-midnight bedtimes as late
                return m
            }
            let average = recent.map { minutesOfDay($0.start) }.reduce(0, +) / Double(recent.count)
            let gap = abs(minutesOfDay(session.start) - average)
            steady = Int((max(0, 1 - gap / 120) * 10).rounded())
        }
        return Breakdown(duration: duration, calm: calm, quiet: quiet, steady: steady)
    }

    /// Hours slept in nights that ended in the last seven days.
    static func weekHours(_ sessions: [SleepSession], now: Date = .now) -> Double {
        let start = now.addingTimeInterval(-7 * 86_400)
        return sessions.filter { ($0.end ?? .distantPast) > start }.map(\.duration).reduce(0, +) / 3600
    }

    /// Consecutive nights, ending last night, that reached at least 85% of the goal.
    static func streak(_ sessions: [SleepSession], goalHours: Double) -> Int {
        let cal = Calendar.current
        let goodDays = Set(sessions.filter { $0.end != nil && $0.duration >= goalHours * 3600 * 0.85 }
            .map { cal.startOfDay(for: $0.end!) })
        var day = cal.startOfDay(for: .now)
        if !goodDays.contains(day) { day = cal.date(byAdding: .day, value: -1, to: day)! }
        var count = 0
        while goodDays.contains(day) {
            count += 1
            day = cal.date(byAdding: .day, value: -1, to: day)!
        }
        return count
    }
}
