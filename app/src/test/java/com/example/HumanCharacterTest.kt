package com.example

import com.example.character.HumanAnimator
import com.example.character.HumanMeshLibrary
import com.example.character.HumanPoseScratch
import com.example.physics.KolkataMapLayout
import com.example.traffic.AmbientCityController
import com.example.traffic.TrafficDensity
import com.example.world.GameMapId
import com.example.world.GlMesh
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sqrt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class HumanCharacterTest {

    private fun readVertexData(mesh: GlMesh): FloatArray {
        val field = GlMesh::class.java.getDeclaredField("vertexData")
        field.isAccessible = true
        return field.get(mesh) as FloatArray
    }

    private fun assertMeshIntegrity(name: String, mesh: GlMesh) {
        val data = readVertexData(mesh)
        assertTrue("$name must have vertices", mesh.vertexCount > 0)
        assertEquals("$name stride mismatch", mesh.vertexCount * GlMesh.STRIDE_FLOATS, data.size)
        assertEquals("$name triangles multiple of 3", 0, mesh.vertexCount % 3)
        for (i in 0 until mesh.vertexCount) {
            val base = i * GlMesh.STRIDE_FLOATS
            for (k in 0 until 12) {
                assertTrue("$name v[$i][$k] finite", data[base + k].isFinite())
            }
            val nx = data[base + 3]
            val ny = data[base + 4]
            val nz = data[base + 5]
            assertTrue("$name v[$i] normal valid", sqrt(nx * nx + ny * ny + nz * nz) > 0.1f)
        }
    }

    @Test
    fun humanMeshLibraryHasValidProportionsGroundedFeetAndLodBudget() {
        val lib = HumanMeshLibrary()
        lib.torsoStyles.forEachIndexed { idx, mesh ->
            assertMeshIntegrity("torso_$idx", mesh)
        }
        lib.headPelvisMeshes.forEachIndexed { h, row ->
            row.forEachIndexed { s, mesh ->
                assertMeshIntegrity("headPelvis_${h}_$s", mesh)
            }
        }
        assertMeshIntegrity("upperArm", lib.upperArmMesh)
        lib.forearmHandMeshes.forEachIndexed { s, mesh ->
            assertMeshIntegrity("forearmHand_$s", mesh)
        }
        assertMeshIntegrity("thigh", lib.thighMesh)
        assertMeshIntegrity("shinFoot", lib.shinFootMesh)
        assertMeshIntegrity("midLodShirt", lib.midLodShirtMesh)
        assertMeshIntegrity("midLodBody", lib.midLodBodyMesh)
        assertMeshIntegrity("farLod", lib.farLodMesh)

        // Verify standing height ~1.72m and sneaker sole touches y = 0.00m
        val shinData = readVertexData(lib.shinFootMesh)
        var minShinY = Float.POSITIVE_INFINITY
        for (i in 0 until lib.shinFootMesh.vertexCount) {
            val y = shinData[i * GlMesh.STRIDE_FLOATS + 1]
            if (y < minShinY) minShinY = y
        }
        val standingSoleY = HumanMeshLibrary.HIP_Y + HumanMeshLibrary.KNEE_OFFSET_Y + minShinY
        assertTrue("Standing sole bottom should rest within 4mm of y=0 (actual=$standingSoleY)", abs(standingSoleY) < 0.004f)

        val headData = readVertexData(lib.headPelvisMeshes[0][0])
        var maxHeadY = Float.NEGATIVE_INFINITY
        for (i in 0 until lib.headPelvisMeshes[0][0].vertexCount) {
            val y = headData[i * GlMesh.STRIDE_FLOATS + 1]
            if (y > maxHeadY) maxHeadY = y
        }
        assertTrue("Cartoon character height ~1.72m (crown=$maxHeadY)", maxHeadY in 1.65f..1.80f)

        // Triangle budget per full near articulated draw call chain should remain lean for Dimensity 6300
        val nearTriCount = (
            lib.torsoStyles[0].vertexCount +
                lib.headPelvisMeshes[0][0].vertexCount +
                2 * (lib.upperArmMesh.vertexCount + lib.forearmHandMeshes[0].vertexCount) +
                2 * (lib.thighMesh.vertexCount + lib.shinFootMesh.vertexCount)
            ) / 3
        assertTrue("Articulated human triangle budget ($nearTriCount tris) must stay under 1600 tris", nearTriCount < 1600)
    }

    @Test
    fun humanAnimatorSolvesNaturalGaitAndKeepsPlantedFootGrounded() {
        val pose = HumanPoseScratch()

        // 1. Idle posture: upright legs on ground
        HumanAnimator.evaluatePose(0f, 0f, 0.5f, true, 0f, 0f, pose)
        assertEquals(0f, pose.leftHipDeg, 0.001f)
        assertEquals(0f, pose.rightHipDeg, 0.001f)

        // 2. Walk cycle: opposite arm/leg swing & planted foot reaches y = 0
        HumanAnimator.evaluatePose(0.5f, (PI * 0.5).toFloat(), 0f, true, 0f, 0f, pose)
        assertTrue("Left hip swings forward at phase pi/2", pose.leftHipDeg > 15f)
        assertTrue("Right hip swings backward cleanly", pose.rightHipDeg < -15f)
        assertTrue("Right arm counter-swings forward with left leg", pose.rightShoulderDeg > 12f)
        assertTrue("Left arm counter-swings back", pose.leftShoulderDeg < -12f)

        val lReach = 0.41f * cos(Math.toRadians(pose.leftHipDeg.toDouble())).toFloat() +
            0.45f * cos(Math.toRadians((pose.leftHipDeg + pose.leftKneeDeg).toDouble())).toFloat()
        val rReach = 0.41f * cos(Math.toRadians(pose.rightHipDeg.toDouble())).toFloat() +
            0.45f * cos(Math.toRadians((pose.rightHipDeg + pose.rightKneeDeg).toDouble())).toFloat()
        val lowestSoleWorldY = (HumanMeshLibrary.HIP_Y + pose.rootDropY) - max(lReach, rReach)
        assertTrue("Lowest foot must remain flush on y=0 during stride (was $lowestSoleWorldY)", abs(lowestSoleWorldY) < 0.005f)

        // 3. Run has deeper elbow bend and knee flexion than walk
        val walkPose = HumanPoseScratch()
        HumanAnimator.evaluatePose(0.45f, 1.2f, 0f, true, 0f, 0f, walkPose)
        val runPose = HumanPoseScratch()
        HumanAnimator.evaluatePose(1.0f, 1.2f, 0f, true, 0f, 0f, runPose)
        assertTrue("Running bends elbows deeper than walking", runPose.leftElbowDeg > walkPose.leftElbowDeg + 20f)

        // 4. Jump mid-air pose stays finite and tucks limbs
        HumanAnimator.evaluatePose(0.5f, 0f, 0f, false, 3.2f, 0f, pose)
        assertTrue("Airborne leg knee bends cleanly", pose.leftKneeDeg < -30f)
    }

    @Test
    fun ambientPedestriansSpawnWithDiverseOutfitsAndZeroFootSlidePhaseSync() {
        val controller = AmbientCityController()
        controller.reset(4.8f, 46f, GameMapId.KOLKATA, TrafficDensity.HIGH)

        for (step in 0 until 60) {
            controller.update(1f / 30f, 4.8f, 46f, GameMapId.KOLKATA, TrafficDensity.HIGH)
        }
        val peds = controller.activePedestrians()
        assertTrue("Pedestrians should populate Kolkata sidewalks", peds.size >= 16)

        val stylesSeen = mutableSetOf<Int>()
        val colorsSeen = mutableSetOf<Int>()
        val skinsSeen = mutableSetOf<Int>()
        val hairsSeen = mutableSetOf<Int>()
        for (p in peds) {
            assertTrue("Pedestrian must be off vehicle road asphalt", !KolkataMapLayout.isOnRoad(p.x, p.z))
            stylesSeen.add(p.styleVariant)
            colorsSeen.add(p.colorVariant)
            skinsSeen.add(p.skinVariant)
            hairsSeen.add(p.hairVariant)
        }
        assertTrue("Should use diverse clothing styles", stylesSeen.size >= 3)
        assertTrue("Should use diverse shirt colors", colorsSeen.size >= 4)
        assertTrue("Should use diverse skin tones", skinsSeen.size >= 2)
        assertTrue("Should use diverse hairstyles", hairsSeen.size >= 2)
    }

    @Test
    fun playableCharacterWalksRunsJumpsAndSlidesAroundBuildingsAndCar() {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val save = com.example.save.SaveStore(ctx)
        val controls = com.example.controls.ControlsManager()
        val engine = com.example.game.GameEngine(save, controls)

        engine.selectMap(GameMapId.KOLKATA)
        engine.startDriving()
        engine.setOnFootExploreMode(true)
        assertEquals(com.example.character.PlayerControlMode.ON_FOOT, engine.controlMode)

        // 1. Walk forward (-Z) on Kolkata street/sidewalk
        controls.setTouchJoystick(0f, 1f)
        for (i in 0 until 30) {
            engine.update(1f / 30f, i * 33_333_333L)
        }
        val walkSpeed = engine.playerCharacter.horizontalSpeed
        assertTrue("Walk speed should settle near 2.45 m/s (actual=$walkSpeed)", walkSpeed in 2.1f..2.75f)
        assertTrue("Stride phase must advance smoothly with distance", engine.playerCharacter.stridePhaseRad > 2.0f)

        // 2. Toggle sprint -> faster speed + camera pulls back cleanly
        val walkCamDist = engine.cameraController.currentFootDistance
        controls.setTouchRun(true)
        for (i in 30 until 75) {
            engine.update(1f / 30f, i * 33_333_333L)
        }
        val runSpeed = engine.playerCharacter.horizontalSpeed
        assertTrue("Run speed should settle near 5.65 m/s (actual=$runSpeed)", runSpeed > walkSpeed + 2.2f)
        assertTrue("Camera follows further back when sprinting", engine.cameraController.currentFootDistance > walkCamDist + 0.4f)

        // 3. Jump launches off ground cleanly and lands back on road/sidewalk height
        controls.setTouchJoystick(0f, 0f)
        controls.setTouchRun(false)
        controls.triggerJump()
        engine.update(1f / 60f, 3_000_000_000L)
        assertTrue("Jump must leave ground", !engine.playerCharacter.isGrounded)
        assertTrue("Jump height rises above floor", engine.playerCharacter.position.y > 0.05f)
        for (i in 0 until 70) {
            engine.update(1f / 60f, 3_100_000_000L + i * 16_666_667L)
        }
        assertTrue("Character lands back cleanly on ground", engine.playerCharacter.isGrounded)

        // 4. Sidewalk ground height vs road height check
        val physics = com.example.character.PlayerCharacterPhysics()
        assertEquals(0f, physics.groundHeightAt(4.8f, 46f, KolkataMapLayout), 0.001f)
        assertEquals(0.045f, physics.groundHeightAt(12.5f, 46f, KolkataMapLayout), 0.001f)

        // 5. Building collision + parked Breeze S4 collision prevents walking inside geometry
        val charState = com.example.character.PlayerCharacterState()
        val parkedCarPos = com.example.physics.Vec3(4.8f, 0f, 46f)
        charState.reset(4.8f, 0f, 46.2f, 0f) // Slightly overlapping car center
        physics.step(charState, 0f, 0f, false, false, 0f, KolkataMapLayout, null, parkedCarPos, 0f, 1f / 60f)
        val carDist = kotlin.math.hypot(charState.position.x - parkedCarPos.x, charState.position.z - parkedCarPos.z)
        assertTrue("Character must be pushed outside parked Breeze S4 footprint (dist=$carDist)", carDist >= 1.25f)
    }

    @Test
    fun thirdPersonCameraRespectsSensitivityClampsPitchAndAvoidsWalls() {
        val cam = com.example.camera.CameraController()
        val pc = com.example.character.PlayerCharacterState()
        pc.reset(12.5f, 0.045f, 46f, 0f) // Standing on Chowringhee sidewalk near SE block wall at x = 14f
        cam.snapToCharacter(pc)

        cam.applyLookInput(dxUnit = 1.0f, dyUnit = 5.0f, sensitivity = 1.5f)
        assertTrue("Pitch must clamp safely overhead", cam.footPitch <= 0.7201f)
        cam.applyLookInput(dxUnit = 0f, dyUnit = -10.0f, sensitivity = 1.0f)
        assertTrue("Pitch must clamp safely from below", cam.footPitch >= -0.3201f)

        // Rotate camera to point toward West (-X), so camera back (+X) tries to penetrate the SE building at x = 14..74
        cam.alignFootYaw((PI * 0.5).toFloat())
        for (i in 0 until 20) {
            cam.updateOnFoot(pc, KolkataMapLayout, isInterior = false, interiorHalfW = 7f, interiorHalfD = 7f, dt = 0.05f)
        }
        assertTrue("Camera position must stay clear of building wall obstacles", KolkataMapLayout.isPointClearOfObstacles(cam.position.x, cam.position.z, 0.25f))

        // Joystick deadzone & clamping
        val dead = com.example.ui.JoystickMath.normalizeThumbOffset(2f, 2f, 100f)
        assertEquals(0f, dead.first, 0.001f)
        assertEquals(0f, dead.second, 0.001f)
        val fullUp = com.example.ui.JoystickMath.normalizeThumbOffset(0f, -200f, 100f)
        assertEquals(0f, fullUp.first, 0.001f)
        assertEquals(1f, fullUp.second, 0.001f)
    }

    @Test
    fun vehicleExitAndReenterTransitionsRespectObstaclesAndProximity() {
        val ctx = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val save = com.example.save.SaveStore(ctx)
        val controls = com.example.controls.ControlsManager()
        val engine = com.example.game.GameEngine(save, controls)

        engine.selectMap(GameMapId.KOLKATA)
        engine.startDriving()
        assertEquals(com.example.character.PlayerControlMode.IN_VEHICLE, engine.controlMode)

        // Request exit via HUD button -> steps onto safe spot & shows EnterVehicle prompt
        engine.requestExitVehicle()
        engine.update(1f / 60f, 100_000_000L)
        assertEquals(com.example.character.PlayerControlMode.ON_FOOT, engine.controlMode)
        assertEquals(com.example.character.ContextAction.EnterVehicle, engine.activeContextAction)
        assertTrue("Player must spawn outside obstacles", KolkataMapLayout.isPointClearOfObstacles(engine.playerCharacter.position.x, engine.playerCharacter.position.z, 0.42f))

        // Walk far away (> 4.4m) -> prompt disappears
        controls.setTouchJoystick(0f, 1f)
        controls.setTouchRun(true)
        for (i in 1..60) {
            engine.update(1f / 30f, 100_000_000L + i * 33_333_333L)
        }
        assertTrue("Context prompt clears when player walks away from parked car", engine.activeContextAction == null)

        // Walk back near parked car -> prompt reappears & E/Interact re-enters car
        val carX = engine.vehicleState.position.x
        val carZ = engine.vehicleState.position.z
        engine.playerCharacter.reset(carX - 2.3f, 0f, carZ, 0f)
        controls.setTouchJoystick(0f, 0f)
        controls.setTouchRun(false)
        engine.update(1f / 60f, 3_000_000_000L)
        assertEquals(com.example.character.ContextAction.EnterVehicle, engine.activeContextAction)

        controls.triggerInteract()
        engine.update(1f / 60f, 3_020_000_000L)
        assertEquals(com.example.character.PlayerControlMode.IN_VEHICLE, engine.controlMode)
        assertEquals(null, engine.activeContextAction)

        // Confirm driving physics still accelerate normally after re-entering
        controls.setTouchThrottle(true)
        for (i in 0 until 45) {
            engine.update(1f / 60f, 3_040_000_000L + i * 16_666_667L)
        }
        assertTrue("Driving physics accelerate smoothly after re-entering car", engine.vehicleState.speedKmh > 10f)

        // Verify left-side blocked fallback: park close to SE building wall (x = 14) facing South (+Z so driver's left is +X inside building!)
        engine.vehicleState.reset(12.8f, 52f, PI.toFloat())
        val spot = engine.findSafeExitSpot()
        assertTrue("Safe exit spot must fall back away from blocked building wall (x=${spot[0]})", KolkataMapLayout.isPointClearOfObstacles(spot[0], spot[1], 0.42f))
    }
}
