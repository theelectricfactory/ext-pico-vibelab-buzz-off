package com.pico.theelectricfactory.vibelab.content

import com.pico.theelectricfactory.vibelab.R
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import com.pico.spatial.core.ecs.Component
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.EntityQueryCondition
import com.pico.spatial.core.ecs.SceneUpdateContext
import com.pico.spatial.core.ecs.System
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlinx.coroutines.delay

/** The `AttachmentPanel` id of the HUD. */
internal const val HUD_PANEL_ID = "hud"

/**
 * The HUD's content: lives, score and play time, the player's rank, which opens their card,
 * a gear for the settings — both pause the round — and buttons to restart or leave, each of which asks first, on the confirm panel. Content only — the look is `HudBar` in
 * `PanelStyle.kt`. Points and lives are Compose state and redraw on change; the clock ticks here.
 */
@Composable
internal fun HudPanel() {
    val seconds by
        produceState(0L, PlayClock.startedAt) {
            while (true) {
                value = PlayClock.elapsedSeconds()
                delay(CLOCK_TICK_MS)
            }
        }
    HudBar(
        lives = Lives.lives,
        maxLives = MAX_LIVES.toInt(),
        score = formatScore(Score.points),
        time = formatClock(seconds),
        scoreLabel = tr(R.string.hud_score),
        rank = Progress.rank,
        rankLabel = tr(R.string.card_open),
        settingsLabel = tr(R.string.hud_settings),
        restartLabel = tr(R.string.hud_restart),
        leaveLabel = tr(R.string.hud_leave),
        rankBeats = RankHint.showing,
        onRank = { RankHint.hide(); Game.openCard() },
        onSettings = Game::openSettings,
        onRestart = { Game.askToConfirm(ConfirmAction.RESTART) },
        onLeave = { Game.askToConfirm(ConfirmAction.LEAVE) },
    )
}

/** Puts this panel [offset] from the HUD's centre, with the HUD at [hud], as if it were part of it; skipped while hidden. */
internal fun Entity.standBy(hud: TransformComponent, offset: Vector3) {
    if (!enabled) return
    components[TransformComponent::class.java]?.apply {
        position = hud.position + hud.quaternion.rotateVector(offset)
        quaternion = hud.quaternion
    }
}

/** Marks the HUD panel's entity for [HudSystem], and holds the heading it trails and its shake. */
internal class HudComponent : Component() {
    /** The direction it sits in around the user, in radians; null until the first frame. */
    var yaw: Float? = null
    /** Whether it is swinging round after the gaze right now, or holding still inside the dead zone. */
    var following = false
    /** The lives last frame, to tell when a sting takes some; null until the first frame. */
    var lastLives: Float? = null
    /** The score last frame, to tell points won from points lost; null between rounds. */
    var lastPoints: Int? = null
    /** Seconds into the shake a lost life or lost points set off; null while still. */
    var shake: Float? = null
}

/**
 * Keeps the HUD in view: [HUD_DISTANCE] from the user's head, [HUD_RISE] above eye level, in the
 * direction they are looking.
 *
 * What lags is that direction, not the position: the HUD always sits on the circle of
 * [HUD_DISTANCE] around the head, so its distance never changes, and it swings round after the gaze
 * — closing [HUD_FOLLOW] of the angle per second — instead of cutting across the circle. It holds
 * still while the gaze stays within [HUD_DEAD_ZONE] of it, so the user can turn to look at its ends
 * and aim at its buttons without it sliding away; once the gaze goes further it follows, until it
 * is back within [HUD_SETTLED] of it. Its tilt is
 * fixed, turned down toward the eyes as a sign overhead would be, so it does not rock as it follows.
 *
 * When a sting takes a life, or a trap insect takes points, it shakes: a quick side-to-side jolt
 * with a little roll, dying away over [HUD_SHAKE_SECONDS]. When points are won it bumps instead — a
 * touch bigger and straight back.
 */
internal class HudSystem : System() {
    override fun update(context: SceneUpdateContext) {
        val huds = context.scene.queryEntity(EntityQueryCondition.hasComponent(HudComponent::class.java))
        for (hud in huds) {
            val state = hud.components[HudComponent::class.java] ?: continue
            val transform = hud.components[TransformComponent::class.java] ?: continue
            val forward = userHeadForward()
            val gaze = atan2(forward.x, forward.z)
            val yaw =
                state.yaw?.let { current ->
                    val off = abs(wrapAngle(gaze - current))
                    if (off > HUD_DEAD_ZONE) state.following = true else if (off < HUD_SETTLED) state.following = false
                    if (!state.following) return@let current
                    // Frame-rate independent easing, the short way round.
                    val blend = 1f - exp(-HUD_FOLLOW * context.deltaTime)
                    current + wrapAngle(gaze - current) * blend
                } ?: gaze
            state.yaw = yaw

            // A life lost since last frame starts the shake over.
            val lives = Lives.lives
            state.lastLives?.let { if (lives < it) state.shake = 0f }
            state.lastLives = lives

            // Points won bump it, points lost shake it. Only within a round: the reset to 0 for the
            // next one is not a loss.
            val points = Score.points
            if (Game.phase == GamePhase.PLAYING) {
                state.lastPoints?.let {
                    if (points > it) hud.bump() else if (points < it) state.shake = 0f
                }
                state.lastPoints = points
            } else {
                state.lastPoints = null
            }
            val jolt = shakeJolt(state, context.deltaTime)

            val direction = Vector3(sin(yaw), 0f, cos(yaw))
            val side = Vector3(cos(yaw), 0f, -sin(yaw))
            transform.position =
                userHeadPosition() + direction * HUD_DISTANCE + Vector3(0f, HUD_RISE, 0f) +
                    side * (jolt * HUD_SHAKE_DISTANCE)
            // Face back along the direction, level side to side, tilted down toward the eyes.
            val facing = Math.toDegrees(atan2(-direction.x, -direction.z).toDouble()).toFloat()
            transform.eulerAngles = EulerAngles(HUD_TILT, facing, jolt * HUD_SHAKE_ROLL)
            MissionBoard.follow(transform)
            RankHint.follow(transform)
        }
    }

    /**
     * Advances [state]'s shake by [dt] and returns where it is, from −1 to 1: a fast swing dying
     * away to 0 by [HUD_SHAKE_SECONDS]. 0 when still.
     */
    private fun shakeJolt(state: HudComponent, dt: Float): Float {
        val t = (state.shake ?: return 0f) + dt
        if (t >= HUD_SHAKE_SECONDS) {
            state.shake = null
            return 0f
        }
        state.shake = t
        val fade = 1f - t / HUD_SHAKE_SECONDS
        return sin(2f * PI.toFloat() * HUD_SHAKE_HZ * t) * fade * fade
    }

    /** [angle] wrapped into (−π, π], so easing always takes the shorter way round. */
    private fun wrapAngle(angle: Float): Float {
        var a = angle
        val twoPi = 2f * PI.toFloat()
        while (a > PI.toFloat()) a -= twoPi
        while (a <= -PI.toFloat()) a += twoPi
        return a
    }
}

/** In front of the user, in meters: far enough to read without refocusing. */
private const val HUD_DISTANCE = 1.0f

/** Above eye level, in meters: over the line of sight, so it does not cover the insects — a glance up reads it. */
private const val HUD_RISE = 0.25f

/** How quickly it swings round after the gaze, per second; lower lags more. */
private const val HUD_FOLLOW = 3.2f

/**
 * How far, in radians, the gaze can turn from the HUD before it follows: 32°, past the HUD's own
 * ends, so looking at any part of it leaves it in place. It then follows until within [HUD_SETTLED].
 */
private val HUD_DEAD_ZONE = Math.toRadians(32.0).toFloat()
private val HUD_SETTLED = Math.toRadians(2.0).toFloat()

/**
 * Degrees it tilts its face down toward the eyes: the angle up from the eyes to the HUD, so it is
 * square-on to the line of sight. Fixed — it does not rock as it follows.
 */
private val HUD_TILT = Math.toDegrees(atan2(HUD_RISE, HUD_DISTANCE).toDouble()).toFloat()

private const val CLOCK_TICK_MS = 250L

/** The lost-life shake: how long it lasts, how fast it swings, and how far — meters side to side, degrees of roll. */
private const val HUD_SHAKE_SECONDS = 0.45f
private const val HUD_SHAKE_HZ = 9f
private const val HUD_SHAKE_DISTANCE = 0.012f
private const val HUD_SHAKE_ROLL = 3f
