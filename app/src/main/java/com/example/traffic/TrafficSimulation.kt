package com.example.traffic

import com.example.physics.CollisionResult
import com.example.physics.KolkataMapLayout
import com.example.physics.Vec3
import com.example.world.GameMapId
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pooled, zero-allocation-per-frame AI Traffic & Tram simulation for Kolkata.
 *
 * Features:
 * - Object-pooled AI motor vehicles (up to 38) + dedicated Chowringhee trams (up to 3)
 * - Left-Hand Traffic (LHT) lane adherence, clockwise roundabouts, smooth Bezier junction turns
 * - Signalized intersection stopping & acceleration + primary/secondary yield priority
 * - Distance-based AI update stepping (near < 110m every tick; mid/far staggered every 2nd tick)
 * - Gradual spawn/despawn outside close player view & anti-deadlock recovery
 */
class TrafficSimulation(
    initialDensity: TrafficDensity = TrafficDensity.MEDIUM
) : TrafficSystem {

    override var density: TrafficDensity = initialDensity
    override var activeMap: GameMapId = GameMapId.TEST_TRACK
    override var testTrackTrafficEnabled: Boolean = false

    val signalController = TrafficSignalController()

    private class AiVehicleSlot(val id: Int) {
        var active = false
        var type = TrafficVehicleType.TAXI
        var colorVariant = 0
        var edgeId = 0
        var nextEdgeId = -1
        var distAlong = 0f
        var speed = 0f
        var cruiseSpeed = 10f
        var x = 0f
        var z = 0f
        var yaw = 0f
        var wheelSpin = 0f
        var isBraking = false
        var ringArcCount = 0
        var stuckTimer = 0f
        var postImpactPause = 0f
        var distSqFromPlayer = 0f

        // Smooth quadratic Bezier intersection turn state
        var inTurn = false
        var turnP0x = 0f; var turnP0z = 0f
        var turnP1x = 0f; var turnP1z = 0f
        var turnP2x = 0f; var turnP2z = 0f
        var turnDist = 0f
        var turnLength = 0f
    }

    private class AiTramSlot(val id: Int) {
        var active = false
        var segmentId = 0
        var goingNorth = true
        var z = 0f
        var x = 0f
        var yaw = 0f
        var speed = 0f
        var cruiseSpeed = 6.8f
        var stopTimer = 0f
        var servedStop = false
        var isBraking = false
        var wheelSpin = 0f
        var colorVariant = 0
        var distSqFromPlayer = 0f
    }

    private val vehiclePool = Array(MAX_VEHICLE_POOL) { AiVehicleSlot(it) }
    private val tramPool = Array(MAX_TRAM_POOL) { AiTramSlot(it) }

    // Pre-allocated output snapshots & scratch buffers (0 heap allocations in update/draw)
    private val snapshotPool = Array(MAX_VEHICLE_POOL + MAX_TRAM_POOL) { ActiveTrafficSnapshot(it) }
    private val activeSnapshotsScratch = ArrayList<ActiveTrafficSnapshot>(MAX_VEHICLE_POOL + MAX_TRAM_POOL)
    private val poseScratch = FloatArray(3)

    private var simTick = 0
    private var spawnCooldown = 0f
    private var hornCooldown = 5f
    private var tramBellCooldown = 4f
    private var pendingCue: TrafficAudioCue? = null
    private var rngState = 0x5EED4A21L

    private var lastNearUpdated = 0
    private var lastFarUpdated = 0

    override fun reset(playerX: Float, playerZ: Float, playerYaw: Float) {
        signalController.reset()
        for (s in vehiclePool) s.active = false
        for (t in tramPool) t.active = false
        activeSnapshotsScratch.clear()
        simTick = 0
        spawnCooldown = 0.1f
        hornCooldown = 5.5f
        tramBellCooldown = 4.5f
        pendingCue = null
        lastNearUpdated = 0
        lastFarUpdated = 0

        if (isTrafficEnabled()) {
            seedInitialTraffic(playerX, playerZ)
            syncTrams(playerX, playerZ)
        }
    }

    private fun isTrafficEnabled(): Boolean =
        activeMap == GameMapId.KOLKATA || testTrackTrafficEnabled

    override fun update(dt: Float, playerX: Float, playerZ: Float, playerYaw: Float, playerSpeedMs: Float) {
        if (dt <= 0f || !isTrafficEnabled()) {
            if (!isTrafficEnabled()) {
                for (s in vehiclePool) s.active = false
                for (t in tramPool) t.active = false
                activeSnapshotsScratch.clear()
            }
            return
        }

        // Only Kolkata currently carries full urban road graph traffic
        if (activeMap != GameMapId.KOLKATA) {
            return
        }

        simTick++
        signalController.update(dt)

        val d = density
        val despawnSq = d.despawnRadius * d.despawnRadius

        // 1. Update distances & despawn far vehicles gracefully
        var activeCount = 0
        for (i in vehiclePool.indices) {
            val slot = vehiclePool[i]
            if (!slot.active) continue
            val dx = slot.x - playerX
            val dz = slot.z - playerZ
            slot.distSqFromPlayer = dx * dx + dz * dz
            if (slot.distSqFromPlayer > despawnSq || activeCount >= d.maxVehicles) {
                slot.active = false
            } else {
                activeCount++
            }
        }

        // 2. Gradual spawning outside close visible radius
        spawnCooldown -= dt
        if (activeCount < d.maxVehicles && spawnCooldown <= 0f) {
            if (trySpawnOneVehicle(playerX, playerZ, d)) {
                spawnCooldown = if (activeCount < d.maxVehicles / 2) 0.16f else 0.42f
            } else {
                spawnCooldown = 0.25f
            }
        }

        // 3. Keep heritage trams active on Chowringhee rails
        syncTrams(playerX, playerZ)

        // 4. Distance-based AI stepping (near every tick; far >= 110m every 2nd tick)
        var nearCount = 0
        var farCount = 0
        val nearSq = NEAR_AI_DIST * NEAR_AI_DIST
        val updateFarThisTick = (simTick and 1) == 0

        for (i in vehiclePool.indices) {
            val slot = vehiclePool[i]
            if (!slot.active) continue
            if (slot.distSqFromPlayer <= nearSq) {
                nearCount++
                stepVehicle(slot, dt, playerX, playerZ, playerYaw, playerSpeedMs)
            } else {
                farCount++
                if (updateFarThisTick) {
                    stepVehicle(slot, dt * 2f, playerX, playerZ, playerYaw, playerSpeedMs)
                } else {
                    // Light kinematic coast between staggered far updates so motion stays silky
                    slot.wheelSpin += (slot.speed / 0.34f) * dt
                }
            }
        }
        lastNearUpdated = nearCount
        lastFarUpdated = farCount

        // 5. Step active Chowringhee trams
        for (i in tramPool.indices) {
            val tram = tramPool[i]
            if (!tram.active) continue
            stepTram(tram, dt, playerX, playerZ)
        }

        // 6. Occasional ambient horn / tram bell triggers (never continuous or spammy)
        updateAudioCues(dt, playerX, playerZ, playerSpeedMs)

        // 7. Rebuild zero-allocation snapshot list for renderer, minimap & physics
        rebuildSnapshots()
    }

    private fun seedInitialTraffic(playerX: Float, playerZ: Float) {
        val targetSeed = (density.maxVehicles * 2) / 3
        val edges = KolkataRoadGraph.primarySpawnEdges
        var seeded = 0
        var attempts = 0
        while (seeded < targetSeed && attempts < 140) {
            attempts++
            val edge = edges[nextInt(edges.size)]
            val s = edge.length * (0.2f + nextFloat() * 0.55f)
            edge.samplePose(s, poseScratch)
            val vx = poseScratch[0]
            val vz = poseScratch[1]
            val dist = hypot(vx - playerX, vz - playerZ)
            if (dist < 42f || dist > density.spawnRadius) continue
            if (isLocationBlockedForSpawn(vx, vz, 19f)) continue

            val slot = findFreeVehicleSlot() ?: break
            initVehicleOnEdge(slot, edge, s, pickVehicleType(edge.isPrimary))
            slot.distSqFromPlayer = dist * dist
            seeded++
        }
        rebuildSnapshots()
    }

    private fun trySpawnOneVehicle(playerX: Float, playerZ: Float, d: TrafficDensity): Boolean {
        val edges = KolkataRoadGraph.edges
        val minSq = d.minSpawnDistance * d.minSpawnDistance
        val maxSq = d.spawnRadius * d.spawnRadius

        for (attempt in 0 until 18) {
            val edge = edges[nextInt(edges.size)]
            if (edge.isRoundaboutArc || edge.length < 24f) continue
            val s = edge.length * (0.18f + nextFloat() * 0.58f)
            edge.samplePose(s, poseScratch)
            val vx = poseScratch[0]
            val vz = poseScratch[1]
            val dx = vx - playerX
            val dz = vz - playerZ
            val dSq = dx * dx + dz * dz
            if (dSq < minSq || dSq > maxSq) continue
            if (isLocationBlockedForSpawn(vx, vz, 18f)) continue

            val slot = findFreeVehicleSlot() ?: return false
            initVehicleOnEdge(slot, edge, s, pickVehicleType(edge.isPrimary))
            slot.distSqFromPlayer = dSq
            return true
        }
        return false
    }

    private fun isLocationBlockedForSpawn(x: Float, z: Float, minGap: Float): Boolean {
        val gapSq = minGap * minGap
        for (i in vehiclePool.indices) {
            val o = vehiclePool[i]
            if (!o.active) continue
            val dx = o.x - x
            val dz = o.z - z
            if (dx * dx + dz * dz < gapSq) return true
        }
        for (i in tramPool.indices) {
            val t = tramPool[i]
            if (!t.active) continue
            val dx = t.x - x
            val dz = t.z - z
            if (dx * dx + dz * dz < gapSq) return true
        }
        return false
    }

    private fun findFreeVehicleSlot(): AiVehicleSlot? {
        for (i in vehiclePool.indices) {
            if (!vehiclePool[i].active) return vehiclePool[i]
        }
        return null
    }

    private fun pickVehicleType(isPrimary: Boolean): TrafficVehicleType {
        val r = nextFloat()
        return if (!isPrimary) {
            when {
                r < 0.34f -> TrafficVehicleType.TAXI
                r < 0.64f -> TrafficVehicleType.AUTO_RICKSHAW
                r < 0.86f -> TrafficVehicleType.MODERN_CAR
                else -> TrafficVehicleType.DELIVERY_VAN
            }
        } else {
            when {
                r < 0.28f -> TrafficVehicleType.TAXI
                r < 0.56f -> TrafficVehicleType.MODERN_CAR
                r < 0.74f -> TrafficVehicleType.AUTO_RICKSHAW
                r < 0.88f -> TrafficVehicleType.BUS
                else -> TrafficVehicleType.DELIVERY_VAN
            }
        }
    }

    private fun initVehicleOnEdge(
        slot: AiVehicleSlot,
        edge: KolkataRoadGraph.LaneEdge,
        distAlong: Float,
        type: TrafficVehicleType
    ) {
        edge.samplePose(distAlong, poseScratch)
        slot.active = true
        slot.type = type
        slot.colorVariant = nextInt(6)
        slot.edgeId = edge.id
        slot.distAlong = distAlong
        slot.cruiseSpeed = type.minSpeedMs + nextFloat() * (type.maxSpeedMs - type.minSpeedMs)
        slot.speed = slot.cruiseSpeed * 0.75f
        slot.x = poseScratch[0]
        slot.z = poseScratch[1]
        slot.yaw = poseScratch[2]
        slot.wheelSpin = 0f
        slot.isBraking = false
        slot.ringArcCount = 0
        slot.stuckTimer = 0f
        slot.postImpactPause = 0f
        slot.inTurn = false
        slot.nextEdgeId = chooseNextEdge(edge, type, ringCount = 0)
    }

    private fun chooseNextEdge(
        edge: KolkataRoadGraph.LaneEdge,
        type: TrafficVehicleType,
        ringCount: Int
    ): Int {
        val out = edge.outgoingEdgeIds
        if (out.isEmpty()) return -1

        // If circling a roundabout, force exit after 3-4 arcs
        if (edge.isRoundaboutArc && edge.isRoundaboutExitGate) {
            val exitId = out[0]
            if (!KolkataRoadGraph.edges[exitId].isRoundaboutArc) {
                val forceExit = ringCount >= 3 || (!type.allowSecondaryStreets && !KolkataRoadGraph.edges[exitId].isPrimary)
                if (forceExit && (type.allowSecondaryStreets || KolkataRoadGraph.edges[exitId].isPrimary)) {
                    return exitId
                }
                if (nextFloat() < 0.56f && (type.allowSecondaryStreets || KolkataRoadGraph.edges[exitId].isPrimary)) {
                    return exitId
                }
            }
        }

        // Collect valid outgoing choices respecting bus street restriction
        var validCount = 0
        var straightCandidate = -1
        for (idx in out.indices) {
            val candId = out[idx]
            val cand = KolkataRoadGraph.edges[candId]
            if (!type.allowSecondaryStreets && !cand.isPrimary) continue
            validCount++
            val dot = edge.dirX * cand.dirX + edge.dirZ * cand.dirZ
            if (dot > 0.85f && !cand.isRoundaboutArc) {
                straightCandidate = candId
            }
        }
        if (validCount == 0) return out[0]

        // Prefer continuing straight ~55% of the time for natural avenue flow
        if (straightCandidate >= 0 && nextFloat() < 0.55f) {
            return straightCandidate
        }

        var pick = nextInt(validCount)
        for (idx in out.indices) {
            val candId = out[idx]
            val cand = KolkataRoadGraph.edges[candId]
            if (!type.allowSecondaryStreets && !cand.isPrimary) continue
            if (pick == 0) return candId
            pick--
        }
        return out[0]
    }

    private fun stepVehicle(
        slot: AiVehicleSlot,
        dt: Float,
        playerX: Float,
        playerZ: Float,
        playerYaw: Float,
        playerSpeedMs: Float
    ) {
        if (slot.postImpactPause > 0f) {
            slot.postImpactPause = max(0f, slot.postImpactPause - dt)
            slot.speed = max(0f, slot.speed - slot.type.brakeDecelMs2 * dt)
            slot.isBraking = true
            return
        }

        val edge = KolkataRoadGraph.edges[slot.edgeId]
        val endJunction = KolkataRoadGraph.junctions[edge.endJunctionId]

        // 1. Desired speed from traffic signals, roundabout yields, curves & leading traffic
        var targetSpeed = slot.cruiseSpeed

        if (slot.inTurn || edge.isRoundaboutArc) {
            targetSpeed = min(targetSpeed, 7.6f)
        }

        if (!slot.inTurn && !edge.isRoundaboutArc) {
            val stopDistOnEdge = edge.length - edge.stopLineOffsetFromEnd
            val distToStopLine = stopDistOnEdge - slot.distAlong - slot.type.halfLength

            when (endJunction.kind) {
                KolkataRoadGraph.JunctionKind.SIGNALIZED -> {
                    val aspect = signalController.aspectFor(endJunction.id, edge.axis)
                    if (aspect == SignalAspect.RED && distToStopLine in -0.8f..42f) {
                        targetSpeed = min(targetSpeed, stoppingSpeedForGap(distToStopLine, slot.type.brakeDecelMs2))
                    } else if (aspect == SignalAspect.AMBER && distToStopLine in 1.8f..34f) {
                        targetSpeed = min(targetSpeed, stoppingSpeedForGap(distToStopLine, slot.type.brakeDecelMs2))
                    }
                }

                KolkataRoadGraph.JunctionKind.PRIORITY_YIELD -> {
                    if (!edge.isPrimary && distToStopLine in -0.5f..22f) {
                        targetSpeed = min(targetSpeed, 4.8f)
                        if (hasCrossTrafficNearJunction(slot.id, endJunction, 24f, playerX, playerZ)) {
                            targetSpeed = min(targetSpeed, stoppingSpeedForGap(distToStopLine, slot.type.brakeDecelMs2))
                        }
                    }
                }

                KolkataRoadGraph.JunctionKind.ROUNDABOUT -> {
                    if (distToStopLine in -0.5f..20f) {
                        targetSpeed = min(targetSpeed, 6.4f)
                        if (hasCirculatingRoundaboutTraffic(slot.id, endJunction, slot.x, slot.z)) {
                            targetSpeed = min(targetSpeed, stoppingSpeedForGap(distToStopLine, slot.type.brakeDecelMs2))
                        }
                    }
                }

                KolkataRoadGraph.JunctionKind.OPEN_CROSSING -> Unit
            }
        }

        // 2. Car-following & obstacle avoidance against all nearby vehicles, trams & player
        targetSpeed = min(targetSpeed, computeLeadVehicleSpeedLimit(slot, playerX, playerZ, playerSpeedMs))

        // 3. Smooth acceleration / braking dynamics
        val prevSpeed = slot.speed
        if (targetSpeed < slot.speed) {
            slot.speed = max(targetSpeed, slot.speed - slot.type.brakeDecelMs2 * dt)
            slot.isBraking = (prevSpeed - slot.speed) > 0.01f || slot.speed < 0.2f && targetSpeed < 0.5f
        } else {
            slot.speed = min(targetSpeed, slot.speed + slot.type.accelMs2 * dt)
            slot.isBraking = slot.speed < 0.15f && targetSpeed < 0.25f
        }

        // Track deadlock timer; gently resolve rare standoff if blocked > 14s
        if (slot.speed < 0.25f) {
            slot.stuckTimer += dt
        } else {
            slot.stuckTimer = 0f
        }
        if (slot.stuckTimer > 14f && slot.distSqFromPlayer > 55f * 55f) {
            slot.active = false
            return
        }

        // 4. Advance along Bezier junction turn or straight/roundabout lane edge
        val advance = slot.speed * dt
        slot.wheelSpin += (slot.speed / 0.34f) * dt

        if (slot.inTurn) {
            slot.turnDist += advance
            if (slot.turnDist >= slot.turnLength) {
                val overflow = slot.turnDist - slot.turnLength
                val nextId = slot.nextEdgeId
                if (nextId < 0) {
                    slot.active = false
                    return
                }
                val nextEdge = KolkataRoadGraph.edges[nextId]
                slot.inTurn = false
                slot.edgeId = nextId
                slot.distAlong = min(overflow, nextEdge.length)
                slot.nextEdgeId = chooseNextEdge(nextEdge, slot.type, 0)
                nextEdge.samplePose(slot.distAlong, poseScratch)
                slot.x = poseScratch[0]
                slot.z = poseScratch[1]
                slot.yaw = KolkataRoadGraph.moveAngleToward(slot.yaw, poseScratch[2], 5.5f * dt)
            } else {
                sampleTurnBezier(slot, dt)
            }
        } else {
            slot.distAlong += advance
            if (slot.distAlong >= edge.length) {
                val overflow = slot.distAlong - edge.length
                val nextId = if (slot.nextEdgeId >= 0) slot.nextEdgeId else chooseNextEdge(edge, slot.type, slot.ringArcCount)
                if (nextId < 0) {
                    slot.active = false
                    return
                }
                val nextEdge = KolkataRoadGraph.edges[nextId]
                if (nextEdge.isRoundaboutArc) {
                    slot.ringArcCount = if (edge.isRoundaboutArc) slot.ringArcCount + 1 else 1
                    slot.edgeId = nextId
                    slot.distAlong = min(overflow, nextEdge.length)
                    slot.nextEdgeId = chooseNextEdge(nextEdge, slot.type, slot.ringArcCount)
                    nextEdge.samplePose(slot.distAlong, poseScratch)
                    slot.x = poseScratch[0]
                    slot.z = poseScratch[1]
                    slot.yaw = KolkataRoadGraph.moveAngleToward(slot.yaw, poseScratch[2], 5.5f * dt)
                } else if (edge.isRoundaboutArc) {
                    // Exiting roundabout straight onto outgoing avenue
                    slot.ringArcCount = 0
                    slot.edgeId = nextId
                    slot.distAlong = min(overflow, nextEdge.length)
                    slot.nextEdgeId = chooseNextEdge(nextEdge, slot.type, 0)
                    nextEdge.samplePose(slot.distAlong, poseScratch)
                    slot.x = poseScratch[0]
                    slot.z = poseScratch[1]
                    slot.yaw = KolkataRoadGraph.moveAngleToward(slot.yaw, poseScratch[2], 5.5f * dt)
                } else {
                    // Smooth Bezier turn across intersection from edge.end to nextEdge.start
                    beginIntersectionTurn(slot, edge, nextEdge, overflow, dt)
                }
            } else {
                edge.samplePose(slot.distAlong, poseScratch)
                slot.x = poseScratch[0]
                slot.z = poseScratch[1]
                slot.yaw = KolkataRoadGraph.moveAngleToward(slot.yaw, poseScratch[2], 5.0f * dt)
            }
        }
    }

    private fun beginIntersectionTurn(
        slot: AiVehicleSlot,
        fromEdge: KolkataRoadGraph.LaneEdge,
        toEdge: KolkataRoadGraph.LaneEdge,
        overflow: Float,
        dt: Float
    ) {
        val p0x = fromEdge.endX
        val p0z = fromEdge.endZ
        val p2x = toEdge.startX
        val p2z = toEdge.startZ
        val p1x: Float
        val p1z: Float
        if (fromEdge.axis != toEdge.axis) {
            if (fromEdge.axis == KolkataMapLayout.RoadAxis.EW) {
                p1x = p2x
                p1z = p0z
            } else {
                p1x = p0x
                p1z = p2z
            }
        } else {
            p1x = (p0x + p2x) * 0.5f
            p1z = (p0z + p2z) * 0.5f
        }
        val chord = hypot(p2x - p0x, p2z - p0z)
        val controlLen = hypot(p1x - p0x, p1z - p0z) + hypot(p2x - p1x, p2z - p1z)
        val approxLen = ((chord + controlLen) * 0.5f).coerceAtLeast(2.0f)

        slot.inTurn = true
        slot.turnP0x = p0x; slot.turnP0z = p0z
        slot.turnP1x = p1x; slot.turnP1z = p1z
        slot.turnP2x = p2x; slot.turnP2z = p2z
        slot.turnLength = approxLen
        slot.turnDist = min(overflow, approxLen * 0.9f)
        slot.ringArcCount = 0
        sampleTurnBezier(slot, dt)
    }

    private fun sampleTurnBezier(slot: AiVehicleSlot, dt: Float) {
        val t = (slot.turnDist / slot.turnLength).coerceIn(0f, 1f)
        val omt = 1f - t
        slot.x = omt * omt * slot.turnP0x + 2f * omt * t * slot.turnP1x + t * t * slot.turnP2x
        slot.z = omt * omt * slot.turnP0z + 2f * omt * t * slot.turnP1z + t * t * slot.turnP2z
        val tx = 2f * omt * (slot.turnP1x - slot.turnP0x) + 2f * t * (slot.turnP2x - slot.turnP1x)
        val tz = 2f * omt * (slot.turnP1z - slot.turnP0z) + 2f * t * (slot.turnP2z - slot.turnP1z)
        if (tx * tx + tz * tz > 1e-4f) {
            val targetYaw = atan2(-tx, -tz)
            slot.yaw = KolkataRoadGraph.moveAngleToward(slot.yaw, targetYaw, 6.2f * dt)
        }
    }

    private fun stoppingSpeedForGap(distToStop: Float, brakeDecel: Float): Float {
        if (distToStop <= 0.35f) return 0f
        return sqrt(2f * brakeDecel * 0.65f * distToStop)
    }

    private fun hasCrossTrafficNearJunction(
        selfId: Int,
        junction: KolkataRoadGraph.JunctionNode,
        range: Float,
        playerX: Float,
        playerZ: Float
    ): Boolean {
        val rangeSq = range * range
        val pdx = playerX - junction.x
        val pdz = playerZ - junction.z
        if (pdx * pdx + pdz * pdz < rangeSq) return true

        for (i in vehiclePool.indices) {
            val o = vehiclePool[i]
            if (!o.active || o.id == selfId) continue
            val dx = o.x - junction.x
            val dz = o.z - junction.z
            if (dx * dx + dz * dz < rangeSq) return true
        }
        return false
    }

    private fun hasCirculatingRoundaboutTraffic(
        selfId: Int,
        junction: KolkataRoadGraph.JunctionNode,
        selfX: Float,
        selfZ: Float
    ): Boolean {
        val rLimitSq = (junction.roundaboutOuterR + 1.5f) * (junction.roundaboutOuterR + 1.5f)
        for (i in vehiclePool.indices) {
            val o = vehiclePool[i]
            if (!o.active || o.id == selfId) continue
            val jdx = o.x - junction.x
            val jdz = o.z - junction.z
            if (jdx * jdx + jdz * jdz <= rLimitSq) {
                // Only yield to vehicles already close to our entry quadrant
                val sdx = o.x - selfX
                val sdz = o.z - selfZ
                if (sdx * sdx + sdz * sdz < 20f * 20f) return true
            }
        }
        return false
    }

    private fun computeLeadVehicleSpeedLimit(
        self: AiVehicleSlot,
        playerX: Float,
        playerZ: Float,
        playerSpeedMs: Float
    ): Float {
        val fwdX = -sin(self.yaw)
        val fwdZ = -cos(self.yaw)
        val rightX = cos(self.yaw)
        val rightZ = -sin(self.yaw)

        var limit = self.cruiseSpeed
        val selfW = self.type.halfWidth
        val selfL = self.type.halfLength

        // 1. Check all other active AI vehicles
        for (i in vehiclePool.indices) {
            val o = vehiclePool[i]
            if (!o.active || o.id == self.id) continue
            val dx = o.x - self.x
            val dz = o.z - self.z
            if (dx * dx + dz * dz > 44f * 44f) continue

            val ahead = dx * fwdX + dz * fwdZ
            if (ahead <= 0.1f) continue
            val lat = abs(dx * rightX + dz * rightZ)

            // Same-lane or merging-path envelope
            val dotHeading = fwdX * (-sin(o.yaw)) + fwdZ * (-cos(o.yaw))
            val extraLat = if (dotHeading > 0.55f) 0.55f else 1.25f
            if (lat > selfW + o.type.halfWidth + extraLat) continue

            // Ignore opposite-direction parallel lane vehicles when both are on straight opposing headings
            if (dotHeading < -0.65f && lat > selfW + o.type.halfWidth + 0.15f) continue

            val bumperGap = ahead - (selfL + o.type.halfLength)
            val reqGap = self.type.safeFollowGap + self.speed * 0.42f
            if (bumperGap <= reqGap) {
                return 0f
            } else if (bumperGap < reqGap + 18f) {
                val followSpeed = min(o.speed * 0.96f + (bumperGap - reqGap) * 0.55f, stoppingSpeedForGap(bumperGap - reqGap * 0.5f, self.type.brakeDecelMs2))
                limit = min(limit, max(0f, followSpeed))
            }
        }

        // 2. Yield to trams crossing ahead
        for (i in tramPool.indices) {
            val t = tramPool[i]
            if (!t.active) continue
            val dx = t.x - self.x
            val dz = t.z - self.z
            if (dx * dx + dz * dz > 42f * 42f) continue
            val ahead = dx * fwdX + dz * fwdZ
            val lat = abs(dx * rightX + dz * rightZ)
            if (ahead in 0.2f..32f && lat < selfW + TrafficVehicleType.TRAM.halfWidth + 0.9f) {
                val gap = ahead - (selfL + TrafficVehicleType.TRAM.halfLength)
                if (gap <= 4.0f) return 0f
                limit = min(limit, stoppingSpeedForGap(gap, self.type.brakeDecelMs2))
            }
        }

        // 3. Polite braking for the player's Breeze S4 when player is directly ahead
        val pdx = playerX - self.x
        val pdz = playerZ - self.z
        if (pdx * pdx + pdz * pdz <= 42f * 42f) {
            val ahead = pdx * fwdX + pdz * fwdZ
            val lat = abs(pdx * rightX + pdz * rightZ)
            if (ahead > 0.2f && lat < selfW + 1.15f + 0.65f) {
                val gap = ahead - (selfL + 2.25f)
                val reqGap = self.type.safeFollowGap + 0.6f
                if (gap <= reqGap) {
                    return 0f
                } else if (gap < reqGap + 16f) {
                    val v = max(0f, playerSpeedMs * 0.9f + (gap - reqGap) * 0.55f)
                    limit = min(limit, v)
                }
            }
        }

        return limit
    }

    // =========================================================================
    // HERITAGE KOLKATA TRAMS (Dedicated Chowringhee Steel Rails)
    // =========================================================================
    private fun syncTrams(playerX: Float, playerZ: Float) {
        val targetTrams = density.maxTrams.coerceIn(0, MAX_TRAM_POOL)
        for (i in tramPool.indices) {
            val t = tramPool[i]
            if (i < targetTrams) {
                if (!t.active) {
                    t.active = true
                    t.segmentId = i % KolkataRoadGraph.tramSegments.size
                    val seg = KolkataRoadGraph.tramSegments[t.segmentId]
                    t.goingNorth = (i % 2 == 0)
                    t.x = if (t.goingNorth) seg.northTrackX else seg.southTrackX
                    t.yaw = if (t.goingNorth) 0f else PI.toFloat()
                    t.z = when (i) {
                        0 -> 130f   // Immediately visible moving North along Chowringhee!
                        1 -> -120f  // Moving South on northern Chowringhee
                        else -> 240f
                    }
                    t.speed = t.cruiseSpeed * 0.8f
                    t.stopTimer = 0f
                    t.servedStop = false
                    t.colorVariant = i % 2
                }
                val dx = t.x - playerX
                val dz = t.z - playerZ
                t.distSqFromPlayer = dx * dx + dz * dz
            } else {
                t.active = false
            }
        }
    }

    private fun stepTram(t: AiTramSlot, dt: Float, playerX: Float, playerZ: Float) {
        val seg = KolkataRoadGraph.tramSegments[t.segmentId]
        val minZ = seg.minZ
        val maxZ = seg.maxZ

        if (t.stopTimer > 0f) {
            t.stopTimer = max(0f, t.stopTimer - dt)
            t.speed = 0f
            t.isBraking = true
            return
        }

        var targetSpeed = t.cruiseSpeed
        val dirZ = if (t.goingNorth) -1f else 1f

        // Check signalized crossings along Chowringhee (z = +84 and z = -84)
        val signalZ = if (t.segmentId == 0) 84f else -84f
        val stopLineZ = if (t.goingNorth) signalZ + 14.0f else signalZ - 14.0f
        val distToStop = (stopLineZ - t.z) * dirZ - TrafficVehicleType.TRAM.halfLength
        if (distToStop in -0.5f..36f) {
            val j = KolkataRoadGraph.findJunctionAt(0f, signalZ)
            if (j != null) {
                val aspect = signalController.aspectFor(j.id, KolkataMapLayout.RoadAxis.NS)
                if (aspect != SignalAspect.GREEN) {
                    targetSpeed = min(targetSpeed, stoppingSpeedForGap(distToStop, TrafficVehicleType.TRAM.brakeDecelMs2))
                }
            }
        }

        // Scheduled brief pause at heritage tram stop (z = ±56)
        val tramStopZ = if (t.segmentId == 0) 56f else -56f
        val distToPlatform = abs(t.z - tramStopZ)
        if (!t.servedStop && distToPlatform < 2.2f) {
            t.servedStop = true
            t.stopTimer = 2.6f
            t.speed = 0f
            t.isBraking = true
            return
        }
        if (distToPlatform > 18f) {
            t.servedStop = false
        }

        // Yield if player or another tram is blocking tracks ahead
        val pdz = (playerZ - t.z) * dirZ
        val pdx = abs(playerX - t.x)
        if (pdz in 0.5f..28f && pdx < 2.25f) {
            val gap = pdz - (TrafficVehicleType.TRAM.halfLength + 2.2f)
            if (gap <= 3.5f) targetSpeed = 0f
            else targetSpeed = min(targetSpeed, stoppingSpeedForGap(gap, TrafficVehicleType.TRAM.brakeDecelMs2))
        }
        for (j in tramPool.indices) {
            val o = tramPool[j]
            if (!o.active || o.id == t.id || o.segmentId != t.segmentId || o.goingNorth != t.goingNorth) continue
            val dz = (o.z - t.z) * dirZ
            if (dz in 1f..36f) {
                val gap = dz - TrafficVehicleType.TRAM.halfLength * 2f
                if (gap <= 5f) targetSpeed = 0f
                else targetSpeed = min(targetSpeed, stoppingSpeedForGap(gap, TrafficVehicleType.TRAM.brakeDecelMs2))
            }
        }

        // Smooth acceleration / braking
        if (targetSpeed < t.speed) {
            t.speed = max(targetSpeed, t.speed - TrafficVehicleType.TRAM.brakeDecelMs2 * dt)
            t.isBraking = true
        } else {
            t.speed = min(targetSpeed, t.speed + TrafficVehicleType.TRAM.accelMs2 * dt)
            t.isBraking = t.speed < 0.2f
        }

        t.z += dirZ * t.speed * dt
        t.wheelSpin += (t.speed / 0.34f) * dt

        // Turn smoothly onto opposite rail at Chowringhee terminal ends
        if (t.goingNorth && t.z <= minZ) {
            t.z = minZ
            t.goingNorth = false
            t.x = seg.southTrackX
            t.yaw = PI.toFloat()
            t.stopTimer = 1.6f
            t.servedStop = false
        } else if (!t.goingNorth && t.z >= maxZ) {
            t.z = maxZ
            t.goingNorth = true
            t.x = seg.northTrackX
            t.yaw = 0f
            t.stopTimer = 1.6f
            t.servedStop = false
        }
    }

    private fun updateAudioCues(dt: Float, playerX: Float, playerZ: Float, playerSpeedMs: Float) {
        if (pendingCue != null) return
        hornCooldown -= dt
        tramBellCooldown -= dt

        if (tramBellCooldown <= 0f) {
            for (i in tramPool.indices) {
                val t = tramPool[i]
                if (t.active && t.distSqFromPlayer < 48f * 48f && t.speed > 0.6f) {
                    pendingCue = TrafficAudioCue.TRAM_BELL
                    tramBellCooldown = 11f + nextFloat() * 7f
                    return
                }
            }
            tramBellCooldown = 2.0f
        }

        if (hornCooldown <= 0f) {
            var nearestAuto = false
            var hasCloseMoving = false
            for (i in vehiclePool.indices) {
                val s = vehiclePool[i]
                if (!s.active) continue
                if (s.distSqFromPlayer in (8f * 8f)..(58f * 58f) && (s.isBraking || playerSpeedMs > 7f)) {
                    hasCloseMoving = true
                    nearestAuto = s.type == TrafficVehicleType.AUTO_RICKSHAW
                    break
                }
            }
            if (hasCloseMoving) {
                pendingCue = if (nearestAuto) TrafficAudioCue.AUTO_HORN else TrafficAudioCue.CAR_HORN
                hornCooldown = 8.5f + nextFloat() * 9.0f
            } else {
                hornCooldown = 2.5f
            }
        }
    }

    override fun pollAudioCue(): TrafficAudioCue? {
        val c = pendingCue
        pendingCue = null
        return c
    }

    override fun resolvePlayerCollisions(pos: Vec3, vel: Vec3, playerRadius: Float, result: CollisionResult) {
        result.collided = false
        result.impactSpeed = 0f
        result.normalX = 0f
        result.normalZ = 0f
        if (!isTrafficEnabled() || activeMap != GameMapId.KOLKATA) return
        val restitution = 0.30f

        for (i in vehiclePool.indices) {
            val s = vehiclePool[i]
            if (!s.active) continue
            val dx = pos.x - s.x
            val dz = pos.z - s.z
            val broadR = s.type.halfLength + playerRadius + 1.0f
            if (dx * dx + dz * dz > broadR * broadR) continue
            resolveOrientedRectCollision(
                pos = pos, vel = vel, playerRadius = playerRadius,
                ox = s.x, oz = s.z, oyaw = s.yaw,
                halfW = s.type.halfWidth, halfL = s.type.halfLength,
                restitution = restitution, result = result
            ) {
                s.postImpactPause = 1.8f
                s.speed = 0f
            }
        }

        for (i in tramPool.indices) {
            val t = tramPool[i]
            if (!t.active) continue
            val dx = pos.x - t.x
            val dz = pos.z - t.z
            val broadR = TrafficVehicleType.TRAM.halfLength + playerRadius + 1.0f
            if (dx * dx + dz * dz > broadR * broadR) continue
            resolveOrientedRectCollision(
                pos = pos, vel = vel, playerRadius = playerRadius,
                ox = t.x, oz = t.z, oyaw = t.yaw,
                halfW = TrafficVehicleType.TRAM.halfWidth, halfL = TrafficVehicleType.TRAM.halfLength,
                restitution = restitution, result = result
            ) {
                t.stopTimer = 1.5f
                t.speed = 0f
            }
        }
    }

    private inline fun resolveOrientedRectCollision(
        pos: Vec3,
        vel: Vec3,
        playerRadius: Float,
        ox: Float,
        oz: Float,
        oyaw: Float,
        halfW: Float,
        halfL: Float,
        restitution: Float,
        result: CollisionResult,
        onHit: () -> Unit
    ) {
        // Transform player center into vehicle local frame (right=+X, fwd=-Z -> local Z along vehicle length)
        val c = cos(oyaw)
        val s = sin(oyaw)
        val dx = pos.x - ox
        val dz = pos.z - oz
        val localX = dx * c - dz * s
        val localZ = dx * s + dz * c

        val cx = localX.coerceIn(-halfW, halfW)
        val cz = localZ.coerceIn(-halfL, halfL)
        val rx = localX - cx
        val rz = localZ - cz
        val distSq = rx * rx + rz * rz
        if (distSq >= playerRadius * playerRadius) return

        val dist = sqrt(distSq)
        val lnx: Float
        val lnz: Float
        val pen: Float
        if (dist > 0.0001f) {
            lnx = rx / dist
            lnz = rz / dist
            pen = playerRadius - dist
        } else {
            lnx = 0f
            lnz = 1f
            pen = playerRadius
        }

        // Transform normal back to world XZ
        val nx = lnx * c + lnz * s
        val nz = -lnx * s + lnz * c
        pos.x += nx * pen
        pos.z += nz * pen

        val vn = vel.x * nx + vel.z * nz
        if (vn < 0f) {
            val impulse = -(1f + restitution) * vn
            vel.x += nx * impulse
            vel.z += nz * impulse
            vel.x *= 0.86f
            vel.z *= 0.86f
            result.collided = true
            result.impactSpeed = max(result.impactSpeed, -vn)
            result.normalX = nx
            result.normalZ = nz
            onHit()
        }
    }

    private fun rebuildSnapshots() {
        activeSnapshotsScratch.clear()
        var snapIdx = 0
        for (i in vehiclePool.indices) {
            val s = vehiclePool[i]
            if (!s.active) continue
            val snap = snapshotPool[snapIdx++]
            snap.type = s.type
            snap.x = s.x
            snap.z = s.z
            snap.yawRad = s.yaw
            snap.speedMs = s.speed
            snap.wheelSpinRad = s.wheelSpin
            snap.isBraking = s.isBraking
            snap.colorVariant = s.colorVariant
            snap.distSqFromPlayer = s.distSqFromPlayer
            activeSnapshotsScratch.add(snap)
        }
        for (i in tramPool.indices) {
            val t = tramPool[i]
            if (!t.active) continue
            val snap = snapshotPool[snapIdx++]
            snap.type = TrafficVehicleType.TRAM
            snap.x = t.x
            snap.z = t.z
            snap.yawRad = t.yaw
            snap.speedMs = t.speed
            snap.wheelSpinRad = t.wheelSpin
            snap.isBraking = t.isBraking
            snap.colorVariant = t.colorVariant
            snap.distSqFromPlayer = t.distSqFromPlayer
            activeSnapshotsScratch.add(snap)
        }
    }

    override fun activeVehicles(): List<ActiveTrafficSnapshot> = activeSnapshotsScratch

    override fun nearbySignals(playerX: Float, playerZ: Float, maxRange: Float): List<LiveSignalLight> =
        if (activeMap == GameMapId.KOLKATA) {
            signalController.collectNearbySignals(playerX, playerZ, maxRange)
        } else {
            emptyList()
        }

    override fun metrics(): TrafficDebugMetrics {
        var cars = 0
        var trams = 0
        for (s in vehiclePool) if (s.active) cars++
        for (t in tramPool) if (t.active) trams++
        return TrafficDebugMetrics(
            activeVehicles = cars,
            activeTrams = trams,
            activePedestrians = 0,
            pooledVehicles = vehiclePool.size + tramPool.size,
            nearUpdatedCount = lastNearUpdated,
            farUpdatedCount = lastFarUpdated
        )
    }

    private fun nextInt(bound: Int): Int {
        if (bound <= 1) return 0
        var x = rngState
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        rngState = x
        return ((x ushr 1) % bound.toLong()).toInt()
    }

    private fun nextFloat(): Float = nextInt(10000) / 10000f

    companion object {
        const val MAX_VEHICLE_POOL = 42
        const val MAX_TRAM_POOL = 3
        private const val NEAR_AI_DIST = 110f
    }
}
