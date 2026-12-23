package com.example.world

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import com.example.character.HumanAnimator
import com.example.character.HumanMeshLibrary
import com.example.character.HumanPoseScratch
import com.example.character.PlayerControlMode
import com.example.game.GameEngine
import com.example.game.GamePhase
import com.example.game.HudTelemetry
import com.example.life.ActiveInteriorScene
import com.example.life.InteriorSceneBuilder
import com.example.traffic.ActivePedestrianSnapshot
import com.example.traffic.ActiveTrafficSnapshot
import com.example.traffic.LiveSignalLight
import com.example.traffic.SignalAspect
import com.example.traffic.TrafficVehicleType
import com.example.vehicle.CarMeshBuilder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.sin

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
    private var exteriorDoorMarkers: GlMesh? = null
    private var loadedInteriorScene: ActiveInteriorScene? = null
    private val trafficMeshes = TrafficMeshLibrary()
    private val humanMeshes = HumanMeshLibrary()
    private val humanPoseScratch = HumanPoseScratch()
    private var appliedQuality: GraphicsQuality? = null

    private val projectionMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private val carBaseMatrix = FloatArray(16)
    private val charBaseMatrix = FloatArray(16)
    private val limbMatrix = FloatArray(16)

    private var lastFrameNanos = 0L
    private var lastHudEmitNanos = 0L
    private var lastStreamX = Float.NaN
    private var lastStreamZ = Float.NaN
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
        exteriorDoorMarkers = InteriorSceneBuilder.buildExteriorDoorMarkers().also { it.uploadToGpu() }
        trafficMeshes.upload()
        humanMeshes.upload()
        assetsReady = true
        lastFrameNanos = System.nanoTime()
    }

    private fun loadMapMeshes(mapId: GameMapId) {
        if (loadedMapId == mapId && worldMeshes != null) return
        worldMeshes?.release()
        val built = when (mapId) {
            GameMapId.TEST_TRACK -> TestRoadBuilder.build()
            GameMapId.KOLKATA -> {
                textures.ensureKolkataSignAtlas()
                KolkataCityBuilder.build()
            }
        }.also { it.upload() }
        val v = engine.vehicleState
        built.chunkStreamer?.prewarmAround(v.position.x, v.position.z, engine.graphicsQuality, uploadToGpu = true)
        lastStreamX = v.position.x
        lastStreamZ = v.position.z
        worldMeshes = built
        loadedMapId = mapId
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        val aspect = width.toFloat() / height.coerceAtLeast(1).toFloat()
        Matrix.perspectiveM(projectionMatrix, 0, 56f, aspect, 0.35f, 520f)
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

        // Strict single-interior GPU lifecycle: upload on enter, release immediately on exit
        val targetInterior = engine.activeInterior
        if (targetInterior !== loadedInteriorScene) {
            loadedInteriorScene?.release()
            loadedInteriorScene = targetInterior
            targetInterior?.roomMesh?.uploadToGpu()
        }

        val cam = engine.cameraController
        Matrix.setLookAtM(
            viewMatrix, 0,
            cam.position.x, cam.position.y, cam.position.z,
            cam.lookTarget.x, cam.lookTarget.y, cam.lookTarget.z,
            cam.up.x, cam.up.y, cam.up.z
        )
        Matrix.multiplyMM(vpMatrix, 0, projectionMatrix, 0, viewMatrix, 0)
        frustum.extract(vpMatrix)

        val car = carMeshes ?: return
        val activeRoom = loadedInteriorScene
        if (engine.controlMode == PlayerControlMode.IN_INTERIOR && activeRoom != null) {
            drawInteriorFrame(activeRoom, car, cam, quality)
            if (now - lastHudEmitNanos >= 45_000_000L) {
                lastHudEmitNanos = now
                onTelemetryUpdate(engine.snapshotTelemetry())
            }
            return
        }

        GLES20.glClearColor(fogR, fogG, fogB, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        val world = worldMeshes ?: return
        val v = engine.vehicleState
        val spec = engine.vehicleSpec

        val streamX = if (engine.controlMode == PlayerControlMode.IN_VEHICLE) v.position.x else engine.playerCharacter.position.x
        val streamZ = if (engine.controlMode == PlayerControlMode.IN_VEHICLE) v.position.z else engine.playerCharacter.position.z

        // Update dynamic spatial chunk streaming for large worlds (instant on teleport/reset, rate-limited while moving)
        world.chunkStreamer?.let { streamer ->
            val jumped = lastStreamX.isNaN() || hypot(streamX - lastStreamX, streamZ - lastStreamZ) > 190f
            streamer.updateStreaming(
                playerX = streamX,
                playerZ = streamZ,
                quality = quality,
                uploadToGpu = true,
                maxBuildsPerFrame = if (jumped) Int.MAX_VALUE else 3
            )
            lastStreamX = streamX
            lastStreamZ = streamZ
        }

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
        GLES20.glUniform1f(litShader.uWindTime, engine.ambientCity.environmentTimeSec)
        GLES20.glUniform1f(
            litShader.uWindStrength,
            if (engine.gamePhase != GamePhase.PAUSED) 1f else 0f
        )

        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(litShader.uModelMatrix, 1, false, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(litShader.uMvpMatrix, 1, false, mvpMatrix, 0)

        // Textured sunlit grass (purely matte)
        bindTexture(textures.grassTexId)
        setMaterial(specStrength = 0f, shininess = 8f, fresnel = 0f)
        world.grassMesh.draw(litShader.aPosition, litShader.aNormal, litShader.aColor, litShader.aUv, litShader.aAo)

        val streamer = world.chunkStreamer
        if (streamer != null) {
            streamer.drawLitWorld(
                frustum = frustum,
                camX = cam.position.x,
                camZ = cam.position.z,
                quality = quality,
                litShader = litShader,
                textures = textures,
                signAtlasTexId = textures.ensureKolkataSignAtlas()
            )
        } else {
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
        }

        // Distant Indian urban skyline, Aravalli hills, or Howrah Bridge
        bindTexture(textures.whiteTexId)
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

        // Enterable Kolkata shop & home doorway markers (soft glowing awnings & floor mats)
        if (desiredMap == GameMapId.KOLKATA) {
            exteriorDoorMarkers?.let { markers ->
                bindTexture(textures.whiteTexId)
                setMaterial(specStrength = 0f, shininess = 8f, fresnel = 0f)
                GLES20.glUniform1f(litShader.uEmissiveBoost, 0.36f)
                markers.draw(litShader.aPosition, litShader.aNormal, litShader.aColor, litShader.aUv, litShader.aAo)
                GLES20.glUniform1f(litShader.uEmissiveBoost, 0f)
            }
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
        world.chunkStreamer?.drawChunkShadows(frustum, cam.position.x, cam.position.z, skyShadowShader)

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

        // Ground contact shadows for nearby AI traffic vehicles & trams
        val activeTraffic = engine.trafficSystem.activeVehicles()
        if (activeTraffic.isNotEmpty()) {
            val aiShadowCutoffSq = 130f * 130f
            GLES20.glUniform1f(skyShadowShader.uAlpha, 0.38f)
            for (i in activeTraffic.indices) {
                val tv = activeTraffic[i]
                if (tv.distSqFromPlayer > aiShadowCutoffSq) continue
                val bundle = trafficMeshes.vehicles[tv.type] ?: continue
                if (!frustum.isSphereVisible(tv.x, 1.2f, tv.z, bundle.boundingRadius)) continue
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, tv.x, 0f, tv.z)
                Matrix.rotateM(modelMatrix, 0, Math.toDegrees(tv.yawRad.toDouble()).toFloat(), 0f, 1f, 0f)
                Matrix.scaleM(modelMatrix, 0, bundle.shadowHalfW / 1.48f, 1f, bundle.shadowHalfL / 2.66f)
                Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
                GLES20.glUniformMatrix4fv(skyShadowShader.uMvpMatrix, 1, false, mvpMatrix, 0)
                car.contactShadow.draw(skyShadowShader.aPosition, skyShadowShader.aNormal, skyShadowShader.aColor, skyShadowShader.aUv)
            }
        }

        // Ground contact shadows for near articulated Kolkata pedestrians (grounded cleanly on sidewalk y = 0.045f)
        val activePeds = engine.ambientCity.activePedestrians()
        if (activePeds.isNotEmpty()) {
            val pedShadowCutoffSq = 36f * 36f
            GLES20.glUniform1f(skyShadowShader.uAlpha, 0.34f)
            for (i in activePeds.indices) {
                val ped = activePeds[i]
                val dx = ped.x - cam.position.x
                val dz = ped.z - cam.position.z
                if (dx * dx + dz * dz > pedShadowCutoffSq) continue
                if (!frustum.isSphereVisible(ped.x, 0.8f, ped.z, 1.0f)) continue
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, ped.x, 0.048f, ped.z)
                Matrix.scaleM(modelMatrix, 0, (0.34f * ped.scale) / 1.48f, 1f, (0.34f * ped.scale) / 2.66f)
                Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
                GLES20.glUniformMatrix4fv(skyShadowShader.uMvpMatrix, 1, false, mvpMatrix, 0)
                car.contactShadow.draw(skyShadowShader.aPosition, skyShadowShader.aNormal, skyShadowShader.aColor, skyShadowShader.aUv)
            }
        }

        // Ground contact shadow beneath the playable third-person human character
        if (engine.controlMode != PlayerControlMode.IN_VEHICLE) {
            val pc = engine.playerCharacter
            GLES20.glUniform1f(skyShadowShader.uAlpha, 0.42f)
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, pc.position.x, pc.position.y.coerceAtLeast(0f) + 0.005f, pc.position.z)
            Matrix.scaleM(modelMatrix, 0, 0.36f / 1.48f, 1f, 0.36f / 2.66f)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            GLES20.glUniformMatrix4fv(skyShadowShader.uMvpMatrix, 1, false, mvpMatrix, 0)
            car.contactShadow.draw(skyShadowShader.aPosition, skyShadowShader.aNormal, skyShadowShader.aColor, skyShadowShader.aUv)
        }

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
        // 3B. LIVING KOLKATA TRAFFIC, PEDESTRIANS & LIVE SIGNALS
        // ============================================================
        litShader.use()
        GLES20.glUniform1f(litShader.uWindStrength, 0f)
        bindTexture(textures.whiteTexId)
        drawAiTraffic(activeTraffic, quality)
        drawPedestrians(activePeds, cam.position.x, cam.position.z, quality)
        if (engine.controlMode != PlayerControlMode.IN_VEHICLE) {
            val pc = engine.playerCharacter
            HumanAnimator.evaluatePose(
                moveRatio = pc.moveRatio,
                stridePhaseRad = pc.stridePhaseRad,
                idleTimeSec = pc.idleTimeSec,
                isGrounded = pc.isGrounded,
                verticalVel = pc.velocity.y,
                turnLeanDeg = pc.turnLeanDeg,
                out = humanPoseScratch
            )
            drawArticulatedHuman(
                x = pc.position.x,
                y = pc.position.y,
                z = pc.position.z,
                yawDeg = Math.toDegrees(pc.yaw.toDouble()).toFloat(),
                scale = 1.02f,
                styleVariant = pc.styleVariant,
                hairVariant = pc.hairVariant,
                skinVariant = pc.skinVariant,
                shirtVariant = pc.shirtColorVariant,
                trouserVariant = pc.trouserColorVariant,
                pose = humanPoseScratch,
                quality = quality
            )
        }
        if (desiredMap == GameMapId.KOLKATA) {
            drawLiveTrafficSignals(engine.trafficSystem.nearbySignals(cam.position.x, cam.position.z, 185f))
        }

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

    private fun drawAiTraffic(vehicles: List<ActiveTrafficSnapshot>, quality: GraphicsQuality) {
        if (vehicles.isEmpty()) return
        val farThreshold = quality.lodNearDistance * 0.72f
        val farSq = farThreshold * farThreshold
        val maxRenderSq = (quality.fogEnd + 25f) * (quality.fogEnd + 25f)

        for (i in vehicles.indices) {
            val tv = vehicles[i]
            if (tv.distSqFromPlayer > maxRenderSq) continue
            val bundle = trafficMeshes.vehicles[tv.type] ?: continue
            if (!frustum.isSphereVisible(tv.x, 1.5f, tv.z, bundle.boundingRadius)) continue

            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, tv.x, 0f, tv.z)
            Matrix.rotateM(modelMatrix, 0, Math.toDegrees(tv.yawRad.toDouble()).toFloat(), 0f, 1f, 0f)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            GLES20.glUniformMatrix4fv(litShader.uModelMatrix, 1, false, modelMatrix, 0)
            GLES20.glUniformMatrix4fv(litShader.uMvpMatrix, 1, false, mvpMatrix, 0)

            applyTrafficPaintTint(tv.type, tv.colorVariant)

            if (tv.distSqFromPlayer > farSq) {
                setMaterial(specStrength = 0f, shininess = 8f, fresnel = 0f)
                GLES20.glUniform1f(litShader.uEmissiveBoost, 0f)
                bundle.farLod.draw(litShader.aPosition, litShader.aNormal, litShader.aColor, litShader.aUv, litShader.aAo)
            } else {
                val isGlossy = tv.type == TrafficVehicleType.TAXI || tv.type == TrafficVehicleType.MODERN_CAR
                setMaterial(
                    specStrength = if (quality.useSpecularAndFresnel) (if (isGlossy) 0.56f else 0.30f) else 0.08f,
                    shininess = if (isGlossy) 42f else 24f,
                    fresnel = if (quality.useSpecularAndFresnel) (if (isGlossy) 0.32f else 0.14f) else 0f
                )
                GLES20.glUniform1f(litShader.uEmissiveBoost, 0.02f)
                bundle.paintBody.draw(litShader.aPosition, litShader.aNormal, litShader.aColor, litShader.aUv, litShader.aAo)

                GLES20.glUniform3f(litShader.uColorTint, 1f, 1f, 1f)
                setMaterial(
                    specStrength = if (quality.useSpecularAndFresnel) 0.22f else 0f,
                    shininess = 20f,
                    fresnel = if (quality.useSpecularAndFresnel) 0.10f else 0f
                )
                GLES20.glUniform1f(litShader.uEmissiveBoost, 0f)
                bundle.trimBody.draw(litShader.aPosition, litShader.aNormal, litShader.aColor, litShader.aUv, litShader.aAo)

                GLES20.glUniform1f(litShader.uEmissiveBoost, if (tv.isBraking) 1.35f else 0.14f)
                bundle.brakeLights.draw(litShader.aPosition, litShader.aNormal, litShader.aColor, litShader.aUv, litShader.aAo)
                GLES20.glUniform1f(litShader.uEmissiveBoost, 0f)
            }
        }
        GLES20.glUniform3f(litShader.uColorTint, 1f, 1f, 1f)
        GLES20.glUniform1f(litShader.uEmissiveBoost, 0f)
    }

    private fun applyTrafficPaintTint(type: TrafficVehicleType, variant: Int) {
        when (type) {
            TrafficVehicleType.MODERN_CAR -> when (variant % 5) {
                0 -> GLES20.glUniform3f(litShader.uColorTint, 0.88f, 0.91f, 0.96f) // Pearl silver
                1 -> GLES20.glUniform3f(litShader.uColorTint, 0.56f, 0.78f, 0.94f) // Soft sky blue
                2 -> GLES20.glUniform3f(litShader.uColorTint, 0.88f, 0.50f, 0.44f) // Warm coral red
                3 -> GLES20.glUniform3f(litShader.uColorTint, 0.52f, 0.76f, 0.69f) // Heritage mint
                else -> GLES20.glUniform3f(litShader.uColorTint, 0.92f, 0.68f, 0.36f) // Soft saffron
            }
            TrafficVehicleType.BUS -> when (variant % 3) {
                0, 1 -> GLES20.glUniform3f(litShader.uColorTint, 0.22f, 0.46f, 0.70f) // WBTC Kolkata blue
                else -> GLES20.glUniform3f(litShader.uColorTint, 0.80f, 0.44f, 0.36f) // Terracotta mini-bus
            }
            TrafficVehicleType.DELIVERY_VAN -> when (variant % 3) {
                0 -> GLES20.glUniform3f(litShader.uColorTint, 0.96f, 0.95f, 0.92f) // Cream white
                1 -> GLES20.glUniform3f(litShader.uColorTint, 0.68f, 0.82f, 0.94f) // Soft ice blue
                else -> GLES20.glUniform3f(litShader.uColorTint, 0.92f, 0.76f, 0.48f) // Honey ochre
            }
            TrafficVehicleType.TRAM -> when (variant % 2) {
                0 -> GLES20.glUniform3f(litShader.uColorTint, 0.20f, 0.48f, 0.42f) // Classic Kolkata emerald
                else -> GLES20.glUniform3f(litShader.uColorTint, 0.22f, 0.45f, 0.68f) // Heritage Kolkata blue
            }
            TrafficVehicleType.TAXI, TrafficVehicleType.AUTO_RICKSHAW -> {
                GLES20.glUniform3f(litShader.uColorTint, 1f, 1f, 1f)
            }
        }
    }

    private fun drawPedestrians(
        pedestrians: List<ActivePedestrianSnapshot>,
        camX: Float,
        camZ: Float,
        quality: GraphicsQuality
    ) {
        if (pedestrians.isEmpty()) return
        val nearSq = 36f * 36f
        val midSq = 78f * 78f
        val maxSq = 145f * 145f

        for (i in pedestrians.indices) {
            val ped = pedestrians[i]
            val dx = ped.x - camX
            val dz = ped.z - camZ
            val distSq = dx * dx + dz * dz
            if (distSq > maxSq) continue
            if (!frustum.isSphereVisible(ped.x, 1.0f, ped.z, 1.2f)) continue

            val yawDeg = Math.toDegrees(ped.yawRad.toDouble()).toFloat()
            val groundY = 0.045f // Sidewalk height

            if (distSq <= nearSq) {
                val moveRatio = if (ped.isMoving) (ped.speedMs / 2.6f).coerceIn(0.25f, 0.72f) else 0f
                HumanAnimator.evaluatePose(
                    moveRatio = moveRatio,
                    stridePhaseRad = ped.walkPhase,
                    idleTimeSec = ped.walkPhase,
                    isGrounded = true,
                    verticalVel = 0f,
                    turnLeanDeg = 0f,
                    out = humanPoseScratch
                )
                drawArticulatedHuman(
                    x = ped.x,
                    y = groundY,
                    z = ped.z,
                    yawDeg = yawDeg,
                    scale = ped.scale,
                    styleVariant = ped.styleVariant,
                    hairVariant = ped.hairVariant,
                    skinVariant = ped.skinVariant,
                    shirtVariant = ped.colorVariant,
                    trouserVariant = ped.trouserVariant,
                    pose = humanPoseScratch,
                    quality = quality
                )
            } else if (distSq <= midSq) {
                setMaterial(specStrength = 0f, shininess = 8f, fresnel = 0f)
                GLES20.glUniform1f(litShader.uEmissiveBoost, 0f)
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, ped.x, groundY, ped.z)
                Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
                if (ped.scale != 1f) Matrix.scaleM(modelMatrix, 0, ped.scale, ped.scale, ped.scale)
                Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
                GLES20.glUniformMatrix4fv(litShader.uModelMatrix, 1, false, modelMatrix, 0)
                GLES20.glUniformMatrix4fv(litShader.uMvpMatrix, 1, false, mvpMatrix, 0)

                applyHumanShirtTint(ped.colorVariant)
                humanMeshes.midLodShirtMesh.draw(litShader.aPosition, litShader.aNormal, litShader.aColor, litShader.aUv, litShader.aAo)
                GLES20.glUniform3f(litShader.uColorTint, 1f, 1f, 1f)
                humanMeshes.midLodBodyMesh.draw(litShader.aPosition, litShader.aNormal, litShader.aColor, litShader.aUv, litShader.aAo)
            } else {
                setMaterial(specStrength = 0f, shininess = 8f, fresnel = 0f)
                GLES20.glUniform1f(litShader.uEmissiveBoost, 0f)
                Matrix.setIdentityM(modelMatrix, 0)
                Matrix.translateM(modelMatrix, 0, ped.x, groundY, ped.z)
                Matrix.rotateM(modelMatrix, 0, yawDeg, 0f, 1f, 0f)
                if (ped.scale != 1f) Matrix.scaleM(modelMatrix, 0, ped.scale, ped.scale, ped.scale)
                Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
                GLES20.glUniformMatrix4fv(litShader.uModelMatrix, 1, false, modelMatrix, 0)
                GLES20.glUniformMatrix4fv(litShader.uMvpMatrix, 1, false, mvpMatrix, 0)

                applyHumanShirtTint(ped.colorVariant)
                humanMeshes.farLodMesh.draw(litShader.aPosition, litShader.aNormal, litShader.aColor, litShader.aUv, litShader.aAo)
            }
        }
        GLES20.glUniform3f(litShader.uColorTint, 1f, 1f, 1f)
    }

    private fun drawArticulatedHuman(
        x: Float,
        y: Float,
        z: Float,
        yawDeg: Float,
        scale: Float,
        styleVariant: Int,
        hairVariant: Int,
        skinVariant: Int,
        shirtVariant: Int,
        trouserVariant: Int,
        pose: HumanPoseScratch,
        quality: GraphicsQuality
    ) {
        GLES20.glUniform1f(litShader.uEmissiveBoost, 0f)
        setMaterial(
            specStrength = if (quality.useSpecularAndFresnel) 0.08f else 0f,
            shininess = 14f,
            fresnel = if (quality.useSpecularAndFresnel) 0.04f else 0f
        )

        Matrix.setIdentityM(charBaseMatrix, 0)
        Matrix.translateM(charBaseMatrix, 0, x, y + pose.rootDropY * scale, z)
        Matrix.rotateM(charBaseMatrix, 0, yawDeg, 0f, 1f, 0f)
        if (scale != 1f) {
            Matrix.scaleM(charBaseMatrix, 0, scale, scale, scale)
        }

        // Upper body base transform (pitched slightly forward when walking/running + twisted with stride)
        System.arraycopy(charBaseMatrix, 0, modelMatrix, 0, 16)
        Matrix.translateM(modelMatrix, 0, 0f, HumanMeshLibrary.HIP_Y, 0f)
        Matrix.rotateM(modelMatrix, 0, pose.torsoYawTwistDeg, 0f, 1f, 0f)
        Matrix.rotateM(modelMatrix, 0, pose.torsoPitchDeg, 1f, 0f, 0f)
        Matrix.translateM(modelMatrix, 0, 0f, -HumanMeshLibrary.HIP_Y, 0f)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(litShader.uModelMatrix, 1, false, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(litShader.uMvpMatrix, 1, false, mvpMatrix, 0)

        // Head & pelvis (native skin, hair & eye colors)
        GLES20.glUniform3f(litShader.uColorTint, 1f, 1f, 1f)
        val hairRow = humanMeshes.headPelvisMeshes[hairVariant.mod(humanMeshes.headPelvisMeshes.size)]
        val skinIdx = skinVariant.mod(hairRow.size)
        hairRow[skinIdx].draw(litShader.aPosition, litShader.aNormal, litShader.aColor, litShader.aUv, litShader.aAo)

        // Stylized garment torso
        applyHumanShirtTint(shirtVariant)
        val torsoMesh = humanMeshes.torsoStyles[styleVariant.mod(humanMeshes.torsoStyles.size)]
        torsoMesh.draw(litShader.aPosition, litShader.aNormal, litShader.aColor, litShader.aUv, litShader.aAo)

        // Arms (upper sleeve follows shirt tint; forearm+hand uses matching skin mesh)
        drawHumanArm(-HumanMeshLibrary.SHOULDER_X, pose.leftShoulderDeg, pose.leftElbowDeg, pose.leftArmRollDeg, shirtVariant, skinIdx)
        drawHumanArm(HumanMeshLibrary.SHOULDER_X, pose.rightShoulderDeg, pose.rightElbowDeg, pose.rightArmRollDeg, shirtVariant, skinIdx)

        // Legs (thigh + knee-pivoted shin & flat sneaker sole resting cleanly at y = 0)
        drawHumanLeg(-HumanMeshLibrary.HIP_X, pose.leftHipDeg, pose.leftKneeDeg, trouserVariant)
        drawHumanLeg(HumanMeshLibrary.HIP_X, pose.rightHipDeg, pose.rightKneeDeg, trouserVariant)
    }

    private fun drawHumanArm(
        shoulderX: Float,
        shoulderPitchDeg: Float,
        elbowPitchDeg: Float,
        rollDeg: Float,
        shirtVariant: Int,
        skinIdx: Int
    ) {
        // Parent shoulder frame matches upper body twist/lean
        System.arraycopy(charBaseMatrix, 0, limbMatrix, 0, 16)
        Matrix.translateM(limbMatrix, 0, 0f, HumanMeshLibrary.HIP_Y, 0f)
        Matrix.rotateM(limbMatrix, 0, humanPoseScratch.torsoYawTwistDeg, 0f, 1f, 0f)
        Matrix.rotateM(limbMatrix, 0, humanPoseScratch.torsoPitchDeg, 1f, 0f, 0f)
        Matrix.translateM(limbMatrix, 0, shoulderX, HumanMeshLibrary.SHOULDER_Y - HumanMeshLibrary.HIP_Y, 0f)
        Matrix.rotateM(limbMatrix, 0, rollDeg, 0f, 0f, 1f)
        Matrix.rotateM(limbMatrix, 0, shoulderPitchDeg, 1f, 0f, 0f)

        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, limbMatrix, 0)
        GLES20.glUniformMatrix4fv(litShader.uModelMatrix, 1, false, limbMatrix, 0)
        GLES20.glUniformMatrix4fv(litShader.uMvpMatrix, 1, false, mvpMatrix, 0)
        applyHumanShirtTint(shirtVariant)
        humanMeshes.upperArmMesh.draw(litShader.aPosition, litShader.aNormal, litShader.aColor, litShader.aUv, litShader.aAo)

        // Child elbow frame
        Matrix.translateM(limbMatrix, 0, 0f, HumanMeshLibrary.ELBOW_OFFSET_Y, 0f)
        Matrix.rotateM(limbMatrix, 0, elbowPitchDeg, 1f, 0f, 0f)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, limbMatrix, 0)
        GLES20.glUniformMatrix4fv(litShader.uModelMatrix, 1, false, limbMatrix, 0)
        GLES20.glUniformMatrix4fv(litShader.uMvpMatrix, 1, false, mvpMatrix, 0)
        GLES20.glUniform3f(litShader.uColorTint, 1f, 1f, 1f)
        humanMeshes.forearmHandMeshes[skinIdx].draw(litShader.aPosition, litShader.aNormal, litShader.aColor, litShader.aUv, litShader.aAo)
    }

    private fun drawHumanLeg(
        hipX: Float,
        hipPitchDeg: Float,
        kneePitchDeg: Float,
        trouserVariant: Int
    ) {
        System.arraycopy(charBaseMatrix, 0, limbMatrix, 0, 16)
        Matrix.translateM(limbMatrix, 0, hipX, HumanMeshLibrary.HIP_Y, 0f)
        Matrix.rotateM(limbMatrix, 0, hipPitchDeg, 1f, 0f, 0f)

        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, limbMatrix, 0)
        GLES20.glUniformMatrix4fv(litShader.uModelMatrix, 1, false, limbMatrix, 0)
        GLES20.glUniformMatrix4fv(litShader.uMvpMatrix, 1, false, mvpMatrix, 0)
        applyHumanTrouserTint(trouserVariant)
        humanMeshes.thighMesh.draw(litShader.aPosition, litShader.aNormal, litShader.aColor, litShader.aUv, litShader.aAo)

        // Child knee frame
        Matrix.translateM(limbMatrix, 0, 0f, HumanMeshLibrary.KNEE_OFFSET_Y, 0f)
        Matrix.rotateM(limbMatrix, 0, kneePitchDeg, 1f, 0f, 0f)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, limbMatrix, 0)
        GLES20.glUniformMatrix4fv(litShader.uModelMatrix, 1, false, limbMatrix, 0)
        GLES20.glUniformMatrix4fv(litShader.uMvpMatrix, 1, false, mvpMatrix, 0)
        humanMeshes.shinFootMesh.draw(litShader.aPosition, litShader.aNormal, litShader.aColor, litShader.aUv, litShader.aAo)
    }

    private fun applyHumanShirtTint(variant: Int) {
        when (variant.mod(8)) {
            0 -> GLES20.glUniform3f(litShader.uColorTint, 0.94f, 0.66f, 0.30f) // Warm saffron
            1 -> GLES20.glUniform3f(litShader.uColorTint, 0.34f, 0.62f, 0.88f) // Kolkata sky blue
            2 -> GLES20.glUniform3f(litShader.uColorTint, 0.86f, 0.46f, 0.40f) // Warm terracotta
            3 -> GLES20.glUniform3f(litShader.uColorTint, 0.95f, 0.92f, 0.85f) // Crisp cream cotton
            4 -> GLES20.glUniform3f(litShader.uColorTint, 0.32f, 0.68f, 0.54f) // Mint sage
            5 -> GLES20.glUniform3f(litShader.uColorTint, 0.66f, 0.54f, 0.78f) // Soft pastel plum
            6 -> GLES20.glUniform3f(litShader.uColorTint, 0.92f, 0.78f, 0.36f) // Ochre marigold
            else -> GLES20.glUniform3f(litShader.uColorTint, 0.28f, 0.38f, 0.52f) // Slate navy
        }
    }

    private fun applyHumanTrouserTint(variant: Int) {
        when (variant.mod(4)) {
            0 -> GLES20.glUniform3f(litShader.uColorTint, 0.26f, 0.34f, 0.48f) // Indigo denim
            1 -> GLES20.glUniform3f(litShader.uColorTint, 0.42f, 0.39f, 0.35f) // Warm charcoal
            2 -> GLES20.glUniform3f(litShader.uColorTint, 0.62f, 0.55f, 0.44f) // Khaki chino
            else -> GLES20.glUniform3f(litShader.uColorTint, 0.30f, 0.32f, 0.36f) // Graphite
        }
    }

    private fun drawLiveTrafficSignals(signals: List<LiveSignalLight>) {
        if (signals.isEmpty()) return
        setMaterial(specStrength = 0f, shininess = 8f, fresnel = 0f)
        GLES20.glUniform1f(litShader.uEmissiveBoost, 1.55f)
        val lamp = trafficMeshes.signalLampBox

        for (i in signals.indices) {
            val sig = signals[i]
            if (!frustum.isSphereVisible(sig.poleX, 4.9f, sig.poleZ, 2.2f)) continue

            // North/South facing lamps (+Z and -Z faces)
            val nsY = aspectLampY(sig.nsAspect)
            applyAspectTint(sig.nsAspect)
            drawLampQuad(lamp, sig.poleX, nsY, sig.poleZ + 0.265f, 0.24f, 0.24f, 0.045f)
            drawLampQuad(lamp, sig.poleX, nsY, sig.poleZ - 0.265f, 0.24f, 0.24f, 0.045f)

            // East/West facing lamps (+X and -X faces)
            val ewY = aspectLampY(sig.ewAspect)
            applyAspectTint(sig.ewAspect)
            drawLampQuad(lamp, sig.poleX + 0.265f, ewY, sig.poleZ, 0.045f, 0.24f, 0.24f)
            drawLampQuad(lamp, sig.poleX - 0.265f, ewY, sig.poleZ, 0.045f, 0.24f, 0.24f)
        }
        GLES20.glUniform3f(litShader.uColorTint, 1f, 1f, 1f)
        GLES20.glUniform1f(litShader.uEmissiveBoost, 0f)
    }

    private fun drawLampQuad(mesh: GlMesh, x: Float, y: Float, z: Float, sx: Float, sy: Float, sz: Float) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, x, y, z)
        Matrix.scaleM(modelMatrix, 0, sx, sy, sz)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(litShader.uModelMatrix, 1, false, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(litShader.uMvpMatrix, 1, false, mvpMatrix, 0)
        mesh.draw(litShader.aPosition, litShader.aNormal, litShader.aColor, litShader.aUv, litShader.aAo)
    }

    private fun aspectLampY(aspect: SignalAspect): Float = when (aspect) {
        SignalAspect.RED -> 5.30f
        SignalAspect.AMBER -> 4.90f
        SignalAspect.GREEN -> 4.50f
    }

    private fun applyAspectTint(aspect: SignalAspect) {
        when (aspect) {
            SignalAspect.RED -> GLES20.glUniform3f(litShader.uColorTint, 1.0f, 0.22f, 0.18f)
            SignalAspect.AMBER -> GLES20.glUniform3f(litShader.uColorTint, 1.0f, 0.72f, 0.16f)
            SignalAspect.GREEN -> GLES20.glUniform3f(litShader.uColorTint, 0.18f, 0.92f, 0.44f)
        }
    }

    private fun drawInteriorFrame(
        room: ActiveInteriorScene,
        car: CarMeshBuilder.VehicleMeshes,
        cam: com.example.camera.CameraController,
        quality: GraphicsQuality
    ) {
        // Cozy sunlit cream interior clear color
        GLES20.glClearColor(0.94f, 0.90f, 0.83f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)

        litShader.use()
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glUniform1i(litShader.uTexture, 0)
        bindTexture(textures.whiteTexId)
        GLES20.glUniform3f(litShader.uLightDir, 0.25f, 0.88f, 0.40f)
        GLES20.glUniform3f(litShader.uCameraPos, cam.position.x, cam.position.y, cam.position.z)
        GLES20.glUniform3f(litShader.uFogColor, 0.94f, 0.90f, 0.83f)
        GLES20.glUniform3f(litShader.uFogSunColor, 0.98f, 0.94f, 0.88f)
        GLES20.glUniform1f(litShader.uFogStart, 28f)
        GLES20.glUniform1f(litShader.uFogEnd, 64f)
        GLES20.glUniform3f(litShader.uColorTint, 1f, 1f, 1f)
        GLES20.glUniform1f(litShader.uEmissiveBoost, 0.08f)
        GLES20.glUniform1f(litShader.uAlpha, 1f)
        GLES20.glUniform1f(litShader.uWindTime, 0f)
        GLES20.glUniform1f(litShader.uWindStrength, 0f)
        setMaterial(specStrength = if (quality.useSpecularAndFresnel) 0.08f else 0f, shininess = 14f, fresnel = 0f)

        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(litShader.uModelMatrix, 1, false, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(litShader.uMvpMatrix, 1, false, mvpMatrix, 0)
        room.roomMesh.draw(litShader.aPosition, litShader.aNormal, litShader.aColor, litShader.aUv, litShader.aAo)

        // Contact shadows for shopkeeper NPC & player character
        skyShadowShader.use()
        GLES20.glEnable(GLES20.GL_BLEND)
        GLES20.glBlendFunc(GLES20.GL_SRC_ALPHA, GLES20.GL_ONE_MINUS_SRC_ALPHA)
        GLES20.glDepthMask(false)
        GLES20.glUniform1f(skyShadowShader.uUseTexture, 1f)
        bindTexture(textures.softShadowTexId)
        GLES20.glUniform1i(skyShadowShader.uTexture, 0)
        GLES20.glUniform1f(skyShadowShader.uAlpha, 0.36f)

        val pc = engine.playerCharacter
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, pc.position.x, pc.position.y.coerceAtLeast(0f) + 0.008f, pc.position.z)
        Matrix.scaleM(modelMatrix, 0, 0.36f / 1.48f, 1f, 0.36f / 2.66f)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        GLES20.glUniformMatrix4fv(skyShadowShader.uMvpMatrix, 1, false, mvpMatrix, 0)
        car.contactShadow.draw(skyShadowShader.aPosition, skyShadowShader.aNormal, skyShadowShader.aColor, skyShadowShader.aUv)

        room.shopkeeperPos?.let { sk ->
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.translateM(modelMatrix, 0, sk.x, 0.008f, sk.z)
            Matrix.scaleM(modelMatrix, 0, 0.35f / 1.48f, 1f, 0.35f / 2.66f)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            GLES20.glUniformMatrix4fv(skyShadowShader.uMvpMatrix, 1, false, mvpMatrix, 0)
            car.contactShadow.draw(skyShadowShader.aPosition, skyShadowShader.aNormal, skyShadowShader.aColor, skyShadowShader.aUv)
        }

        GLES20.glDepthMask(true)
        GLES20.glDisable(GLES20.GL_BLEND)

        // Draw shopkeeper NPC behind counter & playable character with live outfit
        litShader.use()
        bindTexture(textures.whiteTexId)
        GLES20.glUniform1f(litShader.uEmissiveBoost, 0f)
        room.shopkeeperPos?.let { sk ->
            HumanAnimator.evaluatePose(
                moveRatio = 0f,
                stridePhaseRad = 0f,
                idleTimeSec = engine.ambientCity.environmentTimeSec,
                isGrounded = true,
                verticalVel = 0f,
                turnLeanDeg = 0f,
                out = humanPoseScratch
            )
            drawArticulatedHuman(
                x = sk.x,
                y = 0f,
                z = sk.z,
                yawDeg = Math.toDegrees(room.shopkeeperYawRad.toDouble()).toFloat(),
                scale = 1.0f,
                styleVariant = room.place.shopkeeperStyle,
                hairVariant = 0,
                skinVariant = 1,
                shirtVariant = room.place.shopkeeperShirtVariant,
                trouserVariant = 1,
                pose = humanPoseScratch,
                quality = quality
            )
        }

        HumanAnimator.evaluatePose(
            moveRatio = pc.moveRatio,
            stridePhaseRad = pc.stridePhaseRad,
            idleTimeSec = pc.idleTimeSec,
            isGrounded = pc.isGrounded,
            verticalVel = pc.velocity.y,
            turnLeanDeg = pc.turnLeanDeg,
            out = humanPoseScratch
        )
        drawArticulatedHuman(
            x = pc.position.x,
            y = pc.position.y,
            z = pc.position.z,
            yawDeg = Math.toDegrees(pc.yaw.toDouble()).toFloat(),
            scale = 1.02f,
            styleVariant = pc.styleVariant,
            hairVariant = pc.hairVariant,
            skinVariant = pc.skinVariant,
            shirtVariant = pc.shirtColorVariant,
            trouserVariant = pc.trouserColorVariant,
            pose = humanPoseScratch,
            quality = quality
        )
        GLES20.glUniform3f(litShader.uColorTint, 1f, 1f, 1f)
    }

    fun release() {
        worldMeshes?.release()
        worldMeshes = null
        loadedMapId = null
        carMeshes?.release()
        carMeshes = null
        exteriorDoorMarkers?.release()
        exteriorDoorMarkers = null
        loadedInteriorScene?.release()
        loadedInteriorScene = null
        trafficMeshes.release()
        humanMeshes.release()
        textures.release()
        litShader.release()
        skyShadowShader.release()
        assetsReady = false
        firstClearDone = false
    }
}
