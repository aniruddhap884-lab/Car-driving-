package com.example.physics

import com.example.world.GameMapId
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Single source of truth for the Phase 3 expanded 1.5 km x 1.5 km (1,500m x 1,500m) Kolkata City Map.
 *
 * Coordinate system (Right-handed OpenGL: +X East, -Z North, +Z South):
 * - World bounds: [-750m, +750m] on X and Z (1,500m x 1,500m playable area).
 * - Preserves the exact Phase 2 Central Kolkata core at (±84m, ±84m) including:
 *   - Spawn on sunlit Chowringhee Rd at (4.8f, 46f) facing North
 *   - Central Esplanade / Shahid Minar Roundabout at (0, 0)
 *   - Victoria Memorial & Maidan Park in the SW central block
 *   - Writers' Heritage Quarter (NW), Park Street Commercial (SE), Mixed Hub (NE)
 * - Expands into 7 connected, distinct districts:
 *   1. Central Kolkata  2. Business District  3. Residential District
 *   4. Market District  5. Park District      6. Riverside District
 *   7. Suburban Extension
 * - Backed by a 10x10 spatial collision hash grid (150m x 150m cells) for O(1) physics steps.
 */
object KolkataMapLayout : MapLayout {
    override val id: GameMapId = GameMapId.KOLKATA

    // =========================================================================
    // WORLD & CHUNK DIMENSIONS
    // =========================================================================
    const val BOUNDARY_HALF = 750f
    const val CHUNK_GRID_COUNT = 10
    const val CHUNK_SIZE = 150f // 10 * 150 = 1500m spanning [-750, +750]

    // Preserved Central Kolkata Core avenue constants (backward-compatible)
    const val NORTH_ROAD_Z = -84f
    const val CENTER_ROAD_Z = 0f
    const val SOUTH_ROAD_Z = 84f
    const val WEST_ROAD_X = -84f
    const val CENTER_ROAD_X = 0f
    const val EAST_ROAD_X = 84f

    const val NORTH_HALF_W = 7f     // 14m
    const val CENTER_Z_HALF_W = 8f  // 16m (Park Street grand boulevard)
    const val SOUTH_HALF_W = 7f     // 14m
    const val WEST_HALF_W = 7f      // 14m (Strand / Red Rd)
    const val CENTER_X_HALF_W = 9f  // 18m (Chowringhee Rd with tramway)
    const val EAST_HALF_W = 6f      // 12m (Camac St / Park Row)

    const val SIDEWALK_WIDTH = 3.0f

    // Central Esplanade Roundabout (Shahid Minar rotary)
    const val ROUNDABOUT_OUTER_RADIUS = 18.0f
    const val ROUNDABOUT_ISLAND_RADIUS = 8.4f

    // Flush steel tramway offset along Chowringhee Road (x = CENTER_ROAD_X)
    const val TRAM_TRACK_LEFT_X = -2.2f
    const val TRAM_TRACK_RIGHT_X = 2.2f
    const val TRAM_GAUGE = 1.435f
    const val TRAM_EXTENT_Z = 272f

    // Spawn on sunlit Chowringhee Road facing North toward Esplanade Roundabout
    override val spawnX: Float = 4.8f
    override val spawnZ: Float = 46f
    override val spawnYaw: Float = 0f

    override val worldHalfW: Float = BOUNDARY_HALF
    override val worldHalfH: Float = BOUNDARY_HALF

    // =========================================================================
    // 7 KOLKATA DISTRICTS
    // =========================================================================
    enum class CityDistrict(val displayName: String) {
        CENTRAL_KOLKATA("Central Kolkata"),
        BUSINESS("Business District"),
        RESIDENTIAL("Residential District"),
        MARKET("Market District"),
        PARK("Park District"),
        RIVERSIDE("Riverside District"),
        SUBURBAN("Suburban Extension")
    }

    /** Exhaustive, gap-free district partitioning of the 1,500m x 1,500m city. */
    fun districtAt(x: Float, z: Float): CityDistrict = when {
        x in -150f..150f && z in -150f..150f -> CityDistrict.CENTRAL_KOLKATA
        (x < -420f && z <= 200f) || (z < -420f && x <= 150f) -> CityDistrict.RIVERSIDE
        x > 520f && z > -100f || z > 520f -> CityDistrict.SUBURBAN
        x > 150f && z < -80f -> CityDistrict.BUSINESS
        x in 150f..520f && z in -80f..360f -> CityDistrict.MARKET
        x <= 150f && z > 150f && z <= 520f -> CityDistrict.PARK
        else -> CityDistrict.RESIDENTIAL
    }

    // =========================================================================
    // CONNECTED ROAD NETWORK DESCRIPTORS
    // =========================================================================
    enum class RoadAxis { EW, NS }

    data class RoadCorridor(
        val axis: RoadAxis,
        val pos: Float,
        val halfW: Float,
        val minSpan: Float,
        val maxSpan: Float,
        val isPrimary: Boolean = true
    )

    data class RoundaboutSpec(
        val name: String,
        val cx: Float,
        val cz: Float,
        val outerRadius: Float,
        val islandRadius: Float,
        val district: CityDistrict
    )

    // 9 Major East-West Avenues + 9 Major North-South Avenues = 81-junction closed city grid
    val primaryEwLines = floatArrayOf(-640f, -460f, -280f, -84f, 0f, 84f, 280f, 460f, 640f)
    val primaryEwHalfW = floatArrayOf(8f, 8f, 8f, 7f, 8f, 7f, 7f, 7f, 8f)

    val primaryNsLines = floatArrayOf(-640f, -460f, -280f, -84f, 0f, 84f, 280f, 460f, 640f)
    val primaryNsHalfW = floatArrayOf(8f, 7f, 7f, 7f, 9f, 6f, 7f, 8f, 8f)

    const val GRID_MIN_SPAN = -648f
    const val GRID_MAX_SPAN = 648f

    val roadCorridors: List<RoadCorridor> = buildList {
        for (i in primaryEwLines.indices) {
            add(RoadCorridor(RoadAxis.EW, primaryEwLines[i], primaryEwHalfW[i], GRID_MIN_SPAN, GRID_MAX_SPAN, isPrimary = true))
        }
        for (i in primaryNsLines.indices) {
            add(RoadCorridor(RoadAxis.NS, primaryNsLines[i], primaryNsHalfW[i], GRID_MIN_SPAN, GRID_MAX_SPAN, isPrimary = true))
        }
        // Secondary local streets connecting cleanly at both ends (zero dead ends)
        add(RoadCorridor(RoadAxis.NS, 182f, 5f, -7f, 287f, isPrimary = false))     // Market District narrow lane N-S
        add(RoadCorridor(RoadAxis.EW, 182f, 5f, 78f, 468f, isPrimary = false))     // Market District narrow lane E-W
        add(RoadCorridor(RoadAxis.NS, -370f, 5f, -468f, -77f, isPrimary = false))  // Residential West street
        add(RoadCorridor(RoadAxis.EW, 370f, 5f, 78f, 648f, isPrimary = false))     // SE Residential-Suburban connector
    }

    val ewCorridors: List<RoadCorridor> = roadCorridors.filter { it.axis == RoadAxis.EW }
    val nsCorridors: List<RoadCorridor> = roadCorridors.filter { it.axis == RoadAxis.NS }

    val roundabouts: List<RoundaboutSpec> = listOf(
        RoundaboutSpec("Esplanade Rotary", 0f, 0f, ROUNDABOUT_OUTER_RADIUS, ROUNDABOUT_ISLAND_RADIUS, CityDistrict.CENTRAL_KOLKATA),
        RoundaboutSpec("Business Hub Rotary", 460f, -280f, 18.0f, 8.0f, CityDistrict.BUSINESS),
        RoundaboutSpec("Park Sarovar Rotary", -280f, 460f, 18.0f, 8.0f, CityDistrict.PARK),
        RoundaboutSpec("Riverside Plaza Rotary", -460f, -460f, 18.0f, 8.0f, CityDistrict.RIVERSIDE),
        RoundaboutSpec("Market Square Rotary", 280f, 280f, 17.0f, 7.4f, CityDistrict.MARKET)
    )

    // =========================================================================
    // PARKED STATIC KOLKATA VEHICLES
    // =========================================================================
    enum class VehicleKind { TAXI, BUS, TRAM, AUTO_RICKSHAW }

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
                VehicleKind.AUTO_RICKSHAW -> 0.70f
            }
        val halfL: Float
            get() = when (kind) {
                VehicleKind.TAXI -> 2.10f
                VehicleKind.BUS -> 4.30f
                VehicleKind.TRAM -> 5.80f
                VehicleKind.AUTO_RICKSHAW -> 1.42f
            }

        fun toAabb(): AabbObstacle {
            val c = abs(cos(yawRad))
            val s = abs(sin(yawRad))
            val rx = c * halfW + s * halfL
            val rz = s * halfW + c * halfL
            return AabbObstacle(x - rx, x + rx, z - rz, z + rz)
        }
    }

    val parkedVehicles: List<ParkedVehicle> = listOf(
        // --- Central Kolkata (Preserved Phase 2 placements + parked autos; active Chowringhee rails cleared for moving trams) ---
        ParkedVehicle(36f, 6.4f, (-PI * 0.5).toFloat(), VehicleKind.TAXI, 0),
        ParkedVehicle(54f, 6.4f, (-PI * 0.5).toFloat(), VehicleKind.TAXI, 0),
        ParkedVehicle(-40f, -6.4f, (PI * 0.5).toFloat(), VehicleKind.TAXI, 0),
        ParkedVehicle(7.2f, -34f, 0f, VehicleKind.TAXI, 0),
        ParkedVehicle(88.2f, 40f, 0f, VehicleKind.TAXI, 0),
        ParkedVehicle(88.2f, -44f, 0f, VehicleKind.TAXI, 0),
        ParkedVehicle(-89.2f, 42f, PI.toFloat(), VehicleKind.TAXI, 0),
        ParkedVehicle(-7.35f, -36f, PI.toFloat(), VehicleKind.BUS, 0),
        ParkedVehicle(-7.35f, 38f, PI.toFloat(), VehicleKind.BUS, 1),
        ParkedVehicle(-42f, -89.0f, (PI * 0.5).toFloat(), VehicleKind.BUS, 0),
        ParkedVehicle(42f, 89.0f, (-PI * 0.5).toFloat(), VehicleKind.BUS, 1),
        ParkedVehicle(-19.5f, -38f, 0f, VehicleKind.TRAM, 1), // Heritage tram in NW depot siding
        ParkedVehicle(21.5f, -10.8f, (-PI * 0.5).toFloat(), VehicleKind.AUTO_RICKSHAW, 0),
        ParkedVehicle(-26.0f, 6.6f, (PI * 0.5).toFloat(), VehicleKind.AUTO_RICKSHAW, 0),
        ParkedVehicle(7.4f, 64f, 0f, VehicleKind.AUTO_RICKSHAW, 0),

        // --- Business District (NE) ---
        ParkedVehicle(355f, -286.2f, (PI * 0.5).toFloat(), VehicleKind.TAXI, 0),
        ParkedVehicle(535f, -466.2f, (PI * 0.5).toFloat(), VehicleKind.BUS, 0),
        ParkedVehicle(466.2f, -180f, 0f, VehicleKind.BUS, 0),
        ParkedVehicle(285.2f, -365f, 0f, VehicleKind.TAXI, 0),
        ParkedVehicle(633.8f, -360f, PI.toFloat(), VehicleKind.TAXI, 0),
        ParkedVehicle(310f, -274.8f, (-PI * 0.5).toFloat(), VehicleKind.AUTO_RICKSHAW, 0),

        // --- Market District (Mid-East) ---
        ParkedVehicle(185.95f, 130f, 0f, VehicleKind.TAXI, 0),
        ParkedVehicle(225f, 185.95f, (-PI * 0.5).toFloat(), VehicleKind.TAXI, 0),
        ParkedVehicle(365f, 6.4f, (-PI * 0.5).toFloat(), VehicleKind.BUS, 1),
        ParkedVehicle(385f, 285.2f, (-PI * 0.5).toFloat(), VehicleKind.TAXI, 0),
        ParkedVehicle(453.8f, 155f, PI.toFloat(), VehicleKind.BUS, 0),
        ParkedVehicle(135f, 6.4f, (-PI * 0.5).toFloat(), VehicleKind.TAXI, 0),
        ParkedVehicle(178.05f, 118f, PI.toFloat(), VehicleKind.AUTO_RICKSHAW, 0),
        ParkedVehicle(248f, 178.05f, (PI * 0.5).toFloat(), VehicleKind.AUTO_RICKSHAW, 0),

        // --- Riverside District (NW / North & West Waterfront) ---
        ParkedVehicle(-360f, -646.2f, (PI * 0.5).toFloat(), VehicleKind.TAXI, 0),
        ParkedVehicle(-550f, -633.8f, (-PI * 0.5).toFloat(), VehicleKind.BUS, 0),
        ParkedVehicle(-633.8f, -360f, 0f, VehicleKind.TAXI, 0),
        ParkedVehicle(-646.2f, -170f, PI.toFloat(), VehicleKind.BUS, 1),
        ParkedVehicle(-365f, -466.2f, (PI * 0.5).toFloat(), VehicleKind.TAXI, 0),

        // --- Residential District ---
        ParkedVehicle(-185f, -286.2f, (PI * 0.5).toFloat(), VehicleKind.TAXI, 0),
        ParkedVehicle(-373.95f, -185f, PI.toFloat(), VehicleKind.TAXI, 0),
        ParkedVehicle(-285.2f, -365f, 0f, VehicleKind.BUS, 1),
        ParkedVehicle(-185f, -6.4f, (PI * 0.5).toFloat(), VehicleKind.TAXI, 0),
        ParkedVehicle(185f, 373.95f, (-PI * 0.5).toFloat(), VehicleKind.TAXI, 0),
        ParkedVehicle(365f, 465.2f, (-PI * 0.5).toFloat(), VehicleKind.BUS, 0),
        ParkedVehicle(-220f, -89.2f, (PI * 0.5).toFloat(), VehicleKind.AUTO_RICKSHAW, 0),

        // --- Park District (SW / South-Central) ---
        ParkedVehicle(-185f, 285.2f, (-PI * 0.5).toFloat(), VehicleKind.TAXI, 0),
        ParkedVehicle(-370f, 274.8f, (PI * 0.5).toFloat(), VehicleKind.BUS, 0),
        ParkedVehicle(-285.2f, 185f, 0f, VehicleKind.TAXI, 0),
        ParkedVehicle(-465.2f, 365f, PI.toFloat(), VehicleKind.TAXI, 0),

        // --- Suburban Extension (Outer East & South) ---
        ParkedVehicle(646.2f, 360f, 0f, VehicleKind.BUS, 1),
        ParkedVehicle(370f, 646.2f, (-PI * 0.5).toFloat(), VehicleKind.TAXI, 0),
        ParkedVehicle(-180f, 633.8f, (PI * 0.5).toFloat(), VehicleKind.BUS, 0),
        ParkedVehicle(550f, 633.8f, (-PI * 0.5).toFloat(), VehicleKind.TAXI, 0)
    )

    /**
     * Primary arterial intersections equipped with functional traffic lights and stop lines
     * (excludes roundabouts). Shared between rendering and TrafficSignalController.
     */
    fun isSignalizedIntersection(x: Float, z: Float): Boolean {
        if (isOnRoundaboutApron(x, z)) return false
        var colIdx = -1
        for (i in primaryNsLines.indices) {
            if (abs(x - primaryNsLines[i]) < 2.0f) {
                colIdx = i
                break
            }
        }
        var rowIdx = -1
        for (i in primaryEwLines.indices) {
            if (abs(z - primaryEwLines[i]) < 2.0f) {
                rowIdx = i
                break
            }
        }
        if (colIdx < 0 || rowIdx < 0) return false
        // All Central Kolkata core primary crossings + checkerboard major district crossings
        if (colIdx in 3..5 && rowIdx in 3..5) return true
        return ((colIdx + rowIdx) and 1) == 0
    }

    // =========================================================================
    // ROAD DIVIDERS (Placed away from intersections & roundabouts)
    // =========================================================================
    val roadDividers: List<AabbObstacle> = buildList {
        // Preserved Central Park Street dividers
        add(AabbObstacle(-67f, -26f, -0.45f, 0.45f))
        add(AabbObstacle(26f, 67f, -0.45f, 0.45f))

        // Long outer Park Street & Strand Express & Southern Ring raised medians
        val ewMedianZ = floatArrayOf(-640f, -460f, -280f, 0f, 640f)
        val xSpans = arrayOf(
            -612f to -488f,
            -432f to -308f,
            -252f to -112f,
            112f to 252f,
            308f to 432f,
            488f to 612f
        )
        for (z in ewMedianZ) {
            for ((x0, x1) in xSpans) {
                // Keep Chowringhee / Business rotary / Riverside rotary legs cleanly cleared
                if (z == -280f && x0 >= 308f) continue
                if (z == -460f && x1 <= -308f) continue
                add(AabbObstacle(x0, x1, z - 0.45f, z + 0.45f))
            }
        }
        // Long N-S medians on Salt Lake Blvd (x=460) and EM Bypass (x=640)
        val nsMedianX = floatArrayOf(-640f, 460f, 640f)
        val zSpans = arrayOf(
            -612f to -488f,
            -252f to -112f,
            112f to 252f,
            488f to 612f
        )
        for (x in nsMedianX) {
            for ((z0, z1) in zSpans) {
                if (x == -640f && z0 <= -488f) continue
                add(AabbObstacle(x - 0.45f, x + 0.45f, z0, z1))
            }
        }
    }

    // =========================================================================
    // CITY BLOCKS & WATERFRONT QUAY BARRIERS (Automatic Safe Generation)
    // =========================================================================
    data class CityBlock(
        val col: Int,
        val row: Int,
        val bounds: AabbObstacle,
        val district: CityDistrict
    )

    val cityBlocks: List<CityBlock> = buildList {
        // Exact preserved Central Kolkata core blocks inside [-84..+84] x [-84..+84]
        add(CityBlock(3, 3, AabbObstacle(-73.5f, -25.0f, -73.5f, -13.0f), CityDistrict.CENTRAL_KOLKATA))
        add(CityBlock(3, 3, AabbObstacle(-25.0f, -14.0f, -73.5f, -52.0f), CityDistrict.CENTRAL_KOLKATA))
        add(CityBlock(4, 3, AabbObstacle(14.0f, 74.0f, -73.5f, -13.0f), CityDistrict.CENTRAL_KOLKATA))
        add(CityBlock(3, 4, AabbObstacle(-73.5f, -14.0f, 13.0f, 73.5f), CityDistrict.CENTRAL_KOLKATA))
        add(CityBlock(4, 4, AabbObstacle(14.0f, 74.0f, 13.0f, 73.5f), CityDistrict.CENTRAL_KOLKATA))

        // Generate all other interior grid blocks (8 x 8 cells) with safe 5m sidewalk setback
        val margin = 5.0f
        for (col in 0 until (primaryNsLines.size - 1)) {
            val rawX0 = primaryNsLines[col] + primaryNsHalfW[col] + margin
            val rawX1 = primaryNsLines[col + 1] - primaryNsHalfW[col + 1] - margin
            for (row in 0 until (primaryEwLines.size - 1)) {
                // Skip the 4 Central Core blocks (col in 3..4, row in 3..4) already preserved above
                if (col in 3..4 && row in 3..4) continue
                val rawZ0 = primaryEwLines[row] + primaryEwHalfW[row] + margin
                val rawZ1 = primaryEwLines[row + 1] - primaryEwHalfW[row + 1] - margin

                // Split cleanly around any secondary local street crossing this block
                val subBoxes = splitBySecondaryStreets(rawX0, rawX1, rawZ0, rawZ1)
                for (box in subBoxes) {
                    if (box.maxX - box.minX >= 16f && box.maxZ - box.minZ >= 16f) {
                        val cx = (box.minX + box.maxX) * 0.5f
                        val cz = (box.minZ + box.maxZ) * 0.5f
                        add(CityBlock(col, row, box, districtAt(cx, cz)))
                    }
                }
            }
        }

        // Hooghly Riverfront Quay Barriers along North & West riverside perimeter edges
        // (keeps cars on dry Riverside promenade/parkways overlooking the river & Howrah Bridge)
        add(CityBlock(-1, -1, AabbObstacle(-750f, 650f, -750f, -660f), CityDistrict.RIVERSIDE))
        add(CityBlock(-1, -1, AabbObstacle(-750f, -660f, -660f, 180f), CityDistrict.RIVERSIDE))
    }

    private fun splitBySecondaryStreets(x0: Float, x1: Float, z0: Float, z1: Float): List<AabbObstacle> {
        var rects = mutableListOf(AabbObstacle(x0, x1, z0, z1))
        for (sec in roadCorridors) {
            if (sec.isPrimary) continue
            val pad = sec.halfW + 5.0f
            val next = mutableListOf<AabbObstacle>()
            for (r in rects) {
                if (sec.axis == RoadAxis.NS &&
                    sec.pos > r.minX - pad && sec.pos < r.maxX + pad &&
                    sec.maxSpan > r.minZ && sec.minSpan < r.maxZ
                ) {
                    if (sec.pos - pad - r.minX >= 14f) next.add(AabbObstacle(r.minX, sec.pos - pad, r.minZ, r.maxZ))
                    if (r.maxX - (sec.pos + pad) >= 14f) next.add(AabbObstacle(sec.pos + pad, r.maxX, r.minZ, r.maxZ))
                } else if (sec.axis == RoadAxis.EW &&
                    sec.pos > r.minZ - pad && sec.pos < r.maxZ + pad &&
                    sec.maxSpan > r.minX && sec.minSpan < r.maxX
                ) {
                    if (sec.pos - pad - r.minZ >= 14f) next.add(AabbObstacle(r.minX, r.maxX, r.minZ, sec.pos - pad))
                    if (r.maxZ - (sec.pos + pad) >= 14f) next.add(AabbObstacle(r.minX, r.maxX, sec.pos + pad, r.maxZ))
                } else {
                    next.add(r)
                }
            }
            rects = next
        }
        return rects
    }

    val blockObstacles: List<AabbObstacle> = cityBlocks.map { it.bounds }

    val circleObstacles: List<CircleObstacle> = roundabouts.map {
        CircleObstacle(it.cx, it.cz, it.islandRadius)
    }

    private val allAabbObstacles: List<AabbObstacle> by lazy {
        buildList {
            addAll(blockObstacles)
            addAll(roadDividers)
            for (v in parkedVehicles) {
                add(v.toAabb())
            }
        }
    }

    // =========================================================================
    // SPATIAL HASH GRID (10x10 cells of 150m x 150m) FOR O(1) COLLISION QUERIES
    // =========================================================================
    private const val CELL_PAD = 4.0f

    private val spatialAabbCells: Array<Array<AabbObstacle>> by lazy {
        val buckets = Array(CHUNK_GRID_COUNT * CHUNK_GRID_COUNT) { mutableListOf<AabbObstacle>() }
        for (box in allAabbObstacles) {
            val ix0 = ((box.minX - CELL_PAD + BOUNDARY_HALF) / CHUNK_SIZE).toInt().coerceIn(0, CHUNK_GRID_COUNT - 1)
            val ix1 = ((box.maxX + CELL_PAD + BOUNDARY_HALF) / CHUNK_SIZE).toInt().coerceIn(0, CHUNK_GRID_COUNT - 1)
            val iz0 = ((box.minZ - CELL_PAD + BOUNDARY_HALF) / CHUNK_SIZE).toInt().coerceIn(0, CHUNK_GRID_COUNT - 1)
            val iz1 = ((box.maxZ + CELL_PAD + BOUNDARY_HALF) / CHUNK_SIZE).toInt().coerceIn(0, CHUNK_GRID_COUNT - 1)
            for (iz in iz0..iz1) {
                val rowOff = iz * CHUNK_GRID_COUNT
                for (ix in ix0..ix1) {
                    buckets[rowOff + ix].add(box)
                }
            }
        }
        Array(buckets.size) { i -> buckets[i].toTypedArray() }
    }

    private val spatialCircleCells: Array<Array<CircleObstacle>> by lazy {
        val buckets = Array(CHUNK_GRID_COUNT * CHUNK_GRID_COUNT) { mutableListOf<CircleObstacle>() }
        for (c in circleObstacles) {
            val rPad = c.radius + CELL_PAD
            val ix0 = ((c.cx - rPad + BOUNDARY_HALF) / CHUNK_SIZE).toInt().coerceIn(0, CHUNK_GRID_COUNT - 1)
            val ix1 = ((c.cx + rPad + BOUNDARY_HALF) / CHUNK_SIZE).toInt().coerceIn(0, CHUNK_GRID_COUNT - 1)
            val iz0 = ((c.cz - rPad + BOUNDARY_HALF) / CHUNK_SIZE).toInt().coerceIn(0, CHUNK_GRID_COUNT - 1)
            val iz1 = ((c.cz + rPad + BOUNDARY_HALF) / CHUNK_SIZE).toInt().coerceIn(0, CHUNK_GRID_COUNT - 1)
            for (iz in iz0..iz1) {
                val rowOff = iz * CHUNK_GRID_COUNT
                for (ix in ix0..ix1) {
                    buckets[rowOff + ix].add(c)
                }
            }
        }
        Array(buckets.size) { i -> buckets[i].toTypedArray() }
    }

    private fun cellIndexFor(x: Float, z: Float): Int {
        val ix = ((x + BOUNDARY_HALF) / CHUNK_SIZE).toInt().coerceIn(0, CHUNK_GRID_COUNT - 1)
        val iz = ((z + BOUNDARY_HALF) / CHUNK_SIZE).toInt().coerceIn(0, CHUNK_GRID_COUNT - 1)
        return iz * CHUNK_GRID_COUNT + ix
    }

    // =========================================================================
    // ROAD SURFACE, INTERSECTION & RESET QUERIES
    // =========================================================================
    override fun isOnRoad(x: Float, z: Float): Boolean {
        for (i in roundabouts.indices) {
            val rb = roundabouts[i]
            val r = hypot(x - rb.cx, z - rb.cz)
            if (r < rb.islandRadius) return false
            if (r <= rb.outerRadius) return true
        }
        for (i in roadCorridors.indices) {
            val c = roadCorridors[i]
            if (c.axis == RoadAxis.EW) {
                if (abs(z - c.pos) <= c.halfW && x in c.minSpan..c.maxSpan) return true
            } else {
                if (abs(x - c.pos) <= c.halfW && z in c.minSpan..c.maxSpan) return true
            }
        }
        return false
    }

    fun isOnRoundaboutApron(x: Float, z: Float): Boolean {
        for (i in roundabouts.indices) {
            val rb = roundabouts[i]
            if (hypot(x - rb.cx, z - rb.cz) <= rb.outerRadius + 2.5f) return true
        }
        return false
    }

    fun isOnIntersection(x: Float, z: Float): Boolean {
        for (i in roundabouts.indices) {
            val rb = roundabouts[i]
            if (hypot(x - rb.cx, z - rb.cz) <= rb.outerRadius) return true
        }
        var onEw = false
        for (i in ewCorridors.indices) {
            val c = ewCorridors[i]
            if (abs(z - c.pos) <= c.halfW && x in c.minSpan..c.maxSpan) {
                onEw = true
                break
            }
        }
        if (!onEw) return false
        for (i in nsCorridors.indices) {
            val c = nsCorridors[i]
            if (abs(x - c.pos) <= c.halfW && z in c.minSpan..c.maxSpan) return true
        }
        return false
    }

    override fun nearestTrackPoint(x: Float, z: Float): FloatArray {
        // If inside or right next to any roundabout island, reset cleanly onto its ring lane
        for (rb in roundabouts) {
            val dx = x - rb.cx
            val dz = z - rb.cz
            val r = hypot(dx, dz)
            if (r < rb.outerRadius + 2f) {
                val angle = if (r > 0.01f) atan2(dz, dx) else (PI * 0.5).toFloat()
                val rr = (rb.islandRadius + rb.outerRadius) * 0.5f
                return floatArrayOf(rb.cx + cos(angle) * rr, rb.cz + sin(angle) * rr, -angle)
            }
        }

        // Clamp within connected avenue lattice
        val clampedX = x.coerceIn(GRID_MIN_SPAN + 6f, GRID_MAX_SPAN - 6f)
        val clampedZ = z.coerceIn(GRID_MIN_SPAN + 6f, GRID_MAX_SPAN - 6f)

        var bestPt: FloatArray? = null
        var bestDistSq = Float.MAX_VALUE

        // Candidate projection onto every East-West and North-South corridor
        for (c in roadCorridors) {
            val px: Float
            val pz: Float
            val yaw: Float
            if (c.axis == RoadAxis.EW) {
                px = clampedX.coerceIn(c.minSpan + 6f, c.maxSpan - 6f)
                pz = c.pos + (if (z >= c.pos) 1f else -1f) * min(3.0f, c.halfW * 0.45f)
                yaw = if (z >= c.pos) (-PI * 0.5).toFloat() else (PI * 0.5).toFloat()
            } else {
                pz = clampedZ.coerceIn(c.minSpan + 6f, c.maxSpan - 6f)
                val laneOff = if (c.pos == CENTER_ROAD_X) 4.8f else (if (x >= c.pos) 1f else -1f) * min(3.0f, c.halfW * 0.45f)
                px = c.pos + laneOff
                yaw = if (laneOff >= 0f) 0f else PI.toFloat()
            }
            val dx = px - x
            val dz = pz - z
            val dSq = dx * dx + dz * dz
            if (dSq < bestDistSq && isPointClearOfObstacles(px, pz, 1.6f) && isOnRoad(px, pz)) {
                bestDistSq = dSq
                bestPt = floatArrayOf(px, pz, yaw)
            }
        }

        return bestPt ?: floatArrayOf(spawnX, spawnZ, spawnYaw)
    }

    fun isPointClearOfObstacles(x: Float, z: Float, radius: Float): Boolean {
        if (abs(x) > BOUNDARY_HALF - radius || abs(z) > BOUNDARY_HALF - radius) return false
        val idx = cellIndexFor(x, z)
        val circles = spatialCircleCells[idx]
        for (i in circles.indices) {
            val c = circles[i]
            if (hypot(x - c.cx, z - c.cz) < c.radius + radius) return false
        }
        val boxes = spatialAabbCells[idx]
        for (i in boxes.indices) {
            val box = boxes[i]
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

        // 1. Outer 1.5 km x 1.5 km city perimeter boundary walls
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

        // Query only local 150m x 150m spatial bucket (covers overlapping boundaries safely)
        val cellIdx = cellIndexFor(pos.x, pos.z)

        // 2. Roundabout islands
        val circles = spatialCircleCells[cellIdx]
        for (i in circles.indices) {
            val obs = circles[i]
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

        // 3. City blocks, Victoria Memorial, waterfront quay walls, medians & parked vehicles
        val boxes = spatialAabbCells[cellIdx]
        for (i in boxes.indices) {
            resolveAabbObstacle(pos, vel, vehicleRadius, boxes[i], restitution, result)
        }
    }
}
