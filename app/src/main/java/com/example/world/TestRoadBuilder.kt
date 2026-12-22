package com.example.world

import com.example.physics.TestTrackLayout
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Enhanced Phase 1 stylized Indian stadium test track environment:
 * - Separate UV-mapped asphalt, grass, and interlocking paver sidewalk meshes
 * - Crisp road markings, directional arrows, zebra crossings, checkered start line, beveled Indian curbs with AO
 * - Soft feathered ground AO contact shadows under trees, arch pillars, and monument
 * - Spatial frustum-culled quadrant chunks with near/far LOD separation
 * - Multi-tier neem/mango trees, curved double-arm LED streetlights, corrugated W-beam guardrails with reflectors,
 *   arched NH-style kilometer stones, Jaipur sandstone Chhatri roundabout pavilion + marigold planter rings
 * - Layered Indian skyline with recessed windows & rooftop tanks, rolling Aravalli hills, radiant golden sun disk
 */
object TestRoadBuilder {

    data class WorldMeshes(
        val grassMesh: GlMesh,
        val asphaltMesh: GlMesh,
        val sidewalkMesh: GlMesh,
        val markingsAndCurbs: GlMesh,
        val groundShadows: GlMesh,
        val nearChunks: List<WorldChunk>,
        val farLodChunks: List<WorldChunk>,
        val skylineAndHills: GlMesh,
        val skyDome: GlMesh
    ) {
        fun upload() {
            grassMesh.uploadToGpu()
            asphaltMesh.uploadToGpu()
            sidewalkMesh.uploadToGpu()
            markingsAndCurbs.uploadToGpu()
            groundShadows.uploadToGpu()
            nearChunks.forEach { it.mesh.uploadToGpu() }
            farLodChunks.forEach { it.mesh.uploadToGpu() }
            skylineAndHills.uploadToGpu()
            skyDome.uploadToGpu()
        }

        fun release() {
            grassMesh.release()
            asphaltMesh.release()
            sidewalkMesh.release()
            markingsAndCurbs.release()
            groundShadows.release()
            nearChunks.forEach { it.mesh.release() }
            farLodChunks.forEach { it.mesh.release() }
            skylineAndHills.release()
            skyDome.release()
        }
    }

    fun build(): WorldMeshes {
        val grass = MeshBuilder(2048)
        val asphalt = MeshBuilder(8192)
        val sidewalk = MeshBuilder(8192)
        val curbs = MeshBuilder(12288)
        val shadows = MeshBuilder(4096)

        // Spatial quadrant builders for frustum culling (NE, NW, SE, SW) + Center Monument + Arch
        val nearBuilders = Array(4) { MeshBuilder(4096) }
        val farBuilders = Array(4) { MeshBuilder(1024) }
        val centerBuilder = MeshBuilder(4096)
        val archBuilder = MeshBuilder(2048)
        val skyline = MeshBuilder(6144)

        val asphaltTint = 0xFF343B46.toInt()
        val asphaltWear = 0xFF282E38.toInt()
        val laneWhite = 0xFFF4F6FA.toInt()
        val shoulderYellow = 0xFFE9B62A.toInt()
        val kerbRed = 0xFFD84136.toInt()
        val kerbWhite = 0xFFF2EFE8.toInt()
        val kerbSaffron = 0xFFFF7A1A.toInt()
        val sidewalkTint = 0xFFD4C9BA.toInt()
        val grassTint = 0xFF67A84E.toInt()
        val grassInnerTint = 0xFF5A9A43.toInt()

        val r = TestTrackLayout.LOOP_RADIUS
        val hz = TestTrackLayout.STRAIGHT_HALF_Z
        val rw = TestTrackLayout.ROAD_HALF_WIDTH
        val sw = TestTrackLayout.SIDEWALK_WIDTH

        // ============================================================
        // 1. TILED TEXTURED GRASS TERRAIN (no flat checker blocks!)
        // ============================================================
        grass.addHorizontalRect(0f, 0f, 360f, 360f, -0.05f, grassTint, uvScale = 0.09f)
        // Rich manicured stadium infield grass pad
        grass.addHorizontalRect(0f, 0f, r - rw - sw, hz, -0.035f, grassInnerTint, uvScale = 0.14f)

        // ============================================================
        // 2. TEXTURED ASPHALT STADIUM LOOP, SIDEWALKS, CURBS & MARKINGS
        // ============================================================
        val straightSegs = 20
        val segLen = (hz * 2f) / straightSegs
        val asphaltUv = 0.14f
        val paverUv = 0.38f

        for (side in intArrayOf(-1, 1)) {
            val cx = side * r
            for (i in 0 until straightSegs) {
                val z0 = -hz + i * segLen
                val z1 = z0 + segLen
                val midZ = (z0 + z1) * 0.5f

                // Main asphalt with AO darkening right along curb gutters
                asphalt.addQuad(
                    cx - rw, 0f, z1, cx + rw, 0f, z1, cx + rw, 0f, z0, cx - rw, 0f, z0,
                    asphaltTint,
                    u1 = (cx - rw) * asphaltUv, v1 = z1 * asphaltUv,
                    u2 = (cx + rw) * asphaltUv, v2 = z1 * asphaltUv,
                    u3 = (cx + rw) * asphaltUv, v3 = z0 * asphaltUv,
                    u4 = (cx - rw) * asphaltUv, v4 = z0 * asphaltUv,
                    ao1 = 0.72f, ao2 = 0.72f, ao3 = 0.72f, ao4 = 0.72f
                )
                // Bright sunlit center lane tire-path sheen
                for (laneOff in floatArrayOf(-3.4f, 3.4f)) {
                    val lx = cx + laneOff
                    asphalt.addQuad(
                        lx - 1.35f, 0.004f, z1, lx + 1.35f, 0.004f, z1,
                        lx + 1.35f, 0.004f, z0, lx - 1.35f, 0.004f, z0,
                        asphaltWear,
                        u1 = 0f, v1 = z1 * asphaltUv, u2 = 0.4f, v2 = z1 * asphaltUv,
                        u3 = 0.4f, v3 = z0 * asphaltUv, u4 = 0f, v4 = z0 * asphaltUv,
                        ao1 = 0.96f, ao2 = 0.96f, ao3 = 0.96f, ao4 = 0.96f
                    )
                }

                // Raised paver-textured concrete sidewalks (skip crossroad opening on inner side)
                val skipInner = kotlin.math.abs(midZ) < TestTrackLayout.CROSS_ROAD_HALF_WIDTH + 1.2f
                if (!(skipInner && side == 1)) {
                    if (!(skipInner && side == -1)) {
                        // Left sidewalk
                        sidewalk.addBox(
                            cx - rw - sw * 0.5f, 0.09f, midZ, sw, 0.18f, segLen + 0.02f,
                            sidewalkTint, bottomAo = 0.70f, topAo = 1f, uvScale = paverUv
                        )
                        // Right sidewalk
                        sidewalk.addBox(
                            cx + rw + sw * 0.5f, 0.09f, midZ, sw, 0.18f, segLen + 0.02f,
                            sidewalkTint, bottomAo = 0.70f, topAo = 1f, uvScale = paverUv
                        )
                    }
                }
                if (skipInner) {
                    // Always keep outer sidewalk continuous across the T-junction
                    val outSign = side
                    sidewalk.addBox(
                        cx + outSign * (rw + sw * 0.5f), 0.09f, midZ, sw, 0.18f, segLen + 0.02f,
                        sidewalkTint, bottomAo = 0.70f, topAo = 1f, uvScale = paverUv
                    )
                }

                // Crisp beveled alternating Indian red/white curbs with gutter AO
                val kerbCol = if (i % 2 == 0) kerbRed else kerbWhite
                val outX = cx + side * (rw + 0.22f)
                curbs.addBox(outX, 0.105f, midZ, 0.44f, 0.21f, segLen, kerbCol, bottomAo = 0.65f, topAo = 1f)
                if (!skipInner) {
                    val inX = cx - side * (rw + 0.22f)
                    curbs.addBox(inX, 0.105f, midZ, 0.44f, 0.21f, segLen, kerbCol, bottomAo = 0.65f, topAo = 1f)
                }

                // Subtle storm drain grates recessed next to curb every 4 segments
                if (i % 4 == 2) {
                    curbs.addHorizontalRect(cx + side * (rw - 0.35f), midZ, 0.28f, 0.65f, 0.012f, 0xFF1A2029.toInt())
                }

                // Edge yellow lines
                curbs.addHorizontalRect(cx - rw + 0.55f, midZ, 0.14f, segLen * 0.5f, 0.014f, shoulderYellow)
                curbs.addHorizontalRect(cx + rw - 0.55f, midZ, 0.14f, segLen * 0.5f, 0.014f, shoulderYellow)

                // Dashed center lane line (skip near crossroad intersection)
                if (i % 2 == 0 && kotlin.math.abs(midZ) > 9.5f) {
                    curbs.addHorizontalRect(cx, midZ, 0.17f, segLen * 0.35f, 0.016f, laneWhite)
                }
            }
        }

        // Painted directional lane arrows on both straights for authentic proving-ground feel
        addRoadArrow(curbs, r + 3.4f, 28f, north = true, color = laneWhite)
        addRoadArrow(curbs, r + 3.4f, -18f, north = true, color = laneWhite)
        addRoadArrow(curbs, -r - 3.4f, -26f, north = false, color = laneWhite)
        addRoadArrow(curbs, -r - 3.4f, 22f, north = false, color = laneWhite)

        // Semicircular North (-hz) and South (+hz) turns
        val arcSegs = 32
        val rInner = r - rw
        val rOuter = r + rw
        for (end in intArrayOf(-1, 1)) {
            val cz = end * hz
            val startAngle = if (end == 1) 0f else PI.toFloat()
            val dAngle = PI.toFloat() / arcSegs
            for (i in 0 until arcSegs) {
                val a0 = startAngle + i * dAngle
                val a1 = a0 + dAngle
                val c0 = cos(a0); val s0 = sin(a0)
                val c1 = cos(a1); val s1 = sin(a1)
                val u0 = a0 * r * asphaltUv
                val u1 = a1 * r * asphaltUv

                asphalt.addQuad(
                    c0 * rInner, 0f, cz + s0 * rInner,
                    c1 * rInner, 0f, cz + s1 * rInner,
                    c1 * rOuter, 0f, cz + s1 * rOuter,
                    c0 * rOuter, 0f, cz + s0 * rOuter,
                    asphaltTint,
                    u1 = 0f, v1 = u0, u2 = 0f, v2 = u1,
                    u3 = rw * 2f * asphaltUv, v3 = u1, u4 = rw * 2f * asphaltUv, v4 = u0,
                    ao1 = 0.72f, ao2 = 0.72f, ao3 = 0.72f, ao4 = 0.72f
                )

                // Paver-textured curved sidewalks
                addArcStripTextured(sidewalk, cz, rInner - sw, rInner, a0, a1, 0.18f, sidewalkTint, paverUv)
                addArcStripTextured(sidewalk, cz, rOuter, rOuter + sw, a0, a1, 0.18f, sidewalkTint, paverUv)

                // Alternating red/white Indian curbs with gutter AO
                val kerbCol = if (i % 2 == 0) kerbRed else kerbWhite
                addArcStrip(curbs, cz, rInner - 0.42f, rInner + 0.04f, a0, a1, 0.21f, kerbCol, bottomAo = 0.65f)
                addArcStrip(curbs, cz, rOuter - 0.04f, rOuter + 0.42f, a0, a1, 0.21f, kerbCol, bottomAo = 0.65f)

                // Inner & outer yellow shoulder lines
                addArcFlatLine(curbs, cz, rInner + 0.44f, rInner + 0.70f, a0, a1, 0.015f, shoulderYellow)
                addArcFlatLine(curbs, cz, rOuter - 0.70f, rOuter - 0.44f, a0, a1, 0.015f, shoulderYellow)

                // Dashed curved white centerline
                if (i % 2 == 0) {
                    val ma0 = a0 + dAngle * 0.14f
                    val ma1 = a1 - dAngle * 0.14f
                    addArcFlatLine(curbs, cz, r - 0.17f, r + 0.17f, ma0, ma1, 0.016f, laneWhite)
                }

                // Chevron hazard boards around outer curve edge
                if (i % 4 == 2) {
                    val midA = (a0 + a1) * 0.5f
                    val px = cos(midA) * (rOuter + sw + 1.5f)
                    val pz = cz + sin(midA) * (rOuter + sw + 1.5f)
                    val qi = quadrantIndex(px, pz)
                    addChevronSign(nearBuilders[qi], px, pz, midA)
                }
            }
        }

        // ============================================================
        // 3. CENTRAL CROSSROAD, ZEBRA CROSSINGS & ROUNDABOUT
        // ============================================================
        val cw = TestTrackLayout.CROSS_ROAD_HALF_WIDTH
        asphalt.addHorizontalRect(0f, 0f, r - rw + 0.4f, cw, 0.005f, asphaltTint, uvScale = asphaltUv)
        // Crossroad curbs & shoulder yellow lines
        for (sz in floatArrayOf(-1f, 1f)) {
            curbs.addBox(-29f, 0.09f, sz * (cw + 0.2f), 26f, 0.18f, 0.4f, kerbWhite, bottomAo = 0.66f)
            curbs.addBox(29f, 0.09f, sz * (cw + 0.2f), 26f, 0.18f, 0.4f, kerbWhite, bottomAo = 0.66f)
            curbs.addHorizontalRect(-29f, sz * (cw - 0.4f), 14f, 0.13f, 0.015f, shoulderYellow)
            curbs.addHorizontalRect(29f, sz * (cw - 0.4f), 14f, 0.13f, 0.015f, shoulderYellow)
        }
        // Dashed crossroad centerline
        for (x in listOf(-41f, -33f, -25f, 25f, 33f, 41f)) {
            curbs.addHorizontalRect(x, 0f, 2.2f, 0.15f, 0.018f, laneWhite)
        }
        // Crisp zebra crossings at both T-junctions
        for (sx in listOf(-r + rw + 2.5f, r - rw - 2.5f)) {
            for (stripe in -4..4) {
                curbs.addHorizontalRect(sx, stripe * 1.18f, 1.55f, 0.34f, 0.02f, laneWhite)
            }
        }

        // Roundabout paved ring & upgraded Jaipur Chhatri sandstone pavilion monument
        val rOut = TestTrackLayout.ROUNDABOUT_OUTER_RADIUS
        val rIsl = TestTrackLayout.ROUNDABOUT_ISLAND_RADIUS
        val rbSegs = 32
        val rbStep = (PI * 2.0 / rbSegs).toFloat()
        for (i in 0 until rbSegs) {
            val a0 = i * rbStep
            val a1 = a0 + rbStep
            val c0 = cos(a0); val s0 = sin(a0)
            val c1 = cos(a1); val s1 = sin(a1)
            asphalt.addQuad(
                c0 * rIsl, 0.008f, s0 * rIsl,
                c1 * rIsl, 0.008f, s1 * rIsl,
                c1 * rOut, 0.008f, s1 * rOut,
                c0 * rOut, 0.008f, s0 * rOut,
                asphaltTint,
                u1 = 0f, v1 = a0 * rOut * asphaltUv, u2 = 0f, v2 = a1 * rOut * asphaltUv,
                u3 = (rOut - rIsl) * asphaltUv, v3 = a1 * rOut * asphaltUv,
                u4 = (rOut - rIsl) * asphaltUv, v4 = a0 * rOut * asphaltUv,
                ao1 = 0.72f, ao2 = 0.72f, ao3 = 0.88f, ao4 = 0.88f
            )
            addArcStrip(
                curbs, 0f, rIsl - 0.55f, rIsl + 0.1f, a0, a1, 0.36f,
                if (i % 2 == 0) kerbSaffron else kerbWhite,
                bottomAo = 0.62f
            )
            if (i % 2 == 0) {
                addArcFlatLine(curbs, 0f, rOut - 0.45f, rOut - 0.2f, a0, a1, 0.018f, laneWhite)
            }
        }
        buildRoundaboutMonument(centerBuilder, shadows, rIsl)

        // ============================================================
        // 4. START / FINISH CHECKERED STRIP & TRUSS GANTRY ARCH
        // ============================================================
        val startZ = TestTrackLayout.START_ARCH_Z
        for (row in 0..2) {
            for (col in -5..5) {
                val c = if ((row + col) % 2 == 0) laneWhite else 0xFF1A2029.toInt()
                curbs.addHorizontalRect(
                    r + col * 1.18f, startZ + (row - 1f) * 0.92f,
                    0.59f, 0.46f, 0.02f, c
                )
            }
        }
        buildStartGantryArch(archBuilder, shadows, r, rw, startZ)

        // ============================================================
        // 5. SPATIAL CHUNKED PROPS: TREES, STREETLIGHTS, KM STONES, GUARDRAILS
        // ============================================================
        for (side in intArrayOf(-1, 1)) {
            val lightX = side * (r + rw + sw + 1.45f)
            for (z in -44..44 step 22) {
                val qi = quadrantIndex(lightX, z.toFloat())
                addDetailedStreetLight(nearBuilders[qi], shadows, lightX, z.toFloat(), inwardSign = -side)
                addSimpleStreetLightLod(farBuilders[qi], lightX, z.toFloat())
            }

            // Lush layered neem/mango trees inside & outside the straights
            for (z in -44..44 step 18) {
                val txOut = side * (r + rw + sw + 8.0f)
                val sOut = 1.02f + (((z * 3 + side * 5) and 3) * 0.13f)
                val qiOut = quadrantIndex(txOut, z.toFloat())
                addDetailedTree(nearBuilders[qiOut], shadows, txOut, z.toFloat(), sOut, seed = z + side * 13)
                addSimpleTreeLod(farBuilders[qiOut], txOut, z.toFloat(), sOut)

                if (kotlin.math.abs(z) > 14) {
                    val txIn = side * (r - rw - sw - 8.4f)
                    val sIn = 0.92f + ((z and 1) * 0.14f)
                    val qiIn = quadrantIndex(txIn, (z + 5).toFloat())
                    addDetailedTree(nearBuilders[qiIn], shadows, txIn, (z + 5).toFloat(), sIn, seed = z + 99)
                    addSimpleTreeLod(farBuilders[qiIn], txIn, (z + 5).toFloat(), sIn)
                }
            }

            // Arched Indian NH-style kilometer stones
            for (z in listOf(-32f, 0f, 32f)) {
                val kx = side * (r + rw + sw + 0.65f)
                val qi = quadrantIndex(kx, z)
                addKilometerStone(nearBuilders[qi], shadows, kx, z)
            }
        }

        // Corrugated W-beam perimeter guardrails with amber reflectors & flanged posts
        val fenceR = r + TestTrackLayout.WORLD_BOUNDARY_OFFSET
        for (side in intArrayOf(-1, 1)) {
            val fx = side * fenceR
            for (seg in -5..4) {
                val zMid = seg * 10f + 5f
                val qi = quadrantIndex(fx, zMid)
                val b = nearBuilders[qi]
                b.addBox(fx, 0.56f, seg * 10f, 0.24f, 1.12f, 0.24f, 0xFF394557.toInt(), bottomAo = 0.62f)
                b.addBox(fx, 0.08f, seg * 10f, 0.42f, 0.16f, 0.42f, 0xFF8C96A5.toInt(), bottomAo = 0.6f)
                // Upper & lower W-beam corrugated rail + crimson reflective band
                b.addBox(fx, 0.90f, zMid, 0.16f, 0.24f, 10.02f, 0xFFDAE1EC.toInt(), bottomAo = 0.78f)
                b.addBox(fx, 0.64f, zMid, 0.14f, 0.18f, 10.02f, 0xFFC5CDD9.toInt(), bottomAo = 0.72f)
                b.addBox(fx - side * 0.09f, 0.90f, zMid, 0.04f, 0.08f, 1.4f, if (seg % 2 == 0) shoulderYellow else kerbRed)
            }
        }
        for (end in intArrayOf(-1, 1)) {
            val cz = end * hz
            val startA = if (end == 1) 0f else PI.toFloat()
            val fenceSegs = 24
            val da = PI.toFloat() / fenceSegs
            for (i in 0 until fenceSegs) {
                val a0 = startA + i * da
                val a1 = a0 + da
                val px = cos(a0) * fenceR
                val pz = cz + sin(a0) * fenceR
                val b = nearBuilders[quadrantIndex(px, pz)]
                b.addBox(px, 0.56f, pz, 0.24f, 1.12f, 0.24f, 0xFF394557.toInt(), bottomAo = 0.62f)
                b.addBox(px, 0.08f, pz, 0.42f, 0.16f, 0.42f, 0xFF8C96A5.toInt(), bottomAo = 0.6f)
                addArcStrip(
                    b, cz, fenceR - 0.10f, fenceR + 0.10f, a0, a1, 0.24f,
                    if (i % 2 == 0) 0xFFE6EAF0.toInt() else kerbRed, baseY = 0.74f, bottomAo = 0.72f
                )
            }
        }

        // ============================================================
        // 6. LAYERED INDIAN SKYLINE, WINDOW BANDS & ROLLING HILLS
        // ============================================================
        buildSkylineAndHills(skyline)

        // ============================================================
        // 7. GOLDEN-AFTERNOON SKY DOME WITH RADIANT SUN DISK
        // ============================================================
        val sky = buildSkyDome()

        // Package spatial chunks with accurate bounding spheres
        val chunkCenters = arrayOf(
            floatArrayOf(46f, 4f, -46f),  // NE (0)
            floatArrayOf(-46f, 4f, -46f), // NW (1)
            floatArrayOf(46f, 4f, 46f),   // SE (2)
            floatArrayOf(-46f, 4f, 46f)   // SW (3)
        )
        val nearChunks = mutableListOf<WorldChunk>()
        val farLodChunks = mutableListOf<WorldChunk>()
        for (i in 0 until 4) {
            val c = chunkCenters[i]
            nearChunks.add(WorldChunk(nearBuilders[i].build(), c[0], c[1], c[2], 78f))
            farLodChunks.add(WorldChunk(farBuilders[i].build(), c[0], c[1], c[2], 78f))
        }
        nearChunks.add(WorldChunk(centerBuilder.build(), 0f, 4f, 0f, 14f))
        nearChunks.add(WorldChunk(archBuilder.build(), r, 4f, startZ, 18f))

        return WorldMeshes(
            grassMesh = grass.build(),
            asphaltMesh = asphalt.build(),
            sidewalkMesh = sidewalk.build(),
            markingsAndCurbs = curbs.build(),
            groundShadows = shadows.build(),
            nearChunks = nearChunks,
            farLodChunks = farLodChunks,
            skylineAndHills = skyline.build(),
            skyDome = sky
        )
    }

    private fun quadrantIndex(x: Float, z: Float): Int = when {
        x >= 0f && z < 0f -> 0  // NE
        x < 0f && z < 0f -> 1   // NW
        x >= 0f && z >= 0f -> 2 // SE
        else -> 3               // SW
    }

    private fun buildRoundaboutMonument(b: MeshBuilder, shadows: MeshBuilder, rIsl: Float) {
        val sandstone = 0xFFD98764.toInt()
        val sandstoneDeep = 0xFFB86545.toInt()
        val creamMarble = 0xFFF4ECDF.toInt()
        val goldFinial = 0xFFF5C142.toInt()
        val lawnGreen = 0xFF4F9C3C.toInt()
        val marigold = 0xFFFF981A.toInt()
        val magentaFlower = 0xFFD94A7A.toInt()

        // Lush raised inner garden + marigold border ring
        b.addCylinderY(0f, 0f, 0f, rIsl - 0.50f, rIsl - 0.68f, 0.34f, 20, lawnGreen, bottomAo = 0.68f)
        for (i in 0 until 12) {
            val a = (i / 12f) * (PI * 2f).toFloat()
            val fx = cos(a) * (rIsl - 1.35f)
            val fz = sin(a) * (rIsl - 1.35f)
            val col = if (i % 2 == 0) marigold else magentaFlower
            b.addLowPolyCanopy(fx, 0.62f, fz, 0.68f, 0.52f, col, 0xFF2D6622.toInt(), segments = 6)
        }

        // Stepped octagonal sandstone plinth
        b.addCylinderY(0f, 0.34f, 0f, 3.65f, 3.55f, 0.42f, 8, sandstoneDeep, bottomAo = 0.68f)
        b.addCylinderY(0f, 0.76f, 0f, 2.95f, 2.85f, 0.46f, 8, sandstone, bottomAo = 0.78f)
        b.addCylinderY(0f, 1.22f, 0f, 2.65f, 2.65f, 0.14f, 8, creamMarble)

        // Four corner Jaipur pavilion columns supporting a chhatri dome
        val pOff = 1.48f
        for (sx in floatArrayOf(-1f, 1f)) {
            for (sz in floatArrayOf(-1f, 1f)) {
                val px = sx * pOff
                val pz = sz * pOff
                b.addCylinderY(px, 1.36f, pz, 0.28f, 0.22f, 2.75f, 8, creamMarble, bottomAo = 0.74f)
                b.addBox(px, 4.02f, pz, 0.62f, 0.22f, 0.62f, sandstone)
            }
        }
        // Central carved pedestal urn
        b.addCylinderY(0f, 1.36f, 0f, 0.72f, 0.48f, 1.35f, 8, sandstoneDeep)
        b.addLowPolyCanopy(0f, 2.9f, 0f, 0.68f, 0.55f, goldFinial, sandstone)

        // Overhanging chhatri eaves (chhajja) + scalloped cream cornice
        b.addCylinderY(0f, 4.10f, 0f, 3.05f, 2.45f, 0.34f, 8, sandstoneDeep, bottomAo = 0.66f)
        b.addCylinderY(0f, 4.44f, 0f, 2.48f, 2.40f, 0.28f, 8, creamMarble)
        // Onion/lotus sandstone & cream dome + gilded finial spire
        b.addLowPolyCanopy(0f, 5.6f, 0f, 2.15f, 2.05f, sandstone, creamMarble, segments = 10)
        b.addCylinderY(0f, 6.7f, 0f, 0.36f, 0.14f, 0.65f, 8, goldFinial)
        b.addLowPolyCanopy(0f, 7.65f, 0f, 0.24f, 0.62f, goldFinial, 0xFFD98F1E.toInt(), segments = 6)

        // Soft feathered ground contact shadow radiating from monument base
        shadows.addHorizontalDecal(0.8f, 0.5f, 6.2f, 6.2f, 0.04f, 0xFFFFFFFF.toInt())
    }

    private fun buildStartGantryArch(b: MeshBuilder, shadows: MeshBuilder, r: Float, rw: Float, z: Float) {
        val steel = 0xFF28364E.toInt()
        val steelLight = 0xFF425472.toInt()
        val concrete = 0xFFB8B2A8.toInt()
        val archX0 = r - rw - 2.4f
        val archX1 = r + rw + 2.4f
        val span = archX1 - archX0

        for (px in floatArrayOf(archX0, archX1)) {
            // Concrete pedestal footing
            b.addBox(px, 0.35f, z, 1.45f, 0.7f, 1.65f, concrete, bottomAo = 0.6f)
            // Twin steel lattice tower columns
            b.addCylinderY(px, 0.7f, z - 0.36f, 0.24f, 0.20f, 6.5f, 8, steel, bottomAo = 0.72f)
            b.addCylinderY(px, 0.7f, z + 0.36f, 0.24f, 0.20f, 6.5f, 8, steel, bottomAo = 0.72f)
            // Horizontal steel cross-bracing
            for (y in listOf(2.0f, 3.6f, 5.2f)) {
                b.addBox(px, y, z, 0.16f, 0.16f, 0.85f, steelLight)
            }
            shadows.addHorizontalDecal(px + 0.6f, z + 0.4f, 2.2f, 2.2f, 0.04f, 0xFFFFFFFF.toInt())
        }

        // Sleek chamfered overhead gantry fascia (Saffron + Pearl White + Navy)
        b.addBox(r, 6.95f, z, span + 1.4f, 1.15f, 1.18f, 0xFFFF7A1A.toInt(), bottomAo = 0.74f)
        b.addBox(r, 7.62f, z, span + 1.6f, 0.26f, 1.32f, 0xFFF5F7FC.toInt())
        b.addBox(r, 6.26f, z, span + 1.2f, 0.24f, 1.26f, 0xFF1A2842.toInt())
        // Checkered accent end-caps on banner face
        for (sx in floatArrayOf(-1f, 1f)) {
            for (k in 0..2) {
                val c = if (k % 2 == 0) 0xFFF5F7FC.toInt() else 0xFF1A2842.toInt()
                b.addBox(r + sx * (span * 0.40f), 6.58f + k * 0.36f, z + 0.62f, 1.4f, 0.36f, 0.05f, c)
                b.addBox(r + sx * (span * 0.40f), 6.58f + k * 0.36f, z - 0.62f, 1.4f, 0.36f, 0.05f, c)
            }
        }
        // Subtle recessed overhead LED light bars beneath the gantry
        for (lx in listOf(-4f, 0f, 4f)) {
            b.addBox(r + lx, 6.13f, z, 1.6f, 0.06f, 0.42f, 0xFFFFF4C8.toInt())
        }
    }

    private fun addRoadArrow(b: MeshBuilder, x: Float, z: Float, north: Boolean, color: Int) {
        val dir = if (north) -1f else 1f
        b.addHorizontalRect(x, z, 0.28f, 1.65f, 0.017f, color)
        val tipZ = z + dir * 2.95f
        val baseZ = z + dir * 1.15f
        if (north) {
            b.addTriangle(x - 0.95f, 0.017f, baseZ, x + 0.95f, 0.017f, baseZ, x, 0.017f, tipZ, color)
        } else {
            b.addTriangle(x + 0.95f, 0.017f, baseZ, x - 0.95f, 0.017f, baseZ, x, 0.017f, tipZ, color)
        }
    }

    private fun addChevronSign(b: MeshBuilder, x: Float, z: Float, angle: Float) {
        b.addCylinderY(x, 0f, z, 0.12f, 0.10f, 2.0f, 6, 0xFF394557.toInt())
        val boardCol = 0xFFFFC82E.toInt()
        val stripeCol = 0xFF1A2230.toInt()
        val dx = -sin(angle) * 0.38f
        val dz = cos(angle) * 0.38f
        b.addBox(x, 1.78f, z, 0.85f, 0.62f, 0.85f, boardCol)
        b.addBox(x + dx * 0.55f, 1.78f, z + dz * 0.55f, 0.32f, 0.46f, 0.32f, stripeCol)
    }

    private fun addDetailedStreetLight(
        b: MeshBuilder, shadows: MeshBuilder,
        x: Float, z: Float, inwardSign: Int
    ) {
        val pole = 0xFF334155.toInt()
        val plinth = 0xFFAFA79B.toInt()
        val lamp = 0xFFFFF4C8.toInt()
        // Stone plinth collar + tapered octagonal pole + curved arm + beveled LED fixture
        b.addCylinderY(x, 0f, z, 0.28f, 0.24f, 0.42f, 8, plinth, bottomAo = 0.62f)
        b.addCylinderY(x, 0.42f, z, 0.14f, 0.085f, 5.1f, 8, pole, bottomAo = 0.72f)
        b.addBox(x + inwardSign * 0.52f, 5.65f, z, 1.15f, 0.13f, 0.15f, pole)
        b.addBox(x + inwardSign * 1.42f, 5.82f, z, 0.92f, 0.14f, 0.22f, pole)
        b.addBox(x + inwardSign * 1.78f, 5.72f, z, 0.64f, 0.14f, 0.34f, 0xFF1F2A3A.toInt())
        b.addBox(x + inwardSign * 1.78f, 5.63f, z, 0.52f, 0.05f, 0.24f, lamp)
        shadows.addHorizontalDecal(x + 0.4f, z + 0.25f, 1.1f, 1.1f, 0.03f, 0xFFFFFFFF.toInt())
    }

    private fun addSimpleStreetLightLod(b: MeshBuilder, x: Float, z: Float) {
        b.addCylinderY(x, 0f, z, 0.14f, 0.09f, 5.7f, 4, 0xFF334155.toInt())
    }

    private fun addDetailedTree(
        b: MeshBuilder, shadows: MeshBuilder,
        x: Float, z: Float, scale: Float, seed: Int
    ) {
        val trunkCol = 0xFF6B4A2F.toInt()
        val paletteTop = if (seed % 3 == 0) 0xFF5FB043.toInt() else 0xFF4F9D3D.toInt()
        val paletteMid = 0xFF408532.toInt()
        val paletteBot = 0xFF316B26.toInt()

        // Flared roots + tapered trunk + small concrete tree ring
        b.addCylinderY(x, 0f, z, 0.48f * scale, 0.32f * scale, 0.55f * scale, 7, 0xFF593D27.toInt(), bottomAo = 0.55f)
        b.addCylinderY(x, 0.45f * scale, z, 0.32f * scale, 0.20f * scale, 2.35f * scale, 7, trunkCol, bottomAo = 0.68f)

        // Multi-cluster organic canopy (3 offset lobes for rich lush silhouette!)
        val ox = ((seed % 5) - 2) * 0.22f * scale
        val oz = (((seed * 7) % 5) - 2) * 0.20f * scale
        b.addLowPolyCanopy(x, 3.65f * scale, z, 2.25f * scale, 2.35f * scale, paletteTop, paletteBot, segments = 8)
        b.addLowPolyCanopy(x + 1.05f * scale + ox, 3.15f * scale, z + 0.55f * scale, 1.55f * scale, 1.65f * scale, paletteMid, paletteBot, segments = 7)
        b.addLowPolyCanopy(x - 0.95f * scale, 3.25f * scale, z - 0.65f * scale + oz, 1.45f * scale, 1.55f * scale, paletteTop, paletteMid, segments = 7)

        // Soft feathered tree shade cast slightly away from sun direction
        shadows.addHorizontalDecal(x + 1.1f * scale, z + 0.7f * scale, 3.2f * scale, 3.0f * scale, 0.03f, 0xFFFFFFFF.toInt())
    }

    private fun addSimpleTreeLod(b: MeshBuilder, x: Float, z: Float, scale: Float) {
        b.addCylinderY(x, 0f, z, 0.28f * scale, 0.20f * scale, 2.6f * scale, 4, 0xFF6B4A2F.toInt())
        b.addLowPolyCanopy(x, 3.6f * scale, z, 2.4f * scale, 2.5f * scale, 0xFF4F9D3D.toInt(), 0xFF316B26.toInt(), segments = 5)
    }

    private fun addKilometerStone(b: MeshBuilder, shadows: MeshBuilder, x: Float, z: Float) {
        b.addBox(x, 0.06f, z, 0.74f, 0.12f, 0.48f, 0xFF9E968A.toInt(), bottomAo = 0.62f)
        b.addBox(x, 0.42f, z, 0.58f, 0.62f, 0.30f, 0xFFF4F1EB.toInt(), bottomAo = 0.76f)
        b.addTaperedBox(
            cx = x, baseY = 0.73f, cz = z,
            bottomW = 0.58f, bottomL = 0.30f,
            topW = 0.40f, topL = 0.26f,
            height = 0.32f, color = 0xFFFFC82E.toInt()
        )
        shadows.addHorizontalDecal(x + 0.2f, z + 0.15f, 0.68f, 0.58f, 0.03f, 0xFFFFFFFF.toInt())
    }

    private fun buildSkylineAndHills(b: MeshBuilder) {
        // Gentle rolling Aravalli-style distant hills ringing the horizon
        val hillSegs = 28
        val hillR = 232f
        val dA = (PI * 2.0 / hillSegs).toFloat()
        for (i in 0 until hillSegs) {
            val a0 = i * dA
            val a1 = a0 + dA
            val aMid = (a0 + a1) * 0.5f
            val h0 = 10f + sin(a0 * 3f + 0.4f) * 8f + cos(a0 * 5f) * 5f
            val hMid = 20f + sin(aMid * 4f) * 11f + cos(aMid * 7f) * 6f
            val h1 = 10f + sin(a1 * 3f + 0.4f) * 8f + cos(a1 * 5f) * 5f
            val cHill = if (i % 2 == 0) 0xFF8AA89C.toInt() else 0xFF7B9990.toInt()
            b.addTriangle(
                cos(a0) * hillR, -2f, sin(a0) * hillR,
                cos(a1) * hillR, -2f, sin(a1) * hillR,
                cos(aMid) * (hillR + 14f), hMid, sin(aMid) * (hillR + 14f),
                cHill, ao1 = 0.72f, ao2 = 0.72f, ao3 = 1f
            )
            b.addTriangle(
                cos(a0) * hillR, h0, sin(a0) * hillR,
                cos(aMid) * (hillR + 14f), hMid, sin(aMid) * (hillR + 14f),
                cos(a1) * hillR, h1, sin(a1) * hillR,
                0xFF9AB4A8.toInt(), ao1 = 0.9f, ao2 = 1f, ao3 = 0.9f
            )
        }

        // Layered Indian urban towers with recessed window bands, parapet trims & rooftop water tanks
        val facades = intArrayOf(
            0xFFE9A57C.toInt(), // Terracotta Jaipur
            0xFFF0CB8A.toInt(), // Sandstone yellow
            0xFFC4D6E8.toInt(), // Modern sky glass
            0xFFDB806D.toInt(), // Warm coral
            0xFFECE3D6.toInt(), // Cream plaster
            0xFF8EBAB4.toInt()  // Mint heritage
        )
        val windowDark = 0xFF3E526A.toInt()
        val tankBlue = 0xFF2D6FA8.toInt()

        val count = 30
        for (i in 0 until count) {
            val ang = (i.toFloat() / count) * (PI * 2.0).toFloat()
            val dist = 146f + (i % 3) * 20f
            val bx = cos(ang) * dist
            val bz = sin(ang) * dist
            val bw = 11f + (i % 4) * 3.8f
            val bd = 10f + ((i * 3) % 4) * 2.8f
            val bh = 18f + ((i * 7) % 5) * 8.0f
            val col = facades[i % facades.size]

            b.addBox(bx, bh * 0.5f, bz, bw, bh, bd, col, bottomAo = 0.62f, topAo = 1f)
            // Rooftop parapet trim + stepped penthouse / water tank
            b.addBox(bx, bh + 0.7f, bz, bw + 0.8f, 1.4f, bd + 0.8f, 0xFFF4EFE6.toInt())
            if (i % 2 == 0) {
                b.addBox(bx, bh + 2.8f, bz, bw * 0.48f, 2.8f, bd * 0.48f, col)
            } else {
                // Iconic rooftop Indian blue water tank silhouette
                b.addCylinderY(bx + 1.8f, bh + 1.4f, bz, 1.35f, 1.35f, 2.3f, 8, tankBlue)
            }

            // Crisp horizontal recessed window bands
            val floors = (bh / 6.5f).toInt().coerceIn(2, 6)
            for (f in 1 until floors) {
                val fy = f * (bh / floors)
                b.addBox(bx, fy, bz, bw + 0.25f, 1.35f, bd + 0.25f, windowDark, bottomAo = 0.82f, topAo = 0.82f)
            }
        }
    }

    private fun addArcStrip(
        b: MeshBuilder, cz: Float, r0: Float, r1: Float, a0: Float, a1: Float,
        height: Float, color: Int, baseY: Float = 0f, bottomAo: Float = 0.75f
    ) {
        val c0 = cos(a0); val s0 = sin(a0)
        val c1 = cos(a1); val s1 = sin(a1)
        val y1 = baseY + height
        b.addQuad(
            c0 * r0, y1, cz + s0 * r0, c1 * r0, y1, cz + s1 * r0,
            c1 * r1, y1, cz + s1 * r1, c0 * r1, y1, cz + s0 * r1,
            color, ao1 = 1f, ao2 = 1f, ao3 = 1f, ao4 = 1f
        )
        b.addQuad(
            c0 * r1, baseY, cz + s0 * r1, c1 * r1, baseY, cz + s1 * r1,
            c1 * r1, y1, cz + s1 * r1, c0 * r1, y1, cz + s0 * r1,
            color, ao1 = bottomAo, ao2 = bottomAo, ao3 = 1f, ao4 = 1f
        )
        b.addQuad(
            c1 * r0, baseY, cz + s1 * r0, c0 * r0, baseY, cz + s0 * r0,
            c0 * r0, y1, cz + s0 * r0, c1 * r0, y1, cz + s1 * r0,
            color, ao1 = bottomAo, ao2 = bottomAo, ao3 = 1f, ao4 = 1f
        )
    }

    private fun addArcStripTextured(
        b: MeshBuilder, cz: Float, r0: Float, r1: Float, a0: Float, a1: Float,
        height: Float, color: Int, uvScale: Float
    ) {
        val c0 = cos(a0); val s0 = sin(a0)
        val c1 = cos(a1); val s1 = sin(a1)
        val midR = (r0 + r1) * 0.5f
        val v0 = a0 * midR * uvScale
        val v1 = a1 * midR * uvScale
        val wUv = (r1 - r0) * uvScale
        b.addQuad(
            c0 * r0, height, cz + s0 * r0, c1 * r0, height, cz + s1 * r0,
            c1 * r1, height, cz + s1 * r1, c0 * r1, height, cz + s0 * r1,
            color, u1 = 0f, v1 = v0, u2 = 0f, v2 = v1, u3 = wUv, v3 = v1, u4 = wUv, v4 = v0
        )
        b.addQuad(
            c0 * r1, 0f, cz + s0 * r1, c1 * r1, 0f, cz + s1 * r1,
            c1 * r1, height, cz + s1 * r1, c0 * r1, height, cz + s0 * r1,
            color, u1 = v0, v1 = 0f, u2 = v1, v2 = 0f, u3 = v1, v3 = 0.2f, u4 = v0, v4 = 0.2f,
            ao1 = 0.68f, ao2 = 0.68f, ao3 = 1f, ao4 = 1f
        )
        b.addQuad(
            c1 * r0, 0f, cz + s1 * r0, c0 * r0, 0f, cz + s0 * r0,
            c0 * r0, height, cz + s0 * r0, c1 * r0, height, cz + s1 * r0,
            color, u1 = v1, v1 = 0f, u2 = v0, v2 = 0f, u3 = v0, v3 = 0.2f, u4 = v1, v4 = 0.2f,
            ao1 = 0.68f, ao2 = 0.68f, ao3 = 1f, ao4 = 1f
        )
    }

    private fun addArcFlatLine(
        b: MeshBuilder, cz: Float, r0: Float, r1: Float, a0: Float, a1: Float, y: Float, color: Int
    ) {
        val c0 = cos(a0); val s0 = sin(a0)
        val c1 = cos(a1); val s1 = sin(a1)
        b.addQuad(
            c0 * r0, y, cz + s0 * r0, c1 * r0, y, cz + s1 * r0,
            c1 * r1, y, cz + s1 * r1, c0 * r1, y, cz + s0 * r1,
            color
        )
    }

    private fun buildSkyDome(): GlMesh {
        val sb = MeshBuilder(2048)
        val radius = 300f
        val slices = 24
        val horizonColor = 0xFFFFDFB0.toInt() // Warm golden Indian afternoon haze
        val lowerSkyColor = 0xFF9ED1F5.toInt()
        val midSkyColor = 0xFF5CA6E6.toInt()
        val zenithColor = 0xFF286EBA.toInt()
        val dA = (PI * 2.0 / slices).toFloat()

        for (i in 0 until slices) {
            val a0 = i * dA
            val a1 = a0 + dA
            addSkyBandQuad(sb, radius, a0, a1, -16f, 34f, horizonColor, lowerSkyColor)
            addSkyBandQuad(sb, radius, a0, a1, 34f, 92f, lowerSkyColor, midSkyColor)
            addSkyBandQuad(sb, radius, a0, a1, 92f, 195f, midSkyColor, zenithColor)
            val rTop = radius * 0.44f
            sb.addTriangle(
                0f, 195f, 0f,
                cos(a1) * rTop, 195f, sin(a1) * rTop,
                cos(a0) * rTop, 195f, sin(a0) * rTop,
                zenithColor
            )
        }

        // Radiant sun disk aligned with directional sun light vector (0.52, 0.72, 0.34)
        val sunDirX = 0.52f; val sunDirY = 0.72f; val sunDirZ = 0.34f
        val sLen = kotlin.math.sqrt(sunDirX * sunDirX + sunDirY * sunDirY + sunDirZ * sunDirZ)
        val sx = (sunDirX / sLen) * 265f
        val sy = (sunDirY / sLen) * 265f
        val sz = (sunDirZ / sLen) * 265f
        val sunSize = 18f
        // Billboard tangent vectors around sun
        val ux = -sunDirZ; val uz = sunDirX
        val uLen = kotlin.math.sqrt(ux * ux + uz * uz)
        val rx = ux / uLen; val rz = uz / uLen
        val vx = -sunDirY * rz; val vy = (rx * sunDirZ - rz * sunDirX); val vz = sunDirY * rx
        val vLen = kotlin.math.sqrt(vx * vx + vy * vy + vz * vz)
        val tx = vx / vLen; val ty = vy / vLen; val tz = vz / vLen
        val segs = 12
        val step = (PI * 2.0 / segs).toFloat()
        for (i in 0 until segs) {
            val a0 = i * step; val a1 = (i + 1) * step
            val p0x = sx + (cos(a0) * rx + sin(a0) * tx) * sunSize
            val p0y = sy + (sin(a0) * ty) * sunSize
            val p0z = sz + (cos(a0) * rz + sin(a0) * tz) * sunSize
            val p1x = sx + (cos(a1) * rx + sin(a1) * tx) * sunSize
            val p1y = sy + (sin(a1) * ty) * sunSize
            val p1z = sz + (cos(a1) * rz + sin(a1) * tz) * sunSize
            sb.addTriangle(sx, sy, sz, p0x, p0y, p0z, p1x, p1y, p1z, 0xFFFFF8DC.toInt())
        }
        return sb.build()
    }

    private fun addSkyBandQuad(
        sb: MeshBuilder, baseRadius: Float,
        a0: Float, a1: Float, y0: Float, y1: Float, cBot: Int, cTop: Int
    ) {
        val r0 = if (y0 > 120f) baseRadius * 0.44f else baseRadius
        val r1 = if (y1 > 120f) baseRadius * 0.44f else baseRadius
        val rb = ((cBot shr 16) and 0xFF) / 255f
        val gb = ((cBot shr 8) and 0xFF) / 255f
        val bb = (cBot and 0xFF) / 255f
        val rt = ((cTop shr 16) and 0xFF) / 255f
        val gt = ((cTop shr 8) and 0xFF) / 255f
        val bt = (cTop and 0xFF) / 255f

        val x00 = cos(a0) * r0; val z00 = sin(a0) * r0
        val x10 = cos(a1) * r0; val z10 = sin(a1) * r0
        val x01 = cos(a0) * r1; val z01 = sin(a0) * r1
        val x11 = cos(a1) * r1; val z11 = sin(a1) * r1

        sb.addVertex(x00, y0, z00, 0f, -1f, 0f, rb, gb, bb)
        sb.addVertex(x01, y1, z01, 0f, -1f, 0f, rt, gt, bt)
        sb.addVertex(x11, y1, z11, 0f, -1f, 0f, rt, gt, bt)
        sb.addVertex(x00, y0, z00, 0f, -1f, 0f, rb, gb, bb)
        sb.addVertex(x11, y1, z11, 0f, -1f, 0f, rt, gt, bt)
        sb.addVertex(x10, y0, z10, 0f, -1f, 0f, rb, gb, bb)
    }
}
