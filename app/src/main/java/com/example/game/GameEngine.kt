package com.example.game

import com.example.camera.CameraController
import com.example.camera.CameraMode
import com.example.camera.ChaseDistance
import com.example.character.ContextAction
import com.example.character.PlayerCharacterPhysics
import com.example.character.PlayerCharacterState
import com.example.character.PlayerControlMode
import com.example.controls.ControlsManager
import com.example.life.ActiveInteriorScene
import com.example.life.CityLifeCatalog
import com.example.life.InteriorSceneBuilder
import com.example.life.PlayerLifeManager
import com.example.life.PurchaseResult
import com.example.physics.CollisionResult
import com.example.physics.CollisionWorld
import com.example.physics.KolkataMapLayout
import com.example.physics.MapLayout
import com.example.physics.TestTrackLayout
import com.example.physics.VehiclePhysics
import com.example.save.SaveStore
import com.example.traffic.AmbientCityController
import com.example.traffic.AudioSettings
import com.example.traffic.TrafficDensity
import com.example.traffic.TrafficSimulation
import com.example.traffic.TrafficSystem
import com.example.traffic.TrafficVehicleType
import com.example.vehicle.VehicleCatalog
import com.example.vehicle.VehicleSpec
import com.example.vehicle.VehicleState
import com.example.world.GameMapId
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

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
    val playerCharacter = PlayerCharacterState()
    private val characterPhysics = PlayerCharacterPhysics()
    val cameraController = CameraController()
    private val collisionWorld = CollisionWorld()
    private val vehiclePhysics = VehiclePhysics(collisionWorld)
    private val trafficCollisionResult = CollisionResult()
    private val lookScratch = FloatArray(2)

    val trafficSystem: TrafficSystem = TrafficSimulation(saveStore.trafficDensity)
    val ambientCity = AmbientCityController()
    val lifeManager = PlayerLifeManager()

    @Volatile
    var gamePhase: GamePhase = GamePhase.TITLE
        private set

    @Volatile
    var controlMode: PlayerControlMode = PlayerControlMode.IN_VEHICLE
        private set

    @Volatile
    var activeInterior: ActiveInteriorScene? = null
        private set

    @Volatile
    var activeModal: ActiveLifeModal? = null
        private set

    @Volatile
    private var lifeBannerMessage: String? = null
    private var lifeBannerTimerSec: Float = 0f

    private var savedExteriorX: Float = 0f
    private var savedExteriorY: Float = 0f
    private var savedExteriorZ: Float = 0f
    private var savedExteriorYaw: Float = 0f

    @Volatile
    var cameraSensitivity: Float = saveStore.cameraSensitivity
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
    var audioSettings: AudioSettings = saveStore.audioSettings
        private set

    @Volatile
    private var bestSpeedKmh: Int = saveStore.bestSpeedKmh

    @Volatile
    private var pendingResetToStart: Boolean = false

    @Volatile
    private var pendingResetNearest: Boolean = false

    @Volatile
    private var pendingCameraSnap: Boolean = false

    @Volatile
    private var pendingExitVehicle: Boolean = false

    @Volatile
    var activeContextAction: ContextAction? = null
        private set

    private var physicsAccumulator = 0f
    private var lastFpsSampleTime = 0L
    private var frameCounter = 0
    private var currentFps = 60

    init {
        lifeManager.loadFromJson(saveStore.playerLifeJson)
        lifeManager.applyEquippedOutfit(playerCharacter)
        vehiclePhysics.activeMap = activeMapLayout
        val savedPose = saveStore.loadLastVehiclePose(activeMap)
        val initX: Float
        val initZ: Float
        val initYaw: Float
        if (savedPose != null && isSpotClearForHuman(savedPose[0], savedPose[1])) {
            initX = savedPose[0]
            initZ = savedPose[1]
            initYaw = savedPose[2]
        } else {
            initX = activeMapLayout.spawnX
            initZ = activeMapLayout.spawnZ
            initYaw = activeMapLayout.spawnYaw
        }
        vehicleState.reset(x = initX, z = initZ, newYaw = initYaw)
        playerCharacter.reset(
            x = initX - 2.1f,
            y = characterPhysics.groundHeightAt(initX - 2.1f, initZ, activeMapLayout),
            z = initZ,
            newYaw = initYaw
        )
        cameraController.snapToVehicle(vehicleState, cameraMode, chaseDistance)
        trafficSystem.activeMap = activeMap
        trafficSystem.testTrackTrafficEnabled = saveStore.testTrackTrafficEnabled
        trafficSystem.reset(vehicleState.position.x, vehicleState.position.z, vehicleState.yaw)
        ambientCity.reset(vehicleState.position.x, vehicleState.position.z, activeMap, trafficSystem.density)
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
        if (paused) {
            controls.clearAll()
            persistLifeState()
        }
    }

    fun togglePause() {
        if (activeModal != null) {
            closeLifeModal()
            return
        }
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

    fun setTrafficDensity(density: TrafficDensity) {
        trafficSystem.density = density
        saveStore.trafficDensity = density
    }

    fun setTestTrackTrafficEnabled(enabled: Boolean) {
        trafficSystem.testTrackTrafficEnabled = enabled
        saveStore.testTrackTrafficEnabled = enabled
        if (activeMap == GameMapId.TEST_TRACK) {
            trafficSystem.reset(vehicleState.position.x, vehicleState.position.z, vehicleState.yaw)
        }
    }

    fun setAudioSettings(settings: AudioSettings) {
        val clamped = AudioSettings(
            muted = settings.muted,
            masterVolume = settings.masterVolume.coerceIn(0f, 1f),
            engineVolume = settings.engineVolume.coerceIn(0f, 1f),
            ambienceVolume = settings.ambienceVolume.coerceIn(0f, 1f)
        )
        audioSettings = clamped
        saveStore.audioSettings = clamped
    }

    fun setCameraSensitivity(sensitivity: Float) {
        val clamped = sensitivity.coerceIn(0.4f, 2.2f)
        cameraSensitivity = clamped
        saveStore.cameraSensitivity = clamped
    }

    fun requestExitVehicle() {
        if (controlMode == PlayerControlMode.IN_VEHICLE && gamePhase == GamePhase.PLAYING) {
            pendingExitVehicle = true
        }
    }

    fun requestContextInteract() {
        controls.triggerInteract()
    }

    /** Direct mode toggle helper for tests & instant transitions. */
    fun setOnFootExploreMode(enabled: Boolean) {
        if (enabled && controlMode == PlayerControlMode.IN_VEHICLE) {
            exitVehicleNow()
        } else if (!enabled && controlMode != PlayerControlMode.IN_VEHICLE) {
            enterVehicleNow()
        }
    }

    /** Finds an obstacle-free standing spot beside the player's car (left -> right -> rear -> front). */
    fun findSafeExitSpot(): FloatArray {
        val cx = vehicleState.position.x
        val cz = vehicleState.position.z
        val yaw = vehicleState.yaw
        val rightX = cos(yaw)
        val rightZ = -sin(yaw)
        val fwdX = -sin(yaw)
        val fwdZ = -cos(yaw)

        val candidates = arrayOf(
            // Driver's left side
            cx - rightX * 2.15f to cz - rightZ * 2.15f,
            // Passenger right side
            cx + rightX * 2.15f to cz + rightZ * 2.15f,
            // Behind trunk
            cx - fwdX * 3.15f to cz - fwdZ * 3.15f,
            // Ahead of bumper
            cx + fwdX * 3.15f to cz + fwdZ * 3.15f,
            // Wider left/right fallbacks
            cx - rightX * 3.10f to cz - rightZ * 3.10f,
            cx + rightX * 3.10f to cz + rightZ * 3.10f
        )

        for ((tx, tz) in candidates) {
            if (isSpotClearForHuman(tx, tz)) {
                return floatArrayOf(tx, tz)
            }
        }
        return floatArrayOf(cx - rightX * 2.0f, cz - rightZ * 2.0f)
    }

    private fun isSpotClearForHuman(x: Float, z: Float): Boolean {
        val r = 0.45f
        return when (val map = activeMapLayout) {
            is KolkataMapLayout -> map.isPointClearOfObstacles(x, z, r)
            else -> abs(x) < map.worldHalfW - 2f && abs(z) < map.worldHalfH - 2f &&
                kotlin.math.hypot(x, z) > TestTrackLayout.ROUNDABOUT_ISLAND_RADIUS + r
        }
    }

    fun openInventoryModal() {
        if (gamePhase != GamePhase.PLAYING) return
        activeModal = ActiveLifeModal.Inventory
        controls.clearAll()
    }

    fun closeLifeModal() {
        activeModal = null
        controls.clearAll()
    }

    fun showLifeBanner(message: String) {
        lifeBannerMessage = message
        lifeBannerTimerSec = 2.6f
    }

    fun persistLifeState() {
        saveStore.playerLifeJson = lifeManager.toJson()
        saveStore.saveLastVehiclePose(activeMap, vehicleState.position.x, vehicleState.position.z, vehicleState.yaw)
    }

    fun buyShopItem(itemId: String): PurchaseResult {
        val result = lifeManager.buyItem(itemId)
        when (result) {
            is PurchaseResult.Success -> {
                if (result.item.category == com.example.life.ItemCategory.CLOTHING) {
                    lifeManager.applyEquippedOutfit(playerCharacter)
                    showLifeBanner("Equipped ${result.item.name}")
                } else {
                    showLifeBanner("Bought ${result.item.name}")
                }
                persistLifeState()
            }
            is PurchaseResult.InsufficientFunds -> {
                showLifeBanner("Need ₹${result.needed} more")
            }
            is PurchaseResult.AlreadyOwned -> {
                lifeManager.equipOutfit(result.item.id)
                lifeManager.applyEquippedOutfit(playerCharacter)
                showLifeBanner("Equipped ${result.item.name}")
                persistLifeState()
            }
            PurchaseResult.UnknownItem -> Unit
        }
        return result
    }

    fun useInventoryItem(itemId: String): Boolean {
        val used = lifeManager.useItem(itemId) ?: return false
        showLifeBanner("Used ${used.name} (+${used.energyRestore.toInt()} Energy)")
        persistLifeState()
        return true
    }

    fun equipOutfit(outfitId: String): Boolean {
        val equipped = lifeManager.equipOutfit(outfitId) ?: return false
        lifeManager.applyEquippedOutfit(playerCharacter)
        showLifeBanner("Wearing ${equipped.name}")
        persistLifeState()
        return true
    }

    /** Enters a Kolkata shop or player home interior, saving the exterior position. */
    fun enterPlace(placeId: String): Boolean {
        val place = CityLifeCatalog.placeById[placeId] ?: return false
        if (controlMode == PlayerControlMode.IN_INTERIOR) return false
        savedExteriorX = playerCharacter.position.x
        savedExteriorY = playerCharacter.position.y
        savedExteriorZ = playerCharacter.position.z
        savedExteriorYaw = playerCharacter.yaw

        val interior = InteriorSceneBuilder.build(place)
        activeInterior = interior
        activeModal = null
        controlMode = PlayerControlMode.IN_INTERIOR
        playerCharacter.reset(0f, 0f, place.roomHalfD - 1.55f, 0f)
        cameraController.alignFootYaw(0f)
        cameraController.snapToCharacter(playerCharacter)
        controls.clearAll()
        persistLifeState()
        updateContextAction()
        showLifeBanner(place.displayName)
        return true
    }

    /** Exits the active interior back onto the Kolkata sidewalk outside the doorway. */
    fun exitInterior() {
        if (controlMode != PlayerControlMode.IN_INTERIOR) return
        val place = activeInterior?.place
        activeInterior = null
        activeModal = null
        controlMode = PlayerControlMode.ON_FOOT
        val rx = if (place != null) savedExteriorX else activeMapLayout.spawnX - 2.1f
        val rz = if (place != null) savedExteriorZ else activeMapLayout.spawnZ
        val ry = characterPhysics.groundHeightAt(rx, rz, activeMapLayout)
        playerCharacter.reset(rx, ry, rz, savedExteriorYaw)
        cameraController.alignFootYaw(savedExteriorYaw)
        cameraController.snapToCharacter(playerCharacter)
        controls.clearAll()
        updateContextAction()
    }

    private fun exitVehicleNow() {
        // Bring vehicle to a safe parked stop
        vehicleState.velocity.set(0f, 0f, 0f)
        vehicleState.forwardSpeed = 0f
        vehicleState.speedKmh = 0f
        vehicleState.isBraking = false
        vehicleState.isReversing = false
        vehicleState.updateGearLabel()

        val spot = findSafeExitSpot()
        val sy = characterPhysics.groundHeightAt(spot[0], spot[1], activeMapLayout)
        playerCharacter.reset(spot[0], sy, spot[1], vehicleState.yaw)
        cameraController.alignFootYaw(vehicleState.yaw)
        controlMode = PlayerControlMode.ON_FOOT
        controls.clearAll()
        persistLifeState()
        updateContextAction()
    }

    private fun enterVehicleNow() {
        activeInterior = null
        activeModal = null
        controlMode = PlayerControlMode.IN_VEHICLE
        activeContextAction = null
        controls.clearAll()
        playerCharacter.position.set(vehicleState.position.x, vehicleState.position.y, vehicleState.position.z)
        playerCharacter.yaw = vehicleState.yaw
        cameraController.snapToVehicle(vehicleState, cameraMode, chaseDistance)
    }

    private fun updateContextAction() {
        when (controlMode) {
            PlayerControlMode.IN_VEHICLE -> {
                activeContextAction = null
            }
            PlayerControlMode.IN_INTERIOR -> {
                activeContextAction = activeInterior?.findNearestZone(
                    playerCharacter.position.x,
                    playerCharacter.position.z
                )
            }
            PlayerControlMode.ON_FOOT -> {
                val px = playerCharacter.position.x
                val pz = playerCharacter.position.z
                val carDx = px - vehicleState.position.x
                val carDz = pz - vehicleState.position.z
                val carDistSq = carDx * carDx + carDz * carDz
                var bestAction: ContextAction? = null
                var bestDistSq = Float.MAX_VALUE

                if (carDistSq <= ENTER_CAR_DIST * ENTER_CAR_DIST) {
                    bestAction = ContextAction.EnterVehicle
                    bestDistSq = carDistSq
                }

                if (activeMap == GameMapId.KOLKATA) {
                    val doorMaxSq = ENTER_DOOR_DIST * ENTER_DOOR_DIST
                    for (place in CityLifeCatalog.places) {
                        val dx = px - place.doorX
                        val dz = pz - place.doorZ
                        val dSq = dx * dx + dz * dz
                        if (dSq <= doorMaxSq && dSq < bestDistSq) {
                            bestDistSq = dSq
                            bestAction = ContextAction.EnterPlace(place.id, place.displayName)
                        }
                    }
                }
                activeContextAction = bestAction
            }
        }
    }

    private fun performContextInteract() {
        if (activeModal != null) return
        when (controlMode) {
            PlayerControlMode.IN_VEHICLE -> exitVehicleNow()
            PlayerControlMode.ON_FOOT -> {
                when (val action = activeContextAction) {
                    ContextAction.EnterVehicle -> enterVehicleNow()
                    is ContextAction.EnterPlace -> enterPlace(action.placeId)
                    else -> Unit
                }
            }
            PlayerControlMode.IN_INTERIOR -> {
                when (val action = activeContextAction) {
                    ContextAction.ExitPlace -> exitInterior()
                    is ContextAction.ShopShelf -> {
                        activeModal = ActiveLifeModal.Shop(action.placeId)
                        controls.clearAll()
                    }
                    ContextAction.HomeBed -> {
                        lifeManager.restAtHome()
                        persistLifeState()
                        showLifeBanner("Rested! Energy 100%")
                    }
                    ContextAction.HomeWardrobe -> {
                        activeModal = ActiveLifeModal.Wardrobe
                        controls.clearAll()
                    }
                    ContextAction.HomeFridge -> {
                        lifeManager.snackFromFridge()
                        persistLifeState()
                        showLifeBanner("Fresh snack! +35 Energy")
                    }
                    else -> Unit
                }
            }
        }
    }

    fun selectMap(mapId: GameMapId) {
        if (activeMap == mapId) return
        activeMap = mapId
        activeMapLayout = layoutFor(mapId)
        vehiclePhysics.activeMap = activeMapLayout
        saveStore.selectedMap = mapId
        physicsAccumulator = 0f
        controls.clearAll()
        activeInterior = null
        activeModal = null
        vehicleState.reset(
            x = activeMapLayout.spawnX,
            z = activeMapLayout.spawnZ,
            newYaw = activeMapLayout.spawnYaw
        )
        playerCharacter.reset(
            x = activeMapLayout.spawnX - 2.1f,
            y = characterPhysics.groundHeightAt(activeMapLayout.spawnX - 2.1f, activeMapLayout.spawnZ, activeMapLayout),
            z = activeMapLayout.spawnZ,
            newYaw = activeMapLayout.spawnYaw
        )
        controlMode = PlayerControlMode.IN_VEHICLE
        pendingResetToStart = false
        pendingResetNearest = false
        pendingCameraSnap = true
        cameraController.snapToVehicle(vehicleState, cameraMode, chaseDistance)
        trafficSystem.activeMap = mapId
        trafficSystem.reset(vehicleState.position.x, vehicleState.position.z, vehicleState.yaw)
        ambientCity.reset(vehicleState.position.x, vehicleState.position.z, mapId, trafficSystem.density)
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
            activeInterior = null
            activeModal = null
            controlMode = PlayerControlMode.IN_VEHICLE
            vehicleState.reset(
                x = activeMapLayout.spawnX,
                z = activeMapLayout.spawnZ,
                newYaw = activeMapLayout.spawnYaw
            )
            playerCharacter.reset(
                x = activeMapLayout.spawnX - 2.1f,
                y = characterPhysics.groundHeightAt(activeMapLayout.spawnX - 2.1f, activeMapLayout.spawnZ, activeMapLayout),
                z = activeMapLayout.spawnZ,
                newYaw = activeMapLayout.spawnYaw
            )
            cameraController.snapToVehicle(vehicleState, cameraMode, chaseDistance)
            trafficSystem.reset(vehicleState.position.x, vehicleState.position.z, vehicleState.yaw)
            ambientCity.reset(vehicleState.position.x, vehicleState.position.z, activeMap, trafficSystem.density)
            justReset = true
        } else if (pendingResetNearest) {
            pendingResetNearest = false
            physicsAccumulator = 0f
            controls.clearAll()
            if (controlMode == PlayerControlMode.IN_INTERIOR) {
                exitInterior()
            } else {
                val focusX = if (controlMode == PlayerControlMode.IN_VEHICLE) vehicleState.position.x else playerCharacter.position.x
                val focusZ = if (controlMode == PlayerControlMode.IN_VEHICLE) vehicleState.position.z else playerCharacter.position.z
                val pt = activeMapLayout.nearestTrackPoint(focusX, focusZ)
                if (controlMode == PlayerControlMode.IN_VEHICLE) {
                    vehicleState.reset(x = pt[0], z = pt[1], newYaw = pt[2])
                    cameraController.snapToVehicle(vehicleState, cameraMode, chaseDistance)
                } else {
                    val fy = characterPhysics.groundHeightAt(pt[0], pt[1], activeMapLayout)
                    playerCharacter.reset(x = pt[0], y = fy, z = pt[1], newYaw = pt[2])
                    cameraController.snapToCharacter(playerCharacter)
                }
                trafficSystem.reset(focusX, focusZ, pt[2])
                ambientCity.reset(focusX, focusZ, activeMap, trafficSystem.density)
            }
            justReset = true
        }

        if (pendingCameraSnap) {
            pendingCameraSnap = false
            if (controlMode == PlayerControlMode.IN_VEHICLE) {
                cameraController.snapToVehicle(vehicleState, cameraMode, chaseDistance)
            } else {
                cameraController.snapToCharacter(playerCharacter)
            }
        }

        val dt = min(rawDt, 0.05f).coerceAtLeast(0f)

        if (lifeBannerTimerSec > 0f) {
            lifeBannerTimerSec -= dt
            if (lifeBannerTimerSec <= 0f) {
                lifeBannerMessage = null
                lifeBannerTimerSec = 0f
            }
        }

        if (gamePhase == GamePhase.PLAYING && !justReset && activeModal == null) {
            if (pendingExitVehicle) {
                pendingExitVehicle = false
                if (controlMode == PlayerControlMode.IN_VEHICLE) {
                    exitVehicleNow()
                }
            }
            if (controls.consumeInteract()) {
                performContextInteract()
            }

            val input = controls.currentInput()
            if (controlMode != PlayerControlMode.IN_VEHICLE) {
                controls.consumeCameraLookDeltas(lookScratch)
                if (lookScratch[0] != 0f || lookScratch[1] != 0f) {
                    cameraController.applyLookInput(lookScratch[0], lookScratch[1], cameraSensitivity)
                }
            }
            var jumpReq = if (controlMode != PlayerControlMode.IN_VEHICLE) controls.consumeJump() else false

            physicsAccumulator += dt
            val fixedDt = 1f / 60f
            var steps = 0
            while (physicsAccumulator >= fixedDt && steps < 4) {
                when (controlMode) {
                    PlayerControlMode.IN_VEHICLE -> {
                        vehiclePhysics.step(vehicleState, vehicleSpec, input, fixedDt)
                        trafficSystem.resolvePlayerCollisions(
                            pos = vehicleState.position,
                            vel = vehicleState.velocity,
                            playerRadius = vehicleSpec.collisionRadius,
                            result = trafficCollisionResult
                        )
                        if (trafficCollisionResult.collided) {
                            vehicleState.collisionFlash = min(
                                1f,
                                max(vehicleState.collisionFlash, (trafficCollisionResult.impactSpeed / 11f).coerceIn(0.28f, 1f))
                            )
                            val nFwdX = -sin(vehicleState.yaw)
                            val nFwdZ = -cos(vehicleState.yaw)
                            vehicleState.forwardSpeed = vehicleState.velocity.x * nFwdX + vehicleState.velocity.z * nFwdZ
                            vehicleState.speedKmh = abs(vehicleState.forwardSpeed) * 3.6f
                            vehicleState.updateGearLabel()
                        }
                        playerCharacter.position.set(vehicleState.position.x, vehicleState.position.y, vehicleState.position.z)
                        playerCharacter.yaw = vehicleState.yaw
                    }
                    PlayerControlMode.ON_FOOT -> {
                        vehicleState.velocity.x *= 0.90f
                        vehicleState.velocity.z *= 0.90f
                        vehicleState.forwardSpeed *= 0.90f
                        vehicleState.speedKmh = abs(vehicleState.forwardSpeed) * 3.6f
                        vehicleState.isBraking = false
                        vehicleState.isReversing = false

                        characterPhysics.step(
                            state = playerCharacter,
                            moveX = input.moveX,
                            moveY = input.moveY,
                            wantRun = input.runActive,
                            wantJump = jumpReq,
                            cameraYawRad = cameraController.footYaw,
                            activeMap = activeMapLayout,
                            trafficSystem = trafficSystem,
                            parkedCarPos = vehicleState.position,
                            parkedCarYaw = vehicleState.yaw,
                            dt = fixedDt
                        )
                        if (playerCharacter.isRunning) {
                            lifeManager.drainEnergyForSprint(fixedDt)
                        }
                        jumpReq = false
                    }
                    PlayerControlMode.IN_INTERIOR -> {
                        val interior = activeInterior
                        if (interior != null) {
                            characterPhysics.step(
                                state = playerCharacter,
                                moveX = input.moveX,
                                moveY = input.moveY,
                                wantRun = input.runActive,
                                wantJump = jumpReq,
                                cameraYawRad = cameraController.footYaw,
                                activeMap = interior,
                                trafficSystem = null,
                                parkedCarPos = null,
                                parkedCarYaw = 0f,
                                dt = fixedDt
                            )
                            if (playerCharacter.isRunning) {
                                lifeManager.drainEnergyForSprint(fixedDt)
                            }
                        }
                        jumpReq = false
                    }
                }
                physicsAccumulator -= fixedDt
                steps++
            }
            if (controlMode == PlayerControlMode.IN_VEHICLE) {
                val roundedSpeed = vehicleState.speedKmh.roundToInt()
                if (roundedSpeed > bestSpeedKmh) {
                    bestSpeedKmh = roundedSpeed
                    saveStore.bestSpeedKmh = roundedSpeed
                }
            }
            updateContextAction()
        }

        val simFocusX = if (controlMode == PlayerControlMode.IN_VEHICLE) vehicleState.position.x else playerCharacter.position.x
        val simFocusZ = if (controlMode == PlayerControlMode.IN_VEHICLE) vehicleState.position.z else playerCharacter.position.z
        val simFocusYaw = if (controlMode == PlayerControlMode.IN_VEHICLE) vehicleState.yaw else playerCharacter.yaw

        // Freeze exterior traffic/pedestrians while paused or inside a shop/home interior
        if (gamePhase != GamePhase.PAUSED && controlMode != PlayerControlMode.IN_INTERIOR) {
            trafficSystem.update(
                dt = dt,
                playerX = simFocusX,
                playerZ = simFocusZ,
                playerYaw = simFocusYaw,
                playerSpeedMs = if (controlMode == PlayerControlMode.IN_VEHICLE) vehicleState.forwardSpeed else 0f
            )
            ambientCity.update(
                dt = dt,
                playerX = simFocusX,
                playerZ = simFocusZ,
                activeMap = activeMap,
                density = trafficSystem.density
            )
        }

        val isTitle = gamePhase == GamePhase.TITLE
        val camDt = if (gamePhase == GamePhase.PAUSED || activeModal != null) 0f else dt
        if (controlMode == PlayerControlMode.IN_VEHICLE || isTitle) {
            cameraController.update(
                vehicle = vehicleState,
                mode = cameraMode,
                chaseDistance = chaseDistance,
                isTitleScreen = isTitle,
                dt = camDt
            )
        } else {
            val interior = activeInterior
            cameraController.updateOnFoot(
                character = playerCharacter,
                mapLayout = interior ?: activeMapLayout,
                isInterior = controlMode == PlayerControlMode.IN_INTERIOR,
                interiorHalfW = interior?.place?.roomHalfW ?: 7f,
                interiorHalfD = interior?.place?.roomHalfD ?: 7f,
                dt = camDt
            )
        }
    }

    fun snapshotTelemetry(): HudTelemetry {
        val active = trafficSystem.activeVehicles()
        val px = if (controlMode == PlayerControlMode.IN_VEHICLE) vehicleState.position.x else playerCharacter.position.x
        val pz = if (controlMode == PlayerControlMode.IN_VEHICLE) vehicleState.position.z else playerCharacter.position.z
        val radarMaxSq = 360f * 360f
        val dots = if (active.isEmpty()) {
            emptyList()
        } else {
            val out = ArrayList<MiniMapTrafficDot>(active.size.coerceAtMost(32))
            for (i in active.indices) {
                val tv = active[i]
                val dx = tv.x - px
                val dz = tv.z - pz
                if (dx * dx + dz * dz <= radarMaxSq) {
                    out.add(
                        MiniMapTrafficDot(
                            x = tv.x,
                            z = tv.z,
                            isTaxi = tv.type == TrafficVehicleType.TAXI,
                            isTransit = tv.type == TrafficVehicleType.BUS || tv.type == TrafficVehicleType.TRAM
                        )
                    )
                }
            }
            out
        }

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
            playerX = playerCharacter.position.x,
            playerZ = playerCharacter.position.z,
            playerYaw = playerCharacter.yaw,
            controlMode = controlMode,
            activeInteriorPlaceId = activeInterior?.place?.id,
            activeModal = activeModal,
            contextAction = activeContextAction,
            moneyInr = lifeManager.moneyInr,
            energy = lifeManager.energy,
            inventory = lifeManager.inventorySnapshot(),
            ownedOutfitIds = lifeManager.ownedOutfitIdsSnapshot(),
            equippedOutfitId = lifeManager.equippedOutfitId,
            lifeBannerMessage = lifeBannerMessage,
            isRunning = playerCharacter.isRunning,
            cameraSensitivity = cameraSensitivity,
            cameraMode = cameraMode,
            chaseDistance = chaseDistance,
            graphicsQuality = graphicsQuality,
            activeMap = activeMap,
            gamePhase = gamePhase,
            collisionFlash = vehicleState.collisionFlash,
            input = controls.currentInput(),
            trafficDensity = trafficSystem.density,
            testTrackTrafficEnabled = trafficSystem.testTrackTrafficEnabled,
            audioSettings = audioSettings,
            trafficDots = dots,
            activeTrafficCount = active.size
        )
    }

    companion object {
        const val ENTER_CAR_DIST = 4.4f
        const val ENTER_DOOR_DIST = 2.65f
    }
}
