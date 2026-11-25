package com.pico.theelectricfactory.vibelab.content

import androidx.compose.runtime.Composable
import com.pico.theelectricfactory.vibelab.R

/** The `AttachmentPanel` id of the confirm panel. */
internal const val CONFIRM_PANEL_ID = "confirm"

/**
 * The confirm panel, opened in front of the user by the HUD's leave and restart buttons: what is
 * about to happen, a button to go back to the round and one to go ahead.
 *
 * Content only — the look comes from `PanelStyle.kt`. Empty while nothing is being confirmed.
 */
@Composable
internal fun ConfirmPanel() {
    val action = Game.confirming ?: return
    SummaryPanel {
        when (action) {
            ConfirmAction.LEAVE ->
                SummaryHeading(title = tr(R.string.confirm_leave_title), subtitle = tr(R.string.confirm_leave_subtitle))
            ConfirmAction.RESTART ->
                SummaryHeading(title = tr(R.string.confirm_restart_title), subtitle = tr(R.string.confirm_restart_subtitle))
        }
        SummaryButtons {
            SummaryButton(text = tr(R.string.button_keep_playing), icon = null, secondary = true, onClick = Game::cancelConfirm)
            when (action) {
                ConfirmAction.LEAVE -> SummaryButton(text = tr(R.string.button_leave), icon = R.drawable.ic_leave, onClick = Game::confirm)
                ConfirmAction.RESTART -> SummaryButton(text = tr(R.string.button_restart), onClick = Game::confirm)
            }
        }
    }
}
