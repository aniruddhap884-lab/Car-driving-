package com.example.vehicle

import com.example.world.GlMesh
import com.example.world.MeshBuilder

/**
 * Enhanced stylized low-poly Indian compact SUV ("Breeze S4"):
 * - Split material meshes so glossy clearcoat paint, matte trim, tinted transparent glass,
 *   dark interior cabin, emissive LED headlights, C-shaped brake lights, and reverse lights
 *   each render with tailored shading (Blinn-Phong specular + Fresnel sky reflection).
 * - Detailed 16-segment tires with beveled shoulders, 5-twin-spoke machined alloy rims,
 *   brake rotors, and painted calipers.
 * - Soft feathered contact shadow, subtle sun-projected shadow, and warm headlight ground cones.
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

    fun build(spec: VehicleSpec): VehicleMeshes {
        val paint = MeshBuilder(4096)
        val trim = MeshBuilder(4096)
        val cabin = MeshBuilder(1024)
        val glass = MeshBuilder(1024)
        val headL = MeshBuilder(512)
        val brakeL = MeshBuilder(512)
        val revL = MeshBuilder(256)

        val bodyColor = spec.bodyColorHex.toInt()       // Metallic saffron marigold
        val bodyDeep = 0xFFDC5C08.toInt()               // Lower shaded saffron bevel
        val bodyBright = 0xFFFF963D.toInt()             // Sculpted highlight crest
        val roofPearl = 0xFFF5F7FC.toInt()              // Contrast pearl-white roof
        val darkClad = 0xFF1A2232.toInt()               // Matte black-navy cladding
        val trimCharcoal = 0xFF283244.toInt()           // Satin bumper grille / diffuser
        val chrome = 0xFFE3ECF7.toInt()                 // Bright brushed chrome
        val skidSilver = 0xFFC5D0DF.toInt()             // Front/rear skid plate silver
        val glassTint = 0xFF1D3B5C.toInt()              // Cool reflective tinted glass
        val headlightWhite = 0xFFFFF8DD.toInt()
        val drlCyanWhite = 0xFFEAF7FF.toInt()
        val plateYellow = 0xFFFFCE38.toInt()
        val plateBorder = 0xFF202838.toInt()

        val w = spec.bodyWidth
        val l = spec.bodyLength
        val baseY = spec.wheelRadius * 0.84f
        val frontZ = -l * 0.5f
        val rearZ = l * 0.5f
        val wheelZFront = -spec.wheelbase * 0.5f
        val wheelZRear = spec.wheelbase * 0.5f

        // ============================================================
        // 1. MATTE TRIM, CLADDING, BUMPER INTAKES & STRUCTURAL PILLARS
        // ============================================================
        // Underbody chassis pan (strong bottom AO grounding the stance)
        trim.addBox(0f, baseY + 0.08f, 0f, w * 0.94f, 0.16f, l * 0.94f, darkClad, bottomAo = 0.52f, topAo = 0.78f)
        // Lower side rocker cladding skirts between wheel arches
        trim.addBox(-w * 0.485f, baseY + 0.14f, 0f, 0.09f, 0.18f, spec.wheelbase - 0.88f, darkClad, bottomAo = 0.65f)
        trim.addBox(w * 0.485f, baseY + 0.14f, 0f, 0.09f, 0.18f, spec.wheelbase - 0.88f, darkClad, bottomAo = 0.65f)
        // Silver side skirt accent insert
        trim.addBox(-w * 0.505f, baseY + 0.13f, 0f, 0.03f, 0.05f, 1.38f, skidSilver)
        trim.addBox(w * 0.505f, baseY + 0.13f, 0f, 0.03f, 0.05f, 1.38f, skidSilver)

        // Sculpted multi-segment trapezoidal wheel arch flares
        for (sx in floatArrayOf(-1f, 1f)) {
            for (wz in floatArrayOf(wheelZFront, wheelZRear)) {
                trim.addTaperedBox(
                    cx = sx * (w * 0.485f), baseY = baseY + 0.18f, cz = wz,
                    bottomW = 0.15f, bottomL = 1.06f,
                    topW = 0.11f, topL = 0.80f,
                    height = 0.34f,
                    color = darkClad, bottomAo = 0.7f, topAo = 0.9f
                )
            }
        }

        // Front fascia grille, honeycomb slats, lower air dam & skid plate
        trim.addBox(0f, baseY + 0.46f, frontZ - 0.01f, 0.98f, 0.25f, 0.10f, darkClad)
        for (slat in -2..2) {
            trim.addBox(slat * 0.17f, baseY + 0.46f, frontZ - 0.055f, 0.03f, 0.20f, 0.02f, trimCharcoal)
        }
        // Bright chrome signature grille mustache bar
        trim.addBox(0f, baseY + 0.52f, frontZ - 0.06f, 0.96f, 0.045f, 0.04f, chrome)
        trim.addBox(0f, baseY + 0.46f, frontZ - 0.068f, 0.16f, 0.09f, 0.03f, chrome) // Center emblem
        // Lower front air intake + skid plate
        trim.addBox(0f, baseY + 0.18f, frontZ - 0.02f, 1.18f, 0.18f, 0.08f, darkClad)
        trim.addTaperedBox(
            cx = 0f, baseY = baseY + 0.06f, cz = frontZ - 0.045f,
            bottomW = 0.96f, bottomL = 0.12f, topW = 0.86f, topL = 0.08f,
            height = 0.12f, color = skidSilver
        )
        // Front license plate frame + yellow Indian commercial/test plate
        trim.addBox(0f, baseY + 0.29f, frontZ - 0.055f, 0.52f, 0.145f, 0.03f, plateBorder)
        trim.addBox(0f, baseY + 0.29f, frontZ - 0.068f, 0.47f, 0.11f, 0.02f, plateYellow)
        // Headlight recessed bezels & fog lamp pods
        for (sx in floatArrayOf(-1f, 1f)) {
            trim.addBox(sx * w * 0.34f, baseY + 0.51f, frontZ - 0.015f, 0.42f, 0.18f, 0.09f, darkClad)
            trim.addBox(sx * w * 0.38f, baseY + 0.24f, frontZ - 0.01f, 0.24f, 0.15f, 0.08f, darkClad)
        }

        // Rear diffuser, skid plate, twin chrome exhaust tips, taillight housings & license plate
        trim.addBox(0f, baseY + 0.16f, rearZ + 0.015f, w * 0.92f, 0.20f, 0.09f, darkClad)
        trim.addTaperedBox(
            cx = 0f, baseY = baseY + 0.06f, cz = rearZ + 0.04f,
            bottomW = 1.04f, bottomL = 0.12f, topW = 0.94f, topL = 0.08f,
            height = 0.12f, color = skidSilver
        )
        for (sx in floatArrayOf(-1f, 1f)) {
            trim.addBox(sx * 0.54f, baseY + 0.10f, rearZ + 0.06f, 0.13f, 0.08f, 0.12f, chrome)
            trim.addBox(sx * 0.54f, baseY + 0.10f, rearZ + 0.115f, 0.09f, 0.055f, 0.02f, 0xFF0A0D12.toInt())
            // Taillight dark housings
            trim.addBox(sx * w * 0.34f, baseY + 0.56f, rearZ + 0.005f, 0.44f, 0.22f, 0.08f, darkClad)
        }
        trim.addBox(0f, baseY + 0.39f, rearZ + 0.03f, 0.52f, 0.145f, 0.03f, plateBorder)
        trim.addBox(0f, baseY + 0.39f, rearZ + 0.044f, 0.47f, 0.11f, 0.02f, plateYellow)
        // Rear chrome tailgate accent strip
        trim.addBox(0f, baseY + 0.56f, rearZ + 0.022f, 0.88f, 0.04f, 0.03f, chrome)
        // Windshield wipers
        trim.addBox(-0.22f, baseY + 0.77f, -0.82f, 0.46f, 0.025f, 0.03f, darkClad)
        trim.addBox(0.24f, baseY + 0.77f, -0.82f, 0.44f, 0.025f, 0.03f, darkClad)

        // Pillars framing translucent greenhouse windows (A, B, C/D pillars)
        val pillarY = baseY + 1.03f
        for (sx in floatArrayOf(-1f, 1f)) {
            // Slanted A-pillar
            trim.addQuad(
                sx * (w * 0.42f), baseY + 0.76f, -0.86f,
                sx * (w * 0.42f), baseY + 0.76f, -0.76f,
                sx * (w * 0.37f), baseY + 1.32f, -0.28f,
                sx * (w * 0.37f), baseY + 1.32f, -0.38f,
                darkClad
            )
            // B-pillar
            trim.addBox(sx * (w * 0.405f), pillarY, 0.20f, 0.07f, 0.56f, 0.12f, darkClad)
            // D-pillar (painted accent rear quarter)
            paint.addTaperedBox(
                cx = sx * (w * 0.385f), baseY = baseY + 0.76f, cz = 1.24f,
                bottomW = 0.10f, bottomL = 0.38f, topW = 0.09f, topL = 0.28f,
                height = 0.56f, topOffsetZ = 0.06f, color = bodyColor
            )
            // Door handles
            trim.addBox(sx * (w * 0.49f), baseY + 0.65f, -0.02f, 0.045f, 0.045f, 0.19f, chrome)
            trim.addBox(sx * (w * 0.49f), baseY + 0.65f, 0.76f, 0.045f, 0.045f, 0.19f, chrome)
            // Side mirror stalk
            trim.addBox(sx * (w * 0.46f), baseY + 0.80f, -0.60f, 0.12f, 0.07f, 0.10f, darkClad)
        }

        // Raised sporty roof rails & mounting feet
        val roofY = baseY + 1.35f
        for (sx in floatArrayOf(-1f, 1f)) {
            trim.addBox(sx * (w * 0.31f), roofY + 0.075f, 0.50f, 0.055f, 0.045f, 1.54f, chrome)
            trim.addBox(sx * (w * 0.31f), roofY + 0.03f, -0.18f, 0.065f, 0.06f, 0.14f, darkClad)
            trim.addBox(sx * (w * 0.31f), roofY + 0.03f, 0.52f, 0.065f, 0.06f, 0.14f, darkClad)
            trim.addBox(sx * (w * 0.31f), roofY + 0.03f, 1.18f, 0.065f, 0.06f, 0.14f, darkClad)
        }
        // Shark-fin roof antenna
        trim.addTaperedBox(
            cx = 0f, baseY = roofY + 0.01f, cz = 1.16f,
            bottomW = 0.08f, bottomL = 0.22f, topW = 0.03f, topL = 0.09f,
            height = 0.14f, topOffsetZ = 0.05f, color = darkClad
        )

        // ============================================================
        // 2. GLOSSY METALLIC CLEARCOAT BODY PAINT (Specular + Fresnel)
        // ============================================================
        // Lower sculpted chamfered beltline body
        paint.addTaperedBox(
            cx = 0f, baseY = baseY + 0.19f, cz = 0f,
            bottomW = w * 0.99f, bottomL = l * 0.985f,
            topW = w * 1.01f, topL = l * 0.99f,
            height = 0.28f,
            color = bodyDeep, topColor = bodyColor, sideColor = bodyDeep,
            frontColor = bodyDeep, backColor = bodyDeep,
            bottomAo = 0.72f, topAo = 0.95f
        )
        // Upper sculpted shoulder line (gives realistic automotive light catch!)
        paint.addTaperedBox(
            cx = 0f, baseY = baseY + 0.46f, cz = 0.01f,
            bottomW = w * 1.01f, bottomL = l * 0.985f,
            topW = w * 0.93f, topL = l * 0.93f,
            height = 0.30f, topOffsetZ = 0.03f,
            color = bodyColor, topColor = bodyBright,
            frontColor = bodyColor, sideColor = bodyColor, backColor = bodyDeep,
            bottomAo = 0.90f, topAo = 1f
        )

        // Sculpted hood power dome & character ridges
        paint.addTaperedBox(
            cx = 0f, baseY = baseY + 0.74f, cz = -1.24f,
            bottomW = w * 0.88f, bottomL = 1.44f,
            topW = w * 0.72f, topL = 1.18f,
            height = 0.075f, topOffsetZ = 0.09f,
            color = bodyColor, topColor = bodyBright
        )
        paint.addTaperedBox(
            cx = 0f, baseY = baseY + 0.80f, cz = -1.18f,
            bottomW = 0.62f, bottomL = 1.12f,
            topW = 0.48f, topL = 0.90f,
            height = 0.04f, topOffsetZ = 0.08f,
            color = bodyBright, topColor = bodyBright
        )

        // Front & rear painted side mirror caps with LED indicator strip
        for (sx in floatArrayOf(-1f, 1f)) {
            paint.addTaperedBox(
                cx = sx * (w * 0.54f), baseY = baseY + 0.80f, cz = -0.58f,
                bottomW = 0.21f, bottomL = 0.16f, topW = 0.17f, topL = 0.12f,
                height = 0.12f, color = bodyColor, topColor = bodyBright
            )
            // Side door crease accent rib
            paint.addBox(sx * (w * 0.498f), baseY + 0.56f, 0.05f, 0.025f, 0.06f, 2.38f, bodyBright)
        }

        // Two-tone pearl white roof panel + sculpted crown
        paint.addTaperedBox(
            cx = 0f, baseY = baseY + 1.29f, cz = 0.48f,
            bottomW = w * 0.78f, bottomL = 2.02f,
            topW = w * 0.71f, topL = 1.84f,
            height = 0.075f, topOffsetZ = 0.02f,
            color = roofPearl, topColor = roofPearl
        )
        // Rear aerodynamic roof spoiler + painted side endplates
        paint.addTaperedBox(
            cx = 0f, baseY = roofY + 0.01f, cz = 1.50f,
            bottomW = w * 0.74f, bottomL = 0.24f, topW = w * 0.72f, topL = 0.28f,
            height = 0.07f, topOffsetZ = 0.03f, color = bodyColor, topColor = bodyBright
        )
        for (sx in floatArrayOf(-1f, 1f)) {
            trim.addBox(sx * w * 0.365f, roofY + 0.04f, 1.50f, 0.04f, 0.09f, 0.28f, darkClad)
        }

        // ============================================================
        // 3. INTERIOR CABIN (visible subtly through transparent glass!)
        // ============================================================
        val intBaseY = baseY + 0.72f
        // Dashboard & steering wheel
        cabin.addBox(0f, intBaseY + 0.16f, -0.58f, w * 0.74f, 0.22f, 0.42f, 0xFF1F2735.toInt(), bottomAo = 0.55f)
        cabin.addCylinderY(0.32f, intBaseY + 0.22f, -0.44f, 0.16f, 0.16f, 0.05f, 8, 0xFF2B3447.toInt())
        // Front bucket seats + headrests
        for (sx in floatArrayOf(-0.34f, 0.34f)) {
            cabin.addBox(sx, intBaseY + 0.22f, 0.08f, 0.42f, 0.36f, 0.16f, 0xFF2B3240.toInt(), bottomAo = 0.55f)
            cabin.addBox(sx, intBaseY + 0.45f, 0.10f, 0.22f, 0.14f, 0.10f, 0xFF3A4458.toInt())
        }
        // Rear bench seat & parcel shelf
        cabin.addBox(0f, intBaseY + 0.22f, 0.90f, w * 0.68f, 0.34f, 0.22f, 0xFF252D3B.toInt(), bottomAo = 0.5f)
        cabin.addBox(0f, intBaseY + 0.42f, 0.92f, w * 0.56f, 0.12f, 0.12f, 0xFF363F52.toInt())

        // ============================================================
        // 4. TRANSLUCENT TINTED GLASS GREENHOUSE (separate GL_BLEND pass!)
        // ============================================================
        glass.addTaperedBox(
            cx = 0f, baseY = baseY + 0.75f, cz = 0.30f,
            bottomW = w * 0.855f, bottomL = 2.40f,
            topW = w * 0.74f, topL = 1.84f,
            height = 0.55f, topOffsetZ = 0.18f,
            color = glassTint, topColor = glassTint,
            frontColor = 0xFF244970.toInt(),
            sideColor = glassTint,
            backColor = 0xFF204064.toInt(),
            bottomAo = 0.85f, topAo = 1f,
            includeTop = false
        )

        // ============================================================
        // 5. EMISSIVE LED HEADLIGHTS, DRL EYEBROWS, BRAKE & REVERSE LIGHTS
        // ============================================================
        for (sx in floatArrayOf(-1f, 1f)) {
            // Twin projector LED headlight lenses
            headL.addBox(sx * (w * 0.30f), baseY + 0.50f, frontZ - 0.055f, 0.13f, 0.10f, 0.03f, headlightWhite)
            headL.addBox(sx * (w * 0.40f), baseY + 0.50f, frontZ - 0.055f, 0.11f, 0.09f, 0.03f, headlightWhite)
            // Sleek DRL eyebrow signature strip
            headL.addBox(sx * (w * 0.34f), baseY + 0.57f, frontZ - 0.06f, 0.38f, 0.03f, 0.03f, drlCyanWhite)
            // Lower fog LEDs
            headL.addBox(sx * (w * 0.38f), baseY + 0.24f, frontZ - 0.05f, 0.14f, 0.08f, 0.03f, headlightWhite)
            // Side mirror turn indicator LEDs
            headL.addBox(sx * (w * 0.555f), baseY + 0.85f, -0.65f, 0.14f, 0.025f, 0.025f, 0xFFFFD066.toInt())

            // C-shaped LED rear brake lamps
            brakeL.addBox(sx * (w * 0.34f), baseY + 0.625f, rearZ + 0.042f, 0.38f, 0.042f, 0.03f, 0xFFFF2B3D.toInt())
            brakeL.addBox(sx * (w * 0.34f), baseY + 0.495f, rearZ + 0.042f, 0.38f, 0.042f, 0.03f, 0xFFE31D2E.toInt())
            brakeL.addBox(sx * (w * 0.425f), baseY + 0.56f, rearZ + 0.042f, 0.05f, 0.16f, 0.03f, 0xFFFF2B3D.toInt())

            // White reverse light lenses tucked inside C-frame
            revL.addBox(sx * (w * 0.28f), baseY + 0.56f, rearZ + 0.042f, 0.14f, 0.055f, 0.028f, 0xFFF2F6FF.toInt())
        }
        // High-mounted rear spoiler LED brake strip
        brakeL.addBox(0f, roofY + 0.035f, 1.63f, 0.58f, 0.04f, 0.03f, 0xFFFF2436.toInt())

        // ============================================================
        // 6. DETAILED 16-SEGMENT WHEEL WITH 5-TWIN-SPOKE ALLOY RIM & CALIPER
        // ============================================================
        val wheelBuilder = MeshBuilder(4096)
        wheelBuilder.addDetailedWheelX(
            cx = 0f, cy = 0f, cz = 0f,
            radius = spec.wheelRadius,
            width = spec.wheelWidth,
            segments = 16,
            tireColor = 0xFF171C24.toInt(),
            sidewallColor = 0xFF232A36.toInt(),
            rimColor = 0xFFE2EBF7.toInt(),
            rimDarkColor = 0xFF425066.toInt(),
            rotorColor = 0xFF8C97A8.toInt(),
            caliperColor = 0xFFFF5A1F.toInt()
        )

        // ============================================================
        // 7. SOFT FEATHERED CONTACT SHADOW & HEADLIGHT GROUND BEAM
        // ============================================================
        val shadowBuilder = MeshBuilder(256)
        shadowBuilder.addHorizontalDecal(0f, 0.02f, w * 0.78f, l * 0.62f, 0.032f, 0xFFFFFFFF.toInt())

        val beamBuilder = MeshBuilder(256)
        // Left & right soft headlight projection cones ahead of the car (-Z)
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
