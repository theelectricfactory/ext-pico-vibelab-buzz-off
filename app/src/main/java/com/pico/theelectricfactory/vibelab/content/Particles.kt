package com.pico.theelectricfactory.vibelab.content

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.util.Log
import androidx.annotation.DrawableRes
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
import com.pico.theelectricfactory.vibelab.R
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield

/**
 * The particle art: flat stickers with a thick outline. The
 * first three are a happy squash's — SPLAT! — and the red last three an unhappy one's, or a sting's —
 * OUCH! The white ring is every squash's shockwave.
 */
internal enum class ParticleArt(@DrawableRes val drawable: Int) {
    STAR(R.drawable.particle_star),
    SPARKLE(R.drawable.particle_sparkle),
    DOT(R.drawable.particle_dot),
    RING(R.drawable.particle_ring),
    BOLT(R.drawable.particle_bolt),
    SQUIGGLE(R.drawable.particle_squiggle),
    SPIRAL(R.drawable.particle_spiral),
}

/**
 * The particle bursts: little flat stickers flying out of where something happened, each turned to
 * face the user so it reads as flat art floating in the room. A pool of [POOL_SIZE]
 * entities serves every burst — each with a material of its own, since each fades on its own — and
 * a burst with none free takes over the oldest.
 *
 * The art comes as vector drawables, rasterised into [textures], one per sticker, which
 * [ParticlesInput.load] makes beforehand. Alpha-blended, not additive like the glows: the stickers have
 * dark outlines that must stay dark. Built on the main thread under the insects' parent; call
 * [release] when the Stage goes away.
 */
internal class Particles(private val textures: Map<ParticleArt, TextureResource>, parent: Entity) {
    private val mesh = MeshResource.createPlane(1f, 1f).apply { toGlobal() }
    private val pool: List<Entity> =
        List(POOL_SIZE) {
            val material =
                UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
                    setBaseColor(Color4(1f, 1f, 1f, 1f))
                    setCullingMode(MaterialCullingMode.NONE)
                    // Never hiding each other, or what is behind them, by depth.
                    setDepthWrite(false)
                }
            ModelEntity(mesh, material).also { particle ->
                particle.components[ParticleComponent::class.java] = ParticleComponent(material)
                particle.enabled = false
                parent.addChild(particle)
            }
        }
    private var started = 0L

    /**
     * A squash's burst at [at], in the insects' parent space: a white ring blowing out from the hit,
     * and stickers flung outward around it, across the user's view — stars, sparkles and dots for a
     * bad bug, red bolts, squiggles and spirals for a [good] one, the squash that costs points.
     */
    fun splat(at: Vector3, good: Boolean = false) {
        spawn(at, ParticleArt.RING, Vector3(), size = RING_START, ring = true)
        val (right, up, toward) = viewAxes(at)
        val flung = (if (good) OUCH_FLUNG else SPLAT_FLUNG).shuffled()
        flung.forEachIndexed { i, art ->
            // Evenly round the hit, jittered, and a little toward or away from the user for depth.
            val angle = (i + Random.nextFloat() * 0.6f) / flung.size * 2f * PI.toFloat()
            val direction = (right * cos(angle) + up * sin(angle) + toward * randomIn(-0.3f, 0.3f)).normalize()
            val speed = randomIn(SPLAT_SPEED_MIN, SPLAT_SPEED_MAX)
            // The dot is the one small sticker; the rest share a size.
            val size = if (art == ParticleArt.DOT) randomIn(0.018f, 0.026f) else randomIn(0.03f, 0.042f)
            spawn(at + direction * SPLAT_START_OFFSET, art, direction * speed, size)
        }
    }

    /**
     * A sting's burst: red stickers turning up around the edges of the user's view and closing in on
     * its middle, slowing, gone before they reach it — locked to the head, like the sting's flash.
     * A wasp's whole life ([lives] of 1) brings [OUCH_HEAVY] of them, a mosquito's half [OUCH_LIGHT].
     */
    fun ouch(lives: Float) {
        val count = if (lives >= 1f) OUCH_HEAVY else OUCH_LIGHT
        // Mixed round the edge, not grouped by kind.
        val arts = List(count) { OUCH_FLUNG[it % OUCH_FLUNG.size] }.shuffled()
        repeat(count) { i ->
            val angle = (i + Random.nextFloat() * 0.7f) / count * 2f * PI.toFloat()
            val edge = randomIn(0.9f, 1.05f)
            val from = Vector3(cos(angle) * OUCH_EDGE_X * edge, sin(angle) * OUCH_EDGE_Y * edge, 0f)
            // Fast at first, slowing, so it comes to rest [OUCH_REACH] of the way in: the speed that
            // dying away at [SPLAT_DRAG] carries it just that far.
            val velocity = from * (-OUCH_REACH * SPLAT_DRAG)
            val art = arts[i]
            // Staggered: each turns up at its own moment, not all at once.
            spawn(
                Vector3(), art, Vector3(), size = randomIn(0.035f, 0.05f), local = from, localVelocity = velocity,
                delay = randomIn(0f, OUCH_STAGGER),
            )
        }
    }

    fun release() {
        pool.forEach { particle ->
            particle.components[ParticleComponent::class.java]?.material?.close()
            particle.destroy()
        }
        mesh.close()
        textures.values.forEach { it.close() }
    }

    /**
     * A particle from the pool at [at] in the insects' parent space — or, given [local], locked to the
     * head instead: [local] is where it sits across the user's view, in meters on a plane
     * [OUCH_DISTANCE] in front of the eyes, and [localVelocity] how it moves across that plane.
     */
    private fun spawn(
        at: Vector3,
        art: ParticleArt,
        velocity: Vector3,
        size: Float,
        ring: Boolean = false,
        local: Vector3? = null,
        localVelocity: Vector3 = Vector3(),
        delay: Float = 0f,
    ) {
        val particle =
            pool.firstOrNull { it.components[ParticleComponent::class.java]?.active == false }
                ?: pool.minBy { it.components[ParticleComponent::class.java]?.startedAt ?: 0L }
        val state = particle.components[ParticleComponent::class.java] ?: return
        textures[art]?.let(state.material::setBaseColorTexture)
        // One that waits starts unseen: enabled all the same, or the system's query would not find it.
        state.material.setOpacity(if (delay > 0f) 0f else 1f)
        // Locked to the head, it is drawn over everything, like the sting's flash; in the room, it
        // sits behind whatever is nearer.
        state.material.setDepthTest(local == null)
        state.active = true
        state.startedAt = started++
        state.ring = ring
        state.headLocked = local != null
        state.local = local ?: Vector3()
        state.velocity = if (local != null) localVelocity else velocity
        state.size = size
        state.age = 0f
        state.delay = delay
        state.life = if (ring) RING_LIFE else randomIn(SPLAT_LIFE_MIN, SPLAT_LIFE_MAX)
        state.roll = Random.nextFloat() * 360f
        state.spin = if (ring) 0f else randomIn(-SPLAT_SPIN, SPLAT_SPIN)
        particle.components[TransformComponent::class.java]?.apply {
            position = at
            scaleVector = Vector3(size * SPAWN_START_SCALE, size * SPAWN_START_SCALE, 1f)
        }
        particle.enabled = true
    }

    /** Right, up and toward the user, as seen from [at]: the plane a burst spreads across. */
    private fun viewAxes(at: Vector3): Triple<Vector3, Vector3, Vector3> {
        val toward = (userHeadPosition() - at).let { if (it.length() > 0.01f) it.normalize() else Vector3(0f, 0f, 1f) }
        val worldUp = Vector3(0f, 1f, 0f)
        val right = cross(worldUp, toward).let { if (it.length() > 0.01f) it.normalize() else Vector3(1f, 0f, 0f) }
        return Triple(right, cross(toward, right), toward)
    }

}

/**
 * The particles in play, for the squash to burst them. The Stage [load]s them when it opens and
 * [release]s them when it goes; until they are in, a squash bursts nothing.
 *
 * Making a texture can block the main thread for as long as a rendered frame takes while the scene
 * loads — and it must be the main thread, or the texture renders
 * blank. So they are made one at a time, letting the main thread breathe in between.
 */
internal object ParticlesInput {
    @Volatile var particles: Particles? = null
    private var loading: Job? = null

    fun load(context: Context, parent: Entity) {
        loading =
            MainScope().launch {
                val made = mutableMapOf<ParticleArt, TextureResource>()
                try {
                    for (art in ParticleArt.entries) {
                        made[art] = TextureResource(rasterise(context, art.drawable)).apply { toGlobal() }
                        // Lets input and frames through before the next.
                        yield()
                    }
                    particles = Particles(made, parent)
                } catch (failure: Throwable) {
                    made.values.forEach { it.close() }
                    if (failure !is CancellationException) Log.w(TAG, "Particles unavailable", failure)
                }
            }
    }

    fun release() {
        loading?.cancel()
        loading = null
        particles?.release()
        particles = null
    }

    private fun rasterise(context: Context, @DrawableRes id: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(TEXTURE_SIZE, TEXTURE_SIZE, Bitmap.Config.ARGB_8888)
        context.getDrawable(id)?.apply {
            setBounds(0, 0, TEXTURE_SIZE, TEXTURE_SIZE)
            draw(Canvas(bitmap))
        }
        return bitmap
    }
}

private const val TAG = "Particles"

/** One particle's flight; [active] is false while it waits in the pool. */
internal class ParticleComponent(val material: UnlitMaterial) : Component() {
    var active = false
    var startedAt = 0L
    /** The shockwave ring: it grows in place rather than flying. */
    var ring = false
    /**
     * Locked to the head rather than placed in the room: [local] is where it sits across the user's
     * view, and [velocity] how it moves across it.
     */
    var headLocked = false
    var local = Vector3()
    var velocity = Vector3()
    /** Its width, in meters, at full size. */
    var size = 0f
    var age = 0f
    /** Seconds still to wait, hidden, before it turns up and its life starts. */
    var delay = 0f
    var life = 1f
    /** Its turn in its own plane, in degrees, and how fast that turns, in degrees per second. */
    var roll = 0f
    var spin = 0f
}

/**
 * Flies the particles: each pops in a little past its size, coasts outward slowing as it goes and
 * sinking a touch, spinning in its plane and always facing the user, and fades and shrinks away at the
 * end of its life. The ring instead grows from the hit and fades as it does; a head-locked one moves
 * across the user's view rather than through the room.
 */
internal class ParticleSystem : System() {
    override fun update(context: SceneUpdateContext) {
        val dt = context.deltaTime
        val head = userHeadPosition()
        val particles = context.scene.queryEntity(EntityQueryCondition.hasComponent(ParticleComponent::class.java))
        for (particle in particles) {
            val state = particle.components[ParticleComponent::class.java] ?: continue
            if (!state.active) continue
            val transform = particle.components[TransformComponent::class.java] ?: continue
            if (state.delay > 0f) {
                // Waiting its turn, unseen.
                state.delay -= dt
                if (state.delay > 0f) continue
            }
            state.age += dt
            val t = (state.age / state.life).coerceAtMost(1f)
            if (t >= 1f) {
                state.active = false
                particle.enabled = false
                continue
            }

            val size: Float
            val opacity: Float
            if (state.ring) {
                // Blows out fast, slowing, and fades as it goes.
                val spread = 1f - (1f - t) * (1f - t)
                size = state.size + (RING_END - state.size) * spread
                opacity = 1f - t
            } else {
                if (state.headLocked) {
                    state.velocity = state.velocity * exp(-SPLAT_DRAG * dt)
                    state.local = state.local + state.velocity * dt
                    val rotation = userHeadRotation()
                    transform.position =
                        head + rotation.rotateVector(Vector3(state.local.x, state.local.y, -OUCH_DISTANCE))
                } else {
                    state.velocity = state.velocity * exp(-SPLAT_DRAG * dt) + Vector3(0f, -SPLAT_SINK * dt, 0f)
                    transform.position = transform.position + state.velocity * dt
                }
                state.roll += state.spin * dt
                val pop = if (state.age < POP_TIME) popIn(state.age / POP_TIME) else 1f
                val out = ((t - FADE_FROM) / (1f - FADE_FROM)).coerceIn(0f, 1f)
                size = state.size * pop * (1f - SHRINK * out)
                opacity = 1f - out
            }
            transform.scaleVector = Vector3(size, size, 1f)
            state.material.setOpacity(opacity)

            // Face the user: a plane shows its face along +Z; then turn in that plane.
            val toHead = head - transform.position
            val horizontal = sqrt(toHead.x * toHead.x + toHead.z * toHead.z)
            val yaw = Math.toDegrees(atan2(toHead.x, toHead.z).toDouble()).toFloat()
            val pitch = -Math.toDegrees(atan2(toHead.y, horizontal).toDouble()).toFloat()
            transform.eulerAngles = EulerAngles(pitch, yaw, state.roll)
        }
    }

    /** 0 → 1, overshooting to [POP_OVERSHOOT] on the way: the sticker pops out. */
    private fun popIn(u: Float): Float {
        val s = sin(u * PI.toFloat() * 0.5f)
        return SPAWN_START_SCALE + (1f - SPAWN_START_SCALE) * s + (POP_OVERSHOOT - 1f) * sin(u * PI.toFloat())
    }
}

private fun cross(a: Vector3, b: Vector3): Vector3 =
    Vector3(a.y * b.z - a.z * b.y, a.z * b.x - a.x * b.z, a.x * b.y - a.y * b.x)

private fun randomIn(min: Float, max: Float): Float = Random.nextFloat() * (max - min) + min

/** What squashing a bad bug flings out: three each of the stars, sparkles and dots. */
private val SPLAT_FLUNG =
    List(3) { ParticleArt.STAR } + List(3) { ParticleArt.SPARKLE } + List(3) { ParticleArt.DOT }

/** What squashing a good bug — the one that costs points — flings out: three each of the red ones. */
private val OUCH_FLUNG =
    List(3) { ParticleArt.BOLT } + List(3) { ParticleArt.SQUIGGLE } + List(3) { ParticleArt.SPIRAL }

/** Enough for a clap on a swarm: a few bursts at once, ten particles each with the ring. */
private const val POOL_SIZE = 40

/** How fast the stickers leave the hit, in meters per second, and how quickly they slow, per second. */
private const val SPLAT_SPEED_MIN = 0.5f
private const val SPLAT_SPEED_MAX = 0.9f
private const val SPLAT_DRAG = 5f
/** They sink a touch as they slow, in meters per second squared: not a fall, a settle. */
private const val SPLAT_SINK = 0.25f
/** How far out from the hit they start, in meters, so they do not all spawn inside the insect. */
private const val SPLAT_START_OFFSET = 0.02f
/** Seconds each lives, picked at random, and how fast they spin, in degrees per second either way. */
private const val SPLAT_LIFE_MIN = 0.55f
private const val SPLAT_LIFE_MAX = 0.8f
private const val SPLAT_SPIN = 240f

/** The shockwave ring: its width at the hit and at its widest, in meters, and its life in seconds. */
private const val RING_START = 0.03f
private const val RING_END = 0.17f
private const val RING_LIFE = 0.35f

/** A sting's burst: how many stickers a mosquito's half life brings, and a wasp's whole one. */
private const val OUCH_LIGHT = 8
private const val OUCH_HEAVY = 12
/**
 * Where they move across the view: a plane this far in front of the eyes, in meters, like the sting
 * flash's; the edges they start from, half-width and half-height on it, just inside a roughly 100°
 * view; and the share of the way to the middle they cover before stopping.
 */
private const val OUCH_DISTANCE = 0.5f
private const val OUCH_EDGE_X = 0.42f
private const val OUCH_EDGE_Y = 0.32f
private const val OUCH_REACH = 0.45f
/** The longest a sting's sticker waits before turning up, in seconds, so they come one after another. */
private const val OUCH_STAGGER = 0.8f

/** The pop in: seconds, and how far past full size it swells on the way. */
private const val POP_TIME = 0.12f
private const val POP_OVERSHOOT = 1.2f
/** The share of its life after which it fades and shrinks away, and how much it shrinks by. */
private const val FADE_FROM = 0.55f
private const val SHRINK = 0.4f

/** The textures' size, in pixels: plenty for a few centimeters seen from a meter. */
private const val TEXTURE_SIZE = 128
