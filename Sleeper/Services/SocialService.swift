import SwiftUI

/// A night as it appears in the friends feed.
struct FeedPost: Identifiable, Hashable {
    let id: UUID
    var ownerID: UUID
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
    /// Only ever set on your own nights: videos aren't uploaded.
    var timelapseFile: String?

    var duration: TimeInterval { wake.timeIntervalSince(bedtime) }
}

struct FeedComment: Identifiable, Hashable {
    var id = UUID()
    var authorID = UUID()
    var name: String
    var text: String
    var isMe = false
}

struct Friend: Identifiable, Hashable {
    var id = UUID()
    var name: String
    var hue: Double
    var weekHours: Double
    var streak: Int
    var asleepNow: Bool
}

struct FriendRequest: Identifiable, Hashable {
    let id: UUID
    var name: String
    var hue: Double
}

/// What friends see about you apart from posted nights.
struct SocialStats: Equatable {
    var weekHours: Double = 0
    var streak: Int = 0
    /// Set while a night is running.
    var asleepSince: Date?
}

/// Friends, the feed and the weekly leaderboard.
///
/// With a server set up (see supabase/README.md) this talks to real friends. Without one it fills the
/// feed with sample people so the screens can still be tried in debug builds.
@MainActor
final class SocialService: ObservableObject {
    enum Phase: Equatable {
        /// No server in this build: sample friends.
        case sample
        /// There is a server, but this person hasn't turned Friends on.
        case off
        case loading
        case ready
    }

    @Published private(set) var phase: Phase
    @Published private(set) var posts: [FeedPost] = []
    @Published private(set) var friends: [Friend] = []
    @Published private(set) var requests: [FriendRequest] = []
    /// Names of friends who told you to go to bed, until you wave it away.
    @Published private(set) var nudges: [String] = []
    @Published private(set) var code = ""
    @Published private(set) var stats = SocialStats()

    private let backend: Backend?
    private let defaults: UserDefaults
    private var newestNudge = 0

    var isSampleData: Bool { phase == .sample }
    var hasAccount: Bool { phase == .loading || phase == .ready }

    convenience init() {
        self.init(backend: BackendConfig.current.map { Backend(config: $0) })
    }

    init(backend: Backend?, defaults: UserDefaults = .standard) {
        self.backend = backend
        self.defaults = defaults
        phase = backend.map { $0.hasAccount ? .loading : .off } ?? .sample
        if backend == nil { seed() }
    }

    // MARK: Account

    func join(name: String) async throws {
        try await reach { backend in
            try await backend.createAccount()
            self.defaults.set(name, forKey: Pref.displayName)
            self.phase = .loading
            try await self.pushMe(to: backend)
            try await self.load(from: backend)
        }
    }

    func refresh() async throws {
        guard hasAccount else { return }
        try await reach { try await self.load(from: $0) }
    }

    /// Call when a night starts or ends, or your name changes.
    func update(_ stats: SocialStats) async throws {
        self.stats = stats
        guard hasAccount else { return }
        try await reach { try await self.pushMe(to: $0) }
    }

    func deleteAccount() async throws {
        try await reach {
            try await $0.deleteAccount()
            self.leave()
        }
    }

    private func leave() {
        phase = .off
        posts = []; friends = []; requests = []; nudges = []
        code = ""; newestNudge = 0
        defaults.removeObject(forKey: Self.videosKey)
        defaults.removeObject(forKey: Self.nudgeKey)
    }

    private func pushMe(to backend: Backend) async throws {
        let saved = (defaults.string(forKey: Pref.displayName) ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        try await backend.run("update_me", [
            "p_name": saved.isEmpty ? "Sleeper" : String(saved.prefix(40)),
            "p_hue": hue,
            "p_week_hours": min(168, max(0, stats.weekHours)),
            "p_streak": stats.streak,
            "p_asleep_since": stats.asleepSince.map { $0.formatted(.iso8601) },
        ])
    }

    /// Your colour, picked once.
    var hue: Double {
        if let saved = defaults.object(forKey: Self.hueKey) as? Double { return saved }
        let picked = backend == nil ? 0.72 : Double.random(in: 0..<1)
        defaults.set(picked, forKey: Self.hueKey)
        return picked
    }

    // MARK: Friends

    /// Returns what to tell the person.
    func addFriend(code: String) async throws -> String {
        var status = ""
        try await reach {
            status = try await $0.call("add_friend", ["p_code": code])
            try await self.load(from: $0)
        }
        return status == "friends" ? "You're friends now." : "Request sent. They'll show up here once they accept."
    }

    func answer(_ request: FriendRequest, accept: Bool) async throws {
        try await change("answer_request", ["p_from": request.id.uuidString, "p_accept": accept])
    }

    func remove(_ friend: Friend) async throws {
        try await change("remove_friend", ["p_user": friend.id.uuidString])
    }

    func block(_ person: UUID) async throws {
        try await change("block_person", ["p_user": person.uuidString])
    }

    func resetCode() async throws {
        try await change("reset_code")
    }

    func nudge(_ friend: Friend) async throws {
        try await reach { try await $0.run("nudge", ["p_user": friend.id.uuidString]) }
    }

    func dismissNudges() {
        defaults.set(newestNudge, forKey: Self.nudgeKey)
        nudges = []
    }

    // MARK: Nights

    /// Post a night. Friends get the numbers, never the video.
    func share(_ session: SleepSession, name: String, anonymous: Bool, caption: String) async throws {
        guard let end = session.end else { return }
        let video = anonymous ? nil : session.timelapseFileName
        if backend == nil {
            posts.removeAll { $0.id == session.id }
            let post = FeedPost(
                id: session.id, ownerID: UUID(), name: name.isEmpty ? "You" : name, hue: hue, isMe: true,
                bedtime: session.start, wake: end, score: session.score,
                snoreMinutes: session.snoreMinutes.count, movement: session.movementByMinute,
                isAnonymous: anonymous || session.timelapseURL == nil, caption: caption,
                zzzCount: 0, gaveZzz: false, comments: [], timelapseFile: video)
            withAnimation(.spring(response: 0.5, dampingFraction: 0.8)) { posts.insert(post, at: 0) }
        }
        try await reach {
            try await $0.run("post_night", [
                "p_id": session.id.uuidString,
                "p_bedtime": session.start.formatted(.iso8601),
                "p_wake": end.formatted(.iso8601),
                "p_score": min(100, max(0, session.score)),
                "p_snore_minutes": min(1440, session.snoreMinutes.count),
                "p_movement": Self.shorten(session.movementByMinute),
                "p_numbers_only": anonymous || session.timelapseURL == nil,
                "p_caption": String(caption.prefix(140)),
            ])
            self.videos[session.id.uuidString] = video
            // It is posted now, so a feed that fails to reload isn't worth an error.
            try? await self.load(from: $0)
        }
        session.sharedToFeed = true
    }

    func deleteNight(_ id: UUID) async throws {
        if backend == nil { posts.removeAll { $0.id == id } }
        try await change("delete_night", ["p_night": id.uuidString])
    }

    /// Shows at once and is put back if the server says no.
    func toggleZzz(_ post: FeedPost) async throws {
        guard let index = posts.firstIndex(where: { $0.id == post.id }) else { return }
        let before = posts[index]
        let on = !before.gaveZzz
        posts[index].gaveZzz = on
        posts[index].zzzCount += on ? 1 : -1
        do {
            try await reach { try await $0.run("set_zzz", ["p_night": post.id.uuidString, "p_on": on]) }
        } catch {
            if let now = posts.firstIndex(where: { $0.id == post.id }) { posts[now] = before }
            throw error
        }
    }

    func comment(on post: FeedPost, name: String, text: String) async throws {
        let text = text.trimmingCharacters(in: .whitespacesAndNewlines)
        if backend == nil, let index = posts.firstIndex(where: { $0.id == post.id }) {
            posts[index].comments.append(FeedComment(name: name.isEmpty ? "You" : name, text: text, isMe: true))
        }
        try await change("add_comment", ["p_night": post.id.uuidString, "p_body": text])
    }

    func delete(_ comment: FeedComment, on post: FeedPost) async throws {
        if backend == nil, let index = posts.firstIndex(where: { $0.id == post.id }) {
            posts[index].comments.removeAll { $0.id == comment.id }
        }
        try await change("delete_comment", ["p_comment": comment.id.uuidString])
    }

    func report(_ post: FeedPost, comment: FeedComment? = nil, reason: String) async throws {
        try await reach {
            try await $0.run("report", ["p_night": post.id.uuidString, "p_comment": comment?.id.uuidString, "p_reason": reason])
        }
    }

    // MARK: Plumbing

    /// Run a change on the server, then show the result.
    private func change(_ function: String, _ arguments: [String: Any?] = [:]) async throws {
        try await reach {
            try await $0.run(function, arguments)
            try? await self.load(from: $0)
        }
    }

    /// Does nothing with sample friends, and leaves cleanly if the account is gone.
    private func reach(_ work: (Backend) async throws -> Void) async throws {
        guard let backend else { return }
        do {
            try await work(backend)
        } catch let error as BackendError where error == .signedOut {
            leave()
            throw error
        }
    }

    private func load(from backend: Backend) async throws {
        let home: Home = try await backend.call("home")
        code = home.me.code
        requests = home.requests.map { FriendRequest(id: $0.id, name: $0.name, hue: $0.hue) }
        newestNudge = home.nudges.map(\.id).max() ?? newestNudge
        let seen = defaults.integer(forKey: Self.nudgeKey)
        nudges = home.nudges.filter { $0.id > seen }.map(\.name)
        friends = home.friends.map {
            Friend(id: $0.id, name: $0.name, hue: $0.hue, weekHours: $0.weekHours, streak: $0.streak, asleepNow: $0.asleep)
        }
        let videos = self.videos
        posts = home.posts.map { night in
            FeedPost(
                id: night.id, ownerID: night.owner, name: night.name, hue: night.hue, isMe: night.owner == home.me.id,
                bedtime: Date(timeIntervalSince1970: night.bedtime), wake: Date(timeIntervalSince1970: night.wake),
                score: night.score, snoreMinutes: night.snoreMinutes, movement: night.movement,
                isAnonymous: night.numbersOnly, caption: night.caption, zzzCount: night.zzz, gaveZzz: night.gaveZzz,
                comments: night.comments.map {
                    FeedComment(id: $0.id, authorID: $0.author, name: $0.name, text: $0.body, isMe: $0.author == home.me.id)
                },
                timelapseFile: night.owner == home.me.id ? videos[night.id.uuidString] : nil)
        }
        phase = .ready
    }

    /// Averages a night down to at most 96 points, plenty for the little wave on a card.
    nonisolated static func shorten(_ values: [Double], to count: Int = 96) -> [Double] {
        let clean = values.map { $0.isFinite ? min(1, max(0, $0)) : 0 }
        guard clean.count > count else { return clean }
        return (0..<count).map { i in
            let part = clean[(i * clean.count / count)..<((i + 1) * clean.count / count)]
            return (part.reduce(0, +) / Double(part.count) * 1000).rounded() / 1000
        }
    }

    /// Which local video belongs to which of your posted nights.
    private var videos: [String: String] {
        get { defaults.dictionary(forKey: Self.videosKey) as? [String: String] ?? [:] }
        set { defaults.set(newValue, forKey: Self.videosKey) }
    }
    private static let videosKey = "friendVideos"
    private static let hueKey = "friendHue"
    private static let nudgeKey = "friendNudgeSeen"

    /// What the `home` function answers.
    struct Home: Decodable {
        struct Me: Decodable { var id: UUID; var name: String; var code: String }
        struct Person: Decodable { var id: UUID; var name: String; var hue: Double; var weekHours: Double; var streak: Int; var asleep: Bool }
        struct Request: Decodable { var id: UUID; var name: String; var hue: Double }
        struct Nudge: Decodable { var id: Int; var name: String }
        struct Comment: Decodable { var id: UUID; var author: UUID; var name: String; var body: String }
        struct Night: Decodable {
            var id: UUID; var owner: UUID; var name: String; var hue: Double
            var bedtime: Double; var wake: Double; var score: Int; var snoreMinutes: Int; var movement: [Double]
            var numbersOnly: Bool; var caption: String; var zzz: Int; var gaveZzz: Bool; var comments: [Comment]
        }
        var me: Me
        var friends: [Person]
        var requests: [Request]
        var nudges: [Nudge]
        var posts: [Night]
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
                id: UUID(), ownerID: UUID(), name: sample.0, hue: sample.1, isMe: false, bedtime: bedtime, wake: wake,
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
