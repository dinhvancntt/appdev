package com.dinoevo.game

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.Choreographer
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * The runner, ported from GameScene.swift. Physics is hand-rolled and obstacle layout comes
 * only from [SeededRandom], so the daily challenge map is the same on every device.
 * Cosmetic randomness (clouds, pebbles, debris) uses the system RNG and never touches `rng`.
 *
 * World units are dp with y pointing up (like SpriteKit), so all tuning matches iOS.
 */
@SuppressLint("ViewConstructor")
class GameView(
    context: Context,
    private val config: RunConfig,
    private val onGameOver: (RunResult) -> Unit,
) : View(context), Choreographer.FrameCallback {

    private object Tune {
        const val PIXEL = 3.0
        const val GRAVITY = 2450.0
        const val JUMP_VELOCITY = 740.0
        const val SECOND_JUMP_FACTOR = 0.85
        const val GLIDE_GRAVITY_FACTOR = 0.3
        const val GLIDE_MAX_FALL_SPEED = 160.0
        const val FAST_FALL_VELOCITY = -900.0
        const val START_SPEED = 380.0
        const val MAX_SPEED = 900.0
        const val ACCEL_PER_POINT = 0.012
        const val POINTS_PER_METER = 10.0
        const val FIRST_OBSTACLE_AT = 600.0
        const val BIRDS_AFTER_METERS = 250.0
        const val SMASH_COOLDOWN = 6.0
        const val INVINCIBLE_TIME = 1.5
        const val HUD_INSET = 60.0
    }

    private enum class State { READY, RUNNING, OVER }
    private enum class Pose { RUN, DUCK, AIR, DEAD }
    private enum class Kind { CACTUS, BIRD, ORB }

    /** Axis-aligned box in world units, y up. */
    private data class Box(val left: Double, val bottom: Double, val width: Double, val height: Double) {
        val right get() = left + width
        val top get() = bottom + height
        val midX get() = left + width / 2
        val midY get() = bottom + height / 2

        fun inset(dx: Double, dy: Double) = Box(left + dx, bottom + dy, width - 2 * dx, height - 2 * dy)

        fun intersects(o: Box) = left < o.right && o.left < right && bottom < o.top && o.bottom < top
    }

    private class Entity(
        val kind: Kind,
        val frames: List<Bitmap>,
        val frameTime: Double,
        var x: Double,
        val y: Double,
        val width: Double,
        val height: Double,
        val born: Double,
    ) {
        var passed = false
        var dead = false
        val box get() = Box(x, y, width, height)
    }

    /** Short cosmetic animation (orb pickup, smash debris). Runs on real time. */
    private class Effect(
        val bitmap: Bitmap?,
        val color: Int,
        val box: Box,
        val dx: Double,
        val dy: Double,
        val scaleTo: Double,
        val duration: Double,
    ) {
        var age = 0.0
    }

    private var rng = SeededRandom(config.seed)
    private var state = State.READY
    private var isBuilt = false
    private val density = resources.displayMetrics.density

    // Size in world units (dp).
    private var sceneW = 0.0
    private var sceneH = 0.0

    // World
    private var groundY = 0.0
    private var runSpeed = Tune.START_SPEED
    private var distance = 0.0
    private var nextSpawnAt = Tune.FIRST_OBSTACLE_AT
    private var lastFrameSeconds = 0.0
    private var clock = 0.0

    // Dino
    private val dinoTextures = DinoTextures(config.species)
    private var pose: Pose? = null
    private var poseStartedAt = 0.0
    private var dinoBitmap: Bitmap = dinoTextures.jump
    private var dinoX = 0.0
    private var altitude = 0.0
    private var velocityY = 0.0
    private var jumpsUsed = 0
    private var isDucking = false
    private var jumpHeld = false
    private var lives = if (config.species.ability == Ability.ARMOR) 2 else 1
    private var invincibleUntil = 0.0
    private var smashReadyAt = 0.0

    // Art
    private val cactusTextures = listOf(
        PixelArt.bitmap(Sprites.cactusSmall, mapOf('#' to Palette.cactus)),
        PixelArt.bitmap(Sprites.cactusBig, mapOf('#' to Palette.cactus)),
    )
    private val birdFrames = listOf(Sprites.birdUp, Sprites.birdDown).map {
        PixelArt.bitmap(it, mapOf('#' to Palette.bird))
    }
    private val orbTexture = PixelArt.bitmap(Sprites.orb, mapOf('#' to Palette.dna, 'W' to android.graphics.Color.WHITE))
    private val cloudTexture = PixelArt.bitmap(Sprites.cloud, mapOf('#' to Palette.cloud))

    // Things on screen
    private val entities = mutableListOf<Entity>()
    private val effects = mutableListOf<Effect>()
    private val pebbles = mutableListOf<Box>() // relative to groundY
    private val clouds = mutableListOf<Box>()

    // Stats
    private var orbsCollected = 0
    private var cactiPassed = 0
    private var birdsPassed = 0

    // Input: which pointer is ducking / jumping.
    private var jumpPointer: Int? = null
    private var duckPointer: Int? = null

    // HUD
    private var hintLayout: StaticLayout? = null
    private var hintAlpha = 1.0
    private var hintFading = false

    // Loop
    private var looping = false

    private val meters: Int get() = (distance / Tune.POINTS_PER_METER).toInt()

    // Drawing
    private val bitmapPaint = Paint().apply { isFilterBitmap = false; isAntiAlias = false }
    private val fillPaint = Paint()
    private val rect = RectF()
    private val hudPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        color = Palette.ink
        textAlign = Paint.Align.RIGHT
    }
    private val hintPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        color = Palette.ink
        textSize = 17f
    }

    init {
        isHapticFeedbackEnabled = true
    }

    // Setup

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return
        sceneW = w / density.toDouble()
        sceneH = h / density.toDouble()
        if (!isBuilt) {
            isBuilt = true
            buildWorld()
            layoutWorld()
            setPose(Pose.AIR)
            showReadyHint()
        } else {
            layoutWorld()
        }
    }

    private fun buildWorld() {
        repeat(16) {
            pebbles += Box(
                left = Random.nextDouble(0.0, maxOf(1.0, sceneW)),
                bottom = -Random.nextInt(6, 17).toDouble(),
                width = Random.nextInt(2, 7).toDouble(),
                height = 2.0,
            )
        }
        val cw = cloudTexture.width * Tune.PIXEL
        val ch = cloudTexture.height * Tune.PIXEL
        for (i in 0 until 4) {
            val cx = sceneW * i / 4 + Random.nextDouble(0.0, 80.0)
            val cy = sceneH * Random.nextDouble(0.6, 0.85)
            clouds += Box(cx - cw / 2, cy - ch / 2, cw, ch)
        }
    }

    private fun layoutWorld() {
        groundY = Math.round(sceneH * 0.28).toDouble()
        dinoX = Math.round(sceneW * 0.18).toDouble()
        hintLayout?.let { buildHint(it.text.toString()) }
    }

    private fun showReadyHint() {
        var text = "CHẠM ĐỂ BẮT ĐẦU\nPhải: nhảy  •  Giữ trái: cúi"
        if (config.species.ability != Ability.BASIC) {
            text += "\n${config.species.displayName}: ${config.species.abilityDescription}"
        }
        buildHint(text)
    }

    private fun buildHint(text: String) {
        val width = maxOf(1, (sceneW * 0.7).toInt())
        hintLayout = StaticLayout.Builder.obtain(text, 0, text.length, hintPaint, width)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .build()
    }

    private fun start() {
        state = State.RUNNING
        hintFading = true
    }

    // Loop

    fun resumeLoop() {
        if (looping) return
        looping = true
        lastFrameSeconds = 0.0
        Choreographer.getInstance().postFrameCallback(this)
    }

    fun pauseLoop() {
        looping = false
        Choreographer.getInstance().removeFrameCallback(this)
        releaseAll()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        resumeLoop()
    }

    override fun onDetachedFromWindow() {
        pauseLoop()
        super.onDetachedFromWindow()
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!looping) return
        val now = frameTimeNanos / 1_000_000_000.0
        val realDt = if (lastFrameSeconds > 0) min(now - lastFrameSeconds, 1.0 / 30.0).coerceAtLeast(0.0) else 0.0
        lastFrameSeconds = now
        if (isBuilt) {
            if (realDt > 0 && state == State.RUNNING) update(realDt)
            updateEffects(realDt)
        }
        invalidate()
        Choreographer.getInstance().postFrameCallback(this)
    }

    private fun update(dt: Double) {
        clock += dt
        runSpeed = runSpeed(distance)
        distance += runSpeed * dt

        updateDino(dt)
        scroll(dt)
        while (distance >= nextSpawnAt) {
            spawnNext()
        }
        checkCollisions()
    }

    private fun updateEffects(dt: Double) {
        if (hintFading) {
            hintAlpha -= dt / 0.25
            if (hintAlpha <= 0) {
                hintAlpha = 0.0
                hintFading = false
            }
        }
        for (effect in effects) effect.age += dt
        effects.removeAll { it.age >= it.duration }
    }

    private fun runSpeed(distance: Double) = min(Tune.MAX_SPEED, Tune.START_SPEED + distance * Tune.ACCEL_PER_POINT)

    private fun updateDino(dt: Double) {
        val airborne = altitude > 0 || velocityY > 0
        val gliding = config.species.ability == Ability.GLIDE && jumpHeld && airborne && velocityY < 0

        if (isDucking && airborne) {
            velocityY = min(velocityY, Tune.FAST_FALL_VELOCITY)
        }
        velocityY -= Tune.GRAVITY * (if (gliding) Tune.GLIDE_GRAVITY_FACTOR else 1.0) * dt
        if (gliding) {
            velocityY = maxOf(velocityY, -Tune.GLIDE_MAX_FALL_SPEED)
        }
        altitude += velocityY * dt
        if (altitude <= 0) {
            altitude = 0.0
            velocityY = 0.0
            jumpsUsed = 0
        }

        when {
            altitude > 0 -> setPose(Pose.AIR)
            isDucking -> setPose(Pose.DUCK)
            else -> setPose(Pose.RUN)
        }
    }

    private fun jump() {
        val maxJumps = if (config.species.ability == Ability.DOUBLE_JUMP) 2 else 1
        if (jumpsUsed >= maxJumps) return
        velocityY = if (jumpsUsed == 0) Tune.JUMP_VELOCITY else Tune.JUMP_VELOCITY * Tune.SECOND_JUMP_FACTOR
        jumpsUsed += 1
        haptic(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    private fun setPose(newPose: Pose) {
        if (newPose == pose) return
        pose = newPose
        poseStartedAt = clock
        updateDinoBitmap()
    }

    private fun updateDinoBitmap() {
        dinoBitmap = when (pose) {
            Pose.RUN -> animFrame(dinoTextures.run, 0.1, poseStartedAt)
            Pose.DUCK -> animFrame(dinoTextures.duck, 0.1, poseStartedAt)
            Pose.DEAD -> dinoTextures.dead
            Pose.AIR, null -> dinoTextures.jump
        }
    }

    private fun animFrame(frames: List<Bitmap>, frameTime: Double, since: Double): Bitmap {
        if (frames.size == 1) return frames[0]
        val index = ((clock - since) / frameTime).toInt().coerceAtLeast(0) % frames.size
        return frames[index]
    }

    private fun dinoBox(): Box {
        val w = dinoBitmap.width * Tune.PIXEL
        val h = dinoBitmap.height * Tune.PIXEL
        return Box(dinoX - w / 2, groundY + altitude, w, h)
    }

    // Spawning (deterministic: only `rng` decides layout)

    private fun spawnNext() {
        val spawnDistance = nextSpawnAt
        val speedThere = runSpeed(spawnDistance)
        val spawnMeters = spawnDistance / Tune.POINTS_PER_METER
        // Correct for spawning a frame late so the layout doesn't drift with frame rate.
        val x = sceneW + 60 - (distance - spawnDistance)

        val width = if (spawnMeters > Tune.BIRDS_AFTER_METERS && rng.chance(0.25)) {
            spawnBird(x)
        } else {
            spawnCacti(x, spawnMeters)
        }

        val minGap = speedThere * 0.7 + 160 + width
        val gap = minGap + rng.unit() * speedThere * 0.8
        if (rng.chance(0.35)) {
            spawnOrb(x + gap * 0.5, rng.chance(0.5))
        }
        nextSpawnAt = spawnDistance + gap
    }

    private fun spawnCacti(x: Double, meters: Double): Double {
        val maxCount = if (meters < 150) 1 else if (meters < 600) 2 else 3
        val count = 1 + (rng.unit() * maxCount).toInt()
        val texture = if (rng.chance(0.4)) cactusTextures[1] else cactusTextures[0]
        val w = texture.width * Tune.PIXEL
        val h = texture.height * Tune.PIXEL
        for (i in 0 until count) {
            entities += Entity(Kind.CACTUS, listOf(texture), 1.0, x + i * (w - Tune.PIXEL), groundY, w, h, clock)
        }
        return count * w
    }

    /** Low birds must be jumped, mid birds ducked (or jumped), high birds only hit you mid-air. */
    private fun spawnBird(x: Double): Double {
        val dinoHeight = dinoTextures.jump.height * Tune.PIXEL
        val altitudes = listOf(dinoHeight * 0.15, dinoHeight * 0.65, dinoHeight * 1.5)
        val pick = min(altitudes.size - 1, (rng.unit() * altitudes.size).toInt())
        val w = birdFrames[0].width * Tune.PIXEL
        val h = birdFrames[0].height * Tune.PIXEL
        entities += Entity(Kind.BIRD, birdFrames, 0.18, x, groundY + altitudes[pick], w, h, clock)
        return w
    }

    private fun spawnOrb(x: Double, high: Boolean) {
        val w = orbTexture.width * Tune.PIXEL
        val h = orbTexture.height * Tune.PIXEL
        entities += Entity(Kind.ORB, listOf(orbTexture), 1.0, x, groundY + (if (high) 95 else 14), w, h, clock)
    }

    // Movement & collisions

    private fun scroll(dt: Double) {
        val dx = runSpeed * dt
        val dinoLeft = dinoBox().left
        for (entity in entities) {
            entity.x -= dx
            if (!entity.passed && entity.box.right < dinoLeft) {
                entity.passed = true
                when (entity.kind) {
                    Kind.CACTUS -> cactiPassed += 1
                    Kind.BIRD -> birdsPassed += 1
                    Kind.ORB -> Unit
                }
            }
            if (entity.box.right < -20) entity.dead = true
        }
        entities.removeAll { it.dead }

        for (i in pebbles.indices) {
            var p = pebbles[i].copy(left = pebbles[i].left - dx)
            if (p.left < -10) p = p.copy(left = p.left + sceneW + 20)
            pebbles[i] = p
        }
        for (i in clouds.indices) {
            var c = clouds[i].copy(left = clouds[i].left - dx * 0.15)
            if (c.right < 0) c = c.copy(left = c.left + sceneW + c.width + 40)
            clouds[i] = c
        }
    }

    private fun checkCollisions() {
        val dino = dinoBox()
        val box = dino.inset(dino.width * 0.22, dino.height * 0.12)
        for (entity in entities) {
            if (entity.dead) continue
            val frame = entity.box
            val hitBox = frame.inset(frame.width * 0.15, frame.height * 0.1)
            if (!box.intersects(hitBox)) continue
            when (entity.kind) {
                Kind.ORB -> collect(entity)
                Kind.CACTUS, Kind.BIRD -> handleHit(entity)
            }
            if (state != State.RUNNING) return
        }
        entities.removeAll { it.dead }
    }

    private fun collect(orb: Entity) {
        orb.dead = true
        orbsCollected += 1
        haptic(HapticFeedbackConstants.CLOCK_TICK)
        effects += Effect(orbTexture, 0, orb.box, 0.0, 0.0, 1.8, 0.15)
    }

    private fun handleHit(obstacle: Entity) {
        if (clock < invincibleUntil) return

        if (config.species.ability == Ability.SMASH && obstacle.kind == Kind.CACTUS && clock >= smashReadyAt) {
            smashReadyAt = clock + Tune.SMASH_COOLDOWN
            // Take the whole cactus group out, not just the first one.
            val reach = obstacle.box.right + 80
            for (other in entities) {
                if (other.kind == Kind.CACTUS && !other.dead && !other.passed && other.box.left < reach) {
                    other.dead = true
                    cactiPassed += 1
                    burst(other.box)
                }
            }
            haptic(HapticFeedbackConstants.VIRTUAL_KEY)
            return
        }

        lives -= 1
        if (lives > 0) {
            invincibleUntil = clock + Tune.INVINCIBLE_TIME
            haptic(HapticFeedbackConstants.VIRTUAL_KEY)
            return
        }
        gameOver()
    }

    private fun burst(frame: Box) {
        val size = Tune.PIXEL * 2
        repeat(8) {
            effects += Effect(
                bitmap = null,
                color = Palette.cactus,
                box = Box(frame.midX - size / 2, frame.midY - size / 2, size, size),
                dx = Random.nextDouble(-60.0, 60.0),
                dy = Random.nextDouble(20.0, 90.0),
                scaleTo = 1.0,
                duration = 0.35,
            )
        }
    }

    private fun gameOver() {
        state = State.OVER
        setPose(Pose.DEAD)
        haptic(HapticFeedbackConstants.LONG_PRESS)

        val result = RunResult(config, meters, orbsCollected, cactiPassed, birdsPassed)
        postDelayed({ onGameOver(result) }, 600)
    }

    private fun haptic(constant: Int) {
        performHapticFeedback(constant)
    }

    // HUD

    private fun abilityStatus(): String = when (config.species.ability) {
        Ability.BASIC -> ""
        Ability.DOUBLE_JUMP -> "NHẢY ĐÔI"
        Ability.GLIDE -> "GIỮ PHẢI ĐỂ LƯỢN"
        Ability.ARMOR -> "MẠNG x${maxOf(lives, 0)}"
        Ability.SMASH -> {
            val wait = smashReadyAt - clock
            if (wait <= 0) "HÚC: SẴN SÀNG" else "HÚC: ${ceil(wait).toInt()}s"
        }
    }

    // Drawing (canvas is scaled to dp; world y is flipped to screen y here)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(Palette.sky)
        if (!isBuilt) return
        canvas.save()
        canvas.scale(density, density)

        // Keep animations in step with the clock (frozen once the run is over, like iOS).
        if (pose == Pose.RUN || pose == Pose.DUCK) updateDinoBitmap()

        for (c in clouds) drawBitmap(canvas, cloudTexture, c, 1.0)

        fillPaint.color = Palette.ink
        fillPaint.alpha = 255
        fillRect(canvas, Box(0.0, groundY - 2, sceneW, 2.0))
        for (p in pebbles) fillRect(canvas, Box(p.left, groundY + p.bottom, p.width, p.height))

        for (entity in entities) {
            val bitmap = animFrame(entity.frames, entity.frameTime, entity.born)
            val alpha = if (entity.kind == Kind.ORB) orbPulse(clock - entity.born) else 1.0
            drawBitmap(canvas, bitmap, entity.box, alpha)
        }

        for (effect in effects) {
            val t = (effect.age / effect.duration).coerceIn(0.0, 1.0)
            val scale = 1 + (effect.scaleTo - 1) * t
            val b = effect.box
            val w = b.width * scale
            val h = b.height * scale
            val box = Box(b.midX - w / 2 + effect.dx * t, b.midY - h / 2 + effect.dy * t, w, h)
            val bitmap = effect.bitmap
            if (bitmap != null) {
                drawBitmap(canvas, bitmap, box, 1 - t)
            } else {
                fillPaint.color = effect.color
                fillPaint.alpha = ((1 - t) * 255).roundToInt()
                fillRect(canvas, box)
            }
        }

        val dinoAlpha = if (state == State.RUNNING && clock < invincibleUntil) {
            if ((clock * 12).toInt() % 2 == 0) 0.3 else 1.0
        } else {
            1.0
        }
        drawBitmap(canvas, dinoBitmap, dinoBox(), dinoAlpha)

        drawHud(canvas)
        canvas.restore()
    }

    private fun orbPulse(age: Double): Double {
        val t = age % 0.8
        return if (t < 0.4) 1 - 0.45 * (t / 0.4) else 0.55 + 0.45 * ((t - 0.4) / 0.4)
    }

    private fun drawHud(canvas: Canvas) {
        val right = (sceneW - Tune.HUD_INSET).toFloat()
        val dna = orbsCollected * RunResult.DNA_PER_ORB + meters / RunResult.METERS_PER_DNA
        drawTopText(canvas, "%05d m".format(Locale.ROOT, meters), right, 16f, 22f)
        drawTopText(canvas, "DNA +$dna", right, 44f, 15f)
        val ability = abilityStatus()
        if (ability.isNotEmpty()) drawTopText(canvas, ability, right, 66f, 13f)

        val hint = hintLayout
        if (hint != null && hintAlpha > 0) {
            hintPaint.alpha = (hintAlpha * 255).roundToInt()
            canvas.save()
            val centerY = sceneH - sceneH * 0.62
            canvas.translate(((sceneW - hint.width) / 2).toFloat(), (centerY - hint.height / 2.0).toFloat())
            hint.draw(canvas)
            canvas.restore()
        }
    }

    private fun drawTopText(canvas: Canvas, text: String, right: Float, top: Float, size: Float) {
        hudPaint.textSize = size
        canvas.drawText(text, right, top - hudPaint.ascent(), hudPaint)
    }

    private fun toScreen(box: Box): RectF {
        rect.set(
            box.left.toFloat(),
            (sceneH - box.top).toFloat(),
            box.right.toFloat(),
            (sceneH - box.bottom).toFloat(),
        )
        return rect
    }

    private fun drawBitmap(canvas: Canvas, bitmap: Bitmap, box: Box, alpha: Double) {
        bitmapPaint.alpha = (alpha.coerceIn(0.0, 1.0) * 255).roundToInt()
        canvas.drawBitmap(bitmap, null, toScreen(box), bitmapPaint)
    }

    private fun fillRect(canvas: Canvas, box: Box) {
        canvas.drawRect(toScreen(box), fillPaint)
    }

    // Input (right half = jump, hold left half = duck / fast-fall)

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                if (state == State.READY) start()
                if (state != State.RUNNING) return true
                val index = event.actionIndex
                val id = event.getPointerId(index)
                if (event.getX(index) < width * 0.5f) {
                    duckPointer = id
                    isDucking = true
                } else {
                    jumpPointer = id
                    jumpHeld = true
                    jump()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val id = event.getPointerId(event.actionIndex)
                if (id == duckPointer) {
                    duckPointer = null
                    isDucking = false
                }
                if (id == jumpPointer) {
                    jumpPointer = null
                    jumpHeld = false
                }
            }
            MotionEvent.ACTION_CANCEL -> releaseAll()
        }
        return true
    }

    private fun releaseAll() {
        duckPointer = null
        jumpPointer = null
        isDucking = false
        jumpHeld = false
    }
}
