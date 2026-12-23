package com.example.game

import com.example.camera.CameraMode
import com.example.camera.ChaseDistance
import com.example.controls.InputState
import com.example.physics.TestTrackLayout

enum class GamePhase {
    TITLE,
    PLAYING,
    PAUSED
}

/**
 * Immutable telemetry snapshot pushed from the GL game loop to Compose HUD
 * at a throttled rate (~20 Hz) to keep recompositions ultra-light.
 */
data class HudTelemetry(
    val speedKmh: Int = 0,
    val bestSpeedKmh: Int = 0,
    val gearLabel: String = "N",
    val onRoad: Boolean = true,
    val isBraking: Boolean = false,
    val isReversing: Boolean = false,
    val fps: Int = 60,
    val vehicleX: Float = TestTrackLayout.SPAWN_X,
    val vehicleZ: Float = TestTrackLayout.SPAWN_Z,
    val vehicleYaw: Float = TestTrackLayout.SPAWN_YAW,
    val cameraMode: CameraMode = CameraMode.THIRD_PERSON,
    val chaseDistance: ChaseDistance = ChaseDistance.MID,
    val graphicsQuality: com.example.world.GraphicsQuality = com.example.world.GraphicsQuality.HIGH,
    val activeMap: com.example.world.GameMapId = com.example.world.GameMapId.TEST_TRACK,
    val gamePhase: GamePhase = GamePhase.TITLE,
    val collisionFlash: Float = 0f,
    val input: InputState = InputState()
)
