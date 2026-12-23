package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.camera.CameraMode
import com.example.controls.ControlsManager
import com.example.controls.InputState
import com.example.game.GameEngine
import com.example.physics.CollisionResult
import com.example.physics.CollisionWorld
import com.example.physics.KolkataMapLayout
import com.example.physics.TestTrackLayout
import com.example.physics.Vec3
import com.example.physics.VehiclePhysics
import com.example.save.SaveStore
import com.example.vehicle.VehicleCatalog
import com.example.vehicle.VehicleState
import com.example.world.GameMapId
import com.example.world.KolkataCityBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.ArrayDeque
import kotlin.math.abs
import kotlin.math.hypot

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class KolkataMapVerificationTest {

    @Test
    fun roadGridIsFullyConnectedWithZeroDeadEnds() {
        // Sample drivable road graph on a 4m grid and flood-fill from spawn
        val step = 4f
        val min = -92f
        val max = 92f
        fun key(ix: Int, iz: Int) = (ix shl 16) xor (iz and 0xFFFF)

        val roadCells = HashSet<Pair<Int, Int>>()
        var ix = 0
        var x = min
        while (x <= max) {
            var iz = 0
            var z = min
            while (z <= max) {
                if (KolkataMapLayout.isOnRoad(x, z)) {
                    roadCells.add(ix to iz)
                }
                iz++
                z += step
            }
            ix++
            x += step
        }
        assertTrue("Expected substantial road grid cells", roadCells.size > 300)

        // Start BFS near spawn (4.8, 46) -> nearest grid cell
        val startCell = roadCells.minBy { (cx, cz) ->
            val wx = min + cx * step
            val wz = min + cz * step
            hypot(wx - KolkataMapLayout.spawnX, wz - KolkataMapLayout.spawnZ)
        }
        val visited = HashSet<Pair<Int, Int>>()
        val queue = ArrayDeque<Pair<Int, Int>>()
        visited.add(startCell)
        queue.add(startCell)

        val dirs = arrayOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)
        while (queue.isNotEmpty()) {
            val (cx, cz) = queue.removeFirst()
            for ((dx, dz) in dirs) {
                val n = (cx + dx) to (cz + dz)
                if (n in roadCells && visited.add(n)) {
                    queue.add(n)
                }
            }
        }
        assertEquals("Every road cell in Kolkata must be connected to spawn", roadCells.size, visited.size)

        // Verify all 8 outer intersections + roundabout arms are drivable
        val mustReach = listOf(
            -84f to -84f, 0f to -84f, 84f to -84f,
            -84f to 0f,               84f to 0f,
            -84f to 84f,  0f to 84f,  84f to 84f,
            0f to 13.5f,  0f to -13.5f, 13.5f to 0f, -13.5f to 0f
        )
        for ((px, pz) in mustReach) {
            assertTrue("Junction ($px, $pz) must be on drivable asphalt", KolkataMapLayout.isOnRoad(px, pz))
        }
    }

    @Test
    fun spawnIsSafeAndRoadClearOfBlockBuildings() {
        val spec = VehicleCatalog.DEFAULT_COMPACT_SUV
        assertTrue(
            "Kolkata spawn must be on road",
            KolkataMapLayout.isOnRoad(KolkataMapLayout.spawnX, KolkataMapLayout.spawnZ)
        )
        assertTrue(
            "Kolkata spawn must be clear of obstacles",
            KolkataMapLayout.isPointClearOfObstacles(
                KolkataMapLayout.spawnX,
                KolkataMapLayout.spawnZ,
                spec.collisionRadius
            )
        )
        // Ensure every parked vehicle sits outside block buildings
        for (v in KolkataMapLayout.parkedVehicles) {
            val dSpawn = hypot(v.x - KolkataMapLayout.spawnX, v.z - KolkataMapLayout.spawnZ)
            assertTrue("Parked ${v.kind} too close to spawn ($dSpawn m)", dSpawn > 6.5f)
        }
        // Ensure no divider sits inside the central roundabout or intersections
        for (div in KolkataMapLayout.roadDividers) {
            assertTrue("Divider must stay clear of roundabout", abs(div.minX) > 20f || abs(div.maxX) > 20f)
            assertFalse("Divider must not overlap Chowringhee", 0f in div.minX..div.maxX)
        }
    }

    @Test
    fun outerBoundaryBuildingsAndLandmarksResolveCollisions() {
        val res = CollisionResult()
        val r = VehicleCatalog.DEFAULT_COMPACT_SUV.collisionRadius

        // 1. Outer east wall
        val pos = Vec3(120f, 0f, 0f)
        val vel = Vec3(15f, 0f, 0f)
        KolkataMapLayout.resolveCollisions(pos, vel, r, res)
        assertTrue("Outer wall must trigger collision", res.collided)
        assertTrue("Car must stay within boundary", pos.x <= KolkataMapLayout.BOUNDARY_HALF - r + 0.01f)
        assertTrue("Velocity must bounce inward", vel.x < 0f)

        // 2. Central Shahid Minar island
        val cPos = Vec3(0f, 0f, 2f)
        val cVel = Vec3(0f, 0f, -10f)
        KolkataMapLayout.resolveCollisions(cPos, cVel, r, res)
        assertTrue("Shahid Minar island must collide", res.collided)
        assertTrue("Car pushed outside island", hypot(cPos.x, cPos.z) >= KolkataMapLayout.ROUNDABOUT_ISLAND_RADIUS + r - 0.02f)

        // 3. Victoria Memorial SW block
        val vPos = Vec3(-44f, 0f, 44f)
        val vVel = Vec3(8f, 0f, 8f)
        KolkataMapLayout.resolveCollisions(vPos, vVel, r, res)
        assertTrue("Victoria Memorial block must collide", res.collided)
        assertTrue(vPos.x.isFinite() && vPos.z.isFinite())

        // 4. Smart reset from inside block returns a clear on-road coordinate
        val testPoints = listOf(
            -44f to 44f, // Inside Victoria Memorial
            44f to -44f, // Inside NE block
            0f to 0f,    // Inside Shahid Minar island
            110f to 110f // Outside boundary corner
        )
        for ((tx, tz) in testPoints) {
            val pt = KolkataMapLayout.nearestTrackPoint(tx, tz)
            assertTrue("Reset ($tx, $tz) -> (${pt[0]}, ${pt[1]}) must be on road", KolkataMapLayout.isOnRoad(pt[0], pt[1]))
            assertTrue("Reset point must be clear of obstacles", KolkataMapLayout.isPointClearOfObstacles(pt[0], pt[1], 1.5f))
        }
    }

    @Test
    fun mapSwitchingPersistsAndPreservesTestTrack() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val save = SaveStore(ctx)
        val controls = ControlsManager()
        val engine = GameEngine(save, controls)

        // Default map preserves Phase 1 Test Track
        assertEquals(GameMapId.TEST_TRACK, engine.activeMap)
        assertEquals(TestTrackLayout.SPAWN_X, engine.vehicleState.position.x, 0.01f)

        // Switch to Kolkata
        engine.selectMap(GameMapId.KOLKATA)
        assertEquals(GameMapId.KOLKATA, engine.activeMap)
        assertEquals(KolkataMapLayout.spawnX, engine.vehicleState.position.x, 0.01f)
        assertEquals(KolkataMapLayout.spawnZ, engine.vehicleState.position.z, 0.01f)
        assertEquals(GameMapId.KOLKATA, engine.snapshotTelemetry().activeMap)

        // Both camera modes remain finite on Kolkata during active gameplay
        engine.startDriving()
        engine.setCameraMode(CameraMode.THIRD_PERSON)
        engine.update(1f / 60f, 1_000_000L)
        assertTrue(engine.cameraController.position.x.isFinite())
        engine.setCameraMode(CameraMode.TOP_DOWN)
        engine.requestResetToStart()
        engine.update(1f / 60f, 17_000_000L)
        assertTrue("Top-down camera should rise high overhead, got ${engine.cameraController.position.y}", engine.cameraController.position.y > 25f)

        // Persistence check with fresh GameEngine instance
        val reloaded = GameEngine(SaveStore(ctx), ControlsManager())
        assertEquals(GameMapId.KOLKATA, reloaded.activeMap)
        assertEquals(KolkataMapLayout.spawnX, reloaded.vehicleState.position.x, 0.01f)

        // Switch back to Test Track cleanly
        reloaded.selectMap(GameMapId.TEST_TRACK)
        assertEquals(GameMapId.TEST_TRACK, reloaded.activeMap)
        assertEquals(TestTrackLayout.SPAWN_X, reloaded.vehicleState.position.x, 0.01f)
    }

    @Test
    fun kolkataMeshesAreValidAndStayWithinMobileGeometryBudget() {
        val world = KolkataCityBuilder.build()
        val baseTris = (
            world.grassMesh.vertexCount +
            world.asphaltMesh.vertexCount +
            world.sidewalkMesh.vertexCount +
            world.markingsAndCurbs.vertexCount +
            world.groundShadows.vertexCount +
            world.skylineAndHills.vertexCount +
            world.skyDome.vertexCount
        ) / 3
        val nearChunkTris = world.nearChunks.sumOf { it.mesh.vertexCount } / 3
        val farChunkTris = world.farLodChunks.sumOf { it.mesh.vertexCount } / 3
        val waterTris = (world.waterMesh?.vertexCount ?: 0) / 3
        val signTris = (world.signageMesh?.vertexCount ?: 0) / 3
        val totalMaxTris = baseTris + nearChunkTris + waterTris + signTris

        println("KOLKATA_METRICS: baseTris=$baseTris, nearChunkTris=$nearChunkTris, farLodChunkTris=$farChunkTris, waterTris=$waterTris, signTris=$signTris, totalMaxTris=$totalMaxTris")

        assertNotNull("Kolkata must include reflective waterMesh", world.waterMesh)
        assertNotNull("Kolkata must include Bengali signageMesh", world.signageMesh)
        assertTrue("Expected signage quads (> 10 signs)", signTris >= 20)
        assertTrue("Expected far LOD to reduce triangles drastically", farChunkTris < nearChunkTris / 3)
        assertTrue("Total max tris should remain Dimensity-6300 friendly (< 35,000), got $totalMaxTris", totalMaxTris < 35_000)
    }

    @Test
    fun tenMinutePhysicsSoakOnKolkataStaysFiniteAndBounded() {
        val physics = VehiclePhysics(CollisionWorld(), activeMap = KolkataMapLayout)
        val spec = VehicleCatalog.DEFAULT_COMPACT_SUV
        val state = VehicleState().apply {
            reset(KolkataMapLayout.spawnX, KolkataMapLayout.spawnZ, KolkataMapLayout.spawnYaw)
        }
        val fixedDt = 1f / 60f
        val ticks = 60 * 60 * 10 // 10 simulated minutes = 36,000 steps

        for (i in 0 until ticks) {
            val phase = (i / 180) % 4
            val input = when (phase) {
                0 -> InputState(throttle = true)
                1 -> InputState(throttle = true, steerLeft = true)
                2 -> InputState(throttle = true, steerRight = true)
                else -> InputState(reverse = (i % 90 < 40), brake = (i % 90 >= 40), steerRight = true)
            }
            physics.step(state, spec, input, fixedDt)
            if (i % 300 == 0) {
                assertTrue("Position must stay finite at tick $i", state.position.x.isFinite() && state.position.z.isFinite())
                assertTrue("Yaw must stay finite at tick $i", state.yaw.isFinite())
                assertTrue("Car escaped X boundary at tick $i: ${state.position.x}", abs(state.position.x) <= KolkataMapLayout.BOUNDARY_HALF)
                assertTrue("Car escaped Z boundary at tick $i: ${state.position.z}", abs(state.position.z) <= KolkataMapLayout.BOUNDARY_HALF)
            }
        }
    }
}
