import SwiftUI

struct OnboardingView: View {
    @AppStorage(Pref.onboarded) private var onboarded = false
    @AppStorage(Pref.displayName) private var displayName = ""
    @AppStorage(Pref.defaultMode) private var defaultMode = SessionMode.timelapse.rawValue
    @State private var page = 0
    @FocusState private var nameFocused: Bool

    private let pageCount = 4

    var body: some View {
        ZStack {
            NightBackground(glow: page == 1 ? Theme.sunrise : Theme.dusk)
                .animation(.easeInOut(duration: 1), value: page)

            VStack(spacing: 0) {
                TabView(selection: $page) {
                    IntroPage(symbol: { FlexIllustration() },
                              title: "Sleep is the\nnew flex",
                              text: "Film your night as a timelapse, wake up to a score, and show your friends who actually slept.")
                        .tag(0)
                    IntroPage(symbol: { SunriseIllustration() },
                              title: "A sunrise clock\non your nightstand",
                              text: "Your iPhone glows red-dark all night, then brightens like dawn so you wake up gently, not in a panic.")
                        .tag(1)
                    IntroPage(symbol: { WaveIllustration() },
                              title: "Knows how\nyou slept",
                              text: "Snoring, noise and tossing and turning, worked out privately on your iPhone. Nothing leaves it unless you share.")
                        .tag(2)
                    stylePage.tag(3)
                }
                .tabViewStyle(.page(indexDisplayMode: .never))
                .sensoryFeedback(.selection, trigger: page)

                PageDots(count: pageCount, current: page)
                    .padding(.bottom, 22)

                Button {
                    if page < pageCount - 1 {
                        withAnimation(.spring(response: 0.55, dampingFraction: 0.85)) { page += 1 }
                    } else {
                        Haptics.shared.success()
                        onboarded = true
                    }
                } label: {
                    Text(page < pageCount - 1 ? "Continue" : "Let's sleep")
                        .contentTransition(.interpolate)
                }
                .buttonStyle(GlowButtonStyle())
                .padding(.horizontal, 28)
                .padding(.bottom, 12)
            }
        }
    }

    private var stylePage: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 22) {
                Text("How do you\nwant to sleep?")
                    .font(.display(36))
                    .padding(.top, 40)
                Text("You can switch any night.")
                    .foregroundStyle(Theme.secondaryText)

                ForEach(SessionMode.allCases) { mode in
                    ModeCard(mode: mode, selected: defaultMode == mode.rawValue) {
                        Haptics.shared.select()
                        withAnimation(.spring(response: 0.4, dampingFraction: 0.75)) { defaultMode = mode.rawValue }
                    }
                }

                VStack(alignment: .leading, spacing: 8) {
                    SectionTitle(text: "Your name for friends")
                    TextField("First name", text: $displayName)
                        .font(.display(20, weight: .medium))
                        .textContentType(.givenName)
                        .submitLabel(.done)
                        .focused($nameFocused)
                        .padding(16)
                        .background(Theme.card, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                        .overlay(RoundedRectangle(cornerRadius: 18, style: .continuous).strokeBorder(Theme.stroke))
                }
                .padding(.top, 8)
            }
            .padding(.horizontal, 28)
        }
        .scrollDismissesKeyboard(.interactively)
    }
}

private struct IntroPage<Symbol: View>: View {
    @ViewBuilder var symbol: Symbol
    let title: String
    let text: String

    var body: some View {
        VStack(spacing: 28) {
            Spacer()
            symbol.frame(height: 260)
            VStack(spacing: 14) {
                Text(title)
                    .font(.display(38))
                    .multilineTextAlignment(.center)
                Text(text)
                    .font(.body)
                    .foregroundStyle(Theme.secondaryText)
                    .multilineTextAlignment(.center)
                    .padding(.horizontal, 32)
            }
            Spacer()
        }
    }
}

struct ModeCard: View {
    let mode: SessionMode
    let selected: Bool
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: 16) {
                Image(systemName: mode.icon)
                    .font(.title2)
                    .frame(width: 52, height: 52)
                    .background((selected ? Theme.dawn : .white).opacity(0.14), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                    .foregroundStyle(selected ? Theme.dawn : .white)
                VStack(alignment: .leading, spacing: 4) {
                    Text(mode.title).font(.display(19, weight: .semibold))
                    Text(mode.subtitle).font(.subheadline).foregroundStyle(Theme.secondaryText)
                }
                Spacer()
                Image(systemName: selected ? "checkmark.circle.fill" : "circle")
                    .font(.title2)
                    .foregroundStyle(selected ? Theme.dawn : Theme.secondaryText)
                    .contentTransition(.symbolEffect(.replace))
            }
            .padding(16)
            .background(Theme.card, in: RoundedRectangle(cornerRadius: 24, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 24, style: .continuous)
                .strokeBorder(selected ? Theme.dawn.opacity(0.8) : Theme.stroke, lineWidth: selected ? 1.5 : 1))
            .shadow(color: selected ? Theme.dawn.opacity(0.25) : .clear, radius: 16)
        }
        .buttonStyle(SquishStyle())
        .foregroundStyle(.white)
    }
}

struct PageDots: View {
    let count: Int
    let current: Int
    var body: some View {
        HStack(spacing: 8) {
            ForEach(0..<count, id: \.self) { i in
                Capsule()
                    .fill(i == current ? Theme.dawn : .white.opacity(0.25))
                    .frame(width: i == current ? 26 : 8, height: 8)
            }
        }
        .animation(.spring(response: 0.4, dampingFraction: 0.7), value: current)
    }
}

// MARK: Illustrations

/// A phone-shaped card showing a night ticking by, ending in a big brag number.
private struct FlexIllustration: View {
    @State private var minutes = 0
    @State private var timer: Timer?

    var body: some View {
        ZStack {
            RoundedRectangle(cornerRadius: 40, style: .continuous)
                .fill(LinearGradient(colors: [Theme.night, Theme.twilight], startPoint: .top, endPoint: .bottom))
                .frame(width: 170, height: 250)
                .overlay(RoundedRectangle(cornerRadius: 40, style: .continuous).strokeBorder(.white.opacity(0.15)))
                .shadow(color: Theme.dusk.opacity(0.5), radius: 30)
            VStack(spacing: 10) {
                Image(systemName: "moon.zzz.fill")
                    .font(.system(size: 44))
                    .foregroundStyle(Theme.moon)
                    .symbolEffect(.breathe, options: .repeating)
                Text(TimeInterval(minutes * 60).sleepText)
                    .font(.clock(36, weight: .semibold))
                    .contentTransition(.numericText(value: Double(minutes)))
                Text("slept").font(.caption).foregroundStyle(Theme.secondaryText)
            }
            Image(systemName: "record.circle")
                .foregroundStyle(Theme.ember)
                .symbolEffect(.pulse, options: .repeating)
                .offset(x: 55, y: -95)
        }
        .onAppear {
            minutes = 0
            timer = Timer.scheduledTimer(withTimeInterval: 0.045, repeats: true) { t in
                Task { @MainActor in
                    if minutes >= 9 * 60 + 12 { t.invalidate(); return }
                    withAnimation(.snappy) { minutes += 7 }
                }
            }
        }
        .onDisappear { timer?.invalidate() }
    }
}

private struct SunriseIllustration: View {
    @State private var risen = false
    var body: some View {
        ZStack {
            Circle()
                .fill(RadialGradient(colors: [Theme.moon, Theme.dawn, Theme.sunrise.opacity(0)], center: .center, startRadius: 4, endRadius: 120))
                .frame(width: 240, height: 240)
                .offset(y: risen ? -10 : 120)
                .blur(radius: 2)
            Rectangle()
                .fill(LinearGradient(colors: [.clear, Theme.ink], startPoint: .top, endPoint: .center))
                .frame(height: 140)
                .offset(y: 110)
        }
        .clipShape(RoundedRectangle(cornerRadius: 30))
        .onAppear { withAnimation(.easeOut(duration: 3.2)) { risen = true } }
        .onDisappear { risen = false }
    }
}

private struct WaveIllustration: View {
    var body: some View {
        TimelineView(.animation) { context in
            let t = context.date.timeIntervalSinceReferenceDate
            Canvas { ctx, size in
                for layer in 0..<3 {
                    var path = Path()
                    let amp = 36.0 - Double(layer) * 10
                    for x in stride(from: 0.0, through: size.width, by: 3) {
                        let p = x / size.width
                        let envelope = sin(p * .pi)
                        let y = size.height / 2 + sin(p * 9 + t * (1.4 + Double(layer) * 0.5)) * amp * envelope
                        x == 0 ? path.move(to: CGPoint(x: x, y: y)) : path.addLine(to: CGPoint(x: x, y: y))
                    }
                    let colors = [Theme.dawn, Theme.dusk, Theme.mint]
                    ctx.stroke(path, with: .color(colors[layer].opacity(0.8 - Double(layer) * 0.2)),
                               style: StrokeStyle(lineWidth: 3, lineCap: .round))
                }
            }
        }
        .padding(.horizontal, 30)
    }
}
