package com.dinoevo.game

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.SoundPool
import android.os.Handler
import android.os.Looper
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

enum class Sfx { JUMP, JUMP2, ORB, GOLD, HIT, DIE, SMASH, WHISTLE, BOOM, BIOME }

/**
 * 8-bit music and sound effects, synthesized in code (no audio files in the app).
 * The sounds are rendered to WAV files in the cache once, then played with
 * SoundPool (effects) and a looping MediaPlayer (music).
 */
object Sound {
    private const val RATE = 22050
    /** Full volume while a run is going, quiet background in menus. */
    private const val MUSIC_RUN_VOLUME = 0.85f
    private const val MUSIC_MENU_VOLUME = 0.3f
    private const val SFX_VOLUME = 0.8f

    private var soundPool: SoundPool? = null
    private val ids = mutableMapOf<Sfx, Int>()
    private var music: MediaPlayer? = null
    private var started = false
    private var foreground = false
    private var running = false

    var muted = false
        private set

    fun init(context: Context, muted: Boolean) {
        this.muted = muted
        if (started) return
        started = true
        val dir = File(context.cacheDir, "sound-v1").apply { mkdirs() }
        val main = Handler(Looper.getMainLooper())
        Thread {
            val files = mutableMapOf<Sfx, File>()
            for (sfx in Sfx.entries) {
                files[sfx] = writeWav(File(dir, "${sfx.name.lowercase()}.wav"), render(sfx))
            }
            val musicFile = writeWav(File(dir, "music.wav"), Synth.music())
            main.post { setUp(files, musicFile) }
        }.start()
    }

    private fun setUp(files: Map<Sfx, File>, musicFile: File) {
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        val pool = SoundPool.Builder().setMaxStreams(6).setAudioAttributes(attributes).build()
        for ((sfx, file) in files) ids[sfx] = pool.load(file.path, 1)
        soundPool = pool

        try {
            music = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build(),
                )
                setDataSource(musicFile.path)
                isLooping = true
                prepare()
            }
        } catch (e: Exception) {
            music = null
        }
        updateMusic()
    }

    fun play(sfx: Sfx, volume: Float = 1f, rate: Float = 1f) {
        if (muted) return
        val pool = soundPool ?: return
        val id = ids[sfx] ?: return
        val v = SFX_VOLUME * volume
        pool.play(id, v, v, 1, 0, rate)
    }

    fun setMuted(value: Boolean) {
        muted = value
        updateMusic()
    }

    /** Call from Activity.onResume / onPause. */
    fun setForeground(value: Boolean) {
        foreground = value
        updateMusic()
    }

    /**
     * Call with true when a run starts (the track restarts from the top at full
     * volume) and false when it ends or the player leaves (quiet menu volume).
     */
    fun setRunning(value: Boolean) {
        val restart = value && !running
        running = value
        if (restart) {
            try {
                music?.seekTo(0)
            } catch (e: IllegalStateException) {
                // Player not ready; ignore.
            }
        }
        updateMusic()
    }

    private fun updateMusic() {
        val player = music ?: return
        try {
            val volume = if (running) MUSIC_RUN_VOLUME else MUSIC_MENU_VOLUME
            player.setVolume(volume, volume)
            if (foreground && !muted) {
                if (!player.isPlaying) player.start()
            } else if (player.isPlaying) {
                player.pause()
            }
        } catch (e: IllegalStateException) {
            // Player not ready; ignore.
        }
    }

    private fun render(sfx: Sfx): FloatArray = when (sfx) {
        Sfx.JUMP -> Synth.sweep(380.0, 820.0, 0.13, 0.5)
        Sfx.JUMP2 -> Synth.sweep(620.0, 1300.0, 0.12, 0.45)
        Sfx.ORB -> Synth.notes(listOf(988.0, 1319.0), 0.06, 0.4)
        Sfx.GOLD -> Synth.notes(listOf(1047.0, 1319.0, 1568.0, 2093.0), 0.055, 0.4)
        Sfx.HIT -> Synth.mix(Synth.noise(0.16, 0.5, 0.35), Synth.sweep(220.0, 80.0, 0.2, 0.4))
        Sfx.DIE -> Synth.sweep(640.0, 90.0, 0.55, 0.5)
        Sfx.SMASH -> Synth.mix(Synth.noise(0.22, 0.6, 0.2), Synth.sweep(160.0, 60.0, 0.2, 0.5, sine = true))
        Sfx.WHISTLE -> Synth.sweep(1500.0, 450.0, 0.7, 0.18, sine = true)
        Sfx.BOOM -> Synth.mix(Synth.noise(0.55, 0.7, 0.08), Synth.sweep(90.0, 30.0, 0.5, 0.8, sine = true))
        Sfx.BIOME -> Synth.notes(listOf(523.0, 659.0, 784.0, 1047.0, 1319.0), 0.08, 0.35)
    }

    private fun writeWav(file: File, samples: FloatArray): File {
        val data = ByteBuffer.allocate(samples.size * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (s in samples) data.putShort((s.coerceIn(-1f, 1f) * 32767).toInt().toShort())
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray())
            putInt(36 + samples.size * 2)
            put("WAVE".toByteArray())
            put("fmt ".toByteArray())
            putInt(16)
            putShort(1) // PCM
            putShort(1) // mono
            putInt(RATE)
            putInt(RATE * 2)
            putShort(2)
            putShort(16)
            put("data".toByteArray())
            putInt(samples.size * 2)
        }
        FileOutputStream(file).use {
            it.write(header.array())
            it.write(data.array())
        }
        return file
    }

    private object Synth {
        fun freq(midi: Int) = 440.0 * 2.0.pow((midi - 69) / 12.0)

        fun square(phase: Double, duty: Double = 0.5) = if (phase - phase.toLong() < duty) 1.0 else -1.0

        fun triangle(phase: Double): Double {
            val p = phase - phase.toLong()
            return 4 * abs(p - 0.5) - 1
        }

        fun sweep(from: Double, to: Double, seconds: Double, volume: Double, sine: Boolean = false): FloatArray {
            val n = (seconds * RATE).toInt()
            var phase = 0.0
            return FloatArray(n) { i ->
                val t = i.toDouble() / n
                phase += lerp(from, to, t) / RATE
                val wave = if (sine) sin(2 * PI * phase) else square(phase, 0.25)
                (wave * volume * (1 - t) * (1 - t)).toFloat()
            }
        }

        fun notes(freqs: List<Double>, each: Double, volume: Double): FloatArray {
            val per = (each * RATE).toInt()
            val out = FloatArray(per * freqs.size + per)
            freqs.forEachIndexed { k, f ->
                var phase = 0.0
                val len = if (k == freqs.size - 1) per * 2 else per
                for (i in 0 until len) {
                    phase += f / RATE
                    val env = exp(-3.0 * i / len)
                    out[k * per + i] += (square(phase, 0.25) * volume * env).toFloat()
                }
            }
            return out
        }

        fun noise(seconds: Double, volume: Double, smooth: Double): FloatArray {
            val n = (seconds * RATE).toInt()
            var last = 0.0
            val random = Random(7)
            return FloatArray(n) { i ->
                val t = i.toDouble() / n
                last += (random.nextDouble(-1.0, 1.0) - last) * smooth
                (last * volume * (1 - t) * (1 - t) / smooth.coerceAtLeast(0.3)).toFloat()
            }
        }

        fun mix(a: FloatArray, b: FloatArray): FloatArray =
            FloatArray(maxOf(a.size, b.size)) { i -> a.getOrElse(i) { 0f } + b.getOrElse(i) { 0f } }

        // Running music: 16 bars of eighth notes at 160 bpm in A minor (~24 s loop).
        // Part A is the verse, part B a higher, busier chorus. -1 is a rest.
        private const val BPM = 160
        private val melody = intArrayOf(
            // A
            69, 72, 76, 72, 69, 72, 76, 79, // Am
            65, 69, 72, 69, 65, 69, 72, 76, // F
            64, 67, 72, 67, 64, 67, 72, 74, // C
            74, 71, 67, 71, 74, -1, 71, -1, // G
            76, 74, 72, 69, 72, 74, 76, -1, // Am
            77, 76, 72, 69, 72, -1, 69, -1, // F
            67, 72, 76, 79, 76, 72, 67, 72, // C
            71, 68, 64, 68, 71, 74, 76, -1, // E
            // B
            81, -1, 79, 76, 79, -1, 76, 74, // Am
            72, 74, 76, 77, 76, 74, 72, -1, // F
            74, -1, 71, 67, 71, 74, 79, 77, // G
            76, -1, 72, 67, 72, 76, 79, -1, // C
            81, 79, 76, 72, 76, 79, 81, 84, // Am
            81, 77, 72, 77, 81, -1, 77, -1, // F
            79, 74, 71, 74, 79, 83, 86, 83, // G
            80, 76, 71, 68, 71, 76, 80, -1, // E
        )

        // One chord per bar: root (MIDI) and whether it is minor.
        private val chordRoots = intArrayOf(
            45, 41, 48, 43, 45, 41, 48, 40,
            45, 41, 43, 48, 45, 41, 43, 40,
        )
        private val chordMinor = booleanArrayOf(
            true, false, false, false, true, false, false, false,
            true, false, false, false, true, false, false, false,
        )

        fun music(): FloatArray {
            val step = (60.0 / BPM / 2 * RATE).toInt()
            val half = step / 2
            val out = FloatArray(step * melody.size)
            val random = Random(42)
            val bars = melody.size / 8

            fun hit(start: Int, seconds: Double, gen: (k: Int, t: Double) -> Double) {
                val len = (seconds * RATE).toInt()
                for (k in 0 until len) {
                    val i = start + k
                    if (i >= out.size) break
                    out[i] += gen(k, k.toDouble() / len).toFloat()
                }
            }

            for ((i, note) in melody.withIndex()) {
                val start = i * step
                val bar = i / 8
                val inBar = i % 8
                val chorus = bar >= bars / 2
                val root = chordRoots[bar]
                val third = if (chordMinor[bar]) 3 else 4

                // Lead: 25% pulse, a little brighter in the chorus.
                if (note >= 0) {
                    val f = freq(note)
                    val level = if (chorus) 0.17 else 0.15
                    var phase = 0.0
                    for (k in 0 until step) {
                        phase += f / RATE
                        val t = k.toDouble() / step
                        val env = (if (k < 100) k / 100.0 else 1.0) * (0.55 + 0.45 * exp(-4 * t)) * (if (t > 0.85) (1 - t) / 0.15 else 1.0)
                        out[start + k] += (square(phase, 0.25) * level * env).toFloat()
                    }
                }

                // Bass: driving root / octave eighths on a triangle wave.
                val bass = freq(root + if (inBar % 2 == 0) 0 else 12)
                var bassPhase = 0.0
                for (k in 0 until step) {
                    bassPhase += bass / RATE
                    val t = k.toDouble() / step
                    val env = if (t > 0.8) (1 - t) / 0.2 else 1.0
                    out[start + k] += (triangle(bassPhase) * 0.24 * env).toFloat()
                }

                // Arpeggio: quiet 12.5% pulse sixteenths cycling through the chord.
                val chord = intArrayOf(root + 24, root + 24 + third, root + 31, root + 36)
                for (h in 0..1) {
                    val f = freq(chord[(inBar * 2 + h) % chord.size])
                    val level = if (chorus) 0.06 else 0.04
                    var phase = 0.0
                    hit(start + h * half, half.toDouble() / RATE) { _, t ->
                        phase += f / RATE
                        square(phase, 0.125) * level * exp(-5 * t)
                    }
                }

                // Drums. Kick on 1 and 3 (plus the "and" of 4 in the chorus), snare on 2 and 4.
                val kick = inBar == 0 || inBar == 4 || (chorus && inBar == 7)
                if (kick) {
                    var phase = 0.0
                    hit(start, 0.12) { _, t ->
                        phase += lerp(130.0, 40.0, t) / RATE
                        sin(2 * PI * phase) * 0.45 * (1 - t)
                    }
                }
                if (inBar == 2 || inBar == 6) {
                    hit(start, 0.1) { _, t -> random.nextDouble(-1.0, 1.0) * 0.13 * (1 - t) * (1 - t) }
                }
                // Snare roll leading into each new section.
                if ((bar == bars / 2 - 1 || bar == bars - 1) && inBar >= 4) {
                    for (h in 0..1) {
                        hit(start + h * half, 0.05) { _, t -> random.nextDouble(-1.0, 1.0) * 0.09 * (1 - t) }
                    }
                }
                // Hi-hat: off-beats in the verse, every eighth in the chorus.
                if (chorus || inBar % 2 == 1) {
                    hit(start, 0.025) { _, t -> random.nextDouble(-1.0, 1.0) * 0.05 * (1 - t) }
                }
                // Crash at the top of each section.
                if (inBar == 0 && (bar == 0 || bar == bars / 2)) {
                    hit(start, 0.6) { _, t -> random.nextDouble(-1.0, 1.0) * 0.08 * (1 - t) * (1 - t) }
                }
            }

            // Normalize so the music is as loud as the effects.
            val peak = out.maxOf { abs(it) }
            if (peak > 0f) {
                val scale = 0.9f / peak
                for (i in out.indices) out[i] *= scale
            }
            return out
        }
    }
}
