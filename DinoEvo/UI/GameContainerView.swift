import SpriteKit
import SwiftUI

struct GameContainerView: View {
    struct Outcome {
        let result: RunResult
        let summary: GameStore.RunSummary
    }

    @EnvironmentObject private var store: GameStore
    @State private var session: GameSession
    @State private var outcome: Outcome?
    private let onExit: () -> Void

    init(session: GameSession, onExit: @escaping () -> Void) {
        _session = State(initialValue: session)
        self.onExit = onExit
    }

    var body: some View {
        ZStack(alignment: .topLeading) {
            GameSceneHost(session: session) { result in
                outcome = Outcome(result: result, summary: store.record(result))
            }
            .id(session.id)
            .ignoresSafeArea()

            Button(action: onExit) {
                Image(systemName: "xmark")
                    .font(.title3.weight(.bold))
                    .padding(12)
                    .background(Circle().fill(.ultraThinMaterial))
            }
            .buttonStyle(.plain)
            .padding(.leading, 24)
            .padding(.top, 12)

            if let outcome {
                ResultCard(
                    outcome: outcome,
                    canRetry: canRetry,
                    shareText: shareText(for: outcome),
                    onRetry: retry,
                    onExit: onExit
                )
                .frame(maxWidth: .infinity, maxHeight: .infinity)
                .background(Color.black.opacity(0.25).ignoresSafeArea())
            }
        }
    }

    private var canRetry: Bool {
        if case .daily = session.config.mode { return store.dailyAttemptsLeft > 0 }
        return true
    }

    private func retry() {
        let config: RunConfig?
        switch session.config.mode {
        case .endless: config = store.endlessConfig()
        case .daily: config = store.startDailyAttempt()
        }
        guard let config else { return }
        outcome = nil
        session = GameSession(config: config)
    }

    private func shareText(for outcome: Outcome) -> String {
        if case let .daily(dayNumber) = outcome.result.config.mode {
            return DailyChallenge.shareText(
                dayNumber: dayNumber,
                bestMeters: outcome.summary.dailyBest ?? outcome.result.meters,
                attemptsUsed: store.dailyAttemptsUsed
            )
        }
        return "🦖 Mình vừa chạy \(outcome.result.meters)m với \(outcome.result.config.species.displayName) trong DinoEvo!"
    }
}

/// Builds the SpriteKit scene once the real view size is known.
private struct GameSceneHost: View {
    let session: GameSession
    let onGameOver: (RunResult) -> Void

    @State private var scene: GameScene?

    var body: some View {
        GeometryReader { geo in
            ZStack {
                Palette.skyColor
                if let scene {
                    SpriteView(scene: scene, options: [.ignoresSiblingOrder])
                }
            }
            .onAppear { makeScene(size: geo.size) }
            .onChange(of: geo.size) { _, newSize in makeScene(size: newSize) }
        }
    }

    private func makeScene(size: CGSize) {
        guard scene == nil, size.width > 0, size.height > 0 else { return }
        let newScene = GameScene(size: size, config: session.config)
        newScene.onGameOver = onGameOver
        scene = newScene
    }
}

private struct ResultCard: View {
    let outcome: GameContainerView.Outcome
    let canRetry: Bool
    let shareText: String
    let onRetry: () -> Void
    let onExit: () -> Void

    private var isDaily: Bool {
        if case .daily = outcome.result.config.mode { return true }
        return false
    }

    var body: some View {
        VStack(spacing: 10) {
            Text(outcome.summary.isNewBest ? "KỶ LỤC MỚI!" : "GAME OVER")
                .font(.system(size: 26, weight: .black, design: .monospaced))
            Text("\(outcome.result.meters) m")
                .font(.system(size: 40, weight: .bold, design: .monospaced))
            Text("🌵 \(outcome.result.cactiPassed)   🐦 \(outcome.result.birdsPassed)   🧬 +\(outcome.summary.dnaEarned)")
                .font(.system(.body, design: .monospaced))
            if let best = outcome.summary.dailyBest {
                Text("Tốt nhất hôm nay: \(best) m")
                    .font(.system(.footnote, design: .monospaced))
            }

            HStack(spacing: 12) {
                if canRetry {
                    Button("CHƠI LẠI", action: onRetry)
                        .buttonStyle(.borderedProminent)
                }
                ShareLink(item: shareText) {
                    Label("Chia sẻ", systemImage: "square.and.arrow.up")
                }
                .buttonStyle(.bordered)
                Button("MENU", action: onExit)
                    .buttonStyle(.bordered)
            }
            .font(.system(.headline, design: .monospaced))
            .tint(Palette.inkColor)

            if isDaily && !canRetry {
                Text("Hết lượt hôm nay, mai quay lại nhé!")
                    .font(.system(.caption, design: .monospaced))
            }
        }
        .padding(24)
        .background(RoundedRectangle(cornerRadius: 18).fill(Palette.skyColor))
        .overlay(RoundedRectangle(cornerRadius: 18).stroke(Palette.inkColor, lineWidth: 2))
    }
}
