package com.azeitao.vinyuimusic.audio

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Biquad IIR filter supporting low-pass (LPF) and high-pass (HPF) filter types.
 * Based on Robert Bristow-Johnson's Audio EQ Cookbook. Ported from SimpMusic.
 *
 * Used for real-time DJ-style crossfade transitions:
 * - Outgoing track: LPF sweeps cutoff from 20 kHz -> ~200 Hz (treble fades, becomes muffled)
 * - Incoming track: HPF sweeps cutoff from ~2 kHz -> 20 Hz (bass fills in gradually)
 *
 * Two cascaded Butterworth stages → 4th order (24 dB/octave), like a pro DJ mixer.
 * Stereo with independent per-channel state. Thread-safe coefficient updates.
 */
class BiquadFilter {

    enum class FilterType { LOW_PASS, HIGH_PASS }

    /** Normalised coefficients of both cascaded stages (they share one set). */
    private data class Coeffs(
        val b0: Double, val b1: Double, val b2: Double,
        val a1: Double, val a2: Double,
    )

    // Published as ONE immutable object so the audio thread can never observe a
    // half-updated coefficient set: writing b/a fields one by one let it mix, say,
    // the new a1 with the previous b0 → an audible click mid-sweep.
    @Volatile
    private var coeffs = Coeffs(1.0, 0.0, 0.0, 0.0, 0.0)

    // Stage 1 per-channel state
    private var s1_x1L = 0.0; private var s1_x2L = 0.0
    private var s1_y1L = 0.0; private var s1_y2L = 0.0
    private var s1_x1R = 0.0; private var s1_x2R = 0.0
    private var s1_y1R = 0.0; private var s1_y2R = 0.0

    // Stage 2 per-channel state
    private var s2_x1L = 0.0; private var s2_x2L = 0.0
    private var s2_y1L = 0.0; private var s2_y2L = 0.0
    private var s2_x1R = 0.0; private var s2_x2R = 0.0
    private var s2_y1R = 0.0; private var s2_y2R = 0.0

    fun updateCoefficients(
        cutoffHz: Float,
        sampleRate: Int,
        q: Float = BUTTERWORTH_Q,
        type: FilterType,
    ) {
        val clampedCutoff = cutoffHz.coerceIn(20f, (sampleRate / 2f) - 1f)
        val omega = 2.0 * PI * clampedCutoff / sampleRate
        val sinOmega = sin(omega)
        val cosOmega = cos(omega)
        val alpha = sinOmega / (2.0 * q)

        val b0: Double
        val b1: Double
        val b2: Double
        val a1: Double
        val a2: Double
        when (type) {
            FilterType.LOW_PASS -> {
                val v = (1.0 - cosOmega) / 2.0
                b0 = v; b1 = 1.0 - cosOmega; b2 = v
                a1 = -2.0 * cosOmega; a2 = 1.0 - alpha
            }
            FilterType.HIGH_PASS -> {
                val v = (1.0 + cosOmega) / 2.0
                b0 = v; b1 = -(1.0 + cosOmega); b2 = v
                a1 = -2.0 * cosOmega; a2 = 1.0 - alpha
            }
        }

        // Raw b/a normalised by a0 = 1 + alpha, then published in a single write.
        val rawA0 = 1.0 + alpha
        coeffs = Coeffs(b0 / rawA0, b1 / rawA0, b2 / rawA0, a1 / rawA0, a2 / rawA0)
    }

    fun processSampleMono(input: Double): Double {
        val (b0, b1, b2, a1, a2) = coeffs
        val mid = b0 * input + b1 * s1_x1L + b2 * s1_x2L - a1 * s1_y1L - a2 * s1_y2L
        s1_x2L = s1_x1L; s1_x1L = input
        s1_y2L = s1_y1L; s1_y1L = mid

        val output = b0 * mid + b1 * s2_x1L + b2 * s2_x2L - a1 * s2_y1L - a2 * s2_y2L
        s2_x2L = s2_x1L; s2_x1L = mid
        s2_y2L = s2_y1L; s2_y1L = output
        return output
    }

    fun processStereo(inputLeft: Double, inputRight: Double): Pair<Double, Double> {
        val (b0, b1, b2, a1, a2) = coeffs
        val midL = b0 * inputLeft + b1 * s1_x1L + b2 * s1_x2L - a1 * s1_y1L - a2 * s1_y2L
        s1_x2L = s1_x1L; s1_x1L = inputLeft
        s1_y2L = s1_y1L; s1_y1L = midL
        val outL = b0 * midL + b1 * s2_x1L + b2 * s2_x2L - a1 * s2_y1L - a2 * s2_y2L
        s2_x2L = s2_x1L; s2_x1L = midL
        s2_y2L = s2_y1L; s2_y1L = outL

        val midR = b0 * inputRight + b1 * s1_x1R + b2 * s1_x2R - a1 * s1_y1R - a2 * s1_y2R
        s1_x2R = s1_x1R; s1_x1R = inputRight
        s1_y2R = s1_y1R; s1_y1R = midR
        val outR = b0 * midR + b1 * s2_x1R + b2 * s2_x2R - a1 * s2_y1R - a2 * s2_y2R
        s2_x2R = s2_x1R; s2_x1R = midR
        s2_y2R = s2_y1R; s2_y1R = outR
        return outL to outR
    }

    fun reset() {
        s1_x1L = 0.0; s1_x2L = 0.0; s1_y1L = 0.0; s1_y2L = 0.0
        s1_x1R = 0.0; s1_x2R = 0.0; s1_y1R = 0.0; s1_y2R = 0.0
        s2_x1L = 0.0; s2_x2L = 0.0; s2_y1L = 0.0; s2_y2L = 0.0
        s2_x1R = 0.0; s2_x2R = 0.0; s2_y1R = 0.0; s2_y2R = 0.0
    }

    companion object {
        /** Butterworth Q factor: maximally flat passband, no resonance at cutoff. */
        const val BUTTERWORTH_Q = 0.707f
    }
}