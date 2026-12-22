package com.example.world

import android.opengl.GLES20
import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Generates compact, tileable procedural textures once on the GL thread using primitive
 * ByteArrays for near-instant startup (< 15ms) and minimal GPU memory (< 0.25 MB).
 */
class ProceduralTextures {
    var whiteTexId: Int = 0
        private set
    var asphaltTexId: Int = 0
        private set
    var grassTexId: Int = 0
        private set
    var sidewalkTexId: Int = 0
        private set
    var softShadowTexId: Int = 0
        private set
    var lightBeamTexId: Int = 0
        private set

    private var maxAnisotropy: Float = 1f

    fun generate(useAnisotropic: Boolean) {
        val exts = GLES20.glGetString(GLES20.GL_EXTENSIONS) ?: ""
        if (useAnisotropic && exts.contains("GL_EXT_texture_filter_anisotropic")) {
            val out = FloatArray(1)
            GLES20.glGetFloatv(GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT, out, 0)
            maxAnisotropy = out[0].coerceIn(1f, 4f)
        } else {
            maxAnisotropy = 1f
        }

        whiteTexId = createWhiteTexture()
        asphaltTexId = createAsphaltTexture(128)
        grassTexId = createGrassTexture(128)
        sidewalkTexId = createSidewalkTexture(64)
        softShadowTexId = createSoftShadowTexture(64)
        lightBeamTexId = createLightBeamTexture(64)
    }

    fun applyFilterQuality(useAnisotropic: Boolean) {
        val targetAniso = if (useAnisotropic && maxAnisotropy > 1f) maxAnisotropy else 1f
        val ids = intArrayOf(asphaltTexId, grassTexId, sidewalkTexId)
        for (id in ids) {
            if (id != 0) {
                GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id)
                if (targetAniso > 1f) {
                    GLES20.glTexParameterf(GLES20.GL_TEXTURE_2D, GL_TEXTURE_MAX_ANISOTROPY_EXT, targetAniso)
                }
            }
        }
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
    }

    fun release() {
        val ids = intArrayOf(
            whiteTexId, asphaltTexId, grassTexId,
            sidewalkTexId, softShadowTexId, lightBeamTexId
        )
        GLES20.glDeleteTextures(ids.size, ids, 0)
        whiteTexId = 0
        asphaltTexId = 0
        grassTexId = 0
        sidewalkTexId = 0
        softShadowTexId = 0
        lightBeamTexId = 0
    }

    private fun createWhiteTexture(): Int {
        val bytes = byteArrayOf(-1, -1, -1, -1)
        return uploadRgbaTexture(1, 1, bytes, repeat = true, mipmap = false)
    }

    private fun createAsphaltTexture(size: Int): Int {
        val bytes = ByteArray(size * size * 4)
        val invSize = 1f / size
        var p = 0
        for (y in 0 until size) {
            val v = y * invSize
            val seamV = abs(v - 0.62f)
            for (x in 0 until size) {
                val u = x * invSize
                val fine = hash2d(x, y, 17)
                val coarse = valueNoiseTileable(u * 8f, v * 8f, 7, 31)
                val medium = valueNoiseTileable(u * 16f, v * 16f, 15, 53)

                var shade = 0.78f + (coarse - 0.5f) * 0.14f + (medium - 0.5f) * 0.12f + (fine - 0.5f) * 0.20f
                if (fine > 0.94f) shade += 0.15f
                if (min(abs(u - 0.25f), seamV) < 0.012f && coarse > 0.52f) {
                    shade -= 0.08f
                }
                bytes[p++] = (shade * 238f).toInt().coerceIn(0, 255).toByte()
                bytes[p++] = (shade * 242f).toInt().coerceIn(0, 255).toByte()
                bytes[p++] = (shade * 252f).toInt().coerceIn(0, 255).toByte()
                bytes[p++] = 255.toByte()
            }
        }
        return uploadRgbaTexture(size, size, bytes, repeat = true, mipmap = true)
    }

    private fun createGrassTexture(size: Int): Int {
        val bytes = ByteArray(size * size * 4)
        val invSize = 1f / size
        var p = 0
        for (y in 0 until size) {
            val v = y * invSize
            for (x in 0 until size) {
                val u = x * invSize
                val macro = valueNoiseTileable(u * 4f, v * 4f, 3, 71)
                val patch = valueNoiseTileable(u * 16f, v * 16f, 15, 89)
                val blade = hash2d(x, y, 103)

                val luma = 0.80f + (macro - 0.5f) * 0.22f + (patch - 0.5f) * 0.16f + (blade - 0.5f) * 0.16f
                val warmShift = (macro - 0.5f) * 18f
                bytes[p++] = (luma * 224f + warmShift).toInt().coerceIn(0, 255).toByte()
                bytes[p++] = (luma * 248f + warmShift * 0.4f).toInt().coerceIn(0, 255).toByte()
                bytes[p++] = (luma * 195f - warmShift * 0.3f).toInt().coerceIn(0, 255).toByte()
                bytes[p++] = 255.toByte()
            }
        }
        return uploadRgbaTexture(size, size, bytes, repeat = true, mipmap = true)
    }

    private fun createSidewalkTexture(size: Int): Int {
        val bytes = ByteArray(size * size * 4)
        val tiles = 4
        val invSize = 1f / size
        var p = 0
        for (y in 0 until size) {
            val v = y * invSize
            val row = (v * tiles).toInt()
            val rowFrac = (v * tiles) - row
            val xOffset = if (row and 1 == 0) 0f else 0.5f
            val rowGrout = rowFrac < 0.08f || rowFrac > 0.92f
            val rowBevel = rowFrac < 0.14f
            for (x in 0 until size) {
                val u = x * invSize
                val colVal = u * tiles + xOffset
                val col = colVal.toInt()
                val colFrac = colVal - col

                val grain = hash2d(x, y, 211)
                val tileTint = (hash2d(col and 3, row and 3, 43) - 0.5f) * 0.09f
                val isGrout = rowGrout || colFrac < 0.06f || colFrac > 0.94f
                val isBevel = !isGrout && (rowBevel || colFrac < 0.11f)

                var base = 0.90f + tileTint + (grain - 0.5f) * 0.07f
                if (isGrout) base = 0.56f + (grain - 0.5f) * 0.08f
                else if (isBevel) base += 0.05f

                bytes[p++] = (base * 246f).toInt().coerceIn(0, 255).toByte()
                bytes[p++] = (base * 238f).toInt().coerceIn(0, 255).toByte()
                bytes[p++] = (base * 224f).toInt().coerceIn(0, 255).toByte()
                bytes[p++] = 255.toByte()
            }
        }
        return uploadRgbaTexture(size, size, bytes, repeat = true, mipmap = true)
    }

    private fun createSoftShadowTexture(size: Int): Int {
        val bytes = ByteArray(size * size * 4)
        var p = 0
        for (y in 0 until size) {
            val ny = (y + 0.5f) / size * 2f - 1f
            val ny2 = ny * ny * 1.05f
            val ay = abs(ny)
            for (x in 0 until size) {
                val nx = (x + 0.5f) / size * 2f - 1f
                val d2 = nx * nx * 1.15f + ny2
                val soft = exp(-d2 * 3.1f)
                val edgeFade = 1f - ((max(abs(nx), ay) - 0.72f) / 0.28f).coerceIn(0f, 1f)
                val alpha = (soft * edgeFade * 255f).toInt().coerceIn(0, 255)
                bytes[p++] = 14
                bytes[p++] = 22
                bytes[p++] = 38
                bytes[p++] = alpha.toByte()
            }
        }
        return uploadRgbaTexture(size, size, bytes, repeat = false, mipmap = true)
    }

    private fun createLightBeamTexture(size: Int): Int {
        val bytes = ByteArray(size * size * 4)
        var p = 0
        for (y in 0 until size) {
            val v = (y + 0.5f) / size
            val spread = 0.22f + v * 0.78f
            val invSpread = 1f / spread
            val along = (1f - v) * (1f - v) * min(1f, v * 5f)
            for (x in 0 until size) {
                val u = (x + 0.5f) / size * 2f - 1f
                val lat = abs(u) * invSpread
                val across = (1f - lat * lat).coerceIn(0f, 1f)
                val intensity = (across * along * 255f).toInt().coerceIn(0, 255)
                bytes[p++] = 255.toByte()
                bytes[p++] = 242.toByte()
                bytes[p++] = 198.toByte()
                bytes[p++] = intensity.toByte()
            }
        }
        return uploadRgbaTexture(size, size, bytes, repeat = false, mipmap = false)
    }

    private fun uploadRgbaTexture(
        width: Int,
        height: Int,
        bytes: ByteArray,
        repeat: Boolean,
        mipmap: Boolean
    ): Int {
        val pixels = ByteBuffer.allocateDirect(bytes.size)
        pixels.put(bytes)
        pixels.position(0)

        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        val id = ids[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id)
        val wrap = if (repeat) GLES20.GL_REPEAT else GLES20.GL_CLAMP_TO_EDGE
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, wrap)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, wrap)
        GLES20.glTexParameteri(
            GLES20.GL_TEXTURE_2D,
            GLES20.GL_TEXTURE_MIN_FILTER,
            if (mipmap) GLES20.GL_LINEAR_MIPMAP_LINEAR else GLES20.GL_LINEAR
        )
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)

        GLES20.glTexImage2D(
            GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA,
            width, height, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, pixels
        )
        if (mipmap) {
            GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D)
            if (maxAnisotropy > 1f) {
                GLES20.glTexParameterf(GLES20.GL_TEXTURE_2D, GL_TEXTURE_MAX_ANISOTROPY_EXT, maxAnisotropy)
            }
        }
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
        return id
    }

    private fun hash2d(x: Int, y: Int, seed: Int): Float {
        var n = x * 374761393 + y * 668265263 + seed * 1442695041
        n = (n xor (n shr 13)) * 1274126177
        n = n xor (n shr 16)
        return (n and 0x7FFF) * (1f / 32767f)
    }

    private fun valueNoiseTileable(x: Float, y: Float, mask: Int, seed: Int): Float {
        val x0 = x.toInt()
        val y0 = y.toInt()
        val fx = x - x0
        val fy = y - y0
        val sx = fx * fx * (3f - 2f * fx)
        val sy = fy * fy * (3f - 2f * fy)

        val ix0 = x0 and mask
        val iy0 = y0 and mask
        val ix1 = (ix0 + 1) and mask
        val iy1 = (iy0 + 1) and mask

        val n00 = hash2d(ix0, iy0, seed)
        val n10 = hash2d(ix1, iy0, seed)
        val n01 = hash2d(ix0, iy1, seed)
        val n11 = hash2d(ix1, iy1, seed)

        val nx0 = n00 + (n10 - n00) * sx
        val nx1 = n01 + (n11 - n01) * sx
        return nx0 + (nx1 - nx0) * sy
    }

    companion object {
        private const val GL_TEXTURE_MAX_ANISOTROPY_EXT = 0x84FE
        private const val GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT = 0x84FF
    }
}
