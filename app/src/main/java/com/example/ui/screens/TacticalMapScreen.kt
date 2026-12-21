package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.GameUiState
import com.example.model.GeoMath
import com.example.ui.theme.DisplayFont
import com.example.ui.theme.MonoFont
import com.example.ui.theme.NeonColors
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun TacticalMapScreen(
    state: GameUiState,
    onCollectPickup: (String) -> Unit,
    onClose: () -> Unit
) {
    var sweepDeg by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(33L)
            sweepDeg = (sweepDeg + 4f) % 360f
        }
    }

    val canCollect = state.nearestPickup != null && state.nearestPickupDist <= 6.5f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xEE040712))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(14.dp)
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Filled.Radar, contentDescription = null, tint = NeonColors.Cyan)
                Column {
                    Text("TACTICAL ARENA RADAR", fontFamily = DisplayFont, fontSize = 18.sp, color = NeonColors.Cyan)
                    Text(
                        "${state.currentSector.uppercase()} · ${state.pickups.size} LOOT · ${state.targets.count { it.alive }} HOSTILES",
                        fontFamily = MonoFont,
                        fontSize = 10.sp,
                        color = NeonColors.TextSecondary
                    )
                }
            }
            IconButton(onClick = onClose, modifier = Modifier.testTag("close_map_button")) {
                Icon(Icons.Filled.Close, contentDescription = "Close Map", tint = NeonColors.TextPrimary)
            }
        }

        // Radar Canvas
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 54.dp, bottom = 76.dp)
        ) {
            val c = Offset(size.width / 2f, size.height / 2f)
            val maxR = minOf(size.width, size.height) * 0.44f
            val scale = maxR / 26f // 26m visible radius

            // Background concentric range rings
            listOf(0.35f, 0.7f, 1.0f).forEach { frac ->
                drawCircle(
                    color = NeonColors.Cyan.copy(alpha = 0.2f),
                    radius = maxR * frac,
                    center = c,
                    style = Stroke(1.5.dp.toPx())
                )
            }

            // Rotating radar sweep line
            val rad = Math.toRadians(sweepDeg.toDouble())
            drawLine(
                color = NeonColors.Cyan.copy(alpha = 0.65f),
                start = c,
                end = Offset(c.x + (cos(rad) * maxR).toFloat(), c.y + (sin(rad) * maxR).toFloat()),
                strokeWidth = 2.dp.toPx()
            )

            // Named Sectors
            state.sectors.forEach { s ->
                val sx = c.x + (s.x - state.playerX) * scale
                val sz = c.y + (s.z - state.playerZ) * scale
                drawCircle(Color(s.colorHex).copy(alpha = 0.14f), radius = s.radius * scale, center = Offset(sx, sz))
            }

            // Spike Sites A & B
            state.sites.forEach { site ->
                val sx = c.x + (site.x - state.playerX) * scale
                val sz = c.y + (site.z - state.playerZ) * scale
                drawCircle(
                    color = if (site.id == "A") NeonColors.Cyan else NeonColors.BlazeOrange,
                    radius = 12.dp.toPx(),
                    center = Offset(sx, sz),
                    style = Stroke(2.5.dp.toPx())
                )
            }

            // Ground Pickups (Medkits green, Ammo yellow, Weapons diamond)
            state.pickups.forEach { p ->
                val px = c.x + (p.x - state.playerX) * scale
                val pz = c.y + (p.z - state.playerZ) * scale
                if (p.type.isWeapon || p.isAirdrop) {
                    val d = 6.dp.toPx()
                    val path = Path().apply {
                        moveTo(px, pz - d)
                        lineTo(px + d, pz)
                        lineTo(px, pz + d)
                        lineTo(px - d, pz)
                        close()
                    }
                    drawPath(path, p.type.color)
                } else {
                    drawCircle(p.type.color, radius = 4.5.dp.toPx(), center = Offset(px, pz))
                }
            }

            // Alive Enemies & Flying Drones
            state.targets.filter { it.alive }.forEach { t ->
                val tx = c.x + (t.x - state.playerX) * scale
                val tz = c.y + (t.z - state.playerZ) * scale
                drawCircle(Color(t.team.colorHex), radius = if (t.isOperator) 6.dp.toPx() else 4.5.dp.toPx(), center = Offset(tx, tz))
                drawCircle(Color.White, radius = if (t.isOperator) 6.dp.toPx() else 4.5.dp.toPx(), center = Offset(tx, tz), style = Stroke(1.2.dp.toPx()))
            }

            // Player directional arrow at center
            rotate(degrees = state.headingDeg, pivot = c) {
                val tri = Path().apply {
                    moveTo(c.x, c.y - 10.dp.toPx())
                    lineTo(c.x - 7.dp.toPx(), c.y + 8.dp.toPx())
                    lineTo(c.x, c.y + 4.dp.toPx())
                    lineTo(c.x + 7.dp.toPx(), c.y + 8.dp.toPx())
                    close()
                }
                drawPath(tri, NeonColors.Cyan)
            }
        }

        // Bottom Legend + Nearest Pickup Card
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = NeonColors.PanelDark,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.border(1.dp, NeonColors.BorderDim, RoundedCornerShape(10.dp))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    LegendDot("MED", NeonColors.Emerald)
                    LegendDot("AMMO", NeonColors.Amber)
                    LegendDot("GUN", NeonColors.Cyan)
                    LegendDot("FOE", NeonColors.Crimson)
                }
            }

            if (canCollect && state.nearestPickup != null) {
                val np = state.nearestPickup
                Row(
                    modifier = Modifier
                        .height(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(np.type.color)
                        .clickable { onCollectPickup(np.id) }
                        .padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Filled.Inventory2, contentDescription = null, tint = NeonColors.VoidBlack, modifier = Modifier.size(16.dp))
                    Text(
                        "COLLECT ${np.type.shortLabel}",
                        fontFamily = DisplayFont,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = NeonColors.VoidBlack
                    )
                }
            } else {
                Text(
                    text = state.nearestPickup?.let { "NEAREST: ${it.type.shortLabel} ${GeoMath.dist2D(state.playerX, state.playerZ, it.x, it.z).toInt()}m" } ?: "ALL CLEAR",
                    fontFamily = MonoFont,
                    fontSize = 11.sp,
                    color = NeonColors.TextSecondary
                )
            }
        }
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(modifier = Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(color))
        Text(label, fontFamily = MonoFont, fontSize = 10.sp, color = NeonColors.TextPrimary)
    }
}
