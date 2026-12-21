package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.ArenaMapId
import com.example.model.GameMode
import com.example.model.GameUiState
import com.example.model.WeaponId
import com.example.ui.theme.BodyFont
import com.example.ui.theme.DisplayFont
import com.example.ui.theme.MonoFont
import com.example.ui.theme.NeonColors

@Composable
fun TitleScreen(
    state: GameUiState,
    onSelectMode: (GameMode) -> Unit,
    onSelectMap: (ArenaMapId) -> Unit,
    onSelectWeapon: (WeaponId) -> Unit,
    onDeploy: () -> Unit,
    onOpenSettings: () -> Unit,
    onCycleOrientation: () -> Unit
) {
    val mapAccent = state.selectedMap.accentColor

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        Color(0x88040712),
                        Color(0x18040712),
                        Color(0xDD040712)
                    )
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        val wide = maxWidth > maxHeight

        // Tactical corner bracket framing
        Canvas(modifier = Modifier.fillMaxSize()) {
            val l = 18.dp.toPx()
            val c = mapAccent.copy(alpha = 0.55f)
            drawLine(c, Offset(0f, 0f), Offset(l, 0f), 2.5f)
            drawLine(c, Offset(0f, 0f), Offset(0f, l), 2.5f)
            drawLine(c, Offset(size.width, 0f), Offset(size.width - l, 0f), 2.5f)
            drawLine(c, Offset(size.width, 0f), Offset(size.width, l), 2.5f)
        }

        // Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Image(
                    painter = painterResource(id = R.drawable.ic_neon_drone_launcher_1797861722566),
                    contentDescription = "Neon Strike Go logo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.5.dp, mapAccent.copy(alpha = 0.85f), RoundedCornerShape(12.dp))
                )
                Column {
                    Text(
                        text = "NEON STRIKE GO",
                        fontFamily = DisplayFont,
                        fontSize = if (wide) 22.sp else 19.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        letterSpacing = 2.sp
                    )
                    Text(
                        text = "VI GAMES CORPORATION  ·  REAL MOBILE AR",
                        fontFamily = MonoFont,
                        fontSize = 9.sp,
                        color = mapAccent,
                        letterSpacing = 1.4.sp
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xBB0A1428),
                    modifier = Modifier.border(1.dp, NeonColors.BorderDim, RoundedCornerShape(10.dp))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            Icons.Filled.EmojiEvents,
                            contentDescription = null,
                            tint = NeonColors.Amber,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "${state.careerStats.kills}K · ${state.careerStats.headshots}HS",
                            fontFamily = MonoFont,
                            fontSize = 10.sp,
                            color = NeonColors.TextPrimary
                        )
                    }
                }
                IconButton(
                    onClick = onCycleOrientation,
                    modifier = Modifier.testTag("orientation_button")
                ) {
                    Icon(Icons.Filled.ScreenRotation, contentDescription = "Toggle Orientation Mode", tint = mapAccent)
                }
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.testTag("title_settings_button")
                ) {
                    Icon(Icons.Filled.Settings, contentDescription = "Open Settings", tint = Color.White)
                }
            }
        }

        if (wide) {
            // LANDSCAPE LAYOUT — sleek flanking panels leaving the spinning 3D weapon wide open!
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom
            ) {
                Column(
                    modifier = Modifier.width(355.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ModeSelectorRow(state.mode, onSelectMode)
                    WeaponStatsStrip(state.selectedWeapon)
                    WeaponCarousel(state.selectedWeapon, onSelectWeapon)
                }

                Column(
                    modifier = Modifier.width(305.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    horizontalAlignment = Alignment.End
                ) {
                    MapSelectorCarousel(state.selectedMap, onSelectMap)
                    Text(
                        text = state.selectedMap.tagline,
                        fontFamily = BodyFont,
                        fontSize = 11.sp,
                        color = NeonColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    DeployButton(
                        mode = state.mode,
                        map = state.selectedMap,
                        onClick = onDeploy,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ModeSelectorRow(state.mode, onSelectMode)
                MapSelectorCarousel(state.selectedMap, onSelectMap)
                WeaponStatsStrip(state.selectedWeapon)
                WeaponCarousel(state.selectedWeapon, onSelectWeapon)
                DeployButton(state.mode, state.selectedMap, onDeploy, Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun ModeSelectorRow(selected: GameMode, onSelect: (GameMode) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        GameMode.entries.forEach { mode ->
            val active = mode == selected
            val accent = when (mode) {
                GameMode.SPIKE_OPS -> NeonColors.Crimson
                GameMode.TDM -> NeonColors.Cyan
                GameMode.FFA -> NeonColors.Amber
            }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (active) accent.copy(alpha = 0.24f) else Color(0xCC0A1328))
                    .border(
                        width = if (active) 2.dp else 1.dp,
                        color = if (active) accent else NeonColors.BorderDim,
                        shape = RoundedCornerShape(10.dp)
                    )
                    .clickable { onSelect(mode) }
                    .testTag("mode_${mode.name.lowercase()}"),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = mode.shortLabel,
                    fontFamily = DisplayFont,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (active) accent else NeonColors.TextSecondary,
                    letterSpacing = 1.2.sp
                )
            }
        }
    }
}

@Composable
private fun MapSelectorCarousel(selected: ArenaMapId, onSelect: (ArenaMapId) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(Icons.Filled.LocationOn, contentDescription = null, tint = selected.accentColor, modifier = Modifier.size(12.dp))
            Text(
                text = "OFFLINE PVP ARENA MAP",
                fontFamily = MonoFont,
                fontSize = 9.sp,
                color = selected.accentColor,
                letterSpacing = 1.1.sp
            )
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(ArenaMapId.entries) { map ->
                val active = map == selected
                Box(
                    modifier = Modifier
                        .height(48.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (active) map.accentColor.copy(alpha = 0.24f) else Color(0xCC0A1328))
                        .border(
                            if (active) 1.8.dp else 1.dp,
                            if (active) map.accentColor else NeonColors.BorderDim,
                            RoundedCornerShape(10.dp)
                        )
                        .clickable { onSelect(map) }
                        .padding(horizontal = 12.dp)
                        .testTag("map_${map.name.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = map.shortName,
                        fontFamily = DisplayFont,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (active) map.accentColor else NeonColors.TextPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun WeaponStatsStrip(weapon: WeaponId) {
    Surface(
        color = Color(0xCC0A1328),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, weapon.color.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = weapon.displayName,
                    fontFamily = DisplayFont,
                    fontSize = 13.sp,
                    color = weapon.color,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = weapon.mechanicTag,
                    fontFamily = BodyFont,
                    fontSize = 10.sp,
                    color = NeonColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = "${weapon.damage * weapon.pellets} DMG · ${weapon.headshotMult}x",
                fontFamily = MonoFont,
                fontSize = 10.sp,
                color = Color.White
            )
        }
    }
}

@Composable
private fun WeaponCarousel(selected: WeaponId, onSelect: (WeaponId) -> Unit) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        contentPadding = PaddingValues(end = 4.dp)
    ) {
        items(WeaponId.entries) { w ->
            val active = w == selected
            Box(
                modifier = Modifier
                    .height(48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (active) w.color.copy(alpha = 0.25f) else Color(0xCC0A1328))
                    .border(
                        if (active) 1.5.dp else 1.dp,
                        if (active) w.color else NeonColors.BorderDim,
                        RoundedCornerShape(10.dp)
                    )
                    .clickable { onSelect(w) }
                    .padding(horizontal = 11.dp)
                    .testTag("title_weapon_${w.name.lowercase()}"),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = w.shortName,
                        fontFamily = DisplayFont,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (active) w.color else NeonColors.TextPrimary
                    )
                    Text(
                        text = w.category,
                        fontFamily = MonoFont,
                        fontSize = 8.sp,
                        color = if (w.category == "FUTURE") NeonColors.Cyan else NeonColors.TextSecondary
                    )
                }
            }
        }
    }
}

@Composable
private fun DeployButton(mode: GameMode, map: ArenaMapId, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Button(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (mode == GameMode.SPIKE_OPS) NeonColors.Crimson else map.accentColor,
            contentColor = if (mode == GameMode.SPIKE_OPS) Color.White else NeonColors.VoidBlack
        ),
        modifier = modifier
            .height(54.dp)
            .testTag("deploy_button")
    ) {
        Icon(Icons.Filled.Bolt, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        Text(
            text = "START AR · ${mode.shortLabel}",
            fontFamily = DisplayFont,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.4.sp
        )
    }
}
