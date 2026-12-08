package com.dinoevo.game

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory

/**
 * The drawn art in res/drawable-nodpi, made by art/make_sprites.py in the style of the app
 * icon. Each image is the old pixel sprite's size times [S], so hit boxes stay the same:
 * one art pixel is [S] image pixels. Dino frames include the 1-pixel margin the old outline
 * used, so their art size is the sprite size + 2.
 */
object CuteArt {
    const val S = 12

    private val cache = HashMap<String, Bitmap>()

    /** Loads res/drawable-nodpi/<name>.png at its real size (no density scaling). */
    fun bitmap(res: Resources, name: String): Bitmap = synchronized(cache) {
        cache.getOrPut(name) {
            val id = R.drawable::class.java.getField(name).getInt(null)
            BitmapFactory.decodeResource(res, id, BitmapFactory.Options().apply { inScaled = false })
        }
    }

    /** Width and height in art pixels. */
    fun artWidth(bitmap: Bitmap) = bitmap.width / S
    fun artHeight(bitmap: Bitmap) = bitmap.height / S
}

class DinoTextures(res: Resources, species: Species) {
    private fun frame(name: String) = CuteArt.bitmap(res, "dino_${species.key}_$name")

    val run = listOf(frame("run_a"), frame("run_b"))
    val duck = listOf(frame("duck_a"), frame("duck_b"))
    val jump: Bitmap = frame("jump")
    val dead: Bitmap = frame("dead")
}
