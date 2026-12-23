package com.example.traffic

import com.example.physics.CollisionResult
import com.example.physics.Vec3
import com.example.world.GameMapId

/** Contract for urban AI traffic simulation. */
interface TrafficSystem {
    var density: TrafficDensity
    var activeMap: GameMapId
    var testTrackTrafficEnabled: Boolean

    fun update(dt: Float, playerX: Float, playerZ: Float, playerYaw: Float, playerSpeedMs: Float)
    fun reset(playerX: Float, playerZ: Float, playerYaw: Float)
    fun activeVehicles(): List<ActiveTrafficSnapshot>
    fun nearbySignals(playerX: Float, playerZ: Float, maxRange: Float): List<LiveSignalLight>
    fun resolvePlayerCollisions(pos: Vec3, vel: Vec3, playerRadius: Float, result: CollisionResult)
    fun metrics(): TrafficDebugMetrics
    fun pollAudioCue(): TrafficAudioCue?
}

enum class TrafficAudioCue {
    CAR_HORN,
    AUTO_HORN,
    TRAM_BELL
}
