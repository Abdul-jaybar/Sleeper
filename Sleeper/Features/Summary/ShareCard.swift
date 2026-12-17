import SwiftUI

/// The story-sized image people post. Works for both modes, and never shows video frames.
struct ShareCardView: View {
    let duration: TimeInterval
    let score: Int
    let bedtime: Date
    let wake: Date
    let snoreMinutes: Int
    let movement: [Double]
    let name: String

    var body: some View {
        ZStack {
            LinearGradient(colors: [Theme.ink, Theme.twilight, Theme.sunrise.opacity(0.85)],
                           startPoint: .top, endPoint: .bottom)
            Circle()
                .fill(RadialGradient(colors: [Theme.dawn.opacity(0.9), .clear], center: .center, startRadius: 0, endRadius: 200))
                .frame(width: 420, height: 420)
                .offset(y: 300)
            VStack(spacing: 18) {
                HStack {
                    Text("☾ SLEEPER").font(.system(size: 15, weight: .heavy, design: .rounded)).tracking(3)
                    Spacer()
                    Text(wake.formatted(.dateTime.month(.abbreviated).day())).font(.system(size: 15, weight: .semibold, design: .rounded))
                }
                .foregroundStyle(.white.opacity(0.8))
                Spacer()
                Text(name.isEmpty ? "I slept" : "\(name) slept")
                    .font(.system(size: 26, weight: .semibold, design: .rounded))
                    .foregroundStyle(.white.opacity(0.8))
                Text(duration.sleepText)
                    .font(.system(size: 92, weight: .bold, design: .rounded))
                    .foregroundStyle(.white)
                    .minimumScaleFactor(0.5)
                    .lineLimit(1)
                Text("\(bedtime.clockText)  →  \(wake.clockText)")
                    .font(.system(size: 20, weight: .medium, design: .rounded).monospacedDigit())
                    .foregroundStyle(.white.opacity(0.75))
                MiniWave(values: movement)
                    .frame(height: 70)
                    .padding(.vertical, 10)
                HStack(spacing: 28) {
                    stat("\(score)", "score")
                    stat(TimeInterval(snoreMinutes * 60).sleepText, "snoring")
                }
                Spacer()
                Text("How long did you sleep?")
                    .font(.system(size: 15, weight: .semibold, design: .rounded))
                    .foregroundStyle(.white.opacity(0.85))
                    .padding(.horizontal, 18).padding(.vertical, 10)
                    .background(.white.opacity(0.18), in: Capsule())
            }
            .padding(34)
        }
        .frame(width: 360, height: 640)
    }

    private func stat(_ value: String, _ label: String) -> some View {
        VStack(spacing: 2) {
            Text(value).font(.system(size: 30, weight: .bold, design: .rounded)).foregroundStyle(.white)
            Text(label).font(.system(size: 13, weight: .medium, design: .rounded)).foregroundStyle(.white.opacity(0.7))
        }
    }
}

/// Smooth sparkline of a night's movement.
struct MiniWave: View {
    let values: [Double]
    var color: Color = .white

    var body: some View {
        GeometryReader { geo in
            let samples = resample(values, to: 48)
            Path { path in
                guard samples.count > 1 else { return }
                let step = geo.size.width / CGFloat(samples.count - 1)
                for (i, v) in samples.enumerated() {
                    let point = CGPoint(x: CGFloat(i) * step, y: geo.size.height * (1 - CGFloat(min(1, v * 1.6)) * 0.9) - 2)
                    if i == 0 { path.move(to: point) } else {
                        let prev = CGPoint(x: CGFloat(i - 1) * step, y: geo.size.height * (1 - CGFloat(min(1, samples[i - 1] * 1.6)) * 0.9) - 2)
                        let mid = CGPoint(x: (prev.x + point.x) / 2, y: (prev.y + point.y) / 2)
                        path.addQuadCurve(to: mid, control: prev)
                        if i == samples.count - 1 { path.addLine(to: point) }
                    }
                }
            }
            .stroke(color.opacity(0.9), style: StrokeStyle(lineWidth: 2.5, lineCap: .round, lineJoin: .round))
        }
    }

    private func resample(_ values: [Double], to count: Int) -> [Double] {
        guard values.count > count else { return values.isEmpty ? [0.1, 0.1] : values }
        let size = Double(values.count) / Double(count)
        return (0..<count).map { i in
            let slice = values[Int(Double(i) * size)..<min(values.count, Int(Double(i + 1) * size))]
            return slice.isEmpty ? 0 : slice.reduce(0, +) / Double(slice.count)
        }
    }
}

/// Renders the share card and hands it to the share sheet.
struct StoryShareButton: View {
    let session: SleepSession
    let name: String
    @State private var image: Image?

    var body: some View {
        Group {
            if let image {
                ShareLink(item: image, preview: SharePreview("My night on Sleeper", image: image)) {
                    label
                }
                .simultaneousGesture(TapGesture().onEnded { Haptics.shared.tap() })
            } else {
                label.opacity(0.5)
            }
        }
        .buttonStyle(SquishStyle())
        .foregroundStyle(.white)
        .task { render() }
    }

    private var label: some View {
        Label("Story card", systemImage: "square.and.arrow.up")
            .frame(maxWidth: .infinity).padding(.vertical, 15)
            .background(.white.opacity(0.08), in: Capsule())
    }

    @MainActor private func render() {
        let card = ShareCardView(duration: session.duration, score: session.score, bedtime: session.start,
                                 wake: session.end ?? .now, snoreMinutes: session.snoreMinutes.count,
                                 movement: session.movementByMinute, name: name)
        let renderer = ImageRenderer(content: card)
        renderer.scale = 3
        if let ui = renderer.uiImage { image = Image(uiImage: ui) }
    }
}
