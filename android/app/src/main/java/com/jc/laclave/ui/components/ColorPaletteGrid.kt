package com.jc.laclave.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.jc.laclave.data.vault.VibrantColors
import com.jc.laclave.ui.theme.parseHexColor

/**
 * 1:1 复刻原版 8x2 活力色彩选择器：选中态 scale=1f+3dp 描边，禁用态 scale=0.8f+0.2f 透明
 */
@Composable
fun ColorPaletteGrid(
    selectedColorHex: String,
    disabledColors: Set<String>,
    onSelectColor: (String) -> Unit,
    onDisabledClick: () -> Unit,
    isDark: Boolean = false,
    showBorder: Boolean = true,
    modifier: Modifier = Modifier
) {
    val allUsed = disabledColors.size >= VibrantColors.PALETTE.size
    val rows = VibrantColors.PALETTE.chunked(8)
    val bgColor = if (isDark) MaterialTheme.colorScheme.surfaceContainerLowest else Color(0xFFF5F5F7)
    val borderColor = if (isDark) MaterialTheme.colorScheme.outlineVariant else Color(0xFFE5E5EA)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(bgColor)
            .then(
                if (showBorder) Modifier.border(1.dp, borderColor, RoundedCornerShape(16.dp))
                else Modifier
            )
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        rows.forEach { rowColors ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                rowColors.forEach { hex ->
                    val isSelected = selectedColorHex.equals(hex, ignoreCase = true)
                    val isDisabled = !allUsed && disabledColors.any { it.equals(hex, ignoreCase = true) }
                    val scale by animateFloatAsState(
                        targetValue = if (isDisabled) 0.8f else 1f,
                        label = "swatch_scale"
                    )

                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .scale(scale)
                            .alpha(if (isDisabled) 0.2f else 1f)
                            .clip(CircleShape)
                            .background(parseHexColor(hex, isDark = isDark))
                            .border(
                                width = 3.dp,
                                color = if (isSelected) MaterialTheme.colorScheme.onSurface else Color.Transparent,
                                shape = CircleShape
                            )
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                if (isDisabled) onDisabledClick() else onSelectColor(hex)
                            }
                    )
                }
            }
        }
    }
}
