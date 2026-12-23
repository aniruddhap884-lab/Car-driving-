package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.example.camera.CameraMode
import com.example.camera.ChaseDistance
import com.example.controls.ControlsManager
import com.example.game.GameEngine
import com.example.game.GamePhase
import com.example.game.HudTelemetry
import com.example.save.SaveStore
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class DrivingViewModel(application: Application) : AndroidViewModel(application) {
    private val saveStore = SaveStore(application)
    val controls = ControlsManager()
    val engine = GameEngine(saveStore, controls)

    private val _telemetry = MutableStateFlow(engine.snapshotTelemetry())
    val telemetry: StateFlow<HudTelemetry> = _telemetry.asStateFlow()

    fun onTelemetryFromEngine(snapshot: HudTelemetry) {
        _telemetry.value = snapshot
    }

    fun startDriving() {
        engine.startDriving()
        _telemetry.value = engine.snapshotTelemetry()
    }

    fun togglePause() {
        engine.togglePause()
        _telemetry.value = engine.snapshotTelemetry()
    }

    fun setPaused(paused: Boolean) {
        engine.setPaused(paused)
        _telemetry.value = engine.snapshotTelemetry()
    }

    fun switchCameraMode() {
        engine.switchCameraMode()
        _telemetry.value = engine.snapshotTelemetry()
    }

    fun setCameraMode(mode: CameraMode) {
        engine.setCameraMode(mode)
        _telemetry.value = engine.snapshotTelemetry()
    }

    fun cycleChaseDistance() {
        engine.cycleChaseDistance()
        _telemetry.value = engine.snapshotTelemetry()
    }

    fun setChaseDistance(distance: ChaseDistance) {
        engine.setChaseDistance(distance)
        _telemetry.value = engine.snapshotTelemetry()
    }

    fun setGraphicsQuality(quality: com.example.world.GraphicsQuality) {
        engine.setGraphicsQuality(quality)
        _telemetry.value = engine.snapshotTelemetry()
    }

    fun selectMap(mapId: com.example.world.GameMapId) {
        engine.selectMap(mapId)
        _telemetry.value = engine.snapshotTelemetry()
    }

    fun resetNearest() {
        engine.requestResetNearest()
        if (engine.gamePhase == GamePhase.PAUSED) {
            engine.setPaused(false)
        }
    }

    fun resetToStart() {
        engine.requestResetToStart()
        engine.setPaused(false)
        _telemetry.value = engine.snapshotTelemetry()
    }
}
