package com.example

import com.example.controls.InputState
import com.example.physics.CollisionWorld
import com.example.physics.TestTrackLayout
import com.example.physics.VehiclePhysics
import com.example.vehicle.VehicleCatalog
import com.example.vehicle.VehicleState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VehiclePhysicsUnitTest {

    private val spec = VehicleCatalog.DEFAULT_COMPACT_SUV

    @Test
    fun throttleAcceleratesForwardAlongNegativeZ() {
        val state = VehicleState().apply { reset(TestTrackLayout.SPAWN_X, TestTrackLayout.SPAWN_Z, 0f) }
        val physics = VehiclePhysics(CollisionWorld())
        repeat(60) { physics.step(state, spec, InputState(throttle = true), 1f / 60f) }
        assertTrue("Expected forward speed > 10 m/s, got ${state.forwardSpeed}", state.forwardSpeed > 10f)
        assertTrue("Expected car to move north (-Z)", state.position.z < TestTrackLayout.SPAWN_Z - 5f)
        assertEquals(0f, state.steerAngle, 0.001f)
    }

    @Test
    fun steeringLeftIncreasesYawAndMovesWest() {
        val state = VehicleState().apply { reset(TestTrackLayout.SPAWN_X, TestTrackLayout.SPAWN_Z, 0f) }
        val physics = VehiclePhysics(CollisionWorld())
        repeat(60) { physics.step(state, spec, InputState(throttle = true, steerLeft = true), 1f / 60f) }
        assertTrue("Expected positive yaw when steering left, got ${state.yaw}", state.yaw > 0.1f)
        assertTrue("Expected car to move west (-X)", state.position.x < TestTrackLayout.SPAWN_X - 0.5f)
    }

    @Test
    fun brakeStopsAndReverseMovesSouth() {
        val state = VehicleState().apply { reset(TestTrackLayout.SPAWN_X, TestTrackLayout.SPAWN_Z, 0f) }
        val physics = VehiclePhysics(CollisionWorld())
        repeat(60) { physics.step(state, spec, InputState(throttle = true), 1f / 60f) }
        val fastSpeed = state.forwardSpeed
        repeat(45) { physics.step(state, spec, InputState(brake = true), 1f / 60f) }
        assertTrue("Brake should sharply reduce speed", state.forwardSpeed < fastSpeed * 0.4f)

        state.reset(TestTrackLayout.SPAWN_X, TestTrackLayout.SPAWN_Z, 0f)
        repeat(60) { physics.step(state, spec, InputState(reverse = true), 1f / 60f) }
        assertTrue("Reverse should move backward (+Z)", state.position.z > TestTrackLayout.SPAWN_Z + 1f)
        assertEquals("R", state.gearLabel)
    }

    @Test
    fun outerBoundaryPreventsLeavingStadium() {
        val state = VehicleState().apply { reset(TestTrackLayout.LOOP_RADIUS + 40f, 0f, 0f) }
        val physics = VehiclePhysics(CollisionWorld())
        physics.step(state, spec, InputState(), 1f / 60f)
        val maxAllowed = TestTrackLayout.LOOP_RADIUS + TestTrackLayout.WORLD_BOUNDARY_OFFSET - spec.collisionRadius + 0.05f
        assertTrue("Car X=${state.position.x} should stay within $maxAllowed", state.position.x <= maxAllowed)
    }
}
