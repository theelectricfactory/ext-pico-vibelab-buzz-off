package com.pico.theelectricfactory.vibelab.content

import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.Component
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.EntityQueryCondition
import com.pico.spatial.core.ecs.PhysicsVelocityComponent
import com.pico.spatial.core.ecs.RigidBodyComponent
import com.pico.spatial.core.ecs.SceneUpdateContext
import com.pico.spatial.core.ecs.System
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.ecs.simulation.CollisionDetectionMode
import com.pico.spatial.core.ecs.simulation.MassProperties
import com.pico.spatial.core.ecs.simulation.RigidBodyMode
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.tracking.hand.HandJoint
import com.pico.spatial.tracking.hand.HandTrackingProvider
import kotlin.math.PI
import kotlin.random.Random

/**
 * The hand tracking source [InsectSquashSystem] reads. Systems are created by the SDK with no
 * arguments, so the Stage hands the provider over here for as long as it is running.
 */
internal object HandInput {
    @Volatile var provider: HandTrackingProvider? = null
}

/**
 * Added to an insect the moment it is swatted; tracks the body the physics engine now moves — the
 * hop, the fall, coming to rest — and being picked up and dropped again, and times the removal.
 *
 * @property baseScale the size the squash grows from.
 *
 * The order: at the hit, the squash sound, the points badge — right where it was hit — and Good or
 * Wrong, with the `Squash` clip and the hop; then the fall.
 */
internal class SquashingComponent(val baseScale: Vector3) : Component() {
    var elapsed = 0f
    /**
     * The hop and the tumble, waiting for the next frame: the engine ignores a velocity given in the
     * same frame its body is made, so the body would just drop. Null once given.
     */
    var pendingHop: Vector3? = null
    var pendingSpin: Vector3? = null
    /** Whether it has moved since it became a body: until then, being still is not resting. */
    var hasMoved = false
    /** Where it was last frame, to tell whether it has come to rest. */
    var lastPosition: Vector3? = null
    /** Seconds it has lain still, or 0 while it is moving. */
    var restingFor = 0f
    /** Seconds since it last came to rest, for the safety net on a body that never settles. */
    var movingFor = 0f
    /** The hand pinching it — 0 left, 1 right — or null while it is not held. */
    var heldBy: Int? = null
    /** Its velocity while held, following the hand: what it is thrown with when let go. */
    var handVelocity = Vector3()
    /**
     * Pinned where it came to rest: its body is kinematic, so nothing moves it — not the physics
     * settling, not the room's mesh being rebuilt under it — and its rest runs out on time. A pinch
     * still picks it up; let go, it is a falling body again until it rests anew.
     */
    var pinned = false

    /** Lying still, on the floor or on whatever it landed on: it can be picked up, and is timed out. */
    val resting: Boolean
        get() = restingFor >= SQUASH_SETTLED_AFTER
}

/**
 * Swats insects with a clap.
 *
 * A clap is the two palms coming within [CLAP_DISTANCE] of each other after having been apart; it
 * fires once per clap, not every frame the hands stay together. Every insect within [SQUASH_REACH]
 * of the point between the palms is squashed: it scores its points, stops flying and idling, plays
 * the `Squash` clip once, grows by [SQUASH_GROWTH], and becomes a physical body: it hops, falls
 * against air drag, lands — on the floor ([addPhysicsFloor]) or anything else with a collider — and
 * is destroyed once it has lain still for [SQUASH_REST_TIME]. The physics engine moves and turns it
 * from the hop on, so it lands however it falls.
 *
 * Lying there it can be picked up: a pinch that closes within [PINCH_REACH] of it — on it, not from a
 * distance — holds it at the fingertips for as long as the pinch stays closed, the body handed from
 * the physics engine to the hand. Let go, it is a falling body again, carrying the hand's motion, so
 * it can be tossed, and rests a full [SQUASH_REST_TIME] once still again.
 *
 * Hand tracking data comes in Stage coordinates and is converted into each insect's parent space
 * before comparing, so it stays correct wherever the insects are parented.
 */
internal class InsectSquashSystem : System() {
    private var palmsApart = true
    /** Whether each hand's pinch — 0 left, 1 right — was closed last frame, to catch it closing. */
    private val pinchClosed = BooleanArray(2)
    /**
     * Insects a clap has caught but not squashed yet: a clap into a swarm catches a dozen or more,
     * and each squash blocks the main thread several ms (sound, particles, body), so a big combo all
     * in one frame would freeze the game for a moment. They are squashed at most
     * [SQUASHES_PER_FRAME] a frame instead — a few frames, well inside the combo's window.
     */
    private val caught = ArrayDeque<Entity>()

    override fun update(context: SceneUpdateContext) {
        // No squashing while the settings are open, in the intro too: hands are busy with the panel. Nor
        // while the round is frozen for a power-up. What is already falling carries on.
        if (!Game.squashBlocked) {
            detectClap(context)
        } else if (Game.tipOpen && clapped() != null) {
            // Read: it goes. That clap squashes nothing.
            Game.dismissTip()
        }
        squashCaught()
        // Nothing left of the clap to squash: it can be told as a whole.
        if (caught.isEmpty()) Progress.clapOver()
        advanceSquashes(context, context.deltaTime)
    }

    private fun aliveInsects(context: SceneUpdateContext): List<Entity> =
        context.scene.queryEntity(
            EntityQueryCondition.hasComponent(InsectComponent::class.java)
                .and(!EntityQueryCondition.hasComponent(SquashingComponent::class.java))
                // The intro's insects cannot be squashed while they circle the title.
                .and(!EntityQueryCondition.hasComponent(TitleOrbitComponent::class.java))
        )

    /** The point between the palms, on the frame a clap closes; null on every other. */
    private fun clapped(): Vector3? {
        val hands = HandInput.provider?.latestData ?: return null
        val left = hands.left?.get(HandJoint.Index.PALM)?.position ?: return null
        val right = hands.right?.get(HandJoint.Index.PALM)?.position ?: return null

        val gap = Vector3.distance(left, right)
        if (gap > CLAP_RELEASE_DISTANCE) palmsApart = true
        if (gap > CLAP_DISTANCE || !palmsApart) return null
        palmsApart = false
        return Vector3.lerp(left, right, 0.5f)
    }

    private fun detectClap(context: SceneUpdateContext) {
        val clap = clapped() ?: return

        // Between rounds there is nothing to squash: it moves on what the round brought.
        if (RoundEnd.running) return RoundEnd.skip()

        for (insect in aliveInsects(context)) {
            if (insect in caught) continue
            val transform = insect.components[TransformComponent::class.java] ?: continue
            val clapLocal = insect.getParent()?.convertPositionFrom(clap, null) ?: clap
            if (Vector3.distance(clapLocal, transform.position) <= SQUASH_REACH) caught.addLast(insect)
        }
    }

    /** Squashes the next of the [caught] insects, [SQUASHES_PER_FRAME] at most. */
    private fun squashCaught() {
        var budget = SQUASHES_PER_FRAME
        while (budget > 0) {
            val insect = caught.removeFirstOrNull() ?: return
            // Gone meanwhile — the round ended, or another clap got it first.
            val transform =
                runCatching {
                        insect.takeIf {
                            it.scene != null &&
                                it.components.has(InsectComponent::class.java) &&
                                !it.components.has(SquashingComponent::class.java)
                        }?.components?.get(TransformComponent::class.java)
                    }
                    .getOrNull() ?: continue
            squash(insect, transform)
            budget--
        }
    }

    private fun squash(insect: Entity, transform: TransformComponent) {
        val bug = insect.components[InsectComponent::class.java] ?: return
        // As it was when hit, before the squash changes any of it.
        val report = report(insect, bug.type, transform.position)
        // A wasp squashed mid-attack frees the turn for the next one.
        insect.components[FlightComponent::class.java]?.let { StrikeToken.release(it) }
        insect.components.remove(FlightComponent::class.java)
        // A squash cuts a scale-in short; it grows from full size, not from wherever the pop was.
        insect.components.remove(SpawningComponent::class.java)
        // The score counts now, and shows where the insect was hit: the badge and Good/Wrong with
        // the squash. The intro fly scores nothing: it only starts the game.
        val intro = insect.components.has(IntroComponent::class.java)
        if (intro) {
            Game.start()
        } else {
            Score.add(bug.type)
            Stats.squashed(bug.type)
            Progress.squashed(report)
            PointsPopups.show(transform.position, bug.type)
        }
        GameAudio.squashAt(transform.position)
        // SPLAT! — stickers burst out of the hit: red ones for a good bug, which costs.
        ParticlesInput.particles?.splat(transform.position, good = bug.type.good)
        // A combo grows with each bad bug in a row, and Good rises in pitch with it.
        val chain = if (intro) 0 else Combo.squashed(bug.type, transform.position, report.lured)
        // The round's first good bug squashed: the count has just gone to one.
        val firstGood = !intro && bug.type.good && Stats.squashed.filterKeys { it.good }.values.sum() == 1
        GameAudio.scored(if (intro) 0 else bug.type.points, chain, firstGood)
        bug.animationOwner.stopAllAnimations()
        bug.squashOnce?.let { bug.animationOwner.playAnimation(it) }
        val hop =
            Vector3(
                (Random.nextFloat() * 2f - 1f) * SQUASH_HOP_DRIFT,
                SQUASH_HOP_SPEED,
                (Random.nextFloat() * 2f - 1f) * SQUASH_HOP_DRIFT,
            )
        insect.makeBody(bug.type.scale)
        insect.components[SquashingComponent::class.java] =
            SquashingComponent(Vector3(bug.type.scale)).apply {
                pendingHop = hop
                pendingSpin = insect.tumbleSpin()
            }
    }

    /** What [Progress] needs to know about [insect], of [type], as it is hit at [position]. */
    private fun report(insect: Entity, type: InsectType, position: Vector3): SquashReport {
        val flight = insect.components[FlightComponent::class.java]
        val attacking = flight != null && flight.style is FlightStyle.Strike && flight.strikeStage in ATTACKING
        return SquashReport(
            type = type,
            attacking = attacking,
            slowed = PowerUpEffects.slowed,
            lured = flight?.lured == true,
            gathered = flight?.gathered == true,
            atFlowers = type.good && flight?.lured == true && PowerUpEffects.lureFor(type)?.near(position) == true,
            tutorial = insect.components.has(TutorialComponent::class.java),
        )
    }

    /** This frame's pinches, one per hand (0 left, 1 right): null for a hand not tracked. */
    private fun readPinches(): List<Pinch?> {
        val hands = HandInput.provider?.latestData
        return listOf(hands?.leftPinch, hands?.rightPinch).mapIndexed { hand, pinch ->
            val was = pinchClosed[hand]
            val ready = pinch != null && pinch.isReady
            // Closes at a firm pinch, opens only once clearly released, so it does not flicker between.
            val closed = ready && pinch!!.pinchValue >= if (was) PINCH_OPEN else PINCH_CLOSE
            pinchClosed[hand] = closed
            if (ready) Pinch(pinch!!.pinchPose.position, closed, began = closed && !was) else null
        }
    }

    /** A pinch that just closed picks up the nearest insect lying on the floor within reach of it. */
    private fun pickUp(squashing: List<Entity>, pinches: List<Pinch?>) {
        pinches.forEachIndexed { hand, pinch ->
            if (pinch == null || !pinch.began) return@forEachIndexed
            squashing
                .mapNotNull { insect ->
                    val squash = insect.components[SquashingComponent::class.java] ?: return@mapNotNull null
                    if (!squash.resting || squash.heldBy != null) return@mapNotNull null
                    val position = insect.components[TransformComponent::class.java]?.position ?: return@mapNotNull null
                    val at = insect.getParent()?.convertPositionFrom(pinch.at, null) ?: pinch.at
                    (insect to Vector3.distance(at, position)).takeIf { it.second <= PINCH_REACH }
                }
                .minByOrNull { it.second }
                ?.let { (insect, _) ->
                    val squash = insect.components[SquashingComponent::class.java] ?: return@let
                    squash.heldBy = hand
                    squash.handVelocity = Vector3()
                    squash.pinned = false
                    // The hand moves it now, not the physics engine.
                    insect.components[RigidBodyComponent::class.java]?.rigidBodyMode = RigidBodyMode.KINEMATIC
                }
        }
    }

    private fun advanceSquashes(context: SceneUpdateContext, dt: Float) {
        val squashing =
            context.scene.queryEntity(
                EntityQueryCondition.hasComponent(SquashingComponent::class.java)
            ).toList()
        val pinches = readPinches()
        pickUp(squashing, pinches)
        val finished = mutableListOf<Entity>()
        for (insect in squashing) {
            val squash = insect.components[SquashingComponent::class.java] ?: continue
            val transform = insect.components[TransformComponent::class.java] ?: continue
            squash.elapsed += dt

            val grow = easeOut((squash.elapsed / SQUASH_GROW_TIME).coerceAtMost(1f))
            transform.scaleVector = squash.baseScale * (1f + SQUASH_GROWTH * grow)

            val hand = squash.heldBy
            if (hand != null) {
                val pinch = pinches[hand]
                if (pinch != null && pinch.closed) {
                    // Held at the fingertips, turned as it was; the hand's motion is kept for a throw.
                    val at = insect.getParent()?.convertPositionFrom(pinch.at, null) ?: pinch.at
                    if (dt > 0f) {
                        val moving = (at - transform.position) * (1f / dt)
                        squash.handVelocity = Vector3.lerp(squash.handVelocity, moving, THROW_SMOOTHING)
                    }
                    transform.position = at
                    squash.lastPosition = at
                    continue
                }
                // Let go — or the hand was lost: a falling body again, thrown with the hand's motion.
                squash.heldBy = null
                squash.restingFor = 0f
                squash.movingFor = 0f
                insect.components[RigidBodyComponent::class.java]?.rigidBodyMode = RigidBodyMode.DYNAMIC
                val throwing = squash.handVelocity.let { if (it.length() > THROW_MAX_SPEED) it.normalize() * THROW_MAX_SPEED else it }
                insect.launch(transform.position, throwing)
                Progress.letGo()
            }

            // The body exists now: the hop and the tumble can be given.
            val hop = squash.pendingHop
            if (hop != null) {
                insect.launch(transform.position, hop, spin = squash.pendingSpin ?: Vector3())
                squash.pendingHop = null
                squash.pendingSpin = null
                squash.lastPosition = transform.position
                continue
            }

            // Pinned at rest: it only waits out its time.
            if (squash.pinned) {
                squash.restingFor += dt
                if (squash.restingFor >= SQUASH_SETTLED_AFTER + SQUASH_REST_TIME) finished += insect
                continue
            }

            // The physics engine moves it; this only watches whether it has come to rest.
            val position = transform.position
            val moved = squash.lastPosition?.let { Vector3.distance(it, position) } ?: Float.MAX_VALUE
            squash.lastPosition = position
            val still = dt > 0f && moved / dt <= SQUASH_STILL_SPEED
            if (!still) squash.hasMoved = true
            // Still before it ever moved is the body not yet falling, not lying at rest — unless it
            // never moves at all, which counts as resting after a while rather than lingering for ever.
            if (still && (squash.hasMoved || squash.elapsed >= SQUASH_NEVER_MOVED_AFTER)) {
                val wasResting = squash.resting
                squash.restingFor += dt
                squash.movingFor = 0f
                if (squash.resting && !wasResting) {
                    // At rest: pinned there for the rest of its time, unless a pinch picks it up.
                    insect.components.set(PhysicsVelocityComponent())
                    insect.components[RigidBodyComponent::class.java]?.rigidBodyMode = RigidBodyMode.KINEMATIC
                    squash.pinned = true
                }
            } else {
                squash.restingFor = 0f
                squash.movingFor += dt
            }
            if (squash.restingFor >= SQUASH_SETTLED_AFTER + SQUASH_REST_TIME) finished += insect
            // Safety nets: never linger on the move or fall out of the world, whatever the physics does.
            if (squash.movingFor >= SQUASH_MAX_MOVING_TIME || position.y < SQUASH_LOST_BELOW) finished += insect
        }
        // Destroyed after the query loop, not while iterating it.
        for (insect in finished) {
            insect.components[InsectComponent::class.java]?.closeClips()
            insect.destroy()
        }
    }
}

private fun easeOut(t: Float): Float = 1f - (1f - t) * (1f - t)

/** One hand's pinch this frame, in Stage coordinates: where, whether closed, and whether it just closed. */
private class Pinch(val at: Vector3, val closed: Boolean, val began: Boolean)

/**
 * Makes this squashed insect a physical body, for the engine to drop: a collider boxed around its
 * model, as heavy as [SQUASH_MASS] with the inertia of that box, slowed by air like the light thing
 * it is. [scale] is its scale now, which the box's inertia is worked out at.
 */
private fun Entity.makeBody(scale: Float) {
    val bounds = getVisualBounds(relativeTo = this, recursive = true)
    val size = bounds.size
    components.set(
        CollisionComponent(
            collisionShape = listOf(ShapeResource.createBox(size).offsetByTranslation(bounds.center)),
            physicsMaterial =
                PhysicsMaterialResource(
                    staticFriction = SQUASH_FRICTION,
                    dynamicFriction = SQUASH_FRICTION,
                    restitution = SQUASH_BOUNCE,
                ),
        )
    )
    val (x, y, z) = Triple(size.x * scale, size.y * scale, size.z * scale)
    val m = SQUASH_MASS
    components.set(
        RigidBodyComponent().apply {
            massProperties =
                MassProperties(
                    mass = m,
                    inertia = Vector3(m / 12f * (y * y + z * z), m / 12f * (x * x + z * z), m / 12f * (x * x + y * y)),
                )
            rigidBodyMode = RigidBodyMode.DYNAMIC
            isAffectedByGravity = true
            linearDamping = SQUASH_AIR_DRAG
            // Light, so the tumble carries on all the way down; what it lands on stops it.
            angularDamping = SQUASH_SPIN_DAMPING
            // Small and quick: checked between frames too, so it never drops through the floor.
            collisionDetectionMode = CollisionDetectionMode.CONTINUOUS
        }
    )
}

/**
 * Sets this body, at [position] in its parent's space, moving at [velocity] — also in its parent's
 * space — and turning at [spin], in radians per second in the container's space: the engine takes
 * velocities in the container's space, so [velocity] is converted.
 */
private fun Entity.launch(position: Vector3, velocity: Vector3, spin: Vector3 = Vector3()) {
    val parent = getParent()
    val world =
        if (parent == null) {
            velocity
        } else {
            parent.convertPositionTo(position + velocity, null) - parent.convertPositionTo(position, null)
        }
    components.set(PhysicsVelocityComponent(linearVelocity = world, angularVelocity = spin))
}

/**
 * The death tumble: mostly a roll about the body's own head-to-tail axis — +Z, where the head points —
 * either way at random, [SQUASH_SPIN_MIN]–[SQUASH_SPIN_MAX] radians per second, with a little
 * nose-over-tail on top so it does not turn like a spit. It keeps turning as it falls, so it lands
 * however the turn has left it: on its back, its belly or its side. In the container's space, as
 * [launch] takes it.
 */
private fun Entity.tumbleSpin(): Vector3 {
    val rotation = components[TransformComponent::class.java]?.quaternion ?: return Vector3()
    val world = getParent()?.convertRotationTo(rotation, null) ?: rotation
    val roll = world.rotateVector(Vector3(0f, 0f, 1f))
    val pitch = world.rotateVector(Vector3(1f, 0f, 0f))
    val speed = SQUASH_SPIN_MIN + Random.nextFloat() * (SQUASH_SPIN_MAX - SQUASH_SPIN_MIN)
    val sign = if (Random.nextBoolean()) 1f else -1f
    return roll * (speed * sign) + pitch * (speed * SQUASH_SPIN_PITCH * (Random.nextFloat() * 2f - 1f))
}

/**
 * The floor the squashed insects land on: a broad, thin, invisible static collider whose top is at
 * height 0 under [parent], the insects' parent — the real floor, as the Stage's origin is at the
 * user's feet. Stands in for the room until the room's own mesh is in.
 */
internal fun addPhysicsFloor(parent: Entity) {
    val floor = Entity()
    floor.components[TransformComponent::class.java]?.position = Vector3(0f, -FLOOR_THICKNESS / 2f, 0f)
    floor.components.set(
        CollisionComponent(
            collisionShape = listOf(ShapeResource.createBox(Vector3(FLOOR_SIZE, FLOOR_THICKNESS, FLOOR_SIZE))),
            physicsMaterial =
                PhysicsMaterialResource(
                    staticFriction = SQUASH_FRICTION,
                    dynamicFriction = SQUASH_FRICTION,
                    restitution = SQUASH_BOUNCE,
                ),
        )
    )
    parent.addChild(floor)
}

/** Palms closer than this count as a clap. Touching palms sit a few centimeters apart. */
private const val CLAP_DISTANCE = 0.08f

/** Palms must open past this before the next clap can fire. */
private const val CLAP_RELEASE_DISTANCE = 0.15f

/** How close the clap has to land to an insect's center to squash it. */
private const val SQUASH_REACH = 0.15f

/** The most insects squashed in one frame; a clap that catches more spreads them over the next frames. */
private const val SQUASHES_PER_FRAME = 3

/** Extra scale at the end of the squash: 0.25 ends 25% bigger. */
private const val SQUASH_GROWTH = 0.25f

private const val SQUASH_GROW_TIME = 0.3f

/**
 * Upward speed of the hop, in meters per second; against [SQUASH_AIR_DRAG] it rises about 28 cm.
 * Change the drag and this changes how high it goes: lower drag wants a slower hop for the same height.
 */
private const val SQUASH_HOP_SPEED = 3.1f

/** Up to this much sideways speed, at random, so each hop lands somewhere different. */
private const val SQUASH_HOP_DRIFT = 0.3f

/**
 * Air resistance, per second: the body's linear damping. The fall tops out at about 9.81 / this
 * meters per second: 4 caps it at about 2.5 m/s, light but with some weight — a 1.5 m fall takes
 * under a second. 8 drifts down at 1.2 m/s; the engine's default, 0.02, falls like a stone.
 */
private const val SQUASH_AIR_DRAG = 4f

/** How fast it tumbles as it dies, in radians per second, picked at random: half a turn to two turns a second. */
private const val SQUASH_SPIN_MIN = PI.toFloat()
private const val SQUASH_SPIN_MAX = 4f * PI.toFloat()

/** How much nose-over-tail rides on the roll, at most, as a share of its speed. */
private const val SQUASH_SPIN_PITCH = 0.3f

/** How quickly the tumble dies away in the air, per second: lightly, so it keeps turning as it falls. */
private const val SQUASH_SPIN_DAMPING = 0.5f

/** The body's mass, in kilograms: only matters when bodies push each other. */
private const val SQUASH_MASS = 0.05f

/** How it grips what it lands on, and how much it bounces off it, 0–1. */
private const val SQUASH_FRICTION = 0.8f
private const val SQUASH_BOUNCE = 0.15f

/** Moving slower than this, in meters per second, counts as still… */
private const val SQUASH_STILL_SPEED = 0.03f
/** …and still this long, in seconds, counts as at rest: it can be picked up, and its time runs. */
private const val SQUASH_SETTLED_AFTER = 0.3f

/** Seconds after which a body that has never moved counts as at rest anyway. */
private const val SQUASH_NEVER_MOVED_AFTER = 2f

/**
 * Seconds it lies at rest before it is removed — counted afresh each time it comes to rest, which
 * once pinned is only after being picked up and let go.
 */
private const val SQUASH_REST_TIME = 15f

/** Removed if it keeps moving this long without settling, or drops this far below the floor, in meters. */
private const val SQUASH_MAX_MOVING_TIME = 8f
private const val SQUASH_LOST_BELOW = -1f

/** The physics floor: how far it reaches from the Stage's origin each way, and how thick it is, in meters. */
private const val FLOOR_SIZE = 40f
private const val FLOOR_THICKNESS = 0.2f

/**
 * Picking a dead insect up: how close to it, in meters, the pinch point must close — on it, not from
 * a distance — and the pinch strength, 0–1, that closes the pinch and the lower one that opens it.
 */
private const val PINCH_REACH = 0.12f
private const val PINCH_CLOSE = 0.85f
private const val PINCH_OPEN = 0.5f

/** How much of the hand's latest motion the throw velocity takes each frame, and the fastest throw, m/s. */
private const val THROW_SMOOTHING = 0.4f
private const val THROW_MAX_SPEED = 4f
