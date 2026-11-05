package fi.italeino.aidos.dictator.ui.pill

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.dictator.core.actor.ActorPillConfig
import com.dictator.core.actor.PillProjectionEvent
import com.dictator.core.actor.PillProjectionStyle
import com.dictator.core.actor.PillTargetCone
import com.dictator.core.actor.SpatialPoint
import com.dictator.core.actor.SpatialRect
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Custom fast-go, fast-stop easing curve:
 * Explosive acceleration covering ~85% of transit distance in first ~30% time,
 * cruising with velocity, then executing an immediate high-damping tactile snap stop.
 */
val FastGoFastStopEasing = CubicBezierEasing(0.05f, 0.95f, 0.10f, 1.0f)

/**
 * Directional volumetric projection cone (warm orange-ish by default) emitted
 * from an Actor Pill to highlight a target document object (word, phrase, paraphrase).
 */
@Composable
fun TargetObjectProjectionCone(
    cone: PillTargetCone,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "conePulse")
    val pulseAlpha by if (cone.isPulsing) {
        infiniteTransition.animateFloat(
            initialValue = 0.55f,
            targetValue = 0.85f,
            animationSpec = infiniteRepeatable(
                animation = tween(1400, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "pulseAlpha"
        )
    } else {
        remember { mutableFloatStateOf(0.75f) }
    }

    val coneBaseColor = Color(cone.colorArgb)

    Box(modifier = modifier.fillMaxSize()) {
        // 1. Volumetric light cone drawn from pill anchor to target rect bounds
        Canvas(modifier = Modifier.fillMaxSize()) {
            val sourceX = cone.pillPosition.x
            val sourceY = cone.pillPosition.y

            val targetLeft = cone.targetRect.left
            val targetRight = cone.targetRect.right
            val targetTop = cone.targetRect.top
            val targetBottom = cone.targetRect.bottom
            val targetWidth = cone.targetRect.width
            val targetHeight = cone.targetRect.height

            // Cone polygonal path
            val conePath = Path().apply {
                moveTo(sourceX, sourceY)
                lineTo(targetLeft, targetTop)
                lineTo(targetRight, targetTop)
                close()
            }

            // Volumetric gradient from vibrant source to soft ambient target
            val coneGradient = Brush.verticalGradient(
                colors = listOf(
                    coneBaseColor.copy(alpha = 0.52f * pulseAlpha),
                    coneBaseColor.copy(alpha = 0.22f * pulseAlpha),
                    coneBaseColor.copy(alpha = 0.08f)
                ),
                startY = sourceY,
                endY = targetTop
            )

            drawPath(path = conePath, brush = coneGradient)

            // Volumetric cone edge rays
            val rayStroke = Stroke(width = 1.2f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 4f), 0f))
            drawLine(
                color = coneBaseColor.copy(alpha = 0.65f * pulseAlpha),
                start = Offset(sourceX, sourceY),
                end = Offset(targetLeft, targetTop),
                strokeWidth = 1.2f,
                cap = StrokeCap.Round
            )
            drawLine(
                color = coneBaseColor.copy(alpha = 0.65f * pulseAlpha),
                start = Offset(sourceX, sourceY),
                end = Offset(targetRight, targetTop),
                strokeWidth = 1.2f,
                cap = StrokeCap.Round
            )

            // Glowing target highlight frame around the word / phrase
            val targetCorner = CornerRadius(4.dp.toPx(), 4.dp.toPx())
            drawRoundRect(
                color = coneBaseColor.copy(alpha = 0.18f * pulseAlpha),
                topLeft = Offset(targetLeft - 2.dp.toPx(), targetTop - 2.dp.toPx()),
                size = Size(targetWidth + 4.dp.toPx(), targetHeight + 4.dp.toPx()),
                cornerRadius = targetCorner
            )
            drawRoundRect(
                color = coneBaseColor.copy(alpha = 0.85f * pulseAlpha),
                topLeft = Offset(targetLeft - 2.dp.toPx(), targetTop - 2.dp.toPx()),
                size = Size(targetWidth + 4.dp.toPx(), targetHeight + 4.dp.toPx()),
                cornerRadius = targetCorner,
                style = Stroke(width = 1.25.dp.toPx())
            )
        }

        // 2. Micro highlight label chip (e.g. "Paraphrase", "Target word")
        cone.targetLabel?.let { label ->
            Surface(
                shape = RoundedCornerShape(4.dp),
                color = coneBaseColor.copy(alpha = 0.92f),
                modifier = Modifier
                    .offset {
                        IntOffset(
                            x = cone.targetRect.left.roundToInt(),
                            y = (cone.targetRect.top - 18.dp.toPx()).roundToInt()
                        )
                    }
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            ) {
                Text(
                    text = label,
                    color = Color.White,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

/**
 * Orchestrator Spawning Animation Overlay:
 * Projects a new worker pill into existence using one of 3 distinct animation styles:
 * 1. BEAM_TELEPORT (radiant coherent laser conduit with photon collapse)
 * 2. MITOSIS_EJECT (budding daughter pill, elastic snap, and slingshot deceleration)
 * 3. HOLOGRAPHIC_MATERIALIZE (quantum wireframe grid and cybernetic scanlines)
 */
@Composable
fun PillProjectionOverlay(
    event: PillProjectionEvent,
    onAnimationComplete: (projectionId: String) -> Unit,
    modifier: Modifier = Modifier
) {
    val progress = remember { Animatable(0f) }

    LaunchedEffect(event.id) {
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = event.durationMs.toInt(),
                easing = FastGoFastStopEasing
            )
        )
        onAnimationComplete(event.id)
    }

    when (event.style) {
        PillProjectionStyle.BEAM_TELEPORT -> {
            BeamTeleportProjection(
                event = event,
                progress = progress.value,
                modifier = modifier
            )
        }
        PillProjectionStyle.MITOSIS_EJECT -> {
            MitosisEjectProjection(
                event = event,
                progress = progress.value,
                modifier = modifier
            )
        }
        PillProjectionStyle.HOLOGRAPHIC_MATERIALIZE -> {
            HolographicMaterializeProjection(
                event = event,
                progress = progress.value,
                modifier = modifier
            )
        }
    }
}

/**
 * Style 1: Beam-Teleporting Animation:
 * Coherent laser conduit energizes between Orchestrator and target,
 * pulses photonic particles, and condenses into the new pill.
 */
@Composable
fun BeamTeleportProjection(
    event: PillProjectionEvent,
    progress: Float,
    modifier: Modifier = Modifier
) {
    val actorColor = Color(event.targetPillConfig.colorArgb)
    val src = Offset(event.sourcePoint.x, event.sourcePoint.y)
    val dst = Offset(event.targetPoint.x, event.targetPoint.y)

    Canvas(modifier = modifier.fillMaxSize()) {
        val currentBeamLength = progress.coerceIn(0f, 0.85f) / 0.85f
        val currentBeamEnd = Offset(
            x = src.x + (dst.x - src.x) * currentBeamLength,
            y = src.y + (dst.y - src.y) * currentBeamLength
        )

        // 1. Outer radiant glow beam
        drawLine(
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFFEF4444).copy(alpha = 0.8f), actorColor.copy(alpha = 0.7f)),
                start = src,
                end = currentBeamEnd
            ),
            start = src,
            end = currentBeamEnd,
            strokeWidth = 6.dp.toPx() * (1f - progress * 0.4f),
            cap = StrokeCap.Round
        )

        // 2. Core high-energy laser conduit (white/cyan energy)
        drawLine(
            color = Color.White.copy(alpha = 0.95f),
            start = src,
            end = currentBeamEnd,
            strokeWidth = 2.dp.toPx(),
            cap = StrokeCap.Round
        )

        // 3. Photon Condensation Rings at destination
        if (progress > 0.4f) {
            val destProgress = ((progress - 0.4f) / 0.6f).coerceIn(0f, 1f)
            val ringRadius = (28.dp.toPx() * (1f - destProgress)).coerceAtLeast(4.dp.toPx())
            val ringAlpha = (1f - destProgress).coerceIn(0f, 1f)

            drawCircle(
                color = actorColor.copy(alpha = ringAlpha * 0.7f),
                radius = ringRadius,
                center = dst,
                style = Stroke(width = 2.dp.toPx())
            )
            drawCircle(
                color = Color.White.copy(alpha = ringAlpha * 0.9f),
                radius = ringRadius * 0.5f,
                center = dst
            )
        }
    }
}

/**
 * Style 2: Mitosis / Fission Ejection Animation:
 * Daughter bud emerges out of Orchestrator, stretches elastically with plasma bridge,
 * then catapults across canvas with motion elongation and settles into place.
 */
@Composable
fun MitosisEjectProjection(
    event: PillProjectionEvent,
    progress: Float,
    modifier: Modifier = Modifier
) {
    val actorColor = Color(event.targetPillConfig.colorArgb)
    val src = Offset(event.sourcePoint.x, event.sourcePoint.y)
    val dst = Offset(event.targetPoint.x, event.targetPoint.y)

    // Interpolate current position along transit
    val currentX = src.x + (dst.x - src.x) * progress
    val currentY = src.y + (dst.y - src.y) * progress

    // Motion stretch during high-velocity flight phase
    val speedFactor = sin(progress * Math.PI.toFloat())
    val stretchScaleX = 1f + speedFactor * 0.35f
    val stretchScaleY = 1f - speedFactor * 0.15f

    val angleRad = atan2(dst.y - src.y, dst.x - src.x)
    val angleDeg = angleRad * 180f / Math.PI.toFloat()

    Box(modifier = modifier.fillMaxSize()) {
        // Elastic plasma bridge connecting bud to orchestrator in initial 35%
        if (progress < 0.4f) {
            val bridgeAlpha = (1f - (progress / 0.4f)).coerceIn(0f, 1f)
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawLine(
                    color = Color(0xFFEF4444).copy(alpha = bridgeAlpha * 0.75f),
                    start = src,
                    end = Offset(currentX, currentY),
                    strokeWidth = 3.5.dp.toPx() * bridgeAlpha,
                    cap = StrokeCap.Round
                )
            }
        }

        // Emerging & Flying Daughter Pill
        Box(
            modifier = Modifier
                .offset { IntOffset(currentX.roundToInt(), currentY.roundToInt()) }
                .rotate(angleDeg)
                .scale(scaleX = stretchScaleX, scaleY = stretchScaleY)
                .rotate(-angleDeg)
                .size(24.dp, 14.dp)
                .background(actorColor, shape = CircleShape)
                .border(1.dp, Color.White.copy(alpha = 0.5f), shape = CircleShape)
        )
    }
}

/**
 * Style 3: Holographic Materialization Animation:
 * Ethereal quantum wireframe and cybernetic scanlines sweep over target location
 * and solidify into the worker pill capsule.
 */
@Composable
fun HolographicMaterializeProjection(
    event: PillProjectionEvent,
    progress: Float,
    modifier: Modifier = Modifier
) {
    val actorColor = Color(event.targetPillConfig.colorArgb)
    val src = Offset(event.sourcePoint.x, event.sourcePoint.y)
    val dst = Offset(event.targetPoint.x, event.targetPoint.y)

    Canvas(modifier = modifier.fillMaxSize()) {
        // 1. Sweeping scan beam from Orchestrator towards destination
        val beamAlpha = (1f - progress * 0.7f).coerceIn(0.1f, 0.6f)
        drawLine(
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFFEF4444).copy(alpha = 0.5f), actorColor.copy(alpha = 0.2f)),
                start = src,
                end = dst
            ),
            start = src,
            end = dst,
            strokeWidth = 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(4f, 4f), 0f)
        )

        // 2. Holographic Targeting Reticle at destination
        val reticleSize = 32.dp.toPx() * (1f - progress * 0.3f)
        val reticleRotation = progress * 180f
        val reticleAlpha = (progress * 1.5f).coerceIn(0f, 1f)

        // Outer reticle corners
        drawCircle(
            color = actorColor.copy(alpha = reticleAlpha * 0.45f),
            radius = reticleSize / 2f,
            center = dst,
            style = Stroke(width = 1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f))
        )

        // Horizontal cybernetic scanlines materializing capsule
        val capsuleWidth = 26.dp.toPx()
        val capsuleHeight = 15.dp.toPx()
        val capsuleRect = androidx.compose.ui.geometry.Rect(
            center = dst,
            radius = capsuleWidth / 2f
        )

        drawRoundRect(
            color = actorColor.copy(alpha = progress * 0.85f),
            topLeft = Offset(dst.x - capsuleWidth / 2f, dst.y - capsuleHeight / 2f),
            size = Size(capsuleWidth, capsuleHeight),
            cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
        )
        drawRoundRect(
            color = Color.White.copy(alpha = (1f - progress * 0.5f).coerceIn(0.3f, 1f)),
            topLeft = Offset(dst.x - capsuleWidth / 2f, dst.y - capsuleHeight / 2f),
            size = Size(capsuleWidth, capsuleHeight),
            cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx()),
            style = Stroke(width = 1.dp.toPx())
        )
    }
}
