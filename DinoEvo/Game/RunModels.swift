import Foundation

struct RunConfig: Equatable {
    enum Mode: Equatable {
        case endless
        case daily(dayNumber: Int)
    }

    var mode: Mode
    var species: Species
    var seed: UInt64
}

struct RunResult {
    static let dnaPerOrb = 3
    static let metersPerDNA = 50

    var config: RunConfig
    var meters: Int
    var orbsCollected: Int
    var cactiPassed: Int
    var birdsPassed: Int

    var dnaEarned: Int {
        orbsCollected * Self.dnaPerOrb + meters / Self.metersPerDNA
    }
}

/// One play-through. A fresh id forces SwiftUI to build a fresh scene on retry.
struct GameSession: Identifiable, Equatable {
    let id = UUID()
    let config: RunConfig
}
