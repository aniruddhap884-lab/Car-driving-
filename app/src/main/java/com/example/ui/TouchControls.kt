package com.example.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.controls.ControlsManager
import com.example.controls.InputState
import com.example.ui.theme.BrakeRed
import com.example.ui.theme.BrakeRedDeep
import com.example.ui.theme.CockpitBorder
import com.example.ui.theme.CockpitSurface
import com.example.ui.theme.HudMuted
import com.example.ui.theme.HudWhite
import com.example.ui.theme.ReverseAmber
import com.example.ui.theme.SaffronBright
import com.example.ui.theme.SaffronDeep
import com.example.ui.theme.SaffronPrimary
import com.example.ui.theme.SignalCyan
import com.example.ui.theme.SignalMint

/**
 * Ergonomic continuous multi-touch Steering pad (bottom-left).
 * Supports holding AND smoothly sliding thumb between left and right arrows.
 */
@Composable
fun SteeringPad(
    controls: ControlsManager,
    activeInput: InputState,
    modifier: Modifier = Modifier
) {
    var localLeft by remember { mutableStateOf(false) }
    var localRight by remember { mutableStateOf(false) }
    val leftDesc = stringResource(R.string.steer_left_cd)
    val rightDesc = stringResource(R.string.steer_right_cd)

    DisposableEffect(Unit) {
        onDispose { controls.updateTouchSteering(false, false) }
    }

    Box(
        modifier = modifier
            .testTag("steering_pad")
            .pointerInput(controls) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        val midX = size.width * 0.5f
                        var anyLeft = false
                        var anyRight = false
                        for (change in event.changes) {
                            if (change.pressed) {
                                if (change.position.x < midX) {
                                    anyLeft = true
                                } else {
                                    anyRight = true
                                }
                                change.consume()
                            }
                        }
                        if (anyLeft != localLeft || anyRight != localRight) {
                            localLeft = anyLeft
                            localRight = anyRight
                            controls.updateTouchSteering(anyLeft, anyRight)
                        }
                    }
                }
            }
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SteerKeyVisual(
                isPressed = localLeft || activeInput.steerLeft,
                isLeft = true,
                description = leftDesc,
                testTag = "steer_left_button"
            )
            SteerKeyVisual(
                isPressed = localRight || activeInput.steerRight,
                isLeft = false,
                description = rightDesc,
                testTag = "steer_right_button"
            )
        }
    }
}

@Composable
private fun SteerKeyVisual(
    isPressed: Boolean,
    isLeft: Boolean,
    description: String,
    testTag: String
) {
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.93f else 1f,
        animationSpec = tween(durationMillis = 65),
        label = "steer_scale"
    )
    val borderColor by animateColorAsState(
        targetValue = if (isPressed) SignalCyan else CockpitBorder,
        animationSpec = tween(durationMillis = 80),
        label = "steer_border"
    )
    val bgTop by animateColorAsState(
        targetValue = if (isPressed) SignalCyan.copy(alpha = 0.34f) else CockpitSurface,
        animationSpec = tween(durationMillis = 80),
        label = "steer_bg"
    )

    Box(
        modifier = Modifier
            .testTag(testTag)
            .semantics { contentDescription = description }
            .scale(scale)
            .size(width = 76.dp, height = 72.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.verticalGradient(
                    listOf(bgTop, Color(0xD90A1322))
                )
            )
            .border(width = if (isPressed) 2.2.dp else 1.2.dp, color = borderColor, shape = RoundedCornerShape(18.dp)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (isLeft) Icons.AutoMirrored.Filled.KeyboardArrowLeft else Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = description,
            tint = if (isPressed) HudWhite else SignalCyan,
            modifier = Modifier.size(44.dp)
        )
    }
}

/**
 * Sculpted automotive multi-touch Pedal Cluster (bottom-right):
 * Reverse, Brake, and Accelerator pedals support simultaneous hold with steering.
 */
@Composable
fun PedalCluster(
    controls: ControlsManager,
    activeInput: InputState,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.testTag("pedal_cluster"),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        TouchPedal(
            label = stringResource(R.string.pedal_reverse),
            width = 58.dp,
            height = 70.dp,
            accentColor = ReverseAmber,
            pressedFill = ReverseAmber.copy(alpha = 0.36f),
            isExternallyActive = activeInput.reverse,
            testTag = "reverse_pedal",
            onPressedChange = { controls.setTouchReverse(it) }
        )
        TouchPedal(
            label = stringResource(R.string.pedal_brake),
            width = 70.dp,
            height = 84.dp,
            accentColor = BrakeRed,
            pressedFill = BrakeRedDeep.copy(alpha = 0.55f),
            isExternallyActive = activeInput.brake,
            testTag = "brake_pedal",
            onPressedChange = { controls.setTouchBrake(it) }
        )
        TouchPedal(
            label = stringResource(R.string.pedal_gas),
            width = 76.dp,
            height = 108.dp,
            accentColor = SaffronBright,
            pressedFill = SaffronDeep.copy(alpha = 0.55f),
            glowStripeColor = SignalMint,
            isExternallyActive = activeInput.throttle,
            testTag = "gas_pedal",
            onPressedChange = { controls.setTouchThrottle(it) }
        )
    }
}

@Composable
private fun TouchPedal(
    label: String,
    width: Dp,
    height: Dp,
    accentColor: Color,
    pressedFill: Color,
    isExternallyActive: Boolean,
    testTag: String,
    glowStripeColor: Color = accentColor,
    onPressedChange: (Boolean) -> Unit
) {
    var localPressed by remember { mutableStateOf(false) }
    val active = localPressed || isExternallyActive

    DisposableEffect(Unit) {
        onDispose { onPressedChange(false) }
    }

    val scale by animateFloatAsState(
        targetValue = if (active) 0.94f else 1f,
        animationSpec = tween(durationMillis = 60),
        label = "pedal_scale"
    )
    val borderColor by animateColorAsState(
        targetValue = if (active) accentColor else CockpitBorder,
        animationSpec = tween(durationMillis = 70),
        label = "pedal_border"
    )

    Box(
        modifier = Modifier
            .testTag(testTag)
            .semantics { contentDescription = label }
            .scale(scale)
            .size(width = width, height = height)
            .clip(RoundedCornerShape(16.dp))
            .background(
                Brush.verticalGradient(
                    if (active) listOf(pressedFill, Color(0xEC0C1524))
                    else listOf(Color(0xD9162236), Color(0xE80A1220))
                )
            )
            .border(
                width = if (active) 2.2.dp else 1.2.dp,
                color = borderColor,
                shape = RoundedCornerShape(16.dp)
            )
            .pointerInput(onPressedChange) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        val down = event.changes.any { it.pressed }
                        for (change in event.changes) {
                            if (change.pressed) change.consume()
                        }
                        if (down != localPressed) {
                            localPressed = down
                            onPressedChange(down)
                        }
                    }
                }
            }
            .padding(vertical = 10.dp, horizontal = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Top accent status LED bar
            Box(
                modifier = Modifier
                    .width(width * 0.48f)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (active) glowStripeColor else accentColor.copy(alpha = 0.45f))
            )

            // Sculpted pedal grip treads
            Canvas(
                modifier = Modifier
                    .width(width * 0.56f)
                    .height(height * 0.36f)
            ) {
                val lines = 3
                val gap = size.height / (lines + 1)
                val barColor = if (active) accentColor.copy(alpha = 0.9f) else HudMuted.copy(alpha = 0.38f)
                for (i in 1..lines) {
                    val y = gap * i
                    drawRoundRect(
                        color = barColor,
                        topLeft = Offset(0f, y - 2.dp.toPx()),
                        size = Size(size.width, 4.dp.toPx()),
                        cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                    )
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (active) HudWhite else if (label == "GAS") SaffronPrimary else accentColor
            )
        }
    }
}
