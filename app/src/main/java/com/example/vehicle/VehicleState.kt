package com.example.vehicle

import com.example.physics.Vec3
import kotlin.math.abs

/**
 * Runtime rigidbody kinematic and visual suspension state of the active vehicle.
 */
class VehicleState {
    val position = Vec3()
    val velocity = Vec3()
    var yaw: Float = 0f              // radians; 0 faces -Z (North); +yaw turns Left
    var angularVelocity: Float = 0f
    var steerAngle: Float = 0f       // front wheel visual & steering angle (radians)
    var wheelSpinRad: Float = 0f     // cumulative rotation around wheel axle
    var forwardSpeed: Float = 0f     // signed speed along car forward axis (m/s)
    var speedKmh: Float = 0f
    var lateralSlip: Float = 0f
    var onRoad: Boolean = true
    var isBraking: Boolean = false
    var isReversing: Boolean = false
    var bodyPitchRad: Float = 0f     // visual accel squat / brake dive
    var bodyRollRad: Float = 0f      // visual cornering lean
    var gearLabel: String = "N"
    var collisionFlash: Float = 0f   // 0..1 brief bump feedback

    fun reset(x: Float, z: Float, newYaw: Float) {
        position.set(x, 0f, z)
        velocity.set(0f, 0f, 0f)
        yaw = newYaw
        angularVelocity = 0f
        steerAngle = 0f
        forwardSpeed = 0f
        speedKmh = 0f
        lateralSlip = 0f
        onRoad = true
        isBraking = false
        isReversing = false
        bodyPitchRad = 0f
        bodyRollRad = 0f
        gearLabel = "N"
        collisionFlash = 0f
    }

    fun updateGearLabel() {
        val absKmh = abs(speedKmh)
        gearLabel = when {
            isReversing || forwardSpeed < -0.6f -> "R"
            absKmh < 1.5f -> "N"
            absKmh < 24f -> "1"
            absKmh < 48f -> "2"
            absKmh < 74f -> "3"
            absKmh < 98f -> "4"
            else -> "5"
        }
    }
}
