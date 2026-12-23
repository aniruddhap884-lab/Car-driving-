package com.example.save

import android.content.Context
import com.example.camera.CameraMode
import com.example.camera.ChaseDistance

/**
 * Lightweight offline local progress store (SharedPreferences) persisting player
 * preferences and Phase 1 top speed record.
 */
class SaveStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var bestSpeedKmh: Int
        get() = prefs.getInt(KEY_BEST_SPEED, 0)
        set(value) {
            if (value > bestSpeedKmh) {
                prefs.edit().putInt(KEY_BEST_SPEED, value).apply()
            }
        }

    var cameraMode: CameraMode
        get() {
            val raw = prefs.getString(KEY_CAMERA_MODE, CameraMode.THIRD_PERSON.name)
            return runCatching { CameraMode.valueOf(raw ?: CameraMode.THIRD_PERSON.name) }
                .getOrDefault(CameraMode.THIRD_PERSON)
        }
        set(value) {
            prefs.edit().putString(KEY_CAMERA_MODE, value.name).apply()
        }

    var chaseDistance: ChaseDistance
        get() {
            val raw = prefs.getString(KEY_CHASE_DIST, ChaseDistance.MID.name)
            return runCatching { ChaseDistance.valueOf(raw ?: ChaseDistance.MID.name) }
                .getOrDefault(ChaseDistance.MID)
        }
        set(value) {
            prefs.edit().putString(KEY_CHASE_DIST, value.name).apply()
        }

    var graphicsQuality: com.example.world.GraphicsQuality
        get() {
            val raw = prefs.getString(KEY_GRAPHICS_QUALITY, com.example.world.GraphicsQuality.HIGH.name)
            return runCatching {
                com.example.world.GraphicsQuality.valueOf(raw ?: com.example.world.GraphicsQuality.HIGH.name)
            }.getOrDefault(com.example.world.GraphicsQuality.HIGH)
        }
        set(value) {
            prefs.edit().putString(KEY_GRAPHICS_QUALITY, value.name).apply()
        }

    var selectedMap: com.example.world.GameMapId
        get() {
            val raw = prefs.getString(KEY_SELECTED_MAP, com.example.world.GameMapId.TEST_TRACK.name)
            return runCatching {
                com.example.world.GameMapId.valueOf(raw ?: com.example.world.GameMapId.TEST_TRACK.name)
            }.getOrDefault(com.example.world.GameMapId.TEST_TRACK)
        }
        set(value) {
            prefs.edit().putString(KEY_SELECTED_MAP, value.name).apply()
        }

    private companion object {
        const val PREFS_NAME = "city_drive_save_v1"
        const val KEY_BEST_SPEED = "best_speed_kmh"
        const val KEY_CAMERA_MODE = "camera_mode"
        const val KEY_CHASE_DIST = "chase_distance"
        const val KEY_GRAPHICS_QUALITY = "graphics_quality"
        const val KEY_SELECTED_MAP = "selected_map"
    }
}
