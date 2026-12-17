import AVFoundation
import SwiftUI

/// Live camera so people can prop the phone up and check they are in the shot.
struct CameraFramingSheet: View {
    @Binding var front: Bool
    let recorder: TimelapseRecorder
    @Environment(\.dismiss) private var dismiss
    @State private var allowed: Bool?
    @AppStorage(Pref.nightBoost) private var nightBoost = true

    var body: some View {
        NavigationStack {
            ZStack {
                Theme.ink.ignoresSafeArea()
                VStack(spacing: 18) {
                    ZStack {
                        if allowed == true {
                            CameraPreview(session: recorder.session)
                                .clipShape(RoundedRectangle(cornerRadius: 32, style: .continuous))
                                .overlay(alignment: .bottomLeading) {
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(Date.now.clockText).font(.clock(22, weight: .semibold))
                                        Text("☾ SLEEPER").font(.caption2.weight(.semibold)).opacity(0.75)
                                    }
                                    .padding(12)
                                    .background(.black.opacity(0.45), in: RoundedRectangle(cornerRadius: 16))
                                    .padding(16)
                                }
                                .transition(.opacity)
                        } else if allowed == false {
                            ContentUnavailableView("Camera is off",
                                                   systemImage: "video.slash.fill",
                                                   description: Text("Turn on camera access for Sleeper in Settings to film your night, or sleep in Anonymous mode."))
                        } else {
                            ProgressView()
                        }
                    }
                    .frame(maxHeight: .infinity)
                    .background(Theme.night, in: RoundedRectangle(cornerRadius: 32, style: .continuous))

                    Text("Lean your iPhone against something on your nightstand, plugged in, with your bed in view. The clock badge is added to every frame.")
                        .font(.footnote)
                        .foregroundStyle(Theme.secondaryText)
                        .multilineTextAlignment(.center)

                    HStack(spacing: 12) {
                        Button {
                            Haptics.shared.tap()
                            front.toggle()
                            try? recorder.configure(front: front)
                            recorder.startPreview()
                        } label: {
                            Label(front ? "Front camera" : "Back camera", systemImage: "arrow.triangle.2.circlepath.camera.fill")
                                .frame(maxWidth: .infinity).padding(.vertical, 14)
                                .background(.white.opacity(0.08), in: Capsule())
                        }
                        Toggle(isOn: $nightBoost) { Label("Night boost", systemImage: "sparkles") }
                            .toggleStyle(.button)
                            .padding(.vertical, 6)
                    }
                    .buttonStyle(SquishStyle())
                    .foregroundStyle(.white)
                    .font(.subheadline.weight(.semibold))
                }
                .padding(20)
            }
            .navigationTitle("Frame your shot")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
        }
        .task {
            let ok = await Permissions.camera()
            if ok {
                try? recorder.configure(front: front)
                recorder.startPreview()
            }
            withAnimation { allowed = ok }
        }
        .onDisappear { recorder.stopPreview() }
    }
}

struct CameraPreview: UIViewRepresentable {
    let session: AVCaptureSession

    final class PreviewView: UIView {
        override class var layerClass: AnyClass { AVCaptureVideoPreviewLayer.self }
        var previewLayer: AVCaptureVideoPreviewLayer { layer as! AVCaptureVideoPreviewLayer }
    }

    func makeUIView(context: Context) -> PreviewView {
        let view = PreviewView()
        view.previewLayer.session = session
        view.previewLayer.videoGravity = .resizeAspectFill
        return view
    }

    func updateUIView(_ uiView: PreviewView, context: Context) {}
}
