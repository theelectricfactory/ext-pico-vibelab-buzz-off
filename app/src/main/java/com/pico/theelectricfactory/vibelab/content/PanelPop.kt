package com.pico.theelectricfactory.vibelab.content

import android.os.Handler
import android.os.Looper
import android.util.Log
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.animation.AnimationBindTarget
import com.pico.spatial.core.ecs.animation.EaseType
import com.pico.spatial.core.ecs.animation.TweenAnimation
import com.pico.spatial.core.ecs.resource.AnimationResource
import com.pico.spatial.core.math.Vector3

/*
 * How the panels come and go, after the globe game's: a panel pops in — from small, past full size,
 * a dip below it, then settling, a springy, game-like entrance — and pops out with the same bounce
 * played backwards. The SDK's tween animations run it on the panel entity's scale, so it is the
 * whole panel that bounces, its layers and all.
 */

/** Shows this panel entity, popping it in from [POP_SMALL] to full size. Main thread only. */
internal fun Entity.popIn() {
    hideAfterPop.remove(this)?.let(main::removeCallbacks)
    enabled = true // Before animating: the SDK will not animate a disabled entity.
    if (!playScaleSteps(POP_SMALL, POP_STEPS)) {
        // No animation is no reason to leave the panel shrunk.
        components[TransformComponent::class.java]?.scaleVector = Vector3(1f)
    }
}

/**
 * Pops this panel entity out — the pop-in run backwards, down to [POP_SMALL] — and hides it when the
 * animation ends; at once if it cannot animate, or is already hidden. [then], if given, runs once it
 * is hidden — at once if it already was. Main thread only.
 */
internal fun Entity.popOut(then: (() -> Unit)? = null) {
    if (!enabled || this in hideAfterPop) {
        then?.invoke()
        return
    }
    // Walk the steps backwards: each one now heads for the scale the previous step started from,
    // over the same time, with its easing mirrored.
    val starts = listOf(POP_SMALL) + POP_STEPS.map { it.first }.dropLast(1)
    val reversed =
        POP_STEPS.indices.reversed().map { i -> Triple(starts[i], POP_STEPS[i].second, POP_STEPS[i].third.mirrored()) }
    if (!playScaleSteps(POP_STEPS.last().first, reversed)) {
        enabled = false
        then?.invoke()
        return
    }
    // It stays enabled until the animation ends (the SDK will not animate a disabled entity).
    val hide = Runnable {
        hideAfterPop.remove(this)
        enabled = false
        then?.invoke()
    }
    hideAfterPop[this] = hide
    main.postDelayed(hide, POP_MILLIS)
}

/**
 * A quick bump of a panel already showing — a touch bigger and straight back — as the score panel
 * does when points land. Skipped while it is hidden or popping out. Main thread only.
 */
internal fun Entity.bump() {
    if (!enabled || this in hideAfterPop) return
    playScaleSteps(1f, BUMP_STEPS)
}

/** The bump: the globe game's score bar bounce. */
private val BUMP_STEPS =
    listOf(
        Triple(1.08f, 0.08f, EaseType.EASE_OUT),
        Triple(1f, 0.12f, EaseType.EASE_INOUT),
    )

private val main = Handler(Looper.getMainLooper())

/** The hide each popping-out panel is waiting on, so popping it back in can cancel it. */
private val hideAfterPop = mutableMapOf<Entity, Runnable>()

/**
 * The pop, as (scale, seconds, easing) steps played one after another from [POP_SMALL]: an
 * overshoot past full size, a dip below it, then settling. The globe game's shape, slowed by
 * [POP_SLOWDOWN].
 */
private const val POP_SMALL = 0.4f

/** How much slower than the globe game's pop (0.4 s); raise it for a slower bounce. */
private const val POP_SLOWDOWN = 2f

private val POP_STEPS =
    listOf(
        Triple(1.12f, 0.18f * POP_SLOWDOWN, EaseType.EASE_OUT_CUBIC),
        Triple(0.96f, 0.12f * POP_SLOWDOWN, EaseType.EASE_INOUT),
        Triple(1f, 0.10f * POP_SLOWDOWN, EaseType.EASE_OUT),
    )
private val POP_MILLIS = (POP_STEPS.sumOf { it.second.toDouble() } * 1000).toLong()

/**
 * Plays [steps] on this entity's scale, one after another from [from], with the SDK's tween
 * animations in a sequence. Sets [from] first, so no frame shows the old size. The entity must
 * already be enabled. Returns whether it is playing.
 */
private fun Entity.playScaleSteps(from: Float, steps: List<Triple<Float, Float, EaseType>>): Boolean {
    components[TransformComponent::class.java]?.scaleVector = Vector3(from)
    // A failed play does not always throw: it can hand back an invalid controller instead.
    return runCatching { playAnimation(AnimationResource.sequence(scaleTweens(from, steps))).valid }
        .onFailure { Log.w(TAG, "Panel pop failed", it) }
        .getOrDefault(false)
}

/** [steps] as one scale tween each, chained from [from]. */
private fun scaleTweens(from: Float, steps: List<Triple<Float, Float, EaseType>>): List<AnimationResource> {
    var start = from
    return steps.map { (to, seconds, ease) ->
        val tween =
            AnimationResource.generateWithTweenAnimation(
                TweenAnimation.createTweenAnimation(
                    bindTarget = AnimationBindTarget.bindScale(),
                    from = Vector3(start),
                    to = Vector3(to),
                    duration = seconds,
                    easeType = ease,
                )
            )
        start = to
        tween
    }
}

/** The same curve played backwards: easing out becomes easing in, and vice versa. */
private fun EaseType.mirrored(): EaseType =
    when (this) {
        EaseType.EASE_IN -> EaseType.EASE_OUT
        EaseType.EASE_OUT -> EaseType.EASE_IN
        EaseType.EASE_IN_CUBIC -> EaseType.EASE_OUT_CUBIC
        EaseType.EASE_OUT_CUBIC -> EaseType.EASE_IN_CUBIC
        else -> this
    }

private const val TAG = "PanelPop"
