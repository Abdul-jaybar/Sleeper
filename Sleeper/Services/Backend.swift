import Foundation
import Security

/// Where friends live. Both values come from `project.yml`; while they are empty the app has no
/// server and the Friends tab shows sample people in debug builds only.
struct BackendConfig {
    let url: URL
    /// The project's publishable key. It is meant to ship in the app: it grants nothing by itself,
    /// because the database only answers through functions that check who is asking.
    let key: String

    static let current = BackendConfig(info: Bundle.main.infoDictionary ?? [:])

    init(url: URL, key: String) {
        self.url = url
        self.key = key
    }

    init?(info: [String: Any]) {
        guard let host = info["SleeperBackendHost"] as? String, !host.isEmpty,
              let key = info["SleeperBackendKey"] as? String, !key.isEmpty,
              let url = URL(string: "https://\(host)") else { return nil }
        self.init(url: url, key: key)
    }
}

struct BackendError: LocalizedError, Equatable {
    var message: String
    var errorDescription: String? { message }

    static let offline = BackendError(message: "Can't reach Sleeper right now. Check your connection and try again.")
    static let signedOut = BackendError(message: "Your friends account can't be opened any more. You can start a new one.")
}

struct Tokens: Codable, Equatable {
    var access: String
    var refresh: String
    var expires: Date
}

protocol TokenStore {
    func load() -> Tokens?
    func save(_ tokens: Tokens?)
}

/// A small client for the functions in `supabase/migrations`. No third-party code.
@MainActor
final class Backend {
    private let config: BackendConfig
    private let store: TokenStore
    private let http: URLSession
    private var refreshing: Task<Tokens, Error>?

    init(config: BackendConfig, store: TokenStore = Keychain(), http: URLSession = .shared) {
        self.config = config
        self.store = store
        self.http = http
    }

    var hasAccount: Bool { store.load() != nil }

    /// Makes an account that belongs to this iPhone: no email and no password.
    func createAccount() async throws {
        guard !hasAccount else { return }
        store.save(try await authorise("auth/v1/signup", ["data": [String: String]()]))
    }

    /// Removes the account and everything it posted from the server, then forgets it here.
    func deleteAccount() async throws {
        try await run("delete_me")
        store.save(nil)
    }

    func run(_ function: String, _ arguments: [String: Any?] = [:]) async throws {
        _ = try await send(function, arguments)
    }

    func call<T: Decodable>(_ function: String, _ arguments: [String: Any?] = [:]) async throws -> T {
        let data = try await send(function, arguments)
        let decoder = JSONDecoder()
        decoder.keyDecodingStrategy = .convertFromSnakeCase
        return try decoder.decode(T.self, from: data)
    }

    // MARK: Requests

    private func send(_ function: String, _ arguments: [String: Any?]) async throws -> Data {
        var request = try post("rest/v1/rpc/\(function)", arguments.mapValues { value -> Any in value ?? NSNull() })
        request.setValue("Bearer \(try await currentTokens().access)", forHTTPHeaderField: "Authorization")
        var (data, status) = try await perform(request)
        if status == 401 {
            // The phone's clock can disagree with the server about when a token ran out.
            request.setValue("Bearer \(try await currentTokens(forceRefresh: true).access)", forHTTPHeaderField: "Authorization")
            (data, status) = try await perform(request)
        }
        guard (200..<300).contains(status) else {
            // P0001 is how the database says something meant for people to read.
            let problem = try? JSONDecoder().decode(Problem.self, from: data)
            if problem?.code == "P0001", let message = problem?.message { throw BackendError(message: message) }
            throw BackendError(message: "That didn't work. Please try again.")
        }
        return data
    }

    private func currentTokens(forceRefresh: Bool = false) async throws -> Tokens {
        guard let tokens = store.load() else { throw BackendError.signedOut }
        if !forceRefresh, tokens.expires.timeIntervalSinceNow > 60 { return tokens }
        // A refresh token works once, so everyone waiting shares a single refresh.
        if let refreshing { return try await refreshing.value }
        let task = Task { () async throws -> Tokens in
            let fresh = try await self.authorise("auth/v1/token?grant_type=refresh_token", ["refresh_token": tokens.refresh])
            self.store.save(fresh)
            return fresh
        }
        refreshing = task
        defer { refreshing = nil }
        return try await task.value
    }

    private func authorise(_ path: String, _ body: [String: Any]) async throws -> Tokens {
        let (data, status) = try await perform(try post(path, body))
        let decoder = JSONDecoder()
        decoder.keyDecodingStrategy = .convertFromSnakeCase
        if (200..<300).contains(status) { return try decoder.decode(TokenAnswer.self, from: data).tokens }
        // Only forget the account when the server says it is really gone. There is no password to get
        // back in with, so a wobbly server must never sign anyone out.
        let gone = ["refresh_token_not_found", "refresh_token_already_used", "session_not_found", "session_expired", "user_not_found", "user_banned"]
        if let code = try? decoder.decode(AuthProblem.self, from: data).errorCode, gone.contains(code) {
            store.save(nil)
            throw BackendError.signedOut
        }
        throw BackendError.offline
    }

    private func post(_ path: String, _ body: [String: Any]) throws -> URLRequest {
        guard let url = URL(string: path, relativeTo: config.url) else { throw BackendError.offline }
        var request = URLRequest(url: url, timeoutInterval: 15)
        request.httpMethod = "POST"
        request.setValue(config.key, forHTTPHeaderField: "apikey")
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        request.httpBody = try JSONSerialization.data(withJSONObject: body)
        return request
    }

    private func perform(_ request: URLRequest) async throws -> (Data, Int) {
        do {
            let (data, response) = try await http.data(for: request)
            return (data, (response as? HTTPURLResponse)?.statusCode ?? 0)
        } catch is CancellationError {
            throw CancellationError()
        } catch let error as URLError where error.code == .cancelled {
            throw CancellationError()
        } catch {
            throw BackendError.offline
        }
    }

    private struct Problem: Decodable {
        var code: String?
        var message: String?
    }

    private struct AuthProblem: Decodable { var errorCode: String }

    private struct TokenAnswer: Decodable {
        var accessToken: String
        var refreshToken: String
        var expiresIn: Double
        var tokens: Tokens { Tokens(access: accessToken, refresh: refreshToken, expires: Date(timeIntervalSinceNow: expiresIn)) }
    }
}

/// Keeps the account's tokens on this iPhone only, readable after the first unlock so a night that
/// ends on a locked phone can still say so.
struct Keychain: TokenStore {
    private var query: [String: Any] {
        [kSecClass as String: kSecClassGenericPassword,
         kSecAttrService as String: "app.sleeper.friends",
         kSecAttrAccount as String: "tokens"]
    }

    func load() -> Tokens? {
        var search = query
        search[kSecReturnData as String] = true
        var result: CFTypeRef?
        guard SecItemCopyMatching(search as CFDictionary, &result) == errSecSuccess, let data = result as? Data else { return nil }
        return try? JSONDecoder().decode(Tokens.self, from: data)
    }

    func save(_ tokens: Tokens?) {
        SecItemDelete(query as CFDictionary)
        guard let tokens, let data = try? JSONEncoder().encode(tokens) else { return }
        var item = query
        item[kSecValueData as String] = data
        item[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        SecItemAdd(item as CFDictionary, nil)
    }
}
