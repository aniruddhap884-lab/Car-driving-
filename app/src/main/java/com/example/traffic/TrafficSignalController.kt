package com.example.traffic

import com.example.physics.KolkataMapLayout.RoadAxis
import kotlin.math.abs

/**
 * Deterministic, zero-allocation 2-phase traffic signal controller for Kolkata signalized junctions.
 *
 * Cycle per junction (24.0s total):
 * - [0.0 .. 9.5):  NS GREEN, EW RED
 * - [9.5 .. 11.5): NS AMBER, EW RED
 * - [11.5 .. 12.0): ALL RED (intersection safety clearance)
 * - [12.0 .. 21.5): NS RED,   EW GREEN
 * - [21.5 .. 23.5): NS RED,   EW AMBER
 * - [23.5 .. 24.0): ALL RED (intersection safety clearance)
 *
 * Uses subtle spatial green-wave phase offsets so major avenues feel coordinated.
 */
class TrafficSignalController {

    private var simTimeSec: Float = 0f

    private val signalList: List<KolkataRoadGraph.JunctionNode> = KolkataRoadGraph.signalizedJunctions
    private val phaseOffsets: FloatArray = FloatArray(KolkataRoadGraph.junctions.size) { jId ->
        val j = KolkataRoadGraph.junctions[jId]
        // Green wave progression along avenues without random flicker
        val raw = (abs(j.x.toInt()) / 84 + abs(j.z.toInt()) / 84) * 3.5f
        raw % CYCLE_DURATION
    }

    // Reusable pre-allocated pool & output view for zero-allocation signal rendering
    private val signalPool = Array(32) { LiveSignalLight() }
    private val visibleSignalsScratch = ArrayList<LiveSignalLight>(32)

    fun reset() {
        simTimeSec = 0f
    }

    fun update(dt: Float) {
        if (dt > 0f) {
            simTimeSec += dt
            if (simTimeSec > 100_000f) {
                simTimeSec %= CYCLE_DURATION
            }
        }
    }

    fun aspectFor(junctionId: Int, axis: RoadAxis): SignalAspect {
        if (junctionId !in phaseOffsets.indices) return SignalAspect.GREEN
        val j = KolkataRoadGraph.junctions[junctionId]
        if (j.kind != KolkataRoadGraph.JunctionKind.SIGNALIZED) return SignalAspect.GREEN
        val t = (simTimeSec + phaseOffsets[junctionId]) % CYCLE_DURATION
        return when (axis) {
            RoadAxis.NS -> when {
                t < GREEN_END -> SignalAspect.GREEN
                t < AMBER_END -> SignalAspect.AMBER
                else -> SignalAspect.RED
            }
            RoadAxis.EW -> when {
                t < EW_START -> SignalAspect.RED
                t < EW_GREEN_END -> SignalAspect.GREEN
                t < EW_AMBER_END -> SignalAspect.AMBER
                else -> SignalAspect.RED
            }
        }
    }

    /**
     * Populates [visibleSignalsScratch] with live signal pole positions and states within [maxRange]
     * of (playerX, playerZ) with zero heap allocations.
     */
    fun collectNearbySignals(playerX: Float, playerZ: Float, maxRange: Float): List<LiveSignalLight> {
        visibleSignalsScratch.clear()
        val maxSq = maxRange * maxRange
        var used = 0
        for (i in signalList.indices) {
            if (used >= signalPool.size) break
            val j = signalList[i]
            val dx = j.x - playerX
            val dz = j.z - playerZ
            if (dx * dx + dz * dz <= maxSq) {
                val slot = signalPool[used++]
                slot.junctionX = j.x
                slot.junctionZ = j.z
                slot.poleX = j.x + j.halfSpanX + 1.5f
                slot.poleZ = j.z - 10f
                slot.nsAspect = aspectFor(j.id, RoadAxis.NS)
                slot.ewAspect = aspectFor(j.id, RoadAxis.EW)
                visibleSignalsScratch.add(slot)
            }
        }
        return visibleSignalsScratch
    }

    companion object {
        const val CYCLE_DURATION = 24.0f
        private const val GREEN_END = 9.5f
        private const val AMBER_END = 11.5f
        private const val EW_START = 12.0f
        private const val EW_GREEN_END = 21.5f
        private const val EW_AMBER_END = 23.5f
    }
}
