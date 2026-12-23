package com.example.game

import com.example.camera.CameraController
import com.example.camera.CameraMode
import com.example.camera.ChaseDistance
import com.example.controls.ControlsManager
import com.example.physics.CollisionWorld
import com.example.physics.KolkataMapLayout
import com.example.physics.MapLayout
import com.example.physics.TestTrackLayout
import com.example.physics.VehiclePhysics
import com.example.save.SaveStore
import com.example.vehicle.VehicleCatalog
import com.example.vehicle.VehicleSpec
import com.example.vehicle.VehicleState
import com.example.world.GameMapId
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Core headless simulation coordinator uniting physics, vehicle state,
 * camera controller, controls, and save persistence.
 */
class GameEngine(
    private val saveStore: SaveStore,
    val controls: ControlsManager
) {
    val vehicleSpec: VehicleSpec = VehicleCatalog.DEFAULT_COMPACT_SUV
    val vehicleState = VehicleState()
    val cameraController = CameraController()
    private val collisionWorld = CollisionWorld()
    private val vehiclePhysics = VehiclePhysics(collisionWorld)

    @Volatile
    var gamePhase: GamePhase = GamePhase.TITLE
        private set

    @Volatile
    var cameraMode: CameraMode = saveStore.cameraMode
        private set

    @Volatile
    var chaseDistance: ChaseDistance = saveStore.chaseDistance
        private set

    @Volatile
    var graphicsQuality: com.example.world.GraphicsQuality = saveStore.graphicsQuality
        private set

    @Volatile
    var activeMap: GameMapId = saveStore.selectedMap
        private set

    @Volatile
    var activeMapLayout: MapLayout = layoutFor(activeMap)
        private set

    @Volatile
    private var bestSpeedKmh: Int = saveStore.bestSpeedKmh

    @Volatile
    private var pendingResetToStart: Boolean = false

    @Volatile
    private var pendingResetNearest: Boolean = false

    @Volatile
    private var pendingCameraSnap: Boolean = false

    private var physicsAccumulator = 0f
    private var lastFpsSampleTime = 0L
    private var frameCounter = 0
    private var currentFps = 60

    init {
        vehiclePhysics.activeMap = activeMapLayout
        vehicleState.reset(
            x = activeMapLayout.spawnX,
            z = activeMapLayout.spawnZ,
            newYaw = activeMapLayout.spawnYaw
        )
        cameraController.snapToVehicle(vehicleState, cameraMode, chaseDistance)
    }

    private fun layoutFor(mapId: GameMapId): MapLayout = when (mapId) {
        GameMapId.TEST_TRACK -> TestTrackLayout
        GameMapId.KOLKATA -> KolkataMapLayout
    }

    fun startDriving() {
        gamePhase = GamePhase.PLAYING
        pendingCameraSnap = true
    }

    fun setPaused(paused: Boolean) {
        if (gamePhase == GamePhase.TITLE) return
        gamePhase = if (paused) GamePhase.PAUSED else GamePhase.PLAYING
        if (paused) controls.clearAll()
    }

    fun togglePause() {
        when (gamePhase) {
            GamePhase.PLAYING -> setPaused(true)
            GamePhase.PAUSED -> setPaused(false)
            GamePhase.TITLE -> startDriving()
        }
    }

    fun switchCameraMode(): CameraMode {
        cameraMode = cameraMode.next()
        saveStore.cameraMode = cameraMode
        return cameraMode
    }

    fun setCameraMode(mode: CameraMode) {
        cameraMode = mode
        saveStore.cameraMode = mode
    }

    fun cycleChaseDistance(): ChaseDistance {
        chaseDistance = chaseDistance.next()
        saveStore.chaseDistance = chaseDistance
        return chaseDistance
    }

    fun setChaseDistance(distance: ChaseDistance) {
        chaseDistance = distance
        saveStore.chaseDistance = distance
    }

    fun setGraphicsQuality(quality: com.example.world.GraphicsQuality) {
        graphicsQuality = quality
        saveStore.graphicsQuality = quality
    }

    fun selectMap(mapId: GameMapId) {
        if (activeMap == mapId) return
        activeMap = mapId
        activeMapLayout = layoutFor(mapId)
        vehiclePhysics.activeMap = activeMapLayout
        saveStore.selectedMap = mapId
        physicsAccumulator = 0f
        controls.clearAll()
        vehicleState.reset(
            x = activeMapLayout.spawnX,
            z = activeMapLayout.spawnZ,
            newYaw = activeMapLayout.spawnYaw
        )
        pendingResetToStart = false
        pendingResetNearest = false
        pendingCameraSnap = true
        cameraController.snapToVehicle(vehicleState, cameraMode, chaseDistance)
    }

    fun requestResetNearest() {
        pendingResetNearest = true
    }

    fun requestResetToStart() {
        pendingResetToStart = true
    }

    /** Called every frame on the GL thread. */
    fun update(rawDt: Float, nowNanos: Long) {
        // Track FPS smoothly once every ~0.5s
        frameCounter++
        if (lastFpsSampleTime == 0L) lastFpsSampleTime = nowNanos
        val elapsedNanos = nowNanos - lastFpsSampleTime
        if (elapsedNanos >= 500_000_000L) {
            currentFps = ((frameCounter * 1_000_000_000L) / elapsedNanos).toInt().coerceIn(1, 120)
            frameCounter = 0
            lastFpsSampleTime = nowNanos
        }

        // Apply any queued reset commands safely on the simulation thread
        var justReset = false
        if (pendingResetToStart) {
            pendingResetToStart = false
            pendingResetNearest = false
            physicsAccumulator = 0f
            controls.clearAll()
            vehicleState.reset(
                x = activeMapLayout.spawnX,
                z = activeMapLayout.spawnZ,
                newYaw = activeMapLayout.spawnYaw
            )
            cameraController.snapToVehicle(vehicleState, cameraMode, chaseDistance)
            justReset = true
        } else if (pendingResetNearest) {
            pendingResetNearest = false
            physicsAccumulator = 0f
            controls.clearAll()
            val pt = activeMapLayout.nearestTrackPoint(vehicleState.position.x, vehicleState.position.z)
            vehicleState.reset(x = pt[0], z = pt[1], newYaw = pt[2])
            cameraController.snapToVehicle(vehicleState, cameraMode, chaseDistance)
            justReset = true
        }

        if (pendingCameraSnap) {
            pendingCameraSnap = false
            cameraController.snapToVehicle(vehicleState, cameraMode, chaseDistance)
        }

        val dt = min(rawDt, 0.05f).coerceAtLeast(0f)

        if (gamePhase == GamePhase.PLAYING && !justReset) {
            val input = controls.currentInput()
            physicsAccumulator += dt
            val fixedDt = 1f / 60f
            var steps = 0
            while (physicsAccumulator >= fixedDt && steps < 4) {
                vehiclePhysics.step(vehicleState, vehicleSpec, input, fixedDt)
                physicsAccumulator -= fixedDt
                steps++
            }
            val roundedSpeed = vehicleState.speedKmh.roundToInt()
            if (roundedSpeed > bestSpeedKmh) {
                bestSpeedKmh = roundedSpeed
                saveStore.bestSpeedKmh = roundedSpeed
            }
        }

        val isTitle = gamePhase == GamePhase.TITLE
        cameraController.update(
            vehicle = vehicleState,
            mode = cameraMode,
            chaseDistance = chaseDistance,
            isTitleScreen = isTitle,
            dt = if (gamePhase == GamePhase.PAUSED) 0f else dt
        )
    }

    fun snapshotTelemetry(): HudTelemetry {
        return HudTelemetry(
            speedKmh = vehicleState.speedKmh.roundToInt(),
            bestSpeedKmh = bestSpeedKmh,
            gearLabel = vehicleState.gearLabel,
            onRoad = vehicleState.onRoad,
            isBraking = vehicleState.isBraking,
            isReversing = vehicleState.isReversing,
            fps = currentFps,
            vehicleX = vehicleState.position.x,
            vehicleZ = vehicleState.position.z,
            vehicleYaw = vehicleState.yaw,
            cameraMode = cameraMode,
            chaseDistance = chaseDistance,
            graphicsQuality = graphicsQuality,
            activeMap = activeMap,
            gamePhase = gamePhase,
            collisionFlash = vehicleState.collisionFlash,
            input = controls.currentInput()
        )
    }
}
