package com.example.world

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.opengl.GLES20
import android.opengl.GLUtils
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
    var kolkataSignTexId: Int = 0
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

    fun ensureKolkataSignAtlas(): Int {
        if (kolkataSignTexId != 0) return kolkataSignTexId
        kolkataSignTexId = createKolkataSignAtlas()
        return kolkataSignTexId
    }

    fun release() {
        val ids = intArrayOf(
            whiteTexId, asphaltTexId, grassTexId,
            sidewalkTexId, softShadowTexId, lightBeamTexId,
            kolkataSignTexId
        )
        GLES20.glDeleteTextures(ids.size, ids, 0)
        whiteTexId = 0
        asphaltTexId = 0
        grassTexId = 0
        sidewalkTexId = 0
        softShadowTexId = 0
        lightBeamTexId = 0
        kolkataSignTexId = 0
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
                val coarse = valueNoiseTileable(u * 6f, v * 6f, 5, 31)
                val medium = valueNoiseTileable(u * 12f, v * 12f, 11, 53)

                // Velvety smooth stylized asphalt with gentle micro-aggregate and soft tonal variation
                var shade = 0.84f + (coarse - 0.5f) * 0.11f + (medium - 0.5f) * 0.08f + (fine - 0.5f) * 0.09f
                if (fine > 0.96f) shade += 0.07f
                if (min(abs(u - 0.25f), seamV) < 0.010f && coarse > 0.54f) {
                    shade -= 0.045f
                }
                bytes[p++] = (shade * 238f).toInt().coerceIn(0, 255).toByte()
                bytes[p++] = (shade * 241f).toInt().coerceIn(0, 255).toByte()
                bytes[p++] = (shade * 250f).toInt().coerceIn(0, 255).toByte()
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
                val patch = valueNoiseTileable(u * 10f, v * 10f, 9, 89)
                val blade = hash2d(x, y, 103)

                // Painterly soft meadow blends with gentle warm sunlight variation
                val luma = 0.86f + (macro - 0.5f) * 0.18f + (patch - 0.5f) * 0.11f + (blade - 0.5f) * 0.06f
                val warmShift = (macro - 0.5f) * 16f
                bytes[p++] = (luma * 228f + warmShift).toInt().coerceIn(0, 255).toByte()
                bytes[p++] = (luma * 248f + warmShift * 0.4f).toInt().coerceIn(0, 255).toByte()
                bytes[p++] = (luma * 204f - warmShift * 0.25f).toInt().coerceIn(0, 255).toByte()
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
            val rowGrout = rowFrac < 0.065f || rowFrac > 0.935f
            val rowBevel = rowFrac < 0.14f
            for (x in 0 until size) {
                val u = x * invSize
                val colVal = u * tiles + xOffset
                val col = colVal.toInt()
                val colFrac = colVal - col

                val grain = hash2d(x, y, 211)
                val tileTint = (hash2d(col and 3, row and 3, 43) - 0.5f) * 0.06f
                val isGrout = rowGrout || colFrac < 0.055f || colFrac > 0.945f
                val isBevel = !isGrout && (rowBevel || colFrac < 0.12f)

                var base = 0.92f + tileTint + (grain - 0.5f) * 0.04f
                if (isGrout) base = 0.72f + (grain - 0.5f) * 0.04f
                else if (isBevel) base += 0.04f

                bytes[p++] = (base * 248f).toInt().coerceIn(0, 255).toByte()
                bytes[p++] = (base * 240f).toInt().coerceIn(0, 255).toByte()
                bytes[p++] = (base * 226f).toInt().coerceIn(0, 255).toByte()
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
                val soft = exp(-d2 * 2.8f)
                val edgeFade = 1f - ((max(abs(nx), ay) - 0.70f) / 0.30f).coerceIn(0f, 1f)
                val alpha = (soft * edgeFade * 255f).toInt().coerceIn(0, 255)
                bytes[p++] = 26
                bytes[p++] = 28
                bytes[p++] = 46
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

    /**
     * Generates a crisp 512x256 (2 cols x 4 rows) atlas of authentic Kolkata street signs,
     * shopfront fascias, and transit signs with Bengali and English lettering.
     */
    private fun createKolkataSignAtlas(): Int {
        val w = 512
        val h = 256
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 4f
        }
        val bnPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            textSize = 23f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val enPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            textSize = 19f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }

        data class SignSpec(
            val col: Int,
            val row: Int,
            val bg: Int,
            val border: Int,
            val textColor: Int,
            val subColor: Int,
            val line1: String,
            val line2: String
        )

        val signs = listOf(
            SignSpec(0, 0, 0xFF155E42.toInt(), 0xFFF2F5F0.toInt(), 0xFFFFFFFF.toInt(), 0xFFE3F4E8.toInt(), "পার্ক স্ট্রিট", "PARK STREET"),
            SignSpec(1, 0, 0xFF164A8A.toInt(), 0xFFF4F6FA.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFE066.toInt(), "এসপ্ল্যানেড", "ESPLANADE"),
            SignSpec(0, 1, 0xFFF3EBDC.toInt(), 0xFF7A2226.toInt(), 0xFF5E161A.toInt(), 0xFF28303B.toInt(), "ভিক্টোরিয়া", "VICTORIA"),
            SignSpec(1, 1, 0xFF0E6939.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFD84D.toInt(), "হাওড়া ব্রিজ", "HOWRAH  ↑"),
            SignSpec(0, 2, 0xFFB54116.toInt(), 0xFFFFC94A.toInt(), 0xFFFFF7D6.toInt(), 0xFFFFD460.toInt(), "চা ও টিফিন", "TEA STALL"),
            SignSpec(1, 2, 0xFF8C1D2E.toInt(), 0xFFFFCA3A.toInt(), 0xFFFFF2B2.toInt(), 0xFFFFFFFF.toInt(), "মিষ্টান্ন", "SWEETS"),
            SignSpec(0, 3, 0xFF1C355E.toInt(), 0xFFE0B45A.toInt(), 0xFFFFE8A3.toInt(), 0xFFE7ECF2.toInt(), "বুক হাউস", "BOOK HOUSE"),
            SignSpec(1, 3, 0xFF145940.toInt(), 0xFFF6C63B.toInt(), 0xFFFFFFFF.toInt(), 0xFFFFDD6B.toInt(), "ট্রাম স্টপ", "TRAM STOP")
        )

        val cellW = w / 2f
        val cellH = h / 4f
        val rect = RectF()
        for (s in signs) {
            val left = s.col * cellW
            val top = s.row * cellH
            bgPaint.color = s.bg
            rect.set(left, top, left + cellW, top + cellH)
            canvas.drawRect(rect, bgPaint)

            borderPaint.color = s.border
            rect.set(left + 5f, top + 5f, left + cellW - 5f, top + cellH - 5f)
            canvas.drawRoundRect(rect, 5f, 5f, borderPaint)

            bnPaint.color = s.textColor
            canvas.drawText(s.line1, left + cellW * 0.5f, top + cellH * 0.45f, bnPaint)

            enPaint.color = s.subColor
            canvas.drawText(s.line2, left + cellW * 0.5f, top + cellH * 0.80f, enPaint)
        }

        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        val id = ids[0]
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR_MIPMAP_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, bmp, 0)
        GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D)
        if (maxAnisotropy > 1f) {
            GLES20.glTexParameterf(GLES20.GL_TEXTURE_2D, GL_TEXTURE_MAX_ANISOTROPY_EXT, maxAnisotropy)
        }
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
        bmp.recycle()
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
