package com.example.character

import com.example.physics.CollisionResult
import com.example.physics.CollisionWorld
import com.example.physics.KolkataMapLayout
import com.example.physics.MapLayout
import com.example.physics.Vec3
import com.example.traffic.TrafficSystem
import com.example.world.GameMapId
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

enum class PlayerControlMode {
    IN_VEHICLE,
    ON_FOOT,
    IN_INTERIOR
}

data class PlayerCharacterSpec(
    val walkSpeedMs: Float = 2.45f,
    val runSpeedMs: Float = 5.65f,
    val groundAccel: Float = 18.0f,
    val groundDecel: Float = 16.0f,
    val airAccel: Float = 5.5f,
    val jumpVelocity: Float = 5.1f,
    val gravity: Float = -15.2f,
    val collisionRadius: Float = 0.42f,
    val turnRateRadPerSec: Float = 11.5f
)

class PlayerCharacterState {
    val position = Vec3(0f, 0f, 0f)
    val velocity = Vec3(0f, 0f, 0f)
    var yaw: Float = 0f // 0 rad faces North (-Z)
    var horizontalSpeed: Float = 0f
    var isGrounded: Boolean = true
    var isRunning: Boolean = false
    var stridePhaseRad: Float = 0f
    var idleTimeSec: Float = 0f
    var turnLeanDeg: Float = 0f

    // Live customizable appearance variants
    var styleVariant: Int = HumanMeshLibrary.OutfitStyle.CASUAL_POLO.ordinal
    var shirtColorVariant: Int = 1 // Kolkata sky blue
    var trouserColorVariant: Int = 0 // Indigo denim
    var hairVariant: Int = HumanMeshLibrary.HairStyle.VOLUMINOUS_PART.ordinal
    var skinVariant: Int = 1
    var moveRatio: Float = 0f

    fun reset(x: Float, y: Float, z: Float, newYaw: Float) {
        position.set(x, y, z)
        velocity.set(0f, 0f, 0f)
        yaw = newYaw
        horizontalSpeed = 0f
        isGrounded = true
        isRunning = false
        stridePhaseRad = 0f
        idleTimeSec = 0f
        turnLeanDeg = 0f
        moveRatio = 0f
    }
}

/**
 * Kinematic-dynamic hybrid third-person character controller with smooth ground acceleration,
 * jumping, sidewalk/road elevation detection, and obstacle + parked/AI vehicle sliding.
 */
class PlayerCharacterPhysics(
    private val spec: PlayerCharacterSpec = PlayerCharacterSpec()
) {
    private val collisionScratch = CollisionResult()

    fun groundHeightAt(x: Float, z: Float, activeMap: MapLayout): Float {
        if (activeMap.isOnRoad(x, z)) return 0f
        return if (activeMap.id == GameMapId.KOLKATA) 0.045f else 0.02f
    }

    fun step(
        state: PlayerCharacterState,
        moveX: Float,
        moveY: Float,
        wantRun: Boolean,
        wantJump: Boolean,
        cameraYawRad: Float,
        activeMap: MapLayout,
        trafficSystem: TrafficSystem?,
        parkedCarPos: Vec3?,
        parkedCarYaw: Float,
        dt: Float
    ) {
        if (dt <= 0f) return

        val inputMag = hypot(moveX, moveY).coerceIn(0f, 1f)
        val hasInput = inputMag > 0.08f
        state.isRunning = hasInput && wantRun

        // Camera-relative world movement directions (camYaw = 0 faces -Z)
        val camFwdX = -sin(cameraYawRad)
        val camFwdZ = -cos(cameraYawRad)
        val camRightX = cos(cameraYawRad)
        val camRightZ = -sin(cameraYawRad)

        val targetSpeed = if (hasInput) {
            (if (state.isRunning) spec.runSpeedMs else spec.walkSpeedMs) * inputMag
        } else {
            0f
        }

        val desiredDirX: Float
        val desiredDirZ: Float
        if (hasInput) {
            val rawX = camRightX * moveX + camFwdX * moveY
            val rawZ = camRightZ * moveX + camFwdZ * moveY
            val len = hypot(rawX, rawZ).coerceAtLeast(0.0001f)
            desiredDirX = rawX / len
            desiredDirZ = rawZ / len
        } else {
            desiredDirX = 0f
            desiredDirZ = 0f
        }

        val targetVx = desiredDirX * targetSpeed
        val targetVz = desiredDirZ * targetSpeed

        val accelRate = when {
            !state.isGrounded -> spec.airAccel
            hasInput -> spec.groundAccel
            else -> spec.groundDecel
        }
        val blend = min(1f, accelRate * dt)
        state.velocity.x += (targetVx - state.velocity.x) * blend
        state.velocity.z += (targetVz - state.velocity.z) * blend

        // Jump when grounded
        if (wantJump && state.isGrounded) {
            state.velocity.y = spec.jumpVelocity
            state.isGrounded = false
        }

        if (!state.isGrounded) {
            state.velocity.y += spec.gravity * dt
        }

        val prevX = state.position.x
        val prevZ = state.position.z

        state.position.x += state.velocity.x * dt
        state.position.z += state.velocity.z * dt
        state.position.y += state.velocity.y * dt

        // World obstacle collision (buildings, walls, trees, roundabouts, parked static props)
        activeMap.resolveCollisions(state.position, state.velocity, spec.collisionRadius, collisionScratch)

        // Player's parked Breeze S4 collision
        if (parkedCarPos != null) {
            resolveOrientedCarBox(
                pos = state.position,
                vel = state.velocity,
                charRadius = spec.collisionRadius,
                carPos = parkedCarPos,
                carYawRad = parkedCarYaw
            )
        }

        // Moving AI vehicles / trams
        trafficSystem?.resolvePlayerCollisions(
            pos = state.position,
            vel = state.velocity,
            playerRadius = spec.collisionRadius,
            result = collisionScratch
        )

        // Ground height clamping (sidewalks vs road asphalt)
        val floorY = groundHeightAt(state.position.x, state.position.z, activeMap)
        if (state.position.y <= floorY) {
            state.position.y = floorY
            if (state.velocity.y < 0f) state.velocity.y = 0f
            state.isGrounded = true
        } else if (state.position.y > floorY + 0.06f && state.velocity.y == 0f) {
            // Walked off a curb or elevated lip cleanly without snapping abruptly
            state.isGrounded = false
        }

        val actualDx = state.position.x - prevX
        val actualDz = state.position.z - prevZ
        val actualStepDist = hypot(actualDx, actualDz)
        state.horizontalSpeed = if (dt > 0.0001f) actualStepDist / dt else 0f

        // Smooth heading turn toward intended direction
        if (hasInput) {
            val targetYaw = atan2(-desiredDirX, -desiredDirZ)
            val diff = wrapAngle(targetYaw - state.yaw)
            val turnStep = min(1f, spec.turnRateRadPerSec * dt)
            state.yaw = wrapAngle(state.yaw + diff * turnStep)
            state.turnLeanDeg = (diff * 22f).coerceIn(-14f, 14f)
        } else {
            state.turnLeanDeg *= (1f - min(1f, 8f * dt))
        }

        state.moveRatio = (state.horizontalSpeed / spec.runSpeedMs).coerceIn(0f, 1.1f)

        // Lock stride phase strictly to actual horizontal ground traveled -> zero foot sliding
        if (state.isGrounded && state.horizontalSpeed > 0.08f) {
            val strideMeters = if (state.isRunning) 1.82f else 1.44f
            state.stridePhaseRad += (actualStepDist / strideMeters) * (2f * PI.toFloat())
            if (state.stridePhaseRad > 62.8318f) state.stridePhaseRad -= 62.8318f
        } else {
            state.idleTimeSec += dt
        }
    }

    /**
     * Resolves circular human character collision against the oriented bounding box of
     * the player's parked car (halfW = 0.96m, halfL = 2.22m).
     */
    private fun resolveOrientedCarBox(
        pos: Vec3,
        vel: Vec3,
        charRadius: Float,
        carPos: Vec3,
        carYawRad: Float
    ) {
        val dx = pos.x - carPos.x
        val dz = pos.z - carPos.z
        if (dx * dx + dz * dz > 16f) return

        val c = cos(-carYawRad)
        val s = sin(-carYawRad)
        // Transform into car's local XZ coordinates
        val localX = dx * c - dz * s
        val localZ = dx * s + dz * c

        val halfW = 0.96f
        val halfL = 2.22f
        val clampedX = localX.coerceIn(-halfW, halfW)
        val clampedZ = localZ.coerceIn(-halfL, halfL)

        var offX = localX - clampedX
        var offZ = localZ - clampedZ
        var distSq = offX * offX + offZ * offZ

        if (distSq >= charRadius * charRadius) return

        var localNx: Float
        var localNz: Float
        var pen: Float
        if (distSq > 1e-6f) {
            val dist = kotlin.math.sqrt(distSq)
            localNx = offX / dist
            localNz = offZ / dist
            pen = charRadius - dist
        } else {
            // Inside car box -> push out along nearest edge
            val penX = halfW - abs(localX)
            val penZ = halfL - abs(localZ)
            if (penX < penZ) {
                localNx = if (localX >= 0f) 1f else -1f
                localNz = 0f
                pen = penX + charRadius
            } else {
                localNx = 0f
                localNz = if (localZ >= 0f) 1f else -1f
                pen = penZ + charRadius
            }
        }

        // Transform normal back to world XZ
        val wc = cos(carYawRad)
        val ws = sin(carYawRad)
        val worldNx = localNx * wc - localNz * ws
        val worldNz = localNx * ws + localNz * wc

        pos.x += worldNx * pen
        pos.z += worldNz * pen

        val vn = vel.x * worldNx + vel.z * worldNz
        if (vn < 0f) {
            vel.x -= worldNx * vn
            vel.z -= worldNz * vn
        }
    }

    private fun wrapAngle(angle: Float): Float {
        var a = angle
        val twoPi = (2.0 * PI).toFloat()
        while (a > PI) a -= twoPi
        while (a < -PI) a += twoPi
        return a
    }
}
