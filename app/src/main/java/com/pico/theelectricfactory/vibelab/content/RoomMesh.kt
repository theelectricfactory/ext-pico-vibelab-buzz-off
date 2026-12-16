package com.pico.theelectricfactory.vibelab.content

import android.os.SystemClock
import android.util.Log
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.Component
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.ecs.simulation.CollisionCastHitMode
import com.pico.spatial.core.ecs.simulation.CollisionGroup
import com.pico.spatial.core.lifecycle.Cancellable
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.sense.base.AnchorUpdate
import com.pico.spatial.sense.mesh.MeshAnchor
import com.pico.spatial.sense.mesh.MeshTrackingManager
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "RoomMesh"

/**
 * The real room, for the squashed insects to land on: the spatial mesh the headset builds as the user
 * looks around, one invisible static collider per mesh anchor, under [parent] — the insects' parent —
 * so tables, sofas and beds catch them as well as the floor. [addPhysicsFloor] stays underneath for
 * whatever has not been scanned yet.
 *
 * Follows PICO's spatial-mesh shooting sample: subscribe, then start; each anchor's mesh is loaded
 * off the main thread and turned into a `createStaticMesh` collider; an update reloads it, a removal
 * destroys it, and a newer event for an anchor cancels a load still under way for it. Anchors arrive
 * in Stage coordinates and are converted into [parent]'s, like the head pose.
 *
 * The headset refines its mesh all the time and re-sends every anchor every few seconds: rebuilding
 * on each update would mean many collider rebuilds a second, each one cooking a
 * physics mesh on the main thread and nudging whatever lay on the old one. So a piece is rebuilt at
 * most once every [REBUILD_INTERVAL_MS]; updates arriving sooner are folded into one rebuild at the
 * end of that wait, from the anchor's latest mesh.
 *
 * Built on the main thread when the Stage opens; call [release] when it goes away.
 */
internal class RoomMesh(private val parent: Entity) {
    private val scope = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
    private val pieces = mutableMapOf<UUID, Piece>()
    private val loads = mutableMapOf<UUID, Job>()
    /** When each anchor's piece was last built, in [SystemClock.elapsedRealtime] milliseconds. */
    private val builtAt = mutableMapOf<UUID, Long>()
    /** One physics material for every piece, kept here and released in [release]. */
    private val material =
        PhysicsMaterialResource(staticFriction = 0.8f, dynamicFriction = 0.8f).apply { toGlobal() }
    private val subscription: Cancellable?

    /** A mesh anchor's collider, and the mesh and shape it is made of, which are released with it. */
    private class Piece(val entity: Entity, val mesh: MeshResource, val shape: ShapeResource)

    init {
        // Subscribed before starting, so the first anchors are not missed.
        subscription =
            runCatching { MeshTrackingManager.subscribeAnchorUpdate { update -> scope.launch { handle(update) } } }
                .onFailure { Log.w(TAG, "Mesh updates unavailable", it) }
                .getOrNull()
        runCatching { MeshTrackingManager.start() }.onFailure { Log.w(TAG, "Mesh tracking did not start", it) }
    }

    private fun handle(update: AnchorUpdate<MeshAnchor>) {
        val anchor = update.anchor
        val id = anchor.anchorUUID
        // Whatever was under way for this anchor is out of date now.
        loads.remove(id)?.cancel()
        when (update.event) {
            AnchorUpdate.Event.ADDED,
            AnchorUpdate.Event.LOADED,
            AnchorUpdate.Event.UPDATED -> {
                // A piece already built recently waits out the rest of the interval; the load at the
                // end of it reads the anchor's mesh as it is by then, so no update is lost.
                val wait = builtAt[id]?.let { REBUILD_INTERVAL_MS - (SystemClock.elapsedRealtime() - it) } ?: 0L
                loads[id] = scope.launch {
                    if (wait > 0L) delay(wait)
                    load(anchor)
                }
            }
            AnchorUpdate.Event.REMOVED -> {
                builtAt.remove(id)
                pieces.remove(id)?.let(::destroy)
            }
            AnchorUpdate.Event.UNKNOWN -> Unit
        }
    }

    /** Loads [anchor]'s mesh and puts its collider where the anchor is, replacing any older one. */
    private suspend fun load(anchor: MeshAnchor) {
        val id = anchor.anchorUUID
        val mesh =
            runCatching { withContext(Dispatchers.IO) { MeshResource.loadFromMeshAnchor(id) } }
                .onFailure { Log.w(TAG, "Mesh $id did not load", it) }
                .getOrNull() ?: return
        // Kept alive by us, not by whichever entity used them first; released in destroy().
        mesh.toGlobal()
        val shape = ShapeResource.createStaticMesh(mesh).apply { toGlobal() }
        val entity = Entity()
        entity.components.set(CollisionComponent(collisionShape = listOf(shape), physicsMaterial = material))
        entity.components[TransformComponent::class.java]?.apply {
            position = parent.convertPositionFrom(anchor.transform.position, null)
            quaternion = parent.convertRotationFrom(anchor.transform.rotation.toQuat(), null)
        }
        // So a ray can tell the room from the insects' bodies and the stand-in floor; see [Room].
        entity.components[RoomSurfaceComponent::class.java] = RoomSurfaceComponent()
        parent.addChild(entity)
        pieces.put(id, Piece(entity, mesh, shape))?.let(::destroy)
        builtAt[id] = SystemClock.elapsedRealtime()
        loads.remove(id)
    }

    private fun destroy(piece: Piece) {
        piece.entity.destroy()
        piece.shape.close()
        piece.mesh.close()
    }

    /**
     * The user has just allowed the app the room's data: tracking started without it, so it starts
     * again, now able to deliver the mesh.
     */
    fun restartTracking() {
        runCatching { MeshTrackingManager.stop() }
        runCatching { MeshTrackingManager.start() }.onFailure { Log.w(TAG, "Mesh tracking did not restart", it) }
    }

    fun release() {
        subscription?.cancel()
        runCatching { MeshTrackingManager.stop() }
        scope.cancel()
        loads.clear()
        pieces.values.forEach(::destroy)
        pieces.clear()
        builtAt.clear()
        material.close()
    }
}

/** The room's mesh while the Stage runs, so the Stage can release it; set by the Stage. */
internal object RoomMeshInput {
    var mesh: RoomMesh? = null
}

/** Marks a piece of the room's mesh: a wall, the floor, a piece of furniture. */
internal class RoomSurfaceComponent : Component()

/**
 * The scanned room, asked by ray: whether a wall or a piece of furniture stands between two points,
 * so the living insects keep to the room the user is in — they turn up, aim and are blown only where
 * nothing is in the way. Rays are cast in [space]'s coordinates, the insects' parent, and only the
 * room's own pieces count, not the squashed insects' bodies or the stand-in floor. Where the room
 * has not been scanned nothing is in the way, and the insects fly as they would without it.
 * Main thread only, as the SDK's rays are.
 */
internal object Room {
    /** How far from [from] toward [to] the first surface in the way is, or null if the way is clear. */
    fun blocked(space: Entity, from: Vector3, to: Vector3): Float? {
        val path = to - from
        val length = path.length()
        if (length < MIN_RAY) return null
        val scene = space.scene ?: return null
        return runCatching {
                scene.rayCast(
                    from,
                    path.normalize(),
                    length,
                    CollisionCastHitMode.ALL,
                    CollisionGroup(CollisionGroup.COLLISION_GROUP_DEFAULT),
                    space,
                )
            }
            .onFailure { Log.w(TAG, "Room ray failed", it) }
            .getOrNull()
            ?.results
            ?.filter { it.entity.components.has(RoomSurfaceComponent::class.java) }
            ?.minOfOrNull { it.distance }
    }

    /** Whether nothing stands between [from] and [to]. */
    fun clear(space: Entity, from: Vector3, to: Vector3): Boolean = blocked(space, from, to) == null

    /** [to], or as far toward it from [from] as goes before the first surface in the way, [WALL_MARGIN] short. */
    fun reach(space: Entity, from: Vector3, to: Vector3): Vector3 {
        val hit = blocked(space, from, to) ?: return to
        return from + (to - from).normalize() * (hit - WALL_MARGIN).coerceAtLeast(0f)
    }

    /**
     * One of [candidate]'s points that the user can see from [head] with nothing in the way, and — if
     * [from] is given — that can be flown to from there: tried up to [ROOM_TRIES] times; failing that,
     * the last one brought short of whatever is in the way.
     */
    fun pick(space: Entity, head: Vector3, from: Vector3? = null, candidate: () -> Vector3): Vector3 {
        var last = candidate()
        repeat(ROOM_TRIES) {
            if (clear(space, head, last) && (from == null || clear(space, from, last))) return last
            last = candidate()
        }
        return reach(space, from ?: head, last)
    }
}

/** The soonest, in milliseconds, a piece of the room's mesh is rebuilt after its last build. */
private const val REBUILD_INTERVAL_MS = 10_000L

/** How far short of a wall an insect stops, in meters, and how many points are tried for a clear one. */
private const val WALL_MARGIN = 0.15f
private const val ROOM_TRIES = 6
/** Shorter rays than this, in meters, are not cast: nothing fits in between. */
private const val MIN_RAY = 0.01f
