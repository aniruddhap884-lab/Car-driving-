package com.example.physics

import com.example.world.GameMapId
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Single source of truth for the Phase 2 Kolkata City District.
 *
 * Layout (Right-handed OpenGL: +X East, -Z North, +Z South):
 * - 3x3 connected avenue grid with zero dead ends:
 *   - North Blvd (Lenin Sarani)     z = -84, width 14m (half 7m)
 *   - Central Blvd (Park Street)    z =   0, width 16m (half 8m)
 *   - South Rd (Cathedral/AJC Bose) z = +84, width 14m (half 7m)
 *   - West Rd (Strand / Red Rd)     x = -84, width 14m (half 7m)
 *   - Center Ave (Chowringhee)      x =   0, width 18m (half 9m) + flush tram tracks
 *   - East Rd (Park Row / Camac St) x = +84, width 12m (half 6m)
 * - Central Esplanade Roundabout at (0, 0): outer 18m, island 8.4m (Shahid Minar beacon)
 * - 4 distinct districts inside the blocks:
 *   - NW: Esplanade & Colonial Writers' Heritage Quarter + Tram Depot
 *   - NE: Mixed Old Kolkata Mansions & Modern Commercial Hub
 *   - SW: Victoria Memorial & Maidan Park (reflecting pool, marble dome, trees)
 *   - SE: Park Street Commercial Boulevard (shops, cafes, Bengali signboards)
 * - Distant Howrah Bridge cantilever landmark beyond the NW city boundary
 */
object KolkataMapLayout : MapLayout {
    override val id: GameMapId = GameMapId.KOLKATA

    // Avenue centerlines
    const val NORTH_ROAD_Z = -84f
    const val CENTER_ROAD_Z = 0f
    const val SOUTH_ROAD_Z = 84f
    const val WEST_ROAD_X = -84f
    const val CENTER_ROAD_X = 0f
    const val EAST_ROAD_X = 84f

    // Half-widths (varied road widths for authentic city hierarchy)
    const val NORTH_HALF_W = 7f     // 14m
    const val CENTER_Z_HALF_W = 8f  // 16m (Park Street grand boulevard)
    const val SOUTH_HALF_W = 7f     // 14m
    const val WEST_HALF_W = 7f      // 14m (Red Rd / Strand Rd)
    const val CENTER_X_HALF_W = 9f  // 18m (Chowringhee Rd with tramway)
    const val EAST_HALF_W = 6f      // 12m (Camac St / Park Row commercial street)

    const val SIDEWALK_WIDTH = 3.0f
    const val BOUNDARY_HALF = 104f  // Solid perimeter wall at ±104m (generous shoulder outside ±91m)

    // Central Esplanade Roundabout (Shahid Minar rotary)
    const val ROUNDABOUT_OUTER_RADIUS = 18.0f
    const val ROUNDABOUT_ISLAND_RADIUS = 8.4f

    // Flush steel tramway offset along Chowringhee Road (x = CENTER_ROAD_X)
    const val TRAM_TRACK_LEFT_X = -2.2f
    const val TRAM_TRACK_RIGHT_X = 2.2f
    const val TRAM_GAUGE = 1.435f

    // Spawn on sunlit Chowringhee Road facing North toward Esplanade Roundabout & Howrah Bridge
    override val spawnX: Float = 4.8f
    override val spawnZ: Float = 46f
    override val spawnYaw: Float = 0f

    override val worldHalfW: Float = BOUNDARY_HALF
    override val worldHalfH: Float = BOUNDARY_HALF

    /** Placement descriptor shared between collision boxes and 3D vehicle meshes. */
    data class ParkedVehicle(
        val x: Float,
        val z: Float,
        val yawRad: Float,
        val kind: VehicleKind,
        val colorVariant: Int = 0
    ) {
        val halfW: Float
            get() = when (kind) {
                VehicleKind.TAXI -> 0.90f
                VehicleKind.BUS -> 1.22f
                VehicleKind.TRAM -> 1.18f
            }
        val halfL: Float
            get() = when (kind) {
                VehicleKind.TAXI -> 2.10f
                VehicleKind.BUS -> 4.30f
                VehicleKind.TRAM -> 5.80f
            }

        fun toAabb(): AabbObstacle {
            val c = abs(cos(yawRad))
            val s = abs(sin(yawRad))
            val rx = c * halfW + s * halfL
            val rz = s * halfW + c * halfL
            return AabbObstacle(x - rx, x + rx, z - rz, z + rz)
        }
    }

    enum class VehicleKind { TAXI, BUS, TRAM }

    // Static environment vehicles parked cleanly in shoulder bays / dedicated tramway
    val parkedVehicles: List<ParkedVehicle> = listOf(
        // Yellow Ambassador-style taxis (Park Street, Chowringhee, East Park Row, Maidan drop-off)
        ParkedVehicle(36f, 6.4f, (-PI * 0.5).toFloat(), VehicleKind.TAXI, 0),
        ParkedVehicle(54f, 6.4f, (-PI * 0.5).toFloat(), VehicleKind.TAXI, 0),
        ParkedVehicle(-40f, -6.4f, (PI * 0.5).toFloat(), VehicleKind.TAXI, 0),
        ParkedVehicle(7.2f, -34f, 0f, VehicleKind.TAXI, 0),
        ParkedVehicle(88.2f, 40f, 0f, VehicleKind.TAXI, 0),
        ParkedVehicle(88.2f, -44f, 0f, VehicleKind.TAXI, 0),
        ParkedVehicle(-89.2f, 42f, PI.toFloat(), VehicleKind.TAXI, 0),

        // Kolkata-style buses (0 = WBTC Blue/White, 1 = Classic Yellow/Red Private)
        ParkedVehicle(-6.9f, -36f, PI.toFloat(), VehicleKind.BUS, 0),
        ParkedVehicle(-6.9f, 38f, PI.toFloat(), VehicleKind.BUS, 1),
        ParkedVehicle(-42f, -89.0f, (PI * 0.5).toFloat(), VehicleKind.BUS, 0),
        ParkedVehicle(42f, 89.0f, (-PI * 0.5).toFloat(), VehicleKind.BUS, 1),

        // Vintage green-and-cream Kolkata Tram on the west Chowringhee rail north of Esplanade
        ParkedVehicle(TRAM_TRACK_LEFT_X, -56f, 0f, VehicleKind.TRAM, 0),
        // Second heritage blue-and-white tram parked on the Esplanade Depot siding (inside NW block!)
        ParkedVehicle(-19.5f, -38f, 0f, VehicleKind.TRAM, 1)
    )

    // Raised road divider medians along Park Street (safely ending far before intersections)
    val roadDividers: List<AabbObstacle> = listOf(
        AabbObstacle(-67f, -26f, -0.45f, 0.45f),
        AabbObstacle(26f, 67f, -0.45f, 0.45f)
    )

    // Block footprint colliders (buildings, Victoria Memorial plinth/gardens, Esplanade plaza)
    // All leave >= 3.0m sidewalk outside road edges and clear the central roundabout apron (r=18m).
    val blockObstacles: List<AabbObstacle> = listOf(
        // NW Block: Colonial Writers' / Esplanade Heritage Quarter (leaving tram depot bay on east face)
        AabbObstacle(-73.5f, -25.0f, -73.5f, -13.0f),
        AabbObstacle(-25.0f, -14.0f, -73.5f, -52.0f), // North wing above tram siding
        // NE Block: Mixed Old Kolkata & Modern Commercial District
        AabbObstacle(14.0f, 74.0f, -73.5f, -13.0f),
        // SW Block: Victoria Memorial & Maidan Park (low decorative fence around garden)
        AabbObstacle(-73.5f, -14.0f, 13.0f, 73.5f),
        // SE Block: Park Street Commercial District
        AabbObstacle(14.0f, 74.0f, 13.0f, 73.5f)
    )

    // All static solid obstacles combined
    val circleObstacles: List<CircleObstacle> = listOf(
        // Central Esplanade Roundabout raised island (Shahid Minar)
        CircleObstacle(0f, 0f, ROUNDABOUT_ISLAND_RADIUS)
    )

    private val allAabbObstacles: List<AabbObstacle> by lazy {
        buildList {
            addAll(blockObstacles)
            addAll(roadDividers)
            for (v in parkedVehicles) {
                add(v.toAabb())
            }
        }
    }

    /** Returns true if (x, z) lies on drivable Kolkata asphalt (any avenue or roundabout). */
    override fun isOnRoad(x: Float, z: Float): Boolean {
        val r = hypot(x, z)
        if (r in ROUNDABOUT_ISLAND_RADIUS..ROUNDABOUT_OUTER_RADIUS) return true

        val onEastWest =
            (abs(z - NORTH_ROAD_Z) <= NORTH_HALF_W && x in (WEST_ROAD_X - WEST_HALF_W)..(EAST_ROAD_X + EAST_HALF_W)) ||
            (abs(z - CENTER_ROAD_Z) <= CENTER_Z_HALF_W && x in (WEST_ROAD_X - WEST_HALF_W)..(EAST_ROAD_X + EAST_HALF_W)) ||
            (abs(z - SOUTH_ROAD_Z) <= SOUTH_HALF_W && x in (WEST_ROAD_X - WEST_HALF_W)..(EAST_ROAD_X + EAST_HALF_W))

        if (onEastWest) return true

        val onNorthSouth =
            (abs(x - WEST_ROAD_X) <= WEST_HALF_W && z in (NORTH_ROAD_Z - NORTH_HALF_W)..(SOUTH_ROAD_Z + SOUTH_HALF_W)) ||
            (abs(x - CENTER_ROAD_X) <= CENTER_X_HALF_W && z in (NORTH_ROAD_Z - NORTH_HALF_W)..(SOUTH_ROAD_Z + SOUTH_HALF_W)) ||
            (abs(x - EAST_ROAD_X) <= EAST_HALF_W && z in (NORTH_ROAD_Z - NORTH_HALF_W)..(SOUTH_ROAD_Z + SOUTH_HALF_W))

        return onNorthSouth
    }

    /** Returns true if (x, z) is on a major road intersection or the roundabout apron. */
    fun isOnIntersection(x: Float, z: Float): Boolean {
        if (hypot(x, z) <= ROUNDABOUT_OUTER_RADIUS) return true
        val ew = abs(z - NORTH_ROAD_Z) <= NORTH_HALF_W ||
            abs(z - CENTER_ROAD_Z) <= CENTER_Z_HALF_W ||
            abs(z - SOUTH_ROAD_Z) <= SOUTH_HALF_W
        val ns = abs(x - WEST_ROAD_X) <= WEST_HALF_W ||
            abs(x - CENTER_ROAD_X) <= CENTER_X_HALF_W ||
            abs(x - EAST_ROAD_X) <= EAST_HALF_W
        return ew && ns
    }

    /**
     * Returns the nearest safe drivable road lane point (x, z, yaw) away from parked vehicles,
     * medians, and the central roundabout island.
     */
    override fun nearestTrackPoint(x: Float, z: Float): FloatArray {
        val r = hypot(x, z)
        if (r < 20f) {
            val angle = if (r > 0.01f) atan2(z, x) else (PI * 0.5).toFloat()
            val rr = 13.5f
            return floatArrayOf(cos(angle) * rr, sin(angle) * rr, -angle)
        }

        // Candidate lane center points on each major avenue (clamped to road corridor)
        val candidates = arrayOf(
            floatArrayOf(x.coerceIn(-76f, 76f), NORTH_ROAD_Z + 2.8f, (-PI * 0.5).toFloat()),
            floatArrayOf(x.coerceIn(-76f, 76f), SOUTH_ROAD_Z - 2.8f, (PI * 0.5).toFloat()),
            floatArrayOf(WEST_ROAD_X + 2.8f, z.coerceIn(-76f, 76f), PI.toFloat()),
            floatArrayOf(EAST_ROAD_X - 2.2f, z.coerceIn(-76f, 76f), 0f),
            floatArrayOf(CENTER_ROAD_X + 4.8f, if (z >= 0f) z.coerceIn(22f, 76f) else z.coerceIn(-76f, -22f), 0f),
            floatArrayOf(if (x >= 0f) x.coerceIn(24f, 72f) else x.coerceIn(-72f, -24f), CENTER_ROAD_Z - 3.6f, (PI * 0.5).toFloat())
        )

        var best = candidates[4]
        var bestDist = Float.MAX_VALUE
        for (c in candidates) {
            val d = hypot(c[0] - x, c[1] - z)
            if (d < bestDist && isPointClearOfObstacles(c[0], c[1], 1.6f)) {
                bestDist = d
                best = c
            }
        }
        return best
    }

    /** Returns true if a circle centered at (x, z) does not overlap any solid obstacle. */
    fun isPointClearOfObstacles(x: Float, z: Float, radius: Float): Boolean {
        if (abs(x) > BOUNDARY_HALF - radius || abs(z) > BOUNDARY_HALF - radius) return false
        for (c in circleObstacles) {
            if (hypot(x - c.cx, z - c.cz) < c.radius + radius) return false
        }
        for (box in allAabbObstacles) {
            val cx = x.coerceIn(box.minX, box.maxX)
            val cz = z.coerceIn(box.minZ, box.maxZ)
            val dx = x - cx
            val dz = z - cz
            if (dx * dx + dz * dz < radius * radius) return false
        }
        return true
    }

    override fun resolveCollisions(
        pos: Vec3,
        vel: Vec3,
        vehicleRadius: Float,
        result: CollisionResult
    ) {
        result.collided = false
        result.impactSpeed = 0f
        val restitution = 0.26f

        // 1. Outer city boundary walls
        val limit = BOUNDARY_HALF - vehicleRadius
        if (pos.x > limit) {
            pos.x = limit
            applyCollisionBounce(vel, -1f, 0f, restitution, result)
        } else if (pos.x < -limit) {
            pos.x = -limit
            applyCollisionBounce(vel, 1f, 0f, restitution, result)
        }
        if (pos.z > limit) {
            pos.z = limit
            applyCollisionBounce(vel, 0f, -1f, restitution, result)
        } else if (pos.z < -limit) {
            pos.z = -limit
            applyCollisionBounce(vel, 0f, 1f, restitution, result)
        }

        // 2. Roundabout central stone island (Shahid Minar)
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
                applyCollisionBounce(vel, nx, nz, restitution, result)
            }
        }

        // 3. Buildings, Victoria Memorial park walls, road dividers & parked vehicles
        for (i in allAabbObstacles.indices) {
            resolveAabbObstacle(pos, vel, vehicleRadius, allAabbObstacles[i], restitution, result)
        }
    }
}
