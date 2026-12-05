import XCTest
@testable import DinoEvo

final class SeededRandomTests: XCTestCase {
    func testSameSeedGivesSameSequence() {
        var a = SeededRandom(seed: 42)
        var b = SeededRandom(seed: 42)
        for _ in 0..<1_000 {
            XCTAssertEqual(a.next(), b.next())
        }
    }

    func testDifferentSeedsDiffer() {
        var a = SeededRandom(seed: 1)
        var b = SeededRandom(seed: 2)
        XCTAssertNotEqual(a.next(), b.next())
    }

    func testUnitStaysInRange() {
        var rng = SeededRandom(seed: 7)
        for _ in 0..<10_000 {
            let value = rng.unit()
            XCTAssertGreaterThanOrEqual(value, 0)
            XCTAssertLessThan(value, 1)
        }
    }

    func testStableHashMatchesFNV1aVectors() {
        XCTAssertEqual(StableHash.fnv1a(""), 0xCBF2_9CE4_8422_2325)
        XCTAssertEqual(StableHash.fnv1a("a"), 0xAF63_DC4C_8601_EC8C)
    }
}

final class DailyChallengeTests: XCTestCase {
    private func utc(_ year: Int, _ month: Int, _ day: Int, _ hour: Int = 12) -> Date {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "UTC")!
        return calendar.date(from: DateComponents(year: year, month: month, day: day, hour: hour))!
    }

    func testDayNumberStartsAtOne() {
        XCTAssertEqual(DailyChallenge.dayNumber(for: utc(2026, 12, 1, 0)), 1)
        XCTAssertEqual(DailyChallenge.dayNumber(for: utc(2026, 12, 5, 23)), 5)
    }

    func testKeyFormat() {
        XCTAssertEqual(DailyChallenge.key(for: utc(2026, 12, 5)), "2026-12-05")
    }

    func testSeedIsStablePerDay() {
        XCTAssertEqual(DailyChallenge.seed(for: "2026-12-05"), DailyChallenge.seed(for: "2026-12-05"))
        XCTAssertNotEqual(DailyChallenge.seed(for: "2026-12-05"), DailyChallenge.seed(for: "2026-12-06"))
    }
}

final class GameStoreTests: XCTestCase {
    private var defaults: UserDefaults!

    override func setUp() {
        super.setUp()
        defaults = UserDefaults(suiteName: "dinoevo-tests-\(UUID().uuidString)")!
    }

    private func endlessResult(meters: Int, orbs: Int) -> RunResult {
        RunResult(
            config: RunConfig(mode: .endless, species: .rex, seed: 1),
            meters: meters,
            orbsCollected: orbs,
            cactiPassed: 0,
            birdsPassed: 0
        )
    }

    func testUnlockCostsDNA() {
        let store = GameStore(defaults: defaults)
        XCTAssertFalse(store.unlock(.raptor))

        let summary = store.record(endlessResult(meters: 5_000, orbs: 20))
        XCTAssertEqual(summary.dnaEarned, 20 * 3 + 100)
        XCTAssertTrue(summary.isNewBest)

        XCTAssertTrue(store.unlock(.raptor))
        XCTAssertEqual(store.data.dna, 10)
        XCTAssertEqual(store.data.selected, .raptor)
        XCTAssertFalse(store.unlock(.raptor), "already unlocked")
    }

    func testDailyAttemptsAreLimitedAndFair() {
        let fixed = Date(timeIntervalSince1970: 1_796_000_000)
        let store = GameStore(defaults: defaults, now: { fixed })

        let first = store.startDailyAttempt()
        let second = store.startDailyAttempt()
        XCTAssertEqual(first?.seed, second?.seed)
        XCTAssertEqual(first?.species, .rex)
        XCTAssertNotNil(store.startDailyAttempt())
        XCTAssertNil(store.startDailyAttempt())
        XCTAssertEqual(store.dailyAttemptsLeft, 0)
    }

    func testProgressPersists() {
        let store = GameStore(defaults: defaults)
        _ = store.record(endlessResult(meters: 1_234, orbs: 2))

        let reloaded = GameStore(defaults: defaults)
        XCTAssertEqual(reloaded.data, store.data)
        XCTAssertEqual(reloaded.data.bestMeters, 1_234)
    }
}
