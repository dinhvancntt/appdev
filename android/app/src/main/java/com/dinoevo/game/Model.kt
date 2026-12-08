package com.dinoevo.game

import android.graphics.Color
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt

/** Same as UIColor(red:green:blue:) on iOS: channel values in 0...1. */
fun rgb(r: Double, g: Double, b: Double): Int =
    Color.rgb((r * 255).roundToInt(), (g * 255).roundToInt(), (b * 255).roundToInt())

object Palette {
    val sky = rgb(0.97, 0.96, 0.92)
    val ink = rgb(0.27, 0.27, 0.29)
    val cactus = rgb(0.30, 0.52, 0.33)
    val bird = rgb(0.45, 0.36, 0.50)
    val dna = rgb(0.13, 0.70, 0.82)
    val cloud = rgb(0.80, 0.80, 0.80)
    val horn = rgb(0.80, 0.70, 0.50)
    val spikes = rgb(0.55, 0.40, 0.25)
    val crest = rgb(0.95, 0.55, 0.20)
    val red = Color.rgb(255, 59, 48) // iOS systemRed
}

enum class Ability(val title: String) {
    BASIC("Cơ bản"),
    DOUBLE_JUMP("Nhảy đôi"),
    SMASH("Húc đổ"),
    ARMOR("Giáp"),
    GLIDE("Lượn"),
}

enum class Species(
    val displayName: String,
    /** DNA needed to unlock. */
    val cost: Int,
    val ability: Ability,
    val abilityDescription: String,
    val bodyColor: Int,
    val bellyColor: Int,
) {
    REX(
        "Rex", 0, Ability.BASIC,
        "Khủng long khởi đầu. Không có kỹ năng, dùng cho Thử thách hằng ngày.",
        rgb(0.49, 0.57, 0.42), rgb(0.90, 0.70, 0.60),
    ),
    RAPTOR(
        "Raptor", 200, Ability.DOUBLE_JUMP,
        "Chạm bên phải lần nữa khi đang bay để nhảy thêm lần hai.",
        rgb(0.42, 0.60, 0.78), rgb(0.96, 0.87, 0.72),
    ),
    TRIKE(
        "Trike", 450, Ability.SMASH,
        "Va vào xương rồng hoặc đá thiên thạch sẽ húc đổ nó. Hồi chiêu 6 giây.",
        rgb(0.86, 0.56, 0.40), rgb(0.98, 0.86, 0.68),
    ),
    ANKYLO(
        "Ankylo", 800, Ability.ARMOR,
        "Có thêm 1 mạng mỗi lượt chạy.",
        rgb(0.42, 0.62, 0.60), rgb(0.92, 0.86, 0.72),
    ),
    PTERO(
        "Ptero", 1300, Ability.GLIDE,
        "Giữ bên phải khi đang rơi để lượn chậm xuống.",
        rgb(0.64, 0.50, 0.77), rgb(0.99, 0.80, 0.82),
    );

    /** Saved name, same raw values as the iOS app. */
    val key: String get() = name.lowercase()

    companion object {
        fun fromKey(key: String): Species? = entries.firstOrNull { it.key == key }
    }
}

sealed class RunMode {
    object Endless : RunMode()
    data class Daily(val dayNumber: Int) : RunMode()
}

data class RunConfig(val mode: RunMode, val species: Species, val seed: Long)

data class RunResult(
    val config: RunConfig,
    val meters: Int,
    val orbsCollected: Int,
    val cactiPassed: Int,
    val birdsPassed: Int,
    val goldOrbs: Int = 0,
    val rocksPassed: Int = 0,
) {
    val dnaEarned: Int get() = dnaFor(meters, orbsCollected, goldOrbs)

    companion object {
        const val DNA_PER_ORB = 1
        const val DNA_PER_GOLD_ORB = 5
        /** Distance only pays at milestones: every full 1000 m gives 2 DNA. */
        const val MILESTONE_METERS = 1000
        const val DNA_PER_MILESTONE = 2

        fun dnaFor(meters: Int, orbs: Int, goldOrbs: Int): Int =
            orbs * DNA_PER_ORB + goldOrbs * DNA_PER_GOLD_ORB + (meters / MILESTONE_METERS) * DNA_PER_MILESTONE
    }
}

/**
 * Deterministic RNG (SplitMix64), bit-for-bit the same as the iOS version, so the
 * daily challenge map is the same on every device.
 */
class SeededRandom(seed: Long) {
    private var state = seed

    fun next(): Long {
        state += 0x9E3779B97F4A7C15uL.toLong()
        var z = state
        z = (z xor (z ushr 30)) * 0xBF58476D1CE4E5B9uL.toLong()
        z = (z xor (z ushr 27)) * 0x94D049BB133111EBuL.toLong()
        return z xor (z ushr 31)
    }

    /** Uniform value in [0, 1). */
    fun unit(): Double = (next() ushr 11).toDouble() / (1L shl 53).toDouble()

    fun chance(probability: Double): Boolean = unit() < probability
}

object StableHash {
    /** FNV-1a 64-bit over UTF-8 bytes. */
    fun fnv1a(string: String): Long {
        var hash = 0xCBF29CE484222325uL.toLong()
        for (byte in string.toByteArray(Charsets.UTF_8)) {
            hash = hash xor (byte.toLong() and 0xFF)
            hash *= 0x100000001B3L
        }
        return hash
    }
}

/** Same map for everyone each day (UTC), 3 attempts, Wordle-style share text. */
object DailyChallenge {
    const val ATTEMPTS_PER_DAY = 3

    /** Day #1 of the daily challenge. */
    private val epoch: LocalDate = LocalDate.of(2026, 12, 1)

    fun today(): LocalDate = LocalDate.now(ZoneOffset.UTC)

    fun key(date: LocalDate): String =
        "%04d-%02d-%02d".format(Locale.ROOT, date.year, date.monthValue, date.dayOfMonth)

    fun dayNumber(date: LocalDate): Int = ChronoUnit.DAYS.between(epoch, date).toInt() + 1

    fun seed(key: String): Long = StableHash.fnv1a("dinoevo-daily-$key")

    fun shareText(dayNumber: Int, bestMeters: Int, attemptsUsed: Int): String {
        val filled = (bestMeters / 300).coerceIn(0, 10)
        val bar = "🟩".repeat(filled) + "⬜️".repeat(10 - filled)
        return "🦖 DinoEvo Daily #$dayNumber\n" +
            "📏 ${bestMeters}m · $attemptsUsed/$ATTEMPTS_PER_DAY lượt\n" +
            bar
    }
}
