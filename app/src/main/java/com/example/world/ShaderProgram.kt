package com.example.world

import android.opengl.GLES20

/**
 * Enhanced OpenGL ES 2.0 lit shader (GLSL ES 1.00 strictly compatible):
 * - UV-mapped procedural texture sampling blended cleanly with vertex colors
 * - Baked vertex Ambient Occlusion (aAo)
 * - Hemisphere sky/ground ambient + warm directional sunlight
 * - Lightweight Blinn-Phong specular shine & clearcoat Fresnel rim reflection (for glossy car paint!)
 * - Atmospheric golden horizon fog with subtle forward sun scattering
 * - Zero heavy bloom or multi-pass post-processing
 */
class LitShaderProgram {
    var programId: Int = 0
        private set

    var uMvpMatrix: Int = 0
        private set
    var uModelMatrix: Int = 0
        private set
    var uLightDir: Int = 0
        private set
    var uCameraPos: Int = 0
        private set
    var uFogColor: Int = 0
        private set
    var uFogSunColor: Int = 0
        private set
    var uFogStart: Int = 0
        private set
    var uFogEnd: Int = 0
        private set
    var uColorTint: Int = 0
        private set
    var uEmissiveBoost: Int = 0
        private set
    var uSpecStrength: Int = 0
        private set
    var uShininess: Int = 0
        private set
    var uFresnelStrength: Int = 0
        private set
    var uTexture: Int = 0
        private set
    var uAlpha: Int = 0
        private set
    var uWindTime: Int = 0
        private set
    var uWindStrength: Int = 0
        private set

    var aPosition: Int = 0
        private set
    var aNormal: Int = 0
        private set
    var aColor: Int = 0
        private set
    var aUv: Int = 0
        private set
    var aAo: Int = 0
        private set

    fun compile() {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, VERTEX_SHADER)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, FRAGMENT_SHADER)
        programId = GLES20.glCreateProgram()
        GLES20.glAttachShader(programId, vs)
        GLES20.glAttachShader(programId, fs)
        GLES20.glLinkProgram(programId)

        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)

        uMvpMatrix = GLES20.glGetUniformLocation(programId, "uMvpMatrix")
        uModelMatrix = GLES20.glGetUniformLocation(programId, "uModelMatrix")
        uLightDir = GLES20.glGetUniformLocation(programId, "uLightDir")
        uCameraPos = GLES20.glGetUniformLocation(programId, "uCameraPos")
        uFogColor = GLES20.glGetUniformLocation(programId, "uFogColor")
        uFogSunColor = GLES20.glGetUniformLocation(programId, "uFogSunColor")
        uFogStart = GLES20.glGetUniformLocation(programId, "uFogStart")
        uFogEnd = GLES20.glGetUniformLocation(programId, "uFogEnd")
        uColorTint = GLES20.glGetUniformLocation(programId, "uColorTint")
        uEmissiveBoost = GLES20.glGetUniformLocation(programId, "uEmissiveBoost")
        uSpecStrength = GLES20.glGetUniformLocation(programId, "uSpecStrength")
        uShininess = GLES20.glGetUniformLocation(programId, "uShininess")
        uFresnelStrength = GLES20.glGetUniformLocation(programId, "uFresnelStrength")
        uTexture = GLES20.glGetUniformLocation(programId, "uTexture")
        uAlpha = GLES20.glGetUniformLocation(programId, "uAlpha")
        uWindTime = GLES20.glGetUniformLocation(programId, "uWindTime")
        uWindStrength = GLES20.glGetUniformLocation(programId, "uWindStrength")

        aPosition = GLES20.glGetAttribLocation(programId, "aPosition")
        aNormal = GLES20.glGetAttribLocation(programId, "aNormal")
        aColor = GLES20.glGetAttribLocation(programId, "aColor")
        aUv = GLES20.glGetAttribLocation(programId, "aUv")
        aAo = GLES20.glGetAttribLocation(programId, "aAo")
    }

    fun use() {
        GLES20.glUseProgram(programId)
    }

    fun release() {
        if (programId != 0) {
            GLES20.glDeleteProgram(programId)
            programId = 0
        }
    }

    private fun compileShader(type: Int, source: String): Int {
        val id = GLES20.glCreateShader(type)
        GLES20.glShaderSource(id, source)
        GLES20.glCompileShader(id)
        val status = IntArray(1)
        GLES20.glGetShaderiv(id, GLES20.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            val msg = GLES20.glGetShaderInfoLog(id)
            GLES20.glDeleteShader(id)
            throw RuntimeException("Shader compile error: $msg")
        }
        return id
    }

    private companion object {
        const val VERTEX_SHADER = """
            uniform mat4 uMvpMatrix;
            uniform mat4 uModelMatrix;
            uniform float uWindTime;
            uniform float uWindStrength;
            attribute vec3 aPosition;
            attribute vec3 aNormal;
            attribute vec3 aColor;
            attribute vec2 aUv;
            attribute float aAo;
            varying vec3 vNormal;
            varying vec3 vColor;
            varying vec3 vWorldPos;
            varying vec2 vUv;
            varying float vAo;
            varying float vDist;
            void main() {
                vec3 pos = aPosition;
                if (uWindStrength > 0.001 && pos.y > 2.6 && aColor.g > aColor.b * 1.45 && aColor.g > aColor.r * 1.05) {
                    float sway = clamp((pos.y - 2.6) * 0.032, 0.0, 0.16) * uWindStrength;
                    float phase = uWindTime * 1.55 + pos.x * 0.19 + pos.z * 0.17;
                    pos.x += sin(phase) * sway;
                    pos.z += cos(phase * 0.85) * sway * 0.72;
                }
                vec4 worldPos = uModelMatrix * vec4(pos, 1.0);
                vWorldPos = worldPos.xyz;
                gl_Position = uMvpMatrix * vec4(pos, 1.0);
                vNormal = normalize((uModelMatrix * vec4(aNormal, 0.0)).xyz);
                vColor = aColor;
                vUv = aUv;
                vAo = aAo;
                vDist = gl_Position.w;
            }
        """

        const val FRAGMENT_SHADER = """
            precision mediump float;
            uniform vec3 uLightDir;
            uniform vec3 uCameraPos;
            uniform vec3 uFogColor;
            uniform vec3 uFogSunColor;
            uniform float uFogStart;
            uniform float uFogEnd;
            uniform vec3 uColorTint;
            uniform float uEmissiveBoost;
            uniform float uSpecStrength;
            uniform float uShininess;
            uniform float uFresnelStrength;
            uniform float uAlpha;
            uniform sampler2D uTexture;
            varying vec3 vNormal;
            varying vec3 vColor;
            varying vec3 vWorldPos;
            varying vec2 vUv;
            varying float vAo;
            varying float vDist;
            void main() {
                vec3 n = normalize(vNormal);
                vec3 l = normalize(uLightDir);
                vec3 v = normalize(uCameraPos - vWorldPos);

                float ndl = max(dot(n, l), 0.0);
                // Soft Half-Lambert wrap diffuse gives rounded trees, buildings & fenders velvety film shading
                float wrapDiff = dot(n, l) * 0.5 + 0.5;
                float softSun = pow(clamp(wrapDiff, 0.0001, 1.0), 1.35);
                // Warm sunset-peach bounce from below + gentle pastel sky blue ambient from above
                float hemi = clamp(n.y * 0.5 + 0.5, 0.0, 1.0);
                vec3 ambient = mix(vec3(0.45, 0.39, 0.37), vec3(0.66, 0.77, 0.92), hemi) * vAo;
                vec3 sun = vec3(1.0, 0.91, 0.76) * (0.48 * ndl + 0.36 * softSun) * (0.48 + 0.52 * vAo);
                // Subtle warm golden-hour rim lift along silhouettes
                float rim = pow(max(1.0 - max(dot(n, v), 0.0), 0.0001), 2.6) * clamp(dot(-l, v) * 0.5 + 0.5, 0.0, 1.0);
                vec3 rimGlow = vec3(0.98, 0.80, 0.62) * rim * 0.14 * vAo;

                // Textured albedo modulated by pastel-balanced vertex color
                vec3 texSample = texture2D(uTexture, vUv).rgb;
                vec3 baseColor = vColor * texSample * uColorTint;

                // Smooth stylized specular highlight & soft clearcoat Fresnel sky/sunset reflection
                float specTerm = 0.0;
                vec3 fresnelColor = vec3(0.0);
                if (uSpecStrength > 0.001) {
                    vec3 h = normalize(l + v);
                    float ndh = max(dot(n, h), 0.0001);
                    specTerm = pow(ndh, uShininess) * uSpecStrength * (0.30 + 0.70 * softSun);
                }
                if (uFresnelStrength > 0.001) {
                    float f = pow(max(1.0 - max(dot(n, v), 0.0), 0.0001), 2.8);
                    vec3 skyRefl = mix(vec3(0.98, 0.82, 0.68), vec3(0.74, 0.89, 1.0), hemi);
                    fresnelColor = skyRefl * f * uFresnelStrength;
                }

                vec3 lit = baseColor * (ambient + sun + uEmissiveBoost) + rimGlow + vec3(1.0, 0.95, 0.86) * specTerm + fresnelColor;

                // Warm sunset atmospheric horizon mist with forward sun glow
                float sunScatter = pow(max(dot(-v, l), 0.0001), 3.6) * 0.62;
                vec3 fogMix = mix(uFogColor, uFogSunColor, sunScatter);
                float fogFactor = clamp((vDist - uFogStart) / max(1.0, uFogEnd - uFogStart), 0.0, 1.0);
                vec3 finalColor = mix(lit, fogMix, fogFactor);
                gl_FragColor = vec4(finalColor, uAlpha);
            }
        """
    }
}

/**
 * Lightweight textured/alpha shader for sky dome gradient, feathered soft shadows,
 * and subtle headlight glow beams.
 */
class SkyShadowShaderProgram {
    var programId: Int = 0
        private set
    var uMvpMatrix: Int = 0
        private set
    var uAlpha: Int = 0
        private set
    var uTexture: Int = 0
        private set
    var uUseTexture: Int = 0
        private set
    var aPosition: Int = 0
        private set
    var aNormal: Int = 0
        private set
    var aColor: Int = 0
        private set
    var aUv: Int = 0
        private set

    fun compile() {
        val vs = compileShader(GLES20.GL_VERTEX_SHADER, VERTEX_SHADER)
        val fs = compileShader(GLES20.GL_FRAGMENT_SHADER, FRAGMENT_SHADER)
        programId = GLES20.glCreateProgram()
        GLES20.glAttachShader(programId, vs)
        GLES20.glAttachShader(programId, fs)
        GLES20.glLinkProgram(programId)
        GLES20.glDeleteShader(vs)
        GLES20.glDeleteShader(fs)

        uMvpMatrix = GLES20.glGetUniformLocation(programId, "uMvpMatrix")
        uAlpha = GLES20.glGetUniformLocation(programId, "uAlpha")
        uTexture = GLES20.glGetUniformLocation(programId, "uTexture")
        uUseTexture = GLES20.glGetUniformLocation(programId, "uUseTexture")
        aPosition = GLES20.glGetAttribLocation(programId, "aPosition")
        aNormal = GLES20.glGetAttribLocation(programId, "aNormal")
        aColor = GLES20.glGetAttribLocation(programId, "aColor")
        aUv = GLES20.glGetAttribLocation(programId, "aUv")
    }

    fun use() {
        GLES20.glUseProgram(programId)
    }

    fun release() {
        if (programId != 0) {
            GLES20.glDeleteProgram(programId)
            programId = 0
        }
    }

    private fun compileShader(type: Int, source: String): Int {
        val id = GLES20.glCreateShader(type)
        GLES20.glShaderSource(id, source)
        GLES20.glCompileShader(id)
        val status = IntArray(1)
        GLES20.glGetShaderiv(id, GLES20.GL_COMPILE_STATUS, status, 0)
        if (status[0] == 0) {
            val msg = GLES20.glGetShaderInfoLog(id)
            GLES20.glDeleteShader(id)
            throw RuntimeException("Unlit shader compile error: $msg")
        }
        return id
    }

    private companion object {
        const val VERTEX_SHADER = """
            uniform mat4 uMvpMatrix;
            attribute vec3 aPosition;
            attribute vec3 aNormal;
            attribute vec3 aColor;
            attribute vec2 aUv;
            varying vec3 vColor;
            varying vec2 vUv;
            void main() {
                gl_Position = uMvpMatrix * vec4(aPosition, 1.0);
                vColor = aColor;
                vUv = aUv;
            }
        """

        const val FRAGMENT_SHADER = """
            precision mediump float;
            uniform float uAlpha;
            uniform float uUseTexture;
            uniform sampler2D uTexture;
            varying vec3 vColor;
            varying vec2 vUv;
            void main() {
                if (uUseTexture > 0.5) {
                    vec4 t = texture2D(uTexture, vUv);
                    gl_FragColor = vec4(t.rgb * vColor, t.a * uAlpha);
                } else {
                    gl_FragColor = vec4(vColor, uAlpha);
                }
            }
        """
    }
}
