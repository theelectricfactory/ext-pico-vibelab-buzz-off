package com.pico.theelectricfactory.vibelab.content

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.Vector3
import com.pico.theelectricfactory.vibelab.R
import kotlinx.coroutines.flow.first

/** The `AttachmentPanel` id of the missions over the HUD. */
internal const val MISSION_BOARD_ID = "mission_board"

/**
 * The round's three missions, over the HUD: first written out in full for a few seconds, then as three
 * small chips. One completed grows, says what it was, and stays ticked. Tapping a chip writes them out
 * again for as long; the list itself is only to be read: it neither lights up nor takes taps. Once the
 * three are completed, and told, a button over the chips offers to end the round there ([Game.askToConfirm]).
 * At the last rank, with no missions, it does not come in.
 *
 * Content only — the look comes from `PanelStyle.kt`; [MissionBoard] tells it what to show.
 */
@Composable
internal fun MissionBoardPanel() {
    when (MissionBoard.view) {
        MissionView.NONE -> Unit
        MissionView.LIST ->
            MissionBoardRoom {
                MissionList(title = tr(R.string.card_missions)) {
                    for (mission in MissionBoard.missions) {
                        MissionRow(
                            icon = mission.icon,
                            text = missionText(mission),
                            count = missionCount(mission),
                            progress = mission.progress / mission.goal.toFloat(),
                            done = mission.done,
                        )
                    }
                }
            }
        MissionView.CHIPS ->
            MissionBoardRoom {
                if (MissionBoard.endOffered) {
                    MissionsEndButton(tr(R.string.missions_end), onClick = { Game.askToConfirm(ConfirmAction.END) })
                }
                MissionChips {
                    for (mission in MissionBoard.missions) {
                        MissionChip(
                            icon = mission.icon,
                            text = missionText(mission),
                            count = missionCount(mission),
                            amount = mission.progress,
                            goal = mission.goal,
                            done = mission.done,
                            open = mission === MissionBoard.opened,
                            hops = !mission.mission.feat.steady,
                            onTap = MissionBoard::tap,
                        )
                    }
                }
            }
    }
}

/** What the missions over the HUD are showing. */
internal enum class MissionView { NONE, LIST, CHIPS }

/**
 * Runs the missions' panel through a round: see [MissionBoardPanel]. [HudSystem] keeps it on the HUD. It
 * is not the HUD's child: a panel under another one is not drawn.
 */
internal object MissionBoard {
    var view by mutableStateOf(MissionView.NONE)
        private set

    /** This round's missions, kept as they were: when it ends, [Progress] moves on to the next rank's. */
    var missions by mutableStateOf<List<ActiveMission>>(emptyList())
        private set

    /** The mission just completed, while its chip says what it was. */
    var opened by mutableStateOf<ActiveMission?>(null)
        private set

    /** Whether the player can end the round here: all three completed, and each one told. */
    var endOffered by mutableStateOf(false)
        private set

    /** Whether the player has tapped a chip, to swap them for the list. */
    private var tapped by mutableStateOf(false)

    private var panel: Entity? = null
    /** Those whose completing has been shown. */
    private val celebrated = mutableSetOf<ActiveMission>()

    /** Puts [board] under [parent], the insects' parent, hidden until a round's missions come in. */
    fun attach(parent: Entity, board: Entity?) {
        view = MissionView.NONE
        panel = board ?: return
        parent.addChild(board)
        board.enabled = false
    }

    /** Stands the missions on the HUD, at [hud]: called once a frame, as it moves. */
    fun follow(hud: TransformComponent) {
        panel?.standBy(hud, Vector3(0f, MISSIONS_OVER_HUD, 0f))
    }

    /** The player tapped a chip. Not while the game is paused: it would only answer later. */
    fun tap() {
        if (!Game.paused) tapped = true
    }

    /** One round's worth; cancelled when it ends or is started over, which takes the missions away. */
    suspend fun run() {
        val board = panel ?: return
        try {
            // The last round's may still be on their way out.
            gameDelay(MISSIONS_AFTER_START_MS)
            missions = Progress.missions.toList()
            celebrated.clear()
            endOffered = false
            // The last rank has none.
            if (missions.isEmpty()) return
            // In the tutorial they wait for their turn.
            Tutorial.awaitMissions()
            view = MissionView.LIST
            board.popIn()
            GameAudio.poppedIn()
            while (true) {
                // Written out, until read.
                gameDelay(MISSIONS_READ_MS)
                if (allTold) endOffered = true
                board.swapTo(MissionView.CHIPS)
                // As chips, until tapped.
                tapped = false
                while (!tapped) {
                    snapshotFlow { tapped || toCelebrate() != null }.first { it }
                    if (!tapped) toCelebrate()?.let { celebrate(it) }
                    if (!tapped && !endOffered && allTold) {
                        endOffered = true
                        GameAudio.poppedIn()
                    }
                }
                opened = null
                board.swapTo(MissionView.LIST)
            }
        } finally {
            opened = null
            runCatching { board.popOut { view = MissionView.NONE } }
        }
    }

    /** Whether the three are completed, and each has been shown to be. */
    private val allTold: Boolean
        get() = missions.isNotEmpty() && missions.all { it in celebrated }

    private fun toCelebrate(): ActiveMission? = missions.firstOrNull { it.done && it !in celebrated }

    /** Opens the chip of [done], just completed, for it to say what it was; cut short by a tap. */
    private suspend fun celebrate(done: ActiveMission) {
        celebrated += done
        // Under the settings or a badge it waits its turn.
        gameDelay(0)
        opened = done
        GameAudio.missionDone()
        if (awaitTap(MISSION_OPEN_MS)) return
        opened = null
        awaitTap(MISSION_CLOSE_MS)
    }

    /** Waits [millis] of game time, or until it is tapped: true if it was. */
    private suspend fun awaitTap(millis: Long): Boolean {
        tapped = false
        var left = millis
        while (left > 0 && !tapped) {
            gameDelay(TAP_POLL_MS)
            left -= TAP_POLL_MS
        }
        return tapped
    }

    private suspend fun Entity.swapTo(next: MissionView) {
        popOutAndWait()
        view = next
        popInRedrawn()
    }
}

/** What it counts goes up by itself, second by second, or is on the HUD already: its chip does not hop for it. */
private val Feat.steady: Boolean
    get() =
        when (this) {
            Feat.SURVIVED,
            Feat.STING_FREE,
            Feat.GENTLE,
            Feat.FLAWLESS,
            Feat.SCORE -> true
            else -> false
        }

/** The picture on the mission's chip, and wherever else it is told. */
internal val ActiveMission.icon: MissionIcon
    get() =
        when (mission.feat) {
            Feat.FLIES -> MissionIcon(R.drawable.art_bug_fly)
            Feat.MOSQUITOES -> MissionIcon(R.drawable.art_bug_mosquito)
            Feat.WASPS -> MissionIcon(R.drawable.art_bug_wasp)
            Feat.WASPS_ATTACKING -> MissionIcon(R.drawable.art_bug_wasp, tag = "!")
            Feat.WASPS_IN_A_CLAP -> MissionIcon(R.drawable.art_bug_wasp, tag = "$goal")
            Feat.BAD_BUGS -> MissionIcon(R.drawable.art_bug_fly)
            Feat.GENTLE -> MissionIcon(R.drawable.art_badge_butterfly)
            Feat.BAD_IN_A_ROW -> MissionIcon(R.drawable.art_bug_fly)
            Feat.SLOWED -> MissionIcon(R.drawable.art_mission_candle)
            Feat.HONEYED -> MissionIcon(R.drawable.art_mission_honey)
            Feat.POWER_UPS -> MissionIcon(R.drawable.art_badge_spray)
            Feat.POWER_UP_KINDS -> MissionIcon(R.drawable.art_badge_toolbox)
            Feat.DODGES -> MissionIcon(R.drawable.art_badge_dodge)
            Feat.COMBO -> MissionIcon(art = null, tag = "x$goal")
            Feat.COMBOS_X3 -> MissionIcon(art = null, tag = "x3")
            Feat.COMBO_POINTS -> MissionIcon(R.drawable.particle_star)
            Feat.CLAP -> MissionIcon(R.drawable.art_badge_clap, tag = "$goal")
            Feat.CLAPS_OF_TWO -> MissionIcon(R.drawable.art_badge_clap, tag = "2")
            Feat.SURVIVED -> MissionIcon(R.drawable.ic_timer)
            Feat.STING_FREE,
            Feat.FLAWLESS -> MissionIcon(R.drawable.art_mission_shield)
            Feat.SCORE -> MissionIcon(R.drawable.art_badge_trophy)
        }

/** How far over the HUD's centre the missions' lower edge is, in meters: just clear of the pill. */
private const val MISSIONS_OVER_HUD = 0.04f

/** When they come in, after the round starts, and how long they can be read in full. */
private const val MISSIONS_AFTER_START_MS = 1_200L
private const val MISSIONS_READ_MS = 6_000L
/** How long a completed one says what it was, and then takes to close. */
private const val MISSION_OPEN_MS = 3_500L
private const val MISSION_CLOSE_MS = 500L
/** How often it looks whether it has been tapped. */
private const val TAP_POLL_MS = 100L
