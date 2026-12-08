package com.dinoevo.game

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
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
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * The runner, ported from GameScene.swift. Physics is hand-rolled and obstacle layout comes
 * only from [SeededRandom], so the daily challenge map is the same on every device.
 * Meteors and golden orbs come from a second seeded RNG, so they are also the same for
 * everyone, without changing where the obstacles are.
 * Cosmetic randomness (clouds, particles, stars) uses the system RNG.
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

        const val METEORS_AFTER_METERS = 300.0
        const val METEOR_IMPACT_X = 0.65 // fraction of screen width
        const val METEOR_MIN_FALL = 0.35
        const val METEOR_MAX_FALL = 1.0
        const val GOLD_ORB_CHANCE = 0.08
        const val MAX_PARTICLES = 240
    }

    private enum class State { READY, RUNNING, OVER }
    private enum class Pose { RUN, DUCK, AIR, DEAD }
    private enum class Kind { CACTUS, BIRD, ORB, ROCK }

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
        var gold = false

        // Meteors: fall from the sky, then become a rock on the ground.
        var landed = true
        var fallStart = -1.0
        var fallDuration = 0.0

        val box get() = Box(x, y, width, height)
    }

    /** Orb pickup flash. Runs on real time. */
    private class Effect(val bitmap: Bitmap, val box: Box, val duration: Double) {
        var age = 0.0
    }

    private class Particle(
        var x: Double,
        var y: Double,
        var vx: Double,
        var vy: Double,
        val life: Double,
        val size: Double,
        val color: Int,
        val grow: Double = 0.0,
        val gravity: Double = 0.0,
        /** > 0 draws a horizontal streak of this length instead of a square. */
        val streak: Double = 0.0,
        val fade: Boolean = true,
    ) {
        var age = 0.0
    }

    private class Star(val x: Double, val y: Double, val size: Double, val twinkle: Double)

    private var rng = SeededRandom(config.seed)
    private val eventRng = SeededRandom(config.seed xor 0x6D2B79F5A3C1E0B7L)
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
    private var clock = 0.0 // game time, stops when the run ends
    private var animTime = 0.0 // real time, always runs
    private var lastBiomeIndex = 0
    private var lastMilestone = 0

    // Dino
    private val dinoTextures = DinoTextures(resources, config.species)
    private val runFrames = dinoTextures.run
    private val duckFrames = dinoTextures.duck
    private val jumpFrame = dinoTextures.jump
    private val deadFrame = dinoTextures.dead
    private var pose: Pose? = null
    private var poseStartedAt = 0.0
    private var dinoBitmap: Bitmap = jumpFrame
    private var dinoX = 0.0
    private var altitude = 0.0
    private var velocityY = 0.0
    private var jumpsUsed = 0
    private var isDucking = false
    private var jumpHeld = false
    private var lives = if (config.species.ability == Ability.ARMOR) 2 else 1
    private var invincibleUntil = 0.0
    private var smashReadyAt = 0.0
    private var jumpedAt = -10.0
    private var landedAt = -10.0
    private var nextDustAt = 0.0

    // Art (obstacles and clouds are white and tinted per biome when drawn)
    private val cactusTextures = listOf(
        CuteArt.bitmap(resources, "cactus_small"),
        CuteArt.bitmap(resources, "cactus_big"),
    )
    private val birdFrames = listOf("bird_up", "bird_down").map { CuteArt.bitmap(resources, it) }
    private val orbTexture = CuteArt.bitmap(resources, "orb_dna")
    private val goldOrbTexture = CuteArt.bitmap(resources, "orb_gold")
    private val rockTexture = CuteArt.bitmap(resources, "rock") // includes the 1-pixel margin
    private val cloudTexture = CuteArt.bitmap(resources, "cloud")

    // Things on screen
    private val entities = mutableListOf<Entity>()
    private val effects = mutableListOf<Effect>()
    private val particles = mutableListOf<Particle>()
    private val pebbles = mutableListOf<Box>() // relative to groundY
    private val clouds = mutableListOf<Box>()
    private val stars = mutableListOf<Star>()
    private var ambientBudget = 0.0

    // Stats
    private var orbsCollected = 0
    private var goldOrbs = 0
    private var cactiPassed = 0
    private var birdsPassed = 0
    private var rocksPassed = 0

    // Input: which pointer is ducking / jumping.
    private var jumpPointer: Int? = null
    private var duckPointer: Int? = null

    // HUD
    private var hintLayout: StaticLayout? = null
    private var hintAlpha = 1.0
    private var hintFading = false
    private var bannerText: String? = null
    private var bannerStart = 0.0
    private var shakeUntil = 0.0
    private var shakeAmount = 0.0

    // Loop
    private var looping = false

    private val meters: Int get() = (distance / Tune.POINTS_PER_METER).toInt()
    private val metersExact: Double get() = distance / Tune.POINTS_PER_METER

    // Drawing
    private val bitmapPaint = Paint().apply { isFilterBitmap = true; isAntiAlias = true }
    private val obstaclePaint = TintPaint()
    private val birdPaint = TintPaint()
    private val cloudPaint = TintPaint()
    private val fillPaint = Paint()
    private val roundPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rect = RectF()
    private val hudPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        textAlign = Paint.Align.RIGHT
    }
    private val bannerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        textAlign = Paint.Align.CENTER
    }
    private val hintPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        color = Palette.ink
        textSize = 17f
    }

    /** Bitmap paint that tints white art; only rebuilds the filter when the color changes. */
    private class TintPaint : Paint() {
        private var current = 0
        private var hasColor = false

        init {
            isFilterBitmap = true
            isAntiAlias = true
        }

        fun tint(color: Int, alpha: Double): Paint {
            val opaque = color or (0xFF shl 24)
            if (!hasColor || opaque != current) {
                current = opaque
                hasColor = true
                // MULTIPLY keeps the light and shade of the white art.
                colorFilter = PorterDuffColorFilter(opaque, PorterDuff.Mode.MULTIPLY)
            }
            this.alpha = (alpha.coerceIn(0.0, 1.0) * 255).roundToInt()
            return this
        }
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
                bottom = -Random.nextInt(6, 30).toDouble(),
                width = Random.nextInt(2, 7).toDouble(),
                height = 2.0,
            )
        }
        val cw = CuteArt.artWidth(cloudTexture) * Tune.PIXEL
        val ch = CuteArt.artHeight(cloudTexture) * Tune.PIXEL
        for (i in 0 until 4) {
            val cx = sceneW * i / 4 + Random.nextDouble(0.0, 80.0)
            val cy = sceneH * Random.nextDouble(0.6, 0.85)
            clouds += Box(cx - cw / 2, cy - ch / 2, cw, ch)
        }
        repeat(45) {
            stars += Star(
                x = Random.nextDouble(0.0, 1.0),
                y = Random.nextDouble(0.45, 0.98),
                size = if (Random.nextDouble() < 0.2) 3.0 else 2.0,
                twinkle = Random.nextDouble(0.0, 2 * PI),
            )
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
        showBanner(Biome.at(0.0).title)
    }

    private fun showBanner(text: String) {
        bannerText = text
        bannerStart = animTime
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
            animTime += realDt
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
        spawnAmbient(dt)

        val lines = mutableListOf<String>()
        val biomeIndex = Biome.index(metersExact)
        if (biomeIndex != lastBiomeIndex) {
            lastBiomeIndex = biomeIndex
            lines += Biome.at(metersExact).title
        }
        val milestone = meters / RunResult.MILESTONE_METERS
        if (milestone > lastMilestone) {
            lastMilestone = milestone
            lines += "🏁 ${milestone * RunResult.MILESTONE_METERS} m · +${RunResult.DNA_PER_MILESTONE} DNA"
        }
        if (lines.isNotEmpty()) {
            showBanner(lines.joinToString("|"))
            Sound.play(if (lines.last().startsWith("🏁")) Sfx.GOLD else Sfx.BIOME)
        }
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

        for (p in particles) {
            p.age += dt
            p.vy -= p.gravity * dt
            p.x += p.vx * dt
            p.y += p.vy * dt
        }
        particles.removeAll { it.age >= it.life || it.x < -80 || it.x > sceneW + 120 }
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
            if (airborne) land()
            altitude = 0.0
            velocityY = 0.0
            jumpsUsed = 0
        }

        when {
            altitude > 0 -> setPose(Pose.AIR)
            isDucking -> setPose(Pose.DUCK)
            else -> setPose(Pose.RUN)
        }
        updateDinoBitmap()

        val box = dinoBox()
        if (altitude <= 0 && clock >= nextDustAt) {
            nextDustAt = clock + 0.06
            dust(box.left + box.width * 0.3, 1)
        }
        if (gliding && Random.nextDouble() < 0.6) {
            addParticle(
                Particle(
                    box.left + 4, box.midY + Random.nextDouble(-8.0, 8.0), -runSpeed * 0.6, 0.0,
                    life = 0.3, size = 2.0, color = withAlpha(Color.WHITE, 0.8), streak = Random.nextDouble(12.0, 26.0),
                ),
            )
        }
    }

    private fun land() {
        landedAt = clock
        val box = dinoBox()
        repeat(8) { i ->
            val dir = if (i % 2 == 0) -1 else 1
            addParticle(
                Particle(
                    box.midX, groundY + 2, dir * Random.nextDouble(40.0, 120.0) - runSpeed * 0.3, Random.nextDouble(20.0, 70.0),
                    life = 0.4, size = Random.nextDouble(3.0, 5.0), color = dustColor(), grow = 0.8, gravity = 150.0,
                ),
            )
        }
    }

    private fun dust(x: Double, count: Int) {
        repeat(count) {
            addParticle(
                Particle(
                    x, groundY + Random.nextDouble(1.0, 4.0),
                    -runSpeed * 0.45 + Random.nextDouble(-20.0, 20.0), Random.nextDouble(10.0, 45.0),
                    life = 0.35, size = Random.nextDouble(2.5, 4.5), color = dustColor(), grow = 1.0,
                ),
            )
        }
    }

    private fun dustColor(): Int {
        val (a, b, t) = Biome.blend(metersExact)
        return withAlpha(lerpColor(lerpColor(a.ground, b.ground, t), Color.WHITE, 0.35), 0.8)
    }

    private fun jump() {
        val maxJumps = if (config.species.ability == Ability.DOUBLE_JUMP) 2 else 1
        if (jumpsUsed >= maxJumps) return
        val second = jumpsUsed > 0
        velocityY = if (!second) Tune.JUMP_VELOCITY else Tune.JUMP_VELOCITY * Tune.SECOND_JUMP_FACTOR
        jumpsUsed += 1
        jumpedAt = clock
        haptic(HapticFeedbackConstants.KEYBOARD_TAP)
        if (second) {
            Sound.play(Sfx.JUMP2)
            val box = dinoBox()
            for (i in 0 until 12) {
                val a = 2 * PI * i / 12
                addParticle(
                    Particle(
                        box.midX, box.bottom + 4, cos(a) * 140, sin(a) * 60,
                        life = 0.35, size = 3.0, color = config.species.bellyColor, grow = -0.5,
                    ),
                )
            }
        } else {
            Sound.play(Sfx.JUMP)
            dust(dinoBox().midX, 5)
        }
    }

    private fun setPose(newPose: Pose) {
        if (newPose == pose) return
        pose = newPose
        poseStartedAt = clock
        updateDinoBitmap()
    }

    private fun updateDinoBitmap() {
        dinoBitmap = when (pose) {
            Pose.RUN -> animFrame(runFrames, 0.1, poseStartedAt)
            Pose.DUCK -> animFrame(duckFrames, 0.1, poseStartedAt)
            Pose.DEAD -> deadFrame
            Pose.AIR, null -> jumpFrame
        }
    }

    private fun animFrame(frames: List<Bitmap>, frameTime: Double, since: Double): Bitmap {
        if (frames.size == 1) return frames[0]
        val index = ((clock - since) / frameTime).toInt().coerceAtLeast(0) % frames.size
        return frames[index]
    }

    /** Hit box, from the sprite without its outline (same size as on iOS). */
    private fun dinoBox(): Box {
        val w = (CuteArt.artWidth(dinoBitmap) - 2) * Tune.PIXEL
        val h = (CuteArt.artHeight(dinoBitmap) - 2) * Tune.PIXEL
        return Box(dinoX - w / 2, groundY + altitude, w, h)
    }

    // Spawning (deterministic: only `rng` decides layout, `eventRng` decides meteors and gold)

    private fun spawnNext() {
        val spawnDistance = nextSpawnAt
        val speedThere = runSpeed(spawnDistance)
        val spawnMeters = spawnDistance / Tune.POINTS_PER_METER
        // Correct for spawning a frame late so the layout doesn't drift with frame rate.
        val x = sceneW + 60 - (distance - spawnDistance)
        val eventRoll = eventRng.unit()

        val width = if (spawnMeters > Tune.BIRDS_AFTER_METERS && rng.chance(0.25)) {
            spawnBird(x)
        } else {
            val meteorChance = if (spawnMeters < Tune.METEORS_AFTER_METERS) {
                0.0
            } else {
                min(0.3, (0.07 + spawnMeters / 12000) * Biome.at(spawnMeters).meteorFactor)
            }
            spawnCacti(x, spawnMeters, asMeteor = eventRoll < meteorChance)
        }

        val minGap = speedThere * 0.7 + 160 + width
        val gap = minGap + rng.unit() * speedThere * 0.8
        if (rng.chance(0.35)) {
            spawnOrb(x + gap * 0.5, rng.chance(0.5))
        }
        nextSpawnAt = spawnDistance + gap
    }

    /**
     * Uses `rng` exactly like the iOS version. A meteor takes the place of the cactus group,
     * so the spacing (and the fairness) stays the same.
     */
    private fun spawnCacti(x: Double, meters: Double, asMeteor: Boolean): Double {
        val maxCount = if (meters < 150) 1 else if (meters < 600) 2 else 3
        val count = 1 + (rng.unit() * maxCount).toInt()
        val texture = if (rng.chance(0.4)) cactusTextures[1] else cactusTextures[0]
        val w = CuteArt.artWidth(texture) * Tune.PIXEL
        val h = CuteArt.artHeight(texture) * Tune.PIXEL
        if (asMeteor) {
            val rw = (CuteArt.artWidth(rockTexture) - 2) * Tune.PIXEL
            val rh = (CuteArt.artHeight(rockTexture) - 2) * Tune.PIXEL
            val rock = Entity(Kind.ROCK, listOf(rockTexture), 1.0, x + maxOf(0.0, (w - rw) / 2), groundY, rw, rh, clock)
            rock.landed = false
            entities += rock
        } else {
            for (i in 0 until count) {
                entities += Entity(Kind.CACTUS, listOf(texture), 1.0, x + i * (w - Tune.PIXEL), groundY, w, h, clock)
            }
        }
        return count * w
    }

    /** Low birds must be jumped, mid birds ducked (or jumped), high birds only hit you mid-air. */
    private fun spawnBird(x: Double): Double {
        val dinoHeight = (CuteArt.artHeight(dinoTextures.jump) - 2) * Tune.PIXEL
        val altitudes = listOf(dinoHeight * 0.15, dinoHeight * 0.65, dinoHeight * 1.5)
        val pick = min(altitudes.size - 1, (rng.unit() * altitudes.size).toInt())
        val w = CuteArt.artWidth(birdFrames[0]) * Tune.PIXEL
        val h = CuteArt.artHeight(birdFrames[0]) * Tune.PIXEL
        entities += Entity(Kind.BIRD, birdFrames, 0.18, x, groundY + altitudes[pick], w, h, clock)
        return w
    }

    private fun spawnOrb(x: Double, high: Boolean) {
        val gold = eventRng.chance(Tune.GOLD_ORB_CHANCE)
        val texture = if (gold) goldOrbTexture else orbTexture
        val w = CuteArt.artWidth(texture) * Tune.PIXEL
        val h = CuteArt.artHeight(texture) * Tune.PIXEL
        val orb = Entity(Kind.ORB, listOf(texture), 1.0, x, groundY + (if (high) 95 else 14), w, h, clock)
        orb.gold = gold
        entities += orb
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
                    Kind.ROCK -> rocksPassed += 1
                    Kind.ORB -> Unit
                }
            }
            if (entity.kind == Kind.ROCK && !entity.landed) updateMeteor(entity)
            if (entity.kind == Kind.ORB && entity.gold && Random.nextDouble() < 0.15) {
                val b = entity.box
                addParticle(
                    Particle(
                        b.left + Random.nextDouble(0.0, b.width), b.top, -runSpeed, Random.nextDouble(10.0, 40.0),
                        life = 0.4, size = 2.0, color = rgb(1.0, 0.92, 0.5),
                    ),
                )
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

    /** Starts the fall so the meteor lands well ahead of the dino, then lands it. */
    private fun updateMeteor(rock: Entity) {
        if (rock.fallStart < 0) {
            val impactX = sceneW * Tune.METEOR_IMPACT_X
            if (rock.x <= impactX + runSpeed * Tune.METEOR_MAX_FALL) {
                rock.fallStart = clock
                rock.fallDuration = ((rock.x - impactX) / runSpeed).coerceIn(Tune.METEOR_MIN_FALL, Tune.METEOR_MAX_FALL)
                Sound.play(Sfx.WHISTLE)
            }
            return
        }
        val (mx, my) = meteorPosition(rock)
        repeat(2) {
            addParticle(
                Particle(
                    mx + rock.width / 2 + Random.nextDouble(-4.0, 4.0), my + rock.height / 2 + Random.nextDouble(-4.0, 4.0),
                    Random.nextDouble(20.0, 80.0), Random.nextDouble(20.0, 80.0),
                    life = 0.4, size = Random.nextDouble(3.0, 6.0),
                    color = if (Random.nextBoolean()) rgb(1.0, 0.75, 0.2) else rgb(1.0, 0.4, 0.1), grow = -0.6,
                ),
            )
        }
        if (clock - rock.fallStart >= rock.fallDuration) {
            rock.landed = true
            impact(rock.box)
        }
    }

    /** Where a falling meteor is right now (bottom-left corner, world units). */
    private fun meteorPosition(rock: Entity): Pair<Double, Double> {
        val p = ((clock - rock.fallStart) / rock.fallDuration).coerceIn(0.0, 1.0)
        val left = 1 - p * p
        return Pair(rock.x + 260 * left, rock.y + (sceneH - groundY + 40) * left)
    }

    private fun impact(box: Box) {
        Sound.play(Sfx.BOOM)
        haptic(HapticFeedbackConstants.VIRTUAL_KEY)
        shake(0.35, 7.0)
        repeat(22) {
            val a = Random.nextDouble(0.1, PI - 0.1)
            val speed = Random.nextDouble(80.0, 260.0)
            addParticle(
                Particle(
                    box.midX, box.bottom + 4, cos(a) * speed - runSpeed * 0.3, sin(a) * speed,
                    life = Random.nextDouble(0.4, 0.8), size = Random.nextDouble(3.0, 6.0),
                    color = when (it % 3) {
                        0 -> rgb(1.0, 0.6, 0.15)
                        1 -> rgb(0.35, 0.28, 0.28)
                        else -> rgb(1.0, 0.85, 0.35)
                    },
                    gravity = 600.0,
                ),
            )
        }
    }

    private fun shake(seconds: Double, amount: Double) {
        shakeUntil = animTime + seconds
        shakeAmount = amount
    }

    private fun checkCollisions() {
        val dino = dinoBox()
        val box = dino.inset(dino.width * 0.22, dino.height * 0.12)
        for (entity in entities) {
            if (entity.dead || !entity.landed) continue
            val frame = entity.box
            val hitBox = frame.inset(frame.width * 0.15, frame.height * 0.1)
            if (!box.intersects(hitBox)) continue
            when (entity.kind) {
                Kind.ORB -> collect(entity)
                Kind.CACTUS, Kind.BIRD, Kind.ROCK -> handleHit(entity)
            }
            if (state != State.RUNNING) return
        }
        entities.removeAll { it.dead }
    }

    private fun collect(orb: Entity) {
        orb.dead = true
        if (orb.gold) {
            goldOrbs += 1
            Sound.play(Sfx.GOLD)
            showBanner("✨ ORB VÀNG +${RunResult.DNA_PER_GOLD_ORB} DNA")
        } else {
            orbsCollected += 1
            Sound.play(Sfx.ORB)
        }
        haptic(HapticFeedbackConstants.CLOCK_TICK)
        effects += Effect(orb.frames[0], orb.box, 0.18)
        val b = orb.box
        repeat(8) { i ->
            val a = 2 * PI * i / 8
            addParticle(
                Particle(
                    b.midX, b.midY, cos(a) * 90, sin(a) * 90,
                    life = 0.3, size = 2.5, color = if (orb.gold) rgb(1.0, 0.85, 0.3) else Palette.dna,
                ),
            )
        }
    }

    private fun handleHit(obstacle: Entity) {
        if (clock < invincibleUntil) return

        val smashable = obstacle.kind == Kind.CACTUS || obstacle.kind == Kind.ROCK
        if (config.species.ability == Ability.SMASH && smashable && clock >= smashReadyAt) {
            smashReadyAt = clock + Tune.SMASH_COOLDOWN
            // Take the whole group out, not just the first one.
            val reach = obstacle.box.right + 80
            for (other in entities) {
                val otherSmashable = other.kind == Kind.CACTUS || other.kind == Kind.ROCK
                if (otherSmashable && other.landed && !other.dead && !other.passed && other.box.left < reach) {
                    other.dead = true
                    if (other.kind == Kind.ROCK) rocksPassed += 1 else cactiPassed += 1
                    burst(other.box, if (other.kind == Kind.ROCK) rgb(0.4, 0.3, 0.3) else obstacleColor())
                }
            }
            haptic(HapticFeedbackConstants.VIRTUAL_KEY)
            Sound.play(Sfx.SMASH)
            shake(0.2, 4.0)
            return
        }

        lives -= 1
        if (lives > 0) {
            invincibleUntil = clock + Tune.INVINCIBLE_TIME
            haptic(HapticFeedbackConstants.VIRTUAL_KEY)
            Sound.play(Sfx.HIT)
            shake(0.25, 5.0)
            return
        }
        gameOver()
    }

    private fun burst(frame: Box, color: Int) {
        repeat(12) {
            addParticle(
                Particle(
                    frame.midX, frame.midY, Random.nextDouble(-160.0, 160.0), Random.nextDouble(80.0, 260.0),
                    life = 0.5, size = Tune.PIXEL * 2, color = color, gravity = 700.0,
                ),
            )
        }
    }

    private fun gameOver() {
        state = State.OVER
        setPose(Pose.DEAD)
        haptic(HapticFeedbackConstants.LONG_PRESS)
        Sound.play(Sfx.DIE)
        Sound.setRunning(false)
        shake(0.4, 8.0)

        val result = RunResult(config, meters, orbsCollected, cactiPassed, birdsPassed, goldOrbs, rocksPassed)
        postDelayed({ onGameOver(result) }, 700)
    }

    private fun haptic(constant: Int) {
        performHapticFeedback(constant)
    }

    // Ambient particles per biome

    private fun spawnAmbient(dt: Double) {
        val (a, b, t) = Biome.blend(metersExact)
        val kind = if (t < 0.5) a.particles else b.particles
        val rate = when (kind) {
            Particles.NONE -> 0.0
            Particles.LEAF -> 2.5
            Particles.SAND -> 22.0
            Particles.EMBER -> 14.0
            Particles.SNOW -> 30.0
        }
        ambientBudget += rate * dt
        while (ambientBudget >= 1) {
            ambientBudget -= 1
            addParticle(ambientParticle(kind) ?: continue)
        }

        // Speed lines when running fast.
        if (runSpeed > 620 && Random.nextDouble() < (runSpeed - 620) / 280 * 0.5) {
            addParticle(
                Particle(
                    sceneW + 20, groundY + Random.nextDouble(20.0, sceneH - groundY - 20), -runSpeed * 1.8, 0.0,
                    life = 0.8, size = 1.5, color = withAlpha(Color.WHITE, 0.55),
                    streak = Random.nextDouble(30.0, 70.0), fade = false,
                ),
            )
        }
    }

    private fun ambientParticle(kind: Particles): Particle? = when (kind) {
        Particles.NONE -> null
        Particles.LEAF -> Particle(
            sceneW + 10, Random.nextDouble(groundY + 40, sceneH), -runSpeed * 0.5 - 40, -Random.nextDouble(20.0, 50.0),
            life = 5.0, size = 3.0, color = if (Random.nextBoolean()) rgb(0.45, 0.75, 0.3) else rgb(0.95, 0.75, 0.3), fade = false,
        )
        Particles.SAND -> Particle(
            sceneW + 10, groundY + Random.nextDouble(2.0, 45.0), -runSpeed * 1.3 - Random.nextDouble(0.0, 120.0), 0.0,
            life = 1.6, size = 2.0, color = withAlpha(rgb(0.98, 0.88, 0.65), 0.7), fade = false,
        )
        Particles.EMBER -> Particle(
            Random.nextDouble(0.0, sceneW + 60), groundY, -runSpeed * 0.3, Random.nextDouble(50.0, 130.0),
            life = Random.nextDouble(1.0, 2.0), size = Random.nextDouble(2.0, 3.5),
            color = if (Random.nextBoolean()) rgb(1.0, 0.55, 0.1) else rgb(1.0, 0.85, 0.3),
        )
        Particles.SNOW -> Particle(
            Random.nextDouble(0.0, sceneW + 200), sceneH + 5, -runSpeed * 0.25 - 30, -Random.nextDouble(50.0, 100.0),
            life = 8.0, size = if (Random.nextDouble() < 0.3) 3.0 else 2.0, color = withAlpha(Color.WHITE, 0.9), fade = false,
        )
    }

    private fun addParticle(p: Particle) {
        if (particles.size < Tune.MAX_PARTICLES) particles += p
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

    // Colors for the current place and time

    private fun obstacleColor(): Int {
        val (a, b, t) = Biome.blend(metersExact)
        return lerpColor(a.obstacle, b.obstacle, t)
    }

    // Drawing (canvas is scaled to dp; world y is flipped to screen y here)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!isBuilt) {
            canvas.drawColor(Palette.sky)
            return
        }
        val m = metersExact
        val sky = SkyCycle.at(m)
        val (biomeA, biomeB, blend) = Biome.blend(m)
        val night = sky.night
        val tint = lerpColor(biomeA.skyTint, biomeB.skyTint, blend)
        val tintAmount = lerp(biomeA.skyTintAmount, biomeB.skyTintAmount, blend)
        val skyTop = lerpColor(sky.top, tint, tintAmount * 0.6)
        val skyBottom = lerpColor(sky.bottom, tint, tintAmount)

        canvas.save()
        canvas.scale(density, density)

        if (animTime < shakeUntil) {
            val k = (shakeUntil - animTime) / 0.4
            canvas.translate(
                (Random.nextDouble(-1.0, 1.0) * shakeAmount * k).toFloat(),
                (Random.nextDouble(-1.0, 1.0) * shakeAmount * k).toFloat(),
            )
        }

        drawSky(canvas, skyTop, skyBottom)
        drawStars(canvas, night)
        drawSunAndMoon(canvas, sky)

        val light = lerp(1.0, 0.45, night)
        drawHills(canvas, lerpColor(shade(lerpColor(biomeA.hillsFar, biomeB.hillsFar, blend), light), skyBottom, 0.35), 0.08, 70.0, 45.0, 0.0)

        val cloudColor = lerpColor(lerpColor(Color.WHITE, skyBottom, 0.2), rgb(0.30, 0.30, 0.45), night)
        for (c in clouds) drawBitmap(canvas, cloudTexture, c, cloudPaint.tint(cloudColor, 0.9))

        drawHills(canvas, shade(lerpColor(biomeA.hillsNear, biomeB.hillsNear, blend), light), 0.25, 28.0, 26.0, 2.1)

        // Ground
        val ground = shade(lerpColor(biomeA.ground, biomeB.ground, blend), lerp(1.0, 0.6, night))
        val edge = lerpColor(biomeA.groundEdge, biomeB.groundEdge, blend)
        fillPaint.color = ground
        fillRect(canvas, Box(-20.0, -20.0, sceneW + 40, groundY + 20))
        fillPaint.color = shade(edge, lerp(1.0, 0.75, night))
        fillRect(canvas, Box(-20.0, groundY - 3, sceneW + 40, 3.0))
        fillPaint.color = shade(ground, 0.82)
        for (p in pebbles) fillRect(canvas, Box(p.left, groundY + p.bottom, p.width, p.height))

        // Shadows on the ground
        drawShadow(canvas, dinoBox(), altitude)

        val obstacle = obstacleColor()
        val birdColor = lerpColor(Palette.bird, rgb(0.85, 0.75, 0.95), night)
        for (entity in entities) {
            val bitmap = animFrame(entity.frames, entity.frameTime, entity.born)
            when (entity.kind) {
                Kind.CACTUS -> drawBitmap(canvas, bitmap, entity.box, obstaclePaint.tint(obstacle, 1.0))
                Kind.BIRD -> drawBitmap(canvas, bitmap, entity.box, birdPaint.tint(birdColor, 1.0))
                Kind.ORB -> {
                    val pulse = orbPulse(clock - entity.born)
                    drawGlow(canvas, entity.box, if (entity.gold) rgb(1.0, 0.85, 0.3) else Palette.dna, 0.25 * pulse)
                    drawBitmap(canvas, bitmap, entity.box, alphaPaint(pulse))
                }
                Kind.ROCK -> drawRock(canvas, entity, bitmap)
            }
        }

        for (p in particles) drawParticle(canvas, p)

        for (effect in effects) {
            val t = (effect.age / effect.duration).coerceIn(0.0, 1.0)
            val scale = 1 + 0.8 * t
            val b = effect.box
            val w = b.width * scale
            val h = b.height * scale
            drawBitmap(canvas, effect.bitmap, Box(b.midX - w / 2, b.midY - h / 2, w, h), alphaPaint(1 - t))
        }

        drawDino(canvas)
        canvas.restore()

        canvas.save()
        canvas.scale(density, density)
        drawHud(canvas, night)
        canvas.restore()
    }

    private fun drawSky(canvas: Canvas, top: Int, bottom: Int) {
        val bands = 14
        val skyHeight = sceneH - groundY
        for (i in 0 until bands) {
            fillPaint.color = lerpColor(top, bottom, i / (bands - 1.0))
            val y0 = skyHeight * i / bands
            rect.set(-20f, y0.toFloat() - 1, (sceneW + 20).toFloat(), (skyHeight * (i + 1) / bands).toFloat() + 1)
            canvas.drawRect(rect, fillPaint)
        }
    }

    private fun drawStars(canvas: Canvas, night: Double) {
        if (night <= 0.05) return
        val skyHeight = sceneH - groundY
        for (s in stars) {
            val twinkle = 0.6 + 0.4 * sin(animTime * 2.5 + s.twinkle)
            fillPaint.color = withAlpha(Color.WHITE, night * twinkle)
            val x = s.x * sceneW
            val y = groundY + skyHeight * s.y
            fillRect(canvas, Box(x, y, s.size, s.size))
        }
    }

    private fun drawSunAndMoon(canvas: Canvas, sky: SkyCycle.Sky) {
        val phase = sky.phase
        val high = sceneH * 0.82
        val low = groundY - 10
        if (phase < 0.56) {
            val y = if (phase < 0.36) high else lerp(high, low, (phase - 0.36) / 0.2)
            val x = sceneW * lerp(0.82, 0.62, phase / 0.56)
            val color = lerpColor(rgb(1.0, 0.93, 0.55), rgb(1.0, 0.45, 0.25), ((phase - 0.36) / 0.2).coerceIn(0.0, 1.0))
            drawCircle(canvas, x, y, 46.0, withAlpha(color, 0.15))
            drawCircle(canvas, x, y, 34.0, withAlpha(color, 0.25))
            drawCircle(canvas, x, y, 24.0, color)
        }
        if (phase > 0.52 && phase < 0.97) {
            val y = when {
                phase < 0.62 -> lerp(low, high, (phase - 0.52) / 0.1)
                phase < 0.86 -> high
                else -> lerp(high, low, (phase - 0.86) / 0.11)
            }
            val x = sceneW * lerp(0.85, 0.6, (phase - 0.52) / 0.45)
            drawCircle(canvas, x, y, 30.0, withAlpha(rgb(0.95, 0.95, 0.85), 0.15))
            drawCircle(canvas, x, y, 18.0, rgb(0.96, 0.95, 0.86))
            drawCircle(canvas, x - 5, y + 4, 4.0, rgb(0.84, 0.83, 0.74))
            drawCircle(canvas, x + 6, y - 5, 3.0, rgb(0.84, 0.83, 0.74))
        }
    }

    private fun drawHills(canvas: Canvas, color: Int, parallax: Double, base: Double, amp: Double, seed: Double) {
        val offset = distance * parallax
        path.reset()
        path.moveTo(-10f, (sceneH - groundY + 2).toFloat())
        var x = -10.0
        while (x <= sceneW + 10) {
            val wx = x + offset
            val h = base + amp * (
                0.55 * sin(wx * 0.0045 + seed) +
                    0.3 * sin(wx * 0.011 + seed * 2.3) +
                    0.15 * sin(wx * 0.027 + seed * 0.7)
                )
            path.lineTo(x.toFloat(), (sceneH - groundY - h).toFloat())
            x += 6
        }
        path.lineTo((sceneW + 10).toFloat(), (sceneH - groundY + 2).toFloat())
        path.close()
        fillPaint.color = color
        canvas.drawPath(path, fillPaint)
    }

    private fun drawShadow(canvas: Canvas, box: Box, height: Double) {
        val k = 1 - min(height / 260, 0.65)
        val w = box.width * 0.85 * k
        roundPaint.color = withAlpha(Color.BLACK, 0.22 * k)
        val s = toScreen(Box(box.midX - w / 2, groundY - 4, w, 7.0))
        canvas.drawOval(s, roundPaint)
    }

    private fun drawRock(canvas: Canvas, rock: Entity, bitmap: Bitmap) {
        if (rock.landed) {
            drawGlow(canvas, rock.box, rgb(1.0, 0.45, 0.1), 0.18 + 0.08 * sin(animTime * 6))
            drawBitmap(canvas, bitmap, outlinedBox(rock.box), bitmapPaint.also { it.alpha = 255 })
            return
        }
        if (rock.fallStart < 0) return
        // Warning on the ground where it will land.
        val p = ((clock - rock.fallStart) / rock.fallDuration).coerceIn(0.0, 1.0)
        val pulse = 0.5 + 0.5 * sin(animTime * 20)
        roundPaint.color = withAlpha(rgb(1.0, 0.2, 0.1), (0.25 + 0.35 * p) * (0.6 + 0.4 * pulse))
        val w = rock.width * (0.8 + 1.2 * p)
        canvas.drawOval(toScreen(Box(rock.box.midX - w / 2, groundY - 4, w, 8.0)), roundPaint)

        val (mx, my) = meteorPosition(rock)
        val box = Box(mx, my, rock.width, rock.height)
        // Fire trail, pointing back up the way it came.
        for (i in 5 downTo 1) {
            val back = i * 14.0
            val r = rock.width * (0.75 - i * 0.09)
            val color = lerpColor(rgb(1.0, 0.9, 0.4), rgb(0.9, 0.2, 0.05), i / 5.0)
            drawCircle(canvas, box.midX + back * 0.55, box.midY + back * 0.85, r, withAlpha(color, 0.75 - i * 0.12))
        }
        drawGlow(canvas, box, rgb(1.0, 0.6, 0.2), 0.45)
        drawBitmap(canvas, bitmap, outlinedBox(box), bitmapPaint.also { it.alpha = 255 })
    }

    private fun drawDino(canvas: Canvas) {
        val box = dinoBox()
        val sinceJump = clock - jumpedAt
        val sinceLand = clock - landedAt
        val stretch = maxOf(0.0, 1 - sinceJump / 0.14) * 0.14
        val squash = maxOf(0.0, 1 - sinceLand / 0.12) * 0.16
        val sy = 1 + stretch - squash
        val sx = 1 - stretch * 0.6 + squash * 0.8

        val outlinedW = box.width + 2 * Tune.PIXEL
        val outlinedH = box.height + 2 * Tune.PIXEL
        val w = outlinedW * sx
        val h = outlinedH * sy
        val drawBox = Box(box.midX - w / 2, box.bottom - Tune.PIXEL * sy, w, h)

        val invincible = state == State.RUNNING && clock < invincibleUntil
        if (invincible) {
            drawGlow(canvas, box, rgb(0.6, 0.85, 1.0), 0.35 + 0.15 * sin(animTime * 18))
        }
        val alpha = if (invincible && (clock * 12).toInt() % 2 == 0) 0.45 else 1.0
        drawBitmap(canvas, dinoBitmap, drawBox, alphaPaint(alpha))
    }

    private fun drawParticle(canvas: Canvas, p: Particle) {
        val t = (p.age / p.life).coerceIn(0.0, 1.0)
        val alphaScale = if (p.fade) 1 - t else 1.0
        val baseAlpha = Color.alpha(p.color) / 255.0
        fillPaint.color = withAlpha(p.color, baseAlpha * alphaScale)
        val size = maxOf(0.5, p.size * (1 + p.grow * t))
        if (p.streak > 0) {
            fillRect(canvas, Box(p.x, p.y, p.streak, size))
        } else {
            fillRect(canvas, Box(p.x - size / 2, p.y - size / 2, size, size))
        }
    }

    private fun drawGlow(canvas: Canvas, box: Box, color: Int, alpha: Double) {
        val r = maxOf(box.width, box.height) * 0.75
        drawCircle(canvas, box.midX, box.midY, r, withAlpha(color, alpha))
    }

    private fun drawCircle(canvas: Canvas, x: Double, y: Double, r: Double, color: Int) {
        roundPaint.color = color
        canvas.drawCircle(x.toFloat(), (sceneH - y).toFloat(), r.toFloat(), roundPaint)
    }

    private fun orbPulse(age: Double): Double {
        val t = age % 0.8
        return if (t < 0.4) 1 - 0.45 * (t / 0.4) else 0.55 + 0.45 * ((t - 0.4) / 0.4)
    }

    private fun drawHud(canvas: Canvas, night: Double) {
        val ink = lerpColor(Palette.ink, rgb(0.96, 0.96, 0.92), night)
        val shadow = lerpColor(withAlpha(Color.WHITE, 0.7), withAlpha(Color.BLACK, 0.7), night)
        hudPaint.color = ink
        hudPaint.setShadowLayer(3f, 0f, 1f, shadow)
        bannerPaint.setShadowLayer(4f, 0f, 1f, shadow)

        val right = (sceneW - Tune.HUD_INSET).toFloat()
        val dna = RunResult.dnaFor(meters, orbsCollected, goldOrbs)
        drawTopText(canvas, "%05d m".format(Locale.ROOT, meters), right, 16f, 22f)
        drawTopText(canvas, "🧬 +$dna", right, 44f, 15f)
        val ability = abilityStatus()
        if (ability.isNotEmpty()) drawTopText(canvas, ability, right, 66f, 13f)

        val falling = entities.any { it.kind == Kind.ROCK && !it.landed && it.fallStart >= 0 }
        if (falling && state == State.RUNNING && sin(animTime * 16) > -0.3) {
            bannerPaint.color = rgb(1.0, 0.3, 0.15)
            bannerPaint.textSize = 20f
            canvas.drawText("☄ THIÊN THẠCH!", (sceneW / 2).toFloat(), 40f, bannerPaint)
        }

        val banner = bannerText
        if (banner != null) {
            val t = animTime - bannerStart
            val alpha = when {
                t < 0.3 -> t / 0.3
                t < 1.9 -> 1.0
                t < 2.3 -> 1 - (t - 1.9) / 0.4
                else -> 0.0
            }
            if (alpha <= 0) {
                bannerText = null
            } else {
                bannerPaint.color = withAlpha(ink, alpha)
                bannerPaint.textSize = 26f
                val rise = (1 - min(1.0, t / 0.3)) * 12
                banner.split("|").forEachIndexed { i, line ->
                    canvas.drawText(line, (sceneW / 2).toFloat(), (sceneH * 0.3 + rise + i * 32).toFloat(), bannerPaint)
                }
            }
        }

        val hint = hintLayout
        if (hint != null && hintAlpha > 0) {
            hintPaint.color = withAlpha(ink, hintAlpha)
            hintPaint.setShadowLayer(3f, 0f, 1f, shadow)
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

    /** The box an outlined sprite is drawn in: its hit box plus one art pixel all round. */
    private fun outlinedBox(box: Box) =
        Box(box.left - Tune.PIXEL, box.bottom - Tune.PIXEL, box.width + 2 * Tune.PIXEL, box.height + 2 * Tune.PIXEL)

    private fun alphaPaint(alpha: Double): Paint {
        bitmapPaint.alpha = (alpha.coerceIn(0.0, 1.0) * 255).roundToInt()
        return bitmapPaint
    }

    private fun drawBitmap(canvas: Canvas, bitmap: Bitmap, box: Box, paint: Paint) {
        canvas.drawBitmap(bitmap, null, toScreen(box), paint)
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
