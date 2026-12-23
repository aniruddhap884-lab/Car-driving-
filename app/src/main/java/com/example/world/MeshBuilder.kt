package com.example.world

import android.opengl.GLES20
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Interleaved static vertex buffer mesh:
 * [x, y, z, nx, ny, nz, r, g, b, u, v, ao] per vertex (12 floats).
 * Supports crisp UV-mapped procedural textures and lightweight baked vertex AO.
 */
class GlMesh(
    val vertexCount: Int,
    private val vertexData: FloatArray
) {
    private var buffer: FloatBuffer? = null
    private var vboId: Int = 0

    fun uploadToGpu() {
        if (vertexCount <= 0) return
        val fb = ByteBuffer.allocateDirect(vertexData.size * 4)
            .order(ByteOrder.nativeOrder())
            .asFloatBuffer()
        fb.put(vertexData)
        fb.position(0)
        buffer = fb

        val ids = IntArray(1)
        GLES20.glGenBuffers(1, ids, 0)
        vboId = ids[0]
        if (vboId != 0) {
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)
            GLES20.glBufferData(
                GLES20.GL_ARRAY_BUFFER,
                vertexData.size * 4,
                fb,
                GLES20.GL_STATIC_DRAW
            )
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        }
    }

    fun draw(
        posHandle: Int,
        normalHandle: Int,
        colorHandle: Int,
        uvHandle: Int = -1,
        aoHandle: Int = -1
    ) {
        if (vertexCount <= 0) return
        val strideBytes = STRIDE_FLOATS * 4
        if (vboId != 0) {
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, vboId)
            GLES20.glEnableVertexAttribArray(posHandle)
            GLES20.glVertexAttribPointer(posHandle, 3, GLES20.GL_FLOAT, false, strideBytes, 0)
            if (normalHandle >= 0) {
                GLES20.glEnableVertexAttribArray(normalHandle)
                GLES20.glVertexAttribPointer(normalHandle, 3, GLES20.GL_FLOAT, false, strideBytes, 3 * 4)
            }
            if (colorHandle >= 0) {
                GLES20.glEnableVertexAttribArray(colorHandle)
                GLES20.glVertexAttribPointer(colorHandle, 3, GLES20.GL_FLOAT, false, strideBytes, 6 * 4)
            }
            if (uvHandle >= 0) {
                GLES20.glEnableVertexAttribArray(uvHandle)
                GLES20.glVertexAttribPointer(uvHandle, 2, GLES20.GL_FLOAT, false, strideBytes, 9 * 4)
            }
            if (aoHandle >= 0) {
                GLES20.glEnableVertexAttribArray(aoHandle)
                GLES20.glVertexAttribPointer(aoHandle, 1, GLES20.GL_FLOAT, false, strideBytes, 11 * 4)
            }
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, vertexCount)
            GLES20.glDisableVertexAttribArray(posHandle)
            if (normalHandle >= 0) GLES20.glDisableVertexAttribArray(normalHandle)
            if (colorHandle >= 0) GLES20.glDisableVertexAttribArray(colorHandle)
            if (uvHandle >= 0) GLES20.glDisableVertexAttribArray(uvHandle)
            if (aoHandle >= 0) GLES20.glDisableVertexAttribArray(aoHandle)
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, 0)
        } else {
            val fb = buffer ?: return
            fb.position(0)
            GLES20.glEnableVertexAttribArray(posHandle)
            GLES20.glVertexAttribPointer(posHandle, 3, GLES20.GL_FLOAT, false, strideBytes, fb)
            if (normalHandle >= 0) {
                fb.position(3)
                GLES20.glEnableVertexAttribArray(normalHandle)
                GLES20.glVertexAttribPointer(normalHandle, 3, GLES20.GL_FLOAT, false, strideBytes, fb)
            }
            if (colorHandle >= 0) {
                fb.position(6)
                GLES20.glEnableVertexAttribArray(colorHandle)
                GLES20.glVertexAttribPointer(colorHandle, 3, GLES20.GL_FLOAT, false, strideBytes, fb)
            }
            if (uvHandle >= 0) {
                fb.position(9)
                GLES20.glEnableVertexAttribArray(uvHandle)
                GLES20.glVertexAttribPointer(uvHandle, 2, GLES20.GL_FLOAT, false, strideBytes, fb)
            }
            if (aoHandle >= 0) {
                fb.position(11)
                GLES20.glEnableVertexAttribArray(aoHandle)
                GLES20.glVertexAttribPointer(aoHandle, 1, GLES20.GL_FLOAT, false, strideBytes, fb)
            }
            GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, vertexCount)
        }
    }

    fun release() {
        if (vboId != 0) {
            GLES20.glDeleteBuffers(1, intArrayOf(vboId), 0)
            vboId = 0
        }
        buffer = null
    }

    companion object {
        const val STRIDE_FLOATS = 12
    }
}

/**
 * Spatial mesh chunk with a bounding sphere for zero-allocation camera frustum culling.
 */
class WorldChunk(
    val mesh: GlMesh,
    val centerX: Float,
    val centerY: Float,
    val centerZ: Float,
    val radius: Float
)

/**
 * Fast 6-plane view frustum extractor from an OpenGL VP matrix (column-major).
 */
class ViewFrustum {
    private val planes = FloatArray(24) // 6 planes * (nx, ny, nz, d)

    fun extract(vp: FloatArray) {
        // Left: row3 + row0
        setPlane(0, vp[3] + vp[0], vp[7] + vp[4], vp[11] + vp[8], vp[15] + vp[12])
        // Right: row3 - row0
        setPlane(1, vp[3] - vp[0], vp[7] - vp[4], vp[11] - vp[8], vp[15] - vp[12])
        // Bottom: row3 + row1
        setPlane(2, vp[3] + vp[1], vp[7] + vp[5], vp[11] + vp[9], vp[15] + vp[13])
        // Top: row3 - row1
        setPlane(3, vp[3] - vp[1], vp[7] - vp[5], vp[11] - vp[9], vp[15] - vp[13])
        // Near: row3 + row2
        setPlane(4, vp[3] + vp[2], vp[7] + vp[6], vp[11] + vp[10], vp[15] + vp[14])
        // Far: row3 - row2
        setPlane(5, vp[3] - vp[2], vp[7] - vp[6], vp[11] - vp[10], vp[15] - vp[14])
    }

    private fun setPlane(i: Int, a: Float, b: Float, c: Float, d: Float) {
        val len = sqrt(a * a + b * b + c * c).coerceAtLeast(1e-5f)
        val off = i * 4
        planes[off] = a / len
        planes[off + 1] = b / len
        planes[off + 2] = c / len
        planes[off + 3] = d / len
    }

    fun isSphereVisible(x: Float, y: Float, z: Float, radius: Float): Boolean {
        for (i in 0 until 6) {
            val off = i * 4
            val dist = planes[off] * x + planes[off + 1] * y + planes[off + 2] * z + planes[off + 3]
            if (dist < -radius) return false
        }
        return true
    }
}

/**
 * Low-poly procedural mesh builder with crisp flat/custom normals,
 * vertex colors, UV coordinates, and baked ambient occlusion factors.
 */
class MeshBuilder(initialCapacity: Int = 4096) {
    private var data = FloatArray(initialCapacity.coerceAtLeast(108))
    private var size: Int = 0

    private fun ensureCapacity(extra: Int) {
        val needed = size + extra
        if (needed > data.size) {
            var newCap = data.size * 2
            while (newCap < needed) newCap *= 2
            data = data.copyOf(newCap)
        }
    }

    fun addVertex(
        x: Float, y: Float, z: Float,
        nx: Float, ny: Float, nz: Float,
        r: Float, g: Float, b: Float,
        u: Float = 0f, v: Float = 0f,
        ao: Float = 1f
    ) {
        ensureCapacity(12)
        val i = size
        val d = data
        d[i] = x; d[i + 1] = y; d[i + 2] = z
        d[i + 3] = nx; d[i + 4] = ny; d[i + 5] = nz
        d[i + 6] = r; d[i + 7] = g; d[i + 8] = b
        d[i + 9] = u; d[i + 10] = v
        d[i + 11] = ao
        size = i + 12
    }

    fun addTriangle(
        x1: Float, y1: Float, z1: Float,
        x2: Float, y2: Float, z2: Float,
        x3: Float, y3: Float, z3: Float,
        color: Int,
        u1: Float = 0f, v1: Float = 0f,
        u2: Float = 1f, v2: Float = 0f,
        u3: Float = 0.5f, v3: Float = 1f,
        ao1: Float = 1f, ao2: Float = 1f, ao3: Float = 1f
    ) {
        val ux = x2 - x1; val uy = y2 - y1; val uz = z2 - z1
        val vx = x3 - x1; val vy = y3 - y1; val vz = z3 - z1
        var nx = uy * vz - uz * vy
        var ny = uz * vx - ux * vz
        var nz = ux * vy - uy * vx
        val len = sqrt(nx * nx + ny * ny + nz * nz)
        if (len > 1e-5f) {
            nx /= len; ny /= len; nz /= len
        } else {
            nx = 0f; ny = 1f; nz = 0f
        }
        val r = ((color shr 16) and 0xFF) / 255f
        val g = ((color shr 8) and 0xFF) / 255f
        val b = (color and 0xFF) / 255f
        addVertex(x1, y1, z1, nx, ny, nz, r, g, b, u1, v1, ao1)
        addVertex(x2, y2, z2, nx, ny, nz, r, g, b, u2, v2, ao2)
        addVertex(x3, y3, z3, nx, ny, nz, r, g, b, u3, v3, ao3)
    }

    fun addTriangleSmooth(
        x1: Float, y1: Float, z1: Float, nx1: Float, ny1: Float, nz1: Float,
        x2: Float, y2: Float, z2: Float, nx2: Float, ny2: Float, nz2: Float,
        x3: Float, y3: Float, z3: Float, nx3: Float, ny3: Float, nz3: Float,
        color: Int,
        ao1: Float = 1f, ao2: Float = 1f, ao3: Float = 1f
    ) {
        val r = ((color shr 16) and 0xFF) / 255f
        val g = ((color shr 8) and 0xFF) / 255f
        val b = (color and 0xFF) / 255f
        addVertex(x1, y1, z1, nx1, ny1, nz1, r, g, b, 0f, 0f, ao1)
        addVertex(x2, y2, z2, nx2, ny2, nz2, r, g, b, 0f, 0f, ao2)
        addVertex(x3, y3, z3, nx3, ny3, nz3, r, g, b, 0f, 0f, ao3)
    }

    /** Adds a quad with explicit per-vertex normals for smooth rounded animated-film shading. */
    fun addQuadSmooth(
        x1: Float, y1: Float, z1: Float, nx1: Float, ny1: Float, nz1: Float,
        x2: Float, y2: Float, z2: Float, nx2: Float, ny2: Float, nz2: Float,
        x3: Float, y3: Float, z3: Float, nx3: Float, ny3: Float, nz3: Float,
        x4: Float, y4: Float, z4: Float, nx4: Float, ny4: Float, nz4: Float,
        color: Int,
        ao1: Float = 1f, ao2: Float = 1f, ao3: Float = 1f, ao4: Float = 1f
    ) {
        addTriangleSmooth(x1, y1, z1, nx1, ny1, nz1, x2, y2, z2, nx2, ny2, nz2, x3, y3, z3, nx3, ny3, nz3, color, ao1, ao2, ao3)
        addTriangleSmooth(x1, y1, z1, nx1, ny1, nz1, x3, y3, z3, nx3, ny3, nz3, x4, y4, z4, nx4, ny4, nz4, color, ao1, ao3, ao4)
    }

    /**
     * Adds a stylized soft-edged box with chamfered vertical corners and smooth corner normals
     * so buildings, shopfronts, and vehicle bodies catch sunlight smoothly without harsh box corners.
     */
    fun addSoftBox(
        cx: Float, cy: Float, cz: Float,
        sizeX: Float, sizeY: Float, sizeZ: Float,
        color: Int,
        bevel: Float = 0.25f,
        bottomAo: Float = 0.84f,
        topAo: Float = 1f
    ) {
        val hx = sizeX * 0.5f
        val hy = sizeY * 0.5f
        val hz = sizeZ * 0.5f
        val maxBevel = (kotlin.math.min(hx, hz) * 0.42f).coerceAtLeast(0.001f)
        val bv = bevel.coerceIn(0.001f, maxBevel)
        val y0 = cy - hy
        val y1 = cy + hy

        // 8 octagonal perimeter points ordered CCW around +Y (looking from top)
        val px = floatArrayOf(
            cx + hx - bv, cx + hx,      cx + hx,      cx + hx - bv,
            cx - hx + bv, cx - hx,      cx - hx,      cx - hx + bv
        )
        val pz = floatArrayOf(
            cz + hz,      cz + hz - bv, cz - hz + bv, cz - hz,
            cz - hz,      cz - hz + bv, cz + hz - bv, cz + hz
        )
        // Smooth outward corner normals for soft animated-film shading
        val s7 = 0.7071f
        val pnx = floatArrayOf(0.38f, 0.92f, 0.92f, 0.38f, -0.38f, -0.92f, -0.92f, -0.38f)
        val pnz = floatArrayOf(0.92f, 0.38f, -0.38f, -0.92f, -0.92f, -0.38f, 0.38f, 0.92f)
        // Wait — check triangle winding! In +Y top view: (+X, +Z) -> (+X, -Z) -> (-X, -Z) -> (-X, +Z) is CCW.
        // Side face outward normal from i to next=(i+1)%8:
        for (i in 0 until 8) {
            val j = (i + 1) and 7
            addQuadSmooth(
                px[i], y0, pz[i], pnx[i], 0.08f, pnz[i],
                px[j], y0, pz[j], pnx[j], 0.08f, pnz[j],
                px[j], y1, pz[j], pnx[j], 0.16f, pnz[j],
                px[i], y1, pz[i], pnx[i], 0.16f, pnz[i],
                color, bottomAo, bottomAo, topAo, topAo
            )
            // Soft top cap triangle fan
            addTriangleSmooth(
                cx, y1, cz, 0f, 1f, 0f,
                px[i], y1, pz[i], pnx[i] * s7 * 0.35f, 0.95f, pnz[i] * s7 * 0.35f,
                px[j], y1, pz[j], pnx[j] * s7 * 0.35f, 0.95f, pnz[j] * s7 * 0.35f,
                color, topAo, topAo, topAo
            )
        }
    }

    /**
     * Adds a soft, fluffy rounded puff/sphere with smooth radial vertex normals
     * and sunlit-to-shaded vertical color blending (for clouds, trees, shrubs).
     */
    fun addFluffyPuff(
        cx: Float, cy: Float, cz: Float,
        rx: Float, ry: Float, rz: Float,
        colorTop: Int,
        colorBottom: Int,
        slices: Int = 8,
        stacks: Int = 4
    ) {
        val dPhi = (Math.PI / stacks).toFloat()
        val dTheta = (Math.PI * 2.0 / slices).toFloat()
        for (st in 0 until stacks) {
            val p0 = -Math.PI.toFloat() * 0.5f + st * dPhi
            val p1 = p0 + dPhi
            val cp0 = cos(p0); val sp0 = sin(p0)
            val cp1 = cos(p1); val sp1 = sin(p1)
            val col = if (st < stacks / 2) colorBottom else colorTop
            val ao0 = 0.72f + 0.28f * (st.toFloat() / stacks)
            val ao1 = 0.72f + 0.28f * ((st + 1).toFloat() / stacks)

            for (sl in 0 until slices) {
                val t0 = sl * dTheta
                val t1 = t0 + dTheta
                val ct0 = cos(t0); val st0 = sin(t0)
                val ct1 = cos(t1); val st1 = sin(t1)

                val nx00 = cp0 * ct0; val ny00 = sp0; val nz00 = cp0 * st0
                val nx10 = cp0 * ct1; val ny10 = sp0; val nz10 = cp0 * st1
                val nx11 = cp1 * ct1; val ny11 = sp1; val nz11 = cp1 * st1
                val nx01 = cp1 * ct0; val ny01 = sp1; val nz01 = cp1 * st0

                addQuadSmooth(
                    cx + nx00 * rx, cy + ny00 * ry, cz + nz00 * rz, nx00, ny00, nz00,
                    cx + nx10 * rx, cy + ny10 * ry, cz + nz10 * rz, nx10, ny10, nz10,
                    cx + nx11 * rx, cy + ny11 * ry, cz + nz11 * rz, nx11, ny11, nz11,
                    cx + nx01 * rx, cy + ny01 * ry, cz + nz01 * rz, nx01, ny01, nz01,
                    col, ao0, ao0, ao1, ao1
                )
            }
        }
    }

    /** Adds a quad with CCW winding viewed from its front normal, supporting UV & per-vertex AO. */
    fun addQuad(
        x1: Float, y1: Float, z1: Float,
        x2: Float, y2: Float, z2: Float,
        x3: Float, y3: Float, z3: Float,
        x4: Float, y4: Float, z4: Float,
        color: Int,
        u1: Float = 0f, v1: Float = 0f,
        u2: Float = 1f, v2: Float = 0f,
        u3: Float = 1f, v3: Float = 1f,
        u4: Float = 0f, v4: Float = 1f,
        ao1: Float = 1f, ao2: Float = 1f, ao3: Float = 1f, ao4: Float = 1f
    ) {
        addTriangle(x1, y1, z1, x2, y2, z2, x3, y3, z3, color, u1, v1, u2, v2, u3, v3, ao1, ao2, ao3)
        addTriangle(x1, y1, z1, x3, y3, z3, x4, y4, z4, color, u1, v1, u3, v3, u4, v4, ao1, ao3, ao4)
    }

    /** Adds a horizontal rectangle facing +Y at height y with world-space scaled UVs. */
    fun addHorizontalRect(
        cx: Float, cz: Float,
        halfX: Float, halfZ: Float,
        y: Float,
        color: Int,
        uvScale: Float = 0f,
        ao: Float = 1f
    ) {
        val x0 = cx - halfX; val x1 = cx + halfX
        val z0 = cz - halfZ; val z1 = cz + halfZ
        val u0 = if (uvScale > 0f) x0 * uvScale else 0f
        val u1 = if (uvScale > 0f) x1 * uvScale else 1f
        val v0 = if (uvScale > 0f) z0 * uvScale else 0f
        val v1 = if (uvScale > 0f) z1 * uvScale else 1f
        addQuad(
            x0, y, z1, x1, y, z1, x1, y, z0, x0, y, z0,
            color, u0, v1, u1, v1, u1, v0, u0, v0, ao, ao, ao, ao
        )
    }

    /** Adds a horizontal textured quad with explicit local 0..1 UVs (great for shadow & beam decals). */
    fun addHorizontalDecal(cx: Float, cz: Float, halfX: Float, halfZ: Float, y: Float, color: Int = 0xFFFFFFFF.toInt()) {
        val x0 = cx - halfX; val x1 = cx + halfX
        val z0 = cz - halfZ; val z1 = cz + halfZ
        addQuad(
            x0, y, z1, x1, y, z1, x1, y, z0, x0, y, z0,
            color, 0f, 0f, 1f, 0f, 1f, 1f, 0f, 1f
        )
    }

    /** Adds an axis-aligned solid box centered at (cx, cy, cz), with subtle bottom-to-top AO shading. */
    fun addBox(
        cx: Float, cy: Float, cz: Float,
        sizeX: Float, sizeY: Float, sizeZ: Float,
        color: Int,
        bottomAo: Float = 0.86f,
        topAo: Float = 1f,
        uvScale: Float = 0f
    ) {
        val hx = sizeX * 0.5f
        val hy = sizeY * 0.5f
        val hz = sizeZ * 0.5f
        val x0 = cx - hx; val x1 = cx + hx
        val y0 = cy - hy; val y1 = cy + hy
        val z0 = cz - hz; val z1 = cz + hz
        val tu0 = if (uvScale > 0f) x0 * uvScale else 0f
        val tu1 = if (uvScale > 0f) x1 * uvScale else 1f
        val tv0 = if (uvScale > 0f) z0 * uvScale else 0f
        val tv1 = if (uvScale > 0f) z1 * uvScale else 1f
        // Front (+Z)
        addQuad(x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, color, tu0, 0f, tu1, 0f, tu1, 1f, tu0, 1f, bottomAo, bottomAo, topAo, topAo)
        // Back (-Z)
        addQuad(x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, color, tu1, 0f, tu0, 0f, tu0, 1f, tu1, 1f, bottomAo, bottomAo, topAo, topAo)
        // Right (+X)
        addQuad(x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, color, tv1, 0f, tv0, 0f, tv0, 1f, tv1, 1f, bottomAo, bottomAo, topAo, topAo)
        // Left (-X)
        addQuad(x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, color, tv0, 0f, tv1, 0f, tv1, 1f, tv0, 1f, bottomAo, bottomAo, topAo, topAo)
        // Top (+Y)
        addQuad(x0, y1, z1, x1, y1, z1, x1, y1, z0, x0, y1, z0, color, tu0, tv1, tu1, tv1, tu1, tv0, tu0, tv0, topAo, topAo, topAo, topAo)
        // Bottom (-Y)
        addQuad(x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, color, ao1 = bottomAo, ao2 = bottomAo, ao3 = bottomAo, ao4 = bottomAo)
    }

    /**
     * Adds a tapered box / frustum (great for sculpted car cabins, hoods, roofs, and towers).
     */
    fun addTaperedBox(
        cx: Float, baseY: Float, cz: Float,
        bottomW: Float, bottomL: Float,
        topW: Float, topL: Float,
        height: Float,
        topOffsetZ: Float = 0f,
        color: Int,
        topColor: Int = color,
        frontColor: Int = color,
        sideColor: Int = color,
        backColor: Int = color,
        bottomAo: Float = 0.84f,
        topAo: Float = 1f,
        includeTop: Boolean = true
    ) {
        val bx0 = cx - bottomW * 0.5f; val bx1 = cx + bottomW * 0.5f
        val bz0 = cz - bottomL * 0.5f; val bz1 = cz + bottomL * 0.5f
        val tx0 = cx - topW * 0.5f; val tx1 = cx + topW * 0.5f
        val tz0 = cz + topOffsetZ - topL * 0.5f; val tz1 = cz + topOffsetZ + topL * 0.5f
        val y0 = baseY; val y1 = baseY + height

        // Front (-Z)
        addQuad(bx1, y0, bz0, bx0, y0, bz0, tx0, y1, tz0, tx1, y1, tz0, frontColor, ao1 = bottomAo, ao2 = bottomAo, ao3 = topAo, ao4 = topAo)
        // Rear (+Z)
        addQuad(bx0, y0, bz1, bx1, y0, bz1, tx1, y1, tz1, tx0, y1, tz1, backColor, ao1 = bottomAo, ao2 = bottomAo, ao3 = topAo, ao4 = topAo)
        // Left (-X)
        addQuad(bx0, y0, bz0, bx0, y0, bz1, tx0, y1, tz1, tx0, y1, tz0, sideColor, ao1 = bottomAo, ao2 = bottomAo, ao3 = topAo, ao4 = topAo)
        // Right (+X)
        addQuad(bx1, y0, bz1, bx1, y0, bz0, tx1, y1, tz0, tx1, y1, tz1, sideColor, ao1 = bottomAo, ao2 = bottomAo, ao3 = topAo, ao4 = topAo)
        // Top (+Y)
        if (includeTop) {
            addQuad(tx0, y1, tz1, tx1, y1, tz1, tx1, y1, tz0, tx0, y1, tz0, topColor, ao1 = topAo, ao2 = topAo, ao3 = topAo, ao4 = topAo)
        }
    }

    /** Adds a vertical cylinder with subtle smooth base-to-top AO shading. */
    fun addCylinderY(
        cx: Float, baseY: Float, cz: Float,
        bottomRadius: Float, topRadius: Float,
        height: Float, segments: Int,
        color: Int,
        capTop: Boolean = true,
        bottomAo: Float = 0.78f,
        topAo: Float = 1f,
        phaseOffset: Float = 0f
    ) {
        val y0 = baseY
        val y1 = baseY + height
        val step = (Math.PI * 2.0 / segments).toFloat()
        for (i in 0 until segments) {
            val a0 = phaseOffset + i * step
            val a1 = phaseOffset + (i + 1) * step
            val c0 = cos(a0); val s0 = sin(a0)
            val c1 = cos(a1); val s1 = sin(a1)
            addQuad(
                cx + c0 * bottomRadius, y0, cz + s0 * bottomRadius,
                cx + c1 * bottomRadius, y0, cz + s1 * bottomRadius,
                cx + c1 * topRadius, y1, cz + s1 * topRadius,
                cx + c0 * topRadius, y1, cz + s0 * topRadius,
                color,
                ao1 = bottomAo, ao2 = bottomAo, ao3 = topAo, ao4 = topAo
            )
            if (capTop) {
                addTriangle(
                    cx, y1, cz,
                    cx + c0 * topRadius, y1, cz + s0 * topRadius,
                    cx + c1 * topRadius, y1, cz + s1 * topRadius,
                    color,
                    ao1 = topAo, ao2 = topAo, ao3 = topAo
                )
            }
        }
    }

    /** Adds a detailed car wheel with beveled tire shoulder, recessed brake disc, caliper, 5-twin-spoke alloy rim & hub cap. */
    fun addDetailedWheelX(
        cx: Float, cy: Float, cz: Float,
        radius: Float, width: Float,
        segments: Int,
        tireColor: Int,
        sidewallColor: Int,
        rimColor: Int,
        rimDarkColor: Int,
        rotorColor: Int,
        caliperColor: Int
    ) {
        val x0 = cx - width * 0.5f
        val x1 = cx + width * 0.5f
        val xIn0 = x0 + width * 0.08f
        val xIn1 = x1 - width * 0.08f
        val rShoulder = radius * 0.94f
        val rRim = radius * 0.63f
        val rHub = radius * 0.21f
        val rRotor = radius * 0.45f
        val step = (Math.PI * 2.0 / segments).toFloat()

        for (i in 0 until segments) {
            val a0 = i * step
            val a1 = (i + 1) * step
            val c0 = cos(a0); val s0 = sin(a0)
            val c1 = cos(a1); val s1 = sin(a1)
            val treadCol = if (i % 2 == 0) tireColor else 0xFF1E242E.toInt()

            // Main flat tread center band
            addQuad(
                xIn0, cy + s0 * radius, cz + c0 * radius,
                xIn0, cy + s1 * radius, cz + c1 * radius,
                xIn1, cy + s1 * radius, cz + c1 * radius,
                xIn1, cy + s0 * radius, cz + c0 * radius,
                treadCol
            )
            // Left beveled tire shoulder
            addQuad(
                x0, cy + s0 * rShoulder, cz + c0 * rShoulder,
                x0, cy + s1 * rShoulder, cz + c1 * rShoulder,
                xIn0, cy + s1 * radius, cz + c1 * radius,
                xIn0, cy + s0 * radius, cz + c0 * radius,
                sidewallColor
            )
            // Right beveled tire shoulder
            addQuad(
                xIn1, cy + s0 * radius, cz + c0 * radius,
                xIn1, cy + s1 * radius, cz + c1 * radius,
                x1, cy + s1 * rShoulder, cz + c1 * rShoulder,
                x1, cy + s0 * rShoulder, cz + c0 * rShoulder,
                sidewallColor
            )
            // Left & right sidewalls
            addQuad(
                x0, cy + s0 * rRim, cz + c0 * rRim,
                x0, cy + s1 * rRim, cz + c1 * rRim,
                x0, cy + s1 * rShoulder, cz + c1 * rShoulder,
                x0, cy + s0 * rShoulder, cz + c0 * rShoulder,
                sidewallColor, ao1 = 0.78f, ao2 = 0.78f, ao3 = 0.96f, ao4 = 0.96f
            )
            addQuad(
                x1, cy + s1 * rRim, cz + c1 * rRim,
                x1, cy + s0 * rRim, cz + c0 * rRim,
                x1, cy + s0 * rShoulder, cz + c0 * rShoulder,
                x1, cy + s1 * rShoulder, cz + c1 * rShoulder,
                sidewallColor, ao1 = 0.78f, ao2 = 0.78f, ao3 = 0.96f, ao4 = 0.96f
            )

            // Recessed inner rim barrel & brake rotor disc
            val barrelX0 = x0 + 0.036f
            val barrelX1 = x1 - 0.036f
            addQuad(
                x0, cy + s1 * rRim, cz + c1 * rRim,
                x0, cy + s0 * rRim, cz + c0 * rRim,
                barrelX0, cy + s0 * rRim, cz + c0 * rRim,
                barrelX0, cy + s1 * rRim, cz + c1 * rRim,
                rimDarkColor
            )
            addQuad(
                barrelX1, cy + s1 * rRim, cz + c1 * rRim,
                barrelX1, cy + s0 * rRim, cz + c0 * rRim,
                x1, cy + s0 * rRim, cz + c0 * rRim,
                x1, cy + s1 * rRim, cz + c1 * rRim,
                rimDarkColor
            )

            // Metallic inner backing / brake rotor disc
            addTriangle(
                barrelX0 + 0.01f, cy, cz,
                barrelX0 + 0.01f, cy + s0 * rRotor, cz + c0 * rRotor,
                barrelX0 + 0.01f, cy + s1 * rRotor, cz + c1 * rRotor,
                rotorColor, ao1 = 0.7f, ao2 = 0.85f, ao3 = 0.85f
            )
            addTriangle(
                barrelX1 - 0.01f, cy, cz,
                barrelX1 - 0.01f, cy + s1 * rRotor, cz + c1 * rRotor,
                barrelX1 - 0.01f, cy + s0 * rRotor, cz + c0 * rRotor,
                rotorColor, ao1 = 0.7f, ao2 = 0.85f, ao3 = 0.85f
            )

            // Dark inner wheel well ring around rotor
            addQuad(
                barrelX0 + 0.012f, cy + s0 * rRotor, cz + c0 * rRotor,
                barrelX0 + 0.012f, cy + s1 * rRotor, cz + c1 * rRotor,
                barrelX0 + 0.012f, cy + s1 * rRim, cz + c1 * rRim,
                barrelX0 + 0.012f, cy + s0 * rRim, cz + c0 * rRim,
                0xFF141B26.toInt()
            )
            addQuad(
                barrelX1 - 0.012f, cy + s1 * rRotor, cz + c1 * rRotor,
                barrelX1 - 0.012f, cy + s0 * rRotor, cz + c0 * rRotor,
                barrelX1 - 0.012f, cy + s0 * rRim, cz + c0 * rRim,
                barrelX1 - 0.012f, cy + s1 * rRim, cz + c1 * rRim,
                0xFF141B26.toInt()
            )

            // Machined outer lip highlight ring
            val lipInner = rRim * 0.88f
            addQuad(
                x0 + 0.002f, cy + s0 * lipInner, cz + c0 * lipInner,
                x0 + 0.002f, cy + s1 * lipInner, cz + c1 * lipInner,
                x0 + 0.002f, cy + s1 * rRim, cz + c1 * rRim,
                x0 + 0.002f, cy + s0 * rRim, cz + c0 * rRim,
                rimColor
            )
            addQuad(
                x1 - 0.002f, cy + s1 * lipInner, cz + c1 * lipInner,
                x1 - 0.002f, cy + s0 * lipInner, cz + c0 * lipInner,
                x1 - 0.002f, cy + s0 * rRim, cz + c0 * rRim,
                x1 - 0.002f, cy + s1 * rRim, cz + c1 * rRim,
                rimColor
            )
        }

        // Sporty 5-twin-spoke alloy rim & center hub cap (on both wheel faces)
        val spokeCount = 5
        val spokeStep = (Math.PI * 2.0 / spokeCount).toFloat()
        for (i in 0 until spokeCount) {
            for (twin in floatArrayOf(-0.14f, 0.14f)) {
                val ang = i * spokeStep + twin
                val c = cos(ang); val s = sin(ang)
                val perpC = -s; val perpS = c
                val halfSpoke = 0.019f
                val rIn = rHub * 0.72f
                val rOut = rRim * 0.90f

                // Left face spoke
                addQuad(
                    x0 + 0.004f, cy + s * rIn - perpS * halfSpoke, cz + c * rIn - perpC * halfSpoke,
                    x0 + 0.004f, cy + s * rOut - perpS * halfSpoke * 0.85f, cz + c * rOut - perpC * halfSpoke * 0.85f,
                    x0 + 0.004f, cy + s * rOut + perpS * halfSpoke * 0.85f, cz + c * rOut + perpC * halfSpoke * 0.85f,
                    x0 + 0.004f, cy + s * rIn + perpS * halfSpoke, cz + c * rIn + perpC * halfSpoke,
                    rimColor
                )
                // Right face spoke
                addQuad(
                    x1 - 0.004f, cy + s * rOut - perpS * halfSpoke * 0.85f, cz + c * rOut - perpC * halfSpoke * 0.85f,
                    x1 - 0.004f, cy + s * rIn - perpS * halfSpoke, cz + c * rIn - perpC * halfSpoke,
                    x1 - 0.004f, cy + s * rIn + perpS * halfSpoke, cz + c * rIn + perpC * halfSpoke,
                    x1 - 0.004f, cy + s * rOut + perpS * halfSpoke * 0.85f, cz + c * rOut + perpC * halfSpoke * 0.85f,
                    rimColor
                )
            }
        }
        // Center hub cap + subtle saffron caliper accent peek
        addBox(x0 + 0.008f, cy, cz, 0.02f, rHub * 1.45f, rHub * 1.45f, rimDarkColor)
        addBox(x1 - 0.008f, cy, cz, 0.02f, rHub * 1.45f, rHub * 1.45f, rimDarkColor)
        addBox(x0 + 0.032f, cy + rRotor * 0.1f, cz - rRotor * 0.65f, 0.025f, rRotor * 0.52f, rRotor * 0.3f, caliperColor)
        addBox(x1 - 0.032f, cy + rRotor * 0.1f, cz - rRotor * 0.65f, 0.025f, rRotor * 0.52f, rRotor * 0.3f, caliperColor)
    }

    /** Adds a stylized soft rounded canopy with smooth radial normals and warm sunlit crown. */
    fun addLowPolyCanopy(
        cx: Float, cy: Float, cz: Float,
        radius: Float, height: Float,
        colorTop: Int, colorBottom: Int,
        segments: Int = 8
    ) {
        addFluffyPuff(
            cx = cx,
            cy = cy + height * 0.05f,
            cz = cz,
            rx = radius,
            ry = height * 0.56f,
            rz = radius,
            colorTop = colorTop,
            colorBottom = colorBottom,
            slices = segments,
            stacks = if (segments >= 7) 4 else 3
        )
    }

    fun build(): GlMesh {
        val arr = data.copyOf(size)
        return GlMesh(size / GlMesh.STRIDE_FLOATS, arr)
    }
}
