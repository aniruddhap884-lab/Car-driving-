package com.example.traffic

import com.example.physics.KolkataMapLayout
import com.example.physics.KolkataMapLayout.RoadAxis
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Lightweight precomputed directed Left-Hand Traffic (LHT) road graph for the 1.5 km x 1.5 km
 * Kolkata City Map. Supports:
 * - Straight LHT lane corridors across all 9x9 primary avenues + secondary local streets
 * - Clockwise 8-node circular arc rings for all 5 roundabouts
 * - Signalized vs Priority-Yield junction classification
 * - Dedicated Chowringhee steel tramway shuttle lines (North & South of Esplanade)
 * - Zero runtime pathfinding or per-frame allocations
 */
object KolkataRoadGraph {

    enum class JunctionKind {
        SIGNALIZED,
        ROUNDABOUT,
        PRIORITY_YIELD,
        OPEN_CROSSING
    }

    data class JunctionNode(
        val id: Int,
        val x: Float,
        val z: Float,
        val kind: JunctionKind,
        val halfSpanX: Float,
        val halfSpanZ: Float,
        val roundaboutOuterR: Float = 0f,
        val roundaboutRingR: Float = 0f
    )

    /**
     * Directed drivable lane edge.
     * For straight corridor segments, vehicle travels along (startX, startZ) -> (endX, endZ).
     * For roundabout arcs, vehicle travels clockwise around (arcCx, arcCz) with radius arcR.
     */
    class LaneEdge(
        val id: Int,
        val startX: Float,
        val startZ: Float,
        val endX: Float,
        val endZ: Float,
        val dirX: Float,
        val dirZ: Float,
        val yawRad: Float,
        val length: Float,
        val axis: RoadAxis,
        val isPrimary: Boolean,
        val startJunctionId: Int,
        val endJunctionId: Int,
        val stopLineOffsetFromEnd: Float,
        val isRoundaboutArc: Boolean = false,
        val arcCx: Float = 0f,
        val arcCz: Float = 0f,
        val arcR: Float = 0f,
        val arcStartAngle: Float = 0f,
        val arcSweepAngle: Float = 0f,
        val isRoundaboutExitGate: Boolean = false
    ) {
        var outgoingEdgeIds: IntArray = IntArray(0)
            internal set
        var outgoingAllowsBigBus: BooleanArray = BooleanArray(0)
            internal set
        var oppositeEdgeId: Int = -1
            internal set

        fun samplePose(distAlong: Float, outPosYaw: FloatArray) {
            val s = distAlong.coerceIn(0f, length)
            if (isRoundaboutArc) {
                val t = if (length > 0.001f) s / length else 0f
                val ang = arcStartAngle + arcSweepAngle * t
                outPosYaw[0] = arcCx + cos(ang) * arcR
                outPosYaw[1] = arcCz + sin(ang) * arcR
                outPosYaw[2] = normalizeAngle((PI - ang).toFloat())
            } else {
                val t = if (length > 0.001f) s / length else 0f
                outPosYaw[0] = startX + (endX - startX) * t
                outPosYaw[1] = startZ + (endZ - startZ) * t
                outPosYaw[2] = yawRad
            }
        }
    }

    /**
     * Dedicated rail shuttle segments on Chowringhee Road (North & South of Esplanade Rotary).
     * LHT rails: x = -2.2f goes North (-Z), x = +2.2f goes South (+Z).
     */
    data class TramTrackSegment(
        val id: Int,
        val startZ: Float,
        val endZ: Float,
        val northTrackX: Float,
        val southTrackX: Float
    ) {
        val minZ: Float get() = min(startZ, endZ)
        val maxZ: Float get() = kotlin.math.max(startZ, endZ)
    }

    val junctions: List<JunctionNode>
    val signalizedJunctions: List<JunctionNode>
    val edges: List<LaneEdge>
    val primarySpawnEdges: List<LaneEdge>
    val tramSegments: List<TramTrackSegment>

    private val junctionByCoord = HashMap<Long, JunctionNode>()

    init {
        val builtJunctions = mutableListOf<JunctionNode>()
        val xCoords = KolkataMapLayout.nsCorridors.map { it.pos }.distinct().sorted()
        val zCoords = KolkataMapLayout.ewCorridors.map { it.pos }.distinct().sorted()

        // 1. Build all intersecting road junctions
        for (nx in xCoords) {
            val nsList = KolkataMapLayout.nsCorridors.filter { abs(it.pos - nx) < 0.1f }
            for (nz in zCoords) {
                val ewList = KolkataMapLayout.ewCorridors.filter { abs(it.pos - nz) < 0.1f }
                val ns = nsList.firstOrNull { nz in it.minSpan..it.maxSpan } ?: continue
                val ew = ewList.firstOrNull { nx in it.minSpan..it.maxSpan } ?: continue

                val rb = KolkataMapLayout.roundabouts.firstOrNull {
                    hypot(it.cx - nx, it.cz - nz) < 2.0f
                }
                val kind = when {
                    rb != null -> JunctionKind.ROUNDABOUT
                    !ns.isPrimary || !ew.isPrimary -> JunctionKind.PRIORITY_YIELD
                    KolkataMapLayout.isSignalizedIntersection(nx, nz) -> JunctionKind.SIGNALIZED
                    else -> JunctionKind.OPEN_CROSSING
                }
                val node = JunctionNode(
                    id = builtJunctions.size,
                    x = nx,
                    z = nz,
                    kind = kind,
                    halfSpanX = ns.halfW,
                    halfSpanZ = ew.halfW,
                    roundaboutOuterR = rb?.outerRadius ?: 0f,
                    roundaboutRingR = if (rb != null) (rb.islandRadius + rb.outerRadius) * 0.5f else 0f
                )
                builtJunctions.add(node)
                junctionByCoord[coordKey(nx, nz)] = node
            }
        }
        junctions = builtJunctions
        signalizedJunctions = builtJunctions.filter { it.kind == JunctionKind.SIGNALIZED }

        // 2. Build straight LHT lane edges along all EW & NS corridors + roundabout clockwise arcs
        val builtEdges = mutableListOf<LaneEdge>()
        // Per-roundabout arm edge hooks: arm 0=E, 1=S, 2=W, 3=N -> (incomingEdgeId, outgoingEdgeId)
        val rbIncoming = HashMap<Int, Array<IntArray>>() // rbJunctionId -> [4] list of incoming straight edge IDs
        val rbOutgoing = HashMap<Int, IntArray>()        // rbJunctionId -> [4] outgoing straight edge ID
        // Per normal junction: list of incoming edge IDs and outgoing edge IDs
        val junctionIncoming = Array(builtJunctions.size) { mutableListOf<Int>() }
        val junctionOutgoing = Array(builtJunctions.size) { mutableListOf<Int>() }

        for (j in builtJunctions) {
            if (j.kind == JunctionKind.ROUNDABOUT) {
                rbIncoming[j.id] = Array(4) { IntArray(0) }
                rbOutgoing[j.id] = intArrayOf(-1, -1, -1, -1)
            }
        }

        // EW corridors -> Eastbound (+X, yaw = -PI/2, z = c.pos - laneOff) & Westbound (-X, yaw = +PI/2, z = c.pos + laneOff)
        for (c in KolkataMapLayout.ewCorridors) {
            val laneOff = laneOffsetFor(c)
            val nodesAlong = builtJunctions
                .filter { abs(it.z - c.pos) < 0.1f && it.x in c.minSpan..c.maxSpan }
                .sortedBy { it.x }

            for (i in 0 until nodesAlong.size - 1) {
                val a = nodesAlong[i]
                val b = nodesAlong[i + 1]
                val startTrimA = straightTrimX(a, laneOff)
                val endTrimB = straightTrimX(b, laneOff)
                val sx = a.x + startTrimA
                val ex = b.x - endTrimB
                if (ex - sx < 6f) continue

                // Eastbound (+X, LHT North side: z = c.pos - laneOff)
                val ebZ = c.pos - laneOff
                val ebStopOff = stopLineOffset(b, endTrimB)
                val ebId = builtEdges.size
                val eb = LaneEdge(
                    id = ebId,
                    startX = sx, startZ = ebZ,
                    endX = ex, endZ = ebZ,
                    dirX = 1f, dirZ = 0f,
                    yawRad = (-PI * 0.5).toFloat(),
                    length = ex - sx,
                    axis = RoadAxis.EW,
                    isPrimary = c.isPrimary,
                    startJunctionId = a.id,
                    endJunctionId = b.id,
                    stopLineOffsetFromEnd = ebStopOff
                )
                builtEdges.add(eb)

                // Westbound (-X, LHT South side: z = c.pos + laneOff)
                val wbZ = c.pos + laneOff
                val wbStopOff = stopLineOffset(a, startTrimA)
                val wbId = builtEdges.size
                val wb = LaneEdge(
                    id = wbId,
                    startX = ex, startZ = wbZ,
                    endX = sx, endZ = wbZ,
                    dirX = -1f, dirZ = 0f,
                    yawRad = (PI * 0.5).toFloat(),
                    length = ex - sx,
                    axis = RoadAxis.EW,
                    isPrimary = c.isPrimary,
                    startJunctionId = b.id,
                    endJunctionId = a.id,
                    stopLineOffsetFromEnd = wbStopOff
                )
                builtEdges.add(wb)

                eb.oppositeEdgeId = wbId
                wb.oppositeEdgeId = ebId

                // Register at endpoint junctions
                if (a.kind == JunctionKind.ROUNDABOUT) {
                    rbOutgoing[a.id]!![0] = ebId // East arm out
                    rbIncoming[a.id]!![0] = rbIncoming[a.id]!![0] + wbId // East arm in (Westbound)
                } else {
                    junctionOutgoing[a.id].add(ebId)
                    junctionIncoming[a.id].add(wbId)
                }
                if (b.kind == JunctionKind.ROUNDABOUT) {
                    rbIncoming[b.id]!![2] = rbIncoming[b.id]!![2] + ebId // West arm in (Eastbound)
                    rbOutgoing[b.id]!![2] = wbId // West arm out
                } else {
                    junctionIncoming[b.id].add(ebId)
                    junctionOutgoing[b.id].add(wbId)
                }
            }
        }

        // NS corridors -> Northbound (-Z, yaw = 0, x = c.pos - laneOff) & Southbound (+Z, yaw = PI, x = c.pos + laneOff)
        for (c in KolkataMapLayout.nsCorridors) {
            val laneOff = laneOffsetFor(c)
            val nodesAlong = builtJunctions
                .filter { abs(it.x - c.pos) < 0.1f && it.z in c.minSpan..c.maxSpan }
                .sortedBy { it.z }

            for (i in 0 until nodesAlong.size - 1) {
                val a = nodesAlong[i]     // North node (smaller z)
                val b = nodesAlong[i + 1] // South node (larger z)
                val startTrimA = straightTrimZ(a, laneOff)
                val endTrimB = straightTrimZ(b, laneOff)
                val sz = a.z + startTrimA
                val ez = b.z - endTrimB
                if (ez - sz < 6f) continue

                // Southbound (+Z, LHT East side: x = c.pos + laneOff)
                val sbX = c.pos + laneOff
                val sbStopOff = stopLineOffset(b, endTrimB)
                val sbId = builtEdges.size
                val sb = LaneEdge(
                    id = sbId,
                    startX = sbX, startZ = sz,
                    endX = sbX, endZ = ez,
                    dirX = 0f, dirZ = 1f,
                    yawRad = PI.toFloat(),
                    length = ez - sz,
                    axis = RoadAxis.NS,
                    isPrimary = c.isPrimary,
                    startJunctionId = a.id,
                    endJunctionId = b.id,
                    stopLineOffsetFromEnd = sbStopOff
                )
                builtEdges.add(sb)

                // Northbound (-Z, LHT West side: x = c.pos - laneOff)
                val nbX = c.pos - laneOff
                val nbStopOff = stopLineOffset(a, startTrimA)
                val nbId = builtEdges.size
                val nb = LaneEdge(
                    id = nbId,
                    startX = nbX, startZ = ez,
                    endX = nbX, endZ = sz,
                    dirX = 0f, dirZ = -1f,
                    yawRad = 0f,
                    length = ez - sz,
                    axis = RoadAxis.NS,
                    isPrimary = c.isPrimary,
                    startJunctionId = b.id,
                    endJunctionId = a.id,
                    stopLineOffsetFromEnd = nbStopOff
                )
                builtEdges.add(nb)

                sb.oppositeEdgeId = nbId
                nb.oppositeEdgeId = sbId

                if (a.kind == JunctionKind.ROUNDABOUT) {
                    rbOutgoing[a.id]!![1] = sbId // South arm out
                    rbIncoming[a.id]!![1] = rbIncoming[a.id]!![1] + nbId // South arm in (Northbound)
                } else {
                    junctionOutgoing[a.id].add(sbId)
                    junctionIncoming[a.id].add(nbId)
                }
                if (b.kind == JunctionKind.ROUNDABOUT) {
                    rbIncoming[b.id]!![3] = rbIncoming[b.id]!![3] + sbId // North arm in (Southbound)
                    rbOutgoing[b.id]!![3] = nbId // North arm out
                } else {
                    junctionIncoming[b.id].add(sbId)
                    junctionOutgoing[b.id].add(nbId)
                }
            }
        }

        // 3. Build clockwise 8-arc rings for each Roundabout and wire connectivity
        for (j in builtJunctions) {
            if (j.kind != JunctionKind.ROUNDABOUT) continue
            val r = j.roundaboutRingR
            val laneOff = 3.05f // nominal roundabout entry/exit offset on ring
            val delta = asin((laneOff / r).coerceIn(0.15f, 0.5f))

            // 8 gates in clockwise increasing angle order around (j.x, j.z):
            // 0: out_E (-delta), 1: in_E (+delta),
            // 2: out_S (PI/2 - delta), 3: in_S (PI/2 + delta),
            // 4: out_W (PI - delta), 5: in_W (PI + delta),
            // 6: out_N (3PI/2 - delta), 7: in_N (3PI/2 + delta)
            val baseAngles = floatArrayOf(0f, (PI * 0.5).toFloat(), PI.toFloat(), (PI * 1.5).toFloat())
            val gateAngles = FloatArray(8)
            val gatePosX = FloatArray(8)
            val gatePosZ = FloatArray(8)
            for (arm in 0 until 4) {
                val aOut = baseAngles[arm] - delta
                val aIn = baseAngles[arm] + delta
                gateAngles[arm * 2] = aOut
                gateAngles[arm * 2 + 1] = aIn
                gatePosX[arm * 2] = j.x + cos(aOut) * r
                gatePosZ[arm * 2] = j.z + sin(aOut) * r
                gatePosX[arm * 2 + 1] = j.x + cos(aIn) * r
                gatePosZ[arm * 2 + 1] = j.z + sin(aIn) * r
            }

            val ringEdgeIds = IntArray(8)
            for (g in 0 until 8) {
                val next = (g + 1) and 7
                var sweep = gateAngles[next] - gateAngles[g]
                if (sweep <= 0f) sweep += (PI * 2.0).toFloat()
                val arcLen = sweep * r
                val midA = gateAngles[g] + sweep * 0.5f
                val yawMid = normalizeAngle((PI - midA).toFloat())
                val arcId = builtEdges.size
                val isExitGate = (next % 2 == 0) // ends at an out_* gate
                builtEdges.add(
                    LaneEdge(
                        id = arcId,
                        startX = gatePosX[g], startZ = gatePosZ[g],
                        endX = gatePosX[next], endZ = gatePosZ[next],
                        dirX = -sin(yawMid), dirZ = -cos(yawMid),
                        yawRad = yawMid,
                        length = arcLen,
                        axis = RoadAxis.EW,
                        isPrimary = true,
                        startJunctionId = j.id,
                        endJunctionId = j.id,
                        stopLineOffsetFromEnd = 0f,
                        isRoundaboutArc = true,
                        arcCx = j.x,
                        arcCz = j.z,
                        arcR = r,
                        arcStartAngle = gateAngles[g],
                        arcSweepAngle = sweep,
                        isRoundaboutExitGate = isExitGate
                    )
                )
                ringEdgeIds[g] = arcId
            }

            // Connect each ring edge to next clockwise ring edge (and optional arm exit if ending at out_*)
            val outByArm = rbOutgoing[j.id]!!
            for (g in 0 until 8) {
                val nextGate = (g + 1) and 7
                val nextArc = ringEdgeIds[nextGate]
                val list = mutableListOf<Int>()
                if (nextGate % 2 == 0) {
                    val arm = nextGate / 2
                    val exitEdgeId = outByArm[arm]
                    if (exitEdgeId >= 0) list.add(exitEdgeId)
                }
                list.add(nextArc)
                val arc = builtEdges[ringEdgeIds[g]]
                arc.outgoingEdgeIds = list.toIntArray()
                arc.outgoingAllowsBigBus = BooleanArray(list.size) { idx ->
                    builtEdges[list[idx]].isPrimary
                }
            }

            // Connect straight incoming roads at arm -> ring arc starting at in_* (gate = arm * 2 + 1)
            val inByArm = rbIncoming[j.id]!!
            for (arm in 0 until 4) {
                val entryArcId = ringEdgeIds[arm * 2 + 1]
                for (inId in inByArm[arm]) {
                    val inEdge = builtEdges[inId]
                    inEdge.outgoingEdgeIds = intArrayOf(entryArcId)
                    inEdge.outgoingAllowsBigBus = booleanArrayOf(true)
                }
            }
        }

        // 4. Wire outgoing edges for all normal intersections (ban immediate U-turns!)
        for (j in builtJunctions) {
            if (j.kind == JunctionKind.ROUNDABOUT) continue
            val inc = junctionIncoming[j.id]
            val out = junctionOutgoing[j.id]
            for (inId in inc) {
                val inEdge = builtEdges[inId]
                val choices = mutableListOf<Int>()
                for (outId in out) {
                    if (outId == inEdge.oppositeEdgeId) continue // No U-turns
                    // Also filter dot product < -0.75 (same-corridor opposite direction)
                    val outEdge = builtEdges[outId]
                    val dot = inEdge.dirX * outEdge.dirX + inEdge.dirZ * outEdge.dirZ
                    if (dot < -0.7f) continue
                    choices.add(outId)
                }
                // Fallback only if somehow dead-end (should never happen in our closed grid)
                if (choices.isEmpty() && out.isNotEmpty()) {
                    choices.addAll(out)
                }
                inEdge.outgoingEdgeIds = choices.toIntArray()
                inEdge.outgoingAllowsBigBus = BooleanArray(choices.size) { idx ->
                    builtEdges[choices[idx]].isPrimary
                }
            }
        }

        edges = builtEdges
        primarySpawnEdges = builtEdges.filter { !it.isRoundaboutArc && it.isPrimary && it.length >= 28f }

        // 5. Chowringhee Heritage Tramway Shuttle Segments (North & South of Esplanade Rotary)
        tramSegments = listOf(
            TramTrackSegment(
                id = 0,
                startZ = 266f,
                endZ = 24f,
                northTrackX = KolkataMapLayout.TRAM_TRACK_LEFT_X,
                southTrackX = KolkataMapLayout.TRAM_TRACK_RIGHT_X
            ),
            TramTrackSegment(
                id = 1,
                startZ = -24f,
                endZ = -266f,
                northTrackX = KolkataMapLayout.TRAM_TRACK_LEFT_X,
                southTrackX = KolkataMapLayout.TRAM_TRACK_RIGHT_X
            )
        )
    }

    fun laneOffsetFor(corridor: KolkataMapLayout.RoadCorridor): Float = when {
        !corridor.isPrimary -> 1.75f
        corridor.axis == RoadAxis.NS && abs(corridor.pos - KolkataMapLayout.CENTER_ROAD_X) < 0.1f -> 4.65f
        corridor.halfW <= 6.2f -> 2.65f
        else -> 3.05f
    }

    private fun straightTrimX(j: JunctionNode, laneOff: Float): Float {
        if (j.kind == JunctionKind.ROUNDABOUT) {
            val r = j.roundaboutRingR
            val dx = sqrt((r * r - laneOff * laneOff).coerceAtLeast(16f))
            return dx
        }
        return j.halfSpanX + 2.0f
    }

    private fun straightTrimZ(j: JunctionNode, laneOff: Float): Float {
        if (j.kind == JunctionKind.ROUNDABOUT) {
            val r = j.roundaboutRingR
            val dz = sqrt((r * r - laneOff * laneOff).coerceAtLeast(16f))
            return dz
        }
        return j.halfSpanZ + 2.0f
    }

    private fun stopLineOffset(j: JunctionNode, trim: Float): Float {
        // Zebra outer edge is 13.0m from junction center; stop line sits ~14.0m from center
        return when (j.kind) {
            JunctionKind.SIGNALIZED -> (14.0f - trim).coerceAtLeast(2.8f)
            JunctionKind.PRIORITY_YIELD -> (11.5f - trim).coerceAtLeast(1.8f)
            JunctionKind.ROUNDABOUT -> 4.8f
            JunctionKind.OPEN_CROSSING -> 2.0f
        }
    }

    fun findJunctionAt(x: Float, z: Float): JunctionNode? = junctionByCoord[coordKey(x, z)]

    private fun coordKey(x: Float, z: Float): Long {
        val ix = kotlin.math.round(x * 10f).toLong()
        val iz = kotlin.math.round(z * 10f).toLong()
        return (ix shl 32) xor (iz and 0xFFFFFFFFL)
    }

    fun normalizeAngle(a: Float): Float {
        var r = a
        val twoPi = (PI * 2.0).toFloat()
        while (r > PI.toFloat()) r -= twoPi
        while (r < -PI.toFloat()) r += twoPi
        return r
    }

    fun moveAngleToward(current: Float, target: Float, maxDelta: Float): Float {
        val diff = normalizeAngle(target - current)
        return if (abs(diff) <= maxDelta) normalizeAngle(target)
        else normalizeAngle(current + kotlin.math.sign(diff) * maxDelta)
    }
}
