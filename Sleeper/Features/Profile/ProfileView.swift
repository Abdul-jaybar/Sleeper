import Charts
import SwiftData
import SwiftUI

struct ProfileView: View {
    @Query(filter: #Predicate<SleepSession> { $0.end != nil }, sort: \SleepSession.start, order: .reverse)
    private var sessions: [SleepSession]
    @AppStorage(Pref.displayName) private var displayName = ""
    @AppStorage(Pref.sleepGoalHours) private var goalHours = 8.0
    @State private var open: SleepSession?
    @State private var showSettings = false

    var body: some View {
        NavigationStack {
            ZStack {
                NightBackground()
                ScrollView {
                    VStack(spacing: 18) {
                        header.riseIn(0)
                        if sessions.isEmpty {
                            emptyState.riseIn(1)
                        } else {
                            weekCard.riseIn(1)
                            totals.riseIn(2)
                            HeatmapCard(sessions: sessions, goalHours: goalHours).riseIn(3)
                            nightsList.riseIn(4)
                        }
                    }
                    .padding(.horizontal, 20)
                    .padding(.bottom, 30)
                }
                .scrollIndicators(.hidden)
            }
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button { showSettings = true } label: { Image(systemName: "gearshape.fill") }.tint(.white)
                }
            }
            .sheet(item: $open) { SessionSummaryView(session: $0, isMorning: false) }
            .sheet(isPresented: $showSettings) { SettingsView() }
        }
    }

    private var header: some View {
        HStack(spacing: 16) {
            AvatarView(name: displayName.isEmpty ? "Me" : displayName, size: 64)
            VStack(alignment: .leading, spacing: 4) {
                Text(displayName.isEmpty ? "You" : displayName).font(.display(26))
                let streak = SleepScorer.streak(sessions, goalHours: goalHours)
                Label(streak > 0 ? "\(streak) night streak" : "Start a streak tonight", systemImage: "flame.fill")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(streak > 0 ? Theme.dawn : Theme.secondaryText)
            }
            Spacer()
        }
        .padding(.top, 10)
    }

    private var emptyState: some View {
        GlassCard {
            VStack(spacing: 12) {
                Image(systemName: "moon.stars.fill").font(.system(size: 44)).foregroundStyle(Theme.moon)
                    .symbolEffect(.breathe, options: .repeating)
                Text("Your nights will show up here").font(.headline)
                Text("Start a night from the Tonight tab. In the morning you'll get your score, your timelapse and your streak.")
                    .font(.subheadline).foregroundStyle(Theme.secondaryText).multilineTextAlignment(.center)
            }
            .frame(maxWidth: .infinity)
            .padding(.vertical, 20)
        }
    }

    // MARK: Week

    private struct Day: Identifiable {
        let id: Date
        let hours: Double
    }

    private var lastSevenDays: [Day] {
        let cal = Calendar.current
        let today = cal.startOfDay(for: .now)
        return (0..<7).reversed().map { offset in
            let day = cal.date(byAdding: .day, value: -offset, to: today)!
            let hours = sessions.filter { cal.isDate($0.end ?? $0.start, inSameDayAs: day) }
                .reduce(0) { $0 + $1.duration / 3600 }
            return Day(id: day, hours: hours)
        }
    }

    private var weekCard: some View {
        GlassCard {
            VStack(alignment: .leading, spacing: 12) {
                let days = lastSevenDays
                let average = days.filter { $0.hours > 0 }.map(\.hours)
                HStack(alignment: .firstTextBaseline) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("Last 7 days").font(.caption.weight(.semibold)).foregroundStyle(Theme.secondaryText)
                        Text(average.isEmpty ? "–" : (average.reduce(0, +) / Double(average.count) * 3600).sleepText)
                            .font(.display(28, weight: .semibold))
                        Text("average a night").font(.caption).foregroundStyle(Theme.secondaryText)
                    }
                    Spacer()
                }
                Chart {
                    ForEach(days) { day in
                        BarMark(x: .value("Day", day.id, unit: .day), y: .value("Hours", day.hours))
                            .foregroundStyle(day.hours >= goalHours ? Theme.mint.gradient : Theme.dusk.gradient)
                            .clipShape(RoundedRectangle(cornerRadius: 6))
                    }
                    RuleMark(y: .value("Goal", goalHours))
                        .foregroundStyle(Theme.dawn.opacity(0.7))
                        .lineStyle(StrokeStyle(lineWidth: 1.5, dash: [4, 4]))
                        .annotation(position: .top, alignment: .trailing) {
                            Text("goal").font(.caption2).foregroundStyle(Theme.dawn)
                        }
                }
                .chartXAxis {
                    AxisMarks(values: .stride(by: .day)) { _ in
                        AxisValueLabel(format: .dateTime.weekday(.narrow))
                    }
                }
                .chartYAxis { AxisMarks(position: .leading, values: [0, 4, 8, 12]) }
                .frame(height: 170)
            }
        }
    }

    private var totals: some View {
        let total = sessions.reduce(0) { $0 + $1.duration }
        let best = sessions.max { $0.duration < $1.duration }
        let avgScore = sessions.prefix(30).map(\.score).reduce(0, +) / max(1, min(30, sessions.count))
        let snore = sessions.prefix(30).reduce(0) { $0 + $1.snoreDuration }
        return LazyVGrid(columns: [GridItem(.flexible(), spacing: 12), GridItem(.flexible(), spacing: 12)], spacing: 12) {
            StatTile(title: "Total sleep tracked", value: "\(Int(total / 3600))h", icon: "bed.double.fill", tint: Theme.dusk)
            StatTile(title: "Longest night", value: best?.duration.sleepText ?? "–", icon: "trophy.fill", tint: Theme.dawn)
            StatTile(title: "Average score", value: "\(avgScore)", icon: "gauge.with.dots.needle.67percent", tint: Theme.mint)
            StatTile(title: "Snoring, last 30 nights", value: snore.sleepText, icon: "waveform", tint: Theme.ember)
        }
    }

    private var nightsList: some View {
        VStack(spacing: 10) {
            SectionTitle(text: "Nights")
            ForEach(sessions.prefix(30)) { session in
                Button { open = session } label: {
                    HStack(spacing: 14) {
                        Image(systemName: session.mode == .timelapse && session.timelapseURL != nil ? "video.fill" : "moon.fill")
                            .foregroundStyle(Theme.dusk)
                            .frame(width: 34, height: 34)
                            .background(Theme.dusk.opacity(0.15), in: Circle())
                        VStack(alignment: .leading, spacing: 2) {
                            Text(session.start.formatted(.dateTime.weekday(.abbreviated).month().day()))
                                .font(.subheadline.weight(.semibold))
                            Text("\(session.start.clockText) → \((session.end ?? .now).clockText)")
                                .font(.caption.monospacedDigit()).foregroundStyle(Theme.secondaryText)
                        }
                        Spacer()
                        Text(session.duration.sleepText).font(.headline.monospacedDigit())
                        Text("\(session.score)")
                            .font(.caption.weight(.bold))
                            .frame(width: 34, height: 24)
                            .background(Theme.scoreColor(session.score).opacity(0.2), in: Capsule())
                            .foregroundStyle(Theme.scoreColor(session.score))
                    }
                    .padding(12)
                    .background(Theme.card, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                }
                .buttonStyle(SquishStyle())
                .foregroundStyle(.white)
            }
        }
    }
}

/// Twelve weeks of nights as a grid, brighter for longer sleep.
struct HeatmapCard: View {
    let sessions: [SleepSession]
    let goalHours: Double

    var body: some View {
        let cal = Calendar.current
        let today = cal.startOfDay(for: .now)
        let weeks = 12
        var hoursByDay: [Date: Double] = [:]
        for s in sessions { hoursByDay[cal.startOfDay(for: s.end ?? s.start), default: 0] += s.duration / 3600 }
        let weekday = cal.component(.weekday, from: today) - 1
        let start = cal.date(byAdding: .day, value: -(weeks - 1) * 7 - weekday, to: today)!

        return GlassCard {
            VStack(alignment: .leading, spacing: 12) {
                Text("Sleep map").font(.headline)
                HStack(spacing: 4) {
                    ForEach(0..<weeks, id: \.self) { week in
                        VStack(spacing: 4) {
                            ForEach(0..<7, id: \.self) { day in
                                let date = cal.date(byAdding: .day, value: week * 7 + day, to: start)!
                                let hours = hoursByDay[date] ?? 0
                                RoundedRectangle(cornerRadius: 4, style: .continuous)
                                    .fill(color(hours: hours, future: date > today))
                                    .aspectRatio(1, contentMode: .fit)
                            }
                        }
                    }
                }
                HStack(spacing: 6) {
                    Text("Less").font(.caption2).foregroundStyle(Theme.secondaryText)
                    ForEach([0.0, 3, 5.5, 7, 9], id: \.self) { h in
                        RoundedRectangle(cornerRadius: 3).fill(color(hours: h, future: false)).frame(width: 12, height: 12)
                    }
                    Text("More").font(.caption2).foregroundStyle(Theme.secondaryText)
                }
            }
        }
    }

    private func color(hours: Double, future: Bool) -> Color {
        if future { return .clear }
        if hours <= 0 { return .white.opacity(0.06) }
        let t = min(1, hours / max(goalHours, 1))
        return Theme.dusk.opacity(0.25 + 0.55 * t).mix(with: Theme.mint, by: t > 0.99 ? 0.6 : 0)
    }
}
