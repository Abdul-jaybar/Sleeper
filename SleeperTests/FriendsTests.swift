import XCTest
@testable import Sleeper

/// Talks to a pretend server, so these run without the internet or an account.
@MainActor
final class FriendsTests: XCTestCase {
    private final class MemoryStore: TokenStore {
        var tokens: Tokens?
        func load() -> Tokens? { tokens }
        func save(_ tokens: Tokens?) { self.tokens = tokens }
    }

    private let store = MemoryStore()
    private var defaults: UserDefaults!

    override func setUp() async throws {
        defaults = UserDefaults(suiteName: "friends-tests")
        defaults.removePersistentDomain(forName: "friends-tests")
        FakeServer.reset()
    }

    private func service(signedIn: Bool = true, tokenLasts seconds: Double = 3600) -> SocialService {
        if signedIn { store.tokens = Tokens(access: "old", refresh: "r1", expires: .now.addingTimeInterval(seconds)) }
        let setup = URLSessionConfiguration.ephemeral
        setup.protocolClasses = [FakeServer.self]
        let backend = Backend(config: BackendConfig(url: URL(string: "https://friends.test")!, key: "public"), store: store, http: URLSession(configuration: setup))
        return SocialService(backend: backend, defaults: defaults)
    }

    private let home = """
    {"me":{"id":"00000000-0000-0000-0000-000000000001","name":"Ari","code":"MOON42"},
     "friends":[{"id":"00000000-0000-0000-0000-000000000002","name":"Bo","hue":0.2,"week_hours":51.5,"streak":4,"asleep":true}],
     "requests":[{"id":"00000000-0000-0000-0000-000000000003","name":"Cy","hue":0.4}],
     "nudges":[{"id":7,"name":"Bo"}],
     "posts":[{"id":"00000000-0000-0000-0000-0000000000a1","owner":"00000000-0000-0000-0000-000000000002","name":"Bo","hue":0.2,
       "bedtime":1766700000,"wake":1766728800,"score":88,"snore_minutes":3,"movement":[0.1,0.25],"numbers_only":true,"caption":"out cold",
       "zzz":2,"gave_zzz":false,"comments":[{"id":"00000000-0000-0000-0000-0000000000c1","author":"00000000-0000-0000-0000-000000000001","name":"Ari","body":"legend"}]}]}
    """
    private let tokens = #"{"access_token":"new","refresh_token":"r2","expires_in":3600}"#

    func testNoServerMeansSampleFriends() {
        let social = SocialService(backend: nil, defaults: defaults)
        XCTAssertTrue(social.isSampleData)
        XCTAssertFalse(social.posts.isEmpty)
        XCTAssertNil(BackendConfig(info: ["SleeperBackendHost": "", "SleeperBackendKey": ""]))
    }

    func testReadsTheFeed() async throws {
        FakeServer.answers["home"] = (200, home)
        let social = service()
        XCTAssertEqual(social.phase, .loading)
        try await social.refresh()
        XCTAssertEqual(social.phase, .ready)
        XCTAssertEqual(social.code, "MOON42")
        XCTAssertEqual(social.friends.first?.weekHours, 51.5)
        XCTAssertEqual(social.friends.first?.asleepNow, true)
        XCTAssertEqual(social.requests.map(\.name), ["Cy"])
        let post = try XCTUnwrap(social.posts.first)
        XCTAssertEqual(post.duration, 8 * 3600)
        XCTAssertFalse(post.isMe)
        XCTAssertEqual(post.comments.first?.isMe, true)
    }

    func testJoiningMakesAnAccountAndSendsTheName() async throws {
        FakeServer.answers = ["signup": (200, tokens), "update_me": (204, ""), "home": (200, home)]
        let social = service(signedIn: false)
        XCTAssertEqual(social.phase, .off)
        try await social.join(name: "Ari")
        XCTAssertEqual(FakeServer.calls.map(\.name), ["signup", "update_me", "home"])
        XCTAssertEqual(FakeServer.calls[1].body["p_name"] as? String, "Ari")
        XCTAssertTrue(FakeServer.calls[1].body["p_asleep_since"] is NSNull)
        XCTAssertEqual(FakeServer.calls[1].token, "Bearer new")
        XCTAssertEqual(store.tokens?.refresh, "r2")
    }

    func testNothingIsSentBeforeJoining() async throws {
        let social = service(signedIn: false)
        try await social.update(SocialStats(weekHours: 40, streak: 3, asleepSince: .now))
        try await social.refresh()
        XCTAssertTrue(FakeServer.calls.isEmpty)
    }

    func testAnOldTokenIsRefreshedOnceForEveryoneWaiting() async throws {
        FakeServer.answers = ["token": (200, tokens), "home": (200, home), "update_me": (204, "")]
        let social = service(tokenLasts: -10)
        async let one: Void = social.refresh()
        async let two: Void = social.update(SocialStats())
        _ = try await (one, two)
        XCTAssertEqual(FakeServer.calls.filter { $0.name == "token" }.count, 1)
        XCTAssertEqual(store.tokens?.access, "new")
    }

    func testAWobblyServerNeverSignsYouOut() async {
        FakeServer.answers = ["token": (500, "oops")]
        let social = service(tokenLasts: -10)
        await assertProblem(BackendError.offline.message) { try await social.refresh() }
        XCTAssertNotNil(store.tokens)
        XCTAssertTrue(social.hasAccount)
    }

    func testAGoneAccountGoesBackToTheStart() async {
        FakeServer.answers = ["token": (400, #"{"error_code":"refresh_token_not_found","msg":"x"}"#)]
        let social = service(tokenLasts: -10)
        await assertProblem(BackendError.signedOut.message) { try await social.refresh() }
        XCTAssertNil(store.tokens)
        XCTAssertEqual(social.phase, .off)
    }

    func testMessagesMeantForPeopleReachThemAndOthersDoNot() async {
        let social = service()
        FakeServer.answers = ["add_friend": (400, #"{"code":"P0001","message":"No one has that code. Check it and try again."}"#)]
        await assertProblem("No one has that code. Check it and try again.") { _ = try await social.addFriend(code: "X") }
        FakeServer.answers = ["add_friend": (400, #"{"code":"23505","message":"duplicate key value"}"#)]
        await assertProblem("That didn't work. Please try again.") { _ = try await social.addFriend(code: "X") }
    }

    func testAReactionIsPutBackIfItFails() async throws {
        FakeServer.answers = ["home": (200, home), "set_zzz": (500, "")]
        let social = service()
        try await social.refresh()
        await assertProblem("That didn't work. Please try again.") { try await social.toggleZzz(social.posts[0]) }
        XCTAssertEqual(social.posts[0].zzzCount, 2)
        XCTAssertFalse(social.posts[0].gaveZzz)
    }

    func testPostingSendsNumbersAndNeverTheVideo() async throws {
        FakeServer.answers = ["post_night": (204, ""), "home": (200, home)]
        let social = service()
        let session = SleepSession(start: .now.addingTimeInterval(-8 * 3600), mode: .timelapse, alarmTime: nil)
        session.end = .now
        session.score = 90
        session.timelapseFileName = "secret.mov"
        session.movementByMinute = (0..<480).map { Double($0) / 480 }
        try await social.share(session, name: "Ari", anonymous: false, caption: "hi")
        let sent = try XCTUnwrap(FakeServer.calls.first { $0.name == "post_night" }).body
        XCTAssertEqual((sent["p_movement"] as? [Double])?.count, 96)
        XCTAssertFalse("\(sent)".contains("secret"))
        XCTAssertTrue(session.sharedToFeed)
    }

    func testAFailedPostIsNotMarkedAsPosted() async {
        FakeServer.answers = ["post_night": (500, "")]
        let social = service()
        let session = SleepSession(start: .now.addingTimeInterval(-3600), mode: .anonymous, alarmTime: nil)
        session.end = .now
        await assertProblem("That didn't work. Please try again.") { try await social.share(session, name: "", anonymous: true, caption: "") }
        XCTAssertFalse(session.sharedToFeed)
    }

    func testNudgesStayGoneOnceDismissed() async throws {
        FakeServer.answers["home"] = (200, home)
        let social = service()
        try await social.refresh()
        XCTAssertEqual(social.nudges, ["Bo"])
        social.dismissNudges()
        try await social.refresh()
        XCTAssertEqual(social.nudges, [])
    }

    func testShorteningKeepsTheShapeAndTheLimits() {
        XCTAssertEqual(SocialService.shorten([0.5, 2, -1, .nan]), [0.5, 1, 0, 0])
        let long = SocialService.shorten((0..<1000).map { $0 < 500 ? 0 : 1 })
        XCTAssertEqual(long.count, 96)
        XCTAssertEqual(long.first, 0)
        XCTAssertEqual(long.last, 1)
    }

    private func assertProblem(_ message: String, line: UInt = #line, _ work: () async throws -> Void) async {
        do {
            try await work()
            XCTFail("Expected it to fail", line: line)
        } catch {
            XCTAssertEqual((error as? BackendError)?.message, message, line: line)
        }
    }
}

/// Answers by the last part of the address and remembers what it was asked.
private final class FakeServer: URLProtocol {
    struct Call { var name: String; var body: [String: Any]; var token: String? }
    nonisolated(unsafe) static var answers: [String: (Int, String)] = [:]
    nonisolated(unsafe) private static var log: [Call] = []
    private static let lock = NSLock()
    static var calls: [Call] { lock.withLock { log } }
    static func reset() { lock.withLock { log = [] }; answers = [:] }

    override class func canInit(with request: URLRequest) -> Bool { true }
    override class func canonicalRequest(for request: URLRequest) -> URLRequest { request }
    override func stopLoading() {}

    override func startLoading() {
        let name = request.url!.lastPathComponent
        var data = Data()
        if let stream = request.httpBodyStream {
            stream.open()
            var buffer = [UInt8](repeating: 0, count: 4096)
            while case let count = stream.read(&buffer, maxLength: buffer.count), count > 0 { data.append(buffer, count: count) }
            stream.close()
        }
        let body = (try? JSONSerialization.jsonObject(with: data)) as? [String: Any] ?? [:]
        Self.lock.withLock { Self.log.append(Call(name: name, body: body, token: request.value(forHTTPHeaderField: "Authorization"))) }
        let (status, text) = Self.answers[name] ?? (404, "")
        client?.urlProtocol(self, didReceive: HTTPURLResponse(url: request.url!, statusCode: status, httpVersion: nil, headerFields: nil)!, cacheStoragePolicy: .notAllowed)
        client?.urlProtocol(self, didLoad: Data(text.utf8))
        client?.urlProtocolDidFinishLoading(self)
    }
}
