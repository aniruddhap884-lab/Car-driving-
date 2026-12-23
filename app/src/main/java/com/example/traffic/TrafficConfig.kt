package com.example.traffic

/**
 * Configurable AI traffic density presets, independent of GraphicsQuality.
 */
enum class TrafficDensity(
    val label: String,
    val maxVehicles: Int,
    val maxTrams: Int,
    val spawnRadius: Float,
    val despawnRadius: Float,
    val minSpawnDistance: Float,
    val maxPedestrians: Int
) {
    LOW(
        label = "LOW",
        maxVehicles = 12,
        maxTrams = 1,
        spawnRadius = 185f,
        despawnRadius = 240f,
        minSpawnDistance = 68f,
        maxPedestrians = 16
    ),
    MEDIUM(
        label = "MED",
        maxVehicles = 24,
        maxTrams = 2,
        spawnRadius = 205f,
        despawnRadius = 265f,
        minSpawnDistance = 62f,
        maxPedestrians = 28
    ),
    HIGH(
        label = "HIGH",
        maxVehicles = 38,
        maxTrams = 3,
        spawnRadius = 225f,
        despawnRadius = 285f,
        minSpawnDistance = 56f,
        maxPedestrians = 44
    )
}

/**
 * Six distinct Kolkata vehicle archetypes with authentic speed, size, and braking profiles.
 */
enum class TrafficVehicleType(
    val halfWidth: Float,
    val halfLength: Float,
    val minSpeedMs: Float,
    val maxSpeedMs: Float,
    val accelMs2: Float,
    val brakeDecelMs2: Float,
    val safeFollowGap: Float,
    val allowSecondaryStreets: Boolean
) {
    TAXI(
        halfWidth = 0.86f,
        halfLength = 2.02f,
        minSpeedMs = 8.2f,
        maxSpeedMs = 12.2f,
        accelMs2 = 5.2f,
        brakeDecelMs2 = 12.5f,
        safeFollowGap = 4.2f,
        allowSecondaryStreets = true
    ),
    MODERN_CAR(
        halfWidth = 0.88f,
        halfLength = 2.10f,
        minSpeedMs = 9.2f,
        maxSpeedMs = 14.0f,
        accelMs2 = 6.0f,
        brakeDecelMs2 = 13.5f,
        safeFollowGap = 4.5f,
        allowSecondaryStreets = true
    ),
    BUS(
        halfWidth = 1.16f,
        halfLength = 4.15f,
        minSpeedMs = 6.4f,
        maxSpeedMs = 9.4f,
        accelMs2 = 3.2f,
        brakeDecelMs2 = 9.5f,
        safeFollowGap = 5.8f,
        allowSecondaryStreets = false
    ),
    AUTO_RICKSHAW(
        halfWidth = 0.68f,
        halfLength = 1.38f,
        minSpeedMs = 6.6f,
        maxSpeedMs = 9.8f,
        accelMs2 = 5.4f,
        brakeDecelMs2 = 12.0f,
        safeFollowGap = 3.4f,
        allowSecondaryStreets = true
    ),
    DELIVERY_VAN(
        halfWidth = 0.92f,
        halfLength = 2.45f,
        minSpeedMs = 7.2f,
        maxSpeedMs = 10.6f,
        accelMs2 = 4.1f,
        brakeDecelMs2 = 10.5f,
        safeFollowGap = 4.8f,
        allowSecondaryStreets = true
    ),
    TRAM(
        halfWidth = 1.14f,
        halfLength = 5.65f,
        minSpeedMs = 6.0f,
        maxSpeedMs = 7.6f,
        accelMs2 = 2.2f,
        brakeDecelMs2 = 6.5f,
        safeFollowGap = 7.5f,
        allowSecondaryStreets = false
    )
}

/**
 * Signal phase aspect per corridor axis.
 */
enum class SignalAspect {
    GREEN,
    AMBER,
    RED
}

/**
 * Independent audio preferences for living city ambience.
 */
data class AudioSettings(
    val muted: Boolean = false,
    val masterVolume: Float = 0.75f,
    val engineVolume: Float = 0.65f,
    val ambienceVolume: Float = 0.70f
)

/**
 * Pooled state of an active AI vehicle for zero-allocation rendering, minimap & collision.
 */
class ActiveTrafficSnapshot(
    val id: Int,
    var type: TrafficVehicleType = TrafficVehicleType.TAXI,
    var x: Float = 0f,
    var z: Float = 0f,
    var yawRad: Float = 0f,
    var speedMs: Float = 0f,
    var wheelSpinRad: Float = 0f,
    var isBraking: Boolean = false,
    var colorVariant: Int = 0,
    var distSqFromPlayer: Float = 0f
)

/**
 * Pooled state of a moving sidewalk pedestrian or street vendor.
 */
class ActivePedestrianSnapshot(
    val id: Int,
    var x: Float = 0f,
    var z: Float = 0f,
    var yawRad: Float = 0f,
    var walkPhase: Float = 0f,
    var isMoving: Boolean = true,
    var colorVariant: Int = 0,
    var styleVariant: Int = 0,
    var hairVariant: Int = 0,
    var skinVariant: Int = 0,
    var trouserVariant: Int = 0,
    var speedMs: Float = 0f,
    var scale: Float = 1f
)

/**
 * Pooled live signal pole lamp state for nearby signalized intersections.
 */
class LiveSignalLight(
    var junctionX: Float = 0f,
    var junctionZ: Float = 0f,
    var poleX: Float = 0f,
    var poleZ: Float = 0f,
    var nsAspect: SignalAspect = SignalAspect.GREEN,
    var ewAspect: SignalAspect = SignalAspect.RED
)

/**
 * Performance and behavior telemetry for diagnostics & verification.
 */
data class TrafficDebugMetrics(
    val activeVehicles: Int = 0,
    val activeTrams: Int = 0,
    val activePedestrians: Int = 0,
    val pooledVehicles: Int = 0,
    val nearUpdatedCount: Int = 0,
    val farUpdatedCount: Int = 0
)
