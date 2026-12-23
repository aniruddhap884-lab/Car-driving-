package com.example.character

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Computes zero-allocation articulated limb angles and foot-ground contact height offsets
 * for both the playable character and near Kolkata NPC pedestrians.
 *
 * Angle convention in character local space (facing -Z):
 * - Positive rotation around X (+pitchDeg) swings the limb FORWARD (-Z).
 * - Negative rotation around X (-pitchDeg) swings the limb BACKWARD (+Z) or bends knee back.
 */
class HumanPoseScratch {
    var rootDropY: Float = 0f
    var torsoPitchDeg: Float = 0f
    var torsoYawTwistDeg: Float = 0f
    var leftHipDeg: Float = 0f
    var leftKneeDeg: Float = 0f
    var rightHipDeg: Float = 0f
    var rightKneeDeg: Float = 0f
    var leftShoulderDeg: Float = 0f
    var leftElbowDeg: Float = 0f
    var rightShoulderDeg: Float = 0f
    var rightElbowDeg: Float = 0f
    var leftArmRollDeg: Float = 4f
    var rightArmRollDeg: Float = -4f
}

object HumanAnimator {

    private const val L_THIGH = 0.41f
    private const val L_SHIN = 0.45f

    /**
     * Populates [out] based on normalized speed [moveRatio] (0 = idle, ~0.5 = walk, ~1.0 = run),
     * [stridePhaseRad] synced to actual horizontal distance traveled, [isGrounded], and [verticalVel].
     */
    fun evaluatePose(
        moveRatio: Float,
        stridePhaseRad: Float,
        idleTimeSec: Float,
        isGrounded: Boolean,
        verticalVel: Float,
        turnLeanDeg: Float,
        out: HumanPoseScratch
    ) {
        if (!isGrounded) {
            // Natural athletic jump / mid-air pose
            val rising = (verticalVel / 5f).coerceIn(-1f, 1f)
            out.rootDropY = -0.05f
            out.torsoPitchDeg = 8f - rising * 4f
            out.torsoYawTwistDeg = 0f
            out.leftHipDeg = 28f + rising * 10f
            out.leftKneeDeg = -46f
            out.rightHipDeg = -14f + rising * 8f
            out.rightKneeDeg = -28f
            out.leftShoulderDeg = -18f + rising * 24f
            out.leftElbowDeg = 28f
            out.rightShoulderDeg = 22f + rising * 24f
            out.rightElbowDeg = 32f
            out.leftArmRollDeg = 12f
            out.rightArmRollDeg = -12f
            return
        }

        val m = moveRatio.coerceIn(0f, 1.15f)
        if (m < 0.04f) {
            // Relaxed living idle breathing & micro-weight shift
            val breath = sin(idleTimeSec * 2.1f)
            out.rootDropY = 0f
            out.torsoPitchDeg = breath * 0.8f
            out.torsoYawTwistDeg = sin(idleTimeSec * 0.9f) * 1.8f
            out.leftHipDeg = 0f
            out.leftKneeDeg = 0f
            out.rightHipDeg = 0f
            out.rightKneeDeg = 0f
            out.leftShoulderDeg = breath * 1.6f
            out.leftElbowDeg = 7f
            out.rightShoulderDeg = -breath * 1.6f
            out.rightElbowDeg = 7f
            out.leftArmRollDeg = 4.5f
            out.rightArmRollDeg = -4.5f
            return
        }

        val s = sin(stridePhaseRad)
        val c = cos(stridePhaseRad)
        val runWeight = ((m - 0.48f) / 0.52f).coerceIn(0f, 1f)
        val ampGain = kotlin.math.sqrt(m.coerceAtMost(1f))

        // Stride amplitude scales smoothly from natural brisk walk (~22 deg) to energetic run (~46 deg)
        val hipAmp = (30f + 16f * runWeight) * ampGain
        val leftHip = s * hipAmp
        val rightHip = -s * hipAmp

        // Knee bends cleanly during swing recovery (when swinging forward/passing center)
        val leftSwingLift = max(0f, -c)
        val rightSwingLift = max(0f, c)
        val kneeAmp = 36f + 26f * runWeight
        val leftKnee = -((leftSwingLift * kneeAmp) + (if (s < 0f) abs(s) * 10f * runWeight else 0f)) * ampGain
        val rightKnee = -((rightSwingLift * kneeAmp) + (if (s > 0f) abs(s) * 10f * runWeight else 0f)) * ampGain

        out.leftHipDeg = leftHip
        out.leftKneeDeg = leftKnee
        out.rightHipDeg = rightHip
        out.rightKneeDeg = rightKnee

        // Opposite arm counter-swing + natural forward elbow flexion
        val armAmp = (24f + 24f * runWeight) * ampGain
        out.leftShoulderDeg = -s * armAmp
        out.rightShoulderDeg = s * armAmp
        val baseElbow = 12f + 46f * runWeight
        out.leftElbowDeg = baseElbow + max(0f, -s) * (10f + 16f * runWeight)
        out.rightElbowDeg = baseElbow + max(0f, s) * (10f + 16f * runWeight)
        out.leftArmRollDeg = 4.5f + 3f * runWeight
        out.rightArmRollDeg = -4.5f - 3f * runWeight

        // Torso subtle forward lean + counter-twist matching hip swing
        out.torsoPitchDeg = (4f + 10f * runWeight) * ampGain
        out.torsoYawTwistDeg = -s * (3.5f + 4.5f * runWeight) * ampGain + turnLeanDeg * 0.25f

        // Compute exact lowest heel/foot height of both legs so the planted foot touches y = 0 cleanly without sinking/floating!
        val leftFootH = footOffsetBelowHip(leftHip, leftKnee)
        val rightFootH = footOffsetBelowHip(rightHip, rightKnee)
        val lowestReach = max(leftFootH, rightFootH)
        val standingReach = L_THIGH + L_SHIN
        out.rootDropY = (lowestReach - standingReach).coerceIn(-0.08f, 0.02f)
    }

    private fun footOffsetBelowHip(hipDeg: Float, kneeDeg: Float): Float {
        val hRad = hipDeg * (PI.toFloat() / 180f)
        val kRad = (hipDeg + kneeDeg) * (PI.toFloat() / 180f)
        return L_THIGH * cos(hRad) + L_SHIN * cos(kRad)
    }
}
