import SwiftUI

struct DinoPortrait: View {
    let species: Species

    var body: some View {
        Image(uiImage: PixelArt.image(Sprites.dinoJump, palette: Sprites.dinoPalette(for: species)))
            .resizable()
            .interpolation(.none)
            .scaledToFit()
    }
}

struct MenuButton: View {
    let title: String
    let subtitle: String
    let action: () -> Void

    @Environment(\.isEnabled) private var isEnabled

    var body: some View {
        Button(action: action) {
            VStack(alignment: .leading, spacing: 2) {
                Text(title)
                    .font(.system(.headline, design: .monospaced).weight(.bold))
                Text(subtitle)
                    .font(.system(.caption, design: .monospaced))
                    .opacity(0.8)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.horizontal, 16)
            .padding(.vertical, 10)
            .background(RoundedRectangle(cornerRadius: 10).fill(Palette.inkColor))
            .foregroundStyle(Palette.skyColor)
            .opacity(isEnabled ? 1 : 0.4)
        }
        .buttonStyle(.plain)
    }
}
