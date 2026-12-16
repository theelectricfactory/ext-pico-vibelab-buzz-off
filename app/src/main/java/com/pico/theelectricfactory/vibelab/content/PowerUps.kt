package com.pico.theelectricfactory.vibelab.content

import com.pico.theelectricfactory.vibelab.R
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import com.pico.spatial.core.ecs.BoundingBox
import com.pico.spatial.core.ecs.Component
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.EntityQueryCondition
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.SceneUpdateContext
import com.pico.spatial.core.ecs.System
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.tracking.hand.HandJoint
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * The power-ups: one turns up every [POWER_UP_INTERVAL_MS] while a round is in play, anywhere in the
 * ring the insects spawn in but at eye height, with a sound from where it appears; it is gone after
 * [POWER_UP_LIFETIME] seconds unless touched. Touching one — a hand actually reaching it, not a
 * ray from afar — sets off its effect, through
 * [PowerUpEffects] and [InsectFlightSystem]; the object stays where it was for [active] seconds —
 * the jar and the pot are what the insects gather around — then shrinks away.
 *
 * Models are loaded straight from `assets/`; each is a single mesh, centred, about 1.9 units across
 * its longest side at scale 1, with no animation, so every motion here is the entity's own. Their
 * fronts point along +Z, like the insects' — the fan's grille and blades sit on that side.
 *
 * @property scale uniform scale of the model.
 * @property active seconds it stays after being touched; 0 for one that goes at the touch.
 * @property wave the ring that spreads from it when touched.
 * @property sound what it sounds like while it works, looped ([PowerUpSounds]); null for silence.
 */
internal enum class PowerUpType(
    val model: String,
    val scale: Float,
    val active: Float,
    val wave: WaveLook,
    val sound: String?,
) {
    /** Every insect slows down. A ring of green smoke spreads from the candle. */
    CITRONELLA(
        model = "asset://models/CandleCitro.glb",
        scale = 0.08f,
        active = EFFECT_TIME,
        // Two pulses, a rest, two more, for as long as it burns: pairs at 0, 2.8 and 5.6 s.
        wave = WaveLook(Color4(0.45f, 1f, 0.3f, 1f), reach = 2.6f, time = 1.8f, count = 2, repeatEvery = 2.8f),
        sound = "asset://audio/citronella.wav",
    ),
    /** A gust blows every insect back to the edge of the zone. */
    FAN(
        model = "asset://models/Fan.glb",
        scale = 0.1f,
        active = FAN_ACTIVE_TIME,
        wave = WaveLook(Color4(0.7f, 0.85f, 1f, 1f), reach = 2.4f, time = 0.9f, count = 1),
        sound = "asset://audio/fan.wav",
    ),
    /** Bad bugs swarm to the jar, where one clap can get several. */
    HONEY(
        model = "asset://models/honeyPot.glb",
        scale = 0.08f,
        active = EFFECT_TIME,
        wave = WaveLook(Color4(1f, 0.65f, 0.1f, 1f), reach = 0.5f, time = 0.6f, count = 1),
        sound = "asset://audio/honey.wav",
    ),
    /** Good bugs settle on the flowers, out of the way. */
    FLOWERS(
        model = "asset://models/LavanderPot.glb",
        scale = 0.11f,
        active = EFFECT_TIME,
        wave = WaveLook(Color4(0.75f, 0.5f, 1f, 1f), reach = 0.5f, time = 0.6f, count = 1),
        sound = "asset://audio/flowers.wav",
    ),
    /**
     * The user is protected: nothing attacks, and nothing stings, while a green glow pulses at the
     * edges of their view ([ShieldGlow]). The can is used up at the tap: it starts shrinking away at
     * once. About 19 cm tall, like a real can.
     */
    SPRAY(
        model = "asset://models/BugSpray.glb",
        scale = 0.1f,
        active = 0f,
        wave = WaveLook(Color4(0.3f, 1f, 0.55f, 1f), reach = 0.6f, time = 0.6f, count = 1),
        sound = "asset://audio/spray.wav",
    ),
}

/**
 * The ring a power-up gives off when touched: its tint, how far it spreads, in meters, how long, how
 * many — and, if [repeatEvery] is set, how many seconds until it gives them off again, for as long as
 * it stays active.
 */
internal class WaveLook(
    val color: Color4,
    val reach: Float,
    val time: Float,
    val count: Int,
    val repeatEvery: Float? = null,
)

/**
 * Where a honey jar or a flower pot draws its insects: a shell from [LURE_INNER] of [radius] out to
 * [radius] around [center], so they surround it rather than fly into it.
 */
internal class Lure(val center: Vector3, val radius: Float) {
    var left = EFFECT_TIME

    fun randomPoint(): Vector3 {
        // A random direction, flattened a little so the swarm spreads around the jar more than over it.
        val direction = Vector3(randomIn(-1f, 1f), randomIn(-0.6f, 0.6f), randomIn(-1f, 1f))
        val unit = if (direction.length() > 0.01f) direction.normalize() else Vector3(1f, 0f, 0f)
        return center + unit * randomIn(radius * LURE_INNER, radius)
    }

    fun holds(point: Vector3): Boolean = Vector3.distance(point, center) <= radius + LURE_SLACK

    /** Whether an insect at [point] has got there, rather than being still on its way. */
    fun near(point: Vector3): Boolean = Vector3.distance(point, center) <= radius * LURE_NEAR
}

/**
 * What the touched power-ups are doing to the insects right now, ticked by [PowerUpSystem] and read
 * by [InsectFlightSystem]. Effects of different kinds stack; tapping one already running restarts it.
 */
internal object PowerUpEffects {
    /** How fast the insects live, 0–1: eased down to [CITRONELLA_PACE] while the citronella burns. */
    var pace = 1f
        private set

    private var slowLeft = 0f
    /** Whether the citronella is slowing the insects. */
    val slowed: Boolean
        get() = slowLeft > 0f
    /** Seconds of bug spray left. */
    var shieldLeft = 0f
        private set

    /** Whether the bug spray is protecting the user: no attacks, no stings. */
    val shielded: Boolean
        get() = shieldLeft > 0f
    /** The honey jar's draw on the bad bugs, and the flower pot's on the good ones. */
    private var honey: Lure? = null
    private var flowers: Lure? = null

    fun lureFor(type: InsectType): Lure? = if (type.good) flowers else honey

    fun slowDown() {
        slowLeft = EFFECT_TIME
    }

    fun shield() {
        shieldLeft = EFFECT_TIME
    }

    fun lure(lure: Lure, good: Boolean) {
        if (good) flowers = lure else honey = lure
    }

    fun update(dt: Float) {
        slowLeft = (slowLeft - dt).coerceAtLeast(0f)
        shieldLeft = (shieldLeft - dt).coerceAtLeast(0f)
        val target = if (slowLeft > 0f) CITRONELLA_PACE else 1f
        pace += (target - pace) * (1f - exp(-PACE_EASE * dt))
        if (abs(target - pace) < 0.01f) pace = target
        honey = honey?.takeIf { it.tick(dt) }
        flowers = flowers?.takeIf { it.tick(dt) }
    }

    /** Every effect off at once: the round is over, or a new Stage opens. */
    fun reset() {
        pace = 1f
        slowLeft = 0f
        shieldLeft = 0f
        honey = null
        flowers = null
    }

    /** Counts [this] lure down; false once it has run out. */
    private fun Lure.tick(dt: Float): Boolean {
        left -= dt
        return left > 0f
    }
}

/**
 * Brings out a power-up every [POWER_UP_INTERVAL_MS] while a round is in play, never the same kind
 * twice running. At random, except for one a mission cannot be done without ([Progress.powerUpsNeeded]): if
 * none of the last [POWER_UPS_WITHOUT_NEEDED] was it, the next is — about once a minute. Like [runInsectSpawner], it runs until the calling coroutine is cancelled — when the
 * round ends — so the first of each round comes [POWER_UP_INTERVAL_MS] into it.
 */
internal suspend fun runPowerUpSpawner(parent: Entity) {
    // The tutorial brings its own candle; the first power-up comes POWER_UP_INTERVAL_MS after it.
    Tutorial.awaitDone()
    val recent = ArrayDeque<PowerUpType>()
    while (true) {
        gameDelay(POWER_UP_INTERVAL_MS)
        if (Game.phase != GamePhase.PLAYING) continue
        val overdue =
            if (recent.size < POWER_UPS_WITHOUT_NEEDED) null else Progress.powerUpsNeeded.firstOrNull { it !in recent }
        val type = POWER_UP_ONLY ?: overdue ?: PowerUpType.entries.filter { it != recent.lastOrNull() }.random()
        recent += type
        if (recent.size > POWER_UPS_WITHOUT_NEEDED) recent.removeFirst()
        // Anywhere around the user the insects may spawn, in every direction, but just below eye level —
        // and in the user's room, where they can see and reach it.
        val head = userHeadPosition()
        val spot =
            Room.pick(parent, head) {
                AroundUser.spawnPoint().let { Vector3(it.x, head.y - POWER_UP_BELOW_EYES, it.z) }
            }
        spawnPowerUp(parent, type, spot)
    }
}

/**
 * Loads a power-up of [type] under [parent] at [position], its front turned to the user and almost
 * invisible, with the arrival sound from there; [PowerUpSystem] scales it in, floats it and watches
 * for a touch, for [POWER_UP_LIFETIME] seconds. Over the first [POWER_UP_PROMPT_COUNT] of a session, the
 * "Power Up!" bubble pops in too. The tutorial's [holds] the round instead, until it is touched.
 */
internal suspend fun spawnPowerUp(
    parent: Entity,
    type: PowerUpType,
    position: Vector3,
    holds: Boolean = false,
) {
    val entity = Entity.loadSuspend(type.model)
    // The round can end while the model loads.
    if (Game.phase != GamePhase.PLAYING) {
        entity.destroy()
        return
    }
    // Faces the user as it appears, and keeps that heading after: it does not turn to follow them.
    val yaw = yawToHead(position)
    entity.components[TransformComponent::class.java]?.apply {
        setPosition(position)
        setScaleVector(Vector3(type.scale * SPAWN_START_SCALE))
        setEulerAngles(EulerAngles(0f, yaw, 0f))
    }
    parent.addChild(entity)
    // Its model's own box, for [PowerUpSystem] to tell when a hand reaches into it.
    val bounds = entity.getVisualBounds(relativeTo = entity, recursive = true)
    entity.components[PowerUpComponent::class.java] = PowerUpComponent(type, position, yaw, bounds)
    GameAudio.powerUpAppeared(position)
    PowerUpPrompt.offer(entity, position)
    // Not if the tutorial was skipped while the model loaded.
    val held = holds && Tutorial.running
    if (held) Game.holdFor(entity)
}

/** Every power-up goes at once, touched or not, and the bubble with them: the round is over. */
internal fun clearPowerUps(parent: Entity) {
    PowerUpPrompt.withdraw()
    PowerUpInput.sounds?.silence()
    parent.getChildren().filter { it.components.has(PowerUpComponent::class.java) }.forEach { it.destroy() }
}

/** A power-up's life, in order. */
internal enum class PowerUpStage {
    /** Popping in. It can already be touched. */
    ARRIVING,
    /** Floating, waiting to be touched. */
    WAITING,
    /** Touched: its effect is on, and it stays put for [PowerUpType.active]. */
    ACTIVE,
    /** Shrinking away, touched or not. */
    LEAVING,
}

/**
 * Marks a power-up and holds its state. [home] is where it floats about, [yaw] the heading it
 * appeared with, facing the user, that it sways about, and [bounds] its model's box in its own space.
 */
internal class PowerUpComponent(
    val type: PowerUpType,
    val home: Vector3,
    val yaw: Float,
    val bounds: BoundingBox,
) : Component() {
    var stage = PowerUpStage.ARRIVING
    /** Seconds since it appeared, for the float; and since the current stage began. */
    var elapsed = 0f
    var stageTime = 0f
    /** The size, as a fraction of full, it starts shrinking from. */
    var leavingFrom = 1f
    /** While active, seconds into the stage at which its rings are next given off again. */
    var nextWaves = 0f
    /** Desynchronises the float, as [FlightComponent.phase] does for insects. */
    val phase = Random.nextFloat() * 10f

    fun enter(next: PowerUpStage) {
        stage = next
        stageTime = 0f
    }
}

/**
 * Runs every power-up: scales it in, floats it up and down and sways it about the heading it
 * appeared with, and takes it away when its time is up. A hand touching it — a fingertip or the palm
 * within [TOUCH_MARGIN] of its model — sets off its effect. Also ticks [PowerUpEffects], and keeps the
 * "Power Up!" bubble over its power-up.
 */
internal class PowerUpSystem : System() {
    override fun update(context: SceneUpdateContext) {
        // Its sounds go quiet while paused, or with sounds turned off; set before the pause returns.
        PowerUpInput.sounds?.applyGain()
        // Frozen while the settings or the confirm panel is up over a round: see Game.paused. Not while
        // it is frozen for one of these, which has to be seen and touched.
        if (Game.paused && Game.inputBlocked) return
        val dt = context.deltaTime
        PowerUpEffects.update(dt)
        PowerUpInput.sounds?.let { sounds ->
            sounds.update(dt)
            // The spray's sound stays with the user while the protection lasts.
            if (sounds.isPlaying(SprayShield)) {
                if (PowerUpEffects.shielded) sounds.moveTo(SprayShield, userHeadPosition()) else sounds.fadeOut(SprayShield)
            }
        }
        val hands = handPoints()
        val powerUps =
            context.scene.queryEntity(EntityQueryCondition.hasComponent(PowerUpComponent::class.java))
        val finished = mutableListOf<Entity>()
        for (entity in powerUps) {
            val power = entity.components[PowerUpComponent::class.java] ?: continue
            val transform = entity.components[TransformComponent::class.java] ?: continue
            power.elapsed += dt
            power.stageTime += dt

            when (power.stage) {
                PowerUpStage.ARRIVING,
                PowerUpStage.WAITING -> {
                    if (Game.phase != GamePhase.PLAYING) {
                        leave(entity, power)
                    } else if (touched(entity, power, transform, hands)) {
                        activate(context, entity, power)
                    } else if (power.elapsed >= POWER_UP_LIFETIME && !Game.holdsFor(entity)) {
                        leave(entity, power)
                    } else if (power.stage == PowerUpStage.ARRIVING && power.stageTime >= POWER_UP_GROW_TIME) {
                        power.enter(PowerUpStage.WAITING)
                    }
                }
                PowerUpStage.ACTIVE ->
                    if (power.stageTime >= power.type.active) {
                        leave(entity, power)
                    } else {
                        repeatWaves(power)
                    }
                PowerUpStage.LEAVING -> if (power.stageTime >= POWER_UP_SHRINK_TIME) finished += entity
            }
            place(power, transform)
            if (PowerUpPrompt.isOver(entity)) PowerUpPrompt.follow(transform.position)
        }
        // Destroyed after the query loop, not while iterating it.
        for (entity in finished) entity.destroy()
    }

    private fun leave(entity: Entity, power: PowerUpComponent) {
        // Its effect is over with it — all but the spray's, which carries on around the user.
        PowerUpInput.sounds?.fadeOut(entity)
        power.leavingFrom = sizeOf(power)
        power.enter(PowerUpStage.LEAVING)
        PowerUpPrompt.withdraw(from = entity)
    }

    /** Where each tracked hand's fingertips and palm are this frame, in Stage coordinates. */
    private fun handPoints(): List<Vector3> {
        val hands = HandInput.provider?.latestData ?: return emptyList()
        return listOfNotNull(hands.left, hands.right).flatMap { hand ->
            TOUCH_JOINTS.mapNotNull { hand.get(it)?.position }
        }
    }

    /**
     * Whether any of [hands] is inside the power-up's model box, or within [TOUCH_MARGIN] of it. Each
     * point is brought into the power-up's own space, so the float, the sway and the scale all count.
     */
    private fun touched(entity: Entity, power: PowerUpComponent, transform: TransformComponent, hands: List<Vector3>): Boolean {
        val box = power.bounds
        if (box.isEmpty()) return false
        val scale = transform.scaleVector.x
        val lo = box.min
        val hi = box.max
        return hands.any { at ->
            val p = entity.convertPositionFrom(at, null)
            val outside =
                Vector3(
                    max(max(lo.x - p.x, p.x - hi.x), 0f),
                    max(max(lo.y - p.y, p.y - hi.y), 0f),
                    max(max(lo.z - p.z, p.z - hi.z), 0f),
                )
            outside.length() * scale <= TOUCH_MARGIN
        }
    }

    /** A power-up whose rings repeat gives them off again each [WaveLook.repeatEvery] while it works. */
    private fun repeatWaves(power: PowerUpComponent) {
        val look = power.type.wave
        val every = look.repeatEvery ?: return
        if (power.stageTime < power.nextWaves) return
        power.nextWaves += every
        // The next round would not finish spreading before the power-up goes: leave it out.
        if (power.stageTime + (look.count - 1) * WAVE_STAGGER + look.time > power.type.active) return
        PowerUpInput.waves?.spread(power.home, look)
    }

    /** Touched: the sound, the ring, and the effect, all from where it floats. */
    private fun activate(context: SceneUpdateContext, entity: Entity, power: PowerUpComponent) {
        val type = power.type
        // First of all: what follows sounds and counts only in a round that is going.
        if (Game.holdsFor(entity)) Game.letGo()
        power.enter(PowerUpStage.ACTIVE)
        // The first rings go now, below; any repeat follows from here.
        power.nextWaves = type.wave.repeatEvery ?: 0f
        PowerUpPrompt.withdraw(from = entity)
        GameAudio.powerUpActivated()
        Progress.powerUpUsed(type)
        PowerUpInput.waves?.spread(power.home, type.wave)
        // Its sound for as long as it works: from the object, or — the spray — from the user.
        if (type == PowerUpType.SPRAY) {
            type.sound?.let { PowerUpInput.sounds?.start(SprayShield, userHeadPosition(), it) }
        } else {
            type.sound?.let { PowerUpInput.sounds?.start(entity, power.home, it) }
        }
        when (type) {
            PowerUpType.CITRONELLA -> PowerUpEffects.slowDown()
            PowerUpType.FAN ->
                context.scene
                    .queryEntity(EntityQueryCondition.hasComponent(FlightComponent::class.java))
                    .forEach { insect ->
                        val position = insect.components[TransformComponent::class.java]?.position ?: return@forEach
                        insect.components[FlightComponent::class.java]?.blowAway(position, fan = power.home, space = insect.getParent())
                    }
            PowerUpType.HONEY -> PowerUpEffects.lure(Lure(power.home, HONEY_LURE_RADIUS), good = false)
            PowerUpType.FLOWERS -> {
                // Around the flowers, at the top of the pot, rather than the pot itself.
                val flowers = power.home + Vector3(0f, MODEL_HALF_HEIGHT * type.scale * FLOWERS_HEIGHT, 0f)
                PowerUpEffects.lure(Lure(flowers, FLOWERS_LURE_RADIUS), good = true)
            }
            PowerUpType.SPRAY -> {
                PowerUpEffects.shield()
                // An attack already under way is called off too.
                context.scene
                    .queryEntity(EntityQueryCondition.hasComponent(FlightComponent::class.java))
                    .forEach { it.components[FlightComponent::class.java]?.callOffStrike() }
            }
        }
    }

    /** The float, the sway toward the user, and the size for its stage. */
    private fun place(power: PowerUpComponent, transform: TransformComponent) {
        val t = power.elapsed + power.phase
        val bob = sin(t * 2f * PI.toFloat() * FLOAT_HZ) * FLOAT_HEIGHT
        transform.position = power.home + Vector3(0f, bob, 0f)
        var yaw = power.yaw + sin(t * 2f * PI.toFloat() * SWAY_HZ) * SWAY
        if (power.type == PowerUpType.FAN && power.stage == PowerUpStage.ACTIVE) {
            // The fan judders as it blows, dying down with the gust.
            val left = (1f - power.stageTime / power.type.active).coerceAtLeast(0f)
            yaw += sin(power.stageTime * 2f * PI.toFloat() * FAN_SHAKE_HZ) * FAN_SHAKE * left
        }
        transform.eulerAngles = EulerAngles(0f, yaw, 0f)
        transform.scaleVector = Vector3(power.type.scale * sizeOf(power).coerceAtLeast(SPAWN_START_SCALE))
    }

    /** The size for the current stage, as a fraction of full. */
    private fun sizeOf(power: PowerUpComponent): Float {
        val t = power.stageTime
        return when (power.stage) {
            PowerUpStage.ARRIVING -> easeOutBack((t / POWER_UP_GROW_TIME).coerceAtMost(1f))
            PowerUpStage.WAITING -> 1f
            PowerUpStage.ACTIVE -> 1f + GRAB_PUNCH * sin(PI.toFloat() * (t / GRAB_PUNCH_TIME).coerceAtMost(1f))
            PowerUpStage.LEAVING -> {
                val k = (t / POWER_UP_SHRINK_TIME).coerceAtMost(1f)
                power.leavingFrom * (1f - k * k)
            }
        }
    }

    /** 0 → 1, overshooting past 1 near the end before settling; as the insects' scale-in. */
    private fun easeOutBack(t: Float): Float {
        val c1 = GROW_OVERSHOOT
        val c3 = c1 + 1f
        return 1f + c3 * (t - 1f).pow(3) + c1 * (t - 1f).pow(2)
    }
}

/** The yaw that turns an entity at [position] — its front along +Z — toward the user's head. */
private fun yawToHead(position: Vector3): Float {
    val head = userHeadPosition()
    return Math.toDegrees(atan2(head.x - position.x, head.z - position.z).toDouble()).toFloat()
}

/** The `AttachmentPanel` id of the "Power Up!" bubble. */
internal const val POWER_UP_PROMPT_ID = "power_up_prompt"

/** The power-up bubble. Content only — the look is `PowerUpBubble`. */
@Composable
internal fun PowerUpPromptPanel() {
    PowerUpBubble(title = tr(R.string.power_up_title), hint = tr(R.string.power_up_hint))
}

/**
 * The "Power Up!" bubble, like the intro's "Clap it!": it pops in over each of the first
 * [POWER_UP_PROMPT_COUNT] power-ups to turn up since the Stage opened, touched or not, follows it as
 * it floats, facing the user, and pops out once it is touched or gone. One bubble serves, as
 * power-ups come one at a time.
 */
internal object PowerUpPrompt {
    /** The bubble's panel entity, hidden until needed; set by the Stage. */
    private var panel: Entity? = null
    /** The power-up it is over now, if any. */
    private var owner: Entity? = null
    /** How many power-ups it has popped in over since the Stage opened. */
    private var shown = 0

    /** A new Stage: the bubble is [bubble], hidden, and has yet to show. */
    fun attach(bubble: Entity?) {
        panel = bubble?.also { it.enabled = false }
        owner = null
        shown = 0
    }

    /** A power-up turned up at [position]: the bubble pops in over it, if it has not shown enough yet. */
    fun offer(powerUp: Entity, position: Vector3) {
        val bubble = panel ?: return
        if (shown >= POWER_UP_PROMPT_COUNT) return
        shown++
        owner = powerUp
        place(bubble, position)
        bubble.popIn()
    }

    fun isOver(powerUp: Entity): Boolean = owner === powerUp

    /** Keeps the bubble above its power-up, now at [position], facing the user. */
    fun follow(position: Vector3) {
        panel?.let { place(it, position) }
    }

    /** The bubble pops out — from [from] only, or from whichever power-up it is over. */
    fun withdraw(from: Entity? = null) {
        if (from != null && owner !== from) return
        owner = null
        panel?.popOut()
    }

    private fun place(bubble: Entity, position: Vector3) {
        val transform = bubble.components[TransformComponent::class.java] ?: return
        transform.position = position + Vector3(0f, POWER_UP_PROMPT_ABOVE, 0f)
        faceHead(bubble, transform)
    }
}

/** Owns the spray's sound, which belongs to the protection around the user rather than to the can. */
private object SprayShield

/** The ring spreader and the power-ups' sounds in play, for [PowerUpSystem]; set by the Stage while it runs. */
internal object PowerUpInput {
    @Volatile var waves: RingWaves? = null
    @Volatile var sounds: PowerUpSounds? = null
}

/**
 * The rings a touched power-up gives off: flat discs of soft, wispy light, lying level, that spread
 * out from it and fade — the citronella's green smoke, the fan's gust. Additive, like [Halo], since
 * headsets have no bloom; one white texture and mesh serve every ring, tinted by its own material.
 *
 * Built on the main thread under the insects' parent; call [release] when the Stage goes away.
 */
internal class RingWaves(private val parent: Entity, bitmap: Bitmap = bitmap()) {
    // Global, so they outlive each ring: a resource that is not is released along with the first
    // material or entity that used it, and the next ring would find it closed.
    private val texture = TextureResource(bitmap).apply { toGlobal() }
    private val mesh = MeshResource.createPlane(1f, 1f).apply { toGlobal() }
    private val live = mutableListOf<Entity>()

    /** [look]'s rings from [center], one after another. */
    fun spread(center: Vector3, look: WaveLook) {
        repeat(look.count) { i ->
            val material =
                UnlitMaterial.create(BlendingMode.ADD).apply {
                    setBaseColorTexture(texture)
                    setBaseColor(look.color)
                    setOpacity(0f)
                    setCullingMode(MaterialCullingMode.NONE)
                    setDepthWrite(false)
                }
            val ring = ModelEntity(mesh, material)
            ring.components[TransformComponent::class.java]?.apply {
                setPosition(center)
                setScaleVector(Vector3(SPAWN_START_SCALE))
                // The plane faces +Z; tipped over, it lies level.
                setEulerAngles(EulerAngles(90f, 0f, 0f))
            }
            ring.components[RingWaveComponent::class.java] =
                RingWaveComponent(material, look.reach, look.time, delay = i * WAVE_STAGGER)
            parent.addChild(ring)
            live += ring
        }
    }

    /** A ring that has spread all the way: gone, and its material closed. */
    fun finish(ring: Entity) {
        live -= ring
        ring.components[RingWaveComponent::class.java]?.material?.close()
        ring.destroy()
    }

    fun release() {
        live.toList().forEach(::finish)
        mesh.close()
        texture.close()
    }

    // Pure: no state, so it may run on any thread, ahead of the class itself.
    companion object {
        /**
         * A ring: bright around [WAVE_RING_AT] of the radius, fading softly to either side and faintly
         * filled within, broken into uneven wisps around its length so it reads as smoke, not a hoop.
         */
        fun bitmap(): Bitmap {
            val size = WAVE_TEXTURE_SIZE
            val pixels = IntArray(size * size)
            val half = (size - 1) / 2f
            for (y in 0 until size) {
                for (x in 0 until size) {
                    val dx = (x - half) / half
                    val dy = (y - half) / half
                    val r = sqrt(dx * dx + dy * dy)
                    val angle = atan2(dy, dx)
                    val band = exp(-((r - WAVE_RING_AT) / WAVE_RING_WIDTH).pow(2))
                    val fill = if (r < WAVE_RING_AT) WAVE_FILL * r / WAVE_RING_AT else 0f
                    val wisps = 0.65f + 0.35f * sin(angle * 7f + r * 9f) * sin(angle * 3f - r * 5f + 1f)
                    val v = ((band + fill) * wisps).coerceIn(0f, 1f) * if (r <= 1f) 1f else 0f
                    val c = (v * 255).toInt()
                    pixels[y * size + x] = (c shl 24) or (c shl 16) or (c shl 8) or c
                }
            }
            return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
        }
    }
}

/** A spreading ring: [reach] meters out over [time] seconds, starting [delay] seconds late. */
internal class RingWaveComponent(
    val material: UnlitMaterial,
    val reach: Float,
    val time: Float,
    val delay: Float,
) : Component() {
    var elapsed = 0f
}

/** Spreads every ring out and fades it, quick at first and slowing; gone once it has spread. */
internal class RingWaveSystem : System() {
    override fun update(context: SceneUpdateContext) {
        val waves = PowerUpInput.waves ?: return
        val rings = context.scene.queryEntity(EntityQueryCondition.hasComponent(RingWaveComponent::class.java))
        val finished = mutableListOf<Entity>()
        for (ring in rings) {
            val wave = ring.components[RingWaveComponent::class.java] ?: continue
            val transform = ring.components[TransformComponent::class.java] ?: continue
            wave.elapsed += context.deltaTime
            val t = ((wave.elapsed - wave.delay) / wave.time).coerceAtMost(1f)
            if (t < 0f) continue
            val spread = 1f - (1f - t) * (1f - t)
            // Diameter: the plane is 1 m across.
            transform.scaleVector = Vector3((2f * wave.reach * spread).coerceAtLeast(SPAWN_START_SCALE))
            val fadeIn = (t / WAVE_FADE_IN).coerceAtMost(1f)
            wave.material.setOpacity(fadeIn * (1f - t).pow(1.5f))
            if (t >= 1f) finished += ring
        }
        for (ring in finished) waves.finish(ring)
    }
}

private fun randomIn(min: Float, max: Float): Float = Random.nextFloat() * (max - min) + min

/** For testing one kind: every power-up is this one. Null for all of them, at random. */
private val POWER_UP_ONLY: PowerUpType? = null

/** Seconds between power-ups, and how long one waits to be touched. */
private const val POWER_UP_INTERVAL_MS = 15_000L
/** How many can come in a row without the one a mission needs. */
private const val POWER_UPS_WITHOUT_NEEDED = 3
private const val POWER_UP_LIFETIME = 5f
/**
 * How far below the user's eyes a power-up turns up, in meters: just under the line of sight, where it
 * is seen and reached — whether they stand or sit.
 */
private const val POWER_UP_BELOW_EYES = 0.2f
/** Seconds the citronella, the honey and the flowers each last. */
private const val EFFECT_TIME = 8f
/** Seconds the fan stays after its gust. */
private const val FAN_ACTIVE_TIME = 1.5f

/** How slow the insects get under the citronella, and how quickly the change eases in and out, per second. */
private const val CITRONELLA_PACE = 0.35f
private const val PACE_EASE = 4f

/** The swarm around the honey jar: about the clap's reach, so one clap gets several. */
private const val HONEY_LURE_RADIUS = 0.2f
/** Around the flowers: a little wider, the good bugs idling there rather than swarming. */
private const val FLOWERS_LURE_RADIUS = 0.22f
/** The models' half height at scale 1, and where the flowers sit up the pot, as a fraction of it. */
private const val MODEL_HALF_HEIGHT = 0.95f
private const val FLOWERS_HEIGHT = 0.7f
/** The innermost a lured insect aims, as a fraction of the radius, and how far past it a waypoint still counts. */
private const val LURE_INNER = 0.55f
private const val LURE_SLACK = 0.05f
/** Within this many times the lure's radius an insect counts as there. */
private const val LURE_NEAR = 1.5f

/** The hand joints that set a power-up off when they reach it: the palm and every fingertip. */
private val TOUCH_JOINTS =
    listOf(
        HandJoint.Index.PALM,
        HandJoint.Index.THUMB_TIP,
        HandJoint.Index.INDEX_TIP,
        HandJoint.Index.MIDDLE_TIP,
        HandJoint.Index.RING_TIP,
        HandJoint.Index.LITTLE_TIP,
    )

/** How close to the model's box a joint must come to count as touching it, in meters: tracking is a little loose. */
private const val TOUCH_MARGIN = 0.02f

/** How many power-ups, the first of each session, get the "Power Up!" bubble. */
private const val POWER_UP_PROMPT_COUNT = 3

/** How far above the power-up's centre the bubble's centre hovers, in meters: clear of the model. */
private const val POWER_UP_PROMPT_ABOVE = 0.3f

/** The float: up and down by this many meters, this often; and the sway, in degrees. */
private const val FLOAT_HEIGHT = 0.025f
private const val FLOAT_HZ = 0.5f
private const val SWAY = 15f
private const val SWAY_HZ = 0.25f

/** The pop in, the swell when touched, the shrink away, in seconds and fractions of full size. */
private const val POWER_UP_GROW_TIME = 0.45f
private const val GROW_OVERSHOOT = 1.7f
private const val GRAB_PUNCH = 0.3f
private const val GRAB_PUNCH_TIME = 0.35f
private const val POWER_UP_SHRINK_TIME = 0.35f
/** The fan's judder while it blows, in degrees, and how fast. */
private const val FAN_SHAKE = 12f
private const val FAN_SHAKE_HZ = 9f

/** The rings: seconds between one and the next, the share of its time spent fading in, and the texture. */
private const val WAVE_STAGGER = 0.35f
private const val WAVE_FADE_IN = 0.1f
private const val WAVE_RING_AT = 0.8f
private const val WAVE_RING_WIDTH = 0.12f
private const val WAVE_FILL = 0.15f
private const val WAVE_TEXTURE_SIZE = 256
