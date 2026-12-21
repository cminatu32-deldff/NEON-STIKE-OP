package com.example.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.DisplayFont
import com.example.ui.theme.MonoFont
import com.example.ui.theme.NeonColors
import kotlinx.coroutines.delay

/**
 * Landscape boot splash screen for VI GAMES CORPORATION.
 * Runs a crisp animated telemetry sequence before opening the Title Lobby.
 */
@Composable
fun BootSplashScreen(onFinished: () -> Unit) {
    var progress by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(Unit) {
        val steps = 40
        for (i in 1..steps) {
            delay(58L)
            progress = i.toFloat() / steps
        }
        delay(220L)
        onFinished()
    }

    val inf = rememberInfiniteTransition(label = "vi_boot")
    val ringAngle by inf.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing)),
        label = "ring_rot"
    )
    val glowAlpha by inf.animateFloat(
        initialValue = 0.5f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "glow_pulse"
    )

    val bootStatus = when {
        progress < 0.28f -> "INITIALIZING CAMERA AR SUBSYSTEM..."
        progress < 0.56f -> "CALIBRATING 9-AXIS GYRO & COMPASS..."
        progress < 0.84f -> "LOADING 4 OFFLINE PVP ARENA MAPS..."
        else -> "SYSTEMS ONLINE · READY TO DEPLOY"
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(Color(0xFF0E1D3A), Color(0xFF050814), Color(0xFF02040B))
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(24.dp)
    ) {
        // Subtle cyber grid & corner brackets behind emblem
        Canvas(modifier = Modifier.fillMaxSize()) {
            val step = 48.dp.toPx()
            var x = 0f
            while (x < size.width) {
                drawLine(Color(0x1422D3EE), Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                x += step
            }
            var y = 0f
            while (y < size.height) {
                drawLine(Color(0x1422D3EE), Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                y += step
            }
            val bLen = 28.dp.toPx()
            val c = NeonColors.Cyan.copy(alpha = 0.55f)
            // Top-left bracket
            drawLine(c, Offset(0f, 0f), Offset(bLen, 0f), 3f)
            drawLine(c, Offset(0f, 0f), Offset(0f, bLen), 3f)
            // Top-right bracket
            drawLine(c, Offset(size.width, 0f), Offset(size.width - bLen, 0f), 3f)
            drawLine(c, Offset(size.width, 0f), Offset(size.width, bLen), 3f)
            // Bottom-left bracket
            drawLine(c, Offset(0f, size.height), Offset(bLen, size.height), 3f)
            drawLine(c, Offset(0f, size.height), Offset(0f, size.height - bLen), 3f)
            // Bottom-right bracket
            drawLine(c, Offset(size.width, size.height), Offset(size.width - bLen, size.height), 3f)
            drawLine(c, Offset(size.width, size.height), Offset(size.width, size.height - bLen), 3f)
        }

        Column(
            modifier = Modifier.align(Alignment.Center),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Animated VI Games Corporation Crest
            Box(modifier = Modifier.size(118.dp), contentAlignment = Alignment.Center) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val outerR = size.minDimension * 0.46f
                    val innerR = size.minDimension * 0.36f

                    rotate(ringAngle, pivot = center) {
                        drawArc(
                            color = NeonColors.Cyan.copy(alpha = glowAlpha),
                            startAngle = 0f,
                            sweepAngle = 110f,
                            useCenter = false,
                            topLeft = Offset(center.x - outerR, center.y - outerR),
                            size = Size(outerR * 2f, outerR * 2f),
                            style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round)
                        )
                        drawArc(
                            color = NeonColors.Crimson.copy(alpha = glowAlpha),
                            startAngle = 180f,
                            sweepAngle = 110f,
                            useCenter = false,
                            topLeft = Offset(center.x - outerR, center.y - outerR),
                            size = Size(outerR * 2f, outerR * 2f),
                            style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }
                    rotate(-ringAngle * 1.4f, pivot = center) {
                        drawCircle(
                            color = NeonColors.Amber.copy(alpha = 0.45f),
                            radius = innerR,
                            center = center,
                            style = Stroke(width = 1.5.dp.toPx())
                        )
                    }

                    // Sharp geometric "V" + "I" studio emblem
                    val w = size.width
                    val h = size.height
                    val vPath = Path().apply {
                        moveTo(w * 0.27f, h * 0.34f)
                        lineTo(w * 0.46f, h * 0.68f)
                        lineTo(w * 0.56f, h * 0.49f)
                    }
                    drawPath(
                        vPath,
                        brush = Brush.linearGradient(listOf(NeonColors.Cyan, Color.White)),
                        style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round)
                    )
                    drawLine(
                        color = NeonColors.Crimson,
                        start = Offset(w * 0.67f, h * 0.34f),
                        end = Offset(w * 0.67f, h * 0.68f),
                        strokeWidth = 6.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    drawCircle(
                        color = NeonColors.Amber,
                        radius = 4.dp.toPx(),
                        center = Offset(w * 0.67f, h * 0.26f)
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            Text(
                text = "VI GAMES CORPORATION",
                fontFamily = DisplayFont,
                fontSize = 26.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                letterSpacing = 4.sp
            )
            Text(
                text = "PRESENTS  ·  NEON STRIKE GO AR ENGINE",
                fontFamily = MonoFont,
                fontSize = 11.sp,
                color = NeonColors.Cyan.copy(alpha = glowAlpha),
                letterSpacing = 2.4.sp
            )

            Spacer(Modifier.height(22.dp))

            // Sleek loading progress bar
            Column(
                modifier = Modifier.width(340.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xFF0E1A30))
                        .border(1.dp, NeonColors.Cyan.copy(alpha = 0.4f), RoundedCornerShape(4.dp))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(progress.coerceIn(0f, 1f))
                            .background(
                                Brush.horizontalGradient(listOf(NeonColors.Cyan, NeonColors.Sky, NeonColors.Crimson))
                            )
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = bootStatus,
                        fontFamily = MonoFont,
                        fontSize = 9.sp,
                        color = NeonColors.TextSecondary,
                        letterSpacing = 1.sp
                    )
                    Text(
                        text = "${(progress * 100).toInt()}%",
                        fontFamily = MonoFont,
                        fontSize = 10.sp,
                        color = NeonColors.Cyan
                    )
                }
            }
        }

        Text(
            text = "REAL-WORLD AR  ·  LANDSCAPE READY  ·  v2.0",
            fontFamily = MonoFont,
            fontSize = 9.sp,
            color = NeonColors.TextSecondary.copy(alpha = 0.7f),
            letterSpacing = 1.6.sp,
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
}
