import SwiftUI
import UIKit

enum Palette {
    static let sky = UIColor(red: 0.97, green: 0.96, blue: 0.92, alpha: 1)
    static let ink = UIColor(red: 0.27, green: 0.27, blue: 0.29, alpha: 1)
    static let cactus = UIColor(red: 0.30, green: 0.52, blue: 0.33, alpha: 1)
    static let bird = UIColor(red: 0.45, green: 0.36, blue: 0.50, alpha: 1)
    static let dna = UIColor(red: 0.13, green: 0.70, blue: 0.82, alpha: 1)
    static let cloud = UIColor(white: 0.80, alpha: 1)
    static let horn = UIColor(red: 0.80, green: 0.70, blue: 0.50, alpha: 1)
    static let spikes = UIColor(red: 0.55, green: 0.40, blue: 0.25, alpha: 1)
    static let crest = UIColor(red: 0.95, green: 0.55, blue: 0.20, alpha: 1)

    static var skyColor: Color { Color(uiColor: sky) }
    static var inkColor: Color { Color(uiColor: ink) }
}
