import AVFoundation
import SwiftData
import SwiftUI

struct TonightView: View {
    @EnvironmentObject private var night: NightController
    @EnvironmentObject private var battery: BatteryMonitor
    @Environment(\.modelContext) private var context
    @Query(sort: \SleepSession.start, order: .reverse) private var sessions: [SleepSession]

    @AppStorage(Pref.displayName) private var displayName = ""
    @AppStorage(Pref.alarmEnabled) private var alarmEnabled = true
    @AppStorage(Pref.alarmHour) private var alarmHour = 7
    @AppStorage(Pref.alarmMinute) private var alarmMinute = 30
    @AppStorage(Pref.sunriseMinutes) private var sunriseMinutes = 30
    @AppStorage(Pref.smartWakeMinutes) private var smartWakeMinutes = 20
    @AppStorage(Pref.wakeSound) private var wakeSound = WakeSound.dawnChorus.rawValue
    @AppStorage(Pref.sleepSound) private var sleepSound = SleepSound.off.rawValue
    @AppStorage(Pref.sleepSoundMinutes) private var sleepSoundMinutes = 30
    @AppStorage(Pref.defaultMode) private var modeRaw = SessionMode.timelapse.rawValue
    @AppStorage(Pref.sleepGoalHours) private var goalHours = 8.0
    @AppStorage(Pref.timelapseInterval) private var interval = 15.0
    @AppStorage(Pref.nightBoost) private var nightBoost = true
    @AppStorage(Pref.useFrontCamera) private var frontCamera = true
    @AppStorage(Pref.snoreDetection) private var snoreDetection = true

    @State private var editingAlarm = false
    @State private var showFraming = false
    @State private var showSettings = false
    @State private var openSession: SleepSession?
    @State private var starting = false
    @State private var lowVolume = false

    private var mode: SessionMode { SessionMode(rawValue: modeRaw) ?? .timelapse }
    private var alarmDate: Date { .next(hour: alarmHour, minute: alarmMinute) }

    var body: some View {
        NavigationStack {
            ZStack {
                NightBackground()
                ScrollView {
                    VStack(spacing: 18) {
                        header.riseIn(0)
                        alarmCard.riseIn(1)
                        modeCard.riseIn(2)
                        soundCard.riseIn(3)
                        ChargeBanner().riseIn(4)
                        if lowVolume { volumeWarning.transition(.move(edge: .top).combined(with: .opacity)) }
                        if let last = sessions.first(where: { $0.end != nil }) {
                            LastNightCard(session: last) { openSession = last }.riseIn(5)
                        }
                        Color.clear.frame(height: 90)
                    }
                    .padding(.horizontal, 20)
                    .padding(.top, 8)
                }
                .scrollIndicators(.hidden)

                VStack {
                    Spacer()
                    startButton
                        .padding(.horizontal, 24)
                        .padding(.bottom, 12)
                }
            }
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button { showSettings = true } label: { Image(systemName: "gearshape.fill") }
                        .tint(.white)
                }
            }
            .sheet(isPresented: $showFraming) { CameraFramingSheet(front: $frontCamera, recorder: night.recorder) }
            .sheet(isPresented: $showSettings) { SettingsView() }
            .sheet(item: $openSession) { SessionSummaryView(session: $0, isMorning: false) }
            .onAppear { withAnimation { lowVolume = AudioSetup.outputVolume < 0.25 } }
        }
    }

    // MARK: Header

    private var header: some View {
        HStack(alignment: .firstTextBaseline) {
            VStack(alignment: .leading, spacing: 4) {
                Text(greeting).font(.subheadline.weight(.medium)).foregroundStyle(Theme.secondaryText)
                Text(displayName.isEmpty ? "Ready for bed?" : "Ready, \(displayName)?")
                    .font(.display(32))
            }
            Spacer()
            let streak = SleepScorer.streak(sessions, goalHours: goalHours)
            if streak > 0 {
                Label("\(streak)", systemImage: "flame.fill")
                    .font(.headline.weight(.bold))
                    .foregroundStyle(Theme.dawn)
                    .padding(.horizontal, 12).padding(.vertical, 7)
                    .background(Theme.dawn.opacity(0.15), in: Capsule())
                    .symbolEffect(.bounce, value: streak)
            }
        }
        .padding(.top, 6)
    }

    private var greeting: String {
        switch Calendar.current.component(.hour, from: .now) {
        case 5..<12: "Good morning"
        case 12..<17: "Good afternoon"
        case 17..<22: "Good evening"
        default: "It's late"
        }
    }

    // MARK: Alarm

    private var alarmBinding: Binding<Date> {
        Binding(
            get: { alarmDate },
            set: { new in
                let c = Calendar.current.dateComponents([.hour, .minute], from: new)
                alarmHour = c.hour ?? 7
                alarmMinute = c.minute ?? 0
            })
    }

    private var alarmCard: some View {
        GlassCard {
            VStack(alignment: .leading, spacing: 14) {
                HStack {
                    Label("Sunrise alarm", systemImage: "sunrise.fill")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(alarmEnabled ? Theme.dawn : Theme.secondaryText)
                    Spacer()
                    Toggle("", isOn: $alarmEnabled.animation(.spring))
                        .labelsHidden()
                        .tint(Theme.dawn)
                        .sensoryFeedback(.impact(weight: .light), trigger: alarmEnabled)
                }
                Button {
                    withAnimation(.spring(response: 0.45, dampingFraction: 0.85)) { editingAlarm.toggle() }
                } label: {
                    HStack(alignment: .firstTextBaseline) {
                        Text(alarmDate.formatted(.dateTime.hour().minute()))
                            .font(.clock(64, weight: .light))
                            .contentTransition(.numericText())
                            .foregroundStyle(alarmEnabled ? .white : Theme.secondaryText)
                        Spacer()
                        Image(systemName: "chevron.down")
                            .rotationEffect(.degrees(editingAlarm ? 180 : 0))
                            .foregroundStyle(Theme.secondaryText)
                    }
                }
                .buttonStyle(SquishStyle())
                .foregroundStyle(.white)

                if editingAlarm {
                    DatePicker("", selection: alarmBinding, displayedComponents: .hourAndMinute)
                        .datePickerStyle(.wheel)
                        .labelsHidden()
                        .frame(maxWidth: .infinity)
                        .sensoryFeedback(.selection, trigger: alarmMinute)
                        .transition(.opacity.combined(with: .scale(scale: 0.95, anchor: .top)))
                }

                if alarmEnabled {
                    Text(alarmSummary)
                        .font(.subheadline)
                        .foregroundStyle(Theme.secondaryText)
                        .contentTransition(.opacity)

                    VStack(alignment: .leading, spacing: 8) {
                        Text("Dawn light").font(.caption.weight(.semibold)).foregroundStyle(Theme.secondaryText)
                        ChipRow(options: [0, 10, 20, 30, 45], selection: $sunriseMinutes) { $0 == 0 ? "Off" : "\($0)m" }
                    }
                    VStack(alignment: .leading, spacing: 8) {
                        Text("Smart wake window").font(.caption.weight(.semibold)).foregroundStyle(Theme.secondaryText)
                        ChipRow(options: [0, 10, 20, 30], selection: $smartWakeMinutes) { $0 == 0 ? "Off" : "\($0)m" }
                    }
                }
            }
        }
    }

    private var alarmSummary: String {
        let sleepFor = alarmDate.timeIntervalSinceNow
        let bedtime = alarmDate.addingTimeInterval(-goalHours * 3600)
        var text = "\(sleepFor.sleepText) of sleep if you start now."
        if bedtime > .now {
            text += " Sleep by \(bedtime.clockText) to hit \(Int(goalHours))h."
        }
        return text
    }

    // MARK: Mode

    private var modeCard: some View {
        GlassCard {
            VStack(alignment: .leading, spacing: 14) {
                HStack(spacing: 10) {
                    ForEach(SessionMode.allCases) { option in
                        let selected = option == mode
                        Button {
                            Haptics.shared.select()
                            withAnimation(.spring(response: 0.4, dampingFraction: 0.8)) { modeRaw = option.rawValue }
                        } label: {
                            VStack(spacing: 8) {
                                Image(systemName: option.icon).font(.title3)
                                    .symbolEffect(.bounce, value: selected)
                                Text(option.title).font(.subheadline.weight(.semibold))
                            }
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 16)
                            .background(selected ? Theme.dawn.opacity(0.18) : .white.opacity(0.04),
                                        in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 18, style: .continuous)
                                .strokeBorder(selected ? Theme.dawn.opacity(0.7) : .clear, lineWidth: 1.2))
                            .foregroundStyle(selected ? Theme.dawn : .white)
                        }
                        .buttonStyle(SquishStyle())
                    }
                }
                Text(mode == .timelapse
                     ? "Films one frame every \(Int(interval)) seconds. A full night becomes about a minute of video."
                     : "No camera. You still get your score, snoring and the sunrise alarm.")
                    .font(.footnote)
                    .foregroundStyle(Theme.secondaryText)
                    .contentTransition(.opacity)
                if mode == .timelapse {
                    Button { showFraming = true } label: {
                        Label("Frame your shot", systemImage: "camera.viewfinder")
                            .font(.subheadline.weight(.semibold))
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 12)
                            .background(.white.opacity(0.07), in: Capsule())
                    }
                    .buttonStyle(SquishStyle())
                    .foregroundStyle(.white)
                    .transition(.opacity.combined(with: .move(edge: .top)))
                }
            }
        }
    }

    // MARK: Sounds

    private var soundCard: some View {
        GlassCard {
            VStack(spacing: 4) {
                MenuRow(title: "Fall asleep to", icon: "moon.haze.fill",
                        value: SleepSound(rawValue: sleepSound)?.title ?? "Off") {
                    ForEach(SleepSound.allCases) { s in
                        Button { sleepSound = s.rawValue } label: { Label(s.title, systemImage: s.icon) }
                    }
                }
                if sleepSound != SleepSound.off.rawValue {
                    Divider().overlay(Theme.stroke)
                    MenuRow(title: "Fade out after", icon: "timer", value: "\(sleepSoundMinutes) min") {
                        ForEach([15, 30, 45, 60, 90], id: \.self) { m in
                            Button("\(m) minutes") { sleepSoundMinutes = m }
                        }
                    }
                }
                Divider().overlay(Theme.stroke)
                MenuRow(title: "Wake up to", icon: "bell.and.waves.left.and.right.fill",
                        value: WakeSound(rawValue: wakeSound)?.title ?? "") {
                    ForEach(WakeSound.allCases) { s in
                        Button { wakeSound = s.rawValue } label: { Label(s.title, systemImage: s.icon) }
                    }
                }
            }
        }
    }

    private var volumeWarning: some View {
        HStack(spacing: 12) {
            Image(systemName: "speaker.wave.1.fill").foregroundStyle(Theme.dawn)
            Text("Your volume is low. Turn it up so the wake sound can reach you. The backup alarm rings at full volume either way.")
                .font(.footnote)
            Spacer(minLength: 0)
        }
        .padding(14)
        .background(Theme.dawn.opacity(0.12), in: RoundedRectangle(cornerRadius: 18, style: .continuous))
    }

    // MARK: Start

    private var startButton: some View {
        Button {
            guard !starting else { return }
            starting = true
            Task {
                let config = NightConfig(
                    mode: mode,
                    alarmTime: alarmEnabled ? alarmDate : nil,
                    sunriseMinutes: sunriseMinutes,
                    smartWakeMinutes: smartWakeMinutes,
                    wakeSound: WakeSound(rawValue: wakeSound) ?? .dawnChorus,
                    sleepSound: SleepSound(rawValue: sleepSound) ?? .off,
                    sleepSoundMinutes: sleepSoundMinutes,
                    timelapseInterval: interval,
                    nightBoost: nightBoost,
                    frontCamera: frontCamera,
                    snoreDetection: snoreDetection,
                    goalHours: goalHours)
                await night.start(config, context: context)
                starting = false
            }
        } label: {
            HStack(spacing: 10) {
                if starting {
                    ProgressView().tint(.white)
                } else {
                    Image(systemName: "moon.fill")
                }
                Text("Start night")
            }
        }
        .buttonStyle(GlowButtonStyle())
    }
}

// MARK: Small pieces

struct ChipRow<Value: Hashable>: View {
    let options: [Value]
    @Binding var selection: Value
    let label: (Value) -> String
    @Namespace private var ns

    var body: some View {
        HStack(spacing: 6) {
            ForEach(options, id: \.self) { option in
                let selected = option == selection
                Button {
                    Haptics.shared.select()
                    withAnimation(.spring(response: 0.35, dampingFraction: 0.8)) { selection = option }
                } label: {
                    Text(label(option))
                        .font(.footnote.weight(.semibold))
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 9)
                        .background {
                            if selected {
                                Capsule().fill(Theme.dawn.opacity(0.9)).matchedGeometryEffect(id: "chip", in: ns)
                            }
                        }
                        .foregroundStyle(selected ? Theme.ink : .white.opacity(0.85))
                }
                .buttonStyle(.plain)
            }
        }
        .padding(4)
        .background(.white.opacity(0.06), in: Capsule())
    }
}

struct MenuRow<Items: View>: View {
    let title: String
    let icon: String
    let value: String
    @ViewBuilder var items: Items

    var body: some View {
        Menu {
            items
        } label: {
            HStack {
                Image(systemName: icon).foregroundStyle(Theme.dusk).frame(width: 26)
                Text(title).foregroundStyle(.white)
                Spacer()
                Text(value).foregroundStyle(Theme.secondaryText)
                Image(systemName: "chevron.up.chevron.down").font(.caption).foregroundStyle(Theme.secondaryText)
            }
            .font(.subheadline.weight(.medium))
            .padding(.vertical, 10)
        }
        .sensoryFeedback(.selection, trigger: value)
    }
}

/// Reminds people to plug in, and celebrates when they do.
struct ChargeBanner: View {
    @EnvironmentObject private var battery: BatteryMonitor
    @State private var flash = false

    var body: some View {
        HStack(spacing: 14) {
            ZStack {
                Circle().fill((battery.isCharging ? Theme.mint : Theme.dawn).opacity(0.16)).frame(width: 44, height: 44)
                Image(systemName: battery.isCharging ? "bolt.fill" : "powerplug.portrait.fill")
                    .font(.title3)
                    .foregroundStyle(battery.isCharging ? Theme.mint : Theme.dawn)
                    .contentTransition(.symbolEffect(.replace))
                    .symbolEffect(.pulse, options: .repeating, isActive: !battery.isCharging)
            }
            .scaleEffect(flash ? 1.25 : 1)
            VStack(alignment: .leading, spacing: 2) {
                Text(battery.isCharging ? "Charging. You're set for the night." : "Plug in before you sleep")
                    .font(.subheadline.weight(.semibold))
                Text(battery.isCharging
                     ? "Battery at \(Int(battery.level * 100))%"
                     : "Sleeper keeps the screen on all night. \(Int(battery.level * 100))% left.")
                    .font(.footnote).foregroundStyle(Theme.secondaryText)
            }
            Spacer(minLength: 0)
        }
        .padding(14)
        .background((battery.isCharging ? Theme.mint : Theme.dawn).opacity(flash ? 0.25 : 0.08),
                    in: RoundedRectangle(cornerRadius: 22, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 22, style: .continuous).strokeBorder(Theme.stroke))
        .animation(.spring(response: 0.5, dampingFraction: 0.6), value: battery.isCharging)
        .onChange(of: battery.plugEvent) {
            withAnimation(.spring(response: 0.3, dampingFraction: 0.4)) { flash = true }
            DispatchQueue.main.asyncAfter(deadline: .now() + 0.6) {
                withAnimation(.spring(response: 0.6, dampingFraction: 0.8)) { flash = false }
            }
        }
    }
}

struct LastNightCard: View {
    let session: SleepSession
    let open: () -> Void

    var body: some View {
        Button(action: open) {
            HStack(spacing: 16) {
                ScoreRing(score: session.score, lineWidth: 7, showsLabel: false)
                    .frame(width: 52, height: 52)
                    .overlay(Text("\(session.score)").font(.clock(17, weight: .semibold)))
                VStack(alignment: .leading, spacing: 3) {
                    Text("Last night").font(.caption.weight(.semibold)).foregroundStyle(Theme.secondaryText)
                    Text(session.duration.sleepText).font(.display(24, weight: .semibold))
                    Text("\(session.start.clockText) to \((session.end ?? .now).clockText)")
                        .font(.footnote).foregroundStyle(Theme.secondaryText)
                }
                Spacer()
                Image(systemName: "chevron.right").foregroundStyle(Theme.secondaryText)
            }
            .padding(16)
            .background(Theme.card, in: RoundedRectangle(cornerRadius: 24, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 24, style: .continuous).strokeBorder(Theme.stroke))
        }
        .buttonStyle(SquishStyle())
        .foregroundStyle(.white)
    }
}
