package com.example.character

import com.example.world.CinematicArtPalette
import com.example.world.GlMesh
import com.example.world.MeshBuilder
import kotlin.math.abs

/**
 * Articulated stylized 3D cartoon human rig & LOD library matching CITY DRIVE's
 * soft cinematic 3D cartoon art direction.
 *
 * Total standing height: 1.72m facing -Z (yaw = 0 -> forward (0, 0, -1)).
 * Pivot hierarchy:
 * - Hip joint height: y = 0.86m, lateral offset ±0.105m
 * - Knee joint offset from hip: dy = -0.41m (knee at y = 0.45m)
 * - Shoe sole bottom in shin-foot space: y = -0.45m -> rests cleanly at y = 0.00m when upright
 * - Shoulder joint height: y = 1.34m, lateral offset ±0.215m
 * - Elbow joint offset from shoulder: dy = -0.25m
 */
class HumanMeshLibrary {

    enum class OutfitStyle {
        CASUAL_POLO,
        KOLKATA_KURTA,
        CITY_JACKET,
        STREET_APRON
    }

    enum class HairStyle {
        NEAT_CROP,
        VOLUMINOUS_PART,
        CAP_OR_BUN
    }

    // 4 garment torso styles (built neutral white so uColorTint styles any outfit color)
    val torsoStyles: Array<GlMesh> = Array(OutfitStyle.entries.size) { idx ->
        buildTorso(OutfitStyle.entries[idx])
    }

    // 3 head/hair styles x 3 natural skin tones = 9 lightweight cached head+pelvis meshes
    val headPelvisMeshes: Array<Array<GlMesh>> = Array(HairStyle.entries.size) { hairIdx ->
        Array(SKIN_TONES.size) { skinIdx ->
            buildHeadAndPelvis(HairStyle.entries[hairIdx], SKIN_TONES[skinIdx])
        }
    }

    // Articulated arm segments (upper sleeve neutral white; lower skin forearm + sculpted hand per skin tone)
    val upperArmMesh: GlMesh = buildUpperArm()
    val forearmHandMeshes: Array<GlMesh> = Array(SKIN_TONES.size) { skinIdx ->
        buildForearmAndHand(SKIN_TONES[skinIdx])
    }

    // Articulated leg segments (thigh neutral light grey for trouser tinting; shin+shoe neutral/dark sole)
    val thighMesh: GlMesh = buildThigh()
    val shinFootMesh: GlMesh = buildShinAndShoe()

    // Mid-distance LOD composite (standing neutral shirt + dark trousers + head) & far silhouette
    val midLodShirtMesh: GlMesh = buildMidLodShirt()
    val midLodBodyMesh: GlMesh = buildMidLodBody()
    val farLodMesh: GlMesh = buildFarLod()

    fun upload() {
        for (m in torsoStyles) m.uploadToGpu()
        for (row in headPelvisMeshes) for (m in row) m.uploadToGpu()
        upperArmMesh.uploadToGpu()
        for (m in forearmHandMeshes) m.uploadToGpu()
        thighMesh.uploadToGpu()
        shinFootMesh.uploadToGpu()
        midLodShirtMesh.uploadToGpu()
        midLodBodyMesh.uploadToGpu()
        farLodMesh.uploadToGpu()
    }

    fun release() {
        for (m in torsoStyles) m.release()
        for (row in headPelvisMeshes) for (m in row) m.release()
        upperArmMesh.release()
        for (m in forearmHandMeshes) m.release()
        thighMesh.release()
        shinFootMesh.release()
        midLodShirtMesh.release()
        midLodBodyMesh.release()
        farLodMesh.release()
    }

    private fun buildTorso(style: OutfitStyle): GlMesh {
        val m = MeshBuilder(512)
        val mainWhite = 0xFFF4F5F7.toInt()
        val collarTrim = 0xFFD9DEE6.toInt()
        val innerTee = 0xFFCFD6DF.toInt()

        when (style) {
            OutfitStyle.CASUAL_POLO -> {
                // Sculpted waist-to-chest torso with rolled collar & subtle shoulder caps
                m.addTaperedBox(
                    cx = 0f, baseY = 0.90f, cz = 0f,
                    bottomW = 0.30f, bottomL = 0.20f,
                    topW = 0.39f, topL = 0.23f,
                    height = 0.48f, color = mainWhite,
                    bottomAo = 0.78f, topAo = 1f
                )
                m.addSoftBox(0f, 1.37f, 0f, 0.24f, 0.06f, 0.16f, collarTrim, bevel = 0.04f)
                m.addBox(0f, 1.29f, -0.112f, 0.07f, 0.11f, 0.02f, innerTee)
            }
            OutfitStyle.KOLKATA_KURTA -> {
                // Flowing traditional kurta tunic extending slightly past hips with Nehru collar
                m.addTaperedBox(
                    cx = 0f, baseY = 0.73f, cz = 0f,
                    bottomW = 0.36f, bottomL = 0.24f,
                    topW = 0.34f, topL = 0.22f,
                    height = 0.22f, color = mainWhite,
                    bottomAo = 0.76f, topAo = 0.90f
                )
                m.addTaperedBox(
                    cx = 0f, baseY = 0.93f, cz = 0f,
                    bottomW = 0.33f, bottomL = 0.21f,
                    topW = 0.38f, topL = 0.23f,
                    height = 0.45f, color = mainWhite,
                    bottomAo = 0.84f, topAo = 1f
                )
                m.addCylinderY(0f, 1.36f, 0f, 0.095f, 0.088f, 0.065f, 8, collarTrim)
                m.addBox(0f, 1.27f, -0.116f, 0.04f, 0.16f, 0.02f, collarTrim)
            }
            OutfitStyle.CITY_JACKET -> {
                // Tapered outer jacket over dark crew tee + crisp lapel
                m.addTaperedBox(
                    cx = 0f, baseY = 0.90f, cz = 0f,
                    bottomW = 0.33f, bottomL = 0.22f,
                    topW = 0.41f, topL = 0.24f,
                    height = 0.49f, color = mainWhite,
                    bottomAo = 0.76f, topAo = 1f
                )
                // Inner shirt strip visible in front center
                m.addBox(0f, 1.15f, -0.114f, 0.10f, 0.42f, 0.025f, 0xFF3E4A59.toInt())
                m.addSoftBox(-0.08f, 1.28f, -0.105f, 0.07f, 0.20f, 0.04f, collarTrim, bevel = 0.02f)
                m.addSoftBox(0.08f, 1.28f, -0.105f, 0.07f, 0.20f, 0.04f, collarTrim, bevel = 0.02f)
            }
            OutfitStyle.STREET_APRON -> {
                // Crisp vendor/shopkeeper shirt with contrast front apron
                m.addTaperedBox(
                    cx = 0f, baseY = 0.90f, cz = 0f,
                    bottomW = 0.31f, bottomL = 0.21f,
                    topW = 0.38f, topL = 0.23f,
                    height = 0.48f, color = mainWhite,
                    bottomAo = 0.78f, topAo = 1f
                )
                m.addBox(0f, 0.98f, -0.115f, 0.25f, 0.38f, 0.025f, 0xFFD9CBB7.toInt())
                m.addBox(0f, 1.14f, 0f, 0.34f, 0.04f, 0.23f, 0xFF6B4E38.toInt())
            }
        }
        return m.build()
    }

    private fun buildHeadAndPelvis(hair: HairStyle, skin: Int): GlMesh {
        val m = MeshBuilder(640)
        val eyeDark = 0xFF1F2329.toInt()
        val eyeWhite = 0xFFF8F9FA.toInt()
        val lipTone = blendColor(skin, 0xFF9C4D47.toInt(), 0.38f)
        val beltCol = 0xFF2B313B.toInt()
        val pelvisCol = 0xFF334155.toInt()
        val hairCol = when (hair) {
            HairStyle.NEAT_CROP -> 0xFF231C18.toInt()
            HairStyle.VOLUMINOUS_PART -> 0xFF2F2118.toInt()
            HairStyle.CAP_OR_BUN -> 0xFF1E1A18.toInt()
        }

        // Pelvis & belt uniting torso and hip joints smoothly
        m.addSoftBox(0f, 0.88f, 0f, 0.31f, 0.13f, 0.20f, pelvisCol, bevel = 0.06f, bottomAo = 0.76f)
        m.addBox(0f, 0.92f, 0f, 0.32f, 0.045f, 0.208f, beltCol)
        m.addBox(0f, 0.92f, -0.108f, 0.055f, 0.042f, 0.015f, 0xFFD4AF5A.toInt())

        // Neck
        m.addCylinderY(0f, 1.37f, 0f, 0.062f, 0.056f, 0.12f, 8, skin, bottomAo = 0.82f)

        // Head (soft rounded cartoon proportions, facing -Z)
        m.addFluffyPuff(0f, 1.575f, 0f, 0.112f, 0.132f, 0.118f, skin, blendColor(skin, 0xFF6B422E.toInt(), 0.18f), slices = 10, stacks = 4)
        // Chin contour
        m.addFluffyPuff(0f, 1.485f, -0.025f, 0.072f, 0.048f, 0.082f, skin, blendColor(skin, 0xFF6B422E.toInt(), 0.14f), slices = 6, stacks = 2)

        // Ears
        m.addFluffyPuff(-0.110f, 1.57f, 0.008f, 0.024f, 0.036f, 0.022f, skin, skin, slices = 5, stacks = 2)
        m.addFluffyPuff(0.110f, 1.57f, 0.008f, 0.024f, 0.036f, 0.022f, skin, skin, slices = 5, stacks = 2)

        // Nose bridge + eyes + eyebrows + warm mouth line on -Z front face
        m.addFluffyPuff(0f, 1.560f, -0.120f, 0.019f, 0.026f, 0.020f, skin, skin, slices = 5, stacks = 2)
        for (side in floatArrayOf(-1f, 1f)) {
            val ex = side * 0.043f
            m.addBox(ex, 1.590f, -0.110f, 0.028f, 0.022f, 0.014f, eyeWhite)
            m.addBox(ex, 1.590f, -0.114f, 0.017f, 0.019f, 0.014f, eyeDark)
            m.addBox(ex, 1.616f, -0.112f, 0.034f, 0.009f, 0.014f, hairCol)
        }
        m.addBox(0f, 1.515f, -0.109f, 0.046f, 0.011f, 0.014f, lipTone)

        // Hairstyles
        when (hair) {
            HairStyle.NEAT_CROP -> {
                m.addFluffyPuff(0f, 1.650f, 0.018f, 0.118f, 0.072f, 0.120f, hairCol, hairCol, slices = 8, stacks = 3)
                m.addSoftBox(0f, 1.595f, 0.056f, 0.21f, 0.11f, 0.11f, hairCol, bevel = 0.05f)
            }
            HairStyle.VOLUMINOUS_PART -> {
                m.addFluffyPuff(0f, 1.658f, 0.014f, 0.124f, 0.078f, 0.126f, hairCol, hairCol, slices = 8, stacks = 3)
                m.addFluffyPuff(-0.042f, 1.682f, -0.042f, 0.075f, 0.042f, 0.085f, hairCol, hairCol, slices = 6, stacks = 2)
                m.addSoftBox(0f, 1.580f, 0.064f, 0.22f, 0.14f, 0.10f, hairCol, bevel = 0.05f)
            }
            HairStyle.CAP_OR_BUN -> {
                val capCol = CinematicArtPalette.KOLKATA_BLUE
                val brimCol = CinematicArtPalette.CREAM_PLASTER
                m.addFluffyPuff(0f, 1.655f, 0.010f, 0.118f, 0.068f, 0.122f, capCol, capCol, slices = 8, stacks = 3)
                m.addSoftBox(0f, 1.640f, -0.115f, 0.17f, 0.018f, 0.10f, brimCol, bevel = 0.03f)
                m.addSoftBox(0f, 1.585f, 0.065f, 0.20f, 0.09f, 0.09f, hairCol, bevel = 0.04f)
            }
        }
        return m.build()
    }

    /** Pivoted at shoulder (0, 0, 0) extending downward -0.25m to elbow. Neutral white for shirt/jacket tint. */
    private fun buildUpperArm(): GlMesh {
        val m = MeshBuilder(192)
        val col = 0xFFF4F5F7.toInt()
        m.addFluffyPuff(0f, -0.02f, 0f, 0.064f, 0.064f, 0.064f, col, col, slices = 6, stacks = 2)
        m.addCylinderY(0f, -0.25f, 0f, 0.050f, 0.058f, 0.24f, 7, col, bottomAo = 0.84f)
        return m.build()
    }

    /** Pivoted at elbow (0, 0, 0) extending downward -0.28m to fingertips. Skin colored forearm & hand. */
    private fun buildForearmAndHand(skin: Int): GlMesh {
        val m = MeshBuilder(192)
        val shade = blendColor(skin, 0xFF6B422E.toInt(), 0.16f)
        m.addCylinderY(0f, -0.21f, 0f, 0.040f, 0.048f, 0.21f, 7, skin, bottomAo = 0.84f)
        // Rounded hand + subtle thumb contour facing forward
        m.addFluffyPuff(0f, -0.255f, -0.008f, 0.036f, 0.052f, 0.042f, skin, shade, slices = 6, stacks = 2)
        return m.build()
    }

    /** Pivoted at hip (0, 0, 0) extending downward -0.41m to knee. Neutral tone for trouser tinting. */
    private fun buildThigh(): GlMesh {
        val m = MeshBuilder(192)
        val trouserBase = 0xFFDCE2EA.toInt()
        m.addFluffyPuff(0f, -0.02f, 0f, 0.082f, 0.080f, 0.082f, trouserBase, trouserBase, slices = 6, stacks = 2)
        m.addCylinderY(0f, -0.41f, 0f, 0.066f, 0.080f, 0.40f, 8, trouserBase, bottomAo = 0.82f)
        return m.build()
    }

    /**
     * Pivoted at knee (0, 0, 0) extending downward -0.45m so sole touches y = -0.45m (ground y = 0.0m standing).
     */
    private fun buildShinAndShoe(): GlMesh {
        val m = MeshBuilder(256)
        val shinBase = 0xFFD0D7E0.toInt()
        val shoeUpper = 0xFF2B313B.toInt()
        val soleCol = 0xFFF2F0EA.toInt()

        // Lower trouser / calf
        m.addCylinderY(0f, -0.375f, 0f, 0.054f, 0.065f, 0.375f, 8, shinBase, bottomAo = 0.78f)
        // Ankle & sneaker upper
        m.addSoftBox(0f, -0.408f, -0.032f, 0.115f, 0.058f, 0.21f, shoeUpper, bevel = 0.03f, bottomAo = 0.76f)
        // Crisp flat sneaker sole touching exact y = -0.45m
        m.addSoftBox(0f, -0.438f, -0.036f, 0.120f, 0.024f, 0.222f, soleCol, bevel = 0.025f, bottomAo = 0.72f)
        return m.build()
    }

    private fun buildMidLodShirt(): GlMesh {
        val m = MeshBuilder(128)
        m.addTaperedBox(0f, 0.86f, 0f, 0.31f, 0.21f, 0.38f, 0.23f, 0.52f, color = 0xFFF4F5F7.toInt())
        return m.build()
    }

    private fun buildMidLodBody(): GlMesh {
        val m = MeshBuilder(192)
        val trouser = 0xFF334155.toInt()
        val skin = SKIN_TONES[1]
        val hair = 0xFF231C18.toInt()
        m.addCylinderY(-0.105f, 0.0f, 0f, 0.065f, 0.080f, 0.86f, 6, trouser)
        m.addCylinderY(0.105f, 0.0f, 0f, 0.065f, 0.080f, 0.86f, 6, trouser)
        m.addFluffyPuff(0f, 1.56f, 0f, 0.11f, 0.13f, 0.11f, skin, skin, slices = 6, stacks = 2)
        m.addFluffyPuff(0f, 1.65f, 0.01f, 0.115f, 0.065f, 0.115f, hair, hair, slices = 6, stacks = 2)
        return m.build()
    }

    private fun buildFarLod(): GlMesh {
        val m = MeshBuilder(64)
        m.addBox(0f, 0.86f, 0f, 0.38f, 1.68f, 0.24f, 0xFFF2F4F7.toInt())
        return m.build()
    }

    companion object {
        val SKIN_TONES = intArrayOf(
            0xFFD4A07A.toInt(),
            0xFFB8805B.toInt(),
            0xFF936143.toInt()
        )

        const val HIP_Y = 0.86f
        const val HIP_X = 0.105f
        const val KNEE_OFFSET_Y = -0.41f
        const val SHOULDER_Y = 1.34f
        const val SHOULDER_X = 0.225f
        const val ELBOW_OFFSET_Y = -0.25f

        private fun blendColor(a: Int, b: Int, t: Float): Int {
            val inv = 1f - t
            val ar = (a shr 16) and 0xFF; val ag = (a shr 8) and 0xFF; val ab = a and 0xFF
            val br = (b shr 16) and 0xFF; val bg = (b shr 8) and 0xFF; val bb = b and 0xFF
            val r = (ar * inv + br * t).toInt().coerceIn(0, 255)
            val g = (ag * inv + bg * t).toInt().coerceIn(0, 255)
            val bl = (ab * inv + bb * t).toInt().coerceIn(0, 255)
            return (0xFF shl 24) or (r shl 16) or (g shl 8) or bl
        }
    }
}
