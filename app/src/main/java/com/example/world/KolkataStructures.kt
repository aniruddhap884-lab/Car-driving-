package com.example.world

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Reusable Kolkata architectural, monument, street furniture, and Bengali signboard builders.
 * Every building emits both a detailed near mesh and a compact far-LOD silhouette.
 */
object KolkataStructures {

    /**
     * Adds a textured signboard quad sampled from the 2x4 Kolkata Signage Atlas.
     * Note: GLUtils.texImage2D maps v=0 to the TOP of the bitmap and v=1 to the BOTTOM.
     * Atlas slots:
     *   0 = Park Street, 1 = Esplanade, 2 = Victoria, 3 = Howrah Bridge
     *   4 = Tea Stall,   5 = Sweets,    6 = Book House, 7 = Tram Stop
     */
    fun addSignBoard(
        target: MeshBuilder,
        cx: Float, cy: Float, cz: Float,
        width: Float, height: Float,
        facingDir: Int, // 0=+Z (South), 1=-Z (North), 2=+X (East), 3=-X (West)
        slot: Int
    ) {
        val col = slot % 2
        val row = slot / 2
        val u0 = col * 0.5f + 0.008f
        val u1 = (col + 1) * 0.5f - 0.008f
        val vTop = row * 0.25f + 0.012f
        val vBot = (row + 1) * 0.25f - 0.012f

        val hw = width * 0.5f
        val hh = height * 0.5f
        when (facingDir) {
            0 -> target.addQuad(
                cx - hw, cy - hh, cz, cx + hw, cy - hh, cz,
                cx + hw, cy + hh, cz, cx - hw, cy + hh, cz,
                0xFFFFFFFF.toInt(),
                u1 = u0, v1 = vBot, u2 = u1, v2 = vBot, u3 = u1, v3 = vTop, u4 = u0, v4 = vTop
            )
            1 -> target.addQuad(
                cx + hw, cy - hh, cz, cx - hw, cy - hh, cz,
                cx - hw, cy + hh, cz, cx + hw, cy + hh, cz,
                0xFFFFFFFF.toInt(),
                u1 = u0, v1 = vBot, u2 = u1, v2 = vBot, u3 = u1, v3 = vTop, u4 = u0, v4 = vTop
            )
            2 -> target.addQuad(
                cx, cy - hh, cz + hw, cx, cy - hh, cz - hw,
                cx, cy + hh, cz - hw, cx, cy + hh, cz + hw,
                0xFFFFFFFF.toInt(),
                u1 = u0, v1 = vBot, u2 = u1, v2 = vBot, u3 = u1, v3 = vTop, u4 = u0, v4 = vTop
            )
            else -> target.addQuad(
                cx, cy - hh, cz - hw, cx, cy - hh, cz + hw,
                cx, cy + hh, cz + hw, cx, cy + hh, cz - hw,
                0xFFFFFFFF.toInt(),
                u1 = u0, v1 = vBot, u2 = u1, v2 = vBot, u3 = u1, v3 = vTop, u4 = u0, v4 = vTop
            )
        }
    }

    /**
     * Iconic Kolkata Colonial / Writers' Building inspired architecture:
     * terracotta-red or ochre stucco body, cream Corinthian pilasters, recessed dark windows
     * with classic green louvered shutters, ground veranda cornice, and pediment rooftop.
     */
    fun addColonialBuilding(
        detail: MeshBuilder,
        farLod: MeshBuilder,
        cx: Float, cz: Float,
        w: Float, d: Float,
        floors: Int,
        wallColor: Int,
        trimColor: Int = CinematicArtPalette.CREAM_PLASTER,
        shutterColor: Int = CinematicArtPalette.SHUTTER_TEAL_GREEN,
        hasPediment: Boolean = true
    ) {
        val floorH = 3.8f
        val h = floors * floorH
        val plinthH = 0.8f
        // Rounded sandstone plinth & chamfered colonial hull
        detail.addSoftBox(cx, plinthH * 0.5f, cz, w + 0.55f, plinthH, d + 0.55f, CinematicArtPalette.WARM_LIMESTONE, bevel = 0.45f, bottomAo = 0.74f, topAo = 0.94f)
        detail.addSoftBox(cx, plinthH + h * 0.5f, cz, w, h, d, wallColor, bevel = 0.45f, bottomAo = 0.82f, topAo = 1f)
        farLod.addSoftBox(cx, (plinthH + h) * 0.5f, cz, w, plinthH + h, d, wallColor, bevel = 0.45f, bottomAo = 0.84f, topAo = 1f)

        // Cream horizontal cornices & softly rounded parapet cap
        for (f in 1..floors) {
            val y = plinthH + f * floorH
            detail.addSoftBox(cx, y, cz, w + 0.45f, 0.32f, d + 0.45f, trimColor, bevel = 0.42f, bottomAo = 0.88f, topAo = 1f)
        }
        detail.addSoftBox(cx, plinthH + h + 0.55f, cz, w + 0.15f, 0.95f, d + 0.15f, wallColor, bevel = 0.42f, bottomAo = 0.90f, topAo = 1f)
        detail.addSoftBox(cx, plinthH + h + 1.05f, cz, w + 0.42f, 0.22f, d + 0.42f, trimColor, bevel = 0.40f)

        if (hasPediment) {
            val py = plinthH + h + 1.15f
            val pw = (w * 0.42f).coerceIn(5f, 14f)
            detail.addTaperedBox(cx, py, cz + d * 0.5f - 0.8f, pw, 1.4f, 0.8f, 1.0f, 2.2f, color = trimColor)
            detail.addTaperedBox(cx, py, cz - d * 0.5f + 0.8f, pw, 1.4f, 0.8f, 1.0f, 2.2f, color = trimColor)
        }

        val colsX = ((w - 2.6f) / 4.2f).toInt().coerceIn(2, 7)
        val winGlass = CinematicArtPalette.WINDOW_SOFT_SLATE
        for (f in 0 until floors) {
            val wy = plinthH + f * floorH + floorH * 0.50f
            for (c in 0 until colsX) {
                val tx = if (colsX == 1) 0f else (c / (colsX - 1f) - 0.5f) * (w - 4.2f)
                for (dir in floatArrayOf(-1f, 1f)) {
                    val fz = cz + dir * (d * 0.5f + 0.08f)
                    detail.addBox(cx + tx, wy, fz, 1.45f, 1.95f, 0.12f, winGlass)
                    detail.addBox(cx + tx - 0.92f, wy, fz, 0.34f, 1.98f, 0.16f, shutterColor)
                    detail.addBox(cx + tx + 0.92f, wy, fz, 0.34f, 1.98f, 0.16f, shutterColor)
                    // Soft window sill cap
                    detail.addBox(cx + tx, wy + 1.05f, fz, 2.05f, 0.18f, 0.22f, trimColor)
                }
            }
        }
        val pilasterCount = (colsX / 2 + 1).coerceAtLeast(2)
        for (i in 0..pilasterCount) {
            val px = cx + (i.toFloat() / pilasterCount - 0.5f) * (w - 1.2f)
            detail.addBox(px, plinthH + h * 0.5f, cz + d * 0.5f + 0.16f, 0.58f, h, 0.34f, trimColor, 0.85f, 1f)
            detail.addBox(px, plinthH + h * 0.5f, cz - d * 0.5f - 0.16f, 0.58f, h, 0.34f, trimColor, 0.85f, 1f)
        }
        val colsZ = ((d - 2.6f) / 4.8f).toInt().coerceIn(2, 5)
        for (f in 0 until floors) {
            val wy = plinthH + f * floorH + floorH * 0.50f
            for (c in 0 until colsZ) {
                val tz = (c / (colsZ - 1f) - 0.5f) * (d - 4.4f)
                for (dir in floatArrayOf(-1f, 1f)) {
                    val fx = cx + dir * (w * 0.5f + 0.08f)
                    detail.addBox(fx, wy, cz + tz, 0.12f, 1.90f, 1.40f, winGlass)
                    detail.addBox(fx, wy, cz + tz - 0.88f, 0.16f, 1.94f, 0.30f, shutterColor)
                    detail.addBox(fx, wy, cz + tz + 0.88f, 0.16f, 1.94f, 0.30f, shutterColor)
                }
            }
        }
    }

    /**
     * Traditional pastel North-Kolkata mansion with rounded corners, wrought-iron balconies,
     * soft awning, rooftop water tank, and vibrant character.
     */
    fun addOldKolkataShopHouse(
        detail: MeshBuilder,
        farLod: MeshBuilder,
        cx: Float, cz: Float,
        w: Float, d: Float,
        floors: Int,
        wallColor: Int,
        awningColor: Int,
        shopFacingDir: Int // 0=+Z, 1=-Z, 2=+X, 3=-X
    ) {
        val h = floors * 3.4f
        detail.addSoftBox(cx, h * 0.5f, cz, w, h, d, wallColor, bevel = 0.42f, bottomAo = 0.80f, topAo = 1f)
        farLod.addSoftBox(cx, h * 0.5f, cz, w, h, d, wallColor, bevel = 0.42f, bottomAo = 0.84f, topAo = 1f)
        detail.addSoftBox(cx, h + 0.3f, cz, w + 0.25f, 0.65f, d + 0.25f, CinematicArtPalette.WARM_LIMESTONE, bevel = 0.38f)
        detail.addSoftBox(cx - w * 0.18f, h + 1.45f, cz - d * 0.15f, 2.8f, 2.2f, 2.8f, wallColor, bevel = 0.25f)
        detail.addCylinderY(cx + w * 0.22f, h + 0.62f, cz + d * 0.18f, 0.78f, 0.78f, 1.35f, 8, CinematicArtPalette.KOLKATA_BLUE)

        val shopGlow = 0xFF473E34.toInt()
        val glassCol = CinematicArtPalette.WINDOW_SOFT_SLATE
        when (shopFacingDir) {
            0 -> {
                detail.addBox(cx, 1.7f, cz + d * 0.5f + 0.08f, w * 0.80f, 2.7f, 0.18f, shopGlow)
                detail.addSoftBox(cx, 3.25f, cz + d * 0.5f + 1.05f, w * 0.86f, 0.26f, 2.0f, awningColor, bevel = 0.25f)
            }
            1 -> {
                detail.addBox(cx, 1.7f, cz - d * 0.5f - 0.08f, w * 0.80f, 2.7f, 0.18f, shopGlow)
                detail.addSoftBox(cx, 3.25f, cz - d * 0.5f - 1.05f, w * 0.86f, 0.26f, 2.0f, awningColor, bevel = 0.25f)
            }
            2 -> {
                detail.addBox(cx + w * 0.5f + 0.08f, 1.7f, cz, 0.18f, 2.7f, d * 0.80f, shopGlow)
                detail.addSoftBox(cx + w * 0.5f + 1.05f, 3.25f, cz, 2.0f, 0.26f, d * 0.86f, awningColor, bevel = 0.25f)
            }
            else -> {
                detail.addBox(cx - w * 0.5f - 0.08f, 1.7f, cz, 0.18f, 2.7f, d * 0.80f, shopGlow)
                detail.addSoftBox(cx - w * 0.5f - 1.05f, 3.25f, cz, 2.0f, 0.26f, d * 0.86f, awningColor, bevel = 0.25f)
            }
        }

        for (f in 1 until floors) {
            val fy = f * 3.4f + 1.7f
            detail.addBox(cx, fy, cz + d * 0.5f + 0.08f, w * 0.70f, 1.45f, 0.12f, glassCol)
            detail.addBox(cx, fy, cz - d * 0.5f - 0.08f, w * 0.70f, 1.45f, 0.12f, glassCol)
            detail.addBox(cx + w * 0.5f + 0.08f, fy, cz, 0.12f, 1.45f, d * 0.70f, glassCol)
            detail.addBox(cx - w * 0.5f - 0.08f, fy, cz, 0.12f, 1.45f, d * 0.70f, glassCol)
            if (shopFacingDir == 0) {
                detail.addSoftBox(cx, fy - 0.85f, cz + d * 0.5f + 0.65f, w * 0.74f, 0.16f, 1.25f, CinematicArtPalette.CREAM_PLASTER, bevel = 0.16f)
                detail.addBox(cx, fy - 0.35f, cz + d * 0.5f + 1.18f, w * 0.74f, 0.72f, 0.08f, CinematicArtPalette.CURB_SOFT_SLATE)
            } else if (shopFacingDir == 1) {
                detail.addSoftBox(cx, fy - 0.85f, cz - d * 0.5f - 0.65f, w * 0.74f, 0.16f, 1.25f, CinematicArtPalette.CREAM_PLASTER, bevel = 0.16f)
                detail.addBox(cx, fy - 0.35f, cz - d * 0.5f - 1.18f, w * 0.74f, 0.72f, 0.08f, CinematicArtPalette.CURB_SOFT_SLATE)
            }
        }
    }

    /**
     * Softly chamfered modern Kolkata commercial mid-rise (cream-silver mullions, sea-blue glass).
     */
    fun addModernTower(
        detail: MeshBuilder,
        farLod: MeshBuilder,
        cx: Float, cz: Float,
        w: Float, d: Float,
        floors: Int,
        frameColor: Int = CinematicArtPalette.MODERN_FRAME,
        glassColor: Int = CinematicArtPalette.MODERN_GLASS
    ) {
        val h = floors * 3.6f
        detail.addSoftBox(cx, h * 0.5f, cz, w, h, d, frameColor, bevel = 0.85f, bottomAo = 0.82f, topAo = 1f)
        farLod.addSoftBox(cx, h * 0.5f, cz, w, h, d, frameColor, bevel = 0.85f, bottomAo = 0.85f, topAo = 1f)
        for (f in 0 until floors) {
            val fy = f * 3.6f + 1.85f
            detail.addSoftBox(cx, fy, cz, w + 0.12f, 2.05f, d + 0.12f, glassColor, bevel = 0.85f, bottomAo = 0.90f, topAo = 1f)
        }
        detail.addSoftBox(cx, h + 1.4f, cz, w * 0.56f, 2.8f, d * 0.56f, 0xFFD0D8E0.toInt(), bevel = 0.55f)
        detail.addCylinderY(cx, h + 2.8f, cz, 0.18f, 0.08f, 4.8f, 6, 0xFF6B7988.toInt())
    }

    /**
     * Iconic Victoria Memorial inspired Makrana white-marble landmark monument inside Maidan Park.
     */
    fun addVictoriaMemorial(
        detail: MeshBuilder,
        farLod: MeshBuilder,
        water: MeshBuilder,
        shadows: MeshBuilder,
        cx: Float, cz: Float
    ) {
        val marble = CinematicArtPalette.MARBLE_VICTORIA
        val marbleShadow = CinematicArtPalette.MARBLE_SHADE
        val archDark = 0xFF6B655D.toInt()
        val bronze = 0xFF7B623D.toInt()
        val gold = CinematicArtPalette.PASTEL_YELLOW

        detail.addSoftBox(cx, 0.7f, cz, 30f, 1.4f, 20f, marbleShadow, bevel = 0.65f, bottomAo = 0.78f, topAo = 0.96f)
        detail.addSoftBox(cx, 1.85f, cz, 27f, 0.9f, 17f, marble, bevel = 0.55f, bottomAo = 0.84f, topAo = 1f)
        detail.addSoftBox(cx, 6.3f, cz, 23f, 8.2f, 13.5f, marble, bevel = 0.55f, bottomAo = 0.86f, topAo = 1f)
        farLod.addSoftBox(cx, 5.2f, cz, 24f, 10.4f, 14f, marble, bevel = 0.55f, bottomAo = 0.86f, topAo = 1f)
        farLod.addCylinderY(cx, 10.4f, cz, 5.2f, 2.8f, 8.5f, 8, marble)

        for (dir in floatArrayOf(-1f, 1f)) {
            detail.addSoftBox(cx, 6.3f, cz + dir * 7.6f, 8.4f, 8.2f, 2.4f, marble, bevel = 0.35f)
            detail.addTaperedBox(cx, 10.4f, cz + dir * 7.5f, 9.2f, 2.8f, 0.5f, 1.6f, 2.8f, color = marbleShadow)
            detail.addBox(cx, 5.2f, cz + dir * 8.85f, 4.2f, 5.4f, 0.25f, archDark)
            for (px in floatArrayOf(-3.2f, -1.6f, 1.6f, 3.2f)) {
                detail.addCylinderY(cx + px, 2.3f, cz + dir * 8.55f, 0.38f, 0.34f, 8.0f, 8, marble)
            }
        }
        for (wx in floatArrayOf(-8.6f, -6.2f, 6.2f, 8.6f)) {
            detail.addBox(cx + wx, 6.0f, cz - 6.82f, 1.45f, 4.6f, 0.16f, archDark)
            detail.addBox(cx + wx, 6.0f, cz + 6.82f, 1.45f, 4.6f, 0.16f, archDark)
        }

        for (sx in floatArrayOf(-1f, 1f)) {
            for (sz in floatArrayOf(-1f, 1f)) {
                val px = cx + sx * 10.6f
                val pz = cz + sz * 5.8f
                detail.addSoftBox(px, 11.4f, pz, 4.0f, 2.2f, 4.0f, marbleShadow, bevel = 0.3f)
                detail.addCylinderY(px, 12.5f, pz, 1.85f, 1.85f, 1.4f, 8, marble)
                detail.addFluffyPuff(px, 14.3f, pz, 1.95f, 1.35f, 1.95f, marble, marbleShadow, slices = 10, stacks = 3)
                detail.addCylinderY(px, 15.6f, pz, 0.85f, 0.08f, 1.0f, 8, marble)
            }
        }

        detail.addSoftBox(cx, 11.5f, cz, 10.6f, 2.2f, 10.6f, marbleShadow, bevel = 0.5f)
        detail.addCylinderY(cx, 12.6f, cz, 4.8f, 4.6f, 4.2f, 12, marble)
        detail.addCylinderY(cx, 16.8f, cz, 4.9f, 4.9f, 0.65f, 12, marbleShadow)
        detail.addFluffyPuff(cx, 18.8f, cz, 4.6f, 3.2f, 4.6f, marble, marbleShadow, slices = 12, stacks = 4)
        detail.addCylinderY(cx, 21.8f, cz, 1.4f, 0.18f, 1.8f, 8, marble)
        detail.addCylinderY(cx, 23.6f, cz, 0.24f, 0.08f, 2.2f, 6, bronze)
        detail.addBox(cx, 26.0f, cz, 0.55f, 0.72f, 0.32f, gold)

        // Reflective pastel lagoon emerald pool
        val poolZ = cz - 17.2f
        detail.addSoftBox(cx, 0.22f, poolZ, 26f, 0.44f, 8.6f, marbleShadow, bevel = 0.45f, bottomAo = 0.8f, topAo = 0.96f)
        water.addHorizontalRect(cx, poolZ, 12.1f, 3.6f, 0.47f, CinematicArtPalette.WATER_LAGOON, ao = 0.98f)

        // Soft decorative flower bushes along pool corners
        for (sx in floatArrayOf(-1f, 1f)) {
            detail.addFluffyPuff(cx + sx * 14.5f, 0.55f, poolZ, 1.2f, 0.7f, 1.2f, CinematicArtPalette.FLOWER_BLOSSOM, CinematicArtPalette.CANOPY_DEEP, slices = 6, stacks = 2)
        }

        shadows.addHorizontalDecal(cx - 1.2f, cz - 0.8f, 17.5f, 12.2f, 0.12f)
    }

    /**
     * Central Esplanade Roundabout beacon inspired by Kolkata's iconic Shahid Minar.
     */
    fun addShahidMinarMonument(
        detail: MeshBuilder,
        farLod: MeshBuilder,
        shadows: MeshBuilder,
        cx: Float, cz: Float
    ) {
        val stone = CinematicArtPalette.WARM_LIMESTONE
        val marble = CinematicArtPalette.CREAM_PLASTER
        val marigold = CinematicArtPalette.FLOWER_MARIGOLD
        val foliage = CinematicArtPalette.CANOPY_DEEP
        val grass = CinematicArtPalette.GRASS_INFIELD

        detail.addCylinderY(cx, 0f, cz, 8.4f, 8.3f, 0.38f, 20, stone, bottomAo = 0.74f, topAo = 0.96f)
        detail.addCylinderY(cx, 0.38f, cz, 7.65f, 7.55f, 0.08f, 20, grass)
        detail.addFluffyPuff(cx, 0.65f, cz, 5.1f, 0.65f, 5.1f, marigold, foliage, slices = 12, stacks = 2)

        detail.addSoftBox(cx, 1.55f, cz, 4.6f, 1.4f, 4.6f, stone, bevel = 0.35f, bottomAo = 0.78f, topAo = 0.96f)
        detail.addSoftBox(cx, 3.0f, cz, 3.4f, 1.6f, 3.4f, marble, bevel = 0.30f)
        detail.addCylinderY(cx, 3.8f, cz, 1.28f, 0.86f, 14.5f, 12, marble, bottomAo = 0.84f, topAo = 1f)
        detail.addCylinderY(cx, 18.3f, cz, 1.75f, 1.85f, 0.75f, 12, stone)
        detail.addCylinderY(cx, 19.05f, cz, 1.15f, 1.10f, 1.5f, 10, marble)
        detail.addFluffyPuff(cx, 20.8f, cz, 1.22f, 1.35f, 1.22f, marble, stone, slices = 10, stacks = 3)
        detail.addCylinderY(cx, 22.15f, cz, 0.12f, 0.05f, 1.6f, 6, CinematicArtPalette.PASTEL_YELLOW)

        farLod.addCylinderY(cx, 0.3f, cz, 8.2f, 8.0f, 0.5f, 10, stone)
        farLod.addCylinderY(cx, 0.8f, cz, 1.3f, 0.8f, 20f, 8, marble)

        shadows.addHorizontalDecal(cx - 0.8f, cz - 0.5f, 5.4f, 5.4f, 0.48f)
    }

    /**
     * Iconic Howrah Bridge (Rabindra Setu) distant cantilever steel truss landmark
     * spanning across the Hooghly River on the NW horizon.
     */
    fun addHowrahBridgeLandmark(
        skyline: MeshBuilder,
        water: MeshBuilder
    ) {
        val riverZ = -182f
        val bridgeY = 7.5f
        val steel = CinematicArtPalette.BRIDGE_STEEL
        val steelDark = CinematicArtPalette.BRIDGE_STEEL_DARK
        val deckCol = CinematicArtPalette.ASPHALT_BASE

        water.addHorizontalRect(-95f, riverZ, 195f, 34f, -0.02f, CinematicArtPalette.WATER_RIVER, ao = 0.94f)

        val towerXs = floatArrayOf(-135f, -55f)
        for (tx in towerXs) {
            skyline.addSoftBox(tx, 28f, riverZ - 9f, 5.5f, 56f, 4.5f, steel, bevel = 0.8f)
            skyline.addSoftBox(tx, 28f, riverZ + 9f, 5.5f, 56f, 4.5f, steel, bevel = 0.8f)
            skyline.addBox(tx, 52f, riverZ, 4.8f, 4.2f, 22f, steelDark)
            skyline.addBox(tx, 34f, riverZ, 4.2f, 3.2f, 20f, steelDark)
            skyline.addBox(tx, 18f, riverZ, 4.2f, 2.8f, 20f, steelDark)
            skyline.addSoftBox(tx, 3.8f, riverZ, 11f, 8.2f, 26f, CinematicArtPalette.WARM_LIMESTONE, bevel = 1.2f)
        }

        skyline.addBox(-95f, bridgeY, riverZ, 188f, 2.8f, 18f, deckCol)

        val segs = 12
        for (i in 0 until segs) {
            val t0 = i.toFloat() / segs
            val t1 = (i + 1).toFloat() / segs
            val x0 = -175f + t0 * 160f
            val x1 = -175f + t1 * 160f
            val xm = (x0 + x1) * 0.5f
            val h0 = bridgeChordHeight(x0)
            val h1 = bridgeChordHeight(x1)
            val hm = (h0 + h1) * 0.5f
            val span = (x1 - x0)

            for (dz in floatArrayOf(-8.5f, 8.5f)) {
                skyline.addBox(xm, hm, riverZ + dz, span + 1.2f, 2.4f, 2.2f, steel)
                val hangerH = (hm - bridgeY).coerceAtLeast(2f)
                skyline.addBox(x0, bridgeY + hangerH * 0.5f, riverZ + dz, 1.5f, hangerH, 1.5f, steelDark)
            }
        }
    }

    private fun bridgeChordHeight(x: Float): Float {
        val distL = kotlin.math.abs(x + 135f)
        val distR = kotlin.math.abs(x + 55f)
        val d = kotlin.math.min(distL, distR)
        return (54f - d * 0.72f).coerceAtLeast(22f)
    }

    /** Roadside Kolkata tea stall (`চা ও টিফিন`) with soft rounded canopy roof and counter. */
    fun addTeaStall(
        detail: MeshBuilder,
        signage: MeshBuilder,
        cx: Float, cz: Float,
        facingDir: Int
    ) {
        val wood = 0xFF8C6242.toInt()
        val counter = 0xFFC88B4E.toInt()
        val tinRoof = 0xFF5D768A.toInt()
        detail.addSoftBox(cx, 1.2f, cz, 4.2f, 2.4f, 2.6f, wood, bevel = 0.24f, bottomAo = 0.75f, topAo = 0.94f)
        detail.addSoftBox(cx, 0.9f, cz + if (facingDir == 0) 1.38f else -1.38f, 4.0f, 0.18f, 0.65f, counter, bevel = 0.12f)
        detail.addSoftBox(cx, 2.62f, cz, 4.8f, 0.24f, 3.3f, tinRoof, bevel = 0.28f)
        val sz = if (facingDir == 0) cz + 1.55f else cz - 1.55f
        addSignBoard(signage, cx, 2.95f, sz, 3.4f, 0.85f, facingDir, slot = 4)
    }

    /** Classic Kolkata blue-and-white bus/tram stop shelter with rounded canopy roof. */
    fun addTransitShelter(
        detail: MeshBuilder,
        signage: MeshBuilder,
        cx: Float, cz: Float,
        facingDir: Int,
        isTramStop: Boolean
    ) {
        val kolkataBlue = CinematicArtPalette.KOLKATA_BLUE
        val roofCol = if (isTramStop) CinematicArtPalette.SHUTTER_TEAL_GREEN else kolkataBlue
        val trim = CinematicArtPalette.KOLKATA_WHITE

        detail.addSoftBox(cx, 0.12f, cz, 2.6f, 0.24f, 6.2f, 0xFFC7CED6.toInt(), bevel = 0.22f)
        detail.addSoftBox(cx, 2.75f, cz, 2.7f, 0.28f, 6.5f, roofCol, bevel = 0.35f)
        detail.addSoftBox(cx, 2.60f, cz, 2.65f, 0.10f, 6.45f, trim, bevel = 0.32f)
        for (pz in floatArrayOf(-2.6f, 2.6f)) {
            val px = cx + if (facingDir == 2) -0.9f else 0.9f
            detail.addCylinderY(px, 0.24f, cz + pz, 0.11f, 0.11f, 2.4f, 6, trim)
        }
        val bx = cx + if (facingDir == 2) -1.05f else 1.05f
        detail.addBox(bx, 1.35f, cz, 0.14f, 2.2f, 5.4f, 0xFF3A546E.toInt())
        detail.addSoftBox(cx + if (facingDir == 2) -0.5f else 0.5f, 0.56f, cz, 0.58f, 0.14f, 4.0f, 0xFF8B6544.toInt(), bevel = 0.12f)

        val sx = cx + if (facingDir == 2) 1.36f else -1.36f
        addSignBoard(signage, sx, 2.95f, cz, 3.2f, 0.85f, facingDir, slot = if (isTramStop) 7 else 1)
    }

    /** Iconic Kolkata blue-and-white trident heritage streetlight pole. */
    fun addKolkataStreetLight(detail: MeshBuilder, x: Float, z: Float) {
        val blue = CinematicArtPalette.KOLKATA_BLUE
        val white = CinematicArtPalette.KOLKATA_WHITE
        val lampGlow = CinematicArtPalette.SUN_DISK_CREAM
        detail.addCylinderY(x, 0f, z, 0.22f, 0.16f, 1.2f, 6, blue)
        detail.addCylinderY(x, 1.2f, z, 0.12f, 0.08f, 5.2f, 6, white)
        detail.addBox(x, 6.2f, z, 1.5f, 0.12f, 0.14f, blue)
        detail.addFluffyPuff(x - 0.65f, 6.45f, z, 0.18f, 0.20f, 0.18f, lampGlow, lampGlow, slices = 5, stacks = 2)
        detail.addFluffyPuff(x + 0.65f, 6.45f, z, 0.18f, 0.20f, 0.18f, lampGlow, lampGlow, slices = 5, stacks = 2)
        detail.addFluffyPuff(x, 6.65f, z, 0.21f, 0.24f, 0.21f, lampGlow, lampGlow, slices = 5, stacks = 2)
    }

    /** Traffic signal gantry at major Kolkata intersections. */
    fun addTrafficSignal(detail: MeshBuilder, x: Float, z: Float, isRedActive: Boolean) {
        val pole = 0xFF3E4856.toInt()
        detail.addCylinderY(x, 0f, z, 0.14f, 0.11f, 5.2f, 6, pole)
        detail.addSoftBox(x, 4.9f, z, 0.48f, 1.28f, 0.48f, 0xFF232A34.toInt(), bevel = 0.08f)
        detail.addBox(x, 5.30f, z + 0.25f, 0.28f, 0.28f, 0.06f, if (isRedActive) 0xFFEB524B.toInt() else 0xFF4A2222.toInt())
        detail.addBox(x, 4.90f, z + 0.25f, 0.28f, 0.28f, 0.06f, 0xFF5A4924.toInt())
        detail.addBox(x, 4.50f, z + 0.25f, 0.28f, 0.28f, 0.06f, if (!isRedActive) 0xFF4DD684.toInt() else 0xFF1A422B.toInt())
        detail.addBox(x, 5.30f, z - 0.25f, 0.28f, 0.28f, 0.06f, if (!isRedActive) 0xFFEB524B.toInt() else 0xFF4A2222.toInt())
        detail.addBox(x, 4.50f, z - 0.25f, 0.28f, 0.28f, 0.06f, if (isRedActive) 0xFF4DD684.toInt() else 0xFF1A422B.toInt())
    }

    /** Multi-puff fluffy animated-film neem/banyan tree with soft ground contact shadow. */
    fun addTree(
        detail: MeshBuilder,
        farLod: MeshBuilder,
        shadows: MeshBuilder,
        x: Float, z: Float,
        scale: Float = 1f,
        isLush: Boolean = true
    ) {
        val trunkH = 3.1f * scale
        detail.addCylinderY(x, 0f, z, 0.36f * scale, 0.22f * scale, trunkH, 6, CinematicArtPalette.TRUNK_WARM)
        val topCol = if (isLush) CinematicArtPalette.CANOPY_TOP else 0xFF75B55A.toInt()
        val midCol = CinematicArtPalette.CANOPY_MID
        val botCol = CinematicArtPalette.CANOPY_DEEP
        detail.addFluffyPuff(x, trunkH + 1.45f * scale, z, 2.45f * scale, 1.75f * scale, 2.45f * scale, topCol, botCol, slices = 7, stacks = 3)
        detail.addFluffyPuff(x + 0.72f * scale, trunkH + 2.35f * scale, z - 0.50f * scale, 1.60f * scale, 1.25f * scale, 1.60f * scale, topCol, midCol, slices = 6, stacks = 3)

        farLod.addCylinderY(x, 0f, z, 0.32f * scale, 0.24f * scale, trunkH, 5, CinematicArtPalette.TRUNK_WARM)
        farLod.addFluffyPuff(x, trunkH + 1.5f * scale, z, 2.4f * scale, 1.7f * scale, 2.4f * scale, topCol, botCol, slices = 5, stacks = 2)

        shadows.addHorizontalDecal(x - 0.5f * scale, z - 0.3f * scale, 2.9f * scale, 2.9f * scale, 0.04f)
    }

    /** Roadside street sign pole holding an atlas signboard (e.g. Park St, Victoria, Howrah). */
    fun addStreetSignPole(
        detail: MeshBuilder,
        signage: MeshBuilder,
        x: Float, z: Float,
        facingDir: Int,
        slot: Int
    ) {
        detail.addCylinderY(x, 0f, z, 0.10f, 0.09f, 3.4f, 6, 0xFF394452.toInt())
        addSignBoard(signage, x, 3.45f, z + when (facingDir) { 0 -> 0.12f; 1 -> -0.12f; else -> 0f }, 2.9f, 0.95f, facingDir, slot)
    }

    /** Soft chamfered pastel skyline cluster for surrounding Kolkata horizon depth. */
    fun addSkylineCluster(skyline: MeshBuilder) {
        val palette = intArrayOf(
            0xFFB2BDC9.toInt(),
            CinematicArtPalette.WARM_LIMESTONE,
            0xFF9EB0C2.toInt(),
            CinematicArtPalette.SOFT_CORAL,
            CinematicArtPalette.MINT_HERITAGE
        )
        val step = (PI * 2.0 / 32.0).toFloat()
        for (i in 0 until 32) {
            val a = i * step
            val px = cos(a) * 165f
            val pz = sin(a) * 165f
            if (pz < -118f && px in -175f..-18f) continue
            val h = 14f + ((i * 19) % 28).toFloat()
            val w = 13f + ((i * 11) % 10).toFloat()
            val d = 12f + ((i * 7) % 9).toFloat()
            val col = palette[i % palette.size]
            skyline.addSoftBox(px, h * 0.5f, pz, w, h, d, col, bevel = 1.4f, bottomAo = 0.74f, topAo = 0.98f)
            if (i % 2 == 0) {
                skyline.addBox(px, h * 0.65f, pz, w + 0.3f, 2.2f, d + 0.3f, CinematicArtPalette.MODERN_GLASS)
            }
        }
    }
}
