package com.example

import android.content.Context
import android.opengl.Matrix
import androidx.test.core.app.ApplicationProvider
import com.example.camera.CameraController
import com.example.camera.CameraMode
import com.example.camera.ChaseDistance
import com.example.controls.ControlsManager
import com.example.controls.InputState
import com.example.game.GameEngine
import com.example.game.GamePhase
import com.example.physics.CollisionWorld
import com.example.physics.TestTrackLayout
import com.example.physics.VehiclePhysics
import com.example.save.SaveStore
import com.example.vehicle.CarMeshBuilder
import com.example.vehicle.VehicleCatalog
import com.example.vehicle.VehicleState
import com.example.world.GlMesh
import com.example.world.GraphicsQuality
import com.example.world.TestRoadBuilder
import com.example.world.ViewFrustum
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.hypot

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VerificationRegressionTest {

    private fun readVertexData(mesh: GlMesh): FloatArray {
        val field = GlMesh::class.java.getDeclaredField("vertexData")
        field.isAccessible = true
        return field.get(mesh) as FloatArray
    }

    private fun assertMeshIntegrity(name: String, mesh: GlMesh) {
        val data = readVertexData(mesh)
        assertTrue("$name should have vertices", mesh.vertexCount > 0)
        assertEquals("$name stride mismatch", mesh.vertexCount * GlMesh.STRIDE_FLOATS, data.size)
        assertEquals("$name should be multiple of 3 (triangles)", 0, mesh.vertexCount % 3)
        for (i in 0 until mesh.vertexCount) {
            val base = i * GlMesh.STRIDE_FLOATS
            for (k in 0 until 12) {
                val v = data[base + k]
                assertTrue("$name vertex $i component $k is not finite: $v", v.isFinite())
            }
            val nx = data[base + 3]; val ny = data[base + 4]; val nz = data[base + 5]
            val nLen = kotlin.math.sqrt(nx * nx + ny * ny + nz * nz)
            assertTrue("$name vertex $i normal degenerate: $nLen", nLen > 0.1f)
            val ao = data[base + 11]
            assertTrue("$name vertex $i AO out of range: $ao", ao in 0f..1.05f)
        }
    }

    @Test
    fun worldAndVehicleMeshesHaveValidGeometryAndStayWithinMobileBudget() {
        val world = TestRoadBuilder.build()
        val car = CarMeshBuilder.build(VehicleCatalog.DEFAULT_COMPACT_SUV)

        assertMeshIntegrity("grassMesh", world.grassMesh)
        assertMeshIntegrity("asphaltMesh", world.asphaltMesh)
        assertMeshIntegrity("sidewalkMesh", world.sidewalkMesh)
        assertMeshIntegrity("markingsAndCurbs", world.markingsAndCurbs)
        assertMeshIntegrity("groundShadows", world.groundShadows)
        assertMeshIntegrity("skylineAndHills", world.skylineAndHills)
        assertMeshIntegrity("skyDome", world.skyDome)
        world.nearChunks.forEachIndexed { idx, chunk ->
            assertMeshIntegrity("nearChunk[$idx]", chunk.mesh)
        }
        world.farLodChunks.forEachIndexed { idx, chunk ->
            assertMeshIntegrity("farLodChunk[$idx]", chunk.mesh)
        }

        assertMeshIntegrity("car.paintBody", car.paintBody)
        assertMeshIntegrity("car.trimBody", car.trimBody)
        assertMeshIntegrity("car.interior", car.interior)
        assertMeshIntegrity("car.glass", car.glass)
        assertMeshIntegrity("car.headlights", car.headlights)
        assertMeshIntegrity("car.brakeLights", car.brakeLights)
        assertMeshIntegrity("car.reverseLights", car.reverseLights)
        assertMeshIntegrity("car.wheel", car.wheel)
        assertMeshIntegrity("car.contactShadow", car.contactShadow)
        assertMeshIntegrity("car.headlightBeam", car.headlightBeam)

        val worldTris = (world.grassMesh.vertexCount + world.asphaltMesh.vertexCount +
            world.sidewalkMesh.vertexCount + world.markingsAndCurbs.vertexCount +
            world.groundShadows.vertexCount + world.skylineAndHills.vertexCount +
            world.skyDome.vertexCount + world.nearChunks.sumOf { it.mesh.vertexCount }) / 3
        val carTris = (car.paintBody.vertexCount + car.trimBody.vertexCount +
            car.interior.vertexCount + car.glass.vertexCount + car.headlights.vertexCount +
            car.brakeLights.vertexCount + car.reverseLights.vertexCount +
            car.wheel.vertexCount * 4 + car.contactShadow.vertexCount +
            car.headlightBeam.vertexCount) / 3

        // Report actual triangle counts to test stdout for transparent performance reporting
        println("VERIFICATION_METRICS: worldTris=$worldTris, carTris=$carTris, totalMaxTris=${worldTris + carTris}")
        println("VERIFICATION_METRICS: nearChunkTris=${world.nearChunks.sumOf { it.mesh.vertexCount } / 3}, farLodChunkTris=${world.farLodChunks.sumOf { it.mesh.vertexCount } / 3}")

        assertTrue("Total triangle budget should stay lean for Dimensity 6300 (< 25,000 tris), got ${worldTris + carTris}", worldTris + carTris < 25_000)
        assertTrue("Far LOD chunks should have fewer triangles than near chunks",
            world.farLodChunks.sumOf { it.mesh.vertexCount } < world.nearChunks.take(4).sumOf { it.mesh.vertexCount })
    }

    @Test
    fun frustumCullingKeepsVisibleAheadAndCullsBehindCamera() {
        val proj = FloatArray(16)
        val view = FloatArray(16)
        val vp = FloatArray(16)
        Matrix.perspectiveM(proj, 0, 56f, 16f / 9f, 0.35f, 400f)
        Matrix.setLookAtM(view, 0, 55f, 4f, 44f, 55f, 1f, 0f, 0f, 1f, 0f)
        Matrix.multiplyMM(vp, 0, proj, 0, view, 0)

        val frustum = ViewFrustum().apply { extract(vp) }
        assertTrue("Start arch ahead should be visible", frustum.isSphereVisible(55f, 4f, 18f, 18f))
        assertFalse("Point far behind camera should be culled", frustum.isSphereVisible(55f, 4f, 180f, 10f))
    }

    @Test
    fun multiTouchControlsMergeAndClearCleanly() {
        val controls = ControlsManager()
        controls.updateTouchSteering(left = true, right = false)
        controls.setTouchThrottle(true)
        val simultaneous = controls.currentInput()
        assertTrue(simultaneous.steerLeft)
        assertTrue(simultaneous.throttle)
        assertEquals(-1f, simultaneous.steerAxis, 0.001f)

        // Pressing both touch left and key right cancels cleanly to 0
        controls.setKeySteerRight(true)
        assertEquals(0f, controls.currentInput().steerAxis, 0.001f)

        controls.clearAll()
        val cleared = controls.currentInput()
        assertFalse(cleared.steerLeft)
        assertFalse(cleared.steerRight)
        assertFalse(cleared.throttle)
        assertFalse(cleared.brake)
        assertFalse(cleared.reverse)
    }

    @Test
    fun gameEngineCameraSwitchZoomQualityPauseResetAndPersistenceWork() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val save = SaveStore(context)
        val controls = ControlsManager()
        val engine = GameEngine(save, controls)

        assertEquals(GamePhase.TITLE, engine.gamePhase)
        engine.startDriving()
        assertEquals(GamePhase.PLAYING, engine.gamePhase)

        // Camera switch & persistence
        val initialMode = engine.cameraMode
        val switched = engine.switchCameraMode()
        assertTrue(switched != initialMode)
        assertEquals(switched, save.cameraMode)

        // Chase distance cycle & persistence
        val initialDist = engine.chaseDistance
        val nextDist = engine.cycleChaseDistance()
        assertTrue(nextDist != initialDist)
        assertEquals(nextDist, save.chaseDistance)

        // Graphics quality presets & persistence
        engine.setGraphicsQuality(GraphicsQuality.LOW)
        assertEquals(GraphicsQuality.LOW, save.graphicsQuality)
        engine.setGraphicsQuality(GraphicsQuality.HIGH)
        assertEquals(GraphicsQuality.HIGH, save.graphicsQuality)

        // Pause clears active inputs
        controls.setTouchThrottle(true)
        engine.setPaused(true)
        assertEquals(GamePhase.PAUSED, engine.gamePhase)
        assertFalse(controls.currentInput().throttle)

        // Resume & drive forward then reset to start
        engine.setPaused(false)
        controls.setTouchThrottle(true)
        repeat(60) { engine.update(1f / 60f, it * 16_666_667L) }
        assertTrue(engine.vehicleState.position.z < TestTrackLayout.SPAWN_Z - 3f)

        engine.requestResetToStart()
        engine.update(1f / 60f, 2_000_000_000L)
        assertEquals(TestTrackLayout.SPAWN_X, engine.vehicleState.position.x, 0.01f)
        assertEquals(TestTrackLayout.SPAWN_Z, engine.vehicleState.position.z, 0.01f)
        assertEquals(0f, engine.vehicleState.speedKmh, 0.01f)
    }

    @Test
    fun cameraControllerChaseAndTopDownStayValid() {
        val state = VehicleState().apply { reset(TestTrackLayout.SPAWN_X, TestTrackLayout.SPAWN_Z, 0f) }
        val cam = CameraController()

        cam.snapToVehicle(state, CameraMode.THIRD_PERSON, ChaseDistance.NEAR)
        val nearDist = hypot(cam.position.x - state.position.x, cam.position.z - state.position.z)
        cam.snapToVehicle(state, CameraMode.THIRD_PERSON, ChaseDistance.FAR)
        val farDist = hypot(cam.position.x - state.position.x, cam.position.z - state.position.z)
        assertTrue("FAR chase distance ($farDist) must exceed NEAR ($nearDist)", farDist > nearDist + 3f)

        cam.snapToVehicle(state, CameraMode.TOP_DOWN, ChaseDistance.MID)
        assertTrue("TOP_DOWN camera should hover overhead", cam.position.y >= 35f)
        assertTrue("TOP_DOWN up vector should orient north-up", cam.up.z < -0.9f)
    }

    @Test
    fun roundaboutCollisionAndTenMinutePhysicsSoakStayFiniteAndBounded() {
        val spec = VehicleCatalog.DEFAULT_COMPACT_SUV
        val physics = VehiclePhysics(CollisionWorld())
        val state = VehicleState()

        // 1. Roundabout stone island collision check
        state.reset(0f, TestTrackLayout.ROUNDABOUT_ISLAND_RADIUS + 4f, 0f)
        repeat(90) { physics.step(state, spec, InputState(throttle = true), 1f / 60f) }
        val distFromCenter = hypot(state.position.x, state.position.z)
        assertTrue("Vehicle must not penetrate roundabout island (dist=$distFromCenter)",
            distFromCenter >= TestTrackLayout.ROUNDABOUT_ISLAND_RADIUS + spec.collisionRadius - 0.1f)

        // 2. 10-minute simulated continuous physics soak (36,000 ticks @ 60 Hz)
        state.reset(TestTrackLayout.SPAWN_X, TestTrackLayout.SPAWN_Z, TestTrackLayout.SPAWN_YAW)
        val maxAllowed = TestTrackLayout.LOOP_RADIUS + TestTrackLayout.WORLD_BOUNDARY_OFFSET - spec.collisionRadius + 0.15f
        for (tick in 0 until 36_000) {
            val phase = (tick / 180) % 5
            val input = when (phase) {
                0 -> InputState(throttle = true)
                1 -> InputState(throttle = true, steerLeft = true)
                2 -> InputState(throttle = true, steerRight = true)
                3 -> InputState(brake = true)
                else -> InputState(reverse = true, steerLeft = true)
            }
            physics.step(state, spec, input, 1f / 60f)
            assertTrue("NaN/Inf detected at tick $tick",
                state.position.x.isFinite() && state.position.z.isFinite() && state.yaw.isFinite() && state.speedKmh.isFinite())
            val dEnd = when {
                state.position.z > TestTrackLayout.STRAIGHT_HALF_Z -> hypot(state.position.x, state.position.z - TestTrackLayout.STRAIGHT_HALF_Z)
                state.position.z < -TestTrackLayout.STRAIGHT_HALF_Z -> hypot(state.position.x, state.position.z + TestTrackLayout.STRAIGHT_HALF_Z)
                else -> kotlin.math.abs(state.position.x)
            }
            assertTrue("Vehicle escaped outer stadium boundary at tick $tick (d=$dEnd > $maxAllowed)", dEnd <= maxAllowed)
        }
    }
}
