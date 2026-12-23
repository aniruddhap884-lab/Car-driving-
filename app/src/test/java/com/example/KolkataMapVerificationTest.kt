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
import com.example.physics.KolkataMapLayout.CityDistrict
import com.example.physics.KolkataMapLayout.RoadAxis
import com.example.physics.TestTrackLayout
import com.example.physics.Vec3
import com.example.physics.VehiclePhysics
import com.example.save.SaveStore
import com.example.ui.MiniMapMath
import com.example.vehicle.VehicleCatalog
import com.example.vehicle.VehicleState
import com.example.world.GameMapId
import com.example.world.GraphicsQuality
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
    fun roadGridIsFullyConnectedWithZeroDeadEndsAcross1500m() {
        assertEquals(750f, KolkataMapLayout.BOUNDARY_HALF, 0.01f)

        // Sample drivable road graph on a 6m grid across [-656..+656] and flood-fill from spawn
        val step = 6f
        val min = -654f
        val max = 654f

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
        assertTrue("Expected large 1.5km road network (> 3000 cells), got ${roadCells.size}", roadCells.size > 3000)

        // Start BFS from spawn (4.8, 46)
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
        assertEquals("Every road cell in 1.5km Kolkata must be connected to spawn", roadCells.size, visited.size)

        // Verify every road corridor connects cleanly at BOTH endpoints (zero dead ends)
        for (c in KolkataMapLayout.roadCorridors) {
            val endA = if (c.axis == RoadAxis.EW) c.minSpan + 2f to c.pos else c.pos to c.minSpan + 2f
            val endB = if (c.axis == RoadAxis.EW) c.maxSpan - 2f to c.pos else c.pos to c.maxSpan - 2f
            assertTrue("Corridor endpoint $endA must lie on an intersection", KolkataMapLayout.isOnIntersection(endA.first, endA.second))
            assertTrue("Corridor endpoint $endB must lie on an intersection", KolkataMapLayout.isOnIntersection(endB.first, endB.second))
        }

        // Verify long uninterrupted straightaway along Southern Ring (z=640) & EM Bypass (x=640)
        for (s in -620..620 step 20) {
            assertTrue("EM Bypass x=640 straight must be drivable at z=$s", KolkataMapLayout.isOnRoad(640f, s.toFloat()))
            assertTrue("Southern Ring z=640 straight must be drivable at x=$s", KolkataMapLayout.isOnRoad(s.toFloat(), 640f))
        }

        // Verify all 5 roundabouts have drivable circular aprons
        assertEquals(5, KolkataMapLayout.roundabouts.size)
        for (rb in KolkataMapLayout.roundabouts) {
            val rMid = (rb.islandRadius + rb.outerRadius) * 0.5f
            assertTrue("${rb.name} North arm drivable", KolkataMapLayout.isOnRoad(rb.cx, rb.cz - rMid))
            assertTrue("${rb.name} South arm drivable", KolkataMapLayout.isOnRoad(rb.cx, rb.cz + rMid))
            assertTrue("${rb.name} East arm drivable", KolkataMapLayout.isOnRoad(rb.cx + rMid, rb.cz))
            assertTrue("${rb.name} West arm drivable", KolkataMapLayout.isOnRoad(rb.cx - rMid, rb.cz))
        }
    }

    @Test
    fun allSevenDistrictsHaveConnectedRoadsAndValidResetPoints() {
        val districtRoadPoints = mapOf(
            CityDistrict.CENTRAL_KOLKATA to (4.8f to 46f),
            CityDistrict.BUSINESS to (460f to -370f),
            CityDistrict.RESIDENTIAL to (-280f to -280f),
            CityDistrict.MARKET to (280f to 182f),
            CityDistrict.PARK to (-280f to 360f),
            CityDistrict.RIVERSIDE to (-540f to -636.5f),
            CityDistrict.SUBURBAN to (640f to 640f)
        )
        assertEquals(CityDistrict.entries.size, districtRoadPoints.size)

        for ((district, pt) in districtRoadPoints) {
            assertEquals("Expected $district at $pt", district, KolkataMapLayout.districtAt(pt.first, pt.second))
            assertTrue("$district coordinate $pt must be on drivable road", KolkataMapLayout.isOnRoad(pt.first, pt.second))
            assertTrue(
                "$district coordinate $pt must be clear of obstacles",
                KolkataMapLayout.isPointClearOfObstacles(pt.first, pt.second, 1.4f)
            )
        }
    }

    @Test
    fun spawnIsSafeAndRoadsClearOfBlocksDividersAndParkedVehicles() {
        val spec = VehicleCatalog.DEFAULT_COMPACT_SUV
        assertTrue("Kolkata spawn must be on road", KolkataMapLayout.isOnRoad(KolkataMapLayout.spawnX, KolkataMapLayout.spawnZ))
        assertTrue(
            "Kolkata spawn must be clear of obstacles",
            KolkataMapLayout.isPointClearOfObstacles(KolkataMapLayout.spawnX, KolkataMapLayout.spawnZ, spec.collisionRadius)
        )

        assertTrue("Expected rich city fleet across 1.5km", KolkataMapLayout.parkedVehicles.size >= 40)
        for (v in KolkataMapLayout.parkedVehicles) {
            val dSpawn = hypot(v.x - KolkataMapLayout.spawnX, v.z - KolkataMapLayout.spawnZ)
            assertTrue("Parked ${v.kind} at (${v.x},${v.z}) too close to spawn ($dSpawn m)", dSpawn > 6.5f)
            for (rb in KolkataMapLayout.roundabouts) {
                val drb = hypot(v.x - rb.cx, v.z - rb.cz)
                assertTrue("Parked ${v.kind} overlaps roundabout ${rb.name}", drb > rb.outerRadius + 1.5f)
            }
        }

        // Ensure no road divider overlaps any roundabout or primary road intersection
        for (div in KolkataMapLayout.roadDividers) {
            val mx = (div.minX + div.maxX) * 0.5f
            val mz = (div.minZ + div.maxZ) * 0.5f
            assertFalse("Divider ($mx,$mz) must not sit inside roundabout", KolkataMapLayout.isOnRoundaboutApron(mx, mz))
        }
    }

    @Test
    fun outerBoundaryBuildingsQuayWallsAndLandmarksResolveCollisions() {
        val res = CollisionResult()
        val r = VehicleCatalog.DEFAULT_COMPACT_SUV.collisionRadius

        // 1. Outer 750m east wall
        val pos = Vec3(775f, 0f, 0f)
        val vel = Vec3(22f, 0f, 0f)
        KolkataMapLayout.resolveCollisions(pos, vel, r, res)
        assertTrue("Outer 750m wall must trigger collision", res.collided)
        assertTrue("Car must stay within boundary", pos.x <= KolkataMapLayout.BOUNDARY_HALF - r + 0.01f)
        assertTrue("Velocity must bounce inward", vel.x < 0f)

        // 2. All 5 roundabout islands collide
        for (rb in KolkataMapLayout.roundabouts) {
            val cPos = Vec3(rb.cx, 0f, rb.cz + 1.5f)
            val cVel = Vec3(0f, 0f, -10f)
            KolkataMapLayout.resolveCollisions(cPos, cVel, r, res)
            assertTrue("${rb.name} island must collide", res.collided)
            assertTrue(
                "Car pushed outside ${rb.name} island",
                hypot(cPos.x - rb.cx, cPos.z - rb.cz) >= rb.islandRadius + r - 0.02f
            )
        }

        // 3. Victoria Memorial block (preserved SW central core) & Hooghly riverfront quay
        val vPos = Vec3(-44f, 0f, 44f)
        val vVel = Vec3(8f, 0f, 8f)
        KolkataMapLayout.resolveCollisions(vPos, vVel, r, res)
        assertTrue("Victoria Memorial block must collide", res.collided)

        val qPos = Vec3(-300f, 0f, -700f)
        val qVel = Vec3(0f, 0f, -12f)
        KolkataMapLayout.resolveCollisions(qPos, qVel, r, res)
        assertTrue("Hooghly riverfront quay barrier must keep vehicle out of river", res.collided)

        // 4. Smart reset from inside blocks across ALL districts returns a clear on-road coordinate
        val testPoints = listOf(
            -44f to 44f,    // Inside Victoria Memorial
            44f to -44f,    // Inside Central NE
            0f to 0f,       // Inside Shahid Minar island
            370f to -370f,  // Inside Business District block
            370f to 135f,   // Inside Market District block
            -370f to 370f,  // Inside Park District block
            -550f to -550f, // Inside Riverside block
            700f to 700f    // Inside outer Suburban corner
        )
        for ((tx, tz) in testPoints) {
            val pt = KolkataMapLayout.nearestTrackPoint(tx, tz)
            assertTrue("Reset ($tx, $tz) -> (${pt[0]}, ${pt[1]}) must be on road", KolkataMapLayout.isOnRoad(pt[0], pt[1]))
            assertTrue("Reset point (${pt[0]}, ${pt[1]}) must be clear of obstacles", KolkataMapLayout.isPointClearOfObstacles(pt[0], pt[1], 1.5f))
        }
    }

    @Test
    fun spatialChunkStreamingLoadsUnloadsRespectsPresetsAndBoundsMemory() {
        for (quality in GraphicsQuality.entries) {
            val world = KolkataCityBuilder.build()
            val streamer = world.chunkStreamer
            assertNotNull("Expanded Kolkata must attach a CityChunkStreamer", streamer)
            streamer!!

            // 1. Prewarm at spawn (CPU-only in Robolectric JVM)
            streamer.prewarmAround(KolkataMapLayout.spawnX, KolkataMapLayout.spawnZ, quality, uploadToGpu = false)
            val initial = streamer.metrics()
            assertEquals(100, initial.totalChunks)
            assertTrue("Expected >= 4 near chunks loaded at spawn (${quality.label}), got ${initial.loadedNearChunks}", initial.loadedNearChunks >= 4)
            assertTrue("Expected spatial streaming to load < 45% of all near chunks at once (${quality.label}), got ${initial.loadedNearChunks}", initial.loadedNearChunks < 45)
            assertTrue("Active vertex memory should remain mobile friendly (< 8 MB), got ${initial.estimatedVramBytes}", initial.estimatedVramBytes < 8L * 1024L * 1024L)

            val (nearTris, farTris) = streamer.totalFarLodTriangleCountSample()
            assertTrue("Far LOD must drastically cut triangles vs near detail (near=$nearTris, far=$farTris)", farTris < nearTris / 3)

            // 2. Drive through all districts incrementally and confirm distant chunks unload cleanly
            val route = listOf(
                460f to -280f,  // Business Hub Rotary
                -460f to -460f, // Riverside Plaza Rotary
                -280f to 460f,  // Park District Rotary
                640f to 640f    // Suburban SE Expressway
            )
            for ((rx, rz) in route) {
                repeat(20) {
                    streamer.updateStreaming(rx, rz, quality, uploadToGpu = false, maxBuildsPerFrame = 3)
                }
                val m = streamer.metrics()
                assertTrue("Near chunks stayed bounded at ($rx,$rz) under ${quality.label}: ${m.loadedNearChunks}", m.loadedNearChunks in 4..44)
                assertTrue("VRAM stayed bounded (< 10 MB) at ($rx,$rz): ${m.estimatedVramBytes}", m.estimatedVramBytes < 10L * 1024L * 1024L)
            }

            if (quality == GraphicsQuality.MEDIUM) {
                val m = streamer.metrics()
                println(
                    "PHASE3_KOLKATA_METRICS: totalChunks=${m.totalChunks}, " +
                        "loadedNear=${m.loadedNearChunks}, loadedFar=${m.loadedFarChunks}, " +
                        "sampleNearTris=$nearTris, sampleFarTris=$farTris, " +
                        "activeVerts=${m.activeVertices}, vramMB=${String.format("%.2f", m.estimatedVramBytes / (1024.0 * 1024.0))}"
                )
            }

            // 3. Release clears all chunks and memory cleanly
            world.release()
            val afterRelease = streamer.metrics()
            assertEquals(0, afterRelease.loadedNearChunks)
            assertEquals(0, afterRelease.loadedFarChunks)
            assertEquals(0, afterRelease.activeVertices)
        }
    }

    @Test
    fun minimapMathMaps1500mCoordinatesCleanly() {
        val scale = MiniMapMath.computeScale(200f, 200f, 8f, MiniMapMath.KOLKATA_RADAR_HALF_M)
        assertTrue(scale > 0f)
        // Player focus always projects to canvas center (100f, 100f)
        assertEquals(100f, MiniMapMath.worldToCanvasX(460f, 460f, 100f, scale), 0.01f)
        assertEquals(100f, MiniMapMath.worldToCanvasY(-280f, -280f, 100f, scale), 0.01f)
        // An avenue 100m ahead (-Z) projects strictly upward on canvas (< 100f)
        assertTrue(MiniMapMath.worldToCanvasY(-380f, -280f, 100f, scale) < 100f)
    }

    @Test
    fun mapSwitchingPersistsAndPreservesTestTrack() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val save = SaveStore(ctx)
        val controls = ControlsManager()
        val engine = GameEngine(save, controls)

        assertEquals(GameMapId.TEST_TRACK, engine.activeMap)
        assertEquals(TestTrackLayout.SPAWN_X, engine.vehicleState.position.x, 0.01f)

        engine.selectMap(GameMapId.KOLKATA)
        assertEquals(GameMapId.KOLKATA, engine.activeMap)
        assertEquals(KolkataMapLayout.spawnX, engine.vehicleState.position.x, 0.01f)
        assertEquals(KolkataMapLayout.spawnZ, engine.vehicleState.position.z, 0.01f)

        engine.startDriving()
        engine.setCameraMode(CameraMode.THIRD_PERSON)
        engine.update(1f / 60f, 1_000_000L)
        assertTrue(engine.cameraController.position.x.isFinite())
        engine.setCameraMode(CameraMode.TOP_DOWN)
        engine.requestResetToStart()
        engine.update(1f / 60f, 17_000_000L)
        assertTrue(engine.cameraController.position.y > 25f)

        val reloaded = GameEngine(SaveStore(ctx), ControlsManager())
        assertEquals(GameMapId.KOLKATA, reloaded.activeMap)
        reloaded.selectMap(GameMapId.TEST_TRACK)
        assertEquals(GameMapId.TEST_TRACK, reloaded.activeMap)
        assertEquals(TestTrackLayout.SPAWN_X, reloaded.vehicleState.position.x, 0.01f)
    }

    @Test
    fun tenMinutePhysicsSoakOn1500mKolkataStaysFiniteAndBounded() {
        val physics = VehiclePhysics(CollisionWorld(), activeMap = KolkataMapLayout)
        val spec = VehicleCatalog.DEFAULT_COMPACT_SUV
        val state = VehicleState().apply {
            reset(KolkataMapLayout.spawnX, KolkataMapLayout.spawnZ, KolkataMapLayout.spawnYaw)
        }
        val fixedDt = 1f / 60f
        val ticks = 60 * 60 * 10 // 10 simulated minutes = 36,000 ticks

        for (i in 0 until ticks) {
            val phase = (i / 240) % 4
            val input = when (phase) {
                0 -> InputState(throttle = true)
                1 -> InputState(throttle = true, steerLeft = (i % 120 < 40))
                2 -> InputState(throttle = true, steerRight = (i % 120 < 40))
                else -> InputState(reverse = (i % 90 < 35), brake = (i % 90 >= 35), steerRight = true)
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
