package com.dinoevo.game

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import kotlin.random.Random

/** Player progress, saved as JSON in SharedPreferences. Same rules as the iOS GameStore. */
class GameStore(context: Context, private val now: () -> LocalDate = { DailyChallenge.today() }) {
    data class DailyRecord(val dayKey: String, var attemptsUsed: Int, var bestMeters: Int)

    data class RunSummary(val dnaEarned: Int, val isNewBest: Boolean, val dailyBest: Int?)

    private val prefs = context.getSharedPreferences("dinoevo", Context.MODE_PRIVATE)

    var dna = 0
        private set
    private val unlocked = mutableSetOf(Species.REX)
    var selected = Species.REX
        private set
    var bestMeters = 0
        private set
    var totalRuns = 0
        private set
    private var daily: DailyRecord? = null

    init {
        load()
    }

    // Species

    fun isUnlocked(species: Species) = species in unlocked

    fun unlock(species: Species): Boolean {
        if (isUnlocked(species) || dna < species.cost) return false
        dna -= species.cost
        unlocked += species
        selected = species
        save()
        return true
    }

    fun select(species: Species) {
        if (!isUnlocked(species)) return
        selected = species
        save()
    }

    // Daily challenge

    val todayKey: String get() = DailyChallenge.key(now())
    val todayNumber: Int get() = DailyChallenge.dayNumber(now())

    private val todayRecord: DailyRecord? get() = daily?.takeIf { it.dayKey == todayKey }

    val dailyAttemptsUsed: Int get() = todayRecord?.attemptsUsed ?: 0
    val dailyAttemptsLeft: Int get() = maxOf(0, DailyChallenge.ATTEMPTS_PER_DAY - dailyAttemptsUsed)
    val dailyBestToday: Int get() = todayRecord?.bestMeters ?: 0

    /**
     * Spends one attempt up front, so quitting a bad run doesn't refund it.
     * Daily always uses Rex so the playing field is equal.
     */
    fun startDailyAttempt(): RunConfig? {
        if (dailyAttemptsLeft <= 0) return null
        val key = todayKey
        val record = todayRecord ?: DailyRecord(key, 0, 0)
        record.attemptsUsed += 1
        daily = record
        save()
        return RunConfig(RunMode.Daily(todayNumber), Species.REX, DailyChallenge.seed(key))
    }

    fun endlessConfig() = RunConfig(RunMode.Endless, selected, Random.nextLong())

    // Results

    fun record(result: RunResult): RunSummary {
        val earned = result.dnaEarned
        dna += earned
        totalRuns += 1
        val isNewBest = result.meters > bestMeters
        if (isNewBest) bestMeters = result.meters

        var dailyBest: Int? = null
        val record = daily
        if (result.config.mode is RunMode.Daily && record != null) {
            record.bestMeters = maxOf(record.bestMeters, result.meters)
            dailyBest = record.bestMeters
        }
        save()
        return RunSummary(earned, isNewBest, dailyBest)
    }

    /** Extra DNA from watching a rewarded ad on the result screen. */
    fun addBonusDna(amount: Int) {
        if (amount <= 0) return
        dna += amount
        save()
    }

    // Storage

    private fun load() {
        val raw = prefs.getString(STORAGE_KEY, null) ?: return
        try {
            val json = JSONObject(raw)
            dna = json.optInt("dna", 0)
            val list = json.optJSONArray("unlocked")
            if (list != null) {
                for (i in 0 until list.length()) Species.fromKey(list.getString(i))?.let { unlocked += it }
            }
            selected = Species.fromKey(json.optString("selected")) ?: Species.REX
            if (selected !in unlocked) selected = Species.REX
            bestMeters = json.optInt("bestMeters", 0)
            totalRuns = json.optInt("totalRuns", 0)
            daily = json.optJSONObject("daily")?.let {
                DailyRecord(it.getString("dayKey"), it.getInt("attemptsUsed"), it.getInt("bestMeters"))
            }
        } catch (e: Exception) {
            // Corrupt save: keep defaults, like the iOS version does.
        }
    }

    private fun save() {
        val json = JSONObject()
            .put("dna", dna)
            .put("unlocked", JSONArray(Species.entries.filter { it in unlocked }.map { it.key }))
            .put("selected", selected.key)
            .put("bestMeters", bestMeters)
            .put("totalRuns", totalRuns)
        daily?.let {
            json.put(
                "daily",
                JSONObject()
                    .put("dayKey", it.dayKey)
                    .put("attemptsUsed", it.attemptsUsed)
                    .put("bestMeters", it.bestMeters),
            )
        }
        prefs.edit().putString(STORAGE_KEY, json.toString()).apply()
    }

    companion object {
        private const val STORAGE_KEY = "dinoevo.save.v1"
    }
}
