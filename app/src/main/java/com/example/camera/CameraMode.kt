package com.example.camera

enum class CameraMode(val label: String) {
    THIRD_PERSON("CHASE"),
    TOP_DOWN("TOP");

    fun next(): CameraMode = when (this) {
        THIRD_PERSON -> TOP_DOWN
        TOP_DOWN -> THIRD_PERSON
    }
}

enum class ChaseDistance(val label: String, val distance: Float, val height: Float) {
    NEAR("NEAR", 6.9f, 2.75f),
    MID("MID", 9.0f, 3.65f),
    FAR("FAR", 11.8f, 4.9f);

    fun next(): ChaseDistance = when (this) {
        NEAR -> MID
        MID -> FAR
        FAR -> NEAR
    }
}
