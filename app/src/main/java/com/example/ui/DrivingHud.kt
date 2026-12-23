package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ZoomOutMap
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.camera.CameraMode
import com.example.controls.ControlsManager
import com.example.game.HudTelemetry
import com.example.ui.theme.BrakeRed
import com.example.ui.theme.CockpitBorder
import com.example.ui.theme.CockpitSurfaceStrong
import com.example.ui.theme.HudMuted
import com.example.ui.theme.HudWhite
import com.example.ui.theme.ReverseAmber
import com.example.ui.theme.SaffronPrimary
import com.example.ui.theme.SignalCyan
import com.example.ui.theme.SignalMint

@Composable
fun DrivingHud(
    telemetry: HudTelemetry,
    controls: ControlsManager,
    onPauseClick: () -> Unit,
    onSwitchCamera: () -> Unit,
    onCycleDistance: () -> Unit,
    onResetVehicle: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxSize()) {
        // Subtle red screen-edge impact pulse on guardrail bump
        if (telemetry.collisionFlash > 0.02f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                Color.Transparent,
                                BrakeRed.copy(alpha = telemetry.collisionFlash * 0.42f)
                            )
                        )
                    )
            )
        }

        // Safe-area container for all interactive landscape HUD chrome
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            // TOP-LEFT: Pause button + compact live minimap
            Row(
                modifier = Modifier.align(Alignment.TopStart),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                HudIconButton(
                    icon = Icons.Filled.Pause,
                    contentDescription = stringResource(R.string.btn_pause_cd),
                    onClick = onPauseClick,
                    testTag = "pause_button",
                    accentColor = HudWhite
                )
                MiniMapOverlay(
                    vehicleX = telemetry.vehicleX,
                    vehicleZ = telemetry.vehicleZ,
                    vehicleYaw = telemetry.vehicleYaw,
                    activeMap = telemetry.activeMap
                )
            }

            // TOP-CENTER: Sleek automotive digital Speedometer + Gear + FPS
            SpeedTelemetryPill(
                telemetry = telemetry,
                modifier = Modifier.align(Alignment.TopCenter)
            )

            // TOP-RIGHT: Camera Switch, Chase Distance (when chase active), Reset Vehicle
            Row(
                modifier = Modifier.align(Alignment.TopEnd),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (telemetry.cameraMode == CameraMode.THIRD_PERSON) {
                    HudChipButton(
                        icon = Icons.Filled.ZoomOutMap,
                        label = telemetry.chaseDistance.label,
                        contentDescription = stringResource(R.string.btn_distance_cd),
                        onClick = onCycleDistance,
                        testTag = "camera_distance_button",
                        accentColor = SignalMint
                    )
                }
                HudChipButton(
                    icon = Icons.Filled.Cameraswitch,
                    label = if (telemetry.cameraMode == CameraMode.THIRD_PERSON) {
                        stringResource(R.string.cam_chase)
                    } else {
                        stringResource(R.string.cam_top)
                    },
                    contentDescription = stringResource(R.string.btn_camera_cd),
                    onClick = onSwitchCamera,
                    testTag = "camera_switch_button",
                    accentColor = SignalCyan
                )
                HudIconButton(
                    icon = Icons.Filled.Refresh,
                    contentDescription = stringResource(R.string.btn_reset_cd),
                    onClick = onResetVehicle,
                    testTag = "reset_button",
                    accentColor = SaffronPrimary
                )
            }

            // BOTTOM-LEFT: Continuous multi-touch Left / Right Steering Controls
            SteeringPad(
                controls = controls,
                activeInput = telemetry.input,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(bottom = 4.dp)
            )

            // BOTTOM-RIGHT: Continuous multi-touch Reverse / Brake / Accelerator Pedals
            PedalCluster(
                controls = controls,
                activeInput = telemetry.input,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(bottom = 4.dp)
            )
        }
    }
}

@Composable
private fun SpeedTelemetryPill(
    telemetry: HudTelemetry,
    modifier: Modifier = Modifier
) {
    val speedProgress = (telemetry.speedKmh / 126f).coerceIn(0f, 1f)
    val gearColor = when (telemetry.gearLabel) {
        "R" -> ReverseAmber
        "N" -> HudMuted
        "5" -> BrakeRed
        else -> SaffronPrimary
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(CockpitSurfaceStrong)
            .border(1.dp, CockpitBorder, RoundedCornerShape(16.dp))
            .padding(horizontal = 16.dp, vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Gear badge
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = stringResource(R.string.hud_gear),
                    style = MaterialTheme.typography.labelSmall,
                    color = HudMuted
                )
                Text(
                    text = telemetry.gearLabel,
                    style = MaterialTheme.typography.titleLarge,
                    color = gearColor
                )
            }

            // Digital Speedometer
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = telemetry.speedKmh.toString().padStart(3, '0'),
                    style = MaterialTheme.typography.displaySmall.copy(
                        fontSize = 30.sp,
                        fontFeatureSettings = "tnum"
                    ),
                    color = if (telemetry.isBraking) BrakeRed else HudWhite
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.unit_kmh),
                    style = MaterialTheme.typography.labelSmall,
                    color = HudMuted,
                    modifier = Modifier.padding(bottom = 5.dp)
                )
            }

            // Top Speed / FPS micro-stats
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "${stringResource(R.string.hud_best)} ${telemetry.bestSpeedKmh}",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = SignalCyan
                )
                Text(
                    text = "${telemetry.fps} FPS",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (telemetry.fps >= 45) SignalMint else ReverseAmber
                )
            }
        }

        Spacer(modifier = Modifier.height(5.dp))

        // Compact RPM / speed progress bar
        Box(
            modifier = Modifier
                .width(192.dp)
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(Color(0x33FFFFFF))
        ) {
            Box(
                modifier = Modifier
                    .width((192f * speedProgress).dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(
                        Brush.horizontalGradient(
                            listOf(SignalMint, SaffronPrimary, BrakeRed)
                        )
                    )
            )
        }
    }
}

@Composable
private fun HudIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    testTag: String,
    accentColor: Color
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .testTag(testTag)
            .size(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(CockpitSurfaceStrong)
            .border(1.dp, CockpitBorder, RoundedCornerShape(14.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = accentColor),
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = accentColor,
            modifier = Modifier.size(24.dp)
        )
    }
}

@Composable
private fun HudChipButton(
    icon: ImageVector,
    label: String,
    contentDescription: String,
    onClick: () -> Unit,
    testTag: String,
    accentColor: Color
) {
    val interactionSource = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .testTag(testTag)
            .height(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(CockpitSurfaceStrong)
            .border(1.dp, CockpitBorder, RoundedCornerShape(14.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = accentColor),
                onClick = onClick
            )
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = accentColor,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = HudWhite
        )
    }
}
