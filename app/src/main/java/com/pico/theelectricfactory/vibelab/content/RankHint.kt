package com.pico.theelectricfactory.vibelab.content

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.Vector3
import com.pico.theelectricfactory.vibelab.R

/** The `AttachmentPanel` id of the bubble that points at the player's rank. */
internal const val RANK_HINT_ID = "rank_hint"

/** The bubble's content. Content only — the look is `RankBubble`. */
@Composable
internal fun RankHintPanel() {
    RankBubble(title = tr(R.string.rank_hint_title), hint = tr(R.string.rank_hint_text))
}

/**
 * The tutorial's word on the player's rank: a bubble under the HUD's insignia, which beats meanwhile,
 * telling that it can be tapped. It goes when it is tapped, or when the tutorial moves on.
 */
internal object RankHint {
    /** Whether it is up: the HUD's insignia beats while it is. */
    var showing by mutableStateOf(false)
        private set

    private var panel: Entity? = null

    /** Puts [bubble] under [parent], the insects' parent, hidden. */
    fun attach(parent: Entity, bubble: Entity?) {
        showing = false
        panel = bubble ?: return
        parent.addChild(bubble)
        bubble.enabled = false
    }

    fun show() {
        showing = true
        panel?.popIn()
        GameAudio.poppedIn()
    }

    fun hide() {
        if (!showing) return
        showing = false
        panel?.popOut()
    }

    /** Keeps it under the insignia, with the HUD at [hud]: called once a frame, as it moves. */
    fun follow(hud: TransformComponent) {
        panel?.standBy(hud, RANK_HINT_FROM_HUD)
    }
}

/** Where the bubble's upper left corner is from the HUD's centre, in meters: its tail right under the shield. */
private val RANK_HINT_FROM_HUD = Vector3(-0.329f, -0.073f, 0f)
