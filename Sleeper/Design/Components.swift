import SwiftUI

/// Animated starfield that slowly twinkles behind most screens.
struct StarfieldView: View {
    var density: Int = 70
    var opacity: Double = 1

    private struct Star { let x: Double; let y: Double; let size: Double; let phase: Double; let speed: Double }

    @State private var stars: [Star] = []

    var body: some View {
        TimelineView(.animation(minimumInterval: 1 / 20)) { context in
            Canvas { ctx, size in
                let t = context.date.timeIntervalSinceReferenceDate
                for star in stars {
                    let twinkle = 0.35 + 0.65 * (0.5 + 0.5 * sin(t * star.speed + star.phase))
                    let rect = CGRect(x: star.x * size.width, y: star.y * size.height, width: star.size, height: star.size)
                    ctx.opacity = twinkle * opacity
                    ctx.fill(Path(ellipseIn: rect), with: .color(Theme.moon))
                }
            }
        }
        .allowsHitTesting(false)
        .onAppear {
            guard stars.isEmpty else { return }
            stars = (0..<density).map { _ in
                Star(x: .random(in: 0...1), y: .random(in: 0...0.75),
                     size: .random(in: 0.8...2.4), phase: .random(in: 0...(2 * .pi)),
                     speed: .random(in: 0.4...1.6))
            }
        }
    }
}

/// Full-screen night sky background with stars and a faint horizon glow.
struct NightBackground: View {
    var glow: Color = Theme.dusk
    var body: some View {
        ZStack {
            Theme.sky
            RadialGradient(colors: [glow.opacity(0.35), .clear], center: .bottom, startRadius: 10, endRadius: 520)
            StarfieldView()
        }
        .ignoresSafeArea()
    }
}

/// A frosted card used for grouped content.
struct GlassCard<Content: View>: View {
    var padding: CGFloat = 18
    @ViewBuilder var content: Content
    var body: some View {
        content
            .padding(padding)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(.ultraThinMaterial.opacity(0.55), in: RoundedRectangle(cornerRadius: 26, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 26, style: .continuous).strokeBorder(Theme.stroke))
    }
}

/// Primary call-to-action with a breathing glow and press physics.
struct GlowButtonStyle: ButtonStyle {
    var colors: [Color] = [Theme.dusk, Theme.sunrise]
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .font(.display(19, weight: .semibold))
            .foregroundStyle(.white)
            .frame(maxWidth: .infinity)
            .padding(.vertical, 20)
            .background {
                Capsule().fill(LinearGradient(colors: colors, startPoint: .leading, endPoint: .trailing))
                    .shadow(color: colors.last!.opacity(configuration.isPressed ? 0.2 : 0.55), radius: configuration.isPressed ? 8 : 22, y: 8)
            }
            .overlay(Capsule().strokeBorder(.white.opacity(0.25), lineWidth: 1))
            .scaleEffect(configuration.isPressed ? 0.96 : 1)
            .animation(.spring(response: 0.3, dampingFraction: 0.6), value: configuration.isPressed)
    }
}

/// Small squishy press effect for any tappable surface.
struct SquishStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .scaleEffect(configuration.isPressed ? 0.95 : 1)
            .opacity(configuration.isPressed ? 0.85 : 1)
            .animation(.spring(response: 0.25, dampingFraction: 0.65), value: configuration.isPressed)
    }
}

/// Animated ring that fills to the sleep score.
struct ScoreRing: View {
    let score: Int
    var lineWidth: CGFloat = 12
    var showsLabel = true
    @State private var progress: Double = 0

    var body: some View {
        ZStack {
            Circle().stroke(.white.opacity(0.08), lineWidth: lineWidth)
            Circle()
                .trim(from: 0, to: progress)
                .stroke(AngularGradient(colors: [Theme.dusk, Theme.scoreColor(score), Theme.dusk], center: .center),
                        style: StrokeStyle(lineWidth: lineWidth, lineCap: .round))
                .rotationEffect(.degrees(-90))
                .shadow(color: Theme.scoreColor(score).opacity(0.6), radius: 8)
            if showsLabel {
                VStack(spacing: 0) {
                    Text("\(Int(progress * 100))")
                        .font(.clock(34, weight: .semibold))
                        .contentTransition(.numericText())
                    Text("score").font(.caption2.weight(.medium)).foregroundStyle(Theme.secondaryText)
                }
            }
        }
        .onAppear {
            withAnimation(.spring(response: 1.4, dampingFraction: 0.85).delay(0.15)) {
                progress = Double(score) / 100
            }
        }
        .onChange(of: score) { _, new in
            withAnimation(.spring(response: 0.8, dampingFraction: 0.85)) { progress = Double(new) / 100 }
        }
    }
}

/// Circle with someone's initials.
struct AvatarView: View {
    let name: String
    var size: CGFloat = 40
    var hue: Double = 0.7
    var body: some View {
        let initials = name.split(separator: " ").prefix(2).compactMap(\.first).map(String.init).joined()
        Text(initials.uppercased())
            .font(.system(size: size * 0.38, weight: .semibold, design: .rounded))
            .foregroundStyle(.white)
            .frame(width: size, height: size)
            .background(
                LinearGradient(colors: [Color(hue: hue, saturation: 0.55, brightness: 0.75),
                                        Color(hue: hue + 0.08, saturation: 0.6, brightness: 0.45)],
                               startPoint: .topLeading, endPoint: .bottomTrailing),
                in: Circle())
            .overlay(Circle().strokeBorder(.white.opacity(0.2)))
    }
}

/// Section heading used across screens.
struct SectionTitle: View {
    let text: String
    var body: some View {
        Text(text.uppercased())
            .font(.caption.weight(.semibold))
            .tracking(1.4)
            .foregroundStyle(Theme.secondaryText)
            .frame(maxWidth: .infinity, alignment: .leading)
    }
}

/// Label + value used in stat grids.
struct StatTile: View {
    let title: String
    let value: String
    var icon: String
    var tint: Color = Theme.dawn
    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            Image(systemName: icon).font(.callout.weight(.semibold)).foregroundStyle(tint)
                .symbolRenderingMode(.hierarchical)
            Text(value).font(.display(22, weight: .semibold)).contentTransition(.numericText())
            Text(title).font(.caption).foregroundStyle(Theme.secondaryText)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(16)
        .background(Theme.card, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 20, style: .continuous).strokeBorder(Theme.stroke))
    }
}

/// Fades and lifts content in when it appears, staggered by index.
struct RiseIn: ViewModifier {
    let index: Int
    @State private var shown = false
    func body(content: Content) -> some View {
        content
            .opacity(shown ? 1 : 0)
            .offset(y: shown ? 0 : 18)
            .blur(radius: shown ? 0 : 6)
            .onAppear {
                withAnimation(.spring(response: 0.7, dampingFraction: 0.85).delay(Double(index) * 0.06)) { shown = true }
            }
    }
}

extension View {
    func riseIn(_ index: Int = 0) -> some View { modifier(RiseIn(index: index)) }
}

/// Runs something that can fail and puts what went wrong in `problem`. Returns whether it worked.
@MainActor @discardableResult
func attempt(_ problem: Binding<String?>, _ work: () async throws -> Void) async -> Bool {
    do {
        try await work()
        return true
    } catch is CancellationError {
        return false
    } catch {
        problem.wrappedValue = (error as? BackendError)?.message ?? "Something went wrong. Please try again."
        return false
    }
}

extension View {
    /// Shows `problem` as an alert until it's dismissed.
    func problemAlert(_ problem: Binding<String?>) -> some View {
        alert(problem.wrappedValue ?? "", isPresented: Binding(get: { problem.wrappedValue != nil }, set: { if !$0 { problem.wrappedValue = nil } })) {
            Button("OK", role: .cancel) {}
        }
    }
}
