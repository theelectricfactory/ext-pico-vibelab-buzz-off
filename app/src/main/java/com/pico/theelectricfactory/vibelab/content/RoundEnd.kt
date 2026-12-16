package com.pico.theelectricfactory.vibelab.content

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pico.spatial.core.ecs.Entity
import com.pico.theelectricfactory.vibelab.R
import kotlinx.coroutines.delay

/** The `AttachmentPanel` id of what a round brought. */
internal const val ROUND_END_ID = "round_end"

/**
 * What the round just ended brought, one thing at a time, before the game-over panel: the missions,
 * if all three were completed, the badges not shown yet, the rank going up. Content only — the look comes from
 * `PanelStyle.kt`; [RoundEnd] tells it what to show. Empty otherwise.
 */
@Composable
internal fun RoundEndPanel() {
    val step = RoundEnd.step ?: return
    val hint = tr(R.string.round_next)
    key(step) {
        when (step) {
            is RoundStep.Missions ->
                MissionsDoneCard(
                    title = tr(R.string.round_missions_all),
                    hint = hint,
                    onTap = RoundEnd::skip,
                ) {
                    for (mission in step.missions) {
                        val turn = step.missions.indexOf(mission)
                        MissionRow(
                            icon = mission.icon,
                            text = missionText(mission),
                            count = missionCount(mission),
                            progress = mission.progress / mission.goal.toFloat(),
                            // Ticked one after another.
                            done = turn < RoundEnd.ticked,
                        )
                    }
                }
            is RoundStep.Won -> BadgeWon(step.win, hint = hint, onTap = RoundEnd::skip)
            is RoundStep.RankUp ->
                RankUpCard(
                    rank = step.to,
                    shown = RoundEnd.rankIn,
                    label = tr(R.string.round_rank_up),
                    name = tr(step.to.title),
                    number = tr(R.string.card_rank, step.to.number.toString()),
                    hint = hint,
                    onTap = RoundEnd::skip,
                )
        }
    }
}

/** One thing a round brought. */
internal sealed interface RoundStep {
    /** All three completed. */
    class Missions(val missions: List<ActiveMission>) : RoundStep

    class Won(val win: BadgeWin) : RoundStep

    class RankUp(val to: Rank) : RoundStep
}

/**
 * Goes through what a round brought, when it ends: only what happened, and nothing at all if nothing did.
 * Each step moves on by itself after a while; a clap or a tap moves it on sooner, except in its first
 * [DEAF_MS], as the player may still be clapping at the last bugs. Then the game-over panel comes in.
 */
internal object RoundEnd {
    /** What is showing; null with nothing to show. */
    var step by mutableStateOf<RoundStep?>(null)
        private set

    /** How many of the missions have been ticked. */
    var ticked by mutableIntStateOf(0)
        private set

    /** Whether the new rank's insignia is in. */
    var rankIn by mutableStateOf(false)
        private set

    /** Whether it is on, from the round's end to the game-over panel. */
    @Volatile var running = false
        private set

    /** Bumped for each round with something to show: the Stage [run]s it. */
    var round by mutableIntStateOf(0)
        private set

    private var panel: Entity? = null
    private var steps = emptyList<RoundStep>()
    @Volatile private var skipped = false
    /** When the step showing can be skipped from. */
    @Volatile private var listensAt = 0L

    /** Puts [entity] under [parent], the insects' parent, hidden. */
    fun attach(parent: Entity, entity: Entity?) {
        running = false
        steps = emptyList()
        step = null
        panel = entity ?: return
        parent.addChild(entity)
        entity.setPanelSize(PANEL_SIZE)
        entity.enabled = false
    }

    /** The round has ended, and [Progress.lastRound] tells what it brought. False if that is nothing to show. */
    fun start(): Boolean {
        if (panel == null) return false
        val brought = Progress.lastRound ?: return false
        // Those shown in the middle of the round are not shown again.
        val wins = generateSequence { Progress.takeBadgeToShow() }.toList()
        // The one for climbing ranks would give away the climb.
        val (climbs, others) = wins.partition { it.badge == Badge.CLIMBER }
        steps = buildList {
            // Anything short of the three is told by the game-over panel alone.
            if (brought.missions.isNotEmpty() && brought.completed.size == brought.missions.size) add(RoundStep.Missions(brought.missions))
            others.mapTo(this) { RoundStep.Won(it) }
            brought.rankUp?.let { add(RoundStep.RankUp(it)) }
            climbs.mapTo(this) { RoundStep.Won(it) }
        }
        if (steps.isEmpty()) return false
        running = true
        round++
        return true
    }

    /** A clap, or a tap on the panel: on to the next thing. */
    fun skip() {
        if (running && SystemClock.elapsedRealtime() >= listensAt) skipped = true
    }

    /** Shows the steps, one after another, then the game-over panel. Cancelled with the Stage. */
    suspend fun run() {
        if (!running) return
        val panel = panel ?: return
        try {
            listensAt = Long.MAX_VALUE
            // The last sting lands first.
            delay(AFTER_ROUND_MS)
            Game.placeAfterRound(panel)
            for (next in steps) {
                ticked = 0
                rankIn = false
                skipped = false
                listensAt = SystemClock.elapsedRealtime() + if (next is RoundStep.RankUp) RANK_DEAF_MS else DEAF_MS
                step = next
                panel.popInRedrawn()
                play(next)
                listensAt = Long.MAX_VALUE
                panel.popOutAndWait()
            }
        } finally {
            step = null
            running = false
        }
        Game.showGameOver(quiet = steps.any { it is RoundStep.RankUp })
    }

    private suspend fun play(step: RoundStep) {
        when (step) {
            is RoundStep.Missions -> {
                await(TICK_FIRST_MS)
                repeat(step.missions.size) {
                    if (skipped) return
                    ticked++
                    GameAudio.missionDone()
                    await(TICK_EACH_MS)
                }
                await(MISSIONS_STAY_MS)
            }
            is RoundStep.Won -> {
                GameAudio.badgeWon()
                await(BADGE_STAYS_MS)
            }
            is RoundStep.RankUp -> {
                await(RANK_IN_AFTER_MS)
                rankIn = true
                GameAudio.rankUp()
                await(RANK_STAYS_MS)
            }
        }
    }

    /** Waits [millis], or until it is skipped. */
    private suspend fun await(millis: Long) {
        val until = SystemClock.elapsedRealtime() + millis
        while (!skipped) {
            val left = until - SystemClock.elapsedRealtime()
            if (left <= 0L) return
            delay(left.coerceAtMost(SKIP_POLL_MS))
        }
    }
}

/** From the round's end to the first thing it brought. */
private const val AFTER_ROUND_MS = 900L
/** For how long each step lets claps and taps go; the rank going up, until its insignia is in. */
private const val DEAF_MS = 1_000L
private const val RANK_DEAF_MS = 1_500L
/** From the panel starting to pop in to the new insignia springing out on it. */
private const val RANK_IN_AFTER_MS = 600L
/** The missions: when the first is ticked, how long from one to the next, and how long they stay after. */
private const val TICK_FIRST_MS = 1_000L
private const val TICK_EACH_MS = 650L
private const val MISSIONS_STAY_MS = 3_500L
/** How long a badge and the new rank stay. */
private const val BADGE_STAYS_MS = 5_000L
private const val RANK_STAYS_MS = 6_000L
private const val SKIP_POLL_MS = 50L
