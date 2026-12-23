package com.example.world

import com.example.physics.KolkataMapLayout
import com.example.physics.KolkataMapLayout.CityDistrict
import com.example.physics.KolkataMapLayout.RoadAxis
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Builds the Phase 3 expanded 1.5 km x 1.5 km Kolkata City Map backed by a
 * 10x10 (150m x 150m) spatial chunk streaming architecture (100 total chunks).
 *
 * Preserves every Phase 2 Central Kolkata landmark (Esplanade, Shahid Minar,
 * Victoria Memorial, Maidan, Writers' Quarter, Park St, Chowringhee trams)
 * while expanding seamlessly across 7 distinct connected districts.
 */
object KolkataCityBuilder {

    private val EMPTY_MESH = GlMesh(0, FloatArray(0))

    fun build(): TestRoadBuilder.WorldMeshes {
        // Lightweight global horizon meadow (only 2 triangles) + sky dome + Hooghly River & Howrah Bridge skyline
        val grass = MeshBuilder(128)
        grass.addHorizontalRect(0f, 0f, 1150f, 1150f, -0.06f, CinematicArtPalette.GRASS_MEADOW, uvScale = 0.08f)

        val skyline = MeshBuilder(8192)
        val water = MeshBuilder(512)
        KolkataStructures.addHowrahBridgeLandmark(skyline, water)
        KolkataStructures.addSkylineCluster(skyline)

        // Outer E & S perimeter walls framing the +750m boundary cleanly
        val wallCol = 0xFFD9CBB7.toInt()
        val wallCap = 0xFF8C7E6A.toInt()
        val bound = KolkataMapLayout.BOUNDARY_HALF
        skyline.addBox(0f, 1.3f, bound + 0.6f, (bound + 1.2f) * 2f, 2.6f, 1.1f, wallCol, 0.72f, 0.96f)
        skyline.addBox(0f, 2.7f, bound + 0.6f, (bound + 1.3f) * 2f, 0.25f, 1.35f, wallCap)
        skyline.addBox(bound + 0.6f, 1.3f, 0f, 1.1f, 2.6f, (bound + 1.2f) * 2f, wallCol, 0.72f, 0.96f)
        skyline.addBox(bound + 0.6f, 2.7f, 0f, 1.35f, 0.25f, (bound + 1.3f) * 2f, wallCap)

        val chunkStreamer = KolkataChunkManager { ix, iz -> buildChunk(ix, iz) }

        return TestRoadBuilder.WorldMeshes(
            grassMesh = grass.build(),
            asphaltMesh = EMPTY_MESH,
            sidewalkMesh = EMPTY_MESH,
            markingsAndCurbs = EMPTY_MESH,
            groundShadows = EMPTY_MESH,
            nearChunks = emptyList(),
            farLodChunks = emptyList(),
            skylineAndHills = skyline.build(),
            skyDome = TestRoadBuilder.buildSkyDome(),
            waterMesh = water.build(),
            signageMesh = null,
            chunkStreamer = chunkStreamer
        )
    }

    private fun ownerIndex(coord: Float): Int =
        ((coord + KolkataMapLayout.BOUNDARY_HALF) / KolkataMapLayout.CHUNK_SIZE)
            .toInt()
            .coerceIn(0, KolkataMapLayout.CHUNK_GRID_COUNT - 1)

    /**
     * Builds both the rich near-detail geometry and compact far-LOD silhouette
     * for a single 150m x 150m spatial city chunk (ix, iz).
     */
    internal fun buildChunk(ix: Int, iz: Int): KolkataChunkManager.ChunkBundle {
        val cs = KolkataMapLayout.CHUNK_SIZE
        val half = KolkataMapLayout.BOUNDARY_HALF
        val cx0 = -half + ix * cs
        val cx1 = cx0 + cs
        val cz0 = -half + iz * cs
        val cz1 = cz0 + cs

        val asphalt = MeshBuilder(1024)
        val sidewalk = MeshBuilder(1024)
        val markings = MeshBuilder(2048)
        val props = MeshBuilder(4096)
        val water = MeshBuilder(256)
        val signage = MeshBuilder(512)
        val shadows = MeshBuilder(1024)
        val farRoad = MeshBuilder(256)
        val farProps = MeshBuilder(1024)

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
        // 1. CHUNKED ROAD CORRIDORS (Asphalt, Lane Dashes, Zebras & Far Road LOD)
        // ============================================================
        for (c in KolkataMapLayout.ewCorridors) {
            if (ownerIndex(c.pos) != iz) continue
            val x0 = max(c.minSpan, cx0)
            val x1 = min(c.maxSpan, cx1)
            if (x1 - x0 <= 0.5f) continue

            addRoadStripX(asphalt, farRoad, x0, x1, c.pos, c.halfW, 0.0f, asphaltTint, asphaltWear, asphaltUv)

            // Dashed center markings & shoulder lines along corridor
            val step = 12f
            var x = kotlin.math.ceil((x0 + 2f) / step) * step
            while (x < x1 - 4f) {
                if (!KolkataMapLayout.isOnIntersection(x, c.pos)) {
                    markings.addHorizontalRect(x, c.pos, 2.1f, 0.13f, 0.014f, laneWhite)
                    if (c.isPrimary && c.halfW >= 7f) {
                        val sOff = c.halfW - 0.65f
                        markings.addHorizontalRect(x, c.pos - sOff, 4.2f, 0.10f, 0.014f, shoulderYellow)
                        markings.addHorizontalRect(x, c.pos + sOff, 4.2f, 0.10f, 0.014f, shoulderYellow)
                    }
                }
                x += step
            }

            // Zebra crossings flanking primary intersections & streetlights along avenues
            if (c.isPrimary) {
                for (nx in KolkataMapLayout.primaryNsLines) {
                    val leftZebra = nx - 11.5f
                    if (leftZebra in x0..x1 && !KolkataMapLayout.isOnRoundaboutApron(leftZebra, c.pos)) {
                        addZebraZ(markings, leftZebra, c.pos, c.halfW * 1.85f)
                        if (KolkataMapLayout.isSignalizedIntersection(nx, c.pos)) {
                            // LHT South-side stop line for Westbound approach (x = nx + 14.0m) or Eastbound at nx - 14.0m
                            markings.addHorizontalRect(nx - 14.0f, c.pos - c.halfW * 0.48f, 0.28f, c.halfW * 0.44f, 0.019f, laneWhite)
                        }
                    }
                    val rightZebra = nx + 11.5f
                    if (rightZebra in x0..x1 && !KolkataMapLayout.isOnRoundaboutApron(rightZebra, c.pos)) {
                        addZebraZ(markings, rightZebra, c.pos, c.halfW * 1.85f)
                        if (KolkataMapLayout.isSignalizedIntersection(nx, c.pos)) {
                            markings.addHorizontalRect(nx + 14.0f, c.pos + c.halfW * 0.48f, 0.28f, c.halfW * 0.44f, 0.019f, laneWhite)
                        }
                    }
                }
                // Heritage trident streetlights every 56m on E-W avenue shoulders
                var lx = kotlin.math.ceil((x0 + 8f) / 56f) * 56f
                while (lx < x1 - 8f) {
                    if (!KolkataMapLayout.isOnIntersection(lx, c.pos)) {
                        val sOff = c.halfW + 1.4f
                        KolkataStructures.addKolkataStreetLight(props, lx, c.pos - sOff)
                        KolkataStructures.addKolkataStreetLight(props, lx, c.pos + sOff)
                    }
                    lx += 56f
                }
            }
        }

        for (c in KolkataMapLayout.nsCorridors) {
            if (ownerIndex(c.pos) != ix) continue
            val z0 = max(c.minSpan, cz0)
            val z1 = min(c.maxSpan, cz1)
            if (z1 - z0 <= 0.5f) continue

            addRoadStripZ(asphalt, farRoad, z0, z1, c.pos, c.halfW, 0.003f, asphaltTint, asphaltWear, asphaltUv)

            // Dashed center lane lines (skip tramway on Chowringhee)
            val isChowringhee = c.pos == KolkataMapLayout.CENTER_ROAD_X
            val step = 12f
            var z = kotlin.math.ceil((z0 + 2f) / step) * step
            while (z < z1 - 4f) {
                if (!KolkataMapLayout.isOnIntersection(c.pos, z)) {
                    val drawCenterDash = !isChowringhee || abs(z) > KolkataMapLayout.TRAM_EXTENT_Z
                    if (drawCenterDash) {
                        markings.addHorizontalRect(c.pos, z, 0.13f, 2.1f, 0.015f, laneWhite)
                    }
                    if (c.isPrimary && c.halfW >= 7f) {
                        val sOff = c.halfW - 0.65f
                        markings.addHorizontalRect(c.pos - sOff, z, 0.10f, 4.2f, 0.015f, shoulderYellow)
                        markings.addHorizontalRect(c.pos + sOff, z, 0.10f, 4.2f, 0.015f, shoulderYellow)
                    }
                }
                z += step
            }

            if (c.isPrimary) {
                for (nz in KolkataMapLayout.primaryEwLines) {
                    val northZebra = nz - 11.5f
                    if (northZebra in z0..z1 && !KolkataMapLayout.isOnRoundaboutApron(c.pos, northZebra)) {
                        addZebraX(markings, c.pos, northZebra, c.halfW * 1.85f)
                        if (KolkataMapLayout.isSignalizedIntersection(c.pos, nz)) {
                            markings.addHorizontalRect(c.pos + c.halfW * 0.48f, nz - 14.0f, c.halfW * 0.44f, 0.28f, 0.019f, laneWhite)
                        }
                    }
                    val southZebra = nz + 11.5f
                    if (southZebra in z0..z1 && !KolkataMapLayout.isOnRoundaboutApron(c.pos, southZebra)) {
                        addZebraX(markings, c.pos, southZebra, c.halfW * 1.85f)
                        if (KolkataMapLayout.isSignalizedIntersection(c.pos, nz)) {
                            markings.addHorizontalRect(c.pos - c.halfW * 0.48f, nz + 14.0f, c.halfW * 0.44f, 0.28f, 0.019f, laneWhite)
                        }
                    }
                }

                // Flush Chowringhee tramway rails + overhead wires spanning [-272m, +272m]
                if (isChowringhee) {
                    val tZ0 = max(z0, -KolkataMapLayout.TRAM_EXTENT_Z)
                    val tZ1 = min(z1, KolkataMapLayout.TRAM_EXTENT_Z)
                    if (tZ1 - tZ0 > 1f) {
                        emitTramSpan(markings, tZ0, tZ1, steelRail, copperWire)
                    }
                }

                // Road intersection traffic signals at all signalized intersections
                for (nz in KolkataMapLayout.primaryEwLines) {
                    if (nz in z0..z1 && KolkataMapLayout.isSignalizedIntersection(c.pos, nz)) {
                        KolkataStructures.addTrafficSignal(props, c.pos + c.halfW + 1.5f, nz - 10f, isRedActive = false)
                    }
                }
            }
        }

        // Road dividers belonging to this chunk
        for (div in KolkataMapLayout.roadDividers) {
            val midX = (div.minX + div.maxX) * 0.5f
            val midZ = (div.minZ + div.maxZ) * 0.5f
            if (ownerIndex(midX) != ix || ownerIndex(midZ) != iz) continue
            val dx = div.maxX - div.minX
            val dz = div.maxZ - div.minZ
            val isEw = dx >= dz
            val len = if (isEw) dx else dz
            val segs = max(4, (len / 4.5f).toInt())
            val sLen = len / segs
            for (i in 0 until segs) {
                val col = if (i % 2 == 0) kerbBlack else kerbWhite
                if (isEw) {
                    val sx = div.minX + (i + 0.5f) * sLen
                    markings.addBox(sx, 0.22f, midZ, sLen, 0.44f, 0.85f, col, 0.78f, 0.96f)
                } else {
                    val sz = div.minZ + (i + 0.5f) * sLen
                    markings.addBox(midX, 0.22f, sz, 0.85f, 0.44f, sLen, col, 0.78f, 0.96f)
                }
            }
        }

        // ============================================================
        // 2. ROUNDABOUTS BELONGING TO THIS CHUNK
        // ============================================================
        for (rb in KolkataMapLayout.roundabouts) {
            if (ownerIndex(rb.cx) != ix || ownerIndex(rb.cz) != iz) continue
            emitRoundaboutApron(asphalt, farRoad, markings, rb.cx, rb.cz, rb.outerRadius, rb.islandRadius, asphaltTint, laneWhite, asphaltUv)
            if (rb.cx == 0f && rb.cz == 0f) {
                KolkataStructures.addShahidMinarMonument(props, farProps, shadows, 0f, 0f)
                KolkataStructures.addStreetSignPole(props, signage, 11.2f, -15.5f, facingDir = 0, slot = 3)
            } else {
                val kind = when (rb.district) {
                    CityDistrict.BUSINESS -> 0
                    CityDistrict.PARK -> 1
                    CityDistrict.RIVERSIDE -> 2
                    else -> 3
                }
                KolkataStructures.addDistrictRotaryMonument(props, farProps, shadows, rb.cx, rb.cz, rb.islandRadius, kind)
            }
        }

        // ============================================================
        // 3. DISTRICT BLOCKS, SIDEWALKS, PARKS & LANDMARKS OWNED BY CHUNK
        // ============================================================
        var builtCentralNw = false
        var builtCentralNe = false
        var builtCentralSw = false
        var builtCentralSe = false

        for (block in KolkataMapLayout.cityBlocks) {
            // Skip waterfront quay barriers (handled below in riverfront promenade section)
            if (block.col < 0 || block.row < 0) continue

            val bcx = (block.bounds.minX + block.bounds.maxX) * 0.5f
            val bcz = (block.bounds.minZ + block.bounds.maxZ) * 0.5f
            if (ownerIndex(bcx) != ix || ownerIndex(bcz) != iz) continue

            // Exact Phase 2 Central Kolkata Core blocks (preserved!)
            if (block.col in 3..4 && block.row in 3..4) {
                when {
                    block.col == 3 && block.row == 3 -> {
                        if (!builtCentralNw) {
                            builtCentralNw = true
                            emitCentralNwBlock(sidewalk, markings, props, farProps, shadows, signage, kerbBlack, kerbWhite, sidewalkTint, paverUv)
                        }
                    }
                    block.col == 4 && block.row == 3 -> {
                        if (!builtCentralNe) {
                            builtCentralNe = true
                            emitCentralNeBlock(sidewalk, markings, props, farProps, shadows, signage, kerbBlack, kerbWhite, sidewalkTint, paverUv)
                        }
                    }
                    block.col == 3 && block.row == 4 -> {
                        if (!builtCentralSw) {
                            builtCentralSw = true
                            emitCentralSwVictoriaBlock(markings, props, farProps, water, shadows, signage, kerbBlack, kerbWhite)
                        }
                    }
                    block.col == 4 && block.row == 4 -> {
                        if (!builtCentralSe) {
                            builtCentralSe = true
                            emitCentralSeParkStBlock(sidewalk, markings, props, farProps, shadows, signage, kerbBlack, kerbWhite, sidewalkTint, paverUv)
                        }
                    }
                }
                continue
            }

            // Expanded 1.5 km district blocks
            populateDistrictBlock(
                block = block,
                sidewalk = sidewalk,
                markings = markings,
                props = props,
                farProps = farProps,
                water = water,
                shadows = shadows,
                signage = signage,
                kerbBlack = kerbBlack,
                kerbWhite = kerbWhite,
                sidewalkTint = sidewalkTint,
                paverUv = paverUv
            )
        }

        // ============================================================
        // 4. RIVERSIDE PROMENADE QUAY WALLS & SUBURBAN OUTER MEADOWS
        // ============================================================
        emitPerimeterEdgesForChunk(ix, iz, cx0, cx1, cz0, cz1, sidewalk, markings, props, farProps, shadows, signage, sidewalkTint, paverUv)

        // ============================================================
        // 5. STATIC KOLKATA TAXIS, BUSES & TRAMS OWNED BY THIS CHUNK
        // ============================================================
        for (v in KolkataMapLayout.parkedVehicles) {
            if (ownerIndex(v.x) == ix && ownerIndex(v.z) == iz) {
                KolkataVehicles.emitVehicle(props, farProps, shadows, v)
            }
        }

        return KolkataChunkManager.ChunkBundle(
            asphaltNear = asphalt.build(),
            sidewalkNear = sidewalk.build(),
            markingsNear = markings.build(),
            propsNear = props.build(),
            waterNear = water.build(),
            signageNear = signage.build(),
            shadowsNear = shadows.build(),
            farTerrainAndRoad = farRoad.build(),
            farPropsLod = farProps.build()
        )
    }

    // =========================================================================
    // CENTRAL KOLKATA PRESERVED BLOCKS (PHASE 2 HERITAGE CORE)
    // =========================================================================
    private fun emitCentralNwBlock(
        sidewalk: MeshBuilder, markings: MeshBuilder, props: MeshBuilder, farProps: MeshBuilder,
        shadows: MeshBuilder, signage: MeshBuilder, kerbBlack: Int, kerbWhite: Int, sidewalkTint: Int, paverUv: Float
    ) {
        sidewalk.addHorizontalRect(-44f, -43.5f, 32f, 32f, 0.05f, sidewalkTint, uvScale = paverUv)
        addBlockCurbs(markings, -74f, -12f, -74f, -12f, kerbBlack, kerbWhite)
        // Heritage tram depot siding rail
        val halfGauge = KolkataMapLayout.TRAM_GAUGE * 0.5f
        for (railSide in floatArrayOf(-1f, 1f)) {
            markings.addHorizontalRect(-19.5f + railSide * halfGauge, -38f, 0.075f, 14f, 0.068f, CinematicArtPalette.STEEL_TRAM_RAIL)
        }
        KolkataStructures.addColonialBuilding(props, farProps, -50f, -58f, 38f, 22f, 4, wallColor = CinematicArtPalette.WARM_TERRACOTTA, hasPediment = true)
        KolkataStructures.addColonialBuilding(props, farProps, -58f, -26f, 22f, 22f, 3, wallColor = CinematicArtPalette.WARM_LIMESTONE, hasPediment = false)
        KolkataStructures.addOldKolkataShopHouse(props, farProps, -35f, -26f, 14f, 16f, 3, CinematicArtPalette.HONEY_OCHRE, CinematicArtPalette.SHUTTER_TEAL_GREEN, shopFacingDir = 0)
        KolkataStructures.addTeaStall(props, signage, -29f, -15.6f, facingDir = 0)
        KolkataStructures.addSignBoard(signage, -48f, 4.6f, -46.8f, 5.2f, 1.4f, facingDir = 0, slot = 1)
        KolkataStructures.addSignBoard(signage, -35f, 4.2f, -17.8f, 4.6f, 1.2f, facingDir = 0, slot = 6)
        KolkataStructures.addTransitShelter(props, signage, -11.4f, -36f, facingDir = 2, isTramStop = false)
        KolkataStructures.addTransitShelter(props, signage, -11.4f, -56f, facingDir = 2, isTramStop = true)
        KolkataStructures.addTree(props, farProps, shadows, -24f, -66f, 1.05f)
        KolkataStructures.addTree(props, farProps, shadows, -66f, -42f, 1.1f)
    }

    private fun emitCentralNeBlock(
        sidewalk: MeshBuilder, markings: MeshBuilder, props: MeshBuilder, farProps: MeshBuilder,
        shadows: MeshBuilder, signage: MeshBuilder, kerbBlack: Int, kerbWhite: Int, sidewalkTint: Int, paverUv: Float
    ) {
        sidewalk.addHorizontalRect(44f, -43.5f, 32f, 32f, 0.05f, sidewalkTint, uvScale = paverUv)
        addBlockCurbs(markings, 12f, 75f, -74f, -12f, kerbBlack, kerbWhite)
        KolkataStructures.addModernTower(props, farProps, 56f, -56f, 24f, 22f, 7)
        KolkataStructures.addModernTower(props, farProps, 30f, -58f, 18f, 18f, 5, frameColor = CinematicArtPalette.CREAM_PLASTER, glassColor = CinematicArtPalette.MODERN_GLASS)
        KolkataStructures.addOldKolkataShopHouse(props, farProps, 26f, -26f, 16f, 18f, 4, CinematicArtPalette.PASTEL_YELLOW, 0xFF9C343F.toInt(), shopFacingDir = 0)
        KolkataStructures.addOldKolkataShopHouse(props, farProps, 46f, -26f, 16f, 18f, 3, CinematicArtPalette.SOFT_CORAL, CinematicArtPalette.SHUTTER_TEAL_GREEN, shopFacingDir = 0)
        KolkataStructures.addOldKolkataShopHouse(props, farProps, 64f, -26f, 12f, 18f, 3, CinematicArtPalette.MINT_HERITAGE, CinematicArtPalette.KOLKATA_BLUE, shopFacingDir = 2)
        KolkataStructures.addSignBoard(signage, 26f, 4.3f, -16.8f, 4.6f, 1.25f, facingDir = 0, slot = 5)
        KolkataStructures.addSignBoard(signage, 46f, 4.3f, -16.8f, 4.8f, 1.25f, facingDir = 0, slot = 0)
        KolkataStructures.addSignBoard(signage, 70.2f, 4.2f, -26f, 4.6f, 1.25f, facingDir = 2, slot = 6)
        KolkataStructures.addTree(props, farProps, shadows, 42f, -44f, 1.15f)
        KolkataStructures.addTree(props, farProps, shadows, 64f, -40f, 0.95f)
    }

    private fun emitCentralSwVictoriaBlock(
        markings: MeshBuilder, props: MeshBuilder, farProps: MeshBuilder,
        water: MeshBuilder, shadows: MeshBuilder, signage: MeshBuilder, kerbBlack: Int, kerbWhite: Int
    ) {
        props.addHorizontalRect(-43.5f, 43.0f, 30.0f, 30.0f, 0.08f, CinematicArtPalette.GRASS_INFIELD, ao = 0.95f)
        farProps.addHorizontalRect(-43.5f, 43.0f, 30.0f, 30.0f, 0.08f, CinematicArtPalette.GRASS_INFIELD, ao = 0.95f)
        addBlockCurbs(markings, -74f, -12f, 12f, 74f, kerbBlack, kerbWhite)
        KolkataStructures.addVictoriaMemorial(props, farProps, water, shadows, -44f, 48f)
        val fenceWhite = CinematicArtPalette.CREAM_PLASTER
        props.addBox(-44f, 0.55f, 14f, 56f, 0.9f, 0.45f, fenceWhite)
        props.addBox(-44f, 0.55f, 72f, 56f, 0.9f, 0.45f, fenceWhite)
        props.addBox(-72f, 0.55f, 43f, 0.45f, 0.9f, 58f, fenceWhite)
        props.addBox(-15.5f, 0.55f, 43f, 0.45f, 0.9f, 58f, fenceWhite)
        val maidanTrees = arrayOf(
            floatArrayOf(-64f, 24f, 1.25f), floatArrayOf(-24f, 24f, 1.20f),
            floatArrayOf(-66f, 46f, 1.30f), floatArrayOf(-22f, 48f, 1.15f),
            floatArrayOf(-64f, 64f, 1.15f), floatArrayOf(-25f, 65f, 1.20f)
        )
        for (t in maidanTrees) {
            KolkataStructures.addTree(props, farProps, shadows, t[0], t[1], t[2], isLush = true)
        }
        KolkataStructures.addTransitShelter(props, signage, -11.4f, 38f, facingDir = 2, isTramStop = false)
        KolkataStructures.addStreetSignPole(props, signage, -14f, 15.5f, facingDir = 2, slot = 2)
    }

    private fun emitCentralSeParkStBlock(
        sidewalk: MeshBuilder, markings: MeshBuilder, props: MeshBuilder, farProps: MeshBuilder,
        shadows: MeshBuilder, signage: MeshBuilder, kerbBlack: Int, kerbWhite: Int, sidewalkTint: Int, paverUv: Float
    ) {
        sidewalk.addHorizontalRect(44f, 43.0f, 32f, 32f, 0.05f, sidewalkTint, uvScale = paverUv)
        addBlockCurbs(markings, 12f, 75f, 12f, 74f, kerbBlack, kerbWhite)
        KolkataStructures.addColonialBuilding(props, farProps, 34f, 28f, 26f, 18f, 3, wallColor = CinematicArtPalette.SOFT_CORAL, shutterColor = 0xFF8C3636.toInt(), hasPediment = true)
        KolkataStructures.addOldKolkataShopHouse(props, farProps, 62f, 26f, 18f, 18f, 3, CinematicArtPalette.WARM_TERRACOTTA, CinematicArtPalette.SHUTTER_TEAL_GREEN, shopFacingDir = 1)
        KolkataStructures.addOldKolkataShopHouse(props, farProps, 26f, 56f, 18f, 20f, 4, CinematicArtPalette.PASTEL_YELLOW, 0xFF9C343F.toInt(), shopFacingDir = 3)
        KolkataStructures.addModernTower(props, farProps, 56f, 56f, 22f, 20f, 5, frameColor = CinematicArtPalette.MODERN_FRAME, glassColor = CinematicArtPalette.MODERN_GLASS)
        KolkataStructures.addSignBoard(signage, 34f, 4.4f, 18.7f, 5.2f, 1.35f, facingDir = 1, slot = 0)
        KolkataStructures.addSignBoard(signage, 62f, 4.2f, 16.8f, 4.4f, 1.25f, facingDir = 1, slot = 5)
        KolkataStructures.addSignBoard(signage, 16.8f, 4.3f, 56f, 4.6f, 1.25f, facingDir = 3, slot = 6)
        KolkataStructures.addTeaStall(props, signage, 17.5f, 38f, facingDir = 0)
        for (ux in floatArrayOf(26f, 33f, 40f, 56f, 62f)) {
            props.addCylinderY(ux, 0.05f, 12.2f, 0.08f, 0.08f, 2.3f, 6, CinematicArtPalette.TRUNK_BASE)
            props.addFluffyPuff(ux, 2.55f, 12.2f, 1.6f, 0.55f, 1.6f, if (ux.toInt() % 2 == 0) CinematicArtPalette.CURB_TERRACOTTA else CinematicArtPalette.PASTEL_YELLOW, CinematicArtPalette.CREAM_PLASTER, slices = 8, stacks = 2)
        }
        KolkataStructures.addStreetSignPole(props, signage, 15.5f, 14f, facingDir = 2, slot = 0)
    }

    // =========================================================================
    // PROCEDURAL DISTRICT BLOCK POPULATION (6 EXPANDED DISTRICTS)
    // =========================================================================
    private fun populateDistrictBlock(
        block: KolkataMapLayout.CityBlock,
        sidewalk: MeshBuilder,
        markings: MeshBuilder,
        props: MeshBuilder,
        farProps: MeshBuilder,
        water: MeshBuilder,
        shadows: MeshBuilder,
        signage: MeshBuilder,
        kerbBlack: Int,
        kerbWhite: Int,
        sidewalkTint: Int,
        paverUv: Float
    ) {
        val b = block.bounds
        val w = b.maxX - b.minX
        val d = b.maxZ - b.minZ
        val cx = (b.minX + b.maxX) * 0.5f
        val cz = (b.minZ + b.maxZ) * 0.5f
        val seed = abs(block.col * 73 + block.row * 139 + cx.toInt() * 11 + cz.toInt() * 19)

        // Crisp sandstone sidewalk framing every city block cleanly to the road edges (+4.6m apron)
        val pad = 4.6f
        sidewalk.addHorizontalRect(cx, cz, w * 0.5f + pad, d * 0.5f + pad, 0.04f, sidewalkTint, uvScale = paverUv)
        addBlockCurbs(markings, b.minX - pad, b.maxX + pad, b.minZ - pad, b.maxZ + pad, kerbBlack, kerbWhite)

        when (block.district) {
            CityDistrict.BUSINESS -> {
                // Modern corporate glass & cream mid/high-rises with sculpted courtyards
                val slotsX = if (w > 110f) 2 else 1
                val slotsZ = if (d > 110f) 2 else 1
                val cellW = (w - 16f) / slotsX
                val cellD = (d - 16f) / slotsZ
                for (gx in 0 until slotsX) {
                    for (gz in 0 until slotsZ) {
                        val px = b.minX + 8f + (gx + 0.5f) * cellW
                        val pz = b.minZ + 8f + (gz + 0.5f) * cellD
                        val tw = min(28f, cellW * 0.68f)
                        val td = min(26f, cellD * 0.68f)
                        val floors = 5 + ((seed + gx * 3 + gz * 5) % 6)
                        val frame = if ((gx + gz + seed) % 2 == 0) CinematicArtPalette.MODERN_FRAME else CinematicArtPalette.CREAM_PLASTER
                        KolkataStructures.addModernTower(props, farProps, px, pz, tw, td, floors, frameColor = frame)
                    }
                }
                KolkataStructures.addTree(props, farProps, shadows, cx, cz, 1.15f)
                if (seed % 3 == 0) {
                    KolkataStructures.addTransitShelter(props, signage, cx, b.maxZ + 2.6f, facingDir = 0, isTramStop = false)
                }
            }

            CityDistrict.MARKET -> {
                // Dense Old Kolkata shophouses, vibrant awnings, tea stalls & Bengali signage
                val shopPalette = intArrayOf(
                    CinematicArtPalette.PASTEL_YELLOW,
                    CinematicArtPalette.WARM_TERRACOTTA,
                    CinematicArtPalette.SOFT_CORAL,
                    CinematicArtPalette.HONEY_OCHRE,
                    CinematicArtPalette.MINT_HERITAGE
                )
                val awningPalette = intArrayOf(
                    CinematicArtPalette.SHUTTER_TEAL_GREEN,
                    0xFF9C343F.toInt(),
                    CinematicArtPalette.KOLKATA_BLUE
                )
                val cols = if (w > 95f) 3 else 2
                val rows = if (d > 95f) 2 else 1
                val cw = (w - 10f) / cols
                val cd = (d - 12f) / rows
                for (gx in 0 until cols) {
                    for (gz in 0 until rows) {
                        val px = b.minX + 5f + (gx + 0.5f) * cw
                        val pz = b.minZ + 6f + (gz + 0.5f) * cd
                        val sw = min(20f, cw * 0.74f)
                        val sd = min(20f, cd * 0.68f)
                        val floors = 2 + ((seed + gx + gz) % 3)
                        val wc = shopPalette[(seed + gx * 2 + gz) % shopPalette.size]
                        val ac = awningPalette[(seed + gx + gz) % awningPalette.size]
                        val dir = if (gz == 0 && rows > 1) 1 else 0
                        KolkataStructures.addOldKolkataShopHouse(props, farProps, px, pz, sw, sd, floors, wc, ac, shopFacingDir = dir)
                        if (gz == rows - 1 && gx == 0) {
                            KolkataStructures.addSignBoard(signage, px, 4.1f, pz + sd * 0.5f + 0.9f, 4.4f, 1.2f, facingDir = 0, slot = 4 + ((seed + gx) % 3))
                        }
                    }
                }
                if (w > 65f) {
                    KolkataStructures.addTeaStall(props, signage, cx + 6f, b.maxZ - 2.4f, facingDir = 0)
                }
                KolkataStructures.addTree(props, farProps, shadows, cx - w * 0.28f, cz, 1.0f)
            }

            CityDistrict.PARK -> {
                // Expansive Maidan-inspired green parklands, walking paths, lakes, gazebos & dense trees
                val lawnW = w * 0.5f - 1.5f
                val lawnD = d * 0.5f - 1.5f
                props.addHorizontalRect(cx, cz, lawnW, lawnD, 0.08f, CinematicArtPalette.GRASS_INFIELD, ao = 0.95f)
                farProps.addHorizontalRect(cx, cz, lawnW, lawnD, 0.08f, CinematicArtPalette.GRASS_INFIELD, ao = 0.95f)

                // Landscaped sandstone walking cross-paths
                sidewalk.addHorizontalRect(cx, cz, lawnW, 2.2f, 0.095f, sidewalkTint, uvScale = paverUv)
                sidewalk.addHorizontalRect(cx, cz, 2.2f, lawnD, 0.095f, sidewalkTint, uvScale = paverUv)

                // Serene Sarovar lake in large park blocks
                if (w > 90f && d > 90f && seed % 2 == 0) {
                    val lakeW = min(28f, w * 0.28f)
                    val lakeD = min(20f, d * 0.24f)
                    props.addSoftBox(cx, 0.14f, cz, lakeW + 3.5f, 0.26f, lakeD + 3.5f, CinematicArtPalette.MARBLE_SHADE, bevel = 1.4f)
                    water.addHorizontalRect(cx, cz, lakeW * 0.5f, lakeD * 0.5f, 0.29f, CinematicArtPalette.WATER_LAGOON, ao = 0.98f)
                } else {
                    KolkataStructures.addParkPavilion(props, farProps, cx, cz)
                }

                // Lush fluffy canopy cluster around park corners & pathways
                val treeStep = 36f
                var tx = b.minX + 12f
                while (tx <= b.maxX - 12f) {
                    var tz = b.minZ + 12f
                    while (tz <= b.maxZ - 12f) {
                        if (abs(tx - cx) > 15f || abs(tz - cz) > 15f) {
                            val sc = 1.05f + (((tx.toInt() + tz.toInt()) and 3) * 0.12f)
                            KolkataStructures.addTree(props, farProps, shadows, tx, tz, sc, isLush = true)
                        }
                        tz += treeStep
                    }
                    tx += treeStep
                }
            }

            CityDistrict.RIVERSIDE -> {
                // Heritage riverside colonial mansions, warehouses, trees & open ghats overlooking Hooghly
                props.addHorizontalRect(cx, cz, w * 0.5f - 2f, d * 0.5f - 2f, 0.07f, CinematicArtPalette.GRASS_MEADOW, ao = 0.95f)
                farProps.addHorizontalRect(cx, cz, w * 0.5f - 2f, d * 0.5f - 2f, 0.07f, CinematicArtPalette.GRASS_MEADOW, ao = 0.95f)
                val cw = min(34f, w * 0.44f)
                val cd = min(22f, d * 0.36f)
                val wall = if (seed % 2 == 0) CinematicArtPalette.WARM_TERRACOTTA else CinematicArtPalette.WARM_LIMESTONE
                KolkataStructures.addColonialBuilding(props, farProps, cx - w * 0.16f, cz - d * 0.12f, cw, cd, 3 + (seed % 2), wallColor = wall, hasPediment = true)
                if (w > 95f) {
                    KolkataStructures.addOldKolkataShopHouse(props, farProps, cx + w * 0.22f, cz + d * 0.16f, 18f, 18f, 3, CinematicArtPalette.KOLKATA_WHITE, CinematicArtPalette.KOLKATA_BLUE, shopFacingDir = 0)
                }
                KolkataStructures.addTree(props, farProps, shadows, b.minX + 12f, b.maxZ - 12f, 1.25f)
                KolkataStructures.addTree(props, farProps, shadows, b.maxX - 12f, b.minZ + 12f, 1.15f)
                KolkataStructures.addStreetSignPole(props, signage, b.maxX + 2.4f, b.minZ + 8f, facingDir = 2, slot = 3)
            }

            CityDistrict.RESIDENTIAL -> {
                // Pastel multi-story neighborhood apartments, garden villas & pocket park greenery
                val resPalette = intArrayOf(
                    CinematicArtPalette.CREAM_PLASTER,
                    CinematicArtPalette.PASTEL_YELLOW,
                    CinematicArtPalette.MINT_HERITAGE,
                    CinematicArtPalette.SOFT_CORAL,
                    CinematicArtPalette.WARM_LIMESTONE
                )
                props.addHorizontalRect(cx, cz, w * 0.5f - 2f, d * 0.5f - 2f, 0.07f, CinematicArtPalette.GRASS_INFIELD, ao = 0.94f)
                farProps.addHorizontalRect(cx, cz, w * 0.5f - 2f, d * 0.5f - 2f, 0.07f, CinematicArtPalette.GRASS_INFIELD, ao = 0.94f)

                val subX = if (w > 110f) 2 else 1
                val subZ = if (d > 110f) 2 else 1
                val cw = (w - 14f) / subX
                val cd = (d - 14f) / subZ
                for (gx in 0 until subX) {
                    for (gz in 0 until subZ) {
                        val px = b.minX + 7f + (gx + 0.5f) * cw
                        val pz = b.minZ + 7f + (gz + 0.5f) * cd
                        if ((seed + gx + gz) % 4 == 3 && subX > 1) {
                            // Neighborhood pocket park corner
                            KolkataStructures.addTree(props, farProps, shadows, px, pz, 1.2f)
                        } else {
                            val aw = min(24f, cw * 0.62f)
                            val ad = min(20f, cd * 0.62f)
                            val col = resPalette[(seed + gx * 3 + gz) % resPalette.size]
                            val floors = 3 + ((seed + gx + gz) % 3)
                            KolkataStructures.addResidentialApartment(props, farProps, px, pz, aw, ad, floors, col)
                        }
                    }
                }
                KolkataStructures.addTree(props, farProps, shadows, cx, cz, 1.05f)
            }

            CityDistrict.SUBURBAN -> {
                // Airy open green meadows with spaced 1-2 floor terracotta-roofed garden bungalows
                props.addHorizontalRect(cx, cz, w * 0.5f - 2f, d * 0.5f - 2f, 0.07f, CinematicArtPalette.GRASS_MEADOW, ao = 0.95f)
                farProps.addHorizontalRect(cx, cz, w * 0.5f - 2f, d * 0.5f - 2f, 0.07f, CinematicArtPalette.GRASS_MEADOW, ao = 0.95f)

                val col = if (seed % 2 == 0) CinematicArtPalette.CREAM_PLASTER else CinematicArtPalette.PASTEL_YELLOW
                KolkataStructures.addSuburbanVilla(props, farProps, cx - w * 0.18f, cz, min(20f, w * 0.28f), min(16f, d * 0.28f), col)
                if (w > 90f) {
                    KolkataStructures.addSuburbanVilla(props, farProps, cx + w * 0.20f, cz + d * 0.14f, 16f, 14f, CinematicArtPalette.WARM_LIMESTONE, CinematicArtPalette.SHUTTER_TEAL_GREEN)
                }
                KolkataStructures.addTree(props, farProps, shadows, b.minX + 14f, b.maxZ - 14f, 1.25f)
                KolkataStructures.addTree(props, farProps, shadows, b.maxX - 14f, b.minZ + 14f, 1.15f)
            }

            CityDistrict.CENTRAL_KOLKATA -> Unit
        }
    }

    // =========================================================================
    // PERIMETER WATERFRONT QUAY PROMENADE & OUTER SUBURBAN EDGE
    // =========================================================================
    private fun emitPerimeterEdgesForChunk(
        ix: Int, iz: Int,
        cx0: Float, cx1: Float, cz0: Float, cz1: Float,
        sidewalk: MeshBuilder, markings: MeshBuilder, props: MeshBuilder,
        farProps: MeshBuilder, shadows: MeshBuilder, signage: MeshBuilder,
        sidewalkTint: Int, paverUv: Float
    ) {
        val midX = (cx0 + cx1) * 0.5f
        val midZ = (cz0 + cz1) * 0.5f

        // North Hooghly Riverfront Promenade (z = -648 .. -662)
        if (iz == 0 && cx0 < 650f) {
            val px0 = max(-658f, cx0)
            val px1 = min(650f, cx1)
            if (px1 - px0 > 2f) {
                val pmx = (px0 + px1) * 0.5f
                val phx = (px1 - px0) * 0.5f
                sidewalk.addHorizontalRect(pmx, -654.5f, phx, 6.5f, 0.05f, sidewalkTint, uvScale = paverUv)
                // White limestone riverfront balustrade parapet
                markings.addBox(pmx, 0.55f, -660.5f, phx * 2f, 1.1f, 0.9f, CinematicArtPalette.WARM_LIMESTONE, 0.78f, 0.98f)
                farProps.addBox(pmx, 0.55f, -660.5f, phx * 2f, 1.1f, 0.9f, CinematicArtPalette.WARM_LIMESTONE)
                KolkataStructures.addKolkataStreetLight(props, pmx - phx * 0.45f, -658f)
                KolkataStructures.addTree(props, farProps, shadows, pmx + phx * 0.35f, -657.5f, 1.05f)
                if (ix == 2) {
                    KolkataStructures.addStreetSignPole(props, signage, -460f, -653f, facingDir = 0, slot = 3) // HOWRAH ↑
                }
            }
        }

        // West Hooghly Riverfront Promenade (x = -648 .. -662, north of z = +180)
        if (ix == 0 && cz0 < 180f) {
            val pz0 = max(-658f, cz0)
            val pz1 = min(180f, cz1)
            if (pz1 - pz0 > 2f) {
                val pmz = (pz0 + pz1) * 0.5f
                val phz = (pz1 - pz0) * 0.5f
                sidewalk.addHorizontalRect(-654.5f, pmz, 6.5f, phz, 0.05f, sidewalkTint, uvScale = paverUv)
                markings.addBox(-660.5f, 0.55f, pmz, 0.9f, 1.1f, phz * 2f, CinematicArtPalette.WARM_LIMESTONE, 0.78f, 0.98f)
                farProps.addBox(-660.5f, 0.55f, pmz, 0.9f, 1.1f, phz * 2f, CinematicArtPalette.WARM_LIMESTONE)
                KolkataStructures.addKolkataStreetLight(props, -658f, pmz)
            }
        }

        // Outer East & South Suburban shoulder meadows (trees & garden villas outside ±662m)
        if (ix == 9 && cz1 > -520f) {
            sidewalk.addHorizontalRect(654f, midZ, 6f, 75f, 0.04f, sidewalkTint, uvScale = paverUv)
            if (iz in 1..8) {
                KolkataStructures.addSuburbanVilla(props, farProps, 704f, midZ, 18f, 16f, CinematicArtPalette.CREAM_PLASTER)
                KolkataStructures.addTree(props, farProps, shadows, 676f, midZ - 26f, 1.2f)
                KolkataStructures.addTree(props, farProps, shadows, 725f, midZ + 28f, 1.15f)
            }
        }
        if (iz == 9 && cx1 > -520f) {
            sidewalk.addHorizontalRect(midX, 654f, 75f, 6f, 0.04f, sidewalkTint, uvScale = paverUv)
            if (ix in 1..8) {
                KolkataStructures.addSuburbanVilla(props, farProps, midX, 704f, 18f, 16f, CinematicArtPalette.PASTEL_YELLOW)
                KolkataStructures.addTree(props, farProps, shadows, midX - 28f, 676f, 1.2f)
                KolkataStructures.addTree(props, farProps, shadows, midX + 28f, 725f, 1.15f)
            }
        }
    }

    // =========================================================================
    // ROAD STRIP, ROUNDABOUT & TRAMWAY GEOMETRY HELPERS
    // =========================================================================
    private fun addRoadStripX(
        asphalt: MeshBuilder,
        farRoad: MeshBuilder,
        x0: Float, x1: Float, cz: Float, halfW: Float, y: Float,
        tint: Int, wear: Int, uvScale: Float
    ) {
        val cx = (x0 + x1) * 0.5f
        val hx = (x1 - x0) * 0.5f
        asphalt.addHorizontalRect(cx, cz, hx, halfW, y, tint, uvScale = uvScale, ao = 0.90f)
        farRoad.addHorizontalRect(cx, cz, hx, halfW, y, tint, uvScale = uvScale, ao = 0.90f)
        for (lane in floatArrayOf(-halfW * 0.48f, halfW * 0.48f)) {
            asphalt.addHorizontalRect(cx, cz + lane, hx, 0.9f, y + 0.002f, wear, uvScale = uvScale, ao = 0.92f)
        }
    }

    private fun addRoadStripZ(
        asphalt: MeshBuilder,
        farRoad: MeshBuilder,
        z0: Float, z1: Float, cx: Float, halfW: Float, y: Float,
        tint: Int, wear: Int, uvScale: Float
    ) {
        val cz = (z0 + z1) * 0.5f
        val hz = (z1 - z0) * 0.5f
        asphalt.addHorizontalRect(cx, cz, halfW, hz, y, tint, uvScale = uvScale, ao = 0.90f)
        farRoad.addHorizontalRect(cx, cz, halfW, hz, y, tint, uvScale = uvScale, ao = 0.90f)
        for (lane in floatArrayOf(-halfW * 0.48f, halfW * 0.48f)) {
            asphalt.addHorizontalRect(cx + lane, cz, 0.9f, hz, y + 0.002f, wear, uvScale = uvScale, ao = 0.92f)
        }
    }

    private fun emitRoundaboutApron(
        asphalt: MeshBuilder,
        farRoad: MeshBuilder,
        markings: MeshBuilder,
        cx: Float,
        cz: Float,
        outerR: Float,
        islandR: Float,
        asphaltTint: Int,
        laneWhite: Int,
        asphaltUv: Float
    ) {
        val segs = 24
        val innerR = islandR - 0.3f
        val dA = (PI * 2.0 / segs).toFloat()
        for (i in 0 until segs) {
            val a0 = i * dA
            val a1 = a0 + dA
            val c0 = cos(a0); val s0 = sin(a0)
            val c1 = cos(a1); val s1 = sin(a1)
            asphalt.addQuad(
                cx + c0 * outerR, 0.006f, cz + s0 * outerR,
                cx + c1 * outerR, 0.006f, cz + s1 * outerR,
                cx + c1 * innerR, 0.006f, cz + s1 * innerR,
                cx + c0 * innerR, 0.006f, cz + s0 * innerR,
                asphaltTint,
                u1 = (cx + c0 * outerR) * asphaltUv, v1 = (cz + s0 * outerR) * asphaltUv,
                u2 = (cx + c1 * outerR) * asphaltUv, v2 = (cz + s1 * outerR) * asphaltUv,
                u3 = (cx + c1 * innerR) * asphaltUv, v3 = (cz + s1 * innerR) * asphaltUv,
                u4 = (cx + c0 * innerR) * asphaltUv, v4 = (cz + s0 * innerR) * asphaltUv,
                ao1 = 0.90f, ao2 = 0.90f, ao3 = 0.87f, ao4 = 0.87f
            )
            if (i % 2 == 0) {
                farRoad.addQuad(
                    cx + c0 * outerR, 0.006f, cz + s0 * outerR,
                    cx + c1 * outerR, 0.006f, cz + s1 * outerR,
                    cx + c1 * innerR, 0.006f, cz + s1 * innerR,
                    cx + c0 * innerR, 0.006f, cz + s0 * innerR,
                    asphaltTint
                )
                val midR = (outerR + innerR) * 0.5f
                markings.addQuad(
                    cx + c0 * (midR + 0.14f), 0.018f, cz + s0 * (midR + 0.14f),
                    cx + c1 * (midR + 0.14f), 0.018f, cz + s1 * (midR + 0.14f),
                    cx + c1 * (midR - 0.14f), 0.018f, cz + s1 * (midR - 0.14f),
                    cx + c0 * (midR - 0.14f), 0.018f, cz + s0 * (midR - 0.14f),
                    laneWhite
                )
            }
        }
    }

    private fun emitTramSpan(
        markings: MeshBuilder,
        z0: Float,
        z1: Float,
        steelRail: Int,
        copperWire: Int
    ) {
        // Clip out central Shahid Minar rotary zone (-20..20) cleanly
        val subSpans = ArrayList<Pair<Float, Float>>(2)
        if (z0 < -20f) subSpans.add(z0 to min(z1, -20f))
        if (z1 > 20f) subSpans.add(max(z0, 20f) to z1)
        val trackCenters = floatArrayOf(KolkataMapLayout.TRAM_TRACK_LEFT_X, KolkataMapLayout.TRAM_TRACK_RIGHT_X)
        val halfGauge = KolkataMapLayout.TRAM_GAUGE * 0.5f

        for ((sz0, sz1) in subSpans) {
            if (sz1 - sz0 <= 0.5f) continue
            val mz = (sz0 + sz1) * 0.5f
            val hz = (sz1 - sz0) * 0.5f
            for (tc in trackCenters) {
                for (railSide in floatArrayOf(-1f, 1f)) {
                    val rx = tc + railSide * halfGauge
                    markings.addHorizontalRect(rx, mz, 0.075f, hz, 0.017f, steelRail)
                }
                markings.addBox(tc, 5.55f, mz, 0.04f, 0.04f, hz * 2f, copperWire)
            }
            var wz = kotlin.math.ceil((sz0 + 6f) / 28f) * 28f
            while (wz < sz1 - 4f) {
                markings.addBox(0f, 5.65f, wz, 18.2f, 0.07f, 0.07f, 0xFF3E4854.toInt())
                wz += 28f
            }
        }
    }

    private fun addBlockCurbs(
        m: MeshBuilder,
        minX: Float, maxX: Float, minZ: Float, maxZ: Float,
        c1: Int, c2: Int
    ) {
        val seg = 10.0f
        var idx = 0
        var x = minX
        while (x < maxX - 0.5f) {
            val w = min(seg, maxX - x)
            val col = if (idx++ % 2 == 0) c1 else c2
            m.addBox(x + w * 0.5f, 0.11f, minZ, w, 0.22f, 0.45f, col, 0.78f, 0.98f)
            m.addBox(x + w * 0.5f, 0.11f, maxZ, w, 0.22f, 0.45f, col, 0.78f, 0.98f)
            x += seg
        }
        var z = minZ
        while (z < maxZ - 0.5f) {
            val l = min(seg, maxZ - z)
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
