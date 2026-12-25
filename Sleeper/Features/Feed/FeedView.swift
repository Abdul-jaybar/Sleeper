import SwiftData
import SwiftUI

struct FeedView: View {
    @EnvironmentObject private var social: SocialService
    @Environment(\.scenePhase) private var scenePhase
    @State private var segment = 0
    @State private var commenting: FeedPost?
    @State private var showPeople = false
    @State private var problem: String?

    var body: some View {
        NavigationStack {
            ZStack {
                NightBackground()
                ScrollView {
                    VStack(spacing: 16) {
                        switch social.phase {
                        case .off: JoinCard()
                        case .loading: waiting
                        case .sample, .ready: feed
                        }
                    }
                    .padding(.horizontal, 18)
                    .padding(.bottom, 30)
                }
                .scrollIndicators(.hidden)
                .refreshable { await attempt($problem) { try await social.refresh() } }
            }
            .navigationTitle("Friends")
            .toolbar {
                if social.phase == .ready {
                    ToolbarItem(placement: .topBarTrailing) {
                        Button { showPeople = true } label: { Image(systemName: "person.badge.plus") }
                            .tint(.white)
                            .accessibilityLabel("Add and manage friends")
                    }
                }
            }
            .problemAlert($problem)
            .sheet(item: $commenting) { post in
                CommentsSheet(postID: post.id)
                    .presentationDetents([.medium, .large])
            }
            .sheet(isPresented: $showPeople) { PeopleSheet() }
            .task(id: scenePhase) {
                // Quiet: whatever was loaded before stays on screen, and pulling down says what's wrong.
                if scenePhase == .active { try? await social.refresh() }
            }
        }
    }

    private var waiting: some View {
        GlassCard {
            VStack(spacing: 14) {
                ProgressView()
                Text("Getting your friends").font(.subheadline).foregroundStyle(Theme.secondaryText)
                Button("Try again") { Task { await attempt($problem) { try await social.refresh() } } }
                    .font(.subheadline.weight(.semibold))
            }
            .frame(maxWidth: .infinity)
            .padding(.vertical, 20)
        }
    }

    @ViewBuilder private var feed: some View {
        Picker("", selection: $segment.animation(.spring(response: 0.4, dampingFraction: 0.85))) {
            Text("Feed").tag(0)
            Text("This week").tag(1)
        }
        .pickerStyle(.segmented)
        .sensoryFeedback(.selection, trigger: segment)

        if social.isSampleData {
            Label("Sample friends. Set up the server to add real ones.", systemImage: "sparkles")
                .font(.caption)
                .foregroundStyle(Theme.secondaryText)
                .frame(maxWidth: .infinity, alignment: .leading)
        }
        if !social.nudges.isEmpty { NudgeCard(names: social.nudges) }
        ForEach(social.requests) { RequestRow(request: $0, problem: $problem) }

        if segment == 0 {
            AsleepNowRow(friends: social.friends.filter(\.asleepNow))
            ForEach(Array(social.posts.enumerated()), id: \.element.id) { index, post in
                PostCard(post: post, problem: $problem) { commenting = post }
                    .riseIn(index)
            }
            if social.posts.isEmpty { emptyFeed }
        } else {
            Leaderboard(problem: $problem)
                .transition(.opacity.combined(with: .move(edge: .trailing)))
        }
    }

    private var emptyFeed: some View {
        GlassCard {
            VStack(spacing: 12) {
                Image(systemName: "moon.zzz.fill").font(.system(size: 40)).foregroundStyle(Theme.moon)
                Text(social.friends.isEmpty ? "It's quiet in here" : "No nights posted yet").font(.headline)
                Text(social.friends.isEmpty
                     ? "Swap friend codes with someone, then post a night from your morning report."
                     : "Post one from your morning report and get it started.")
                    .font(.subheadline).foregroundStyle(Theme.secondaryText).multilineTextAlignment(.center)
                if social.friends.isEmpty {
                    Button("Add a friend") { showPeople = true }.buttonStyle(GlowButtonStyle())
                }
            }
            .frame(maxWidth: .infinity)
            .padding(.vertical, 16)
        }
    }
}

/// Turning Friends on. Nothing is sent anywhere before this.
private struct JoinCard: View {
    @EnvironmentObject private var social: SocialService
    @AppStorage(Pref.displayName) private var displayName = ""
    @State private var name = ""
    @State private var joining = false
    @State private var problem: String?

    var body: some View {
        GlassCard {
            VStack(alignment: .leading, spacing: 16) {
                Text("Sleep with your friends. Separately.").font(.display(24))
                Text("Swap friend codes, post your nights, and see who's actually sleeping.")
                    .foregroundStyle(Theme.secondaryText)
                TextField("Name friends see", text: $name)
                    .textContentType(.nickname)
                    .padding(14)
                    .background(.white.opacity(0.08), in: RoundedRectangle(cornerRadius: 16))
                VStack(alignment: .leading, spacing: 8) {
                    Label("Friends see your name, hours this week, streak and whether you're asleep.", systemImage: "person.2.fill")
                    Label("A night shows up only if you post it. Videos and sound never leave your iPhone.", systemImage: "lock.fill")
                    Label("Be kind. You can report, block and remove anyone.", systemImage: "hand.raised.fill")
                }
                .font(.footnote)
                .foregroundStyle(Theme.secondaryText)
                Button(joining ? "Turning on" : "Turn on Friends") {
                    joining = true
                    Task {
                        if await attempt($problem, { try await social.join(name: name) }) { Haptics.shared.success() }
                        joining = false
                    }
                }
                .buttonStyle(GlowButtonStyle())
                .disabled(joining || name.trimmingCharacters(in: .whitespaces).isEmpty)
            }
        }
        .padding(.top, 10)
        .problemAlert($problem)
        .onAppear { if name.isEmpty { name = displayName } }
    }
}

/// Your friend code, adding someone, and everyone you're friends with.
private struct PeopleSheet: View {
    @EnvironmentObject private var social: SocialService
    @Environment(\.dismiss) private var dismiss
    @State private var code = ""
    @State private var adding = false
    @State private var answer: String?
    @State private var problem: String?
    @State private var confirmReset = false

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    HStack {
                        Text(social.code).font(.clock(28, weight: .semibold)).textSelection(.enabled)
                        Spacer()
                        ShareLink(item: "Add me on Sleeper. My friend code is \(social.code)") {
                            Image(systemName: "square.and.arrow.up")
                        }
                    }
                    Button("Get a new code") { confirmReset = true }
                } header: {
                    Text("Your friend code")
                } footer: {
                    Text("Anyone with your code can ask to be your friend. You still have to say yes.")
                }

                Section("Add a friend") {
                    TextField("Their code", text: $code)
                        .textInputAutocapitalization(.characters)
                        .autocorrectionDisabled()
                        .onSubmit(add)
                    Button("Send request", action: add)
                        .disabled(adding || code.trimmingCharacters(in: .whitespaces).isEmpty)
                    if let answer { Text(answer).font(.footnote).foregroundStyle(Theme.mint) }
                }

                if !social.friends.isEmpty {
                    Section("Friends") {
                        ForEach(social.friends) { friend in
                            HStack(spacing: 12) {
                                AvatarView(name: friend.name, size: 34, hue: friend.hue)
                                Text(friend.name)
                                Spacer()
                                Menu {
                                    Button("Remove friend", systemImage: "person.badge.minus") {
                                        Task { await attempt($problem) { try await social.remove(friend) } }
                                    }
                                    Button("Block", systemImage: "hand.raised", role: .destructive) {
                                        Task { await attempt($problem) { try await social.block(friend.id) } }
                                    }
                                } label: {
                                    Image(systemName: "ellipsis").frame(width: 36, height: 30)
                                }
                                .accessibilityLabel("Options for \(friend.name)")
                            }
                        }
                    }
                }
            }
            .scrollContentBackground(.hidden)
            .background(Theme.night.ignoresSafeArea())
            .navigationTitle("Your people")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
            .problemAlert($problem)
            .confirmationDialog("Get a new code?", isPresented: $confirmReset, titleVisibility: .visible) {
                Button("Get a new code") { Task { await attempt($problem) { try await social.resetCode() } } }
            } message: {
                Text("Your old code stops working. You keep your friends.")
            }
        }
    }

    private func add() {
        adding = true
        answer = nil
        Task {
            let worked = await attempt($problem) { answer = try await social.addFriend(code: code) }
            if worked { code = ""; Haptics.shared.success() }
            adding = false
        }
    }
}

private struct RequestRow: View {
    let request: FriendRequest
    @Binding var problem: String?
    @EnvironmentObject private var social: SocialService

    var body: some View {
        HStack(spacing: 12) {
            AvatarView(name: request.name, size: 40, hue: request.hue)
            VStack(alignment: .leading, spacing: 2) {
                Text(request.name).font(.subheadline.weight(.semibold))
                Text("wants to be friends").font(.caption).foregroundStyle(Theme.secondaryText)
            }
            Spacer()
            Button("Not now") { answer(false) }.tint(.gray)
            Button("Accept") { answer(true) }.tint(Theme.dusk)
        }
        .font(.caption.weight(.semibold))
        .buttonStyle(.borderedProminent)
        .controlSize(.small)
        .padding(14)
        .background(Theme.card, in: RoundedRectangle(cornerRadius: 22, style: .continuous))
    }

    private func answer(_ accept: Bool) {
        Haptics.shared.tap()
        Task { await attempt($problem) { try await social.answer(request, accept: accept) } }
    }
}

private struct NudgeCard: View {
    let names: [String]
    @EnvironmentObject private var social: SocialService

    var body: some View {
        HStack(spacing: 12) {
            Text("👉").font(.title2)
            Text("\(Array(Set(names)).sorted().formatted(.list(type: .and))) told you to go to bed.").font(.subheadline.weight(.semibold))
            Spacer()
            Button { withAnimation { social.dismissNudges() } } label: { Image(systemName: "xmark") }
                .accessibilityLabel("Dismiss")
        }
        .padding(14)
        .background(Theme.dusk.opacity(0.25), in: RoundedRectangle(cornerRadius: 22, style: .continuous))
    }
}

/// Why something is being reported. Reports go to whoever runs the server.
private enum ReportReason: String, CaseIterable, Identifiable {
    case bullying = "Bullying or harassment", sexual = "Sexual content", harm = "Violence or self-harm", spam = "Spam", other = "Something else"
    var id: String { rawValue }
}

private struct AsleepNowRow: View {
    let friends: [Friend]
    var body: some View {
        if !friends.isEmpty {
            VStack(alignment: .leading, spacing: 10) {
                SectionTitle(text: "Asleep right now")
                ScrollView(.horizontal) {
                    HStack(spacing: 14) {
                        ForEach(friends) { friend in
                            VStack(spacing: 6) {
                                AvatarView(name: friend.name, size: 56, hue: friend.hue)
                                    .overlay(alignment: .bottomTrailing) {
                                        Image(systemName: "moon.fill")
                                            .font(.caption2)
                                            .padding(5)
                                            .background(Theme.dusk, in: Circle())
                                            .symbolEffect(.breathe, options: .repeating)
                                    }
                                Text(friend.name.split(separator: " ").first.map(String.init) ?? "")
                                    .font(.caption)
                            }
                        }
                    }
                }
                .scrollIndicators(.hidden)
            }
        }
    }
}

struct PostCard: View {
    let post: FeedPost
    @Binding var problem: String?
    let openComments: () -> Void
    @EnvironmentObject private var social: SocialService
    @Environment(\.modelContext) private var context
    @State private var burst = 0
    @State private var reporting = false
    @State private var confirmBlock = false

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack(spacing: 12) {
                AvatarView(name: post.name, size: 42, hue: post.hue)
                VStack(alignment: .leading, spacing: 2) {
                    Text(post.isMe ? "You" : post.name).font(.subheadline.weight(.semibold))
                    Text(post.wake, format: .relative(presentation: .named))
                        .font(.caption).foregroundStyle(Theme.secondaryText)
                }
                Spacer()
                ScoreRing(score: post.score, lineWidth: 5, showsLabel: false)
                    .frame(width: 38, height: 38)
                    .overlay(Text("\(post.score)").font(.caption.weight(.bold).monospacedDigit()))
                Menu {
                    if post.isMe {
                        Button("Take down", systemImage: "trash", role: .destructive, action: takeDown)
                    } else {
                        Button("Report", systemImage: "flag") { reporting = true }
                        Button("Block \(post.name)", systemImage: "hand.raised", role: .destructive) { confirmBlock = true }
                    }
                } label: {
                    Image(systemName: "ellipsis").frame(width: 28, height: 38).foregroundStyle(Theme.secondaryText)
                }
                .accessibilityLabel("More")
            }

            if !post.caption.isEmpty {
                Text(post.caption).font(.body)
            }

            HStack(alignment: .lastTextBaseline, spacing: 18) {
                VStack(alignment: .leading, spacing: 0) {
                    Text(post.duration.sleepText)
                        .font(.clock(40, weight: .bold))
                        .foregroundStyle(hoursColor)
                    Text("\(post.bedtime.clockText) → \(post.wake.clockText)")
                        .font(.caption.monospacedDigit()).foregroundStyle(Theme.secondaryText)
                }
                Spacer()
                if post.snoreMinutes > 0 {
                    Label(TimeInterval(post.snoreMinutes * 60).sleepText, systemImage: "waveform")
                        .font(.caption.weight(.semibold)).foregroundStyle(Theme.ember)
                }
            }

            if let file = post.timelapseFile, !post.isAnonymous {
                TimelapseCard(url: FileStore.timelapseFolder.appendingPathComponent(file))
            } else {
                MiniWave(values: post.movement, color: Theme.dusk)
                    .frame(height: 46)
                    .padding(.vertical, 6)
                    .padding(.horizontal, 4)
                    .background(Theme.dusk.opacity(0.08), in: RoundedRectangle(cornerRadius: 14))
            }

            HStack(spacing: 20) {
                Button {
                    Task { await attempt($problem) { try await social.toggleZzz(post) } }
                    if !post.gaveZzz { burst += 1 }
                    Haptics.shared.tap(.medium)
                } label: {
                    HStack(spacing: 6) {
                        Text("💤")
                            .font(.title3)
                            .scaleEffect(post.gaveZzz ? 1.15 : 1)
                            .keyframeAnimator(initialValue: 1.0, trigger: burst) { view, scale in
                                view.scaleEffect(scale)
                            } keyframes: { _ in
                                SpringKeyframe(1.6, duration: 0.18)
                                SpringKeyframe(1.0, duration: 0.3)
                            }
                        Text("\(post.zzzCount)")
                            .font(.subheadline.weight(.semibold).monospacedDigit())
                            .contentTransition(.numericText(value: Double(post.zzzCount)))
                    }
                    .padding(.horizontal, 12).padding(.vertical, 7)
                    .background(post.gaveZzz ? Theme.dusk.opacity(0.3) : .white.opacity(0.06), in: Capsule())
                }
                .buttonStyle(SquishStyle())

                Button(action: openComments) {
                    Label("\(post.comments.count)", systemImage: "bubble.left.fill")
                        .font(.subheadline.weight(.semibold))
                }
                .buttonStyle(SquishStyle())
                Spacer()
            }
            .foregroundStyle(.white)
        }
        .padding(18)
        .background(Theme.card, in: RoundedRectangle(cornerRadius: 28, style: .continuous))
        .overlay(RoundedRectangle(cornerRadius: 28, style: .continuous).strokeBorder(Theme.stroke))
        .animation(.spring(response: 0.35, dampingFraction: 0.7), value: post.gaveZzz)
        .confirmationDialog("What's wrong with this post?", isPresented: $reporting, titleVisibility: .visible) {
            ForEach(ReportReason.allCases) { reason in
                Button(reason.rawValue) {
                    Task { await attempt($problem) { try await social.report(post, reason: reason.rawValue) } }
                }
            }
        }
        .confirmationDialog("Block \(post.name)?", isPresented: $confirmBlock, titleVisibility: .visible) {
            Button("Block", role: .destructive) { Task { await attempt($problem) { try await social.block(post.ownerID) } } }
        } message: {
            Text("You stop seeing each other and they can't add you again. They aren't told.")
        }
    }

    private func takeDown() {
        Task {
            if await attempt($problem, { try await social.deleteNight(post.id) }) { SleepSession.markUnposted(post.id, in: context) }
        }
    }

    private var hoursColor: Color {
        switch post.duration / 3600 {
        case 8...: Theme.mint
        case 6..<8: .white
        case 4..<6: Theme.dawn
        default: Theme.ember
        }
    }
}

private struct Leaderboard: View {
    @Binding var problem: String?
    @EnvironmentObject private var social: SocialService
    @State private var nudged: Set<UUID> = []
    private static let meID = UUID()

    private var everyone: [Friend] {
        let me = Friend(id: Self.meID, name: "You", hue: social.hue, weekHours: social.stats.weekHours, streak: social.stats.streak, asleepNow: false)
        return (social.friends + [me]).sorted { $0.weekHours > $1.weekHours }
    }

    var body: some View {
        VStack(spacing: 10) {
            SectionTitle(text: "Most sleep this week")
            ForEach(Array(everyone.enumerated()), id: \.element.id) { index, friend in
                HStack(spacing: 14) {
                    Text(index < 3 ? ["🥇", "🥈", "🥉"][index] : "\(index + 1)")
                        .font(.title3).frame(width: 30)
                    AvatarView(name: friend.name, size: 40, hue: friend.hue)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(friend.name).font(.subheadline.weight(.semibold))
                        Text(friend.streak > 0 ? "\(friend.streak) night streak" : "No streak yet")
                            .font(.caption).foregroundStyle(Theme.secondaryText)
                    }
                    Spacer()
                    VStack(alignment: .trailing, spacing: 4) {
                        Text(String(format: "%.1fh", friend.weekHours)).font(.headline.monospacedDigit())
                        if friend.weekHours < 42, friend.id != Self.meID {
                            Button(nudged.contains(friend.id) ? "Nudged" : "Nudge") {
                                Task {
                                    guard await attempt($problem, { try await social.nudge(friend) }) else { return }
                                    nudged.insert(friend.id)
                                    Haptics.shared.success()
                                }
                            }
                            .disabled(nudged.contains(friend.id))
                                .font(.caption.weight(.semibold))
                                .buttonStyle(.borderedProminent)
                                .controlSize(.mini)
                                .tint(Theme.dusk)
                        }
                    }
                }
                .padding(14)
                .background(Theme.card, in: RoundedRectangle(cornerRadius: 22, style: .continuous))
                .riseIn(index)
            }
        }
    }
}

private struct CommentsSheet: View {
    let postID: UUID
    @EnvironmentObject private var social: SocialService
    @AppStorage(Pref.displayName) private var displayName = ""
    @State private var text = ""
    @State private var sending = false
    @State private var reporting: FeedComment?
    @State private var problem: String?

    var body: some View {
        let post = social.posts.first { $0.id == postID }
        NavigationStack {
            List {
                if let post, post.comments.isEmpty {
                    Text("No comments yet. Be nice, they're tired.").foregroundStyle(Theme.secondaryText)
                }
                ForEach(post?.comments ?? []) { comment in
                    HStack(alignment: .top, spacing: 10) {
                        AvatarView(name: comment.name, size: 30)
                        VStack(alignment: .leading, spacing: 2) {
                            Text(comment.name).font(.caption.weight(.semibold))
                            Text(comment.text)
                        }
                    }
                    .listRowBackground(Color.clear)
                    .contextMenu { if let post { options(for: comment, on: post) } }
                    .swipeActions { if let post { options(for: comment, on: post) } }
                }
            }
            .scrollContentBackground(.hidden)
            .background(Theme.night)
            .navigationTitle("Comments")
            .navigationBarTitleDisplayMode(.inline)
            .safeAreaInset(edge: .bottom) {
                HStack {
                    TextField("Add a comment", text: $text)
                        .padding(12)
                        .background(.white.opacity(0.08), in: Capsule())
                    Button {
                        guard let post else { return }
                        sending = true
                        Haptics.shared.tap()
                        Task {
                            // Keep the words in the box if they didn't go through.
                            if await attempt($problem, { try await social.comment(on: post, name: displayName, text: text) }) { text = "" }
                            sending = false
                        }
                    } label: {
                        Image(systemName: "arrow.up.circle.fill").font(.title)
                    }
                    .disabled(sending || text.trimmingCharacters(in: .whitespaces).isEmpty)
                }
                .padding()
                .background(.ultraThinMaterial)
            }
            .problemAlert($problem)
            .confirmationDialog("What's wrong with this comment?", isPresented: Binding(get: { reporting != nil }, set: { if !$0 { reporting = nil } }),
                                titleVisibility: .visible, presenting: reporting) { comment in
                ForEach(ReportReason.allCases) { reason in
                    Button(reason.rawValue) {
                        guard let post else { return }
                        Task { await attempt($problem) { try await social.report(post, comment: comment, reason: reason.rawValue) } }
                    }
                }
            }
        }
    }

    /// You can delete your own comments and anything on your own night, and report the rest.
    @ViewBuilder private func options(for comment: FeedComment, on post: FeedPost) -> some View {
        if comment.isMe || post.isMe {
            Button("Delete", systemImage: "trash", role: .destructive) {
                Task { await attempt($problem) { try await social.delete(comment, on: post) } }
            }
        }
        if !comment.isMe {
            Button("Report", systemImage: "flag") { reporting = comment }.tint(Theme.dawn)
        }
    }
}
