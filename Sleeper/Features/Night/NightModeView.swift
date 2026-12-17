import SwiftUI

/// The bedside screen: a clock that is almost black, red if you like, with the
/// sunrise and the alarm taking over in the morning.
struct NightModeView: View {
    @EnvironmentObject private var night: NightController
    @EnvironmentObject private var battery: BatteryMonitor
    @AppStorage(Pref.redLight) private var redLight = true

    var body: some View {
        ZStack {
            switch night.phase {
            case .sunrise, .ringing:
                SunriseView()
                    .transition(.opacity)
            default:
                BedsideClock(redLight: $redLight)
                    .transition(.opacity)
            }
        }
        .animation(.easeInOut(duration: 2), value: night.phase)
        .statusBarHidden()
        .persistentSystemOverlays(.hidden)
        .preferredColorScheme(.dark)
    }
}

private struct BedsideClock: View {
    @EnvironmentObject private var night: NightController
    @EnvironmentObject private var battery: BatteryMonitor
    @Binding var redLight: Bool

    /// How bright the screen is overnight. Swipe up or down to change.
    @AppStorage("nightDim") private var dim = 0.0
    @State private var awake = true
    @State private var wakeTask: Task<Void, Never>?
    @State private var dragStart: Double?
    @State private var holdProgress = 0.0
    @State private var holding = false
    @State private var showChargedFlash = false

    private var clockColor: Color { redLight ? Theme.ember : Theme.moon }

    var body: some View {
        GeometryReader { geo in
            // Redraw once a minute (or once a second while awake) to save power.
            TimelineView(.periodic(from: .now, by: awake ? 1 : 60)) { context in
                let shift = burnInShift(context.date)
                ZStack {
                    Color.black.ignoresSafeArea()

                    VStack(spacing: 6) {
                        Text(context.date.formatted(.dateTime.hour().minute()))
                            .font(.clock(min(geo.size.width * 0.27, 120), weight: .ultraLight))
                            .foregroundStyle(clockColor.opacity(awake ? 0.95 : 0.55))
                            .contentTransition(.numericText())
                            .shadow(color: clockColor.opacity(redLight ? 0.6 : 0.2), radius: redLight ? 18 : 6)
                        if let alarm = night.alarmTime {
                            Label(alarm.clockText, systemImage: "alarm.fill")
                                .font(.callout.weight(.medium))
                                .foregroundStyle(clockColor.opacity(0.5))
                        }
                    }
                    .offset(shift)

                    if awake {
                        VStack {
                            statusRow
                            Spacer()
                            controls
                        }
                        .padding(24)
                        .transition(.opacity)
                    }

                    if showChargedFlash {
                        Image(systemName: "bolt.fill")
                            .font(.system(size: 90))
                            .foregroundStyle(Theme.mint)
                            .shadow(color: Theme.mint, radius: 30)
                            .transition(.scale(scale: 0.3).combined(with: .opacity))
                    }
                }
            }
            .contentShape(Rectangle())
            .onTapGesture { wakeScreen() }
            .gesture(
                DragGesture(minimumDistance: 20)
                    .onChanged { value in
                        if dragStart == nil { dragStart = dim; Haptics.shared.select() }
                        dim = min(0.35, max(0, (dragStart ?? 0) - value.translation.height / 1200))
                        Screen.brightness = CGFloat(dim)
                        bumpWake()
                    }
                    .onEnded { _ in dragStart = nil }
            )
        }
        .onAppear {
            Screen.brightness = 0.25
            bumpWake()
        }
        .onChange(of: battery.plugEvent) {
            withAnimation(.spring(response: 0.35, dampingFraction: 0.55)) { showChargedFlash = true }
            DispatchQueue.main.asyncAfter(deadline: .now() + 1.4) {
                withAnimation(.easeOut(duration: 0.6)) { showChargedFlash = false }
            }
            wakeScreen()
        }
    }

    private var statusRow: some View {
        HStack(spacing: 14) {
            if night.isFilming {
                Label("\(night.framesSaved)", systemImage: "record.circle")
                    .foregroundStyle(Theme.ember)
                    .symbolEffect(.pulse, options: .repeating)
            }
            if night.isListening {
                Label("\(night.snoresTonight)", systemImage: "waveform")
            }
            Spacer()
            Label(battery.isCharging ? "Charging" : "\(Int(battery.level * 100))%",
                  systemImage: battery.isCharging ? "bolt.fill" : "battery.50")
                .foregroundStyle(battery.isCharging ? Theme.mint : Theme.dawn)
        }
        .font(.caption.weight(.semibold))
        .foregroundStyle(clockColor.opacity(0.7))
    }

    private var controls: some View {
        VStack(spacing: 18) {
            if !battery.isCharging {
                Text("Plug in so you wake up with battery")
                    .font(.footnote.weight(.medium))
                    .foregroundStyle(Theme.dawn.opacity(0.8))
            }
            HStack(spacing: 28) {
                Button {
                    Haptics.shared.tap()
                    withAnimation(.easeInOut) { redLight.toggle() }
                    bumpWake()
                } label: {
                    Image(systemName: redLight ? "lightbulb.max.fill" : "lightbulb.fill")
                        .font(.title2)
                        .frame(width: 58, height: 58)
                        .background(clockColor.opacity(0.12), in: Circle())
                }
                holdToEnd
                Button {
                    Haptics.shared.tap()
                    withAnimation { awake = false }
                    Screen.brightness = CGFloat(dim)
                } label: {
                    Image(systemName: "moon.zzz.fill")
                        .font(.title2)
                        .frame(width: 58, height: 58)
                        .background(clockColor.opacity(0.12), in: Circle())
                }
            }
            .foregroundStyle(clockColor.opacity(0.85))
            Text("Swipe up or down to dim · Hold the sun to end your night")
                .font(.caption2)
                .foregroundStyle(clockColor.opacity(0.4))
        }
    }

    /// Ending the night needs a 1.2 second hold, so a sleepy tap can't stop the recording.
    private var holdToEnd: some View {
        ZStack {
            Circle().stroke(clockColor.opacity(0.15), lineWidth: 4)
            Circle().trim(from: 0, to: holdProgress)
                .stroke(Theme.dawn, style: StrokeStyle(lineWidth: 4, lineCap: .round))
                .rotationEffect(.degrees(-90))
            Image(systemName: "sun.horizon.fill").font(.title).foregroundStyle(Theme.dawn)
        }
        .frame(width: 76, height: 76)
        .scaleEffect(holding ? 1.12 : 1)
        .onLongPressGesture(minimumDuration: 1.2, maximumDistance: 30) {
            Haptics.shared.success()
            Task { await night.finish() }
        } onPressingChanged: { pressing in
            holding = pressing
            bumpWake()
            if pressing {
                withAnimation(.linear(duration: 1.2)) { holdProgress = 1 }
                for step in 1...5 {
                    DispatchQueue.main.asyncAfter(deadline: .now() + Double(step) * 0.22) {
                        if holding { Haptics.shared.holdTick(progress: Double(step) / 5) }
                    }
                }
            } else {
                withAnimation(.spring(response: 0.4, dampingFraction: 0.7)) { holdProgress = 0 }
            }
        }
        .animation(.spring(response: 0.3, dampingFraction: 0.6), value: holding)
    }

    /// Moves the clock a few points every minute so nothing burns into the screen.
    private func burnInShift(_ date: Date) -> CGSize {
        let minute = Calendar.current.component(.minute, from: date)
        let angle = Double(minute) / 60 * 2 * .pi
        return CGSize(width: cos(angle) * 14, height: sin(angle * 2) * 22)
    }

    private func wakeScreen() {
        withAnimation(.easeOut(duration: 0.4)) { awake = true }
        Screen.brightness = max(CGFloat(dim), 0.2)
        bumpWake()
    }

    /// After 8 seconds of no touches, fade the controls and drop to the night brightness.
    private func bumpWake() {
        wakeTask?.cancel()
        wakeTask = Task { @MainActor in
            try? await Task.sleep(for: .seconds(8))
            guard !Task.isCancelled, night.phase == .sleeping else { return }
            withAnimation(.easeInOut(duration: 1.5)) { awake = false }
            Screen.brightness = CGFloat(dim)
        }
    }
}
