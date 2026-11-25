package com.pico.theelectricfactory.vibelab.content

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.Vector3

/**
 * An insect flying off for good — an escort once its attack is over: straight away from the user,
 * level, and once it is [DEPART_GONE_DISTANCE] from them, or has been going for [DEPART_MAX_TIME], it
 * shrinks out of existence over [DEPART_VANISH_TIME].
 * [InsectFlightSystem] flies it toward [goal]; its owner's system calls [step] and destroys it once
 * that says it has gone.
 */
internal class Departure {
    /** Seconds since it started leaving. */
    private var leftFor = 0f
    /** Seconds into its fade out of existence, or null while it has not started. */
    private var vanishing: Float? = null

    /** Where it heads from [position]: straight away from the user, at its own height, past where it fades. */
    fun goal(position: Vector3): Vector3 {
        val head = userHeadPosition()
        val flat = Vector3(position.x - head.x, 0f, position.z - head.z)
        val away = if (flat.length() > 0.01f) flat.normalize() else userHeadForward()
        return Vector3(head.x, position.y, head.z) + away * (DEPART_GONE_DISTANCE + 1f)
    }

    /**
     * Advances the departure of [insect], a [type] whose transform is [transform], by [dt] seconds:
     * starts its fade once it is far enough or has been going long enough, and shrinks it. True once it
     * has gone, for the caller to close its clips and destroy it — after its query loop.
     */
    fun step(insect: Entity, transform: TransformComponent, type: InsectType, dt: Float): Boolean {
        leftFor += dt
        if (vanishing == null) {
            val head = userHeadPosition()
            val position = transform.position
            val far = Vector3(position.x - head.x, 0f, position.z - head.z).length() >= DEPART_GONE_DISTANCE
            if (!far && leftFor < DEPART_MAX_TIME) return false
            vanishing = 0f
            // A scale-in still under way would fight the shrink.
            insect.components.remove(SpawningComponent::class.java)
        }
        val k = ((vanishing ?: 0f) + dt).also { vanishing = it } / DEPART_VANISH_TIME
        val left = 1f - k.coerceAtMost(1f).let { it * it }
        transform.scaleVector = Vector3(type.scale * left.coerceAtLeast(SPAWN_START_SCALE))
        return k >= 1f
    }
}

/** How far from the user, in meters, a departing insect fades out — or after how many seconds, at most. */
private const val DEPART_GONE_DISTANCE = 2.5f
private const val DEPART_MAX_TIME = 10f

/** Seconds its fade out of existence takes. */
private const val DEPART_VANISH_TIME = 0.4f
