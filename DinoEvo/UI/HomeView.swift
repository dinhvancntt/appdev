import SwiftUI

struct HomeView: View {
    @EnvironmentObject private var store: GameStore

    let onPlay: () -> Void
    let onDaily: () -> Void
    let onEvolution: () -> Void

    var body: some View {
        HStack(spacing: 48) {
            VStack(spacing: 10) {
                DinoPortrait(species: store.data.selected)
                    .frame(width: 130, height: 130)
                Text("DINOEVO")
                    .font(.system(size: 38, weight: .black, design: .monospaced))
                Text("Kỷ lục \(store.data.bestMeters)m  ·  🧬 \(store.data.dna)")
                    .font(.system(.subheadline, design: .monospaced))
            }

            VStack(spacing: 12) {
                MenuButton(
                    title: "CHẠY",
                    subtitle: "Vô tận · \(store.data.selected.displayName) · \(store.data.selected.ability.title)",
                    action: onPlay
                )
                MenuButton(
                    title: "THỬ THÁCH #\(store.todayNumber)",
                    subtitle: dailySubtitle,
                    action: onDaily
                )
                .disabled(store.dailyAttemptsLeft == 0)
                MenuButton(title: "TIẾN HÓA", subtitle: "Dùng DNA mở khóa khủng long", action: onEvolution)

                if store.dailyAttemptsUsed > 0 {
                    ShareLink(item: DailyChallenge.shareText(
                        dayNumber: store.todayNumber,
                        bestMeters: store.dailyBestToday,
                        attemptsUsed: store.dailyAttemptsUsed
                    )) {
                        Label("Chia sẻ kết quả hôm nay", systemImage: "square.and.arrow.up")
                            .font(.system(.footnote, design: .monospaced).weight(.semibold))
                    }
                }
            }
            .frame(maxWidth: 340)
        }
        .padding()
    }

    private var dailySubtitle: String {
        let left = store.dailyAttemptsLeft
        if left == 0 { return "Hết lượt · tốt nhất \(store.dailyBestToday)m · mai quay lại" }
        return "Cùng map với mọi người · còn \(left)/\(DailyChallenge.attemptsPerDay) lượt"
    }
}
