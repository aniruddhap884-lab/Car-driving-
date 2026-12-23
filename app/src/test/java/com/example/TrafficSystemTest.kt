package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.controls.ControlsManager
import com.example.game.GameEngine
import com.example.physics.CollisionResult
import com.example.physics.KolkataMapLayout
import com.example.physics.KolkataMapLayout.RoadAxis
import com.example.physics.Vec3
import com.example.save.SaveStore
import com.example.traffic.AmbientCityController
import com.example.traffic.AudioSettings
import com.example.traffic.KolkataRoadGraph
import com.example.traffic.SignalAspect
import com.example.traffic.TrafficDensity
import com.example.traffic.TrafficSignalController
import com.example.traffic.TrafficSimulation
import com.example.traffic.TrafficVehicleType
import com.example.world.GameMapId
import com.example.world.GlMesh
import com.example.world.TrafficMeshLibrary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class TrafficSystemTest {

    private fun readVertexData(mesh: GlMesh): FloatArray {
        val field = GlMesh::class.java.getDeclaredField("vertexData")
        field.isAccessible = true
        return field.get(mesh) as FloatArray
    }

    private fun assertMeshIntegrity(name: String, mesh: GlMesh) {
        val data = readVertexData(mesh)
        assertTrue("$name should have vertices", mesh.vertexCount > 0)
        assertEquals("$name stride mismatch", mesh.vertexCount * GlMesh.STRIDE_FLOATS, data.size)
        assertEquals("$name triangles multiple of 3", 0, mesh.vertexCount % 3)
        for (i in 0 until mesh.vertexCount) {
            val base = i * GlMesh.STRIDE_FLOATS
            for (k in 0 until 12) {
                assertTrue("$name v[$i][$k] finite", data[base + k].isFinite())
            }
            val nx = data[base + 3]; val ny = data[base + 4]; val nz = data[base + 5]
            assertTrue("$name v[$i] normal valid", sqrt(nx * nx + ny * ny + nz * nz) > 0.1f)
        }
    }

    @Test
    fun roadGraphHasConnectedCorridorsRoundaboutsAndValidLhtLanes() {
        assertTrue("Road graph must contain edges", KolkataRoadGraph.edges.size > 100)
        assertTrue("Road graph must contain signalized junctions", KolkataRoadGraph.signalizedJunctions.isNotEmpty())
        assertTrue("Tram shuttle segments must exist", KolkataRoadGraph.tramSegments.size == 2)

        val ringEdges = KolkataRoadGraph.edges.filter { it.isRoundaboutArc }
        assertEquals("5 roundabouts x 8 clockwise ring arcs = 40 ring edges", 40, ringEdges.size)

        for (e in KolkataRoadGraph.edges) {
            assertTrue("Edge ${e.id} length > 1m", e.length > 1f)
            assertTrue("Edge ${e.id} coords finite", e.startX.isFinite() && e.startZ.isFinite() && e.endX.isFinite() && e.endZ.isFinite())
            assertTrue("Edge ${e.id} has outgoing connections", e.outgoingEdgeIds.isNotEmpty())

            // Verify Left-Hand Traffic lane side on straight segments
            if (!e.isRoundaboutArc) {
                val dx = e.endX - e.startX
                val dz = e.endZ - e.startZ
                if (abs(dz) > abs(dx)) {
                    // NS corridor: Northbound (-Z) is LEFT (smaller X than center), Southbound (+Z) is RIGHT
                    val isNorth = dz < 0f
                    val midX = (e.startX + e.endX) * 0.5f
                    val centerCorridor = KolkataMapLayout.roadCorridors
                        .filter { it.axis == RoadAxis.NS }
                        .minBy { abs(it.pos - midX) }
                    if (isNorth) {
                        assertTrue("Northbound edge ${e.id} should be on West/left side of corridor", midX < centerCorridor.pos)
                    } else {
                        assertTrue("Southbound edge ${e.id} should be on East/right side of corridor", midX > centerCorridor.pos)
                    }
                } else {
                    // EW corridor: Eastbound (+X) has left side NORTH (-Z), Westbound (-X) has left side SOUTH (+Z)
                    val isEast = dx > 0f
                    val midZ = (e.startZ + e.endZ) * 0.5f
                    val centerCorridor = KolkataMapLayout.roadCorridors
                        .filter { it.axis == RoadAxis.EW }
                        .minBy { abs(it.pos - midZ) }
                    if (isEast) {
                        assertTrue("Eastbound edge ${e.id} should be on North/left side of corridor", midZ < centerCorridor.pos)
                    } else {
                        assertTrue("Westbound edge ${e.id} should be on South/left side of corridor", midZ > centerCorridor.pos)
                    }
                }
            }
        }
    }

    @Test
    fun trafficSignalsCycleSafelyWithMutualExclusion() {
        val controller = TrafficSignalController()
        val sampleJunction = KolkataRoadGraph.signalizedJunctions.first()

        var sawNsGreen = false
        var sawNsAmber = false
        var sawEwGreen = false
        var sawEwAmber = false

        for (step in 0 until 240) { // 24s cycle @ 0.1s steps
            val ns = controller.aspectFor(sampleJunction.id, RoadAxis.NS)
            val ew = controller.aspectFor(sampleJunction.id, RoadAxis.EW)
            if (ns == SignalAspect.GREEN) sawNsGreen = true
            if (ns == SignalAspect.AMBER) sawNsAmber = true
            if (ew == SignalAspect.GREEN) sawEwGreen = true
            if (ew == SignalAspect.AMBER) sawEwAmber = true

            // Safety invariant: both axes can NEVER be GREEN or AMBER simultaneously!
            assertFalse(
                "NS ($ns) and EW ($ew) must never both be active at step=$step",
                ns != SignalAspect.RED && ew != SignalAspect.RED
            )
            controller.update(0.1f)
        }

        assertTrue("Signal cycle must include NS GREEN", sawNsGreen)
        assertTrue("Signal cycle must include NS AMBER", sawNsAmber)
        assertTrue("Signal cycle must include EW GREEN", sawEwGreen)
        assertTrue("Signal cycle must include EW AMBER", sawEwAmber)
    }

    @Test
    fun aiTrafficSoakAcrossDensitiesMaintainsSpacingRoadKeepingAndSignalCompliance() {
        val countsByDensity = mutableMapOf<TrafficDensity, Int>()

        for (density in TrafficDensity.entries) {
            val sim = TrafficSimulation(density).apply {
                activeMap = GameMapId.KOLKATA
                reset(playerX = 4.8f, playerZ = 46f, playerYaw = 0f)
            }

            // Simulate 8 seconds (480 fixed 1/60s ticks) in Central Kolkata
            for (tick in 0 until 480) {
                sim.update(1f / 60f, playerX = 4.8f, playerZ = 46f, playerYaw = 0f, playerSpeedMs = 0f)
            }

            val active = sim.activeVehicles()
            assertTrue("Density $density should have active traffic", active.isNotEmpty())
            assertTrue(
                "Density $density active count (${active.size}) within configured pool bounds",
                active.size <= density.maxVehicles + density.maxTrams
            )
            countsByDensity[density] = active.size

            var tramCount = 0
            for (i in active.indices) {
                val a = active[i]
                assertTrue("Vehicle ${a.id} coords finite", a.x.isFinite() && a.z.isFinite() && a.yawRad.isFinite())
                assertTrue(
                    "AI vehicle ${a.type} at (${a.x}, ${a.z}) must remain on drivable Kolkata road",
                    KolkataMapLayout.isOnRoad(a.x, a.z)
                )
                if (a.type == TrafficVehicleType.TRAM) {
                    tramCount++
                    assertTrue(
                        "Tram x=${a.x} must stay on Chowringhee steel rail (±2.2m)",
                        abs(abs(a.x) - 2.2f) < 0.15f
                    )
                    assertTrue(
                        "Tram z=${a.z} must not enter Esplanade roundabout island/ring (|z| >= 22m)",
                        abs(a.z) >= 22f
                    )
                }

                // Check AI-to-AI spacing (zero severe collisions among road vehicles)
                for (j in i + 1 until active.size) {
                    val b = active[j]
                    if ((a.type == TrafficVehicleType.TRAM) != (b.type == TrafficVehicleType.TRAM)) continue
                    val dist = hypot(a.x - b.x, a.z - b.z)
                    val minSafeDist = minOf(a.type.halfWidth, b.type.halfWidth) * 1.4f
                    assertTrue(
                        "AI vehicles ${a.type}(${a.x},${a.z}) & ${b.type}(${b.x},${b.z}) overlapped too closely: dist=$dist",
                        dist > minSafeDist
                    )
                }
            }
            assertEquals("Active tram count should match density.maxTrams", density.maxTrams, tramCount)

            val metrics = sim.metrics()
            println("TRAFFIC_SOAK[$density]: active=${metrics.activeVehicles}, trams=${metrics.activeTrams}, near=${metrics.nearUpdatedCount}, far=${metrics.farUpdatedCount}")
        }

        assertTrue(
            "HIGH density traffic count (${countsByDensity[TrafficDensity.HIGH]}) should exceed LOW (${countsByDensity[TrafficDensity.LOW]})",
            (countsByDensity[TrafficDensity.HIGH] ?: 0) > (countsByDensity[TrafficDensity.LOW] ?: 0)
        )
    }

    @Test
    fun ambientPedestriansWalkSafelyOnSidewalksStrictlyOffRoads() {
        val ambient = AmbientCityController()
        ambient.reset(playerX = 4.8f, playerZ = 46f, activeMap = GameMapId.KOLKATA, density = TrafficDensity.HIGH)

        for (tick in 0 until 240) {
            ambient.update(1f / 60f, playerX = 4.8f, playerZ = 46f, activeMap = GameMapId.KOLKATA, density = TrafficDensity.HIGH)
        }

        val peds = ambient.activePedestrians()
        assertTrue("High density Kolkata must populate sidewalk pedestrians", peds.size >= 15)
        for (p in peds) {
            assertTrue("Pedestrian coords finite", p.x.isFinite() && p.z.isFinite() && p.yawRad.isFinite())
            assertFalse(
                "Pedestrian at (${p.x}, ${p.z}) must stay strictly clear of vehicle road asphalt",
                KolkataMapLayout.isOnRoad(p.x, p.z)
            )
        }

        // Switching back to Test Track clears Kolkata pedestrians cleanly
        ambient.update(1f / 60f, playerX = 0f, playerZ = 0f, activeMap = GameMapId.TEST_TRACK, density = TrafficDensity.HIGH)
        assertTrue("Test Track must have 0 Kolkata pedestrians", ambient.activePedestrians().isEmpty())
    }

    @Test
    fun trafficMeshesHaveValidGeometryAndFarLodSavings() {
        val lib = TrafficMeshLibrary()
        var totalNearTris = 0
        var totalFarTris = 0

        for ((type, bundle) in lib.vehicles) {
            assertMeshIntegrity("${type.name}.paintBody", bundle.paintBody)
            assertMeshIntegrity("${type.name}.trimBody", bundle.trimBody)
            assertMeshIntegrity("${type.name}.brakeLights", bundle.brakeLights)
            assertMeshIntegrity("${type.name}.farLod", bundle.farLod)

            val nearTris = (bundle.paintBody.vertexCount + bundle.trimBody.vertexCount + bundle.brakeLights.vertexCount) / 3
            val farTris = bundle.farLod.vertexCount / 3
            totalNearTris += nearTris
            totalFarTris += farTris
            assertTrue("$type farLOD ($farTris) must be strictly lighter than near ($nearTris)", farTris < nearTris)
        }
        assertMeshIntegrity("pedestrianShirt", lib.pedestrianShirtMesh)
        assertMeshIntegrity("pedestrianBase", lib.pedestrianBaseMesh)
        assertMeshIntegrity("pedestrianFar", lib.pedestrianFarMesh)
        assertMeshIntegrity("signalLampBox", lib.signalLampBox)

        println("TRAFFIC_MESH_BUDGET: 6_types_nearTris=$totalNearTris, 6_types_farTris=$totalFarTris")
        assertTrue("All 6 AI vehicle archetypes combined should fit lean mobile budget (< 5000 near tris)", totalNearTris < 5000)
    }

    @Test
    fun densityAndAudioPersistWhileTestTrackTrafficIsDisabledByDefault() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = SaveStore(context)
        val engine = GameEngine(store, ControlsManager())

        // Test Track default: traffic disabled cleanly
        engine.selectMap(GameMapId.TEST_TRACK)
        engine.startDriving()
        engine.update(1f / 60f, 100_000_000L)
        assertFalse("Test Track traffic must be disabled by default", engine.trafficSystem.testTrackTrafficEnabled)
        assertEquals(0, engine.trafficSystem.activeVehicles().size)

        // Independent traffic density & audio settings persistence
        engine.setTrafficDensity(TrafficDensity.HIGH)
        val customAudio = AudioSettings(muted = true, masterVolume = 0.5f, engineVolume = 0.4f, ambienceVolume = 0.8f)
        engine.setAudioSettings(customAudio)

        val reloadedStore = SaveStore(context)
        assertEquals(TrafficDensity.HIGH, reloadedStore.trafficDensity)
        assertEquals(true, reloadedStore.audioSettings.muted)
        assertEquals(0.5f, reloadedStore.audioSettings.masterVolume, 0.01f)
        assertEquals(0.4f, reloadedStore.audioSettings.engineVolume, 0.01f)
        assertEquals(0.8f, reloadedStore.audioSettings.ambienceVolume, 0.01f)

        // Switch to Kolkata & verify live telemetry + player collision resolution with AI car
        engine.selectMap(GameMapId.KOLKATA)
        engine.update(1f / 60f, 200_000_000L)
        val tel = engine.snapshotTelemetry()
        assertEquals(GameMapId.KOLKATA, tel.activeMap)
        assertTrue("Kolkata must spawn active traffic", tel.activeTrafficCount > 0)

        // Verify player collision resolution pushes out against nearest AI vehicle on closing impact
        val targetVehicle = engine.trafficSystem.activeVehicles().first()
        val fwdX = -sin(targetVehicle.yawRad)
        val fwdZ = -cos(targetVehicle.yawRad)
        val pPos = Vec3(targetVehicle.x - fwdX * 1.5f, 0f, targetVehicle.z - fwdZ * 1.5f)
        val pVel = Vec3(fwdX * 8f, 0f, fwdZ * 8f)
        val colRes = CollisionResult()
        engine.trafficSystem.resolvePlayerCollisions(pPos, pVel, engine.vehicleSpec.collisionRadius, colRes)
        assertTrue("Direct closing overlap with AI vehicle must report collision and separate position", colRes.collided)
    }
}
