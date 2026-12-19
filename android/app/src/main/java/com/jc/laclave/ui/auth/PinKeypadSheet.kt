package com.jc.laclave.ui.auth

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.jc.laclave.ui.components.LaClaveHaptics
import com.jc.laclave.ui.components.jellyClickable
import com.jc.laclave.ui.i18n.LocalAppStrings
import com.jc.laclave.ui.state.PinDialogState
import com.jc.laclave.ui.state.PinModalMode
import com.jc.laclave.ui.theme.ExemptLargeOnlyFontScale
import com.jc.laclave.ui.theme.LaClaveBoldWeight
import com.jc.laclave.ui.theme.LocalLaClaveDimens
import com.jc.laclave.ui.theme.adaptAccentColor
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
    onPinComplete: (String) -> Unit,
    showDefaultPinHint: Boolean = false,
    cancelLabel: String? = null
) {
    var shouldRender by remember { mutableStateOf(state.isOpen) }
    val progress = remember { Animatable(if (state.isOpen) 1f else 0f) }
    var latchedState by remember { mutableStateOf(state) }
    if (state.isOpen) {
        latchedState = state
    }
    var openSessionId by remember { mutableIntStateOf(0) }
    LaunchedEffect(state.isOpen) {
        if (state.isOpen) {
            openSessionId++
            shouldRender = true
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 240, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f))
            )
        } else if (shouldRender) {
            progress.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 180, easing = CubicBezierEasing(0.25f, 1f, 0.5f, 1f))
            )
            shouldRender = false
        }
    }

    if (!shouldRender) return

    val displayState = if (state.isOpen) state else latchedState
    val isInteractive = state.isOpen
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val activeLen = if (displayState.mode == PinModalMode.FORCE_CHANGE_OLD) pinLength else (displayState.targetLength ?: pinLength)
    val isLaunchVerify = displayState.mode == PinModalMode.VERIFY_LAUNCH

    var inputPin by remember(displayState.mode, openSessionId) { mutableStateOf("") }
    var isErrorFlashing by remember(displayState.mode, openSessionId) { mutableStateOf(false) }
    LaunchedEffect(displayState.errorNonce) {
        if (displayState.errorNonce > 0) {
            isErrorFlashing = true
            delay(280L)
            isErrorFlashing = false
            inputPin = ""
        }
    }

    val digits = remember(openSessionId, displayState.mode, shuffleEnabled) {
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

    val s = LocalAppStrings.current
    val (title, subtitle, icon, rawIconTint) = when (displayState.mode) {
        PinModalMode.VERIFY_LAUNCH -> if (isLockedOut) {
            Quad(s.pinTitleVerifyLaunch, s.pinSubtitleLockedOut(remainingSeconds), Icons.Rounded.Timer, Color(0xFFFF3B30))
        } else {
            Quad(s.pinTitleVerifyLaunch, s.pinSubtitleEnterToUnlock, Icons.Rounded.Security, Color(0xFF007AFF))
        }
        PinModalMode.VERIFY_OPEN_EXPORT -> if (isLockedOut) {
            Quad(s.pinTitleVerifyOpenExport, s.pinSubtitleLockedOut(remainingSeconds), Icons.Rounded.Timer, Color(0xFFFF3B30))
        } else {
            Quad(s.pinTitleVerifyOpenExport, s.pinSubtitleConfirmOpenExport, Icons.Rounded.Security, Color(0xFFFF9500))
        }
        PinModalMode.CHANGE_OLD, PinModalMode.FORCE_CHANGE_OLD -> if (isLockedOut) {
            Quad(s.pinTitleVerifyOld, s.pinSubtitleLockedOut(remainingSeconds), Icons.Rounded.Timer, Color(0xFFFF3B30))
        } else {
            Quad(s.pinTitleVerifyOld, s.pinSubtitleVerifyBeforeChange, Icons.Rounded.LockOpen, Color(0xFF007AFF))
        }
        PinModalMode.CHANGE_NEW, PinModalMode.FORCE_CHANGE_NEW ->
            Quad(s.pinTitleSetNew, s.pinSubtitleEnterNewDigits(activeLen), Icons.Rounded.FiberNew, Color(0xFFFFCC00))
        PinModalMode.CHANGE_CONFIRM, PinModalMode.FORCE_CHANGE_CONFIRM ->
            Quad(s.pinTitleConfirmNew, s.pinSubtitleConfirmAgain, Icons.Rounded.CheckCircle, Color(0xFF4CD964))
    }
    val iconTint = if (isLaunchVerify) rawIconTint else adaptAccentColor(rawIconTint, isDark)
    val errorColor = if (isLaunchVerify) Color(0xFFFF3B30) else adaptAccentColor(Color(0xFFFF3B30), isDark)
    val successColor = if (isLaunchVerify) Color(0xFF4CD964) else adaptAccentColor(Color(0xFF4CD964), isDark)

    val overlayColor = when {
        isLaunchVerify -> Color.Black.copy(alpha = 0.40f)
        isDark -> Color(0xFF0B0D10).copy(alpha = 0.78f)
        else -> Color.Black.copy(alpha = 0.85f)
    }
    val cardBg = when {
        isLaunchVerify -> Color.White.copy(alpha = 0.15f)
        isDark -> MaterialTheme.colorScheme.surfaceContainer
        else -> Color.White
    }
    val cardBorder = when {
        isLaunchVerify -> Color.White.copy(alpha = 0.30f)
        isDark -> MaterialTheme.colorScheme.outlineVariant
        else -> Color.Transparent
    }
    val primaryText = if (isLaunchVerify) Color.White else MaterialTheme.colorScheme.onSurface
    val subText = when {
        isLaunchVerify -> Color.White.copy(alpha = 0.8f)
        isDark -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> Color(0xFF8E8E93)
    }
    val slotBg = when {
        isLaunchVerify -> Color.Black.copy(alpha = 0.30f)
        isDark -> MaterialTheme.colorScheme.surfaceContainerLowest
        else -> Color(0xFFF5F5F7)
    }
    val slotIdleBorder = when {
        isLaunchVerify -> Color.White.copy(alpha = 0.30f)
        isDark -> MaterialTheme.colorScheme.outlineVariant
        else -> Color(0xFFE5E5EA)
    }
    val keyBg = when {
        isLaunchVerify -> Color.White.copy(alpha = 0.10f)
        isDark -> MaterialTheme.colorScheme.surfaceContainerHigh
        else -> Color.Black.copy(alpha = 0.03f)
    }
    val keyBorder = if (isLaunchVerify) cardBorder else if (isDark) MaterialTheme.colorScheme.outlineVariant else Color.Transparent
    val actionBg = when {
        isLaunchVerify -> Color.White.copy(alpha = 0.20f)
        isDark -> MaterialTheme.colorScheme.surfaceContainerHigh
        else -> Color(0xFFE5E5EA)
    }

    val pushDigit: (Int) -> Unit = { digit ->
        if (isInteractive && !isLockedOut && !displayState.isVerifying && !isErrorFlashing && inputPin.length < activeLen) {
            LaClaveHaptics.tick(view)
            val next = inputPin + digit.toString()
            inputPin = next
            if (next.length == activeLen) {
                onPinComplete(next)
            }
        }
    }

    val p = progress.value.coerceIn(0f, 1f)
    val cardScale = if (isInteractive) 0.92f + 0.08f * p else 0.94f + 0.06f * p

    Box(
        modifier = Modifier
            .fillMaxSize()
            .zIndex(80f)
            .background(overlayColor.copy(alpha = overlayColor.alpha * p))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {},
        contentAlignment = Alignment.Center
    ) {
        ExemptLargeOnlyFontScale {
            val dimens = LocalLaClaveDimens.current
            Surface(
                modifier = Modifier
                    .fillMaxWidth(0.85f)
                    .widthIn(max = 340.dp)
                    .graphicsLayer {
                        alpha = p
                        scaleX = cardScale
                        scaleY = cardScale
                    }
                    .then(
                        if (cardBorder != Color.Transparent) Modifier.border(1.dp, cardBorder, RoundedCornerShape(24.dp))
                        else Modifier
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {},
                shape = RoundedCornerShape(24.dp),
                color = cardBg,
                shadowElevation = if (isLaunchVerify) 0.dp else 20.dp * p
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
                            color = if (isLockedOut) errorColor else subText
                        )
                        val shouldShowHint = !isLockedOut && showDefaultPinHint && (
                            displayState.mode == PinModalMode.VERIFY_LAUNCH ||
                                displayState.mode == PinModalMode.CHANGE_OLD ||
                                displayState.mode == PinModalMode.FORCE_CHANGE_OLD
                            )
                        if (shouldShowHint) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = s.pinDefaultHint,
                                fontSize = dimens.textSm,
                                fontWeight = LaClaveBoldWeight,
                                color = adaptAccentColor(Color(0xFFFF9500), isDark || isLaunchVerify)
                            )
                        }
                        Spacer(Modifier.height(25.dp))

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(if (activeLen == 6) 8.dp else 15.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val slotW = if (activeLen == 6) 40.dp else 50.dp
                            val slotH = if (activeLen == 6) 50.dp else 60.dp
                            repeat(activeLen) { index ->
                                val isActive = index == inputPin.length || (displayState.isVerifying && index == activeLen - 1)
                                val animatedIdleBorder by animateColorAsState(
                                    targetValue = if (isActive) iconTint else slotIdleBorder,
                                    animationSpec = tween(80),
                                    label = "slot_border"
                                )
                                val border = when {
                                    isErrorFlashing -> errorColor
                                    displayState.isVerifiedSuccess -> successColor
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
                                            border = keyBorder,
                                            textColor = primaryText,
                                            enabled = isInteractive && !isLockedOut && !displayState.isVerifying,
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
                                    border = keyBorder,
                                    textColor = primaryText,
                                    enabled = isInteractive && !isLockedOut && !displayState.isVerifying,
                                    modifier = Modifier.weight(1f)
                                ) { pushDigit(digits[9]) }

                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(60.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .jellyClickable(enabled = isInteractive && !isLockedOut && !displayState.isVerifying && inputPin.isNotEmpty()) {
                                            inputPin = inputPin.dropLast(1)
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Backspace,
                                        contentDescription = s.cdBackspace,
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
                                .jellyClickable(enabled = isInteractive) { if (isLaunchVerify) onExitApp() else onDismiss() }
                                .padding(vertical = 15.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = cancelLabel ?: if (isLaunchVerify) s.pinExitApp else s.pinCancelAction,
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
