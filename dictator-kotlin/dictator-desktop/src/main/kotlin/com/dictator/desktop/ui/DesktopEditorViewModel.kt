package com.dictator.desktop.ui

import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.dictator.core.actor.ActorPillConfig
import com.dictator.core.actor.ActorRole
import com.dictator.core.actor.GlyphType
import com.dictator.core.actor.PillConstellationManager
import com.dictator.core.actor.PillProjectionStyle
import com.dictator.core.actor.PipSymbolShape
import com.dictator.core.actor.RedPillPipState
import com.dictator.core.actor.RedPillState
import com.dictator.core.actor.RedPillTextMode
import com.dictator.core.actor.RedPillTurn
import com.dictator.core.actor.SpatialPoint
import com.dictator.core.data.database.DatabaseManager
import com.dictator.core.data.local.LocalDocumentRepository
import com.dictator.core.data.local.LocalDocumentVersionRepository
import com.dictator.core.data.local.LocalFolderRepository
import com.dictator.core.data.local.LocalUserRepository
import com.dictator.core.database.DictatorDatabase
import com.dictator.core.domain.entity.Document
import com.dictator.core.service.LocalDocumentStore
import com.dictator.core.util.voice.CommandType
import com.dictator.desktop.audio.DesktopAudioRecorder
import com.dictator.desktop.audio.DesktopVoicePipeline
import com.dictator.desktop.audio.VoiceActionResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class DesktopWindowMode {
    MODE_A_WORKSPACE,
    MODE_B_FLOATING_COPILOT,
    BOTH
}

data class DesktopEditorState(
    val activeDocumentId: String = "",
    val title: String = "Untitled",
    val content: String = "",
    val documents: List<Document> = emptyList(),
    val cursorPosition: Int = 0,
    val windowMode: DesktopWindowMode = DesktopWindowMode.MODE_A_WORKSPACE,
    val isRecording: Boolean = false,
    val audioLevel: Float = 0f,
    val statusMessage: String = "Ready"
)

class DesktopEditorViewModel(
    coroutineScope: CoroutineScope? = null
) {
    private val vmJob = SupervisorJob()
    private val scope: CoroutineScope = coroutineScope ?: CoroutineScope(vmJob + Dispatchers.Default)

    private val _state = MutableStateFlow(DesktopEditorState())
    val state: StateFlow<DesktopEditorState> = _state.asStateFlow()

    val pillManager = PillConstellationManager(scope)
    val redPillState = MutableStateFlow(RedPillState())

    val audioRecorder = DesktopAudioRecorder()
    val voicePipeline = DesktopVoicePipeline(
        audioRecorder = audioRecorder,
        pillManager = pillManager,
        redPillState = redPillState
    )

    private val documentStore: LocalDocumentStore
    private var audioLevelJob: Job? = null

    init {
        // Initialize SQLite database
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        DictatorDatabase.Schema.create(driver)
        val database = DictatorDatabase(driver)
        DatabaseManager.initialize(driver)

        documentStore = LocalDocumentStore(
            documents = LocalDocumentRepository(database),
            versions = LocalDocumentVersionRepository(database),
            folders = LocalFolderRepository(database),
            users = LocalUserRepository(database)
        )

        // Monitor audio level in an independent cancellable job
        audioLevelJob = CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            voicePipeline.audioLevel.collect { level ->
                _state.value = _state.value.copy(audioLevel = level)
            }
        }

        // Initialize with a sample document
        scope.launch {
            val initialDoc = documentStore.create("Welcome to Dictator")
            val welcomeText = """
                Welcome to Dictator Desktop.
                
                This workspace supports dual window modes:
                - Mode A: Full Workspace Window with document list, editor, and PillConstellationOverlay.
                - Mode B: Floating Autonomous Co-Pilot Window dedicated to the Red Pill.
                
                Try speaking with the microphone button to test 16kHz WAV audio capture.
            """.trimIndent()
            documentStore.save(initialDoc.id, "Welcome to Dictator", welcomeText)
            refreshDocuments()
            selectDocument(initialDoc.id)
        }
    }

    fun dispose() {
        audioLevelJob?.cancel()
        vmJob.cancel()
    }

    suspend fun refreshDocuments() {
        val docs = documentStore.list()
        _state.value = _state.value.copy(documents = docs)
    }

    fun selectDocument(documentId: String) {
        scope.launch {
            val docAndContent = documentStore.load(documentId)
            if (docAndContent != null) {
                val text = docAndContent.content
                val initialCursor = if (text.startsWith("Welcome to ")) 11 else text.length
                _state.value = _state.value.copy(
                    activeDocumentId = documentId,
                    title = docAndContent.document.title,
                    content = text,
                    cursorPosition = initialCursor
                )
            }
        }
    }

    fun createNewDocument(title: String = "New Note") {
        scope.launch {
            val doc = documentStore.create(title)
            documentStore.save(doc.id, title, "")
            refreshDocuments()
            selectDocument(doc.id)
        }
    }

    fun deleteCurrentDocument() {
        val currentId = _state.value.activeDocumentId
        if (currentId.isEmpty()) return
        scope.launch {
            documentStore.delete(currentId)
            refreshDocuments()
            val remaining = documentStore.list()
            if (remaining.isNotEmpty()) {
                selectDocument(remaining.first().id)
            } else {
                createNewDocument("Untitled")
            }
        }
    }

    fun updateContent(newContent: String, newCursor: Int = newContent.length) {
        _state.value = _state.value.copy(
            content = newContent,
            cursorPosition = newCursor
        )
        val currentId = _state.value.activeDocumentId
        val currentTitle = _state.value.title
        if (currentId.isNotEmpty()) {
            scope.launch {
                documentStore.save(currentId, currentTitle, newContent)
            }
        }
    }

    fun updateTitle(newTitle: String) {
        _state.value = _state.value.copy(title = newTitle)
        val currentId = _state.value.activeDocumentId
        val currentContent = _state.value.content
        if (currentId.isNotEmpty()) {
            scope.launch {
                documentStore.save(currentId, newTitle, currentContent)
                refreshDocuments()
            }
        }
    }

    fun setWindowMode(mode: DesktopWindowMode) {
        _state.value = _state.value.copy(windowMode = mode)
    }

    fun toggleVoiceRecording() {
        if (_state.value.isRecording) {
            _state.value = _state.value.copy(isRecording = false, statusMessage = "Transcribing…")
            voicePipeline.stopListening { actionResult ->
                when (actionResult) {
                    is VoiceActionResult.TextInserted -> {
                        val currentText = _state.value.content
                        val updatedText = if (currentText.isBlank()) {
                            actionResult.text
                        } else {
                            "$currentText ${actionResult.text}"
                        }
                        updateContent(updatedText)
                        _state.value = _state.value.copy(statusMessage = "Dictated: ${actionResult.text}")
                    }
                    is VoiceActionResult.CommandExecuted -> {
                        executeVoiceCommand(actionResult.command.type)
                        _state.value = _state.value.copy(statusMessage = "Command executed: ${actionResult.command.type}")
                    }
                    is VoiceActionResult.Error -> {
                        _state.value = _state.value.copy(statusMessage = "Voice error: ${actionResult.message}")
                    }
                }
            }
        } else {
            val started = voicePipeline.startListening { actionResult ->
                if (actionResult is VoiceActionResult.Error) {
                    _state.value = _state.value.copy(isRecording = false, statusMessage = actionResult.message)
                }
            }
            _state.value = _state.value.copy(
                isRecording = started,
                statusMessage = if (started) "Listening (16kHz WAV)…" else "Microphone unavailable"
            )
        }
    }

    private fun executeVoiceCommand(commandType: CommandType) {
        when (commandType) {
            CommandType.NEW_LINE -> {
                updateContent("${_state.value.content}\n")
            }
            CommandType.DELETE_WORD -> {
                val words = _state.value.content.trimEnd().split("\\s+".toRegex())
                if (words.size > 1) {
                    val newContent = words.dropLast(1).joinToString(" ")
                    updateContent(newContent)
                } else {
                    updateContent("")
                }
            }
            CommandType.UNDO -> {
                _state.value = _state.value.copy(statusMessage = "Undo command executed")
            }
            else -> {
                _state.value = _state.value.copy(statusMessage = "Handled command: $commandType")
            }
        }
    }

    // --- Red Pill Mode B Controls: Text Modes, Pip States, Projections ---

    fun setRedPillTextMode(mode: RedPillTextMode) {
        redPillState.update { current ->
            when (mode) {
                RedPillTextMode.THOUGHT_BUBBLE -> current.copy(
                    textMode = RedPillTextMode.THOUGHT_BUBBLE,
                    thoughtText = "Dictator Co-Pilot: Analyzing desktop context and ready to orchestrate edits.",
                    pipState = RedPillPipState.thinking()
                )
                RedPillTextMode.QUESTION_BUBBLE -> current.copy(
                    textMode = RedPillTextMode.QUESTION_BUBBLE,
                    questionPrompt = "Would you like to rephrase the current paragraph for clarity?",
                    pipState = RedPillPipState.question()
                )
                RedPillTextMode.CONVERSATION_HISTORY -> current.copy(
                    textMode = RedPillTextMode.CONVERSATION_HISTORY,
                    conversationHistory = listOf(
                        RedPillTurn(
                            id = "turn-1",
                            sender = "User",
                            text = "Outline the desktop architecture",
                            timestampMs = System.currentTimeMillis() - 60000,
                            isFromUser = true
                        ),
                        RedPillTurn(
                            id = "turn-2",
                            sender = "Co-Pilot",
                            text = "Split into Mode A (Full Workspace) and Mode B (Floating Co-Pilot).",
                            timestampMs = System.currentTimeMillis() - 30000,
                            isFromUser = false
                        )
                    ),
                    pipState = RedPillPipState.idle()
                )
                RedPillTextMode.NONE -> current.copy(
                    textMode = RedPillTextMode.NONE
                )
            }
        }
    }

    fun cyclePipState() {
        val currentShape = redPillState.value.pipState.shape
        val nextState = when (currentShape) {
            PipSymbolShape.CIRCLE -> RedPillPipState.thinking()
            PipSymbolShape.STAR -> RedPillPipState.question()
            PipSymbolShape.QUESTION -> RedPillPipState.done()
            PipSymbolShape.CHECK -> RedPillPipState.listening()
            else -> RedPillPipState.idle()
        }
        redPillState.update { it.copy(pipState = nextState) }
    }

    fun triggerProjection(style: PillProjectionStyle) {
        val workerConfig = ActorPillConfig(
            id = "worker-${System.currentTimeMillis()}",
            role = when (style) {
                PillProjectionStyle.BEAM_TELEPORT -> ActorRole.DETERMINISTIC_EDITOR
                PillProjectionStyle.MITOSIS_EJECT -> ActorRole.GENERATIVE_AI
                PillProjectionStyle.HOLOGRAPHIC_MATERIALIZE -> ActorRole.CUSTOM
            },
            displayName = when (style) {
                PillProjectionStyle.BEAM_TELEPORT -> "Editor Worker"
                PillProjectionStyle.MITOSIS_EJECT -> "AI Worker"
                PillProjectionStyle.HOLOGRAPHIC_MATERIALIZE -> "Research Worker"
            },
            colorArgb = when (style) {
                PillProjectionStyle.BEAM_TELEPORT -> 0xFF3D7AFF // Blue
                PillProjectionStyle.MITOSIS_EJECT -> 0xFF10B981 // Green
                PillProjectionStyle.HOLOGRAPHIC_MATERIALIZE -> 0xFF8B5CF6 // Purple
            },
            defaultGlyph = when (style) {
                PillProjectionStyle.BEAM_TELEPORT -> GlyphType.TEXT_CARET
                PillProjectionStyle.MITOSIS_EJECT -> GlyphType.SPARK
                PillProjectionStyle.HOLOGRAPHIC_MATERIALIZE -> GlyphType.CLOCK
            }
        )

        pillManager.spawnWorkerPill(
            targetConfig = workerConfig,
            targetPosition = SpatialPoint(x = 280f, y = 200f),
            style = style,
            sourcePosition = SpatialPoint(x = 100f, y = 100f),
            durationMs = 600L
        )
    }
}
