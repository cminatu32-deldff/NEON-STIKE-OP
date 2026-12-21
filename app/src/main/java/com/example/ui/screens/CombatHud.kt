package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.WindPower
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.runtime.LaunchedEffect
import com.example.model.CrosshairStyle
import com.example.model.EnemyType
import com.example.model.FireButtonStyle
import com.example.model.GameMode
import com.example.model.GameUiState
import com.example.model.GeoMath
import com.example.model.HitZone
import com.example.model.JoystickStyle
import com.example.model.MovementMode
import com.example.model.ScopeReticleStyle
import com.example.model.ScreenPhase
import com.example.model.SpikeState
import com.example.model.WeaponId
import com.example.ui.theme.DisplayFont
import com.example.ui.theme.MonoFont
import com.example.ui.theme.NeonColors
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun CombatHud(
    state: GameUiState,
    onAimDrag: (Float, Float) -> Unit,
    onMoveRelative: (Float, Float) -> Unit = { _, _ -> },
    onMoveContinuous: (Float, Float, Float) -> Unit = { _, _, _ -> },
    onFireStart: () -> Unit,
    onFireEnd: () -> Unit,
    onToggleAds: () -> Unit,
    onReload: () -> Unit,
    onDash: () -> Unit,
    onEmp: () -> Unit,
    onInspect: () -> Unit,
    onCollectPickup: (String) -> Unit,
    onSelectWeapon: (WeaponId) -> Unit,
    onSpikeHold: (Boolean) -> Unit,
    onOpenMap: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenBuyArmory: () -> Unit,
    onRecenter: () -> Unit,
    onCycleOrientation: () -> Unit,
    onToggleMute: () -> Unit
) {
    val weapon = state.selectedWeapon
    val ammo = state.ammoMap[weapon]
    val clip = ammo?.clip ?: 0
    val reserve = ammo?.reserve ?: 0
    val clipFrac = (clip.toFloat() / weapon.clipSize.coerceAtLeast(1)).coerceIn(0f, 1f)
    val lowHp = state.alive && state.hp <= 30
    val canCollect = state.alive && state.nearestPickup != null && state.nearestPickupDist <= 6.8f
    var isFiringPressed by remember { mutableStateOf(false) }
    var hitmarkerVisible by remember { mutableStateOf(false) }
    var dmgFlashVisible by remember { mutableStateOf(false) }
    val s = state.settings
    val hudAccent = Color(s.accentColorHex)
    val hudAlpha = s.hudOpacity.coerceIn(0.4f, 1f)
    val uiScale = s.uiScale.coerceIn(0.8f, 1.2f)

    LaunchedEffect(state.hitmarkerSeq) {
        if (state.hitmarkerSeq > 0L) {
            hitmarkerVisible = true
            delay(170L)
            hitmarkerVisible = false
        }
    }
    LaunchedEffect(state.damageFlashSeq) {
        if (state.damageFlashSeq > 0L) {
            dmgFlashVisible = true
            delay(220L)
            dmgFlashVisible = false
        }
    }

    val shakePx = (state.shakeStrength * s.screenShakeMult).coerceIn(0f, 1.8f) * 10f
    val shakeX = if (shakePx > 0.2f) (sin(state.hitmarkerSeq * 1.9f + state.shakeStrength * 45f) * shakePx).roundToInt() else 0
    val shakeY = if (shakePx > 0.2f) (cos(state.damageFlashSeq * 2.3f + state.shakeStrength * 51f) * shakePx * 0.7f).roundToInt() else 0

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(state.settings.touchSensitivity, state.settings.adsSensitivity, state.settings.scopeSensitivity, state.isAds, weapon) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    val mult = if (state.isAds) {
                        if (weapon == WeaponId.LANCER_SNIPER || weapon == WeaponId.CHRONO_DMR) state.settings.scopeSensitivity else state.settings.adsSensitivity
                    } else state.settings.touchSensitivity
                    onAimDrag(dragAmount.x * mult, dragAmount.y * mult)
                }
            }
    ) {
        val wide = maxWidth > maxHeight

        // Full per-weapon ADS Scope overlay
        if (state.isAds && state.settings.scopeOverlay) {
            ScopeOverlayView(
                weapon = weapon,
                reticleStyle = s.scopeReticleStyle,
                isLocked = state.lockedTargetName != null,
                isHead = state.lockedTargetZone == HitZone.HEAD,
                targetDistM = state.lockedTargetDist,
                heatLevel = state.heatLevel,
                hydraSpool = state.hydraSpoolFrac,
                vignetteAlpha = s.scopeVignetteAlpha,
                zoomMult = s.scopeZoomMult,
                scopeColorHex = s.scopeColorHex,
                thicknessMult = s.scopeThickness,
                scaleMult = s.scopeScale
            )
        }

        // Low HP or Hit Damage crimson vignette
        if (lowHp || (dmgFlashVisible && s.damageFlashAlpha > 0.02f)) {
            val alpha = when {
                dmgFlashVisible -> s.damageFlashAlpha.coerceIn(0.05f, 0.95f)
                else -> 0.44f
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.radialGradient(
                            colors = listOf(Color.Transparent, NeonColors.Crimson.copy(alpha = alpha))
                        )
                    )
            )
        }

        // Safe-area HUD layer with subtle screen shake
        Box(
            modifier = Modifier
                .fillMaxSize()
                .offset { IntOffset(shakeX, shakeY) }
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            // 1. TOP BAR: Sector/GPS Telemetry + Live Compass + Score/Spike + Utility Icons
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                // Left Telemetry Chip (Sector + GPS Accuracy + Walked Distance)
                if (s.showTelemetry) {
                    Surface(
                        color = Color(0xE8071024),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .alpha(hudAlpha)
                            .border(1.dp, hudAccent.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)) {
                            Text(
                                text = "${state.selectedMap.shortName} · ${state.currentSector.uppercase()}",
                                fontFamily = MonoFont,
                                fontSize = (9f * uiScale).sp,
                                color = hudAccent
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = if (state.mode == GameMode.SPIKE_OPS) "${state.credits} CR" else "${state.kills}K·${state.headshots}HS",
                                    fontFamily = MonoFont,
                                    fontSize = (11f * uiScale).sp,
                                    color = if (state.mode == GameMode.SPIKE_OPS) NeonColors.Amber else Color.White
                                )
                                Text(
                                    text = buildString {
                                        val modeTag = when (s.movementMode) {
                                            MovementMode.REAL_LIFE -> if (state.gpsActive) "GPS" else "WALK"
                                            MovementMode.JOYSTICK -> "STICK"
                                            MovementMode.HYBRID -> "WALK+STICK"
                                        }
                                        append(modeTag)
                                        if (state.gpsActive && s.movementMode != MovementMode.JOYSTICK && state.gpsAccuracyM > 0f) {
                                            append(" ±${state.gpsAccuracyM.toInt()}m")
                                        }
                                        append(" · ${state.distanceWalkedM.toInt()}m")
                                        if (state.lastMoveDirLabel != "IDLE") append(" [${state.lastMoveDirLabel}]")
                                        else if (state.pdrSteps > 0 && s.movementMode != MovementMode.JOYSTICK) append(" (${state.pdrSteps}st)")
                                    },
                                    fontFamily = MonoFont,
                                    fontSize = (9f * uiScale).sp,
                                    color = if (state.lastMoveDirLabel != "IDLE") NeonColors.Amber else if (state.gpsActive || state.pdrActive || s.movementMode != MovementMode.REAL_LIFE) NeonColors.Emerald else NeonColors.Sky
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val envCol = Color(state.envProfile.mode.badgeColorHex)
                                Text(
                                    text = "ENV:${state.envProfile.mode.label}",
                                    fontFamily = MonoFont,
                                    fontSize = (8f * uiScale).sp,
                                    color = envCol
                                )
                                // Live 3-zone camera obstacle mini-bars (L / C / R)
                                Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.Bottom) {
                                    listOf(
                                        state.envProfile.obstacleLeft,
                                        state.envProfile.obstacleCenter,
                                        state.envProfile.obstacleRight
                                    ).forEach { obs ->
                                        val bh = (4f + obs * 7f).dp
                                        val bc = if (obs > 0.60f) NeonColors.Crimson else if (obs > 0.35f) NeonColors.Amber else NeonColors.Emerald
                                        Box(
                                            modifier = Modifier
                                                .width(4.dp)
                                                .height(bh)
                                                .clip(RoundedCornerShape(1.dp))
                                                .background(bc)
                                        )
                                    }
                                }
                                Text(
                                    text = "${state.fpsEstimate}FPS·${state.qualityTier.label.take(4)}",
                                    fontFamily = MonoFont,
                                    fontSize = (8f * uiScale).sp,
                                    color = NeonColors.TextSecondary
                                )
                            }
                        }
                    }
                } else {
                    Spacer(Modifier.width(8.dp))
                }

                // Center Score + LIVE 360° COMPASS BAR with enemy & loot blips!
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                    modifier = Modifier.alpha(hudAlpha)
                ) {
                    if (s.showCompass) {
                        CompassStrip(state = state, accent = hudAccent)
                    }

                    Surface(
                        color = Color(0xE8071024),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.border(1.dp, NeonColors.BorderDim, RoundedCornerShape(10.dp))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("${state.blueScore}", fontFamily = DisplayFont, fontSize = (16f * uiScale).sp, color = NeonColors.Sky)
                            Text(
                                text = when {
                                    state.spikeState == SpikeState.PLANTED -> "SPIKE ${state.spikeTimerSec.toInt()}s"
                                    state.phase == ScreenPhase.BUY_PHASE -> "BUY ${state.buyPhaseLeftSec.toInt()}s"
                                    state.mode == GameMode.SPIKE_OPS -> "R${state.roundNumber} · ${GeoMath.formatClock(state.timeLeftSec)}"
                                    else -> GeoMath.formatClock(state.timeLeftSec)
                                },
                                fontFamily = MonoFont,
                                fontSize = (11f * uiScale).sp,
                                color = if (state.spikeState == SpikeState.PLANTED) NeonColors.Crimson else Color.White
                            )
                            Text("${state.redScore}", fontFamily = DisplayFont, fontSize = (16f * uiScale).sp, color = NeonColors.Crimson)
                        }
                    }

                    if (s.showKillFeed) {
                        state.killFeed.take(1).forEach { kf ->
                            Surface(color = Color(0xE0050814), shape = RoundedCornerShape(5.dp)) {
                                Text(
                                    text = "${kf.killer} [${kf.weaponShort}${if (kf.isHeadshot) " HS" else ""}] ${kf.victim}",
                                    fontFamily = MonoFont,
                                    fontSize = 9.sp,
                                    color = if (kf.isHeadshot) NeonColors.Amber else NeonColors.TextPrimary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }
                }

                // Right Utility Icons (all 48dp accessible touch targets)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (state.mode == GameMode.SPIKE_OPS && state.phase == ScreenPhase.BUY_PHASE) {
                        IconButton(onClick = onOpenBuyArmory, modifier = Modifier.testTag("buy_armory_button")) {
                            Icon(Icons.Filled.ShoppingCart, contentDescription = "Open Buy Menu", tint = NeonColors.Amber)
                        }
                    }
                    IconButton(onClick = onOpenMap, modifier = Modifier.testTag("map_button")) {
                        Icon(Icons.Filled.Map, contentDescription = "Tactical Map", tint = state.selectedMap.accentColor)
                    }
                    IconButton(onClick = onRecenter, modifier = Modifier.testTag("recenter_button")) {
                        Icon(Icons.Filled.CenterFocusStrong, contentDescription = "Recenter AR", tint = Color.White)
                    }
                    IconButton(onClick = onToggleMute) {
                        Icon(
                            if (state.muted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = "Mute Audio",
                            tint = if (state.muted) NeonColors.Crimson else NeonColors.TextSecondary
                        )
                    }
                    IconButton(onClick = onOpenSettings, modifier = Modifier.testTag("hud_settings_button")) {
                        Icon(Icons.Filled.Settings, contentDescription = "Settings", tint = Color.White)
                    }
                }
            }

            // 2. OFF-SCREEN DIRECTIONAL ENEMY & LOOT INDICATORS (Turn phone left/right/behind!)
            if (s.showEdgeArrows) {
                DirectionalEdgeIndicators(
                    state = state,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .offset(y = (-46).dp)
                        .alpha(hudAlpha)
                        .fillMaxWidth()
                )
            }

            // 3. CENTER CROSSHAIR + HITMARKER + TARGET ZONE LOCK + FLOATING HIT NUMBERS
            Box(modifier = Modifier.align(Alignment.Center)) {
                val lockCol = when {
                    state.lockedTargetZone == HitZone.HEAD -> NeonColors.Amber
                    state.lockedTargetName != null -> NeonColors.Crimson
                    else -> Color(s.crosshairColorHex)
                }
                if (!(state.isAds && s.scopeOverlay)) {
                    CrosshairGraphic(
                        style = s.crosshairStyle,
                        color = lockCol,
                        isAds = state.isAds,
                        sizeMult = s.crosshairSize
                    )
                }
                if (hitmarkerVisible) {
                    val hmCol = if (state.hitmarkerCrit) NeonColors.Amber else Color.White
                    val hmScale = s.hitmarkerScale.coerceIn(0.6f, 1.6f)
                    Canvas(modifier = Modifier.size((36f * hmScale).dp).align(Alignment.Center)) {
                        val c = Offset(size.width / 2f, size.height / 2f)
                        val inner = 4.dp.toPx() * hmScale
                        val outer = 13.dp.toPx() * hmScale
                        val stroke = (if (state.hitmarkerCrit) 3.0f else 2.2f).dp.toPx()
                        drawLine(hmCol, Offset(c.x - outer, c.y - outer), Offset(c.x - inner, c.y - inner), stroke, cap = StrokeCap.Round)
                        drawLine(hmCol, Offset(c.x + outer, c.y - outer), Offset(c.x + inner, c.y - inner), stroke, cap = StrokeCap.Round)
                        drawLine(hmCol, Offset(c.x - outer, c.y + outer), Offset(c.x - inner, c.y + inner), stroke, cap = StrokeCap.Round)
                        drawLine(hmCol, Offset(c.x + outer, c.y + outer), Offset(c.x + inner, c.y + inner), stroke, cap = StrokeCap.Round)
                    }
                }

                if (state.lockedTargetName != null) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .offset(y = 34.dp)
                    ) {
                        val aiTag = state.lockedTargetAiState?.let { " [${it.label}]" } ?: ""
                        val shdTag = if (state.lockedTargetShielded) " · SHIELDED" else ""
                        Text(
                            text = "${state.lockedTargetZone?.label ?: "LOCK"} · ${state.lockedTargetName}$aiTag$shdTag (${state.lockedTargetDist.toInt()}m)",
                            fontFamily = MonoFont,
                            fontSize = 10.sp,
                            color = if (state.lockedTargetShielded) NeonColors.Sky else lockCol,
                            modifier = Modifier
                                .background(Color(0xD0050814), RoundedCornerShape(4.dp))
                                .padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                        Spacer(Modifier.height(2.dp))
                        Box(
                            modifier = Modifier
                                .width(76.dp)
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(Color(0x991E293B))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(state.lockedTargetHpPct.coerceIn(0f, 1f))
                                    .background(lockCol)
                            )
                        }
                    }
                }

                state.floatingHits.forEach { fh ->
                    Text(
                        text = fh.text,
                        fontFamily = DisplayFont,
                        fontSize = if (fh.isCrit) 18.sp else 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(fh.colorHex),
                        modifier = Modifier.offset { IntOffset(fh.offsetX.roundToInt(), fh.offsetY.roundToInt()) }
                    )
                }
            }

            // Toast notification
            state.toastText?.let { msg ->
                Surface(
                    color = Color(0xD0071024),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 74.dp)
                        .border(1.dp, Color(state.toastColorHex), RoundedCornerShape(10.dp))
                ) {
                    Text(
                        text = msg,
                        fontFamily = DisplayFont,
                        fontSize = 12.sp,
                        color = Color(state.toastColorHex),
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp)
                    )
                }
            }

            // 4. PROXIMITY GROUND LOOT COLLECT & SPIKE PLANT/DEFUSE BUTTON
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = if (wide) 68.dp else 124.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (canCollect && state.nearestPickup != null) {
                    val p = state.nearestPickup
                    Row(
                        modifier = Modifier
                            .height(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(p.type.color)
                            .clickable { onCollectPickup(p.id) }
                            .padding(horizontal = 16.dp)
                            .testTag("collect_loot_button"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Filled.Inventory2, contentDescription = null, tint = NeonColors.VoidBlack, modifier = Modifier.size(18.dp))
                        Text(
                            text = "COLLECT ${p.type.label.uppercase()} (${state.nearestPickupDist.toInt()}m)",
                            fontFamily = DisplayFont,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = NeonColors.VoidBlack
                        )
                    }
                }

                if (state.spikeActionLabel != null && state.alive) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(NeonColors.Crimson)
                            .pointerInput(Unit) {
                                detectTapGestures(
                                    onPress = {
                                        onSpikeHold(true)
                                        tryAwaitRelease()
                                        onSpikeHold(false)
                                    }
                                )
                            }
                            .padding(horizontal = 18.dp, vertical = 10.dp)
                            .testTag("spike_action_button")
                    ) {
                        Text(
                            text = state.spikeActionLabel,
                            fontFamily = DisplayFont,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                        if (state.spikeActionProgress > 0f) {
                            Spacer(Modifier.height(4.dp))
                            LinearProgressIndicator(
                                progress = { state.spikeActionProgress },
                                color = Color.White,
                                trackColor = Color.Black.copy(alpha = 0.35f),
                                modifier = Modifier
                                    .width(150.dp)
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(3.dp))
                            )
                        }
                    }
                }
            }

            // 4B. Movement Control (360° Analog Joystick OR 4-Way D-Pad) — respects MovementMode!
            val showMoveControls = (s.movementMode == MovementMode.JOYSTICK || s.movementMode == MovementMode.HYBRID) || s.showMoveStick
            if (showMoveControls) {
                val padAlign = if (s.leftHanded) Alignment.BottomEnd else Alignment.BottomStart
                val padModifier = Modifier
                    .align(padAlign)
                    .alpha(hudAlpha)
                    .padding(
                        bottom = if (wide) 58.dp else 118.dp,
                        start = if (s.leftHanded) 0.dp else 8.dp,
                        end = if (s.leftHanded) 8.dp else 0.dp
                    )
                if (s.joystickStyle == JoystickStyle.ANALOG) {
                    VirtualMoveJoystick(
                        accent = hudAccent,
                        sizeDp = s.joystickSizeDp,
                        onMoveContinuous = onMoveContinuous,
                        modifier = padModifier
                    )
                } else {
                    MovementDPad(
                        accent = hudAccent,
                        onStep = onMoveRelative,
                        modifier = padModifier
                    )
                }
            }

            // 5. COMBAT ACTION CLUSTER (Respects Left-Handed mode, Fire Button Style, Size, Opacity & Scale!)
            val fireAlign = if (s.leftHanded) Alignment.BottomStart else Alignment.BottomEnd
            val fireHAlign = if (s.leftHanded) Alignment.Start else Alignment.End
            val fireBtnSize = (s.fireButtonSizeDp * uiScale).roundToInt().coerceIn(72, 132)
            Column(
                modifier = Modifier
                    .align(fireAlign)
                    .alpha(hudAlpha)
                    .padding(
                        bottom = if (wide) 56.dp else 116.dp,
                        end = if (s.leftHanded) 0.dp else 4.dp,
                        start = if (s.leftHanded) 4.dp else 0.dp
                    ),
                horizontalAlignment = fireHAlign,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TacticalCircleBtn(
                        label = "INS",
                        active = false,
                        accent = NeonColors.TextSecondary,
                        onClick = onInspect,
                        modifier = Modifier.testTag("inspect_button")
                    ) {
                        Icon(Icons.Filled.Visibility, contentDescription = "Inspect", tint = NeonColors.TextPrimary, modifier = Modifier.size(18.dp))
                    }
                    TacticalCircleBtn(
                        label = if (state.empCharge >= 100) "EMP" else "${state.empCharge}%",
                        active = state.empCharge >= 100,
                        accent = hudAccent,
                        onClick = onEmp,
                        modifier = Modifier.testTag("emp_button")
                    ) {
                        Icon(Icons.Filled.Bolt, contentDescription = "EMP Shockwave", tint = if (state.empCharge >= 100) NeonColors.VoidBlack else hudAccent, modifier = Modifier.size(20.dp))
                    }
                    TacticalCircleBtn(
                        label = "DASH",
                        active = false,
                        accent = if (state.dashCooldownFrac <= 0f) hudAccent else NeonColors.BorderDim,
                        onClick = onDash,
                        modifier = Modifier.testTag("dash_button")
                    ) {
                        Icon(Icons.Filled.WindPower, contentDescription = "Dash", tint = if (state.dashCooldownFrac <= 0f) hudAccent else NeonColors.TextSecondary, modifier = Modifier.size(18.dp))
                    }
                }

                val adsBadge = when (weapon) {
                    WeaponId.LANCER_SNIPER -> "${(8f * s.scopeZoomMult).roundToInt()}X"
                    WeaponId.CHRONO_DMR -> "${(4f * s.scopeZoomMult).roundToInt()}X"
                    WeaponId.MK18_CARBINE -> "${(2f * s.scopeZoomMult).roundToInt()}X"
                    else -> "ADS"
                }

                val actionContent: @Composable () -> Unit = {
                    if (s.holdToAds) {
                        Column(
                            modifier = Modifier
                                .size(50.dp)
                                .clip(CircleShape)
                                .background(if (state.isAds) hudAccent else Color(0xCC071024))
                                .border(1.5.dp, hudAccent.copy(alpha = if (state.isAds) 1f else 0.78f), CircleShape)
                                .pointerInput(Unit) {
                                    detectTapGestures(
                                        onPress = {
                                            if (!state.isAds) onToggleAds()
                                            tryAwaitRelease()
                                            onToggleAds()
                                        }
                                    )
                                }
                                .testTag("ads_button"),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(Icons.Filled.GpsFixed, contentDescription = "Hold ADS", tint = if (state.isAds) NeonColors.VoidBlack else hudAccent, modifier = Modifier.size(20.dp))
                            Text(adsBadge, fontFamily = MonoFont, fontSize = 8.sp, color = if (state.isAds) NeonColors.VoidBlack else Color.White)
                        }
                    } else {
                        TacticalCircleBtn(
                            label = adsBadge,
                            active = state.isAds,
                            accent = hudAccent,
                            onClick = onToggleAds,
                            modifier = Modifier.testTag("ads_button")
                        ) {
                            Icon(Icons.Filled.GpsFixed, contentDescription = "Toggle ADS", tint = if (state.isAds) NeonColors.VoidBlack else hudAccent, modifier = Modifier.size(20.dp))
                        }
                    }
                    TacticalCircleBtn(
                        label = if (state.reloading) "RLD" else "$clip",
                        active = false,
                        accent = if (clip <= 2) NeonColors.Amber else NeonColors.TextSecondary,
                        onClick = onReload,
                        modifier = Modifier.testTag("reload_button")
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Reload", tint = if (clip <= 2) NeonColors.Amber else NeonColors.TextPrimary, modifier = Modifier.size(20.dp))
                    }
                }

                val fireBtnNode: @Composable () -> Unit = {
                    BulletFireButton(
                        style = s.fireButtonStyle,
                        accent = weapon.color,
                        ammoFrac = if (weapon.hasOverheat) (1f - state.heatLevel).coerceIn(0f, 1f) else clipFrac,
                        overheated = state.overheated,
                        pressed = isFiringPressed,
                        sizeDp = fireBtnSize,
                        onPressChange = { down ->
                            isFiringPressed = down
                            if (down) onFireStart() else onFireEnd()
                        }
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (s.leftHanded) {
                        fireBtnNode()
                        actionContent()
                    } else {
                        actionContent()
                        fireBtnNode()
                    }
                }
            }

            // 6. BOTTOM DOCK: HP / Shield / Heat / Ammo + Optional Weapon Switcher
            val hpDock: @Composable () -> Unit = {
                Surface(
                    color = Color(0xE8071024),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .width(if (wide) 220.dp else 168.dp)
                        .border(1.dp, hudAccent.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                ) {
                    Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("HP ${state.hp}", fontFamily = MonoFont, fontSize = 11.sp, color = if (lowHp) NeonColors.Crimson else NeonColors.Emerald)
                            Text("SHD ${state.shield}", fontFamily = MonoFont, fontSize = 11.sp, color = NeonColors.Sky)
                        }
                        LinearProgressIndicator(
                            progress = { (state.hp.toFloat() / state.maxHp).coerceIn(0f, 1f) },
                            color = if (lowHp) NeonColors.Crimson else NeonColors.Emerald,
                            trackColor = Color(0xFF1E293B),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp))
                        )
                        if (weapon.hasOverheat) {
                            LinearProgressIndicator(
                                progress = { state.heatLevel.coerceIn(0f, 1f) },
                                color = if (state.overheated) NeonColors.Crimson else NeonColors.BlazeOrange,
                                trackColor = Color(0xFF1E293B),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                            )
                        } else {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(weapon.shortName, fontFamily = DisplayFont, fontSize = 11.sp, color = weapon.color)
                                Text("$clip / $reserve", fontFamily = MonoFont, fontSize = 11.sp, color = Color.White)
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .alpha(hudAlpha),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!s.leftHanded) hpDock()

                if (s.showWeaponBar) {
                    LazyRow(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        contentPadding = PaddingValues(end = 4.dp)
                    ) {
                        items(WeaponId.entries) { wid ->
                            val owned = state.ownedWeapons.contains(wid) || state.settings.unlockAllPractice
                            val active = wid == weapon
                            val barScale = s.weaponBarScale.coerceIn(0.8f, 1.3f)
                            Box(
                                modifier = Modifier
                                    .height((48f * barScale).dp.coerceAtLeast(48.dp))
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(
                                        when {
                                            active -> Color(0xF00B1A33)
                                            owned -> Color(0xE808142C)
                                            else -> Color(0xD80A1226)
                                        }
                                    )
                                    .border(
                                        if (active) 2.dp else 1.dp,
                                        if (active) wid.color else if (owned) NeonColors.BorderDim else Color(0x88334155),
                                        RoundedCornerShape(10.dp)
                                    )
                                    .clickable(enabled = owned) { onSelectWeapon(wid) }
                                    .padding(horizontal = (10f * barScale).dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = wid.shortName,
                                    fontFamily = DisplayFont,
                                    fontSize = (11f * barScale).sp,
                                    color = if (active) wid.color else if (owned) NeonColors.TextPrimary else Color(0xB094A3B8)
                                )
                            }
                        }
                    }
                } else {
                    Spacer(Modifier.weight(1f))
                }

                if (s.leftHanded) hpDock()
            }

            // Friendly portrait rotate banner if phone is held vertically in Auto mode
            if (!wide) {
                Surface(
                    color = Color(0xDD050A18),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .align(Alignment.Center)
                        .border(1.dp, NeonColors.Cyan, RoundedCornerShape(12.dp))
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.ScreenRotation, contentDescription = "Rotate phone", tint = NeonColors.Cyan)
                        Text("ROTATE TO LANDSCAPE FOR BEST AR VIEW", fontFamily = DisplayFont, fontSize = 12.sp, color = Color.White)
                    }
                }
            }
        }
    }
}

/**
 * Custom Sci-Fi Bullet Fire Button with angled glowing cartridge graphic,
 * tracer speed lines, radial ammo/heat arc, and clean non-overlapping label.
 */
@Composable
private fun BulletFireButton(
    style: FireButtonStyle,
    accent: Color,
    ammoFrac: Float,
    overheated: Boolean,
    pressed: Boolean,
    sizeDp: Int,
    onPressChange: (Boolean) -> Unit
) {
    val activeCol = if (overheated) NeonColors.Crimson else accent
    val scalePad = if (pressed) 4.dp else 0.dp
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        onPressChange(true)
                        tryAwaitRelease()
                        onPressChange(false)
                    }
                )
            }
            .testTag("fire_button"),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(scalePad)) {
            val c = Offset(size.width / 2f, size.height / 2f)
            val outerR = size.minDimension * 0.46f
            val innerR = size.minDimension * 0.39f

            // Outer ambient glow aura
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        activeCol.copy(alpha = if (pressed) 0.72f else 0.34f),
                        Color.Transparent
                    ),
                    center = c,
                    radius = size.minDimension * 0.52f
                )
            )

            // Crisp dark metallic disc base
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0xF0101B36), Color(0xF2060B18)),
                    center = Offset(c.x, c.y - outerR * 0.25f),
                    radius = outerR * 1.15f
                ),
                radius = outerR,
                center = c
            )

            // Inner subtle bevel ring
            drawCircle(
                color = activeCol.copy(alpha = if (pressed) 0.65f else 0.24f),
                radius = innerR,
                center = c,
                style = Stroke(width = 1.4.dp.toPx())
            )

            // Outer ammo / heat track + active sweep arc
            drawArc(
                color = Color(0x33FFFFFF),
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(c.x - outerR, c.y - outerR),
                size = Size(outerR * 2f, outerR * 2f),
                style = Stroke(width = 3.5.dp.toPx())
            )
            drawArc(
                color = activeCol,
                startAngle = -90f,
                sweepAngle = 360f * ammoFrac.coerceIn(0f, 1f),
                useCenter = false,
                topLeft = Offset(c.x - outerR, c.y - outerR),
                size = Size(outerR * 2f, outerR * 2f),
                style = Stroke(width = 4.5.dp.toPx(), cap = StrokeCap.Round)
            )

            val s = size.minDimension
            when (style) {
                FireButtonStyle.BULLET -> {
                    val bulletPivot = Offset(c.x, c.y - s * 0.08f)
                    rotate(degrees = -38f, pivot = bulletPivot) {
                        val tailX = bulletPivot.x - s * 0.21f
                        val rimX = bulletPivot.x - s * 0.16f
                        val neckX = bulletPivot.x + s * 0.03f
                        val tipX = bulletPivot.x + s * 0.24f
                        val halfH = s * 0.088f
                        val rimHalfH = s * 0.098f
                        val by = bulletPivot.y

                        drawLine(activeCol.copy(alpha = if (pressed) 0.95f else 0.65f), Offset(tailX - s * 0.13f, by - halfH * 0.55f), Offset(tailX - s * 0.02f, by - halfH * 0.55f), 2.dp.toPx(), cap = StrokeCap.Round)
                        drawLine(Color.White.copy(alpha = if (pressed) 0.95f else 0.72f), Offset(tailX - s * 0.16f, by), Offset(tailX - s * 0.01f, by), 2.4.dp.toPx(), cap = StrokeCap.Round)
                        drawLine(activeCol.copy(alpha = if (pressed) 0.95f else 0.65f), Offset(tailX - s * 0.11f, by + halfH * 0.55f), Offset(tailX - s * 0.02f, by + halfH * 0.55f), 2.dp.toPx(), cap = StrokeCap.Round)

                        drawRect(Color(0xFF94A3B8), Offset(tailX, by - rimHalfH), Size(s * 0.03f, rimHalfH * 2f))
                        drawRect(Color(0xFF1E293B), Offset(tailX + s * 0.03f, by - halfH * 0.78f), Size(s * 0.022f, halfH * 1.56f))
                        val casingBrush = Brush.verticalGradient(listOf(Color(0xFFFDE68A), Color(0xFFF59E0B), Color(0xFF78350F)), startY = by - halfH, endY = by + halfH)
                        drawRect(casingBrush, Offset(rimX, by - halfH), Size(neckX - rimX, halfH * 2f))

                        val tipPath = Path().apply {
                            moveTo(neckX, by - halfH)
                            quadraticTo(bulletPivot.x + s * 0.17f, by - halfH * 0.78f, tipX, by)
                            quadraticTo(bulletPivot.x + s * 0.17f, by + halfH * 0.78f, neckX, by + halfH)
                            close()
                        }
                        drawPath(tipPath, Brush.horizontalGradient(listOf(activeCol, if (pressed) Color.White else activeCol.copy(alpha = 0.95f), Color.White), startX = neckX, endX = tipX))
                        drawPath(tipPath, Color.White.copy(alpha = 0.7f), style = Stroke(width = 1.dp.toPx()))
                        drawLine(Color.White.copy(alpha = 0.65f), Offset(rimX + 2.dp.toPx(), by - halfH * 0.45f), Offset(bulletPivot.x + s * 0.12f, by - halfH * 0.42f), 1.6.dp.toPx(), cap = StrokeCap.Round)
                        if (pressed) {
                            drawCircle(Brush.radialGradient(listOf(Color.White, activeCol.copy(alpha = 0.7f), Color.Transparent), center = Offset(tipX, by), radius = s * 0.14f), radius = s * 0.14f, center = Offset(tipX, by))
                        }
                    }
                }
                FireButtonStyle.TACTICAL -> {
                    val retR = s * 0.21f
                    val cy = c.y - s * 0.06f
                    drawCircle(activeCol.copy(alpha = if (pressed) 0.9f else 0.35f), retR, Offset(c.x, cy))
                    drawCircle(Color.White, retR, Offset(c.x, cy), style = Stroke(2.dp.toPx()))
                    drawLine(Color.White, Offset(c.x - retR - 5.dp.toPx(), cy), Offset(c.x - retR + 6.dp.toPx(), cy), 2.2.dp.toPx(), cap = StrokeCap.Round)
                    drawLine(Color.White, Offset(c.x + retR - 6.dp.toPx(), cy), Offset(c.x + retR + 5.dp.toPx(), cy), 2.2.dp.toPx(), cap = StrokeCap.Round)
                    drawLine(Color.White, Offset(c.x, cy - retR - 5.dp.toPx()), Offset(c.x, cy - retR + 6.dp.toPx()), 2.2.dp.toPx(), cap = StrokeCap.Round)
                    drawCircle(Color.White, 3.dp.toPx(), Offset(c.x, cy))
                }
                FireButtonStyle.TRIGGER -> {
                    val cy = c.y - s * 0.06f
                    val p = Path().apply {
                        moveTo(c.x - s * 0.08f, cy - s * 0.17f)
                        lineTo(c.x + s * 0.09f, cy - s * 0.17f)
                        lineTo(c.x + s * 0.03f, cy - s * 0.02f)
                        lineTo(c.x + s * 0.13f, cy - s * 0.02f)
                        lineTo(c.x - s * 0.06f, cy + s * 0.18f)
                        lineTo(c.x - s * 0.01f, cy + s * 0.02f)
                        lineTo(c.x - s * 0.12f, cy + s * 0.02f)
                        close()
                    }
                    drawPath(p, if (pressed) Color.White else activeCol)
                    drawPath(p, Color.White, style = Stroke(1.4.dp.toPx()))
                }
                FireButtonStyle.ORB -> {
                    val cy = c.y - s * 0.06f
                    drawCircle(
                        brush = Brush.radialGradient(listOf(Color.White, activeCol, activeCol.copy(alpha = 0.25f)), center = Offset(c.x, cy), radius = s * 0.26f),
                        radius = s * 0.24f,
                        center = Offset(c.x, cy)
                    )
                }
            }
        }

        // Crisp non-overlapping label anchored cleanly at the bottom inner edge
        Text(
            text = if (overheated) "VENT" else "FIRE",
            fontFamily = DisplayFont,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = if (pressed) activeCol else Color.White,
            letterSpacing = 1.6.sp,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = (sizeDp * 0.13f).dp)
        )
    }
}

/**
 * Live 360-degree top Compass Strip plotting cardinal directions plus nearby enemies & loot.
 */
@Composable
private fun CompassStrip(state: GameUiState, accent: Color) {
    val heading = state.headingDeg
    val cardinals = listOf(0f to "N", 45f to "NE", 90f to "E", 135f to "SE", 180f to "S", 225f to "SW", 270f to "W", 315f to "NW")
    Box(
        modifier = Modifier
            .width(230.dp)
            .height(22.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xD8050A18))
            .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(8.dp))
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val midX = size.width / 2f
            val pxPerDeg = size.width / 120f // ±60° visible window

            // Enemies plotted in red/gold
            state.targets.filter { it.alive }.forEach { t ->
                val brg = GeoMath.bearingToPoint(state.playerX, state.playerZ, t.x, t.z)
                val diff = GeoMath.angleDiffDeg(heading, brg)
                if (abs(diff) <= 58f) {
                    val col = if (t.enemyType == EnemyType.BOSS) NeonColors.Amber else NeonColors.Crimson
                    drawCircle(col, radius = if (t.enemyType == EnemyType.BOSS) 4.dp.toPx() else 2.8.dp.toPx(), center = Offset(midX + diff * pxPerDeg, size.height * 0.65f))
                }
            }
            // Nearest loot blips plotted in green/yellow
            state.pickups.take(8).forEach { p ->
                val brg = GeoMath.bearingToPoint(state.playerX, state.playerZ, p.x, p.z)
                val diff = GeoMath.angleDiffDeg(heading, brg)
                if (abs(diff) <= 58f) {
                    drawRect(p.type.color, topLeft = Offset(midX + diff * pxPerDeg - 2f, size.height * 0.25f), size = Size(4f, 4f))
                }
            }
            // Center marker tick
            drawLine(accent, Offset(midX, 0f), Offset(midX, size.height * 0.24f), 2.dp.toPx())
            drawLine(accent, Offset(midX, size.height * 0.76f), Offset(midX, size.height), 2.dp.toPx())
        }
        // Cardinal label nearest to heading with crisp pill backing
        val nearCard = cardinals.minByOrNull { abs(GeoMath.angleDiffDeg(heading, it.first)) }?.second ?: "N"
        Text(
            text = "$nearCard ${heading.toInt()}°",
            fontFamily = MonoFont,
            fontSize = 9.sp,
            color = accent,
            modifier = Modifier
                .align(Alignment.Center)
                .background(Color(0xE6050A18), RoundedCornerShape(4.dp))
                .padding(horizontal = 5.dp, vertical = 1.dp)
        )
    }
}

/**
 * Shows crisp left/right directional arrows when enemies or loot are outside your current camera view,
 * guiding you to physically rotate your phone 360°!
 */
@Composable
private fun DirectionalEdgeIndicators(state: GameUiState, modifier: Modifier = Modifier) {
    val heading = state.headingDeg
    var leftEnemy: Pair<String, Float>? = null
    var rightEnemy: Pair<String, Float>? = null

    for (t in state.targets) {
        if (!t.alive) continue
        val brg = GeoMath.bearingToPoint(state.playerX, state.playerZ, t.x, t.z)
        val diff = GeoMath.angleDiffDeg(heading, brg)
        val dist = GeoMath.dist2D(state.playerX, state.playerZ, t.x, t.z)
        if (diff < -32f && (leftEnemy == null || dist < leftEnemy.second)) {
            leftEnemy = Pair(if (abs(diff) > 130f) "BEHIND" else t.name, dist)
        } else if (diff > 32f && (rightEnemy == null || dist < rightEnemy.second)) {
            rightEnemy = Pair(if (abs(diff) > 130f) "BEHIND" else t.name, dist)
        }
    }

    Row(
        modifier = modifier.padding(horizontal = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (leftEnemy != null) {
            Surface(
                color = Color(0xAA1F0710),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.border(1.dp, NeonColors.Crimson.copy(alpha = 0.8f), RoundedCornerShape(8.dp))
            ) {
                Text(
                    text = "◄ ${leftEnemy.first} ${leftEnemy.second.toInt()}m",
                    fontFamily = MonoFont,
                    fontSize = 9.sp,
                    color = NeonColors.Crimson,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        } else {
            Spacer(Modifier.width(10.dp))
        }

        if (rightEnemy != null) {
            Surface(
                color = Color(0xAA1F0710),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier.border(1.dp, NeonColors.Crimson.copy(alpha = 0.8f), RoundedCornerShape(8.dp))
            ) {
                Text(
                    text = "${rightEnemy.first} ${rightEnemy.second.toInt()}m ►",
                    fontFamily = MonoFont,
                    fontSize = 9.sp,
                    color = NeonColors.Crimson,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        } else {
            Spacer(Modifier.width(10.dp))
        }
    }
}

@Composable
private fun TacticalCircleBtn(
    label: String,
    active: Boolean,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: @Composable () -> Unit
) {
    Column(
        modifier = modifier
            .size(50.dp)
            .clip(CircleShape)
            .background(if (active) accent else Color(0xCC071024))
            .border(1.5.dp, accent.copy(alpha = if (active) 1f else 0.78f), CircleShape)
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        icon()
        Text(
            text = label,
            fontFamily = MonoFont,
            fontSize = 8.sp,
            color = if (active) NeonColors.VoidBlack else Color.White
        )
    }
}

@Composable
private fun CrosshairGraphic(style: CrosshairStyle, color: Color, isAds: Boolean, sizeMult: Float = 1.0f) {
    val sc = sizeMult.coerceIn(0.65f, 1.65f)
    val base = if (isAds) 34.dp else 44.dp
    Canvas(modifier = Modifier.size(base * sc)) {
        val c = Offset(this.size.width / 2f, this.size.height / 2f)
        when (style) {
            CrosshairStyle.DOT -> {
                drawCircle(color, radius = 4.dp.toPx() * sc, center = c)
            }
            CrosshairStyle.CIRCLE -> {
                drawCircle(color, radius = 14.dp.toPx() * sc, center = c, style = Stroke(2.dp.toPx()))
                drawCircle(color, radius = 2.5.dp.toPx(), center = c)
            }
            CrosshairStyle.CHEVRON -> {
                val p = Path().apply {
                    moveTo(c.x - 10.dp.toPx() * sc, c.y + 6.dp.toPx() * sc)
                    lineTo(c.x, c.y - 4.dp.toPx() * sc)
                    lineTo(c.x + 10.dp.toPx() * sc, c.y + 6.dp.toPx() * sc)
                }
                drawPath(p, color, style = Stroke(2.4.dp.toPx(), cap = StrokeCap.Round))
                drawCircle(color, radius = 2.dp.toPx(), center = c)
            }
            CrosshairStyle.CROSS -> {
                val gap = 5.dp.toPx() * sc
                val arm = 14.dp.toPx() * sc
                drawLine(color, Offset(c.x - arm, c.y), Offset(c.x - gap, c.y), strokeWidth = 2.2.dp.toPx(), cap = StrokeCap.Round)
                drawLine(color, Offset(c.x + gap, c.y), Offset(c.x + arm, c.y), strokeWidth = 2.2.dp.toPx(), cap = StrokeCap.Round)
                drawLine(color, Offset(c.x, c.y - arm), Offset(c.x, c.y - gap), strokeWidth = 2.2.dp.toPx(), cap = StrokeCap.Round)
                drawLine(color, Offset(c.x, c.y + gap), Offset(c.x, c.y + arm), strokeWidth = 2.2.dp.toPx(), cap = StrokeCap.Round)
                drawCircle(color, radius = 2.dp.toPx(), center = c)
            }
        }
    }
}

/**
 * Smooth 360-degree Analog Virtual Joystick for moving from one fixed spot (JOYSTICK mode)
 * or seamlessly combined with real-life footsteps (HYBRID mode).
 */
@Composable
private fun VirtualMoveJoystick(
    accent: Color,
    sizeDp: Int,
    onMoveContinuous: (Float, Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val safeSize = sizeDp.coerceIn(84, 156)
    var knobOffset by remember { mutableStateOf(Offset.Zero) }
    var normForward by remember { mutableStateOf(0f) }
    var normRight by remember { mutableStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }

    LaunchedEffect(dragging) {
        if (!dragging) return@LaunchedEffect
        var lastMs = System.currentTimeMillis()
        while (dragging) {
            delay(20L)
            val nowMs = System.currentTimeMillis()
            val dt = ((nowMs - lastMs) / 1000f).coerceIn(0.01f, 0.06f)
            lastMs = nowMs
            if (abs(normForward) > 0.08f || abs(normRight) > 0.08f) {
                onMoveContinuous(normForward, normRight, dt)
            }
        }
    }

    Box(
        modifier = modifier
            .size(safeSize.dp)
            .clip(CircleShape)
            .pointerInput(safeSize) {
                val maxR = size.width * 0.34f
                detectDragGestures(
                    onDragStart = { start ->
                        dragging = true
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val dx = start.x - cx
                        val dy = start.y - cy
                        val dist = hypot(dx, dy)
                        val clamped = if (dist > maxR && dist > 0f) Offset(dx / dist * maxR, dy / dist * maxR) else Offset(dx, dy)
                        knobOffset = clamped
                        normRight = (clamped.x / maxR).coerceIn(-1f, 1f)
                        normForward = (-clamped.y / maxR).coerceIn(-1f, 1f)
                    },
                    onDrag = { change, dragAmount ->
                        change.consume()
                        val raw = knobOffset + dragAmount
                        val dist = hypot(raw.x, raw.y)
                        val clamped = if (dist > maxR && dist > 0f) Offset(raw.x / dist * maxR, raw.y / dist * maxR) else raw
                        knobOffset = clamped
                        normRight = (clamped.x / maxR).coerceIn(-1f, 1f)
                        normForward = (-clamped.y / maxR).coerceIn(-1f, 1f)
                    },
                    onDragEnd = {
                        dragging = false
                        knobOffset = Offset.Zero
                        normForward = 0f
                        normRight = 0f
                    },
                    onDragCancel = {
                        dragging = false
                        knobOffset = Offset.Zero
                        normForward = 0f
                        normRight = 0f
                    }
                )
            }
            .testTag("virtual_joystick"),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val c = Offset(size.width / 2f, size.height / 2f)
            val outerR = size.minDimension * 0.46f
            val knobR = size.minDimension * 0.19f
            val knobCenter = c + knobOffset

            drawCircle(Color(0x99060D20), outerR, c)
            drawCircle(
                color = accent.copy(alpha = if (dragging) 0.90f else 0.52f),
                radius = outerR,
                center = c,
                style = Stroke(width = if (dragging) 2.2.dp.toPx() else 1.4.dp.toPx())
            )
            // Cardinal tick guides
            val tickIn = outerR * 0.72f
            val tickOut = outerR * 0.88f
            val tickCol = accent.copy(alpha = 0.55f)
            drawLine(tickCol, Offset(c.x, c.y - tickOut), Offset(c.x, c.y - tickIn), 1.8.dp.toPx(), cap = StrokeCap.Round)
            drawLine(tickCol, Offset(c.x, c.y + tickIn), Offset(c.x, c.y + tickOut), 1.8.dp.toPx(), cap = StrokeCap.Round)
            drawLine(tickCol, Offset(c.x - tickOut, c.y), Offset(c.x - tickIn, c.y), 1.8.dp.toPx(), cap = StrokeCap.Round)
            drawLine(tickCol, Offset(c.x + tickIn, c.y), Offset(c.x + tickOut, c.y), 1.8.dp.toPx(), cap = StrokeCap.Round)

            // Vector tether when moving
            if (dragging) {
                drawLine(accent.copy(alpha = 0.55f), c, knobCenter, 3.dp.toPx(), cap = StrokeCap.Round)
            }

            // Thumbstick cap
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(accent.copy(alpha = if (dragging) 0.95f else 0.70f), Color(0xFF0A1730)),
                    center = Offset(knobCenter.x - knobR * 0.25f, knobCenter.y - knobR * 0.25f),
                    radius = knobR * 1.4f
                ),
                radius = knobR,
                center = knobCenter
            )
            drawCircle(Color.White.copy(alpha = if (dragging) 0.92f else 0.55f), knobR, knobCenter, style = Stroke(1.8.dp.toPx()))
        }
        if (!dragging) {
            Text(
                text = "MOVE",
                fontFamily = MonoFont,
                fontSize = 8.sp,
                color = Color.White.copy(alpha = 0.65f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 8.dp)
            )
        }
    }
}

/**
 * Optional on-screen 4-way camera-relative Walk/Strafe D-Pad (FWD / BACK / LEFT / RIGHT).
 * Every directional button preserves a >= 48dp accessible touch target.
 */
@Composable
private fun MovementDPad(
    accent: Color,
    onStep: (Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        DPadButton(Icons.Filled.KeyboardArrowUp, "Step Forward", accent) { onStep(1f, 0f) }
        Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            DPadButton(Icons.Filled.KeyboardArrowLeft, "Strafe Left", accent) { onStep(0f, -1f) }
            Spacer(Modifier.size(16.dp))
            DPadButton(Icons.Filled.KeyboardArrowRight, "Strafe Right", accent) { onStep(0f, 1f) }
        }
        DPadButton(Icons.Filled.KeyboardArrowDown, "Step Backward", accent) { onStep(-1f, 0f) }
    }
}

@Composable
private fun DPadButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDesc: String,
    accent: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(Color(0x99071024))
            .border(1.dp, accent.copy(alpha = 0.6f), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = contentDesc, tint = Color.White, modifier = Modifier.size(22.dp))
    }
}

/**
 * Full per-weapon tactical optical scope overlay supporting all 9 weapons
 * and every user-selected reticle override in Settings -> Scopes.
 */
@Composable
fun ScopeOverlayView(
    weapon: WeaponId,
    reticleStyle: ScopeReticleStyle,
    isLocked: Boolean,
    isHead: Boolean,
    targetDistM: Float,
    heatLevel: Float,
    hydraSpool: Float,
    vignetteAlpha: Float,
    zoomMult: Float,
    scopeColorHex: Long = 0L,
    thicknessMult: Float = 1.0f,
    scaleMult: Float = 1.0f
) {
    val effectiveStyle = if (reticleStyle == ScopeReticleStyle.AUTO) {
        when (weapon) {
            WeaponId.LANCER_SNIPER -> ScopeReticleStyle.MIL_DOT
            WeaponId.CHRONO_DMR -> ScopeReticleStyle.DUPLEX
            WeaponId.AETHER_PLASMA, WeaponId.NOVA_ARC -> ScopeReticleStyle.PLASMA_GRID
            WeaponId.MK18_CARBINE -> ScopeReticleStyle.CHEVRON
            WeaponId.VIPER_SMG -> ScopeReticleStyle.HOLO_BOX
            else -> ScopeReticleStyle.AUTO
        }
    } else reticleStyle

    val baseRetColor = if (scopeColorHex != 0L) Color(scopeColorHex) else weapon.color
    val ret = when {
        isHead -> NeonColors.Amber
        isLocked -> NeonColors.Crimson
        else -> baseRetColor
    }
    val zoomLabel = when (weapon) {
        WeaponId.LANCER_SNIPER -> "${(8f * zoomMult).roundToInt()}X RAIL · PIERCE"
        WeaponId.CHRONO_DMR -> "${(4f * zoomMult).roundToInt()}X DMR · 3-BURST"
        WeaponId.AETHER_PLASMA -> "${(2.5f * zoomMult).let { "%.1f".format(it) }}X PLASMA · ${(heatLevel * 100).toInt()}% HEAT"
        WeaponId.NOVA_ARC -> "${(2.0f * zoomMult).let { "%.1f".format(it) }}X ARC · 3-CHAIN"
        WeaponId.MK18_CARBINE -> "${(2.0f * zoomMult).let { "%.1f".format(it) }}X ACOG"
        WeaponId.VIPER_SMG -> "HOLO 1.4X"
        WeaponId.BREACHER_SHOTGUN -> "5-PELLET SPREAD"
        WeaponId.HYDRA_CANNON -> "ROTARY · ${(hydraSpool * 100).toInt()}% RPM"
        WeaponId.PULSE_BLASTER -> "REFLEX DOT"
    }

    Box(modifier = Modifier.fillMaxSize()) {
        ScopeReticleCanvas(
            weapon = weapon,
            effectiveStyle = effectiveStyle,
            retColor = ret,
            heatLevel = heatLevel,
            hydraSpool = hydraSpool,
            vignetteAlpha = vignetteAlpha,
            thicknessMult = thicknessMult,
            scaleMult = scaleMult,
            modifier = Modifier.fillMaxSize()
        )
        // Live rangefinder & optic spec pill tucked neatly below the reticle
        val distText = if (isLocked && targetDistM > 0f) " · ${targetDistM.toInt()}M LOCK" else ""
        Text(
            text = "$zoomLabel$distText",
            fontFamily = MonoFont,
            fontSize = 10.sp,
            color = ret,
            modifier = Modifier
                .align(Alignment.Center)
                .offset(y = if (effectiveStyle == ScopeReticleStyle.MIL_DOT) 118.dp else 88.dp)
                .background(Color(0xC0050A18), RoundedCornerShape(4.dp))
                .padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

@Composable
internal fun ScopeReticleCanvas(
    weapon: WeaponId,
    effectiveStyle: ScopeReticleStyle,
    retColor: Color,
    heatLevel: Float,
    hydraSpool: Float,
    vignetteAlpha: Float,
    thicknessMult: Float = 1.0f,
    scaleMult: Float = 1.0f,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val minDim = minOf(size.width, size.height)
        val heavyScope = effectiveStyle == ScopeReticleStyle.MIL_DOT || effectiveStyle == ScopeReticleStyle.DUPLEX
        val sc = scaleMult.coerceIn(0.7f, 1.4f)
        val th = thicknessMult.coerceIn(0.6f, 1.8f)
        val r = minDim * (if (heavyScope) 0.40f else 0.28f) * sc
        val vig = vignetteAlpha.coerceIn(0.20f, 1.0f)

        // Outer lens vignette
        drawCircle(
            brush = Brush.radialGradient(
                0.0f to Color.Transparent,
                (if (heavyScope) 0.68f else 0.78f) to Color.Transparent,
                (if (heavyScope) 0.76f else 0.90f) to Color(0xFF020612).copy(alpha = vig * (if (heavyScope) 0.94f else 0.55f)),
                1.0f to Color.Black.copy(alpha = vig * (if (heavyScope) 1f else 0.65f)),
                center = c,
                radius = r * (if (heavyScope) 1.48f else 1.75f)
            )
        )

        val lineSoft = Color.White.copy(alpha = 0.65f)
        when (effectiveStyle) {
            ScopeReticleStyle.MIL_DOT -> {
                drawCircle(retColor.copy(alpha = 0.85f), radius = r, center = c, style = Stroke(2.6.dp.toPx() * th))
                drawCircle(Color.White.copy(alpha = 0.28f), radius = r * 0.92f, center = c, style = Stroke(1.dp.toPx() * th))
                drawLine(lineSoft, Offset(c.x - r, c.y), Offset(c.x - 10.dp.toPx(), c.y), 1.4.dp.toPx() * th)
                drawLine(lineSoft, Offset(c.x + 10.dp.toPx(), c.y), Offset(c.x + r, c.y), 1.4.dp.toPx() * th)
                drawLine(lineSoft, Offset(c.x, c.y - r), Offset(c.x, c.y - 10.dp.toPx()), 1.4.dp.toPx() * th)
                drawLine(lineSoft, Offset(c.x, c.y + 10.dp.toPx()), Offset(c.x, c.y + r), 1.4.dp.toPx() * th)
                // Thick outer mil-posts
                drawLine(Color.Black, Offset(c.x - r, c.y), Offset(c.x - r * 0.55f, c.y), 4.5.dp.toPx())
                drawLine(Color.Black, Offset(c.x + r * 0.55f, c.y), Offset(c.x + r, c.y), 4.5.dp.toPx())
                drawLine(Color.Black, Offset(c.x, c.y + r * 0.55f), Offset(c.x, c.y + r), 4.5.dp.toPx())
                // Mil-dot stadia pips
                for (i in 1..4) {
                    val off = i * (r * 0.14f)
                    drawCircle(retColor, 2.2.dp.toPx(), Offset(c.x - off, c.y))
                    drawCircle(retColor, 2.2.dp.toPx(), Offset(c.x + off, c.y))
                    drawCircle(retColor, 2.2.dp.toPx(), Offset(c.x, c.y + off))
                    drawLine(lineSoft, Offset(c.x - 5.dp.toPx(), c.y + off), Offset(c.x + 5.dp.toPx(), c.y + off), 1.dp.toPx())
                }
                drawCircle(retColor, 3.dp.toPx(), c)
            }
            ScopeReticleStyle.DUPLEX -> {
                drawCircle(retColor.copy(alpha = 0.72f), radius = r, center = c, style = Stroke(2.dp.toPx()))
                // Diamond center framing marksman shots
                val dm = Path().apply {
                    moveTo(c.x, c.y - 14.dp.toPx())
                    lineTo(c.x + 14.dp.toPx(), c.y)
                    lineTo(c.x, c.y + 14.dp.toPx())
                    lineTo(c.x - 14.dp.toPx(), c.y)
                    close()
                }
                drawPath(dm, retColor, style = Stroke(1.8.dp.toPx()))
                drawLine(lineSoft, Offset(c.x - r * 0.85f, c.y), Offset(c.x - 18.dp.toPx(), c.y), 1.5.dp.toPx())
                drawLine(lineSoft, Offset(c.x + 18.dp.toPx(), c.y), Offset(c.x + r * 0.85f, c.y), 1.5.dp.toPx())
                drawLine(lineSoft, Offset(c.x, c.y + 18.dp.toPx()), Offset(c.x, c.y + r * 0.85f), 1.5.dp.toPx())
                // 3-round burst indicator dots
                for (i in -1..1) {
                    drawCircle(retColor, 2.4.dp.toPx(), Offset(c.x + i * 9.dp.toPx(), c.y + 24.dp.toPx()))
                }
                drawCircle(retColor, 2.6.dp.toPx(), c)
            }
            ScopeReticleStyle.PLASMA_GRID -> {
                val frame = r * 0.92f
                drawCircle(retColor.copy(alpha = 0.45f), radius = frame, center = c, style = Stroke(1.5.dp.toPx()))
                // Curved live thermal/charge arcs left & right
                val arcCol = if (heatLevel > 0.75f) NeonColors.Crimson else retColor
                val arcRect = Size(frame * 1.72f, frame * 1.72f)
                val arcTopLeft = Offset(c.x - frame * 0.86f, c.y - frame * 0.86f)
                drawArc(Color.White.copy(alpha = 0.18f), 140f, 80f, false, arcTopLeft, arcRect, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
                drawArc(arcCol, 140f, 80f * heatLevel.coerceIn(0.12f, 1f), false, arcTopLeft, arcRect, style = Stroke(3.5.dp.toPx(), cap = StrokeCap.Round))
                drawArc(Color.White.copy(alpha = 0.18f), -40f, 80f, false, arcTopLeft, arcRect, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round))
                drawArc(retColor, -40f, 80f * (if (weapon == WeaponId.NOVA_ARC) 1f else (1f - heatLevel).coerceIn(0.15f, 1f)), false, arcTopLeft, arcRect, style = Stroke(3.5.dp.toPx(), cap = StrokeCap.Round))
                // Nova-Arc concentric Tesla rings
                if (weapon == WeaponId.NOVA_ARC) {
                    drawCircle(retColor.copy(alpha = 0.65f), 22.dp.toPx(), c, style = Stroke(1.6.dp.toPx()))
                    drawCircle(retColor.copy(alpha = 0.40f), 40.dp.toPx(), c, style = Stroke(1.2.dp.toPx()))
                }
                // Grid ticks
                drawLine(retColor, Offset(c.x - 18.dp.toPx(), c.y), Offset(c.x - 6.dp.toPx(), c.y), 2.dp.toPx())
                drawLine(retColor, Offset(c.x + 6.dp.toPx(), c.y), Offset(c.x + 18.dp.toPx(), c.y), 2.dp.toPx())
                drawLine(retColor, Offset(c.x, c.y - 18.dp.toPx()), Offset(c.x, c.y - 6.dp.toPx()), 2.dp.toPx())
                drawLine(retColor, Offset(c.x, c.y + 6.dp.toPx()), Offset(c.x, c.y + 18.dp.toPx()), 2.dp.toPx())
                drawCircle(Color.White, 2.5.dp.toPx(), c)
            }
            ScopeReticleStyle.CHEVRON -> {
                // Classic ACOG 2X chevron + BDC drop ticks
                drawCircle(retColor.copy(alpha = 0.50f), radius = r * 0.90f, center = c, style = Stroke(1.8.dp.toPx()))
                val chev = Path().apply {
                    moveTo(c.x - 12.dp.toPx(), c.y + 9.dp.toPx())
                    lineTo(c.x, c.y - 2.dp.toPx())
                    lineTo(c.x + 12.dp.toPx(), c.y + 9.dp.toPx())
                }
                drawPath(chev, retColor, style = Stroke(2.8.dp.toPx(), cap = StrokeCap.Round))
                drawLine(lineSoft, Offset(c.x, c.y + 10.dp.toPx()), Offset(c.x, c.y + 44.dp.toPx()), 1.4.dp.toPx())
                listOf(18f, 28f, 38f).forEachIndexed { i, dy ->
                    val halfW = (10f - i * 2f).dp.toPx()
                    drawLine(lineSoft, Offset(c.x - halfW, c.y + dy.dp.toPx()), Offset(c.x + halfW, c.y + dy.dp.toPx()), 1.4.dp.toPx())
                }
            }
            ScopeReticleStyle.HOLO_BOX -> {
                // EOTech holographic box sight
                val bw = r * 0.72f
                val bh = r * 0.56f
                drawRect(retColor.copy(alpha = 0.65f), Offset(c.x - bw, c.y - bh), Size(bw * 2f, bh * 2f), style = Stroke(2.dp.toPx()))
                val holoR = 26.dp.toPx()
                drawCircle(retColor, holoR, c, style = Stroke(2.2.dp.toPx()))
                drawLine(retColor, Offset(c.x - holoR - 8.dp.toPx(), c.y), Offset(c.x - holoR + 4.dp.toPx(), c.y), 2.2.dp.toPx())
                drawLine(retColor, Offset(c.x + holoR - 4.dp.toPx(), c.y), Offset(c.x + holoR + 8.dp.toPx(), c.y), 2.2.dp.toPx())
                drawLine(retColor, Offset(c.x, c.y - holoR - 8.dp.toPx()), Offset(c.x, c.y - holoR + 4.dp.toPx()), 2.2.dp.toPx())
                drawLine(retColor, Offset(c.x, c.y + holoR - 4.dp.toPx()), Offset(c.x, c.y + holoR + 8.dp.toPx()), 2.2.dp.toPx())
                drawCircle(retColor, 3.dp.toPx(), c)
            }
            ScopeReticleStyle.CROSS_DOT -> {
                // Ultra-crisp competitive FPS cross-dot + windage ticks
                val outerR = r * 0.68f
                val gap = 7.dp.toPx() * sc
                drawLine(retColor.copy(alpha = 0.90f), Offset(c.x - outerR, c.y), Offset(c.x - gap, c.y), 1.8.dp.toPx() * th, cap = StrokeCap.Round)
                drawLine(retColor.copy(alpha = 0.90f), Offset(c.x + gap, c.y), Offset(c.x + outerR, c.y), 1.8.dp.toPx() * th, cap = StrokeCap.Round)
                drawLine(retColor.copy(alpha = 0.90f), Offset(c.x, c.y - outerR), Offset(c.x, c.y - gap), 1.8.dp.toPx() * th, cap = StrokeCap.Round)
                drawLine(retColor.copy(alpha = 0.90f), Offset(c.x, c.y + gap), Offset(c.x, c.y + outerR), 1.8.dp.toPx() * th, cap = StrokeCap.Round)
                for (i in 1..2) {
                    val d = outerR * (0.45f + i * 0.2f)
                    drawLine(lineSoft, Offset(c.x - d, c.y - 4.dp.toPx()), Offset(c.x - d, c.y + 4.dp.toPx()), 1.2.dp.toPx() * th)
                    drawLine(lineSoft, Offset(c.x + d, c.y - 4.dp.toPx()), Offset(c.x + d, c.y + 4.dp.toPx()), 1.2.dp.toPx() * th)
                    drawLine(lineSoft, Offset(c.x - 4.dp.toPx(), c.y + d), Offset(c.x + 4.dp.toPx(), c.y + d), 1.2.dp.toPx() * th)
                }
                drawCircle(Color.White, 2.2.dp.toPx() * th, c)
                drawCircle(retColor, 3.6.dp.toPx() * th, c, style = Stroke(1.3.dp.toPx() * th))
            }
            ScopeReticleStyle.TRI_RING -> {
                // Futuristic 3-segment apex ring + floating center chevron
                val tr = r * 0.72f
                val arcRect = Size(tr * 2f, tr * 2f)
                val arcTL = Offset(c.x - tr, c.y - tr)
                listOf(-120f, 0f, 120f).forEach { startDeg ->
                    drawArc(retColor.copy(alpha = 0.85f), startDeg + 14f, 92f, false, arcTL, arcRect, style = Stroke(3.2.dp.toPx() * th, cap = StrokeCap.Round))
                }
                drawCircle(Color.White.copy(alpha = 0.25f), tr * 0.52f, c, style = Stroke(1.2.dp.toPx() * th))
                val chev = Path().apply {
                    moveTo(c.x - 9.dp.toPx() * sc, c.y + 7.dp.toPx() * sc)
                    lineTo(c.x, c.y - 3.dp.toPx() * sc)
                    lineTo(c.x + 9.dp.toPx() * sc, c.y + 7.dp.toPx() * sc)
                }
                drawPath(chev, retColor, style = Stroke(2.4.dp.toPx() * th, cap = StrokeCap.Round))
                drawCircle(Color.White, 2.2.dp.toPx() * th, c)
            }
            ScopeReticleStyle.AUTO -> {
                when (weapon) {
                    WeaponId.BREACHER_SHOTGUN -> {
                        // Wide tactical ghost-ring representing exact 5-pellet cone!
                        val sr = r * 0.66f
                        drawCircle(retColor.copy(alpha = 0.75f), sr, c, style = Stroke(2.6.dp.toPx() * th))
                        val spreadPx = sr * 0.58f
                        drawCircle(retColor, 3.dp.toPx() * th, c)
                        drawCircle(retColor, 2.5.dp.toPx() * th, Offset(c.x - spreadPx, c.y - spreadPx * 0.65f))
                        drawCircle(retColor, 2.5.dp.toPx() * th, Offset(c.x + spreadPx, c.y - spreadPx * 0.65f))
                        drawCircle(retColor, 2.5.dp.toPx() * th, Offset(c.x - spreadPx * 0.72f, c.y + spreadPx * 0.75f))
                        drawCircle(retColor, 2.5.dp.toPx() * th, Offset(c.x + spreadPx * 0.72f, c.y + spreadPx * 0.75f))
                    }
                    WeaponId.HYDRA_CANNON -> {
                        // Heavy rotary suppression ring + live spool arc!
                        val hr = r * 0.78f
                        drawCircle(Color.White.copy(alpha = 0.25f), hr, c, style = Stroke(3.dp.toPx() * th))
                        drawArc(retColor, -90f, 360f * hydraSpool.coerceIn(0.08f, 1f), false, Offset(c.x - hr, c.y - hr), Size(hr * 2f, hr * 2f), style = Stroke(4.dp.toPx() * th, cap = StrokeCap.Round))
                        drawLine(retColor, Offset(c.x - 14.dp.toPx(), c.y), Offset(c.x + 14.dp.toPx(), c.y), 2.dp.toPx() * th)
                        drawLine(retColor, Offset(c.x, c.y - 14.dp.toPx()), Offset(c.x, c.y + 14.dp.toPx()), 2.dp.toPx() * th)
                    }
                    else -> {
                        // MX-9 Reflex dot optic with crisp corner brackets
                        val br = r * 0.54f
                        val len = 14.dp.toPx() * sc
                        drawLine(retColor, Offset(c.x - br, c.y - br), Offset(c.x - br + len, c.y - br), 2.4.dp.toPx() * th)
                        drawLine(retColor, Offset(c.x - br, c.y - br), Offset(c.x - br, c.y - br + len), 2.4.dp.toPx() * th)
                        drawLine(retColor, Offset(c.x + br, c.y - br), Offset(c.x + br - len, c.y - br), 2.4.dp.toPx() * th)
                        drawLine(retColor, Offset(c.x + br, c.y - br), Offset(c.x + br, c.y - br + len), 2.4.dp.toPx() * th)
                        drawLine(retColor, Offset(c.x - br, c.y + br), Offset(c.x - br + len, c.y + br), 2.4.dp.toPx() * th)
                        drawLine(retColor, Offset(c.x - br, c.y + br), Offset(c.x - br, c.y + br - len), 2.4.dp.toPx() * th)
                        drawLine(retColor, Offset(c.x + br, c.y + br), Offset(c.x + br - len, c.y + br), 2.4.dp.toPx() * th)
                        drawLine(retColor, Offset(c.x + br, c.y + br), Offset(c.x + br, c.y + br - len), 2.4.dp.toPx() * th)
                        drawCircle(retColor, 3.6.dp.toPx() * th, c)
                    }
                }
            }
        }
    }
}
