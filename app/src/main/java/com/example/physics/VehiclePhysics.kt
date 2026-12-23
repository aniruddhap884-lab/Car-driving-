package com.example.physics

import com.example.controls.InputState
import com.example.vehicle.VehicleSpec
import com.example.vehicle.VehicleState
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.tan

/**
 * Arcade four-wheel bicycle/rigidbody vehicle physics tuned for responsive
 * mobile driving feel, natural steering recentering, drift-lite lateral grip,
 * and suspension pitch/roll feedback.
 */
class VehiclePhysics(
    private val collisionWorld: CollisionWorld,
    var activeMap: MapLayout = TestTrackLayout
) {
    private val collisionResult = CollisionResult()

    fun step(
        state: VehicleState,
        spec: VehicleSpec,
        input: InputState,
        dt: Float
    ) {
        if (dt <= 0f) return

        // Basis vectors (Right-handed OpenGL: yaw=0 -> forward=(0, 0, -1), +yaw turns LEFT)
        val fwdX = -sin(state.yaw)
        val fwdZ = -cos(state.yaw)
        val rightX = cos(state.yaw)
        val rightZ = -sin(state.yaw)

        // Decompose velocity into local longitudinal and lateral components
        var forwardVel = state.velocity.x * fwdX + state.velocity.z * fwdZ
        var lateralVel = state.velocity.x * rightX + state.velocity.z * rightZ

        // Ground surface check
        state.onRoad = activeMap.isOnRoad(state.position.x, state.position.z)
        val surfaceDrag = if (state.onRoad) spec.rollingDrag else spec.rollingDrag * 2.4f
        val lateralGrip = if (state.onRoad) spec.lateralGripRoad else spec.lateralGripGrass

        // Smooth speed-sensitive steering
        val speedNorm = min(1f, abs(forwardVel) / spec.maxForwardSpeed)
        val dynamicMaxSteer = spec.maxSteerAngleRad * (1f - 0.56f * speedNorm)
        val targetSteer = -input.steerAxis * dynamicMaxSteer // left (-1) -> +yaw angle
        val steerSpeed = if (input.steerAxis != 0f) spec.steerRate else spec.steerReturnRate
        state.steerAngle = moveToward(state.steerAngle, targetSteer, steerSpeed * dt)

        // Longitudinal acceleration, braking, and reverse
        val prevForwardVel = forwardVel
        var brakeActive = false
        var reverseActive = false

        when {
            input.throttle -> {
                if (forwardVel < -0.5f) {
                    forwardVel = min(0f, forwardVel + spec.brakeDecel * dt)
                    brakeActive = true
                } else {
                    // Taper torque gently near top speed for realistic gear curve
                    val torqueCurve = 1f - 0.58f * (forwardVel / spec.maxForwardSpeed).coerceIn(0f, 1f)
                    val surfaceFactor = if (state.onRoad) 1f else 0.72f
                    forwardVel += spec.engineAccel * torqueCurve * surfaceFactor * dt
                }
            }
            input.brake -> {
                if (forwardVel > 0.6f) {
                    forwardVel = max(0f, forwardVel - spec.brakeDecel * dt)
                    brakeActive = true
                } else if (forwardVel < -0.4f) {
                    forwardVel = min(0f, forwardVel + spec.brakeDecel * 0.85f * dt)
                    brakeActive = true
                } else {
                    // Allow holding Brake while stopped to gently engage reverse
                    forwardVel = max(-spec.maxReverseSpeed * 0.85f, forwardVel - spec.reverseAccel * 0.7f * dt)
                    reverseActive = true
                    brakeActive = true
                }
            }
            input.reverse -> {
                if (forwardVel > 0.6f) {
                    forwardVel = max(0f, forwardVel - spec.brakeDecel * dt)
                    brakeActive = true
                } else {
                    forwardVel = max(-spec.maxReverseSpeed, forwardVel - spec.reverseAccel * dt)
                    reverseActive = true
                }
            }
            else -> {
                // Natural engine braking & rolling resistance
                val coastDecel = (if (state.onRoad) 3.4f else 6.8f) + abs(forwardVel) * surfaceDrag * 0.14f
                forwardVel = moveToward(forwardVel, 0f, coastDecel * dt)
            }
        }

        // Aerodynamic / speed clamping
        val maxFwd = if (state.onRoad) spec.maxForwardSpeed else spec.maxForwardSpeed * 0.72f
        forwardVel = forwardVel.coerceIn(-spec.maxReverseSpeed, maxFwd)
        forwardVel *= exp(-surfaceDrag * 0.08f * dt)

        // Kinematic-blended bicycle steering yaw rate
        val speedForTurn = forwardVel
        if (abs(speedForTurn) > 0.12f) {
            val turnCurvature = tan(state.steerAngle) / spec.wheelbase
            val targetYawRate = speedForTurn * turnCurvature
            // Smooth angular response so turns feel weighty and controllable
            val blend = 1f - exp(-10.5f * dt)
            state.angularVelocity += (targetYawRate - state.angularVelocity) * blend
        } else {
            state.angularVelocity *= exp(-12f * dt)
        }

        state.yaw += state.angularVelocity * dt

        // Recompute basis after yaw update so tire grip aligns cleanly
        val nFwdX = -sin(state.yaw)
        val nFwdZ = -cos(state.yaw)
        val nRightX = cos(state.yaw)
        val nRightZ = -sin(state.yaw)

        // Apply lateral tire grip (exponential damping prevents oscillation at any dt)
        lateralVel *= exp(-lateralGrip * dt)

        // Reconstruct world velocity
        state.velocity.x = nFwdX * forwardVel + nRightX * lateralVel
        state.velocity.z = nFwdZ * forwardVel + nRightZ * lateralVel

        // Integrate position
        state.position.x += state.velocity.x * dt
        state.position.z += state.velocity.z * dt

        // Resolve map boundaries, roundabout islands, buildings, medians & static vehicles
        if (activeMap === TestTrackLayout) {
            collisionWorld.resolveVehicle(
                pos = state.position,
                vel = state.velocity,
                vehicleRadius = spec.collisionRadius,
                result = collisionResult
            )
        } else {
            activeMap.resolveCollisions(
                pos = state.position,
                vel = state.velocity,
                vehicleRadius = spec.collisionRadius,
                result = collisionResult
            )
        }

        if (collisionResult.collided) {
            state.collisionFlash = min(1f, (collisionResult.impactSpeed / 12f).coerceIn(0.25f, 1f))
            // Keep forwardVel synced after bounce
            forwardVel = state.velocity.x * nFwdX + state.velocity.z * nFwdZ
        } else {
            state.collisionFlash = max(0f, state.collisionFlash - 2.6f * dt)
        }

        // Update derived telemetry
        state.forwardSpeed = forwardVel
        state.speedKmh = abs(forwardVel) * 3.6f
        state.lateralSlip = lateralVel
        state.isBraking = brakeActive
        state.isReversing = reverseActive || forwardVel < -0.4f

        // Wheel spin (negative/positive based on travel direction)
        state.wheelSpinRad += (forwardVel / spec.wheelRadius) * dt

        // Subtle suspension pitch (squat on accel, dive on brake) & cornering roll
        val longAccel = (forwardVel - prevForwardVel) / dt
        val targetPitch = (-longAccel * 0.0026f).coerceIn(-0.065f, 0.055f)
        val latAccel = state.angularVelocity * forwardVel
        val targetRoll = (-latAccel * 0.0042f).coerceIn(-0.08f, 0.08f)
        val suspLerp = 1f - exp(-9f * dt)
        state.bodyPitchRad += (targetPitch - state.bodyPitchRad) * suspLerp
        state.bodyRollRad += (targetRoll - state.bodyRollRad) * suspLerp

        state.updateGearLabel()
    }

    private fun moveToward(current: Float, target: Float, maxDelta: Float): Float {
        val diff = target - current
        return if (abs(diff) <= maxDelta) target else current + sign(diff) * maxDelta
    }
}
