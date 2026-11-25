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
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The bug spray's protection, as the user sees it: the edges of their view glow green, pulsing slowly
 * and evenly, for as long as [PowerUpEffects.shielded] lasts.
 *
 * Built like [StingFlash] — a vignette locked to the head, alpha-blended over the room and drawn over
 * everything — but calm where the sting is sharp: green, clear across the middle, fading in and out
 * gently and breathing at [SHIELD_PULSE_HZ] rather than flashing. It lingers longer than a flash, so
 * it leaves the centre of the view alone.
 *
 * Built on the main thread under the insects' parent; call [release] when the Stage goes away.
 */
internal class ShieldGlow(parent: Entity, bitmap: Bitmap = bitmap()) {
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
            it.components[ShieldGlowComponent::class.java] = ShieldGlowComponent()
            it.components[TransformComponent::class.java]?.scaleVector = Vector3(SHIELD_WIDTH, SHIELD_HEIGHT, 1f)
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
         * Clear across the middle, solid green from [SHIELD_FULL_RADIUS] out, with a smooth ramp between
         * and no visible edge. Only the alpha ramps, as alpha blending wants.
         */
        fun bitmap(): Bitmap {
            val size = SHIELD_TEXTURE_SIZE
            val pixels = IntArray(size * size)
            val half = (size - 1) / 2f
            for (y in 0 until size) {
                for (x in 0 until size) {
                    val dx = (x - half) / half
                    val dy = (y - half) / half
                    val r = sqrt(dx * dx + dy * dy)
                    val t = ((r - SHIELD_CLEAR_RADIUS) / (SHIELD_FULL_RADIUS - SHIELD_CLEAR_RADIUS)).coerceIn(0f, 1f)
                    val edge = t * t * (3f - 2f * t)
                    val a = (edge * SHIELD_MAX_ALPHA * 255).toInt()
                    val red = (SHIELD_RED * 255).toInt()
                    val green = (SHIELD_GREEN * 255).toInt()
                    val blue = (SHIELD_BLUE * 255).toInt()
                    pixels[y * size + x] = (a shl 24) or (red shl 16) or (green shl 8) or blue
                }
            }
            return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
        }
    }
}

/** The glow in play, for [ShieldGlowSystem]; set by the Stage while it runs. */
internal object ShieldGlowInput {
    @Volatile var glow: ShieldGlow? = null
}

/** The glow's own clock, for the pulse. */
internal class ShieldGlowComponent : Component() {
    var elapsed = 0f
}

/**
 * Runs the glow: shown while the bug spray lasts, locked in front of the eyes, fading in over
 * [SHIELD_FADE_IN], breathing between [SHIELD_LOW] and [SHIELD_HIGH], and fading out over the last
 * [SHIELD_FADE_OUT] seconds so the user feels the protection running out.
 */
internal class ShieldGlowSystem : System() {
    override fun update(context: SceneUpdateContext) {
        val glow = ShieldGlowInput.glow ?: return
        val state = glow.entity.components[ShieldGlowComponent::class.java] ?: return
        val left = PowerUpEffects.shieldLeft
        if (left <= 0f) {
            state.elapsed = 0f
            glow.entity.enabled = false
            return
        }
        state.elapsed += context.deltaTime
        val t = state.elapsed

        val rotation = userHeadRotation()
        val transform = glow.entity.components[TransformComponent::class.java] ?: return
        transform.position = userHeadPosition() + rotation.rotateVector(Vector3(0f, 0f, -SHIELD_DISTANCE))
        transform.quaternion = rotation

        val level = smooth((t / SHIELD_FADE_IN).coerceAtMost(1f)) * smooth((left / SHIELD_FADE_OUT).coerceAtMost(1f))
        // Starts at the low point, so the first breath swells in rather than jumping.
        val breath = 0.5f - 0.5f * cos(t * 2f * PI.toFloat() * SHIELD_PULSE_HZ)
        glow.material.setOpacity(level * (SHIELD_LOW + (SHIELD_HIGH - SHIELD_LOW) * breath))
        glow.entity.enabled = true
    }

    private fun smooth(u: Float): Float = u * u * (3f - 2f * u)
}

/** Where the vignette sits and how big it is: as [StingFlash]'s, filling the view at that distance. */
private const val SHIELD_DISTANCE = 0.5f
private const val SHIELD_WIDTH = 1.4f
private const val SHIELD_HEIGHT = 1.2f

/** A fresh, minty green, 0–1 per channel. */
private const val SHIELD_RED = 0.3f
private const val SHIELD_GREEN = 1f
private const val SHIELD_BLUE = 0.55f

/** Where the green begins and where it is full, 0–1 of the way to the edge: a wider clear middle than the sting's. */
private const val SHIELD_CLEAR_RADIUS = 0.3f
private const val SHIELD_FULL_RADIUS = 0.8f
/** The green's opacity where it is full, at the top of a breath. */
private const val SHIELD_MAX_ALPHA = 0.75f

/** Breaths per second, slow and even, and how bright it gets at the bottom and top of each, 0–1. */
private const val SHIELD_PULSE_HZ = 0.6f
private const val SHIELD_LOW = 0.55f
private const val SHIELD_HIGH = 1f

/** Seconds it takes to fade in, and the last seconds over which it fades out. */
private const val SHIELD_FADE_IN = 0.5f
private const val SHIELD_FADE_OUT = 1.2f

private const val SHIELD_TEXTURE_SIZE = 256
