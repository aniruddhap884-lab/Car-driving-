package com.example.life

import com.example.character.ContextAction
import com.example.physics.AabbObstacle
import com.example.physics.CollisionResult
import com.example.physics.MapLayout
import com.example.physics.Vec3
import com.example.physics.resolveAabbObstacle
import com.example.world.CinematicArtPalette
import com.example.world.GameMapId
import com.example.world.GlMesh
import com.example.world.MeshBuilder
import kotlin.math.PI
import kotlin.math.hypot

data class InteriorZone(
    val x: Float,
    val z: Float,
    val radius: Float,
    val action: ContextAction
)

/**
 * Single on-demand loaded interior scene for either one Kolkata shop or the player's home.
 * Strictly releases GPU memory when the player exits back to the open city.
 */
class ActiveInteriorScene(
    val place: PlaceSpec,
    val roomMesh: GlMesh,
    val obstacles: List<AabbObstacle>,
    val zones: List<InteriorZone>,
    val shopkeeperPos: Vec3?,
    val shopkeeperYawRad: Float
) : MapLayout {
    override val id: GameMapId = GameMapId.KOLKATA
    override val spawnX: Float = 0f
    override val spawnZ: Float = place.roomHalfD - 1.35f
    override val spawnYaw: Float = 0f
    override val worldHalfW: Float = place.roomHalfW
    override val worldHalfH: Float = place.roomHalfD

    override fun isOnRoad(x: Float, z: Float): Boolean = true

    override fun nearestTrackPoint(x: Float, z: Float): FloatArray = floatArrayOf(0f, place.roomHalfD - 1.35f, 0f)

    override fun resolveCollisions(pos: Vec3, vel: Vec3, vehicleRadius: Float, result: CollisionResult) {
        result.collided = false
        val limitX = place.roomHalfW - vehicleRadius - 0.16f
        val limitZ = place.roomHalfD - vehicleRadius - 0.16f
        if (pos.x < -limitX) {
            pos.x = -limitX
            if (vel.x < 0f) vel.x = 0f
            result.collided = true
        } else if (pos.x > limitX) {
            pos.x = limitX
            if (vel.x > 0f) vel.x = 0f
            result.collided = true
        }
        if (pos.z < -limitZ) {
            pos.z = -limitZ
            if (vel.z < 0f) vel.z = 0f
            result.collided = true
        } else if (pos.z > limitZ) {
            pos.z = limitZ
            if (vel.z < 0f) vel.z = 0f
            result.collided = true
        }
        for (i in obstacles.indices) {
            resolveAabbObstacle(pos, vel, vehicleRadius, obstacles[i], restitution = 0f, result = result)
        }
    }

    fun findNearestZone(x: Float, z: Float): ContextAction? {
        var best: InteriorZone? = null
        var bestDistSq = Float.MAX_VALUE
        for (zone in zones) {
            val dx = x - zone.x
            val dz = z - zone.z
            val dSq = dx * dx + dz * dz
            if (dSq <= zone.radius * zone.radius && dSq < bestDistSq) {
                bestDistSq = dSq
                best = zone
            }
        }
        return best?.action
    }

    fun release() {
        roomMesh.release()
    }
}

/**
 * Builds stylized soft-cartoon 3D shop & home interiors on demand (<= 1 active room in RAM).
 */
object InteriorSceneBuilder {

    fun buildExteriorDoorMarkers(): GlMesh {
        val m = MeshBuilder(512)
        for (p in CityLifeCatalog.places) {
            // Soft glowing doormat disc / pad on the sidewalk
            m.addBox(p.doorX, 0.068f, p.doorZ, 1.85f, 0.04f, 1.35f, p.markerColorHex)
            m.addBox(p.doorX, 0.078f, p.doorZ, 1.40f, 0.03f, 0.95f, 0xFFFFFBF2.toInt())

            // Two crisp little awning posts + pastel overhead canopy strip facing the sidewalk
            val nx = -kotlin.math.sin(p.facingYawRad)
            val nz = -kotlin.math.cos(p.facingYawRad)
            val backX = p.doorX - nx * 0.85f
            val backZ = p.doorZ - nz * 0.85f
            val isNsFacing = kotlin.math.abs(nz) > kotlin.math.abs(nx)
            val canopyW = if (isNsFacing) 3.4f else 1.6f
            val canopyD = if (isNsFacing) 1.6f else 3.4f
            m.addSoftBox(backX, 3.05f, backZ, canopyW, 0.34f, canopyD, p.markerColorHex, bevel = 0.06f)
            // Soft floating diamond beacon above canopy so players spot enterable doors immediately
            m.addCylinderY(p.doorX, 3.65f, p.doorZ, 0.24f, 0.04f, 0.42f, 4, p.markerColorHex)
            m.addCylinderY(p.doorX, 3.25f, p.doorZ, 0.04f, 0.24f, 0.42f, 4, p.markerColorHex)
        }
        return m.build()
    }

    fun build(place: PlaceSpec): ActiveInteriorScene {
        val m = MeshBuilder(1400)
        val hw = place.roomHalfW
        val hd = place.roomHalfD
        val wallH = 3.6f

        val floorA: Int
        val floorB: Int
        val wallCol: Int
        val accentCol = place.markerColorHex

        when (place.type) {
            PlaceType.GROCERY_STORE -> {
                floorA = 0xFFEFE9DE.toInt(); floorB = 0xFFDAD1C2.toInt(); wallCol = 0xFFF7F2E8.toInt()
            }
            PlaceType.CONVENIENCE_STORE -> {
                floorA = 0xFFF1ECE1.toInt(); floorB = 0xFFE1D6C4.toInt(); wallCol = 0xFFFFF6E4.toInt()
            }
            PlaceType.CLOTHING_STORE -> {
                floorA = 0xFFD7B795.toInt(); floorB = 0xFFCBA682.toInt(); wallCol = 0xFFF7EEF2.toInt()
            }
            PlaceType.ELECTRONICS_STORE -> {
                floorA = 0xFFE0E7EE.toInt(); floorB = 0xFFCFD8E3.toInt(); wallCol = 0xFFEEF4F8.toInt()
            }
            PlaceType.PLAYER_HOME -> {
                floorA = 0xFFD6AE84.toInt(); floorB = 0xFFC59B71.toInt(); wallCol = 0xFFFAF1E2.toInt()
            }
        }

        // Checkered warm tiled/wood floor
        val tileStep = 1.6f
        val nxCount = ((hw * 2f) / tileStep).toInt().coerceAtLeast(1)
        val nzCount = ((hd * 2f) / tileStep).toInt().coerceAtLeast(1)
        val tw = (hw * 2f) / nxCount
        val td = (hd * 2f) / nzCount
        for (ix in 0 until nxCount) {
            for (iz in 0 until nzCount) {
                val cx = -hw + (ix + 0.5f) * tw
                val cz = -hd + (iz + 0.5f) * td
                val col = if ((ix + iz) and 1 == 0) floorA else floorB
                m.addBox(cx, -0.05f, cz, tw, 0.10f, td, col)
            }
        }

        // Four cozy room walls + baseboard trim + warm ceiling cornice
        val trimCol = CinematicArtPalette.CURB_TERRACOTTA
        // Back wall (-Z)
        m.addBox(0f, wallH * 0.5f, -hd, hw * 2f, wallH, 0.24f, wallCol)
        m.addBox(0f, 0.12f, -hd + 0.14f, hw * 2f, 0.24f, 0.06f, trimCol)
        m.addBox(0f, wallH - 0.14f, -hd + 0.14f, hw * 2f, 0.20f, 0.08f, accentCol)
        // Front wall (+Z) with centered doorway
        m.addBox(-hw * 0.5f - 0.55f, wallH * 0.5f, hd, hw - 1.1f, wallH, 0.24f, wallCol)
        m.addBox(hw * 0.5f + 0.55f, wallH * 0.5f, hd, hw - 1.1f, wallH, 0.24f, wallCol)
        m.addBox(0f, 3.05f, hd, 2.2f, 1.1f, 0.24f, wallCol)
        // Door frame & warm glowing exit mat
        m.addBox(-1.12f, 1.25f, hd - 0.08f, 0.16f, 2.5f, 0.22f, 0xFF6B4C35.toInt())
        m.addBox(1.12f, 1.25f, hd - 0.08f, 0.16f, 2.5f, 0.22f, 0xFF6B4C35.toInt())
        m.addBox(0f, 2.52f, hd - 0.08f, 2.40f, 0.18f, 0.22f, 0xFF6B4C35.toInt())
        m.addBox(0f, 0.025f, hd - 0.85f, 2.1f, 0.05f, 1.1f, 0xFF34D399.toInt())

        // Left & Right walls
        m.addBox(-hw, wallH * 0.5f, 0f, 0.24f, wallH, hd * 2f, wallCol)
        m.addBox(-hw + 0.14f, 0.12f, 0f, 0.06f, 0.24f, hd * 2f, trimCol)
        m.addBox(hw, wallH * 0.5f, 0f, 0.24f, wallH, hd * 2f, wallCol)
        m.addBox(hw - 0.14f, 0.12f, 0f, 0.06f, 0.24f, hd * 2f, trimCol)

        // Bright sunlit ceiling strips
        m.addBox(0f, wallH, 0f, hw * 2f, 0.16f, hd * 2f, 0xFFFDFBF6.toInt())
        m.addBox(0f, wallH - 0.09f, -1.5f, hw * 1.1f, 0.04f, 0.55f, 0xFFFFF4D2.toInt())
        m.addBox(0f, wallH - 0.09f, 1.8f, hw * 1.1f, 0.04f, 0.55f, 0xFFFFF4D2.toInt())

        val obstacles = mutableListOf<AabbObstacle>()
        val zones = mutableListOf<InteriorZone>()
        zones.add(InteriorZone(0f, hd - 0.95f, 1.65f, ContextAction.ExitPlace))

        var shopkeeperPos: Vec3? = null
        val shopkeeperYaw = PI.toFloat() // Faces South (+Z) toward entering customer

        if (place.type == PlaceType.PLAYER_HOME) {
            // Cozy Bed (left back corner)
            m.addSoftBox(-hw + 1.65f, 0.34f, -hd + 1.85f, 2.25f, 0.42f, 2.75f, 0xFF7D5A3B.toInt(), bevel = 0.05f)
            m.addSoftBox(-hw + 1.65f, 0.58f, -hd + 1.85f, 2.12f, 0.26f, 2.58f, 0xFFF8F5EE.toInt(), bevel = 0.08f)
            m.addSoftBox(-hw + 1.65f, 0.64f, -hd + 2.35f, 2.14f, 0.18f, 1.55f, 0xFF5D92C6.toInt(), bevel = 0.08f)
            m.addSoftBox(-hw + 1.15f, 0.78f, -hd + 0.85f, 0.78f, 0.20f, 0.50f, 0xFFFFFBF2.toInt(), bevel = 0.10f)
            m.addSoftBox(-hw + 2.15f, 0.78f, -hd + 0.85f, 0.78f, 0.20f, 0.50f, 0xFFFFFBF2.toInt(), bevel = 0.10f)
            obstacles.add(AabbObstacle(-hw + 0.45f, -hw + 2.85f, -hd + 0.40f, -hd + 3.25f))
            zones.add(InteriorZone(-hw + 3.25f, -hd + 2.0f, 1.85f, ContextAction.HomeBed))

            // Wardrobe (right back wall)
            m.addSoftBox(hw - 1.35f, 1.15f, -hd + 0.90f, 2.0f, 2.3f, 0.85f, 0xFF8E6340.toInt(), bevel = 0.04f)
            m.addBox(hw - 1.38f, 1.15f, -hd + 1.34f, 0.05f, 2.1f, 0.04f, 0xFF5B3E28.toInt())
            m.addBox(hw - 1.55f, 1.15f, -hd + 1.38f, 0.06f, 0.24f, 0.06f, 0xFFD4AF5A.toInt())
            m.addBox(hw - 1.15f, 1.15f, -hd + 1.38f, 0.06f, 0.24f, 0.06f, 0xFFD4AF5A.toInt())
            obstacles.add(AabbObstacle(hw - 2.35f, hw - 0.35f, -hd + 0.40f, -hd + 1.40f))
            zones.add(InteriorZone(hw - 1.35f, -hd + 2.1f, 1.85f, ContextAction.HomeWardrobe))

            // Fridge & Kitchen Counter (right side wall)
            m.addSoftBox(hw - 0.85f, 1.05f, 1.3f, 0.92f, 2.1f, 0.92f, 0xFFD9EEF5.toInt(), bevel = 0.06f)
            m.addSoftBox(hw - 0.85f, 0.50f, 2.75f, 0.92f, 1.0f, 1.75f, 0xFFEFE4D0.toInt(), bevel = 0.04f)
            m.addBox(hw - 0.85f, 1.02f, 2.75f, 0.98f, 0.08f, 1.82f, 0xFF596470.toInt())
            obstacles.add(AabbObstacle(hw - 1.35f, hw - 0.2f, 0.78f, 3.65f))
            zones.add(InteriorZone(hw - 2.0f, 1.5f, 1.9f, ContextAction.HomeFridge))

            // Cozy Rug & Sofa
            m.addBox(-1.6f, 0.02f, 1.9f, 3.4f, 0.04f, 2.2f, 0xFFD88B68.toInt())
            m.addSoftBox(-hw + 1.1f, 0.45f, 1.9f, 1.15f, 0.72f, 2.5f, 0xFF4F82A6.toInt(), bevel = 0.08f)
            m.addSoftBox(-hw + 0.72f, 0.85f, 1.9f, 0.36f, 0.58f, 2.5f, 0xFF447191.toInt(), bevel = 0.08f)
            obstacles.add(AabbObstacle(-hw + 0.45f, -hw + 1.75f, 0.65f, 3.15f))
        } else {
            // Back checkout counter + shopkeeper NPC standing warmly behind it
            m.addSoftBox(0f, 0.54f, -hd + 2.1f, 4.6f, 1.08f, 0.92f, 0xFF7B573A.toInt(), bevel = 0.05f)
            m.addBox(0f, 1.10f, -hd + 2.1f, 4.8f, 0.08f, 1.06f, accentCol)
            // Tiny cash register
            m.addSoftBox(1.1f, 1.28f, -hd + 2.05f, 0.55f, 0.30f, 0.42f, 0xFF2D3748.toInt(), bevel = 0.04f)
            obstacles.add(AabbObstacle(-2.45f, 2.45f, -hd + 1.5f, -hd + 2.65f))
            zones.add(InteriorZone(0f, -hd + 3.4f, 2.35f, ContextAction.ShopShelf(place.id, place.displayName)))
            shopkeeperPos = Vec3(0f, 0f, -hd + 1.05f)

            // Left & right stocked shelves/racks tailored visually to the shop type
            val shelfPalette = when (place.type) {
                PlaceType.GROCERY_STORE -> intArrayOf(0xFFF39C12.toInt(), 0xFF2ECC71.toInt(), 0xFFE74C3C.toInt(), 0xFFF1C40F.toInt())
                PlaceType.CONVENIENCE_STORE -> intArrayOf(0xFF3498DB.toInt(), 0xFFF39C12.toInt(), 0xFFE84393.toInt(), 0xFF27AE60.toInt())
                PlaceType.CLOTHING_STORE -> intArrayOf(0xFF3D7AB8.toInt(), 0xFFE8A44F.toInt(), 0xFF8E6EB8.toInt(), 0xFF4CA88B.toInt())
                else -> intArrayOf(0xFF1E293B.toInt(), 0xFF38BDF8.toInt(), 0xFF64748B.toInt(), 0xFF0EA5E9.toInt())
            }
            for (side in floatArrayOf(-1f, 1f)) {
                val sx = side * (hw - 1.1f)
                m.addSoftBox(sx, 1.05f, 0.25f, 1.05f, 2.1f, 4.6f, 0xFF8F6B4B.toInt(), bevel = 0.04f)
                for (row in 0..2) {
                    val py = 0.55f + row * 0.62f
                    for (col in 0..3) {
                        val pz = -1.4f + col * 1.1f
                        val c = shelfPalette[(row + col) % shelfPalette.size]
                        m.addSoftBox(sx - side * 0.36f, py, pz, 0.42f, 0.36f, 0.72f, c, bevel = 0.05f)
                    }
                }
                val minX = if (side < 0f) -hw else hw - 1.7f
                val maxX = if (side < 0f) -hw + 1.7f else hw
                obstacles.add(AabbObstacle(minX, maxX, -2.1f, 2.6f))
                zones.add(InteriorZone(sx - side * 1.65f, 0.25f, 2.0f, ContextAction.ShopShelf(place.id, place.displayName)))
            }
        }

        return ActiveInteriorScene(
            place = place,
            roomMesh = m.build(),
            obstacles = obstacles,
            zones = zones,
            shopkeeperPos = shopkeeperPos,
            shopkeeperYawRad = shopkeeperYaw
        )
    }
}
