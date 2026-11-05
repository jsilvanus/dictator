package com.dictator.desktop.audio

import io.github.aakira.napier.Napier
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.DataLine
import javax.sound.sampled.LineUnavailableException
import javax.sound.sampled.TargetDataLine
import kotlin.math.sqrt

/**
 * Desktop audio capture engine implementing 16kHz WAV audio recording via Java Sound API
 * (`javax.sound.sampled.TargetDataLine`).
 *
 * Streams 16-bit mono 16kHz PCM audio and converts it to WAV containers suitable
 * for the Dictator voice pipeline and Aidos STT engine.
 */
class DesktopAudioRecorder(
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val customLineProvider: (() -> TargetDataLine?)? = null
) {
    companion object {
        const val SAMPLE_RATE = 16_000f
        const val SAMPLE_SIZE_BITS = 16
        const val CHANNELS = 1
        const val SIGNED = true
        const val BIG_ENDIAN = false // Little endian for PCM/WAV

        fun defaultAudioFormat(): AudioFormat = AudioFormat(
            SAMPLE_RATE,
            SAMPLE_SIZE_BITS,
            CHANNELS,
            SIGNED,
            BIG_ENDIAN
        )
    }

    val audioFormat: AudioFormat = defaultAudioFormat()

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _audioLevel = MutableStateFlow(0f)
    val audioLevel: StateFlow<Float> = _audioLevel.asStateFlow()

    private var targetLine: TargetDataLine? = null
    private var recordingJob: Job? = null
    private val pcmOutputStream = ByteArrayOutputStream()
    private val coroutineScope = CoroutineScope(dispatcher)

    /**
     * Checks if a hardware TargetDataLine is supported in the current environment.
     */
    fun isMicrophoneAvailable(): Boolean {
        return try {
            if (customLineProvider != null) return true
            val info = DataLine.Info(TargetDataLine::class.java, audioFormat)
            AudioSystem.isLineSupported(info)
        } catch (e: Throwable) {
            Napier.w("Error checking microphone availability: ${e.message}")
            false
        }
    }

    /**
     * Starts audio recording using [TargetDataLine].
     *
     * @param onChunkRecorded Invoked as audio is captured with the latest 16kHz WAV chunk.
     * @param onError Invoked if the audio hardware cannot be initialized.
     */
    @Synchronized
    fun startRecording(
        onChunkRecorded: ((wavBytes: ByteArray) -> Unit)? = null,
        onError: ((String) -> Unit)? = null
    ): Boolean {
        if (_isRecording.value) {
            Napier.w("DesktopAudioRecorder is already recording")
            return true
        }

        pcmOutputStream.reset()
        _audioLevel.value = 0f

        val line: TargetDataLine? = try {
            customLineProvider?.invoke() ?: run {
                val info = DataLine.Info(TargetDataLine::class.java, audioFormat)
                if (!AudioSystem.isLineSupported(info)) {
                    val msg = "TargetDataLine is not supported by audio system for 16kHz mono format"
                    Napier.e(msg)
                    onError?.invoke(msg)
                    return false
                }
                val rawLine = AudioSystem.getLine(info) as TargetDataLine
                // Buffer for ~200ms of audio (16000 samples/sec * 2 bytes/sample * 0.2s = 6400 bytes)
                rawLine.open(audioFormat, 6400)
                rawLine.start()
                rawLine
            }
        } catch (e: LineUnavailableException) {
            val msg = "Audio line unavailable: ${e.message}"
            Napier.e(msg, e)
            onError?.invoke(msg)
            return false
        } catch (e: Throwable) {
            val msg = "Failed to open audio line: ${e.message}"
            Napier.e(msg, e)
            onError?.invoke(msg)
            return false
        }

        targetLine = line
        _isRecording.value = true

        recordingJob = coroutineScope.launch {
            // Read 20ms frames: 16000 * 0.02 = 320 samples = 640 bytes
            val frameBytes = 640
            val buffer = ByteArray(frameBytes)

            try {
                while (_isRecording.value && line != null && line.isOpen) {
                    val bytesRead = line.read(buffer, 0, buffer.size)
                    if (bytesRead > 0) {
                        synchronized(pcmOutputStream) {
                            pcmOutputStream.write(buffer, 0, bytesRead)
                        }

                        // Compute RMS audio level
                        val level = calculateRmsLevel(buffer, bytesRead)
                        _audioLevel.value = level

                        // Emit streamed 16kHz WAV chunk
                        if (onChunkRecorded != null) {
                            val chunkPcm = buffer.copyOf(bytesRead)
                            val chunkWav = WavAudioEncoder.encodePcmBytes(chunkPcm, audioFormat.sampleRate.toInt())
                            onChunkRecorded(chunkWav)
                        }
                    }
                }
            } catch (e: Throwable) {
                if (_isRecording.value) {
                    Napier.e("Error reading from TargetDataLine: ${e.message}", e)
                    onError?.invoke("Recording read error: ${e.message}")
                }
            }
        }

        Napier.i("DesktopAudioRecorder started successfully (16kHz 16-bit mono)")
        return true
    }

    /**
     * Stops recording and returns the complete captured 16kHz WAV audio bytes.
     */
    @Synchronized
    fun stopRecording(): ByteArray {
        if (!_isRecording.value) {
            val emptyPcm = pcmOutputStream.toByteArray()
            return WavAudioEncoder.encodePcmBytes(emptyPcm, audioFormat.sampleRate.toInt())
        }

        _isRecording.value = false
        _audioLevel.value = 0f

        try {
            targetLine?.stop()
            targetLine?.close()
        } catch (e: Throwable) {
            Napier.w("Error closing TargetDataLine: ${e.message}")
        } finally {
            targetLine = null
        }

        recordingJob?.cancel()
        recordingJob = null

        val pcmData = synchronized(pcmOutputStream) {
            pcmOutputStream.toByteArray()
        }

        val wavData = WavAudioEncoder.encodePcmBytes(pcmData, audioFormat.sampleRate.toInt())
        Napier.i("DesktopAudioRecorder stopped: captured ${pcmData.size} PCM bytes -> ${wavData.size} WAV bytes")
        return wavData
    }

    /**
     * Cancels recording and discards captured audio.
     */
    @Synchronized
    fun cancelRecording() {
        _isRecording.value = false
        _audioLevel.value = 0f

        try {
            targetLine?.stop()
            targetLine?.close()
        } catch (e: Throwable) {
            Napier.w("Error closing TargetDataLine: ${e.message}")
        } finally {
            targetLine = null
        }

        recordingJob?.cancel()
        recordingJob = null
        pcmOutputStream.reset()
    }

    /**
     * Calculates normalized RMS audio level between 0.0f and 1.0f.
     */
    private fun calculateRmsLevel(buffer: ByteArray, length: Int): Float {
        if (length < 2) return 0f
        val numSamples = length / 2
        var sumSquares = 0.0

        val shortBuffer = ByteBuffer.wrap(buffer, 0, length).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
        for (i in 0 until numSamples) {
            val sample = shortBuffer.get(i).toDouble()
            sumSquares += sample * sample
        }

        val rms = sqrt(sumSquares / numSamples)
        // Normalize typical speaking level (peak around 6000-8000 RMS)
        return (rms / 6000.0).coerceIn(0.0, 1.0).toFloat()
    }
}
