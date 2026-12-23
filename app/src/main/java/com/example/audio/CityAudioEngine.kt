package com.example.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.example.traffic.AudioSettings
import com.example.traffic.TrafficAudioCue
import com.example.world.GameMapId
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/**
 * Lightweight procedural urban & engine audio synthesizer using a single streaming AudioTrack.
 * Produces:
 * - Smooth, non-fatiguing Breeze S4 engine purr tracking speed & throttle
 * - Soft distant Kolkata street breeze/ambience (only on Kolkata map)
 * - Rate-limited atmospheric Kolkata cues (Ambassador double-pip, auto horn, tram "clang-clang!" bell)
 *
 * Safely no-ops on headless / Robolectric environments and respects Pause / Mute / independent volume controls.
 */
class CityAudioEngine {

    private data class SnapshotState(
        val isPlaying: Boolean = false,
        val isKolkata: Boolean = false,
        val speedNorm: Float = 0f,
        val throttle: Boolean = false,
        val settings: AudioSettings = AudioSettings()
    )

    private val stateRef = AtomicReference(SnapshotState())
    private val running = AtomicBoolean(false)
    private val released = AtomicBoolean(false)

    @Volatile
    private var pendingCue: TrafficAudioCue? = null

    private var workerThread: Thread? = null
    private var audioTrack: AudioTrack? = null

    fun updateState(
        isPlaying: Boolean,
        activeMap: GameMapId,
        speedKmh: Int,
        throttle: Boolean,
        settings: AudioSettings
    ) {
        if (released.get()) return
        stateRef.set(
            SnapshotState(
                isPlaying = isPlaying,
                isKolkata = activeMap == GameMapId.KOLKATA,
                speedNorm = (speedKmh / 120f).coerceIn(0f, 1.1f),
                throttle = throttle,
                settings = settings
            )
        )
        if (!settings.muted && isPlaying && !running.get()) {
            ensureStarted()
        }
    }

    fun triggerCue(cue: TrafficAudioCue?) {
        if (cue == null || released.get()) return
        val s = stateRef.get()
        if (!s.isPlaying || !s.isKolkata || s.settings.muted) return
        if (pendingCue == null) {
            pendingCue = cue
        }
    }

    fun onPause() {
        val cur = stateRef.get()
        stateRef.set(cur.copy(isPlaying = false))
    }

    fun release() {
        if (released.getAndSet(true)) return
        running.set(false)
        try {
            workerThread?.join(150L)
        } catch (_: InterruptedException) {
        }
        workerThread = null
        runCatching {
            audioTrack?.pause()
            audioTrack?.flush()
            audioTrack?.release()
        }
        audioTrack = null
    }

    private fun ensureStarted() {
        if (released.get() || running.get()) return
        synchronized(this) {
            if (released.get() || running.get()) return
            val minBuf = runCatching {
                AudioTrack.getMinBufferSize(
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                )
            }.getOrDefault(-1)
            if (minBuf <= 0) return

            val bufSize = maxOf(minBuf, CHUNK_SAMPLES * 4)
            val track = runCatching {
                AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_GAME)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(bufSize)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
            }.getOrNull() ?: return

            if (track.state != AudioTrack.STATE_INITIALIZED) {
                runCatching { track.release() }
                return
            }

            audioTrack = track
            running.set(true)
            runCatching { track.play() }

            workerThread = Thread({
                renderLoop(track)
            }, "CityDriveAudio").apply {
                isDaemon = true
                priority = Thread.NORM_PRIORITY
                start()
            }
        }
    }

    private fun renderLoop(track: AudioTrack) {
        val pcm = ShortArray(CHUNK_SAMPLES)
        var engPhase1 = 0.0
        var engPhase2 = 0.0
        var ambLfoPhase = 0.0
        var smoothSpeed = 0f
        var smoothThrottle = 0f
        var smoothMaster = 0f
        var noiseState = 0x12345678
        var lpAmb = 0f

        var activeCue: TrafficAudioCue? = null
        var cueTime = 0f
        var cuePhase1 = 0.0
        var cuePhase2 = 0.0

        val twoPi = 2.0 * PI
        val dtSample = 1.0 / SAMPLE_RATE

        while (running.get() && !released.get()) {
            val s = stateRef.get()
            val targetMaster = if (!s.isPlaying || s.settings.muted) 0f else s.settings.masterVolume.coerceIn(0f, 1f)

            if (targetMaster <= 0.002f && smoothMaster <= 0.002f) {
                // Sleep lightly when paused/muted so zero CPU is wasted
                try {
                    Thread.sleep(60L)
                } catch (_: InterruptedException) {
                    break
                }
                continue
            }

            val incomingCue = pendingCue
            if (incomingCue != null && activeCue == null) {
                pendingCue = null
                activeCue = incomingCue
                cueTime = 0f
                cuePhase1 = 0.0
                cuePhase2 = 0.0
            } else if (incomingCue != null) {
                pendingCue = null
            }

            val engVol = s.settings.engineVolume.coerceIn(0f, 1f)
            val ambVol = if (s.isKolkata) s.settings.ambienceVolume.coerceIn(0f, 1f) else 0f

            for (i in pcm.indices) {
                smoothMaster += (targetMaster - smoothMaster) * 0.004f
                smoothSpeed += (s.speedNorm - smoothSpeed) * 0.003f
                val throtTarget = if (s.throttle) 1f else 0f
                smoothThrottle += (throtTarget - smoothThrottle) * 0.006f

                // 1. Soft warm 4-cylinder Breeze S4 purr (fundamental + mellow octave harmonic)
                val baseFreq = 46.0 + smoothSpeed * 74.0 + smoothThrottle * 14.0
                engPhase1 += twoPi * baseFreq * dtSample
                engPhase2 += twoPi * (baseFreq * 2.0) * dtSample
                if (engPhase1 > twoPi) engPhase1 -= twoPi
                if (engPhase2 > twoPi) engPhase2 -= twoPi
                val engRaw = (sin(engPhase1) * 0.68 + sin(engPhase2) * 0.24 + sin(engPhase1 * 1.5) * 0.08).toFloat()
                val engGain = (0.045f + smoothSpeed * 0.065f + smoothThrottle * 0.035f) * engVol
                var mix = engRaw * engGain

                // 2. Soft distant Kolkata urban air & road hum
                if (ambVol > 0.005f) {
                    noiseState = noiseState xor (noiseState shl 13)
                    noiseState = noiseState xor (noiseState ushr 17)
                    noiseState = noiseState xor (noiseState shl 5)
                    val white = ((noiseState and 0xFFFF) / 32768f) - 1f
                    lpAmb += (white - lpAmb) * 0.035f
                    ambLfoPhase += twoPi * 0.18 * dtSample
                    if (ambLfoPhase > twoPi) ambLfoPhase -= twoPi
                    val swell = 0.75f + 0.25f * sin(ambLfoPhase).toFloat()
                    mix += lpAmb * 0.075f * swell * ambVol
                }

                // 3. Atmospheric city cues (Ambassador double-pip, auto horn, tram bell)
                val cue = activeCue
                if (cue != null && ambVol > 0.005f) {
                    cueTime += dtSample.toFloat()
                    val cueSample = when (cue) {
                        TrafficAudioCue.CAR_HORN -> {
                            cuePhase1 += twoPi * 415.0 * dtSample
                            cuePhase2 += twoPi * 523.0 * dtSample
                            val env = when {
                                cueTime < 0.09f -> 1f
                                cueTime < 0.16f -> 0f
                                cueTime < 0.28f -> 0.9f
                                else -> -1f
                            }
                            if (env < 0f) {
                                activeCue = null
                                0f
                            } else {
                                ((sin(cuePhase1) * 0.55 + sin(cuePhase2) * 0.45).toFloat() * env * 0.075f)
                            }
                        }
                        TrafficAudioCue.AUTO_HORN -> {
                            cuePhase1 += twoPi * 590.0 * dtSample
                            if (cueTime > 0.18f) {
                                activeCue = null
                                0f
                            } else {
                                (sin(cuePhase1).toFloat() * 0.055f)
                            }
                        }
                        TrafficAudioCue.TRAM_BELL -> {
                            cuePhase1 += twoPi * 880.0 * dtSample
                            cuePhase2 += twoPi * 1318.0 * dtSample
                            val hit1 = if (cueTime < 0.35f) exp(-cueTime * 9.0f) else 0f
                            val hit2 = if (cueTime in 0.26f..0.75f) exp(-(cueTime - 0.26f) * 8.5f) else 0f
                            if (cueTime > 0.78f) {
                                activeCue = null
                                0f
                            } else {
                                val metallic = (sin(cuePhase1) * 0.65 + sin(cuePhase2) * 0.35).toFloat()
                                metallic * (hit1 + hit2) * 0.085f
                            }
                        }
                    }
                    mix += cueSample * ambVol
                }

                val out = (mix * smoothMaster).coerceIn(-0.92f, 0.92f)
                pcm[i] = (out * 32767f).toInt().toShort()
            }

            val written = runCatching {
                track.write(pcm, 0, pcm.size)
            }.getOrDefault(-1)
            if (written < 0) break
        }
    }

    private companion object {
        const val SAMPLE_RATE = 22_050
        const val CHUNK_SAMPLES = 512
    }
}
