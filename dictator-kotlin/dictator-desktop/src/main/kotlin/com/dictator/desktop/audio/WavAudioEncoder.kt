package com.dictator.desktop.audio

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * 16-bit Mono PCM WAV encoder for 16kHz voice pipeline.
 * Compatible with Aidos Engine speech-to-text / Whisper endpoints.
 */
object WavAudioEncoder {
    const val SAMPLE_RATE_16K = 16_000
    const val CHANNELS_MONO = 1
    const val BITS_PER_SAMPLE_16 = 16

    /**
     * Encodes 16-bit short PCM samples into a standard 44-byte header WAV byte array.
     */
    fun encode(pcm: ShortArray, sampleRate: Int = SAMPLE_RATE_16K): ByteArray {
        val dataSize = pcm.size * 2
        val totalSize = 44 + dataSize
        val buffer = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)

        // RIFF header
        buffer.put('R'.code.toByte())
        buffer.put('I'.code.toByte())
        buffer.put('F'.code.toByte())
        buffer.put('F'.code.toByte())
        buffer.putInt(36 + dataSize) // File size - 8
        buffer.put('W'.code.toByte())
        buffer.put('A'.code.toByte())
        buffer.put('V'.code.toByte())
        buffer.put('E'.code.toByte())

        // "fmt " chunk
        buffer.put('f'.code.toByte())
        buffer.put('m'.code.toByte())
        buffer.put('t'.code.toByte())
        buffer.put(' '.code.toByte())
        buffer.putInt(16) // Subchunk1Size for PCM
        buffer.putShort(1.toShort()) // AudioFormat: 1 = PCM
        buffer.putShort(CHANNELS_MONO.toShort()) // NumChannels
        buffer.putInt(sampleRate) // SampleRate
        buffer.putInt(sampleRate * CHANNELS_MONO * (BITS_PER_SAMPLE_16 / 8)) // ByteRate
        buffer.putShort((CHANNELS_MONO * (BITS_PER_SAMPLE_16 / 8)).toShort()) // BlockAlign
        buffer.putShort(BITS_PER_SAMPLE_16.toShort()) // BitsPerSample

        // "data" chunk
        buffer.put('d'.code.toByte())
        buffer.put('a'.code.toByte())
        buffer.put('t'.code.toByte())
        buffer.put('a'.code.toByte())
        buffer.putInt(dataSize) // Subchunk2Size

        // PCM sample data
        for (sample in pcm) {
            buffer.putShort(sample)
        }

        return buffer.array()
    }

    /**
     * Encodes raw PCM bytes (little-endian 16-bit) into a WAV byte array.
     */
    fun encodePcmBytes(pcmBytes: ByteArray, sampleRate: Int = SAMPLE_RATE_16K): ByteArray {
        val shorts = ShortArray(pcmBytes.size / 2)
        ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(shorts)
        return encode(shorts, sampleRate)
    }
}
