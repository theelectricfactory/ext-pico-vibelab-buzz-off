package com.pico.theelectricfactory.vibelab.content

import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import com.pico.spatial.core.ecs.Component
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.EntityQueryCondition
import com.pico.spatial.core.ecs.SceneUpdateContext
import com.pico.spatial.core.ecs.System
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.pico.theelectricfactory.vibelab.R
import java.util.concurrent.atomic.AtomicReferenceArray
import kotlin.math.pow
import kotlin.random.Random

/**
 * What a callout says, and how: one of the game's words — a string resource, so it shows in the
 * player's language — in its look, with an optional tag under it, a combo's "x3", the same in every
 * language.
 */
internal data class Callout(@StringRes val word: Int, val look: CalloutLook, val tag: String? = null)

/** The words, each in its look. */
internal object Words {
    val NICE = Callout(R.string.callout_nice, CalloutLook.GOLD)
    val POW = Callout(R.string.callout_pow, CalloutLook.CYAN)
    val SMACK = Callout(R.string.callout_smack, CalloutLook.PINK)
    val SPLAT = Callout(R.string.callout_splat, CalloutLook.GOLD)
    val OUCH = Callout(R.string.callout_ouch, CalloutLook.HURT)
    val ITCHY = Callout(R.string.callout_itchy, CalloutLook.HURT)
    val BZZT = Callout(R.string.callout_bzzt, CalloutLook.ERROR)
}

/** How many callouts can be up at once: a combo, a sting and a good bug squashed all together. */
internal const val CALLOUT_COUNT = 3

/** The `AttachmentPanel` id of callout [slot]. */
internal fun calloutId(slot: Int) = "callout_$slot"

/**
 * Callout [slot], showing [callout]. Content only — the look is `WordCallout`. Like the points
 * badges, it tells [Callouts] each time it is drawn, so it only pops once the new word is on it.
 */
@Composable
internal fun CalloutPanel(slot: Int, callout: Callout) {
    Box(modifier = Modifier.drawBehind { Callouts.drawn(slot, callout) }) {
        WordCallout(tr(callout.word), callout.look, callout.tag)
    }
}

/**
 * The word callouts: SPLAT!, OUCH! and the rest. Each is an `AttachmentPanel`
 * moved by [CalloutSystem], built the way the points badges are; the Stage declares [CALLOUT_COUNT],
 * hands their entities to [attach] with a way to set what each shows, and they are reused in turn.
 *
 * A callout shows either by something in the room — just above a squashed insect, rising — or, for a
 * sting, locked to the head just above the middle of the view, so it is seen wherever the user looks.
 */
internal object Callouts {
    private var panels: List<Entity> = emptyList()
    private var setCallout: (slot: Int, callout: Callout) -> Unit = { _, _ -> }
    private var next = 0
    /** The combo callout up now, so a clap squashing several at once grows it instead of stacking more. */
    private var comboSlot = -1
    private var comboAt = 0L

    /** What each panel was last drawn showing; written from the UI thread's draw pass. */
    private val drawnCallouts = AtomicReferenceArray<Callout?>(CALLOUT_COUNT)

    fun drawn(slot: Int, callout: Callout) {
        if (slot in 0 until drawnCallouts.length()) drawnCallouts.set(slot, callout)
    }

    fun isDrawn(slot: Int, callout: Callout): Boolean =
        slot in 0 until drawnCallouts.length() && drawnCallouts.get(slot) == callout

    fun attach(panels: List<Entity>, setCallout: (slot: Int, callout: Callout) -> Unit) {
        this.panels = panels
        this.setCallout = setCallout
        next = 0
        comboSlot = -1
        panels.forEach { it.enabled = false }
    }

    fun detach() {
        panels = emptyList()
        setCallout = { _, _ -> }
    }

    /**
     * [callout] pops just above [position], in the insects' parent space, a little to its left, and rises — or, if it
     * [sinks], as for a good bug squashed, pops just below it and goes down, under the points lost
     * sinking beside it. It comes [CALLOUT_DELAY] after the squash, once the points have shown.
     */
    fun above(position: Vector3, callout: Callout, sinks: Boolean = false) {
        val offset = if (sinks) -CALLOUT_BELOW else CALLOUT_ABOVE
        show(CalloutComponent(callout, start = position + leftOf(position) + Vector3(0f, offset, 0f), headLocked = false, sinks = sinks, delay = CALLOUT_DELAY))
    }

    /**
     * A combo's [callout] at [position]. Squashes of one clap land in the same moment: the second and
     * later ones replace the callout the first put up, so a triple shows once, as x3. It comes
     * [CALLOUT_DELAY] after the squash, as [above]'s do.
     */
    fun combo(position: Vector3, callout: Callout) {
        val now = SystemClock.elapsedRealtime()
        val slot = comboSlot.takeIf { it >= 0 && now - comboAt <= SAME_CLAP_MS }
        comboAt = now
        comboSlot = show(CalloutComponent(callout, position + leftOf(position) + Vector3(0f, CALLOUT_ABOVE, 0f), headLocked = false, delay = CALLOUT_DELAY), slot)
    }

    /** [CALLOUT_LEFT] to the left of [position] as the user sees it: away from the points badge on its right. */
    private fun leftOf(position: Vector3): Vector3 = userRightAt(position) * -CALLOUT_LEFT

    /** [callout] pops just above the middle of the user's view, and stays there as they turn. */
    fun inView(callout: Callout) {
        show(CalloutComponent(callout, start = Vector3(), headLocked = true))
    }

    /**
     * Sets a panel showing the callout and starts it; [slot] to reuse that panel, or the next in turn.
     * Setting what it shows only recomposes it on a later frame, so it waits, tiny but enabled so it
     * does draw, until [isDrawn] says the new word is on it — as the points badges do.
     */
    private fun show(state: CalloutComponent, slot: Int? = null): Int {
        if (panels.isEmpty()) return -1
        val index = slot ?: next.also { next = (next + 1) % panels.size }
        val panel = panels[index]
        state.slot = index
        state.tilt = Random.nextFloat() * 2f * CALLOUT_TILT - CALLOUT_TILT
        setCallout(index, state.callout)
        panel.components[TransformComponent::class.java]?.scaleVector = Vector3(CALLOUT_MIN_SCALE)
        panel.components[CalloutComponent::class.java] = state
        panel.enabled = true
        return index
    }
}

/**
 * A callout on its way: wait [delay] seconds and to be drawn, then pop, rise — or sink — shrink away.
 * See [CalloutSystem].
 */
internal class CalloutComponent(
    val callout: Callout,
    val start: Vector3,
    val headLocked: Boolean,
    val sinks: Boolean = false,
    val delay: Float = 0f,
) : Component() {
    var slot = 0
    /** Its tilt, in degrees, as the words lean in the design: picked at random each time. */
    var tilt = 0f
    var waited = 0f
    var ready = false
    var elapsed = 0f
}

/**
 * Animates every callout: it pops in past full size, rises a little while it can be read — sinks, for a
 * good bug squashed — then
 * shrinks away and is hidden. It faces the user throughout, leaning by its tilt; a head-locked one
 * keeps to its place in the user's view.
 */
internal class CalloutSystem : System() {
    override fun update(context: SceneUpdateContext) {
        val showing = context.scene.queryEntity(EntityQueryCondition.hasComponent(CalloutComponent::class.java))
        val done = mutableListOf<Entity>()
        for (panel in showing) {
            val callout = panel.components[CalloutComponent::class.java] ?: continue
            val transform = panel.components[TransformComponent::class.java] ?: continue
            if (!callout.ready) {
                callout.waited += context.deltaTime
                callout.ready =
                    callout.waited >= callout.delay &&
                    (Callouts.isDrawn(callout.slot, callout.callout) || callout.waited >= callout.delay + CALLOUT_MAX_WAIT)
                place(panel, callout, transform, rise = 0f)
                continue
            }
            callout.elapsed += context.deltaTime
            val t = callout.elapsed
            val rise = 1f - (1f - (t / CALLOUT_SECONDS).coerceAtMost(1f)).pow(3)
            place(panel, callout, transform, rise)
            val shrinkStart = CALLOUT_SECONDS - CALLOUT_SHRINK_SECONDS
            val scale =
                when {
                    t < CALLOUT_POP_SECONDS -> easeOutBack(t / CALLOUT_POP_SECONDS)
                    t < shrinkStart -> 1f
                    else -> 1f - ((t - shrinkStart) / CALLOUT_SHRINK_SECONDS).coerceAtMost(1f)
                }
            transform.scaleVector = Vector3(scale.coerceAtLeast(CALLOUT_MIN_SCALE))
            if (t >= CALLOUT_SECONDS) done += panel
        }
        // Hidden after the query loop, not while iterating it.
        for (panel in done) {
            panel.components.remove(CalloutComponent::class.java)
            panel.enabled = false
        }
    }

    /** Puts the callout where it goes, [rise] of the way up — or down — facing the user and leaning by its tilt. */
    private fun place(panel: Entity, callout: CalloutComponent, transform: TransformComponent, rise: Float) {
        val lift = Vector3(0f, CALLOUT_RISE * rise * if (callout.sinks) -1f else 1f, 0f)
        transform.position =
            if (callout.headLocked) {
                userHeadPosition() +
                    userHeadRotation().rotateVector(Vector3(0f, CALLOUT_VIEW_ABOVE, -CALLOUT_VIEW_DISTANCE)) + lift
            } else {
                callout.start + lift
            }
        faceHead(panel, transform)
        transform.eulerAngles = transform.eulerAngles.let { EulerAngles(it.pitch, it.yaw, callout.tilt) }
    }

    /** 0 → 1, overshooting past 1 near the end before settling. */
    private fun easeOutBack(t: Float): Float {
        val c1 = 1.70158f
        val c3 = c1 + 1f
        return 1f + c3 * (t - 1f).pow(3) + c1 * (t - 1f).pow(2)
    }
}

/**
 * Combos: squash bad bugs one after another, each within [COMBO_WINDOW_MS] of the last, and from the
 * second on every one adds a bonus that grows with the chain — +15 at x2, +20 at x3, +30 at x4, +45
 * at x5, the step growing by 5 each time, up to +[COMBO_MAX_BONUS] a bug — and a callout that grows with it: NICE!, POW!, SMACK!,
 * then SPLAT! from x5, tagged "x2", "x3"… All the bugs of one clap count. Squashing a good bug, or
 * being stung, breaks the chain.
 */
internal object Combo {
    /** How many bad bugs in a row so far; 0 with none. */
    var chain = 0
        private set
    /** How many of those, the last ones, the honey had not drawn. */
    private var unlured = 0
    /** When the last bad bug went, in [GameTime]: a pause in the middle does not cost the chain. */
    private var lastAt = 0L

    /** Whether another bad bug now would still carry the chain on. */
    val live: Boolean
        get() = chain > 0 && GameTime.now() - lastAt <= COMBO_WINDOW_MS

    /**
     * A bug of [type] was squashed at [position], [lured] there by honey or not: extends or starts the chain, scores the bonus and
     * shows the callout — or, for a good bug, breaks the chain with a BZZT!. Returns the chain now.
     */
    fun squashed(type: InsectType, position: Vector3, lured: Boolean): Int {
        if (type.good) {
            chain = 0
            Callouts.above(position, Words.BZZT, sinks = true)
            return 0
        }
        val now = GameTime.now()
        chain = if (live) chain + 1 else 1
        unlured = if (lured) 0 else if (chain > 1) unlured + 1 else 1
        lastAt = now
        if (chain >= 2) {
            val bonus = bonusFor(chain)
            Score.addBonus(bonus)
            Progress.combo(chain, unlured, bonus)
            Callouts.combo(position, wordFor(chain).copy(tag = "x$chain"))
        }
        return chain
    }

    /** A sting breaks the chain, and says so: ITCHY! for a mosquito's, OUCH! for a wasp's whole life. */
    fun stung(lives: Float) {
        chain = 0
        Callouts.inView(if (lives >= 1f) Words.OUCH else Words.ITCHY)
    }

    fun reset() {
        chain = 0
        lastAt = 0L
    }

    /** +15 at x2, then the step grows by 5 each time: 20, 30, 45, 65, 90, and [COMBO_MAX_BONUS] from x8 on. */
    private fun bonusFor(chain: Int): Int =
        (COMBO_FIRST_BONUS + COMBO_STEP * ((chain - 2) * (chain - 1) / 2)).coerceAtMost(COMBO_MAX_BONUS)

    private fun wordFor(chain: Int): Callout =
        when (chain) {
            2 -> Words.NICE
            3 -> Words.POW
            4 -> Words.SMACK
            else -> Words.SPLAT
        }
}

/** How soon after the last bad bug the next must be squashed to keep the chain going. */
private const val COMBO_WINDOW_MS = 1_000L
/** The x2 bonus, and how much the step between bonuses grows each time. */
private const val COMBO_FIRST_BONUS = 15
private const val COMBO_STEP = 5
/**
 * The most one bug adds. Only the honey's swarms chain this far: uncapped, one jar could be
 * worth more than the rest of the round.
 */
private const val COMBO_MAX_BONUS = 100
/** Squashes this close together are one clap's: the combo callout grows rather than stacks. */
private const val SAME_CLAP_MS = 150L

/** How far above a squashed insect a callout starts, in meters, clear of the points badge beside it. */
private const val CALLOUT_ABOVE = 0.09f
/** How far to the insect's left, as the user sees it, a callout starts, in meters: the points badge is on its right. */
private const val CALLOUT_LEFT = 0.06f
/** How far below it a sinking callout starts — a good bug's BZZT! — clear of the points lost beside it, in meters. */
private const val CALLOUT_BELOW = 0.09f
/** How far it rises over its life — or sinks — in meters. */
private const val CALLOUT_RISE = 0.05f
/** A sting's callout: how far in front of the eyes, and how far above the middle of the view, in meters. */
private const val CALLOUT_VIEW_DISTANCE = 0.6f
private const val CALLOUT_VIEW_ABOVE = 0.1f
/** How far a callout leans either way, at most, in degrees. */
private const val CALLOUT_TILT = 10f

/** How long after the squash its callout pops, in seconds: the points badge goes first. */
private const val CALLOUT_DELAY = 0.3f

/** Its whole life, in seconds — pop, rise and read, shrink — and its parts. */
private const val CALLOUT_SECONDS = 1.1f
private const val CALLOUT_POP_SECONDS = 0.22f
private const val CALLOUT_SHRINK_SECONDS = 0.25f
/** The longest a callout waits to be redrawn with its new word before popping anyway, in seconds. */
private const val CALLOUT_MAX_WAIT = 0.25f
/** Never exactly zero: a zero scale is a degenerate transform. */
private const val CALLOUT_MIN_SCALE = 0.01f
