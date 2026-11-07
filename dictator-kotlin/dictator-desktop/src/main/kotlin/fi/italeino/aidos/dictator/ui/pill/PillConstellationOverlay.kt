package fi.italeino.aidos.dictator.ui.pill

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.dictator.core.actor.ActorPillStatus
import com.dictator.core.actor.PillConstellationManager
import kotlin.math.roundToInt

/**
 * Organism TCR component: Hosts the multi-pill constellation overlay (Option B).
 *
 * Coordinates:
 * - Red Pill (Voice Orchestrator) with Drag-to-Move and Autonomous Fast-Go/Fast-Stop Transit
 * - Worker Pill Creation Projections (Beam Teleport, Mitosis Eject, Holographic Materialize)
 * - Volumetric Target Projection Cone (Orange-ish beam highlighting words/paraphrases)
 * - Blue Pill (Deterministic Editor) with Spring & Freeze drag-to-pause and tear-to-abort
 * - Green Pill (AI Generator) with token streaming & drag intervention
 * - 1-click Happenings HUD floating card
 * - 2-click Transcript Drawer (docked on desktop, 50% on mobile)
 */
@Composable
fun PillConstellationOverlay(
    manager: PillConstellationManager,
    cursorX: Int,
    cursorY: Int,
    modifier: Modifier = Modifier,
    onDragCursor: ((Offset) -> Unit)? = null
) {
    val orchestratorConfig by manager.orchestratorConfig.collectAsState()
    val orchestratorStatus by manager.orchestratorStatus.collectAsState()

    val editorConfig by manager.editorConfig.collectAsState()
    val editorStatus by manager.editorStatus.collectAsState()

    val aiConfig by manager.aiConfig.collectAsState()
    val aiStatus by manager.aiStatus.collectAsState()
    val customPills by manager.customPills.collectAsState()

    val activeProjection by manager.activeProjection.collectAsState()
    val activeTargetCone by manager.activeTargetCone.collectAsState()

    val isHudVisible by manager.isHappeningsHudVisible.collectAsState()
    val isTranscriptOpen by manager.isTranscriptDrawerOpen.collectAsState()
    val happenings by manager.happenings.collectAsState()
    val transcript by manager.transcript.collectAsState()

    // Autonomous fast-go, fast-stop relocation animation
    val transitProgress = remember(orchestratorStatus) { Animatable(0f) }
    LaunchedEffect(orchestratorStatus) {
        if (orchestratorStatus is ActorPillStatus.AutonomousTransit) {
            transitProgress.snapTo(0f)
            transitProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 320, easing = FastGoFastStopEasing)
            )
        }
    }

    val density = LocalDensity.current
    val pillHalfWidthPx = with(density) { 24.dp.roundToPx() }
    val pillHoverOffsetYPx = with(density) { 36.dp.roundToPx() }

    val targetRedPillX = when (val s = orchestratorStatus) {
        is ActorPillStatus.AutonomousTransit -> {
            val cur = s.from.x + (s.to.x - s.from.x) * transitProgress.value
            cur.roundToInt().coerceAtLeast(16)
        }
        else -> (cursorX - pillHalfWidthPx + 1).coerceAtLeast(16)
    }

    val targetRedPillY = when (val s = orchestratorStatus) {
        is ActorPillStatus.AutonomousTransit -> {
            val cur = s.from.y + (s.to.y - s.from.y) * transitProgress.value
            (cur - 48).roundToInt().coerceAtLeast(16)
        }
        else -> (cursorY - pillHoverOffsetYPx).coerceAtLeast(16)
    }

    // Smooth spring hover physics when cursor moves
    val animatedRedPillX by animateIntAsState(
        targetValue = targetRedPillX,
        animationSpec = spring(stiffness = 500f, dampingRatio = 0.75f),
        label = "pillX"
    )
    val animatedRedPillY by animateIntAsState(
        targetValue = targetRedPillY,
        animationSpec = spring(stiffness = 500f, dampingRatio = 0.75f),
        label = "pillY"
    )

    Box(modifier = modifier.fillMaxSize()) {
        // 0a. Target Object Volumetric Projection Cone (Orange-ish cone highlighting word/phrase)
        activeTargetCone?.let { cone ->
            TargetObjectProjectionCone(cone = cone)
        }

        // 0b. Orchestrator Pill Creation Projections (Beam Teleport, Mitosis, Hologram)
        activeProjection?.let { projEvent ->
            PillProjectionOverlay(
                event = projEvent,
                onAnimationComplete = { manager.completeProjection(it) }
            )
        }

        // 0c. Blinking Red Cursor under the hovering Red Pill in inline mode
        if (orchestratorStatus !is ActorPillStatus.AutonomousTransit) {
            val infiniteTransition = rememberInfiniteTransition(label = "cursorBlink")
            val cursorAlpha by infiniteTransition.animateFloat(
                initialValue = 1f,
                targetValue = 0f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 530, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "cursorAlpha"
            )

            Box(
                modifier = Modifier
                    .offset { IntOffset(x = cursorX, y = cursorY) }
                    .size(width = 2.dp, height = 20.dp)
                    .alpha(cursorAlpha)
                    .background(Color(0xFFFF5C4D), shape = RoundedCornerShape(1.dp))
            )
        }

        // 1. Red Pill: Anchored hovering above cursor / autonomous coordinates
        FloatingActorPill(
            config = orchestratorConfig,
            status = orchestratorStatus,
            onSingleClick = { manager.onPillSingleClick(orchestratorConfig.id) },
            onDoubleClick = { manager.onPillDoubleClick(orchestratorConfig.id) },
            onDragCursor = onDragCursor,
            modifier = Modifier.offset {
                IntOffset(x = animatedRedPillX, y = animatedRedPillY)
            }
        )

        // 2. Blue Pill: Rendered when active, staging an edit, or holding text selection
        if (editorStatus !is ActorPillStatus.WaitingAmbient || manager.selectionHolder.isHolding) {
            FloatingActorPill(
                config = editorConfig,
                status = editorStatus,
                onSingleClick = { manager.onPillSingleClick(editorConfig.id) },
                onDoubleClick = { manager.onPillDoubleClick(editorConfig.id) },
                onPauseStaging = { manager.cadenceEngine.pause() },
                onResumeStaging = { manager.cadenceEngine.resume() },
                onAbortStaging = { manager.cadenceEngine.abortCurrentAction() },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 16.dp, end = 16.dp)
            )
        }

        // 3. Green Pill: Rendered when AI is working / generating
        if (aiStatus !is ActorPillStatus.WaitingAmbient) {
            FloatingActorPill(
                config = aiConfig,
                status = aiStatus,
                onSingleClick = { manager.onPillSingleClick(aiConfig.id) },
                onDoubleClick = { manager.onPillDoubleClick(aiConfig.id) },
                onPauseStaging = { manager.cadenceEngine.pause() },
                onResumeStaging = { manager.cadenceEngine.resume() },
                onAbortStaging = { manager.cadenceEngine.abortCurrentAction() },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(bottom = 24.dp, end = 24.dp)
            )
        }

        // 4. Custom Projected Pills (e.g. dynamically spawned worker pills)
        for ((_, customConfig) in customPills) {
            FloatingActorPill(
                config = customConfig,
                status = ActorPillStatus.WaitingAmbient,
                onSingleClick = { manager.onPillSingleClick(customConfig.id) },
                onDoubleClick = { manager.onPillDoubleClick(customConfig.id) },
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 24.dp)
            )
        }

        // 5. Happenings HUD (Single-click floating popover)
        AnimatedVisibility(
            visible = isHudVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 72.dp)
        ) {
            HappeningsHUD(
                events = happenings,
                onDismiss = { manager.dismissHappeningsHud() }
            )
        }

        // 6. Transcript Drawer (Double-click docked panel / split drawer)
        AnimatedVisibility(
            visible = isTranscriptOpen,
            enter = slideInHorizontally(initialOffsetX = { it }),
            exit = slideOutHorizontally(targetOffsetX = { it }),
            modifier = Modifier.align(Alignment.CenterEnd)
        ) {
            TranscriptSplitDrawer(
                entries = transcript,
                onClose = { manager.closeTranscriptDrawer() }
            )
        }
    }
}
