package com.example

import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.game.ActiveLifeModal
import com.example.game.GamePhase
import com.example.ui.DrivingHud
import com.example.ui.DrivingViewModel
import com.example.ui.InventoryOverlay
import com.example.ui.PauseOverlay
import com.example.ui.ShopOverlay
import com.example.ui.TitleOverlay
import com.example.ui.theme.CityDriveTheme
import com.example.world.DrivingSurfaceView

class MainActivity : ComponentActivity() {
    private val viewModel: DrivingViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        hideSystemBars()

        setContent {
            CityDriveTheme {
                val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
                val lifecycleOwner = LocalLifecycleOwner.current

                // Handle Android Back button gracefully: close active modal first, else pause/resume
                BackHandler(enabled = telemetry.gamePhase != GamePhase.TITLE) {
                    if (telemetry.activeModal != null) {
                        viewModel.closeLifeModal()
                    } else {
                        viewModel.togglePause()
                    }
                }

                val surfaceViewRef = androidx.compose.runtime.remember {
                    arrayOfNulls<DrivingSurfaceView>(1)
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    // Full-bleed native OpenGL ES 2.0 3D driving view
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            DrivingSurfaceView(
                                context = ctx,
                                engine = viewModel.engine,
                                onTelemetryUpdate = { snapshot ->
                                    viewModel.onTelemetryFromEngine(snapshot)
                                }
                            ).also { surfaceViewRef[0] = it }
                        },
                        update = { sv ->
                            surfaceViewRef[0] = sv
                        }
                    )

                    // Forward Activity lifecycle to GLSurfaceView pause/resume safely
                    DisposableEffect(lifecycleOwner) {
                        val observer = LifecycleEventObserver { _, event ->
                            when (event) {
                                Lifecycle.Event.ON_PAUSE -> {
                                    viewModel.controls.clearAll()
                                    viewModel.onActivityPause()
                                    if (viewModel.engine.gamePhase == GamePhase.PLAYING) {
                                        viewModel.setPaused(true)
                                    }
                                    surfaceViewRef[0]?.onPause()
                                }
                                Lifecycle.Event.ON_RESUME -> {
                                    hideSystemBars()
                                    surfaceViewRef[0]?.onResume()
                                }
                                else -> Unit
                            }
                        }
                        lifecycleOwner.lifecycle.addObserver(observer)
                        onDispose {
                            lifecycleOwner.lifecycle.removeObserver(observer)
                        }
                    }

                    when (telemetry.gamePhase) {
                        GamePhase.TITLE -> {
                            TitleOverlay(
                                bestSpeedKmh = telemetry.bestSpeedKmh,
                                activeMap = telemetry.activeMap,
                                onSelectMap = { viewModel.selectMap(it) },
                                onDriveClick = { viewModel.startDriving() }
                            )
                        }
                        GamePhase.PLAYING -> {
                            DrivingHud(
                                telemetry = telemetry,
                                controls = viewModel.controls,
                                onPauseClick = { viewModel.setPaused(true) },
                                onSwitchCamera = { viewModel.switchCameraMode() },
                                onCycleDistance = { viewModel.cycleChaseDistance() },
                                onResetVehicle = { viewModel.resetNearest() },
                                onExitVehicle = { viewModel.exitVehicle() },
                                onOpenInventory = { viewModel.openInventory() },
                                onLeaveInterior = { viewModel.leaveInterior() },
                                onContextInteract = { viewModel.contextInteract() }
                            )
                            when (val modal = telemetry.activeModal) {
                                is ActiveLifeModal.Shop -> {
                                    ShopOverlay(
                                        placeId = modal.placeId,
                                        moneyInr = telemetry.moneyInr,
                                        inventory = telemetry.inventory,
                                        ownedOutfitIds = telemetry.ownedOutfitIds,
                                        equippedOutfitId = telemetry.equippedOutfitId,
                                        onBuyItem = { viewModel.buyItem(it) },
                                        onEquipOutfit = { viewModel.equipOutfit(it) },
                                        onClose = { viewModel.closeLifeModal() }
                                    )
                                }
                                ActiveLifeModal.Inventory -> {
                                    InventoryOverlay(
                                        startOnOutfitsTab = false,
                                        moneyInr = telemetry.moneyInr,
                                        energy = telemetry.energy,
                                        inventory = telemetry.inventory,
                                        ownedOutfitIds = telemetry.ownedOutfitIds,
                                        equippedOutfitId = telemetry.equippedOutfitId,
                                        onUseItem = { viewModel.useItem(it) },
                                        onEquipOutfit = { viewModel.equipOutfit(it) },
                                        onClose = { viewModel.closeLifeModal() }
                                    )
                                }
                                ActiveLifeModal.Wardrobe -> {
                                    InventoryOverlay(
                                        startOnOutfitsTab = true,
                                        moneyInr = telemetry.moneyInr,
                                        energy = telemetry.energy,
                                        inventory = telemetry.inventory,
                                        ownedOutfitIds = telemetry.ownedOutfitIds,
                                        equippedOutfitId = telemetry.equippedOutfitId,
                                        onUseItem = { viewModel.useItem(it) },
                                        onEquipOutfit = { viewModel.equipOutfit(it) },
                                        onClose = { viewModel.closeLifeModal() }
                                    )
                                }
                                null -> Unit
                            }
                        }
                        GamePhase.PAUSED -> {
                            DrivingHud(
                                telemetry = telemetry,
                                controls = viewModel.controls,
                                onPauseClick = { viewModel.setPaused(false) },
                                onSwitchCamera = { viewModel.switchCameraMode() },
                                onCycleDistance = { viewModel.cycleChaseDistance() },
                                onResetVehicle = { viewModel.resetNearest() },
                                onExitVehicle = { viewModel.exitVehicle() },
                                onOpenInventory = { viewModel.openInventory() },
                                onLeaveInterior = { viewModel.leaveInterior() },
                                onContextInteract = { viewModel.contextInteract() }
                            )
                            PauseOverlay(
                                cameraMode = telemetry.cameraMode,
                                chaseDistance = telemetry.chaseDistance,
                                graphicsQuality = telemetry.graphicsQuality,
                                activeMap = telemetry.activeMap,
                                trafficDensity = telemetry.trafficDensity,
                                audioSettings = telemetry.audioSettings,
                                cameraSensitivity = telemetry.cameraSensitivity,
                                onResume = { viewModel.setPaused(false) },
                                onResetToStart = { viewModel.resetToStart() },
                                onSelectCameraMode = { viewModel.setCameraMode(it) },
                                onSelectChaseDistance = { viewModel.setChaseDistance(it) },
                                onSelectGraphicsQuality = { viewModel.setGraphicsQuality(it) },
                                onSelectMap = { viewModel.selectMap(it) },
                                onSelectTrafficDensity = { viewModel.setTrafficDensity(it) },
                                onUpdateAudioSettings = { viewModel.setAudioSettings(it) },
                                onUpdateCameraSensitivity = { viewModel.setCameraSensitivity(it) }
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    // Hardware keyboard support (WASD / Arrow keys, Space brake, C camera, R reset, P/Esc pause)
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (event?.repeatCount == 0) {
            when (keyCode) {
                KeyEvent.KEYCODE_C -> {
                    viewModel.switchCameraMode()
                    return true
                }
                KeyEvent.KEYCODE_R -> {
                    viewModel.resetNearest()
                    return true
                }
                KeyEvent.KEYCODE_P, KeyEvent.KEYCODE_ESCAPE -> {
                    viewModel.togglePause()
                    return true
                }
                KeyEvent.KEYCODE_ENTER -> {
                    if (viewModel.engine.gamePhase == GamePhase.TITLE) {
                        viewModel.startDriving()
                        return true
                    }
                }
                KeyEvent.KEYCODE_E, KeyEvent.KEYCODE_F -> {
                    viewModel.controls.triggerInteract()
                    return true
                }
                KeyEvent.KEYCODE_SPACE -> {
                    if (viewModel.engine.controlMode != com.example.character.PlayerControlMode.IN_VEHICLE) {
                        viewModel.controls.triggerJump()
                    } else {
                        viewModel.controls.setKeyBrake(true)
                    }
                    return true
                }
            }
        }
        return when (keyCode) {
            KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_DPAD_LEFT -> {
                viewModel.controls.setKeySteerLeft(true); true
            }
            KeyEvent.KEYCODE_D, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                viewModel.controls.setKeySteerRight(true); true
            }
            KeyEvent.KEYCODE_W, KeyEvent.KEYCODE_DPAD_UP -> {
                viewModel.controls.setKeyThrottle(true); true
            }
            KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_DPAD_DOWN -> {
                viewModel.controls.setKeyReverse(true); true
            }
            KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_SHIFT_RIGHT -> {
                viewModel.controls.setKeyRun(true); true
            }
            KeyEvent.KEYCODE_SPACE -> {
                viewModel.controls.setKeyBrake(true); true
            }
            else -> super.onKeyDown(keyCode, event)
        }
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        return when (keyCode) {
            KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_DPAD_LEFT -> {
                viewModel.controls.setKeySteerLeft(false); true
            }
            KeyEvent.KEYCODE_D, KeyEvent.KEYCODE_DPAD_RIGHT -> {
                viewModel.controls.setKeySteerRight(false); true
            }
            KeyEvent.KEYCODE_W, KeyEvent.KEYCODE_DPAD_UP -> {
                viewModel.controls.setKeyThrottle(false); true
            }
            KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_DPAD_DOWN -> {
                viewModel.controls.setKeyReverse(false); true
            }
            KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_SHIFT_RIGHT -> {
                viewModel.controls.setKeyRun(false); true
            }
            KeyEvent.KEYCODE_SPACE -> {
                viewModel.controls.setKeyBrake(false); true
            }
            else -> super.onKeyUp(keyCode, event)
        }
    }

    private fun hideSystemBars() {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }
}
