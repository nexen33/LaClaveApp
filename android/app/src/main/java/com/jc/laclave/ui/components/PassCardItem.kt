package com.jc.laclave.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jc.laclave.core.crypto.PassNoteDto
import com.jc.laclave.core.passkey.PasskeyCredentialDto
import com.jc.laclave.core.totp.OtpAuthParser
import com.jc.laclave.core.totp.TotpExchangeService
import com.jc.laclave.core.totp.TotpGenerator
import com.jc.laclave.ui.i18n.LocalAppStrings
import com.jc.laclave.ui.theme.LaClaveBoldWeight
import com.jc.laclave.ui.theme.LocalLaClaveDimens
import com.jc.laclave.ui.theme.adaptAccentColor
import com.jc.laclave.ui.theme.onAccentColor
import com.jc.laclave.ui.theme.parseHexColor
import kotlinx.coroutines.delay

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun PassCardItem(
    note: PassNoteDto,
    index: Int,
    isDark: Boolean,
    isExpanded: Boolean,
    isPasswordVisible: Boolean,
    allowPasswordCopy: Boolean,
    boundPasskeys: List<PasskeyCredentialDto> = emptyList(),
    onToggleExpand: () -> Unit,
    onTogglePasswordVisibility: () -> Unit,
    onLongPressEdit: () -> Unit,
    onCopyAccount: (String) -> Unit,
    onCopyPassword: (String) -> Unit,
    onCopyExtraLine: (String) -> Unit,
    onCopyTotp: (String, Int) -> Unit = { _, _ -> },
    onIncrementHotp: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val view = LocalView.current
    val dimens = LocalLaClaveDimens.current
    val density = LocalDensity.current
    val context = LocalContext.current
    val totpConfig = remember(note.totpUri) {
        note.totpUri?.takeIf { it.isNotBlank() }?.let { OtpAuthParser.parseOtpAuthUri(it) }
    }
    val isHotpNote = totpConfig?.isHotp == true
    val screenWidthPx = context.resources.displayMetrics.widthPixels.toFloat() + with(density) { 24.dp.toPx() }

    val slideInX = remember(note.id) { Animatable(-screenWidthPx) }
    LaunchedEffect(note.id) {
        delay((index * 45L).coerceAtMost(220L))
        slideInX.animateTo(
            targetValue = 0f,
            animationSpec = tween(durationMillis = 380, easing = CubicBezierEasing(0.16f, 1f, 0.3f, 1f))
        )
    }

    val expandedAlpha = remember(isExpanded) { Animatable(if (isExpanded) 0f else 1f) }
    LaunchedEffect(isExpanded) {
        if (isExpanded) {
            delay(150L)
            expandedAlpha.animateTo(1f, tween(300))
        }
    }

    val catColor = parseHexColor(note.color, isDark = isDark)
    val borderColor = if (isDark) MaterialTheme.colorScheme.outlineVariant else Color(0xFFE5E5EA)
    val slotBg = if (isDark) Color.Transparent else Color.White
    val btnBg = if (isDark) MaterialTheme.colorScheme.surfaceContainerHigh else Color(0xFFE5E5EA)
    val mutedColor = if (isDark) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF8E8E93)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { translationX = slideInX.value }
            .clip(RoundedCornerShape(24.dp))
            .border(1.dp, borderColor, RoundedCornerShape(24.dp))
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onToggleExpand,
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongPressEdit()
                }
            )
            .animateContentSize(animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec()),
        shape = RoundedCornerShape(24.dp),
        color = if (isDark) MaterialTheme.colorScheme.surface.copy(alpha = 0.98f) else Color(0xFAFFFFFF),
        shadowElevation = if (isExpanded) 12.dp else 3.dp
    ) {
        val s = LocalAppStrings.current
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 18.dp, end = 18.dp, top = 20.dp, bottom = 16.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = note.title,
                    fontSize = dimens.text2xl,
                    fontWeight = FontWeight.Black,
                    color = MaterialTheme.colorScheme.onSurface,
                    lineHeight = dimens.text2xl * 1.2f,
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 15.dp)
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (note.uris.isNotEmpty()) {
                        Icon(
                            imageVector = Icons.Rounded.Link,
                            contentDescription = s.cdAutofillConfigured,
                            tint = catColor.copy(alpha = 0.85f),
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    if (!note.totpUri.isNullOrBlank()) {
                        Icon(
                            imageVector = if (isHotpNote) HotpBadgeIcon else TotpBadgeIcon,
                            contentDescription = s.cdTotpConfigured,
                            tint = catColor.copy(alpha = 0.85f),
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    if (boundPasskeys.isNotEmpty()) {
                        Icon(
                            imageVector = PasskeyBadgeIcon,
                            contentDescription = s.cdPasskeyConfigured,
                            tint = catColor.copy(alpha = 0.85f),
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    Surface(
                        color = catColor,
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = note.category,
                            fontSize = dimens.textXs,
                            fontWeight = LaClaveBoldWeight,
                            color = onAccentColor(isDark),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            if (isExpanded) {
                Spacer(modifier = Modifier.height(16.dp))
                Column(
                    modifier = Modifier.graphicsLayer { alpha = expandedAlpha.value },
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    // 账号行
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(slotBg)
                            .padding(start = 14.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 15.dp)) {
                            Text(s.cardLabelAccount, fontSize = dimens.textXs, fontWeight = LaClaveBoldWeight, color = mutedColor)
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = note.account,
                                fontSize = dimens.textBase,
                                fontWeight = LaClaveBoldWeight,
                                lineHeight = dimens.textBase * 1.25f,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        SquareIconAction(
                            bg = btnBg,
                            iconTint = catColor,
                            icon = Icons.Rounded.ContentCopy,
                            contentDescription = s.cdCopyAccount,
                            onClick = { onCopyAccount(note.account) }
                        )
                    }

                    // 密码行
                    val pwd = note.password.orEmpty()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(slotBg)
                            .padding(start = 14.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 15.dp)) {
                            Text(s.cardLabelPassword, fontSize = dimens.textXs, fontWeight = LaClaveBoldWeight, color = mutedColor)
                            Spacer(modifier = Modifier.height(1.dp))
                            AnimatedContent(
                                targetState = isPasswordVisible,
                                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(150)) },
                                label = "pwd_vis"
                            ) { vis ->
                                Text(
                                    text = if (vis) pwd else "••••••••",
                                    fontSize = dimens.textBase,
                                    fontWeight = LaClaveBoldWeight,
                                    fontFamily = FontFamily.Monospace,
                                    letterSpacing = 2.sp,
                                    lineHeight = dimens.textBase * 1.25f,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (allowPasswordCopy && isPasswordVisible && pwd.isNotEmpty()) {
                                SquareIconAction(
                                    bg = btnBg,
                                    iconTint = catColor,
                                    icon = Icons.Rounded.ContentCopy,
                                    contentDescription = s.cdCopyPassword,
                                    onClick = { onCopyPassword(pwd) }
                                )
                            }
                            SquareIconAction(
                                bg = btnBg,
                                iconTint = MaterialTheme.colorScheme.onSurface,
                                icon = if (isPasswordVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = if (isPasswordVisible) s.cdHidePassword else s.cdShowPassword,
                                onClick = onTogglePasswordVisibility
                            )
                        }
                    }

                    // TOTP 实时验证码行：右侧「6 位码 + 进度条」自然紧凑排列，左侧主题色 TotpBadgeIcon 1:1 实测等高并对齐账号/密码组视觉体量
                    if (!note.totpUri.isNullOrBlank()) {
                        val totpSnapshot = rememberTotpSnapshot(note.totpUri)
                        val isExpiring = totpSnapshot != null &&
                            TotpGenerator.isExpiringSoon(totpSnapshot.remainingSeconds)
                        val warnColor = adaptAccentColor(Color(0xFFFF3B30), isDark)
                        val codeColor by animateColorAsState(
                            targetValue = if (isExpiring) warnColor else MaterialTheme.colorScheme.onSurface,
                            animationSpec = tween(220),
                            label = "card_totp_code_color"
                        )
                        val barColor by animateColorAsState(
                            targetValue = if (isExpiring) warnColor else catColor,
                            animationSpec = tween(220),
                            label = "card_totp_bar_color"
                        )
                        val trackColor = if (isDark) {
                            MaterialTheme.colorScheme.surfaceContainerHighest
                        } else {
                            Color(0xFFE5E5EA)
                        }
                        val steppedProgress = rememberSteppedTotpProgress(totpSnapshot, note.totpUri)
                        var totpRightHeightPx by remember { mutableIntStateOf(0) }
                        val fallbackTotpHeightDp = with(density) { (dimens.textBase * 1.25f).toDp() } + 7.dp
                        val totpIconSizeDp = (if (totpRightHeightPx > 0) {
                            with(density) { totpRightHeightPx.toDp() }
                        } else {
                            fallbackTotpHeightDp
                        }).coerceIn(22.dp, 32.dp)

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(slotBg)
                                .padding(start = 14.dp, end = 2.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 15.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (isHotpNote) HotpBadgeIcon else TotpBadgeIcon,
                                    contentDescription = s.cdTotpConfigured,
                                    tint = catColor,
                                    modifier = Modifier.size(totpIconSizeDp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(
                                    modifier = Modifier
                                        .width(IntrinsicSize.Max)
                                        .onSizeChanged { if (it.height > 0) totpRightHeightPx = it.height }
                                ) {
                                    Text(
                                        text = totpSnapshot?.let { TotpGenerator.formatCode(it.code) } ?: "--- ---",
                                        fontSize = dimens.textBase,
                                        fontWeight = LaClaveBoldWeight,
                                        fontFamily = FontFamily.Monospace,
                                        letterSpacing = 2.sp,
                                        lineHeight = dimens.textBase * 1.25f,
                                        style = TextStyle(fontFeatureSettings = "tnum"),
                                        color = if (isHotpNote) MaterialTheme.colorScheme.onSurface else codeColor,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(3.dp)
                                            .clip(RoundedCornerShape(1.5.dp))
                                            .background(trackColor)
                                            .drawBehind {
                                                if (!isHotpNote) {
                                                    val p = steppedProgress.value.coerceIn(0f, 1f)
                                                    if (p > 0f) {
                                                        drawRoundRect(
                                                            color = barColor,
                                                            size = Size(size.width * p, size.height),
                                                            cornerRadius = CornerRadius(size.height / 2f, size.height / 2f)
                                                        )
                                                    }
                                                }
                                            }
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                val hotpCfg = totpConfig?.takeIf { it.isHotp }
                                if (hotpCfg != null) {
                                    SquareIconAction(
                                        bg = btnBg,
                                        iconTint = catColor,
                                        icon = Icons.Rounded.Refresh,
                                        contentDescription = s.cdRefreshHotp,
                                        onClick = {
                                            LaClaveHaptics.tick(view)
                                            onIncrementHotp(TotpExchangeService.secretFingerprint(hotpCfg))
                                        }
                                    )
                                }
                                SquareIconAction(
                                    bg = btnBg,
                                    iconTint = catColor,
                                    icon = Icons.Rounded.ContentCopy,
                                    contentDescription = s.cdCopyTotp,
                                    onClick = {
                                        totpSnapshot?.let { snap ->
                                            onCopyTotp(snap.code, if (snap.isHotp) 0 else snap.totalPeriodSeconds)
                                        }
                                    }
                                )
                            }
                        }
                    }

                    // 附加信息逐行独立复制 (最多 8 行)
                    val extraLines = remember(note.extra) {
                        note.extra.orEmpty()
                            .lines()
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                            .take(8)
                    }
                    if (extraLines.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = s.cardLabelExtra,
                                fontSize = dimens.textXs,
                                fontWeight = LaClaveBoldWeight,
                                color = mutedColor,
                                modifier = Modifier.padding(start = 14.dp, bottom = 2.dp)
                            )
                            extraLines.forEach { line ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(slotBg)
                                        .padding(start = 14.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = line,
                                        fontSize = dimens.textSm,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        lineHeight = dimens.textSm * 1.2f,
                                        modifier = Modifier.weight(1f).padding(end = 15.dp)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(30.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(btnBg)
                                            .jellyClickable { onCopyExtraLine(line) },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ContentCopy,
                                            contentDescription = s.cdCopyExtraLine,
                                            tint = catColor,
                                            modifier = Modifier.size(13.3.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SquareIconAction(
    bg: Color,
    iconTint: Color,
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit
) {
    val dimens = LocalLaClaveDimens.current
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(bg)
            .jellyClickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = iconTint,
            modifier = Modifier.size(dimens.iconSm)
        )
    }
}
