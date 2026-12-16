package com.pico.theelectricfactory.vibelab.content

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import com.pico.spatial.core.ecs.SceneUpdateContext
import com.pico.spatial.core.ecs.System
import com.pico.theelectricfactory.vibelab.R

/** The `AttachmentPanel` id of the badge just won. */
internal const val BADGE_WON_ID = "badge_won"

/**
 * A badge just won, over the paused round: its medal, its name and what it was for. Tapping it anywhere
 * brings the next, if there are more, or the round back ([Game.nextBadge]).
 *
 * Content only — the look comes from `PanelStyle.kt`. Empty while there is none.
 */
@Composable
internal fun BadgeWonPanel() {
    val win = Game.badgeShown ?: return
    BadgeWon(win, hint = tr(R.string.badge_won_tap), onTap = Game::nextBadge)
}

/** [win], on its card: in the middle of a round, and after it ([RoundEndPanel]). */
@Composable
internal fun BadgeWon(win: BadgeWin, hint: String, onTap: () -> Unit) {
    val badge = win.badge
    key(win) {
        BadgeWonCard(
            badge = badge,
            level = win.level,
            label = tr(R.string.badge_won),
            name = tr(badge.title),
            levelName = tr(badge.levelTitle(win.level)),
            how = if (badge.special) tr(badge.how) else tr(badge.how, formatScore(badge.goals[win.level - 1])),
            hint = hint,
            onTap = onTap,
        )
    }
}

/**
 * Picks the moment to stop the round for a badge: never in the tutorial, nor in the middle of a combo, nor
 * while the missions are being read, but once the last one has been over for [CALM_SECONDS] — with the
 * combo's own second, time enough for the points and the words of the last clap to be read, too. In a
 * combo that has not let up in [PATIENCE_SECONDS], it does not wait for it any longer. An attack under way
 * just freezes with the rest — all but its last instant ([StrikeToken.striking]), which would sting as soon
 * as the badge was put away, with no time to dodge.
 *
 * One won at the very end, with no moment left, is not shown here: the round's end is for it.
 */
internal class BadgeWonSystem : System() {
    private var calmFor = 0f
    private var waited = 0f

    override fun update(context: SceneUpdateContext) {
        if (Game.phase != GamePhase.PLAYING || !Progress.hasBadgeToShow) {
            calmFor = 0f
            waited = 0f
            return
        }
        if (Game.paused || MissionBoard.view == MissionView.LIST) return
        if (Tutorial.holding) return
        waited += context.deltaTime
        calmFor = if (Combo.live) 0f else calmFor + context.deltaTime
        if (StrikeToken.striking) return
        if (calmFor >= CALM_SECONDS || waited >= PATIENCE_SECONDS) {
            calmFor = 0f
            waited = 0f
            Game.showBadge()
        }
    }
}

private const val CALM_SECONDS = 0.5f
private const val PATIENCE_SECONDS = 6f
