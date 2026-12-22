package com.example.controls

import java.util.concurrent.atomic.AtomicReference

/**
 * Thread-safe bridge between Jetpack Compose touch/keyboard input (UI thread)
 * and the fixed-timestep OpenGL game loop (GL thread).
 */
class ControlsManager {
    private val touchState = AtomicReference(InputState())
    private val keyState = AtomicReference(InputState())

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

    fun clearAll() {
        touchState.set(InputState())
        keyState.set(InputState())
    }

    fun currentInput(): InputState {
        val t = touchState.get()
        val k = keyState.get()
        return InputState(
            steerLeft = t.steerLeft || k.steerLeft,
            steerRight = t.steerRight || k.steerRight,
            throttle = t.throttle || k.throttle,
            brake = t.brake || k.brake,
            reverse = t.reverse || k.reverse
        )
    }
}
