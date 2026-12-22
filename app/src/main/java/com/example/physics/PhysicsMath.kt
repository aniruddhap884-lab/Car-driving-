package com.example.physics

import kotlin.math.sqrt

data class Vec3(
    var x: Float = 0f,
    var y: Float = 0f,
    var z: Float = 0f
) {
    fun set(nx: Float, ny: Float, nz: Float) {
        x = nx; y = ny; z = nz
    }

    fun copyFrom(other: Vec3) {
        x = other.x; y = other.y; z = other.z
    }

    fun lengthXZ(): Float = sqrt(x * x + z * z)
}

data class AabbObstacle(
    val minX: Float,
    val maxX: Float,
    val minZ: Float,
    val maxZ: Float
)

data class CircleObstacle(
    val cx: Float,
    val cz: Float,
    val radius: Float
)
