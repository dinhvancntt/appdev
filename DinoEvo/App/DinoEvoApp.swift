import SwiftUI

@main
struct DinoEvoApp: App {
    @StateObject private var store = GameStore()

    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(store)
                .statusBarHidden(true)
                .persistentSystemOverlays(.hidden)
        }
    }
}

struct RootView: View {
    enum Route: Equatable {
        case home
        case evolution
        case game(GameSession)
    }

    @EnvironmentObject private var store: GameStore
    @State private var route: Route = .home

    var body: some View {
        ZStack {
            Palette.skyColor.ignoresSafeArea()
            switch route {
            case .home:
                HomeView(
                    onPlay: { route = .game(GameSession(config: store.endlessConfig())) },
                    onDaily: {
                        if let config = store.startDailyAttempt() {
                            route = .game(GameSession(config: config))
                        }
                    },
                    onEvolution: { route = .evolution }
                )
            case .evolution:
                EvolutionView(onBack: { route = .home })
            case .game(let session):
                GameContainerView(session: session, onExit: { route = .home })
            }
        }
        .foregroundStyle(Palette.inkColor)
    }
}
