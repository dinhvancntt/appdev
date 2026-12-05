import SwiftUI

struct EvolutionView: View {
    @EnvironmentObject private var store: GameStore
    let onBack: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                Button(action: onBack) {
                    Label("Menu", systemImage: "chevron.left")
                        .font(.system(.headline, design: .monospaced))
                }
                .buttonStyle(.plain)
                Spacer()
                Text("TIẾN HÓA")
                    .font(.system(.title2, design: .monospaced).weight(.black))
                Spacer()
                Text("🧬 \(store.data.dna) DNA")
                    .font(.system(.headline, design: .monospaced))
            }

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 14) {
                    ForEach(Species.allCases) { species in
                        SpeciesCard(species: species)
                    }
                }
                .padding(.vertical, 4)
            }
        }
        .padding(.horizontal, 44)
        .padding(.vertical, 16)
    }
}

private struct SpeciesCard: View {
    @EnvironmentObject private var store: GameStore
    let species: Species

    var body: some View {
        let unlocked = store.isUnlocked(species)
        let selected = store.data.selected == species

        VStack(spacing: 6) {
            DinoPortrait(species: species)
                .frame(width: 72, height: 72)
                .saturation(unlocked ? 1 : 0)
                .opacity(unlocked ? 1 : 0.6)
            Text(species.displayName)
                .font(.system(.headline, design: .monospaced))
            Text(species.ability.title.uppercased())
                .font(.system(.caption, design: .monospaced).weight(.bold))
            Text(species.abilityDescription)
                .font(.caption2)
                .multilineTextAlignment(.center)
                .frame(height: 48, alignment: .top)

            if selected {
                Text("ĐANG DÙNG")
                    .font(.system(.caption, design: .monospaced).weight(.bold))
                    .padding(.vertical, 6)
            } else if unlocked {
                Button("CHỌN") { store.select(species) }
                    .buttonStyle(.bordered)
            } else {
                Button("MỞ · 🧬\(species.cost)") { store.unlock(species) }
                    .buttonStyle(.borderedProminent)
                    .disabled(store.data.dna < species.cost)
            }
        }
        .tint(Palette.inkColor)
        .padding(12)
        .frame(width: 168)
        .background(
            RoundedRectangle(cornerRadius: 14)
                .stroke(Palette.inkColor, lineWidth: selected ? 3 : 1)
        )
    }
}
