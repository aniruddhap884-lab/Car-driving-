package com.example.controls

import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.hypot

/**
 * Thread-safe bridge between Jetpack Compose touch/keyboard input (UI thread)
 * and the fixed-timestep OpenGL game loop (GL thread), supporting both driving
 * and third-person on-foot/interior controls.
 */
class ControlsManager {
    private val touchState = AtomicReference(InputState())
    private val keyState = AtomicReference(InputState())
    private val touchRunToggled = AtomicBoolean(false)
    private val pendingJump = AtomicBoolean(false)
    private val pendingInteract = AtomicBoolean(false)

    private val lookLock = Any()
    private var lookDeltaX = 0f
    private var lookDeltaY = 0f

    // --- Driving controls ---
    fun setTouchSteerLeft(pressed: Boolean) {
        touchState.updateAndGet { it.copy(steerLeft = pressed) }
    }

    fun setTouchSteerRight(pressed: Boolean) {
        touchState.updateAndGet { it.copy(steerRight = pressed) }
    }

    fun setTouchThrottle(pressed: Boolean) {
        touchState.updateAndGet { it.copy(throttle = pressed) }
    }

    fun setTouchBrake(pressed: Boolean) {
        touchState.updateAndGet { it.copy(brake = pressed) }
    }

    fun setTouchReverse(pressed: Boolean) {
        touchState.updateAndGet { it.copy(reverse = pressed) }
    }

    fun updateTouchSteering(left: Boolean, right: Boolean) {
        touchState.updateAndGet { it.copy(steerLeft = left, steerRight = right) }
    }

    // --- On-foot / interior touch controls ---
    fun setTouchJoystick(x: Float, y: Float) {
        val len = hypot(x, y)
        val cx = if (len > 1f) x / len else x
        val cy = if (len > 1f) y / len else y
        touchState.updateAndGet { it.copy(moveX = cx, moveY = cy) }
    }

    fun setTouchRun(active: Boolean) {
        touchRunToggled.set(active)
        touchState.updateAndGet { it.copy(runActive = active) }
    }

    fun toggleTouchRun(): Boolean {
        val next = !touchRunToggled.get()
        touchRunToggled.set(next)
        touchState.updateAndGet { it.copy(runActive = next) }
        return next
    }

    fun triggerJump() {
        pendingJump.set(true)
    }

    fun consumeJump(): Boolean = pendingJump.getAndSet(false)

    fun triggerInteract() {
        pendingInteract.set(true)
    }

    fun consumeInteract(): Boolean = pendingInteract.getAndSet(false)

    fun addCameraLookDelta(dxRadiansUnit: Float, dyRadiansUnit: Float) {
        synchronized(lookLock) {
            lookDeltaX += dxRadiansUnit
            lookDeltaY += dyRadiansUnit
        }
    }

    fun consumeCameraLookDeltas(outTwoFloats: FloatArray) {
        synchronized(lookLock) {
            outTwoFloats[0] = lookDeltaX
            outTwoFloats[1] = lookDeltaY
            lookDeltaX = 0f
            lookDeltaY = 0f
        }
    }

    // --- Hardware keyboard controls ---
    fun setKeySteerLeft(pressed: Boolean) {
        keyState.updateAndGet { it.copy(steerLeft = pressed) }
    }

    fun setKeySteerRight(pressed: Boolean) {
        keyState.updateAndGet { it.copy(steerRight = pressed) }
    }

    fun setKeyThrottle(pressed: Boolean) {
        keyState.updateAndGet { it.copy(throttle = pressed) }
    }

    fun setKeyBrake(pressed: Boolean) {
        keyState.updateAndGet { it.copy(brake = pressed) }
    }

    fun setKeyReverse(pressed: Boolean) {
        keyState.updateAndGet { it.copy(reverse = pressed) }
    }

    fun setKeyRun(pressed: Boolean) {
        keyState.updateAndGet { it.copy(runActive = pressed) }
    }

    fun clearAll() {
        touchState.set(InputState(runActive = touchRunToggled.get()))
        keyState.set(InputState())
        pendingJump.set(false)
        pendingInteract.set(false)
        synchronized(lookLock) {
            lookDeltaX = 0f
            lookDeltaY = 0f
        }
    }

    fun currentInput(): InputState {
        val t = touchState.get()
        val k = keyState.get()
        val keyX = when {
            k.steerLeft && !k.steerRight -> -1f
            k.steerRight && !k.steerLeft -> 1f
            else -> 0f
        }
        val keyY = when {
            k.throttle && !k.reverse -> 1f
            k.reverse && !k.throttle -> -1f
            else -> 0f
        }
        val combinedX = (t.moveX + keyX).coerceIn(-1f, 1f)
        val combinedY = (t.moveY + keyY).coerceIn(-1f, 1f)
        val len = hypot(combinedX, combinedY)
        return InputState(
            steerLeft = t.steerLeft || k.steerLeft,
            steerRight = t.steerRight || k.steerRight,
            throttle = t.throttle || k.throttle,
            brake = t.brake || k.brake,
            reverse = t.reverse || k.reverse,
            moveX = if (len > 1f) combinedX / len else combinedX,
            moveY = if (len > 1f) combinedY / len else combinedY,
            runActive = t.runActive || k.runActive
        )
    }
}
