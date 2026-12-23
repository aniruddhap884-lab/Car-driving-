package com.example.world

import com.example.physics.KolkataMapLayout
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Runtime diagnostics snapshot for spatial chunk streaming & memory verification.
 */
data class ChunkStreamingMetrics(
    val totalChunks: Int,
    val loadedNearChunks: Int,
    val loadedFarChunks: Int,
    val drawnChunksLastFrame: Int,
    val activeVertices: Int,
    val estimatedVramBytes: Long
)

/**
 * Interface for spatial world chunk streaming integrated into TestRoadBuilder.WorldMeshes.
 * Allows Test Track to keep static chunks (chunkStreamer = null) while Kolkata 1.5 km
 * streams 10x10 (100) spatial tiles dynamically around the player.
 */
interface CityChunkStreamer {
    fun prewarmAround(playerX: Float, playerZ: Float, quality: GraphicsQuality, uploadToGpu: Boolean)
    fun updateStreaming(
        playerX: Float,
        playerZ: Float,
        quality: GraphicsQuality,
        uploadToGpu: Boolean,
        maxBuildsPerFrame: Int = 3
    )
    fun drawLitWorld(
        frustum: ViewFrustum,
        camX: Float,
        camZ: Float,
        quality: GraphicsQuality,
        litShader: LitShaderProgram,
        textures: ProceduralTextures,
        signAtlasTexId: Int
    )
    fun drawChunkShadows(
        frustum: ViewFrustum,
        camX: Float,
        camZ: Float,
        skyShadowShader: SkyShadowShaderProgram
    )
    fun metrics(): ChunkStreamingMetrics
    fun totalFarLodTriangleCountSample(): Pair<Int, Int> // (nearTris, farTris) across loaded/sampled chunks
    fun release()
}

/**
 * Spatial 10x10 (150m x 150m) chunk streamer for the 1.5 km x 1.5 km Kolkata map.
 *
 * Design goals for MediaTek Dimensity 6300 (Mali-G57 MC2, GLES 2.0):
 * - Caches unchanged chunks in GPU VBOs; zero per-frame mesh rebuilds.
 * - Uses hysteresis bands around load/unload radii to prevent boundary thrashing.
 * - Rate-limits streaming builds/uploads per frame after initial spawn prewarm.
 * - Renders far-LOD silhouettes seamlessly beyond fogStart until past fogEnd so zero popping occurs
 *   in both Chase and Top-Down camera modes.
 */
class KolkataChunkManager(
    private val chunkBuilder: (ix: Int, iz: Int) -> ChunkBundle
) : CityChunkStreamer {

    enum class ChunkLodState {
        UNLOADED,
        FAR_ONLY,
        NEAR_AND_FAR
    }

    data class ChunkBundle(
        var asphaltNear: GlMesh,
        var sidewalkNear: GlMesh,
        var markingsNear: GlMesh,
        var propsNear: GlMesh,
        var waterNear: GlMesh,
        var signageNear: GlMesh,
        var shadowsNear: GlMesh,
        val farTerrainAndRoad: GlMesh,
        val farPropsLod: GlMesh
    ) {
        fun uploadNear() {
            asphaltNear.uploadToGpu()
            sidewalkNear.uploadToGpu()
            markingsNear.uploadToGpu()
            propsNear.uploadToGpu()
            waterNear.uploadToGpu()
            signageNear.uploadToGpu()
            shadowsNear.uploadToGpu()
        }

        fun uploadFar() {
            farTerrainAndRoad.uploadToGpu()
            farPropsLod.uploadToGpu()
        }

        fun releaseNear() {
            asphaltNear.release()
            sidewalkNear.release()
            markingsNear.release()
            propsNear.release()
            waterNear.release()
            signageNear.release()
            shadowsNear.release()
            asphaltNear = EMPTY_MESH
            sidewalkNear = EMPTY_MESH
            markingsNear = EMPTY_MESH
            propsNear = EMPTY_MESH
            waterNear = EMPTY_MESH
            signageNear = EMPTY_MESH
            shadowsNear = EMPTY_MESH
        }

        fun releaseFar() {
            farTerrainAndRoad.release()
            farPropsLod.release()
        }

        fun nearVertexCount(): Int =
            asphaltNear.vertexCount + sidewalkNear.vertexCount + markingsNear.vertexCount +
                propsNear.vertexCount + waterNear.vertexCount + signageNear.vertexCount + shadowsNear.vertexCount

        fun farVertexCount(): Int = farTerrainAndRoad.vertexCount + farPropsLod.vertexCount
    }

    private class ChunkSlot(
        val ix: Int,
        val iz: Int,
        val centerX: Float,
        val centerZ: Float
    ) {
        val boundingRadius: Float = 114f // Covers 150m x 150m diagonal (106m) + tall buildings comfortably
        var state: ChunkLodState = ChunkLodState.UNLOADED
        var bundle: ChunkBundle? = null
        var distFromPlayer: Float = Float.MAX_VALUE
        var hasNearUploaded: Boolean = false
        var hasFarUploaded: Boolean = false
    }

    private val gridCount = KolkataMapLayout.CHUNK_GRID_COUNT
    private val chunkSize = KolkataMapLayout.CHUNK_SIZE
    private val halfWorld = KolkataMapLayout.BOUNDARY_HALF

    private val slots: Array<ChunkSlot> = Array(gridCount * gridCount) { idx ->
        val ix = idx % gridCount
        val iz = idx / gridCount
        val cx = -halfWorld + (ix + 0.5f) * chunkSize
        val cz = -halfWorld + (iz + 0.5f) * chunkSize
        ChunkSlot(ix, iz, cx, cz)
    }

    private var drawnLastFrame = 0

    // Candidate scratch list sorted ascending by distance without garbage churn
    private val pendingLoads = ArrayList<ChunkSlot>(32)

    override fun prewarmAround(playerX: Float, playerZ: Float, quality: GraphicsQuality, uploadToGpu: Boolean) {
        updateStreaming(
            playerX = playerX,
            playerZ = playerZ,
            quality = quality,
            uploadToGpu = uploadToGpu,
            maxBuildsPerFrame = Int.MAX_VALUE
        )
    }

    override fun updateStreaming(
        playerX: Float,
        playerZ: Float,
        quality: GraphicsQuality,
        uploadToGpu: Boolean,
        maxBuildsPerFrame: Int
    ) {
        // Streaming radii with hysteresis so driving near chunk seams never flickers
        val nearLoadRadius = max(185f, quality.lodNearDistance + 75f)
        val nearUnloadRadius = nearLoadRadius + 60f
        val farLoadRadius = max(nearLoadRadius + 90f, quality.fogEnd + 100f)
        val farUnloadRadius = farLoadRadius + 70f

        pendingLoads.clear()

        for (i in slots.indices) {
            val slot = slots[i]
            val d = hypot(playerX - slot.centerX, playerZ - slot.centerZ)
            slot.distFromPlayer = d

            // 1. Unload distant chunks first to free GPU + CPU memory immediately
            if (d > farUnloadRadius && slot.state != ChunkLodState.UNLOADED) {
                slot.bundle?.let { b ->
                    b.releaseNear()
                    if (slot.hasFarUploaded) b.releaseFar()
                }
                slot.bundle = null
                slot.hasNearUploaded = false
                slot.hasFarUploaded = false
                slot.state = ChunkLodState.UNLOADED
                continue
            }

            if (d > nearUnloadRadius && slot.state == ChunkLodState.NEAR_AND_FAR) {
                slot.bundle?.releaseNear()
                slot.hasNearUploaded = false
                slot.state = ChunkLodState.FAR_ONLY
            }

            // 2. Queue chunks needing load/upgrade
            val needsNear = d <= nearLoadRadius && slot.state != ChunkLodState.NEAR_AND_FAR
            val needsFar = d <= farLoadRadius && slot.state == ChunkLodState.UNLOADED
            if (needsNear || needsFar) {
                pendingLoads.add(slot)
            }
        }

        if (pendingLoads.isNotEmpty()) {
            pendingLoads.sortBy { it.distFromPlayer }
            val limit = min(pendingLoads.size, maxBuildsPerFrame)
            for (k in 0 until limit) {
                val slot = pendingLoads[k]
                val needNear = slot.distFromPlayer <= nearLoadRadius
                if (slot.bundle == null || (needNear && slot.bundle?.asphaltNear === EMPTY_MESH && slot.state == ChunkLodState.FAR_ONLY)) {
                    // Rebuild fresh near bundle if previously stripped after leaving radius
                    val built = chunkBuilder(slot.ix, slot.iz)
                    if (slot.bundle != null && slot.hasFarUploaded) {
                        slot.bundle?.releaseFar()
                        slot.hasFarUploaded = false
                    }
                    slot.bundle = built
                }
                val b = slot.bundle ?: continue
                if (!slot.hasFarUploaded) {
                    if (uploadToGpu) b.uploadFar()
                    slot.hasFarUploaded = true
                    if (slot.state == ChunkLodState.UNLOADED) {
                        slot.state = ChunkLodState.FAR_ONLY
                    }
                }
                if (needNear && !slot.hasNearUploaded) {
                    if (uploadToGpu) b.uploadNear()
                    slot.hasNearUploaded = true
                    slot.state = ChunkLodState.NEAR_AND_FAR
                }
            }
        }
    }

    override fun drawLitWorld(
        frustum: ViewFrustum,
        camX: Float,
        camZ: Float,
        quality: GraphicsQuality,
        litShader: LitShaderProgram,
        textures: ProceduralTextures,
        signAtlasTexId: Int
    ) {
        val lodDist = quality.lodNearDistance
        val nearVisible = ArrayList<ChunkBundle>(20)
        val farVisible = ArrayList<ChunkBundle>(32)

        for (i in slots.indices) {
            val slot = slots[i]
            if (slot.state == ChunkLodState.UNLOADED) continue
            val b = slot.bundle ?: continue
            if (!frustum.isSphereVisible(slot.centerX, 12f, slot.centerZ, slot.boundingRadius)) {
                continue
            }
            val camDist = hypot(camX - slot.centerX, camZ - slot.centerZ)
            if (camDist <= lodDist && slot.state == ChunkLodState.NEAR_AND_FAR && slot.hasNearUploaded) {
                nearVisible.add(b)
            } else if (slot.hasFarUploaded) {
                farVisible.add(b)
            }
        }
        drawnLastFrame = nearVisible.size + farVisible.size

        // Batch by material/texture across visible chunks to minimize GL state changes
        // 1. Far terrain + road strips + near asphalt
        GLES20Helper.bindTexture(textures.asphaltTexId)
        GLES20Helper.setMaterial(
            litShader,
            specStrength = if (quality.useSpecularAndFresnel) 0.14f else 0f,
            shininess = 20f,
            fresnel = 0f
        )
        for (i in farVisible.indices) {
            farVisible[i].farTerrainAndRoad.draw(litShader.aPosition, litShader.aNormal, litShader.aColor, litShader.aUv, litShader.aAo)
        }
        for (i in nearVisible.indices) {
            nearVisible[i].asphaltNear.draw(litShader.aPosition, litShader.aNormal, litShader.aColor, litShader.aUv, litShader.aAo)
        }

        // 2. Paver sidewalks (Near chunks only)
        if (nearVisible.isNotEmpty()) {
            GLES20Helper.bindTexture(textures.sidewalkTexId)
            GLES20Helper.setMaterial(
                litShader,
                specStrength = if (quality.useSpecularAndFresnel) 0.05f else 0f,
                shininess = 12f,
                fresnel = 0f
            )
            for (i in nearVisible.indices) {
                nearVisible[i].sidewalkNear.draw(litShader.aPosition, litShader.aNormal, litShader.aColor, litShader.aUv, litShader.aAo)
            }
        }

        // 3. Curbs, lane markings, tram tracks, crosswalks (Near) + Buildings / Trees / Vehicles (Near + Far)
        GLES20Helper.bindTexture(textures.whiteTexId)
        GLES20Helper.setMaterial(
            litShader,
            specStrength = if (quality.useSpecularAndFresnel) 0.08f else 0f,
            shininess = 16f,
            fresnel = 0f
        )
        for (i in nearVisible.indices) {
            nearVisible[i].markingsNear.draw(litShader.aPosition, litShader.aNormal, litShader.aColor, litShader.aUv, litShader.aAo)
        }

        GLES20Helper.setMaterial(
            litShader,
            specStrength = if (quality.useSpecularAndFresnel) 0.12f else 0f,
            shininess = 18f,
            fresnel = 0f
        )
        for (i in farVisible.indices) {
            farVisible[i].farPropsLod.draw(litShader.aPosition, litShader.aNormal, litShader.aColor, litShader.aUv, litShader.aAo)
        }
        for (i in nearVisible.indices) {
            nearVisible[i].propsNear.draw(litShader.aPosition, litShader.aNormal, litShader.aColor, litShader.aUv, litShader.aAo)
        }

        // 4. Reflective Park lakes & Victoria Memorial reflecting pool (Near chunks)
        if (nearVisible.isNotEmpty()) {
            GLES20Helper.setMaterial(
                litShader,
                specStrength = if (quality.useSpecularAndFresnel) 0.55f else 0.12f,
                shininess = 46f,
                fresnel = if (quality.useSpecularAndFresnel) 0.45f else 0.08f
            )
            for (i in nearVisible.indices) {
                val w = nearVisible[i].waterNear
                if (w.vertexCount > 0) {
                    w.draw(litShader.aPosition, litShader.aNormal, litShader.aColor, litShader.aUv, litShader.aAo)
                }
            }

            // 5. Crisp Bengali & English shopfront & street signage atlas quads
            GLES20Helper.bindTexture(signAtlasTexId)
            GLES20Helper.setMaterial(litShader, specStrength = 0f, shininess = 8f, fresnel = 0f)
            android.opengl.GLES20.glUniform1f(litShader.uEmissiveBoost, 0.16f)
            for (i in nearVisible.indices) {
                val s = nearVisible[i].signageNear
                if (s.vertexCount > 0) {
                    s.draw(litShader.aPosition, litShader.aNormal, litShader.aColor, litShader.aUv, litShader.aAo)
                }
            }
            android.opengl.GLES20.glUniform1f(litShader.uEmissiveBoost, 0f)
        }
    }

    override fun drawChunkShadows(
        frustum: ViewFrustum,
        camX: Float,
        camZ: Float,
        skyShadowShader: SkyShadowShaderProgram
    ) {
        val lodDist = 185f
        for (i in slots.indices) {
            val slot = slots[i]
            if (slot.state != ChunkLodState.NEAR_AND_FAR || !slot.hasNearUploaded) continue
            val b = slot.bundle ?: continue
            if (b.shadowsNear.vertexCount <= 0) continue
            if (hypot(camX - slot.centerX, camZ - slot.centerZ) > lodDist) continue
            if (!frustum.isSphereVisible(slot.centerX, 2f, slot.centerZ, slot.boundingRadius)) continue
            b.shadowsNear.draw(skyShadowShader.aPosition, skyShadowShader.aNormal, skyShadowShader.aColor, skyShadowShader.aUv)
        }
    }

    override fun metrics(): ChunkStreamingMetrics {
        var nearCount = 0
        var farCount = 0
        var verts = 0
        for (slot in slots) {
            when (slot.state) {
                ChunkLodState.NEAR_AND_FAR -> {
                    nearCount++
                    val b = slot.bundle
                    if (b != null) {
                        verts += b.nearVertexCount() + b.farVertexCount()
                    }
                }
                ChunkLodState.FAR_ONLY -> {
                    farCount++
                    val b = slot.bundle
                    if (b != null) {
                        verts += b.farVertexCount()
                    }
                }
                ChunkLodState.UNLOADED -> Unit
            }
        }
        val bytes = verts.toLong() * GlMesh.STRIDE_FLOATS * 4L
        return ChunkStreamingMetrics(
            totalChunks = slots.size,
            loadedNearChunks = nearCount,
            loadedFarChunks = farCount,
            drawnChunksLastFrame = drawnLastFrame,
            activeVertices = verts,
            estimatedVramBytes = bytes
        )
    }

    override fun totalFarLodTriangleCountSample(): Pair<Int, Int> {
        var nearTris = 0
        var farTris = 0
        for (slot in slots) {
            val b = slot.bundle ?: continue
            if (slot.state == ChunkLodState.NEAR_AND_FAR) {
                nearTris += b.nearVertexCount() / 3
                farTris += b.farVertexCount() / 3
            }
        }
        return nearTris to farTris
    }

    override fun release() {
        for (slot in slots) {
            slot.bundle?.let { b ->
                if (slot.hasNearUploaded) b.releaseNear()
                if (slot.hasFarUploaded) b.releaseFar()
            }
            slot.bundle = null
            slot.hasNearUploaded = false
            slot.hasFarUploaded = false
            slot.state = ChunkLodState.UNLOADED
        }
    }

    private object GLES20Helper {
        fun bindTexture(texId: Int) {
            android.opengl.GLES20.glBindTexture(android.opengl.GLES20.GL_TEXTURE_2D, texId)
        }

        fun setMaterial(litShader: LitShaderProgram, specStrength: Float, shininess: Float, fresnel: Float) {
            android.opengl.GLES20.glUniform1f(litShader.uSpecStrength, specStrength)
            android.opengl.GLES20.glUniform1f(litShader.uShininess, shininess)
            android.opengl.GLES20.glUniform1f(litShader.uFresnelStrength, fresnel)
        }
    }

    companion object {
        private val EMPTY_MESH = GlMesh(0, FloatArray(0))
    }
}
