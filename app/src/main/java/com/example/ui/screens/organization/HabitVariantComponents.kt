package com.example.ui.screens.organization

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.HabitJournalMode
import com.example.data.model.HabitVariant

@Composable
fun HabitVariantSelectorSection(
    selectedVariant: HabitVariant,
    onSelectVariant: (HabitVariant) -> Unit,
    targetValueText: String,
    onTargetValueChange: (String) -> Unit,
    unitText: String,
    onUnitChange: (String) -> Unit,
    stepValueText: String,
    onStepValueChange: (String) -> Unit
) {
    val isDark = com.example.ui.theme.isAppDarkTheme()
    val cardBg = if (isDark) androidx.compose.ui.graphics.Color(0xFF26231E) else androidx.compose.ui.graphics.Color(0xFFFFFFFF)
    val cardBorder = if (isDark) androidx.compose.ui.graphics.Color(0xFF38322B) else androidx.compose.ui.graphics.Color(0xFFEDE3D7)
    val selectedBg = if (isDark) androidx.compose.ui.graphics.Color(0xFF183322) else androidx.compose.ui.graphics.Color(0xFFEBF9F0)
    val selectedBorder = if (isDark) androidx.compose.ui.graphics.Color(0xFF34D399) else androidx.compose.ui.graphics.Color(0xFF10B981)
    val selectedAccent = if (isDark) androidx.compose.ui.graphics.Color(0xFF34D399) else androidx.compose.ui.graphics.Color(0xFF0F9D58)
    val iconNeutralBg = if (isDark) androidx.compose.ui.graphics.Color(0xFF322C25) else androidx.compose.ui.graphics.Color(0xFFF4EDE4)
    val textColor = if (isDark) androidx.compose.ui.graphics.Color(0xFFF8FAFC) else androidx.compose.ui.graphics.Color(0xFF1A1715)
    val subTextColor = if (isDark) androidx.compose.ui.graphics.Color(0xFF94A3B8) else androidx.compose.ui.graphics.Color(0xFF7D7268)

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "TIPO DE HÁBITO",
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.6.sp,
            color = subTextColor
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            HabitVariant.entries.chunked(2).forEach { rowItems ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    rowItems.forEach { variant ->
                        val isSelected = selectedVariant == variant
                        val (titleLabel, subtitleLabel, icon) = when (variant) {
                            HabitVariant.CHECK -> Triple("Check\nSimples", "Sim / Não", Icons.Default.Check)
                            HabitVariant.NUMERIC -> Triple("Meta\nNumérica", "Contador / Qtd", Icons.Default.ExposurePlus1)
                            HabitVariant.TIMED -> Triple("Meta de\nTempo", "Minutos diários", Icons.Default.Timer)
                            HabitVariant.AVOID -> Triple("Abstinência", "Evitar recaídas", Icons.Default.Shield)
                        }
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = if (isSelected) selectedBg else cardBg,
                            border = BorderStroke(
                                width = if (isSelected) 1.5.dp else 1.dp,
                                color = if (isSelected) selectedBorder else cardBorder
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 78.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .testTag("habit_variant_${variant.id.lowercase()}")
                                .clickable { onSelectVariant(variant) }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Surface(
                                    shape = androidx.compose.foundation.shape.CircleShape,
                                    color = if (isSelected) selectedAccent else iconNeutralBg,
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = icon,
                                            contentDescription = variant.label,
                                            tint = if (isSelected) androidx.compose.ui.graphics.Color.White else subTextColor,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = titleLabel,
                                        fontSize = 13.sp,
                                        lineHeight = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = textColor,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = subtitleLabel,
                                        fontSize = 11.sp,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (isSelected) selectedAccent else subTextColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (selectedVariant == HabitVariant.NUMERIC) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = targetValueText,
                    onValueChange = { raw -> onTargetValueChange(raw.filter { it.isDigit() }.take(5)) },
                    label = { Text("Meta", fontSize = 11.sp) },
                    placeholder = { Text("2000", fontSize = 12.sp) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("habit_target_input")
                )
                OutlinedTextField(
                    value = unitText,
                    onValueChange = { onUnitChange(it.take(16)) },
                    label = { Text("Unidade", fontSize = 11.sp) },
                    placeholder = { Text("ml / pág", fontSize = 12.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("habit_unit_input")
                )
                OutlinedTextField(
                    value = stepValueText,
                    onValueChange = { raw -> onStepValueChange(raw.filter { it.isDigit() }.take(4)) },
                    label = { Text("Passo", fontSize = 11.sp) },
                    placeholder = { Text("250", fontSize = 12.sp) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(0.9f)
                        .testTag("habit_step_input")
                )
            }
        } else if (selectedVariant == HabitVariant.TIMED) {
            OutlinedTextField(
                value = targetValueText,
                onValueChange = { raw -> onTargetValueChange(raw.filter { it.isDigit() }.take(3)) },
                label = { Text("Meta diária de foco (minutos)", fontSize = 11.sp) },
                placeholder = { Text("25", fontSize = 12.sp) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("habit_target_input")
            )
        } else if (selectedVariant == HabitVariant.AVOID) {
            Text(
                text = "Conta dias limpos consecutivos; registrar recaída reinicia a sequência atual preservando o recorde.",
                fontSize = 11.sp,
                color = subTextColor
            )
        }
    }
}

@Composable
fun HabitJournalModeSection(
    selectedMode: HabitJournalMode,
    onSelectMode: (HabitJournalMode) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "Nota-diário automática:",
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        HabitJournalMode.entries.forEach { mode ->
            val isSelected = selectedMode == mode
            val subtitle = when (mode) {
                HabitJournalMode.NONE -> "Não registrar entradas automáticas em Notas"
                HabitJournalMode.DAILY_UNIFIED -> "Agrupa seu progresso em \"Diário · Data de hoje\""
                HabitJournalMode.HABIT_DEDICATED -> "Atualiza uma nota exclusiva com todo o histórico"
            }
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (isSelected) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                },
                border = BorderStroke(
                    width = if (isSelected) 1.5.dp else 1.dp,
                    color = if (isSelected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                    }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .testTag("habit_journal_mode_${mode.id.lowercase()}")
                    .clickable { onSelectMode(mode) }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = mode.label,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = subtitle,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (isSelected) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = "Selecionado",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}
