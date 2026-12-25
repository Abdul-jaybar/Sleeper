import SwiftData
import SwiftUI

struct RootView: View {
    @AppStorage(Pref.onboarded) private var onboarded = false
    @EnvironmentObject private var night: NightController
    @EnvironmentObject private var social: SocialService
    @EnvironmentObject private var battery: BatteryMonitor
    @Environment(\.modelContext) private var context
    @AppStorage(Pref.displayName) private var displayName = ""
    @AppStorage(Pref.sleepGoalHours) private var goalHours = 8.0
    @Query(sort: \SleepSession.start, order: .reverse) private var sessions: [SleepSession]
    @State private var tab: AppTab = .tonight
    @State private var summary: SleepSession?

    var body: some View {
        ZStack {
            if onboarded {
                MainTabs(tab: $tab)
                    .transition(.opacity.combined(with: .scale(scale: 1.04)))
            } else {
                OnboardingView()
                    .transition(.opacity)
            }
        }
        .animation(.easeInOut(duration: 0.6), value: onboarded)
        .fullScreenCover(isPresented: Binding(get: { night.isActive }, set: { _ in })) {
            NightModeView()
                .environmentObject(night)
                .environmentObject(battery)
        }
        .fullScreenCover(item: $summary) { session in
            SessionSummaryView(session: session, isMorning: true)
                .environmentObject(social)
        }
        .onChange(of: night.finishedSession?.id) { _, id in
            guard id != nil, let finished = night.finishedSession else { return }
            // Let the night screen fade away before the morning summary rises in.
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.8) {
                summary = finished
                night.finishedSession = nil
            }
        }
        .task(id: shownToFriends) {
            // Wait a moment so typing a name doesn't send every letter.
            try? await Task.sleep(for: .seconds(1))
            guard !Task.isCancelled else { return }
            // Quiet on purpose: the next change sends it again.
            try? await social.update(shownToFriends.stats)
        }
        .onAppear {
            // Never touch tonight's session while a night is running.
            if !night.isActive { NightController.recoverUnfinished(in: context) }
        }
    }
}

private struct ShownToFriends: Equatable {
    var name: String
    var stats: SocialStats
}

private extension RootView {
    var shownToFriends: ShownToFriends {
        ShownToFriends(name: displayName, stats: SocialStats(
            weekHours: SleepScorer.weekHours(sessions),
            streak: SleepScorer.streak(sessions, goalHours: goalHours),
            asleepSince: night.isActive ? night.startedAt : nil))
    }
}

enum AppTab: Hashable { case tonight, friends, you }

struct MainTabs: View {
    @Binding var tab: AppTab

    var body: some View {
        TabView(selection: $tab) {
            Tab("Tonight", systemImage: "moon.stars.fill", value: AppTab.tonight) {
                TonightView()
            }
            if FeatureFlags.friendsFeed {
                Tab("Friends", systemImage: "person.2.fill", value: AppTab.friends) {
                    FeedView()
                }
            }
            Tab("You", systemImage: "chart.bar.fill", value: AppTab.you) {
                ProfileView()
            }
        }
        .sensoryFeedback(.selection, trigger: tab)
    }
}
