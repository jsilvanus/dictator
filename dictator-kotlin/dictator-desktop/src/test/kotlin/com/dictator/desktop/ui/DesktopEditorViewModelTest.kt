package com.dictator.desktop.ui

import com.dictator.core.actor.PillProjectionStyle
import com.dictator.core.actor.PipSymbolShape
import com.dictator.core.actor.RedPillPipState
import com.dictator.core.actor.RedPillTextMode
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class DesktopEditorViewModelTest {

    @Test
    fun `view model initializes with document and allows content editing`() = runTest {
        val vm = DesktopEditorViewModel()
        try {
            // Verify initial state
            assertNotNull(vm.state.value.activeDocumentId)
            assertTrue(vm.state.value.title.isNotEmpty())

            // Edit title & content
            vm.updateTitle("Meeting Notes")
            vm.updateContent("Discussion points for architecture review.")

            assertEquals("Meeting Notes", vm.state.value.title)
            assertEquals("Discussion points for architecture review.", vm.state.value.content)
        } finally {
            vm.dispose()
        }
    }

    @Test
    fun `view model switches window modes between Mode A and Mode B`() = runTest {
        val vm = DesktopEditorViewModel()
        try {
            assertEquals(DesktopWindowMode.MODE_A_WORKSPACE, vm.state.value.windowMode)

            vm.setWindowMode(DesktopWindowMode.MODE_B_FLOATING_COPILOT)
            assertEquals(DesktopWindowMode.MODE_B_FLOATING_COPILOT, vm.state.value.windowMode)

            vm.setWindowMode(DesktopWindowMode.BOTH)
            assertEquals(DesktopWindowMode.BOTH, vm.state.value.windowMode)
        } finally {
            vm.dispose()
        }
    }

    @Test
    fun `red pill text modes cycle between thought question and conversation`() = runTest {
        val vm = DesktopEditorViewModel()
        try {
            vm.setRedPillTextMode(RedPillTextMode.THOUGHT_BUBBLE)
            assertEquals(RedPillTextMode.THOUGHT_BUBBLE, vm.redPillState.value.textMode)
            assertTrue(vm.redPillState.value.thoughtText.isNotEmpty())

            vm.setRedPillTextMode(RedPillTextMode.QUESTION_BUBBLE)
            assertEquals(RedPillTextMode.QUESTION_BUBBLE, vm.redPillState.value.textMode)
            assertTrue(vm.redPillState.value.questionPrompt.isNotEmpty())

            vm.setRedPillTextMode(RedPillTextMode.CONVERSATION_HISTORY)
            assertEquals(RedPillTextMode.CONVERSATION_HISTORY, vm.redPillState.value.textMode)
            assertTrue(vm.redPillState.value.conversationHistory.isNotEmpty())

            vm.setRedPillTextMode(RedPillTextMode.NONE)
            assertEquals(RedPillTextMode.NONE, vm.redPillState.value.textMode)
        } finally {
            vm.dispose()
        }
    }

    @Test
    fun `red pill pip states cycle through morphing shapes and colors`() = runTest {
        val vm = DesktopEditorViewModel()
        try {
            val initialShape = vm.redPillState.value.pipState.shape
            assertEquals(PipSymbolShape.CIRCLE, initialShape)

            vm.cyclePipState()
            assertEquals(PipSymbolShape.STAR, vm.redPillState.value.pipState.shape)
            assertEquals(RedPillPipState.COLOR_THINKING_VIOLET, vm.redPillState.value.pipState.colorArgb)

            vm.cyclePipState()
            assertEquals(PipSymbolShape.QUESTION, vm.redPillState.value.pipState.shape)

            vm.cyclePipState()
            assertEquals(PipSymbolShape.CHECK, vm.redPillState.value.pipState.shape)
        } finally {
            vm.dispose()
        }
    }

    @Test
    fun `projections can be triggered for beam, mitosis, and hologram`() = runTest {
        val vm = DesktopEditorViewModel()
        try {
            vm.triggerProjection(PillProjectionStyle.BEAM_TELEPORT)
            assertNotNull(vm.pillManager.activeProjection.value)
            assertEquals(PillProjectionStyle.BEAM_TELEPORT, vm.pillManager.activeProjection.value?.style)

            vm.triggerProjection(PillProjectionStyle.MITOSIS_EJECT)
            assertEquals(PillProjectionStyle.MITOSIS_EJECT, vm.pillManager.activeProjection.value?.style)

            vm.triggerProjection(PillProjectionStyle.HOLOGRAPHIC_MATERIALIZE)
            assertEquals(PillProjectionStyle.HOLOGRAPHIC_MATERIALIZE, vm.pillManager.activeProjection.value?.style)
        } finally {
            vm.dispose()
        }
    }
}
