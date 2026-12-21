package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.AudioPackStyle
import com.example.model.CrosshairStyle
import com.example.model.FireButtonStyle
import com.example.model.GameSettings
import com.example.model.GameUiState
import com.example.model.HitSoundStyle
import com.example.model.JoystickStyle
import com.example.model.MovementMode
import com.example.model.OrientationMode
import com.example.model.ScopeReticleStyle
import com.example.model.WeaponAnimStyle
import com.example.model.WeaponId
import com.example.ui.theme.DisplayFont
import com.example.ui.theme.MonoFont
import com.example.ui.theme.NeonColors

private enum class SettingsTab(val label: String) {
    CAMERA("CAMERA"),
    SCOPES("SCOPES & GUNS"),
    CONTROLS("CONTROLS"),
    UI_HUD("UI & HUD"),
    AUDIO_FX("AUDIO & FX")
}

private val AccentPalette = listOf(
    0xFF22D3EEL to "Cyan",
    0xFF4ADE80L to "Emerald",
    0xFFFACC15L to "Amber",
    0xFFF43F5EL to "Crimson",
    0xFFC084FCL to "Violet",
    0xFF38BDF8L to "Sky"
)

private val CrosshairPalette = listOf(
    0xFF22D3EEL to "Cyan",
    0xFFFFFFFFL to "White",
    0xFF4ADE80L to "Green",
    0xFFFACC15L to "Gold",
    0xFFF43F5EL to "Red",
    0xFFC084FCL to "Violet"
)

private val ScopeColorPalette = listOf(
    0L to "Auto",
    0xFF22D3EEL to "Cyan",
    0xFF4ADE80L to "Green",
    0xFFFACC15L to "Gold",
    0xFFF43F5EL to "Red",
    0xFFC084FCL to "Violet",
    0xFFFFFFFFL to "White"
)

@Composable
fun SettingsSheet(
    state: GameUiState,
    onUpdate: ((GameSettings) -> GameSettings) -> Unit,
    onResetUi: () -> Unit,
    onRecenter: () -> Unit,
    onPreviewSound: () -> Unit = {},
    onClose: () -> Unit
) {
    val settings = state.settings
    val accent = Color(settings.accentColorHex)
    var tab by remember { mutableStateOf(SettingsTab.CAMERA) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xF2050814))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(14.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = NeonColors.DeepSlate,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .fillMaxSize()
                .border(1.5.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "FULL CUSTOMIZATION STUDIO",
                        fontFamily = DisplayFont,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = accent
                    )
                    IconButton(onClick = onClose, modifier = Modifier.testTag("close_settings_button")) {
                        Icon(Icons.Filled.Close, contentDescription = "Close Settings", tint = NeonColors.TextPrimary)
                    }
                }

                // Scrollable 5-Tab Segmented Strip
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SettingsTab.entries.forEach { t ->
                        val active = tab == t
                        Box(
                            modifier = Modifier
                                .height(48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (active) accent.copy(alpha = 0.22f) else NeonColors.CardDark)
                                .border(if (active) 1.5.dp else 1.dp, if (active) accent else NeonColors.BorderDim, RoundedCornerShape(10.dp))
                                .clickable { tab = t }
                                .padding(horizontal = 14.dp)
                                .testTag("settings_tab_${t.name.lowercase()}"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = t.label,
                                fontFamily = DisplayFont,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (active) accent else NeonColors.TextSecondary,
                                maxLines = 1
                            )
                        }
                    }
                }

                // Scrollable Body
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    when (tab) {
                        SettingsTab.CAMERA -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SensorPill(
                                    icon = Icons.Filled.Explore,
                                    label = "GYRO",
                                    value = if (state.motionSensorReady) state.sensorLabel else "WAIT",
                                    ok = state.motionSensorReady,
                                    modifier = Modifier.weight(1f)
                                )
                                SensorPill(
                                    icon = Icons.Filled.DirectionsWalk,
                                    label = "4-WAY PDR",
                                    value = "${state.pdrSteps}st · ${state.lastMoveDirLabel}",
                                    ok = state.pdrActive,
                                    modifier = Modifier.weight(1f)
                                )
                                SensorPill(
                                    icon = Icons.Filled.GpsFixed,
                                    label = "GPS",
                                    value = if (state.gpsActive) {
                                        if (state.gpsAccuracyM > 0f) "±${state.gpsAccuracyM.toInt()}m" else "OK"
                                    } else "NO FIX",
                                    ok = state.gpsActive,
                                    modifier = Modifier.weight(1f)
                                )
                            }

                            OutlinedButton(
                                onClick = onRecenter,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("settings_recenter_button")
                            ) {
                                Text("RECENTER REAL-LIFE CAMERA DIRECTION", fontFamily = DisplayFont, fontSize = 12.sp, color = accent)
                            }

                            SectionLabel("REAL-LIFE CAMERA LOCK", accent)
                            ToggleRow("True 1:1 AR Phone Rotation Lock", settings.trueArLock, accent) { v ->
                                onUpdate { it.copy(trueArLock = v) }
                            }
                            ToggleRow("Live Rear AR Camera (Real Phones)", settings.cameraEnabled, accent) { v ->
                                onUpdate { it.copy(cameraEnabled = v) }
                            }
                            ToggleRow("Adaptive Env Lighting & AI", settings.adaptiveEnvEnabled, accent) { v ->
                                onUpdate { it.copy(adaptiveEnvEnabled = v) }
                            }
                            ToggleRow("Auto-Scale 3D Quality (60 FPS Lock)", settings.autoQualityEnabled, accent) { v ->
                                onUpdate { it.copy(autoQualityEnabled = v) }
                            }

                            SliderRow("Camera Visor Tint", settings.cameraScrimAlpha, 0f..0.65f, accent, suffix = "%") { v ->
                                onUpdate { it.copy(cameraScrimAlpha = v) }
                            }
                            SliderRow("Gyro Response Smoothing", settings.gyroSmoothing, 0.1f..0.95f, accent, suffix = "%") { v ->
                                onUpdate { it.copy(gyroSmoothing = v) }
                            }
                            SliderRow("Camera Yaw Fine-Trim", settings.cameraYawTrimDeg, -45f..45f, accent, suffix = "°") { v ->
                                onUpdate { it.copy(cameraYawTrimDeg = v) }
                            }

                            SectionLabel("MOVEMENT MODE (WALK / JOYSTICK / BOTH)", accent)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                MovementMode.entries.forEach { mm ->
                                    ChipChoice(
                                        label = mm.label,
                                        active = settings.movementMode == mm,
                                        accent = accent,
                                        onClick = {
                                            onUpdate {
                                                it.copy(
                                                    movementMode = mm,
                                                    pdrWalkEnabled = mm != MovementMode.JOYSTICK,
                                                    showMoveStick = mm != MovementMode.REAL_LIFE
                                                )
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                            Text(
                                text = settings.movementMode.desc,
                                fontFamily = MonoFont,
                                fontSize = 10.sp,
                                color = NeonColors.TextSecondary
                            )

                            SectionLabel("MOVING JOYSTICK (PLAY FROM ONE SPOT)", accent)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                JoystickStyle.entries.forEach { js ->
                                    ChipChoice(
                                        label = js.label,
                                        active = settings.joystickStyle == js,
                                        accent = accent,
                                        onClick = { onUpdate { it.copy(joystickStyle = js) } },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                            SliderRow("Joystick Size", settings.joystickSizeDp.toFloat(), 84f..156f, accent, suffix = "dp") { v ->
                                onUpdate { it.copy(joystickSizeDp = v.toInt()) }
                            }
                            SliderRow("Joystick Move Speed", settings.joystickSpeedMult, 0.5f..2.0f, accent, suffix = "x") { v ->
                                onUpdate { it.copy(joystickSpeedMult = v) }
                            }

                            SectionLabel("REAL-LIFE 4-WAY WALKING (FWD / BACK / LEFT / RIGHT)", accent)
                            ToggleRow("4-Way Footstep Walk Tracking (PDR)", settings.pdrWalkEnabled, accent) { v ->
                                onUpdate { it.copy(pdrWalkEnabled = v) }
                            }
                            SliderRow("Step Distance Scale", settings.stepStrideScale, 0.5f..2.0f, accent, suffix = "x") { v ->
                                onUpdate { it.copy(stepStrideScale = v) }
                            }
                            SliderRow("Step Trigger Sensitivity", settings.stepSensitivity, 0.5f..2.0f, accent, suffix = "x") { v ->
                                onUpdate { it.copy(stepSensitivity = v) }
                            }
                        }

                        SettingsTab.SCOPES -> {
                            // Live Scope Optic Preview Box
                            val previewWeapon = state.selectedWeapon
                            val effectiveStyle = if (settings.scopeReticleStyle == ScopeReticleStyle.AUTO) {
                                when (previewWeapon) {
                                    WeaponId.LANCER_SNIPER -> ScopeReticleStyle.MIL_DOT
                                    WeaponId.CHRONO_DMR -> ScopeReticleStyle.DUPLEX
                                    WeaponId.AETHER_PLASMA, WeaponId.NOVA_ARC -> ScopeReticleStyle.PLASMA_GRID
                                    WeaponId.MK18_CARBINE -> ScopeReticleStyle.CHEVRON
                                    WeaponId.VIPER_SMG -> ScopeReticleStyle.HOLO_BOX
                                    else -> ScopeReticleStyle.AUTO
                                }
                            } else settings.scopeReticleStyle

                            val previewColor = if (settings.scopeColorHex != 0L) Color(settings.scopeColorHex) else previewWeapon.color
                            Surface(
                                color = Color(0xFF040814),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(146.dp)
                                    .border(1.dp, previewColor.copy(alpha = 0.65f), RoundedCornerShape(12.dp))
                            ) {
                                Box(modifier = Modifier.fillMaxSize()) {
                                    ScopeReticleCanvas(
                                        weapon = previewWeapon,
                                        effectiveStyle = effectiveStyle,
                                        retColor = previewColor,
                                        heatLevel = 0.42f,
                                        hydraSpool = 0.72f,
                                        vignetteAlpha = settings.scopeVignetteAlpha,
                                        thicknessMult = settings.scopeThickness,
                                        scaleMult = settings.scopeScale,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    Text(
                                        text = "${previewWeapon.shortName} · ${settings.scopeReticleStyle.label.uppercase()}",
                                        fontFamily = MonoFont,
                                        fontSize = 9.sp,
                                        color = previewColor,
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .padding(10.dp)
                                            .background(Color(0xCC050A18), RoundedCornerShape(4.dp))
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }

                            SectionLabel("OPTIC RETICLE OVERRIDE (8 STYLES)", accent)
                            val styles = ScopeReticleStyle.entries
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                styles.take(4).forEach { rs ->
                                    ChipChoice(
                                        label = rs.label.substringBefore(" "),
                                        active = settings.scopeReticleStyle == rs,
                                        accent = accent,
                                        onClick = { onUpdate { it.copy(scopeReticleStyle = rs) } },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                styles.drop(4).forEach { rs ->
                                    ChipChoice(
                                        label = rs.label.substringBefore(" "),
                                        active = settings.scopeReticleStyle == rs,
                                        accent = accent,
                                        onClick = { onUpdate { it.copy(scopeReticleStyle = rs) } },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }

                            SectionLabel("SCOPE RETICLE COLOR", accent)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                ScopeColorPalette.forEach { (hex, label) ->
                                    val selected = settings.scopeColorHex == hex
                                    val swatchColor = if (hex == 0L) previewWeapon.color else Color(hex)
                                    Box(
                                        modifier = Modifier
                                            .height(48.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (selected) swatchColor.copy(alpha = 0.25f) else NeonColors.CardDark)
                                            .border(if (selected) 2.dp else 1.dp, if (selected) swatchColor else NeonColors.BorderDim, RoundedCornerShape(10.dp))
                                            .clickable { onUpdate { it.copy(scopeColorHex = hex) } }
                                            .padding(horizontal = 10.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                            Box(
                                                modifier = Modifier
                                                    .size(12.dp)
                                                    .clip(CircleShape)
                                                    .background(swatchColor)
                                            )
                                            Text(label, fontFamily = MonoFont, fontSize = 10.sp, color = if (selected) swatchColor else NeonColors.TextPrimary)
                                        }
                                    }
                                }
                            }

                            SliderRow("Scope Line Thickness", settings.scopeThickness, 0.6f..1.8f, accent, suffix = "x") { v ->
                                onUpdate { it.copy(scopeThickness = v) }
                            }
                            SliderRow("Scope Reticle Scale", settings.scopeScale, 0.7f..1.4f, accent, suffix = "x") { v ->
                                onUpdate { it.copy(scopeScale = v) }
                            }
                            ToggleRow("ADS Scope Optics Overlay", settings.scopeOverlay, accent) { v ->
                                onUpdate { it.copy(scopeOverlay = v) }
                            }
                            ToggleRow("Hold-to-ADS (Release to Unscope)", settings.holdToAds, accent) { v ->
                                onUpdate { it.copy(holdToAds = v) }
                            }
                            ToggleRow("Scope Breathing Sway", settings.scopeBreathSway, accent) { v ->
                                onUpdate { it.copy(scopeBreathSway = v) }
                            }
                            SliderRow("Scope Zoom Multiplier", settings.scopeZoomMult, 0.7f..1.6f, accent, suffix = "x") { v ->
                                onUpdate { it.copy(scopeZoomMult = v) }
                            }
                            SliderRow("Scope Vignette Darkness", settings.scopeVignetteAlpha, 0.25f..1.0f, accent, suffix = "%") { v ->
                                onUpdate { it.copy(scopeVignetteAlpha = v) }
                            }

                            SectionLabel("GUN ANIMATION STYLE", accent)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                WeaponAnimStyle.entries.forEach { wa ->
                                    ChipChoice(
                                        label = wa.label.substringBefore(" "),
                                        active = settings.weaponAnimStyle == wa,
                                        accent = accent,
                                        onClick = { onUpdate { it.copy(weaponAnimStyle = wa) } },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }

                            SectionLabel("GUN SOUND PACK", accent)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                AudioPackStyle.entries.forEach { ap ->
                                    ChipChoice(
                                        label = ap.label,
                                        active = settings.audioPackStyle == ap,
                                        accent = accent,
                                        onClick = {
                                            onUpdate { it.copy(audioPackStyle = ap) }
                                            onPreviewSound()
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = onPreviewSound,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("test_gun_sound_button")
                            ) {
                                Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("TEST ${previewWeapon.shortName} SOUND (${settings.audioPackStyle.label.uppercase()})", fontFamily = DisplayFont, fontSize = 12.sp, color = accent)
                            }

                            SectionLabel("GUN MECHANICS & VIEWMODEL", accent)
                            ToggleRow("Auto-Fire When Locked on Target", settings.autoFireOnLock, accent) { v ->
                                onUpdate { it.copy(autoFireOnLock = v) }
                            }
                            ToggleRow("Auto-Reload Empty Magazine", settings.autoReload, accent) { v ->
                                onUpdate { it.copy(autoReload = v) }
                            }
                            ToggleRow("Muzzle Flash Glow", settings.muzzleFlashEnabled, accent) { v ->
                                onUpdate { it.copy(muzzleFlashEnabled = v) }
                            }
                            ToggleRow("3D Muzzle Sparks & Starburst", settings.showMuzzleSparks, accent) { v ->
                                onUpdate { it.copy(showMuzzleSparks = v) }
                            }
                            ToggleRow("3D Glowing Bullet Tracers", settings.bulletTracers, accent) { v ->
                                onUpdate { it.copy(bulletTracers = v) }
                            }
                            SliderRow("Gun Model Scale", settings.weaponScale, 0.75f..1.35f, accent, suffix = "x") { v ->
                                onUpdate { it.copy(weaponScale = v) }
                            }
                            SliderRow("Gun Hip Offset X", settings.weaponHipOffsetX, -0.12f..0.12f, accent, suffix = "") { v ->
                                onUpdate { it.copy(weaponHipOffsetX = v) }
                            }
                            SliderRow("Gun Hip Offset Y", settings.weaponHipOffsetY, -0.12f..0.12f, accent, suffix = "") { v ->
                                onUpdate { it.copy(weaponHipOffsetY = v) }
                            }
                        }

                        SettingsTab.CONTROLS -> {
                            SectionLabel("SCREEN ORIENTATION", accent)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                OrientationMode.entries.forEach { mode ->
                                    ChipChoice(
                                        label = mode.label,
                                        active = settings.orientationMode == mode,
                                        accent = accent,
                                        onClick = { onUpdate { it.copy(orientationMode = mode) } },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }

                            ToggleRow("World-Locked Gyroscope Aim", settings.gyroEnabled, accent) { v ->
                                onUpdate { it.copy(gyroEnabled = v) }
                            }
                            SliderRow("Gyroscope Sensitivity", settings.gyroSensitivity, 0.3f..2.4f, accent) { v ->
                                onUpdate { it.copy(gyroSensitivity = v) }
                            }
                            SliderRow("Touch Aim Sensitivity", settings.touchSensitivity, 0.3f..2.4f, accent) { v ->
                                onUpdate { it.copy(touchSensitivity = v) }
                            }
                            SliderRow("ADS Aim Sensitivity", settings.adsSensitivity, 0.2f..1.5f, accent) { v ->
                                onUpdate { it.copy(adsSensitivity = v) }
                            }
                            SliderRow("Sniper / DMR Scope Sensitivity", settings.scopeSensitivity, 0.15f..1.2f, accent) { v ->
                                onUpdate { it.copy(scopeSensitivity = v) }
                            }
                            SliderRow("Camera FOV", settings.fov, 48f..84f, accent, suffix = "°") { v ->
                                onUpdate { it.copy(fov = v) }
                            }
                            SliderRow("Drone Physics Agility", settings.dronePhysicsIntensity, 0.5f..1.6f, accent, suffix = "x") { v ->
                                onUpdate { it.copy(dronePhysicsIntensity = v) }
                            }

                            ToggleRow("Invert Vertical Look (Y-Axis)", settings.invertY, accent) { v ->
                                onUpdate { it.copy(invertY = v) }
                            }
                            ToggleRow("Left-Handed Controls (Fire on Left)", settings.leftHanded, accent) { v ->
                                onUpdate { it.copy(leftHanded = v) }
                            }
                            ToggleRow("Auto-Collect Nearby Ground Loot", settings.autoCollect, accent) { v ->
                                onUpdate { it.copy(autoCollect = v) }
                            }
                            ToggleRow("Unlock All 9 Guns (Practice)", settings.unlockAllPractice, accent) { v ->
                                onUpdate { it.copy(unlockAllPractice = v) }
                            }
                        }

                        SettingsTab.UI_HUD -> {
                            Surface(
                                color = Color(0xFF060B18),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column {
                                        Text("LIVE UI PREVIEW", fontFamily = MonoFont, fontSize = 9.sp, color = accent)
                                        Text(
                                            text = "${settings.crosshairStyle.label.uppercase()} · ${settings.fireButtonStyle.label.uppercase()} · ${(settings.uiScale * 100).toInt()}%",
                                            fontFamily = DisplayFont,
                                            fontSize = 12.sp,
                                            color = Color.White
                                        )
                                    }
                                    CrosshairPreviewMini(
                                        style = settings.crosshairStyle,
                                        color = Color(settings.crosshairColorHex),
                                        scale = settings.crosshairSize
                                    )
                                }
                            }

                            SectionLabel("HUD ACCENT THEME", accent)
                            ColorSwatchRow(
                                palette = AccentPalette,
                                selectedHex = settings.accentColorHex,
                                onSelect = { hex -> onUpdate { it.copy(accentColorHex = hex) } }
                            )

                            SectionLabel("CROSSHAIR STYLE", accent)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                CrosshairStyle.entries.forEach { cs ->
                                    ChipChoice(
                                        label = cs.label,
                                        active = settings.crosshairStyle == cs,
                                        accent = accent,
                                        onClick = { onUpdate { it.copy(crosshairStyle = cs) } },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }

                            SectionLabel("CROSSHAIR COLOR", accent)
                            ColorSwatchRow(
                                palette = CrosshairPalette,
                                selectedHex = settings.crosshairColorHex,
                                onSelect = { hex -> onUpdate { it.copy(crosshairColorHex = hex) } }
                            )

                            SliderRow("Crosshair Size", settings.crosshairSize, 0.65f..1.65f, accent) { v ->
                                onUpdate { it.copy(crosshairSize = v) }
                            }

                            SectionLabel("FIRE BUTTON STYLE", accent)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                FireButtonStyle.entries.forEach { fs ->
                                    ChipChoice(
                                        label = fs.label,
                                        active = settings.fireButtonStyle == fs,
                                        accent = accent,
                                        onClick = { onUpdate { it.copy(fireButtonStyle = fs) } },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }

                            SliderRow("Fire Button Size", settings.fireButtonSizeDp.toFloat(), 76f..124f, accent, suffix = "dp") { v ->
                                onUpdate { it.copy(fireButtonSizeDp = v.toInt()) }
                            }
                            SliderRow("UI Scale", settings.uiScale, 0.80f..1.20f, accent, suffix = "%") { v ->
                                onUpdate { it.copy(uiScale = v) }
                            }
                            SliderRow("Weapon Bar Scale", settings.weaponBarScale, 0.85f..1.25f, accent, suffix = "%") { v ->
                                onUpdate { it.copy(weaponBarScale = v) }
                            }
                            SliderRow("HUD Opacity", settings.hudOpacity, 0.40f..1.0f, accent, suffix = "%") { v ->
                                onUpdate { it.copy(hudOpacity = v) }
                            }
                            SliderRow("3D Ground Grid Opacity", settings.gridOpacity, 0.10f..0.90f, accent, suffix = "%") { v ->
                                onUpdate { it.copy(gridOpacity = v) }
                            }

                            SectionLabel("HUD VISIBILITY", accent)
                            ToggleRow("3D Arena Ground Grid", settings.showWorldGrid, accent) { v ->
                                onUpdate { it.copy(showWorldGrid = v) }
                            }
                            ToggleRow("Top 360° Compass Bar", settings.showCompass, accent) { v ->
                                onUpdate { it.copy(showCompass = v) }
                            }
                            ToggleRow("Off-Screen Enemy Arrows", settings.showEdgeArrows, accent) { v ->
                                onUpdate { it.copy(showEdgeArrows = v) }
                            }
                            ToggleRow("Sector & GPS Telemetry Chip", settings.showTelemetry, accent) { v ->
                                onUpdate { it.copy(showTelemetry = v) }
                            }
                            ToggleRow("Kill Feed Banner", settings.showKillFeed, accent) { v ->
                                onUpdate { it.copy(showKillFeed = v) }
                            }
                            ToggleRow("Bottom Weapon Switcher Bar", settings.showWeaponBar, accent) { v ->
                                onUpdate { it.copy(showWeaponBar = v) }
                            }

                            OutlinedButton(
                                onClick = onResetUi,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("reset_ui_button")
                            ) {
                                Icon(Icons.Filled.RestartAlt, contentDescription = null, tint = NeonColors.Amber, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("RESET UI TO DEFAULTS", fontFamily = DisplayFont, fontSize = 12.sp, color = NeonColors.Amber)
                            }
                        }

                        SettingsTab.AUDIO_FX -> {
                            SliderRow("Master Volume", settings.masterVolume, 0f..1f, accent, suffix = "%") { v ->
                                onUpdate { it.copy(masterVolume = v) }
                            }

                            SectionLabel("GUN SOUND PACK", accent)
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                                AudioPackStyle.entries.forEach { ap ->
                                    ChipChoice(
                                        label = ap.label,
                                        active = settings.audioPackStyle == ap,
                                        accent = accent,
                                        onClick = {
                                            onUpdate { it.copy(audioPackStyle = ap) }
                                            onPreviewSound()
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = onPreviewSound,
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("PREVIEW WEAPON SOUND", fontFamily = DisplayFont, fontSize = 12.sp, color = accent)
                            }

                            SectionLabel("HITMARKER SOUND", accent)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                HitSoundStyle.entries.forEach { hs ->
                                    ChipChoice(
                                        label = hs.label,
                                        active = settings.hitSoundStyle == hs,
                                        accent = accent,
                                        onClick = { onUpdate { it.copy(hitSoundStyle = hs) } },
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }

                            ToggleRow("Haptic Recoil Feedback", settings.hapticsEnabled, accent) { v ->
                                onUpdate { it.copy(hapticsEnabled = v) }
                            }
                            SliderRow("Hitmarker X Scale", settings.hitmarkerScale, 0.6f..1.6f, accent, suffix = "x") { v ->
                                onUpdate { it.copy(hitmarkerScale = v) }
                            }
                            SliderRow("Screen Shake Intensity", settings.screenShakeMult, 0f..1.6f, accent, suffix = "x") { v ->
                                onUpdate { it.copy(screenShakeMult = v) }
                            }
                            SliderRow("Damage Flash Vignette", settings.damageFlashAlpha, 0f..1.0f, accent, suffix = "%") { v ->
                                onUpdate { it.copy(damageFlashAlpha = v) }
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }
        }
    }
}

@Composable
private fun SensorPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String,
    ok: Boolean,
    modifier: Modifier = Modifier
) {
    val col = if (ok) NeonColors.Emerald else NeonColors.Amber
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF0A1326))
            .border(1.dp, col.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Icon(icon, contentDescription = label, tint = col, modifier = Modifier.size(16.dp))
        Column {
            Text(label, fontFamily = MonoFont, fontSize = 8.sp, color = NeonColors.TextSecondary)
            Text(value, fontFamily = DisplayFont, fontSize = 9.sp, fontWeight = FontWeight.Bold, color = col, maxLines = 1)
        }
    }
}

@Composable
private fun ColorSwatchRow(
    palette: List<Pair<Long, String>>,
    selectedHex: Long,
    onSelect: (Long) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        palette.forEach { (hex, _) ->
            val selected = hex == selectedHex
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clickable { onSelect(hex) },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(if (selected) 36.dp else 30.dp)
                        .clip(CircleShape)
                        .background(Color(hex))
                        .border(if (selected) 3.dp else 1.5.dp, if (selected) Color.White else Color(0x55FFFFFF), CircleShape)
                )
            }
        }
    }
}

@Composable
private fun CrosshairPreviewMini(style: CrosshairStyle, color: Color, scale: Float) {
    Canvas(modifier = Modifier.size(42.dp)) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val sc = scale.coerceIn(0.65f, 1.5f)
        when (style) {
            CrosshairStyle.DOT -> drawCircle(color, radius = 4.dp.toPx() * sc, center = c)
            CrosshairStyle.CIRCLE -> {
                drawCircle(color, radius = 11.dp.toPx() * sc, center = c, style = Stroke(2.dp.toPx()))
                drawCircle(color, radius = 2.dp.toPx(), center = c)
            }
            CrosshairStyle.CHEVRON -> {
                val p = Path().apply {
                    moveTo(c.x - 8.dp.toPx() * sc, c.y + 5.dp.toPx() * sc)
                    lineTo(c.x, c.y - 3.dp.toPx() * sc)
                    lineTo(c.x + 8.dp.toPx() * sc, c.y + 5.dp.toPx() * sc)
                }
                drawPath(p, color, style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round))
            }
            CrosshairStyle.CROSS -> {
                val gap = 4.dp.toPx() * sc
                val arm = 11.dp.toPx() * sc
                drawLine(color, Offset(c.x - arm, c.y), Offset(c.x - gap, c.y), 2.dp.toPx(), cap = StrokeCap.Round)
                drawLine(color, Offset(c.x + gap, c.y), Offset(c.x + arm, c.y), 2.dp.toPx(), cap = StrokeCap.Round)
                drawLine(color, Offset(c.x, c.y - arm), Offset(c.x, c.y - gap), 2.dp.toPx(), cap = StrokeCap.Round)
                drawLine(color, Offset(c.x, c.y + gap), Offset(c.x, c.y + arm), 2.dp.toPx(), cap = StrokeCap.Round)
                drawCircle(color, radius = 1.8.dp.toPx(), center = c)
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String, accent: Color) {
    Text(text, fontFamily = MonoFont, fontSize = 10.sp, color = accent, letterSpacing = 1.sp)
}

@Composable
private fun ChipChoice(
    label: String,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) accent.copy(alpha = 0.24f) else NeonColors.CardDark)
            .border(1.2.dp, if (active) accent else NeonColors.BorderDim, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            fontFamily = DisplayFont,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = if (active) accent else NeonColors.TextPrimary,
            maxLines = 1
        )
    }
}

@Composable
private fun SliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    accent: Color,
    suffix: String = "x",
    onValueChange: (Float) -> Unit
) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, fontFamily = DisplayFont, fontSize = 13.sp, color = NeonColors.TextPrimary)
            val txt = when (suffix) {
                "%" -> "${(value * 100).toInt()}%"
                "°" -> "${value.toInt()}°"
                "dp" -> "${value.toInt()} dp"
                else -> "%.2f$suffix".format(value)
            }
            Text(txt, fontFamily = MonoFont, fontSize = 11.sp, color = accent)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = NeonColors.CardDark
            )
        )
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, accent: Color, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, fontFamily = DisplayFont, fontSize = 13.sp, color = NeonColors.TextPrimary)
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = NeonColors.VoidBlack,
                checkedTrackColor = accent
            )
        )
    }
}
