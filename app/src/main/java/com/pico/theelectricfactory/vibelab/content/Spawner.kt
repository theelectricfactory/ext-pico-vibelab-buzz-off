package com.pico.theelectricfactory.vibelab.content

import com.pico.spatial.core.ecs.Component
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.EntityQueryCondition
import com.pico.spatial.core.ecs.SceneUpdateContext
import com.pico.spatial.core.ecs.System
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.Vector3
import kotlin.math.pow
import kotlin.random.Random

/**
 * Fills the zone with insects progressively: one every [SPAWN_INTERVAL_MIN]–[SPAWN_INTERVAL_MAX]
 * seconds, at a random point around the user, low down or up high ([AroundUser.spawnPoint]), never
 * more of a type than its [InsectType.maxAlive].
 *
 * The type is drawn among those with room left, weighted by how much room each has, so the scarce
 * ones (wasps, butterflies) show up less often than mosquitoes. Squashing one frees its slot. Runs
 * until the calling coroutine is cancelled — loading is suspending, so this lives in a coroutine
 * rather than an ECS system.
 */
internal suspend fun runInsectSpawner(parent: Entity) {
    // The tutorial brings its own insects in, until its attack.
    Tutorial.awaitCrowd()
    gameDelay(FIRST_SPAWN_DELAY_MS)
    while (true) {
        val alive =
            parent
                .getChildren()
                // Only live flyers count: squashed ones are on their way out, and an attack's escort and the tutorial's insects are extra.
                .filter {
                    it.components.has(FlightComponent::class.java) &&
                        !it.components.has(EscortComponent::class.java) &&
                        !it.components.has(TutorialComponent::class.java)
                }
                .mapNotNull { it.components[InsectComponent::class.java]?.type }
                .groupingBy { it }
                .eachCount()
        val openSlots =
            InsectType.entries.flatMap { type ->
                List((type.maxAlive - (alive[type] ?: 0)).coerceAtLeast(0)) { type }
            }
        // The phase can turn while a load is under way; spawn nothing once the round is over.
        if (Game.phase == GamePhase.PLAYING) {
            // In the user's room, not behind one of its walls.
            openSlots.randomOrNull()?.let { spawnInsect(parent, it, Room.pick(parent, userHeadPosition()) { AroundUser.spawnPoint() }) }
        }

        val interval = Random.nextLong(SPAWN_INTERVAL_MIN_MS, SPAWN_INTERVAL_MAX_MS)
        gameDelay(interval)
    }
}

/** Added to a fresh insect; drives its scale-in. */
internal class SpawningComponent : Component() {
    var elapsed = 0f
}

/**
 * Grows each fresh insect from nothing to its full [InsectType.scale] over [SPAWN_GROW_TIME], with a
 * small overshoot so it reads as popping out of somewhere rather than fading in. It flies meanwhile.
 */
internal class InsectSpawnSystem : System() {
    override fun update(context: SceneUpdateContext) {
        // Frozen while the settings or the confirm panel is up over a round: see Game.paused.
        if (Game.paused) return
        val spawning =
            context.scene.queryEntity(EntityQueryCondition.hasComponent(SpawningComponent::class.java))
        val done = mutableListOf<Entity>()
        for (insect in spawning) {
            val spawn = insect.components[SpawningComponent::class.java] ?: continue
            val type = insect.components[InsectComponent::class.java]?.type ?: continue
            spawn.elapsed += context.deltaTime
            val t = (spawn.elapsed / SPAWN_GROW_TIME).coerceAtMost(1f)
            insect.components[TransformComponent::class.java]?.scaleVector =
                Vector3(type.scale * easeOutBack(t).coerceAtLeast(SPAWN_START_SCALE))
            if (t >= 1f) done += insect
        }
        // Removed after the query loop, not while iterating it.
        for (insect in done) insect.components.remove(SpawningComponent::class.java)
    }

    /** 0 → 1, overshooting past 1 near the end before settling. */
    private fun easeOutBack(t: Float): Float {
        val c1 = SPAWN_OVERSHOOT
        val c3 = c1 + 1f
        return 1f + c3 * (t - 1f).pow(3) + c1 * (t - 1f).pow(2)
    }
}

/** Fraction of full size an insect starts at: small enough to read as nothing, never exactly zero. */
internal const val SPAWN_START_SCALE = 0.01f

private const val SPAWN_GROW_TIME = 0.45f

/** How far the scale-in overshoots; 1.7 peaks about 10% over full size. */
private const val SPAWN_OVERSHOOT = 1.7f

private const val FIRST_SPAWN_DELAY_MS = 1_000L
private const val SPAWN_INTERVAL_MIN_MS = 500L
private const val SPAWN_INTERVAL_MAX_MS = 2_000L
