import SwiftData
import SwiftUI

@main
struct SleeperApp: App {
    @StateObject private var night = NightController()
    @StateObject private var social = SocialService()
    @StateObject private var battery = BatteryMonitor()

    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(night)
                .environmentObject(social)
                .environmentObject(battery)
                .preferredColorScheme(.dark)
                .tint(Theme.dawn)
        }
        .modelContainer(for: SleepSession.self)
    }
}
