package com.dictator.desktop.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dictator.core.actor.PillProjectionStyle
import com.dictator.core.actor.RedPillTextMode
import fi.italeino.aidos.dictator.ui.pill.FloatingActorPill
import fi.italeino.aidos.dictator.ui.pill.PillProjectionOverlay

/**
 * Mode B: Floating Autonomous Co-Pilot Window dedicated to the Red Pill.
 *
 * Characteristics:
 * - Floats in an undecorated, transparent, alwaysOnTop window over external applications.
 * - Supports dragging anywhere across monitor screens.
 * - Features smooth hover physics with spring-based scaling.
 * - Morphing pip states (Idle, Listening, Thinking, Question, Complete).
 * - 3 text display modes: Thought bubble (dashed outline), Question bubble, and Conversation history.
 * - 3 projection animations: Beam Teleport, Mitosis Eject, Holographic Materialize.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ModeBFloatingCoPilotView(
    viewModel: DesktopEditorViewModel,
    onDragWindow: (deltaX: Float, deltaY: Float) -> Unit,
    onOpenWorkspace: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val orchestratorConfig by viewModel.pillManager.orchestratorConfig.collectAsState()
    val orchestratorStatus by viewModel.pillManager.orchestratorStatus.collectAsState()
    val redPillState by viewModel.redPillState.collectAsState()
    val activeProjection by viewModel.pillManager.activeProjection.collectAsState()
    val editorState by viewModel.state.collectAsState()

    var isHovered by remember { mutableStateOf(false) }

    // Smooth hover physics: spring scale transition
    val hoverScale by animateFloatAsState(
        targetValue = if (isHovered) 1.12f else 1.0f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 400f),
        label = "hoverScale"
    )

    // Window root: fully transparent to float directly over VS Code, browser, terminal
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Transparent)
    ) {
        // Active projection animation overlay
        activeProjection?.let { projEvent ->
            PillProjectionOverlay(
                event = projEvent,
                onAnimationComplete = { viewModel.pillManager.completeProjection(it) }
            )
        }

        // Floating Co-Pilot Content Card
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)
            ),
            elevation = CardDefaults.cardElevation(defaultElevation = 12.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp)
                .border(
                    width = 1.dp,
                    color = Color(0xFFFF5C4D).copy(alpha = 0.45f),
                    shape = RoundedCornerShape(20.dp)
                )
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(12.dp)
            ) {
                // 1. Drag Handle Bar across monitor screens
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(Unit) {
                            detectDragGestures { change, dragAmount ->
                                change.consume()
                                onDragWindow(dragAmount.x, dragAmount.y)
                            }
                        }
                        .background(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            shape = RoundedCornerShape(10.dp)
                        )
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.DragIndicator,
                            contentDescription = "Drag to move across monitors",
                            tint = Color(0xFFFF5C4D),
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Red Pill Co-Pilot",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFFF5C4D)
                        )
                    }

                    Row {
                        IconButton(
                            onClick = onOpenWorkspace,
                            modifier = Modifier.size(22.dp)
                        ) {
                            Icon(
                                Icons.Default.OpenInFull,
                                contentDescription = "Open Full Workspace",
                                modifier = Modifier.size(13.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier.size(22.dp)
                        ) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "Close Floating Co-Pilot",
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // 2. Interactive Red Pill with Smooth Hover Physics & Drag
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .scale(hoverScale)
                        .onPointerEvent(PointerEventType.Enter) { isHovered = true }
                        .onPointerEvent(PointerEventType.Exit) { isHovered = false }
                        .pointerInput(Unit) {
                            detectDragGestures { change, dragAmount ->
                                change.consume()
                                onDragWindow(dragAmount.x, dragAmount.y)
                            }
                        }
                ) {
                    FloatingActorPill(
                        config = orchestratorConfig,
                        status = orchestratorStatus,
                        redPillState = redPillState,
                        onSingleClick = { viewModel.pillManager.onPillSingleClick(orchestratorConfig.id) },
                        onDoubleClick = { viewModel.pillManager.onPillDoubleClick(orchestratorConfig.id) },
                        onThoughtDismiss = { viewModel.setRedPillTextMode(RedPillTextMode.NONE) },
                        onQuestionSubmit = { answer ->
                            viewModel.setRedPillTextMode(RedPillTextMode.NONE)
                            viewModel.updateContent("${editorState.content} [Answer: $answer]")
                        },
                        onConversationSubmit = { prompt ->
                            viewModel.updateContent("${editorState.content} [Query: $prompt]")
                        }
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Audio level meter if recording
                if (editorState.isRecording) {
                    LinearProgressIndicator(
                        progress = { editorState.audioLevel },
                        modifier = Modifier
                            .fillMaxWidth(0.8f)
                            .height(4.dp),
                        color = Color(0xFFFF5C4D),
                        trackColor = Color(0xFFFF5C4D).copy(alpha = 0.2f)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                }

                // 3. Quick Audio Recording Toggle
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (editorState.isRecording) Color(0xFFEF4444) else Color(0xFFFF5C4D),
                    modifier = Modifier
                        .clickable { viewModel.toggleVoiceRecording() }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Icon(
                            imageVector = if (editorState.isRecording) Icons.Default.Stop else Icons.Default.Mic,
                            contentDescription = "Voice Capture",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (editorState.isRecording) "Recording 16kHz…" else "Speak to Co-Pilot",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // 4. Feature Controls: Pip States & 3 Text Modes
                Text(
                    text = "Text Modes & Morphing Pip",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    ModeChip(
                        label = "Thought",
                        isActive = redPillState.textMode == RedPillTextMode.THOUGHT_BUBBLE,
                        onClick = { viewModel.setRedPillTextMode(RedPillTextMode.THOUGHT_BUBBLE) },
                        modifier = Modifier.weight(1f)
                    )
                    ModeChip(
                        label = "Question",
                        isActive = redPillState.textMode == RedPillTextMode.QUESTION_BUBBLE,
                        onClick = { viewModel.setRedPillTextMode(RedPillTextMode.QUESTION_BUBBLE) },
                        modifier = Modifier.weight(1f)
                    )
                    ModeChip(
                        label = "History",
                        isActive = redPillState.textMode == RedPillTextMode.CONVERSATION_HISTORY,
                        onClick = { viewModel.setRedPillTextMode(RedPillTextMode.CONVERSATION_HISTORY) },
                        modifier = Modifier.weight(1f)
                    )
                    ModeChip(
                        label = "Pip",
                        isActive = false,
                        onClick = { viewModel.cyclePipState() },
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                // 5. Projection Animations Trigger Bar (Beam, Mitosis, Holographic)
                Text(
                    text = "Projection Animations",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    ModeChip(
                        label = "Beam",
                        isActive = false,
                        onClick = { viewModel.triggerProjection(PillProjectionStyle.BEAM_TELEPORT) },
                        modifier = Modifier.weight(1f)
                    )
                    ModeChip(
                        label = "Mitosis",
                        isActive = false,
                        onClick = { viewModel.triggerProjection(PillProjectionStyle.MITOSIS_EJECT) },
                        modifier = Modifier.weight(1f)
                    )
                    ModeChip(
                        label = "Holo",
                        isActive = false,
                        onClick = { viewModel.triggerProjection(PillProjectionStyle.HOLOGRAPHIC_MATERIALIZE) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun ModeChip(
    label: String,
    isActive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (isActive) Color(0xFFFF5C4D) else MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier.clickable { onClick() }
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.padding(vertical = 4.dp, horizontal = 2.dp)
        ) {
            Text(
                text = label,
                fontSize = 10.sp,
                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                color = if (isActive) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
