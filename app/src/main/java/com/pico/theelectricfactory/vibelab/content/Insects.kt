package com.pico.theelectricfactory.vibelab.content

import android.util.Log
import com.pico.spatial.tracking.hand.HandJoint
import com.pico.spatial.core.ecs.Component
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.EntityQueryCondition
import com.pico.spatial.core.ecs.SceneUpdateContext
import com.pico.spatial.core.ecs.System
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.animation.AnimationPlaybackController
import com.pico.spatial.core.ecs.resource.AnimationResource
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

private const val TAG = "Insects"

/** Every model must carry these two clips. Clips from `getAnimationResources()` loop by default. */
private const val IDLE_CLIP = "Idle"
private const val SQUASH_CLIP = "Squash"

/**
 * The insects in the game: what each one is worth when squashed, how it flies, and its model.
 *
 * Types without a model of their own use the mosquito's; a type with several picks one at
 * random for each insect. Models are loaded straight from
 * `assets/`, not from the Editor bundle, so `Idle` and `Squash` stay separate clips; every model's
 * head must point along +Z. At scale 1 the mosquito and wasp models are about 15–18 cm long.
 */
internal enum class InsectType(
    val points: Int,
    /** The most of this type alive at once; see `runInsectSpawner`. */
    val maxAlive: Int,
    val flight: FlightStyle,
    /** Uniform scale of the model; every squash and scale-in works from it. */
    val scale: Float,
    /** Its models: one of them, at random, for each insect of the type. */
    val models: List<String> = listOf("asset://models/Mosquito.glb"),
) {
    FLY(
        points = 10,
        maxAlive = 5,
        flight = FlightStyle.Buzz(cruiseSpeed = 0.1f, steering = 2.0f, wobbleSpeed = 0.06f),
        scale = 0.25f,
        models = listOf("asset://models/Fly.glb"),
    ),
    MOSQUITO(
        points = 20,
        maxAlive = 10,
        // Patrols with its old buzz values, and stings for half a life.
        flight =
            FlightStyle.Strike(
                patrolSpeed = 0.3f,
                patrolSteering = 2.5f,
                patrolWobble = 0.08f,
                // Rises and dips as it patrols, rather than cruising level.
                patrolBob = 0.12f,
                approachSpeed = 0.6f,
                lungeSpeed = 1.6f,
                sting = 0.5f,
            ),
        scale = 0.15f,
    ),
    WASP(
        points = 40,
        maxAlive = 5,
        flight =
            FlightStyle.Strike(
                patrolSpeed = 1.0f,
                patrolSteering = 2.5f,
                patrolWobble = 0.07f,
                // Faster than its patrol, so it does not slow down as it comes for the user.
                approachSpeed = 1.3f,
                // Weaves wider and quicker in front of the face than the mosquito: harder to clap.
                tauntAgility = 1.6f,
                lungeSpeed = 2.0f,
                sting = 1f,
            ),
        scale = 0.3f,
        models = listOf("asset://models/Wasp.glb"),
    ),
    BUTTERFLY(
        points = -70,
        maxAlive = 2,
        flight = FlightStyle.Flutter,
        scale = 0.6f,
        // Four looks, one at random each time.
        models = (1..4).map { "asset://models/Butterfly$it.glb" },
    ),
    // A trap, like the butterfly: squashing it costs points.
    LADYBUG(
        points = -50,
        maxAlive = 5,
        flight = FlightStyle.Bumble,
        scale = 0.3f,
        models = listOf("asset://models/Ladybug.glb"),
    ),
    ;

    /** The ones squashing costs points for — the butterfly and the ladybug — the flower pot's guests. */
    val good: Boolean
        get() = points < 0
}

/** How a type moves through its flight zone. Every style is driven by [InsectFlightSystem]. */
internal sealed interface FlightStyle {
    /**
     * Steers toward a random waypoint, picks a new one on arrival, and layers a fast irregular wobble
     * on top so the path reads as buzzing rather than gliding.
     *
     * @property cruiseSpeed meters per second along the path.
     * @property steering how fast the velocity turns toward the waypoint, per second; lower makes
     *   wider arcs.
     * @property wobbleSpeed peak speed of the buzzing wobble, in meters per second.
     */
    data class Buzz(val cruiseSpeed: Float, val steering: Float, val wobbleSpeed: Float) : FlightStyle

    /**
     * Patrols around the user, and when [StrikeToken] picks it attacks: flies round to hover in front of their
     * face, taunts there, draws back trembling, then lunges through their eyes. A lunge that passes
     * within [STING_RADIUS] of the head stings, costing [sting] lives; a user who moves out of the
     * way is spared. See [StrikeStage]. Only one insect attacks at a time; see [StrikeToken].
     *
     * @property patrolSpeed meters per second between attacks; the striker's `cruiseSpeed`.
     * @property patrolSteering how fast the patrol turns; lower makes longer, wider sweeps.
     * @property patrolWobble peak speed of the patrol's jitter, in meters per second.
     * @property patrolBob how far it rises and dips as it patrols, in meters either way, on two
     *   rhythms at once around [PATROL_BOB_HZ]; 0 to fly level.
     * @property approachSpeed meters per second flying round to hover in front of the user's face.
     * @property tauntAgility how hard it is to catch while taunting: scales how far it weaves side to
     *   side and bobs, how fast the rhythm runs, and how quickly it can follow it. 1 for the base.
     * @property lungeSpeed meters per second through the user's eyes; faster keeps the
     *   too-close-to-focus moment shorter.
     * @property sting lives a sting costs.
     */
    data class Strike(
        val patrolSpeed: Float,
        val patrolSteering: Float,
        val patrolWobble: Float,
        val approachSpeed: Float,
        val lungeSpeed: Float,
        val sting: Float,
        val tauntAgility: Float = 1f,
        val patrolBob: Float = 0f,
    ) : FlightStyle

    /**
     * Flits erratically: every so often it breaks to a new nearby point, bouncing unevenly with its
     * wingbeats, and now and then stops flapping to glide, sinking a little. Stays level.
     */
    data object Flutter : FlightStyle

    /**
     * A beetle's heavy, clumsy flight: slow and in wide curves, rocking side to side as it goes and
     * bobbing on a slow beat, and every few seconds stalling — it brakes, hangs there sinking a
     * little, then lumbers off another way. The only style that banks.
     */
    data object Bumble : FlightStyle
}

/**
 * Where an insect may fly, in Stage meters: origin on the floor at the user's starting point, +Y up.
 */
internal interface FlightZone {
    /** The lowest and highest an insect may fly. */
    val floor: Float
    val ceiling: Float

    /** A fresh waypoint, or spawn point, inside the zone. */
    fun randomPoint(): Vector3

    /** The hard limits, applied to every step of flight. */
    fun clamp(point: Vector3): Vector3

    /** Whether [point] is still in the zone — a zone that moves can leave an old waypoint behind. */
    fun contains(point: Vector3): Boolean

    /** Only the height limits: for a wasp's lunge, which has to pass through the user's personal space. */
    fun clampHeight(point: Vector3): Vector3 = Vector3(point.x, point.y.coerceIn(floor, ceiling), point.z)
}

/** A fixed box: the intro fly's corner, for instance. */
internal class BoxZone(val min: Vector3, val max: Vector3) : FlightZone {
    val center: Vector3
        get() = Vector3.lerp(min, max, 0.5f)

    override val floor: Float
        get() = min.y

    override val ceiling: Float
        get() = max.y

    override fun randomPoint(): Vector3 =
        Vector3(randomIn(min.x, max.x), randomIn(min.y, max.y), randomIn(min.z, max.z))

    override fun clamp(point: Vector3): Vector3 =
        Vector3(
            point.x.coerceIn(min.x, max.x),
            point.y.coerceIn(min.y, max.y),
            point.z.coerceIn(min.z, max.z),
        )

    override fun contains(point: Vector3): Boolean = clamp(point) == point
}

/**
 * The game's zone: a ring around wherever the user is now, in every direction, from
 * [AROUND_USER_INNER_RADIUS] to [AROUND_USER_RADIUS] out, and around the user's own height — from
 * [FLIGHT_BELOW_EYES] under their eyes to [FLIGHT_ABOVE_EYES] over them — wherever their head is: it
 * goes down with them if they sit or crouch.
 *
 * It follows the user's head as they move. Insects are never yanked along: the band of height is
 * where their waypoints are drawn, not a hard limit, so one outside it — new, low down or up high
 * ([spawnPoint]), or left behind as the user stood up — flies into it rather than jumping. The hard
 * limits are only [FLIGHT_LOWEST]–[FLIGHT_HIGHEST] and a small personal space they are pushed out of.
 * A waypoint the user has moved away from stops counting as inside, so the insects drift after them.
 *
 * PICO OS does not expose the user's play area or boundary to apps, so this is the app's own zone,
 * sized to the ~2 m around the user a game like this can expect. It is the one place to tighten
 * later against the real room (walls, furniture) via plane detection.
 */
internal object AroundUser : FlightZone {
    /** The band's bottom and top now, from the head, never past the hard limits. */
    override val floor: Float
        get() = (userHeadPosition().y - FLIGHT_BELOW_EYES).coerceIn(FLIGHT_LOWEST, FLIGHT_HIGHEST)

    override val ceiling: Float
        get() = (userHeadPosition().y + FLIGHT_ABOVE_EYES).coerceIn(FLIGHT_LOWEST, FLIGHT_HIGHEST)

    /** Where the user stands now, on the floor. */
    private fun center(): Vector3 = userHeadPosition().let { Vector3(it.x, 0f, it.z) }

    /** A point [inner]–[outer] out from the user, in every direction, uniform over the ring's area. */
    private fun around(inner: Float, outer: Float, y: Float): Vector3 {
        val center = center()
        val angle = Random.nextFloat() * 2f * PI.toFloat()
        // Uniform over the ring's area, so the far side is not left sparse.
        val radius = sqrt(randomIn(inner * inner, outer * outer))
        return Vector3(center.x + radius * cos(angle), y, center.z + radius * sin(angle))
    }

    override fun randomPoint(): Vector3 = around(AROUND_USER_INNER_RADIUS, AROUND_USER_RADIUS, randomIn(floor, ceiling))

    /**
     * Where a new insect turns up: anywhere around the user from [SPAWN_INNER_RADIUS] to
     * [AROUND_USER_RADIUS] out, in every direction, from [SPAWN_FLOOR] above the floor to
     * [SPAWN_ABOVE_EYES] over their eyes — low down or up high, from where it flies into the band
     * around their head.
     */
    fun spawnPoint(): Vector3 {
        val top = (userHeadPosition().y + SPAWN_ABOVE_EYES).coerceIn(SPAWN_FLOOR, FLIGHT_HIGHEST)
        return around(SPAWN_INNER_RADIUS, AROUND_USER_RADIUS, randomIn(SPAWN_FLOOR, top))
    }

    override fun clamp(point: Vector3): Vector3 {
        val y = point.y.coerceIn(FLIGHT_LOWEST, FLIGHT_HIGHEST)
        val center = center()
        val dx = point.x - center.x
        val dz = point.z - center.z
        val distance = sqrt(dx * dx + dz * dz)
        if (distance >= AROUND_USER_PERSONAL_SPACE) return Vector3(point.x, y, point.z)
        // Too close to the user: push straight out to the edge of their personal space.
        val (ux, uz) = if (distance > 0f) dx / distance to dz / distance else 1f to 0f
        return Vector3(
            center.x + ux * AROUND_USER_PERSONAL_SPACE,
            y,
            center.z + uz * AROUND_USER_PERSONAL_SPACE,
        )
    }

    override fun contains(point: Vector3): Boolean {
        val center = center()
        val dx = point.x - center.x
        val dz = point.z - center.z
        return sqrt(dx * dx + dz * dz) <= AROUND_USER_RADIUS + AROUND_USER_SLACK && point.y in floor..ceiling
    }
}

/** The game's insects fly around the user; see [AroundUser]. */
internal val FLIGHT_ZONE: FlightZone = AroundUser

/**
 * Every insect carries this, flying or not: it is what the squash system looks for, and it holds the
 * clips so they can be switched and closed. [animationOwner] is the entity in the model's hierarchy
 * the clips belong to, which is not necessarily the root. [idle] is the looping `Idle` playback, so
 * the citronella can slow the wingbeat along with the flight.
 */
internal class InsectComponent(
    val type: InsectType,
    val animationOwner: Entity,
    val clips: List<AnimationResource>,
    val squashOnce: AnimationResource?,
    val idle: AnimationPlaybackController?,
) : Component() {
    /** The playback speed last given to [idle], so it is only set when the pace changes. */
    var idlePace = 1f

    fun closeClips() {
        squashOnce?.close()
        clips.forEach { it.close() }
    }
}

/**
 * Marks an insect that flies and holds its flight state. [zone] is where it may fly — [FLIGHT_ZONE]
 * for the game's insects, a smaller one for the intro fly.
 */
internal class FlightComponent(val style: FlightStyle, val zone: FlightZone = FLIGHT_ZONE) : Component() {
    var target: Vector3? = null
    var velocity = Vector3()
    var elapsed = 0f
    /** Strike only: the current stage. */
    var strikeStage = StrikeStage.PATROL
    /** Seconds left in the current stage: Strike's, Flutter's flit or glide, Bumble's flight or stall. */
    var stageLeft = randomIn(FIRST_STAGE_MIN, FIRST_STAGE_MAX)
    /** Desynchronises insects of the same type so they do not wobble in lockstep. */
    val phase = Random.nextFloat() * 100f
    /** Flutter only: whether it is gliding rather than flapping right now; timed by [stageLeft]. */
    var gliding = false
    /** A point the body should face instead of its direction of travel, or null to face where it goes. */
    var facing: Vector3? = null
    /** Strike only: whether the current lunge has already stung, so it stings at most once. */
    var stung = false
    /** Bumble only: whether it is stalled, hanging in the air, rather than flying; timed by [stageLeft]. */
    var stalled = false
    /** How far it banks side to side, in degrees; only Bumble rocks, the rest fly level. */
    var roll = 0f
    /** The desk fan's push, in meters per second, dying away; it rides it while [gustLeft] lasts. */
    var gust = Vector3()
    var gustLeft = 0f
    /** Whether it is flying to a honey jar or a flower pot rather than by its own style. */
    var lured = false
    /** When the last jar or pot that drew it went, as [elapsed]; see [gathered]. */
    var freedAt = Float.NEGATIVE_INFINITY
    /** Drawn to a jar or a pot, or so lately that it has not scattered yet. */
    val gathered: Boolean
        get() = lured || elapsed - freedAt < SCATTER_TIME
    /**
     * Strike only, while taunting: a dodge away from the user's hands — the burst it darts off with,
     * dying away fast, and how far its taunting spot is pushed back, easing back slowly — and whether
     * the next hand to come near can set one off.
     */
    var dodgeBurst = Vector3()
    var dodgeOffset = Vector3()
    var dodgeReady = true
    /** Dodges as at the hardest, whatever the round's difficulty, until this attack is over: the tutorial's attacker. */
    var evasive = false
}

/** The wasp's attack cycle, in order. */
internal enum class StrikeStage {
    /** Calm flight anywhere around the user. */
    PATROL,
    /** Flies round to hover in front of the user's face, wherever they are looking. */
    APPROACH,
    /** Hovers in front of the face, weaving and watching: in view, and the user's chance to swat it. */
    TAUNT,
    /** Draws back trembling, facing the user: the tell before the attack. */
    WINDUP,
    /** Straight through the user's eyes and out behind their head. */
    LUNGE,
    /** Brakes and hovers behind the user before patrolling again. */
    RECOVER,
}

/**
 * Decides when the next attack comes and who makes it. Strikers patrol until picked; only one
 * attacks at a time, so the user never has several in their face at once.
 *
 * Nothing attacks in a round's first [STRIKE_GRACE] seconds. After that a single countdown runs,
 * drawn afresh after every attack: [STRIKE_GAP_START_MIN]–[STRIKE_GAP_START_MAX] seconds at first,
 * narrowing to [STRIKE_GAP_END_MIN]–[STRIKE_GAP_END_MAX] over [STRIKE_RAMP_TIME]. When it runs out,
 * a random patrolling striker within [STRIKE_PICK_RADIUS] of the head attacks — or any patrolling
 * one if none is that close; with none at all the countdown is drawn again.
 *
 * The attacker holds the token until it recovers, or is squashed, and the next countdown starts
 * then. A holder that vanished some other way loses it after [STRIKE_TOKEN_TIMEOUT_MS].
 */
internal object StrikeToken {
    private var holder: FlightComponent? = null
    private var takenAt = 0L
    /** Seconds until the next attack; null while one is under way, or before the first is drawn. */
    private var countdown: Float? = null

    /** Once a frame, from [InsectFlightSystem], with every flying insect. */
    fun update(flyers: List<Entity>, dt: Float) {
        if (Game.phase != GamePhase.PLAYING) return
        // The tutorial makes its own attack; the countdown starts once it is over.
        if (Tutorial.holding) return
        // Under the bug spray nothing attacks, and the countdown waits.
        if (PowerUpEffects.shielded) return
        val now = GameTime.now()
        if (holder != null) {
            if (now - takenAt <= STRIKE_TOKEN_TIMEOUT_MS) return
            holder = null
        }
        val played = Tutorial.progressSeconds()
        if (played < STRIKE_GRACE) return

        val left = (countdown ?: nextGap(played)) - dt
        countdown = left
        if (left > 0f) return

        val (insect, attacker) = pickAttacker(flyers) ?: run {
            countdown = nextGap(played)
            return
        }
        holder = attacker
        takenAt = now
        countdown = null
        attacker.strikeStage = StrikeStage.APPROACH
        attacker.stageLeft = STRIKE_APPROACH_MAX_TIME
        Escorts.offer(insect, attacker)
    }

    /** [flight] attacks now, whatever the countdown: the tutorial's own attack. */
    fun force(flight: FlightComponent) {
        holder = flight
        takenAt = GameTime.now()
        countdown = null
        flight.strikeStage = StrikeStage.APPROACH
        flight.stageLeft = STRIKE_APPROACH_MAX_TIME
    }

    /** The attacker is done, or was squashed: the next countdown starts. */
    fun release(flight: FlightComponent) {
        if (holder === flight) holder = null
    }

    /** Whether an attack is at its last instant, drawing back or lunging: under a second. */
    val striking: Boolean
        get() = holder?.strikeStage.let { it == StrikeStage.WINDUP || it == StrikeStage.LUNGE }

    /** The game was held to show something: the next attack waits at least [STRIKE_BREATH] more seconds. */
    fun breathe() {
        countdown = countdown?.coerceAtLeast(STRIKE_BREATH)
    }

    /** Frees the token whoever holds it and starts over: a new round, or every insect is gone. */
    fun reset() {
        holder = null
        countdown = null
    }

    /** The wait before the next attack, its range narrowing as the round goes on. */
    private fun nextGap(played: Long): Float {
        val ramp = ((played - STRIKE_GRACE) / STRIKE_RAMP_TIME).coerceIn(0f, 1f)
        val min = STRIKE_GAP_START_MIN + (STRIKE_GAP_END_MIN - STRIKE_GAP_START_MIN) * ramp
        val max = STRIKE_GAP_START_MAX + (STRIKE_GAP_END_MAX - STRIKE_GAP_START_MAX) * ramp
        return randomIn(min, max)
    }

    private fun pickAttacker(flyers: List<Entity>): Pair<Entity, FlightComponent>? {
        val head = userHeadPosition()
        val patrolling =
            flyers.mapNotNull { insect ->
                val flight = insect.components[FlightComponent::class.java] ?: return@mapNotNull null
                val transform = insect.components[TransformComponent::class.java] ?: return@mapNotNull null
                if (flight.style !is FlightStyle.Strike || flight.strikeStage != StrikeStage.PATROL) {
                    return@mapNotNull null
                }
                // Busy at a honey jar, or still being blown off by the fan.
                if (flight.lured || flight.gustLeft > 0f) return@mapNotNull null
                // A tutorial insect, flying off.
                if (insect.components.has(TutorialComponent::class.java)) return@mapNotNull null
                Triple(insect, flight, Vector3.distance(transform.position, head))
            }
        val near = patrolling.filter { (_, _, distance) -> distance <= STRIKE_PICK_RADIUS }
        return (near.ifEmpty { patrolling }).randomOrNull()?.let { (insect, flight) -> insect to flight }
    }
}

/**
 * Loads an insect of [type] under [parent] at [position], loops its `Idle` clip, and — unless
 * [flying] is false — hands it to [InsectFlightSystem]. It starts almost invisible and
 * [InsectSpawnSystem] scales it in. One that does not fly stays put facing the user, for watching the
 * idle animation; the spawner does not count it against [InsectType.maxAlive].
 *
 * Its clips live in its [InsectComponent]: the squash closes them when it dies, and the Stage closes
 * the ones still alive when it goes away.
 */
internal suspend fun spawnInsect(
    parent: Entity,
    type: InsectType,
    position: Vector3,
    flying: Boolean = true,
    flight: FlightStyle = type.flight,
    zone: FlightZone = FLIGHT_ZONE,
): Entity {
    val model = type.models.random()
    val insect = Entity.loadSuspend(model)
    insect.components[TransformComponent::class.java]?.apply {
        setPosition(position)
        setScaleVector(Vector3(type.scale * SPAWN_START_SCALE))
        // The model's head points along +Z; turn it toward the user.
        val head = userHeadPosition()
        setEulerAngles(EulerAngles(0f, atan2(head.x - position.x, head.z - position.z).toDegrees(), 0f))
    }
    parent.addChild(insect)

    val owner = insect.findAnimationOwner()
    val clips = owner?.getAnimationResources()?.toList().orEmpty()

    val idle = clips.firstOrNull { it.getName() == IDLE_CLIP }
    val squashOnce = clips.firstOrNull { it.getName() == SQUASH_CLIP }?.repeat(0)
    val idlePlayback =
        if (owner != null && idle != null) {
            owner.playAnimation(idle)
        } else {
            Log.w(TAG, "No $IDLE_CLIP clip in $model")
            null
        }

    insect.components[InsectComponent::class.java] =
        InsectComponent(type, owner ?: insect, clips, squashOnce, idlePlayback)
    if (flying) insect.components[FlightComponent::class.java] = FlightComponent(flight, zone)
    insect.components[SpawningComponent::class.java] = SpawningComponent()
    return insect
}

/**
 * The models animate their parts directly instead of through a skin, so which entity in the
 * hierarchy owns the clips is not documented: this searches the tree for the first one that has any.
 */
internal fun Entity.findAnimationOwner(): Entity? {
    if (getAnimationResources().isNotEmpty()) return this
    for (child in getChildren()) child.findAnimationOwner()?.let { return it }
    return null
}

/**
 * Flies every entity carrying [FlightComponent] around its own zone, each by its own [FlightStyle].
 * Every step is clamped to the zone, and the body turns to face where it is heading — the model's
 * head points along +Z.
 *
 * The power-ups bend all of it ([PowerUpEffects]): the citronella slows the whole flight — timers
 * and wingbeat too — a fan's gust overrides the style until it dies away, and a honey jar or flower
 * pot pulls its insects into a swarm around it.
 */
internal class InsectFlightSystem : System() {
    override fun update(context: SceneUpdateContext) {
        // Frozen while the settings or the confirm panel is up over a round: see Game.paused.
        if (Game.paused) return
        // Clamp the step so a hitch (pause, load) does not fling an insect across the zone.
        val rawDt = context.deltaTime.coerceAtMost(MAX_STEP)
        val pace = PowerUpEffects.pace
        val dt = rawDt * pace
        val flyers =
            context.scene.queryEntity(EntityQueryCondition.hasComponent(FlightComponent::class.java))
        StrikeToken.update(flyers.toList(), dt)
        space = flyers.firstOrNull()?.getParent()
        palms = palmsIn(space)
        for (insect in flyers) {
            val flight = insect.components[FlightComponent::class.java] ?: continue
            val transform = insect.components[TransformComponent::class.java] ?: continue
            val bug = insect.components[InsectComponent::class.java]
            val position = transform.position
            flight.elapsed += dt
            bug?.let { slowWings(it, pace) }

            val escort = insect.components[EscortComponent::class.java]
            val tutorial = insect.components[TutorialComponent::class.java]
            // A tutorial insect flying into its box or off: straight there, not by its own style.
            val guided = tutorial?.takeIf { it.move != TutorialMove.HOVERING }
            // An escort keeps to its attacker, and a tutorial insect to its script, not to a honey jar or a flower pot.
            val lure = bug?.takeIf { escort == null && tutorial == null }?.let { PowerUpEffects.lureFor(it.type) }
            if (flight.lured && lure == null) {
                // The jar or the pot is gone: back to its own flight, from a fresh waypoint.
                flight.lured = false
                flight.freedAt = flight.elapsed
                flight.target = null
            }
            val step =
                when {
                    // The gust is the fan's, not the insect's: it runs at full speed even when slowed.
                    flight.gustLeft > 0f -> blown(flight, rawDt)
                    escort != null -> escort(flight, escort, position, dt)
                    guided != null -> guide(flight, guided.goal(), position, dt)
                    lure != null -> swarm(flight, lure, bug.type, position, dt)
                    else ->
                        when (val style = flight.style) {
                            is FlightStyle.Buzz -> buzz(flight, style, position, dt)
                            is FlightStyle.Strike -> strike(flight, style, position, dt)
                            FlightStyle.Flutter -> flutter(flight, position, dt)
                            FlightStyle.Bumble -> bumble(flight, position, dt)
                        }
                }
            val next = position + step * if (flight.gustLeft > 0f) rawDt else dt
            // A lunge must cross the user's personal space, an escort starts by their ear, and a tutorial
            // insect flies into its box from outside it or off out of it, so they are held to the height
            // limits only.
            val lunging = flight.style is FlightStyle.Strike && flight.strikeStage == StrikeStage.LUNGE
            val unbounded = lunging || escort != null || guided != null
            transform.position = if (unbounded) flight.zone.clampHeight(next) else flight.zone.clamp(next)

            // Face the point it watches, if any; otherwise the steering velocity — not the step, so
            // wobble and bobbing do not twitch the body.
            val maxPitch = if (flight.style == FlightStyle.Flutter) 0f else MAX_PITCH
            val look = flight.facing?.let { it - transform.position } ?: flight.velocity
            if (look.length() > MIN_TURN_SPEED) {
                transform.eulerAngles = headingOf(look, maxPitch, flight.roll)
            }
        }
    }

    /** The insects' parent this frame, the space the room is asked in ([Room]); null with no insects. */
    private var space: Entity? = null

    /** The user's palms this frame, in the insects' parent space; empty when the hands are not tracked. */
    private var palms: List<Vector3> = emptyList()

    private fun palmsIn(space: Entity?): List<Vector3> {
        val hands = HandInput.provider?.latestData ?: return emptyList()
        return listOfNotNull(hands.left, hands.right).mapNotNull { hand ->
            hand.get(HandJoint.Index.PALM)?.position?.let { space?.convertPositionFrom(it, null) ?: it }
        }
    }

    /** The citronella slows the wingbeat too; only touched when the pace has moved, or reached 1. */
    private fun slowWings(bug: InsectComponent, pace: Float) {
        val change = abs(pace - bug.idlePace)
        if (change == 0f || (change < WING_PACE_STEP && pace != 1f)) return
        bug.idle?.setSpeed(pace)
        bug.idlePace = pace
    }

    /** Riding the fan's gust, which dies away; tumbling, facing the user, as it is pushed back. */
    private fun blown(flight: FlightComponent, dt: Float): Vector3 {
        val step = flight.gust
        flight.gust = flight.gust * exp(-GUST_DRAG * dt)
        flight.gustLeft -= dt
        flight.facing = userHeadPosition()
        flight.roll = sin(flight.gustLeft * GUST_TUMBLE_HZ * 2f * PI.toFloat()) * GUST_TUMBLE
        if (flight.gustLeft <= 0f) {
            flight.facing = null
            flight.roll = 0f
        }
        return step
    }

    /**
     * Drawn to a honey jar or a flower pot: flies over fast, then keeps to a shell of waypoints
     * around it — bad bugs buzzing busily, good ones slowly, as if settled on the flowers.
     */
    private fun swarm(flight: FlightComponent, lure: Lure, type: InsectType, position: Vector3, dt: Float): Vector3 {
        if (!flight.lured) {
            flight.lured = true
            flight.target = null
            flight.callOffStrike()
        }
        val target =
            flight.target?.takeIf { Vector3.distance(it, position) > ARRIVE_DISTANCE && lure.holds(it) }
                // Clamped, so a waypoint inside the user's personal space is one it can reach.
                ?: flight.zone.clamp(lure.randomPoint()).also { flight.target = it }
        val near = lure.near(position)
        val speed =
            when {
                !near -> LURE_TRAVEL_SPEED
                type.good -> LURE_SETTLED_SPEED
                else -> LURE_SWARM_SPEED
            }
        val desired = (target - position).normalize() * speed
        flight.velocity = Vector3.lerp(flight.velocity, desired, (LURE_STEERING * dt).coerceAtMost(1f))
        val t = flight.elapsed + flight.phase
        val wobble = Vector3(sin(t * 11.3f), sin(t * 9.1f), sin(t * 7.7f)) * LURE_WOBBLE
        return flight.velocity + wobble
    }

    /**
     * An escort: toward [EscortComponent.goal] — its attacker, then away — at [ESCORT_PACE] times its
     * own pace, in its own manner, the ladybug bobbing and rocking, the butterfly bouncing on its wingbeats. It
     * slows over the last stretch rather than circling the spot.
     */
    private fun escort(flight: FlightComponent, escort: EscortComponent, position: Vector3, dt: Float): Vector3 {
        val butterfly = flight.style == FlightStyle.Flutter
        val speed = (if (butterfly) FLUTTER_SPEED else BUMBLE_SPEED) * ESCORT_PACE
        val toGoal = escort.goal(position) - position
        val distance = toGoal.length()
        val desired = if (distance < 0.01f) Vector3() else toGoal.normalize() * minOf(speed, distance * ESCORT_SETTLE)
        val steering = if (butterfly) FLUTTER_STEERING else BUMBLE_STEERING
        flight.velocity = Vector3.lerp(flight.velocity, desired, (steering * dt).coerceAtMost(1f))
        val t = flight.elapsed + flight.phase
        if (butterfly) {
            // As Flutter's bounce: one wingbeat rhythm and an off-beat one.
            val beat = 2f * PI.toFloat() * FLUTTER_WINGBEAT_HZ * t
            val omega = 2f * PI.toFloat() * FLUTTER_WINGBEAT_HZ
            val bob = FLUTTER_BOB_HEIGHT * omega * (cos(beat) + 0.3f * 2.3f * cos(beat * 2.3f + 1f))
            return flight.velocity + Vector3(0f, bob, 0f)
        }
        // As Bumble's flight: a slow, heavy bob, and a rock from side to side.
        val omega = 2f * PI.toFloat() * BUMBLE_BOB_HZ
        flight.roll = sin(t * 2f * PI.toFloat() * BUMBLE_ROCK_HZ) * BUMBLE_ROCK
        return flight.velocity + Vector3(0f, BUMBLE_BOB_HEIGHT * omega * cos(omega * t), 0f)
    }

    /** Straight toward [goal], slowing over the last stretch, with a light wobble: a tutorial insect flying in or off. */
    private fun guide(flight: FlightComponent, goal: Vector3, position: Vector3, dt: Float): Vector3 {
        val toGoal = goal - position
        val distance = toGoal.length()
        val desired = if (distance < 0.01f) Vector3() else toGoal.normalize() * minOf(GUIDE_SPEED, distance * ESCORT_SETTLE)
        flight.velocity = Vector3.lerp(flight.velocity, desired, (GUIDE_STEERING * dt).coerceAtMost(1f))
        val t = flight.elapsed + flight.phase
        return flight.velocity + Vector3(sin(t * 9.1f), sin(t * 7.3f), sin(t * 8.3f)) * GUIDE_WOBBLE
    }

    private fun buzz(
        flight: FlightComponent,
        style: FlightStyle.Buzz,
        position: Vector3,
        dt: Float,
    ): Vector3 {
        steer(flight, position, style.cruiseSpeed, style.steering, dt)
        val t = flight.elapsed + flight.phase
        val wobble =
            Vector3(
                sin(t * 11.3f) + 0.5f * sin(t * 23.7f),
                sin(t * 9.1f) + 0.5f * sin(t * 19.3f),
                sin(t * 7.7f) + 0.5f * sin(t * 17.9f),
            ) * style.wobbleSpeed
        return flight.velocity + wobble
    }

    private fun strike(flight: FlightComponent, style: FlightStyle.Strike, position: Vector3, dt: Float): Vector3 {
        val t = flight.elapsed + flight.phase
        flight.stageLeft -= dt
        flight.facing = null
        when (flight.strikeStage) {
            StrikeStage.PATROL -> {
                steer(flight, position, style.patrolSpeed, style.patrolSteering, dt)
                // Patrols until StrikeToken picks it to attack.
                val wobble = Vector3(sin(t * 8.3f), sin(t * 6.1f), sin(t * 7.3f)) * style.patrolWobble
                // The rise and dip: the rate of change of (sin ωt + 0.5 sin(2.3ωt + 1)) / 1.5 × patrolBob,
                // so patrolBob is how far it really goes.
                val w = 2f * PI.toFloat() * PATROL_BOB_HZ
                val bob = style.patrolBob * w * (cos(w * t) + 1.15f * cos(2.3f * w * t + 1f)) / 1.5f
                return flight.velocity + wobble + Vector3(0f, bob, 0f)
            }
            StrikeStage.APPROACH -> {
                val spot = tauntSpot(t, tauntAgility(style))
                val desired = (spot - position).normalize() * style.approachSpeed
                flight.velocity =
                    Vector3.lerp(flight.velocity, desired, (STRIKE_APPROACH_STEERING * dt).coerceAtMost(1f))
                // Arrived — or gave chase long enough, if the user keeps turning away.
                if (Vector3.distance(spot, position) <= STRIKE_TAUNT_ARRIVE || flight.stageLeft <= 0f) {
                    flight.strikeStage = StrikeStage.TAUNT
                    // Shorter as the round goes on: less time to line up a clap.
                    flight.stageLeft =
                        randomIn(
                            Difficulty.between(STRIKE_TAUNT_MIN, STRIKE_TAUNT_HARDEST_MIN),
                            Difficulty.between(STRIKE_TAUNT_MAX, STRIKE_TAUNT_HARDEST_MAX),
                        )
                }
                return flight.velocity
            }
            StrikeStage.TAUNT -> {
                // Follow the weaving spot in front of the face — pushed back after a dodge — watching
                // the user throughout.
                dodge(flight, position, dt)
                val agility = tauntAgility(style)
                flight.velocity =
                    ((tauntSpot(t, agility) + flight.dodgeOffset - position) * (STRIKE_TAUNT_FOLLOW * agility))
                        .capped(STRIKE_TAUNT_MAX_SPEED * agility)
                flight.facing = userHeadPosition()
                if (flight.stageLeft <= 0f) {
                    flight.strikeStage = StrikeStage.WINDUP
                    // A shorter tell as the round goes on: less warning before the lunge.
                    flight.stageLeft = Difficulty.between(STRIKE_WINDUP_TIME, STRIKE_WINDUP_HARDEST)
                    // The dodge is the taunt's; the tell starts from wherever it got to.
                    flight.dodgeBurst = Vector3()
                    flight.dodgeOffset = Vector3()
                }
                return flight.velocity + flight.dodgeBurst
            }
            StrikeStage.WINDUP -> {
                val head = userHeadPosition()
                val toward = (head - position).normalize()
                // A slow creep keeps the body turned toward the user while it draws back.
                flight.velocity = toward * WINDUP_FACING_SPEED
                flight.facing = head
                val tremble = Vector3(sin(t * 41f), sin(t * 37f), sin(t * 43f)) * STRIKE_TREMBLE
                if (flight.stageLeft <= 0f) {
                    // Through the eyes and out the far side of the head — short of a wall behind it.
                    val end = (head + toward * STRIKE_LUNGE_PAST).let { to -> space?.let { Room.reach(it, position, to) } ?: to }
                    flight.target = end
                    // No ramp: the lunge starts at full speed, which is what makes it read as sudden.
                    // Faster as the round goes on: less time to get out of the way.
                    val speed = style.lungeSpeed * Difficulty.between(1f, LUNGE_SPEED_HARDEST)
                    flight.velocity = toward * speed
                    flight.stung = false
                    flight.strikeStage = StrikeStage.LUNGE
                    // Safety net if the height limits stop it short: half again the time it should take.
                    flight.stageLeft = Vector3.distance(position, end) / speed * 1.5f
                }
                return toward * -STRIKE_RECOIL_SPEED + tremble
            }
            StrikeStage.LUNGE -> {
                // The path was fixed at the tell, so a user who moved since is not where it aims —
                // until the round has gone on a while: then it bends some way after the head.
                home(flight, position, dt)
                // Under the bug spray a lunge still under way passes harmlessly.
                if (!flight.stung && !PowerUpEffects.shielded &&
                    Vector3.distance(position, userHeadPosition()) <= Difficulty.between(STING_RADIUS, STING_RADIUS_HARDEST)
                ) {
                    flight.stung = true
                    Lives.sting(style.sting)
                }
                val target = flight.target ?: position
                if (Vector3.distance(target, position) <= ARRIVE_DISTANCE || flight.stageLeft <= 0f) {
                    // Through and out without stinging: the user dodged it.
                    if (!flight.stung && Game.phase == GamePhase.PLAYING) Stats.dodged()
                    flight.strikeStage = StrikeStage.RECOVER
                    flight.stageLeft = randomIn(STRIKE_RECOVER_MIN, STRIKE_RECOVER_MAX)
                }
                return flight.velocity
            }
            StrikeStage.RECOVER -> {
                // Bleed off the lunge quickly but keep a little, so the body keeps facing the way it came.
                flight.velocity =
                    Vector3.lerp(flight.velocity, flight.velocity * 0.05f, (STRIKE_BRAKE * dt).coerceAtMost(1f))
                val hover = Vector3(sin(t * 17f), sin(t * 13f), sin(t * 19f)) * STRIKE_HOVER_JITTER
                if (flight.stageLeft <= 0f) {
                    StrikeToken.release(flight)
                    flight.target = null
                    flight.strikeStage = StrikeStage.PATROL
                    // An ordinary striker from here on.
                    flight.evasive = false
                }
                return flight.velocity + hover
            }
        }
    }

    /**
     * A taunting attacker's dodge. When one of the user's palms comes within [DODGE_SENSE] of it, it may
     * dart off — more likely, and further, as the round goes on ([Difficulty]) — away from the hands
     * and back from the user, with a burst that dies away fast, and keeps a little back while that
     * offset eases off. A hand has to draw off past [DODGE_REARM] before the next one can set it off,
     * so a hand held still near it does not keep it dancing, and a second try can still land.
     */
    private fun dodge(flight: FlightComponent, position: Vector3, dt: Float) {
        flight.dodgeBurst = flight.dodgeBurst * exp(-DODGE_BURST_DECAY * dt)
        flight.dodgeOffset = flight.dodgeOffset * exp(-DODGE_RETURN * dt)
        val near = palms.minOfOrNull { Vector3.distance(it, position) } ?: return
        if (near > DODGE_SENSE + DODGE_REARM) flight.dodgeReady = true
        if (!flight.dodgeReady || near > DODGE_SENSE) return
        flight.dodgeReady = false
        val level = if (flight.evasive) 1f else Difficulty.level()
        if (Random.nextFloat() >= DODGE_CHANCE + (DODGE_CHANCE_HARDEST - DODGE_CHANCE) * level) return
        val hands = palms.reduce { a, b -> a + b } * (1f / palms.size)
        val fromHands = (position - hands).let { Vector3(it.x, it.y * 0.5f, it.z) }
        val fromHead = (position - userHeadPosition()).let { Vector3(it.x, 0f, it.z) }
        val away = fromHands.normalize() + fromHead.normalize()
        val direction = if (away.length() > 0.01f) away.normalize() else fromHead.normalize()
        val distance = DODGE_DISTANCE + (DODGE_DISTANCE_HARDEST - DODGE_DISTANCE) * level
        flight.dodgeBurst = direction * (distance * DODGE_BURST_DECAY)
        flight.dodgeOffset = flight.dodgeOffset + direction * distance
    }

    /** [style]'s taunting agility now: its own, made livelier as the round goes on. */
    private fun tauntAgility(style: FlightStyle.Strike): Float =
        style.tauntAgility * Difficulty.between(1f, TAUNT_AGILITY_HARDEST)

    /**
     * A lunge still short of the head turns toward where the head is now, by [LUNGE_HOMING_HARDEST] per
     * second at the hardest — gently early in a round, so moving in time dodges it; at the hardest it
     * all but follows the head — at the same speed, and aims the far end of its path past the head
     * again. Once past the head it flies straight.
     */
    private fun home(flight: FlightComponent, position: Vector3, dt: Float) {
        val homing = Difficulty.between(0f, LUNGE_HOMING_HARDEST)
        if (homing <= 0f) return
        val head = userHeadPosition()
        val toHead = head - position
        val speed = flight.velocity.length()
        if (speed <= 0f || Vector3.dot(toHead, flight.velocity) <= 0f) return
        val heading = flight.velocity.normalize()
        val turned = Vector3.lerp(heading, toHead.normalize(), (homing * dt).coerceAtMost(1f)).normalize()
        flight.velocity = turned * speed
        flight.target = head + turned * STRIKE_LUNGE_PAST
    }

    /**
     * Where a wasp hovers before attacking: [STRIKE_TAUNT_DISTANCE] in front of the user's face,
     * along where they are looking — far enough to stay in focus. Around that it weaves side to side,
     * bobs up and down and darts in and out, each on two rhythms at once so the path never settles
     * into a pattern a clap could time. It moves with the head, so turning away does not lose it.
     * [agility] widens the weave and the bob and quickens the rhythm; the in-and-out stays as is, so
     * it never comes close enough to double.
     */
    private fun tauntSpot(t: Float, agility: Float): Vector3 {
        val head = userHeadPosition()
        val forward = userHeadForward()
        val right = Vector3(-forward.z, 0f, forward.x)
        val beat = 2f * PI.toFloat() * STRIKE_TAUNT_WEAVE_HZ * (0.5f + 0.5f * agility) * t
        // Two rhythms per axis, normalised so the amplitude constants stay the real reach.
        val side = (sin(beat) + 0.4f * sin(beat * 2.7f + 1f)) / 1.4f * STRIKE_TAUNT_WEAVE * agility
        val up = (sin(beat * 1.7f + 0.5f) + 0.5f * sin(beat * 3.1f)) / 1.5f * STRIKE_TAUNT_BOB * agility
        val depth = (sin(beat * 0.8f + 2f) + 0.4f * sin(beat * 2.2f)) / 1.4f * STRIKE_TAUNT_DEPTH
        return head + forward * (STRIKE_TAUNT_DISTANCE + depth) + right * side +
            Vector3(0f, STRIKE_TAUNT_DROP + up, 0f)
    }

    private fun bumble(flight: FlightComponent, position: Vector3, dt: Float): Vector3 {
        val t = flight.elapsed + flight.phase
        flight.stageLeft -= dt
        if (flight.stageLeft <= 0f) {
            flight.stalled = !flight.stalled
            if (flight.stalled) {
                flight.stageLeft = randomIn(BUMBLE_STALL_MIN, BUMBLE_STALL_MAX)
            } else {
                // Lumber off another way after a stall.
                flight.target = null
                flight.stageLeft = randomIn(BUMBLE_FLY_MIN, BUMBLE_FLY_MAX)
            }
        }

        if (flight.stalled) {
            // Brake hard but keep a little way on, so the body keeps its heading; sink, rock slower.
            flight.velocity =
                Vector3.lerp(flight.velocity, flight.velocity * 0.1f, (BUMBLE_BRAKE * dt).coerceAtMost(1f))
            flight.roll = sin(t * 2f * PI.toFloat() * BUMBLE_ROCK_HZ * 0.5f) * BUMBLE_ROCK * 0.6f
            return flight.velocity + Vector3(0f, -BUMBLE_STALL_SINK, 0f)
        }

        steer(flight, position, BUMBLE_SPEED, BUMBLE_STEERING, dt)
        // A slow, heavy bob, and a rock from side to side on its own beat.
        val omega = 2f * PI.toFloat() * BUMBLE_BOB_HZ
        val bob = BUMBLE_BOB_HEIGHT * omega * cos(omega * t)
        flight.roll = sin(t * 2f * PI.toFloat() * BUMBLE_ROCK_HZ) * BUMBLE_ROCK
        return flight.velocity + Vector3(0f, bob, 0f)
    }

    private fun flutter(flight: FlightComponent, position: Vector3, dt: Float): Vector3 {
        flight.stageLeft -= dt
        if (flight.stageLeft <= 0f) {
            // After a flit, sometimes glide; after a glide, always flap again.
            flight.gliding = !flight.gliding && Random.nextFloat() < FLUTTER_GLIDE_CHANCE
            if (flight.gliding) {
                flight.stageLeft = randomIn(FLUTTER_GLIDE_MIN, FLUTTER_GLIDE_MAX)
            } else {
                // The flit: break toward a fresh point close by, which is what makes the path erratic.
                flight.target = flitTarget(flight.zone, position).let { to -> space?.let { Room.reach(it, position, to) } ?: to }
                flight.stageLeft = randomIn(FLUTTER_FLIT_MIN, FLUTTER_FLIT_MAX)
            }
        }

        if (flight.gliding) {
            // Wings still: keep the heading, slow a little, and sink.
            flight.velocity =
                Vector3.lerp(flight.velocity, flight.velocity.normalize() * FLUTTER_GLIDE_SPEED, (dt * 2f).coerceAtMost(1f))
            return flight.velocity + Vector3(0f, -FLUTTER_GLIDE_SINK, 0f)
        }

        steer(flight, position, FLUTTER_SPEED, FLUTTER_STEERING, dt)
        val t = flight.elapsed + flight.phase
        // Each wingbeat lifts and drops the body by about FLUTTER_BOB_HEIGHT; a second, off-beat
        // rhythm keeps the bounce uneven. This is the velocity of that motion, hence cos and ω.
        val omega = 2f * PI.toFloat() * FLUTTER_WINGBEAT_HZ
        val beat = omega * t
        val bob =
            FLUTTER_BOB_HEIGHT * omega * (cos(beat) + 0.3f * 2.3f * cos(beat * 2.3f + 1f))
        val sway = sin(t * 0.9f) * FLUTTER_SWAY_SPEED
        return flight.velocity + Vector3(sway, bob, 0f)
    }

    /**
     * A point [FLUTTER_FLIT_MIN_DISTANCE]–[FLUTTER_FLIT_MAX_DISTANCE] away, mostly up or down: every
     * flit climbs or dives, drifting sideways only [FLUTTER_FLIT_HORIZONTAL] as much. Near the zone's
     * ceiling it dives and near its floor it climbs, so it never sits pressed against either.
     */
    private fun flitTarget(zone: FlightZone, position: Vector3): Vector3 {
        val up =
            when {
                position.y > zone.ceiling - FLUTTER_EDGE_MARGIN -> false
                position.y < zone.floor + FLUTTER_EDGE_MARGIN -> true
                else -> Random.nextBoolean()
            }
        val vertical = randomIn(0.6f, 1f) * if (up) 1f else -1f
        val direction =
            Vector3(
                    randomIn(-1f, 1f) * FLUTTER_FLIT_HORIZONTAL,
                    vertical,
                    randomIn(-1f, 1f) * FLUTTER_FLIT_HORIZONTAL,
                )
                .normalize()
        val distance = randomIn(FLUTTER_FLIT_MIN_DISTANCE, FLUTTER_FLIT_MAX_DISTANCE)
        return zone.clamp(position + direction * distance)
    }

    /**
     * Turns [FlightComponent.velocity] toward the current waypoint, picking a new one on arrival — or
     * when the zone has moved off it, which is how insects follow a user who walks away. A new one is
     * in the user's room, with no wall or furniture on the way to it ([Room.pick]).
     */
    private fun steer(flight: FlightComponent, position: Vector3, speed: Float, steering: Float, dt: Float) {
        val target =
            flight.target?.takeIf { Vector3.distance(it, position) > ARRIVE_DISTANCE && flight.zone.contains(it) }
                ?: waypoint(flight, position).also { flight.target = it }
        val desired = (target - position).normalize() * speed
        flight.velocity = Vector3.lerp(flight.velocity, desired, (steering * dt).coerceAtMost(1f))
    }

    /** A fresh waypoint in [flight]'s zone, kept to the user's room when it has been scanned. */
    private fun waypoint(flight: FlightComponent, position: Vector3): Vector3 {
        val room = space ?: return flight.zone.randomPoint()
        return Room.pick(room, userHeadPosition(), from = position) { flight.zone.randomPoint() }
    }

    private fun headingOf(velocity: Vector3, maxPitch: Float, roll: Float = 0f): EulerAngles {
        val horizontal = sqrt(velocity.x * velocity.x + velocity.z * velocity.z)
        val yaw = atan2(velocity.x, velocity.z).toDegrees()
        // A positive pitch tips +Z downward, so climbing needs a negative one.
        val pitch = (-atan2(velocity.y, horizontal).toDegrees()).coerceIn(-maxPitch, maxPitch)
        return EulerAngles(pitch, yaw, roll)
    }
}

/**
 * The desk fan's gust, for an insect at [position] in [space], its parent: blown straight away from the
 * fan at [fan], level, out to [GUST_REACH] from it — or a shove of [GUST_MIN_PUSH] for one already that
 * far — but only as far as the room's walls and furniture allow ([Room.reach]): it ends up pinned
 * against them. It starts at the speed that, dying away, carries it just that far, so the nearest are
 * flung hardest. An attack under way is called off.
 */
internal fun FlightComponent.blowAway(position: Vector3, fan: Vector3, space: Entity?) {
    val flat = Vector3(position.x - fan.x, 0f, position.z - fan.z)
    val out = if (flat.length() > 0.01f) flat.normalize() else Vector3(1f, 0f, 0f)
    val free = (GUST_REACH - flat.length()).coerceAtLeast(GUST_MIN_PUSH)
    val end = position + out * free
    val distance = space?.let { Vector3.distance(position, Room.reach(it, position, end)) } ?: free
    callOffStrike()
    gust = out * (distance * GUST_DRAG)
    gustLeft = GUST_TIME
    velocity = Vector3()
    target = position + out * distance
}

/** A striker in the middle of an attack goes back to patrolling, and frees the turn for the next. */
internal fun FlightComponent.callOffStrike() {
    if (strikeStage == StrikeStage.PATROL) return
    StrikeToken.release(this)
    strikeStage = StrikeStage.PATROL
    target = null
    facing = null
    evasive = false
}

private fun Float.toDegrees(): Float = Math.toDegrees(toDouble()).toFloat()

private fun randomIn(min: Float, max: Float): Float = Random.nextFloat() * (max - min) + min

/** This vector, shortened to [max] if it is longer. */
private fun Vector3.capped(max: Float): Vector3 = if (length() > max) normalize() * max else this

private const val MAX_STEP = 0.1f

private const val ARRIVE_DISTANCE = 0.08f

/** A tutorial insect flying into its box or off: meters per second, how tightly it steers, and its wobble. */
private const val GUIDE_SPEED = 0.6f
private const val GUIDE_STEERING = 3f
private const val GUIDE_WOBBLE = 0.05f
/** How much faster than its kind's usual flight an escort goes, to keep up with an attack. */
private const val ESCORT_PACE = 1.75f
/** An escort slows within its own speed over this many seconds of its goal, so it settles there. */
private const val ESCORT_SETTLE = 2f

/** Flutter and Bumble: seconds before a fresh insect's first change of stage. */
private const val FIRST_STAGE_MIN = 2.5f
private const val FIRST_STAGE_MAX = 5.5f

/** Degrees of nose up/down when climbing or diving. */
private const val MAX_PITCH = 15f

/** Below this speed the body keeps its last heading instead of spinning on noise. */
private const val MIN_TURN_SPEED = 0.02f

// Strikers (wasp, mosquito): patrol, fly round to the user's face, taunt, then lunge through their
// eyes. Per-type speeds and the sting live in each type's FlightStyle.Strike; the rest is shared.
/** The base rhythm of a striker's rise and dip on patrol ([FlightStyle.Strike.patrolBob]), per second. */
private const val PATROL_BOB_HZ = 0.6f
/** A lunge passing this close to the user's head, in meters, stings… */
private const val STING_RADIUS = 0.15f

// The hardest end of each attack value, reached as [Difficulty] climbs to 1; the easy end is the base.
/** …and this close, at the hardest. */
private const val STING_RADIUS_HARDEST = 0.3f
/** The taunt's weave and bob, rhythm and speed, as a multiple of each type's own agility. */
private const val TAUNT_AGILITY_HARDEST = 1.5f
/** The lunge's speed, as a multiple of each type's own. */
private const val LUNGE_SPEED_HARDEST = 2f
/**
 * How quickly a lunge turns after the head, per second; 0, a straight lunge, at the easy end. At the
 * hardest it all but tracks the head: by three minutes the game is meant to be unwinnable.
 */
private const val LUNGE_HOMING_HARDEST = 6f
/** Seconds into a round before the attack countdown starts. */
private const val STRIKE_GRACE = 10f
/** The least wait, in seconds, for the next attack after the game was held: time to look back at the room. */
private const val STRIKE_BREATH = 2f
/** Seconds between one attack ending and the next starting, at the start of the countdown… */
private const val STRIKE_GAP_START_MIN = 3f
private const val STRIKE_GAP_START_MAX = 15f
/** …and once [STRIKE_RAMP_TIME] has passed; the range narrows evenly in between. */
private const val STRIKE_GAP_END_MIN = 1f
private const val STRIKE_GAP_END_MAX = 4f
/** Seconds after [STRIKE_GRACE] until the gaps are at their shortest: three minutes after the tutorial. */
private const val STRIKE_RAMP_TIME = 170f
/** Strikers closer than this to the head, in meters, are the ones picked to attack. */
private const val STRIKE_PICK_RADIUS = 1.5f
/** Seconds of the tell before the lunge, and at the hardest. */
private const val STRIKE_WINDUP_TIME = 0.35f
private const val STRIKE_WINDUP_HARDEST = 0.1f
/** How fast it draws back during the tell, in meters per second. */
private const val STRIKE_RECOIL_SPEED = 0.15f
private const val STRIKE_TREMBLE = 0.12f
/** Only steers the heading during the tell; must stay above [MIN_TURN_SPEED]. */
private const val WINDUP_FACING_SPEED = 0.05f
/** How far past the user's head the lunge carries on, in meters. */
private const val STRIKE_LUNGE_PAST = 0.7f
private const val STRIKE_BRAKE = 12f
private const val STRIKE_RECOVER_MIN = 0.5f
private const val STRIKE_RECOVER_MAX = 0.9f
private const val STRIKE_HOVER_JITTER = 0.05f
/** How tightly it steers flying round to the user's face; its speed there is each type's own. */
private const val STRIKE_APPROACH_STEERING = 3f
/** Gives up chasing the front of a user who keeps turning, and taunts from wherever it is. */
private const val STRIKE_APPROACH_MAX_TIME = 5f
/**
 * How far in front of the face it hovers, in meters. Closer than about 0.4 m the eyes cannot
 * converge on it and it doubles.
 */
private const val STRIKE_TAUNT_DISTANCE = 0.4f
/** Hovers this much below eye level, so it does not sit dead on the line of sight. */
private const val STRIKE_TAUNT_DROP = -0.05f
/**
 * How far it weaves side to side, bobs up and down and darts in and out while taunting, in meters,
 * and the base rhythm. The in-and-out stays within 0.55–0.75 m of the face: never close enough to double.
 */
private const val STRIKE_TAUNT_WEAVE = 0.25f
private const val STRIKE_TAUNT_BOB = 0.1f
private const val STRIKE_TAUNT_DEPTH = 0.1f
private const val STRIKE_TAUNT_WEAVE_HZ = 0.9f
/** Close enough to the spot to start taunting. */
private const val STRIKE_TAUNT_ARRIVE = 0.12f
/** Seconds of taunting before the attack, and at the hardest. */
private const val STRIKE_TAUNT_MIN = 2.0f
private const val STRIKE_TAUNT_MAX = 3.0f
private const val STRIKE_TAUNT_HARDEST_MIN = 0.9f
private const val STRIKE_TAUNT_HARDEST_MAX = 1.5f
/** How tightly it tracks the weaving spot, per second, and the speed cap while doing so. */
private const val STRIKE_TAUNT_FOLLOW = 4f
private const val STRIKE_TAUNT_MAX_SPEED = 1.2f
/**
 * A taunting attacker's dodge (see `dodge`): a palm this close to it, in meters, may set one off; the
 * hand must draw this much further off before the next can. The chance a hand near it does, at the
 * start of a round and at the hardest; how far it darts, in meters, likewise; how fast its burst dies
 * away and its spot eases back, per second.
 */
private const val DODGE_SENSE = 0.22f
private const val DODGE_REARM = 0.1f
private const val DODGE_CHANCE = 0.35f
private const val DODGE_CHANCE_HARDEST = 0.95f
private const val DODGE_DISTANCE = 0.25f
private const val DODGE_DISTANCE_HARDEST = 0.4f
private const val DODGE_BURST_DECAY = 8f
private const val DODGE_RETURN = 1.2f
/** Releases the one-attacker token if its holder disappears without releasing it. */
private const val STRIKE_TOKEN_TIMEOUT_MS = 15_000L

// Ladybug: heavy and clumsy, rocking and bobbing, stalling every few seconds.
/** Meters per second when flying. */
private const val BUMBLE_SPEED = 0.22f
/** Low: it turns wide, as if it struggles to change course. */
private const val BUMBLE_STEERING = 1.0f
/** How far each slow bob lifts and drops it, in meters, and how often. */
private const val BUMBLE_BOB_HEIGHT = 0.03f
private const val BUMBLE_BOB_HZ = 1.2f
/** How far it rocks side to side, in degrees, and how often. */
private const val BUMBLE_ROCK = 18f
private const val BUMBLE_ROCK_HZ = 0.9f
/** Seconds of flying between stalls, and how long each stall lasts. */
private const val BUMBLE_FLY_MIN = 3f
private const val BUMBLE_FLY_MAX = 6f
private const val BUMBLE_STALL_MIN = 0.6f
private const val BUMBLE_STALL_MAX = 1.2f
private const val BUMBLE_BRAKE = 6f
/** How fast it sinks while stalled, in meters per second. */
private const val BUMBLE_STALL_SINK = 0.05f

// Butterfly: erratic flits between nearby points, uneven bouncing, and the odd glide.
/** Meters per second while flapping. */
private const val FLUTTER_SPEED = 0.2f
/** High enough that each flit reads as a sudden change of course. */
private const val FLUTTER_STEERING = 1.8f
/** Wingbeats per second; each one is a visible hop. */
private const val FLUTTER_WINGBEAT_HZ = 2f
/** How far each wingbeat lifts and drops the body, in meters. */
private const val FLUTTER_BOB_HEIGHT = 0.015f
private const val FLUTTER_SWAY_SPEED = 0.08f
/** Seconds between flits, and how far each one heads. */
private const val FLUTTER_FLIT_MIN = 0.6f
private const val FLUTTER_FLIT_MAX = 1.6f
private const val FLUTTER_FLIT_MIN_DISTANCE = 0.25f
private const val FLUTTER_FLIT_MAX_DISTANCE = 0.6f
/** How much a flit drifts sideways relative to its climb or dive: 0 is straight up/down, 1 is diagonal. */
private const val FLUTTER_FLIT_HORIZONTAL = 0.5f
/** Within this distance of the zone's ceiling or floor, the next flit heads the other way. */
private const val FLUTTER_EDGE_MARGIN = 0.15f
/** Chance that a flit is followed by a glide, and how long the glide lasts. */
private const val FLUTTER_GLIDE_CHANCE = 0.3f
private const val FLUTTER_GLIDE_MIN = 0.6f
private const val FLUTTER_GLIDE_MAX = 1.4f
private const val FLUTTER_GLIDE_SPEED = 0.15f
/** How fast it sinks while gliding, in meters per second. */
private const val FLUTTER_GLIDE_SINK = 0.12f

// The power-ups' hold on the flight; see PowerUps.kt.
/** The citronella's pace is eased in and out, so the wingbeat speed is only reset past this change. */
private const val WING_PACE_STEP = 0.05f
/**
 * The fan's gust: seconds it lasts, how fast it dies away per second, how far from the fan it carries
 * insects, in meters, and the shove for one already that far. With this drag one right by the fan
 * leaves at about 17 m/s and covers 99% of the way within the gust.
 */
private const val GUST_TIME = 1.3f
private const val GUST_DRAG = 3.5f
private const val GUST_REACH = 5f
private const val GUST_MIN_PUSH = 1f
/** How far an insect rocks, in degrees, and how often, while it is blown back. */
private const val GUST_TUMBLE = 35f
private const val GUST_TUMBLE_HZ = 2.5f
/** Meters per second flying over to a jar or a pot… */
private const val LURE_TRAVEL_SPEED = 0.8f
/** …and once there: bad bugs swarming the jar, good ones idling at the flowers. */
private const val LURE_SWARM_SPEED = 0.3f
private const val LURE_SETTLED_SPEED = 0.1f
private const val LURE_STEERING = 4f
private const val LURE_WOBBLE = 0.05f
/** Seconds until those it gathered have scattered, once it is gone. */
private const val SCATTER_TIME = 3f

// The zone around the user; see AroundUser. Distances in meters.
private const val AROUND_USER_RADIUS = 2.0f
/** Insects aim no closer than this to the user. */
private const val AROUND_USER_INNER_RADIUS = 0.3f
/** How far under the user's eyes — the headset — and over them insects fly about. */
private const val FLIGHT_BELOW_EYES = 1.0f
private const val FLIGHT_ABOVE_EYES = 0.4f
/** The hard limits on height, above the floor: never on the floor, never up in the ceiling. */
private const val FLIGHT_LOWEST = 0.2f
private const val FLIGHT_HIGHEST = 2.2f
/**
 * Insects turn up no closer than this to the user, no lower than this above the floor, and no higher
 * than this over their eyes.
 */
private const val SPAWN_INNER_RADIUS = 0.6f
private const val SPAWN_FLOOR = 0.2f
private const val SPAWN_ABOVE_EYES = 0.4f
/** Insects are pushed out if they get closer than this, so none flies through the user's head. */
private const val AROUND_USER_PERSONAL_SPACE = 0.35f
/** How far past the radius a waypoint still counts as inside, so a small step does not reshuffle every insect. */
private const val AROUND_USER_SLACK = 0.5f
