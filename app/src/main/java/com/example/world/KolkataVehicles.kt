package com.example.world

import com.example.physics.KolkataMapLayout
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Stylized static Kolkata environment vehicles built into shared world meshes
 * using the unified Soft Cinematic 3D Cartoon Art Direction:
 * - Classic Yellow Ambassador-style Taxi (chamfered rounded hull, cream dome roof, Kolkata blue stripe)
 * - Kolkata-style City Bus (soft pastel WBTC blue/cream & marigold/terracotta)
 * - Heritage Kolkata Tram (sage-mint/cream & Kolkata blue/cream with rounded clerestory roof & pantograph)
 * Far LODs remain compact simple boxes so distant chunks stay super light.
 */
object KolkataVehicles {

    private class LocalEmitter(
        val target: MeshBuilder,
        val originX: Float,
        val originZ: Float,
        yawRad: Float
    ) {
        private val c = cos(yawRad)
        private val s = sin(yawRad)

        // Local right-handed frame matching OpenGL cars: yaw=0 -> forward is -Z, right is +X
        private fun wx(lx: Float, lz: Float): Float = originX + lx * c + lz * s
        private fun wz(lx: Float, lz: Float): Float = originZ - lx * s + lz * c
        private fun wnx(nx: Float, nz: Float): Float = nx * c + nz * s
        private fun wnz(nx: Float, nz: Float): Float = -nx * s + nz * c

        fun box(
            lx: Float, cy: Float, lz: Float,
            sx: Float, sy: Float, sz: Float,
            color: Int,
            bottomAo: Float = 0.84f,
            topAo: Float = 1f
        ) {
            val hx = sx * 0.5f; val hy = sy * 0.5f; val hz = sz * 0.5f
            val x0 = lx - hx; val x1 = lx + hx
            val y0 = cy - hy; val y1 = cy + hy
            val z0 = lz - hz; val z1 = lz + hz

            quad(x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, color, bottomAo, topAo)
            quad(x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, color, bottomAo, topAo)
            quad(x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, color, bottomAo, topAo)
            quad(x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, color, bottomAo, topAo)
            quad(x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0, color, topAo, topAo)
        }

        fun softBox(
            lx: Float, cy: Float, lz: Float,
            sx: Float, sy: Float, sz: Float,
            color: Int,
            bevel: Float = 0.16f,
            bottomAo: Float = 0.84f,
            topAo: Float = 1f
        ) {
            val hx = sx * 0.5f; val hy = sy * 0.5f; val hz = sz * 0.5f
            val maxBevel = (min(hx, hz) * 0.44f).coerceAtLeast(0.001f)
            val bv = bevel.coerceIn(0.001f, maxBevel)
            val y0 = cy - hy; val y1 = cy + hy

            val px = floatArrayOf(lx + hx - bv, lx + hx, lx + hx, lx + hx - bv, lx - hx + bv, lx - hx, lx - hx, lx - hx + bv)
            val pz = floatArrayOf(lz + hz, lz + hz - bv, lz - hz + bv, lz - hz, lz - hz, lz - hz + bv, lz + hz - bv, lz + hz)
            val pnx = floatArrayOf(0.38f, 0.92f, 0.92f, 0.38f, -0.38f, -0.92f, -0.92f, -0.38f)
            val pnz = floatArrayOf(0.92f, 0.38f, -0.38f, -0.92f, -0.92f, -0.38f, 0.38f, 0.92f)

            for (i in 0 until 8) {
                val j = (i + 1) and 7
                val nxi = wnx(pnx[i], pnz[i]); val nzi = wnz(pnx[i], pnz[i])
                val nxj = wnx(pnx[j], pnz[j]); val nzj = wnz(pnx[j], pnz[j])
                target.addQuadSmooth(
                    wx(px[i], pz[i]), y0, wz(px[i], pz[i]), nxi, 0.08f, nzi,
                    wx(px[j], pz[j]), y0, wz(px[j], pz[j]), nxj, 0.08f, nzj,
                    wx(px[j], pz[j]), y1, wz(px[j], pz[j]), nxj, 0.18f, nzj,
                    wx(px[i], pz[i]), y1, wz(px[i], pz[i]), nxi, 0.18f, nzi,
                    color, bottomAo, bottomAo, topAo, topAo
                )
                target.addTriangleSmooth(
                    wx(lx, lz), y1, wz(lx, lz), 0f, 1f, 0f,
                    wx(px[i], pz[i]), y1, wz(px[i], pz[i]), nxi * 0.25f, 0.96f, nzi * 0.25f,
                    wx(px[j], pz[j]), y1, wz(px[j], pz[j]), nxj * 0.25f, 0.96f, nzj * 0.25f,
                    color, topAo, topAo, topAo
                )
            }
        }

        private fun quad(
            x1: Float, y1: Float, z1: Float,
            x2: Float, y2: Float, z2: Float,
            x3: Float, y3: Float, z3: Float,
            x4: Float, y4: Float, z4: Float,
            color: Int, aoBot: Float, aoTop: Float
        ) {
            target.addQuad(
                wx(x1, z1), y1, wz(x1, z1),
                wx(x2, z2), y2, wz(x2, z2),
                wx(x3, z3), y3, wz(x3, z3),
                wx(x4, z4), y4, wz(x4, z4),
                color,
                ao1 = aoBot, ao2 = aoBot, ao3 = aoTop, ao4 = aoTop
            )
        }

        fun wheelPair(lz: Float, halfTrack: Float, radius: Float, width: Float) {
            val tireCol = 0xFF222833.toInt()
            val hubCol = 0xFFD8E0E8.toInt()
            for (side in floatArrayOf(-1f, 1f)) {
                val lx = side * halfTrack
                softBox(lx, radius, lz, width, radius * 1.88f, radius * 1.88f, tireCol, bevel = radius * 0.34f, bottomAo = 0.72f, topAo = 0.92f)
                box(lx + side * (width * 0.42f), radius, lz, 0.04f, radius * 0.85f, radius * 0.85f, hubCol, 0.9f, 1f)
            }
        }
    }

    fun emitVehicle(
        detail: MeshBuilder,
        farLod: MeshBuilder,
        shadows: MeshBuilder,
        v: KolkataMapLayout.ParkedVehicle
    ) {
        when (v.kind) {
            KolkataMapLayout.VehicleKind.TAXI -> emitAmbassadorTaxi(detail, farLod, shadows, v)
            KolkataMapLayout.VehicleKind.BUS -> emitKolkataBus(detail, farLod, shadows, v)
            KolkataMapLayout.VehicleKind.TRAM -> emitKolkataTram(detail, farLod, shadows, v)
            KolkataMapLayout.VehicleKind.AUTO_RICKSHAW -> emitAutoRickshaw(detail, farLod, shadows, v)
        }
    }

    private fun emitAutoRickshaw(
        detail: MeshBuilder,
        farLod: MeshBuilder,
        shadows: MeshBuilder,
        v: KolkataMapLayout.ParkedVehicle
    ) {
        val e = LocalEmitter(detail, v.x, v.z, v.yawRad)
        val autoGreen = 0xFF2E8555.toInt()
        val autoYellow = CinematicArtPalette.PASTEL_YELLOW
        val canopyDark = 0xFF1F4D37.toInt()
        val glassCol = CinematicArtPalette.WINDOW_SOFT_SLATE

        e.softBox(0f, 0.48f, 0.12f, 1.24f, 0.56f, 2.24f, autoGreen, bevel = 0.22f, bottomAo = 0.78f, topAo = 0.96f)
        e.softBox(0f, 0.64f, -0.78f, 0.88f, 0.66f, 0.72f, autoYellow, bevel = 0.20f)
        e.box(0f, 0.62f, -1.16f, 0.24f, 0.20f, 0.08f, 0xFFFFF5D4.toInt())
        e.box(0f, 1.12f, -0.92f, 0.82f, 0.44f, 0.08f, glassCol)
        e.softBox(0f, 1.56f, 0.18f, 1.22f, 0.34f, 2.04f, autoYellow, bevel = 0.24f)
        e.softBox(0f, 1.66f, 0.20f, 1.12f, 0.18f, 1.88f, canopyDark, bevel = 0.20f)
        e.box(-0.54f, 1.10f, -0.72f, 0.08f, 0.90f, 0.08f, 0xFF28303B.toInt())
        e.box(0.54f, 1.10f, -0.72f, 0.08f, 0.90f, 0.08f, 0xFF28303B.toInt())
        e.box(-0.54f, 1.10f, 0.98f, 0.08f, 0.90f, 0.08f, 0xFF28303B.toInt())
        e.box(0.54f, 1.10f, 0.98f, 0.08f, 0.90f, 0.08f, 0xFF28303B.toInt())
        e.wheelPair(0.74f, 0.60f, 0.22f, 0.16f)
        e.softBox(0f, 0.22f, -0.96f, 0.16f, 0.42f, 0.42f, 0xFF222833.toInt(), bevel = 0.06f)

        val f = LocalEmitter(farLod, v.x, v.z, v.yawRad)
        f.box(0f, 0.56f, 0f, 1.22f, 0.68f, 2.38f, autoGreen)
        f.box(0f, 1.38f, 0.12f, 1.16f, 0.72f, 1.96f, autoYellow)

        addRotatedShadow(shadows, v.x, v.z, v.yawRad, 0.95f, 1.65f)
    }

    private fun emitAmbassadorTaxi(
        detail: MeshBuilder,
        farLod: MeshBuilder,
        shadows: MeshBuilder,
        v: KolkataMapLayout.ParkedVehicle
    ) {
        val e = LocalEmitter(detail, v.x, v.z, v.yawRad)
        val taxiYellow = CinematicArtPalette.PASTEL_YELLOW
        val taxiShade = CinematicArtPalette.HONEY_OCHRE
        val stripeBlue = CinematicArtPalette.KOLKATA_BLUE
        val glassCol = CinematicArtPalette.WINDOW_SOFT_SLATE
        val chrome = 0xFFE3EAF2.toInt()
        val roofSign = CinematicArtPalette.CREAM_PLASTER

        // Rounded pontoon hull + heritage Kolkata blue waist stripe
        e.softBox(0f, 0.54f, 0f, 1.72f, 0.58f, 3.92f, taxiYellow, bevel = 0.24f, bottomAo = 0.78f, topAo = 0.96f)
        e.softBox(0f, 0.62f, 0f, 1.75f, 0.11f, 3.84f, stripeBlue, bevel = 0.24f, bottomAo = 0.88f, topAo = 0.98f)
        // Curved Ambassador hood & rounded boot deck
        e.softBox(0f, 0.84f, -1.26f, 1.52f, 0.24f, 1.24f, taxiYellow, bevel = 0.28f, bottomAo = 0.88f, topAo = 1f)
        e.softBox(0f, 0.81f, 1.36f, 1.50f, 0.22f, 1.02f, taxiShade, bevel = 0.26f, bottomAo = 0.86f, topAo = 0.98f)
        // Soft rounded headlamp fenders + warm headlights & chrome grille
        e.softBox(-0.62f, 0.66f, -1.92f, 0.30f, 0.28f, 0.24f, taxiYellow, bevel = 0.08f)
        e.softBox(0.62f, 0.66f, -1.92f, 0.30f, 0.28f, 0.24f, taxiYellow, bevel = 0.08f)
        e.box(-0.62f, 0.68f, -2.05f, 0.18f, 0.18f, 0.06f, 0xFFFFF6DC.toInt())
        e.box(0.62f, 0.68f, -2.05f, 0.18f, 0.18f, 0.06f, 0xFFFFF6DC.toInt())
        e.softBox(0f, 0.54f, -1.98f, 0.84f, 0.24f, 0.08f, chrome, bevel = 0.03f)
        // Rear taillights & rounded chrome bumpers
        e.box(-0.64f, 0.68f, 1.98f, 0.20f, 0.18f, 0.06f, 0xFFD94A4A.toInt())
        e.box(0.64f, 0.68f, 1.98f, 0.20f, 0.18f, 0.06f, 0xFFD94A4A.toInt())
        e.softBox(0f, 0.34f, -2.04f, 1.74f, 0.14f, 0.14f, chrome, bevel = 0.05f)
        e.softBox(0f, 0.34f, 2.04f, 1.74f, 0.14f, 0.14f, chrome, bevel = 0.05f)
        // High domed cabin & glass greenhouse
        e.softBox(0f, 1.13f, 0.10f, 1.48f, 0.44f, 1.88f, glassCol, bevel = 0.22f, bottomAo = 0.84f, topAo = 0.96f)
        e.softBox(0f, 1.40f, 0.12f, 1.44f, 0.15f, 1.72f, taxiYellow, bevel = 0.24f, bottomAo = 0.94f, topAo = 1f)
        e.softBox(0f, 1.48f, 0.12f, 1.22f, 0.08f, 1.42f, roofSign, bevel = 0.22f, bottomAo = 0.96f, topAo = 1f)
        // Roof TAXI topper
        e.softBox(0f, 1.56f, -0.18f, 0.56f, 0.14f, 0.22f, roofSign, bevel = 0.04f)
        e.box(0f, 1.56f, -0.18f, 0.34f, 0.08f, 0.24f, 0xFFD94E48.toInt())
        // Rounded wheels
        e.wheelPair(-1.26f, 0.82f, 0.31f, 0.22f)
        e.wheelPair(1.26f, 0.82f, 0.31f, 0.22f)

        // Lean far LOD box
        val f = LocalEmitter(farLod, v.x, v.z, v.yawRad)
        f.box(0f, 0.62f, 0f, 1.72f, 0.72f, 3.92f, taxiYellow)
        f.box(0f, 1.20f, 0.1f, 1.42f, 0.52f, 1.78f, taxiYellow)

        addRotatedShadow(shadows, v.x, v.z, v.yawRad, 1.25f, 2.45f)
    }

    private fun emitKolkataBus(
        detail: MeshBuilder,
        farLod: MeshBuilder,
        shadows: MeshBuilder,
        v: KolkataMapLayout.ParkedVehicle
    ) {
        val e = LocalEmitter(detail, v.x, v.z, v.yawRad)
        val isBlueWhite = v.colorVariant == 0
        val lowerCol = if (isBlueWhite) CinematicArtPalette.KOLKATA_BLUE else CinematicArtPalette.PASTEL_YELLOW
        val upperCol = if (isBlueWhite) CinematicArtPalette.KOLKATA_WHITE else CinematicArtPalette.WARM_TERRACOTTA
        val stripeCol = if (isBlueWhite) 0xFF235280.toInt() else CinematicArtPalette.CREAM_PLASTER
        val glassCol = CinematicArtPalette.WINDOW_SOFT_SLATE
        val roofCol = CinematicArtPalette.WARM_LIMESTONE

        // Soft-chamfered city bus lower & upper body
        e.softBox(0f, 1.04f, 0f, 2.38f, 1.28f, 8.20f, lowerCol, bevel = 0.26f, bottomAo = 0.78f, topAo = 0.96f)
        e.softBox(0f, 1.66f, 0f, 2.42f, 0.18f, 8.24f, stripeCol, bevel = 0.26f, bottomAo = 0.88f, topAo = 0.98f)
        e.softBox(0f, 2.32f, 0f, 2.36f, 1.12f, 8.12f, upperCol, bevel = 0.26f, bottomAo = 0.88f, topAo = 0.98f)
        // Side window band & rounded pillars
        e.box(0f, 2.18f, 0.15f, 2.40f, 0.72f, 7.10f, glassCol, 0.86f, 0.94f)
        for (pz in floatArrayOf(-2.4f, -1.0f, 0.4f, 1.8f, 3.1f)) {
            e.box(0f, 2.18f, pz, 2.42f, 0.74f, 0.16f, upperCol, 0.9f, 1f)
        }
        // Front windshield & destination route board
        e.box(0f, 2.16f, -4.08f, 2.02f, 0.84f, 0.10f, glassCol)
        e.softBox(0f, 2.74f, -4.09f, 1.46f, 0.24f, 0.10f, 0xFF222B36.toInt(), bevel = 0.03f)
        e.box(0f, 2.74f, -4.15f, 1.18f, 0.12f, 0.04f, CinematicArtPalette.FLOWER_MARIGOLD)
        // Headlights, taillights & rounded bumpers
        e.box(-0.82f, 0.82f, -4.12f, 0.34f, 0.22f, 0.06f, 0xFFFFF5D4.toInt())
        e.box(0.82f, 0.82f, -4.12f, 0.34f, 0.22f, 0.06f, 0xFFFFF5D4.toInt())
        e.box(-0.84f, 0.88f, 4.12f, 0.26f, 0.30f, 0.06f, 0xFFD94A4A.toInt())
        e.box(0.84f, 0.88f, 4.12f, 0.26f, 0.30f, 0.06f, 0xFFD94A4A.toInt())
        e.softBox(0f, 0.48f, -4.16f, 2.38f, 0.22f, 0.18f, 0xFF313946.toInt(), bevel = 0.06f)
        e.softBox(0f, 0.48f, 4.16f, 2.38f, 0.22f, 0.18f, 0xFF313946.toInt(), bevel = 0.06f)
        // Smooth rounded roof deck & AC vents
        e.softBox(0f, 2.94f, 0f, 2.24f, 0.20f, 7.78f, roofCol, bevel = 0.28f, bottomAo = 0.94f, topAo = 1f)
        e.softBox(0f, 3.12f, -1.6f, 1.12f, 0.20f, 1.40f, 0xFFD6DCE2.toInt(), bevel = 0.14f)
        e.softBox(0f, 3.12f, 1.6f, 1.12f, 0.20f, 1.22f, 0xFFD6DCE2.toInt(), bevel = 0.14f)
        // Wheels
        e.wheelPair(-2.65f, 1.12f, 0.46f, 0.32f)
        e.wheelPair(2.35f, 1.12f, 0.46f, 0.32f)

        val f = LocalEmitter(farLod, v.x, v.z, v.yawRad)
        f.box(0f, 1.04f, 0f, 2.38f, 1.32f, 8.20f, lowerCol)
        f.box(0f, 2.30f, 0f, 2.34f, 1.22f, 8.08f, upperCol)

        addRotatedShadow(shadows, v.x, v.z, v.yawRad, 1.65f, 4.65f)
    }

    private fun emitKolkataTram(
        detail: MeshBuilder,
        farLod: MeshBuilder,
        shadows: MeshBuilder,
        v: KolkataMapLayout.ParkedVehicle
    ) {
        val e = LocalEmitter(detail, v.x, v.z, v.yawRad)
        val isHeritageGreen = v.colorVariant == 0
        val lowerCol = if (isHeritageGreen) 0xFF3E7C5E.toInt() else CinematicArtPalette.KOLKATA_BLUE
        val upperCol = CinematicArtPalette.CREAM_PLASTER
        val trimGold = CinematicArtPalette.HONEY_OCHRE
        val glassCol = CinematicArtPalette.WINDOW_SOFT_SLATE
        val roofCol = CinematicArtPalette.WARM_LIMESTONE
        val steelCol = 0xFF424C59.toInt()

        // Heavy undercarriage
        e.softBox(0f, 0.42f, 0f, 2.02f, 0.48f, 10.6f, 0xFF282F39.toInt(), bevel = 0.18f, bottomAo = 0.72f, topAo = 0.88f)
        // Rounded heritage tramcar hull + gold belt stripe + cream upper band
        e.softBox(0f, 1.22f, 0f, 2.28f, 1.16f, 11.1f, lowerCol, bevel = 0.32f, bottomAo = 0.80f, topAo = 0.96f)
        e.softBox(0f, 1.82f, 0f, 2.32f, 0.14f, 11.16f, trimGold, bevel = 0.32f)
        e.softBox(0f, 2.42f, 0f, 2.26f, 1.08f, 10.9f, upperCol, bevel = 0.30f, bottomAo = 0.88f, topAo = 1f)
        // Warm tinted tram windows
        e.box(0f, 2.34f, 0f, 2.30f, 0.72f, 9.5f, glassCol)
        for (pz in floatArrayOf(-3.6f, -2.4f, -1.2f, 0f, 1.2f, 2.4f, 3.6f)) {
            e.box(0f, 2.34f, pz, 2.32f, 0.74f, 0.18f, upperCol)
        }
        // Tapered rounded nose & tail cowcatchers + iconic single center headlamp
        for (end in floatArrayOf(-1f, 1f)) {
            e.softBox(0f, 1.22f, end * 5.66f, 1.84f, 1.12f, 0.38f, lowerCol, bevel = 0.16f)
            e.softBox(0f, 2.34f, end * 5.56f, 1.72f, 0.96f, 0.28f, glassCol, bevel = 0.12f)
            e.softBox(0f, 1.44f, end * 5.88f, 0.34f, 0.34f, 0.10f, 0xFFFFF4C8.toInt(), bevel = 0.04f)
            e.softBox(0f, 0.36f, end * 5.76f, 1.88f, 0.18f, 0.26f, steelCol, bevel = 0.08f)
        }
        // Smooth rounded clerestory heritage roof
        e.softBox(0f, 3.04f, 0f, 2.18f, 0.26f, 10.6f, roofCol, bevel = 0.34f, bottomAo = 0.92f, topAo = 1f)
        e.softBox(0f, 3.24f, 0f, 1.22f, 0.22f, 8.6f, 0xFFD4CCBE.toInt(), bevel = 0.20f)
        // Slender pantograph
        e.box(0f, 3.48f, -0.4f, 0.92f, 0.10f, 0.14f, steelCol)
        e.box(-0.42f, 4.46f, -0.4f, 0.08f, 1.98f, 0.08f, steelCol)
        e.box(0.42f, 4.46f, -0.4f, 0.08f, 1.98f, 0.08f, steelCol)
        e.box(0f, 5.48f, -0.4f, 1.38f, 0.08f, 0.14f, 0xFFE3A658.toInt())

        val f = LocalEmitter(farLod, v.x, v.z, v.yawRad)
        f.box(0f, 1.30f, 0f, 2.28f, 1.30f, 11.1f, lowerCol)
        f.box(0f, 2.52f, 0f, 2.26f, 1.18f, 10.9f, upperCol)

        addRotatedShadow(shadows, v.x, v.z, v.yawRad, 1.55f, 6.20f)
    }

    private fun addRotatedShadow(
        shadows: MeshBuilder,
        cx: Float, cz: Float, yawRad: Float,
        halfW: Float, halfL: Float
    ) {
        val c = cos(yawRad)
        val s = sin(yawRad)
        val y = 0.025f
        val x1 = cx + (-halfW) * c + halfL * s
        val z1 = cz - (-halfW) * s + halfL * c
        val x2 = cx + halfW * c + halfL * s
        val z2 = cz - halfW * s + halfL * c
        val x3 = cx + halfW * c + (-halfL) * s
        val z3 = cz - halfW * s + (-halfL) * c
        val x4 = cx + (-halfW) * c + (-halfL) * s
        val z4 = cz - (-halfW) * s + (-halfL) * c
        shadows.addQuad(
            x1, y, z1, x2, y, z2, x3, y, z3, x4, y, z4,
            0xFFFFFFFF.toInt(),
            u1 = 0f, v1 = 0f, u2 = 1f, v2 = 0f, u3 = 1f, v3 = 1f, u4 = 0f, v4 = 1f
        )
    }
}
