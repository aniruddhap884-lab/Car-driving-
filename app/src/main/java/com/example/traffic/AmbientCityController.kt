package com.example.traffic

import com.example.physics.KolkataMapLayout
import com.example.world.GameMapId
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Pooled, zero-allocation ambient Kolkata city activity controller:
 * - Sidewalk pedestrians strolling along sandstone block perimeters (strictly clear of vehicle lanes)
 * - Stationary animated tea-stall patrons & market shoppers
 * - Gentle continuous environmental clock for wind-swaying trees & Hooghly ferry boats
 */
class AmbientCityController {

    data class SidewalkSegment(
        val x0: Float,
        val z0: Float,
        val x1: Float,
        val z1: Float,
        val yawForward: Float,
        val yawBackward: Float,
        val length: Float
    )

    private class PedSlot(val id: Int) {
        var active = false
        var segIdx = 0
        var dist = 0f
        var dir = 1f
        var speed = 1.25f
        var x = 0f
        var z = 0f
        var yaw = 0f
        var walkPhase = 0f
        var isVendorOrShopper = false
        var colorVariant = 0
        var styleVariant = 0
        var hairVariant = 0
        var skinVariant = 0
        var trouserVariant = 0
        var speedCurrent = 1.25f
        var scale = 1f
        var distSq = 0f
    }

    private val sidewalkSegments: List<SidewalkSegment> = buildSidewalkNetwork()
    private val pedPool = Array(MAX_PED_POOL) { PedSlot(it) }
    private val snapshotPool = Array(MAX_PED_POOL) { ActivePedestrianSnapshot(it) }
    private val activeSnapshotsScratch = ArrayList<ActivePedestrianSnapshot>(MAX_PED_POOL)

    var environmentTimeSec: Float = 0f
        private set

    private var rng = 0x41B29C3DL
    private var spawnTimer = 0f

    fun reset(playerX: Float, playerZ: Float, activeMap: GameMapId, density: TrafficDensity) {
        environmentTimeSec = 0f
        for (p in pedPool) p.active = false
        activeSnapshotsScratch.clear()
        spawnTimer = 0.05f
        if (activeMap == GameMapId.KOLKATA) {
            seedNearPlayer(playerX, playerZ, density.maxPedestrians)
        }
    }

    fun update(dt: Float, playerX: Float, playerZ: Float, activeMap: GameMapId, density: TrafficDensity) {
        if (dt <= 0f) return
        environmentTimeSec += dt
        if (environmentTimeSec > 100_000f) environmentTimeSec %= 1000f

        if (activeMap != GameMapId.KOLKATA) {
            if (activeSnapshotsScratch.isNotEmpty()) {
                for (p in pedPool) p.active = false
                activeSnapshotsScratch.clear()
            }
            return
        }

        val target = density.maxPedestrians.coerceIn(0, MAX_PED_POOL)
        val despawnSq = PED_DESPAWN_RADIUS * PED_DESPAWN_RADIUS
        var activeCount = 0

        for (i in pedPool.indices) {
            val p = pedPool[i]
            if (!p.active) continue
            val dx = p.x - playerX
            val dz = p.z - playerZ
            p.distSq = dx * dx + dz * dz
            if (p.distSq > despawnSq || activeCount >= target) {
                p.active = false
            } else {
                activeCount++
                stepPedestrian(p, dt)
            }
        }

        spawnTimer -= dt
        if (activeCount < target && spawnTimer <= 0f) {
            if (trySpawnPedestrian(playerX, playerZ)) {
                spawnTimer = 0.14f
            } else {
                spawnTimer = 0.30f
            }
        }

        activeSnapshotsScratch.clear()
        var outIdx = 0
        for (i in pedPool.indices) {
            val p = pedPool[i]
            if (!p.active) continue
            val snap = snapshotPool[outIdx++]
            snap.x = p.x
            snap.z = p.z
            snap.yawRad = p.yaw
            snap.walkPhase = p.walkPhase
            snap.isMoving = !p.isVendorOrShopper && p.speedCurrent > 0.08f
            snap.colorVariant = p.colorVariant
            snap.styleVariant = p.styleVariant
            snap.hairVariant = p.hairVariant
            snap.skinVariant = p.skinVariant
            snap.trouserVariant = p.trouserVariant
            snap.speedMs = if (p.isVendorOrShopper) 0f else p.speedCurrent
            snap.scale = p.scale
            activeSnapshotsScratch.add(snap)
        }
    }

    private fun stepPedestrian(p: PedSlot, dt: Float) {
        if (p.isVendorOrShopper) {
            p.speedCurrent = 0f
            p.walkPhase += dt
            return
        }
        val seg = sidewalkSegments[p.segIdx]
        // Gentle acceleration ramp at turns/starts so feet never snap abruptly
        val targetSpeed = p.speed
        val ramp = min(1f, dt * 4.5f)
        p.speedCurrent += (targetSpeed - p.speedCurrent) * ramp

        val stepDist = p.speedCurrent * dt
        p.dist += p.dir * stepDist
        if (p.dist >= seg.length) {
            p.dist = seg.length
            p.dir = -1f
        } else if (p.dist <= 0f) {
            p.dist = 0f
            p.dir = 1f
        }
        val t = p.dist / seg.length
        p.x = seg.x0 + (seg.x1 - seg.x0) * t
        p.z = seg.z0 + (seg.z1 - seg.z0) * t
        p.yaw = if (p.dir > 0f) seg.yawForward else seg.yawBackward
        // Stride cycle locked directly to actual ground distance traveled (1.48m per full stride cycle -> zero foot sliding!)
        p.walkPhase += (stepDist / (1.48f * p.scale)) * (2f * PI.toFloat())
        if (p.walkPhase > 62.8318f) p.walkPhase -= 62.8318f
    }

    private fun seedNearPlayer(playerX: Float, playerZ: Float, target: Int) {
        val want = min(target, sidewalkSegments.size)
        var spawned = 0
        var attempts = 0
        while (spawned < want && attempts < 180) {
            attempts++
            if (trySpawnPedestrian(playerX, playerZ, minDist = 14f)) {
                spawned++
            }
        }
    }

    private fun trySpawnPedestrian(playerX: Float, playerZ: Float, minDist: Float = 26f): Boolean {
        if (sidewalkSegments.isEmpty()) return false
        val slot = pedPool.firstOrNull { !it.active } ?: return false

        for (attempt in 0 until 20) {
            val idx = nextInt(sidewalkSegments.size)
            val seg = sidewalkSegments[idx]
            val t = 0.1f + nextFloat() * 0.8f
            val px = seg.x0 + (seg.x1 - seg.x0) * t
            val pz = seg.z0 + (seg.z1 - seg.z0) * t
            val d = hypot(px - playerX, pz - playerZ)
            if (d < minDist || d > PED_SPAWN_RADIUS) continue
            // Extra guarantee: strictly off drivable road asphalt
            if (KolkataMapLayout.isOnRoad(px, pz)) continue

            slot.active = true
            slot.segIdx = idx
            slot.dist = t * seg.length
            slot.dir = if (nextInt(2) == 0) 1f else -1f
            slot.speed = 1.15f + nextFloat() * 0.55f
            slot.speedCurrent = slot.speed
            slot.x = px
            slot.z = pz
            slot.yaw = if (slot.dir > 0f) seg.yawForward else seg.yawBackward
            slot.walkPhase = nextFloat() * 6.28f
            slot.isVendorOrShopper = nextFloat() < 0.16f
            slot.colorVariant = nextInt(8)
            slot.styleVariant = if (slot.isVendorOrShopper && nextFloat() < 0.65f) 3 else nextInt(4)
            slot.hairVariant = nextInt(3)
            slot.skinVariant = nextInt(3)
            slot.trouserVariant = nextInt(4)
            slot.scale = 0.94f + nextFloat() * 0.12f
            slot.distSq = d * d
            return true
        }
        return false
    }

    fun activePedestrians(): List<ActivePedestrianSnapshot> = activeSnapshotsScratch

    private fun buildSidewalkNetwork(): List<SidewalkSegment> {
        val list = mutableListOf<SidewalkSegment>()
        // Create safe sidewalk strips strictly 2.1m outside road curbs on all city blocks
        for (block in KolkataMapLayout.cityBlocks) {
            if (block.col < 0 || block.row < 0) continue
            val b = block.bounds
            val w = b.maxX - b.minX
            val d = b.maxZ - b.minZ
            if (w < 22f || d < 22f) continue

            // Sidewalk centerline sits 2.3m outside block wall (which is 2.7m clear of road edge!)
            val off = 2.3f
            val xMin = b.minX + 6f
            val xMax = b.maxX - 6f
            val zMin = b.minZ + 6f
            val zMax = b.maxZ - 6f

            if (xMax - xMin >= 10f) {
                list.add(SidewalkSegment(xMin, b.minZ - off, xMax, b.minZ - off, (-PI * 0.5).toFloat(), (PI * 0.5).toFloat(), xMax - xMin))
                list.add(SidewalkSegment(xMin, b.maxZ + off, xMax, b.maxZ + off, (-PI * 0.5).toFloat(), (PI * 0.5).toFloat(), xMax - xMin))
            }
            if (zMax - zMin >= 10f) {
                list.add(SidewalkSegment(b.minX - off, zMin, b.minX - off, zMax, PI.toFloat(), 0f, zMax - zMin))
                list.add(SidewalkSegment(b.maxX + off, zMin, b.maxX + off, zMax, PI.toFloat(), 0f, zMax - zMin))
            }
        }
        // Filter out any segment whose endpoints happen to touch road asphalt
        return list.filter { seg ->
            val mx = (seg.x0 + seg.x1) * 0.5f
            val mz = (seg.z0 + seg.z1) * 0.5f
            !KolkataMapLayout.isOnRoad(seg.x0, seg.z0) &&
                !KolkataMapLayout.isOnRoad(seg.x1, seg.z1) &&
                !KolkataMapLayout.isOnRoad(mx, mz)
        }
    }

    private fun nextInt(bound: Int): Int {
        if (bound <= 1) return 0
        var x = rng
        x = x xor (x shl 13)
        x = x xor (x ushr 17)
        x = x xor (x shl 5)
        rng = x
        return ((x ushr 1) % bound.toLong()).toInt()
    }

    private fun nextFloat(): Float = nextInt(10000) / 10000f

    companion object {
        const val MAX_PED_POOL = 48
        private const val PED_SPAWN_RADIUS = 135f
        private const val PED_DESPAWN_RADIUS = 165f
    }
}
