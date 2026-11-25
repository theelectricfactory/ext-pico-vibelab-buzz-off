package com.pico.theelectricfactory.vibelab.content

import android.graphics.Bitmap
import com.pico.spatial.core.ecs.Component
import com.pico.spatial.core.ecs.Entity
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
import com.pico.spatial.core.math.Vector3
import kotlin.math.sqrt

/**
 * The pain flash when a sting lands: the edges of the user's view flash red, then fade.
 *
 * A vignette locked to the head: a large plane [STING_DISTANCE] in front of the eyes, moved with the
 * head's full pose every frame so it always covers the view, red at its rim and clear in the middle
 * so the insects stay visible. Alpha-blended rather than added: red added onto the bright room barely
 * shows, while blended over it the room turns red. Drawn over everything. It shows only for the
 * moment of a flash — head-locked content is the kind that makes people queasy when it lingers.
 *
 * Built on the main thread under the insects' parent; call [release] when the Stage goes away.
 */
internal class StingFlash(parent: Entity, bitmap: Bitmap = bitmap()) {
    private val texture = TextureResource(bitmap)
    private val mesh = MeshResource.createPlane(1f, 1f)
    val material =
        UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
            setBaseColorTexture(texture)
            setBaseColor(Color4(1f, 1f, 1f, 1f))
            setCullingMode(MaterialCullingMode.NONE)
            // Over everything, insects included, and never hiding what is behind it.
            setDepthTest(false)
            setDepthWrite(false)
        }
    val entity: Entity =
        ModelEntity(mesh, material).also {
            it.components[StingFlashComponent::class.java] = StingFlashComponent()
            it.components[TransformComponent::class.java]?.scaleVector =
                Vector3(STING_WIDTH, STING_HEIGHT, 1f)
            it.enabled = false
            parent.addChild(it)
        }

    /**
     * Starts a flash for a sting costing [lives]: a wasp's whole life gets [WASP_FLASH], two hard
     * flashes and a long fade; a mosquito's half gets [MOSQUITO_FLASH], one. A new sting restarts it.
     */
    fun trigger(lives: Float) {
        val flash = entity.components[StingFlashComponent::class.java] ?: return
        flash.envelope = if (lives >= 1f) WASP_FLASH else MOSQUITO_FLASH
        flash.elapsed = 0f
        flash.active = true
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
         * Clear in the middle, solid red from [STING_FULL_RADIUS] out, with a smooth ramp between so
         * there is no visible edge where the red begins. The colour is solid throughout; only the
         * alpha ramps, as alpha blending wants.
         */
        fun bitmap(): Bitmap {
            val size = STING_TEXTURE_SIZE
            val pixels = IntArray(size * size)
            val half = (size - 1) / 2f
            for (y in 0 until size) {
                for (x in 0 until size) {
                    val dx = (x - half) / half
                    val dy = (y - half) / half
                    val r = sqrt(dx * dx + dy * dy)
                    val t = ((r - STING_CLEAR_RADIUS) / (STING_FULL_RADIUS - STING_CLEAR_RADIUS)).coerceIn(0f, 1f)
                    val edge = t * t * (3f - 2f * t)
                    val a = (edge * STING_MAX_ALPHA * 255).toInt()
                    val red = 255
                    val green = (STING_GREEN * 255).toInt()
                    pixels[y * size + x] = (a shl 24) or (red shl 16) or (green shl 8)
                }
            }
            return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
        }
    }
}

/** The flash in play, for [Lives] to trigger and [StingFlashSystem] to run; set by the Stage. */
internal object StingFlashInput {
    @Volatile var flash: StingFlash? = null
}

/** The flash's state: how hard and how long this one is, and how far along it is. */
internal class StingFlashComponent : Component() {
    var active = false
    var envelope = MOSQUITO_FLASH
    var elapsed = 0f
}

/**
 * How bright a flash is over time: points of (seconds, brightness 0–1), eased smoothly from one to
 * the next. The flash ends at the last point, which should be at 0.
 */
internal class FlashEnvelope(private vararg val keys: Pair<Float, Float>) {
    val duration: Float = keys.last().first

    fun at(t: Float): Float {
        if (t <= keys.first().first) return keys.first().second
        for (i in 0 until keys.size - 1) {
            val (t0, l0) = keys[i]
            val (t1, l1) = keys[i + 1]
            if (t < t1) {
                val u = (t - t0) / (t1 - t0)
                return l0 + (l1 - l0) * u * u * (3f - 2f * u)
            }
        }
        return keys.last().second
    }
}

/**
 * Runs the flash: keeps the vignette locked in front of the eyes, and sets its brightness from the
 * sting's [FlashEnvelope] — a quick rise and a slow fade for a mosquito, two hard flashes and a
 * longer fade for a wasp.
 */
internal class StingFlashSystem : System() {
    override fun update(context: SceneUpdateContext) {
        val flash = StingFlashInput.flash ?: return
        val state = flash.entity.components[StingFlashComponent::class.java] ?: return
        if (!state.active) return
        state.elapsed += context.deltaTime
        val t = state.elapsed
        if (t >= state.envelope.duration) {
            state.active = false
            flash.entity.enabled = false
            return
        }

        // Locked to the head: in front of the eyes along their full gaze, square to it.
        val rotation = userHeadRotation()
        val transform = flash.entity.components[TransformComponent::class.java] ?: return
        transform.position = userHeadPosition() + rotation.rotateVector(Vector3(0f, 0f, -STING_DISTANCE))
        transform.quaternion = rotation

        flash.material.setOpacity(state.envelope.at(t).coerceIn(0f, 1f))
        flash.entity.enabled = true
    }
}

/** How far in front of the eyes the vignette sits, in meters, and its size there. */
private const val STING_DISTANCE = 0.5f
/** Wide and tall enough to fill the headset's roughly 100° field of view at [STING_DISTANCE]. */
private const val STING_WIDTH = 1.4f
private const val STING_HEIGHT = 1.2f

/** A mosquito's sting: a quick rise to a strong red, then a slow fade. Seconds to brightness. */
private val MOSQUITO_FLASH = FlashEnvelope(0f to 0f, 0.08f to 1f, 0.4f to 0.85f, 1.4f to 0f)

/**
 * A wasp's sting: two hard flashes — full, a dip almost to nothing, full again — then a longer,
 * slower fade than a mosquito's. Seconds to brightness.
 */
private val WASP_FLASH = FlashEnvelope(0f to 0f, 0.06f to 1f, 0.18f to 0.2f, 0.3f to 1f, 1.8f to 0f)

/**
 * Where the red begins and where it is full, 0–1 of the way to the edge: full well inside the view,
 * since the plane's own edge sits past what the headset shows.
 */
private const val STING_CLEAR_RADIUS = 0.15f
private const val STING_FULL_RADIUS = 0.75f
/** The red's opacity where it is full, at the flash's peak: strong, but the room still shows through. */
private const val STING_MAX_ALPHA = 0.8f
/** A touch of orange in the red; 0–1 of red. */
private const val STING_GREEN = 0.08f
private const val STING_TEXTURE_SIZE = 256
