import Foundation

/// Switches for features that aren't ready for the App Store yet.
enum FeatureFlags {
    /// Friends need a server (see supabase/README.md). Without one, debug builds show sample people so
    /// the screens can be tried, and release (App Store / TestFlight) builds hide the tab so review
    /// never sees placeholder people.
    static let friendsFeed: Bool = {
        if BackendConfig.current != nil { return true }
        #if DEBUG
        return true
        #else
        return false
        #endif
    }()
}
