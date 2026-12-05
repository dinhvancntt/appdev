import Foundation

/// Same map for everyone each day (UTC), 3 attempts, Wordle-style share text.
enum DailyChallenge {
    static let attemptsPerDay = 3

    private static let calendar: Calendar = {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "UTC")!
        return calendar
    }()

    /// Day #1 of the daily challenge.
    static let epoch: Date = calendar.date(from: DateComponents(year: 2026, month: 12, day: 1))!

    static func key(for date: Date) -> String {
        let c = calendar.dateComponents([.year, .month, .day], from: date)
        return String(format: "%04d-%02d-%02d", c.year ?? 0, c.month ?? 0, c.day ?? 0)
    }

    static func dayNumber(for date: Date) -> Int {
        let days = calendar.dateComponents([.day], from: epoch, to: calendar.startOfDay(for: date)).day ?? 0
        return days + 1
    }

    static func seed(for key: String) -> UInt64 {
        StableHash.fnv1a("dinoevo-daily-" + key)
    }

    static func shareText(dayNumber: Int, bestMeters: Int, attemptsUsed: Int) -> String {
        let filled = min(10, max(0, bestMeters / 300))
        let bar = String(repeating: "🟩", count: filled) + String(repeating: "⬜️", count: 10 - filled)
        return """
        🦖 DinoEvo Daily #\(dayNumber)
        📏 \(bestMeters)m · \(attemptsUsed)/\(attemptsPerDay) lượt
        \(bar)
        """
    }
}
