package com.example.world

import com.example.physics.KolkataMapLayout
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Builds the complete Phase 2 Kolkata-inspired urban district using the exact same
 * TestRoadBuilder.WorldMeshes pipeline, shaders, textures, frustum culling, and LOD chunks.
 * Zero OpenGL calls occur here so geometry/LOD budgets can be verified in pure JVM tests.
 */
object KolkataCityBuilder {

    fun build(): TestRoadBuilder.WorldMeshes {
        val grass = MeshBuilder(2048)
        val asphalt = MeshBuilder(12288)
        val sidewalk = MeshBuilder(12288)
        val markings = MeshBuilder(16384)
        val shadows = MeshBuilder(8192)
        val water = MeshBuilder(1024)
        val signage = MeshBuilder(2048)
        val skyline = MeshBuilder(8192)

        // 6 spatial frustum-culled chunks:
        // 0 = NW Esplanade/Writers, 1 = NE Mixed Hub, 2 = SW Victoria Memorial/Maidan,
        // 3 = SE Park Street Commercial, 4 = Central Shahid Minar Rotary, 5 = Parked Vehicles & Furniture
        val nearBuilders = Array(6) { MeshBuilder(6144) }
        val farBuilders = Array(6) { MeshBuilder(1536) }

        val grassTint = CinematicArtPalette.GRASS_MEADOW
        val maidanTint = CinematicArtPalette.GRASS_INFIELD
        val asphaltTint = CinematicArtPalette.ASPHALT_BASE
        val asphaltWear = CinematicArtPalette.ASPHALT_TRACK
        val sidewalkTint = CinematicArtPalette.SIDEWALK_SANDSTONE
        val kerbBlack = CinematicArtPalette.CURB_SOFT_SLATE
        val kerbWhite = CinematicArtPalette.CURB_CREAM
        val laneWhite = CinematicArtPalette.LANE_CREAM_WHITE
        val shoulderYellow = CinematicArtPalette.SHOULDER_PASTEL_GOLD
        val steelRail = CinematicArtPalette.STEEL_TRAM_RAIL
        val copperWire = 0xFFA67B52.toInt()

        val asphaltUv = 0.14f
        val paverUv = 0.36f

        // ============================================================
        // 1. BASE TERRAIN, MAIDAN LAWN & CITY PERIMETER WALLS
        // ============================================================
        grass.addHorizontalRect(0f, 0f, 340f, 340f, -0.06f, grassTint, uvScale = 0.08f)
        // Lush Victoria Memorial Maidan lawn covering the SW quadrant
        grass.addHorizontalRect(-43.5f, 43.0f, 30.0f, 30.0f, 0.08f, maidanTint, uvScale = 0.14f)
        // Sidewalk plaza bases filling block interiors cleanly under buildings
        sidewalk.addHorizontalRect(-44f, -43.5f, 32f, 32f, 0.05f, sidewalkTint, uvScale = paverUv)
        sidewalk.addHorizontalRect(44f, -43.5f, 32f, 32f, 0.05f, sidewalkTint, uvScale = paverUv)
        sidewalk.addHorizontalRect(44f, 43.0f, 32f, 32f, 0.05f, sidewalkTint, uvScale = paverUv)

        // Outer road shoulder sidewalks & boundary wall framing ±104m
        val bound = KolkataMapLayout.BOUNDARY_HALF
        val outerPave = 91f
        sidewalk.addHorizontalRect(0f, -(bound + outerPave) * 0.5f, bound, (bound - outerPave) * 0.5f, 0.04f, sidewalkTint, uvScale = paverUv)
        sidewalk.addHorizontalRect(0f, (bound + outerPave) * 0.5f, bound, (bound - outerPave) * 0.5f, 0.04f, sidewalkTint, uvScale = paverUv)
        sidewalk.addHorizontalRect(-(bound + outerPave) * 0.5f, 0f, (bound - outerPave) * 0.5f, outerPave, 0.04f, sidewalkTint, uvScale = paverUv)
        sidewalk.addHorizontalRect((bound + outerPave) * 0.5f, 0f, (bound - outerPave) * 0.5f, outerPave, 0.04f, sidewalkTint, uvScale = paverUv)

        val wallCol = 0xFFD9CBB7.toInt()
        val wallCap = 0xFF8C7E6A.toInt()
        for (side in floatArrayOf(-1f, 1f)) {
            markings.addBox(0f, 1.3f, side * (bound + 0.6f), (bound + 1.2f) * 2f, 2.6f, 1.1f, wallCol, 0.72f, 0.96f)
            markings.addBox(0f, 2.7f, side * (bound + 0.6f), (bound + 1.3f) * 2f, 0.25f, 1.35f, wallCap)
            markings.addBox(side * (bound + 0.6f), 1.3f, 0f, 1.1f, 2.6f, (bound + 1.2f) * 2f, wallCol, 0.72f, 0.96f)
            markings.addBox(side * (bound + 0.6f), 2.7f, 0f, 1.35f, 0.25f, (bound + 1.3f) * 2f, wallCap)
        }

        // ============================================================
        // 2. 3x3 CONNECTED ASPHALT AVENUE GRID + ROUNDABOUT APRON
        // ============================================================
        // East-West Roads (North Blvd, Park St, South Maidan Rd)
        addRoadStripX(asphalt, -91f, 90f, KolkataMapLayout.NORTH_ROAD_Z, KolkataMapLayout.NORTH_HALF_W, 0.0f, asphaltTint, asphaltWear, asphaltUv)
        addRoadStripX(asphalt, -91f, 90f, KolkataMapLayout.CENTER_ROAD_Z, KolkataMapLayout.CENTER_Z_HALF_W, 0.0f, asphaltTint, asphaltWear, asphaltUv)
        addRoadStripX(asphalt, -91f, 90f, KolkataMapLayout.SOUTH_ROAD_Z, KolkataMapLayout.SOUTH_HALF_W, 0.0f, asphaltTint, asphaltWear, asphaltUv)

        // North-South Roads (Strand Rd, Chowringhee Rd, Camac/Park Row)
        addRoadStripZ(asphalt, -91f, 91f, KolkataMapLayout.WEST_ROAD_X, KolkataMapLayout.WEST_HALF_W, 0.003f, asphaltTint, asphaltWear, asphaltUv)
        addRoadStripZ(asphalt, -91f, 91f, KolkataMapLayout.CENTER_ROAD_X, KolkataMapLayout.CENTER_X_HALF_W, 0.003f, asphaltTint, asphaltWear, asphaltUv)
        addRoadStripZ(asphalt, -91f, 91f, KolkataMapLayout.EAST_ROAD_X, KolkataMapLayout.EAST_HALF_W, 0.003f, asphaltTint, asphaltWear, asphaltUv)

        // Central Esplanade Roundabout circular asphalt apron
        val rbSegs = 28
        val rbOuter = KolkataMapLayout.ROUNDABOUT_OUTER_RADIUS
        val rbInner = KolkataMapLayout.ROUNDABOUT_ISLAND_RADIUS - 0.3f
        val dA = (PI * 2.0 / rbSegs).toFloat()
        for (i in 0 until rbSegs) {
            val a0 = i * dA
            val a1 = a0 + dA
            val c0 = cos(a0); val s0 = sin(a0)
            val c1 = cos(a1); val s1 = sin(a1)
            asphalt.addQuad(
                c0 * rbOuter, 0.006f, s0 * rbOuter,
                c1 * rbOuter, 0.006f, s1 * rbOuter,
                c1 * rbInner, 0.006f, s1 * rbInner,
                c0 * rbInner, 0.006f, s0 * rbInner,
                asphaltTint,
                u1 = c0 * rbOuter * asphaltUv, v1 = s0 * rbOuter * asphaltUv,
                u2 = c1 * rbOuter * asphaltUv, v2 = s1 * rbOuter * asphaltUv,
                u3 = c1 * rbInner * asphaltUv, v3 = s1 * rbInner * asphaltUv,
                u4 = c0 * rbInner * asphaltUv, v4 = s0 * rbInner * asphaltUv,
                ao1 = 0.90f, ao2 = 0.90f, ao3 = 0.87f, ao4 = 0.87f
            )
            // White dashed circular rotary lane guide
            if (i % 2 == 0) {
                val midR = (rbOuter + rbInner) * 0.5f
                markings.addQuad(
                    c0 * (midR + 0.14f), 0.018f, s0 * (midR + 0.14f),
                    c1 * (midR + 0.14f), 0.018f, s1 * (midR + 0.14f),
                    c1 * (midR - 0.14f), 0.018f, s1 * (midR - 0.14f),
                    c0 * (midR - 0.14f), 0.018f, s0 * (midR - 0.14f),
                    laneWhite
                )
            }
        }

        // ============================================================
        // 3. LANE MARKINGS, ZEBRA CROSSINGS, KOLKATA CURBS & DIVIDERS
        // ============================================================
        // Dashed lane centerlines on E-W roads (avoiding intersections & roundabout)
        for (x in -70..68 step 8) {
            if (x in -18..16) continue
            markings.addHorizontalRect(x + 2f, KolkataMapLayout.NORTH_ROAD_Z, 2.0f, 0.13f, 0.014f, laneWhite)
            markings.addHorizontalRect(x + 2f, KolkataMapLayout.SOUTH_ROAD_Z, 2.0f, 0.13f, 0.014f, laneWhite)
            // Shoulder lines
            markings.addHorizontalRect(x + 2f, KolkataMapLayout.NORTH_ROAD_Z - 6.3f, 3.8f, 0.10f, 0.014f, shoulderYellow)
            markings.addHorizontalRect(x + 2f, KolkataMapLayout.NORTH_ROAD_Z + 6.3f, 3.8f, 0.10f, 0.014f, shoulderYellow)
            markings.addHorizontalRect(x + 2f, KolkataMapLayout.SOUTH_ROAD_Z - 6.3f, 3.8f, 0.10f, 0.014f, shoulderYellow)
            markings.addHorizontalRect(x + 2f, KolkataMapLayout.SOUTH_ROAD_Z + 6.3f, 3.8f, 0.10f, 0.014f, shoulderYellow)
        }
        // Dashed lane centerlines on N-S roads (Strand & East Park Row)
        for (z in -70..68 step 8) {
            if (z in -18..16) continue
            markings.addHorizontalRect(KolkataMapLayout.WEST_ROAD_X, z + 2f, 0.13f, 2.0f, 0.014f, laneWhite)
            markings.addHorizontalRect(KolkataMapLayout.EAST_ROAD_X, z + 2f, 0.13f, 2.0f, 0.014f, laneWhite)
        }

        // Raised black-and-white Park Street road divider medians
        for (div in KolkataMapLayout.roadDividers) {
            val len = div.maxX - div.minX
            val segs = 10
            val sLen = len / segs
            for (i in 0 until segs) {
                val sx = div.minX + (i + 0.5f) * sLen
                val col = if (i % 2 == 0) kerbBlack else kerbWhite
                markings.addBox(sx, 0.22f, 0f, sLen, 0.44f, 0.85f, col, 0.78f, 0.96f)
            }
        }

        // Classic Kolkata black-and-white striped sidewalk curbs framing all 4 blocks
        addBlockCurbs(markings, -74.0f, -12.0f, -74.0f, -12.0f, kerbBlack, kerbWhite)
        addBlockCurbs(markings, 12.0f, 75.0f, -74.0f, -12.0f, kerbBlack, kerbWhite)
        addBlockCurbs(markings, -74.0f, -12.0f, 12.0f, 74.0f, kerbBlack, kerbWhite)
        addBlockCurbs(markings, 12.0f, 75.0f, 12.0f, 74.0f, kerbBlack, kerbWhite)

        // Crisp Zebra Crossings at major junctions around Esplanade & Chowringhee
        addZebraX(markings, 0f, -20.5f, 16f)
        addZebraX(markings, 0f, 20.5f, 16f)
        addZebraZ(markings, -20.5f, 0f, 14f)
        addZebraZ(markings, 20.5f, 0f, 14f)
        addZebraX(markings, 0f, -74f, 16f)
        addZebraX(markings, 0f, 74f, 16f)
        addZebraZ(markings, -74f, 0f, 14f)
        addZebraZ(markings, 74f, 0f, 12f)

        // ============================================================
        // 4. FLUSH STEEL CHOWRINGHEE TRAM TRACKS + OVERHEAD COPPER WIRE
        // ============================================================
        val trackCenters = floatArrayOf(KolkataMapLayout.TRAM_TRACK_LEFT_X, KolkataMapLayout.TRAM_TRACK_RIGHT_X)
        val halfGauge = KolkataMapLayout.TRAM_GAUGE * 0.5f
        for (tc in trackCenters) {
            for (railSide in floatArrayOf(-1f, 1f)) {
                val rx = tc + railSide * halfGauge
                // North leg (north of roundabout) & South leg (south of roundabout)
                markings.addHorizontalRect(rx, -52f, 0.075f, 34f, 0.017f, steelRail)
                markings.addHorizontalRect(rx, 52f, 0.075f, 34f, 0.017f, steelRail)
            }
            // Subtle overhead trolley wire at y = 5.55m matching tram pantograph
            markings.addBox(tc, 5.55f, -52f, 0.04f, 0.04f, 68f, copperWire)
            markings.addBox(tc, 5.55f, 52f, 0.04f, 0.04f, 68f, copperWire)
        }
        // Heritage Esplanade tram siding track connecting to NW parked blue tram
        for (railSide in floatArrayOf(-1f, 1f)) {
            markings.addHorizontalRect(-19.5f + railSide * halfGauge, -38f, 0.075f, 14f, 0.068f, steelRail)
        }
        // Overhead steel wire cross-spans every 22m
        for (wz in floatArrayOf(-76f, -54f, -32f, 32f, 54f, 76f)) {
            markings.addBox(0f, 5.65f, wz, 18.2f, 0.07f, 0.07f, 0xFF3E4854.toInt())
        }

        // ============================================================
        // 5. FOUR DISTINCT KOLKATA DISTRICTS (Near + Far LOD Chunks)
        // ============================================================
        // CHUNK 0: NW Block — Esplanade & Colonial Writers' Heritage Quarter
        val nw = nearBuilders[0]; val nwFar = farBuilders[0]
        KolkataStructures.addColonialBuilding(nw, nwFar, -50f, -58f, 38f, 22f, 4, wallColor = CinematicArtPalette.WARM_TERRACOTTA, hasPediment = true)
        KolkataStructures.addColonialBuilding(nw, nwFar, -58f, -26f, 22f, 22f, 3, wallColor = CinematicArtPalette.WARM_LIMESTONE, hasPediment = false)
        KolkataStructures.addOldKolkataShopHouse(nw, nwFar, -35f, -26f, 14f, 16f, 3, CinematicArtPalette.HONEY_OCHRE, CinematicArtPalette.SHUTTER_TEAL_GREEN, shopFacingDir = 0)
        // Tea stall & signage facing Esplanade / Chowringhee corner
        KolkataStructures.addTeaStall(nw, signage, -29f, -15.6f, facingDir = 0)
        KolkataStructures.addSignBoard(signage, -48f, 4.6f, -46.8f, 5.2f, 1.4f, facingDir = 0, slot = 1) // ESPLANADE
        KolkataStructures.addSignBoard(signage, -35f, 4.2f, -17.8f, 4.6f, 1.2f, facingDir = 0, slot = 6) // BOOK HOUSE
        KolkataStructures.addTransitShelter(nw, signage, -11.4f, -36f, facingDir = 2, isTramStop = false) // Esplanade Bus Stop
        KolkataStructures.addTransitShelter(nw, signage, -11.4f, -56f, facingDir = 2, isTramStop = true)  // Chowringhee Tram Stop
        KolkataStructures.addTree(nw, nwFar, shadows, -24f, -66f, 1.05f)
        KolkataStructures.addTree(nw, nwFar, shadows, -66f, -42f, 1.1f)

        // CHUNK 1: NE Block — Mixed Old Kolkata Mansions & Modern Commercial Hub
        val ne = nearBuilders[1]; val neFar = farBuilders[1]
        KolkataStructures.addModernTower(ne, neFar, 56f, -56f, 24f, 22f, 7)
        KolkataStructures.addModernTower(ne, neFar, 30f, -58f, 18f, 18f, 5, frameColor = CinematicArtPalette.CREAM_PLASTER, glassColor = CinematicArtPalette.MODERN_GLASS)
        KolkataStructures.addOldKolkataShopHouse(ne, neFar, 26f, -26f, 16f, 18f, 4, CinematicArtPalette.PASTEL_YELLOW, 0xFF9C343F.toInt(), shopFacingDir = 0)
        KolkataStructures.addOldKolkataShopHouse(ne, neFar, 46f, -26f, 16f, 18f, 3, CinematicArtPalette.SOFT_CORAL, CinematicArtPalette.SHUTTER_TEAL_GREEN, shopFacingDir = 0)
        KolkataStructures.addOldKolkataShopHouse(ne, neFar, 64f, -26f, 12f, 18f, 3, CinematicArtPalette.MINT_HERITAGE, CinematicArtPalette.KOLKATA_BLUE, shopFacingDir = 2)
        // Sweet shop & book house Bengali signboards
        KolkataStructures.addSignBoard(signage, 26f, 4.3f, -16.8f, 4.6f, 1.25f, facingDir = 0, slot = 5) // SWEETS
        KolkataStructures.addSignBoard(signage, 46f, 4.3f, -16.8f, 4.8f, 1.25f, facingDir = 0, slot = 0) // PARK ST
        KolkataStructures.addSignBoard(signage, 70.2f, 4.2f, -26f, 4.6f, 1.25f, facingDir = 2, slot = 6) // BOOKS
        // Pocket park trees
        KolkataStructures.addTree(ne, neFar, shadows, 42f, -44f, 1.15f)
        KolkataStructures.addTree(ne, neFar, shadows, 64f, -40f, 0.95f)

        // CHUNK 2: SW Block — Victoria Memorial & Maidan Park
        val sw = nearBuilders[2]; val swFar = farBuilders[2]
        KolkataStructures.addVictoriaMemorial(sw, swFar, water, shadows, -44f, 48f)
        val fenceWhite = CinematicArtPalette.CREAM_PLASTER
        sw.addBox(-44f, 0.55f, 14f, 56f, 0.9f, 0.45f, fenceWhite)
        sw.addBox(-44f, 0.55f, 72f, 56f, 0.9f, 0.45f, fenceWhite)
        sw.addBox(-72f, 0.55f, 43f, 0.45f, 0.9f, 58f, fenceWhite)
        sw.addBox(-15.5f, 0.55f, 43f, 0.45f, 0.9f, 58f, fenceWhite)
        val maidanTrees = arrayOf(
            floatArrayOf(-64f, 24f, 1.25f), floatArrayOf(-24f, 24f, 1.20f),
            floatArrayOf(-66f, 46f, 1.30f), floatArrayOf(-22f, 48f, 1.15f),
            floatArrayOf(-64f, 64f, 1.15f), floatArrayOf(-25f, 65f, 1.20f)
        )
        for (t in maidanTrees) {
            KolkataStructures.addTree(sw, swFar, shadows, t[0], t[1], t[2], isLush = true)
        }
        KolkataStructures.addTransitShelter(sw, signage, -11.4f, 38f, facingDir = 2, isTramStop = false) // Victoria Bus Stop
        KolkataStructures.addStreetSignPole(sw, signage, -14f, 15.5f, facingDir = 2, slot = 2) // VICTORIA plaque

        // CHUNK 3: SE Block — Park Street Commercial District
        val se = nearBuilders[3]; val seFar = farBuilders[3]
        KolkataStructures.addColonialBuilding(se, seFar, 34f, 28f, 26f, 18f, 3, wallColor = CinematicArtPalette.SOFT_CORAL, shutterColor = 0xFF8C3636.toInt(), hasPediment = true)
        KolkataStructures.addOldKolkataShopHouse(se, seFar, 62f, 26f, 18f, 18f, 3, CinematicArtPalette.WARM_TERRACOTTA, CinematicArtPalette.SHUTTER_TEAL_GREEN, shopFacingDir = 1)
        KolkataStructures.addOldKolkataShopHouse(se, seFar, 26f, 56f, 18f, 20f, 4, CinematicArtPalette.PASTEL_YELLOW, 0xFF9C343F.toInt(), shopFacingDir = 3)
        KolkataStructures.addModernTower(se, seFar, 56f, 56f, 22f, 20f, 5, frameColor = CinematicArtPalette.MODERN_FRAME, glassColor = CinematicArtPalette.MODERN_GLASS)
        // Vibrant Park Street commercial awnings & Bengali signage
        KolkataStructures.addSignBoard(signage, 34f, 4.4f, 18.7f, 5.2f, 1.35f, facingDir = 1, slot = 0) // PARK STREET
        KolkataStructures.addSignBoard(signage, 62f, 4.2f, 16.8f, 4.4f, 1.25f, facingDir = 1, slot = 5) // SWEETS
        KolkataStructures.addSignBoard(signage, 16.8f, 4.3f, 56f, 4.6f, 1.25f, facingDir = 3, slot = 6) // BOOK HOUSE
        KolkataStructures.addTeaStall(se, signage, 17.5f, 38f, facingDir = 0)
        for (ux in floatArrayOf(26f, 33f, 40f, 56f, 62f)) {
            se.addCylinderY(ux, 0.05f, 12.2f, 0.08f, 0.08f, 2.3f, 6, CinematicArtPalette.TRUNK_BASE)
            se.addFluffyPuff(ux, 2.55f, 12.2f, 1.6f, 0.55f, 1.6f, if (ux.toInt() % 2 == 0) CinematicArtPalette.CURB_TERRACOTTA else CinematicArtPalette.PASTEL_YELLOW, CinematicArtPalette.CREAM_PLASTER, slices = 8, stacks = 2)
        }
        KolkataStructures.addStreetSignPole(se, signage, 15.5f, 14f, facingDir = 2, slot = 0) // PARK STREET pole

        // CHUNK 4: Central Esplanade Roundabout (Shahid Minar Beacon + Highway Direction Sign)
        val center = nearBuilders[4]; val centerFar = farBuilders[4]
        KolkataStructures.addShahidMinarMonument(center, centerFar, shadows, 0f, 0f)
        KolkataStructures.addStreetSignPole(center, signage, 11.2f, -15.5f, facingDir = 0, slot = 3) // HOWRAH ↑

        // ============================================================
        // 6. STATIC VEHICLES, KOLKATA STREETLIGHTS & TRAFFIC SIGNALS
        // ============================================================
        val fleet = nearBuilders[5]; val fleetFar = farBuilders[5]
        for (v in KolkataMapLayout.parkedVehicles) {
            KolkataVehicles.emitVehicle(fleet, fleetFar, shadows, v)
        }

        // Heritage Kolkata blue-and-white trident streetlights lining major avenues
        for (z in floatArrayOf(-70f, -44f, -24f, 24f, 44f, 70f)) {
            KolkataStructures.addKolkataStreetLight(fleet, -10.8f, z)
            KolkataStructures.addKolkataStreetLight(fleet, 10.8f, z)
        }
        for (x in floatArrayOf(-68f, -42f, -24f, 24f, 42f, 68f)) {
            KolkataStructures.addKolkataStreetLight(fleet, x, -10.2f)
            KolkataStructures.addKolkataStreetLight(fleet, x, 10.2f)
        }
        // Traffic signals at major outer intersections
        KolkataStructures.addTrafficSignal(fleet, 11.2f, -74.5f, isRedActive = true)
        KolkataStructures.addTrafficSignal(fleet, -11.2f, 74.5f, isRedActive = false)
        KolkataStructures.addTrafficSignal(fleet, -74.5f, -10.5f, isRedActive = true)
        KolkataStructures.addTrafficSignal(fleet, 74.5f, 10.5f, isRedActive = false)

        // ============================================================
        // 7. DISTANT HOWRAH BRIDGE & KOLKATA HORIZON SKYLINE
        // ============================================================
        KolkataStructures.addHowrahBridgeLandmark(skyline, water)
        KolkataStructures.addSkylineCluster(skyline)

        // ============================================================
        // 8. PACKAGE SPATIAL CHUNKS WITH BOUNDING SPHERES
        // ============================================================
        val nearChunks = listOf(
            WorldChunk(nearBuilders[0].build(), -43f, 8f, -43f, 46f),
            WorldChunk(nearBuilders[1].build(), 43f, 10f, -43f, 46f),
            WorldChunk(nearBuilders[2].build(), -43f, 10f, 43f, 46f),
            WorldChunk(nearBuilders[3].build(), 43f, 9f, 43f, 46f),
            WorldChunk(nearBuilders[4].build(), 0f, 11f, 0f, 22f),
            WorldChunk(nearBuilders[5].build(), 0f, 4f, 0f, 118f)
        )
        val farLodChunks = listOf(
            WorldChunk(farBuilders[0].build(), -43f, 8f, -43f, 46f),
            WorldChunk(farBuilders[1].build(), 43f, 10f, -43f, 46f),
            WorldChunk(farBuilders[2].build(), -43f, 10f, 43f, 46f),
            WorldChunk(farBuilders[3].build(), 43f, 9f, 43f, 46f),
            WorldChunk(farBuilders[4].build(), 0f, 11f, 0f, 22f),
            WorldChunk(farBuilders[5].build(), 0f, 4f, 0f, 118f)
        )

        return TestRoadBuilder.WorldMeshes(
            grassMesh = grass.build(),
            asphaltMesh = asphalt.build(),
            sidewalkMesh = sidewalk.build(),
            markingsAndCurbs = markings.build(),
            groundShadows = shadows.build(),
            nearChunks = nearChunks,
            farLodChunks = farLodChunks,
            skylineAndHills = skyline.build(),
            skyDome = TestRoadBuilder.buildSkyDome(),
            waterMesh = water.build(),
            signageMesh = signage.build()
        )
    }

    private fun addRoadStripX(
        asphalt: MeshBuilder,
        x0: Float, x1: Float, cz: Float, halfW: Float, y: Float,
        tint: Int, wear: Int, uvScale: Float
    ) {
        val cx = (x0 + x1) * 0.5f
        val hx = (x1 - x0) * 0.5f
        asphalt.addHorizontalRect(cx, cz, hx, halfW, y, tint, uvScale = uvScale, ao = 0.90f)
        for (lane in floatArrayOf(-halfW * 0.48f, halfW * 0.48f)) {
            asphalt.addHorizontalRect(cx, cz + lane, hx, 0.9f, y + 0.002f, wear, uvScale = uvScale, ao = 0.92f)
        }
    }

    private fun addRoadStripZ(
        asphalt: MeshBuilder,
        z0: Float, z1: Float, cx: Float, halfW: Float, y: Float,
        tint: Int, wear: Int, uvScale: Float
    ) {
        val cz = (z0 + z1) * 0.5f
        val hz = (z1 - z0) * 0.5f
        asphalt.addHorizontalRect(cx, cz, halfW, hz, y, tint, uvScale = uvScale, ao = 0.90f)
        for (lane in floatArrayOf(-halfW * 0.48f, halfW * 0.48f)) {
            asphalt.addHorizontalRect(cx + lane, cz, 0.9f, hz, y + 0.002f, wear, uvScale = uvScale, ao = 0.92f)
        }
    }

    private fun addBlockCurbs(
        m: MeshBuilder,
        minX: Float, maxX: Float, minZ: Float, maxZ: Float,
        c1: Int, c2: Int
    ) {
        val seg = 4.0f
        var idx = 0
        var x = minX
        while (x < maxX - 0.5f) {
            val w = kotlin.math.min(seg, maxX - x)
            val col = if (idx++ % 2 == 0) c1 else c2
            m.addBox(x + w * 0.5f, 0.11f, minZ, w, 0.22f, 0.45f, col, 0.78f, 0.98f)
            m.addBox(x + w * 0.5f, 0.11f, maxZ, w, 0.22f, 0.45f, col, 0.78f, 0.98f)
            x += seg
        }
        var z = minZ
        while (z < maxZ - 0.5f) {
            val l = kotlin.math.min(seg, maxZ - z)
            val col = if (idx++ % 2 == 0) c1 else c2
            m.addBox(minX, 0.11f, z + l * 0.5f, 0.45f, 0.22f, l, col, 0.78f, 0.98f)
            m.addBox(maxX, 0.11f, z + l * 0.5f, 0.45f, 0.22f, l, col, 0.78f, 0.98f)
            z += seg
        }
    }

    private fun addZebraX(m: MeshBuilder, cx: Float, cz: Float, width: Float) {
        val stripes = 7
        val spacing = width / stripes
        for (i in 0 until stripes) {
            val sx = cx - width * 0.5f + (i + 0.5f) * spacing
            m.addHorizontalRect(sx, cz, spacing * 0.28f, 1.5f, 0.018f, 0xFFF4F6FA.toInt())
        }
    }

    private fun addZebraZ(m: MeshBuilder, cx: Float, cz: Float, width: Float) {
        val stripes = 7
        val spacing = width / stripes
        for (i in 0 until stripes) {
            val sz = cz - width * 0.5f + (i + 0.5f) * spacing
            m.addHorizontalRect(cx, sz, 1.5f, spacing * 0.28f, 0.018f, 0xFFF4F6FA.toInt())
        }
    }
}
