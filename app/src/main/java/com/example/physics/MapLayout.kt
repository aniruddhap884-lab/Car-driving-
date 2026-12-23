package com.example.physics

import com.example.world.GameMapId
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Shared contract implemented by every playable map layout so physics,
 * smart resets, minimaps, and collision bounds stay in sync with rendered 3D geometry.
 */
interface MapLayout {
    val id: GameMapId
    val spawnX: Float
    val spawnZ: Float
    val spawnYaw: Float
    val worldHalfW: Float
    val worldHalfH: Float

    fun isOnRoad(x: Float, z: Float): Boolean
    fun nearestTrackPoint(x: Float, z: Float): FloatArray
    fun resolveCollisions(pos: Vec3, vel: Vec3, vehicleRadius: Float, result: CollisionResult)
}

/**
 * Shared arcade bounce + tangential scrape damping helper used by all maps.
 */
internal fun applyCollisionBounce(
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
        vel.x *= 0.88f
        vel.z *= 0.88f
        result.collided = true
        result.impactSpeed = max(result.impactSpeed, -vn)
        result.normalX = nx
        result.normalZ = nz
    }
}

/**
 * Resolves a circle (vehicle) against an axis-aligned box obstacle.
 */
internal fun resolveAabbObstacle(
    pos: Vec3,
    vel: Vec3,
    vehicleRadius: Float,
    box: AabbObstacle,
    restitution: Float,
    result: CollisionResult
) {
    val closestX = pos.x.coerceIn(box.minX, box.maxX)
    val closestZ = pos.z.coerceIn(box.minZ, box.maxZ)
    val dx = pos.x - closestX
    val dz = pos.z - closestZ
    val distSq = dx * dx + dz * dz

    if (distSq >= vehicleRadius * vehicleRadius) return

    if (distSq > 1e-6f) {
        val dist = kotlin.math.sqrt(distSq)
        val nx = dx / dist
        val nz = dz / dist
        val pen = vehicleRadius - dist
        pos.x += nx * pen
        pos.z += nz * pen
        applyCollisionBounce(vel, nx, nz, restitution, result)
    } else {
        // Vehicle center is inside the box — push out along the shallowest axis
        val toLeft = abs(pos.x - box.minX)
        val toRight = abs(box.maxX - pos.x)
        val toTop = abs(pos.z - box.minZ)
        val toBottom = abs(box.maxZ - pos.z)
        val m = min(min(toLeft, toRight), min(toTop, toBottom))
        when (m) {
            toLeft -> {
                pos.x = box.minX - vehicleRadius
                applyCollisionBounce(vel, -1f, 0f, restitution, result)
            }
            toRight -> {
                pos.x = box.maxX + vehicleRadius
                applyCollisionBounce(vel, 1f, 0f, restitution, result)
            }
            toTop -> {
                pos.z = box.minZ - vehicleRadius
                applyCollisionBounce(vel, 0f, -1f, restitution, result)
            }
            else -> {
                pos.z = box.maxZ + vehicleRadius
                applyCollisionBounce(vel, 0f, 1f, restitution, result)
            }
        }
    }
}
