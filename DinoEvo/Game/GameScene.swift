import SpriteKit
import UIKit

/// The runner itself. Physics is hand-rolled (no SKPhysics) and obstacle layout comes
/// only from `SeededRandom`, so the daily challenge map is the same on every device.
/// Cosmetic randomness (clouds, pebbles, debris) uses the system RNG and never touches `rng`.
final class GameScene: SKScene {
    private enum Tune {
        static let pixel: CGFloat = 3
        static let gravity: CGFloat = 2450
        static let jumpVelocity: CGFloat = 740
        static let secondJumpFactor: CGFloat = 0.85
        static let glideGravityFactor: CGFloat = 0.3
        static let glideMaxFallSpeed: CGFloat = 160
        static let fastFallVelocity: CGFloat = -900
        static let startSpeed: CGFloat = 380
        static let maxSpeed: CGFloat = 900
        static let accelPerPoint: CGFloat = 0.012
        static let pointsPerMeter: CGFloat = 10
        static let firstObstacleAt: CGFloat = 600
        static let birdsAfterMeters: CGFloat = 250
        static let smashCooldown: TimeInterval = 6
        static let invincibleTime: TimeInterval = 1.5
        static let hudInset: CGFloat = 60
    }

    private enum State { case ready, running, over }
    private enum Pose { case run, duck, air, dead }
    private enum Kind { case cactus, bird, orb }

    private final class Entity {
        let node: SKSpriteNode
        let kind: Kind
        var passed = false
        var dead = false

        init(node: SKSpriteNode, kind: Kind) {
            self.node = node
            self.kind = kind
        }
    }

    var onGameOver: ((RunResult) -> Void)?

    private let config: RunConfig
    private var rng: SeededRandom
    private var state: State = .ready
    private var isBuilt = false

    // World
    private var groundY: CGFloat = 0
    private var runSpeed: CGFloat = Tune.startSpeed
    private var distance: CGFloat = 0
    private var nextSpawnAt: CGFloat = Tune.firstObstacleAt
    private var lastUpdate: TimeInterval = 0
    private var clock: TimeInterval = 0

    // Dino
    private let dino = SKSpriteNode()
    private var dinoTextures: DinoTextures!
    private var pose: Pose?
    private var altitude: CGFloat = 0
    private var velocityY: CGFloat = 0
    private var jumpsUsed = 0
    private var isDucking = false
    private var jumpHeld = false
    private var lives = 1
    private var invincibleUntil: TimeInterval = 0
    private var smashReadyAt: TimeInterval = 0

    // Art
    private var cactusTextures: [SKTexture] = []
    private var birdFrames: [SKTexture] = []
    private var orbTexture: SKTexture!

    // Nodes
    private var entities: [Entity] = []
    private let groundLayer = SKNode()
    private let groundLine = SKSpriteNode(color: Palette.ink, size: .zero)
    private var pebbles: [SKSpriteNode] = []
    private var clouds: [SKSpriteNode] = []
    private let scoreLabel = SKLabelNode(fontNamed: "Menlo-Bold")
    private let dnaLabel = SKLabelNode(fontNamed: "Menlo-Bold")
    private let abilityLabel = SKLabelNode(fontNamed: "Menlo-Bold")
    private let hintLabel = SKLabelNode(fontNamed: "Menlo-Bold")

    // Stats
    private var orbsCollected = 0
    private var cactiPassed = 0
    private var birdsPassed = 0

    // Input: keep touch identities only; Apple advises against retaining UITouch objects.
    private var jumpTouch: ObjectIdentifier?
    private var duckTouch: ObjectIdentifier?

    private let lightHaptic = UIImpactFeedbackGenerator(style: .light)
    private let mediumHaptic = UIImpactFeedbackGenerator(style: .medium)

    private var meters: Int { Int(distance / Tune.pointsPerMeter) }

    init(size: CGSize, config: RunConfig) {
        self.config = config
        self.rng = SeededRandom(seed: config.seed)
        super.init(size: size)
        scaleMode = .resizeFill
        backgroundColor = Palette.sky
    }

    @available(*, unavailable)
    required init?(coder aDecoder: NSCoder) {
        fatalError("init(coder:) is not supported")
    }

    // MARK: - Setup

    override func didMove(to view: SKView) {
        view.isMultipleTouchEnabled = true
        guard !isBuilt else { return }
        isBuilt = true
        if config.species.ability == .armor { lives = 2 }
        buildTextures()
        buildWorld()
        layoutWorld()
        setPose(.air)
        updateHUD()
        showReadyHint()
    }

    override func didChangeSize(_ oldSize: CGSize) {
        super.didChangeSize(oldSize)
        if isBuilt { layoutWorld() }
    }

    private func buildTextures() {
        dinoTextures = DinoTextures(species: config.species)
        cactusTextures = [
            PixelArt.texture(Sprites.cactusSmall, palette: ["#": Palette.cactus]),
            PixelArt.texture(Sprites.cactusBig, palette: ["#": Palette.cactus]),
        ]
        birdFrames = [Sprites.birdUp, Sprites.birdDown].map {
            PixelArt.texture($0, palette: ["#": Palette.bird])
        }
        orbTexture = PixelArt.texture(Sprites.orb, palette: ["#": Palette.dna, "W": .white])
    }

    private func buildWorld() {
        addChild(groundLayer)
        groundLine.anchorPoint = CGPoint(x: 0, y: 1)
        groundLine.zPosition = 1
        groundLayer.addChild(groundLine)

        for _ in 0..<16 {
            let pebble = SKSpriteNode(color: Palette.ink, size: CGSize(width: CGFloat(Int.random(in: 2...6)), height: 2))
            pebble.anchorPoint = .zero
            pebble.position = CGPoint(x: CGFloat.random(in: 0...max(1, size.width)), y: -CGFloat(Int.random(in: 6...16)))
            groundLayer.addChild(pebble)
            pebbles.append(pebble)
        }

        let cloudTexture = PixelArt.texture(Sprites.cloud, palette: ["#": Palette.cloud])
        for i in 0..<4 {
            let cloud = SKSpriteNode(texture: cloudTexture, size: scaled(cloudTexture))
            cloud.position = CGPoint(
                x: size.width * CGFloat(i) / 4 + CGFloat.random(in: 0...80),
                y: size.height * CGFloat.random(in: 0.6...0.85)
            )
            cloud.zPosition = 0
            addChild(cloud)
            clouds.append(cloud)
        }

        dino.anchorPoint = CGPoint(x: 0.5, y: 0)
        dino.zPosition = 10
        addChild(dino)

        for label in [scoreLabel, dnaLabel, abilityLabel] {
            label.horizontalAlignmentMode = .right
            label.verticalAlignmentMode = .top
            label.fontColor = Palette.ink
            label.zPosition = 100
            addChild(label)
        }
        scoreLabel.fontSize = 22
        dnaLabel.fontSize = 15
        abilityLabel.fontSize = 13

        hintLabel.fontSize = 17
        hintLabel.fontColor = Palette.ink
        hintLabel.numberOfLines = 0
        hintLabel.lineBreakMode = .byWordWrapping
        hintLabel.verticalAlignmentMode = .center
        hintLabel.horizontalAlignmentMode = .center
        hintLabel.zPosition = 100
        addChild(hintLabel)
    }

    private func layoutWorld() {
        groundY = (size.height * 0.28).rounded()
        groundLayer.position = CGPoint(x: 0, y: groundY)
        groundLine.size = CGSize(width: size.width, height: 2)
        dino.position = CGPoint(x: (size.width * 0.18).rounded(), y: groundY + altitude)

        let right = size.width - Tune.hudInset
        scoreLabel.position = CGPoint(x: right, y: size.height - 16)
        dnaLabel.position = CGPoint(x: right, y: size.height - 44)
        abilityLabel.position = CGPoint(x: right, y: size.height - 66)
        hintLabel.preferredMaxLayoutWidth = size.width * 0.7
        hintLabel.position = CGPoint(x: size.width / 2, y: size.height * 0.62)
    }

    private func showReadyHint() {
        var text = "CHẠM ĐỂ BẮT ĐẦU\nPhải: nhảy  •  Giữ trái: cúi"
        if config.species.ability != .basic {
            text += "\n\(config.species.displayName): \(config.species.abilityDescription)"
        }
        hintLabel.text = text
    }

    private func start() {
        state = .running
        hintLabel.run(.fadeOut(withDuration: 0.25))
        lightHaptic.prepare()
    }

    // MARK: - Loop

    override func update(_ currentTime: TimeInterval) {
        defer { lastUpdate = currentTime }
        guard lastUpdate > 0, state == .running else { return }
        let dt = CGFloat(min(currentTime - lastUpdate, 1.0 / 30.0))
        clock += TimeInterval(dt)

        runSpeed = Self.runSpeed(at: distance)
        distance += runSpeed * dt

        updateDino(dt)
        scroll(dt)
        while distance >= nextSpawnAt {
            spawnNext()
        }
        checkCollisions()
        updateHUD()
    }

    private static func runSpeed(at distance: CGFloat) -> CGFloat {
        min(Tune.maxSpeed, Tune.startSpeed + distance * Tune.accelPerPoint)
    }

    private func updateDino(_ dt: CGFloat) {
        let airborne = altitude > 0 || velocityY > 0
        let gliding = config.species.ability == .glide && jumpHeld && airborne && velocityY < 0

        if isDucking && airborne {
            velocityY = min(velocityY, Tune.fastFallVelocity)
        }
        velocityY -= Tune.gravity * (gliding ? Tune.glideGravityFactor : 1) * dt
        if gliding {
            velocityY = max(velocityY, -Tune.glideMaxFallSpeed)
        }
        altitude += velocityY * dt
        if altitude <= 0 {
            altitude = 0
            velocityY = 0
            jumpsUsed = 0
        }
        dino.position.y = groundY + altitude

        if altitude > 0 {
            setPose(.air)
        } else if isDucking {
            setPose(.duck)
        } else {
            setPose(.run)
        }

        if clock < invincibleUntil {
            dino.alpha = Int(clock * 12) % 2 == 0 ? 0.3 : 1
        } else {
            dino.alpha = 1
        }
    }

    private func jump() {
        let maxJumps = config.species.ability == .doubleJump ? 2 : 1
        guard jumpsUsed < maxJumps else { return }
        velocityY = jumpsUsed == 0 ? Tune.jumpVelocity : Tune.jumpVelocity * Tune.secondJumpFactor
        jumpsUsed += 1
        lightHaptic.impactOccurred(intensity: 0.5)
    }

    private func setPose(_ newPose: Pose) {
        guard newPose != pose else { return }
        pose = newPose
        dino.removeAction(forKey: "anim")
        switch newPose {
        case .run:
            applyDinoTexture(dinoTextures.run[0])
            dino.run(.repeatForever(.animate(with: dinoTextures.run, timePerFrame: 0.1)), withKey: "anim")
        case .duck:
            applyDinoTexture(dinoTextures.duck[0])
            dino.run(.repeatForever(.animate(with: dinoTextures.duck, timePerFrame: 0.1)), withKey: "anim")
        case .air:
            applyDinoTexture(dinoTextures.jump)
        case .dead:
            applyDinoTexture(dinoTextures.dead)
        }
    }

    private func applyDinoTexture(_ texture: SKTexture) {
        dino.texture = texture
        dino.size = scaled(texture)
    }

    private func scaled(_ texture: SKTexture) -> CGSize {
        let s = texture.size()
        return CGSize(width: s.width * Tune.pixel, height: s.height * Tune.pixel)
    }

    // MARK: - Spawning (deterministic: only `rng` decides layout)

    private func spawnNext() {
        let spawnDistance = nextSpawnAt
        let speedThere = Self.runSpeed(at: spawnDistance)
        let spawnMeters = spawnDistance / Tune.pointsPerMeter
        // Correct for spawning a frame late so the layout doesn't drift with frame rate.
        let x = size.width + 60 - (distance - spawnDistance)

        let width: CGFloat
        if spawnMeters > Tune.birdsAfterMeters && rng.chance(0.25) {
            width = spawnBird(at: x)
        } else {
            width = spawnCacti(at: x, meters: spawnMeters)
        }

        let minGap = speedThere * 0.7 + 160 + width
        let gap = minGap + CGFloat(rng.unit()) * speedThere * 0.8
        if rng.chance(0.35) {
            spawnOrb(at: x + gap * 0.5, high: rng.chance(0.5))
        }
        nextSpawnAt = spawnDistance + gap
    }

    private func spawnCacti(at x: CGFloat, meters: CGFloat) -> CGFloat {
        let maxCount = meters < 150 ? 1 : (meters < 600 ? 2 : 3)
        let count = 1 + Int(rng.unit() * Double(maxCount))
        let texture = rng.chance(0.4) ? cactusTextures[1] : cactusTextures[0]
        let nodeSize = scaled(texture)
        for i in 0..<count {
            let node = SKSpriteNode(texture: texture, size: nodeSize)
            node.anchorPoint = .zero
            node.position = CGPoint(x: x + CGFloat(i) * (nodeSize.width - Tune.pixel), y: groundY)
            node.zPosition = 5
            addChild(node)
            entities.append(Entity(node: node, kind: .cactus))
        }
        return CGFloat(count) * nodeSize.width
    }

    /// Low birds must be jumped, mid birds ducked (or jumped), high birds only hit you mid-air.
    private func spawnBird(at x: CGFloat) -> CGFloat {
        let dinoHeight = scaled(dinoTextures.jump).height
        let altitudes: [CGFloat] = [dinoHeight * 0.15, dinoHeight * 0.65, dinoHeight * 1.5]
        let pick = min(altitudes.count - 1, Int(rng.unit() * Double(altitudes.count)))
        let node = SKSpriteNode(texture: birdFrames[0], size: scaled(birdFrames[0]))
        node.anchorPoint = .zero
        node.position = CGPoint(x: x, y: groundY + altitudes[pick])
        node.zPosition = 5
        node.run(.repeatForever(.animate(with: birdFrames, timePerFrame: 0.18)))
        addChild(node)
        entities.append(Entity(node: node, kind: .bird))
        return node.size.width
    }

    private func spawnOrb(at x: CGFloat, high: Bool) {
        let node = SKSpriteNode(texture: orbTexture, size: scaled(orbTexture))
        node.anchorPoint = .zero
        node.position = CGPoint(x: x, y: groundY + (high ? 95 : 14))
        node.zPosition = 4
        node.run(.repeatForever(.sequence([
            .fadeAlpha(to: 0.55, duration: 0.4),
            .fadeAlpha(to: 1, duration: 0.4),
        ])))
        addChild(node)
        entities.append(Entity(node: node, kind: .orb))
    }

    // MARK: - Movement & collisions

    private func scroll(_ dt: CGFloat) {
        let dx = runSpeed * dt
        let dinoLeft = dino.frame.minX
        for entity in entities {
            entity.node.position.x -= dx
            if !entity.passed && entity.node.frame.maxX < dinoLeft {
                entity.passed = true
                switch entity.kind {
                case .cactus: cactiPassed += 1
                case .bird: birdsPassed += 1
                case .orb: break
                }
            }
            if entity.node.frame.maxX < -20 {
                entity.dead = true
                entity.node.removeFromParent()
            }
        }
        entities.removeAll { $0.dead }

        for pebble in pebbles {
            pebble.position.x -= dx
            if pebble.position.x < -10 { pebble.position.x += size.width + 20 }
        }
        for cloud in clouds {
            cloud.position.x -= dx * 0.15
            if cloud.frame.maxX < 0 { cloud.position.x += size.width + cloud.size.width + 40 }
        }
    }

    private func checkCollisions() {
        let box = dino.frame.insetBy(dx: dino.size.width * 0.22, dy: dino.size.height * 0.12)
        for entity in entities where !entity.dead {
            let frame = entity.node.frame
            let hitBox = frame.insetBy(dx: frame.width * 0.15, dy: frame.height * 0.1)
            guard box.intersects(hitBox) else { continue }
            switch entity.kind {
            case .orb: collect(entity)
            case .cactus, .bird: handleHit(entity)
            }
            if state != .running { return }
        }
        entities.removeAll { $0.dead }
    }

    private func collect(_ orb: Entity) {
        orb.dead = true
        orbsCollected += 1
        lightHaptic.impactOccurred(intensity: 0.3)
        orb.node.removeAllActions()
        orb.node.run(.sequence([
            .group([.scale(to: 1.8, duration: 0.15), .fadeOut(withDuration: 0.15)]),
            .removeFromParent(),
        ]))
    }

    private func handleHit(_ obstacle: Entity) {
        guard clock >= invincibleUntil else { return }

        if config.species.ability == .smash, obstacle.kind == .cactus, clock >= smashReadyAt {
            smashReadyAt = clock + Tune.smashCooldown
            // Take the whole cactus group out, not just the first one.
            let reach = obstacle.node.frame.maxX + 80
            for other in entities where other.kind == .cactus && !other.dead && !other.passed && other.node.frame.minX < reach {
                other.dead = true
                cactiPassed += 1
                burst(at: other.node.frame)
                other.node.removeFromParent()
            }
            mediumHaptic.impactOccurred()
            return
        }

        lives -= 1
        if lives > 0 {
            invincibleUntil = clock + Tune.invincibleTime
            mediumHaptic.impactOccurred()
            return
        }
        gameOver()
    }

    private func burst(at frame: CGRect) {
        for _ in 0..<8 {
            let bit = SKSpriteNode(color: Palette.cactus, size: CGSize(width: Tune.pixel * 2, height: Tune.pixel * 2))
            bit.position = CGPoint(x: frame.midX, y: frame.midY)
            bit.zPosition = 6
            addChild(bit)
            bit.run(.sequence([
                .group([
                    .moveBy(x: CGFloat.random(in: -60...60), y: CGFloat.random(in: 20...90), duration: 0.35),
                    .fadeOut(withDuration: 0.35),
                ]),
                .removeFromParent(),
            ]))
        }
    }

    private func gameOver() {
        state = .over
        setPose(.dead)
        dino.alpha = 1
        for entity in entities { entity.node.removeAllActions() }
        UINotificationFeedbackGenerator().notificationOccurred(.error)

        let result = RunResult(
            config: config,
            meters: meters,
            orbsCollected: orbsCollected,
            cactiPassed: cactiPassed,
            birdsPassed: birdsPassed
        )
        run(.wait(forDuration: 0.6)) { [weak self] in
            self?.onGameOver?(result)
        }
    }

    // MARK: - HUD

    private func updateHUD() {
        scoreLabel.text = String(format: "%05d m", meters)
        let dna = orbsCollected * RunResult.dnaPerOrb + meters / RunResult.metersPerDNA
        dnaLabel.text = "DNA +\(dna)"
        abilityLabel.text = abilityStatus()
    }

    private func abilityStatus() -> String {
        switch config.species.ability {
        case .basic: return ""
        case .doubleJump: return "NHẢY ĐÔI"
        case .glide: return "GIỮ PHẢI ĐỂ LƯỢN"
        case .armor: return "MẠNG x\(max(lives, 0))"
        case .smash:
            let wait = smashReadyAt - clock
            return wait <= 0 ? "HÚC: SẴN SÀNG" : "HÚC: \(Int(wait.rounded(.up)))s"
        }
    }

    // MARK: - Input (right half = jump, hold left half = duck / fast-fall)

    override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent?) {
        if state == .ready { start() }
        guard state == .running else { return }
        for touch in touches {
            if touch.location(in: self).x < size.width * 0.5 {
                duckTouch = ObjectIdentifier(touch)
                isDucking = true
            } else {
                jumpTouch = ObjectIdentifier(touch)
                jumpHeld = true
                jump()
            }
        }
    }

    override func touchesEnded(_ touches: Set<UITouch>, with event: UIEvent?) {
        release(touches)
    }

    override func touchesCancelled(_ touches: Set<UITouch>, with event: UIEvent?) {
        release(touches)
    }

    private func release(_ touches: Set<UITouch>) {
        for touch in touches {
            let id = ObjectIdentifier(touch)
            if id == duckTouch {
                duckTouch = nil
                isDucking = false
            }
            if id == jumpTouch {
                jumpTouch = nil
                jumpHeld = false
            }
        }
    }
}
