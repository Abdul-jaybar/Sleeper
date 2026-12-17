import AVFoundation
import SwiftUI

/// Looping timelapse player with speed controls.
struct TimelapseCard: View {
    let url: URL
    @State private var speed: Float = 1
    @StateObject private var player = LoopingPlayer()

    var body: some View {
        VStack(spacing: 12) {
            LoopingVideoView(player: player.player)
                .aspectRatio(9 / 16, contentMode: .fit)
                .frame(maxHeight: 460)
                .clipShape(RoundedRectangle(cornerRadius: 28, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 28, style: .continuous).strokeBorder(Theme.stroke))
                .overlay(alignment: .topLeading) {
                    Label("Timelapse", systemImage: "moon.stars.fill")
                        .font(.caption.weight(.semibold))
                        .padding(.horizontal, 10).padding(.vertical, 6)
                        .background(.ultraThinMaterial, in: Capsule())
                        .padding(12)
                }
                .shadow(color: Theme.dusk.opacity(0.35), radius: 24, y: 10)
                .onTapGesture {
                    Haptics.shared.tap()
                    player.togglePause()
                }
            ChipRow(options: [Float(0.5), 1, 2, 4], selection: $speed) { $0 == 0.5 ? "½×" : "\(Int($0))×" }
                .frame(maxWidth: 260)
        }
        .onAppear { player.load(url) }
        .onDisappear { player.player.pause() }
        .onChange(of: speed) { _, new in player.setRate(new) }
    }
}

@MainActor
final class LoopingPlayer: ObservableObject {
    let player = AVQueuePlayer()
    private var looper: AVPlayerLooper?
    private var rate: Float = 1

    func load(_ url: URL) {
        guard looper == nil else { player.playImmediately(atRate: rate); return }
        player.isMuted = true
        player.preventsDisplaySleepDuringVideoPlayback = false
        looper = AVPlayerLooper(player: player, templateItem: AVPlayerItem(url: url))
        player.playImmediately(atRate: rate)
    }

    func setRate(_ value: Float) {
        rate = value
        player.rate = value
    }

    func togglePause() {
        if player.rate == 0 { player.playImmediately(atRate: rate) } else { player.pause() }
    }
}

struct LoopingVideoView: UIViewRepresentable {
    let player: AVPlayer

    final class PlayerView: UIView {
        override class var layerClass: AnyClass { AVPlayerLayer.self }
        var playerLayer: AVPlayerLayer { layer as! AVPlayerLayer }
    }

    func makeUIView(context: Context) -> PlayerView {
        let view = PlayerView()
        view.playerLayer.player = player
        view.playerLayer.videoGravity = .resizeAspectFill
        view.backgroundColor = .black
        return view
    }

    func updateUIView(_ uiView: PlayerView, context: Context) {}
}
