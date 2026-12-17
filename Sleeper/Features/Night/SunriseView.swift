import SwiftUI

/// The dawn simulation. Deep red, then amber, then warm white, while the sun rises
/// and the screen brightens. When the alarm time arrives it becomes the wake screen.
struct SunriseView: View {
    @EnvironmentObject private var night: NightController

    var body: some View {
        let p = night.phase == .ringing ? 1 : night.sunriseProgress
        GeometryReader { geo in
            ZStack {
                sky(p).ignoresSafeArea()

                // The sun: rises from below the horizon and grows warmer.
                Circle()
                    .fill(RadialGradient(colors: [sunCore(p), sunEdge(p), sunEdge(p).opacity(0)],
                                         center: .center, startRadius: 0, endRadius: geo.size.width * 0.75))
                    .frame(width: geo.size.width * 1.5, height: geo.size.width * 1.5)
                    .position(x: geo.size.width / 2, y: geo.size.height * (1.15 - 0.5 * p))
                    .blur(radius: 8)

                if night.phase == .ringing {
                    WakeControls()
                        .transition(.opacity.combined(with: .move(edge: .bottom)))
                } else {
                    VStack(spacing: 8) {
                        Spacer()
                        TimelineView(.periodic(from: .now, by: 30)) { context in
                            Text(context.date.formatted(.dateTime.hour().minute()))
                                .font(.clock(84, weight: .ultraLight))
                                .foregroundStyle(.white.opacity(0.35 + 0.5 * p))
                        }
                        Text("Sunrise in progress").font(.footnote.weight(.medium))
                            .foregroundStyle(.white.opacity(0.4 + 0.4 * p))
                        Spacer().frame(height: geo.size.height * 0.35)
                    }
                    .onTapGesture { Haptics.shared.tap(.soft) }
                }
            }
        }
        .animation(.easeInOut(duration: 1), value: p)
    }

    // Colour stops chosen to follow a real dawn: no blue light until the very end.
    private func sky(_ p: Double) -> LinearGradient {
        LinearGradient(colors: [
            mix(.black, Color(red: 0.98, green: 0.78, blue: 0.58), p * p),
            mix(Color(red: 0.08, green: 0.0, blue: 0.02), Color(red: 1.0, green: 0.62, blue: 0.38), p),
            mix(Color(red: 0.25, green: 0.02, blue: 0.0), Color(red: 1.0, green: 0.86, blue: 0.68), p),
        ], startPoint: .top, endPoint: .bottom)
    }

    private func sunCore(_ p: Double) -> Color { mix(Color(red: 0.7, green: 0.1, blue: 0.02), Color(red: 1, green: 0.97, blue: 0.9), p) }
    private func sunEdge(_ p: Double) -> Color { mix(Color(red: 0.45, green: 0.04, blue: 0.0), Color(red: 1, green: 0.72, blue: 0.4), p) }

    private func mix(_ a: Color, _ b: Color, _ t: Double) -> Color {
        let ra = UIColor(a).rgba, rb = UIColor(b).rgba
        let t = min(1, max(0, t))
        return Color(red: ra.0 + (rb.0 - ra.0) * t, green: ra.1 + (rb.1 - ra.1) * t, blue: ra.2 + (rb.2 - ra.2) * t)
    }
}

private extension UIColor {
    var rgba: (Double, Double, Double) {
        var r: CGFloat = 0, g: CGFloat = 0, b: CGFloat = 0, a: CGFloat = 0
        getRed(&r, green: &g, blue: &b, alpha: &a)
        return (Double(r), Double(g), Double(b))
    }
}

/// "Good morning" with a slide-to-wake control and a snooze button.
private struct WakeControls: View {
    @EnvironmentObject private var night: NightController
    @State private var appeared = false

    var body: some View {
        VStack(spacing: 14) {
            Spacer()
            TimelineView(.periodic(from: .now, by: 1)) { context in
                Text(context.date.formatted(.dateTime.hour().minute()))
                    .font(.clock(96, weight: .thin))
                    .foregroundStyle(Theme.ink.opacity(0.85))
            }
            Text("Good morning")
                .font(.display(30, weight: .semibold))
                .foregroundStyle(Theme.ink.opacity(0.8))
            if let started = night.startedAt {
                Text("You slept \(Date.now.timeIntervalSince(started).sleepText)")
                    .font(.headline)
                    .foregroundStyle(Theme.ink.opacity(0.6))
            }
            Spacer()
            Button {
                night.snooze()
            } label: {
                Label("Snooze 9 min", systemImage: "zzz")
                    .font(.headline)
                    .padding(.horizontal, 26).padding(.vertical, 14)
                    .background(.white.opacity(0.35), in: Capsule())
                    .foregroundStyle(Theme.ink.opacity(0.8))
            }
            .buttonStyle(SquishStyle())
            SlideToWake { Task { await night.finish() } }
                .padding(.horizontal, 28)
                .padding(.bottom, 30)
        }
        .scaleEffect(appeared ? 1 : 0.94)
        .opacity(appeared ? 1 : 0)
        .onAppear { withAnimation(.spring(response: 0.9, dampingFraction: 0.8)) { appeared = true } }
    }
}

/// A slider that must be dragged all the way, so the alarm can't be stopped half asleep.
struct SlideToWake: View {
    let onComplete: () -> Void
    @State private var offset: CGFloat = 0
    @State private var done = false
    @State private var lastTick = 0

    var body: some View {
        GeometryReader { geo in
            let knob: CGFloat = 64
            let maxOffset = geo.size.width - knob - 8
            ZStack(alignment: .leading) {
                Capsule().fill(.white.opacity(0.35))
                Capsule().fill(.white.opacity(0.55)).frame(width: offset + knob + 8)
                Text(done ? "Have a great day" : "Slide to wake up")
                    .font(.headline)
                    .foregroundStyle(Theme.ink.opacity(0.6 - Double(offset / maxOffset) * 0.5))
                    .frame(maxWidth: .infinity)
                    .shimmering(active: !done)
                Circle()
                    .fill(.white)
                    .frame(width: knob, height: knob)
                    .overlay(Image(systemName: done ? "checkmark" : "sun.max.fill")
                        .font(.title2.weight(.semibold))
                        .foregroundStyle(Theme.sunrise)
                        .contentTransition(.symbolEffect(.replace)))
                    .shadow(color: .black.opacity(0.15), radius: 10, y: 4)
                    .padding(4)
                    .offset(x: offset)
                    .gesture(
                        DragGesture()
                            .onChanged { value in
                                guard !done else { return }
                                offset = min(maxOffset, max(0, value.translation.width))
                                let tick = Int(offset / maxOffset * 8)
                                if tick != lastTick { lastTick = tick; Haptics.shared.select() }
                            }
                            .onEnded { _ in
                                if offset > maxOffset * 0.9 {
                                    withAnimation(.spring(response: 0.3, dampingFraction: 0.7)) { offset = maxOffset; done = true }
                                    Haptics.shared.success()
                                    DispatchQueue.main.asyncAfter(deadline: .now() + 0.5) { onComplete() }
                                } else {
                                    withAnimation(.spring(response: 0.45, dampingFraction: 0.6)) { offset = 0 }
                                }
                            }
                    )
            }
        }
        .frame(height: 72)
    }
}

private struct Shimmer: ViewModifier {
    let active: Bool
    @State private var phase: CGFloat = -1
    func body(content: Content) -> some View {
        content
            .overlay {
                if active {
                    GeometryReader { geo in
                        LinearGradient(colors: [.clear, .white.opacity(0.7), .clear], startPoint: .leading, endPoint: .trailing)
                            .frame(width: geo.size.width * 0.4)
                            .offset(x: phase * geo.size.width)
                    }
                    .mask(content)
                    .allowsHitTesting(false)
                }
            }
            .onAppear {
                withAnimation(.linear(duration: 2.2).repeatForever(autoreverses: false)) { phase = 1.2 }
            }
    }
}

extension View {
    func shimmering(active: Bool = true) -> some View { modifier(Shimmer(active: active)) }
}
