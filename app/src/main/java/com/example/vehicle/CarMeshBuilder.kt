package com.example.vehicle

import com.example.world.GlMesh
import com.example.world.MeshBuilder
import kotlin.math.min

/**
 * Soft Cinematic stylized Indian compact SUV ("Breeze S4"):
 * - Chamfered smooth-normal clearcoat paint hull (sculpted lower rocker, rounded beltline
 *   shoulder, arched hood dome, floating pearl-cream roof crown, sleek rear spoiler, rounded
 *   mirror pods) paired with satin slate cladding and bright brushed-metal accents.
 * - Tinted translucent cabin greenhouse revealing interior seats & steering wheel, projector
 *   LED headlights + cyan-white DRL signature, rounded C-bar brake lights, and reverse lamps.
 * - Detailed 16-segment tires with beveled shoulders, 5-twin-spoke alloy rims, rotors & calipers.
 * - Soft feathered contact shadow and warm headlight projection cones.
 *
 * Local coordinate convention: -Z is FRONT (nose), +Z is REAR (tail), +Y is UP.
 */
object CarMeshBuilder {

    data class VehicleMeshes(
        val paintBody: GlMesh,
        val trimBody: GlMesh,
        val interior: GlMesh,
        val glass: GlMesh,
        val headlights: GlMesh,
        val brakeLights: GlMesh,
        val reverseLights: GlMesh,
        val wheel: GlMesh,
        val contactShadow: GlMesh,
        val headlightBeam: GlMesh
    ) {
        fun upload() {
            paintBody.uploadToGpu()
            trimBody.uploadToGpu()
            interior.uploadToGpu()
            glass.uploadToGpu()
            headlights.uploadToGpu()
            brakeLights.uploadToGpu()
            reverseLights.uploadToGpu()
            wheel.uploadToGpu()
            contactShadow.uploadToGpu()
            headlightBeam.uploadToGpu()
        }

        fun release() {
            paintBody.release()
            trimBody.release()
            interior.release()
            glass.release()
            headlights.release()
            brakeLights.release()
            reverseLights.release()
            wheel.release()
            contactShadow.release()
            headlightBeam.release()
        }
    }

    /**
     * Emits an 8-corner chamfered tapered prism with smooth outward corner normals so vehicle
     * shoulders, hoods, roofs, and wheel arches catch clearcoat highlights like a sculpted shell.
     */
    private fun MeshBuilder.addSmoothTaperedHull(
        cx: Float, baseY: Float, cz: Float,
        bottomW: Float, bottomL: Float,
        topW: Float, topL: Float,
        height: Float,
        topOffsetZ: Float = 0f,
        bottomBevel: Float = 0.16f,
        topBevel: Float = 0.18f,
        colorBottom: Int,
        colorTop: Int = colorBottom,
        bottomAo: Float = 0.84f,
        topAo: Float = 1f,
        includeTop: Boolean = true,
        normalUpTilt: Float = 0.24f
    ) {
        val bhx = bottomW * 0.5f; val bhz = bottomL * 0.5f
        val thx = topW * 0.5f; val thz = topL * 0.5f
        val maxBv0 = (min(bhx, bhz) * 0.44f).coerceAtLeast(0.001f)
        val maxBv1 = (min(thx, thz) * 0.44f).coerceAtLeast(0.001f)
        val bv0 = bottomBevel.coerceIn(0.001f, maxBv0)
        val bv1 = topBevel.coerceIn(0.001f, maxBv1)
        val y0 = baseY
        val y1 = baseY + height
        val tz = cz + topOffsetZ

        val bx = floatArrayOf(cx + bhx - bv0, cx + bhx, cx + bhx, cx + bhx - bv0, cx - bhx + bv0, cx - bhx, cx - bhx, cx - bhx + bv0)
        val bz = floatArrayOf(cz + bhz, cz + bhz - bv0, cz - bhz + bv0, cz - bhz, cz - bhz, cz - bhz + bv0, cz + bhz - bv0, cz + bhz)

        val tx = floatArrayOf(cx + thx - bv1, cx + thx, cx + thx, cx + thx - bv1, cx - thx + bv1, cx - thx, cx - thx, cx - thx + bv1)
        val tza = floatArrayOf(tz + thz, tz + thz - bv1, tz - thz + bv1, tz - thz, tz - thz, tz - thz + bv1, tz + thz - bv1, tz + thz)

        val pnx = floatArrayOf(0.38f, 0.92f, 0.92f, 0.38f, -0.38f, -0.92f, -0.92f, -0.38f)
        val pnz = floatArrayOf(0.92f, 0.38f, -0.38f, -0.92f, -0.92f, -0.38f, 0.38f, 0.92f)

        for (i in 0 until 8) {
            val j = (i + 1) and 7
            addQuadSmooth(
                bx[i], y0, bz[i], pnx[i], 0.06f, pnz[i],
                bx[j], y0, bz[j], pnx[j], 0.06f, pnz[j],
                tx[j], y1, tza[j], pnx[j], normalUpTilt, pnz[j],
                tx[i], y1, tza[i], pnx[i], normalUpTilt, pnz[i],
                colorBottom, bottomAo, bottomAo, topAo, topAo
            )
            if (includeTop) {
                addTriangleSmooth(
                    cx, y1, tz, 0f, 1f, 0f,
                    tx[i], y1, tza[i], pnx[i] * 0.28f, 0.96f, pnz[i] * 0.28f,
                    tx[j], y1, tza[j], pnx[j] * 0.28f, 0.96f, pnz[j] * 0.28f,
                    colorTop, topAo, topAo, topAo
                )
            }
        }
    }

    fun build(spec: VehicleSpec): VehicleMeshes {
        val paint = MeshBuilder(4096)
        val trim = MeshBuilder(4096)
        val cabin = MeshBuilder(1024)
        val glass = MeshBuilder(1024)
        val headL = MeshBuilder(512)
        val brakeL = MeshBuilder(512)
        val revL = MeshBuilder(256)

        // Refined warm saffron clearcoat & soft dark slate trim aligned with CinematicArtPalette
        val bodyColor = 0xFFF27D24.toInt()             // Warm sunset marigold clearcoat
        val bodyDeep = 0xFFCC5812.toInt()              // Lower sculpted rocker tone
        val bodyBright = 0xFFFF9E4A.toInt()            // Highlight shoulder & hood crest
        val roofPearl = 0xFFF7F2E8.toInt()             // Warm pearl-cream contrast roof
        val darkClad = 0xFF202836.toInt()              // Soft satin slate-navy cladding
        val trimCharcoal = 0xFF303B4E.toInt()          // Grille slats & diffuser insert
        val chrome = 0xFFEAF0F7.toInt()                // Soft brushed chrome trim
        val skidSilver = 0xFFCFD8E4.toInt()            // Smooth silver skid guard
        val glassTint = 0xFF274A6D.toInt()             // Cool reflective greenhouse glass
        val headlightWhite = 0xFFFFF8E2.toInt()
        val drlCyanWhite = 0xFFEEF8FF.toInt()
        val plateYellow = 0xFFF7CA4D.toInt()
        val plateBorder = 0xFF242D3E.toInt()

        val w = spec.bodyWidth
        val l = spec.bodyLength
        val baseY = spec.wheelRadius * 0.84f
        val frontZ = -l * 0.5f
        val rearZ = l * 0.5f
        val wheelZFront = -spec.wheelbase * 0.5f
        val wheelZRear = spec.wheelbase * 0.5f

        // ============================================================
        // 1. ROUNDED CLADDING, BUMPERS, GRILLE & STRUCTURAL PILLARS
        // ============================================================
        // Grounded underbody pan
        trim.addSoftBox(0f, baseY + 0.08f, 0f, w * 0.94f, 0.16f, l * 0.95f, darkClad, bevel = 0.22f, bottomAo = 0.54f, topAo = 0.80f)
        // Lower side rocker cladding skirts
        trim.addSoftBox(-w * 0.475f, baseY + 0.14f, 0f, 0.11f, 0.17f, spec.wheelbase - 0.86f, darkClad, bevel = 0.04f, bottomAo = 0.66f)
        trim.addSoftBox(w * 0.475f, baseY + 0.14f, 0f, 0.11f, 0.17f, spec.wheelbase - 0.86f, darkClad, bevel = 0.04f, bottomAo = 0.66f)
        // Satin silver side skirt highlight
        trim.addSoftBox(-w * 0.502f, baseY + 0.13f, 0f, 0.032f, 0.05f, 1.36f, skidSilver, bevel = 0.01f)
        trim.addSoftBox(w * 0.502f, baseY + 0.13f, 0f, 0.032f, 0.05f, 1.36f, skidSilver, bevel = 0.01f)

        // Smooth rounded SUV wheel arch flares
        for (sx in floatArrayOf(-1f, 1f)) {
            for (wz in floatArrayOf(wheelZFront, wheelZRear)) {
                trim.addSmoothTaperedHull(
                    cx = sx * (w * 0.482f), baseY = baseY + 0.18f, cz = wz,
                    bottomW = 0.15f, bottomL = 1.06f,
                    topW = 0.11f, topL = 0.78f,
                    height = 0.34f,
                    bottomBevel = 0.05f, topBevel = 0.05f,
                    colorBottom = darkClad, colorTop = darkClad,
                    bottomAo = 0.70f, topAo = 0.90f
                )
            }
        }

        // Front fascia grille, slats, chrome brow & rounded lower skid guard
        trim.addSoftBox(0f, baseY + 0.46f, frontZ - 0.01f, 0.98f, 0.25f, 0.11f, darkClad, bevel = 0.04f)
        for (slat in -2..2) {
            trim.addBox(slat * 0.17f, baseY + 0.46f, frontZ - 0.056f, 0.032f, 0.19f, 0.02f, trimCharcoal)
        }
        trim.addSoftBox(0f, baseY + 0.525f, frontZ - 0.058f, 0.94f, 0.045f, 0.045f, chrome, bevel = 0.015f)
        trim.addSoftBox(0f, baseY + 0.46f, frontZ - 0.068f, 0.16f, 0.09f, 0.03f, chrome, bevel = 0.01f)

        // Front lower air dam + chamfered skid guard + Indian test plate
        trim.addSoftBox(0f, baseY + 0.18f, frontZ - 0.02f, 1.16f, 0.18f, 0.09f, darkClad, bevel = 0.035f)
        trim.addSmoothTaperedHull(
            cx = 0f, baseY = baseY + 0.06f, cz = frontZ - 0.045f,
            bottomW = 0.94f, bottomL = 0.12f,
            topW = 0.84f, topL = 0.08f,
            height = 0.12f,
            bottomBevel = 0.035f, topBevel = 0.03f,
            colorBottom = skidSilver
        )
        trim.addBox(0f, baseY + 0.29f, frontZ - 0.056f, 0.52f, 0.145f, 0.03f, plateBorder)
        trim.addBox(0f, baseY + 0.29f, frontZ - 0.069f, 0.47f, 0.11f, 0.02f, plateYellow)

        // Rounded headlamp bezels & fog housings
        for (sx in floatArrayOf(-1f, 1f)) {
            trim.addSoftBox(sx * w * 0.34f, baseY + 0.51f, frontZ - 0.012f, 0.42f, 0.18f, 0.09f, darkClad, bevel = 0.035f)
            trim.addSoftBox(sx * w * 0.38f, baseY + 0.24f, frontZ - 0.01f, 0.24f, 0.15f, 0.08f, darkClad, bevel = 0.03f)
        }

        // Rear diffuser, rounded skid plate, exhaust tips & plate
        trim.addSoftBox(0f, baseY + 0.16f, rearZ + 0.015f, w * 0.90f, 0.20f, 0.09f, darkClad, bevel = 0.04f)
        trim.addSmoothTaperedHull(
            cx = 0f, baseY = baseY + 0.06f, cz = rearZ + 0.04f,
            bottomW = 1.02f, bottomL = 0.12f,
            topW = 0.92f, topL = 0.08f,
            height = 0.12f,
            bottomBevel = 0.035f, topBevel = 0.03f,
            colorBottom = skidSilver
        )
        for (sx in floatArrayOf(-1f, 1f)) {
            trim.addSoftBox(sx * 0.54f, baseY + 0.10f, rearZ + 0.06f, 0.13f, 0.08f, 0.12f, chrome, bevel = 0.03f)
            trim.addBox(sx * 0.54f, baseY + 0.10f, rearZ + 0.115f, 0.085f, 0.052f, 0.02f, 0xFF10151E.toInt())
            trim.addSoftBox(sx * w * 0.34f, baseY + 0.56f, rearZ + 0.005f, 0.44f, 0.22f, 0.08f, darkClad, bevel = 0.035f)
        }
        trim.addBox(0f, baseY + 0.39f, rearZ + 0.032f, 0.52f, 0.145f, 0.03f, plateBorder)
        trim.addBox(0f, baseY + 0.39f, rearZ + 0.046f, 0.47f, 0.11f, 0.02f, plateYellow)
        trim.addSoftBox(0f, baseY + 0.56f, rearZ + 0.022f, 0.86f, 0.04f, 0.03f, chrome, bevel = 0.01f)
        // Wipers
        trim.addBox(-0.22f, baseY + 0.77f, -0.82f, 0.46f, 0.024f, 0.03f, darkClad)
        trim.addBox(0.24f, baseY + 0.77f, -0.82f, 0.44f, 0.024f, 0.03f, darkClad)

        // Pillars framing translucent greenhouse windows (A, B, D)
        val pillarY = baseY + 1.03f
        for (sx in floatArrayOf(-1f, 1f)) {
            trim.addQuad(
                sx * (w * 0.415f), baseY + 0.76f, -0.86f,
                sx * (w * 0.415f), baseY + 0.76f, -0.76f,
                sx * (w * 0.365f), baseY + 1.32f, -0.28f,
                sx * (w * 0.365f), baseY + 1.32f, -0.38f,
                darkClad
            )
            trim.addSoftBox(sx * (w * 0.402f), pillarY, 0.20f, 0.07f, 0.56f, 0.12f, darkClad, bevel = 0.02f)
            paint.addSmoothTaperedHull(
                cx = sx * (w * 0.382f), baseY = baseY + 0.76f, cz = 1.24f,
                bottomW = 0.105f, bottomL = 0.38f,
                topW = 0.09f, topL = 0.28f,
                height = 0.56f, topOffsetZ = 0.06f,
                bottomBevel = 0.03f, topBevel = 0.03f,
                colorBottom = bodyColor, colorTop = bodyBright
            )
            // Brushed door handles & rounded mirror stalk
            trim.addSoftBox(sx * (w * 0.49f), baseY + 0.65f, -0.02f, 0.045f, 0.044f, 0.19f, chrome, bevel = 0.015f)
            trim.addSoftBox(sx * (w * 0.49f), baseY + 0.65f, 0.76f, 0.045f, 0.044f, 0.19f, chrome, bevel = 0.015f)
            trim.addSoftBox(sx * (w * 0.46f), baseY + 0.80f, -0.60f, 0.12f, 0.068f, 0.10f, darkClad, bevel = 0.025f)
        }

        // Sleek roof rails & sculpted shark-fin antenna
        val roofY = baseY + 1.35f
        for (sx in floatArrayOf(-1f, 1f)) {
            trim.addSoftBox(sx * (w * 0.31f), roofY + 0.075f, 0.50f, 0.055f, 0.045f, 1.52f, chrome, bevel = 0.018f)
            trim.addBox(sx * (w * 0.31f), roofY + 0.03f, -0.18f, 0.062f, 0.06f, 0.14f, darkClad)
            trim.addBox(sx * (w * 0.31f), roofY + 0.03f, 0.52f, 0.062f, 0.06f, 0.14f, darkClad)
            trim.addBox(sx * (w * 0.31f), roofY + 0.03f, 1.18f, 0.062f, 0.06f, 0.14f, darkClad)
        }
        trim.addSmoothTaperedHull(
            cx = 0f, baseY = roofY + 0.015f, cz = 1.16f,
            bottomW = 0.08f, bottomL = 0.22f,
            topW = 0.032f, topL = 0.09f,
            height = 0.14f, topOffsetZ = 0.05f,
            bottomBevel = 0.02f, topBevel = 0.012f,
            colorBottom = darkClad
        )

        // ============================================================
        // 2. SMOOTH SCULPTED CLEARCOAT BODY SHELL (Chamfered & Glossy)
        // ============================================================
        // Lower sculpted body ring with chamfered corners
        paint.addSmoothTaperedHull(
            cx = 0f, baseY = baseY + 0.19f, cz = 0f,
            bottomW = w * 0.99f, bottomL = l * 0.985f,
            topW = w * 1.01f, topL = l * 0.99f,
            height = 0.28f,
            bottomBevel = 0.18f, topBevel = 0.20f,
            colorBottom = bodyDeep, colorTop = bodyColor,
            bottomAo = 0.74f, topAo = 0.96f,
            includeTop = false,
            normalUpTilt = 0.14f
        )
        // Upper sculpted shoulder beltline catching soft golden sunlight
        paint.addSmoothTaperedHull(
            cx = 0f, baseY = baseY + 0.46f, cz = 0.01f,
            bottomW = w * 1.01f, bottomL = l * 0.985f,
            topW = w * 0.93f, topL = l * 0.93f,
            height = 0.30f, topOffsetZ = 0.03f,
            bottomBevel = 0.20f, topBevel = 0.22f,
            colorBottom = bodyColor, colorTop = bodyBright,
            bottomAo = 0.90f, topAo = 1f,
            includeTop = true,
            normalUpTilt = 0.38f
        )

        // Softly arched front hood dome
        paint.addSmoothTaperedHull(
            cx = 0f, baseY = baseY + 0.74f, cz = -1.24f,
            bottomW = w * 0.87f, bottomL = 1.42f,
            topW = w * 0.71f, topL = 1.16f,
            height = 0.078f, topOffsetZ = 0.09f,
            bottomBevel = 0.22f, topBevel = 0.20f,
            colorBottom = bodyColor, colorTop = bodyBright,
            normalUpTilt = 0.55f
        )
        paint.addSmoothTaperedHull(
            cx = 0f, baseY = baseY + 0.80f, cz = -1.18f,
            bottomW = 0.60f, bottomL = 1.10f,
            topW = 0.46f, topL = 0.88f,
            height = 0.042f, topOffsetZ = 0.08f,
            bottomBevel = 0.14f, topBevel = 0.12f,
            colorBottom = bodyBright, colorTop = bodyBright,
            normalUpTilt = 0.65f
        )

        // Aerodynamic mirror pods + side body crease accent
        for (sx in floatArrayOf(-1f, 1f)) {
            paint.addSmoothTaperedHull(
                cx = sx * (w * 0.54f), baseY = baseY + 0.80f, cz = -0.58f,
                bottomW = 0.21f, bottomL = 0.16f,
                topW = 0.17f, topL = 0.12f,
                height = 0.12f,
                bottomBevel = 0.045f, topBevel = 0.04f,
                colorBottom = bodyColor, colorTop = bodyBright
            )
            paint.addSoftBox(sx * (w * 0.498f), baseY + 0.56f, 0.05f, 0.025f, 0.055f, 2.34f, bodyBright, bevel = 0.01f)
        }

        // Two-tone warm pearl-cream roof crown + sculpted spoiler
        paint.addSmoothTaperedHull(
            cx = 0f, baseY = baseY + 1.29f, cz = 0.48f,
            bottomW = w * 0.78f, bottomL = 2.02f,
            topW = w * 0.70f, topL = 1.82f,
            height = 0.082f, topOffsetZ = 0.02f,
            bottomBevel = 0.22f, topBevel = 0.24f,
            colorBottom = roofPearl, colorTop = roofPearl,
            normalUpTilt = 0.55f
        )
        paint.addSmoothTaperedHull(
            cx = 0f, baseY = roofY + 0.01f, cz = 1.50f,
            bottomW = w * 0.74f, bottomL = 0.24f,
            topW = w * 0.71f, topL = 0.28f,
            height = 0.072f, topOffsetZ = 0.03f,
            bottomBevel = 0.07f, topBevel = 0.08f,
            colorBottom = bodyColor, colorTop = bodyBright
        )
        for (sx in floatArrayOf(-1f, 1f)) {
            trim.addSoftBox(sx * w * 0.365f, roofY + 0.04f, 1.50f, 0.042f, 0.09f, 0.28f, darkClad, bevel = 0.015f)
        }

        // ============================================================
        // 3. INTERIOR CABIN (visible subtly through tinted glass)
        // ============================================================
        val intBaseY = baseY + 0.72f
        cabin.addSoftBox(0f, intBaseY + 0.16f, -0.58f, w * 0.74f, 0.22f, 0.42f, 0xFF222B3A.toInt(), bevel = 0.08f, bottomAo = 0.56f)
        cabin.addCylinderY(0.32f, intBaseY + 0.22f, -0.44f, 0.16f, 0.16f, 0.05f, 8, 0xFF303A4E.toInt())
        for (sx in floatArrayOf(-0.34f, 0.34f)) {
            cabin.addSoftBox(sx, intBaseY + 0.22f, 0.08f, 0.42f, 0.36f, 0.16f, 0xFF2D3646.toInt(), bevel = 0.05f, bottomAo = 0.56f)
            cabin.addSoftBox(sx, intBaseY + 0.45f, 0.10f, 0.22f, 0.14f, 0.10f, 0xFF3E495E.toInt(), bevel = 0.03f)
        }
        cabin.addSoftBox(0f, intBaseY + 0.22f, 0.90f, w * 0.68f, 0.34f, 0.22f, 0xFF283140.toInt(), bevel = 0.06f, bottomAo = 0.52f)
        cabin.addSoftBox(0f, intBaseY + 0.42f, 0.92f, w * 0.56f, 0.12f, 0.12f, 0xFF394357.toInt(), bevel = 0.04f)

        // ============================================================
        // 4. SMOOTH TINTED GLASS GREENHOUSE (separate GL_BLEND pass)
        // ============================================================
        glass.addSmoothTaperedHull(
            cx = 0f, baseY = baseY + 0.75f, cz = 0.30f,
            bottomW = w * 0.85f, bottomL = 2.40f,
            topW = w * 0.73f, topL = 1.82f,
            height = 0.55f, topOffsetZ = 0.18f,
            bottomBevel = 0.20f, topBevel = 0.22f,
            colorBottom = glassTint, colorTop = 0xFF335F88.toInt(),
            bottomAo = 0.86f, topAo = 1f,
            includeTop = false,
            normalUpTilt = 0.36f
        )

        // ============================================================
        // 5. EMISSIVE LED HEADLIGHTS, DRL EYEBROWS, BRAKE & REVERSE LIGHTS
        // ============================================================
        for (sx in floatArrayOf(-1f, 1f)) {
            headL.addSoftBox(sx * (w * 0.30f), baseY + 0.50f, frontZ - 0.056f, 0.13f, 0.10f, 0.032f, headlightWhite, bevel = 0.01f)
            headL.addSoftBox(sx * (w * 0.40f), baseY + 0.50f, frontZ - 0.056f, 0.11f, 0.09f, 0.032f, headlightWhite, bevel = 0.01f)
            headL.addBox(sx * (w * 0.34f), baseY + 0.57f, frontZ - 0.06f, 0.38f, 0.03f, 0.03f, drlCyanWhite)
            headL.addSoftBox(sx * (w * 0.38f), baseY + 0.24f, frontZ - 0.05f, 0.14f, 0.08f, 0.03f, headlightWhite, bevel = 0.01f)
            headL.addBox(sx * (w * 0.555f), baseY + 0.85f, -0.65f, 0.14f, 0.025f, 0.025f, 0xFFFFD670.toInt())

            brakeL.addBox(sx * (w * 0.34f), baseY + 0.625f, rearZ + 0.044f, 0.38f, 0.042f, 0.03f, 0xFFFF3646.toInt())
            brakeL.addBox(sx * (w * 0.34f), baseY + 0.495f, rearZ + 0.044f, 0.38f, 0.042f, 0.03f, 0xFFE62838.toInt())
            brakeL.addBox(sx * (w * 0.425f), baseY + 0.56f, rearZ + 0.044f, 0.05f, 0.16f, 0.03f, 0xFFFF3646.toInt())

            revL.addBox(sx * (w * 0.28f), baseY + 0.56f, rearZ + 0.044f, 0.14f, 0.055f, 0.028f, 0xFFF5F8FF.toInt())
        }
        brakeL.addBox(0f, roofY + 0.035f, 1.63f, 0.58f, 0.04f, 0.03f, 0xFFFF2F40.toInt())

        // ============================================================
        // 6. DETAILED 16-SEGMENT WHEEL WITH 5-TWIN-SPOKE ALLOY RIM & CALIPER
        // ============================================================
        val wheelBuilder = MeshBuilder(4096)
        wheelBuilder.addDetailedWheelX(
            cx = 0f, cy = 0f, cz = 0f,
            radius = spec.wheelRadius,
            width = spec.wheelWidth,
            segments = 16,
            tireColor = 0xFF1A2029.toInt(),
            sidewallColor = 0xFF272F3C.toInt(),
            rimColor = 0xFFE6EEF8.toInt(),
            rimDarkColor = 0xFF47566D.toInt(),
            rotorColor = 0xFF939EAE.toInt(),
            caliperColor = 0xFFF27636.toInt()
        )

        // ============================================================
        // 7. SOFT FEATHERED CONTACT SHADOW & HEADLIGHT GROUND BEAM
        // ============================================================
        val shadowBuilder = MeshBuilder(256)
        shadowBuilder.addHorizontalDecal(0f, 0.02f, w * 0.80f, l * 0.63f, 0.032f, 0xFFFFFFFF.toInt())

        val beamBuilder = MeshBuilder(256)
        beamBuilder.addQuad(
            -w * 0.44f, 0.045f, frontZ - 0.15f,
            -w * 0.10f, 0.045f, frontZ - 0.15f,
            -w * 0.15f, 0.045f, frontZ - 6.8f,
            -w * 1.45f, 0.045f, frontZ - 6.8f,
            0xFFFFFFFF.toInt(),
            u1 = 0f, v1 = 0f, u2 = 1f, v2 = 0f, u3 = 1f, v3 = 1f, u4 = 0f, v4 = 1f
        )
        beamBuilder.addQuad(
            w * 0.10f, 0.045f, frontZ - 0.15f,
            w * 0.44f, 0.045f, frontZ - 0.15f,
            w * 1.45f, 0.045f, frontZ - 6.8f,
            w * 0.15f, 0.045f, frontZ - 6.8f,
            0xFFFFFFFF.toInt(),
            u1 = 0f, v1 = 0f, u2 = 1f, v2 = 0f, u3 = 1f, v3 = 1f, u4 = 0f, v4 = 1f
        )

        return VehicleMeshes(
            paintBody = paint.build(),
            trimBody = trim.build(),
            interior = cabin.build(),
            glass = glass.build(),
            headlights = headL.build(),
            brakeLights = brakeL.build(),
            reverseLights = revL.build(),
            wheel = wheelBuilder.build(),
            contactShadow = shadowBuilder.build(),
            headlightBeam = beamBuilder.build()
        )
    }
}
