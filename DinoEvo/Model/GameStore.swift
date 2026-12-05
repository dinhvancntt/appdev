import Combine
import Foundation

/// Player progress, saved as JSON in UserDefaults.
final class GameStore: ObservableObject {
    struct DailyRecord: Codable, Equatable {
        var dayKey: String
        var attemptsUsed: Int
        var bestMeters: Int
    }

    struct SaveData: Codable, Equatable {
        var dna = 0
        var unlocked: Set<Species> = [.rex]
        var selected: Species = .rex
        var bestMeters = 0
        var totalRuns = 0
        var daily: DailyRecord?
    }

    struct RunSummary {
        var dnaEarned: Int
        var isNewBest: Bool
        var dailyBest: Int?
    }

    private static let storageKey = "dinoevo.save.v1"

    @Published private(set) var data: SaveData {
        didSet { save() }
    }

    private let defaults: UserDefaults
    private let now: () -> Date

    init(defaults: UserDefaults = .standard, now: @escaping () -> Date = { Date() }) {
        self.defaults = defaults
        self.now = now
        var loaded = SaveData()
        if let raw = defaults.data(forKey: Self.storageKey),
           let decoded = try? JSONDecoder().decode(SaveData.self, from: raw) {
            loaded = decoded
        }
        _data = Published(initialValue: loaded)
    }

    // MARK: Species

    func isUnlocked(_ species: Species) -> Bool {
        data.unlocked.contains(species)
    }

    @discardableResult
    func unlock(_ species: Species) -> Bool {
        guard !isUnlocked(species), data.dna >= species.cost else { return false }
        var next = data
        next.dna -= species.cost
        next.unlocked.insert(species)
        next.selected = species
        data = next
        return true
    }

    func select(_ species: Species) {
        guard isUnlocked(species) else { return }
        data.selected = species
    }

    // MARK: Daily challenge

    var todayKey: String { DailyChallenge.key(for: now()) }
    var todayNumber: Int { DailyChallenge.dayNumber(for: now()) }

    private var todayRecord: DailyRecord? {
        data.daily?.dayKey == todayKey ? data.daily : nil
    }

    var dailyAttemptsUsed: Int { todayRecord?.attemptsUsed ?? 0 }
    var dailyAttemptsLeft: Int { max(0, DailyChallenge.attemptsPerDay - dailyAttemptsUsed) }
    var dailyBestToday: Int { todayRecord?.bestMeters ?? 0 }

    /// Spends one attempt up front, so quitting a bad run doesn't refund it.
    /// Daily always uses Rex so the playing field is equal.
    func startDailyAttempt() -> RunConfig? {
        guard dailyAttemptsLeft > 0 else { return nil }
        let key = todayKey
        var record = todayRecord ?? DailyRecord(dayKey: key, attemptsUsed: 0, bestMeters: 0)
        record.attemptsUsed += 1
        data.daily = record
        return RunConfig(mode: .daily(dayNumber: todayNumber), species: .rex, seed: DailyChallenge.seed(for: key))
    }

    func endlessConfig() -> RunConfig {
        RunConfig(mode: .endless, species: data.selected, seed: UInt64.random(in: .min ... .max))
    }

    // MARK: Results

    func record(_ result: RunResult) -> RunSummary {
        var next = data
        let earned = result.dnaEarned
        next.dna += earned
        next.totalRuns += 1
        let isNewBest = result.meters > next.bestMeters
        if isNewBest { next.bestMeters = result.meters }

        var dailyBest: Int?
        if case .daily = result.config.mode, var record = next.daily {
            record.bestMeters = max(record.bestMeters, result.meters)
            next.daily = record
            dailyBest = record.bestMeters
        }
        data = next
        return RunSummary(dnaEarned: earned, isNewBest: isNewBest, dailyBest: dailyBest)
    }

    private func save() {
        guard let raw = try? JSONEncoder().encode(data) else { return }
        defaults.set(raw, forKey: Self.storageKey)
    }
}
