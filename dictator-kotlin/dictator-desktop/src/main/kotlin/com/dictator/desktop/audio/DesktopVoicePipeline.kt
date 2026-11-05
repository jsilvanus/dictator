package com.dictator.desktop.audio

import com.dictator.core.actor.ActorPillStatus
import com.dictator.core.actor.ActorRole
import com.dictator.core.actor.GlyphType
import com.dictator.core.actor.HappeningsEvent
import com.dictator.core.actor.PillConstellationManager
import com.dictator.core.actor.RedPillPipState
import com.dictator.core.actor.RedPillState
import com.dictator.core.actor.RedPillTextMode
import com.dictator.core.actor.TextRangeBounds
import com.dictator.core.util.voice.ParsedCommand
import com.dictator.core.util.voice.PunctuationNormalizer
import com.dictator.core.util.voice.VoiceCommandParser
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Result of a voice transcription or parsed voice command.
 */
sealed class VoiceActionResult {
    data class TextInserted(val text: String, val rawSpoken: String) : VoiceActionResult()
    data class CommandExecuted(val command: ParsedCommand, val rawSpoken: String) : VoiceActionResult()
    data class Error(val message: String) : VoiceActionResult()
}

/**
 * High-level desktop voice pipeline orchestrator.
 *
 * Coordinates:
 * - [DesktopAudioRecorder] for 16kHz WAV audio capture.
 * - Integration with Aidos client / remote Whisper STT.
 * - [VoiceCommandParser] for deterministic voice editing commands.
 * - [PunctuationNormalizer] for natural speech cleanup.
 * - [PillConstellationManager] updates (Red Pill states, happenings HUD, transcript drawer).
 */
class DesktopVoicePipeline(
    private val audioRecorder: DesktopAudioRecorder = DesktopAudioRecorder(),
    private val commandParser: VoiceCommandParser = VoiceCommandParser,
    private val punctuationNormalizer: PunctuationNormalizer = PunctuationNormalizer,
    private val pillManager: PillConstellationManager? = null,
    private val redPillState: MutableStateFlow<RedPillState>? = null,
    private val sttTranscriber: (suspend (wavAudio: ByteArray, language: String) -> String?)? = null,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Default
) {
    private val scope = CoroutineScope(dispatcher)

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _lastTranscribedText = MutableStateFlow("")
    val lastTranscribedText: StateFlow<String> = _lastTranscribedText.asStateFlow()

    val audioLevel: StateFlow<Float> = audioRecorder.audioLevel

    /**
     * Starts listening and streaming 16kHz WAV audio from the microphone.
     */
    fun startListening(
        language: String = "en-US",
        onActionResult: ((VoiceActionResult) -> Unit)? = null
    ): Boolean {
        if (_isListening.value) return true

        // Update Red Pill to LISTENING state
        redPillState?.update { current ->
            current.copy(
                pipState = RedPillPipState.listening(),
                textMode = RedPillTextMode.NONE
            )
        }
        pillManager?.setOrchestratorStatus(
            ActorPillStatus.CadenceStaging(
                targetRange = TextRangeBounds(0, 0),
                durationMs = 3000L,
                remainingMs = 3000L,
                progress = 0f,
                actionDescription = "Listening…",
                glyph = GlyphType.MIC,
                isPaused = false
            )
        )

        val started = audioRecorder.startRecording(
            onChunkRecorded = { /* Streamed chunk processing */ },
            onError = { errMsg ->
                Napier.e("Voice pipeline audio recording error: $errMsg")
                _isListening.value = false
                pillManager?.setOrchestratorStatus(ActorPillStatus.WaitingAmbient)
                onActionResult?.invoke(VoiceActionResult.Error(errMsg))
            }
        )

        if (started) {
            _isListening.value = true
        }
        return started
    }

    /**
     * Stops listening, transcribes the captured 16kHz WAV audio, processes voice commands or text,
     * and updates the Red Pill and constellation state.
     */
    fun stopListening(
        language: String = "en-US",
        onActionResult: (VoiceActionResult) -> Unit
    ) {
        if (!_isListening.value) return
        _isListening.value = false

        // Update Red Pill to THINKING state
        redPillState?.update { current ->
            current.copy(
                pipState = RedPillPipState.thinking()
            )
        }
        pillManager?.setOrchestratorStatus(
            ActorPillStatus.WorkingGeneric(
                progress = 0.5f,
                statusMessage = "Transcribing…"
            )
        )

        val wavAudio = audioRecorder.stopRecording()

        scope.launch {
            try {
                val rawTranscription = if (sttTranscriber != null) {
                    sttTranscriber.invoke(wavAudio, language) ?: ""
                } else {
                    simulateTranscription(wavAudio)
                }

                _lastTranscribedText.value = rawTranscription

                if (rawTranscription.isBlank()) {
                    pillManager?.setOrchestratorStatus(ActorPillStatus.WaitingAmbient)
                    redPillState?.update { current ->
                        current.copy(pipState = RedPillPipState.idle())
                    }
                    return@launch
                }

                // Check for voice command
                val parsedCommand = commandParser.parseCommand(rawTranscription)
                if (parsedCommand != null) {
                    // Record in Happenings HUD & Transcript
                    pillManager?.let { pm ->
                        pm.recordHappening(
                            recognizedUtterance = rawTranscription,
                            actorRole = ActorRole.ORCHESTRATOR_DICTATION,
                            actionName = "COMMAND_${parsedCommand.type.name}",
                            details = "Voice command executed: ${parsedCommand.type.name}",
                            status = HappeningsEvent.EventStatus.COMMITTED,
                            actorColorArgb = pm.orchestratorConfig.value.colorArgb
                        )
                        pm.appendTranscript(
                            speaker = pm.orchestratorConfig.value.displayName,
                            text = "Voice command: ${parsedCommand.type.name} ($rawTranscription)",
                            confidence = 0.95f,
                            isFinal = true
                        )
                    }
                    onActionResult(VoiceActionResult.CommandExecuted(parsedCommand, rawTranscription))
                } else {
                    // Normalize punctuation
                    var normalized = punctuationNormalizer.normalize(rawTranscription)
                    normalized = punctuationNormalizer.normalizeLineBreaks(normalized)
                    normalized = punctuationNormalizer.normalizeQuotes(normalized)
                    normalized = punctuationNormalizer.normalizeCapitalization(normalized)

                    // Record in Happenings HUD & Transcript
                    pillManager?.let { pm ->
                        pm.recordHappening(
                            recognizedUtterance = rawTranscription,
                            actorRole = ActorRole.ORCHESTRATOR_DICTATION,
                            actionName = "DICTATE",
                            details = normalized,
                            status = HappeningsEvent.EventStatus.COMMITTED,
                            actorColorArgb = pm.orchestratorConfig.value.colorArgb
                        )
                        pm.appendTranscript(
                            speaker = pm.orchestratorConfig.value.displayName,
                            text = normalized,
                            confidence = 0.98f,
                            isFinal = true
                        )
                    }
                    onActionResult(VoiceActionResult.TextInserted(normalized, rawTranscription))
                }

                // Commit flash and back to ambient
                pillManager?.setOrchestratorStatus(ActorPillStatus.CommitFlash(TextRangeBounds(0, 0)))
                redPillState?.update { current ->
                    current.copy(pipState = RedPillPipState.done())
                }
            } catch (e: Throwable) {
                Napier.e("Error processing transcribed voice audio: ${e.message}", e)
                pillManager?.setOrchestratorStatus(ActorPillStatus.WaitingAmbient)
                onActionResult(VoiceActionResult.Error(e.message ?: "Failed to transcribe voice audio"))
            }
        }
    }

    private fun simulateTranscription(wavAudio: ByteArray): String {
        return if (wavAudio.size > 1000) {
            "Voice input captured (${wavAudio.size} bytes 16kHz WAV)"
        } else {
            ""
        }
    }
}
