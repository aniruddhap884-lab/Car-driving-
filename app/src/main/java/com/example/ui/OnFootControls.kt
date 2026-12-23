package com.example.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DirectionsRun
import androidx.compose.material.icons.automirrored.filled.DirectionsWalk
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.controls.ControlsManager
import com.example.controls.InputState
import com.example.ui.theme.AsphaltTextDark
import com.example.ui.theme.CockpitBorder
import com.example.ui.theme.CockpitSurface
import com.example.ui.theme.CockpitSurfaceStrong
import com.example.ui.theme.HudMuted
import com.example.ui.theme.HudWhite
import com.example.ui.theme.SaffronPrimary
import com.example.ui.theme.SignalCyan
import com.example.ui.theme.SignalMint
import kotlin.math.hypot

/**
 * Pure analog joystick normalization math tested across screen densities.
 */
object JoystickMath {
    fun normalizeThumbOffset(
        dxPx: Float,
        dyPx: Float,
        maxRadiusPx: Float,
        deadZone: Float = 0.08f
    ): Pair<Float, Float> {
        if (maxRadiusPx <= 0.001f) return 0f to 0f
        val rawX = dxPx / maxRadiusPx
        // Screen Y goes down (+), gameplay forward moveY goes up (+)
        val rawY = -dyPx / maxRadiusPx
        val mag = hypot(rawX, rawY)
        if (mag < deadZone) return 0f to 0f
        val clampedMag = mag.coerceAtMost(1f)
        val rescaled = ((clampedMag - deadZone) / (1f - deadZone)).coerceIn(0f, 1f)
        return (rawX / mag * rescaled) to (rawY / mag * rescaled)
    }
}

/**
 * Transparent right-side touch area allowing the player to orbit the third-person
 * over-the-shoulder camera smoothly by sliding a thumb anywhere on the right half.
 */
@Composable
fun CameraLookPad(
    controls: ControlsManager,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val radPerPx = with(density) { 0.0052f / this.density }

    Box(
        modifier = modifier
            .testTag("camera_look_pad")
            .fillMaxHeight()
            .pointerInput(controls, radPerPx) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    controls.addCameraLookDelta(
                        dxRadiansUnit = dragAmount.x * radPerPx,
                        dyRadiansUnit = dragAmount.y * radPerPx
                    )
                }
            }
    )
}

/**
 * Smooth multi-touch analog Virtual Joystick (bottom-left) for walking and sprinting.
 */
@Composable
fun VirtualJoystickPad(
    controls: ControlsManager,
    modifier: Modifier = Modifier
) {
    var knobNormX by remember { mutableFloatStateOf(0f) }
    var knobNormY by remember { mutableFloatStateOf(0f) }
    var activeTouch by remember { mutableStateOf(false) }
    val cd = stringResource(R.string.joystick_cd)

    DisposableEffect(Unit) {
        onDispose { controls.setTouchJoystick(0f, 0f) }
    }

    Box(
        modifier = modifier
            .testTag("virtual_joystick")
            .semantics { contentDescription = cd }
            .size(136.dp)
            .pointerInput(controls) {
                awaitPointerEventScope {
                    val maxRadiusPx = size.width * 0.36f
                    val centerX = size.width * 0.5f
                    val centerY = size.height * 0.5f
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        val activeChange = event.changes.firstOrNull { it.pressed }
                        if (activeChange != null) {
                            activeTouch = true
                            val dx = activeChange.position.x - centerX
                            val dy = activeChange.position.y - centerY
                            val dist = hypot(dx, dy)
                            val clampedDist = dist.coerceAtMost(maxRadiusPx)
                            val scale = if (dist > 0.001f) clampedDist / maxRadiusPx / dist else 0f
                            knobNormX = dx * scale
                            knobNormY = dy * scale
                            val (mx, my) = JoystickMath.normalizeThumbOffset(dx, dy, maxRadiusPx)
                            controls.setTouchJoystick(mx, my)
                            activeChange.consume()
                        } else if (activeTouch) {
                            activeTouch = false
                            knobNormX = 0f
                            knobNormY = 0f
                            controls.setTouchJoystick(0f, 0f)
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val radius = size.minDimension * 0.46f
            val center = Offset(size.width * 0.5f, size.height * 0.5f)
            drawCircle(
                color = CockpitSurfaceStrong,
                radius = radius,
                center = center
            )
            drawCircle(
                color = if (activeTouch) SignalCyan else CockpitBorder,
                radius = radius,
                center = center,
                style = Stroke(width = if (activeTouch) 2.2.dp.toPx() else 1.4.dp.toPx())
            )
            drawCircle(
                color = CockpitBorder.copy(alpha = 0.45f),
                radius = radius * 0.55f,
                center = center,
                style = Stroke(width = 1.dp.toPx())
            )

            val travel = size.minDimension * 0.32f
            val thumbCenter = Offset(
                center.x + knobNormX * travel,
                center.y + knobNormY * travel
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        if (activeTouch) SaffronPrimary else SignalCyan,
                        if (activeTouch) SaffronPrimary.copy(alpha = 0.65f) else CockpitSurface
                    ),
                    center = thumbCenter,
                    radius = 28.dp.toPx()
                ),
                radius = 24.dp.toPx(),
                center = thumbCenter
            )
            drawCircle(
                color = HudWhite.copy(alpha = 0.85f),
                radius = 24.dp.toPx(),
                center = thumbCenter,
                style = Stroke(width = 1.5.dp.toPx())
            )
        }
    }
}

/**
 * Right-hand on-foot action cluster: Context Interact prompt, Run toggle, and Jump button.
 */
@Composable
fun OnFootActionCluster(
    controls: ControlsManager,
    activeInput: InputState,
    contextPrompt: String?,
    onContextInteract: () -> Unit,
    modifier: Modifier = Modifier
) {
    val runBg by animateColorAsState(
        targetValue = if (activeInput.runActive) SignalMint.copy(alpha = 0.30f) else CockpitSurfaceStrong,
        label = "run_bg"
    )
    val runBorder by animateColorAsState(
        targetValue = if (activeInput.runActive) SignalMint else CockpitBorder,
        label = "run_border"
    )

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (contextPrompt != null) {
            val interactSource = remember { MutableInteractionSource() }
            Row(
                modifier = Modifier
                    .testTag("interact_button")
                    .height(52.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(SaffronPrimary)
                    .border(1.5.dp, HudWhite.copy(alpha = 0.65f), RoundedCornerShape(16.dp))
                    .clickable(
                        interactionSource = interactSource,
                        indication = ripple(color = AsphaltTextDark),
                        onClick = onContextInteract
                    )
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.TouchApp,
                    contentDescription = contextPrompt,
                    tint = AsphaltTextDark,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = contextPrompt,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = AsphaltTextDark
                )
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // RUN / WALK toggle
            val runSource = remember { MutableInteractionSource() }
            Row(
                modifier = Modifier
                    .testTag("run_toggle_button")
                    .height(58.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(runBg)
                    .border(1.5.dp, runBorder, RoundedCornerShape(16.dp))
                    .clickable(
                        interactionSource = runSource,
                        indication = ripple(color = SignalMint),
                        onClick = { controls.toggleTouchRun() }
                    )
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = if (activeInput.runActive) {
                        Icons.AutoMirrored.Filled.DirectionsRun
                    } else {
                        Icons.AutoMirrored.Filled.DirectionsWalk
                    },
                    contentDescription = stringResource(R.string.btn_run_cd),
                    tint = if (activeInput.runActive) SignalMint else HudWhite,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = if (activeInput.runActive) {
                        stringResource(R.string.action_sprint)
                    } else {
                        stringResource(R.string.action_walk)
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = if (activeInput.runActive) SignalMint else HudMuted
                )
            }

            // JUMP action button
            val jumpSource = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .testTag("jump_button")
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(CockpitSurfaceStrong)
                    .border(1.6.dp, SignalCyan, CircleShape)
                    .clickable(
                        interactionSource = jumpSource,
                        indication = ripple(color = SignalCyan),
                        onClick = { controls.triggerJump() }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        imageVector = Icons.Filled.ArrowUpward,
                        contentDescription = stringResource(R.string.btn_jump_cd),
                        tint = SignalCyan,
                        modifier = Modifier.size(24.dp)
                    )
                    Text(
                        text = stringResource(R.string.action_jump),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = HudWhite
                    )
                }
            }
        }
    }
}
