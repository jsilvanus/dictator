package com.dictator.desktop.ui

import kotlin.math.roundToInt
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Divider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fi.italeino.aidos.dictator.ui.pill.PillConstellationOverlay

/**
 * Mode A: Full Workspace Window hosting document list, editor canvas,
 * and the TCR multi-pill constellation overlay.
 */
@Composable
fun ModeAWorkspaceView(
    viewModel: DesktopEditorViewModel,
    onOpenFloatingMode: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by viewModel.state.collectAsState()

    val density = LocalDensity.current
    var textFieldValue by remember(state.content) {
        val initialCursor = state.cursorPosition.coerceIn(0, state.content.length)
        mutableStateOf(
            TextFieldValue(
                text = state.content,
                selection = TextRange(initialCursor)
            )
        )
    }

    // Default estimate for first layout pass (24dp panel padding + 16dp inner editor padding = 40dp X,
    // 24dp panel padding + 56dp title + 16dp spacer + 16dp inner editor padding = 112dp Y)
    var editorOriginOffset by remember {
        mutableStateOf(
            with(density) {
                IntOffset(40.dp.roundToPx(), 112.dp.roundToPx())
            }
        )
    }
    var cursorLocalOffset by remember {
        // Initial fallback offset for cursor at index 11 (after "Welcome to "): ~90px left, 0px top
        val initialLeft = if (state.content.startsWith("Welcome to ")) 90f else 0f
        mutableStateOf(Offset(initialLeft, 0f))
    }

    Column(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // 1. Desktop Application Header Toolbar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 2.dp,
            modifier = Modifier.fillMaxWidth().height(56.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "DICTATOR",
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "Workspace",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    // Status badge
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (state.isRecording) Color(0xFFFF5C4D).copy(alpha = 0.15f) else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.padding(vertical = 4.dp)
                    ) {
                        Text(
                            text = state.statusMessage,
                            fontSize = 12.sp,
                            color = if (state.isRecording) Color(0xFFFF5C4D) else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    // Voice Dictation Button (16kHz WAV streaming)
                    Button(
                        onClick = { viewModel.toggleVoiceRecording() },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (state.isRecording) Color(0xFFEF4444) else Color(0xFFFF5C4D)
                        ),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(
                            imageVector = if (state.isRecording) Icons.Default.Stop else Icons.Default.Mic,
                            contentDescription = "Voice Dictation",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (state.isRecording) "Stop" else "Dictate")
                    }

                    // Detach to Mode B (Floating Co-Pilot)
                    OutlinedButton(
                        onClick = onOpenFloatingMode,
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.OpenInNew,
                            contentDescription = "Detach Co-Pilot",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Detach Co-Pilot")
                    }
                }
            }
        }

        // Audio level indicator when recording
        if (state.isRecording) {
            LinearProgressIndicator(
                progress = { state.audioLevel },
                modifier = Modifier.fillMaxWidth().height(3.dp),
                color = Color(0xFFFF5C4D),
                trackColor = Color(0xFFFF5C4D).copy(alpha = 0.2f)
            )
        }

        // 2. Main Workspace Split Layout: Document List + Editor Canvas
        Row(modifier = Modifier.fillMaxSize()) {
            // Left Sidebar: Document List
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
                tonalElevation = 1.dp,
                modifier = Modifier.width(280.dp).fillMaxHeight()
            ) {
                Column(modifier = Modifier.fillMaxSize().padding(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Documents (${state.documents.size})",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        IconButton(
                            onClick = { viewModel.createNewDocument("New Document") },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "New Document")
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(state.documents) { doc ->
                            val isSelected = doc.id == state.activeDocumentId
                            Card(
                                shape = RoundedCornerShape(8.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isSelected)
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f)
                                    else
                                        MaterialTheme.colorScheme.surface
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { viewModel.selectDocument(doc.id) }
                                    .border(
                                        width = if (isSelected) 1.dp else 0.5.dp,
                                        color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                        shape = RoundedCornerShape(8.dp)
                                    )
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = doc.title.ifEmpty { "Untitled" },
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                            fontSize = 14.sp,
                                            maxLines = 1
                                        )
                                        Text(
                                            text = "ID: ${doc.id.takeLast(6)}",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (isSelected && state.documents.size > 1) {
                                        IconButton(
                                            onClick = { viewModel.deleteCurrentDocument() },
                                            modifier = Modifier.size(24.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.Delete,
                                                contentDescription = "Delete",
                                                tint = MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Divider(modifier = Modifier.fillMaxHeight().width(1.dp))

            // Right Panel: Editor Canvas with PillConstellationOverlay
            Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                Column(modifier = Modifier.fillMaxSize().padding(24.dp)) {
                    // Document Title Field
                    OutlinedTextField(
                        value = state.title,
                        onValueChange = { viewModel.updateTitle(it) },
                        placeholder = { Text("Document Title", fontSize = 20.sp, fontWeight = FontWeight.Bold) },
                        textStyle = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    // Document Content Field with BasicTextField and live cursor tracking
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
                            .padding(16.dp)
                            .onGloballyPositioned { coordinates ->
                                val posInParent = coordinates.positionInParent()
                                val panelPaddingPx = with(density) { 24.dp.roundToPx() }
                                editorOriginOffset = IntOffset(
                                    (panelPaddingPx + posInParent.x).roundToInt(),
                                    (panelPaddingPx + posInParent.y).roundToInt()
                                )
                            }
                    ) {
                        BasicTextField(
                            value = textFieldValue,
                            onValueChange = { newValue ->
                                textFieldValue = newValue
                                viewModel.updateContent(newValue.text, newValue.selection.start)
                            },
                            onTextLayout = { textLayoutResult ->
                                val currentSel = textFieldValue.selection.start.coerceIn(0, textFieldValue.text.length)
                                val rect = textLayoutResult.getCursorRect(currentSel)
                                cursorLocalOffset = Offset(rect.left, rect.top)
                            },
                            textStyle = TextStyle(
                                fontSize = 15.sp,
                                lineHeight = 22.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Normal
                            ),
                            cursorBrush = SolidColor(Color.Transparent), // Custom blinking red cursor is rendered by PillConstellationOverlay
                            modifier = Modifier.fillMaxSize()
                        )

                        if (textFieldValue.text.isEmpty()) {
                            Text(
                                text = "Type here, or click Dictate to stream speech...",
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                fontSize = 15.sp
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    // Status footer
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${state.content.split("\\s+".toRegex()).filter { it.isNotBlank() }.size} words · ${state.content.length} characters",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Core: SQLDelight SQLite · Ktor OkHttp · Voice: 16kHz WAV",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // TCR Pill Constellation Overlay: Red Orchestrator Pill, Worker Pills, HUD & Drawer
                val dynamicCursorX = editorOriginOffset.x + cursorLocalOffset.x.roundToInt()
                val dynamicCursorY = editorOriginOffset.y + cursorLocalOffset.y.roundToInt()

                PillConstellationOverlay(
                    manager = viewModel.pillManager,
                    cursorX = dynamicCursorX,
                    cursorY = dynamicCursorY,
                    modifier = Modifier.fillMaxSize(),
                    onDragCursor = { /* drag cursor if needed */ }
                )
            }
        }
    }
}
