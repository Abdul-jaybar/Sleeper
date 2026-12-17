import SwiftUI

struct FeedView: View {
    @EnvironmentObject private var social: SocialService
    @State private var segment = 0
    @State private var commenting: FeedPost?

    var body: some View {
        NavigationStack {
            ZStack {
                NightBackground()
                ScrollView {
                    VStack(spacing: 16) {
                        Picker("", selection: $segment.animation(.spring(response: 0.4, dampingFraction: 0.85))) {
                            Text("Feed").tag(0)
                            Text("This week").tag(1)
                        }
                        .pickerStyle(.segmented)
                        .sensoryFeedback(.selection, trigger: segment)

                        if social.isSampleData {
                            Label("Sample friends for now. Real friends arrive with accounts.", systemImage: "sparkles")
                                .font(.caption)
                                .foregroundStyle(Theme.secondaryText)
                                .frame(maxWidth: .infinity, alignment: .leading)
                        }

                        if segment == 0 {
                            AsleepNowRow(friends: social.friends.filter(\.asleepNow))
                            ForEach(Array(social.posts.enumerated()), id: \.element.id) { index, post in
                                PostCard(post: post) { commenting = post }
                                    .riseIn(index)
                            }
                        } else {
                            Leaderboard(friends: social.friends)
                                .transition(.opacity.combined(with: .move(edge: .trailing)))
                        }
                    }
                    .padding(.horizontal, 18)
                    .padding(.bottom, 30)
                }
                .scrollIndicators(.hidden)
            }
            .navigationTitle("Friends")
            .sheet(item: $commenting) { post in
                CommentsSheet(postID: post.id)
                    .presentationDetents([.medium, .large])
            }
        }
    }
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
    let openComments: () -> Void
    @EnvironmentObject private var social: SocialService
    @State private var burst = 0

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
                    social.toggleZzz(post)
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
    let friends: [Friend]
    @EnvironmentObject private var social: SocialService

    var body: some View {
        VStack(spacing: 10) {
            SectionTitle(text: "Most sleep this week")
            ForEach(Array(friends.sorted { $0.weekHours > $1.weekHours }.enumerated()), id: \.element.id) { index, friend in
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
                        if friend.weekHours < 42 {
                            Button("Nudge") { social.nudge(friend) }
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
                        if let post { social.comment(on: post, name: displayName, text: text) }
                        text = ""
                        Haptics.shared.tap()
                    } label: {
                        Image(systemName: "arrow.up.circle.fill").font(.title)
                    }
                    .disabled(text.trimmingCharacters(in: .whitespaces).isEmpty)
                }
                .padding()
                .background(.ultraThinMaterial)
            }
        }
    }
}
