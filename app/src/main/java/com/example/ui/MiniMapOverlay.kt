package com.example.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import com.example.physics.TestTrackLayout
import com.example.ui.theme.CockpitBorder
import com.example.ui.theme.CockpitSurfaceStrong
import com.example.ui.theme.SaffronPrimary
import com.example.ui.theme.SignalCyan
import kotlin.math.min

/**
 * Compact overhead radar minimap rendered directly from TestTrackLayout constants
 * so it matches the 3D road and roundabout geometry identically.
 */
@Composable
fun MiniMapOverlay(
    vehicleX: Float,
    vehicleZ: Float,
    vehicleYaw: Float,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(width = 78.dp, height = 104.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(CockpitSurfaceStrong)
            .border(1.dp, CockpitBorder, RoundedCornerShape(14.dp))
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val worldHalfW = TestTrackLayout.LOOP_RADIUS + TestTrackLayout.WORLD_BOUNDARY_OFFSET
            val worldHalfH = TestTrackLayout.STRAIGHT_HALF_Z + TestTrackLayout.LOOP_RADIUS + TestTrackLayout.WORLD_BOUNDARY_OFFSET
            val pad = 8.dp.toPx()
            val scaleX = (size.width - pad * 2f) / (worldHalfW * 2f)
            val scaleY = (size.height - pad * 2f) / (worldHalfH * 2f)
            val scale = min(scaleX, scaleY)
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f

            fun mapX(wx: Float) = cx + wx * scale
            fun mapY(wz: Float) = cy + wz * scale

            // Stadium oval road loop
            val rLoop = TestTrackLayout.LOOP_RADIUS * scale
            val hz = TestTrackLayout.STRAIGHT_HALF_Z * scale
            val left = cx - rLoop
            val top = cy - hz - rLoop
            val rectW = rLoop * 2f
            val rectH = (hz + rLoop) * 2f
            val roadStroke = (TestTrackLayout.ROAD_WIDTH * scale).coerceAtLeast(3.5.dp.toPx())

            drawRoundRect(
                color = Color(0xFF475569),
                topLeft = Offset(left, top),
                size = Size(rectW, rectH),
                cornerRadius = CornerRadius(rLoop, rLoop),
                style = Stroke(width = roadStroke)
            )
            // Crossroad line
            drawLine(
                color = Color(0xFF475569),
                start = Offset(mapX(-TestTrackLayout.LOOP_RADIUS), mapY(0f)),
                end = Offset(mapX(TestTrackLayout.LOOP_RADIUS), mapY(0f)),
                strokeWidth = (TestTrackLayout.CROSS_ROAD_HALF_WIDTH * 2f * scale).coerceAtLeast(2.5.dp.toPx())
            )
            // Roundabout center island
            drawCircle(
                color = SaffronPrimary.copy(alpha = 0.85f),
                radius = (TestTrackLayout.ROUNDABOUT_ISLAND_RADIUS * scale).coerceAtLeast(2.5.dp.toPx()),
                center = Offset(cx, cy)
            )
            // Start line accent on east straight
            drawLine(
                color = SignalCyan,
                start = Offset(mapX(TestTrackLayout.LOOP_RADIUS - 7f), mapY(TestTrackLayout.START_ARCH_Z)),
                end = Offset(mapX(TestTrackLayout.LOOP_RADIUS + 7f), mapY(TestTrackLayout.START_ARCH_Z)),
                strokeWidth = 2.dp.toPx()
            )

            // Player car chevron arrow (yaw=0 points UP / -Z on map)
            val px = mapX(vehicleX)
            val py = mapY(vehicleZ)
            val deg = -Math.toDegrees(vehicleYaw.toDouble()).toFloat()
            rotate(degrees = deg, pivot = Offset(px, py)) {
                val arrow = Path().apply {
                    moveTo(px, py - 5.5.dp.toPx())
                    lineTo(px + 4.dp.toPx(), py + 4.dp.toPx())
                    lineTo(px, py + 1.8.dp.toPx())
                    lineTo(px - 4.dp.toPx(), py + 4.dp.toPx())
                    close()
                }
                drawPath(path = arrow, color = SaffronPrimary)
                drawPath(path = arrow, color = Color.White, style = Stroke(width = 1.dp.toPx()))
            }
        }
    }
}
