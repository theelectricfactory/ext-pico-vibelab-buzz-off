package com.pico.theelectricfactory.vibelab.content

import androidx.compose.runtime.Composable
import com.pico.theelectricfactory.vibelab.R

/** The `AttachmentPanel` id of the game-over panel. */
internal const val GAME_OVER_PANEL_ID = "game_over"

/**
 * The game-over panel: a heading — "Bug master!" with a
 * NEW BEST badge when the score is a record, "Well done!" when the player ended it with its missions done,
 * "Game over" otherwise — how long the round lasted, its
 * score and the best score, how the missions under way are going, a button to play again, one to leave the game, and a gear in the corner for
 * the settings. The player's rank stands at the
 * top, between a mosquito and a wasp, and opens their card.
 *
 * Content only — the look comes from `PanelStyle.kt`. Empty until a round has ended.
 */
@Composable
internal fun GameOverPanel() {
    val result = Game.result ?: return
    val record = result.newBestPoints
    SummaryPanel(
        corner = {
            SummaryIconButton(R.drawable.ic_settings, contentDescription = tr(R.string.hud_settings), onClick = Game::openSettings)
        },
        drawn = GAME_OVER_DRAWN,
        crest = { RankSign(Progress.rank, CREST_SHIELD, contentDescription = tr(R.string.card_open), onClick = Game::openCard) },
    ) {
        SummaryBugs(Progress.rank)
        if (record) {
            SummaryHeading(
                title = tr(R.string.over_record_title),
                subtitle = tr(R.string.over_record_subtitle),
                badge = tr(R.string.over_record_badge),
            )
        } else if (result.ended) {
            SummaryHeading(title = tr(R.string.over_ended_title), subtitle = tr(R.string.over_ended_subtitle))
        } else {
            SummaryHeading(title = tr(R.string.over_title), subtitle = tr(R.string.over_subtitle))
        }
        SummaryStats {
            SummaryStat(label = tr(R.string.stat_time), value = formatClock(result.seconds))
            SummaryStat(label = tr(R.string.stat_score), value = formatScore(result.points), emphasis = StatEmphasis.SCORE)
            SummaryStat(
                label = tr(R.string.stat_best),
                value = formatScore(result.bestPoints),
                trophy = true,
                emphasis = if (record) StatEmphasis.RECORD else StatEmphasis.NONE,
            )
        }
        // The last rank has none.
        if (Progress.missions.isNotEmpty()) {
            SummaryMissions {
                for (mission in Progress.missions) SummaryMission(mission.icon, count = missionCount(mission), done = mission.done)
            }
        }
        SummaryButtons {
            SummaryButton(text = tr(R.string.button_leave_game), icon = R.drawable.ic_leave, secondary = true, onClick = Game::leave)
            SummaryButton(text = tr(R.string.button_play_again), onClick = Game::playAgain)
        }
    }
}
