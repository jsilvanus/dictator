package com.dictator.desktop.audio

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WavAudioEncoderTest {

    @Test
    fun `encode produces valid 44-byte RIFF WAVE header for 16kHz mono audio`() {
        // 1 second of 16kHz audio = 16000 samples
        val samples = ShortArray(16_000) { (it % 1000).toShort() }
        val wavBytes = WavAudioEncoder.encode(samples, sampleRate = 16_000)

        // 44-byte header + 32,000 bytes PCM data = 32,044 bytes total
        assertEquals(44 + 32_000, wavBytes.size)

        val buffer = ByteBuffer.wrap(wavBytes).order(ByteOrder.LITTLE_ENDIAN)

        // RIFF header
        val riff = ByteArray(4)
        buffer.get(riff)
        assertEquals("RIFF", String(riff))

        val fileSizeMinus8 = buffer.getInt()
        assertEquals(36 + 32_000, fileSizeMinus8)

        val wave = ByteArray(4)
        buffer.get(wave)
        assertEquals("WAVE", String(wave))

        // fmt chunk
        val fmt = ByteArray(4)
        buffer.get(fmt)
        assertEquals("fmt ", String(fmt))

        val subchunk1Size = buffer.getInt()
        assertEquals(16, subchunk1Size)

        val audioFormat = buffer.getShort()
        assertEquals(1.toShort(), audioFormat) // PCM

        val numChannels = buffer.getShort()
        assertEquals(1.toShort(), numChannels) // Mono

        val sampleRate = buffer.getInt()
        assertEquals(16_000, sampleRate) // 16kHz

        val byteRate = buffer.getInt()
        assertEquals(32_000, byteRate) // 16000 * 1 * 2

        val blockAlign = buffer.getShort()
        assertEquals(2.toShort(), blockAlign) // 1 * 2

        val bitsPerSample = buffer.getShort()
        assertEquals(16.toShort(), bitsPerSample) // 16-bit

        // data chunk
        val data = ByteArray(4)
        buffer.get(data)
        assertEquals("data", String(data))

        val dataSize = buffer.getInt()
        assertEquals(32_000, dataSize)

        // First sample check
        val firstSample = buffer.getShort()
        assertEquals(0.toShort(), firstSample)
    }

    @Test
    fun `encodePcmBytes produces identical output to encode`() {
        val samples = shortArrayOf(100, -200, 300, -400)
        val pcmBytes = ByteArray(8)
        ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(samples)

        val wavFromShorts = WavAudioEncoder.encode(samples)
        val wavFromBytes = WavAudioEncoder.encodePcmBytes(pcmBytes)

        assertTrue(wavFromShorts.contentEquals(wavFromBytes))
        assertEquals(44 + 8, wavFromBytes.size)
    }
}
