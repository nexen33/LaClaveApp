package com.jc.laclave.autofill

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.jc.laclave.ui.components.jellyClickable
import com.jc.laclave.ui.state.PinDialogState
import com.jc.laclave.ui.state.PinModalMode
import com.jc.laclave.ui.theme.ExemptLargeOnlyFontScale
import com.jc.laclave.ui.theme.LaClaveBoldWeight
import com.jc.laclave.ui.theme.LocalLaClaveDimens
import com.jc.laclave.ui.theme.adaptAccentColor
import kotlinx.coroutines.delay
import java.security.SecureRandom

/**
 * 自动填充专用底部滑入紧凑验证键盘：
 * - 贴合底部选择器视觉风格，从底部平滑滑入，控制占用高度以透出上方上下文
 * - 完整保留乱序键盘、防窥圆点槽、错误红闪与防爆破锁定倒计时行为
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AutofillBottomPinSheet(
    state: PinDialogState,
    isDark: Boolean,
    pinLength: Int,
    shuffleEnabled: Boolean,
    isLockedOut: Boolean,
    remainingSeconds: Int,
    cancelLabel: String,
    showDefaultPinHint: Boolean = false,
    visible: Boolean = true,
    onDismiss: () -> Unit,
    onPinComplete: (String) -> Unit
) {
    if (!state.isOpen) return

    val haptic = LocalHapticFeedback.current
    val activeLen = if (state.mode == PinModalMode.FORCE_CHANGE_OLD) pinLength else (state.targetLength ?: pinLength)

    var inputPin by remember(state.mode, state.isOpen) { mutableStateOf("") }
    var isErrorFlashing by remember(state.mode, state.isOpen) { mutableStateOf(false) }

    LaunchedEffect(state.errorNonce) {
        if (state.errorNonce > 0) {
            isErrorFlashing = true
            delay(280L)
            isErrorFlashing = false
            inputPin = ""
        }
    }

    val digits = remember(state.isOpen, state.mode, shuffleEnabled) {
        val base = (0..9).toMutableList()
        if (shuffleEnabled) {
            val rnd = SecureRandom()
            for (i in base.lastIndex downTo 1) {
                val j = rnd.nextInt(i + 1)
                val tmp = base[i]
                base[i] = base[j]
                base[j] = tmp
            }
            base
        } else {
            mutableListOf(1, 2, 3, 4, 5, 6, 7, 8, 9, 0)
        }
    }

    LaunchedEffect(isLockedOut) {
        if (isLockedOut) inputPin = ""
    }

    val sheetBg = if (isDark) MaterialTheme.colorScheme.surfaceContainer else Color.White
    val mutedColor = if (isDark) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF8E8E93)
    val accentBlue = adaptAccentColor(Color(0xFF007AFF), isDark)
    val errorColor = adaptAccentColor(Color(0xFFFF3B30), isDark)
    val successColor = adaptAccentColor(Color(0xFF4CD964), isDark)
    val slotBg = if (isDark) MaterialTheme.colorScheme.surfaceContainerLowest else Color(0xFFF5F5F7)
    val slotIdleBorder = if (isDark) MaterialTheme.colorScheme.outlineVariant else Color(0xFFE5E5EA)
    val keyBg = if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else Color(0xFFF5F5F7)
    val keyBorder = if (isDark) MaterialTheme.colorScheme.outlineVariant else Color(0xFFE5E5EA)

    val s = com.jc.laclave.ui.i18n.LocalAppStrings.current
    val title = s.pinTitleVerifyLaunch
    val subtitle = if (isLockedOut) {
        s.pinSubtitleLockedOut(remainingSeconds)
    } else {
        s.pinSubtitleEnterToUnlock
    }
    val statusIcon = if (isLockedOut) Icons.Rounded.Timer else Icons.Rounded.Security
    val statusTint = if (isLockedOut) errorColor else accentBlue

    val pushDigit: (Int) -> Unit = { digit ->
        if (!isLockedOut && !state.isVerifying && !isErrorFlashing && inputPin.length < activeLen) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            val next = inputPin + digit.toString()
            inputPin = next
            if (next.length == activeLen) {
                onPinComplete(next)
            }
        }
    }

    AutofillAnimatedBottomSheet(
        visible = visible,
        scrimAlpha = 0.45f,
        zIndex = 80f,
        onDismiss = onDismiss
    ) {
        ExemptLargeOnlyFontScale {
            val dimens = LocalLaClaveDimens.current
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                color = sheetBg,
                shadowElevation = 20.dp
            ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 20.dp, vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = statusIcon,
                                    contentDescription = null,
                                    tint = statusTint,
                                    modifier = Modifier.size(dimens.iconBase)
                                )
                                Spacer(Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = title,
                                        fontSize = dimens.textLg,
                                        fontWeight = FontWeight.Black,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = subtitle,
                                            fontSize = dimens.textXs,
                                            fontWeight = if (isLockedOut) LaClaveBoldWeight else FontWeight.Normal,
                                            color = if (isLockedOut) errorColor else mutedColor
                                        )
                                        if (!isLockedOut && showDefaultPinHint) {
                                            Text(
                                                text = s.pinDefaultHint,
                                                fontSize = dimens.textXs,
                                                fontWeight = LaClaveBoldWeight,
                                                color = adaptAccentColor(Color(0xFFFF9500), isDark)
                                            )
                                        }
                                    }
                                }
                            }

                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(keyBg)
                                    .jellyClickable(onClick = onDismiss),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = s.close,
                                    tint = mutedColor,
                                    modifier = Modifier.size(dimens.iconSm)
                                )
                            }
                        }

                        Spacer(Modifier.height(14.dp))

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(if (activeLen == 6) 8.dp else 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val slotW = if (activeLen == 6) 38.dp else 44.dp
                            val slotH = 46.dp
                            repeat(activeLen) { index ->
                                val isActive = index == inputPin.length || (state.isVerifying && index == activeLen - 1)
                                val animatedIdleBorder by animateColorAsState(
                                    targetValue = if (isActive) statusTint else slotIdleBorder,
                                    animationSpec = tween(80),
                                    label = "af_slot_border"
                                )
                                val border = when {
                                    isErrorFlashing -> errorColor
                                    state.isVerifiedSuccess -> successColor
                                    else -> animatedIdleBorder
                                }
                                Box(
                                    modifier = Modifier
                                        .size(width = slotW, height = slotH)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(slotBg)
                                        .border(2.dp, border, RoundedCornerShape(12.dp)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (index < inputPin.length) {
                                        Text(
                                            text = "•",
                                            fontSize = dimens.text2xl,
                                            fontWeight = LaClaveBoldWeight,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(14.dp))

                        Column(
                            modifier = Modifier.alpha(if (isLockedOut) 0.35f else 1f),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            val rows = listOf(digits.subList(0, 3), digits.subList(3, 6), digits.subList(6, 9))
                            rows.forEach { row ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    row.forEach { d ->
                                        CompactPinKeyButton(
                                            label = d.toString(),
                                            bg = keyBg,
                                            border = keyBorder,
                                            textColor = MaterialTheme.colorScheme.onSurface,
                                            enabled = !isLockedOut && !state.isVerifying,
                                            modifier = Modifier.weight(1f)
                                        ) { pushDigit(d) }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(keyBg)
                                        .jellyClickable(onClick = onDismiss),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = cancelLabel,
                                        fontSize = dimens.textSm,
                                        fontWeight = LaClaveBoldWeight,
                                        color = mutedColor
                                    )
                                }

                                CompactPinKeyButton(
                                    label = digits[9].toString(),
                                    bg = keyBg,
                                    border = keyBorder,
                                    textColor = MaterialTheme.colorScheme.onSurface,
                                    enabled = !isLockedOut && !state.isVerifying,
                                    modifier = Modifier.weight(1f)
                                ) { pushDigit(digits[9]) }

                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(keyBg)
                                        .jellyClickable(enabled = !isLockedOut && !state.isVerifying && inputPin.isNotEmpty()) {
                                            inputPin = inputPin.dropLast(1)
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Backspace,
                                        contentDescription = s.cdBackspace,
                                        tint = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.size(dimens.iconBase)
                                    )
                                }
                            }
                        }
                    }
            }
        }
    }
}

@Composable
private fun CompactPinKeyButton(
    label: String,
    bg: Color,
    border: Color,
    textColor: Color,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val dimens = LocalLaClaveDimens.current
    Box(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(14.dp))
            .jellyClickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = dimens.textXl,
            fontWeight = LaClaveBoldWeight,
            color = textColor
        )
    }
}

