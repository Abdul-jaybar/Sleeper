import XCTest
@testable import Sleeper

@MainActor
final class SleepScorerTests: XCTestCase {
    private func night(hours: Double, endingDaysAgo days: Int = 0, movement: [Double] = [], snores: [Int] = [], disturbances: Int = 0) -> SleepSession {
        let end = Calendar.current.date(byAdding: .day, value: -days, to: .now)!
        let session = SleepSession(start: end.addingTimeInterval(-hours * 3600), mode: .anonymous, alarmTime: nil)
        session.end = end
        session.movementByMinute = movement
        session.snoreMinutes = snores
        session.disturbances = disturbances
        return session
    }

    func testAStillFullNightScoresHigherThanAShortRestlessOne() {
        let good = SleepScorer.breakdown(for: night(hours: 8, movement: Array(repeating: 0.02, count: 480)), goalHours: 8, previous: [])
        let bad = SleepScorer.breakdown(for: night(hours: 4, movement: Array(repeating: 0.5, count: 240), snores: Array(0..<120), disturbances: 10), goalHours: 8, previous: [])
        XCTAssertEqual(good.duration, 50)
        XCTAssertGreaterThan(good.total, 85)
        XCTAssertLessThan(bad.total, 35)
        XCTAssertEqual(bad.quiet, 0)
    }

    func testScoresStayInsideTheirLimits() {
        let wild = night(hours: 30, movement: Array(repeating: 9, count: 100), snores: Array(0..<1000), disturbances: 500)
        let score = SleepScorer.breakdown(for: wild, goalHours: 0, previous: [])
        XCTAssertTrue((0...50).contains(score.duration) && (0...25).contains(score.calm) && (0...15).contains(score.quiet) && (0...10).contains(score.steady))
    }

    func testStreakStopsAtTheFirstShortNight() {
        let nights = [night(hours: 8), night(hours: 7, endingDaysAgo: 1), night(hours: 3, endingDaysAgo: 2), night(hours: 9, endingDaysAgo: 3)]
        XCTAssertEqual(SleepScorer.streak(nights, goalHours: 8), 2)
    }

    func testLastNightNotLoggedYetKeepsTheStreak() {
        XCTAssertEqual(SleepScorer.streak([night(hours: 8, endingDaysAgo: 1), night(hours: 8, endingDaysAgo: 2)], goalHours: 8), 2)
    }

    func testWeekHoursLeavesOutOldAndUnfinishedNights() {
        let running = SleepSession(start: .now.addingTimeInterval(-3600), mode: .anonymous, alarmTime: nil)
        let hours = SleepScorer.weekHours([night(hours: 8), night(hours: 6, endingDaysAgo: 3), night(hours: 9, endingDaysAgo: 8), running])
        XCTAssertEqual(hours, 14, accuracy: 0.01)
    }
}
