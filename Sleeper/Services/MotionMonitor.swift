import CoreMotion

/// If the phone lies on the mattress, small accelerations show tossing and turning.
/// On a nightstand it simply reads close to zero.
final class MotionMonitor {
    var onMovement: ((Double) -> Void)?
    private let manager = CMMotionManager()
    private let queue = OperationQueue()
    private var peak = 0.0
    private var lastReport = Date()

    func start() {
        guard manager.isDeviceMotionAvailable, !manager.isDeviceMotionActive else { return }
        queue.maxConcurrentOperationCount = 1
        queue.qualityOfService = .utility
        manager.deviceMotionUpdateInterval = 0.1
        manager.startDeviceMotionUpdates(to: queue) { [weak self] motion, _ in
            guard let self, let a = motion?.userAcceleration else { return }
            let magnitude = sqrt(a.x * a.x + a.y * a.y + a.z * a.z)
            self.peak = max(self.peak, magnitude)
            if Date().timeIntervalSince(self.lastReport) >= 1 {
                self.onMovement?(min(1, max(0, (self.peak - 0.008) * 12)))
                self.peak = 0
                self.lastReport = Date()
            }
        }
    }

    func stop() { manager.stopDeviceMotionUpdates() }
}
