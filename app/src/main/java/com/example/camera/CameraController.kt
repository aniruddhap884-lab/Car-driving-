package com.example.camera

import com.example.physics.Vec3
import com.example.vehicle.VehicleState
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/**
 * Manages smooth third-person chase, top-down navigation, and live title showcase
 * cameras with zero per-frame allocations.
 */
class CameraController {
    val position = Vec3(58f, 4.5f, 44f)
    val lookTarget = Vec3(55f, 1.0f, 34f)
    val up = Vec3(0f, 1f, 0f)

    private var smoothedYaw: Float = 0f
    private var showcaseAngle: Float = 0.65f
    private var initialized: Boolean = false

    fun snapToVehicle(vehicle: VehicleState, mode: CameraMode, chaseDistance: ChaseDistance) {
        smoothedYaw = vehicle.yaw
        val t = computeTargets(vehicle, mode, chaseDistance, isTitle = false)
        position.set(t[0], t[1], t[2])
        lookTarget.set(t[3], t[4], t[5])
        if (mode == CameraMode.TOP_DOWN) {
            up.set(0f, 0f, -1f)
        } else {
            up.set(0f, 1f, 0f)
        }
        initialized = true
    }

    fun update(
        vehicle: VehicleState,
        mode: CameraMode,
        chaseDistance: ChaseDistance,
        isTitleScreen: Boolean,
        dt: Float
    ) {
        if (!initialized) {
            snapToVehicle(vehicle, mode, chaseDistance)
            return
        }

        if (isTitleScreen) {
            showcaseAngle += 0.24f * dt
            val orbitRadius = 7.4f
            val tx = vehicle.position.x + sin(showcaseAngle) * orbitRadius
            val tz = vehicle.position.z + cos(showcaseAngle) * orbitRadius
            val ty = 2.6f + sin(showcaseAngle * 0.7f) * 0.35f
            val lx = vehicle.position.x
            val ly = 0.9f
            val lz = vehicle.position.z - 0.3f
            val k = 1f - exp(-5f * dt)
            position.x += (tx - position.x) * k
            position.y += (ty - position.y) * k
            position.z += (tz - position.z) * k
            lookTarget.x += (lx - lookTarget.x) * k
            lookTarget.y += (ly - lookTarget.y) * k
            lookTarget.z += (lz - lookTarget.z) * k
            up.set(0f, 1f, 0f)
            smoothedYaw = vehicle.yaw
            return
        }

        // Smoothly follow vehicle heading (or hold behind when reversing slowly)
        val yawDiff = wrapAngle(vehicle.yaw - smoothedYaw)
        val yawRate = if (mode == CameraMode.THIRD_PERSON) 6.2f else 3.2f
        smoothedYaw += yawDiff * (1f - exp(-yawRate * dt))

        val targets = computeTargets(vehicle, mode, chaseDistance, isTitle = false)
        val posRate = if (mode == CameraMode.THIRD_PERSON) 8.5f else 6.8f
        val lookRate = 12f
        val posK = 1f - exp(-posRate * dt)
        val lookK = 1f - exp(-lookRate * dt)

        position.x += (targets[0] - position.x) * posK
        position.y += (targets[1] - position.y) * posK
        position.z += (targets[2] - position.z) * posK

        lookTarget.x += (targets[3] - lookTarget.x) * lookK
        lookTarget.y += (targets[4] - lookTarget.y) * lookK
        lookTarget.z += (targets[5] - lookTarget.z) * lookK

        // Smoothly keep up vector upright in chase mode, north-up in top-down mode
        if (mode == CameraMode.TOP_DOWN) {
            val uk = 1f - exp(-7f * dt)
            up.x += (0f - up.x) * uk
            up.y += (0.04f - up.y) * uk
            up.z += (-1f - up.z) * uk
        } else {
            val uk = 1f - exp(-9f * dt)
            up.x += (0f - up.x) * uk
            up.y += (1f - up.y) * uk
            up.z += (0f - up.z) * uk
        }
    }

    private fun computeTargets(
        vehicle: VehicleState,
        mode: CameraMode,
        chaseDistance: ChaseDistance,
        isTitle: Boolean
    ): FloatArray {
        val fwdX = -sin(smoothedYaw)
        val fwdZ = -cos(smoothedYaw)

        return if (mode == CameraMode.THIRD_PERSON && !isTitle) {
            val speedBoost = min(2.4f, abs(vehicle.forwardSpeed) * 0.065f)
            val dist = chaseDistance.distance + speedBoost
            val height = chaseDistance.height + speedBoost * 0.22f
            val tx = vehicle.position.x - fwdX * dist
            val ty = vehicle.position.y + height
            val tz = vehicle.position.z - fwdZ * dist
            val lx = vehicle.position.x + fwdX * 3.8f
            val ly = vehicle.position.y + 1.05f
            val lz = vehicle.position.z + fwdZ * 3.8f
            floatArrayOf(tx, ty, tz, lx, ly, lz)
        } else {
            // High top-down navigation camera with slight look-ahead in travel direction
            val speedLead = (vehicle.forwardSpeed * 0.28f).coerceIn(-4f, 9f)
            val carFwdX = -sin(vehicle.yaw)
            val carFwdZ = -cos(vehicle.yaw)
            val lx = vehicle.position.x + carFwdX * speedLead
            val lz = vehicle.position.z + carFwdZ * speedLead
            floatArrayOf(
                lx,
                38f,
                lz + 0.01f, // tiny offset avoids collinear lookAt singularity
                lx,
                0f,
                lz
            )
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
