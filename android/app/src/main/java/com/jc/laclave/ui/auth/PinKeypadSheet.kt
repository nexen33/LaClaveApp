package com.jc.laclave.ui.auth

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FiberNew
import androidx.compose.material.icons.rounded.LockOpen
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
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.zIndex
import com.jc.laclave.ui.components.jellyClickable
import com.jc.laclave.ui.state.PinDialogState
import com.jc.laclave.ui.state.PinModalMode
import com.jc.laclave.ui.theme.ExemptLargeOnlyFontScale
import com.jc.laclave.ui.theme.LaClaveBoldWeight
import com.jc.laclave.ui.theme.LocalLaClaveDimens
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.security.SecureRandom

/**
 * 1:1 复刻原版 PinKeypadModal.tsx：
 * 配合底层高斯模糊 + 居中磨砂玻璃卡片 + 4/6 位输入槽 + 果冻圆角数字键 + 60ms 末位圆点保留
 */
@Composable
fun PinKeypadSheet(
    state: PinDialogState,
    isDark: Boolean,
    pinLength: Int,
    shuffleEnabled: Boolean,
    isLockedOut: Boolean,
    remainingSeconds: Int,
    onDismiss: () -> Unit,
    onExitApp: () -> Unit,
    onPinComplete: (String) -> Unit
) {
    if (!state.isOpen) return

    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val activeLen = if (state.mode == PinModalMode.FORCE_CHANGE_OLD) pinLength else (state.targetLength ?: pinLength)
    val isLaunchVerify = state.mode == PinModalMode.VERIFY_LAUNCH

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

    val (title, subtitle, icon, iconTint) = when (state.mode) {
        PinModalMode.VERIFY_LAUNCH -> if (isLockedOut) {
            Quad("安全验证", "安全锁定中，请等待 $remainingSeconds 秒后重试", Icons.Rounded.Timer, Color(0xFFFF3B30))
        } else {
            Quad("安全验证", "请输入访问密码解锁", Icons.Rounded.Security, Color(0xFF007AFF))
        }
        PinModalMode.CHANGE_OLD, PinModalMode.FORCE_CHANGE_OLD -> if (isLockedOut) {
            Quad("验证原密码", "安全锁定中，请等待 $remainingSeconds 秒后重试", Icons.Rounded.Timer, Color(0xFFFF3B30))
        } else {
            Quad("验证原密码", "修改前请先验证", Icons.Rounded.LockOpen, Color(0xFF007AFF))
        }
        PinModalMode.CHANGE_NEW, PinModalMode.FORCE_CHANGE_NEW ->
            Quad("设置新密码", "请输入新的 $activeLen 位密码", Icons.Rounded.FiberNew, Color(0xFFFFCC00))
        PinModalMode.CHANGE_CONFIRM, PinModalMode.FORCE_CHANGE_CONFIRM ->
            Quad("确认新密码", "请再次输入以确认", Icons.Rounded.CheckCircle, Color(0xFF4CD964))
    }

    val overlayColor = if (isLaunchVerify) Color.Black.copy(alpha = 0.40f) else Color.Black.copy(alpha = 0.85f)
    val cardBg = when {
        isLaunchVerify -> Color.White.copy(alpha = 0.15f)
        isDark -> Color(0xFF1C1C1E)
        else -> Color.White
    }
    val cardBorder = if (isLaunchVerify) Color.White.copy(alpha = 0.30f) else Color.Transparent
    val primaryText = if (isLaunchVerify) Color.White else MaterialTheme.colorScheme.onSurface
    val subText = if (isLaunchVerify) Color.White.copy(alpha = 0.8f) else Color(0xFF8E8E93)
    val slotBg = when {
        isLaunchVerify -> Color.Black.copy(alpha = 0.30f)
        isDark -> Color.Black
        else -> Color(0xFFF5F5F7)
    }
    val slotIdleBorder = when {
        isLaunchVerify -> Color.White.copy(alpha = 0.30f)
        isDark -> Color(0xFF444444)
        else -> Color(0xFFE5E5EA)
    }
    val keyBg = when {
        isLaunchVerify -> Color.White.copy(alpha = 0.10f)
        isDark -> Color.White.copy(alpha = 0.05f)
        else -> Color.Black.copy(alpha = 0.03f)
    }
    val actionBg = when {
        isLaunchVerify -> Color.White.copy(alpha = 0.20f)
        isDark -> Color(0xFF333333)
        else -> Color(0xFFE5E5EA)
    }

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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(80f)
            .background(overlayColor)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {},
        contentAlignment = Alignment.Center
    ) {
        ExemptLargeOnlyFontScale {
            val dimens = LocalLaClaveDimens.current
            AnimatedVisibility(
                visible = true,
                enter = fadeIn(tween(220)) + scaleIn(tween(260), initialScale = 0.9f)
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth(0.85f)
                        .widthIn(max = 340.dp)
                        .then(
                            if (isLaunchVerify) Modifier.border(1.dp, cardBorder, RoundedCornerShape(24.dp))
                            else Modifier
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {},
                    shape = RoundedCornerShape(24.dp),
                    color = cardBg,
                    shadowElevation = if (isLaunchVerify) 0.dp else 20.dp
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 25.dp, vertical = 30.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = iconTint,
                            modifier = Modifier.size(dimens.iconXl)
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(text = title, fontSize = dimens.textXl, fontWeight = LaClaveBoldWeight, color = primaryText)
                        Spacer(Modifier.height(5.dp))
                        Text(
                            text = subtitle,
                            fontSize = dimens.textSm,
                            fontWeight = if (isLockedOut) LaClaveBoldWeight else FontWeight.Normal,
                            color = if (isLockedOut) Color(0xFFFF3B30) else subText
                        )
                        Spacer(Modifier.height(25.dp))

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(if (activeLen == 6) 8.dp else 15.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val slotW = if (activeLen == 6) 40.dp else 50.dp
                            val slotH = if (activeLen == 6) 50.dp else 60.dp
                            repeat(activeLen) { index ->
                                val isActive = index == inputPin.length || (state.isVerifying && index == activeLen - 1)
                                val animatedIdleBorder by animateColorAsState(
                                    targetValue = if (isActive) iconTint else slotIdleBorder,
                                    animationSpec = tween(80),
                                    label = "slot_border"
                                )
                                val border = when {
                                    isErrorFlashing -> Color(0xFFFF3B30)
                                    state.isVerifiedSuccess -> Color(0xFF4CD964)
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
                                            fontSize = dimens.text3xl,
                                            fontWeight = LaClaveBoldWeight,
                                            color = primaryText
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(28.dp))

                        Column(
                            modifier = Modifier.alpha(if (isLockedOut) 0.35f else 1f),
                            verticalArrangement = Arrangement.spacedBy(15.dp)
                        ) {
                            val rows = listOf(digits.subList(0, 3), digits.subList(3, 6), digits.subList(6, 9))
                            rows.forEach { row ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(15.dp)
                                ) {
                                    row.forEach { d ->
                                        KeypadRectButton(
                                            label = d.toString(),
                                            bg = keyBg,
                                            border = cardBorder,
                                            textColor = primaryText,
                                            enabled = !isLockedOut && !state.isVerifying,
                                            modifier = Modifier.weight(1f)
                                        ) { pushDigit(d) }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(15.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Spacer(modifier = Modifier.weight(1f))
                                KeypadRectButton(
                                    label = digits[9].toString(),
                                    bg = keyBg,
                                    border = cardBorder,
                                    textColor = primaryText,
                                    enabled = !isLockedOut && !state.isVerifying,
                                    modifier = Modifier.weight(1f)
                                ) { pushDigit(digits[9]) }

                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(60.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .jellyClickable(enabled = !isLockedOut && !state.isVerifying && inputPin.isNotEmpty()) {
                                            inputPin = inputPin.dropLast(1)
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Backspace,
                                        contentDescription = "退格",
                                        tint = primaryText,
                                        modifier = Modifier.size(dimens.iconLg)
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(24.dp))

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(actionBg)
                                .jellyClickable { if (isLaunchVerify) onExitApp() else onDismiss() }
                                .padding(vertical = 15.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (isLaunchVerify) "退出 App" else "取消操作",
                                fontSize = dimens.textBase,
                                fontWeight = LaClaveBoldWeight,
                                color = primaryText
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun KeypadRectButton(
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
            .height(60.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .then(
                if (border != Color.Transparent) Modifier.border(1.dp, border, RoundedCornerShape(16.dp))
                else Modifier
            )
            .jellyClickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(text = label, fontSize = dimens.text2xl, fontWeight = LaClaveBoldWeight, color = textColor)
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
