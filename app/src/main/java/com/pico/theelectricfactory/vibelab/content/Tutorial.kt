package com.pico.theelectricfactory.vibelab.content

import com.pico.spatial.core.ecs.Component
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.EntityQueryCondition
import com.pico.spatial.core.ecs.SceneUpdateContext
import com.pico.spatial.core.ecs.System
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.Vector3
import kotlin.random.Random
import kotlinx.coroutines.delay

/*
 * The tutorial: the opening of the first round ever, a script played once — or skipped, by starting the
 * round over — and kept as seen on the device ([Progress.tutorialSeen]).
 * One at a time a fly, a mosquito, a wasp and a ladybug fly in from one side and hover in front of
 * the user, each until it is squashed — the ladybug to show that good bugs cost points. The first one
 * squashed wins the first badge, shown there and then. After the ladybug three or four bugs come in
 * together, and with them in front of the user, a citronella candle within reach to slow them down: the
 * game freezes until it is touched ([Game.holdFor]), and once its rings have spread, a card tells that the
 * bugs are slow for a few seconds ([Tip.SLOWING]). Once they are gone, a bubble tells that the rank on
 * the HUD can be tapped ([RankHint]), and the missions come in and are read. Last, a card tells which bugs
 * sting and what to do about it ([Tip.ATTACKS]), and a mosquito attacks for real, dodging the user's hands as at the game's hardest. Only the first three buzz. An insect left
 * unsquashed for [TUTORIAL_WAIT] seconds flies off out of view, silent, and stays on as one of the game's;
 * the script goes on regardless.
 *
 * The round is on throughout — the clock runs and squashes score — but the power-ups and the attacks
 * hold off until it is over, and the difficulty and the attack timing count from then
 * ([Tutorial.progressSeconds]). The spawner holds off only until the attack, so the room is already
 * filling up by the time it is over.
 */

/** How a tutorial insect is moving: flying in, hovering in its box, or flying off unsquashed. */
internal enum class TutorialMove { ARRIVING, HOVERING, LEAVING }

/**
 * Marks a tutorial insect: the box in front of the user it hovers in, whether it [buzzes] while there,
 * and how it is moving now.
 */
internal class TutorialComponent(val zone: BoxZone, val buzzes: Boolean) : Component() {
    @Volatile var move = TutorialMove.ARRIVING
    /** Where it flies off to once sent off unsquashed — out of the user's view — and for how long so far. */
    var exit: Vector3? = null
    var leftFor = 0f
}

/** Where a tutorial insect flying in or off heads: its box, or its way out. */
internal fun TutorialComponent.goal(): Vector3 = exit ?: zone.center

internal object Tutorial {
    /** Whether the round about to start opens with the tutorial: only the first one ever. */
    @Volatile var pending = false
        private set

    /** Whether it is playing now. */
    @Volatile var running = false
        private set

    /** Whether the power-ups and the attacks hold off: the tutorial is on, or about to be. */
    val holding: Boolean
        get() = pending || running

    /** Whether it has got to the attack, from when the spawner may fill the room. */
    @Volatile private var crowding = false

    /** Whether it has got to the missions, which wait for it. */
    @Volatile private var missionsDue = false

    /** Whether the spawner holds off: the tutorial is about to start, or on and short of the attack. */
    private val spawnerHolding: Boolean
        get() = pending || (running && !crowding)

    /** Bumped by [stop], so a script still running from before gives up. */
    @Volatile private var session = 0

    /** The round it last ended in ([PlayClock.startedAt]), and how many seconds into it. */
    private var endedRound = 0L
    private var endedAt = 0L

    /** The round about to start opens with the tutorial; see [run]. */
    fun queue() {
        missionsDue = false
        pending = true
    }

    /** No tutorial, or no more of it: a new session, or a round started over or left. */
    fun stop() {
        session++
        pending = false
        running = false
    }

    /**
     * Seconds of the round since the tutorial ended — the whole round if it had none — and 0 while it
     * is on: the clock the difficulty and the attacks count by.
     */
    fun progressSeconds(): Long {
        if (holding) return 0L
        val played = PlayClock.elapsedSeconds()
        return if (endedRound == PlayClock.startedAt) (played - endedAt).coerceAtLeast(0L) else played
    }

    /** Waits for the tutorial, if one is on or about to be, to be over. */
    suspend fun awaitDone() {
        while (holding) gameDelay(TUTORIAL_POLL_MS)
    }

    /** Waits for the missions' turn: no tutorial, or it has got to them. */
    suspend fun awaitMissions() {
        while (holding && !missionsDue) gameDelay(TUTORIAL_POLL_MS)
    }

    /** Waits for the spawner's turn: no tutorial, or it has got to the attack. */
    suspend fun awaitCrowd() {
        while (spawnerHolding) gameDelay(TUTORIAL_POLL_MS)
    }

    /**
     * Plays the tutorial under [parent], the insects' parent, if [queue] asked for one. Runs until the
     * script is done or [stop] is called; cancelled with the round.
     */
    suspend fun run(parent: Entity) {
        if (!pending) return
        crowding = false
        pending = false
        running = true
        val mine = ++session
        try {
            script(parent, mine)
            if (session == mine) Progress.sawTutorial()
        } finally {
            RankHint.hide()
            if (session == mine) {
                running = false
                endedRound = PlayClock.startedAt
                endedAt = PlayClock.elapsedSeconds()
            }
        }
    }

    private suspend fun script(parent: Entity, mine: Int) {
        // One at a time, each hovering until squashed.
        for (type in ONE_AT_A_TIME) {
            // The first three buzz; the ladybug is a quiet one anyway.
            val insect = flyIn(parent, type, calmFlight(type), frontZone(SINGLE_HALF_SIZE), buzzes = true, mine) ?: return
            if (!awaitSquashed(listOf(insect), TUTORIAL_WAIT, mine)) return
            if (!pause(mine)) return
        }

        // A handful at once, and once they are there, a citronella candle within reach to slow them down:
        // everything waits for it to be touched.
        val zone = frontZone(SWARM_HALF_SIZE)
        val swarm = mutableListOf<Entity>()
        repeat(Random.nextInt(SWARM_MIN, SWARM_MAX + 1)) {
            // Silent: several at once would be a din.
            swarm += flyIn(parent, SWARM_TYPES.random(), null, zone, buzzes = false, mine) ?: return
            gameDelay(SWARM_STAGGER_MS)
        }
        if (!awaitHovering(swarm, mine)) return
        spawnPowerUp(parent, PowerUpType.CITRONELLA, candleSpot(parent), holds = true)
        // Once its first rings have spread; game time stands still until it is touched.
        gameDelay(TIP_AFTER_MS)
        if (!explain(Tip.SLOWING, mine)) return
        if (!awaitSquashed(swarm, SWARM_WAIT, mine)) return
        if (!pause(mine)) return

        // What all this is for.
        if (!introduceRank(mine)) return
        if (!introduceMissions(mine)) return

        // A real attack, told first; and from here the spawner fills the room as well.
        if (!explain(Tip.ATTACKS, mine)) return
        crowding = true
        attack(parent, mine)
    }

    /**
     * Brings a [type] in from one side of the user, at random, to hover in [zone] — with [flight], or
     * its own — buzzing there if it [buzzes], and returns it; null if the tutorial was stopped meanwhile.
     */
    private suspend fun flyIn(
        parent: Entity,
        type: InsectType,
        flight: FlightStyle?,
        zone: BoxZone,
        buzzes: Boolean,
        mine: Int,
    ): Entity? {
        val forward = userHeadForward()
        val right = Vector3(-forward.z, 0f, forward.x)
        val side = if (Random.nextBoolean()) 1f else -1f
        val from = userHeadPosition() + forward * ENTER_AHEAD + right * (side * ENTER_SIDE)
        val insect = spawnInsect(parent, type, Vector3(from.x, zone.center.y, from.z), flight = flight ?: type.flight, zone = zone)
        if (session != mine || Game.phase != GamePhase.PLAYING) {
            insect.components[InsectComponent::class.java]?.closeClips()
            insect.destroy()
            return null
        }
        insect.components[TutorialComponent::class.java] = TutorialComponent(zone, buzzes)
        return insect
    }

    /**
     * Waits until every one of [insects] still flying is in front of the user, up to [SWARM_ARRIVES]
     * seconds. False if the tutorial was stopped meanwhile.
     */
    private suspend fun awaitHovering(insects: List<Entity>, mine: Int): Boolean {
        var waited = 0f
        while (waited < SWARM_ARRIVES && insects.any { it.flying && it.components[TutorialComponent::class.java]?.move == TutorialMove.ARRIVING }) {
            gameDelay(TUTORIAL_POLL_MS)
            if (session != mine) return false
            waited += TUTORIAL_POLL_MS / 1000f
        }
        return session == mine
    }

    /** Neither squashed nor gone since: the squashed ones are destroyed later, even while the game is paused. */
    private val Entity.flying: Boolean
        get() = runCatching { scene != null && components.has(FlightComponent::class.java) }.getOrDefault(false)

    /**
     * Waits until every one of [insects] is squashed, or — counting from when the first is hovering in
     * front of the user — [wait] seconds have gone by, and sends off those still flying. False if the
     * tutorial was stopped meanwhile. A squashed one is never looked at again: it is destroyed later.
     */
    private suspend fun awaitSquashed(insects: List<Entity>, wait: Float, mine: Int): Boolean {
        val flying = insects.toMutableList()
        var waited = 0f
        while (true) {
            gameDelay(TUTORIAL_POLL_MS)
            if (session != mine) return false
            flying.removeAll { !it.flying }
            if (flying.isEmpty()) return true
            if (flying.any { it.components[TutorialComponent::class.java]?.move == TutorialMove.HOVERING }) {
                waited += TUTORIAL_POLL_MS / 1000f
            }
            if (waited >= wait) {
                flying.forEach(::sendOff)
                return true
            }
        }
    }

    /**
     * Sends [insect] off out of the user's view: out to the side it is on and back past them,
     * [EXIT_SIDE] across and [EXIT_BEHIND] behind, at its own height. [TutorialSystem] lets it go into
     * the game once it is there.
     */
    private fun sendOff(insect: Entity) {
        val tutorial = insect.components[TutorialComponent::class.java] ?: return
        val position = insect.components[TransformComponent::class.java]?.position ?: return
        val head = userHeadPosition()
        val forward = userHeadForward()
        val right = Vector3(-forward.z, 0f, forward.x)
        val side = if (Vector3.dot(position - head, right) >= 0f) 1f else -1f
        val out = head + right * (side * EXIT_SIDE) - forward * EXIT_BEHIND
        val exit = Vector3(out.x, position.y, out.z)
        // Short of a wall on the way, if there is one.
        tutorial.exit = insect.getParent()?.let { Room.reach(it, position, exit) } ?: exit
        tutorial.move = TutorialMove.LEAVING
    }

    /**
     * A breath between steps — and the moment for a badge just won, which holds the game until it is
     * tapped. False if the tutorial was stopped meanwhile.
     */
    private suspend fun pause(mine: Int): Boolean {
        gameDelay(STEP_PAUSE_MS)
        if (session == mine && Progress.hasBadgeToShow) {
            // The points and the word of the squash first.
            gameDelay(BADGE_AFTER_MS)
            if (session != mine) return false
            Game.showBadge()
            gameDelay(STEP_PAUSE_MS)
        }
        return session == mine
    }

    /**
     * Tells [tip] on a card over the paused game, until a clap or a tap puts it away, or for as long as it
     * stays. False if the tutorial was stopped meanwhile.
     */
    private suspend fun explain(tip: Tip, mine: Int): Boolean {
        // Under the settings it waits its turn.
        while (Game.paused) delay(TUTORIAL_POLL_MS)
        if (session != mine) return false
        Game.showTip(tip)
        // Real time: the game's is stopped under it.
        var waited = 0f
        while (Game.tipOpen && waited < tip.seconds) {
            delay(TUTORIAL_POLL_MS)
            if (session != mine) return false
            waited += TUTORIAL_POLL_MS / 1000f
        }
        Game.closeTip()
        return session == mine
    }

    /**
     * The bubble pointing at the player's rank, for [HINT_SECONDS] or until the rank is tapped; the card
     * that opens holds the game, and so this. False if the tutorial was stopped meanwhile.
     */
    private suspend fun introduceRank(mine: Int): Boolean {
        RankHint.show()
        var waited = 0f
        while (RankHint.showing && waited < HINT_SECONDS) {
            gameDelay(TUTORIAL_POLL_MS)
            if (session != mine) return false
            waited += TUTORIAL_POLL_MS / 1000f
        }
        RankHint.hide()
        return pause(mine)
    }

    /** The missions' turn: lets them in, and waits until they have been read. False if the tutorial was stopped meanwhile. */
    private suspend fun introduceMissions(mine: Int): Boolean {
        missionsDue = true
        var waited = 0f
        while (MissionBoard.view != MissionView.CHIPS && waited < MISSIONS_MAX) {
            gameDelay(TUTORIAL_POLL_MS)
            if (session != mine) return false
            waited += TUTORIAL_POLL_MS / 1000f
        }
        return pause(mine)
    }

    /**
     * A mosquito flies in from one side and, once it has popped in, attacks: the game's own attack,
     * sting and all. Waits for the attack to be over — dodged, stung, or the mosquito squashed — up to
     * [ATTACK_MAX] seconds. The mosquito stays on as one of the game's.
     */
    private suspend fun attack(parent: Entity, mine: Int) {
        val forward = userHeadForward()
        val right = Vector3(-forward.z, 0f, forward.x)
        val side = if (Random.nextBoolean()) 1f else -1f
        val mosquito =
            spawnInsect(parent, InsectType.MOSQUITO, userHeadPosition() + forward * ENTER_AHEAD + right * (side * ATTACK_SIDE))
        if (session != mine) return
        gameDelay(ATTACK_DELAY_MS)
        if (session != mine) return
        val flight = mosquito.components[FlightComponent::class.java] ?: return
        // Hard to swat: it dodges the user's hands as at the hardest, for this attack only.
        flight.evasive = true
        StrikeToken.force(flight)
        var waited = 0f
        while (waited < ATTACK_MAX) {
            gameDelay(TUTORIAL_POLL_MS)
            if (session != mine) return
            val now = mosquito.components[FlightComponent::class.java]
            if (now == null || now.strikeStage == StrikeStage.PATROL) return
            waited += TUTORIAL_POLL_MS / 1000f
        }
    }

    /** [TUTORIAL_FLIGHT] for the fly, the mosquito and the wasp; the ladybug's own. */
    private fun calmFlight(type: InsectType): FlightStyle = if (type.good) type.flight else TUTORIAL_FLIGHT

    /** A box of half size [half] in front of the user, a little below eye level, where they look now. */
    private fun frontZone(half: Vector3): BoxZone {
        val center = userHeadPosition() + userHeadForward() * ZONE_AHEAD + Vector3(0f, ZONE_DROP, 0f)
        return BoxZone(center - half, center + half)
    }

    /**
     * Where the candle turns up: ahead of the user and off to one side, at random, below eye level, within
     * reach. It has to be touched for the game to go on, so never behind a wall or a piece of furniture:
     * with something in the way on both sides, straight ahead and nearer.
     */
    private fun candleSpot(parent: Entity): Vector3 {
        val head = userHeadPosition()
        val forward = userHeadForward()
        val right = Vector3(-forward.z, 0f, forward.x)
        return listOf(-1f, 1f)
            .shuffled()
            .map { side -> head + forward * CANDLE_AHEAD + right * (side * CANDLE_SIDE) + Vector3(0f, CANDLE_DROP, 0f) }
            .firstOrNull { Room.clear(parent, head, it) }
            ?: (head + forward * CANDLE_NEAR + Vector3(0f, CANDLE_NEAR_DROP, 0f))
    }
}

/**
 * Runs each tutorial insect's life outside its flight: it hovers once it has flown into its box, and
 * one sent off unsquashed becomes one of the game's once it is out of view — within [EXIT_REACHED] of
 * its way out, or after [EXIT_MAX] seconds — flying its own way about the game's zone, silent as the
 * game's insects are between attacks.
 */
internal class TutorialSystem : System() {
    override fun update(context: SceneUpdateContext) {
        // Frozen while the settings or the confirm panel is up over a round: see Game.paused.
        if (Game.paused) return
        val dt = context.deltaTime
        val insects = context.scene.queryEntity(EntityQueryCondition.hasComponent(TutorialComponent::class.java))
        val released = mutableListOf<Entity>()
        for (insect in insects) {
            val tutorial = insect.components[TutorialComponent::class.java] ?: continue
            // Squashed: an ordinary dead bug now.
            val flight = insect.components[FlightComponent::class.java] ?: continue
            val transform = insect.components[TransformComponent::class.java] ?: continue
            when (tutorial.move) {
                TutorialMove.ARRIVING ->
                    if (tutorial.zone.contains(transform.position)) {
                        tutorial.move = TutorialMove.HOVERING
                        flight.target = null
                    }
                TutorialMove.HOVERING -> Unit
                TutorialMove.LEAVING -> {
                    tutorial.leftFor += dt
                    val exit = tutorial.exit ?: continue
                    if (Vector3.distance(transform.position, exit) <= EXIT_REACHED || tutorial.leftFor >= EXIT_MAX) {
                        released += insect
                    }
                }
            }
        }
        // Changed after the query loop, not while iterating it.
        for (insect in released) {
            val type = insect.components[InsectComponent::class.java]?.type ?: continue
            val was = insect.components[FlightComponent::class.java] ?: continue
            insect.components.remove(TutorialComponent::class.java)
            // Its own style in the game's zone now, carrying on the way it was going.
            insect.components[FlightComponent::class.java] = FlightComponent(type.flight).also { it.velocity = was.velocity }
        }
    }
}

/** The ones that come one at a time, in order. */
private val ONE_AT_A_TIME = listOf(InsectType.FLY, InsectType.MOSQUITO, InsectType.WASP, InsectType.LADYBUG)

/**
 * How the fly, the mosquito and the wasp move about their box: livelier than the intro fly, so they
 * cover it — easy to follow, but they make the user reach.
 */
private val TUTORIAL_FLIGHT = FlightStyle.Buzz(cruiseSpeed = 0.2f, steering = 2.2f, wobbleSpeed = 0.07f)

/** Seconds an insect hovers unsquashed before it flies off and the script goes on. */
private const val TUTORIAL_WAIT = 5f

/** The swarm: how many, of which kinds, how far apart they come in, and how long they get once there. */
private const val SWARM_MIN = 3
private const val SWARM_MAX = 4
private val SWARM_TYPES = listOf(InsectType.FLY, InsectType.MOSQUITO, InsectType.WASP)
private const val SWARM_STAGGER_MS = 250L
private const val SWARM_WAIT = 12f
/** The longest, in seconds, the candle waits for them all to be in front of the user. */
private const val SWARM_ARRIVES = 4f

/**
 * The box a tutorial insect hovers in, in meters: ahead of the user, below eye level, and its half
 * sizes. Shallow, so its near side stays 0.4 m off, where the eyes can still focus on an insect.
 */
private const val ZONE_AHEAD = 0.5f
private const val ZONE_DROP = -0.12f
/** One insect's: wide and tall, so it roams across the user's view. */
private val SINGLE_HALF_SIZE = Vector3(0.4f, 0.22f, 0.1f)
/** The swarm's: wider still, so they spread out. */
private val SWARM_HALF_SIZE = Vector3(0.5f, 0.25f, 0.1f)

/**
 * Where an unsquashed insect flies off to, in meters from the head: out to its side and behind the
 * user, out of view; close enough to count as there, and the longest it takes before it joins the game.
 */
private const val EXIT_SIDE = 1.5f
private const val EXIT_BEHIND = 0.8f
private const val EXIT_REACHED = 0.3f
private const val EXIT_MAX = 6f

/** Where an insect flies in from, in meters: out to one side of the user, a little ahead. */
private const val ENTER_SIDE = 1.2f
private const val ENTER_AHEAD = 0.3f

/** The candle, in meters from the head: ahead, to one side and down — a reach, but within it. */
private const val CANDLE_AHEAD = 0.6f
private const val CANDLE_SIDE = 0.35f
private const val CANDLE_DROP = -0.35f
/** And where it goes with something in the way there: straight ahead, this near and this far down. */
private const val CANDLE_NEAR = 0.4f
private const val CANDLE_NEAR_DROP = -0.15f

/** The attack: how far to the side the mosquito turns up, in meters, how long before it attacks, and the longest wait for it. */
private const val ATTACK_SIDE = 1.3f
private const val ATTACK_DELAY_MS = 600L
private const val ATTACK_MAX = 15f

private const val STEP_PAUSE_MS = 800L
/** How long after the squash that won it a badge is shown, on top of the step's pause. */
private const val BADGE_AFTER_MS = 600L
/** From the candle's touch to the card about it: its first two rings have just faded. */
private const val TIP_AFTER_MS = 2_200L
/** How long the bubble about the rank stays, in seconds, and the longest wait for the missions to be read. */
private const val HINT_SECONDS = 8f
private const val MISSIONS_MAX = 12f
private const val TUTORIAL_POLL_MS = 100L
