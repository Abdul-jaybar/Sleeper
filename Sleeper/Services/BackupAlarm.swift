import AlarmKit
import SwiftUI

struct SleeperAlarmMetadata: AlarmMetadata {}

/// A real system alarm, set a couple of minutes after the sunrise alarm.
/// It only rings if Sleeper was closed overnight or nobody stopped the alarm,
/// and it breaks through Silent mode and Focus.
enum BackupAlarm {
    private static let storedID = "backupAlarmID"
    static let delay: TimeInterval = 120

    static func requestAuthorization() async -> Bool {
        let manager = AlarmManager.shared
        switch manager.authorizationState {
        case .authorized:
            return true
        case .denied:
            return false
        default:
            do {
                return try await manager.requestAuthorization() == .authorized
            } catch {
                return false
            }
        }
    }

    static func schedule(at date: Date) async {
        cancel()
        guard await requestAuthorization() else { return }
        let id = UUID()
        let stop = AlarmButton(text: "Stop", textColor: .white, systemImageName: "sunrise.fill")
        let alert = AlarmPresentation.Alert(title: "Rise and shine", stopButton: stop)
        let attributes = AlarmAttributes<SleeperAlarmMetadata>(
            presentation: AlarmPresentation(alert: alert),
            tintColor: Theme.dawn)
        let configuration = AlarmManager.AlarmConfiguration<SleeperAlarmMetadata>.alarm(
            schedule: .fixed(date.addingTimeInterval(delay)),
            attributes: attributes)
        do {
            _ = try await AlarmManager.shared.schedule(id: id, configuration: configuration)
            UserDefaults.standard.set(id.uuidString, forKey: storedID)
        } catch {
            // Backup is best effort; the in-app sunrise alarm still runs.
        }
    }

    static func cancel() {
        guard let raw = UserDefaults.standard.string(forKey: storedID), let id = UUID(uuidString: raw) else { return }
        try? AlarmManager.shared.cancel(id: id)
        UserDefaults.standard.removeObject(forKey: storedID)
    }
}
