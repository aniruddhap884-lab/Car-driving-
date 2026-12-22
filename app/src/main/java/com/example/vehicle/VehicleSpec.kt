package com.example.vehicle

/**
 * Modular vehicle specification so Phase 4 Garage can register multiple
 * Indian city vehicles (hatchback, auto-rickshaw, compact SUV, sedan) cleanly.
 */
data class VehicleSpec(
    val id: String,
    val displayName: String,
    val bodyLength: Float,
    val bodyWidth: Float,
    val bodyHeight: Float,
    val wheelRadius: Float,
    val wheelWidth: Float,
    val wheelbase: Float,
    val trackWidth: Float,
    val collisionRadius: Float,
    val maxForwardSpeed: Float,    // m/s (~34 m/s = 122 km/h)
    val maxReverseSpeed: Float,    // m/s (~11 m/s = 40 km/h)
    val engineAccel: Float,        // m/s^2
    val reverseAccel: Float,       // m/s^2
    val brakeDecel: Float,         // m/s^2
    val maxSteerAngleRad: Float,   // radians at low speed
    val steerRate: Float,          // rad/s turn-in speed
    val steerReturnRate: Float,    // rad/s recenter speed
    val lateralGripRoad: Float,    // higher = tighter grip
    val lateralGripGrass: Float,   // looser on turf
    val rollingDrag: Float,
    val bodyColorHex: Long,
    val accentColorHex: Long
)

object VehicleCatalog {
    val DEFAULT_COMPACT_SUV = VehicleSpec(
        id = "saffron_breeze",
        displayName = "Breeze S4",
        bodyLength = 4.2f,
        bodyWidth = 1.92f,
        bodyHeight = 1.56f,
        wheelRadius = 0.38f,
        wheelWidth = 0.28f,
        wheelbase = 2.62f,
        trackWidth = 1.72f,
        collisionRadius = 1.38f,
        maxForwardSpeed = 35f,     // ~126 km/h
        maxReverseSpeed = 11.5f,   // ~41 km/h
        engineAccel = 16.5f,
        reverseAccel = 10.5f,
        brakeDecel = 24f,
        maxSteerAngleRad = 0.56f,  // ~32 deg
        steerRate = 3.6f,
        steerReturnRate = 5.4f,
        lateralGripRoad = 9.2f,
        lateralGripGrass = 4.6f,
        rollingDrag = 0.52f,
        bodyColorHex = 0xFFFF7A1A,   // Iconic saffron marigold
        accentColorHex = 0xFF1A2842  // Deep navy trim
    )
}
