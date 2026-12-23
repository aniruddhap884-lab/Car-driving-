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

    var trafficDensity: com.example.traffic.TrafficDensity
        get() {
            val raw = prefs.getString(KEY_TRAFFIC_DENSITY, com.example.traffic.TrafficDensity.MEDIUM.name)
            return runCatching {
                com.example.traffic.TrafficDensity.valueOf(raw ?: com.example.traffic.TrafficDensity.MEDIUM.name)
            }.getOrDefault(com.example.traffic.TrafficDensity.MEDIUM)
        }
        set(value) {
            prefs.edit().putString(KEY_TRAFFIC_DENSITY, value.name).apply()
        }

    var testTrackTrafficEnabled: Boolean
        get() = prefs.getBoolean(KEY_TEST_TRACK_TRAFFIC, false)
        set(value) {
            prefs.edit().putBoolean(KEY_TEST_TRACK_TRAFFIC, value).apply()
        }

    var cameraSensitivity: Float
        get() = prefs.getFloat(KEY_CAMERA_SENSITIVITY, 1.0f).coerceIn(0.4f, 2.2f)
        set(value) {
            prefs.edit().putFloat(KEY_CAMERA_SENSITIVITY, value.coerceIn(0.4f, 2.2f)).apply()
        }

    var audioSettings: com.example.traffic.AudioSettings
        get() = com.example.traffic.AudioSettings(
            muted = prefs.getBoolean(KEY_AUDIO_MUTED, false),
            masterVolume = prefs.getFloat(KEY_AUDIO_MASTER, 0.75f).coerceIn(0f, 1f),
            engineVolume = prefs.getFloat(KEY_AUDIO_ENGINE, 0.65f).coerceIn(0f, 1f),
            ambienceVolume = prefs.getFloat(KEY_AUDIO_AMBIENCE, 0.70f).coerceIn(0f, 1f)
        )
        set(value) {
            prefs.edit()
                .putBoolean(KEY_AUDIO_MUTED, value.muted)
                .putFloat(KEY_AUDIO_MASTER, value.masterVolume.coerceIn(0f, 1f))
                .putFloat(KEY_AUDIO_ENGINE, value.engineVolume.coerceIn(0f, 1f))
                .putFloat(KEY_AUDIO_AMBIENCE, value.ambienceVolume.coerceIn(0f, 1f))
                .apply()
        }

    var playerLifeJson: String
        get() = prefs.getString(KEY_PLAYER_LIFE_JSON, "") ?: ""
        set(value) {
            prefs.edit().putString(KEY_PLAYER_LIFE_JSON, value).apply()
        }

    fun saveLastVehiclePose(mapId: com.example.world.GameMapId, x: Float, z: Float, yaw: Float) {
        prefs.edit()
            .putBoolean(KEY_HAS_VEHICLE_POSE, true)
            .putString(KEY_VEHICLE_POSE_MAP, mapId.name)
            .putFloat(KEY_VEHICLE_POSE_X, x)
            .putFloat(KEY_VEHICLE_POSE_Z, z)
            .putFloat(KEY_VEHICLE_POSE_YAW, yaw)
            .apply()
    }

    fun loadLastVehiclePose(mapId: com.example.world.GameMapId): FloatArray? {
        if (!prefs.getBoolean(KEY_HAS_VEHICLE_POSE, false)) return null
        val savedMap = prefs.getString(KEY_VEHICLE_POSE_MAP, null) ?: return null
        if (savedMap != mapId.name) return null
        val x = prefs.getFloat(KEY_VEHICLE_POSE_X, Float.NaN)
        val z = prefs.getFloat(KEY_VEHICLE_POSE_Z, Float.NaN)
        val yaw = prefs.getFloat(KEY_VEHICLE_POSE_YAW, Float.NaN)
        if (!x.isFinite() || !z.isFinite() || !yaw.isFinite()) return null
        return floatArrayOf(x, z, yaw)
    }

    private companion object {
        const val PREFS_NAME = "city_drive_save_v1"
        const val KEY_BEST_SPEED = "best_speed_kmh"
        const val KEY_CAMERA_MODE = "camera_mode"
        const val KEY_CHASE_DIST = "chase_distance"
        const val KEY_GRAPHICS_QUALITY = "graphics_quality"
        const val KEY_SELECTED_MAP = "selected_map"
        const val KEY_TRAFFIC_DENSITY = "traffic_density"
        const val KEY_TEST_TRACK_TRAFFIC = "test_track_traffic_enabled"
        const val KEY_CAMERA_SENSITIVITY = "camera_sensitivity"
        const val KEY_AUDIO_MUTED = "audio_muted"
        const val KEY_AUDIO_MASTER = "audio_master_volume"
        const val KEY_AUDIO_ENGINE = "audio_engine_volume"
        const val KEY_AUDIO_AMBIENCE = "audio_ambience_volume"
        const val KEY_PLAYER_LIFE_JSON = "player_life_json"
        const val KEY_HAS_VEHICLE_POSE = "has_vehicle_pose"
        const val KEY_VEHICLE_POSE_MAP = "vehicle_pose_map"
        const val KEY_VEHICLE_POSE_X = "vehicle_pose_x"
        const val KEY_VEHICLE_POSE_Z = "vehicle_pose_z"
        const val KEY_VEHICLE_POSE_YAW = "vehicle_pose_yaw"
    }
}
