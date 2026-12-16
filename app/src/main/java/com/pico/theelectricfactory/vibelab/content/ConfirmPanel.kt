package com.pico.theelectricfactory.vibelab.content

import androidx.compose.runtime.Composable
import com.pico.theelectricfactory.vibelab.R

/** The `AttachmentPanel` id of the confirm panel. */
internal const val CONFIRM_PANEL_ID = "confirm"

/**
 * The confirm panel, opened in front of the user by the HUD's leave and restart buttons, and by the
 * one to end the round once its missions are done, and by the settings' one to erase the progress: what is about to happen, a button to go back to the round and one to go ahead.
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
            ConfirmAction.END ->
                SummaryHeading(title = tr(R.string.confirm_end_title), subtitle = tr(R.string.confirm_end_subtitle))
            ConfirmAction.RESET ->
                SummaryHeading(title = tr(R.string.confirm_reset_title), subtitle = tr(R.string.confirm_reset_subtitle))
        }
        SummaryButtons {
            // There may be no round to keep playing: that one goes back to the settings.
            val back = if (action == ConfirmAction.RESET) R.string.button_cancel else R.string.button_keep_playing
            SummaryButton(text = tr(back), icon = null, secondary = true, onClick = Game::cancelConfirm)
            when (action) {
                ConfirmAction.LEAVE -> SummaryButton(text = tr(R.string.button_leave), icon = R.drawable.ic_leave, onClick = Game::confirm)
                ConfirmAction.RESTART -> SummaryButton(text = tr(R.string.button_restart), onClick = Game::confirm)
                ConfirmAction.END -> SummaryButton(text = tr(R.string.button_end), icon = R.drawable.ic_check, onClick = Game::confirm)
                ConfirmAction.RESET -> SummaryButton(text = tr(R.string.button_reset), onClick = Game::confirm)
            }
        }
    }
}
