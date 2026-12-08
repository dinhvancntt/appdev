package com.dinoevo.game

import android.graphics.Bitmap
import android.graphics.Color

/**
 * Turns ASCII pixel art into bitmaps. One character = one pixel; characters missing from
 * the palette are transparent. Draw with filtering off so they stay crisp when scaled up.
 */
object PixelArt {
    fun bitmap(rows: List<String>, palette: Map<Char, Int>): Bitmap {
        val width = maxOf(1, rows.maxOfOrNull { it.length } ?: 1)
        val height = maxOf(1, rows.size)
        val pixels = IntArray(width * height) { Color.TRANSPARENT }
        rows.forEachIndexed { y, row ->
            row.forEachIndexed { x, char ->
                palette[char]?.let { pixels[y * width + x] = it }
            }
        }
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
    }

    fun dinoPalette(species: Species): Map<Char, Int> {
        val palette = mutableMapOf(
            '#' to species.bodyColor,
            'B' to species.bellyColor,
            'W' to Color.WHITE,
            'K' to Palette.ink,
            'X' to Palette.red,
        )
        when (species) {
            Species.TRIKE -> palette['h'] = Palette.horn
            Species.ANKYLO -> palette['s'] = Palette.spikes
            Species.PTERO -> palette['w'] = Palette.crest
            Species.REX, Species.RAPTOR -> Unit
        }
        return palette
    }
}

class DinoTextures(species: Species) {
    private val palette = PixelArt.dinoPalette(species)
    val run = listOf(Sprites.dinoRunA, Sprites.dinoRunB).map { PixelArt.bitmap(it, palette) }
    val duck = listOf(Sprites.dinoDuckA, Sprites.dinoDuckB).map { PixelArt.bitmap(it, palette) }
    val jump: Bitmap = PixelArt.bitmap(Sprites.dinoJump, palette)
    val dead: Bitmap = PixelArt.bitmap(Sprites.dead(Sprites.dinoJump), palette)
}
