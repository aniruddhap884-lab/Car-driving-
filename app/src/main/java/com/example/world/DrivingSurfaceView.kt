package com.example.world

import android.annotation.SuppressLint
import android.content.Context
import android.opengl.GLSurfaceView
import com.example.game.GameEngine
import com.example.game.HudTelemetry

@SuppressLint("ViewConstructor")
class DrivingSurfaceView(
    context: Context,
    engine: GameEngine,
    onTelemetryUpdate: (HudTelemetry) -> Unit
) : GLSurfaceView(context) {

    val renderer: CityDriveRenderer

    init {
        setEGLContextClientVersion(2)
        // Preserve EGL context across brief pauses for instant resume
        preserveEGLContextOnPause = true
        renderer = CityDriveRenderer(engine, onTelemetryUpdate)
        setRenderer(renderer)
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    override fun onDetachedFromWindow() {
        queueEvent { renderer.release() }
        super.onDetachedFromWindow()
    }
}
