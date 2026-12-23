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
import com.example.physics.KolkataMapLayout
import com.example.physics.TestTrackLayout
import com.example.ui.theme.CockpitBorder
import com.example.ui.theme.CockpitSurfaceStrong
import com.example.ui.theme.SaffronPrimary
import com.example.ui.theme.SignalCyan
import com.example.ui.theme.SignalMint
import com.example.world.GameMapId
import kotlin.math.min

/**
 * Compact overhead radar minimap rendered directly from active map layout constants
 * so it matches the 3D roads, landmarks, and roundabout geometry identically.
 */
@Composable
fun MiniMapOverlay(
    vehicleX: Float,
    vehicleZ: Float,
    vehicleYaw: Float,
    activeMap: GameMapId = GameMapId.TEST_TRACK,
    modifier: Modifier = Modifier
) {
    val isKolkata = activeMap == GameMapId.KOLKATA
    Box(
        modifier = modifier
            .size(width = if (isKolkata) 94.dp else 78.dp, height = if (isKolkata) 94.dp else 104.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(CockpitSurfaceStrong)
            .border(1.dp, CockpitBorder, RoundedCornerShape(14.dp))
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val pad = 8.dp.toPx()
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f

            val scale: Float
            if (isKolkata) {
                val worldHalf = KolkataMapLayout.BOUNDARY_HALF
                scale = min(size.width - pad * 2f, size.height - pad * 2f) / (worldHalf * 2f)
                fun mapX(wx: Float) = cx + wx * scale
                fun mapY(wz: Float) = cy + wz * scale

                // Victoria Memorial Maidan green park quadrant (SW)
                drawRect(
                    color = SignalMint.copy(alpha = 0.28f),
                    topLeft = Offset(mapX(-74f), mapY(14f)),
                    size = Size(60f * scale, 60f * scale)
                )
                // Victoria white marble monument marker
                drawRect(
                    color = Color(0xFFF4F1E8).copy(alpha = 0.9f),
                    topLeft = Offset(mapX(-58f), mapY(40f)),
                    size = Size(28f * scale, 18f * scale)
                )

                val roadColor = Color(0xFF475569)
                // East-West avenues
                val ewSpecs = arrayOf(
                    floatArrayOf(KolkataMapLayout.NORTH_ROAD_Z, KolkataMapLayout.NORTH_HALF_W * 2f),
                    floatArrayOf(KolkataMapLayout.CENTER_ROAD_Z, KolkataMapLayout.CENTER_Z_HALF_W * 2f),
                    floatArrayOf(KolkataMapLayout.SOUTH_ROAD_Z, KolkataMapLayout.SOUTH_HALF_W * 2f)
                )
                for (r in ewSpecs) {
                    drawLine(
                        color = if (r[0] == 0f) Color(0xFF64748B) else roadColor,
                        start = Offset(mapX(-91f), mapY(r[0])),
                        end = Offset(mapX(90f), mapY(r[0])),
                        strokeWidth = (r[1] * scale).coerceAtLeast(3.dp.toPx())
                    )
                }
                // North-South avenues
                val nsSpecs = arrayOf(
                    floatArrayOf(KolkataMapLayout.WEST_ROAD_X, KolkataMapLayout.WEST_HALF_W * 2f),
                    floatArrayOf(KolkataMapLayout.CENTER_ROAD_X, KolkataMapLayout.CENTER_X_HALF_W * 2f),
                    floatArrayOf(KolkataMapLayout.EAST_ROAD_X, KolkataMapLayout.EAST_HALF_W * 2f)
                )
                for (r in nsSpecs) {
                    drawLine(
                        color = if (r[0] == 0f) Color(0xFF64748B) else roadColor,
                        start = Offset(mapX(r[0]), mapY(-91f)),
                        end = Offset(mapX(r[0]), mapY(91f)),
                        strokeWidth = (r[1] * scale).coerceAtLeast(3.dp.toPx())
                    )
                }
                // Park Street subtle saffron commercial highlight (east wing)
                drawLine(
                    color = SaffronPrimary.copy(alpha = 0.55f),
                    start = Offset(mapX(20f), mapY(0f)),
                    end = Offset(mapX(76f), mapY(0f)),
                    strokeWidth = 1.6.dp.toPx()
                )
                // Chowringhee tramway cyan accent line
                drawLine(
                    color = SignalCyan.copy(alpha = 0.85f),
                    start = Offset(mapX(0f), mapY(-84f)),
                    end = Offset(mapX(0f), mapY(84f)),
                    strokeWidth = 1.4.dp.toPx()
                )
                // Esplanade Roundabout & Shahid Minar island
                drawCircle(
                    color = Color(0xFF64748B),
                    radius = (KolkataMapLayout.ROUNDABOUT_OUTER_RADIUS * scale).coerceAtLeast(4.5.dp.toPx()),
                    center = Offset(cx, cy)
                )
                drawCircle(
                    color = SaffronPrimary.copy(alpha = 0.9f),
                    radius = (KolkataMapLayout.ROUNDABOUT_ISLAND_RADIUS * scale).coerceAtLeast(2.4.dp.toPx()),
                    center = Offset(cx, cy)
                )
            } else {
                val worldHalfW = TestTrackLayout.LOOP_RADIUS + TestTrackLayout.WORLD_BOUNDARY_OFFSET
                val worldHalfH = TestTrackLayout.STRAIGHT_HALF_Z + TestTrackLayout.LOOP_RADIUS + TestTrackLayout.WORLD_BOUNDARY_OFFSET
                val scaleX = (size.width - pad * 2f) / (worldHalfW * 2f)
                val scaleY = (size.height - pad * 2f) / (worldHalfH * 2f)
                scale = min(scaleX, scaleY)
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
            }

            // Player car chevron arrow (yaw=0 points UP / -Z on map)
            val px = cx + vehicleX * scale
            val py = cy + vehicleZ * scale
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
