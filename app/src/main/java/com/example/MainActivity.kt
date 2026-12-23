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
import com.example.game.GamePhase
import com.example.ui.DrivingHud
import com.example.ui.DrivingViewModel
import com.example.ui.PauseOverlay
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

                // Handle Android Back button gracefully inside gameplay
                BackHandler(enabled = telemetry.gamePhase != GamePhase.TITLE) {
                    viewModel.togglePause()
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
                                onResetVehicle = { viewModel.resetNearest() }
                            )
                        }
                        GamePhase.PAUSED -> {
                            DrivingHud(
                                telemetry = telemetry,
                                controls = viewModel.controls,
                                onPauseClick = { viewModel.setPaused(false) },
                                onSwitchCamera = { viewModel.switchCameraMode() },
                                onCycleDistance = { viewModel.cycleChaseDistance() },
                                onResetVehicle = { viewModel.resetNearest() }
                            )
                            PauseOverlay(
                                cameraMode = telemetry.cameraMode,
                                chaseDistance = telemetry.chaseDistance,
                                graphicsQuality = telemetry.graphicsQuality,
                                activeMap = telemetry.activeMap,
                                onResume = { viewModel.setPaused(false) },
                                onResetToStart = { viewModel.resetToStart() },
                                onSelectCameraMode = { viewModel.setCameraMode(it) },
                                onSelectChaseDistance = { viewModel.setChaseDistance(it) },
                                onSelectGraphicsQuality = { viewModel.setGraphicsQuality(it) },
                                onSelectMap = { viewModel.selectMap(it) }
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
