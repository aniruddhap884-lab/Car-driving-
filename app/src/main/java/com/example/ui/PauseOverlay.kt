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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import com.example.traffic.AudioSettings
import com.example.traffic.TrafficDensity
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
import com.example.ui.theme.SignalMint

@Composable
fun PauseOverlay(
    cameraMode: CameraMode,
    chaseDistance: ChaseDistance,
    graphicsQuality: GraphicsQuality,
    activeMap: GameMapId,
    trafficDensity: TrafficDensity,
    audioSettings: AudioSettings,
    cameraSensitivity: Float,
    onResume: () -> Unit,
    onResetToStart: () -> Unit,
    onSelectCameraMode: (CameraMode) -> Unit,
    onSelectChaseDistance: (ChaseDistance) -> Unit,
    onSelectGraphicsQuality: (GraphicsQuality) -> Unit,
    onSelectMap: (GameMapId) -> Unit,
    onSelectTrafficDensity: (TrafficDensity) -> Unit,
    onUpdateAudioSettings: (AudioSettings) -> Unit,
    onUpdateCameraSensitivity: (Float) -> Unit,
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
                .widthIn(max = 540.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(CockpitSlate.copy(alpha = 0.96f))
                .border(1.2.dp, CockpitBorder, RoundedCornerShape(22.dp))
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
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
                            accent = SignalMint,
                            testTag = "pause_gfx_${preset.name.lowercase()}",
                            onClick = { onSelectGraphicsQuality(preset) }
                        )
                    }
                }
            }

            // AI Traffic Density Selector (independent of Graphics Quality)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.pause_traffic_density),
                    style = MaterialTheme.typography.labelMedium,
                    color = HudMuted
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TrafficDensity.entries.forEach { preset ->
                        PauseOptionChip(
                            label = preset.label,
                            selected = preset == trafficDensity,
                            accent = SaffronPrimary,
                            testTag = "pause_traffic_${preset.name.lowercase()}",
                            onClick = { onSelectTrafficDensity(preset) }
                        )
                    }
                }
            }

            // Living City Audio & Volume Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.pause_audio_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = HudMuted
                )
                Row(
                    modifier = Modifier
                        .testTag("pause_audio_mute")
                        .height(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (audioSettings.muted) Color(0x28EF4444) else SignalCyan.copy(alpha = 0.22f)
                        )
                        .border(
                            width = 1.2.dp,
                            color = if (audioSettings.muted) Color(0xFFEF4444) else SignalCyan,
                            shape = RoundedCornerShape(10.dp)
                        )
                        .clickable {
                            onUpdateAudioSettings(audioSettings.copy(muted = !audioSettings.muted))
                        }
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = if (audioSettings.muted) {
                            Icons.AutoMirrored.Filled.VolumeOff
                        } else {
                            Icons.AutoMirrored.Filled.VolumeUp
                        },
                        contentDescription = null,
                        tint = HudWhite,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = if (audioSettings.muted) {
                            stringResource(R.string.audio_muted)
                        } else {
                            stringResource(R.string.audio_sound_on)
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = HudWhite
                    )
                }
            }

            if (!audioSettings.muted) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0x18FFFFFF))
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    AudioVolumeSliderRow(
                        label = stringResource(R.string.audio_master),
                        value = audioSettings.masterVolume,
                        testTag = "audio_slider_master",
                        accent = SignalCyan,
                        onValueChange = { onUpdateAudioSettings(audioSettings.copy(masterVolume = it)) }
                    )
                    AudioVolumeSliderRow(
                        label = stringResource(R.string.audio_engine),
                        value = audioSettings.engineVolume,
                        testTag = "audio_slider_engine",
                        accent = SaffronPrimary,
                        onValueChange = { onUpdateAudioSettings(audioSettings.copy(engineVolume = it)) }
                    )
                    AudioVolumeSliderRow(
                        label = stringResource(R.string.audio_ambience),
                        value = audioSettings.ambienceVolume,
                        testTag = "audio_slider_ambience",
                        accent = SignalMint,
                        onValueChange = { onUpdateAudioSettings(audioSettings.copy(ambienceVolume = it)) }
                    )
                }
            }

            // Over-the-shoulder look sensitivity slider
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0x18FFFFFF))
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.pause_camera_sensitivity),
                        style = MaterialTheme.typography.labelSmall,
                        color = HudMuted,
                        modifier = Modifier.width(108.dp)
                    )
                    Slider(
                        value = cameraSensitivity,
                        onValueChange = onUpdateCameraSensitivity,
                        valueRange = 0.4f..2.2f,
                        modifier = Modifier
                            .testTag("camera_sensitivity_slider")
                            .weight(1f)
                            .height(48.dp),
                        colors = SliderDefaults.colors(
                            thumbColor = SignalCyan,
                            activeTrackColor = SignalCyan,
                            inactiveTrackColor = Color(0x33FFFFFF)
                        )
                    )
                    Text(
                        text = "${(cameraSensitivity * 100).toInt()}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = HudWhite,
                        modifier = Modifier.width(38.dp)
                    )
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

@Composable
private fun AudioVolumeSliderRow(
    label: String,
    value: Float,
    testTag: String,
    accent: Color,
    onValueChange: (Float) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = HudMuted,
            modifier = Modifier.width(64.dp)
        )
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = 0f..1f,
            modifier = Modifier
                .testTag(testTag)
                .weight(1f)
                .height(48.dp),
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = Color(0x33FFFFFF)
            )
        )
        Text(
            text = "${(value * 100).toInt()}%",
            style = MaterialTheme.typography.labelSmall,
            color = HudWhite,
            modifier = Modifier.width(36.dp)
        )
    }
}
