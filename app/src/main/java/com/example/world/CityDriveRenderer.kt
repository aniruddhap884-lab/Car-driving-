package com.example.world

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.example.game.GameEngine
import com.example.game.HudTelemetry
import com.example.vehicle.CarMeshBuilder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.hypot

/**
 * Enhanced OpenGL ES 2.0 renderer for CITY DRIVE Phase 1.
 * - Procedural mipmapped textures (asphalt, grass, sidewalk pavers, soft shadow, headlight beam)
 * - View frustum culling + distance-based LOD across spatial quadrant chunks
 * - Baked vertex AO + soft feathered ground shadows + directional sun shadow
 * - Clearcoat metallic paint (Blinn-Phong + Fresnel), translucent tinted glass over cabin interior,
 *   projector LED headlights, C-shaped brake lights, reverse lights, and 5-twin-spoke wheels
 * - Zero heavy bloom or multi-pass post-processing (Dimensity 6300 / 60 FPS friendly)
 */
class CityDriveRenderer(
    private val engine: GameEngine,
    private val onTelemetryUpdate: (HudTelemetry) -> Unit
) : GLSurfaceView.Renderer {

    private val litShader = LitShaderProgram()
    private val skyShadowShader = SkyShadowShaderProgram()
    private val textures = ProceduralTextures()
    private val frustum = ViewFrustum()

    private var worldMeshes: TestRoadBuilder.WorldMeshes? = null
    private var loadedMapId: GameMapId? = null
    private var carMeshes: CarMeshBuilder.VehicleMeshes? = null
    private var appliedQuality: GraphicsQuality? = null

    private val projectionMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private val carBaseMatrix = FloatArray(16)

    private var lastFrameNanos = 0L
    private var lastHudEmitNanos = 0L
    private var assetsReady = false
    private var firstClearDone = false

    // Warm soft sunset-peach atmospheric horizon palette
    private val fogR = 0.96f
    private val fogG = 0.86f
    private val fogB = 0.76f

    private val fogSunR = 1.0f
    private val fogSunG = 0.86f
    private val fogSunB = 0.67f

    // Warm golden late-afternoon / sunset directional sun matching sky dome
    private val sunDirX = 0.56f
    private val sunDirY = 0.58f
    private val sunDirZ = 0.42f

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(fogR, fogG, fogB, 1f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glDepthFunc(GLES20.GL_LEQUAL)
        GLES20.glDisable(GLES20.GL_CULL_FACE) // Safe for thin curbs, foliage & sky dome interior

        // Reset flags so first frame swaps immediately and unblocks SurfaceSyncGroup well under 1000ms
        assetsReady = false
        firstClearDone = false
        appliedQuality = engine.graphicsQuality
        lastFrameNanos = System.nanoTime()
        lastHudEmitNanos = 0L
    }

    private fun ensureAssetsLoaded() {
        if (assetsReady) return
        val q = engine.graphicsQuality
        appliedQuality = q
        litShader.compile()
        skyShadowShader.compile()
        textures.generate(useAnisotropic = q.useAnisotropicFiltering)
        loadMapMeshes(engine.activeMap)
        carMeshes = CarMeshBuilder.build(engine.vehicleSpec).also { it.upload() }
        assetsReady = true
        lastFrameNanos = System.nanoTime()
    }

    private fun loadMapMeshes(mapId: GameMapId) {
        if (loadedMapId == mapId && worldMeshes != null) return
        worldMeshes?.release()
        worldMeshes = when (mapId) {
            GameMapId.TEST_TRACK -> TestRoadBuilder.build()
            GameMapId.KOLKATA -> {
                textures.ensureKolkataSignAtlas()
                KolkataCityBuilder.build()
            }
        }.also { it.upload() }
        loadedMapId = mapId
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        val aspect = width.toFloat() / height.coerceAtLeast(1).toFloat()
        Matrix.perspectiveM(projectionMatrix, 0, 56f, aspect, 0.35f, 400f)
    }

    override fun onDrawFrame(gl: GL10?) {
        // Frame 0: swap a clean golden sky frame immediately so Android SurfaceSyncGroup never times out
        if (!firstClearDone) {
            firstClearDone = true
            GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
            return
        }
        ensureAssetsLoaded()

        val now = System.nanoTime()
        val dt = if (lastFrameNanos == 0L) 1f / 60f else (now - lastFrameNanos) / 1_000_000_000f
        lastFrameNanos = now

        engine.update(dt, now)

        val quality = engine.graphicsQuality
        if (quality != appliedQuality) {
            appliedQuality = quality
            textures.applyFilterQuality(quality.useAnisotropicFiltering)
        }
        val desiredMap = engine.activeMap
        if (desiredMap != loadedMapId) {
            loadMapMeshes(desiredMap)
        }

        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        val cam = engine.cameraController
        Matrix.setLookAtM(
            viewMatrix, 0,
            cam.position.x, cam.position.y, cam.position.z,
            cam.lookTarget.x, cam.lookTarget.y, cam.lookTarget.z,
            cam.up.x, cam.up.y, cam.up.z
        )
        Matrix.multiplyMM(vpMatrix, 0, projectionMatrix, 0, viewMatrix, 0)
        frustum.extract(vpMatrix)

        val world = worldMeshes ?: return
        val car = carMeshes ?: return
        val v = engine.vehicleState
        val spec = engine.vehicleSpec

        // ============================================================
        // 1. SKY DOME + RADIANT SUN DISK
        // ============================================================
        skyShadowShader.use()
        GLES20.glDepthMask(false)
        GLES20.glUniform1f(skyShadowShader.uUseTexture, 0f)
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, cam.position.x, -4f, cam.position.z)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(skyShadowShader.uMvpMatrix, 1, false, mvpMatrix, 0)
        GLES20.glUniform1f(skyShadowShader.uAlpha, 1f)
        world.skyDome.draw(skyShadowShader.aPosition, skyShadowShader.aNormal, skyShadowShader.aColor, skyShadowShader.aUv)
        GLES20.glDepthMask(true)

        // ============================================================
        // 2. LIT ENVIRONMENT (Textured Grass, Asphalt, Pavers, Curbs, LOD Chunks)
        // ============================================================
        litShader.use()
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glUniform1i(litShader.uTexture, 0)
        GLES20.glUniform3f(litShader.uLightDir, sunDirX, sunDirY, sunDirZ)
        GLES20.glUniform3f(litShader.uCameraPos, cam.position.x, cam.position.y, cam.position.z)
        GLES20.glUniform3f(litShader.uFogColor, fogR, fogG, fogB)
        GLES20.glUniform3f(litShader.uFogSunColor, fogSunR, fogSunG, fogSunB)
        GLES20.glUniform1f(litShader.uFogStart, quality.fogStart)
        GLES20.glUniform1f(litShader.uFogEnd, quality.fogEnd)
        GLES20.glUniform3f(litShader.uColorTint, 1f, 1f, 1f)
        GLES20.glUniform1f(litShader.uEmissiveBoost, 0f)
        GLES20.glUniform1f(litShader.uAlpha, 1f)

        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(litShader.uModelMatrix, 1, false, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(litShader.uMvpMatrix, 1, false, mvpMatrix, 0)

        // Textured sunlit grass (purely matte)
        bindTexture(textures.grassTexId)
        setMaterial(specStrength = 0f, shininess = 8f, fresnel = 0f)
        world.grassMesh.draw(litShader.aPosition, litShader.aNormal, litShader.aColor, litShader.aUv, litShader.aAo)

        // Textured asphalt road (subtle warm satin sun sheen)
        bindTexture(textures.asphaltTexId)
        setMaterial(
            specStrength = if (quality.useSpecularAndFresnel) 0.14f else 0f,
            shininess = 20f,
            fresnel = 0f
        )
        world.asphaltMesh.draw(litShader.aPosition, litShader.aNormal, litShader.aColor, litShader.aUv, litShader.aAo)

        // Interlocking paver sidewalks
        bindTexture(textures.sidewalkTexId)
        setMaterial(
            specStrength = if (quality.useSpecularAndFresnel) 0.05f else 0f,
            shininess = 12f,
            fresnel = 0f
        )
        world.sidewalkMesh.draw(litShader.aPosition, litShader.aNormal, litShader.aColor, litShader.aUv, litShader.aAo)

        // Curbs, markings, arrows, zebra crossings (white texture)
        bindTexture(textures.whiteTexId)
        setMaterial(
            specStrength = if (quality.useSpecularAndFresnel) 0.08f else 0f,
            shininess = 16f,
            fresnel = 0f
        )
        world.markingsAndCurbs.draw(litShader.aPosition, litShader.aNormal, litShader.aColor, litShader.aUv, litShader.aAo)

        // Frustum-culled spatial chunks with distance-based LOD selection
        setMaterial(
            specStrength = if (quality.useSpecularAndFresnel) 0.12f else 0f,
            shininess = 18f,
            fresnel = 0f
        )
        val nearChunks = world.nearChunks
        val farChunks = world.farLodChunks
        val lodDist = quality.lodNearDistance
        for (i in nearChunks.indices) {
            val chunk = nearChunks[i]
            if (!frustum.isSphereVisible(chunk.centerX, chunk.centerY, chunk.centerZ, chunk.radius)) {
                continue
            }
            val dist = hypot(cam.position.x - chunk.centerX, cam.position.z - chunk.centerZ)
            val meshToDraw = if (i < farChunks.size && dist > lodDist) {
                farChunks[i].mesh
            } else {
                chunk.mesh
            }
            meshToDraw.draw(litShader.aPosition, litShader.aNormal, litShader.aColor, litShader.aUv, litShader.aAo)
        }

        // Distant Indian urban skyline, Aravalli hills, or Howrah Bridge
        setMaterial(specStrength = 0f, shininess = 8f, fresnel = 0f)
        world.skylineAndHills.draw(litShader.aPosition, litShader.aNormal, litShader.aColor, litShader.aUv, litShader.aAo)

        // Optional reflective water (Hooghly River & Victoria Memorial reflecting pool)
        world.waterMesh?.let { water ->
            bindTexture(textures.whiteTexId)
            setMaterial(
                specStrength = if (quality.useSpecularAndFresnel) 0.55f else 0.12f,
                shininess = 46f,
                fresnel = if (quality.useSpecularAndFresnel) 0.45f else 0.08f
            )
            water.draw(litShader.aPosition, litShader.aNormal, litShader.aColor, litShader.aUv, litShader.aAo)
        }

        // Optional textured Bengali/English Kolkata street & shop signboards
        world.signageMesh?.let { signs ->
            val texId = textures.ensureKolkataSignAtlas()
            bindTexture(texId)
            setMaterial(specStrength = 0f, shininess = 8f, fresnel = 0f)
            GLES20.glUniform1f(litShader.uEmissiveBoost, 0.16f)
            signs.draw(litShader.aPosition, litShader.aNormal, litShader.aColor, litShader.aUv, litShader.aAo)
            GLES20.glUniform1f(litShader.uEmissiveBoost, 0f)
        }

        // ============================================================
        // 3. SOFT FEATHERED SHADOWS (World trees/arch/monument + Car contact + Sun shadow)
        // ============================================================
        skyShadowShader.use()
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glDepthMask(false)
        GLES20.glUniform1f(skyShadowShader.uUseTexture, 1f)
        bindTexture(textures.softShadowTexId)
        GLES20.glUniform1i(skyShadowShader.uTexture, 0)

        // World ground contact shadows (trees, monument, arch, buildings)
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(skyShadowShader.uMvpMatrix, 1, false, mvpMatrix, 0)
        GLES20.glUniform1f(skyShadowShader.uAlpha, 0.30f)
        world.groundShadows.draw(skyShadowShader.aPosition, skyShadowShader.aNormal, skyShadowShader.aColor, skyShadowShader.aUv)

        // Sun-offset soft projected car shadow (gentle sunset elongation)
        if (quality.useProjectedSunShadow) {
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, v.position.x - sunDirX * 1.35f, v.position.y, v.position.z - sunDirZ * 1.35f)
            Matrix.rotateM(modelMatrix, 0, Math.toDegrees(v.yaw.toDouble()).toFloat(), 0f, 1f, 0f)
            Matrix.scaleM(modelMatrix, 0, 1.14f, 1f, 1.08f)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            GLES20.glUniformMatrix4fv(skyShadowShader.uMvpMatrix, 1, false, mvpMatrix, 0)
            GLES20.glUniform1f(skyShadowShader.uAlpha, 0.25f)
            car.contactShadow.draw(skyShadowShader.aPosition, skyShadowShader.aNormal, skyShadowShader.aColor, skyShadowShader.aUv)
        }

        // Tight grounded contact AO shadow directly beneath the Breeze S4 chassis
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, v.position.x, v.position.y, v.position.z)
        Matrix.rotateM(modelMatrix, 0, Math.toDegrees(v.yaw.toDouble()).toFloat(), 0f, 1f, 0f)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(skyShadowShader.uMvpMatrix, 1, false, mvpMatrix, 0)
        GLES20.glUniform1f(skyShadowShader.uAlpha, 0.50f)
        car.contactShadow.draw(skyShadowShader.aPosition, skyShadowShader.aNormal, skyShadowShader.aColor, skyShadowShader.aUv)

        // Subtle warm headlight ground projection cones (HIGH quality)
        if (quality.useHeadlightGlow) {
            GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE)
            bindTexture(textures.lightBeamTexId)
            GLES20.glUniform1f(skyShadowShader.uAlpha, 0.16f)
            car.headlightBeam.draw(skyShadowShader.aPosition, skyShadowShader.aNormal, skyShadowShader.aColor, skyShadowShader.aUv)
        }

        GLES20.glDepthMask(true)
        GLES20.glDisable(GLES20.GL_BLEND)

        // ============================================================
        // 4. BREEZE S4 VEHICLE (Soft glossy clearcoat, trim, cabin, LEDs, glass, wheels)
        // ============================================================
        litShader.use()
        bindTexture(textures.whiteTexId)
        Matrix.setIdentityM(carBaseMatrix, 0)
        Matrix.translateM(carBaseMatrix, 0, v.position.x, v.position.y, v.position.z)
        Matrix.rotateM(carBaseMatrix, 0, Math.toDegrees(v.yaw.toDouble()).toFloat(), 0f, 1f, 0f)

        System.arraycopy(carBaseMatrix, 0, modelMatrix, 0, 16)
        Matrix.rotateM(modelMatrix, 0, Math.toDegrees(v.bodyPitchRad.toDouble()).toFloat(), 1f, 0f, 0f)
        Matrix.rotateM(modelMatrix, 0, Math.toDegrees(v.bodyRollRad.toDouble()).toFloat(), 0f, 0f, 1f)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)

        GLES20.glUniformMatrix4fv(litShader.uModelMatrix, 1, false, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(litShader.uMvpMatrix, 1, false, mvpMatrix, 0)

        val flash = v.collisionFlash
        GLES20.glUniform3f(litShader.uColorTint, 1f, 1f - flash * 0.22f, 1f - flash * 0.22f)

        // Soft glossy cinematic clearcoat saffron & cream pearl paint
        setMaterial(
            specStrength = if (quality.useSpecularAndFresnel) 0.68f else 0.16f,
            shininess = 46f,
            fresnel = if (quality.useSpecularAndFresnel) 0.42f else 0.08f
        )
        GLES20.glUniform1f(litShader.uEmissiveBoost, 0.03f)
        car.paintBody.draw(litShader.aPosition, litShader.aNormal, litShader.aColor, litShader.aUv, litShader.aAo)

        // Satin/matte cladding, grille, pillars, skid plates, chrome trim & yellow plates
        setMaterial(
            specStrength = if (quality.useSpecularAndFresnel) 0.24f else 0f,
            shininess = 22f,
            fresnel = if (quality.useSpecularAndFresnel) 0.08f else 0f
        )
        GLES20.glUniform1f(litShader.uEmissiveBoost, 0f)
        car.trimBody.draw(litShader.aPosition, litShader.aNormal, litShader.aColor, litShader.aUv, litShader.aAo)

        // Interior cabin seats & dashboard (visible subtly behind translucent glass)
        GLES20.glUniform3f(litShader.uColorTint, 1f, 1f, 1f)
        setMaterial(specStrength = 0f, shininess = 8f, fresnel = 0f)
        car.interior.draw(litShader.aPosition, litShader.aNormal, litShader.aColor, litShader.aUv, litShader.aAo)

        // Emissive LED headlights & DRL eyebrows
        GLES20.glUniform1f(litShader.uEmissiveBoost, 0.85f)
        car.headlights.draw(litShader.aPosition, litShader.aNormal, litShader.aColor, litShader.aUv, litShader.aAo)

        // C-shaped LED rear brake lights (glow intensely when braking!)
        GLES20.glUniform1f(litShader.uEmissiveBoost, if (v.isBraking) 1.35f else 0.16f)
        car.brakeLights.draw(litShader.aPosition, litShader.aNormal, litShader.aColor, litShader.aUv, litShader.aAo)

        // White rear reverse lenses (glow when reversing!)
        GLES20.glUniform1f(litShader.uEmissiveBoost, if (v.isReversing) 1.25f else 0.05f)
        car.reverseLights.draw(litShader.aPosition, litShader.aNormal, litShader.aColor, litShader.aUv, litShader.aAo)
        GLES20.glUniform1f(litShader.uEmissiveBoost, 0f)

        // 4 detailed articulated wheels (16-seg tires, 5-twin-spoke rims, rotors & calipers)
        setMaterial(
            specStrength = if (quality.useSpecularAndFresnel) 0.42f else 0.1f,
            shininess = 34f,
            fresnel = if (quality.useSpecularAndFresnel) 0.14f else 0f
        )
        val halfTrack = spec.trackWidth * 0.5f
        val halfWb = spec.wheelbase * 0.5f
        val wheelY = spec.wheelRadius
        val spinDeg = -Math.toDegrees(v.wheelSpinRad.toDouble()).toFloat()
        val steerDeg = Math.toDegrees(v.steerAngle.toDouble()).toFloat()

        drawWheel(car.wheel, -halfTrack, wheelY, -halfWb, steerDeg, spinDeg)
        drawWheel(car.wheel, halfTrack, wheelY, -halfWb, steerDeg, spinDeg)
        drawWheel(car.wheel, -halfTrack, wheelY, halfWb, 0f, spinDeg)
        drawWheel(car.wheel, halfTrack, wheelY, halfWb, 0f, spinDeg)

        // Translucent tinted glass greenhouse rendered last with glossy sky reflection!
        System.arraycopy(carBaseMatrix, 0, modelMatrix, 0, 16)
        Matrix.rotateM(modelMatrix, 0, Math.toDegrees(v.bodyPitchRad.toDouble()).toFloat(), 1f, 0f, 0f)
        Matrix.rotateM(modelMatrix, 0, Math.toDegrees(v.bodyRollRad.toDouble()).toFloat(), 0f, 0f, 1f)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(litShader.uModelMatrix, 1, false, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(litShader.uMvpMatrix, 1, false, mvpMatrix, 0)
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glDepthMask(false)
        GLES20.glUniform1f(litShader.uAlpha, 0.58f)
        setMaterial(
            specStrength = if (quality.useSpecularAndFresnel) 0.92f else 0.25f,
            shininess = 76f,
            fresnel = if (quality.useSpecularAndFresnel) 0.62f else 0.18f
        )
        car.glass.draw(litShader.aPosition, litShader.aNormal, litShader.aColor, litShader.aUv, litShader.aAo)
        GLES20.glUniform1f(litShader.uAlpha, 1f)
        GLES20.glDepthMask(true)
        GLES20.glDisable(GLES20.GL_BLEND)

        // 5. Throttled HUD telemetry snapshot (~20 Hz)
        if (now - lastHudEmitNanos >= 45_000_000L) {
            lastHudEmitNanos = now
            onTelemetryUpdate(engine.snapshotTelemetry())
        }
    }

    private fun bindTexture(texId: Int) {
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, texId)
    }

    private fun setMaterial(specStrength: Float, shininess: Float, fresnel: Float) {
        GLES20.glUniform1f(litShader.uSpecStrength, specStrength)
        GLES20.glUniform1f(litShader.uShininess, shininess)
        GLES20.glUniform1f(litShader.uFresnelStrength, fresnel)
    }

    private fun drawWheel(
        mesh: GlMesh,
        localX: Float, localY: Float, localZ: Float,
        steerDeg: Float, spinDeg: Float
    ) {
        System.arraycopy(carBaseMatrix, 0, modelMatrix, 0, 16)
        Matrix.translateM(modelMatrix, 0, localX, localY, localZ)
        if (steerDeg != 0f) {
            Matrix.rotateM(modelMatrix, 0, steerDeg, 0f, 1f, 0f)
        }
        Matrix.rotateM(modelMatrix, 0, spinDeg, 1f, 0f, 0f)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(litShader.uModelMatrix, 1, false, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(litShader.uMvpMatrix, 1, false, mvpMatrix, 0)
        mesh.draw(litShader.aPosition, litShader.aNormal, litShader.aColor, litShader.aUv, litShader.aAo)
    }

    fun release() {
        worldMeshes?.release()
        worldMeshes = null
        loadedMapId = null
        carMeshes?.release()
        carMeshes = null
        textures.release()
        litShader.release()
        skyShadowShader.release()
        assetsReady = false
        firstClearDone = false
    }
}
