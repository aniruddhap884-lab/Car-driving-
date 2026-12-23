package com.example.world

/**
 * Playable maps available in CITY DRIVE.
 * Phase 1 TEST_TRACK is fully preserved alongside the Phase 2 KOLKATA city district.
 */
enum class GameMapId(val label: String) {
    TEST_TRACK("TEST TRACK"),
    KOLKATA("KOLKATA");

    fun next(): GameMapId = when (this) {
        TEST_TRACK -> KOLKATA
        KOLKATA -> TEST_TRACK
    }
}
