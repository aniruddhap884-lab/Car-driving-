package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.character.ContextAction
import com.example.character.PlayerControlMode
import com.example.controls.ControlsManager
import com.example.game.ActiveLifeModal
import com.example.game.GameEngine
import com.example.life.CityLifeCatalog
import com.example.life.InteriorSceneBuilder
import com.example.life.ItemCategory
import com.example.life.PlayerLifeManager
import com.example.life.PurchaseResult
import com.example.physics.KolkataMapLayout
import com.example.save.SaveStore
import com.example.world.GameMapId
import com.example.world.GlMesh
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.abs
import kotlin.math.sqrt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CityLifeTest {

    private fun readVertexData(mesh: GlMesh): FloatArray {
        val field = GlMesh::class.java.getDeclaredField("vertexData")
        field.isAccessible = true
        return field.get(mesh) as FloatArray
    }

    private fun assertValidMesh(name: String, mesh: GlMesh, maxTris: Int) {
        val data = readVertexData(mesh)
        assertTrue("$name must have vertices", mesh.vertexCount > 0)
        assertEquals("$name stride mismatch", mesh.vertexCount * GlMesh.STRIDE_FLOATS, data.size)
        assertEquals("$name must be triangles", 0, mesh.vertexCount % 3)
        val tris = mesh.vertexCount / 3
        assertTrue("$name tri budget ($tris) must be <= $maxTris", tris <= maxTris)
        for (i in 0 until mesh.vertexCount) {
            val b = i * GlMesh.STRIDE_FLOATS
            for (k in 0 until 12) {
                assertTrue("$name v[$i][$k] finite", data[b + k].isFinite())
            }
            val nx = data[b + 3]
            val ny = data[b + 4]
            val nz = data[b + 5]
            assertTrue("$name v[$i] normal valid", sqrt(nx * nx + ny * ny + nz * nz) > 0.1f)
        }
    }

    @Test
    fun allShopAndHomeDoorwaysAreClearOnSidewalksAndOffRoads() {
        for (place in CityLifeCatalog.places) {
            assertFalse(
                "${place.displayName} doorway (${place.doorX}, ${place.doorZ}) should sit on sidewalk, not vehicle road",
                KolkataMapLayout.isOnRoad(place.doorX, place.doorZ)
            )
            assertTrue(
                "${place.displayName} doorway (${place.doorX}, ${place.doorZ}) must be clear of building colliders",
                KolkataMapLayout.isPointClearOfObstacles(place.doorX, place.doorZ, 0.45f)
            )
        }

        val markers = InteriorSceneBuilder.buildExteriorDoorMarkers()
        assertValidMesh("exteriorDoorMarkers", markers, maxTris = 900)
    }

    @Test
    fun allInteriorsBuildLeanValidMeshesAndInteractiveZones() {
        for (place in CityLifeCatalog.places) {
            val scene = InteriorSceneBuilder.build(place)
            assertValidMesh("interior_${place.id}", scene.roomMesh, maxTris = 2200)
            assertTrue("Exit zone must exist in ${place.id}", scene.zones.any { it.action == ContextAction.ExitPlace })
            if (place.id == CityLifeCatalog.PLACE_HOME) {
                assertTrue("Home must have bed zone", scene.zones.any { it.action == ContextAction.HomeBed })
                assertTrue("Home must have wardrobe zone", scene.zones.any { it.action == ContextAction.HomeWardrobe })
                assertTrue("Home must have fridge zone", scene.zones.any { it.action == ContextAction.HomeFridge })
                assertNull("Home should not have a shopkeeper NPC", scene.shopkeeperPos)
            } else {
                assertTrue(
                    "Shop ${place.id} must have shelf/counter zone",
                    scene.zones.any { it.action is ContextAction.ShopShelf }
                )
                assertNotNull("Shop ${place.id} should have a shopkeeper NPC", scene.shopkeeperPos)
            }
        }
    }

    @Test
    fun enterAndExitPlaceRestoresExactExteriorPositionAndSingleInterior() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = SaveStore(context)
        store.selectedMap = GameMapId.KOLKATA
        val engine = GameEngine(store, ControlsManager())
        engine.startDriving()
        engine.setOnFootExploreMode(true)

        val home = CityLifeCatalog.placeById.getValue(CityLifeCatalog.PLACE_HOME)
        engine.playerCharacter.reset(home.doorX, 0.045f, home.doorZ, 0.5f)
        val savedX = engine.playerCharacter.position.x
        val savedZ = engine.playerCharacter.position.z
        val savedYaw = engine.playerCharacter.yaw

        assertTrue("Entering home should succeed", engine.enterPlace(home.id))
        assertEquals(PlayerControlMode.IN_INTERIOR, engine.controlMode)
        assertEquals(home.id, engine.activeInterior?.place?.id)
        assertFalse("Cannot double-enter another interior", engine.enterPlace(CityLifeCatalog.PLACE_GROCERY))

        engine.exitInterior()
        assertEquals(PlayerControlMode.ON_FOOT, engine.controlMode)
        assertNull("Interior must be released/cleared on exit", engine.activeInterior)
        assertTrue(abs(engine.playerCharacter.position.x - savedX) < 0.01f)
        assertTrue(abs(engine.playerCharacter.position.z - savedZ) < 0.01f)
        assertTrue(abs(engine.playerCharacter.yaw - savedYaw) < 0.01f)
    }

    @Test
    fun buyingItemsOutfitsEnergyAndHomeActionsWorkProperly() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = SaveStore(context)
        store.selectedMap = GameMapId.KOLKATA
        store.playerLifeJson = ""
        val engine = GameEngine(store, ControlsManager())
        engine.startDriving()

        assertEquals(PlayerLifeManager.STARTING_MONEY_INR, engine.lifeManager.moneyInr)

        // Buy tea twice -> stacks to x2
        val tea = CityLifeCatalog.itemById.getValue("groc_darjeeling_tea")
        assertTrue(engine.buyShopItem(tea.id) is PurchaseResult.Success)
        assertTrue(engine.buyShopItem(tea.id) is PurchaseResult.Success)
        assertEquals(2, engine.lifeManager.quantityOf(tea.id))
        assertEquals(PlayerLifeManager.STARTING_MONEY_INR - tea.priceInr * 2, engine.lifeManager.moneyInr)

        // Buy outfit -> auto-equips live on 3D character & prevents duplicate purchase
        val kurta = CityLifeCatalog.itemById.getValue("outfit_saffron_kurta")
        assertTrue(engine.buyShopItem(kurta.id) is PurchaseResult.Success)
        assertTrue(engine.lifeManager.isOutfitOwned(kurta.id))
        assertEquals(kurta.id, engine.lifeManager.equippedOutfitId)
        assertEquals(kurta.outfitStyleOrdinal, engine.playerCharacter.styleVariant)
        assertEquals(kurta.shirtColorVariant, engine.playerCharacter.shirtColorVariant)
        assertTrue(engine.buyShopItem(kurta.id) is PurchaseResult.AlreadyOwned)

        // Insufficient funds rejected cleanly
        val boombox = CityLifeCatalog.itemById.getValue("tech_speaker")
        // Spend down remaining money (2500 - 240 - 650 = 1610 -> buy speaker once = 11 left -> second fails)
        assertTrue(engine.buyShopItem(boombox.id) is PurchaseResult.Success)
        assertTrue(engine.buyShopItem(boombox.id) is PurchaseResult.InsufficientFunds)

        // Sprint drains energy softly and never goes negative
        for (i in 0 until 80) {
            engine.lifeManager.drainEnergyForSprint(0.5f)
        }
        assertTrue("Energy should decrease after long sprint", engine.lifeManager.energy < 100f)
        assertTrue("Energy stays clamped >= 0", engine.lifeManager.energy >= 0f)

        // Drinking tea restores energy and decrements stack
        val beforeDrink = engine.lifeManager.energy
        assertTrue(engine.useInventoryItem(tea.id))
        assertEquals(1, engine.lifeManager.quantityOf(tea.id))
        assertTrue(engine.lifeManager.energy > beforeDrink)

        // Home fridge & bed actions
        val beforeFridge = engine.lifeManager.energy
        engine.lifeManager.snackFromFridge()
        assertTrue(engine.lifeManager.energy >= beforeFridge)
        engine.lifeManager.restAtHome()
        assertEquals(100f, engine.lifeManager.energy, 0.001f)

        // Wardrobe modal opens cleanly
        engine.openInventoryModal()
        assertEquals(ActiveLifeModal.Inventory, engine.activeModal)
        engine.closeLifeModal()
        assertNull(engine.activeModal)
    }

    @Test
    fun saveStorePersistsCityLifeAndParkedVehicleAcrossRestart() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val store = SaveStore(context)
        store.selectedMap = GameMapId.KOLKATA
        store.playerLifeJson = ""

        val firstEngine = GameEngine(store, ControlsManager())
        firstEngine.buyShopItem("conv_kulhad_chai")
        firstEngine.buyShopItem("outfit_mint_polo")
        firstEngine.lifeManager.drainEnergyForSprint(12f)
        firstEngine.vehicleState.reset(26.0f, -6.0f, 1.57f)
        firstEngine.persistLifeState()

        val expectedMoney = firstEngine.lifeManager.moneyInr
        val expectedEnergy = firstEngine.lifeManager.energy

        // Simulate fresh app restart reading only from SaveStore
        val restartedStore = SaveStore(context)
        val restartedEngine = GameEngine(restartedStore, ControlsManager())
        assertEquals(expectedMoney, restartedEngine.lifeManager.moneyInr)
        assertEquals(expectedEnergy, restartedEngine.lifeManager.energy, 0.05f)
        assertEquals(1, restartedEngine.lifeManager.quantityOf("conv_kulhad_chai"))
        assertTrue(restartedEngine.lifeManager.isOutfitOwned("outfit_mint_polo"))
        assertEquals("outfit_mint_polo", restartedEngine.lifeManager.equippedOutfitId)
        assertEquals(
            CityLifeCatalog.itemById.getValue("outfit_mint_polo").shirtColorVariant,
            restartedEngine.playerCharacter.shirtColorVariant
        )
        assertEquals(26.0f, restartedEngine.vehicleState.position.x, 0.05f)
        assertEquals(-6.0f, restartedEngine.vehicleState.position.z, 0.05f)
    }
}
