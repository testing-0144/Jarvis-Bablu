package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.model.OrbColorOption
import com.example.model.OrbState
import com.example.ui.theme.LocalBabluColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun BabluOrb(
    orbState: OrbState,
    orbColor: OrbColorOption,
    rmsLevel: Float,
    assistantName: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 220.dp
) {
    val ext = LocalBabluColors.current
    val basePrimary = Color(orbColor.primaryHex)
    val baseSecondary = Color(orbColor.secondaryHex)

    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.94f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "orb_press_scale"
    )

    val targetRingColor = when (orbState) {
        OrbState.OFFLINE -> MaterialTheme.colorScheme.onSurfaceVariant
        OrbState.THINKING -> ext.goldAccent
        else -> basePrimary
    }

    val ringColor by animateColorAsState(
        targetValue = targetRingColor,
        animationSpec = tween(durationMillis = 450, easing = FastOutSlowInEasing),
        label = "orb_ring_color"
    )

    val secondaryGlowColor by animateColorAsState(
        targetValue = when (orbState) {
            OrbState.THINKING -> basePrimary
            OrbState.SPEAKING -> ext.success
            OrbState.OFFLINE -> MaterialTheme.colorScheme.outline
            else -> baseSecondary
        },
        animationSpec = tween(durationMillis = 450, easing = FastOutSlowInEasing),
        label = "orb_secondary_color"
    )

    val targetAmplitude = when (orbState) {
        OrbState.LISTENING -> 0.58f + rmsLevel.coerceIn(0f, 1f) * 0.42f
        OrbState.SPEAKING -> 0.78f
        OrbState.THINKING -> 0.44f
        OrbState.IDLE -> 0.24f
        OrbState.OFFLINE -> 0.12f
    }

    val smoothAmp by animateFloatAsState(
        targetValue = targetAmplitude,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "orb_bar_amplitude"
    )

    val haloAlpha by animateFloatAsState(
        targetValue = when (orbState) {
            OrbState.LISTENING -> 0.46f + rmsLevel * 0.16f
            OrbState.SPEAKING -> 0.44f
            OrbState.THINKING -> 0.36f
            OrbState.IDLE -> 0.26f
            OrbState.OFFLINE -> 0.10f
        },
        animationSpec = tween(durationMillis = 400),
        label = "orb_halo_alpha"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "orb_motion")

    val breathScale by infiniteTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (orbState) {
                    OrbState.LISTENING -> 620
                    OrbState.SPEAKING -> 480
                    OrbState.THINKING -> 820
                    else -> 2200
                },
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orb_breath"
    )

    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orb_wave_phase"
    )

    val orbitDegrees by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orb_orbit_deg"
    )

    val rippleProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orb_ripple"
    )

    val orbitBlend by animateFloatAsState(
        targetValue = if (orbState == OrbState.THINKING) 1f else 0f,
        animationSpec = tween(durationMillis = 350),
        label = "orb_orbit_blend"
    )

    val rippleBlend by animateFloatAsState(
        targetValue = if (orbState == OrbState.LISTENING || orbState == OrbState.SPEAKING) 1f else 0f,
        animationSpec = tween(durationMillis = 350),
        label = "orb_ripple_blend"
    )

    val dynamicBoost = if (orbState == OrbState.LISTENING) rmsLevel * 0.14f else 0f

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = pressScale
                scaleY = pressScale
            }
            .clip(CircleShape)
            .semantics { contentDescription = "$assistantName orb status: ${orbState.label}" }
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true, color = ringColor),
                onClick = onClick
            )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val minDim = this.size.minDimension
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val baseRadius = minDim * 0.34f * (breathScale + dynamicBoost)

            // Ambient Material radial glow
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        ringColor.copy(alpha = haloAlpha),
                        secondaryGlowColor.copy(alpha = haloAlpha * 0.32f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = minDim * 0.50f
                ),
                radius = minDim * 0.50f,
                center = center
            )

            // Listening / Speaking concentric sonar ripples
            if (rippleBlend > 0.01f) {
                listOf(rippleProgress, (rippleProgress + 0.5f) % 1f).forEach { progress ->
                    val rippleRadius = baseRadius + (minDim * 0.14f * progress)
                    val alpha = (1f - progress) * 0.42f * rippleBlend
                    drawCircle(
                        color = ringColor.copy(alpha = alpha),
                        radius = rippleRadius,
                        center = center,
                        style = Stroke(width = minDim * 0.016f)
                    )
                }
            }

            // Inner deep navy orb disc
            drawCircle(
                color = Color(0xFF091426),
                radius = baseRadius * 0.94f,
                center = center
            )

            // Subtle inner rim highlight
            drawCircle(
                color = ringColor.copy(alpha = 0.18f),
                radius = baseRadius * 0.88f,
                center = center,
                style = Stroke(width = minDim * 0.008f)
            )

            // Main glowing ring
            rotate(degrees = orbitDegrees * orbitBlend, pivot = center) {
                drawCircle(
                    brush = Brush.sweepGradient(
                        colors = listOf(
                            ringColor,
                            secondaryGlowColor,
                            ringColor.copy(alpha = 0.72f),
                            ringColor
                        )
                    ),
                    radius = baseRadius,
                    center = center,
                    style = Stroke(width = minDim * 0.044f, cap = StrokeCap.Round)
                )
            }

            // Three animated sound-wave bars inside
            val barWidth = minDim * 0.048f
            val barGap = minDim * 0.080f
            val waveSpeedBoost = if (orbState == OrbState.SPEAKING) 1.4f else 1f
            val barHeights = listOf(
                minDim * (0.13f + smoothAmp * 0.16f * (0.5f + 0.5f * sin(wavePhase * waveSpeedBoost))),
                minDim * (0.21f + smoothAmp * 0.21f * (0.5f + 0.5f * sin(wavePhase * waveSpeedBoost + 1.15f))),
                minDim * (0.13f + smoothAmp * 0.16f * (0.5f + 0.5f * sin(wavePhase * waveSpeedBoost + 2.3f)))
            )

            barHeights.forEachIndexed { idx, h ->
                val xOffset = (idx - 1) * barGap
                drawRoundRect(
                    color = if (orbState == OrbState.THINKING) basePrimary else ringColor,
                    topLeft = Offset(center.x + xOffset - barWidth / 2f, center.y - h / 2f),
                    size = Size(barWidth, h),
                    cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
                )
            }

            // Signature small gold dot accent ("eye") — steady in idle, orbiting smoothly while thinking
            val baseAngleRad = -PI / 4.0
            val orbitOffsetRad = (orbitDegrees * (PI / 180.0)) * orbitBlend
            val dotAngle = baseAngleRad + orbitOffsetRad
            val dotCenter = Offset(
                x = center.x + (baseRadius * cos(dotAngle)).toFloat(),
                y = center.y + (baseRadius * sin(dotAngle)).toFloat()
            )
            drawCircle(
                color = Color(0xFF091426),
                radius = minDim * 0.048f,
                center = dotCenter
            )
            drawCircle(
                color = ext.goldAccent,
                radius = minDim * 0.034f,
                center = dotCenter
            )
        }
    }
}
