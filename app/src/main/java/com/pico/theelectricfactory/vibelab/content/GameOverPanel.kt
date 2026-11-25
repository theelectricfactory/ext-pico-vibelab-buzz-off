package com.pico.theelectricfactory.vibelab.content

import androidx.compose.runtime.Composable
import com.pico.theelectricfactory.vibelab.R

/** The `AttachmentPanel` id of the game-over panel. */
internal const val GAME_OVER_PANEL_ID = "game_over"

/**
 * The game-over panel: the bugs, a heading — "Bug master!" with a
 * NEW BEST badge when the score is a record, "Game over" otherwise — how long the round lasted, its
 * score and the best score, a button to play again, one to leave the game, and a gear in the corner for the settings.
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
        }
    ) {
        SummaryBugs()
        if (record) {
            SummaryHeading(
                title = tr(R.string.over_record_title),
                subtitle = tr(R.string.over_record_subtitle),
                badge = tr(R.string.over_record_badge),
            )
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
        SummaryButtons {
            SummaryButton(text = tr(R.string.button_leave_game), icon = R.drawable.ic_leave, secondary = true, onClick = Game::leave)
            SummaryButton(text = tr(R.string.button_play_again), onClick = Game::playAgain)
        }
    }
}
