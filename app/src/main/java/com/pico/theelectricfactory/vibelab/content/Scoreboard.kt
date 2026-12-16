package com.pico.theelectricfactory.vibelab.content

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.setValue
import java.util.Locale

/*
 * The player's tally — points, lives, play time, insects squashed and attacks dodged — plus the
 * records across sessions. All Compose state, so the HUD and the game-over panel redraw the moment
 * one changes. Written on the main thread, by the ECS systems and by [Game].
 */

/** The player's score: each squashed insect adds its [InsectType.points]. */
internal object Score {
    var points by mutableIntStateOf(0)
        private set

    fun add(type: InsectType) {
        points += type.points
    }

    /** A combo's bonus on top of the insects' own points; see [Combo]. */
    fun addBonus(bonus: Int) {
        points += bonus
    }

    fun reset() {
        points = 0
    }
}

/**
 * The player's lives: [MAX_LIVES] to start, and each sting takes its insect's share — a whole one
 * for a wasp, half for a mosquito. Running out ends the round. Stings outside a round do nothing.
 */
internal object Lives {
    var lives by mutableFloatStateOf(MAX_LIVES)
        private set

    fun sting(amount: Float) {
        if (Game.phase != GamePhase.PLAYING) return
        lives = (lives - amount).coerceAtLeast(0f)
        StingFlashInput.flash?.trigger(amount)
        // OUCH! — the red stickers close in from the edges of the view, the word in the middle, and
        // the combo chain is broken.
        ParticlesInput.particles?.ouch(amount)
        Combo.stung(amount)
        Progress.stung()
        GameAudio.stung(amount)
        if (lives <= 0f) Game.over()
    }

    fun reset() {
        lives = MAX_LIVES
    }
}

/** Play time: counts from the moment the game starts — after the intro, when there is one. */
internal object PlayClock {
    /** When the game started, in [GameTime] milliseconds — paused time left out; 0 before it has. */
    var startedAt by mutableLongStateOf(0L)
        private set

    /** When the round ended, or 0 while it runs: the clock stops there. */
    private var stoppedAt = 0L

    fun start() {
        startedAt = GameTime.now()
        stoppedAt = 0L
    }

    fun stop() {
        if (startedAt != 0L && stoppedAt == 0L) stoppedAt = GameTime.now()
    }

    fun reset() {
        startedAt = 0L
        stoppedAt = 0L
    }

    /** Whole seconds the round has run — up to now, or to when it stopped — or 0 before it starts. */
    fun elapsedSeconds(): Long {
        if (startedAt == 0L) return 0L
        val end = if (stoppedAt != 0L) stoppedAt else GameTime.now()
        return (end - startedAt) / 1_000L
    }
}

/** This round's insects squashed, by type, and attacks dodged: a lunge that ended without stinging. */
internal object Stats {
    val squashed = mutableStateMapOf<InsectType, Int>()
    var dodges by mutableIntStateOf(0)
        private set

    fun squashed(type: InsectType) {
        squashed[type] = (squashed[type] ?: 0) + 1
    }

    fun dodged() {
        dodges += 1
        Progress.dodged(slowed = PowerUpEffects.slowed)
    }

    fun reset() {
        squashed.clear()
        dodges = 0
    }
}

/**
 * The best resistance time and best score, kept on the device across sessions. Call [load] before
 * the first round ends; [submit] folds a finished round in and saves.
 */
internal object Records {
    private var prefs: SharedPreferences? = null

    var bestSeconds by mutableLongStateOf(0L)
        private set

    /** Null until a round has been played: a first score of 0, or below, is still a record. */
    private var bestPoints: Int? = null

    /** Whether there is a best score to beat: a round has been played before. */
    val hasBest: Boolean
        get() = bestPoints != null

    fun load(context: Context) {
        val store = context.getSharedPreferences(RECORDS_FILE, Context.MODE_PRIVATE)
        prefs = store
        bestSeconds = store.getLong(KEY_BEST_SECONDS, 0L)
        bestPoints = if (store.contains(KEY_BEST_POINTS)) store.getInt(KEY_BEST_POINTS, 0) else null
    }

    /** Forgets them, for good. */
    fun reset() {
        prefs?.edit()?.clear()?.apply()
        bestSeconds = 0L
        bestPoints = null
    }

    fun submit(seconds: Long, points: Int, ended: Boolean): RoundResult {
        val newBestTime = seconds > bestSeconds
        val newBestPoints = bestPoints.let { it == null || points > it }
        if (newBestTime) bestSeconds = seconds
        if (newBestPoints) bestPoints = points
        prefs?.edit()?.apply {
            putLong(KEY_BEST_SECONDS, bestSeconds)
            bestPoints?.let { putInt(KEY_BEST_POINTS, it) }
            apply()
        }
        return RoundResult(seconds, points, bestSeconds, bestPoints ?: points, newBestTime, newBestPoints, ended)
    }
}

/** "4,380": grouped, the same on every device. */
internal fun formatScore(points: Int): String = "%,d".format(Locale.US, points)

/** "01:05" for 65 seconds. */
internal fun formatClock(seconds: Long): String = "%02d:%02d".format(seconds / 60, seconds % 60)

/** "1:05" for 65 seconds: as it reads within a sentence. */
internal fun formatMinutes(seconds: Int): String = "%d:%02d".format(Locale.US, seconds / 60, seconds % 60)

private const val RECORDS_FILE = "buzzoff_records"
private const val KEY_BEST_SECONDS = "best_seconds"
private const val KEY_BEST_POINTS = "best_points"

internal const val MAX_LIVES = 3f
