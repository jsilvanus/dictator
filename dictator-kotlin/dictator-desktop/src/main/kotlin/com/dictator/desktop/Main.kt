package com.dictator.desktop

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.dictator.desktop.ui.DesktopEditorViewModel
import com.dictator.desktop.ui.DesktopWindowMode
import com.dictator.desktop.ui.ModeAWorkspaceView
import com.dictator.desktop.ui.ModeBFloatingCoPilotView
import fi.italeino.aidos.dictator.ui.theme.DictatorTheme

fun main() = application {
    val viewModel = remember { DesktopEditorViewModel() }
    val editorState by viewModel.state.collectAsState()

    val isModeAVisible = editorState.windowMode == DesktopWindowMode.MODE_A_WORKSPACE || editorState.windowMode == DesktopWindowMode.BOTH
    val isModeBVisible = editorState.windowMode == DesktopWindowMode.MODE_B_FLOATING_COPILOT || editorState.windowMode == DesktopWindowMode.BOTH

    // Mode A: Full Workspace Window (Standard desktop app window)
    if (isModeAVisible) {
        val workspaceWindowState = rememberWindowState(
            position = WindowPosition(Alignment.Center),
            size = DpSize(1080.dp, 720.dp)
        )

        Window(
            onCloseRequest = {
                if (isModeBVisible) {
                    viewModel.setWindowMode(DesktopWindowMode.MODE_B_FLOATING_COPILOT)
                } else {
                    exitApplication()
                }
            },
            title = "Dictator",
            state = workspaceWindowState
        ) {
            DictatorTheme(darkTheme = true) {
                ModeAWorkspaceView(
                    viewModel = viewModel,
                    onOpenFloatingMode = {
                        viewModel.setWindowMode(DesktopWindowMode.MODE_B_FLOATING_COPILOT)
                    }
                )
            }
        }
    }

    // Mode B: Floating Autonomous Co-Pilot Window (Undecorated, Transparent, Always On Top)
    if (isModeBVisible) {
        val floatingWindowState = rememberWindowState(
            position = WindowPosition(x = 120.dp, y = 120.dp),
            size = DpSize(380.dp, 460.dp)
        )

        Window(
            onCloseRequest = {
                if (isModeAVisible) {
                    viewModel.setWindowMode(DesktopWindowMode.MODE_A_WORKSPACE)
                } else {
                    exitApplication()
                }
            },
            title = "Dictator Co-Pilot",
            state = floatingWindowState,
            undecorated = true,
            transparent = true,
            alwaysOnTop = true,
            resizable = false
        ) {
            DictatorTheme(darkTheme = true) {
                ModeBFloatingCoPilotView(
                    viewModel = viewModel,
                    onDragWindow = { deltaX, deltaY ->
                        val curX = window.x
                        val curY = window.y
                        window.setLocation(curX + deltaX.toInt(), curY + deltaY.toInt())
                    },
                    onOpenWorkspace = {
                        viewModel.setWindowMode(DesktopWindowMode.MODE_A_WORKSPACE)
                    },
                    onClose = {
                        if (isModeAVisible) {
                            viewModel.setWindowMode(DesktopWindowMode.MODE_A_WORKSPACE)
                        } else {
                            exitApplication()
                        }
                    }
                )
            }
        }
    }
}
