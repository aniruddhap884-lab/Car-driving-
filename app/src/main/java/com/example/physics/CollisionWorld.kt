package com.example.physics

import com.example.world.GameMapId
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

/**
 * Shared layout constants and collision queries for the Phase 1 Indian Test Track.
 * Both the 3D road builder, minimap overlay, and physics engine read from here so
 * rendered geometry and collision boundaries never drift out of sync.
 */
object TestTrackLayout : MapLayout {
    override val id: GameMapId = GameMapId.TEST_TRACK
    const val STRAIGHT_HALF_Z = 50f
    const val LOOP_RADIUS = 55f          // Also X coordinate of both straights (+/- 55m)
    const val ROAD_WIDTH = 14f
    const val ROAD_HALF_WIDTH = ROAD_WIDTH * 0.5f
    const val SIDEWALK_WIDTH = 2.6f
    const val CROSS_ROAD_HALF_WIDTH = 6f
    const val ROUNDABOUT_OUTER_RADIUS = 13f
    const val ROUNDABOUT_ISLAND_RADIUS = 6.6f

    // Soft outer stadium boundary beyond the grass shoulder
    const val WORLD_BOUNDARY_OFFSET = 21f

    // Spawn position on the east straightaway facing North (-Z)
    const val SPAWN_X = LOOP_RADIUS
    const val SPAWN_Z = 34f
    const val SPAWN_YAW = 0f

    // Start/finish arch Z coordinate on east straightaway
    const val START_ARCH_Z = 18f

    override val spawnX: Float = SPAWN_X
    override val spawnZ: Float = SPAWN_Z
    override val spawnYaw: Float = SPAWN_YAW
    override val worldHalfW: Float = LOOP_RADIUS + WORLD_BOUNDARY_OFFSET
    override val worldHalfH: Float = STRAIGHT_HALF_Z + LOOP_RADIUS + WORLD_BOUNDARY_OFFSET

    private val collisionDelegate = CollisionWorld()

    // Minimum distance from the centerline oval (signed distance to road center)
    fun distanceToLoopCenterline(x: Float, z: Float): Float {
        return when {
            z > STRAIGHT_HALF_Z -> hypot(x, z - STRAIGHT_HALF_Z) - LOOP_RADIUS
            z < -STRAIGHT_HALF_Z -> hypot(x, z + STRAIGHT_HALF_Z) - LOOP_RADIUS
            else -> abs(x) - LOOP_RADIUS
        }
    }

    /** Returns true if the point lies on paved asphalt (loop, crossroad, or roundabout). */
    override fun isOnRoad(x: Float, z: Float): Boolean {
        if (abs(distanceToLoopCenterline(x, z)) <= ROAD_HALF_WIDTH) return true
        if (abs(x) <= LOOP_RADIUS && abs(z) <= CROSS_ROAD_HALF_WIDTH) return true
        val r = hypot(x, z)
        return r in ROUNDABOUT_ISLAND_RADIUS..ROUNDABOUT_OUTER_RADIUS
    }

    /** Returns the closest centerline X, Z and forward tangent yaw (for smart reset). */
    override fun nearestTrackPoint(x: Float, z: Float): FloatArray {
        return when {
            z > STRAIGHT_HALF_Z -> {
                val dx = x
                val dz = z - STRAIGHT_HALF_Z
                val angle = kotlin.math.atan2(dz, dx)
                val nx = cos(angle) * LOOP_RADIUS
                val nz = STRAIGHT_HALF_Z + sin(angle) * LOOP_RADIUS
                val yaw = -angle // Counter-clockwise loop around stadium
                floatArrayOf(nx, nz, yaw)
            }
            z < -STRAIGHT_HALF_Z -> {
                val dx = x
                val dz = z + STRAIGHT_HALF_Z
                val angle = kotlin.math.atan2(dz, dx)
                val nx = cos(angle) * LOOP_RADIUS
                val nz = -STRAIGHT_HALF_Z + sin(angle) * LOOP_RADIUS
                val yaw = -angle
                floatArrayOf(nx, nz, yaw)
            }
            x >= 0f -> floatArrayOf(LOOP_RADIUS, z, 0f)
            else -> floatArrayOf(-LOOP_RADIUS, z, Math.PI.toFloat())
        }
    }

    override fun resolveCollisions(
        pos: Vec3,
        vel: Vec3,
        vehicleRadius: Float,
        result: CollisionResult
    ) {
        collisionDelegate.resolveVehicle(pos, vel, vehicleRadius, result)
    }
}

data class CollisionResult(
    var collided: Boolean = false,
    var impactSpeed: Float = 0f,
    var normalX: Float = 0f,
    var normalZ: Float = 0f
)

/**
 * Resolves vehicle collisions against the stadium outer fence, central roundabout
 * island curb, and static roadside props (start arch pillars).
 */
class CollisionWorld {
    private val circleObstacles = mutableListOf(
        // Central roundabout stone island
        CircleObstacle(0f, 0f, TestTrackLayout.ROUNDABOUT_ISLAND_RADIUS),
        // Start/finish arch pillars flanking the east straightaway
        CircleObstacle(
            TestTrackLayout.LOOP_RADIUS - TestTrackLayout.ROAD_HALF_WIDTH - 2.3f,
            TestTrackLayout.START_ARCH_Z,
            0.9f
        ),
        CircleObstacle(
            TestTrackLayout.LOOP_RADIUS + TestTrackLayout.ROAD_HALF_WIDTH + 2.3f,
            TestTrackLayout.START_ARCH_Z,
            0.9f
        )
    )

    fun resolveVehicle(
        pos: Vec3,
        vel: Vec3,
        vehicleRadius: Float,
        result: CollisionResult
    ) {
        result.collided = false
        result.impactSpeed = 0f
        val restitution = 0.28f

        // 1. Stadium outer perimeter fence
        val maxDist = TestTrackLayout.LOOP_RADIUS + TestTrackLayout.WORLD_BOUNDARY_OFFSET - vehicleRadius
        val dx: Float
        val dz: Float
        when {
            pos.z > TestTrackLayout.STRAIGHT_HALF_Z -> {
                dx = pos.x
                dz = pos.z - TestTrackLayout.STRAIGHT_HALF_Z
                val d = hypot(dx, dz)
                if (d > maxDist && d > 0.001f) {
                    val nx = -dx / d
                    val nz = -dz / d
                    val pen = d - maxDist
                    pos.x += nx * pen
                    pos.z += nz * pen
                    applyBounce(vel, nx, nz, restitution, result)
                }
            }
            pos.z < -TestTrackLayout.STRAIGHT_HALF_Z -> {
                dx = pos.x
                dz = pos.z + TestTrackLayout.STRAIGHT_HALF_Z
                val d = hypot(dx, dz)
                if (d > maxDist && d > 0.001f) {
                    val nx = -dx / d
                    val nz = -dz / d
                    val pen = d - maxDist
                    pos.x += nx * pen
                    pos.z += nz * pen
                    applyBounce(vel, nx, nz, restitution, result)
                }
            }
            else -> {
                if (abs(pos.x) > maxDist) {
                    val nx = if (pos.x > 0f) -1f else 1f
                    pos.x = (if (pos.x > 0f) maxDist else -maxDist)
                    applyBounce(vel, nx, 0f, restitution, result)
                }
            }
        }

        // 2. Circle obstacles (roundabout island & arch pillars)
        for (i in circleObstacles.indices) {
            val obs = circleObstacles[i]
            val odx = pos.x - obs.cx
            val odz = pos.z - obs.cz
            val dist = hypot(odx, odz)
            val minDist = obs.radius + vehicleRadius
            if (dist < minDist) {
                val nx = if (dist > 0.001f) odx / dist else 0f
                val nz = if (dist > 0.001f) odz / dist else 1f
                val pen = minDist - dist
                pos.x += nx * pen
                pos.z += nz * pen
                applyBounce(vel, nx, nz, restitution, result)
            }
        }
    }

    private fun applyBounce(
        vel: Vec3,
        nx: Float,
        nz: Float,
        restitution: Float,
        result: CollisionResult
    ) {
        val vn = vel.x * nx + vel.z * nz
        if (vn < 0f) {
            val impulse = -(1f + restitution) * vn
            vel.x += nx * impulse
            vel.z += nz * impulse
            // Tangential scrape damping so sliding along rails loses speed realistically
            vel.x *= 0.88f
            vel.z *= 0.88f
            result.collided = true
            result.impactSpeed = max(result.impactSpeed, -vn)
            result.normalX = nx
            result.normalZ = nz
        }
    }
}
