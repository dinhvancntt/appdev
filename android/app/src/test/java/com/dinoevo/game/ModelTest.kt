package com.dinoevo.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * Pins the RNG and hash to the same values the iOS app produces, so the daily
 * challenge map is identical on Android and iPhone.
 */
class ModelTest {
    @Test
    fun splitMixMatchesReferenceValues() {
        val rng = SeededRandom(42)
        assertEquals(0xBDD732262FEB6E95uL.toLong(), rng.next())
        assertEquals(0x28EFE333B266F103uL.toLong(), rng.next())
        assertEquals(0x47526757130F9F52uL.toLong(), rng.next())
    }

    @Test
    fun sameSeedGivesSameSequence() {
        val a = SeededRandom(7)
        val b = SeededRandom(7)
        repeat(100) { assertEquals(a.next(), b.next()) }
    }

    @Test
    fun unitStaysInRange() {
        val rng = SeededRandom(123)
        repeat(10_000) {
            val value = rng.unit()
            assertTrue(value >= 0 && value < 1)
        }
    }

    @Test
    fun stableHashMatchesFnv1aVectors() {
        assertEquals(0xCBF29CE484222325uL.toLong(), StableHash.fnv1a(""))
        assertEquals(0xAF63DC4C8601EC8CuL.toLong(), StableHash.fnv1a("a"))
    }

    @Test
    fun dailySeedMatchesIos() {
        assertEquals(0x6C57BEB6E3D7C968uL.toLong(), DailyChallenge.seed("2026-12-05"))
        assertNotEquals(DailyChallenge.seed("2026-12-05"), DailyChallenge.seed("2026-12-06"))
    }

    @Test
    fun dayNumberAndKey() {
        assertEquals(1, DailyChallenge.dayNumber(LocalDate.of(2026, 12, 1)))
        assertEquals(5, DailyChallenge.dayNumber(LocalDate.of(2026, 12, 5)))
        assertEquals("2026-12-05", DailyChallenge.key(LocalDate.of(2026, 12, 5)))
    }
}
