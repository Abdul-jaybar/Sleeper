import SwiftUI

/// A night as it appears in the friends feed.
struct FeedPost: Identifiable, Hashable {
    let id: UUID
    var name: String
    var hue: Double
    var isMe: Bool
    var bedtime: Date
    var wake: Date
    var score: Int
    var snoreMinutes: Int
    var movement: [Double]
    var isAnonymous: Bool
    var caption: String
    var zzzCount: Int
    var gaveZzz: Bool
    var comments: [FeedComment]
    var timelapseFile: String?

    var duration: TimeInterval { wake.timeIntervalSince(bedtime) }
}

struct FeedComment: Identifiable, Hashable {
    let id = UUID()
    var name: String
    var text: String
}

struct Friend: Identifiable, Hashable {
    let id = UUID()
    var name: String
    var hue: Double
    var weekHours: Double
    var streak: Int
    var asleepNow: Bool
}

/// Friends, the feed and the weekly leaderboard.
///
/// This first version keeps everything on the device and fills the feed with sample
/// friends, so the whole experience can be tried before a server exists. Swap this class
/// for a backend-backed one (see docs/PLAN.md) without touching the screens.
@MainActor
final class SocialService: ObservableObject {
    @Published private(set) var posts: [FeedPost] = []
    @Published private(set) var friends: [Friend] = []
    let isSampleData = true

    init() { seed() }

    func share(_ session: SleepSession, name: String, anonymous: Bool, caption: String) {
        guard let end = session.end else { return }
        posts.removeAll { $0.id == session.id }
        let post = FeedPost(
            id: session.id, name: name.isEmpty ? "You" : name, hue: 0.72, isMe: true,
            bedtime: session.start, wake: end, score: session.score,
            snoreMinutes: session.snoreMinutes.count, movement: session.movementByMinute,
            isAnonymous: anonymous || session.timelapseURL == nil, caption: caption,
            zzzCount: 0, gaveZzz: false, comments: [],
            timelapseFile: anonymous ? nil : session.timelapseFileName)
        withAnimation(.spring(response: 0.5, dampingFraction: 0.8)) { posts.insert(post, at: 0) }
        session.sharedToFeed = true
    }

    func toggleZzz(_ post: FeedPost) {
        guard let index = posts.firstIndex(where: { $0.id == post.id }) else { return }
        posts[index].gaveZzz.toggle()
        posts[index].zzzCount += posts[index].gaveZzz ? 1 : -1
    }

    func comment(on post: FeedPost, name: String, text: String) {
        guard let index = posts.firstIndex(where: { $0.id == post.id }), !text.isEmpty else { return }
        posts[index].comments.append(FeedComment(name: name.isEmpty ? "You" : name, text: text))
    }

    func nudge(_ friend: Friend) {
        Haptics.shared.success()
    }

    private func seed() {
        let samples: [(String, Double, Double, Int, Int, String, Int)] = [
            ("Maya Chen", 0.02, 9.1, 92, 0, "hibernation arc 🐻", 34),
            ("Jordan Ali", 0.55, 4.6, 41, 38, "exam szn. do not perceive me", 12),
            ("Sam Rivera", 0.33, 7.8, 84, 6, "", 21),
            ("Priya N", 0.88, 8.4, 88, 0, "sunrise alarm actually slaps", 17),
            ("Leo Park", 0.12, 2.3, 18, 4, "it's fine. everything is fine.", 56),
        ]
        let cal = Calendar.current
        posts = samples.enumerated().map { index, sample in
            let wake = cal.date(byAdding: .minute, value: -(index * 47 + 25), to: .now) ?? .now
            let bedtime = wake.addingTimeInterval(-sample.2 * 3600)
            let minutes = Int(sample.2 * 60)
            var level = 0.1
            let movement: [Double] = (0..<minutes).map { i in
                level = max(0, min(1, level + Double.random(in: -0.06...0.06)))
                let cycle = 0.5 + 0.5 * sin(Double(i) / 90 * 2 * .pi)
                return level * 0.4 + cycle * 0.25 * Double.random(in: 0.3...1)
            }
            return FeedPost(
                id: UUID(), name: sample.0, hue: sample.1, isMe: false, bedtime: bedtime, wake: wake,
                score: sample.3, snoreMinutes: sample.4, movement: movement, isAnonymous: index % 2 == 1,
                caption: sample.5, zzzCount: sample.6, gaveZzz: false,
                comments: index == 1 ? [FeedComment(name: "Maya Chen", text: "go to bed 😭")] : [],
                timelapseFile: nil)
        }
        friends = [
            Friend(name: "Maya Chen", hue: 0.02, weekHours: 61.5, streak: 12, asleepNow: false),
            Friend(name: "Priya N", hue: 0.88, weekHours: 57.2, streak: 5, asleepNow: true),
            Friend(name: "Sam Rivera", hue: 0.33, weekHours: 52.9, streak: 3, asleepNow: true),
            Friend(name: "Jordan Ali", hue: 0.55, weekHours: 38.4, streak: 0, asleepNow: false),
            Friend(name: "Leo Park", hue: 0.12, weekHours: 29.0, streak: 0, asleepNow: false),
        ]
    }
}
