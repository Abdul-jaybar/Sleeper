import AVFoundation
import CoreImage
import UIKit

/// Films the night as a timelapse: one frame every few seconds, written straight to a
/// fragmented QuickTime file so the video survives even if the app is closed overnight.
/// Also measures how much the picture changes, as a rough movement signal.
final class TimelapseRecorder: NSObject, AVCaptureVideoDataOutputSampleBufferDelegate {
    let session = AVCaptureSession()

    /// Called about once a second with movement between 0 and 1 (camera queue).
    var onMovement: ((Double) -> Void)?
    /// Called on the camera queue each time a frame is saved.
    var onFrameSaved: ((Int) -> Void)?

    private let queue = DispatchQueue(label: "app.sleeper.camera", qos: .utility)
    private let ciContext = CIContext(options: [.cacheIntermediates: false, .priorityRequestLow: true])
    private var writer: AVAssetWriter?
    private var writerInput: AVAssetWriterInput?
    private var adaptor: AVAssetWriterInputPixelBufferAdaptor?
    private var recording = false
    private var lastFrameTime: CFTimeInterval = 0
    private var lastMotionTime: CFTimeInterval = 0
    private var previousGrid: [UInt8] = []
    private var frameIndex: Int64 = 0
    private var interval: TimeInterval = 15
    private var nightBoost = true
    private var startDate = Date()
    private var fileName = "night.mov"
    private var configuredFront: Bool?
    private let outputFPS: Int32 = 30

    // MARK: Setup

    func configure(front: Bool) throws {
        if configuredFront == front { return }
        session.beginConfiguration()
        session.automaticallyConfiguresApplicationAudioSession = false
        session.inputs.forEach { session.removeInput($0) }
        session.outputs.forEach { session.removeOutput($0) }
        session.sessionPreset = session.canSetSessionPreset(.hd1280x720) ? .hd1280x720 : .vga640x480

        guard let device = AVCaptureDevice.default(.builtInWideAngleCamera, for: .video, position: front ? .front : .back) else {
            session.commitConfiguration()
            throw RecorderError.noCamera
        }
        let input = try AVCaptureDeviceInput(device: device)
        if session.canAddInput(input) { session.addInput(input) }

        let output = AVCaptureVideoDataOutput()
        output.videoSettings = [kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_420YpCbCr8BiPlanarFullRange]
        output.alwaysDiscardsLateVideoFrames = true
        output.setSampleBufferDelegate(self, queue: queue)
        if session.canAddOutput(output) { session.addOutput(output) }
        if let connection = output.connection(with: .video) {
            if connection.isVideoRotationAngleSupported(90) { connection.videoRotationAngle = 90 }
            if front, connection.isVideoMirroringSupported {
                connection.automaticallyAdjustsVideoMirroring = false
                connection.isVideoMirrored = true
            }
        }
        session.commitConfiguration()

        // Run the camera as slowly as the hardware allows to save battery, and let it see in the dark.
        do {
            try device.lockForConfiguration()
            if let range = device.activeFormat.videoSupportedFrameRateRanges.min(by: { $0.minFrameRate < $1.minFrameRate }) {
                device.activeVideoMinFrameDuration = range.maxFrameDuration
                device.activeVideoMaxFrameDuration = range.maxFrameDuration
            }
            if device.isLowLightBoostSupported { device.automaticallyEnablesLowLightBoostWhenAvailable = true }
            device.unlockForConfiguration()
        } catch {
            // Not fatal: the camera just runs at its normal rate.
        }
        configuredFront = front
    }

    /// Shows the live camera without recording, for framing the shot.
    func startPreview() {
        queue.async { [session] in if !session.isRunning { session.startRunning() } }
    }

    func stopPreview() {
        queue.async { [weak self] in
            guard let self, !self.recording else { return }
            self.session.stopRunning()
        }
    }

    // MARK: Recording

    func start(interval: TimeInterval, nightBoost: Bool, fileName: String) {
        queue.async { [self] in
            self.interval = interval
            self.nightBoost = nightBoost
            self.fileName = fileName
            self.frameIndex = 0
            self.lastFrameTime = 0
            self.previousGrid = []
            self.startDate = Date()
            self.writer = nil
            self.recording = true
            if !session.isRunning { session.startRunning() }
        }
    }

    /// Finishes the file and returns its name, or nil if nothing was filmed.
    func stop() async -> String? {
        await withCheckedContinuation { continuation in
            queue.async { [self] in
                recording = false
                session.stopRunning()
                guard let writer, let writerInput, writer.status == .writing, frameIndex > 0 else {
                    self.writer = nil
                    continuation.resume(returning: nil)
                    return
                }
                writerInput.markAsFinished()
                let name = fileName
                writer.finishWriting {
                    continuation.resume(returning: writer.status == .completed ? name : nil)
                }
                self.writer = nil
            }
        }
    }

    // MARK: Frames

    func captureOutput(_ output: AVCaptureOutput, didOutput sampleBuffer: CMSampleBuffer, from connection: AVCaptureConnection) {
        guard recording, let pixelBuffer = CMSampleBufferGetImageBuffer(sampleBuffer) else { return }
        let now = CACurrentMediaTime()
        if now - lastMotionTime >= 1 {
            lastMotionTime = now
            measureMotion(pixelBuffer)
        }
        if frameIndex == 0 || now - lastFrameTime >= interval {
            lastFrameTime = now
            writeFrame(pixelBuffer)
        }
    }

    private func measureMotion(_ buffer: CVPixelBuffer) {
        CVPixelBufferLockBaseAddress(buffer, .readOnly)
        defer { CVPixelBufferUnlockBaseAddress(buffer, .readOnly) }
        guard let base = CVPixelBufferGetBaseAddressOfPlane(buffer, 0) else { return }
        let width = CVPixelBufferGetWidthOfPlane(buffer, 0)
        let height = CVPixelBufferGetHeightOfPlane(buffer, 0)
        let rowBytes = CVPixelBufferGetBytesPerRowOfPlane(buffer, 0)
        let luma = base.assumingMemoryBound(to: UInt8.self)
        let cols = 32, rows = 24
        var grid = [UInt8](repeating: 0, count: cols * rows)
        for r in 0..<rows {
            let y = (r * height) / rows + height / (rows * 2)
            for c in 0..<cols {
                let x = (c * width) / cols + width / (cols * 2)
                grid[r * cols + c] = luma[y * rowBytes + x]
            }
        }
        defer { previousGrid = grid }
        guard previousGrid.count == grid.count else { return }
        var diff = 0
        var changed = 0
        for i in 0..<grid.count {
            let d = abs(Int(grid[i]) - Int(previousGrid[i]))
            diff += d
            if d > 12 { changed += 1 }
        }
        // Mix average change with how much of the frame changed, ignoring sensor noise.
        let average = Double(diff) / Double(grid.count) / 255
        let area = Double(changed) / Double(grid.count)
        let value = min(1, max(0, (average - 0.01) * 10) * 0.4 + area * 1.6)
        onMovement?(value)
    }

    private func writeFrame(_ buffer: CVPixelBuffer) {
        if writer == nil { setUpWriter(width: CVPixelBufferGetWidth(buffer), height: CVPixelBufferGetHeight(buffer)) }
        guard let writer, writer.status == .writing, let writerInput, let adaptor,
              writerInput.isReadyForMoreMediaData, let pool = adaptor.pixelBufferPool else { return }

        var image = CIImage(cvPixelBuffer: buffer)
        if nightBoost {
            image = image
                .applyingFilter("CINoiseReduction", parameters: ["inputNoiseLevel": 0.03, "inputSharpness": 0.3])
                .applyingFilter("CIExposureAdjust", parameters: [kCIInputEVKey: 1.4])
                .applyingFilter("CIGammaAdjust", parameters: ["inputPower": 0.8])
        }
        if let overlay = makeOverlay(size: image.extent.size) {
            image = overlay.composited(over: image)
        }

        var output: CVPixelBuffer?
        CVPixelBufferPoolCreatePixelBuffer(nil, pool, &output)
        guard let output else { return }
        ciContext.render(image, to: output)
        if adaptor.append(output, withPresentationTime: CMTime(value: frameIndex, timescale: outputFPS)) {
            frameIndex += 1
            onFrameSaved?(Int(frameIndex))
        }
    }

    private func setUpWriter(width: Int, height: Int) {
        let url = FileStore.timelapseFolder.appendingPathComponent(fileName)
        try? FileManager.default.removeItem(at: url)
        guard let writer = try? AVAssetWriter(outputURL: url, fileType: .mov) else { return }
        // Fragments keep the movie playable even if the night is cut short.
        writer.movieFragmentInterval = CMTime(seconds: 30, preferredTimescale: 600)
        let settings: [String: Any] = [
            AVVideoCodecKey: AVVideoCodecType.h264,
            AVVideoWidthKey: width,
            AVVideoHeightKey: height,
            AVVideoCompressionPropertiesKey: [AVVideoAverageBitRateKey: 5_000_000],
        ]
        let input = AVAssetWriterInput(mediaType: .video, outputSettings: settings)
        input.expectsMediaDataInRealTime = false
        let adaptor = AVAssetWriterInputPixelBufferAdaptor(
            assetWriterInput: input,
            sourcePixelBufferAttributes: [
                kCVPixelBufferPixelFormatTypeKey as String: kCVPixelFormatType_32BGRA,
                kCVPixelBufferWidthKey as String: width,
                kCVPixelBufferHeightKey as String: height,
            ])
        guard writer.canAdd(input) else { return }
        writer.add(input)
        guard writer.startWriting() else { return }
        writer.startSession(atSourceTime: .zero)
        self.writer = writer
        self.writerInput = input
        self.adaptor = adaptor
    }

    /// The clock badge burned into every frame: time of night plus time asleep.
    private func makeOverlay(size: CGSize) -> CIImage? {
        let scale = size.width / 390
        let badgeSize = CGSize(width: 190 * scale, height: 64 * scale)
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        format.opaque = false
        let renderer = UIGraphicsImageRenderer(size: badgeSize, format: format)
        let elapsed = Date().timeIntervalSince(startDate)
        let image = renderer.image { _ in
            let rect = CGRect(origin: .zero, size: badgeSize)
            UIColor(white: 0, alpha: 0.45).setFill()
            UIBezierPath(roundedRect: rect, cornerRadius: 18 * scale).fill()
            let timeFont = UIFont.systemFont(ofSize: 26 * scale, weight: .semibold).rounded
            let smallFont = UIFont.systemFont(ofSize: 12 * scale, weight: .medium).rounded
            let time = Date().formatted(date: .omitted, time: .shortened)
            (time as NSString).draw(at: CGPoint(x: 16 * scale, y: 8 * scale),
                                    withAttributes: [.font: timeFont, .foregroundColor: UIColor.white])
            ("☾ SLEEPER · \(elapsed.sleepText)" as NSString).draw(
                at: CGPoint(x: 16 * scale, y: 40 * scale),
                withAttributes: [.font: smallFont, .foregroundColor: UIColor(white: 1, alpha: 0.75)])
        }
        guard let cg = image.cgImage else { return nil }
        let margin = 20 * scale
        return CIImage(cgImage: cg).transformed(by: CGAffineTransform(translationX: margin, y: margin))
    }

    enum RecorderError: Error { case noCamera }
}

extension UIFont {
    var rounded: UIFont {
        guard let descriptor = fontDescriptor.withDesign(.rounded) else { return self }
        return UIFont(descriptor: descriptor, size: pointSize)
    }
}
