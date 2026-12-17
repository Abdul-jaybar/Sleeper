import SwiftData
import SwiftUI

struct SettingsView: View {
    @Environment(\.dismiss) private var dismiss
    @Environment(\.modelContext) private var context
    @AppStorage(Pref.displayName) private var displayName = ""
    @AppStorage(Pref.sleepGoalHours) private var goalHours = 8.0
    @AppStorage(Pref.timelapseInterval) private var interval = 15.0
    @AppStorage(Pref.useFrontCamera) private var frontCamera = true
    @AppStorage(Pref.nightBoost) private var nightBoost = true
    @AppStorage(Pref.snoreDetection) private var snoreDetection = true
    @AppStorage(Pref.redLight) private var redLight = true
    @AppStorage(Pref.onboarded) private var onboarded = true
    @State private var confirmDelete = false

    var body: some View {
        NavigationStack {
            Form {
                Section("You") {
                    TextField("Name friends see", text: $displayName)
                    Stepper(value: $goalHours, in: 5...11, step: 0.5) {
                        HStack {
                            Text("Sleep goal")
                            Spacer()
                            Text((goalHours * 3600).sleepText).foregroundStyle(Theme.secondaryText).monospacedDigit()
                        }
                    }
                }

                Section {
                    Picker("Frame every", selection: $interval) {
                        Text("10 seconds").tag(10.0)
                        Text("15 seconds").tag(15.0)
                        Text("30 seconds").tag(30.0)
                    }
                    Toggle("Front camera", isOn: $frontCamera)
                    Toggle("Night boost", isOn: $nightBoost)
                } header: {
                    Text("Timelapse")
                } footer: {
                    Text("Night boost brightens dark frames. In a fully dark room the video will still be dim; a little light from a hallway or the red clock helps.")
                }

                Section {
                    Toggle("Detect snoring", isOn: $snoreDetection)
                    Toggle("Red clock at night", isOn: $redLight)
                } header: {
                    Text("Night")
                } footer: {
                    Text("Snoring is detected on your iPhone with Apple's built-in sound recognition. No audio is saved or sent anywhere.")
                }

                Section {
                    NavigationLink("How Sleeper uses your data") { PrivacyDetailView() }
                    Button("Show the intro again") { onboarded = false; dismiss() }
                    Button("Delete all nights and videos", role: .destructive) { confirmDelete = true }
                } header: {
                    Text("Privacy")
                }

                Section {
                    LabeledContent("Version", value: Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "")
                } footer: {
                    Text("Sleeper is for fun and better habits. It is not a medical device and can't diagnose sleep disorders. If you're worried about your sleep or snoring, talk to a doctor.")
                }
            }
            .scrollContentBackground(.hidden)
            .background(Theme.night.ignoresSafeArea())
            .navigationTitle("Settings")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
            .sensoryFeedback(.selection, trigger: interval)
            .confirmationDialog("Delete everything?", isPresented: $confirmDelete, titleVisibility: .visible) {
                Button("Delete all nights and videos", role: .destructive) {
                    try? context.delete(model: SleepSession.self)
                    try? context.save()
                    FileStore.deleteAllTimelapses()
                    Haptics.shared.warning()
                }
            } message: {
                Text("This removes every night, score and timelapse from this iPhone. It can't be undone.")
            }
        }
    }
}

struct PrivacyDetailView: View {
    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 18) {
                item("video.fill", "Camera", "Only in Timelapse mode. Frames are saved as a video in Sleeper's own storage on your iPhone. Nobody sees it unless you post or share it.")
                item("mic.fill", "Microphone", "Listens for snoring and loud sounds while a night is running. Sound is analysed live on your iPhone and thrown away. Nothing is recorded.")
                item("figure.walk.motion", "Motion", "If your iPhone is on the bed, small movements help tell restless sleep from still sleep.")
                item("alarm.fill", "Backup alarm", "Sleeper sets a system alarm a couple of minutes after your wake time, so you still wake up if the app was closed.")
                item("person.2.fill", "Friends", "In this version the feed lives on your iPhone and uses sample friends. When accounts arrive, only nights you choose to post will be uploaded.")
                item("chart.bar.fill", "No tracking", "No ads, no analytics, no data sold. Delete everything any time in Settings.")
            }
            .padding(22)
        }
        .background(Theme.night.ignoresSafeArea())
        .navigationTitle("Your data")
    }

    private func item(_ icon: String, _ title: String, _ text: String) -> some View {
        HStack(alignment: .top, spacing: 14) {
            Image(systemName: icon).foregroundStyle(Theme.dawn).frame(width: 28)
            VStack(alignment: .leading, spacing: 4) {
                Text(title).font(.headline)
                Text(text).font(.subheadline).foregroundStyle(Theme.secondaryText)
            }
        }
    }
}
