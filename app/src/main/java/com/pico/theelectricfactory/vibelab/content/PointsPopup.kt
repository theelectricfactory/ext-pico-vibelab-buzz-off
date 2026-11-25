package com.pico.theelectricfactory.vibelab.content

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
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.tracking.hmd.HMDTrackingProvider
import java.util.concurrent.atomic.AtomicReferenceArray
import kotlin.math.atan2
import kotlin.math.pow
import kotlin.math.sqrt

/** How many points badges can be on screen at once; more squashes than this reuse the oldest. */
internal const val POINTS_POPUP_COUNT = 6

/** The `AttachmentPanel` id of badge [slot]. */
internal fun pointsPopupId(slot: Int) = "points_popup_$slot"

/**
 * The head tracking source, and the space to express it in. Systems are created by the SDK with no
 * arguments, so the Stage hands both over here for as long as it is running: [provider] reports the
 * head in Stage coordinates, and [space] is the insects' parent, which everything head-relative is
 * placed in.
 */
internal object HeadInput {
    @Volatile var provider: HMDTrackingProvider? = null
    @Volatile var space: Entity? = null

    /** The last pose converted, keyed by the tracking sample it came from: asked for many times a frame. */
    private var sample: Any? = null
    private var position: Vector3 = FALLBACK_HEAD
    private var rotation: Quat = Quat()

    /** Whether head tracking has reported a real pose yet: until then [pose] is [FALLBACK_HEAD]. */
    fun tracked(): Boolean = provider?.latestData?.hmdPose?.position?.let { it.length() != 0f } == true

    /**
     * The head's position and rotation in [space]. The SDK reports tracking in the Stage's
     * coordinates and asks for a conversion into the entity's own; the insects' parent is not
     * guaranteed to sit at the Stage's origin untransformed — a recenter, say, can move one off the
     * other. Before the first pose arrives (it starts at zero) it is [FALLBACK_HEAD], straight ahead.
     */
    fun pose(): Pair<Vector3, Quat> {
        val data = provider?.latestData
        if (data !== sample) {
            sample = data
            val reported = data?.hmdPose
            if (reported == null || reported.position.length() == 0f) {
                position = FALLBACK_HEAD
                rotation = Quat()
            } else {
                val into = space
                position = into?.convertPositionFrom(reported.position, null) ?: reported.position
                rotation = into?.convertRotationFrom(reported.rotation, null) ?: reported.rotation
            }
        }
        return position to rotation
    }
}

/** The user's head now, in the insects' parent space; see [HeadInput.pose]. */
internal fun userHeadPosition(): Vector3 = HeadInput.pose().first

/** The head's rotation in the insects' parent space; see [HeadInput.pose]. */
internal fun userHeadRotation(): Quat = HeadInput.pose().second

/**
 * Where the user is looking, flattened onto the floor plane and normalised: the head's forward
 * (−Z, the Stage's own convention for "ahead") turned by its rotation. Straight ahead (−Z) before
 * the first pose, or when the user looks straight up or down and the flattened direction vanishes.
 */
internal fun userHeadForward(): Vector3 {
    val forward = userHeadRotation().rotateVector(Vector3(0f, 0f, -1f))
    val flat = Vector3(forward.x, 0f, forward.z)
    return if (flat.length() < 0.1f) Vector3(0f, 0f, -1f) else flat.normalize()
}

/**
 * Turns [badge] — a child of the insects' parent — to face the user's head: yaw and pitch, so it
 * tilts up or down when the head is above or below it.
 */
internal fun faceHead(badge: Entity, transform: TransformComponent) {
    val toHead = userHeadPosition() - transform.position
    val horizontal = sqrt(toHead.x * toHead.x + toHead.z * toHead.z)
    // A panel shows its face along +Z. A positive pitch tips +Z downward, so looking up needs a negative one.
    val yaw = atan2(toHead.x, toHead.z).toDegrees()
    val pitch = -atan2(toHead.y, horizontal).toDegrees()
    transform.eulerAngles = EulerAngles(pitch, yaw, 0f)
}

/**
 * What points badge [slot] shows: what [type] is worth, "+10" or "−50". The look is `PointsBadge`;
 * this only tells [PointsPopups] each time the badge is drawn with a type, so it pops only once the
 * new number is on it.
 */
@Composable
internal fun PointsPopup(slot: Int, type: InsectType) {
    val points = type.points
    Box(modifier = Modifier.drawBehind { PointsPopups.drawn(slot, type) }) {
        PointsBadge(text = if (points >= 0) "+$points" else "−${-points}", type = type)
    }
}

/**
 * The points badges that pop out of squashed insects, after the same idea as the globe game's:
 * each badge is an `AttachmentPanel` — a Compose panel placed in 3D — moved by an ECS system.
 *
 * The Stage declares [POINTS_POPUP_COUNT] badges, hands their entities to [attach] along with a way
 * to set the insect each one shows the points of, and [InsectSquashSystem] calls [show]. Badges are reused in
 * turn, so several squashes at once each get their own.
 */
internal object PointsPopups {
    private var badges: List<Entity> = emptyList()
    private var setType: (slot: Int, type: InsectType) -> Unit = { _, _ -> }
    private var next = 0

    /** What each badge was last drawn showing; written from the UI thread's draw pass. */
    private val drawnTypes = AtomicReferenceArray<InsectType?>(POINTS_POPUP_COUNT)

    fun drawn(slot: Int, type: InsectType) {
        if (slot in 0 until drawnTypes.length()) drawnTypes.set(slot, type)
    }

    /** Whether badge [slot] has been drawn showing [type] — it may still hold the previous insect's. */
    fun isDrawn(slot: Int, type: InsectType): Boolean =
        slot in 0 until drawnTypes.length() && drawnTypes.get(slot) == type

    fun attach(badges: List<Entity>, setType: (slot: Int, type: InsectType) -> Unit) {
        this.badges = badges
        this.setType = setType
        next = 0
        badges.forEach { it.enabled = false }
    }

    fun detach() {
        badges = emptyList()
        setType = { _, _ -> }
    }

    /**
     * Pops what a squashed [type] is worth at [position], in the badges' parent space — the insects'
     * parent — and turns it to face the user. Must run on the main thread.
     *
     * Setting the type only recomposes the badge on a later frame, so until it has been drawn with
     * it, it would still show the last insect's number and colour. It waits at [POPUP_MIN_SCALE],
     * enabled so it does draw, and [PointsPopupSystem] starts the pop once [isDrawn] says so.
     */
    fun show(position: Vector3, type: InsectType) {
        if (badges.isEmpty()) return
        val slot = next
        next = (next + 1) % badges.size
        val badge = badges[slot]
        setType(slot, type)
        val start = position + besideInsect(position)
        badge.components[TransformComponent::class.java]?.let { transform ->
            transform.position = start
            transform.scaleVector = Vector3(POPUP_MIN_SCALE)
            faceHead(badge, transform)
        }
        badge.components[PointsPopupComponent::class.java] = PointsPopupComponent(start, slot, type)
        badge.enabled = true
    }
}

/**
 * Where a badge starts relative to an insect at [position]: [POPUP_START_BESIDE] to its right as the
 * user sees it — sideways across the line from the head — and at the insect's own height.
 */
private fun besideInsect(position: Vector3): Vector3 = userRightAt(position) * POPUP_START_BESIDE

/** The user's right, level, as they look at [position]: sideways across the line from their head to it. */
internal fun userRightAt(position: Vector3): Vector3 {
    val toHead = userHeadPosition() - position
    val flat = Vector3(toHead.x, 0f, toHead.z)
    // The user looks along −flat; their right is that crossed with up. Looking down −Z, it is +X.
    return if (flat.length() < 0.01f) Vector3(1f, 0f, 0f) else Vector3(flat.z, 0f, -flat.x).normalize()
}

/** A badge on its way: wait to be drawn, then pop, rise, shrink away. See [PointsPopupSystem]. */
internal class PointsPopupComponent(val start: Vector3, val slot: Int, val type: InsectType) : Component() {
    /** Seconds spent waiting for the badge to be drawn with [type]. */
    var waited = 0f
    var ready = false
    var elapsed = 0f
}

/**
 * Animates every badge carrying [PointsPopupComponent]: it pops in with an overshoot, rises
 * [POPUP_RISE] while easing out — sinks it, for points lost — holds full size so it can be read,
 * then shrinks to nothing and is
 * hidden. Every frame it turns to face the user's head, so it stays readable as they move.
 */
internal class PointsPopupSystem : System() {
    override fun update(context: SceneUpdateContext) {
        val popping =
            context.scene.queryEntity(EntityQueryCondition.hasComponent(PointsPopupComponent::class.java))
        val done = mutableListOf<Entity>()
        for (badge in popping) {
            val popup = badge.components[PointsPopupComponent::class.java] ?: continue
            val transform = badge.components[TransformComponent::class.java] ?: continue
            if (!popup.ready) {
                // Still showing the last insect's number: hold, tiny, until it is redrawn — or give
                // up waiting, so a badge never gets stuck.
                popup.waited += context.deltaTime
                popup.ready = PointsPopups.isDrawn(popup.slot, popup.type) || popup.waited >= POPUP_MAX_WAIT
                faceHead(badge, transform)
                continue
            }
            popup.elapsed += context.deltaTime
            val t = popup.elapsed

            val rise = easeOutCubic((t / POPUP_SECONDS).coerceAtMost(1f))
            // Points won float up; points lost sink.
            val direction = if (popup.type.points < 0) -1f else 1f
            transform.position = popup.start + Vector3(0f, POPUP_RISE * rise * direction, 0f)

            val shrinkStart = POPUP_SECONDS - POPUP_SHRINK_SECONDS
            val scale =
                when {
                    t < POPUP_POP_SECONDS -> easeOutBack(t / POPUP_POP_SECONDS)
                    t < shrinkStart -> 1f
                    else -> 1f - ((t - shrinkStart) / POPUP_SHRINK_SECONDS).coerceAtMost(1f)
                }
            transform.scaleVector = Vector3(scale.coerceAtLeast(POPUP_MIN_SCALE))
            faceHead(badge, transform)

            if (t >= POPUP_SECONDS) done += badge
        }
        // Hidden after the query loop, not while iterating it.
        for (badge in done) {
            badge.components.remove(PointsPopupComponent::class.java)
            badge.enabled = false
        }
    }

    private fun easeOutCubic(t: Float): Float = 1f - (1f - t).pow(3)

    /** 0 → 1, overshooting past 1 near the end before settling. */
    private fun easeOutBack(t: Float): Float {
        val c1 = 1.70158f
        val c3 = c1 + 1f
        return 1f + c3 * (t - 1f).pow(3) + c1 * (t - 1f).pow(2)
    }
}

private fun Float.toDegrees(): Float = Math.toDegrees(toDouble()).toFloat()

/** Where to face before head tracking has a pose: standing eye height above the Stage's origin. */
private val FALLBACK_HEAD = Vector3(0f, 1.6f, 0f)

/** How far to the right of the insect the badge appears, in meters. */
private const val POPUP_START_BESIDE = 0.07f

/** How far it rises over its life — or sinks, for points lost — in meters. */
private const val POPUP_RISE = 0.05f

/** Its whole life, in seconds: pop, rise and read, shrink. */
private const val POPUP_SECONDS = 1.2f

private const val POPUP_POP_SECONDS = 0.25f
private const val POPUP_SHRINK_SECONDS = 0.3f

/** The longest a badge waits to be redrawn with its new number before popping anyway, in seconds. */
private const val POPUP_MAX_WAIT = 0.25f

/** Never exactly zero: a zero scale is a degenerate transform. */
private const val POPUP_MIN_SCALE = 0.01f
