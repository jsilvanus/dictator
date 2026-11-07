package com.dictator.desktop.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.dictator.core.actor.PillProjectionStyle
import com.dictator.core.actor.RedPillTextMode
import fi.italeino.aidos.dictator.ui.theme.DictatorTheme
import org.jetbrains.skia.EncodedImageFormat
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

class ScreenshotGeneratorTest {

    private val outputDir = File("C:/Users/jsilv/.gemini/antigravity/brain/c99dfba5-5723-406c-8073-584cc0ca2d8a").apply {
        mkdirs()
    }

    @Test
    fun `capture Mode A Workspace screenshot`() {
        val viewModel = DesktopEditorViewModel()
        try {
            val scene = ImageComposeScene(
                width = 1180,
                height = 760,
                density = Density(1f)
            ) {
                DictatorTheme(darkTheme = true) {
                    Box(modifier = Modifier.fillMaxSize().background(Color(0xFF0F1419))) {
                        ModeAWorkspaceView(
                            viewModel = viewModel,
                            onOpenFloatingMode = {}
                        )
                    }
                }
            }

            val image = scene.render()
            val data = image.encodeToData(EncodedImageFormat.PNG)
            checkNotNull(data) { "Failed to encode Skia image to PNG" }

            val file = File(outputDir, "dictator_mode_a_workspace.png")
            file.writeBytes(data.bytes)
            scene.close()

            assertTrue(file.exists())
            assertTrue(file.length() > 0)
            println("Saved screenshot to: ${file.absolutePath} (${file.length()} bytes)")
        } finally {
            viewModel.dispose()
        }
    }

    @Test
    fun `capture Mode B Floating Co-Pilot screenshots in various states`() {
        // 1. Idle state
        captureFloatingState(
            fileName = "dictator_mode_b_copilot_idle.png",
            configure = { vm ->
                vm.setRedPillTextMode(RedPillTextMode.NONE)
            }
        )

        // 2. Thought Bubble with dashed outline
        captureFloatingState(
            fileName = "dictator_mode_b_thought_bubble.png",
            configure = { vm ->
                vm.setRedPillTextMode(RedPillTextMode.THOUGHT_BUBBLE)
            }
        )

        // 3. Question Bubble
        captureFloatingState(
            fileName = "dictator_mode_b_question_bubble.png",
            configure = { vm ->
                vm.setRedPillTextMode(RedPillTextMode.QUESTION_BUBBLE)
            }
        )

        // 4. Conversation History
        captureFloatingState(
            fileName = "dictator_mode_b_conversation_history.png",
            configure = { vm ->
                vm.setRedPillTextMode(RedPillTextMode.CONVERSATION_HISTORY)
            }
        )

        // 5. Projection Animation Active (Beam Teleport)
        captureFloatingState(
            fileName = "dictator_mode_b_projection_beam.png",
            configure = { vm ->
                vm.triggerProjection(PillProjectionStyle.BEAM_TELEPORT)
            }
        )
    }

    private fun captureFloatingState(
        fileName: String,
        configure: (DesktopEditorViewModel) -> Unit
    ) {
        val viewModel = DesktopEditorViewModel()
        try {
            configure(viewModel)

            val scene = ImageComposeScene(
                width = 460,
                height = 540,
                density = Density(1f)
            ) {
                DictatorTheme(darkTheme = true) {
                    // Simulated desktop backdrop (e.g. IDE / terminal background)
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF181B20))
                            .padding(16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        ModeBFloatingCoPilotView(
                            viewModel = viewModel,
                            onDragWindow = { _, _ -> },
                            onOpenWorkspace = {},
                            onClose = {},
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
            }

            val image = scene.render()
            val data = image.encodeToData(EncodedImageFormat.PNG)
            checkNotNull(data) { "Failed to encode Skia image to PNG for $fileName" }

            val file = File(outputDir, fileName)
            file.writeBytes(data.bytes)
            scene.close()

            assertTrue(file.exists())
            assertTrue(file.length() > 0)
            println("Saved screenshot to: ${file.absolutePath} (${file.length()} bytes)")
        } finally {
            viewModel.dispose()
        }
    }
}
