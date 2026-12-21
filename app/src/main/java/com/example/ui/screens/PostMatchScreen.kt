package com.example.ui.screens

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.GameUiState
import com.example.ui.theme.DisplayFont
import com.example.ui.theme.MonoFont
import com.example.ui.theme.NeonColors

@Composable
fun PostMatchScreen(
    state: GameUiState,
    onPlayAgain: () -> Unit,
    onExitTitle: () -> Unit
) {
    val bannerColor = Color(state.matchBannerColorHex)
    val hsPct = if (state.shotsHit > 0) (state.headshots * 100) / state.shotsHit else 0

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xEE040712))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                color = NeonColors.PanelDark,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.5.dp, bannerColor, RoundedCornerShape(16.dp))
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(Icons.Filled.EmojiEvents, contentDescription = null, tint = bannerColor)
                    Text(
                        text = state.matchBanner,
                        fontFamily = DisplayFont,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold,
                        color = bannerColor,
                        letterSpacing = 2.sp
                    )
                    Text(
                        text = "BLUE ${state.blueScore}  —  ${state.redScore} RED",
                        fontFamily = MonoFont,
                        fontSize = 14.sp,
                        color = NeonColors.TextPrimary
                    )
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTile("KILLS", "${state.kills}", NeonColors.Cyan, Modifier.weight(1f))
                StatTile("HS %", "$hsPct%", NeonColors.Amber, Modifier.weight(1f))
                StatTile("DMG", "${state.damageDealt}", NeonColors.Crimson, Modifier.weight(1f))
                StatTile("LOOT", "${state.lootCollected}", NeonColors.Emerald, Modifier.weight(1f))
            }

            Surface(
                color = NeonColors.PanelDark,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, NeonColors.BorderDim, RoundedCornerShape(14.dp))
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    state.scoreboard.forEach { row ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (row.isYou) NeonColors.Cyan.copy(alpha = 0.14f) else Color.Transparent, RoundedCornerShape(6.dp))
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (row.isYou) "${row.name} (YOU)" else row.name,
                                fontFamily = DisplayFont,
                                fontSize = 13.sp,
                                color = Color(row.team.colorHex)
                            )
                            Text(
                                text = "${row.kills}/${row.deaths} · ${row.damage} DMG",
                                fontFamily = MonoFont,
                                fontSize = 11.sp,
                                color = NeonColors.TextPrimary
                            )
                        }
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = onExitTitle,
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                        .testTag("exit_title_button")
                ) {
                    Text("TITLE", fontFamily = DisplayFont, color = NeonColors.TextPrimary)
                }
                Button(
                    onClick = onPlayAgain,
                    colors = ButtonDefaults.buttonColors(containerColor = NeonColors.Cyan, contentColor = NeonColors.VoidBlack),
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                        .testTag("play_again_button")
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("REMATCH", fontFamily = DisplayFont, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Surface(
        color = NeonColors.PanelDark,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier.border(1.dp, color.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(value, fontFamily = DisplayFont, fontSize = 20.sp, color = color, fontWeight = FontWeight.Bold)
            Text(label, fontFamily = MonoFont, fontSize = 9.sp, color = NeonColors.TextSecondary)
        }
    }
}
