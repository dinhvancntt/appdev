package com.dinoevo.game

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.floor

fun lerp(a: Double, b: Double, t: Double) = a + (b - a) * t

/** Blends two ARGB colors; t = 0 gives a, t = 1 gives b. */
fun lerpColor(a: Int, b: Int, t: Double): Int {
    val k = t.coerceIn(0.0, 1.0)
    fun ch(shift: Int) = lerp(((a shr shift) and 0xFF).toDouble(), ((b shr shift) and 0xFF).toDouble(), k).toInt()
    return (ch(24) shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
}

fun withAlpha(color: Int, alpha: Double): Int =
    (color and 0x00FFFFFF) or ((alpha.coerceIn(0.0, 1.0) * 255).toInt() shl 24)

fun shade(color: Int, factor: Double): Int = lerpColor(Color.BLACK, color, factor)

enum class Particles { NONE, SAND, EMBER, SNOW, LEAF }

/** The land changes every [Biome.LENGTH_METERS] meters, in this order, then repeats. */
enum class Biome(
    val title: String,
    val ground: Int,
    val groundEdge: Int,
    val hillsNear: Int,
    val hillsFar: Int,
    val obstacle: Int,
    val skyTint: Int,
    val skyTintAmount: Double,
    val particles: Particles,
    /** More meteors fall here. */
    val meteorFactor: Double,
) {
    GRASSLAND(
        "🌿 ĐỒNG CỎ",
        rgb(0.42, 0.66, 0.32), rgb(0.28, 0.50, 0.22),
        rgb(0.40, 0.68, 0.42), rgb(0.62, 0.82, 0.66),
        rgb(0.16, 0.52, 0.28), Color.WHITE, 0.0, Particles.LEAF, 1.0,
    ),
    DESERT(
        "🏜 SA MẠC",
        rgb(0.95, 0.80, 0.50), rgb(0.82, 0.62, 0.34),
        rgb(0.92, 0.68, 0.40), rgb(0.98, 0.84, 0.64),
        rgb(0.24, 0.56, 0.30), rgb(1.0, 0.70, 0.35), 0.15, Particles.SAND, 1.0,
    ),
    VOLCANO(
        "🌋 NÚI LỬA",
        rgb(0.24, 0.19, 0.21), rgb(0.95, 0.35, 0.10),
        rgb(0.33, 0.22, 0.23), rgb(0.55, 0.28, 0.24),
        rgb(0.12, 0.10, 0.12), rgb(0.85, 0.25, 0.10), 0.35, Particles.EMBER, 2.0,
    ),
    ICE(
        "❄ BĂNG GIÁ",
        rgb(0.92, 0.96, 1.00), rgb(0.62, 0.80, 0.94),
        rgb(0.76, 0.88, 0.97), rgb(0.88, 0.94, 0.99),
        rgb(0.35, 0.65, 0.90), rgb(0.55, 0.75, 1.0), 0.18, Particles.SNOW, 1.0,
    );

    companion object {
        const val LENGTH_METERS = 500.0
        private const val BLEND_METERS = 40.0

        fun index(meters: Double): Int = floor(meters / LENGTH_METERS).toInt().coerceAtLeast(0)

        fun at(meters: Double): Biome = entries[index(meters) % entries.size]

        /** Current biome, the one coming next, and how far we are into the blend (0...1). */
        fun blend(meters: Double): Triple<Biome, Biome, Double> {
            val i = index(meters)
            val into = meters - i * LENGTH_METERS
            val t = ((into - (LENGTH_METERS - BLEND_METERS)) / BLEND_METERS).coerceIn(0.0, 1.0)
            return Triple(entries[i % entries.size], entries[(i + 1) % entries.size], t)
        }
    }
}

/** Day, sunset, night and dawn, driven by distance so every run has the same rhythm. */
object SkyCycle {
    const val LENGTH_METERS = 1600.0

    private class Key(val at: Double, val top: Int, val bottom: Int, val night: Double)

    private val keys = listOf(
        Key(0.00, rgb(0.45, 0.72, 0.96), rgb(0.86, 0.94, 1.00), 0.0),
        Key(0.40, rgb(0.45, 0.72, 0.96), rgb(0.86, 0.94, 1.00), 0.0),
        Key(0.48, rgb(0.42, 0.38, 0.70), rgb(1.00, 0.62, 0.42), 0.25),
        Key(0.56, rgb(0.06, 0.08, 0.22), rgb(0.20, 0.18, 0.40), 1.0),
        Key(0.86, rgb(0.06, 0.08, 0.22), rgb(0.20, 0.18, 0.40), 1.0),
        Key(0.93, rgb(0.50, 0.50, 0.80), rgb(1.00, 0.75, 0.62), 0.3),
        Key(1.00, rgb(0.45, 0.72, 0.96), rgb(0.86, 0.94, 1.00), 0.0),
    )

    class Sky(val top: Int, val bottom: Int, val night: Double, val phase: Double)

    fun phase(meters: Double): Double {
        val p = meters / LENGTH_METERS
        return p - floor(p)
    }

    fun at(meters: Double): Sky {
        val phase = phase(meters)
        val next = keys.indexOfFirst { it.at >= phase }.coerceAtLeast(1)
        val a = keys[next - 1]
        val b = keys[next]
        val t = if (b.at > a.at) (phase - a.at) / (b.at - a.at) else 0.0
        return Sky(lerpColor(a.top, b.top, t), lerpColor(a.bottom, b.bottom, t), lerp(a.night, b.night, t), phase)
    }
}

object ExtraSprites {
    /** A meteor that has hit the ground. 'o' is the glowing core. */
    val rock: List<String> = listOf(
        "..####..",
        ".##o###.",
        "###oo###",
        "####o###",
        "#o####o#",
        "##o##oo#",
        ".######.",
    )

    val rockPalette: Map<Char, Int> = mapOf('#' to rgb(0.32, 0.26, 0.26), 'o' to rgb(1.0, 0.55, 0.15))
}

/** Adds a 1-pixel outline around the opaque pixels. The result is 2 pixels wider and taller. */
fun outlined(source: Bitmap, color: Int): Bitmap {
    val w = source.width
    val h = source.height
    val src = IntArray(w * h)
    source.getPixels(src, 0, w, 0, 0, w, h)
    val ow = w + 2
    val oh = h + 2
    val out = IntArray(ow * oh)
    fun opaque(x: Int, y: Int) = x in 0 until w && y in 0 until h && Color.alpha(src[y * w + x]) > 0
    for (y in 0 until oh) {
        for (x in 0 until ow) {
            val sx = x - 1
            val sy = y - 1
            out[y * ow + x] = when {
                opaque(sx, sy) -> src[sy * w + sx]
                opaque(sx - 1, sy) || opaque(sx + 1, sy) || opaque(sx, sy - 1) || opaque(sx, sy + 1) -> color
                else -> Color.TRANSPARENT
            }
        }
    }
    return Bitmap.createBitmap(out, ow, oh, Bitmap.Config.ARGB_8888)
}
