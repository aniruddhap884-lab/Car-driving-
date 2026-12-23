package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import com.example.audio.CityAudioEngine
import com.example.camera.CameraMode
import com.example.camera.ChaseDistance
import com.example.controls.ControlsManager
import com.example.game.GameEngine
import com.example.game.GamePhase
import com.example.game.HudTelemetry
import com.example.save.SaveStore
import com.example.traffic.AudioSettings
import com.example.traffic.TrafficDensity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class DrivingViewModel(application: Application) : AndroidViewModel(application) {
    private val saveStore = SaveStore(application)
    val controls = ControlsManager()
    val engine = GameEngine(saveStore, controls)
    private val audioEngine = CityAudioEngine()

    private val _telemetry = MutableStateFlow(engine.snapshotTelemetry())
    val telemetry: StateFlow<HudTelemetry> = _telemetry.asStateFlow()

    fun onTelemetryFromEngine(snapshot: HudTelemetry) {
        _telemetry.value = snapshot
        audioEngine.updateState(
            isPlaying = snapshot.gamePhase == GamePhase.PLAYING,
            activeMap = snapshot.activeMap,
            speedKmh = snapshot.speedKmh,
            throttle = snapshot.input.throttle,
            settings = snapshot.audioSettings
        )
        audioEngine.triggerCue(engine.trafficSystem.pollAudioCue())
    }

    fun startDriving() {
        engine.startDriving()
        syncSnapshotAndAudio()
    }

    fun togglePause() {
        engine.togglePause()
        syncSnapshotAndAudio()
    }

    fun setPaused(paused: Boolean) {
        engine.setPaused(paused)
        syncSnapshotAndAudio()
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

    fun setTrafficDensity(density: TrafficDensity) {
        engine.setTrafficDensity(density)
        _telemetry.value = engine.snapshotTelemetry()
    }

    fun setAudioSettings(settings: AudioSettings) {
        engine.setAudioSettings(settings)
        syncSnapshotAndAudio()
    }

    fun setCameraSensitivity(sensitivity: Float) {
        engine.setCameraSensitivity(sensitivity)
        _telemetry.value = engine.snapshotTelemetry()
    }

    fun setOnFootExploreMode(enabled: Boolean) {
        engine.setOnFootExploreMode(enabled)
        syncSnapshotAndAudio()
    }

    fun exitVehicle() {
        engine.requestExitVehicle()
        syncSnapshotAndAudio()
    }

    fun contextInteract() {
        engine.requestContextInteract()
    }

    fun openInventory() {
        engine.openInventoryModal()
        _telemetry.value = engine.snapshotTelemetry()
    }

    fun closeLifeModal() {
        engine.closeLifeModal()
        _telemetry.value = engine.snapshotTelemetry()
    }

    fun leaveInterior() {
        engine.exitInterior()
        syncSnapshotAndAudio()
    }

    fun buyItem(itemId: String) {
        engine.buyShopItem(itemId)
        _telemetry.value = engine.snapshotTelemetry()
    }

    fun useItem(itemId: String) {
        engine.useInventoryItem(itemId)
        _telemetry.value = engine.snapshotTelemetry()
    }

    fun equipOutfit(outfitId: String) {
        engine.equipOutfit(outfitId)
        _telemetry.value = engine.snapshotTelemetry()
    }

    fun selectMap(mapId: com.example.world.GameMapId) {
        engine.selectMap(mapId)
        syncSnapshotAndAudio()
    }

    fun resetNearest() {
        engine.requestResetNearest()
        if (engine.gamePhase == GamePhase.PAUSED) {
            engine.setPaused(false)
        }
        syncSnapshotAndAudio()
    }

    fun resetToStart() {
        engine.requestResetToStart()
        engine.setPaused(false)
        syncSnapshotAndAudio()
    }

    fun onActivityPause() {
        engine.persistLifeState()
        audioEngine.onPause()
    }

    override fun onCleared() {
        audioEngine.release()
        super.onCleared()
    }

    private fun syncSnapshotAndAudio() {
        val snap = engine.snapshotTelemetry()
        _telemetry.value = snap
        audioEngine.updateState(
            isPlaying = snap.gamePhase == GamePhase.PLAYING,
            activeMap = snap.activeMap,
            speedKmh = snap.speedKmh,
            throttle = snap.input.throttle,
            settings = snap.audioSettings
        )
    }
}
