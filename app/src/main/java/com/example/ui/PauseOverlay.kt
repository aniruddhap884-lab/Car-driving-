package com.example.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.camera.CameraMode
import com.example.camera.ChaseDistance
import com.example.world.GameMapId
import com.example.world.GraphicsQuality
import com.example.ui.theme.AsphaltNight
import com.example.ui.theme.AsphaltTextDark
import com.example.ui.theme.CockpitBorder
import com.example.ui.theme.CockpitSlate
import com.example.ui.theme.HudMuted
import com.example.ui.theme.HudWhite
import com.example.ui.theme.SaffronPrimary
import com.example.ui.theme.SignalCyan

@Composable
fun PauseOverlay(
    cameraMode: CameraMode,
    chaseDistance: ChaseDistance,
    graphicsQuality: GraphicsQuality,
    activeMap: GameMapId,
    onResume: () -> Unit,
    onResetToStart: () -> Unit,
    onSelectCameraMode: (CameraMode) -> Unit,
    onSelectChaseDistance: (ChaseDistance) -> Unit,
    onSelectGraphicsQuality: (GraphicsQuality) -> Unit,
    onSelectMap: (GameMapId) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(AsphaltNight.copy(alpha = 0.72f))
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 500.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(CockpitSlate.copy(alpha = 0.96f))
                .border(1.2.dp, CockpitBorder, RoundedCornerShape(22.dp))
                .padding(horizontal = 24.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.pause_title),
                    style = MaterialTheme.typography.displaySmall,
                    color = HudWhite
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(SaffronPrimary.copy(alpha = 0.2f))
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = stringResource(R.string.phase_badge),
                        style = MaterialTheme.typography.labelSmall,
                        color = SaffronPrimary
                    )
                }
            }

            // Map Selector (Test Track / Kolkata)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.pause_map_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = HudMuted
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GameMapId.entries.forEach { map ->
                        PauseOptionChip(
                            label = if (map == GameMapId.TEST_TRACK) {
                                stringResource(R.string.map_test_track)
                            } else {
                                stringResource(R.string.map_kolkata)
                            },
                            selected = map == activeMap,
                            accent = SignalCyan,
                            testTag = "pause_map_${map.name.lowercase()}",
                            onClick = { onSelectMap(map) }
                        )
                    }
                }
            }

            // Camera Mode Selector
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.pause_camera_mode),
                    style = MaterialTheme.typography.labelMedium,
                    color = HudMuted
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CameraMode.entries.forEach { mode ->
                        val selected = mode == cameraMode
                        PauseOptionChip(
                            label = if (mode == CameraMode.THIRD_PERSON) {
                                stringResource(R.string.cam_chase)
                            } else {
                                stringResource(R.string.cam_top)
                            },
                            selected = selected,
                            accent = SignalCyan,
                            testTag = "pause_cam_${mode.name.lowercase()}",
                            onClick = { onSelectCameraMode(mode) }
                        )
                    }
                }
            }

            // Chase Camera Distance Selector
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.pause_camera_distance),
                    style = MaterialTheme.typography.labelMedium,
                    color = HudMuted
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChaseDistance.entries.forEach { dist ->
                        val selected = dist == chaseDistance
                        PauseOptionChip(
                            label = dist.label,
                            selected = selected,
                            accent = SaffronPrimary,
                            testTag = "pause_dist_${dist.name.lowercase()}",
                            onClick = { onSelectChaseDistance(dist) }
                        )
                    }
                }
            }

            // Graphics Quality Selector
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.pause_graphics_quality),
                    style = MaterialTheme.typography.labelMedium,
                    color = HudMuted
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GraphicsQuality.entries.forEach { preset ->
                        PauseOptionChip(
                            label = preset.label,
                            selected = preset == graphicsQuality,
                            accent = com.example.ui.theme.SignalMint,
                            testTag = "pause_gfx_${preset.name.lowercase()}",
                            onClick = { onSelectGraphicsQuality(preset) }
                        )
                    }
                }
            }

            Text(
                text = stringResource(R.string.pause_controls_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = HudMuted
            )

            Spacer(modifier = Modifier.height(2.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onResetToStart,
                    modifier = Modifier
                        .testTag("pause_reset_button")
                        .weight(1f)
                        .height(48.dp),
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = null,
                        tint = SaffronPrimary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.btn_reset_car),
                        style = MaterialTheme.typography.labelLarge,
                        color = HudWhite
                    )
                }

                Button(
                    onClick = onResume,
                    modifier = Modifier
                        .testTag("resume_button")
                        .weight(1.2f)
                        .height(48.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SaffronPrimary,
                        contentColor = AsphaltTextDark
                    )
                ) {
                    Icon(
                        imageVector = Icons.Filled.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.btn_resume),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

@Composable
private fun PauseOptionChip(
    label: String,
    selected: Boolean,
    accent: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .testTag(testTag)
            .height(48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) accent.copy(alpha = 0.24f) else Color(0x22FFFFFF))
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) accent else CockpitBorder,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) HudWhite else HudMuted
        )
    }
}
