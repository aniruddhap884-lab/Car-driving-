package com.example.controls

/**
 * Snapshot of continuous driver inputs. All values are updated from
 * multi-touch UI controls and/or hardware keyboard events.
 */
data class InputState(
    val steerLeft: Boolean = false,
    val steerRight: Boolean = false,
    val throttle: Boolean = false,
    val brake: Boolean = false,
    val reverse: Boolean = false
) {
    /** Returns -1f for full left, +1f for full right, 0f for neutral. */
    val steerAxis: Float
        get() = when {
            steerLeft && !steerRight -> -1f
            steerRight && !steerLeft -> 1f
            else -> 0f
        }
}
