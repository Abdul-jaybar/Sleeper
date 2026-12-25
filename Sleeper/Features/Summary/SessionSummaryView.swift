import Charts
import SwiftData
import SwiftUI

/// The morning report for one night, and the place to share it.
struct SessionSummaryView: View {
    @Bindable var session: SleepSession
    let isMorning: Bool

    @EnvironmentObject private var social: SocialService
    @Environment(\.dismiss) private var dismiss
    @Environment(\.modelContext) private var context
    @AppStorage(Pref.displayName) private var displayName = ""
    @AppStorage(Pref.sleepGoalHours) private var goalHours = 8.0
    @Query(sort: \SleepSession.start, order: .reverse) private var allSessions: [SleepSession]

    @State private var revealed = false
    @State private var showPost = false
    @State private var confirmDelete = false

    private var breakdown: SleepScorer.Breakdown {
        SleepScorer.breakdown(for: session, goalHours: goalHours, previous: allSessions)
    }

    var body: some View {
        NavigationStack {
            ZStack {
                NightBackground(glow: isMorning ? Theme.dawn : Theme.dusk)
                ScrollView {
                    VStack(spacing: 18) {
                        hero.riseIn(0)
                        if let url = session.timelapseURL {
                            TimelapseCard(url: url).riseIn(1)
                        }
                        scoreCard.riseIn(2)
                        chartCard.riseIn(3)
                        statsGrid.riseIn(4)
                        moodCard.riseIn(5)
                        shareCard.riseIn(6)
                        if !isMorning {
                            Button(role: .destructive) { confirmDelete = true } label: {
                                Label("Delete this night", systemImage: "trash")
                                    .font(.subheadline.weight(.semibold))
                            }
                            .padding(.top, 6)
                        }
                        Color.clear.frame(height: 30)
                    }
                    .padding(.horizontal, 20)
                }
                .scrollIndicators(.hidden)
            }
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button(isMorning ? "Done" : "Close") { dismiss() }.fontWeight(.semibold)
                }
            }
            .sheet(isPresented: $showPost) {
                PostSheet(session: session)
                    .presentationDetents([.medium, .large])
            }
            .confirmationDialog("Delete this night?", isPresented: $confirmDelete, titleVisibility: .visible) {
                Button("Delete night and video", role: .destructive) {
                    if session.sharedToFeed {
                        let id = session.id
                        Task { try? await social.deleteNight(id) }
                    }
                    if let url = session.timelapseURL { try? FileManager.default.removeItem(at: url) }
                    context.delete(session)
                    try? context.save()
                    dismiss()
                }
            } message: {
                Text("The score, sounds and timelapse for this night are removed from your iPhone.")
            }
        }
    }

    // MARK: Hero

    private var hero: some View {
        VStack(spacing: 6) {
            Text(isMorning ? "Good morning" : session.start.formatted(.dateTime.weekday(.wide).month().day()))
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(Theme.secondaryText)
            Text(session.duration.sleepText)
                .font(.clock(72, weight: .semibold))
                .foregroundStyle(LinearGradient(colors: [.white, Theme.moon, Theme.dawn], startPoint: .top, endPoint: .bottom))
                .scaleEffect(revealed ? 1 : 0.7)
                .opacity(revealed ? 1 : 0)
            Text("\(session.start.clockText)  →  \((session.end ?? .now).clockText)")
                .font(.callout.weight(.medium).monospacedDigit())
                .foregroundStyle(Theme.secondaryText)
            Text(verdict)
                .font(.headline)
                .padding(.horizontal, 14).padding(.vertical, 7)
                .background(Theme.scoreColor(session.score).opacity(0.16), in: Capsule())
                .foregroundStyle(Theme.scoreColor(session.score))
                .padding(.top, 6)
        }
        .padding(.top, 20)
        .onAppear {
            withAnimation(.spring(response: 0.9, dampingFraction: 0.7).delay(0.1)) { revealed = true }
            if isMorning { DispatchQueue.main.asyncAfter(deadline: .now() + 0.4) { Haptics.shared.success() } }
        }
    }

    private var verdict: String {
        let hours = session.duration / 3600
        switch hours {
        case 9...: return "Hibernation mode 🐻"
        case 8..<9: return "Fully charged"
        case 7..<8: return "Solid night"
        case 5..<7: return "Running on fumes"
        case 2..<5: return "Survival mode"
        default: return "Was that a nap?"
        }
    }

    // MARK: Score

    private var scoreCard: some View {
        GlassCard {
            HStack(spacing: 22) {
                ScoreRing(score: session.score).frame(width: 118, height: 118)
                VStack(alignment: .leading, spacing: 10) {
                    ScoreBar(title: "Length", value: breakdown.duration, max: 50, color: Theme.dawn)
                    ScoreBar(title: "Calm", value: breakdown.calm, max: 25, color: Theme.dusk)
                    ScoreBar(title: "Quiet", value: breakdown.quiet, max: 15, color: Theme.mint)
                    ScoreBar(title: "Routine", value: breakdown.steady, max: 10, color: Theme.moon)
                }
            }
        }
    }

    // MARK: Chart

    private struct Point: Identifiable {
        let id: Int
        let time: Date
        let movement: Double
        let noise: Double
    }

    private var points: [Point] {
        let count = max(session.movementByMinute.count, session.noiseByMinute.count)
        // Average into 5-minute buckets so the chart reads cleanly.
        let bucket = 5
        return stride(from: 0, to: count, by: bucket).map { start in
            let end = min(count, start + bucket)
            let m = (start..<end).map { $0 < session.movementByMinute.count ? session.movementByMinute[$0] : 0 }
            let n = (start..<end).map { $0 < session.noiseByMinute.count ? session.noiseByMinute[$0] : 0 }
            return Point(id: start, time: session.start.addingTimeInterval(TimeInterval(start * 60)),
                         movement: m.reduce(0, +) / Double(m.count), noise: n.reduce(0, +) / Double(n.count))
        }
    }

    private var chartCard: some View {
        GlassCard {
            VStack(alignment: .leading, spacing: 14) {
                HStack {
                    Text("Your night").font(.headline)
                    Spacer()
                    Legend(color: Theme.dusk, text: "Movement")
                    Legend(color: Theme.dawn, text: "Sound")
                    Legend(color: Theme.ember, text: "Snore")
                }
                if points.count < 2 {
                    Text("Sleep a little longer to see your night drawn here.")
                        .font(.footnote).foregroundStyle(Theme.secondaryText)
                        .frame(maxWidth: .infinity, minHeight: 120)
                } else {
                    Chart {
                        ForEach(points) { p in
                            AreaMark(x: .value("Time", p.time), y: .value("Movement", p.movement))
                                .interpolationMethod(.catmullRom)
                                .foregroundStyle(LinearGradient(colors: [Theme.dusk.opacity(0.7), Theme.dusk.opacity(0.05)], startPoint: .top, endPoint: .bottom))
                            LineMark(x: .value("Time", p.time), y: .value("Sound", p.noise), series: .value("s", "n"))
                                .interpolationMethod(.catmullRom)
                                .foregroundStyle(Theme.dawn)
                                .lineStyle(StrokeStyle(lineWidth: 2))
                        }
                        ForEach(session.snoreMinutes, id: \.self) { minute in
                            PointMark(x: .value("Time", session.start.addingTimeInterval(TimeInterval(minute * 60))), y: .value("Snore", 0.95))
                                .symbolSize(18)
                                .foregroundStyle(Theme.ember)
                        }
                    }
                    .chartYScale(domain: 0...1)
                    .chartYAxis(.hidden)
                    .chartXAxis {
                        AxisMarks(values: .stride(by: .hour, count: 2)) { _ in
                            AxisValueLabel(format: .dateTime.hour())
                        }
                    }
                    .frame(height: 150)
                }
                PhaseStrip(phases: session.phases)
                Text("Phases are estimated from movement and sound. They are not medical sleep stages.")
                    .font(.caption2).foregroundStyle(Theme.secondaryText)
            }
        }
    }

    // MARK: Stats

    private var statsGrid: some View {
        LazyVGrid(columns: [GridItem(.flexible(), spacing: 12), GridItem(.flexible(), spacing: 12)], spacing: 12) {
            StatTile(title: "Snoring", value: session.snoreDuration.sleepText, icon: "waveform", tint: Theme.ember)
            StatTile(title: "Loud sounds", value: "\(session.disturbances)", icon: "speaker.wave.3.fill", tint: Theme.dawn)
            StatTile(title: "Still sleep", value: "\(Int(session.phases.fraction(session.phases.still) * 100))%", icon: "moon.fill", tint: Theme.dusk)
            StatTile(title: session.wokeBySmartAlarm ? "Smart wake" : "Alarm", value: session.alarmTime?.clockText ?? "None",
                     icon: session.wokeBySmartAlarm ? "sparkles" : "alarm.fill", tint: Theme.mint)
        }
    }

    // MARK: Mood

    private var moodCard: some View {
        GlassCard {
            VStack(alignment: .leading, spacing: 12) {
                Text("How do you feel?").font(.headline)
                HStack {
                    ForEach(1...5, id: \.self) { value in
                        let emoji = ["😵", "🥱", "🙂", "😌", "🤩"][value - 1]
                        Button {
                            Haptics.shared.tap(.medium)
                            withAnimation(.spring(response: 0.35, dampingFraction: 0.5)) { session.mood = value }
                        } label: {
                            Text(emoji)
                                .font(.system(size: 34))
                                .scaleEffect(session.mood == value ? 1.3 : 1)
                                .opacity(session.mood == 0 || session.mood == value ? 1 : 0.4)
                                .frame(maxWidth: .infinity)
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
        }
    }

    // MARK: Share

    private var shareCard: some View {
        VStack(spacing: 12) {
            if FeatureFlags.friendsFeed, social.phase != .off {
                Button {
                    showPost = true
                } label: {
                    Label(session.sharedToFeed ? "Posted to friends" : "Post to friends",
                          systemImage: session.sharedToFeed ? "checkmark.circle.fill" : "paperplane.fill")
                }
                .buttonStyle(GlowButtonStyle())
                .disabled(session.sharedToFeed)
            }

            HStack(spacing: 12) {
                StoryShareButton(session: session, name: displayName)
                if let url = session.timelapseURL {
                    ShareLink(item: url, preview: SharePreview("My night on Sleeper", image: Image(systemName: "moon.stars.fill"))) {
                        Label("Video", systemImage: "film.stack")
                            .frame(maxWidth: .infinity).padding(.vertical, 15)
                            .background(.white.opacity(0.08), in: Capsule())
                    }
                    .buttonStyle(SquishStyle())
                    .foregroundStyle(.white)
                }
            }
            .font(.subheadline.weight(.semibold))
        }
    }
}

// MARK: Pieces

struct ScoreBar: View {
    let title: String
    let value: Int
    let max: Int
    let color: Color
    @State private var shown = false

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack {
                Text(title).font(.caption.weight(.medium)).foregroundStyle(Theme.secondaryText)
                Spacer()
                Text("\(value)/\(max)").font(.caption.monospacedDigit()).foregroundStyle(Theme.secondaryText)
            }
            GeometryReader { geo in
                ZStack(alignment: .leading) {
                    Capsule().fill(.white.opacity(0.08))
                    Capsule().fill(color)
                        .frame(width: shown ? geo.size.width * CGFloat(value) / CGFloat(Swift.max(max, 1)) : 0)
                }
            }
            .frame(height: 6)
        }
        .onAppear { withAnimation(.spring(response: 1, dampingFraction: 0.85).delay(0.3)) { shown = true } }
    }
}

struct Legend: View {
    let color: Color
    let text: String
    var body: some View {
        HStack(spacing: 4) {
            Circle().fill(color).frame(width: 7, height: 7)
            Text(text).font(.caption2).foregroundStyle(Theme.secondaryText)
        }
    }
}

struct PhaseStrip: View {
    let phases: PhaseBreakdown
    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            GeometryReader { geo in
                HStack(spacing: 3) {
                    Capsule().fill(Theme.dusk).frame(width: max(4, geo.size.width * phases.fraction(phases.still) - 3))
                    Capsule().fill(Theme.mint.opacity(0.8)).frame(width: max(4, geo.size.width * phases.fraction(phases.light) - 3))
                    Capsule().fill(Theme.dawn).frame(width: max(4, geo.size.width * phases.fraction(phases.restless) - 3))
                }
            }
            .frame(height: 10)
            HStack {
                Legend(color: Theme.dusk, text: "Still \(TimeInterval(phases.still * 60).sleepText)")
                Spacer()
                Legend(color: Theme.mint, text: "Light \(TimeInterval(phases.light * 60).sleepText)")
                Spacer()
                Legend(color: Theme.dawn, text: "Restless \(TimeInterval(phases.restless * 60).sleepText)")
            }
        }
    }
}

/// Posts the night to the friends feed, with a choice to hide the video.
struct PostSheet: View {
    @Bindable var session: SleepSession
    @EnvironmentObject private var social: SocialService
    @Environment(\.dismiss) private var dismiss
    @AppStorage(Pref.displayName) private var displayName = ""
    @State private var anonymous = false
    @State private var caption = ""
    @State private var posting = false
    @State private var problem: String?

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    TextField("Say something (optional)", text: $caption, axis: .vertical)
                        .lineLimit(1...3)
                }
                Section {
                    Label("Friends see your sleep times, score, snoring minutes and movement chart.", systemImage: "person.2.fill")
                        .font(.footnote)
                }
                Section {
                    Toggle(isOn: $anonymous) {
                        Label("Numbers only", systemImage: "eye.slash.fill")
                    }
                    .disabled(session.timelapseURL == nil)
                } footer: {
                    Text(session.timelapseURL == nil
                         ? "This night has no video."
                         : (anonymous
                            ? "The video is left off your own card too."
                            : "Your card plays the timelapse for you. The video isn't uploaded, so to show a friend, send it with the Video button."))
                }
            }
            .scrollContentBackground(.hidden)
            .background(Theme.night)
            .problemAlert($problem)
            .navigationTitle("Post your night")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
                ToolbarItem(placement: .confirmationAction) {
                    Button("Post") {
                        posting = true
                        Task {
                            let posted = await attempt($problem) {
                                try await social.share(session, name: displayName, anonymous: anonymous, caption: caption)
                            }
                            posting = false
                            guard posted else { return }
                            Haptics.shared.success()
                            dismiss()
                        }
                    }
                    .fontWeight(.semibold)
                    .disabled(posting)
                }
            }
        }
    }
}
