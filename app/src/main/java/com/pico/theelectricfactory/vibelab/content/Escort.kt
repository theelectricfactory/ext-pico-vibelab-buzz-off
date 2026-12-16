package com.pico.theelectricfactory.vibelab.content

import com.pico.spatial.core.ecs.Component
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.EntityQueryCondition
import com.pico.spatial.core.ecs.SceneUpdateContext
import com.pico.spatial.core.ecs.System
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.Vector3
import kotlin.random.Random
import kotlinx.coroutines.channels.Channel

/*
 * Escorts: a good bug that tags along with an attack, as a trap. Half the time a mosquito or a wasp
 * is picked to attack, a new ladybug — or, one time in three, a butterfly — pops in right by one of
 * the user's ears and flies straight for the attacker at its own slow pace, so a clap at the attacker risks
 * the good bug too. Once the attack is over it flies off, away from the user, and fades out of
 * existence some way off ([Departure]). It is a fresh insect, not one already about, and the spawner does not
 * count it against its type's limit.
 */

/**
 * An attacker an escort flies to: the insect, and the flight it attacks with. Its attack is on
 * while it still flies with that flight — a squash takes it away — at one of the attacking stages.
 * Once it is not, the escort leaves and never looks at it again, so it is never touched after it is
 * destroyed: a squashed insect lies at rest for seconds before it goes.
 */
internal class Leader(val insect: Entity, private val flight: FlightComponent) {
    fun attacking(): Boolean =
        flight.strikeStage in ATTACKING && insect.components[FlightComponent::class.java] === flight
}

/** Marks an escort: the attacker it flies to, and — once the attack is over — its departure. */
internal class EscortComponent(val leader: Leader) : Component() {
    /** Null while the attack lasts; then it is flying off. */
    var departure: Departure? = null
}

/**
 * The escorts asked for: [StrikeToken] offers each attacker as it is picked, from inside the flight
 * system, and [run] — a coroutine, since loading a model suspends — brings the escort in.
 */
internal object Escorts {
    /** An escort asked for [leader], in the round that started at [round] ([PlayClock.startedAt]). */
    private class Request(val leader: Leader, val round: Long)

    private val requests = Channel<Request>(Channel.UNLIMITED)

    /**
     * [insect] has just been picked to attack, with [flight]: [ESCORT_CHANCE] of the time, a good bug
     * comes along.
     */
    fun offer(insect: Entity, flight: FlightComponent) {
        if (Random.nextFloat() < ESCORT_CHANCE) requests.trySend(Request(Leader(insect, flight), PlayClock.startedAt))
    }

    /**
     * Brings in each escort asked for, popping in by one of the user's ears, at random. One asked for in an
     * earlier round, or for an attack already over, is skipped. Runs until the calling coroutine is
     * cancelled, with the round.
     */
    suspend fun run(parent: Entity) {
        for (request in requests) {
            // Asked for in a round since cleared away — its attacker may be gone — or too late.
            if (request.round != PlayClock.startedAt || Game.phase != GamePhase.PLAYING) continue
            val leader = request.leader
            if (!leader.attacking()) continue
            val type = if (Random.nextFloat() < ESCORT_BUTTERFLY_SHARE) InsectType.BUTTERFLY else InsectType.LADYBUG
            val side = if (Random.nextBoolean()) 1f else -1f
            val forward = userHeadForward()
            val right = Vector3(-forward.z, 0f, forward.x)
            val position =
                userHeadPosition() + forward * ESCORT_EAR_AHEAD + right * (side * ESCORT_EAR_SIDE) +
                    Vector3(0f, ESCORT_EAR_DROP, 0f)
            val escort = spawnInsect(parent, type, position)
            // The round can end while the model loads.
            if (Game.phase != GamePhase.PLAYING) {
                escort.components[InsectComponent::class.java]?.closeClips()
                escort.destroy()
                continue
            }
            escort.components[EscortComponent::class.java] = EscortComponent(leader)
        }
    }
}

/** On an attack: on the way to the face, at it, or lunging. */
internal val ATTACKING = setOf(StrikeStage.APPROACH, StrikeStage.TAUNT, StrikeStage.WINDUP, StrikeStage.LUNGE)

/**
 * Where an escort heads now, from [position]: straight for the attacker while the attack lasts, then
 * away ([Departure.goal]). [InsectFlightSystem] flies it there in its own manner.
 */
internal fun EscortComponent.goal(position: Vector3): Vector3 {
    departure?.let { return it.goal(position) }
    return leader.insect.components[TransformComponent::class.java]?.position ?: position
}

/**
 * Runs each escort's life outside its flight: sends it off ([Departure]) once its attacker's attack
 * is over — it recovered, was squashed, or was called off — and destroys it once it has gone. A
 * squashed escort is an ordinary dead bug, and stops being an escort.
 */
internal class EscortSystem : System() {
    override fun update(context: SceneUpdateContext) {
        // Frozen while the settings or the confirm panel is up over a round: see Game.paused.
        if (Game.paused) return
        val dt = context.deltaTime
        val escorts = context.scene.queryEntity(EntityQueryCondition.hasComponent(EscortComponent::class.java))
        val squashed = mutableListOf<Entity>()
        val gone = mutableListOf<Entity>()
        for (insect in escorts) {
            val escort = insect.components[EscortComponent::class.java] ?: continue
            if (!insect.components.has(FlightComponent::class.java)) {
                squashed += insect
                continue
            }
            val departure =
                escort.departure ?: run {
                    if (escort.leader.attacking()) return@run null
                    Departure().also { escort.departure = it }
                } ?: continue
            val transform = insect.components[TransformComponent::class.java] ?: continue
            val type = insect.components[InsectComponent::class.java]?.type ?: continue
            if (departure.step(insect, transform, type, dt)) gone += insect
        }
        // Changed after the query loop, not while iterating it.
        for (insect in squashed) insect.components.remove(EscortComponent::class.java)
        for (insect in gone) {
            insect.components[InsectComponent::class.java]?.closeClips()
            insect.destroy()
        }
    }
}

/** How often an attack brings an escort, and how often that escort is a butterfly rather than a ladybug. */
private const val ESCORT_CHANCE = 0.5f
private const val ESCORT_BUTTERFLY_SHARE = 1f / 3f

/**
 * Where an escort pops in, in meters from the middle of the head: out to one side, by the ear, a touch
 * ahead of it so it is at the edge of view rather than behind it, and about at ear height.
 */
private const val ESCORT_EAR_SIDE = 0.18f
private const val ESCORT_EAR_AHEAD = 0.05f
private const val ESCORT_EAR_DROP = -0.03f
