package com.pico.theelectricfactory.vibelab.content

import android.util.Log
import com.pico.spatial.core.ecs.Component
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.EntityQueryCondition
import com.pico.spatial.core.ecs.SceneUpdateContext
import com.pico.spatial.core.ecs.System
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.AnimationResource
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.delay

/*
 * The intro's opening: the 3D title pops in, centred in front of the user, its `Idle` clip looping,
 * and three insects arrive one after another to circle it — the mosquito, then the fly, then the
 * wasp — each flying in from the left or right while it scales in from nothing. None can be
 * squashed while it circles. After a while the fly breaks off and comes to buzz in front of the
 * user, in [INTRO_ZONE]; only then can it be squashed, and the "Clap it!" bubble pops in over it.
 * Squashing it ends the intro: the bubble pops out, the mosquito and the wasp fly off past either
 * side of the user's head, the title shrinks away as they go, and the game starts; see `Game.start`.
 *
 * Positions are Stage meters: origin on the floor where the user started, −Z the way they faced.
 */

private const val TAG = "IntroTitle"

private const val TITLE_MODEL = "asset://models/BuzzOffTitle.glb"
private const val TITLE_CLIP = "Idle"

/** The title, held for [IntroTitleSystem] to pop it in and out; its clips are closed when it goes. */
internal class IntroTitleComponent(val clips: List<AnimationResource>) : Component() {
    var elapsed = 0f
    /** Seconds into its exit, once the game has started; null while it is showing. */
    var leaving: Float? = null

    fun closeClips() = clips.forEach { it.close() }
}

/**
 * Loads the title under [parent] at [TITLE_AT], loops its `Idle` clip, and leaves it almost
 * invisible for [IntroTitleSystem] to pop in, turned to face the user.
 */
internal suspend fun loadIntroTitle(parent: Entity): Entity {
    val title = Entity.loadSuspend(TITLE_MODEL)
    title.components[TransformComponent::class.java]?.apply {
        setPosition(TITLE_AT)
        // The model faces +Z: point that back at the user.
        eulerAngles = EulerAngles(0f, Math.toDegrees(atan2(-titleAhead.x, -titleAhead.z).toDouble()).toFloat(), 0f)
        setScaleVector(Vector3(TITLE_SCALE * SPAWN_START_SCALE))
    }
    parent.addChild(title)
    val owner = title.findAnimationOwner()
    val clips = owner?.getAnimationResources()?.toList().orEmpty()
    val idle = clips.firstOrNull { it.getName() == TITLE_CLIP }
    if (owner != null && idle != null) owner.playAnimation(idle) else Log.w(TAG, "No $TITLE_CLIP clip in $TITLE_MODEL")
    title.components[IntroTitleComponent::class.java] = IntroTitleComponent(clips)
    return title
}

/**
 * The path an intro insect circles the title on: an ellipse [radiusX] wide and [radiusZ] deep around
 * it, [height] above or below its centre, at [speed] radians per second — the sign picks the way round.
 */
internal class TitleOrbit(val radiusX: Float, val radiusZ: Float, val height: Float, val speed: Float)

/** An intro insect's part, in order; see [TitleOrbitComponent]. */
internal enum class OrbitStage {
    /** Not on yet: tiny, off to the side. */
    WAITING,
    /** Flying in from the side onto its orbit, scaling in from nothing. */
    ENTERING,
    /** Circling the title. */
    CIRCLING,
    /** The fly only: off the orbit and on its way to the user. */
    LEAVING,
    /** The intro is over: off past one side of the user's head and out behind them; see [flyPast]. */
    FLYING_PAST,
}

/**
 * An insect circling the title. It cannot be squashed while it carries this — the squash system
 * skips it — and [IntroTitleSystem], not the flight system, moves it.
 *
 * @property enterAt seconds after the intro opens that it flies in.
 * @property fromRight whether it flies in from the user's right, or their left.
 * @property leaveAt for the fly, seconds after the intro opens that it leaves for the user; null to
 *   circle until the game starts.
 */
internal class TitleOrbitComponent(
    val orbit: TitleOrbit,
    val enterAt: Float,
    val fromRight: Boolean,
    val leaveAt: Float? = null,
) : Component() {
    var stage = OrbitStage.WAITING
    var elapsed = 0f
    var stageTime = 0f
    /** Where it is round the orbit, in radians; 0 is the title's right, π its left. */
    var angle = if (fromRight) 0f else PI.toFloat()
    var velocity = Vector3()
    /** [OrbitStage.FLYING_PAST]'s path: a curve from where it was, past the head, to behind the user. */
    var pastFrom = Vector3()
    var pastVia = Vector3()
    var pastTo = Vector3()
    /** Desynchronises the insects' bobbing. */
    val phase = enterAt * 1.7f
}

/**
 * Loads an intro insect of [type] under [parent], to circle the title on [orbit] once [enterAt]
 * seconds have passed; see [TitleOrbitComponent]. Until then it waits off to the side, tiny.
 */
internal suspend fun spawnTitleInsect(
    parent: Entity,
    type: InsectType,
    orbit: TitleOrbit,
    enterAt: Float,
    fromRight: Boolean,
    leaveAt: Float? = null,
): Entity {
    val component = TitleOrbitComponent(orbit, enterAt, fromRight, leaveAt)
    val insect = spawnInsect(parent, type, entryPoint(component), flying = false)
    // It scales in as it enters, not with the spawn's pop.
    insect.components.remove(SpawningComponent::class.java)
    insect.components[TitleOrbitComponent::class.java] = component
    return insect
}

/** Sends the title off: it shrinks away over [TITLE_LEAVE_SECONDS] and is destroyed. Main thread only. */
internal fun Entity.leaveIntro() {
    components[IntroTitleComponent::class.java]?.let { if (it.leaving == null) it.leaving = 0f }
}

/**
 * Sends an intro insect off past the user: from wherever it is, it curves round to pass
 * [FLY_PAST_SIDE] off the [right] or left of their head, carries on [FLY_PAST_BEHIND] behind them,
 * and is gone after [FLY_PAST_SECONDS], shrinking away at the very end. Main thread only.
 */
internal fun Entity.flyPast(right: Boolean) {
    val orbit = components[TitleOrbitComponent::class.java] ?: return
    val from = components[TransformComponent::class.java]?.position ?: return
    val head = userHeadPosition()
    val forward = userHeadForward()
    // Looking down −Z, the right is +X.
    val side = Vector3(-forward.z, 0f, forward.x) * (if (right) FLY_PAST_SIDE else -FLY_PAST_SIDE)
    val beside = head + side + Vector3(0f, FLY_PAST_DROP, 0f)
    val to = head + side * 1.4f - forward * FLY_PAST_BEHIND
    orbit.pastFrom = from
    orbit.pastTo = to
    // A quadratic curve is halfway along at a quarter of each end plus half its control point:
    // put the control point where that halfway mark lands beside the head.
    orbit.pastVia = beside * 2f - (from + to) * 0.5f
    orbit.enter(OrbitStage.FLYING_PAST)
}

/**
 * Runs the intro's opening: pops the title in and out, and flies the insects carrying
 * [TitleOrbitComponent] — in from the side, round the title, and, for the fly, off to the user. When
 * the fly reaches [INTRO_ZONE] it becomes the intro fly proper: it takes the intro's buzzing flight,
 * can be squashed, and [Game.introFlyArrived] pops the "Clap it!" bubble in over it.
 */
internal class IntroTitleSystem : System() {
    override fun update(context: SceneUpdateContext) {
        // Clamp the step so a hitch (pause, load) does not fling an insect off its path.
        val dt = context.deltaTime.coerceAtMost(MAX_STEP)
        val gone = mutableListOf<Entity>()
        val arrived = mutableListOf<Entity>()

        val titles =
            context.scene.queryEntity(EntityQueryCondition.hasComponent(IntroTitleComponent::class.java))
        for (title in titles) {
            val intro = title.components[IntroTitleComponent::class.java] ?: continue
            val transform = title.components[TransformComponent::class.java] ?: continue
            intro.elapsed += dt
            val leaving = intro.leaving?.let { it + dt }?.also { intro.leaving = it }
            val size =
                if (leaving != null) {
                    val t = (leaving / TITLE_LEAVE_SECONDS).coerceAtMost(1f)
                    if (t >= 1f) gone += title
                    1f - t * t
                } else {
                    easeOutBack((intro.elapsed / TITLE_POP_SECONDS).coerceAtMost(1f))
                }
            transform.scaleVector = Vector3(TITLE_SCALE * size.coerceAtLeast(SPAWN_START_SCALE))
        }

        val circling =
            context.scene.queryEntity(EntityQueryCondition.hasComponent(TitleOrbitComponent::class.java))
        for (insect in circling) {
            val orbit = insect.components[TitleOrbitComponent::class.java] ?: continue
            val transform = insect.components[TransformComponent::class.java] ?: continue
            val scale = insect.components[InsectComponent::class.java]?.type?.scale ?: continue
            orbit.elapsed += dt
            orbit.stageTime += dt
            val from = transform.position
            var size = 1f

            when (orbit.stage) {
                OrbitStage.WAITING -> {
                    size = SPAWN_START_SCALE
                    if (orbit.elapsed >= orbit.enterAt) orbit.enter(OrbitStage.ENTERING)
                }
                OrbitStage.ENTERING -> {
                    orbit.angle += orbit.orbit.speed * dt
                    val t = (orbit.stageTime / ENTER_SECONDS).coerceAtMost(1f)
                    transform.position = Vector3.lerp(entryPoint(orbit), orbitPoint(orbit), easeInOut(t))
                    size = easeOut(t)
                    if (t >= 1f) orbit.enter(OrbitStage.CIRCLING)
                }
                OrbitStage.CIRCLING -> {
                    orbit.angle += orbit.orbit.speed * dt
                    transform.position = orbitPoint(orbit)
                    val leaveAt = orbit.leaveAt
                    if (leaveAt != null && orbit.elapsed >= leaveAt) orbit.enter(OrbitStage.LEAVING)
                }
                OrbitStage.LEAVING -> {
                    // Steers round toward the user rather than turning on the spot, buzzing as it goes.
                    val target = INTRO_ZONE.center
                    val desired = (target - from).normalize() * FLY_OVER_SPEED
                    orbit.velocity = Vector3.lerp(orbit.velocity, desired, (FLY_OVER_STEERING * dt).coerceAtMost(1f))
                    val t = orbit.elapsed + orbit.phase
                    val buzz = Vector3(sin(t * 11.3f), sin(t * 9.1f), sin(t * 7.7f)) * FLY_OVER_WOBBLE
                    transform.position = from + (orbit.velocity + buzz) * dt
                    if (Vector3.distance(transform.position, target) <= FLY_OVER_ARRIVE) arrived += insect
                }
                OrbitStage.FLYING_PAST -> {
                    // Picks up speed as it goes, as if it took off in a hurry.
                    val t = (orbit.stageTime / FLY_PAST_SECONDS).coerceAtMost(1f)
                    val u = easeIn(t)
                    val a = Vector3.lerp(orbit.pastFrom, orbit.pastVia, u)
                    val b = Vector3.lerp(orbit.pastVia, orbit.pastTo, u)
                    transform.position = Vector3.lerp(a, b, u)
                    // Out of sight behind the user by now: shrink away over the last stretch.
                    size = ((1f - t) / FLY_PAST_SHRINK).coerceAtMost(1f)
                    if (t >= 1f) gone += insect
                }
            }

            transform.scaleVector = Vector3(scale * size.coerceAtLeast(SPAWN_START_SCALE))

            // Face the way it is going; the model's head points along +Z.
            if (orbit.stage != OrbitStage.WAITING && dt > 0f) {
                val step = (transform.position - from) * (1f / dt)
                if (orbit.stage != OrbitStage.LEAVING) orbit.velocity = step
                if (step.length() > MIN_TURN_SPEED) transform.eulerAngles = headingOf(step)
            }
        }

        // Changed after the query loops, not while iterating them.
        for (fly in arrived) {
            val orbit = fly.components[TitleOrbitComponent::class.java] ?: continue
            fly.components.remove(TitleOrbitComponent::class.java)
            fly.components[FlightComponent::class.java] =
                FlightComponent(INTRO_FLIGHT, INTRO_ZONE).also { it.velocity = orbit.velocity }
            fly.components[IntroComponent::class.java] = IntroComponent()
            Game.introFlyArrived(fly)
        }
        for (entity in gone) {
            entity.components[IntroTitleComponent::class.java]?.closeClips()
            entity.components[InsectComponent::class.java]?.closeClips()
            entity.destroy()
        }
    }

    private fun headingOf(velocity: Vector3): EulerAngles {
        val horizontal = sqrt(velocity.x * velocity.x + velocity.z * velocity.z)
        val yaw = Math.toDegrees(atan2(velocity.x, velocity.z).toDouble()).toFloat()
        // A positive pitch tips +Z downward, so climbing needs a negative one.
        val pitch = (-Math.toDegrees(atan2(velocity.y, horizontal).toDouble()).toFloat()).coerceIn(-MAX_PITCH, MAX_PITCH)
        return EulerAngles(pitch, yaw, 0f)
    }
}

private fun TitleOrbitComponent.enter(next: OrbitStage) {
    stage = next
    stageTime = 0f
}

/** Where [orbit]'s insect is round the title now, bobbing gently up and down. */
private fun orbitPoint(orbit: TitleOrbitComponent): Vector3 {
    val path = orbit.orbit
    val bob = sin((orbit.elapsed + orbit.phase) * 2f * PI.toFloat() * ORBIT_BOB_HZ) * ORBIT_BOB
    return fromTitle(Vector3(cos(orbit.angle) * path.radiusX, path.height + bob, sin(orbit.angle) * path.radiusZ))
}

/** Where [orbit]'s insect flies in from: [ENTER_FROM_SIDE] off the title's right or left, at its orbit's height. */
private fun entryPoint(orbit: TitleOrbitComponent): Vector3 =
    fromTitle(Vector3(if (orbit.fromRight) ENTER_FROM_SIDE else -ENTER_FROM_SIDE, orbit.orbit.height, 0f))

private fun easeOut(t: Float): Float = 1f - (1f - t) * (1f - t)

private fun easeIn(t: Float): Float = t * (0.4f + 0.6f * t)

private fun easeInOut(t: Float): Float = if (t < 0.5f) 2f * t * t else 1f - (-2f * t + 2f).pow(2) / 2f

/** 0 → 1, overshooting past 1 near the end before settling. */
private fun easeOutBack(t: Float): Float {
    val c1 = 1.7f
    val c3 = c1 + 1f
    return 1f + c3 * (t - 1f).pow(3) + c1 * (t - 1f).pow(2)
}

/**
 * The title's centre: [TITLE_DISTANCE] straight ahead of the user — along [titleAhead] — and [TITLE_BELOW_EYES] below their eyes. Placed from where their head is as the
 * intro opens ([anchorIntro]); this is a standing user's.
 */
internal var TITLE_AT = Vector3(0f, 1.5f, -1.4f)

/** Which way the title is from the user, level: the Stage's −Z, the way they faced as it opened, until [anchorIntro] says otherwise. */
private var titleAhead = Vector3(0f, 0f, -1f)

/** The spot [offset] from the title's centre as the user sees it: +X to their right, +Y up, +Z toward them. */
internal fun fromTitle(offset: Vector3): Vector3 =
    TITLE_AT + Vector3(-titleAhead.z, 0f, titleAhead.x) * offset.x + Vector3(0f, offset.y, 0f) - titleAhead * offset.z

/**
 * Places the intro [ahead] of the user's head as it is now, level and one long: the title, and the box the fly comes to buzz
 * in. Head tracking may not have its first pose yet as the Stage opens, so it waits up to
 * [HEAD_WAIT_MS] for one; without it, it keeps a standing user's places.
 */
internal suspend fun anchorIntro(ahead: Vector3) {
    titleAhead = ahead
    var waited = 0L
    while (!HeadInput.tracked() && waited < HEAD_WAIT_MS) {
        delay(HEAD_POLL_MS)
        waited += HEAD_POLL_MS
    }
    if (!HeadInput.tracked()) return
    val head = userHeadPosition()
    TITLE_AT = head + ahead * TITLE_DISTANCE - Vector3(0f, TITLE_BELOW_EYES, 0f)
    val fly = head + ahead * INTRO_FLY_DISTANCE - Vector3(0f, INTRO_FLY_BELOW_EYES, 0f)
    INTRO_ZONE = BoxZone(min = fly - INTRO_FLY_HALF_SIZE, max = fly + INTRO_FLY_HALF_SIZE)
}

/** How far ahead of the user, and below their eyes, the title's centre sits, in meters. */
private const val TITLE_DISTANCE = 1.4f
private const val TITLE_BELOW_EYES = 0.1f

/** The intro fly's box: how far ahead, how far below the eyes its centre is, in meters, and its half sizes. */
private const val INTRO_FLY_DISTANCE = 0.6f
private const val INTRO_FLY_BELOW_EYES = 0.2f
private val INTRO_FLY_HALF_SIZE = Vector3(0.25f, 0.15f, 0.125f)

/** The longest the intro waits for the first head pose, and how often it looks, in ms. */
private const val HEAD_WAIT_MS = 1_500L
private const val HEAD_POLL_MS = 50L

/** The model is about 8.8 × 5 units, ring included: this makes it some 60 cm wide. */
private const val TITLE_SCALE = 0.07f
private const val TITLE_POP_SECONDS = 0.6f

/** How far off to the side of the title an insect starts its entry, in meters, and how long it takes. */
private const val ENTER_FROM_SIDE = 1.0f
internal const val ENTER_SECONDS = 1.4f

/** How the intro insects circle the title, and when each comes on, in seconds after the intro opens. */
internal val MOSQUITO_ORBIT = TitleOrbit(radiusX = 0.42f, radiusZ = 0.22f, height = 0.12f, speed = 1.6f)
internal val FLY_ORBIT = TitleOrbit(radiusX = 0.5f, radiusZ = 0.26f, height = -0.08f, speed = -1.3f)
internal val WASP_ORBIT = TitleOrbit(radiusX = 0.46f, radiusZ = 0.3f, height = 0.02f, speed = 1.1f)
internal const val MOSQUITO_ENTERS_AT = 0f
internal const val FLY_ENTERS_AT = 1.6f
internal const val WASP_ENTERS_AT = 2.1f
/** The fly breaks off for the user as soon as the wasp is on its orbit. */
internal const val FLY_LEAVES_AT = WASP_ENTERS_AT + ENTER_SECONDS + 0.3f

/** How far each insect bobs up and down while circling, in meters, and how often. */
private const val ORBIT_BOB = 0.035f
private const val ORBIT_BOB_HZ = 0.7f

/** The fly on its way to the user: speed in meters per second, how fast it turns, its buzz. */
private const val FLY_OVER_SPEED = 0.45f
private const val FLY_OVER_STEERING = 2.5f
private const val FLY_OVER_WOBBLE = 0.06f
/** Close enough to [INTRO_ZONE]'s centre to start buzzing there. */
private const val FLY_OVER_ARRIVE = 0.08f

/**
 * The mosquito and the wasp leaving once the intro fly is squashed: they pass this far off either
 * side of the head and this far below eye level, in meters, end up this far behind the user, and
 * take this long, in seconds. They shrink away over the last [FLY_PAST_SHRINK] of it.
 */
private const val FLY_PAST_SIDE = 0.45f
private const val FLY_PAST_DROP = -0.05f
private const val FLY_PAST_BEHIND = 1.2f
private const val FLY_PAST_SECONDS = 1.6f
private const val FLY_PAST_SHRINK = 0.2f

/**
 * When the title starts shrinking away, in seconds after the intro fly is squashed — a little before
 * the insects are out of sight behind the user — and how long it takes.
 */
internal const val TITLE_LEAVES_AFTER = 0.5f
internal const val TITLE_LEAVE_SECONDS = 0.4f

private const val MAX_STEP = 0.1f
private const val MAX_PITCH = 15f
/** Below this speed the body keeps its last heading instead of spinning on noise. */
private const val MIN_TURN_SPEED = 0.02f
