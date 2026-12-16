package com.pico.theelectricfactory.vibelab.content

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import com.pico.theelectricfactory.vibelab.R

/** The `AttachmentPanel` id of the tutorial's cards. */
internal const val TIP_PANEL_ID = "tutorial_tip"

/**
 * What the tutorial stops to tell: its pictures, its words, and for how long it stays, in seconds, unless it
 * is put away sooner.
 */
internal enum class Tip(@StringRes val title: Int, @StringRes val text: Int, val seconds: Float, @DrawableRes vararg val art: Int) {
    /** Once the citronella has been touched and its first rings have spread: the bugs are slow, so now is the time. */
    SLOWING(R.string.slow_tip_title, R.string.slow_tip_text, 7f, R.drawable.art_mission_candle),
    /** Before the first attack: which bugs sting, and that they can be squashed or dodged. */
    ATTACKS(R.string.attack_tip_title, R.string.attack_tip_text, 10f, R.drawable.art_bug_mosquito, R.drawable.art_bug_wasp),
}

/**
 * The tutorial's cards, over the paused round: a clap or a tap puts one away, or it goes by itself
 * ([Game.showTip]). Content only — the look comes from `PanelStyle.kt`. Empty while there is none.
 */
@Composable
internal fun TutorialTipPanel() {
    val tip = Game.tipShown ?: return
    TipCard(
        art = tip.art,
        title = tr(tip.title),
        text = tr(tip.text),
        hint = tr(R.string.round_next),
        onTap = Game::dismissTip,
    )
}
