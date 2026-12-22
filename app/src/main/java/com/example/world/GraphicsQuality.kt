package com.example.world

/**
 * Runtime Graphics Quality presets persisted via SaveStore.
 * Tuned for Android devices including MediaTek Dimensity 6300 (Mali-G57 MC2).
 */
enum class GraphicsQuality(
    val label: String,
    val useSpecularAndFresnel: Boolean,
    val useProjectedSunShadow: Boolean,
    val useHeadlightGlow: Boolean,
    val useAnisotropicFiltering: Boolean,
    val lodNearDistance: Float,
    val fogStart: Float,
    val fogEnd: Float
) {
    LOW(
        label = "LOW",
        useSpecularAndFresnel = false,
        useProjectedSunShadow = false,
        useHeadlightGlow = false,
        useAnisotropicFiltering = false,
        lodNearDistance = 72f,
        fogStart = 95f,
        fogEnd = 225f
    ),
    MEDIUM(
        label = "MED",
        useSpecularAndFresnel = true,
        useProjectedSunShadow = true,
        useHeadlightGlow = false,
        useAnisotropicFiltering = true,
        lodNearDistance = 115f,
        fogStart = 120f,
        fogEnd = 275f
    ),
    HIGH(
        label = "HIGH",
        useSpecularAndFresnel = true,
        useProjectedSunShadow = true,
        useHeadlightGlow = true,
        useAnisotropicFiltering = true,
        lodNearDistance = 175f,
        fogStart = 140f,
        fogEnd = 330f
    )
}
