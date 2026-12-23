package com.example.game

import com.example.camera.CameraMode
import com.example.camera.ChaseDistance
import com.example.character.ContextAction
import com.example.character.PlayerControlMode
import com.example.controls.InputState
import com.example.life.CityLifeCatalog
import com.example.life.PlayerLifeManager
import com.example.physics.TestTrackLayout
import com.example.traffic.AudioSettings
import com.example.traffic.TrafficDensity

enum class GamePhase {
    TITLE,
    PLAYING,
    PAUSED
}

sealed class ActiveLifeModal {
    data class Shop(val placeId: String) : ActiveLifeModal()
    data object Inventory : ActiveLifeModal()
    data object Wardrobe : ActiveLifeModal()
}

data class MiniMapTrafficDot(
    val x: Float,
    val z: Float,
    val isTaxi: Boolean,
    val isTransit: Boolean
)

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
    val playerX: Float = TestTrackLayout.SPAWN_X,
    val playerZ: Float = TestTrackLayout.SPAWN_Z,
    val playerYaw: Float = TestTrackLayout.SPAWN_YAW,
    val controlMode: PlayerControlMode = PlayerControlMode.IN_VEHICLE,
    val activeInteriorPlaceId: String? = null,
    val activeModal: ActiveLifeModal? = null,
    val contextAction: ContextAction? = null,
    val moneyInr: Int = PlayerLifeManager.STARTING_MONEY_INR,
    val energy: Float = PlayerLifeManager.MAX_ENERGY,
    val inventory: Map<String, Int> = emptyMap(),
    val ownedOutfitIds: Set<String> = setOf(CityLifeCatalog.DEFAULT_OUTFIT_ID),
    val equippedOutfitId: String = CityLifeCatalog.DEFAULT_OUTFIT_ID,
    val lifeBannerMessage: String? = null,
    val isRunning: Boolean = false,
    val cameraSensitivity: Float = 1.0f,
    val cameraMode: CameraMode = CameraMode.THIRD_PERSON,
    val chaseDistance: ChaseDistance = ChaseDistance.MID,
    val graphicsQuality: com.example.world.GraphicsQuality = com.example.world.GraphicsQuality.HIGH,
    val activeMap: com.example.world.GameMapId = com.example.world.GameMapId.TEST_TRACK,
    val gamePhase: GamePhase = GamePhase.TITLE,
    val collisionFlash: Float = 0f,
    val input: InputState = InputState(),
    val trafficDensity: TrafficDensity = TrafficDensity.MEDIUM,
    val testTrackTrafficEnabled: Boolean = false,
    val audioSettings: AudioSettings = AudioSettings(),
    val trafficDots: List<MiniMapTrafficDot> = emptyList(),
    val activeTrafficCount: Int = 0
)
