import SpriteKit
import UIKit

/// Turns ASCII pixel art into images/textures. One character = one pixel; characters
/// missing from the palette are transparent. Textures use nearest filtering so they
/// stay crisp when scaled up.
enum PixelArt {
    static func image(_ rows: [String], palette: [Character: UIColor]) -> UIImage {
        let width = rows.map(\.count).max() ?? 0
        let format = UIGraphicsImageRendererFormat.default()
        format.scale = 1
        format.opaque = false
        let renderer = UIGraphicsImageRenderer(size: CGSize(width: width, height: rows.count), format: format)
        return renderer.image { ctx in
            for (y, row) in rows.enumerated() {
                for (x, char) in row.enumerated() {
                    guard let color = palette[char] else { continue }
                    color.setFill()
                    ctx.fill(CGRect(x: x, y: y, width: 1, height: 1))
                }
            }
        }
    }

    static func texture(_ rows: [String], palette: [Character: UIColor]) -> SKTexture {
        let texture = SKTexture(image: image(rows, palette: palette))
        texture.filteringMode = .nearest
        return texture
    }
}

/// Original placeholder art (not the Chrome dino). Swap for real art later.
///  `#` body · `B` belly · `W` eye · `K` pupil · `X` dead eye
///  `h` horns (Trike only) · `s` spikes (Ankylo only) · `w` crest (Ptero only)
enum Sprites {
    private static let body: [String] = [
        ".......ww.hh....",
        ".........######.",
        "........##W#####",
        "........##K#####",
        "........########",
        "........#####...",
        "...s.s..######..",
        "..s#s#s#####....",
        "#.#########B#...",
        "##########BB....",
        ".#########B.....",
        "..#######B......",
        "...######.......",
    ]

    static let dinoRunA = body + [
        "...##..##.......",
        "...#....##......",
        "...##...........",
    ]

    static let dinoRunB = body + [
        "...##..##.......",
        "....##..#.......",
        "........##......",
    ]

    static let dinoJump = body + [
        "...##..##.......",
        "...#....#.......",
        "...##...##......",
    ]

    private static let duckBody: [String] = [
        "..............hh......",
        ".............########.",
        "s.s.s.......##W#######",
        "#s#s##########K#######",
        "######################",
        ".##########BB####.....",
        "..########BB.#........",
        "...#######B...........",
    ]

    static let dinoDuckA = duckBody + [
        "....##...##...........",
        "....#.....##..........",
    ]

    static let dinoDuckB = duckBody + [
        "....##...##...........",
        ".....##..#............",
    ]

    static func dead(_ rows: [String]) -> [String] {
        rows.map {
            $0.replacingOccurrences(of: "W", with: "X")
                .replacingOccurrences(of: "K", with: "X")
        }
    }

    static let cactusSmall: [String] = [
        "...##...",
        "..####..",
        "..####.#",
        "#.####.#",
        "#.####.#",
        "#.######",
        "######..",
        "..####..",
        "..####..",
        "..####..",
        "..####..",
        "..####..",
    ]

    static let cactusBig: [String] = [
        "....##....",
        "...####...",
        "...####..#",
        "#..####..#",
        "#..####..#",
        "#..####.##",
        "##.######.",
        ".######...",
        "...####...",
        "...####...",
        "...####...",
        "...####...",
        "...####...",
        "...####...",
        "...####...",
        "...####...",
    ]

    static let birdUp: [String] = [
        "....#.......",
        "....##......",
        "....###.....",
        "..#.####....",
        ".##.#####...",
        "###########.",
        "....########",
        "......####..",
        "............",
    ]

    static let birdDown: [String] = [
        "............",
        "..#.........",
        ".##.........",
        "###########.",
        "....########",
        "....#####...",
        "....###.....",
        "....##......",
        "....#.......",
    ]

    static let orb: [String] = [
        "..#..",
        ".#W#.",
        "#WWW#",
        ".#W#.",
        "..#..",
    ]

    static let cloud: [String] = [
        ".....####.....",
        "...##....##...",
        ".##........##.",
        "##############",
    ]

    static func dinoPalette(for species: Species) -> [Character: UIColor] {
        var palette: [Character: UIColor] = [
            "#": species.bodyColor,
            "B": species.bellyColor,
            "W": .white,
            "K": Palette.ink,
            "X": .systemRed,
        ]
        switch species {
        case .trike: palette["h"] = Palette.horn
        case .ankylo: palette["s"] = Palette.spikes
        case .ptero: palette["w"] = Palette.crest
        case .rex, .raptor: break
        }
        return palette
    }
}

struct DinoTextures {
    let run: [SKTexture]
    let duck: [SKTexture]
    let jump: SKTexture
    let dead: SKTexture

    init(species: Species) {
        let palette = Sprites.dinoPalette(for: species)
        run = [Sprites.dinoRunA, Sprites.dinoRunB].map { PixelArt.texture($0, palette: palette) }
        duck = [Sprites.dinoDuckA, Sprites.dinoDuckB].map { PixelArt.texture($0, palette: palette) }
        jump = PixelArt.texture(Sprites.dinoJump, palette: palette)
        dead = PixelArt.texture(Sprites.dead(Sprites.dinoJump), palette: palette)
    }
}
