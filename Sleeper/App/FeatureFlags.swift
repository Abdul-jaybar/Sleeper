import Foundation

/// Switches for features that aren't ready for the App Store yet.
enum FeatureFlags {
    /// The Friends feed runs on sample data until real accounts exist.
    /// It shows in debug builds so it can be tried, and is hidden in release
    /// (App Store / TestFlight) builds so review never sees placeholder people.
    static let friendsFeed: Bool = {
        #if DEBUG
        return true
        #else
        return false
        #endif
    }()
}
