package com.example.ui.screens

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CenterFocusStrong
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.GameUiState
import com.example.ui.theme.BodyFont
import com.example.ui.theme.DisplayFont
import com.example.ui.theme.MonoFont
import com.example.ui.theme.NeonColors

/**
 * Landscape-first AR Calibration screen shown before every match.
 * Displays live sensor status (Camera, Gyro/Rotation Vector, Compass heading, GPS accuracy),
 * safe-area notice, permission retry, view recenter, and Deploy action.
 */
@Composable
fun CalibrationScreen(
    state: GameUiState,
    onRequestPermissions: () -> Unit,
    onRecenter: () -> Unit,
    onStartMatch: () -> Unit,
    onBack: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xBB040712), Color(0x66040712), Color(0xCC040712))
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 20.dp, vertical = 14.dp)
    ) {
        // Top Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack, modifier = Modifier.testTag("calibration_back")) {
                    Icon(Icons.Filled.ArrowBack, contentDescription = "Back to Lobby", tint = Color.White)
                }
                Column {
                    Text(
                        text = "AR SENSOR CALIBRATION",
                        fontFamily = DisplayFont,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = NeonColors.Cyan,
                        letterSpacing = 1.6.sp
                    )
                    Text(
                        text = "${state.selectedMap.displayName.uppercase()}  ·  ${state.mode.label.uppercase()}",
                        fontFamily = MonoFont,
                        fontSize = 10.sp,
                        color = NeonColors.TextSecondary
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = Color(0xAA0C152B),
                modifier = Modifier.border(1.dp, NeonColors.Amber.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Filled.Warning, contentDescription = null, tint = NeonColors.Amber, modifier = Modifier.size(16.dp))
                    Text(
                        text = "STAND IN A SAFE OPEN AREA",
                        fontFamily = MonoFont,
                        fontSize = 9.sp,
                        color = NeonColors.Amber
                    )
                }
            }
        }

        // Center Live Sensor Grid
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.Center),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val isEmu = Build.HARDWARE.lowercase().let { it.contains("goldfish") || it.contains("ranchu") } ||
                    Build.FINGERPRINT.lowercase().let { it.contains("emulator") || it.contains("sdk_gphone") || it.startsWith("generic") }
                SensorStatusTile(
                    icon = Icons.Filled.CameraAlt,
                    title = "REAR CAMERA AR",
                    value = when {
                        state.cameraActive -> "LIVE FEED READY"
                        isEmu -> "ARENA BACKDROP (EMU)"
                        state.cameraPermissionGranted -> "STARTING FEED..."
                        else -> "PERMISSION NEEDED"
                    },
                    ok = state.cameraActive || isEmu || state.cameraPermissionGranted,
                    modifier = Modifier.weight(1f)
                )
                SensorStatusTile(
                    icon = Icons.Filled.PhoneAndroid,
                    title = "MOTION / GYROSCOPE",
                    value = state.sensorLabel,
                    ok = state.motionSensorReady,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SensorStatusTile(
                    icon = Icons.Filled.Explore,
                    title = "COMPASS HEADING",
                    value = if (state.compassReady) "${state.headingDeg.toInt()}° LOCKED" else "RELATIVE GYRO (${state.headingDeg.toInt()}°)",
                    ok = state.compassReady,
                    modifier = Modifier.weight(1f)
                )
                SensorStatusTile(
                    icon = Icons.Filled.GpsFixed,
                    title = "6DoF LOCATION (GPS+PDR)",
                    value = when {
                        state.gpsActive && state.gpsAccuracyM > 0f -> "±${state.gpsAccuracyM.toInt()}m GPS · ${if (state.pdrActive) "PDR ON" else "PDR OFF"}"
                        state.pdrActive -> "INDOOR PDR READY (${state.pdrSteps}st)"
                        state.locationPermissionGranted -> "ACQUIRING FIX..."
                        else -> "PERMISSION NEEDED"
                    },
                    ok = state.gpsActive || state.pdrActive,
                    modifier = Modifier.weight(1f)
                )
            }
            Text(
                text = "ENVIRONMENT ENGINE: ${state.envProfile.mode.label} · LIGHT ${(state.envProfile.brightness * 100).toInt()}% · OBSTACLES L${(state.envProfile.obstacleLeft * 100).toInt()} C${(state.envProfile.obstacleCenter * 100).toInt()} R${(state.envProfile.obstacleRight * 100).toInt()}",
                fontFamily = MonoFont,
                fontSize = 10.sp,
                color = Color(state.envProfile.mode.badgeColorHex)
            )

            if (!state.cameraPermissionGranted || !state.locationPermissionGranted) {
                Text(
                    text = "Grant Camera & Location permissions to play with real-world walking and live camera AR. You can still play using fallback view if unavailable.",
                    fontFamily = BodyFont,
                    fontSize = 11.sp,
                    color = NeonColors.Amber
                )
            } else {
                Text(
                    text = "Point your phone forward in the direction you want the arena ahead of you, tap RECENTER VIEW, then hold your phone up and turn your body 360° to discover enemies and loot!",
                    fontFamily = BodyFont,
                    fontSize = 11.sp,
                    color = NeonColors.TextSecondary
                )
            }
        }

        // Bottom Actions
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!state.cameraPermissionGranted || !state.locationPermissionGranted) {
                OutlinedButton(
                    onClick = onRequestPermissions,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .height(52.dp)
                        .testTag("grant_permissions_button")
                ) {
                    Text("RETRY PERMISSIONS", fontFamily = DisplayFont, fontSize = 12.sp, color = NeonColors.Amber)
                }
            }

            OutlinedButton(
                onClick = onRecenter,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .height(52.dp)
                    .testTag("calibration_recenter_button")
            ) {
                Icon(Icons.Filled.CenterFocusStrong, contentDescription = null, tint = NeonColors.Cyan, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("RECENTER VIEW", fontFamily = DisplayFont, fontSize = 13.sp, color = NeonColors.Cyan)
            }

            Spacer(Modifier.weight(1f))

            Button(
                onClick = onStartMatch,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = state.selectedMap.accentColor,
                    contentColor = NeonColors.VoidBlack
                ),
                modifier = Modifier
                    .height(54.dp)
                    .width(230.dp)
                    .testTag("calibration_start_button")
            ) {
                Icon(Icons.Filled.Bolt, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "START AR MATCH",
                    fontFamily = DisplayFont,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.2.sp
                )
            }
        }
    }
}

@Composable
private fun SensorStatusTile(
    icon: ImageVector,
    title: String,
    value: String,
    ok: Boolean,
    modifier: Modifier = Modifier
) {
    val accent = if (ok) NeonColors.Emerald else NeonColors.Amber
    Surface(
        color = Color(0xCC0A1328),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.border(1.2.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(accent.copy(alpha = 0.16f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(22.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontFamily = MonoFont, fontSize = 9.sp, color = NeonColors.TextSecondary)
                Text(value, fontFamily = DisplayFont, fontSize = 13.sp, fontWeight = FontWeight.Bold, color = accent)
            }
            Icon(
                imageVector = if (ok) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                contentDescription = if (ok) "Ready" else "Pending",
                tint = accent,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
