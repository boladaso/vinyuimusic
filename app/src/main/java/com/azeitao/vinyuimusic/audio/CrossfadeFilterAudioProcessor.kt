package com.azeitao.vinyuimusic.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Media3 [AudioProcessor] applying a real-time Biquad low-pass / high-pass filter to the
 * audio stream, for DJ-style crossfade transitions. Ported from SimpMusic.
 *
 * - [enabled], [cutoffFrequencyHz] and [filterType] are runtime-mutable (thread-safe).
 * - When [enabled] is false the audio passes through unmodified (near-zero overhead).
 * - Coefficient recalculation is lazy: only when cutoff or filter type changes.
 * - Supports PCM 16-bit (mono and stereo).
 */
@UnstableApi
class CrossfadeFilterAudioProcessor : BaseAudioProcessor() {

    @Volatile
    var enabled: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                if (!value) filter.reset()
            }
        }

    @Volatile
    var cutoffFrequencyHz: Float = 20000f
        set(value) {
            if (field != value) {
                field = value
                coefficientsDirty = true
            }
        }

    @Volatile
    var filterType: BiquadFilter.FilterType = BiquadFilter.FilterType.LOW_PASS
        set(value) {
            if (field != value) {
                field = value
                coefficientsDirty = true
            }
        }

    private val filter = BiquadFilter()

    @Volatile
    private var coefficientsDirty = true

    private var sampleRate = 0
    private var channelCount = 0

    // Bytes that did not fill a whole frame (an odd count for mono, 1-3 for stereo)
    // are parked here and prepended to the next buffer. Dropping them used to shift
    // every later sample by one, de-interleaving L/R for the rest of the stream.
    private var leftover: ByteArray? = null

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT) {
            return AudioProcessor.AudioFormat.NOT_SET
        }
        sampleRate = inputAudioFormat.sampleRate
        channelCount = inputAudioFormat.channelCount
        coefficientsDirty = true
        return inputAudioFormat
    }

    // NOTE: do NOT override isActive() to true — onConfigure returns NOT_SET for
    // non-16-bit input (e.g. 24-bit hi-res FLAC), and claiming to be active with an
    // unset format broke the audio pipeline: lossless downloads played silently.
    // BaseAudioProcessor's isActive() correctly deactivates us so such streams
    // bypass the filter and reach the sink untouched.

    override fun queueInput(inputBuffer: ByteBuffer) {
        val carried = leftover
        val remaining = inputBuffer.remaining()
        if (carried == null && remaining == 0) return

        if (!enabled || sampleRate == 0) {
            // Pass-through: emit the parked fragment first, then the new bytes.
            leftover = null
            val size = (carried?.size ?: 0) + remaining
            if (size == 0) return
            val output = replaceOutputBuffer(size)
            if (carried != null) output.put(carried)
            copyBuffer(inputBuffer, output, remaining)
            output.flip()
            return
        }

        if (coefficientsDirty) {
            filter.updateCoefficients(
                cutoffHz = cutoffFrequencyHz,
                sampleRate = sampleRate,
                type = filterType,
            )
            coefficientsDirty = false
        }

        if (carried == null) {
            // Fast path (no fragment parked): process in place, as before.
            val output = replaceOutputBuffer(remaining)
            inputBuffer.order(ByteOrder.nativeOrder())
            when (channelCount) {
                1 -> processMonoBlock(inputBuffer, output)
                2 -> processStereoBlock(inputBuffer, output)
                else -> copyBuffer(inputBuffer, output, remaining)
            }
            parkUnprocessed(inputBuffer)
            output.flip()
            return
        }

        // A fragment from the previous buffer is pending: merge it with the new
        // bytes so frame alignment is restored before filtering.
        leftover = null
        val merged = ByteArray(carried.size + remaining)
        carried.copyInto(merged)
        inputBuffer.get(merged, carried.size, remaining)
        val output = replaceOutputBuffer(merged.size)
        val work = ByteBuffer.wrap(merged).order(ByteOrder.nativeOrder())
        when (channelCount) {
            1 -> processMonoBlock(work, output)
            2 -> processStereoBlock(work, output)
            else -> output.put(merged)
        }
        parkUnprocessed(work)
        output.flip()
    }

    /** Keep whatever didn't fill a whole frame for the next call. */
    private fun parkUnprocessed(buffer: ByteBuffer) {
        val rest = buffer.remaining()
        leftover = if (rest > 0) ByteArray(rest).also { buffer.get(it) } else null
    }

    private fun copyBuffer(src: ByteBuffer, dst: ByteBuffer, size: Int) {
        if (src === dst) {
            dst.position(0)
            dst.limit(size)
            return
        }
        val pos = src.position()
        for (i in 0 until size) {
            dst.put(src.get(pos + i))
        }
        src.position(pos + size)
    }

    private fun processMonoBlock(input: ByteBuffer, output: ByteBuffer) {
        while (input.remaining() >= 2) {
            val sample = input.short.toDouble() / Short.MAX_VALUE
            val filtered = filter.processSampleMono(sample)
            output.putShort((filtered.coerceIn(-1.0, 1.0) * Short.MAX_VALUE).toInt().toShort())
        }
    }

    private fun processStereoBlock(input: ByteBuffer, output: ByteBuffer) {
        while (input.remaining() >= 4) {
            val left = input.short.toDouble() / Short.MAX_VALUE
            val right = input.short.toDouble() / Short.MAX_VALUE
            val (filteredL, filteredR) = filter.processStereo(left, right)
            output.putShort((filteredL.coerceIn(-1.0, 1.0) * Short.MAX_VALUE).toInt().toShort())
            output.putShort((filteredR.coerceIn(-1.0, 1.0) * Short.MAX_VALUE).toInt().toShort())
        }
    }

    override fun onFlush() {
        super.onFlush()
        leftover = null
        filter.reset()
    }

    override fun onReset() {
        super.onReset()
        leftover = null
        enabled = false
        cutoffFrequencyHz = 20000f
        filterType = BiquadFilter.FilterType.LOW_PASS
        filter.reset()
    }
}
