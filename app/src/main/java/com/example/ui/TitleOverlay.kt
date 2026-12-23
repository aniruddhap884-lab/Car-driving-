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
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.theme.AsphaltNight
import com.example.ui.theme.AsphaltTextDark
import com.example.ui.theme.HudMuted
import com.example.ui.theme.HudWhite
import com.example.ui.theme.SaffronBright
import com.example.ui.theme.SaffronPrimary
import com.example.ui.theme.SignalCyan
import com.example.world.GameMapId

/**
 * Clean landscape title overlay floating over the live orbiting 3D Breeze S4
 * on the active map (Test Track or Kolkata City) so players immediately see the world.
 */
@Composable
fun TitleOverlay(
    bestSpeedKmh: Int,
    activeMap: GameMapId,
    onSelectMap: (GameMapId) -> Unit,
    onDriveClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.horizontalGradient(
                    colorStops = arrayOf(
                        0.0f to AsphaltNight.copy(alpha = 0.78f),
                        0.48f to AsphaltNight.copy(alpha = 0.28f),
                        1.0f to Color.Transparent
                    )
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 32.dp, vertical = 24.dp)
    ) {
        Column(
            modifier = Modifier.align(Alignment.CenterStart),
            verticalArrangement = Arrangement.Center
        ) {
            // Subtle phase pill
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(SaffronPrimary.copy(alpha = 0.22f))
                    .border(1.dp, SaffronBright.copy(alpha = 0.65f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            ) {
                Text(
                    text = stringResource(R.string.phase_badge),
                    style = MaterialTheme.typography.labelSmall,
                    color = SaffronBright
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Bold automotive wordmark
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .width(6.dp)
                        .height(48.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(
                            Brush.verticalGradient(listOf(SaffronBright, SignalCyan))
                        )
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = stringResource(R.string.app_name).uppercase(),
                        style = MaterialTheme.typography.displayLarge.copy(
                            fontSize = 46.sp,
                            letterSpacing = 3.sp
                        ),
                        color = HudWhite
                    )
                    Text(
                        text = stringResource(R.string.game_subtitle),
                        style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 2.sp),
                        color = SignalCyan
                    )
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Map selection row: TEST TRACK | KOLKATA
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GameMapId.entries.forEach { map ->
                    val selected = map == activeMap
                    val label = if (map == GameMapId.TEST_TRACK) {
                        stringResource(R.string.map_test_track)
                    } else {
                        stringResource(R.string.map_kolkata)
                    }
                    Box(
                        modifier = Modifier
                            .testTag("title_map_${map.name.lowercase()}")
                            .height(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (selected) SignalCyan.copy(alpha = 0.24f) else AsphaltNight.copy(alpha = 0.56f)
                            )
                            .border(
                                width = if (selected) 1.6.dp else 1.dp,
                                color = if (selected) SignalCyan else HudMuted.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable { onSelectMap(map) }
                            .padding(horizontal = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelLarge.copy(letterSpacing = 1.sp),
                            color = if (selected) HudWhite else HudMuted
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Primary DRIVE CTA
            Button(
                onClick = onDriveClick,
                modifier = Modifier
                    .testTag("drive_button")
                    .height(54.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = SaffronPrimary,
                    contentColor = AsphaltTextDark
                ),
                contentPadding = PaddingValues(horizontal = 32.dp, vertical = 0.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(26.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.btn_drive),
                    style = MaterialTheme.typography.titleLarge.copy(letterSpacing = 2.sp)
                )
            }

            if (bestSpeedKmh > 0) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = "${stringResource(R.string.hud_best)}  $bestSpeedKmh ${stringResource(R.string.unit_kmh)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = HudMuted
                )
            }
        }
    }
}
