package com.dictator.desktop.audio

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class DesktopAudioRecorderTest {

    @Test
    fun `audio format specifies 16kHz 16-bit mono signed little-endian`() {
        val recorder = DesktopAudioRecorder()
        val format = recorder.audioFormat

        assertEquals(16_000f, format.sampleRate)
        assertEquals(16, format.sampleSizeInBits)
        assertEquals(1, format.channels)
        assertTrue(format.encoding == javax.sound.sampled.AudioFormat.Encoding.PCM_SIGNED)
        assertFalse(format.isBigEndian)
    }

    @Test
    fun `stopRecording returns valid WAV even when no audio recorded`() {
        val recorder = DesktopAudioRecorder()
        val wav = recorder.stopRecording()

        assertNotNull(wav)
        assertTrue(wav.size >= 44)
        assertEquals("RIFF", String(wav.copyOfRange(0, 4)))
        assertEquals("WAVE", String(wav.copyOfRange(8, 12)))
    }

    @Test
    fun `recording state starts false and updates cleanly`() = runTest(UnconfinedTestDispatcher()) {
        val recorder = DesktopAudioRecorder(dispatcher = UnconfinedTestDispatcher())
        assertFalse(recorder.isRecording.value)
        assertEquals(0f, recorder.audioLevel.value)

        recorder.cancelRecording()
        assertFalse(recorder.isRecording.value)
    }
}
