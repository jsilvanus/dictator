package com.dictator.desktop.audio

import com.dictator.core.actor.PillConstellationManager
import com.dictator.core.actor.RedPillPipState
import com.dictator.core.actor.RedPillState
import com.dictator.core.util.voice.CommandType
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class DesktopVoicePipelineTest {

    @Test
    fun `voice pipeline processes dictation text and updates pill state`() = runTest(UnconfinedTestDispatcher()) {
        val pillManager = PillConstellationManager(this)
        val redPillState = MutableStateFlow(RedPillState())
        val pipeline = DesktopVoicePipeline(
            pillManager = pillManager,
            redPillState = redPillState,
            sttTranscriber = { _, _ -> "hello world period this is dictator" },
            dispatcher = UnconfinedTestDispatcher()
        )

        var resultReceived: VoiceActionResult? = null

        pipeline.startListening { result ->
            resultReceived = result
        }

        assertTrue(pipeline.isListening.value)
        val listeningPip = redPillState.value.pipState
        assertEquals(RedPillPipState.COLOR_LISTENING_RED, listeningPip.colorArgb)
        assertTrue(listeningPip.isPulsing)

        // Stop listening triggers transcription and normalization
        pipeline.stopListening { result ->
            resultReceived = result
        }

        assertFalse(pipeline.isListening.value)
        assertTrue(resultReceived is VoiceActionResult.TextInserted)

        val inserted = resultReceived as VoiceActionResult.TextInserted
        // "period" converted to "." by PunctuationNormalizer and capitalized
        assertTrue(inserted.text.contains("Hello world."))

        // Pill constellation should have recorded happening and transcript
        assertEquals(1, pillManager.happenings.value.size)
        assertEquals(1, pillManager.transcript.value.size)
    }

    @Test
    fun `voice pipeline executes voice command`() = runTest(UnconfinedTestDispatcher()) {
        val pillManager = PillConstellationManager(this)
        val redPillState = MutableStateFlow(RedPillState())
        val pipeline = DesktopVoicePipeline(
            pillManager = pillManager,
            redPillState = redPillState,
            sttTranscriber = { _, _ -> "new line" },
            dispatcher = UnconfinedTestDispatcher()
        )

        var resultReceived: VoiceActionResult? = null

        pipeline.startListening()
        pipeline.stopListening { result ->
            resultReceived = result
        }

        assertTrue(resultReceived is VoiceActionResult.CommandExecuted)
        val commandResult = resultReceived as VoiceActionResult.CommandExecuted
        assertEquals(CommandType.NEW_LINE, commandResult.command.type)
    }
}
