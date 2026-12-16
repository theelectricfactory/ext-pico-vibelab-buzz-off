package com.pico.theelectricfactory.vibelab.content

import kotlin.math.exp

/**
 * How hard the round is now, from 0 to 1, by how long it has run since its tutorial, if it had one
 * ([Tutorial.progressSeconds]): 0, flat, for the first [DIFFICULTY_FLAT] seconds; then rising
 * exponentially — slowly at first, steeply at the end — to 1 at [DIFFICULTY_RAMP] seconds past that,
 * and held there.
 *
 * The attacks read it through [between], each tuned value going from its easy end, the game's
 * starting value, to its hardest. Read when a stage of an attack starts, so nothing changes in the
 * middle of one. A new round starts the clock, and the curve, over.
 */
internal object Difficulty {
    fun level(): Float {
        val past = Tutorial.progressSeconds() - DIFFICULTY_FLAT
        if (past <= 0f) return 0f
        val full = exp(DIFFICULTY_RAMP / DIFFICULTY_TAU) - 1f
        return ((exp(past / DIFFICULTY_TAU) - 1f) / full).coerceAtMost(1f)
    }

    /** [easy] at level 0, [hardest] at level 1, and in between along the curve. */
    fun between(easy: Float, hardest: Float): Float = easy + (hardest - easy) * level()
}

/** Seconds the difficulty stays at its easiest: none — it starts climbing as the tutorial ends. */
private const val DIFFICULTY_FLAT = 0f

/** Seconds until it is at its hardest: three minutes after the tutorial. */
private const val DIFFICULTY_RAMP = 180f

/**
 * The curve's shape, in seconds: smaller is flatter for longer, then steeper. At 70 s the level is
 * about 0.1 at 1:10, 0.2 at 1:40, 0.4 at 2:10, 0.65 at 2:35 and 1 at 3:00.
 */
private const val DIFFICULTY_TAU = 70f
