package com.jc.laclave.ui.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.jc.laclave.data.backup.OpenVaultExportFormat
import com.jc.laclave.ui.components.LaClaveModalContainer
import com.jc.laclave.ui.components.LaClaveSegmentedControl
import com.jc.laclave.ui.components.LaClaveSmoothCheckboxRow
import com.jc.laclave.ui.components.OpenFormatExportIcon
import com.jc.laclave.ui.components.jellyClickable
import com.jc.laclave.ui.i18n.LocalAppStrings
import com.jc.laclave.ui.theme.ExemptLargeOnlyFontScale
import com.jc.laclave.ui.theme.LaClaveBoldWeight
import com.jc.laclave.ui.theme.LocalLaClaveDimens
import com.jc.laclave.ui.theme.adaptAccentColor
import com.jc.laclave.ui.theme.onAccentColor

/**
 * 开放格式离线导出弹窗：
 * - 支持标准 JSON（首选）与通用 CSV 明文格式切换
 * - 内置三行高危明文警示与强制风险勾选门禁，确认后进入生物识别/PIN 二次重认证
 */
@Composable
fun OpenFormatExportDialog(
    isOpen: Boolean,
    isProcessing: Boolean,
    exportableCount: Int,
    isDark: Boolean,
    onDismiss: () -> Unit,
    onConfirmProceed: (OpenVaultExportFormat) -> Unit
) {
    var openSessionId by remember { mutableIntStateOf(0) }
    var latchedCount by remember { mutableIntStateOf(exportableCount) }
    LaunchedEffect(isOpen) {
        if (isOpen) {
            openSessionId++
            latchedCount = exportableCount
        }
    }
    val displayCount = if (isOpen) exportableCount else latchedCount

    var formatIndex by remember(openSessionId) { mutableIntStateOf(0) }
    var plainRiskAck by remember(openSessionId) { mutableStateOf(false) }

    LaClaveModalContainer(
        isDark = isDark,
        visible = isOpen,
        onDismiss = { if (isOpen && !isProcessing) onDismiss() },
        dismissOnBackdrop = false,
        dismissOnBackPress = !isProcessing,
        widthFraction = 0.85f,
        maxWidth = 340.dp,
        cornerRadius = 24.dp,
        topOffsetFraction = 0.16f,
        contentPadding = 25.dp,
        verticalPadding = 28.dp
    ) {
        val dimens = LocalLaClaveDimens.current
        val primaryText = if (isDark) MaterialTheme.colorScheme.onSurface else Color.Black
        val mutedText = if (isDark) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF8E8E93)
        val cancelBg = if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else Color(0xFFE5E5EA)
        val slotBg = if (isDark) MaterialTheme.colorScheme.surfaceContainerLowest else Color(0xFFF5F5F7)
        val borderColor = if (isDark) MaterialTheme.colorScheme.outlineVariant else Color(0xFFE5E5EA)
        val onAccent = onAccentColor(isDark)
        val warnTint = adaptAccentColor(Color(0xFFFF9500), isDark)
        val smoothEase = remember { CubicBezierEasing(0.16f, 1f, 0.3f, 1f) }
        val selectedFormat = if (formatIndex == 0) OpenVaultExportFormat.JSON else OpenVaultExportFormat.CSV

        Column(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = OpenFormatExportIcon,
                    contentDescription = null,
                    tint = warnTint,
                    modifier = Modifier.size(dimens.iconXl)
                )
                Spacer(Modifier.height(10.dp))
                val s = LocalAppStrings.current
                Text(
                    text = s.openExportTitle,
                    fontSize = dimens.textXl,
                    fontWeight = LaClaveBoldWeight,
                    color = primaryText
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = s.openExportAccountCount(displayCount),
                    fontSize = dimens.textSm,
                    color = mutedText
                )
            }

            val s = LocalAppStrings.current
            ExemptLargeOnlyFontScale {
                val exemptDimens = LocalLaClaveDimens.current
                LaClaveSegmentedControl(
                    options = listOf(s.openExportJsonTab, s.openExportCsvTab),
                    selectedIndex = formatIndex,
                    activeTextColor = warnTint,
                    isDark = isDark,
                    onSelect = { idx ->
                        if (!isProcessing) formatIndex = idx
                    },
                    modifier = Modifier.fillMaxWidth(),
                    height = 33.dp,
                    cornerRadius = 10.dp,
                    innerPadding = 3.dp,
                    fontSize = exemptDimens.textSm
                )
            }

            Spacer(Modifier.height(10.dp))

            AnimatedContent(
                targetState = formatIndex,
                transitionSpec = {
                    fadeIn(tween(180, easing = smoothEase)) togetherWith
                        fadeOut(tween(130, easing = smoothEase))
                },
                label = "open_export_format_hint"
            ) { idx ->
                val hint = if (idx == 0) s.openExportJsonDesc else s.openExportCsvDesc
                Text(
                    text = hint,
                    fontSize = dimens.textXs,
                    color = mutedText,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(Modifier.height(14.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(warnTint.copy(alpha = if (isDark) 0.16f else 0.10f))
                    .border(1.dp, warnTint.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = warnTint,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = s.openExportWarnTitle,
                        fontSize = dimens.textSm,
                        fontWeight = LaClaveBoldWeight,
                        color = warnTint
                    )
                }
                Text(
                    text = s.openExportWarnBody,
                    fontSize = dimens.textXs,
                    lineHeight = dimens.textXs * 1.45f,
                    color = primaryText.copy(alpha = 0.85f)
                )
            }

            Spacer(Modifier.height(12.dp))

            val ackBorderColor by animateColorAsState(
                targetValue = if (plainRiskAck) warnTint.copy(alpha = 0.55f) else borderColor,
                animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                label = "open_export_ack_border"
            )
            LaClaveSmoothCheckboxRow(
                label = s.plaintextRiskAck,
                checked = plainRiskAck,
                accentColor = warnTint,
                onAccent = onAccent,
                primaryText = primaryText,
                mutedText = mutedText,
                enabled = isOpen && !isProcessing,
                onToggle = { plainRiskAck = !plainRiskAck },
                spacing = 10.dp,
                trailingRequiredMark = "✱",
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(slotBg)
                    .border(1.dp, ackBorderColor, RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            )

            Spacer(Modifier.height(18.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .alpha(if (isOpen && !isProcessing) 1f else 0.6f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(cancelBg)
                        .jellyClickable(enabled = isOpen && !isProcessing, onClick = onDismiss)
                        .padding(vertical = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = s.cancel,
                        fontSize = dimens.textBase,
                        fontWeight = LaClaveBoldWeight,
                        color = primaryText,
                        maxLines = 1
                    )
                }
                val confirmEnabled = isOpen && !isProcessing && plainRiskAck
                val confirmBtnBg by animateColorAsState(
                    targetValue = if (confirmEnabled) warnTint else cancelBg,
                    animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                    label = "open_export_confirm_bg"
                )
                val confirmBtnText by animateColorAsState(
                    targetValue = if (confirmEnabled) onAccent else mutedText,
                    animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                    label = "open_export_confirm_text"
                )
                val confirmBtnAlpha by animateFloatAsState(
                    targetValue = if (confirmEnabled) 1f else 0.7f,
                    animationSpec = tween(durationMillis = 180, easing = FastOutSlowInEasing),
                    label = "open_export_confirm_alpha"
                )
                Box(
                    modifier = Modifier
                        .weight(1.25f)
                        .alpha(confirmBtnAlpha)
                        .clip(RoundedCornerShape(16.dp))
                        .background(confirmBtnBg)
                        .jellyClickable(enabled = confirmEnabled) {
                            onConfirmProceed(selectedFormat)
                        }
                        .padding(vertical = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (isProcessing) s.openExportProcessing else s.openExportConfirmAction,
                        fontSize = dimens.textBase,
                        fontWeight = LaClaveBoldWeight,
                        color = confirmBtnText,
                        maxLines = 1
                    )
                }
            }
        }
    }
}
