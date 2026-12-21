package com.example.ui.screens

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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.GameUiState
import com.example.model.WeaponId
import com.example.ui.theme.DisplayFont
import com.example.ui.theme.MonoFont
import com.example.ui.theme.NeonColors

@Composable
fun BuyPhaseSheet(
    state: GameUiState,
    onBuyWeapon: (WeaponId) -> Unit,
    onBuyShield: (Boolean) -> Unit,
    onClose: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xF5050814))
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(16.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = NeonColors.DeepSlate,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .fillMaxSize()
                .border(1.5.dp, NeonColors.Cyan.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "SPIKE OPS · ARMORY BUY PHASE",
                            fontFamily = DisplayFont,
                            fontSize = 18.sp,
                            color = NeonColors.Cyan
                        )
                        Text(
                            text = "ROUND ${state.roundNumber} · ${state.buyPhaseLeftSec.toInt()}s LEFT",
                            fontFamily = MonoFont,
                            fontSize = 11.sp,
                            color = NeonColors.TextSecondary
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Surface(color = NeonColors.Amber.copy(alpha = 0.2f), shape = RoundedCornerShape(10.dp)) {
                            Text(
                                text = "${state.credits} CR",
                                fontFamily = DisplayFont,
                                fontSize = 16.sp,
                                color = NeonColors.Amber,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                        IconButton(onClick = onClose, modifier = Modifier.testTag("close_buy_button")) {
                            Icon(Icons.Filled.Close, contentDescription = "Close Armory", tint = NeonColors.TextPrimary)
                        }
                    }
                }

                // Shield Purchase Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    ShieldBuyCard(
                        title = "LIGHT SHIELD (+50)",
                        cost = 400,
                        affordable = state.credits >= 400,
                        equipped = state.shield >= 50,
                        onClick = { onBuyShield(false) },
                        modifier = Modifier.weight(1f)
                    )
                    ShieldBuyCard(
                        title = "HEAVY SHIELD (+75)",
                        cost = 1000,
                        affordable = state.credits >= 1000,
                        equipped = state.shield >= 75,
                        onClick = { onBuyShield(true) },
                        modifier = Modifier.weight(1f)
                    )
                }

                // Lightweight static 3x3 Weapon Grid (zero Lazy layout jitter!)
                val weaponRows = WeaponId.entries.chunked(3)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    weaponRows.forEach { rowWeapons ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowWeapons.forEach { w ->
                                val owned = state.ownedWeapons.contains(w)
                                val equipped = state.selectedWeapon == w
                                val canBuy = owned || state.credits >= w.creditCost
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(if (equipped) Color(0xFF0E2240) else NeonColors.CardDark)
                                        .border(
                                            if (equipped) 2.dp else 1.dp,
                                            if (equipped) w.color else NeonColors.BorderDim,
                                            RoundedCornerShape(12.dp)
                                        )
                                        .clickable(enabled = canBuy) { onBuyWeapon(w) }
                                        .padding(10.dp)
                                        .testTag("buy_weapon_${w.name.lowercase()}")
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(w.category, fontFamily = MonoFont, fontSize = 9.sp, color = if (w.category == "FUTURE") NeonColors.Cyan else NeonColors.TextSecondary)
                                        Text(
                                            text = if (equipped) "ON" else if (owned) "OWNED" else "${w.creditCost} CR",
                                            fontFamily = MonoFont,
                                            fontSize = 10.sp,
                                            color = if (owned) NeonColors.Emerald else if (canBuy) NeonColors.Amber else NeonColors.Crimson
                                        )
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Text(w.shortName, fontFamily = DisplayFont, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = w.color, maxLines = 1)
                                    Text("${w.damage * w.pellets} DMG · ${w.headshotMult}x HS", fontFamily = MonoFont, fontSize = 9.sp, color = NeonColors.TextPrimary, maxLines = 1)
                                    Text(w.mechanicTag, fontFamily = MonoFont, fontSize = 8.sp, color = NeonColors.TextSecondary, maxLines = 1)
                                }
                            }
                            repeat(3 - rowWeapons.size) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShieldBuyCard(
    title: String,
    cost: Int,
    affordable: Boolean,
    equipped: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .height(50.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (equipped) NeonColors.Sky.copy(alpha = 0.22f) else NeonColors.CardDark)
            .border(1.5.dp, if (equipped) NeonColors.Sky else NeonColors.BorderDim, RoundedCornerShape(12.dp))
            .clickable(enabled = affordable && !equipped, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Filled.Shield, contentDescription = null, tint = NeonColors.Sky)
            Text(title, fontFamily = DisplayFont, fontSize = 12.sp, color = NeonColors.TextPrimary)
        }
        Text(
            text = if (equipped) "ON" else "$cost CR",
            fontFamily = MonoFont,
            fontSize = 11.sp,
            color = if (equipped) NeonColors.Emerald else if (affordable) NeonColors.Amber else NeonColors.Crimson
        )
    }
}
