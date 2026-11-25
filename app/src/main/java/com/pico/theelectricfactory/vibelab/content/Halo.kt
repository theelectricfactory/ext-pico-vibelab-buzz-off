package com.pico.theelectricfactory.vibelab.content

import android.graphics.Bitmap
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
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The red glow around the insect that is about to attack, so the user can tell it from the rest.
 *
 * Headsets have no bloom, so a bright material alone would only read as a red insect. This is a
 * halo instead: a flat disc of red that fades to nothing at its edge, added onto whatever is behind
 * it, always turned to face the user and sitting just behind the insect. Only one insect attacks at
 * a time ([StrikeToken]), so one halo serves.
 *
 * Built on the main thread under the insects' parent; call [release] when the Stage goes away.
 */
internal class Halo(parent: Entity, bitmap: Bitmap = bitmap()) {
    private val texture = TextureResource(bitmap)
    private val mesh = MeshResource.createPlane(1f, 1f)
    val material =
        UnlitMaterial.create(BlendingMode.ADD).apply {
            setBaseColorTexture(texture)
            setBaseColor(Color4(1f, 1f, 1f, 1f))
            // Seen from either side, and never hiding what is behind it.
            setCullingMode(MaterialCullingMode.NONE)
            setDepthWrite(false)
        }
    val entity: Entity =
        ModelEntity(mesh, material).also {
            it.components[HaloComponent::class.java] = HaloComponent()
            it.enabled = false
            parent.addChild(it)
        }

    fun release() {
        entity.destroy()
        material.close()
        mesh.close()
        texture.close()
    }

    // Pure: no state, so it may run on any thread, ahead of the class itself.
    companion object {
        /**
         * A soft disc: red at the centre fading smoothly to black and transparent at the rim, so added
         * onto the scene it reads as a glow with no visible edge.
         */
        fun bitmap(): Bitmap {
            val size = HALO_TEXTURE_SIZE
            val pixels = IntArray(size * size)
            val half = (size - 1) / 2f
            for (y in 0 until size) {
                for (x in 0 until size) {
                    val dx = (x - half) / half
                    val dy = (y - half) / half
                    val r = sqrt(dx * dx + dy * dy).coerceAtMost(1f)
                    val fall = (1f - r) * (1f - r)
                    val a = (fall * 255).toInt()
                    val red = (fall * 255).toInt()
                    val green = (fall * HALO_GREEN * 255).toInt()
                    val blue = (fall * HALO_BLUE * 255).toInt()
                    pixels[y * size + x] = (a shl 24) or (red shl 16) or (green shl 8) or blue
                }
            }
            return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
        }
    }
}

/** The halo in play, for [HaloSystem]; set by the Stage while it runs. */
internal object HaloInput {
    @Volatile var halo: Halo? = null
}

/** Marks the halo entity; holds how strongly it glows now, eased toward each stage's level. */
internal class HaloComponent : Component() {
    var intensity = 0f
    var elapsed = 0f
}

/**
 * Puts the halo on the insect that is attacking, and makes it glow by stage: faint as it flies up,
 * a slow pulse while it taunts, a fast hard pulse as it winds up, full through the lunge, then it
 * fades out. With no attacker it fades and hides.
 */
internal class HaloSystem : System() {
    override fun update(context: SceneUpdateContext) {
        val halo = HaloInput.halo ?: return
        val state = halo.entity.components[HaloComponent::class.java] ?: return
        val dt = context.deltaTime
        state.elapsed += dt

        val attacker =
            context.scene
                .queryEntity(EntityQueryCondition.hasComponent(FlightComponent::class.java))
                .firstOrNull { insect ->
                    val flight = insect.components[FlightComponent::class.java]
                    flight != null && flight.style is FlightStyle.Strike && flight.strikeStage in GLOWING
                }
        val stage = attacker?.components?.get(FlightComponent::class.java)?.strikeStage

        val t = state.elapsed
        val target =
            when (stage) {
                StrikeStage.APPROACH -> HALO_APPROACH
                StrikeStage.TAUNT -> HALO_TAUNT + HALO_TAUNT_PULSE * pulse(t, HALO_TAUNT_HZ)
                StrikeStage.WINDUP -> HALO_WINDUP + HALO_WINDUP_PULSE * pulse(t, HALO_WINDUP_HZ)
                StrikeStage.LUNGE -> 1f
                else -> 0f
            }
        state.intensity += (target - state.intensity) * (1f - exp(-HALO_EASE * dt))

        halo.material.setOpacity(state.intensity.coerceIn(0f, 1f))
        // No attacker (it recovered, or was squashed): fade out where it is, then hide.
        if (attacker == null) {
            if (state.intensity < HALO_HIDE_BELOW) halo.entity.enabled = false
            return
        }
        val insect = attacker.components[TransformComponent::class.java] ?: return
        val type = attacker.components[InsectComponent::class.java]?.type ?: return
        val transform = halo.entity.components[TransformComponent::class.java] ?: return
        halo.entity.enabled = state.intensity >= HALO_HIDE_BELOW

        // Just behind the insect as the user sees it, so the glow surrounds rather than covers it.
        val head = userHeadPosition()
        val away = (insect.position - head).normalize()
        transform.position = insect.position + away * HALO_BEHIND
        // Sized to the insect: its model is about 15 cm long at scale 1.
        val size = (type.scale * INSECT_LENGTH * HALO_SIZE).coerceAtLeast(HALO_MIN_SIZE)
        transform.scaleVector = Vector3(size * (0.85f + 0.15f * state.intensity))
        // Face the user: a plane shows its face along +Z.
        val toHead = head - transform.position
        val horizontal = sqrt(toHead.x * toHead.x + toHead.z * toHead.z)
        val yaw = Math.toDegrees(atan2(toHead.x, toHead.z).toDouble()).toFloat()
        val pitch = -Math.toDegrees(atan2(toHead.y, horizontal).toDouble()).toFloat()
        transform.eulerAngles = EulerAngles(pitch, yaw, 0f)
    }

    /** 0 → 1 → 0 at [hz] beats per second. */
    private fun pulse(t: Float, hz: Float): Float = 0.5f + 0.5f * sin(t * 2f * PI.toFloat() * hz)
}

/** The stages that glow: from the moment it heads for the user to the end of its lunge. */
private val GLOWING = setOf(StrikeStage.APPROACH, StrikeStage.TAUNT, StrikeStage.WINDUP, StrikeStage.LUNGE)

/** How bright the halo is in each stage, 0–1, and how much and how fast it pulses. */
private const val HALO_APPROACH = 0.5f
private const val HALO_TAUNT = 0.6f
private const val HALO_TAUNT_PULSE = 0.3f
private const val HALO_TAUNT_HZ = 1.2f
private const val HALO_WINDUP = 0.8f
private const val HALO_WINDUP_PULSE = 0.3f
private const val HALO_WINDUP_HZ = 6f

/** How quickly the glow eases toward each stage's level, per second. */
private const val HALO_EASE = 8f
/** Below this the halo is hidden outright. */
private const val HALO_HIDE_BELOW = 0.02f

/** The halo's diameter as a multiple of the insect's length, with a floor for tiny insects. */
private const val HALO_SIZE = 3.6f
private const val HALO_MIN_SIZE = 0.12f
/** The models' length at scale 1, in meters. */
private const val INSECT_LENGTH = 0.15f
/** How far behind the insect it sits, along the user's line of sight, in meters. */
private const val HALO_BEHIND = 0.03f

/** A touch of orange in the red, so it reads warm rather than flat; 0–1 of red. */
private const val HALO_GREEN = 0.12f
private const val HALO_BLUE = 0.06f
private const val HALO_TEXTURE_SIZE = 128
