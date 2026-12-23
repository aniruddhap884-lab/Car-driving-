package com.example.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.game.MiniMapTrafficDot
import com.example.life.CityLifeCatalog
import com.example.life.PlaceType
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
 * Pure coordinate projection utilities for unit-testing minimap framing across the 1.5 km city.
 */
object MiniMapMath {
    const val KOLKATA_RADAR_HALF_M = 340f // 680m x 680m crisp player-centered local window

    fun computeScale(canvasWidth: Float, canvasHeight: Float, padPx: Float, halfWorldExtent: Float): Float =
        min(canvasWidth - padPx * 2f, canvasHeight - padPx * 2f) / (halfWorldExtent * 2f)

    fun worldToCanvasX(worldX: Float, focusX: Float, canvasCenterX: Float, scale: Float): Float =
        canvasCenterX + (worldX - focusX) * scale

    fun worldToCanvasY(worldZ: Float, focusZ: Float, canvasCenterY: Float, scale: Float): Float =
        canvasCenterY + (worldZ - focusZ) * scale
}

/**
 * Compact overhead radar minimap rendered directly from active map layout constants:
 * - Test Track: crisp static stadium overview
 * - Kolkata 1.5 km x 1.5 km: readable player-centered tactical radar showing local avenues,
 *   secondary streets, 5 roundabouts, Hooghly River + Howrah Bridge, Park greens & district label.
 */
@Composable
fun MiniMapOverlay(
    vehicleX: Float,
    vehicleZ: Float,
    vehicleYaw: Float,
    activeMap: GameMapId = GameMapId.TEST_TRACK,
    trafficDots: List<MiniMapTrafficDot> = emptyList(),
    parkedCarX: Float? = null,
    parkedCarZ: Float? = null,
    modifier: Modifier = Modifier
) {
    val isKolkata = activeMap == GameMapId.KOLKATA
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.Start
    ) {
        Box(
            modifier = Modifier
                .size(width = if (isKolkata) 94.dp else 78.dp, height = if (isKolkata) 94.dp else 104.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(CockpitSurfaceStrong)
                .border(1.dp, CockpitBorder, RoundedCornerShape(14.dp))
        ) {
            Canvas(
                modifier = Modifier
                    .matchParentSize()
                    .clipToBounds()
            ) {
                val pad = if (isKolkata) 4.dp.toPx() else 8.dp.toPx()
                val cx = size.width * 0.5f
                val cy = size.height * 0.5f

                if (isKolkata) {
                    val radarHalf = MiniMapMath.KOLKATA_RADAR_HALF_M
                    val scale = MiniMapMath.computeScale(size.width, size.height, pad, radarHalf)
                    val focusX = vehicleX
                    val focusZ = vehicleZ
                    fun mapX(wx: Float) = MiniMapMath.worldToCanvasX(wx, focusX, cx, scale)
                    fun mapY(wz: Float) = MiniMapMath.worldToCanvasY(wz, focusZ, cy, scale)

                    // 1. Subtle district color zones + Hooghly River + Parks
                    // Hooghly River N & W water belt
                    drawRect(
                        color = Color(0xFF497D9B).copy(alpha = 0.42f),
                        topLeft = Offset(mapX(-820f), mapY(-820f)),
                        size = Size(1580f * scale, 160f * scale)
                    )
                    drawRect(
                        color = Color(0xFF497D9B).copy(alpha = 0.42f),
                        topLeft = Offset(mapX(-820f), mapY(-660f)),
                        size = Size(160f * scale, 860f * scale)
                    )
                    // Howrah Bridge span across the river
                    drawLine(
                        color = Color(0xFFCBD5E1).copy(alpha = 0.85f),
                        start = Offset(mapX(-590f), mapY(-728f)),
                        end = Offset(mapX(-340f), mapY(-728f)),
                        strokeWidth = 2.6.dp.toPx()
                    )

                    // Park District lush meadow tint (SW / South-Central)
                    drawRect(
                        color = SignalMint.copy(alpha = 0.20f),
                        topLeft = Offset(mapX(-640f), mapY(150f)),
                        size = Size(790f * scale, 370f * scale)
                    )
                    // Victoria Memorial & Maidan block + white marble monument
                    drawRect(
                        color = SignalMint.copy(alpha = 0.30f),
                        topLeft = Offset(mapX(-74f), mapY(14f)),
                        size = Size(60f * scale, 60f * scale)
                    )
                    drawRect(
                        color = Color(0xFFF4F1E8).copy(alpha = 0.9f),
                        topLeft = Offset(mapX(-58f), mapY(40f)),
                        size = Size(28f * scale, 18f * scale)
                    )
                    // Business District subtle cyan tint (NE)
                    drawRect(
                        color = SignalCyan.copy(alpha = 0.09f),
                        topLeft = Offset(mapX(150f), mapY(-648f)),
                        size = Size(500f * scale, 568f * scale)
                    )
                    // Market District subtle warm saffron tint (East Mid)
                    drawRect(
                        color = SaffronPrimary.copy(alpha = 0.10f),
                        topLeft = Offset(mapX(150f), mapY(-80f)),
                        size = Size(370f * scale, 440f * scale)
                    )

                    // 2. City Perimeter Outline
                    drawRect(
                        color = Color(0xFF64748B).copy(alpha = 0.40f),
                        topLeft = Offset(mapX(-KolkataMapLayout.BOUNDARY_HALF), mapY(-KolkataMapLayout.BOUNDARY_HALF)),
                        size = Size(KolkataMapLayout.BOUNDARY_HALF * 2f * scale, KolkataMapLayout.BOUNDARY_HALF * 2f * scale),
                        style = Stroke(width = 1.dp.toPx())
                    )

                    // 3. Connected Road Corridors (EW + NS + secondary lanes)
                    val primaryRoadColor = Color(0xFF526277)
                    val secondaryRoadColor = Color(0xFF425063)
                    for (c in KolkataMapLayout.roadCorridors) {
                        val isArtery = c.pos == 0f || !c.isPrimary || c.halfW >= 8f
                        val col = when {
                            !c.isPrimary -> secondaryRoadColor
                            c.pos == 0f -> Color(0xFF6E7F94)
                            else -> primaryRoadColor
                        }
                        val sw = (c.halfW * 2f * scale).coerceAtLeast(if (c.isPrimary) 2.dp.toPx() else 1.4.dp.toPx())
                        if (c.axis == KolkataMapLayout.RoadAxis.EW) {
                            if (kotlin.math.abs(c.pos - focusZ) > radarHalf + 40f) continue
                            drawLine(
                                color = col,
                                start = Offset(mapX(c.minSpan), mapY(c.pos)),
                                end = Offset(mapX(c.maxSpan), mapY(c.pos)),
                                strokeWidth = sw
                            )
                        } else {
                            if (kotlin.math.abs(c.pos - focusX) > radarHalf + 40f) continue
                            drawLine(
                                color = col,
                                start = Offset(mapX(c.pos), mapY(c.minSpan)),
                                end = Offset(mapX(c.pos), mapY(c.maxSpan)),
                                strokeWidth = sw
                            )
                        }
                        if (isArtery && false) Unit
                    }

                    // Park Street saffron commercial highlight & Chowringhee tramway cyan line
                    drawLine(
                        color = SaffronPrimary.copy(alpha = 0.55f),
                        start = Offset(mapX(20f), mapY(0f)),
                        end = Offset(mapX(140f), mapY(0f)),
                        strokeWidth = 1.3.dp.toPx()
                    )
                    drawLine(
                        color = SignalCyan.copy(alpha = 0.85f),
                        start = Offset(mapX(0f), mapY(-KolkataMapLayout.TRAM_EXTENT_Z)),
                        end = Offset(mapX(0f), mapY(KolkataMapLayout.TRAM_EXTENT_Z)),
                        strokeWidth = 1.2.dp.toPx()
                    )

                    // 4. All 5 District Roundabouts
                    for (rb in KolkataMapLayout.roundabouts) {
                        val rx = mapX(rb.cx)
                        val ry = mapY(rb.cz)
                        drawCircle(
                            color = Color(0xFF6E7F94),
                            radius = (rb.outerRadius * scale).coerceAtLeast(3.4.dp.toPx()),
                            center = Offset(rx, ry)
                        )
                        drawCircle(
                            color = SaffronPrimary.copy(alpha = 0.9f),
                            radius = (rb.islandRadius * scale).coerceAtLeast(1.8.dp.toPx()),
                            center = Offset(rx, ry)
                        )
                    }

                    // 4B. Live AI traffic, taxi, bus & tram radar dots
                    for (dot in trafficDots) {
                        val dotColor = when {
                            dot.isTransit -> SignalCyan
                            dot.isTaxi -> Color(0xFFF6C445)
                            else -> Color(0xFFE2E8F0)
                        }
                        drawCircle(
                            color = dotColor.copy(alpha = 0.92f),
                            radius = if (dot.isTransit) 2.2.dp.toPx() else 1.7.dp.toPx(),
                            center = Offset(mapX(dot.x), mapY(dot.z))
                        )
                    }

                    // 4B2. Enterable shops & player home doorway markers
                    for (place in CityLifeCatalog.places) {
                        val px = mapX(place.doorX)
                        val py = mapY(place.doorZ)
                        val pColor = Color(place.markerColorHex)
                        if (place.type == PlaceType.PLAYER_HOME) {
                            val hs = 3.6.dp.toPx()
                            drawRect(color = pColor, topLeft = Offset(px - hs, py - hs), size = Size(hs * 2f, hs * 2f))
                            drawRect(color = Color.White, topLeft = Offset(px - hs, py - hs), size = Size(hs * 2f, hs * 2f), style = Stroke(width = 0.9.dp.toPx()))
                        } else {
                            drawCircle(color = pColor, radius = 3.1.dp.toPx(), center = Offset(px, py))
                            drawCircle(color = Color.White, radius = 3.1.dp.toPx(), center = Offset(px, py), style = Stroke(width = 0.8.dp.toPx()))
                        }
                    }

                    // 4C. Parked Breeze S4 indicator while player explores on foot
                    if (parkedCarX != null && parkedCarZ != null) {
                        val pcx = mapX(parkedCarX)
                        val pcy = mapY(parkedCarZ)
                        val s = 3.8.dp.toPx()
                        drawRect(
                            color = SaffronPrimary,
                            topLeft = Offset(pcx - s, pcy - s),
                            size = Size(s * 2f, s * 2f)
                        )
                        drawRect(
                            color = Color.White,
                            topLeft = Offset(pcx - s, pcy - s),
                            size = Size(s * 2f, s * 2f),
                            style = Stroke(width = 1.dp.toPx())
                        )
                    }

                    // Player car chevron fixed cleanly at radar center
                    val deg = -Math.toDegrees(vehicleYaw.toDouble()).toFloat()
                    rotate(degrees = deg, pivot = Offset(cx, cy)) {
                        val arrow = Path().apply {
                            moveTo(cx, cy - 5.5.dp.toPx())
                            lineTo(cx + 4.dp.toPx(), cy + 4.dp.toPx())
                            lineTo(cx, cy + 1.8.dp.toPx())
                            lineTo(cx - 4.dp.toPx(), cy + 4.dp.toPx())
                            close()
                        }
                        drawPath(path = arrow, color = SaffronPrimary)
                        drawPath(path = arrow, color = Color.White, style = Stroke(width = 1.dp.toPx()))
                    }
                } else {
                    val worldHalfW = TestTrackLayout.LOOP_RADIUS + TestTrackLayout.WORLD_BOUNDARY_OFFSET
                    val worldHalfH = TestTrackLayout.STRAIGHT_HALF_Z + TestTrackLayout.LOOP_RADIUS + TestTrackLayout.WORLD_BOUNDARY_OFFSET
                    val scale = min(
                        (size.width - pad * 2f) / (worldHalfW * 2f),
                        (size.height - pad * 2f) / (worldHalfH * 2f)
                    )
                    fun mapX(wx: Float) = cx + wx * scale
                    fun mapY(wz: Float) = cy + wz * scale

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
                    drawLine(
                        color = Color(0xFF475569),
                        start = Offset(mapX(-TestTrackLayout.LOOP_RADIUS), mapY(0f)),
                        end = Offset(mapX(TestTrackLayout.LOOP_RADIUS), mapY(0f)),
                        strokeWidth = (TestTrackLayout.CROSS_ROAD_HALF_WIDTH * 2f * scale).coerceAtLeast(2.5.dp.toPx())
                    )
                    drawCircle(
                        color = SaffronPrimary.copy(alpha = 0.85f),
                        radius = (TestTrackLayout.ROUNDABOUT_ISLAND_RADIUS * scale).coerceAtLeast(2.5.dp.toPx()),
                        center = Offset(cx, cy)
                    )
                    drawLine(
                        color = SignalCyan,
                        start = Offset(mapX(TestTrackLayout.LOOP_RADIUS - 7f), mapY(TestTrackLayout.START_ARCH_Z)),
                        end = Offset(mapX(TestTrackLayout.LOOP_RADIUS + 7f), mapY(TestTrackLayout.START_ARCH_Z)),
                        strokeWidth = 2.dp.toPx()
                    )

                    if (parkedCarX != null && parkedCarZ != null) {
                        val pcx = cx + parkedCarX * scale
                        val pcy = cy + parkedCarZ * scale
                        val s = 3.4.dp.toPx()
                        drawRect(color = SaffronPrimary, topLeft = Offset(pcx - s, pcy - s), size = Size(s * 2f, s * 2f))
                        drawRect(color = Color.White, topLeft = Offset(pcx - s, pcy - s), size = Size(s * 2f, s * 2f), style = Stroke(width = 1.dp.toPx()))
                    }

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

        if (isKolkata) {
            Spacer(modifier = Modifier.height(4.dp))
            val districtName = KolkataMapLayout.districtAt(vehicleX, vehicleZ).displayName.uppercase()
            Box(
                modifier = Modifier
                    .testTag("minimap_district_badge")
                    .widthIn(max = 124.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(CockpitSurfaceStrong)
                    .border(1.dp, CockpitBorder, RoundedCornerShape(8.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = districtName,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp
                    ),
                    color = SignalCyan,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
